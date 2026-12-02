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
    const mk = (id, name, shortName, primaryColorHex, secondaryColorHex, stadium,
                managerName, managerMatchesInCharge, caretakerOrUnderPressure, eloRating,
                possessionStyle, wetWeatherAffinity, windResilience, setPieceStrength,
                squadDepth, seasonStatus, rivalTeamIds) => ({
      id, name, shortName, primaryColorHex, secondaryColorHex, stadium,
      managerName, managerMatchesInCharge, caretakerOrUnderPressure, eloRating,
      possessionStyle, wetWeatherAffinity, windResilience, setPieceStrength,
      squadDepth, seasonStatus, rivalTeamIds
    });
    const st = (name, city, latitude, longitude, capacity, weatherExposure, pitchQuality, altitudeMeters) => ({
      name, city, latitude, longitude, capacity, weatherExposure, pitchQuality, altitudeMeters
    });
    return [
      mk('birmingham', 'Birmingham City', 'BIR', '#1D4ED8', '#FFFFFF', st("St Andrew's", 'Birmingham', 52.4757, -1.8682, 29409, 0.58, 0.80, 118), 'Chris Davies', 54, false, 1555, 0.66, 0.60, 0.62, 0.66, 0.72, 'ESTABLISHED', ['west_brom', 'wolves']),
      mk('blackburn', 'Blackburn Rovers', 'BLA', '#0284C7', '#FFFFFF', st('Ewood Park', 'Blackburn', 53.7286, -2.4892, 31367, 0.74, 0.72, 114), 'John Eustace', 62, false, 1495, 0.50, 0.74, 0.72, 0.68, 0.58, 'ESTABLISHED', ['burnley', 'preston', 'bolton']),
      mk('bolton', 'Bolton Wanderers', 'BOL', '#1E3A8A', '#F8FAFC', st('Toughsheet Community Stadium', 'Bolton', 53.5806, -2.5356, 28723, 0.76, 0.76, 128), 'Ian Evatt', 38, false, 1465, 0.64, 0.66, 0.60, 0.58, 0.56, 'PROMOTED_L1', ['blackburn', 'preston', 'burnley']),
      mk('bristol_city', 'Bristol City', 'BRI', '#DC2626', '#FFFFFF', st('Ashton Gate', 'Bristol', 51.4400, -2.6203, 26462, 0.60, 0.82, 22), 'Liam Manning', 71, false, 1505, 0.61, 0.60, 0.58, 0.62, 0.62, 'ESTABLISHED', ['cardiff']),
      mk('burnley', 'Burnley', 'BUR', '#7F1D1D', '#38BDF8', st('Turf Moor', 'Burnley', 53.7890, -2.2302, 21990, 0.88, 0.78, 138), 'Scott Parker', 58, false, 1595, 0.68, 0.76, 0.74, 0.72, 0.82, 'RELEGATED_PL', ['blackburn', 'preston', 'bolton']),
      mk('cardiff', 'Cardiff City', 'CAR', '#2563EB', '#FFFFFF', st('Cardiff City Stadium', 'Cardiff', 51.4728, -3.2031, 33280, 0.70, 0.74, 18), 'Omer Riza', 4, false, 1460, 0.48, 0.72, 0.70, 0.70, 0.58, 'ESTABLISHED', ['swansea', 'bristol_city']),
      mk('charlton', 'Charlton Athletic', 'CHA', '#B91C1C', '#FFFFFF', st('The Valley', 'London', 51.4865, 0.0365, 27111, 0.54, 0.75, 16), 'Nathan Jones', 49, false, 1455, 0.44, 0.74, 0.76, 0.74, 0.54, 'PROMOTED_L1', ['millwall', 'qpr', 'west_ham']),
      mk('derby', 'Derby County', 'DER', '#111827', '#FFFFFF', st('Pride Park Stadium', 'Derby', 52.9150, -1.4472, 33597, 0.62, 0.80, 52), 'Paul Warne', 66, false, 1485, 0.46, 0.74, 0.75, 0.76, 0.60, 'ESTABLISHED', ['sheffield_utd']),
      mk('lincoln', 'Lincoln City', 'LIN', '#E11D48', '#FFFFFF', st('Sincil Bank', 'Lincoln', 53.2183, -0.5408, 11400, 0.78, 0.70, 12), 'Michael Skubala', 52, false, 1425, 0.47, 0.76, 0.76, 0.78, 0.48, 'PROMOTED_L1', ['derby']),
      mk('middlesbrough', 'Middlesbrough', 'MID', '#EF4444', '#FFFFFF', st('Riverside Stadium', 'Middlesbrough', 54.5783, -1.2169, 34742, 0.86, 0.82, 10), 'Michael Carrick', 112, false, 1565, 0.73, 0.64, 0.62, 0.64, 0.74, 'ESTABLISHED', ['sheffield_utd']),
      mk('millwall', 'Millwall', 'MIL', '#1E40AF', '#FFFFFF', st('The Den', 'London', 51.4859, -0.0509, 20146, 0.66, 0.70, 8), 'Neil Harris', 56, false, 1490, 0.36, 0.84, 0.86, 0.86, 0.56, 'ESTABLISHED', ['west_ham', 'charlton', 'qpr']),
      mk('norwich', 'Norwich City', 'NOR', '#16A34A', '#FACC15', st('Carrow Road', 'Norwich', 52.6222, 1.3092, 27359, 0.68, 0.84, 12), 'Johannes Hoff Thorup', 51, false, 1535, 0.74, 0.55, 0.54, 0.60, 0.68, 'ESTABLISHED', []),
      mk('portsmouth', 'Portsmouth', 'POR', '#1D4ED8', '#FFFFFF', st('Fratton Park', 'Portsmouth', 50.7964, -1.0639, 21100, 0.78, 0.72, 6), 'John Mousinho', 88, false, 1468, 0.54, 0.72, 0.74, 0.68, 0.56, 'ESTABLISHED', ['southampton']),
      mk('preston', 'Preston North End', 'PNE', '#0F172A', '#FFFFFF', st('Deepdale', 'Preston', 53.7722, -2.6881, 23408, 0.76, 0.74, 42), 'Paul Heckingbottom', 46, false, 1480, 0.45, 0.78, 0.78, 0.76, 0.58, 'ESTABLISHED', ['blackburn', 'burnley', 'bolton']),
      mk('qpr', 'Queens Park Rangers', 'QPR', '#2563EB', '#FFFFFF', st('Loftus Road', 'London', 51.5093, -0.2321, 18439, 0.52, 0.74, 14), 'Marti Cifuentes', 64, true, 1462, 0.60, 0.58, 0.56, 0.62, 0.56, 'ESTABLISHED', ['millwall', 'charlton', 'west_ham']),
      mk('sheffield_utd', 'Sheffield United', 'SHU', '#DC2626', '#111827', st('Bramall Lane', 'Sheffield', 53.3703, -1.4708, 32050, 0.72, 0.80, 74), 'Chris Wilder', 82, false, 1585, 0.60, 0.76, 0.78, 0.78, 0.80, 'ESTABLISHED', ['derby', 'middlesbrough']),
      mk('southampton', 'Southampton', 'SOU', '#E11D48', '#FFFFFF', st("St Mary's Stadium", 'Southampton', 50.9058, -1.3911, 32384, 0.68, 0.88, 9), 'Will Still', 24, false, 1605, 0.78, 0.56, 0.55, 0.64, 0.84, 'RELEGATED_PL', ['portsmouth']),
      mk('stoke', 'Stoke City', 'STK', '#DC2626', '#FFFFFF', st('bet365 Stadium', 'Stoke-on-Trent', 52.9884, -2.1754, 30089, 0.94, 0.74, 145), 'Narcis Pelach', 3, false, 1478, 0.48, 0.88, 0.92, 0.82, 0.62, 'ESTABLISHED', ['wolves', 'west_brom']),
      mk('swansea', 'Swansea City', 'SWA', '#334155', '#FFFFFF', st('Swansea.com Stadium', 'Swansea', 51.6428, -3.9347, 20750, 0.80, 0.84, 15), 'Luke Williams', 59, false, 1492, 0.76, 0.60, 0.56, 0.55, 0.58, 'ESTABLISHED', ['cardiff']),
      mk('watford', 'Watford', 'WAT', '#EAB308', '#111827', st('Vicarage Road', 'Watford', 51.6498, -0.4015, 22200, 0.54, 0.80, 62), 'Tom Cleverley', 44, true, 1500, 0.58, 0.62, 0.60, 0.65, 0.64, 'ESTABLISHED', ['qpr']),
      mk('west_brom', 'West Bromwich Albion', 'WBA', '#1E3A8A', '#FFFFFF', st('The Hawthorns', 'West Bromwich', 52.5090, -1.9639, 26850, 0.76, 0.80, 168), 'Carlos Corberan', 95, false, 1560, 0.62, 0.74, 0.74, 0.76, 0.72, 'ESTABLISHED', ['wolves', 'birmingham', 'stoke']),
      mk('west_ham', 'West Ham United', 'WHU', '#7C2D12', '#38BDF8', st('London Stadium', 'London', 51.5387, -0.0166, 62500, 0.72, 0.90, 11), 'Graham Potter', 18, false, 1625, 0.70, 0.64, 0.64, 0.78, 0.88, 'RELEGATED_PL', ['millwall', 'charlton', 'qpr']),
      mk('wolves', 'Wolverhampton Wanderers', 'WOL', '#F59E0B', '#111827', st('Molineux Stadium', 'Wolverhampton', 52.5903, -2.1304, 31750, 0.70, 0.86, 146), 'Vitor Pereira', 28, false, 1610, 0.69, 0.66, 0.66, 0.72, 0.86, 'RELEGATED_PL', ['west_brom', 'birmingham', 'stoke']),
      mk('wrexham', 'Wrexham', 'WRE', '#E11D48', '#FFFFFF', st('Racecourse Ground', 'Wrexham', 53.0520, -3.0038, 10771, 0.74, 0.76, 86), 'Phil Parkinson', 140, false, 1515, 0.48, 0.82, 0.82, 0.84, 0.68, 'ESTABLISHED', ['cardiff', 'swansea'])
    ];
  }

  function buildRound19Fixtures(teams) {
    const byId = Object.fromEntries(teams.map(t => [t.id, t]));
    const pairs = [
      ['west_ham', 'millwall', '2026-12-05T12:30:00Z', true],
      ['birmingham', 'west_brom', '2026-12-05T15:00:00Z', false],
      ['burnley', 'blackburn', '2026-12-05T15:00:00Z', false],
      ['stoke', 'southampton', '2026-12-05T15:00:00Z', false],
      ['sheffield_utd', 'middlesbrough', '2026-12-05T15:00:00Z', false],
      ['wolves', 'norwich', '2026-12-05T15:00:00Z', false],
      ['cardiff', 'swansea', '2026-12-05T15:00:00Z', false],
      ['portsmouth', 'wrexham', '2026-12-05T15:00:00Z', false],
      ['derby', 'bristol_city', '2026-12-05T15:00:00Z', false],
      ['preston', 'watford', '2026-12-05T15:00:00Z', false],
      ['qpr', 'charlton', '2026-12-05T17:30:00Z', true],
      ['bolton', 'lincoln', '2026-12-06T14:00:00Z', true]
    ];
    const weathers = [
      { temperatureC: 8.5, windSpeedKmh: 18, windGustKmh: 29, precipitationMm: 1.2, precipitationProbability: 40, conditionCode: 'CLOUDY', summary: 'Breezy & Overcast', source: 'Baseline Forecast' },
      { temperatureC: 6.2, windSpeedKmh: 24, windGustKmh: 38, precipitationMm: 5.4, precipitationProbability: 78, conditionCode: 'RAIN', summary: 'Driving Rain', source: 'Baseline Forecast' },
      { temperatureC: 4.8, windSpeedKmh: 34, windGustKmh: 52, precipitationMm: 8.6, precipitationProbability: 90, conditionCode: 'HEAVY_RAIN', summary: 'Wet & Gusty Pennines', source: 'Baseline Forecast' },
      { temperatureC: 4.1, windSpeedKmh: 39, windGustKmh: 58, precipitationMm: 7.8, precipitationProbability: 88, conditionCode: 'WINDY', summary: 'Cold Rainy & Gusty', source: 'Baseline Forecast' },
      { temperatureC: 5.4, windSpeedKmh: 21, windGustKmh: 33, precipitationMm: 2.5, precipitationProbability: 55, conditionCode: 'RAIN', summary: 'Light Showers', source: 'Baseline Forecast' },
      { temperatureC: 6.8, windSpeedKmh: 16, windGustKmh: 25, precipitationMm: 0.4, precipitationProbability: 20, conditionCode: 'CLOUDY', summary: 'Cool & Calm', source: 'Baseline Forecast' },
      { temperatureC: 7.9, windSpeedKmh: 28, windGustKmh: 44, precipitationMm: 6.2, precipitationProbability: 82, conditionCode: 'RAIN', summary: 'Coastal Rain & Wind', source: 'Baseline Forecast' },
      { temperatureC: 9.4, windSpeedKmh: 31, windGustKmh: 46, precipitationMm: 3.8, precipitationProbability: 65, conditionCode: 'WINDY', summary: 'Solent Sea Gusts', source: 'Baseline Forecast' },
      { temperatureC: 6.0, windSpeedKmh: 14, windGustKmh: 22, precipitationMm: 0.0, precipitationProbability: 15, conditionCode: 'CLEAR', summary: 'Crisp & Clear', source: 'Baseline Forecast' },
      { temperatureC: 5.2, windSpeedKmh: 26, windGustKmh: 41, precipitationMm: 4.9, precipitationProbability: 75, conditionCode: 'RAIN', summary: 'Steady Lancashire Rain', source: 'Baseline Forecast' },
      { temperatureC: 7.4, windSpeedKmh: 15, windGustKmh: 24, precipitationMm: 0.8, precipitationProbability: 30, conditionCode: 'CLOUDY', summary: 'Mild Evening', source: 'Baseline Forecast' },
      { temperatureC: 4.6, windSpeedKmh: 22, windGustKmh: 35, precipitationMm: 3.1, precipitationProbability: 62, conditionCode: 'RAIN', summary: 'Chilly Showers', source: 'Baseline Forecast' }
    ];
    return pairs.map((p, i) => ({
      id: `r19_${p[0]}_${p[1]}`,
      round: 19,
      kickoffIso: p[2],
      homeTeamId: p[0],
      awayTeamId: p[1],
      weather: weathers[i],
      odds: synthesizeOdds(byId[p[0]], byId[p[1]], '2026-12-02T09:00:00Z'),
      homeRestDays: i % 3 === 0 ? 7 : 4,
      awayRestDays: i % 4 === 1 ? 3 : 5,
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
      syncStatusSummary: 'Pure HTML/Wi-Fi Edition ready — tap Sync Live Feeds for real-time Open-Meteo stadium weather & Championship feeds',
      teams,
      seasonResults,
      historicalH2hResults,
      upcomingRoundFixtures,
      injuries: [
        { id: 'inj_1', teamId: 'southampton', playerName: 'Adam Armstrong', position: 'FWD', status: 'OUT', impactRating: 8, reason: 'Hamstring strain' },
        { id: 'inj_2', teamId: 'southampton', playerName: 'Taylor Harwood-Bellis', position: 'DEF', status: 'DOUBTFUL', impactRating: 7, reason: 'Ankle knock' },
        { id: 'inj_3', teamId: 'west_brom', playerName: 'Josh Maja', position: 'FWD', status: 'OUT', impactRating: 8, reason: 'Calf injury' },
        { id: 'inj_4', teamId: 'middlesbrough', playerName: 'Hayden Hackney', position: 'MID', status: 'SUSPENDED', impactRating: 8, reason: '5th yellow card' },
        { id: 'inj_5', teamId: 'blackburn', playerName: 'Sondre Tronstad', position: 'MID', status: 'OUT', impactRating: 7, reason: 'Groin tear' },
        { id: 'inj_6', teamId: 'norwich', playerName: 'Josh Sargent', position: 'FWD', status: 'DOUBTFUL', impactRating: 9, reason: 'Knee soreness' },
        { id: 'inj_7', teamId: 'qpr', playerName: 'Ilias Chair', position: 'MID', status: 'OUT', impactRating: 8, reason: 'Back spasm' },
        { id: 'inj_8', teamId: 'west_ham', playerName: 'Jarrod Bowen', position: 'FWD', status: 'DOUBTFUL', impactRating: 9, reason: 'Tight quad' },
        { id: 'inj_9', teamId: 'swansea', playerName: 'Matt Grimes', position: 'MID', status: 'OUT', impactRating: 8, reason: 'Illness' },
        { id: 'inj_10', teamId: 'birmingham', playerName: 'Jay Stansfield', position: 'FWD', status: 'DOUBTFUL', impactRating: 8, reason: 'Dead leg' }
      ],
      newsItems: [
        { id: 'news_1', teamId: 'stoke', headline: 'New Stoke boss sparks training-ground intensity ahead of Saints test', source: 'Championship Intel', category: 'MANAGER_CHANGE', sentimentImpact: 0.55 },
        { id: 'news_2', teamId: 'cardiff', headline: 'Cardiff City rally behind newly appointed boss ahead of South Wales derby', source: 'Championship Intel', category: 'MANAGER_CHANGE', sentimentImpact: 0.48 },
        { id: 'news_3', teamId: 'qpr', headline: 'Pressure mounts at Loftus Road after winless away spell', source: 'Championship Intel', category: 'MORALE', sentimentImpact: -0.42 },
        { id: 'news_4', teamId: 'wrexham', headline: 'Wrexham announce fresh winter squad investment & buoyant camp', source: 'Championship Intel', category: 'MORALE', sentimentImpact: 0.35 },
        { id: 'news_5', teamId: 'watford', headline: 'Watford board hold routine review amid inconsistent away run', source: 'Championship Intel', category: 'MANAGER_CHANGE', sentimentImpact: -0.35 }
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
    rows.forEach(r => {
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

  async function syncLiveData() {
    const sources = [];
    const teamMap = Object.fromEntries(dataset.teams.map(t => [t.id, t]));

    // 1. Live Open-Meteo stadium weather (CORS-enabled natively in all browsers!)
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

    // 2. If running via local Wi-Fi Python server, use its built-in CORS-free /proxy for BBC/Sky RSS & football-data.co.uk
    if (location.protocol.startsWith('http')) {
      try {
        const rssResp = await fetch('/api/proxy-rss');
        if (rssResp.ok) {
          const items = await rssResp.json();
          if (Array.isArray(items) && items.length) {
            const matched = [];
            for (const it of items) {
              const lower = (it.title + ' ' + (it.desc || '')).toLowerCase();
              const club = dataset.teams.find(t => lower.includes(t.name.toLowerCase()) || lower.includes(t.id.replace('_', ' ')));
              if (!club) continue;
              const isMgr = /sack|appoint|new manager|new boss|head coach|caretaker|departs/.test(lower);
              const isInj = /injury|injured|ruled out|hamstring|knee|suspended|ban/.test(lower);
              const cat = isMgr ? 'MANAGER_CHANGE' : isInj ? 'INJURY' : 'MORALE';
              const sent = /appoint|boost|returns|fit|confident|unbeaten/.test(lower) ? 0.35 : /sack|crisis|slump|ruled out|blow|pressure/.test(lower) ? -0.35 : 0.05;
              matched.push({ id: 'rss_' + Math.random().toString(36).slice(2, 9), teamId: club.id, headline: it.title, source: it.source || 'BBC/Sky RSS', category: cat, sentimentImpact: sent });
            }
            if (matched.length) {
              dataset.newsItems = [...matched, ...dataset.newsItems.filter(n => !n.id.startsWith('rss_'))];
              sources.push(`BBC/Sky RSS (${matched.length} headlines)`);
            }
          }
        }
      } catch (_) {}
    }

    // 3. Optional The Odds API (CORS-enabled directly from browser when user provides key)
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
      ? `Live synced: ${sources.join(' • ')}`
      : 'Offline / Baseline mode — live feeds unreachable; running full 2026/27 Championship dataset';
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
