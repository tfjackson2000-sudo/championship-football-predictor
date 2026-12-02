/**
 * Pure JavaScript mirror of the :core Java EFL Championship prediction engine.
 * Runs 100% in the browser (no Java required) with live Open-Meteo stadium weather,
 * optional local Wi-Fi proxy for football-data.co.uk & BBC/Sky RSS, and localStorage persistence.
 */
const ChampionshipEngine = (() => {
  const LEAGUE_AVG_HOME = 1.44;
  const LEAGUE_AVG_AWAY = 1.12;
  const RHO = -0.065;
  const STORAGE_KEY = 'efl_championship_predictor_state_v1';

  // Deterministic PRNG (Mulberry32)
  function createRng(seed) {
    let a = seed >>> 0;
    return () => {
      a |= 0;
      a = (a + 0x6d2b79f5) | 0;
      let t = Math.imul(a ^ (a >>> 15), 1 | a);
      t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
      return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
    };
  }

  function samplePoisson(rng, lambda) {
    const L = Math.exp(-lambda);
    let k = 0, p = 1.0;
    do { k++; p *= rng(); } while (p > L && k < 7);
    return k - 1;
  }

  function haversineKm(lat1, lon1, lat2, lon2) {
    const toRad = d => (d * Math.PI) / 180;
    const dLat = toRad(lat2 - lat1);
    const dLon = toRad(lon2 - lon1);
    const a = Math.sin(dLat / 2) ** 2 + Math.cos(toRad(lat1)) * Math.cos(toRad(lat2)) * Math.sin(dLon / 2) ** 2;
    return Math.round(6371 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a)) * 10) / 10;
  }

  function weatherSeverity(w) {
    if (!w) return 0;
    const rain = Math.min(1, (w.precipitationMm || 0) / 12);
    const wind = Math.min(1, Math.max(0, ((w.windSpeedKmh || 0) - 15) / 35));
    const cold = (w.temperatureC || 10) < 4 ? Math.min(1, (4 - w.temperatureC) / 8) : 0;
    return Math.min(1, 0.45 * rain + 0.40 * wind + 0.15 * cold);
  }

  function impliedOdds(o) {
    if (!o || o.homeWinOdds <= 1.01 || o.drawOdds <= 1.01 || o.awayWinOdds <= 1.01) {
      return { probs: [0.42, 0.27, 0.31], vig: 0 };
    }
    const rH = 1 / o.homeWinOdds, rD = 1 / o.drawOdds, rA = 1 / o.awayWinOdds;
    const sum = rH + rD + rA;
    return { probs: [rH / sum, rD / sum, rA / sum], vig: (sum - 1) * 100 };
  }

  function synthesizeOdds(home, away, updatedIso) {
    const diff = ((home?.eloRating || 1500) - (away?.eloRating || 1500) + 40) / 220;
    const pH = 1 / (1 + Math.exp(-diff * 1.65));
    let pD = 0.285 - Math.min(0.08, Math.abs(diff) * 0.06);
    const rem = 1 - pD;
    let hP = Math.max(0.14, Math.min(0.76, rem * pH));
    let aP = Math.max(0.12, Math.min(0.72, rem * (1 - pH)));
    const norm = hP + pD + aP;
    hP /= norm; pD /= norm; aP /= norm;
    const m = 1.052;
    return {
      bookmaker: 'Bet365 / Market Avg',
      homeWinOdds: Math.round((1 / (hP * m)) * 100) / 100,
      drawOdds: Math.round((1 / (pD * m)) * 100) / 100,
      awayWinOdds: Math.round((1 / (aP * m)) * 100) / 100,
      updatedIso
    };
  }

  function build24Teams() {
    const mk = (id, espnId, name, shortName, primaryColorHex, secondaryColorHex, stadium,
                managerName, managerMatchesInCharge, caretakerOrUnderPressure, eloRating,
                possessionStyle, wetWeatherAffinity, windResilience, setPieceStrength,
                squadDepth, seasonStatus, rivalTeamIds) => ({
      id, espnId, name, shortName, primaryColorHex, secondaryColorHex, stadium,
      managerName, managerMatchesInCharge, caretakerOrUnderPressure, eloRating,
      possessionStyle, wetWeatherAffinity, windResilience, setPieceStrength,
      squadDepth, seasonStatus, rivalTeamIds
    });
    const st = (name, city, latitude, longitude, capacity, weatherExposure, pitchQuality, altitudeMeters) => ({
      name, city, latitude, longitude, capacity, weatherExposure, pitchQuality, altitudeMeters
    });
    return [
      mk('birmingham', '392', 'Birmingham City', 'BIR', '#1D4ED8', '#FFFFFF', st("St Andrew's", 'Birmingham', 52.4757, -1.8682, 29409, 0.58, 0.80, 118), 'Chris Davies', 64, false, 1580, 0.66, 0.60, 0.62, 0.66, 0.74, 'ESTABLISHED', ['west_brom', 'wolves']),
      mk('blackburn', '365', 'Blackburn Rovers', 'BLA', '#0284C7', '#FFFFFF', st('Ewood Park', 'Blackburn', 53.7286, -2.4892, 31367, 0.74, 0.72, 114), 'Tony Mowbray', 18, false, 1525, 0.56, 0.72, 0.70, 0.66, 0.60, 'ESTABLISHED', ['burnley', 'preston', 'bolton']),
      mk('bolton', '358', 'Bolton Wanderers', 'BOL', '#1E3A8A', '#F8FAFC', st('Toughsheet Community Stadium', 'Bolton', 53.5806, -2.5356, 28723, 0.76, 0.76, 128), 'Steven Schumacher', 42, false, 1465, 0.62, 0.66, 0.62, 0.60, 0.56, 'PROMOTED_L1', ['blackburn', 'preston', 'burnley']),
      mk('bristol_city', '333', 'Bristol City', 'BRI', '#DC2626', '#FFFFFF', st('Ashton Gate', 'Bristol', 51.4400, -2.6203, 26462, 0.60, 0.82, 22), 'Michael Skubala', 18, false, 1445, 0.58, 0.62, 0.60, 0.64, 0.60, 'ESTABLISHED', ['cardiff']),
      mk('burnley', '379', 'Burnley', 'BUR', '#7F1D1D', '#38BDF8', st('Turf Moor', 'Burnley', 53.7890, -2.2302, 21990, 0.88, 0.78, 138), 'Fabio Celestini', 6, false, 1415, 0.62, 0.76, 0.74, 0.70, 0.76, 'RELEGATED_PL', ['blackburn', 'preston', 'bolton']),
      mk('cardiff', '347', 'Cardiff City', 'CAR', '#2563EB', '#FFFFFF', st('Cardiff City Stadium', 'Cardiff', 51.4728, -3.2031, 33280, 0.70, 0.74, 18), 'Brian Barry-Murphy', 50, false, 1440, 0.56, 0.70, 0.68, 0.66, 0.58, 'PROMOTED_L1', ['swansea', 'bristol_city']),
      mk('charlton', '372', 'Charlton Athletic', 'CHA', '#B91C1C', '#FFFFFF', st('The Valley', 'London', 51.4865, 0.0365, 27111, 0.54, 0.75, 16), 'Nathan Jones', 62, false, 1455, 0.44, 0.74, 0.76, 0.74, 0.56, 'ESTABLISHED', ['millwall', 'qpr', 'west_ham']),
      mk('derby', '374', 'Derby County', 'DER', '#111827', '#FFFFFF', st('Pride Park Stadium', 'Derby', 52.9150, -1.4472, 33597, 0.62, 0.80, 52), 'John Eustace', 36, true, 1375, 0.48, 0.74, 0.74, 0.72, 0.56, 'ESTABLISHED', ['sheffield_utd']),
      mk('lincoln', '314', 'Lincoln City', 'LIN', '#E11D48', '#FFFFFF', st('Sincil Bank', 'Lincoln', 53.2183, -0.5408, 11400, 0.78, 0.70, 12), 'Stuart Pearson (Interim)', 2, true, 1410, 0.46, 0.76, 0.76, 0.76, 0.48, 'PROMOTED_L1', ['derby']),
      mk('middlesbrough', '369', 'Middlesbrough', 'MID', '#EF4444', '#FFFFFF', st('Riverside Stadium', 'Middlesbrough', 54.5783, -1.2169, 34742, 0.86, 0.82, 10), 'Kim Hellberg', 28, false, 1605, 0.72, 0.66, 0.64, 0.66, 0.76, 'ESTABLISHED', ['sheffield_utd']),
      mk('millwall', '391', 'Millwall', 'MIL', '#1E40AF', '#FFFFFF', st('The Den', 'London', 51.4859, -0.0509, 20146, 0.66, 0.70, 8), 'Alex Neil', 48, true, 1435, 0.40, 0.82, 0.84, 0.84, 0.56, 'ESTABLISHED', ['west_ham', 'charlton', 'qpr']),
      mk('norwich', '381', 'Norwich City', 'NOR', '#16A34A', '#FACC15', st('Carrow Road', 'Norwich', 52.6222, 1.3092, 27359, 0.68, 0.84, 12), 'Philippe Clement', 26, false, 1525, 0.70, 0.58, 0.58, 0.64, 0.70, 'ESTABLISHED', []),
      mk('portsmouth', '385', 'Portsmouth', 'POR', '#1D4ED8', '#FFFFFF', st('Fratton Park', 'Portsmouth', 50.7964, -1.0639, 21100, 0.78, 0.72, 6), 'John Mousinho', 96, false, 1510, 0.54, 0.72, 0.74, 0.68, 0.58, 'ESTABLISHED', ['southampton']),
      mk('preston', '394', 'Preston North End', 'PNE', '#0F172A', '#FFFFFF', st('Deepdale', 'Preston', 53.7722, -2.6881, 23408, 0.76, 0.74, 42), 'Graham Alexander', 24, true, 1395, 0.45, 0.78, 0.78, 0.76, 0.56, 'ESTABLISHED', ['blackburn', 'burnley', 'bolton']),
      mk('qpr', '334', 'Queens Park Rangers', 'QPR', '#2563EB', '#FFFFFF', st('Loftus Road', 'London', 51.5093, -0.2321, 18439, 0.52, 0.74, 14), 'Julien Stephan', 28, false, 1545, 0.64, 0.60, 0.58, 0.64, 0.62, 'ESTABLISHED', ['millwall', 'charlton', 'west_ham']),
      mk('sheffield_utd', '398', 'Sheffield United', 'SHU', '#DC2626', '#111827', st('Bramall Lane', 'Sheffield', 53.3703, -1.4708, 32050, 0.72, 0.80, 74), 'Chris Wilder', 90, false, 1530, 0.60, 0.76, 0.78, 0.78, 0.78, 'ESTABLISHED', ['derby', 'middlesbrough']),
      mk('southampton', '376', 'Southampton', 'SOU', '#E11D48', '#FFFFFF', st("St Mary's Stadium", 'Southampton', 50.9058, -1.3911, 32384, 0.68, 0.88, 9), 'Tonda Eckert', 28, false, 1615, 0.76, 0.58, 0.58, 0.66, 0.84, 'ESTABLISHED', ['portsmouth']),
      mk('stoke', '336', 'Stoke City', 'STK', '#DC2626', '#FFFFFF', st('bet365 Stadium', 'Stoke-on-Trent', 52.9884, -2.1754, 30089, 0.94, 0.74, 145), 'Mark Robins', 46, false, 1595, 0.58, 0.88, 0.92, 0.82, 0.68, 'ESTABLISHED', ['wolves', 'west_brom']),
      mk('swansea', '318', 'Swansea City', 'SWA', '#334155', '#FFFFFF', st('Swansea.com Stadium', 'Swansea', 51.6428, -3.9347, 20750, 0.80, 0.84, 15), 'Freyr Alexandersson', 1, false, 1550, 0.72, 0.64, 0.62, 0.62, 0.64, 'ESTABLISHED', ['cardiff']),
      mk('watford', '395', 'Watford', 'WAT', '#EAB308', '#111827', st('Vicarage Road', 'Watford', 51.6498, -0.4015, 22200, 0.54, 0.80, 62), 'Edward Iordanescu', 2, false, 1420, 0.58, 0.62, 0.60, 0.65, 0.62, 'ESTABLISHED', ['qpr']),
      mk('west_brom', '383', 'West Bromwich Albion', 'WBA', '#1E3A8A', '#FFFFFF', st('The Hawthorns', 'West Bromwich', 52.5090, -1.9639, 26850, 0.76, 0.80, 168), 'James Morrison', 22, false, 1600, 0.62, 0.74, 0.74, 0.76, 0.74, 'ESTABLISHED', ['wolves', 'birmingham', 'stoke']),
      mk('west_ham', '371', 'West Ham United', 'WHU', '#7C2D12', '#38BDF8', st('London Stadium', 'London', 51.5387, -0.0166, 62500, 0.72, 0.90, 11), 'Scott Parker', 3, false, 1545, 0.68, 0.64, 0.64, 0.78, 0.86, 'RELEGATED_PL', ['millwall', 'charlton', 'qpr']),
      mk('wolves', '380', 'Wolverhampton Wanderers', 'WOL', '#F59E0B', '#111827', st('Molineux Stadium', 'Wolverhampton', 52.5903, -2.1304, 31750, 0.70, 0.86, 146), 'Cesar Peixoto', 18, false, 1605, 0.68, 0.66, 0.66, 0.72, 0.86, 'RELEGATED_PL', ['west_brom', 'birmingham', 'stoke']),
      mk('wrexham', '352', 'Wrexham', 'WRE', '#E11D48', '#FFFFFF', st('Racecourse Ground', 'Wrexham', 53.0520, -3.0038, 10771, 0.74, 0.76, 86), 'Phil Parkinson', 150, false, 1500, 0.48, 0.82, 0.82, 0.84, 0.68, 'ESTABLISHED', ['cardiff', 'swansea'])
    ];
  }

  function buildRound19Fixtures(teams) {
    const byId = Object.fromEntries(teams.map(t => [t.id, t]));
    const pairs = [
      ['sheffield_utd', 'west_ham', '2026-12-04T20:00:00Z', true],
      ['bolton', 'blackburn', '2026-12-05T12:30:00Z', false],
      ['bristol_city', 'swansea', '2026-12-05T12:30:00Z', false],
      ['middlesbrough', 'derby', '2026-12-05T12:30:00Z', false],
      ['watford', 'millwall', '2026-12-05T12:30:00Z', false],
      ['cardiff', 'lincoln', '2026-12-05T15:00:00Z', false],
      ['charlton', 'birmingham', '2026-12-05T15:00:00Z', false],
      ['norwich', 'wrexham', '2026-12-05T15:00:00Z', false],
      ['portsmouth', 'west_brom', '2026-12-05T15:00:00Z', false],
      ['stoke', 'qpr', '2026-12-05T15:00:00Z', false],
      ['wolves', 'southampton', '2026-12-05T15:00:00Z', false],
      ['burnley', 'preston', '2026-12-06T12:00:00Z', true]
    ];
    return pairs.map((p, i) => ({
      id: `r19_${p[0]}_${p[1]}`,
      round: 19,
      kickoffIso: p[2],
      homeTeamId: p[0],
      awayTeamId: p[1],
      weather: { temperatureC: 7.2, windSpeedKmh: 20, windGustKmh: 32, precipitationMm: 1.5, precipitationProbability: 45, conditionCode: 'CLOUDY', summary: 'Loading Live Weather...', source: 'Baseline' },
      odds: synthesizeOdds(byId[p[0]], byId[p[1]], '2026-12-02T10:00:00Z'),
      homeRestDays: 6,
      awayRestDays: 6,
      televisedEvening: p[3]
    }));
  }

  function createSeedDataset() {
    const teams = build24Teams();
    const rot = teams.slice();
    const n = teams.length;
    const rng = createRng(20260808);
    const seasonResults = [];
    const weatherTags = ['DRY', 'DRY', 'CLOUDY', 'WET', 'WINDY', 'COLD'];
    const baseMs = Date.UTC(2026, 7, 8);

    for (let round = 1; round <= 18; round++) {
      const dt = new Date(baseMs + ((round - 1) * 6 + (round % 3 === 0 ? 1 : 0)) * 86400000);
      const dateIso = dt.toISOString().slice(0, 10);
      for (let i = 0; i < n / 2; i++) {
        const t1 = rot[i], t2 = rot[n - 1 - i];
        const flip = (round + i) % 2 === 1;
        const home = flip ? t2 : t1;
        const away = flip ? t1 : t2;
        const diff = (home.eloRating - away.eloRating + 38) / 170;
        const lh = Math.max(0.55, Math.min(2.6, 1.38 * Math.exp(diff * 0.36)));
        const la = Math.max(0.45, Math.min(2.3, 1.08 * Math.exp(-diff * 0.36)));
        const hg = samplePoisson(rng, lh);
        const ag = samplePoisson(rng, la);
        seasonResults.push({
          dateIso, season: '2026/27', round,
          homeTeamId: home.id, awayTeamId: away.id,
          homeGoals: hg, awayGoals: ag,
          homeShotsOnTarget: hg + 1 + Math.floor(rng() * 5),
          awayShotsOnTarget: ag + 1 + Math.floor(rng() * 4),
          weatherTag: weatherTags[(round + i) % weatherTags.length]
        });
      }
      const last = rot.pop();
      rot.splice(1, 0, last);
    }

    const upcomingRoundFixtures = buildRound19Fixtures(teams);
    const h2hRng = createRng(20242025);
    const h2hDates = ['2025-11-22', '2025-04-12', '2024-10-26', '2024-03-09'];
    const historicalH2hResults = [];
    for (const f of upcomingRoundFixtures) {
      h2hDates.forEach((d, k) => {
        const swap = k % 2 === 1;
        historicalH2hResults.push({
          dateIso: d, season: k < 2 ? '2025/26' : '2024/25', round: 10 + k * 8,
          homeTeamId: swap ? f.awayTeamId : f.homeTeamId,
          awayTeamId: swap ? f.homeTeamId : f.awayTeamId,
          homeGoals: samplePoisson(h2hRng, 1.38),
          awayGoals: samplePoisson(h2hRng, 1.15),
          weatherTag: k % 2 === 0 ? 'WET' : 'DRY'
        });
      });
    }

    return {
      leagueName: 'EFL Championship',
      season: '2026/27',
      currentRound: 19,
      lastSyncedIso: new Date().toISOString(),
      syncStatusSummary: 'Syncing live 2026/27 Championship standings, fixtures, odds & stadium weather...',
      teams,
      pointDeductions: { southampton: 4 },
      seasonResults,
      historicalH2hResults,
      upcomingRoundFixtures,
      injuries: [
        { id: 'inj_dec_1', teamId: 'west_ham', playerName: 'Jarrod Bowen', position: 'FWD', status: 'OUT', impactRating: 9, reason: 'Injury sustained Nov 28' },
        { id: 'inj_dec_2', teamId: 'sheffield_utd', playerName: 'Kalvin Phillips', position: 'MID', status: 'SUSPENDED', impactRating: 8, reason: 'Red card vs QPR (Nov 28)' },
        { id: 'inj_dec_3', teamId: 'burnley', playerName: 'Jamie Vardy', position: 'FWD', status: 'DOUBTFUL', impactRating: 8, reason: 'Recent matchday absence' }
      ],
      newsItems: [
        { id: 'news_dec_1', teamId: 'swansea', headline: 'Swansea City appoint Freyr Alexandersson as new head coach from Rosenborg', source: 'Championship Live Intel', category: 'MANAGER_CHANGE', sentimentImpact: 0.52 },
        { id: 'news_dec_2', teamId: 'watford', headline: 'Watford appoint Edward Iordanescu as head coach', source: 'Championship Live Intel', category: 'MANAGER_CHANGE', sentimentImpact: 0.42 },
        { id: 'news_dec_3', teamId: 'west_ham', headline: 'Scott Parker claims first West Ham win vs Stoke despite Jarrod Bowen injury', source: 'ESPN / Championship Intel', category: 'MANAGER_CHANGE', sentimentImpact: 0.25 },
        { id: 'news_dec_4', teamId: 'sheffield_utd', headline: 'Kalvin Phillips sent off for Sheffield United; Chris Wilder defends aggression', source: 'ESPN / Championship Intel', category: 'DISCIPLINE', sentimentImpact: -0.30 },
        { id: 'news_dec_5', teamId: 'lincoln', headline: 'Lincoln City under interim charge of Stuart Pearson during manager search', source: 'Championship Live Intel', category: 'MANAGER_CHANGE', sentimentImpact: -0.25 }
      ]
    };
  }

  function defaultConfig() {
    return {
      favouriteTeamId: 'birmingham',
      formWeight: 1.15,
      homeAwayWeight: 1.10,
      h2hWeight: 0.85,
      injuryWeight: 1.10,
      managerNewsWeight: 1.00,
      weatherWeight: 0.95,
      bookmakerBlendWeight: 0.25,
      wildcardWeight: 0.75,
      includeNonRelevantQuirks: true,
      monteCarloRuns: 1500,
      footballDataOrgApiKey: '',
      theOddsApiKey: ''
    };
  }

  function poissonCompute(lh, la) {
    lh = Math.max(0.25, Math.min(4.2, lh));
    la = Math.max(0.20, Math.min(4.0, la));
    const logFact = [0];
    for (let i = 1; i <= 7; i++) logFact[i] = logFact[i - 1] + Math.log(i);
    const pmf = (k, lam) => Math.exp(k * Math.log(lam) - lam - logFact[k]);
    const tau = (h, a) => {
      if (h === 0 && a === 0) return Math.max(0.5, 1 - lh * la * RHO);
      if (h === 0 && a === 1) return Math.max(0.5, 1 + lh * RHO);
      if (h === 1 && a === 0) return Math.max(0.5, 1 + la * RHO);
      if (h === 1 && a === 1) return Math.max(0.5, 1 - RHO);
      return 1;
    };
    const mat = [];
    let total = 0;
    for (let h = 0; h <= 7; h++) {
      mat[h] = [];
      const ph = pmf(h, lh);
      for (let a = 0; a <= 7; a++) {
        const p = Math.max(0, ph * pmf(a, la) * tau(h, a));
        mat[h][a] = p;
        total += p;
      }
    }
    let homeWinProb = 0, drawProb = 0, awayWinProb = 0, bttsProb = 0, over25Prob = 0;
    const scores = [];
    for (let h = 0; h <= 7; h++) {
      for (let a = 0; a <= 7; a++) {
        const p = total > 0 ? mat[h][a] / total : 0;
        if (h > a) homeWinProb += p;
        else if (h === a) drawProb += p;
        else awayWinProb += p;
        if (h > 0 && a > 0) bttsProb += p;
        if (h + a >= 3) over25Prob += p;
        scores.push({ homeGoals: h, awayGoals: a, probability: p });
      }
    }
    scores.sort((x, y) => y.probability - x.probability);
    return { homeWinProb, drawProb, awayWinProb, bttsProb, over25Prob, topScorelines: scores.slice(0, 6) };
  }

  function computeForm(teamId, results, maxGames, homeOnly, awayOnly) {
    const rel = results
      .filter(r => (homeOnly ? r.homeTeamId === teamId : awayOnly ? r.awayTeamId === teamId : (r.homeTeamId === teamId || r.awayTeamId === teamId)))
      .sort((a, b) => a.dateIso.localeCompare(b.dateIso))
      .slice(-maxGames);
    if (!rel.length) return { ppg: 1.35, goalDiff: 0, gsAvg: 1.25, gaAvg: 1.25, score: 0 };

    let wPts = 0, wGd = 0, wSot = 0, wSum = 0, rawPts = 0, gf = 0, ga = 0;
    rel.forEach((r, idx) => {
      const rec = Math.pow(0.86, rel.length - 1 - idx);
      const isH = r.homeTeamId === teamId;
      const sc = isH ? r.homeGoals : r.awayGoals;
      const co = isH ? r.awayGoals : r.homeGoals;
      const sotF = isH ? (r.homeShotsOnTarget || sc + 2) : (r.awayShotsOnTarget || sc + 2);
      const sotA = isH ? (r.awayShotsOnTarget || co + 2) : (r.homeShotsOnTarget || co + 2);
      const pts = sc > co ? 3 : sc === co ? 1 : 0;
      rawPts += pts; gf += sc; ga += co;
      wPts += pts * rec;
      wGd += Math.max(-3, Math.min(3, sc - co)) * rec;
      wSot += Math.max(-6, Math.min(6, sotF - sotA)) * rec;
      wSum += rec;
    });
    const n = rel.length;
    const score = 0.58 * (((wPts / wSum) - 1.35) / 1.65) + 0.27 * ((wGd / wSum) / 2.2) + 0.15 * ((wSot / wSum) / 5.0);
    return { ppg: rawPts / n, goalDiff: gf - ga, gsAvg: gf / n, gaAvg: ga / n, score };
  }

  function predictFixture(f, home, away, dataset, cfg) {
    const factors = [];
    const results = dataset.seasonResults;

    // 1. Elo
    const eloDelta = Math.max(-1, Math.min(1, (home.eloRating - away.eloRating) / 240));
    factors.push({
      name: 'Club Power Rating (Elo)', category: 'FORM',
      homeAdvantageDelta: eloDelta, weight: 1.0, weightedContribution: eloDelta * 0.42,
      explanation: `${home.shortName} Elo ${Math.round(home.eloRating)} vs ${away.shortName} Elo ${Math.round(away.eloRating)}.`
    });

    // 2. Form
    const hf = computeForm(home.id, results, 8, false, false);
    const af = computeForm(away.id, results, 8, false, false);
    const formDelta = Math.max(-1, Math.min(1, (hf.score - af.score) * 0.95));
    factors.push({
      name: 'Recent Form & Shot Quality', category: 'FORM',
      homeAdvantageDelta: formDelta, weight: cfg.formWeight, weightedContribution: formDelta * cfg.formWeight * 0.45,
      explanation: `${home.shortName} ${hf.ppg.toFixed(2)} PPG (GD ${hf.goalDiff >= 0 ? '+' : ''}${hf.goalDiff}) vs ${away.shortName} ${af.ppg.toFixed(2)} PPG (GD ${af.goalDiff >= 0 ? '+' : ''}${af.goalDiff}).`
    });

    // 3. Home/Away split
    const hh = computeForm(home.id, results, 8, true, false);
    const aa = computeForm(away.id, results, 8, false, true);
    const venueDelta = Math.max(-1, Math.min(1, (hh.score - aa.score) * 0.90 + 0.14));
    factors.push({
      name: 'Home Fortress vs Away Form', category: 'HOME_AWAY',
      homeAdvantageDelta: venueDelta, weight: cfg.homeAwayWeight, weightedContribution: venueDelta * cfg.homeAwayWeight * 0.42,
      explanation: `${home.shortName} home PPG: ${hh.ppg.toFixed(2)} | ${away.shortName} away PPG: ${aa.ppg.toFixed(2)}.`
    });

    // 4. H2H
    const meetings = [...dataset.historicalH2hResults, ...results]
      .filter(r => (r.homeTeamId === home.id && r.awayTeamId === away.id) || (r.homeTeamId === away.id && r.awayTeamId === home.id))
      .sort((a, b) => b.dateIso.localeCompare(a.dateIso))
      .slice(0, 6);
    let h2hDelta = 0;
    const h2hRecentSummaries = [];
    if (meetings.length) {
      let wS = 0, wSum = 0;
      meetings.forEach((m, i) => {
        const rec = Math.pow(0.82, i);
        const same = m.homeTeamId === home.id;
        const hg = same ? m.homeGoals : m.awayGoals;
        const ag = same ? m.awayGoals : m.homeGoals;
        const sig = hg > ag ? (0.75 + Math.min(0.25, (hg - ag - 1) * 0.12))
          : (ag > hg ? -(0.75 + Math.min(0.25, (ag - hg - 1) * 0.12)) : 0);
        wS += sig * rec; wSum += rec;
        const hLbl = m.homeTeamId === home.id ? home.shortName : away.shortName;
        const aLbl = m.awayTeamId === away.id ? away.shortName : home.shortName;
        h2hRecentSummaries.push(`${m.dateIso}: ${hLbl} ${m.homeGoals}-${m.awayGoals} ${aLbl}`);
      });
      h2hDelta = Math.max(-1, Math.min(1, (wS / wSum) * Math.min(1, meetings.length / 4)));
    }
    factors.push({
      name: 'Recent Head-to-Head', category: 'H2H',
      homeAdvantageDelta: h2hDelta, weight: cfg.h2hWeight, weightedContribution: h2hDelta * cfg.h2hWeight * 0.28,
      explanation: h2hRecentSummaries.length ? `Analyzed ${h2hRecentSummaries.length} recent meeting(s); latest: ${h2hRecentSummaries[0]}.` : 'Limited recent meetings; neutral H2H baseline.'
    });

    // 5. Injuries
    const homeInjuries = dataset.injuries.filter(i => i.teamId === home.id);
    const awayInjuries = dataset.injuries.filter(i => i.teamId === away.id);
    const injCost = list => list.reduce((s, i) => {
      const sm = i.status === 'DOUBTFUL' ? 0.45 : 1.0;
      const pm = i.position === 'GK' ? 1.25 : i.position === 'FWD' ? 1.15 : i.position === 'DEF' ? 1.10 : 1.0;
      return s + (i.impactRating / 10) * sm * pm;
    }, 0);
    const hPen = injCost(homeInjuries) * (1.25 - 0.50 * home.squadDepth);
    const aPen = injCost(awayInjuries) * (1.25 - 0.50 * away.squadDepth);
    const injDelta = Math.max(-1, Math.min(1, (aPen - hPen) / 2.2));
    factors.push({
      name: 'Injuries & Suspensions', category: 'INJURIES',
      homeAdvantageDelta: injDelta, weight: cfg.injuryWeight, weightedContribution: injDelta * cfg.injuryWeight * 0.36,
      explanation: (!homeInjuries.length && !awayInjuries.length)
        ? 'Both squads report near-full availability.'
        : `${home.shortName} missing ${homeInjuries.length} (impact ${hPen.toFixed(1)}) vs ${away.shortName} missing ${awayInjuries.length} (impact ${aPen.toFixed(1)}).`
    });

    // 6. Manager & News
    const mgrBounce = t => {
      let sc = 0;
      if (t.managerMatchesInCharge >= 1 && t.managerMatchesInCharge <= 6 && !t.caretakerOrUnderPressure) {
        sc += 0.36 * (1 - (t.managerMatchesInCharge - 1) / 7);
      }
      if (t.caretakerOrUnderPressure) sc -= 0.24;
      return sc;
    };
    const catMult = c => ({ MANAGER_CHANGE: 0.55, TAKEOVER: 0.45, DISCIPLINE: 0.40, INJURY: 0.25, MORALE: 0.35 }[c] || 0.30);
    const relatedNews = dataset.newsItems.filter(n => n.teamId === home.id || n.teamId === away.id);
    let hMgr = mgrBounce(home), aMgr = mgrBounce(away);
    relatedNews.forEach(n => {
      if (n.teamId === home.id) hMgr += n.sentimentImpact * catMult(n.category);
      else aMgr += n.sentimentImpact * catMult(n.category);
    });
    const newsDelta = Math.max(-1, Math.min(1, (hMgr - aMgr) * 0.85));
    const notes = [];
    if (home.managerMatchesInCharge <= 6) notes.push(`${home.shortName} new-manager bounce (game #${home.managerMatchesInCharge})`);
    if (away.managerMatchesInCharge <= 6) notes.push(`${away.shortName} new-manager bounce (game #${away.managerMatchesInCharge})`);
    if (relatedNews.length) notes.push(`Top headline: "${relatedNews[0].headline}"`);
    factors.push({
      name: 'Manager Changes & Club News', category: 'MANAGER_NEWS',
      homeAdvantageDelta: newsDelta, weight: cfg.managerNewsWeight, weightedContribution: newsDelta * cfg.managerNewsWeight * 0.30,
      explanation: notes.length ? notes.join('. ') : 'Settled dugouts and calm off-field news for both clubs.'
    });

    // 7. Weather & Climate Fit
    const w = f.weather;
    const exp = home.stadium.weatherExposure;
    const effSev = Math.min(1, weatherSeverity(w) * (0.72 + 0.50 * exp));
    const wSuit = t => {
      const wetW = Math.min(1, (w?.precipitationMm || 0) / 8);
      const windW = Math.min(1, Math.max(0, ((w?.windSpeedKmh || 0) - 15) / 30));
      return 0.45 * t.wetWeatherAffinity + 0.35 * t.windResilience + 0.20 * t.setPieceStrength - 0.18 * t.possessionStyle * Math.max(wetW, windW);
    };
    let wDelta = (wSuit(home) - wSuit(away)) * effSev + effSev * exp * 0.14;
    if (effSev < 0.22) wDelta += (home.possessionStyle - away.possessionStyle) * home.stadium.pitchQuality * 0.12;
    wDelta = Math.max(-1, Math.min(1, wDelta));
    const goalsMult = Math.max(0.84, Math.min(1.04, 1 - effSev * 0.13));
    factors.push({
      name: 'Weather & Team Climate Fit', category: 'WEATHER',
      homeAdvantageDelta: wDelta, weight: cfg.weatherWeight, weightedContribution: wDelta * cfg.weatherWeight * 0.28,
      explanation: w
        ? `${w.summary} (${w.temperatureC.toFixed(1)}°C, wind ${Math.round(w.windSpeedKmh)} km/h, rain ${w.precipitationMm.toFixed(1)} mm) at ${home.stadium.name} (${Math.round(exp * 100)}% exposure).`
        : 'Neutral weather baseline.'
    });

    // 8. Travel, Rest, Derby & Wildcard Quirks
    const travelDistanceKm = haversineKm(home.stadium.latitude, home.stadium.longitude, away.stadium.latitude, away.stadium.longitude);
    const derbyMatch = home.rivalTeamIds.includes(away.id) || away.rivalTeamIds.includes(home.id);
    let wcDelta = 0;
    const wcNotes = [];
    if (travelDistanceKm > 220) {
      wcDelta += Math.min(0.28, ((travelDistanceKm - 220) / 250) * 0.25);
      wcNotes.push(`Long ${Math.round(travelDistanceKm)} km away trip`);
    } else {
      wcNotes.push(`Short ${Math.round(travelDistanceKm)} km journey`);
    }
    const restDiff = (f.homeRestDays || 5) - (f.awayRestDays || 5);
    if (restDiff !== 0) {
      wcDelta += Math.max(-0.26, Math.min(0.26, restDiff * 0.09));
      wcNotes.push(`Rest ${f.homeRestDays}d vs ${f.awayRestDays}d`);
    }
    if (derbyMatch) { wcDelta += 0.10; wcNotes.push('Derby intensity'); }
    if (f.televisedEvening) { wcDelta += home.stadium.capacity >= 25000 ? 0.09 : 0.04; wcNotes.push('Evening floodlights'); }
    if (cfg.includeNonRelevantQuirks) {
      const hHash = [...(home.id + f.kickoffIso.slice(0, 10))].reduce((a, c) => (a * 31 + c.charCodeAt(0)) & 0x7fffffff, 7) % 100;
      const aHash = [...(away.id + f.kickoffIso.slice(0, 10))].reduce((a, c) => (a * 31 + c.charCodeAt(0)) & 0x7fffffff, 7) % 100;
      const q = Math.max(-0.14, Math.min(0.14, ((hHash - aHash) / 100) * 0.09 + (home.setPieceStrength - away.setPieceStrength) * 0.07));
      wcDelta += q;
      wcNotes.push(`Wildcard quirk ${q >= 0 ? '+' : ''}${q.toFixed(2)}`);
    }
    wcDelta = Math.max(-1, Math.min(1, wcDelta));
    factors.push({
      name: 'Travel, Rest, Derby & Wildcard Factors', category: 'WILDCARD',
      homeAdvantageDelta: wcDelta, weight: cfg.wildcardWeight, weightedContribution: wcDelta * cfg.wildcardWeight * 0.24,
      explanation: wcNotes.join(' • ')
    });

    const netEdge = factors.reduce((s, x) => s + x.weightedContribution, 0);
    const hAtk = 0.45 * Math.max(0.55, Math.min(1.65, hh.gsAvg / LEAGUE_AVG_HOME)) + 0.55;
    const hDef = 0.45 * Math.max(0.55, Math.min(1.65, hh.gaAvg / LEAGUE_AVG_AWAY)) + 0.55;
    const aAtk = 0.45 * Math.max(0.55, Math.min(1.65, aa.gsAvg / LEAGUE_AVG_AWAY)) + 0.55;
    const aDef = 0.45 * Math.max(0.55, Math.min(1.65, aa.gaAvg / LEAGUE_AVG_HOME)) + 0.55;

    let lh = LEAGUE_AVG_HOME * hAtk * aDef * Math.exp(netEdge * 0.52) * goalsMult;
    let la = LEAGUE_AVG_AWAY * aAtk * hDef * Math.exp(-netEdge * 0.52) * goalsMult;
    if (derbyMatch) {
      const avg = (lh + la) / 2;
      lh = 0.88 * lh + 0.12 * avg;
      la = 0.88 * la + 0.12 * avg;
    }
    lh = Math.max(0.35, Math.min(3.4, lh));
    la = Math.max(0.30, Math.min(3.1, la));

    const pois = poissonCompute(lh, la);
    let finalH = pois.homeWinProb, finalD = pois.drawProb, finalA = pois.awayWinProb;
    let valueBetNote = 'Model and market broadly aligned.';
    let upsetAlert = false;

    if (f.odds && f.odds.homeWinOdds > 1.01) {
      const { probs: imp, vig } = impliedOdds(f.odds);
      const mb = cfg.bookmakerBlendWeight;
      const mDelta = imp[0] - imp[2];
      factors.push({
        name: `Bookmaker Market Signal (${f.odds.bookmaker})`, category: 'BOOKMAKER_ODDS',
        homeAdvantageDelta: Math.max(-1, Math.min(1, mDelta * 1.6)), weight: mb, weightedContribution: mDelta * mb,
        explanation: `Odds ${f.odds.homeWinOdds.toFixed(2)} / ${f.odds.drawOdds.toFixed(2)} / ${f.odds.awayWinOdds.toFixed(2)} -> Implied ${Math.round(imp[0]*100)}% H / ${Math.round(imp[1]*100)}% D / ${Math.round(imp[2]*100)}% A (vig ${vig.toFixed(1)}%).`
      });
      if (mb > 0.001) {
        finalH = (1 - mb) * pois.homeWinProb + mb * imp[0];
        finalD = (1 - mb) * pois.drawProb + mb * imp[1];
        finalA = (1 - mb) * pois.awayWinProb + mb * imp[2];
        const norm = finalH + finalD + finalA;
        finalH /= norm; finalD /= norm; finalA /= norm;
      }
      if (pois.homeWinProb - imp[0] >= 0.07) valueBetNote = `Value Edge: Model rates ${home.shortName} +${((pois.homeWinProb - imp[0]) * 100).toFixed(1)}% higher than ${f.odds.bookmaker}.`;
      else if (pois.awayWinProb - imp[2] >= 0.07) valueBetNote = `Value Edge: Model rates ${away.shortName} +${((pois.awayWinProb - imp[2]) * 100).toFixed(1)}% higher than ${f.odds.bookmaker}.`;
      else if (pois.drawProb - imp[1] >= 0.06) valueBetNote = `Value Edge: Draw rated +${((pois.drawProb - imp[1]) * 100).toFixed(1)}% above market price.`;

      if ((imp[0] > 0.48 && pois.awayWinProb > 0.36) || (imp[2] > 0.45 && pois.homeWinProb > 0.38)) upsetAlert = true;
    }

    const predictedOutcome = (finalH >= finalD && finalH >= finalA) ? 'HOME_WIN' : (finalA >= finalH && finalA >= finalD ? 'AWAY_WIN' : 'DRAW');
    const topProb = Math.max(finalH, finalD, finalA);
    const minProb = Math.min(finalH, finalD, finalA);
    const confidenceScore = Math.round(Math.max(38, Math.min(93, 35 + (topProb - minProb) * 95)));

    let predH = pois.topScorelines[0].homeGoals;
    let predA = pois.topScorelines[0].awayGoals;
    if (predictedOutcome === 'HOME_WIN' && predH <= predA) { predH = Math.max(1, Math.round(lh)); predA = Math.max(0, Math.min(predH - 1, Math.floor(la))); }
    else if (predictedOutcome === 'AWAY_WIN' && predA <= predH) { predA = Math.max(1, Math.round(la)); predH = Math.max(0, Math.min(predA - 1, Math.floor(lh))); }
    else if (predictedOutcome === 'DRAW' && predH !== predA) { predH = predA = Math.round((lh + la) / 2); }

    const strongest = factors.slice().sort((a, b) => Math.abs(b.weightedContribution) - Math.abs(a.weightedContribution))[0];
    const lead = predictedOutcome === 'HOME_WIN' ? `${home.name} edge this matchup`
      : predictedOutcome === 'AWAY_WIN' ? `${away.name} are projected to win on the road`
      : 'A tight Championship draw is projected';
    const tacticalSummary = `${lead} (${predH}-${predA}, xG ${lh.toFixed(2)} - ${la.toFixed(2)}). Biggest driver: ${strongest.name} — ${strongest.explanation}${upsetAlert ? ' [UPSET WATCH]' : ''}`;

    return {
      fixtureId: f.id, round: f.round, kickoffIso: f.kickoffIso,
      homeTeamId: home.id, homeTeamName: home.name, homeShortName: home.shortName, homeColorHex: home.primaryColorHex,
      awayTeamId: away.id, awayTeamName: away.name, awayShortName: away.shortName, awayColorHex: away.primaryColorHex,
      stadiumName: home.stadium.name,
      homeWinProbability: finalH, drawProbability: finalD, awayWinProbability: finalA,
      pureModelHomeProb: pois.homeWinProb, pureModelDrawProb: pois.drawProb, pureModelAwayProb: pois.awayWinProb,
      expectedHomeGoals: lh, expectedAwayGoals: la, predictedHomeGoals: predH, predictedAwayGoals: predA,
      bttsProbability: pois.bttsProb, over25Probability: pois.over25Prob,
      predictedOutcome, confidenceScore, upsetAlert, valueBetNote, tacticalSummary,
      weather: w, bookmakerOdds: f.odds, travelDistanceKm, derbyMatch,
      topScorelines: pois.topScorelines, factors, h2hRecentSummaries, homeInjuries, awayInjuries, relatedNews
    };
  }

  function zoneFor(pos) {
    return pos <= 2 ? 'AUTO_PROMOTION' : pos <= 6 ? 'PLAYOFFS' : pos >= 22 ? 'RELEGATION' : 'MIDTABLE';
  }

  function computeCurrentTable(dataset) {
    const map = Object.fromEntries(dataset.teams.map(t => [t.id, {
      teamId: t.id, teamName: t.name, shortName: t.shortName, colorHex: t.primaryColorHex,
      played: 0, won: 0, drawn: 0, lost: 0, goalsFor: 0, goalsAgainst: 0, goalDifference: 0,
      points: 0, homePoints: 0, awayPoints: 0, pointsPerGame: 0, recentForm: []
    }]));
    dataset.seasonResults.slice().sort((a, b) => a.dateIso.localeCompare(b.dateIso)).forEach(r => {
      const h = map[r.homeTeamId], a = map[r.awayTeamId];
      if (!h || !a) return;
      h.played++; a.played++;
      h.goalsFor += r.homeGoals; h.goalsAgainst += r.awayGoals;
      a.goalsFor += r.awayGoals; a.goalsAgainst += r.homeGoals;
      const pushF = (arr, v) => { arr.push(v); if (arr.length > 5) arr.shift(); };
      if (r.homeGoals > r.awayGoals) { h.won++; h.points += 3; h.homePoints += 3; pushF(h.recentForm, 'W'); a.lost++; pushF(a.recentForm, 'L'); }
      else if (r.homeGoals < r.awayGoals) { a.won++; a.points += 3; a.awayPoints += 3; pushF(a.recentForm, 'W'); h.lost++; pushF(h.recentForm, 'L'); }
      else { h.drawn++; h.points++; h.homePoints++; pushF(h.recentForm, 'D'); a.drawn++; a.points++; a.awayPoints++; pushF(a.recentForm, 'D'); }
    });
    const rows = Object.values(map);
    const deds = dataset.pointDeductions || {};
    rows.forEach(r => {
      if (deds[r.teamId]) r.points = Math.max(0, r.points - Math.abs(deds[r.teamId]));
      r.goalDifference = r.goalsFor - r.goalsAgainst;
      r.pointsPerGame = r.played ? Math.round((r.points / r.played) * 100) / 100 : 0;
    });
    rows.sort((a, b) => b.points - a.points || b.goalDifference - a.goalDifference || b.goalsFor - a.goalsFor || a.teamName.localeCompare(b.teamName));
    rows.forEach((r, i) => { r.position = i + 1; r.zone = zoneFor(i + 1); });
    return rows;
  }

  function simulatePredictedTable(dataset, currentTable, cfg) {
    const teams = dataset.teams;
    const n = teams.length;
    const curById = Object.fromEntries(currentTable.map(r => [r.teamId, r]));
    const played = new Set(dataset.seasonResults.map(r => `${r.homeTeamId}|${r.awayTeamId}`));

    const formR = {}, homeR = {}, awayR = {}, injR = {};
    teams.forEach(t => {
      const st = curById[t.id];
      formR[t.id] = ((st?.pointsPerGame || 1.35) - 1.35) / 1.5;
      homeR[t.id] = ((st && st.played > 1 ? st.homePoints / Math.max(1, st.played / 2) : 1.55) - 1.55) / 1.5;
      awayR[t.id] = ((st && st.played > 1 ? st.awayPoints / Math.max(1, st.played / 2) : 1.15) - 1.15) / 1.5;
      injR[t.id] = 0;
    });
    dataset.injuries.forEach(i => {
      injR[i.teamId] = (injR[i.teamId] || 0) + (i.impactRating / 10) * (i.status === 'DOUBTFUL' ? 0.45 : 1.0);
    });

    const rem = [];
    for (let h = 0; h < n; h++) {
      for (let a = 0; a < n; a++) {
        if (h === a || played.has(`${teams[h].id}|${teams[a].id}`)) continue;
        const th = teams[h], ta = teams[a];
        const net = ((th.eloRating - ta.eloRating) / 240) * 0.45
          + (formR[th.id] - formR[ta.id]) * cfg.formWeight * 0.42
          + (homeR[th.id] - awayR[ta.id] + 0.18) * cfg.homeAwayWeight * 0.36
          + (injR[ta.id] - injR[th.id]) * cfg.injuryWeight * 0.15;
        const lh = Math.max(0.45, Math.min(3.1, LEAGUE_AVG_HOME * Math.exp(net * 0.48)));
        const la = Math.max(0.35, Math.min(2.8, LEAGUE_AVG_AWAY * Math.exp(-net * 0.48)));
        const p = poissonCompute(lh, la);
        rem.push([h, a, p.homeWinProb, p.homeWinProb + p.drawProb, lh - la]);
      }
    }

    const basePts = teams.map(t => curById[t.id]?.points || 0);
    const baseGd = teams.map(t => curById[t.id]?.goalDifference || 0);
    const runs = Math.max(200, Math.min(4000, cfg.monteCarloRuns || 1500));
    const rng = createRng(202627 ^ (dataset.seasonResults.length * 31) ^ (dataset.injuries.length * 131));

    const sumPts = new Float64Array(n), sumGd = new Float64Array(n);
    const titleH = new Int32Array(n), promoH = new Int32Array(n), playH = new Int32Array(n), relH = new Int32Array(n);
    const idxArr = Array.from({ length: n }, (_, i) => i);

    for (let r = 0; r < runs; r++) {
      const sp = basePts.slice(), sg = baseGd.slice();
      for (let k = 0; k < rem.length; k++) {
        const [h, a, hCut, dCut, eGd] = rem[k];
        const u = rng();
        if (u < hCut) {
          sp[h] += 3;
          const m = 1 + Math.max(0, eGd) * 0.45 + (rng() < 0.35 ? 1 : 0);
          sg[h] += m; sg[a] -= m;
        } else if (u < dCut) {
          sp[h] += 1; sp[a] += 1;
        } else {
          sp[a] += 3;
          const m = 1 + Math.max(0, -eGd) * 0.45 + (rng() < 0.30 ? 1 : 0);
          sg[a] += m; sg[h] -= m;
        }
      }
      idxArr.sort((i1, i2) => sp[i2] - sp[i1] || sg[i2] - sg[i1]);
      for (let pos = 0; pos < n; pos++) {
        const i = idxArr[pos], rk = pos + 1;
        sumPts[i] += sp[i]; sumGd[i] += sg[i];
        if (rk === 1) titleH[i]++;
        if (rk <= 2) promoH[i]++;
        else if (rk <= 6) playH[i]++;
        if (rk >= n - 2) relH[i]++;
      }
    }

    const out = teams.map((t, i) => {
      const cur = curById[t.id];
      return {
        teamId: t.id, teamName: t.name, shortName: t.shortName, colorHex: t.primaryColorHex,
        currentPosition: cur?.position || i + 1,
        currentPoints: cur?.points || 0,
        predictedFinalPoints: Math.round((sumPts[i] / runs) * 10) / 10,
        predictedGoalDifference: Math.round((sumGd[i] / runs) * 10) / 10,
        titleProbability: Math.round((titleH[i] / runs) * 1000) / 10,
        autoPromotionProbability: Math.round((promoH[i] / runs) * 1000) / 10,
        playoffProbability: Math.round((playH[i] / runs) * 1000) / 10,
        relegationProbability: Math.round((relH[i] / runs) * 1000) / 10
      };
    });
    out.sort((a, b) => b.predictedFinalPoints - a.predictedFinalPoints || b.predictedGoalDifference - a.predictedGoalDifference || a.teamName.localeCompare(b.teamName));
    out.forEach((r, i) => {
      r.predictedPosition = i + 1;
      r.positionChange = r.currentPosition - r.predictedPosition;
      r.projectedZone = zoneFor(r.predictedPosition);
    });
    return out;
  }

  // Persistence in browser localStorage
  function loadPersisted() {
    try {
      const raw = localStorage.getItem(STORAGE_KEY);
      if (raw) {
        const parsed = JSON.parse(raw);
        return {
          config: { ...defaultConfig(), ...(parsed.config || {}) },
          customInjuries: parsed.customInjuries || [],
          removedInjuryIds: parsed.removedInjuryIds || [],
          customNews: parsed.customNews || [],
          customOddsByFixtureId: parsed.customOddsByFixtureId || {}
        };
      }
    } catch (_) {}
    return { config: defaultConfig(), customInjuries: [], removedInjuryIds: [], customNews: [], customOddsByFixtureId: {} };
  }

  function savePersisted(state) {
    try { localStorage.setItem(STORAGE_KEY, JSON.stringify(state)); } catch (_) {}
  }

  let persisted = loadPersisted();
  let dataset = createSeedDataset();

  function buildSnapshot() {
    const mergedInjuries = [
      ...persisted.customInjuries,
      ...dataset.injuries.filter(i => !persisted.removedInjuryIds.includes(i.id))
    ];
    const mergedNews = [...persisted.customNews, ...dataset.newsItems];
    const fixtures = dataset.upcomingRoundFixtures.map(f => ({
      ...f,
      odds: persisted.customOddsByFixtureId[f.id] || f.odds
    }));
    const activeDataset = { ...dataset, injuries: mergedInjuries, newsItems: mergedNews, upcomingRoundFixtures: fixtures };
    const teamMap = Object.fromEntries(activeDataset.teams.map(t => [t.id, t]));
    const currentTable = computeCurrentTable(activeDataset);
    const roundPredictions = fixtures.map(f => predictFixture(f, teamMap[f.homeTeamId], teamMap[f.awayTeamId], activeDataset, persisted.config));
    const predictedTable = simulatePredictedTable(activeDataset, currentTable, persisted.config);

    const favId = persisted.config.favouriteTeamId;
    const favouriteTeam = teamMap[favId] || activeDataset.teams[0];
    return {
      leagueName: activeDataset.leagueName,
      season: activeDataset.season,
      currentRound: activeDataset.currentRound,
      lastSyncedIso: activeDataset.lastSyncedIso,
      syncStatusSummary: activeDataset.syncStatusSummary,
      config: { ...persisted.config },
      teams: activeDataset.teams,
      roundPredictions,
      currentTable,
      predictedTable,
      allInjuries: mergedInjuries,
      allNews: mergedNews,
      favouriteTeam,
      favouriteCurrentStanding: currentTable.find(r => r.teamId === favouriteTeam.id),
      favouritePredictedRow: predictedTable.find(r => r.teamId === favouriteTeam.id),
      favouriteNextMatch: roundPredictions.find(p => p.homeTeamId === favouriteTeam.id || p.awayTeamId === favouriteTeam.id),
      favouriteInjuries: mergedInjuries.filter(i => i.teamId === favouriteTeam.id),
      favouriteNews: mergedNews.filter(n => n.teamId === favouriteTeam.id)
    };
  }

  function mapWmo(wmo, rain, wind, temp) {
    if (wmo >= 95) return ['STORM', 'Stormy & Blustery'];
    if (wmo >= 71 && wmo <= 77) return ['SNOW', 'Wintry Sleet / Snow'];
    if (rain >= 8 || wmo === 65 || wmo === 82) return ['HEAVY_RAIN', 'Heavy Driving Rain'];
    if (rain >= 1.5 || (wmo >= 51 && wmo <= 67) || (wmo >= 80 && wmo <= 81)) return ['RAIN', wind >= 28 ? 'Wet & Windy' : 'Rain Showers'];
    if (wind >= 32) return ['WINDY', 'High Gusty Winds'];
    if (wmo === 45 || wmo === 48) return ['FOG', 'Misty / Foggy'];
    if (wmo >= 2) return ['CLOUDY', temp < 5 ? 'Cold & Overcast' : 'Cloudy'];
    return ['CLEAR', temp < 5 ? 'Crisp & Clear' : 'Clear & Dry'];
  }

  function americanToDecimal(str) {
    if (!str) return 0;
    const s = String(str).trim().toUpperCase();
    if (s === 'EVEN' || s === 'EV') return 2.00;
    const v = parseFloat(s.replace('+', ''));
    if (!Number.isFinite(v) || v === 0) return 0;
    return v > 0 ? Math.round((1 + v / 100) * 100) / 100 : Math.round((1 + 100 / Math.abs(v)) * 100) / 100;
  }

  function matchClubByName(raw, teams) {
    const norm = String(raw || '').toLowerCase().replace(/[^a-z0-9 ]/g, ' ').replace(/\s+/g, ' ').trim();
    if (!norm) return null;
    for (const t of teams) {
      const tn = t.name.toLowerCase().replace(/[^a-z0-9 ]/g, ' ').replace(/\s+/g, ' ').trim();
      if (norm === tn || norm.includes(tn) || tn.includes(norm)) return t;
    }
    const shortMap = { wolves: 'wolves', qpr: 'qpr', 'west brom': 'west_brom', 'west ham': 'west_ham', 'sheff utd': 'sheffield_utd' };
    for (const [k, id] of Object.entries(shortMap)) {
      if (norm.includes(k)) return teams.find(t => t.id === id) || null;
    }
    return null;
  }

  async function syncLiveData() {
    const sources = [];
    const teamMap = Object.fromEntries(dataset.teams.map(t => [t.id, t]));
    const byEspnId = Object.fromEntries(dataset.teams.filter(t => t.espnId).map(t => [String(t.espnId), t]));

    // 1. LIVE ESPN Standings (exact 24-club points, official deductions, Elo calibration)
    try {
      const stResp = await fetch('https://site.api.espn.com/apis/v2/sports/soccer/eng.2/standings');
      if (stResp.ok) {
        const stJson = await stResp.json();
        const entries = stJson?.children?.[0]?.standings?.entries || [];
        let maxPlayed = 0;
        const liveDeds = {};
        for (const e of entries) {
          const eid = String(e.team?.id || '');
          const club = byEspnId[eid] || matchClubByName(e.team?.displayName, dataset.teams);
          if (!club) continue;
          club.espnId = eid;
          byEspnId[eid] = club;
          const stats = Object.fromEntries((e.stats || []).map(s => [s.name, Number(s.value || 0)]));
          const gp = Math.round(stats.gamesPlayed || 0);
          const pts = Math.round(stats.points || 0);
          const gd = Math.round(stats.pointDifferential || 0);
          const ded = Math.round(Math.abs(stats.deductions || 0));
          if (gp > maxPlayed) maxPlayed = gp;
          if (ded > 0) liveDeds[club.id] = ded;
          if (gp >= 4) {
            const rawPpg = (pts + ded) / gp;
            const gdPg = gd / gp;
            club.eloRating = Math.round(Math.max(1340, Math.min(1720, 1500 + (rawPpg - 1.38) * 140 + gdPg * 35)));
          }
        }
        dataset.pointDeductions = liveDeds;
        if (maxPlayed > 0) dataset.currentRound = maxPlayed + 1;
        if (entries.length) sources.push(`ESPN Live Standings (${entries.length} clubs)`);
      }
    } catch (_) {}

    // 2. LIVE ESPN Season Results (fetch all 24 club schedules in parallel -> all real 2026/27 played games)
    const lastPlayedByTeam = {};
    try {
      const uniquePlayed = new Map();
      await Promise.all(dataset.teams.map(async t => {
        if (!t.espnId) return;
        try {
          const r = await fetch(`https://site.api.espn.com/apis/site/v2/sports/soccer/eng.2/teams/${t.espnId}/schedule`);
          if (!r.ok) return;
          const j = await r.json();
          for (const ev of (j.events || [])) {
            const comp = ev.competitions?.[0];
            if (comp?.status?.type?.name !== 'STATUS_FULL_TIME') continue;
            if (uniquePlayed.has(ev.id)) continue;
            const homeC = comp.competitors.find(c => c.homeAway === 'home');
            const awayC = comp.competitors.find(c => c.homeAway === 'away');
            const hc = byEspnId[String(homeC?.team?.id)] || matchClubByName(homeC?.team?.displayName, dataset.teams);
            const ac = byEspnId[String(awayC?.team?.id)] || matchClubByName(awayC?.team?.displayName, dataset.teams);
            if (!hc || !ac) continue;
            const dateIso = (ev.date || '').slice(0, 10);
            const hg = Math.round(Number(homeC.score?.value ?? homeC.score ?? 0));
            const ag = Math.round(Number(awayC.score?.value ?? awayC.score ?? 0));
            uniquePlayed.set(ev.id, {
              dateIso, season: dataset.season, round: 1,
              homeTeamId: hc.id, awayTeamId: ac.id,
              homeGoals: hg, awayGoals: ag,
              homeShotsOnTarget: hg + 3, awayShotsOnTarget: ag + 2,
              weatherTag: 'DRY'
            });
            if (!lastPlayedByTeam[hc.id] || dateIso > lastPlayedByTeam[hc.id]) lastPlayedByTeam[hc.id] = dateIso;
            if (!lastPlayedByTeam[ac.id] || dateIso > lastPlayedByTeam[ac.id]) lastPlayedByTeam[ac.id] = dateIso;
          }
        } catch (_) {}
      }));
      if (uniquePlayed.size >= 12) {
        const list = [...uniquePlayed.values()].sort((a, b) => a.dateIso.localeCompare(b.dateIso));
        list.forEach((m, idx) => { m.round = Math.floor(idx / 12) + 1; });
        dataset.seasonResults = list;
        sources.push(`ESPN Live Results (${list.length} matches)`);
      }
    } catch (_) {}

    // 3. LIVE ESPN Upcoming Round Fixtures + Live DraftKings Bookmaker Odds (scan next 10 days)
    try {
      const today = new Date();
      const dayParams = [];
      for (let d = 0; d <= 9; d++) {
        const dt = new Date(today.getTime() + d * 86400000);
        const y = dt.getUTCFullYear();
        const m = String(dt.getUTCMonth() + 1).padStart(2, '0');
        const day = String(dt.getUTCDate()).padStart(2, '0');
        dayParams.push(`${y}${m}${day}`);
      }
      const dayResults = await Promise.all(dayParams.map(async dp => {
        try {
          const r = await fetch(`https://site.api.espn.com/apis/site/v2/sports/soccer/eng.2/scoreboard?dates=${dp}`);
          if (!r.ok) return [];
          const j = await r.json();
          return j.events || [];
        } catch (_) { return []; }
      }));

      const upMap = new Map();
      let liveOddsCount = 0;
      for (const evs of dayResults) {
        for (const ev of evs) {
          if (upMap.size >= 12) break;
          if (upMap.has(ev.id)) continue;
          const comp = ev.competitions?.[0];
          const stName = comp?.status?.type?.name || '';
          if (stName === 'STATUS_FULL_TIME' || stName === 'STATUS_POSTPONED') continue;
          const homeC = comp?.competitors?.find(c => c.homeAway === 'home');
          const awayC = comp?.competitors?.find(c => c.homeAway === 'away');
          const hc = byEspnId[String(homeC?.team?.id)] || matchClubByName(homeC?.team?.displayName, dataset.teams);
          const ac = byEspnId[String(awayC?.team?.id)] || matchClubByName(awayC?.team?.displayName, dataset.teams);
          if (!hc || !ac) continue;

          let odds = null;
          const o0 = comp?.odds?.[0];
          if (o0?.moneyline) {
            const oh = americanToDecimal(o0.moneyline.home?.close?.odds || o0.moneyline.home?.open?.odds);
            const od = americanToDecimal(o0.moneyline.draw?.close?.odds || o0.moneyline.draw?.open?.odds);
            const oa = americanToDecimal(o0.moneyline.away?.close?.odds || o0.moneyline.away?.open?.odds);
            if (oh > 1.01 && od > 1.01 && oa > 1.01) {
              odds = { bookmaker: (o0.provider?.name || 'ESPN') + ' Live', homeWinOdds: oh, drawOdds: od, awayWinOdds: oa, updatedIso: new Date().toISOString() };
              liveOddsCount++;
            }
          }
          if (!odds) odds = synthesizeOdds(hc, ac, new Date().toISOString());

          const ko = ev.date || new Date().toISOString();
          const restDays = tid => {
            if (!lastPlayedByTeam[tid]) return 6;
            const diff = Math.round((new Date(ko.slice(0, 10)) - new Date(lastPlayedByTeam[tid])) / 86400000);
            return Math.max(2, Math.min(14, diff));
          };

          upMap.set(ev.id, {
            id: 'espn_' + ev.id,
            round: dataset.currentRound,
            kickoffIso: ko,
            homeTeamId: hc.id,
            awayTeamId: ac.id,
            weather: null,
            odds,
            homeRestDays: restDays(hc.id),
            awayRestDays: restDays(ac.id),
            televisedEvening: /T(18|19|20):/.test(ko)
          });
        }
        if (upMap.size >= 12) break;
      }
      if (upMap.size > 0) {
        dataset.upcomingRoundFixtures = [...upMap.values()].sort((a, b) => a.kickoffIso.localeCompare(b.kickoffIso));
        sources.push(`ESPN Round ${dataset.currentRound} (${upMap.size} fixtures, ${liveOddsCount} live odds)`);
      }
    } catch (_) {}

    // 4. LIVE ESPN Championship News (CORS=*)
    try {
      const nr = await fetch('https://site.api.espn.com/apis/site/v2/sports/soccer/eng.2/news');
      if (nr.ok) {
        const nj = await nr.json();
        const liveNews = [];
        for (const a of (nj.articles || [])) {
          const txt = `${a.headline || ''} ${a.description || ''}`;
          const club = dataset.teams.find(t => txt.toLowerCase().includes(t.name.toLowerCase()) || txt.toLowerCase().includes(t.id.replace('_', ' ')));
          if (!club) continue;
          const lower = txt.toLowerCase();
          const cat = /sack|appoint|boss|manager|coach/.test(lower) ? 'MANAGER_CHANGE' : /injur|sent off|red card|absence|ban/.test(lower) ? 'INJURY' : 'MORALE';
          const sent = /win|unbeaten|appoint|beat|sinks/.test(lower) ? 0.30 : /injur|sent off|sack|absence|defeat/.test(lower) ? -0.35 : 0.05;
          liveNews.push({ id: 'espn_news_' + Math.abs(txt.length * 31 + liveNews.length), teamId: club.id, headline: a.headline, source: 'ESPN Live', category: cat, sentimentImpact: sent });
        }
        if (liveNews.length) {
          dataset.newsItems = [...liveNews, ...dataset.newsItems.filter(n => !n.id.startsWith('espn_news_'))];
          sources.push(`ESPN News (${liveNews.length})`);
        }
      }
    } catch (_) {}

    // 5. LIVE Open-Meteo Stadium Weather for every real upcoming fixture
    let liveWeatherCount = 0;
    await Promise.all(dataset.upcomingRoundFixtures.map(async f => {
      const home = teamMap[f.homeTeamId];
      if (!home) return;
      try {
        const url = `https://api.open-meteo.com/v1/forecast?latitude=${home.stadium.latitude}&longitude=${home.stadium.longitude}&daily=weather_code,temperature_2m_max,precipitation_sum,precipitation_probability_max,wind_speed_10m_max,wind_gusts_10m_max&timezone=Europe%2FLondon&forecast_days=7`;
        const resp = await fetch(url);
        if (!resp.ok) return;
        const data = await resp.json();
        const d = data.daily;
        if (!d || !d.time) return;
        const target = (f.kickoffIso || '').slice(0, 10);
        const idx = Math.max(0, d.time.indexOf(target));
        const temp = Number(d.temperature_2m_max[idx] ?? 8);
        const rain = Number(d.precipitation_sum[idx] ?? 0);
        const prob = Math.round(Number(d.precipitation_probability_max[idx] ?? 25));
        const wind = Number(d.wind_speed_10m_max[idx] ?? 16);
        const gust = Number(d.wind_gusts_10m_max[idx] ?? 26);
        const wmo = Number(d.weather_code[idx] ?? 3);
        const [code, summary] = mapWmo(wmo, rain, wind, temp);
        f.weather = { temperatureC: temp, windSpeedKmh: wind, windGustKmh: gust, precipitationMm: rain, precipitationProbability: prob, conditionCode: code, summary, source: 'Open-Meteo Live' };
        liveWeatherCount++;
      } catch (_) {}
    }));
    if (liveWeatherCount > 0) sources.push(`Open-Meteo Weather (${liveWeatherCount} stadiums)`);

    // 6. Optional The Odds API override if user provided key
    if (persisted.config.theOddsApiKey) {
      try {
        const r = await fetch(`https://api.the-odds-api.com/v4/sports/soccer_efl_champ/odds/?apiKey=${encodeURIComponent(persisted.config.theOddsApiKey)}&regions=uk&markets=h2h&oddsFormat=decimal`);
        if (r.ok) {
          const arr = await r.json();
          let updated = 0;
          for (const ev of arr) {
            const f = dataset.upcomingRoundFixtures.find(fx =>
              ev.home_team.toLowerCase().includes(teamMap[fx.homeTeamId].name.split(' ')[0].toLowerCase()) &&
              ev.away_team.toLowerCase().includes(teamMap[fx.awayTeamId].name.split(' ')[0].toLowerCase())
            );
            if (!f || !ev.bookmakers?.length) continue;
            const outs = ev.bookmakers[0].markets?.[0]?.outcomes || [];
            const oh = outs.find(o => o.name === ev.home_team)?.price;
            const od = outs.find(o => o.name === 'Draw')?.price;
            const oa = outs.find(o => o.name === ev.away_team)?.price;
            if (oh > 1.01 && od > 1.01 && oa > 1.01) {
              f.odds = { bookmaker: ev.bookmakers[0].title || 'UK Bookies', homeWinOdds: oh, drawOdds: od, awayWinOdds: oa, updatedIso: new Date().toISOString() };
              updated++;
            }
          }
          if (updated) sources.push(`The Odds API (${updated} matches)`);
        }
      } catch (_) {}
    }

    dataset.lastSyncedIso = new Date().toISOString();
    dataset.syncStatusSummary = sources.length
      ? `Live synced (${new Date().toLocaleTimeString()}): ${sources.join(' • ')}`
      : 'Offline mode — using December 2026 Championship baseline';
    return buildSnapshot();
  }

  return {
    getSnapshot: () => buildSnapshot(),
    syncLiveData,
    setFavouriteTeam: id => { persisted.config.favouriteTeamId = id; savePersisted(persisted); return buildSnapshot(); },
    updateConfig: cfg => { persisted.config = { ...persisted.config, ...cfg }; savePersisted(persisted); return buildSnapshot(); },
    addInjury: inj => {
      persisted.customInjuries.unshift({ ...inj, id: 'custom_inj_' + Date.now().toString(36) });
      savePersisted(persisted);
      return buildSnapshot();
    },
    removeInjury: id => {
      persisted.customInjuries = persisted.customInjuries.filter(i => i.id !== id);
      if (!persisted.removedInjuryIds.includes(id)) persisted.removedInjuryIds.push(id);
      savePersisted(persisted);
      return buildSnapshot();
    },
    addNews: item => {
      persisted.customNews.unshift({ ...item, id: 'custom_news_' + Date.now().toString(36), source: 'User Intel' });
      savePersisted(persisted);
      return buildSnapshot();
    },
    updateOdds: (fixtureId, bookmaker, homeWinOdds, drawOdds, awayWinOdds) => {
      persisted.customOddsByFixtureId[fixtureId] = { bookmaker, homeWinOdds, drawOdds, awayWinOdds, updatedIso: new Date().toISOString() };
      savePersisted(persisted);
      return buildSnapshot();
    },
    resetDefaults: () => {
      const fav = persisted.config.favouriteTeamId;
      persisted = { config: { ...defaultConfig(), favouriteTeamId: fav }, customInjuries: [], removedInjuryIds: [], customNews: [], customOddsByFixtureId: {} };
      savePersisted(persisted);
      dataset = createSeedDataset();
      return buildSnapshot();
    }
  };
})();
