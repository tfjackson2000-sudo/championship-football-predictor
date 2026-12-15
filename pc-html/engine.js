/**
 * Pure JavaScript mirror of the :core Java EFL Championship 17-factor prediction engine.
 * - Expanded 2026/27 Playoffs: 1st–2nd Auto Promotion, 3rd–8th Playoffs, 22nd–24th Relegation
 * - Multi-Horizon Predicted Tables: Current, After Next Round, End of Every Month (Dec–Apr), Final Table (May)
 * - 100% Automatic Live Intelligence: live_intel.json (BBC/ESPN injuries, cleared appeals, managers, 336 future fixtures)
 *   + live ESPN API + live Open-Meteo stadium weather
 * - 17 Individually Toggleable Factors in Settings
 */
const ChampionshipEngine = (() => {
  const LEAGUE_AVG_HOME = 1.44;
  const LEAGUE_AVG_AWAY = 1.12;
  const RHO = -0.065;
  const STORAGE_KEY = 'efl_championship_predictor_state_v2';

  const FACTOR_DEFS = [
    { key: 'enableEloPower', label: 'Club Power Rating (Elo & Squad Strength)', group: 'Core Football', desc: 'Overall club Elo calibrated from live 2026/27 points & goal difference.' },
    { key: 'enableRecentForm', label: 'Recent Form Trajectory (Last 8 Games)', group: 'Core Football', desc: 'Exponentially time-decayed points & goal difference over recent matches.' },
    { key: 'enableHomeAwaySplits', label: 'Home Fortress vs Away Form Splits', group: 'Core Football', desc: 'Separate home ground dominance vs away-day travel results.' },
    { key: 'enableHeadToHead', label: 'Recent Head-to-Head & Bogey Teams', group: 'Core Football', desc: 'Recent direct meetings between the exact two clubs.' },
    { key: 'enableXgFinishing', label: 'Shot Quality, xG & Finishing Regression', group: 'Core Football', desc: 'Shots-on-target differential & over/under-performing finishing mean reversion.' },
    { key: 'enableInjuries', label: 'Automatic Injuries & Suspensions', group: 'Live Squad & Dugout', desc: 'Live BBC Sport & ESPN injury lay-offs, bans, and automatically cleared appeals.' },
    { key: 'enableManagerBounce', label: 'Manager Changes & New-Manager Bounce', group: 'Live Squad & Dugout', desc: 'Quantified honeymoon bounce (games 1–6) and sack/interim turbulence.' },
    { key: 'enableClubNews', label: 'Live Breaking Club News & Morale', group: 'Live Squad & Dugout', desc: 'Live sentiment extracted automatically from BBC & ESPN club headlines.' },
    { key: 'enableWeatherClimate', label: 'Live Stadium Weather & Team Climate Fit', group: 'Conditions & Venue', desc: 'Open-Meteo rain, wind gusts & temperature matched against each team’s style.' },
    { key: 'enableStadiumPitch', label: 'Stadium Exposure, Altitude & Pitch Surface', group: 'Conditions & Venue', desc: 'Exposed grounds (bet365, Turf Moor, Riverside) and hybrid pitch speed.' },
    { key: 'enableTravelFatigue', label: 'Away Travel Distance Fatigue (km)', group: 'Schedule & Tactical Edge', desc: 'Haversine journey distance across England & Wales penalising long away trips.' },
    { key: 'enableRestCongestion', label: 'Fixture Congestion & Rest Days', group: 'Schedule & Tactical Edge', desc: 'Exact days of recovery since last match weighted by squad depth.' },
    { key: 'enableDerbyIntensity', label: 'Local Derby & Rivalry Intensity', group: 'Schedule & Tactical Edge', desc: 'Compresses talent gaps and boosts home cauldron roar in fierce rivalries.' },
    { key: 'enableSetPiecesDiscipline', label: 'Set-Piece Threat & Discipline Risk', group: 'Schedule & Tactical Edge', desc: 'Aerial/set-piece conversion edge in tight Championship battles.' },
    { key: 'enableStakesPressure', label: 'Table Stakes (Title / Top-8 Playoffs / Survival)', group: 'Schedule & Tactical Edge', desc: 'Extra urgency for clubs fighting for Top 2, 3rd–8th Playoffs, or avoiding drop.' },
    { key: 'enableBookmakerOdds', label: 'Bookmaker Odds Blend (DraftKings / Market)', group: 'Market & Wildcards', desc: 'Vig-removed implied bookmaker probabilities blended with the pure statistical model.' },
    { key: 'enableFloodlightQuirks', label: 'Evening Floodlights & Wildcard Quirks', group: 'Market & Wildcards', desc: 'Under-the-lights TV slots, day-of-week superstitions & winter Championship chaos.' },
    { key: 'enableSelfLearning', label: 'Self-Learning Trend & Residual Calibration', group: 'Market & Wildcards', desc: 'Walk-forward backtest of real 2026/27 predictions vs results — automatically boosts hot factors, damps noisy ones & corrects club blind spots.' }
  ];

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
    const dLat = toRad(lat2 - lat1), dLon = toRad(lon2 - lon1);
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

  function isHarshWeatherTag(tag) {
    const u = String(tag || '').toUpperCase();
    return u === 'WET' || u === 'WET_WINDY' || u === 'WINDY' || u === 'COLD' || u === 'HEAVY_RAIN';
  }

  function computeClubWeatherRecord(teamId, results) {
    let hG = 0, dG = 0, hP = 0, dP = 0;
    for (const r of (results || [])) {
      const isH = r.homeTeamId === teamId, isA = r.awayTeamId === teamId;
      if (!isH && !isA) continue;
      const gf = isH ? r.homeGoals : r.awayGoals;
      const ga = isH ? r.awayGoals : r.homeGoals;
      const pts = gf > ga ? 3 : (gf === ga ? 1 : 0);
      if (isHarshWeatherTag(r.weatherTag)) { hG++; hP += pts; } else { dG++; dP += pts; }
    }
    return {
      harshGames: hG, harshPpg: hG ? Math.round((hP / hG) * 100) / 100 : 0,
      dryGames: dG, dryPpg: dG ? Math.round((dP / dG) * 100) / 100 : 0
    };
  }

  function preMatchTeamWeatherSuit(t, harsh, priorPts) {
    const tactical = 0.45 * t.wetWeatherAffinity + 0.35 * t.windResilience + 0.20 * t.setPieceStrength
      - (harsh ? 0.18 * t.possessionStyle : 0);
    if (priorPts && priorPts.length >= 2) {
      const avg = priorPts.reduce((a, b) => a + b, 0) / priorPts.length;
      const empW = Math.min(0.45, priorPts.length * 0.09);
      return (1 - empW) * tactical + empW * (avg / 3);
    }
    return tactical;
  }

  function computePreMatchWeatherSignal(home, away, weatherTag, hHarshPts, hDryPts, aHarshPts, aDryPts) {
    const u = String(weatherTag || 'DRY').toUpperCase();
    const harsh = isHarshWeatherTag(u);
    const baseSev = u === 'WET_WINDY' ? 0.85 : (u === 'WET' || u === 'HEAVY_RAIN' ? 0.65 : (u === 'WINDY' ? 0.62 : (u === 'COLD' ? 0.45 : 0.12)));
    const exp = home.stadium?.weatherExposure ?? 0.65;
    const pq = home.stadium?.pitchQuality ?? 0.76;
    const effSev = Math.min(1, baseSev * (0.72 + 0.50 * exp));
    const hSuit = preMatchTeamWeatherSuit(home, harsh, harsh ? hHarshPts : hDryPts);
    const aSuit = preMatchTeamWeatherSuit(away, harsh, harsh ? aHarshPts : aDryPts);
    const delta = harsh
      ? ((hSuit - aSuit) * effSev * 1.45 + effSev * exp * 0.14)
      : ((home.possessionStyle - away.possessionStyle) * pq * 0.22 + (hSuit - aSuit) * 0.20);
    return Math.max(-1, Math.min(1, delta));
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
      bookmaker: 'Market Baseline',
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
    return pairs.map(p => ({
      id: `r19_${p[0]}_${p[1]}`, round: 19, kickoffIso: p[2],
      homeTeamId: p[0], awayTeamId: p[1],
      weather: { temperatureC: 7.2, windSpeedKmh: 20, windGustKmh: 32, precipitationMm: 1.5, precipitationProbability: 45, conditionCode: 'CLOUDY', summary: 'Syncing Live Weather...', source: 'Baseline' },
      odds: synthesizeOdds(byId[p[0]], byId[p[1]], '2026-12-02T10:00:00Z'),
      homeRestDays: 6, awayRestDays: 6, televisedEvening: p[3]
    }));
  }

  function createSeedDataset() {
    const teams = build24Teams();
    const upcomingRoundFixtures = buildRound19Fixtures(teams);
    return {
      leagueName: 'EFL Championship',
      season: '2026/27',
      currentRound: 19,
      lastSyncedIso: new Date().toISOString(),
      syncStatusSummary: 'Loading automated live 2026/27 Championship intelligence...',
      teams,
      pointDeductions: { southampton: 4 },
      seasonResults: [],
      historicalH2hResults: [],
      upcomingRoundFixtures,
      remainingFixtures: [],
      injuries: [],
      newsItems: [],
      predictionLedger: null
    };
  }

  function defaultConfig() {
    const cfg = {
      favouriteTeamId: 'swansea',
      formWeight: 1.15,
      homeAwayWeight: 1.10,
      h2hWeight: 0.85,
      injuryWeight: 1.10,
      managerNewsWeight: 1.00,
      weatherWeight: 0.95,
      bookmakerBlendWeight: 0.25,
      wildcardWeight: 0.80,
      monteCarloRuns: 1500,
      activeModelProfile: 'ADAPTIVE_LEARNER',
      useMiles: true,
      useFractionalOdds: false,
      footballDataOrgApiKey: '',
      theOddsApiKey: ''
    };
    FACTOR_DEFS.forEach(d => { cfg[d.key] = true; });
    return cfg;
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
    if (!rel.length) return { ppg: 1.35, goalDiff: 0, gsAvg: 1.25, gaAvg: 1.25, sotFor: 4.0, sotDiff: 0, score: 0 };

    let wPts = 0, wGd = 0, wSot = 0, wSum = 0, rawPts = 0, gf = 0, ga = 0, sfSum = 0, sdSum = 0;
    rel.forEach((r, idx) => {
      const rec = Math.pow(0.86, rel.length - 1 - idx);
      const isH = r.homeTeamId === teamId;
      const sc = isH ? r.homeGoals : r.awayGoals;
      const co = isH ? r.awayGoals : r.homeGoals;
      const sotF = isH ? (r.homeShotsOnTarget || sc + 3) : (r.awayShotsOnTarget || sc + 2);
      const sotA = isH ? (r.awayShotsOnTarget || co + 2) : (r.homeShotsOnTarget || co + 3);
      const pts = sc > co ? 3 : sc === co ? 1 : 0;
      rawPts += pts; gf += sc; ga += co; sfSum += sotF; sdSum += (sotF - sotA);
      wPts += pts * rec;
      wGd += Math.max(-3, Math.min(3, sc - co)) * rec;
      wSot += Math.max(-6, Math.min(6, sotF - sotA)) * rec;
      wSum += rec;
    });
    const n = rel.length;
    const score = 0.58 * (((wPts / wSum) - 1.35) / 1.65) + 0.27 * ((wGd / wSum) / 2.2) + 0.15 * ((wSot / wSum) / 5.0);
    return { ppg: rawPts / n, goalDiff: gf - ga, gsAvg: gf / n, gaAvg: ga / n, sotFor: sfSum / n, sotDiff: sdSum / n, score };
  }

  function mgrBounceScore(t) {
    let sc = 0;
    if (t.managerMatchesInCharge >= 1 && t.managerMatchesInCharge <= 6 && !t.caretakerOrUnderPressure) {
      sc += 0.36 * (1 - (t.managerMatchesInCharge - 1) / 7);
    }
    if (t.caretakerOrUnderPressure) sc -= 0.24;
    return sc;
  }

  function clamp(v) { return Math.max(-1, Math.min(1, v)); }

  function classifyOutcome(hP, dP, aP, topH, topA) {
    const topIsDraw = topH === topA;
    const isDraw = (dP >= hP && dP >= aP)
      || (Math.abs(hP - aP) <= 0.11 && dP >= 0.25)
      || (topIsDraw && Math.abs(hP - aP) <= 0.15 && dP >= 0.245);
    if (isDraw) return 'D';
    return hP >= aP ? 'H' : 'A';
  }

  const APP_LAUNCH_DATE_ISO = '2026-12-02';
  const APP_LAUNCH_ROUND = 19;
  const isPostLaunchMatch = m => Number(m?.round || 0) >= APP_LAUNCH_ROUND || String(m?.dateIso || m?.kickoffIso || '') >= APP_LAUNCH_DATE_ISO;

  function runSelfLearningAnalysis(dataset, cfg) {
    const report = {
      active: !!cfg.enableSelfLearning,
      postLaunchOnly: false,
      evaluationScopeLabel: 'Since App Launch (02/12/2026 • Round 19+)',
      matchesEvaluated: 0, outcomesCorrect: 0, outcomeAccuracyPercent: 0,
      exactScoresCorrect: 0, exactScorePercent: 0, closeScoresCorrect: 0, closeScorePercent: 0,
      brierScore: 0, highConfidenceAccuracyPercent: 0, mediumConfidenceAccuracyPercent: 0,
      homeAdvantageCorrection: 0, goalsTempoMultiplier: 1.0, drawCalibrationShift: 0,
      factorMultipliers: {}, clubAdjustments: {},
      factorSkills: [], topOverperformers: [], topUnderperformers: [],
      learnedInsights: [], recentAudits: [],
      learningVerdict: 'STABLE', learningVerdictSummary: '',
      baselineOverallBrier: 0, learnedOverallBrier: 0,
      baselineOverallAccuracyPercent: 0, learnedOverallAccuracyPercent: 0,
      learningTrendBlocks: [], tableBacktests: [],
      leadingModelId: 'ADAPTIVE_LEARNER', leadingModelSummary: '', modelComparisons: []
    };

    const all = (dataset.seasonResults || []).slice().sort((a, b) => a.dateIso.localeCompare(b.dateIso));
    const teamMap = Object.fromEntries(dataset.teams.map(t => [t.id, t]));
    const hasPostLaunch = all.some(isPostLaunchMatch);
    const hasGradedLedger = !!(dataset.predictionLedger && Object.values(dataset.predictionLedger.entries || {}).some(e => e.status === 'GRADED' && isPostLaunchMatch(e)));

    // Strictly evaluate performance since App Launch (02/12/2026 / Round 19+). Never flash pre-launch seed numbers!
    if (!hasPostLaunch && !hasGradedLedger) {
      report.learnedInsights.push('Syncing live post-launch fixtures (since 02/12/2026 • Round 19+)...');
      return report;
    }
    report.postLaunchOnly = true;

    const eloLive = {}, rPts = {}, rGd = {}, hPts = {}, aPts = {}, harshPts = {}, dryPts = {}, h2hHist = {}, clubStats = {};
    dataset.teams.forEach(t => {
      eloLive[t.id] = 1500;
      rPts[t.id] = []; rGd[t.id] = []; hPts[t.id] = []; aPts[t.id] = [];
      harshPts[t.id] = []; dryPts[t.id] = [];
      clubStats[t.id] = [0, 0, 0];
    });

    const fDefs = [
      ['elo', 'Rolling Power Rating (Elo)'],
      ['form', 'Recent Form Trajectory'],
      ['venue', 'Home Fortress vs Away Form'],
      ['h2h', 'Head-to-Head History'],
      ['travel', 'Away Travel Distance Fatigue'],
      ['setPieces', 'Set-Piece & Aerial Edge'],
      ['weather', 'Weather & Team Climate Fit']
    ];
    const fHits = Object.fromEntries(fDefs.map(([k]) => [k, [0, 0]]));
    const pushW = (arr, v) => { arr.push(v); if (arr.length > 8) arr.shift(); };
    const rollForm = (pts, gd) => {
      if (!pts.length) return 0;
      let wp = 0, wg = 0, ws = 0;
      for (let i = 0; i < pts.length; i++) {
        const rec = Math.pow(0.86, pts.length - 1 - i);
        wp += pts[i] * rec; wg += Math.max(-3, Math.min(3, gd[i])) * rec; ws += rec;
      }
      return 0.65 * (((wp / ws) - 1.35) / 1.65) + 0.35 * ((wg / ws) / 2.2);
    };
    const rollVen = (pts, base) => pts.length ? ((pts.reduce((a, b) => a + b, 0) / pts.length) - base) / 1.6 : 0;
    const recSkill = (cnt, sig, act, minAbs = 0.12) => {
      if (Math.abs(sig) < minAbs || act === 'D') return;
      cnt[1]++;
      if ((sig > 0 && act === 'H') || (sig < 0 && act === 'A')) cnt[0]++;
    };

    let evaluated = 0, correctOut = 0, exactSc = 0, closeSc = 0;
    let hiTot = 0, hiHit = 0, medTot = 0, medHit = 0;
    let brierSum = 0, sPH = 0, sAH = 0, sPD = 0, sAD = 0, sPG = 0, sAG = 0;
    let harshCnt = 0, dryCnt = 0, harshGoals = 0, dryGoals = 0, harshHW = 0, dryHW = 0;
    const allAudits = [];

    for (let idx = 0; idx < all.length; idx++) {
      const m = all[idx];
      const home = teamMap[m.homeTeamId], away = teamMap[m.awayTeamId];
      if (!home || !away) continue;

      const hElo = eloLive[home.id], aElo = eloLive[away.id];
      const hForm = rollForm(rPts[home.id], rGd[home.id]), aForm = rollForm(rPts[away.id], rGd[away.id]);
      const hVen = rollVen(hPts[home.id], 1.55), aVen = rollVen(aPts[away.id], 1.15);
      const pk = home.id < away.id ? `${home.id}|${away.id}` : `${away.id}|${home.id}`;
      let h2hSig = 0;
      if (h2hHist[pk]?.length) {
        const last = h2hHist[pk][h2hHist[pk].length - 1];
        const same = last.homeTeamId === home.id;
        const lgH = same ? last.homeGoals : last.awayGoals, lgA = same ? last.awayGoals : last.homeGoals;
        h2hSig = lgH > lgA ? 0.65 : (lgA > lgH ? -0.65 : 0);
      }
      const travelKm = haversineKm(home.stadium.latitude, home.stadium.longitude, away.stadium.latitude, away.stadium.longitude);
      const travelSig = travelKm > 200 ? Math.min(0.35, ((travelKm - 200) / 260) * 0.35) : 0;
      const spSig = clamp((home.setPieceStrength - away.setPieceStrength) * 1.15);
      const wTag = m.weatherTag || 'DRY';
      const isHarsh = isHarshWeatherTag(wTag);
      const weatherSig = computePreMatchWeatherSignal(home, away, wTag, harshPts[home.id], dryPts[home.id], harshPts[away.id], dryPts[away.id]);

      if (isPostLaunchMatch(m)) {
        if (isHarsh) { harshCnt++; harshGoals += (m.homeGoals + m.awayGoals); if (m.homeGoals > m.awayGoals) harshHW++; }
        else { dryCnt++; dryGoals += (m.homeGoals + m.awayGoals); if (m.homeGoals > m.awayGoals) dryHW++; }
        const eloSig = clamp((hElo - aElo) / 200);
        const formSig = clamp((hForm - aForm) * 0.95);
        const venSig = clamp((hVen - aVen) * 0.90 + 0.14);
        const net = eloSig * 0.42 + formSig * 0.44 + venSig * 0.40 + h2hSig * 0.22 + travelSig * 0.15 + spSig * 0.14 + weatherSig * 0.24;
        const wGM = isHarsh ? 0.94 : 1.0;
        const lh = Math.max(0.40, Math.min(3.1, LEAGUE_AVG_HOME * Math.exp(net * 0.48) * wGM));
        const la = Math.max(0.32, Math.min(2.8, LEAGUE_AVG_AWAY * Math.exp(-net * 0.48) * wGM));
        const p = poissonCompute(lh, la);

        const predOut = classifyOutcome(p.homeWinProb, p.drawProb, p.awayWinProb, p.topScorelines[0].homeGoals, p.topScorelines[0].awayGoals);
        const actOut = m.homeGoals > m.awayGoals ? 'H' : (m.homeGoals < m.awayGoals ? 'A' : 'D');
        let predH = p.topScorelines[0].homeGoals, predA = p.topScorelines[0].awayGoals;
        if (predOut === 'H' && predH <= predA) { predH = Math.max(1, Math.round(lh)); predA = Math.max(0, predH - 1); }
        else if (predOut === 'A' && predA <= predH) { predA = Math.max(1, Math.round(la)); predH = Math.max(0, predA - 1); }
        else if (predOut === 'D' && predH !== predA) { predH = predA = Math.round((lh + la) / 2); }

        const hit = predOut === actOut;
        const exact = predH === m.homeGoals && predA === m.awayGoals;
        const close = hit && (Math.abs(predH - m.homeGoals) + Math.abs(predA - m.awayGoals) <= 1);
        const yH = actOut === 'H' ? 1 : 0, yD = actOut === 'D' ? 1 : 0, yA = actOut === 'A' ? 1 : 0;
        const brier = (p.homeWinProb - yH) ** 2 + (p.drawProb - yD) ** 2 + (p.awayWinProb - yA) ** 2;

        evaluated++;
        if (hit) correctOut++;
        if (exact) exactSc++;
        if (close) closeSc++;
        brierSum += brier;
        const maxP = Math.max(p.homeWinProb, p.drawProb, p.awayWinProb);
        if (maxP >= 0.52) { hiTot++; if (hit) hiHit++; } else if (maxP >= 0.42) { medTot++; if (hit) medHit++; }
        sPH += p.homeWinProb; sAH += yH; sPD += p.drawProb; sAD += yD; sPG += (lh + la); sAG += (m.homeGoals + m.awayGoals);

        recSkill(fHits.elo, eloSig, actOut);
        recSkill(fHits.form, formSig, actOut);
        recSkill(fHits.venue, venSig - 0.14, actOut);
        recSkill(fHits.h2h, h2hSig, actOut);
        recSkill(fHits.travel, travelSig, actOut);
        recSkill(fHits.setPieces, spSig, actOut);
        recSkill(fHits.weather, weatherSig, actOut, 0.06);

        const expH = 3 * p.homeWinProb + p.drawProb, expA = 3 * p.awayWinProb + p.drawProb;
        const actH = m.homeGoals > m.awayGoals ? 3 : (m.homeGoals === m.awayGoals ? 1 : 0);
        const actA = m.awayGoals > m.homeGoals ? 3 : (m.awayGoals === m.homeGoals ? 1 : 0);
        clubStats[home.id][0] += actH; clubStats[home.id][1] += expH; clubStats[home.id][2]++;
        clubStats[away.id][0] += actA; clubStats[away.id][1] += expA; clubStats[away.id][2]++;

        allAudits.push({
          dateIso: m.dateIso, round: m.round, homeTeamName: home.name, awayTeamName: away.name,
          predictedHomeGoals: predH, predictedAwayGoals: predA, actualHomeGoals: m.homeGoals, actualAwayGoals: m.awayGoals,
          predictedOutcome: predOut, actualOutcome: actOut,
          homeProb: p.homeWinProb, drawProb: p.drawProb, awayProb: p.awayWinProb,
          outcomeCorrect: hit, exactScoreCorrect: exact, brierError: Math.round(brier * 1000) / 1000,
          weatherTag: wTag
        });
      }

      const hP = m.homeGoals > m.awayGoals ? 3 : (m.homeGoals === m.awayGoals ? 1 : 0);
      const aP = m.awayGoals > m.homeGoals ? 3 : (m.awayGoals === m.homeGoals ? 1 : 0);
      pushW(rPts[home.id], hP); pushW(rPts[away.id], aP);
      pushW(rGd[home.id], m.homeGoals - m.awayGoals); pushW(rGd[away.id], m.awayGoals - m.homeGoals);
      pushW(hPts[home.id], hP); pushW(aPts[away.id], aP);
      if (isHarsh) { harshPts[home.id].push(hP); harshPts[away.id].push(aP); }
      else { dryPts[home.id].push(hP); dryPts[away.id].push(aP); }
      (h2hHist[pk] = h2hHist[pk] || []).push(m);
      const expEloH = 1 / (1 + Math.pow(10, (aElo - (hElo + 35)) / 400));
      const dElo = 24 * ((hP === 3 ? 1 : hP === 1 ? 0.5 : 0) - expEloH);
      eloLive[home.id] += dElo; eloLive[away.id] -= dElo;
    }

    if (!evaluated) return report;
    report.matchesEvaluated = evaluated;
    report.outcomesCorrect = correctOut;
    report.outcomeAccuracyPercent = Math.round((correctOut / evaluated) * 1000) / 10;
    report.exactScoresCorrect = exactSc;
    report.exactScorePercent = Math.round((exactSc / evaluated) * 1000) / 10;
    report.closeScoresCorrect = closeSc;
    report.closeScorePercent = Math.round((closeSc / evaluated) * 1000) / 10;
    report.brierScore = Math.round((brierSum / evaluated) * 1000) / 1000;
    report.highConfidenceAccuracyPercent = hiTot ? Math.round((hiHit / hiTot) * 1000) / 10 : 0;
    report.mediumConfidenceAccuracyPercent = medTot ? Math.round((medHit / medTot) * 1000) / 10 : 0;
    report.harshWeatherMatches = harshCnt;
    report.dryWeatherMatches = dryCnt;
    report.harshAvgGoals = harshCnt ? Math.round((harshGoals / harshCnt) * 100) / 100 : 0;
    report.dryAvgGoals = dryCnt ? Math.round((dryGoals / dryCnt) * 100) / 100 : 0;
    report.harshHomeWinPercent = harshCnt ? Math.round((harshHW / harshCnt) * 1000) / 10 : 0;
    report.dryHomeWinPercent = dryCnt ? Math.round((dryHW / dryCnt) * 1000) / 10 : 0;

    const homeBias = (sAH - sPH) / evaluated;
    report.homeAdvantageCorrection = Math.round(Math.max(-0.18, Math.min(0.18, homeBias * 0.85)) * 1000) / 1000;
    const drawBias = (sAD - sPD) / evaluated;
    report.drawCalibrationShift = Math.round(Math.max(-0.06, Math.min(0.06, drawBias * 0.55)) * 1000) / 1000;
    const gRatio = sPG > 0 ? sAG / sPG : 1;
    report.goalsTempoMultiplier = Math.round(Math.max(0.88, Math.min(1.14, 0.55 + 0.45 * gRatio)) * 1000) / 1000;

    for (const [k, name] of fDefs) {
      const [hits, dec] = fHits[k];
      const rate = dec > 0 ? hits / dec : 0.5;
      const conf = Math.min(1, dec / 18);
      const mult = Math.round(Math.max(0.68, Math.min(1.42, 1 + (rate - 0.5) * 1.40 * conf)) * 100) / 100;
      const status = mult >= 1.08 ? 'BOOSTED' : mult <= 0.92 ? 'DAMPED' : 'NEUTRAL';
      report.factorMultipliers[k] = mult;
      report.factorSkills.push({ factorKey: k, factorName: name, decisiveMatches: dec, hitRatePercent: Math.round(rate * 1000) / 10, learnedMultiplier: mult, status });
    }

    const biases = [];
    for (const t of dataset.teams) {
      const [actP, expP, cnt] = clubStats[t.id];
      if (cnt < 2) continue;
      const aPpg = actP / cnt, ePpg = expP / cnt, res = aPpg - ePpg;
      const adj = Math.round(Math.max(-0.24, Math.min(0.24, res * 0.28 * Math.min(1, cnt / 6))) * 1000) / 1000;
      report.clubAdjustments[t.id] = adj;
      biases.push({ teamId: t.id, teamName: t.name, shortName: t.shortName, evaluatedMatches: cnt, actualPpg: Math.round(aPpg * 100) / 100, expectedPpg: Math.round(ePpg * 100) / 100, residualPpg: Math.round(res * 100) / 100, appliedAdjustment: adj });
    }
    biases.sort((a, b) => b.residualPpg - a.residualPpg);
    report.topOverperformers = biases.filter(b => b.residualPpg > 0.05).slice(0, 5);
    report.topUnderperformers = biases.filter(b => b.residualPpg < -0.05).slice(-5).reverse();

    report.learnedInsights.push(`Since app launch (02/12/2026 • ${evaluated} real Championship matches): ${report.outcomeAccuracyPercent.toFixed(1)}% outcome accuracy, ${report.exactScorePercent.toFixed(1)}% exact scores, ${report.brierScore.toFixed(3)} Brier score.`);
    if (Math.abs(homeBias) >= 0.025) {
      report.learnedInsights.push(`${homeBias > 0 ? 'Home fortress' : 'Away resilience'} trend since launch: home wins are ${(Math.abs(homeBias) * 100).toFixed(1)}% ${homeBias > 0 ? 'higher' : 'lower'} than baseline — applied ${report.homeAdvantageCorrection >= 0 ? '+' : ''}${report.homeAdvantageCorrection.toFixed(3)} home-edge calibration.`);
    }
    if (Math.abs(report.goalsTempoMultiplier - 1) >= 0.025) {
      report.learnedInsights.push(`Scoring tempo since launch: actual matches average ${(sAG / evaluated).toFixed(2)} goals/game vs ${(sPG / evaluated).toFixed(2)} expected — xG tempo scaled by ${report.goalsTempoMultiplier.toFixed(2)}x.`);
    }
    const qualified = report.factorSkills.filter(f => f.decisiveMatches >= 5);
    if (qualified.length) {
      const best = qualified.slice().sort((a, b) => b.hitRatePercent - a.hitRatePercent)[0];
      const worst = qualified.slice().sort((a, b) => a.hitRatePercent - b.hitRatePercent)[0];
      report.learnedInsights.push(`Strongest post-launch signal: ${best.factorName} (${best.hitRatePercent.toFixed(1)}% directional hit rate) — automatically boosted to ${best.learnedMultiplier.toFixed(2)}x.`);
      if (worst.hitRatePercent < 50) report.learnedInsights.push(`Noisiest post-launch signal: ${worst.factorName} (${worst.hitRatePercent.toFixed(1)}% hit rate) — automatically damped to ${worst.learnedMultiplier.toFixed(2)}x.`);
    }
    if (report.topOverperformers.length) {
      const b = report.topOverperformers[0];
      report.learnedInsights.push(`Top overperformer since launch: ${b.teamName} (${b.actualPpg.toFixed(2)} actual PPG vs ${b.expectedPpg.toFixed(2)} expected) — future predictions boosted (${b.appliedAdjustment >= 0 ? '+' : ''}${b.appliedAdjustment.toFixed(2)}).`);
    }
    if (report.topUnderperformers.length) {
      const b = report.topUnderperformers[0];
      report.learnedInsights.push(`Biggest underperformer since launch: ${b.teamName} (${b.actualPpg.toFixed(2)} actual PPG vs ${b.expectedPpg.toFixed(2)} expected) — future predictions tempered (${b.appliedAdjustment.toFixed(2)}).`);
    }
    if (harshCnt >= 4 && dryCnt >= 4) {
      const wM = report.factorMultipliers.weather || 1.0;
      report.learnedInsights.push(`Weather impact since launch: ${harshCnt} wet/windy/cold games averaged ${report.harshAvgGoals.toFixed(2)} goals (${report.harshHomeWinPercent.toFixed(1)}% home wins) vs ${report.dryAvgGoals.toFixed(2)} goals (${report.dryHomeWinPercent.toFixed(1)}% home wins) in ${dryCnt} dry games — Weather Fit weighted at ${wM.toFixed(2)}x.`);
    }

    report.recentAudits = allAudits.reverse().slice(0, 60);

    // 5. Learning-Over-Time Curve (True Online Self-Learning vs Baseline strictly across post-launch rounds!)
    report.learningVerdict = 'STABLE';
    report.learningVerdictSummary = '';
    report.baselineOverallBrier = report.brierScore;
    report.learnedOverallBrier = report.brierScore;
    report.baselineOverallAccuracyPercent = report.outcomeAccuracyPercent;
    report.learnedOverallAccuracyPercent = report.outcomeAccuracyPercent;
    report.learningTrendBlocks = [];
    report.tableBacktests = [];

    const byRound = new Map();
    for (const m of all) {
      const r = m.round || 1;
      if (!byRound.has(r)) byRound.set(r, []);
      byRound.get(r).push(m);
    }
    const rounds = [...byRound.keys()].sort((a, b) => a - b);

    const elo2 = {}, rP2 = {}, rG2 = {}, hP2 = {}, aP2 = {}, oRes = {};
    dataset.teams.forEach(t => { elo2[t.id] = 1500; rP2[t.id] = []; rG2[t.id] = []; hP2[t.id] = []; aP2[t.id] = []; oRes[t.id] = [0, 0, 0]; });
    const clubResFn = cs => (!cs || cs[2] < 2) ? 0 : Math.max(-0.22, Math.min(0.22, ((cs[0] - cs[1]) / cs[2]) * 0.25 * Math.min(1, cs[2] / 6)));

    let cEval = 0, cPH = 0, cAH = 0, cPG = 0, cAG = 0, bBTot = 0, lBTot = 0, bHTot = 0, lHTot = 0;
    const roundStats = [];
    for (const rnd of rounds) {
      const ms = byRound.get(rnd);
      let rN = 0, rBH = 0, rLH = 0, rBB = 0, rLB = 0;
      const hCorr = cEval >= 12 ? Math.max(-0.16, Math.min(0.16, ((cAH - cPH) / cEval) * 0.75)) : 0;
      const tCorr = (cEval >= 12 && cPG > 0) ? Math.max(0.88, Math.min(1.14, 0.55 + 0.45 * (cAG / cPG))) : 1;

      for (const m of ms) {
        const home = teamMap[m.homeTeamId], away = teamMap[m.awayTeamId];
        if (!home || !away) continue;
        const hE = elo2[home.id], aE = elo2[away.id];
        const hF = rollForm(rP2[home.id], rG2[home.id]), aF = rollForm(rP2[away.id], rG2[away.id]);
        const hV = rollVen(hP2[home.id], 1.55), aV = rollVen(aP2[away.id], 1.15);

        if (rnd >= APP_LAUNCH_ROUND || isPostLaunchMatch(m)) {
          const baseNet = clamp((hE - aE) / 200) * 0.42 + clamp((hF - aF) * 0.95) * 0.44 + clamp((hV - aV) * 0.90 + 0.14) * 0.40;
          const bLh = Math.max(0.40, Math.min(3.1, LEAGUE_AVG_HOME * Math.exp(baseNet * 0.48)));
          const bLa = Math.max(0.32, Math.min(2.8, LEAGUE_AVG_AWAY * Math.exp(-baseNet * 0.48)));
          const bp = poissonCompute(bLh, bLa);

          const learnNet = baseNet + (clubResFn(oRes[home.id]) - clubResFn(oRes[away.id])) + hCorr;
          const lLh = Math.max(0.40, Math.min(3.1, LEAGUE_AVG_HOME * Math.exp(learnNet * 0.48) * tCorr));
          const lLa = Math.max(0.32, Math.min(2.8, LEAGUE_AVG_AWAY * Math.exp(-learnNet * 0.48) * tCorr));
          const lp = poissonCompute(lLh, lLa);

          const act = m.homeGoals > m.awayGoals ? 'H' : (m.homeGoals < m.awayGoals ? 'A' : 'D');
          const yH = act === 'H' ? 1 : 0, yD = act === 'D' ? 1 : 0, yA = act === 'A' ? 1 : 0;
          const bPred = classifyOutcome(bp.homeWinProb, bp.drawProb, bp.awayWinProb, bp.topScorelines[0].homeGoals, bp.topScorelines[0].awayGoals);
          const lPred = classifyOutcome(lp.homeWinProb, lp.drawProb, lp.awayWinProb, lp.topScorelines[0].homeGoals, lp.topScorelines[0].awayGoals);
          const bB = (bp.homeWinProb - yH) ** 2 + (bp.drawProb - yD) ** 2 + (bp.awayWinProb - yA) ** 2;
          const lB = (lp.homeWinProb - yH) ** 2 + (lp.drawProb - yD) ** 2 + (lp.awayWinProb - yA) ** 2;

          rN++;
          if (bPred === act) { rBH++; bHTot++; }
          if (lPred === act) { rLH++; lHTot++; }
          rBB += bB; bBTot += bB; rLB += lB; lBTot += lB;
          cEval++; cPH += bp.homeWinProb; cAH += yH; cPG += (bLh + bLa); cAG += (m.homeGoals + m.awayGoals);

          const aHP = m.homeGoals > m.awayGoals ? 3 : (m.homeGoals === m.awayGoals ? 1 : 0);
          const aAP = m.awayGoals > m.homeGoals ? 3 : (m.awayGoals === m.homeGoals ? 1 : 0);
          oRes[home.id][0] += aHP; oRes[home.id][1] += (3 * bp.homeWinProb + bp.drawProb); oRes[home.id][2]++;
          oRes[away.id][0] += aAP; oRes[away.id][1] += (3 * bp.awayWinProb + bp.drawProb); oRes[away.id][2]++;
        }

        const hP = m.homeGoals > m.awayGoals ? 3 : (m.homeGoals === m.awayGoals ? 1 : 0);
        const aP = m.awayGoals > m.homeGoals ? 3 : (m.awayGoals === m.homeGoals ? 1 : 0);
        pushW(rP2[home.id], hP); pushW(rP2[away.id], aP);
        pushW(rG2[home.id], m.homeGoals - m.awayGoals); pushW(rG2[away.id], m.awayGoals - m.homeGoals);
        pushW(hP2[home.id], hP); pushW(aP2[away.id], aP);
        const expE = 1 / (1 + Math.pow(10, (aE - (hE + 35)) / 400));
        const dE = 24 * ((hP === 3 ? 1 : hP === 1 ? 0.5 : 0) - expE);
        elo2[home.id] += dE; elo2[away.id] -= dE;
      }
      if (rN > 0) roundStats.push({ rnd, rN, rBH, rLH, rBB, rLB });
    }

    if (cEval > 0) {
      report.baselineOverallBrier = Math.round((bBTot / cEval) * 1000) / 1000;
      report.learnedOverallBrier = Math.round((lBTot / cEval) * 1000) / 1000;
      report.baselineOverallAccuracyPercent = Math.round((bHTot / cEval) * 1000) / 10;
      report.learnedOverallAccuracyPercent = Math.round((lHTot / cEval) * 1000) / 10;

      const bSize = roundStats.length <= 8 ? 1 : 3;
      for (let i = 0; i < roundStats.length; i += bSize) {
        const sl = roundStats.slice(i, i + bSize);
        const sR = sl[0].rnd, eR = sl[sl.length - 1].rnd;
        const n = sl.reduce((s, x) => s + x.rN, 0);
        const bH = sl.reduce((s, x) => s + x.rBH, 0);
        const lH = sl.reduce((s, x) => s + x.rLH, 0);
        const bB = sl.reduce((s, x) => s + x.rBB, 0);
        const lB = sl.reduce((s, x) => s + x.rLB, 0);
        report.learningTrendBlocks.push({
          label: sR === eR ? `R${sR}` : `R${sR}–R${eR}`,
          startRound: sR, endRound: eR, matches: n,
          baselineAccuracyPercent: Math.round((bH / n) * 1000) / 10,
          learnedAccuracyPercent: Math.round((lH / n) * 1000) / 10,
          baselineBrier: Math.round((bB / n) * 1000) / 1000,
          learnedBrier: Math.round((lB / n) * 1000) / 1000,
          brierImprovement: Math.round(((bB - lB) / n) * 1000) / 1000
        });
      }

      const bGain = report.baselineOverallBrier - report.learnedOverallBrier;
      const rGain = report.learningTrendBlocks.length >= 2
        ? report.learningTrendBlocks[0].learnedBrier - report.learningTrendBlocks[report.learningTrendBlocks.length - 1].learnedBrier : 0;
      if (bGain >= 0.004 || rGain >= 0.020) {
        report.learningVerdict = 'IMPROVING';
        report.learningVerdictSummary = `Learning well since launch: Self-Learning Brier ${report.learnedOverallBrier.toFixed(3)} vs Baseline ${report.baselineOverallBrier.toFixed(3)} (${bGain >= 0 ? '+' : ''}${bGain.toFixed(3)} gain) across ${cEval} post-launch matches.`;
      } else if (bGain <= -0.012) {
        report.learningVerdict = 'STRUGGLING';
        report.learningVerdictSummary = `Early post-launch volatility: Self-learning slightly noisier than baseline (Brier ${report.learnedOverallBrier.toFixed(3)} vs ${report.baselineOverallBrier.toFixed(3)}); toggle Self-Learning OFF to compare.`;
      } else {
        report.learningVerdict = 'STABLE';
        report.learningVerdictSummary = `Tracking steady since launch: Self-Learning Brier ${report.learnedOverallBrier.toFixed(3)} vs Baseline ${report.baselineOverallBrier.toFixed(3)} (${report.learnedOverallAccuracyPercent.toFixed(1)}% vs ${report.baselineOverallAccuracyPercent.toFixed(1)}% accuracy) across ${cEval} matches.`;
      }
    }

    // 6. Post-Launch League Table Backtests (At Launch R18 -> Actual Current Table, plus post-launch round checkpoints!)
    const maxRound = rounds.length ? rounds[rounds.length - 1] : 0;
    if (maxRound >= APP_LAUNCH_ROUND) {
      const deds = dataset.pointDeductions || {};
      const tableAt = maxR => {
        const m = Object.fromEntries(dataset.teams.map(t => [t.id, { p: 0, pts: 0, gd: 0, gf: 0 }]));
        for (const g of all) {
          if ((g.round || 1) > maxR) continue;
          const h = m[g.homeTeamId], a = m[g.awayTeamId];
          if (!h || !a) continue;
          h.p++; a.p++; h.gd += (g.homeGoals - g.awayGoals); a.gd += (g.awayGoals - g.homeGoals);
          h.gf += g.homeGoals; a.gf += g.awayGoals;
          if (g.homeGoals > g.awayGoals) h.pts += 3; else if (g.homeGoals < g.awayGoals) a.pts += 3; else { h.pts++; a.pts++; }
        }
        for (const [tid, d] of Object.entries(deds)) if (m[tid]) m[tid].pts = Math.max(0, m[tid].pts - Math.abs(d));
        return m;
      };
      const actTbl = tableAt(maxRound);
      const actOrder = dataset.teams.map(t => t.id).sort((a, b) => actTbl[b].pts - actTbl[a].pts || actTbl[b].gd - actTbl[a].gd || actTbl[b].gf - actTbl[a].gf || teamMap[a].name.localeCompare(teamMap[b].name));
      const actPos = Object.fromEntries(actOrder.map((id, i) => [id, i + 1]));

      const launchBaselineR = APP_LAUNCH_ROUND - 1;
      const cps = [];
      for (let r = launchBaselineR; r < maxRound; r++) cps.push(r);
      const selectedCps = cps.length <= 4 ? cps : [cps[0], cps[Math.floor(cps.length / 2)], cps[cps.length - 1]];

      for (const cpR of selectedCps) {
        const cpTbl = tableAt(cpR);
        const cpElo = {};
        const pPts = {}, pGd = {};
        dataset.teams.forEach(t => {
          const st = cpTbl[t.id];
          const gp = Math.max(1, st.p);
          cpElo[t.id] = 1500 + (((st.pts + Math.abs(deds[t.id] || 0)) / gp) - 1.38) * 130 + (st.gd / gp) * 30;
          pPts[t.id] = st.pts; pGd[t.id] = st.gd;
        });
        for (const g of all) {
          if ((g.round || 1) <= cpR || (g.round || 1) > maxRound) continue;
          const hE = cpElo[g.homeTeamId], aE = cpElo[g.awayTeamId];
          if (hE === undefined || aE === undefined) continue;
          const net = ((hE - aE) / 230) * 0.55 + 0.14;
          const lh = Math.max(0.45, Math.min(3.0, LEAGUE_AVG_HOME * Math.exp(net * 0.48)));
          const la = Math.max(0.35, Math.min(2.7, LEAGUE_AVG_AWAY * Math.exp(-net * 0.48)));
          const pr = poissonCompute(lh, la);
          pPts[g.homeTeamId] += 3 * pr.homeWinProb + pr.drawProb;
          pPts[g.awayTeamId] += 3 * pr.awayWinProb + pr.drawProb;
          pGd[g.homeTeamId] += (lh - la); pGd[g.awayTeamId] += (la - lh);
        }
        const pOrder = dataset.teams.map(t => t.id).sort((a, b) => pPts[b] - pPts[a] || pGd[b] - pGd[a]);
        const pPos = Object.fromEntries(pOrder.map((id, i) => [id, i + 1]));

        let absRE = 0, absPE = 0, sumD2 = 0, zHits = 0, ex = 0, w2 = 0;
        const rows = actOrder.map(tid => {
          const aP = actPos[tid], prP = pPos[tid], diff = prP - aP;
          const aPt = actTbl[tid].pts, prPt = Math.round(pPts[tid] * 10) / 10;
          const zM = zoneFor(aP) === zoneFor(prP);
          absRE += Math.abs(diff); absPE += Math.abs(aPt - prPt); sumD2 += diff * diff;
          if (zM) zHits++; if (diff === 0) ex++; if (Math.abs(diff) <= 2) w2++;
          return { teamId: tid, teamName: teamMap[tid].name, shortName: teamMap[tid].shortName, actualPosition: aP, predictedPosition: prP, rankError: diff, actualPoints: aPt, predictedPoints: prPt, pointsError: Math.round((aPt - prPt) * 10) / 10, zoneMatched: zM };
        });
        const n = dataset.teams.length;
        const cpLabel = cpR === launchBaselineR
          ? `At Launch (R${cpR}) → Actual R${maxRound}`
          : `After R${cpR} → Actual R${maxRound}`;
        report.tableBacktests.push({
          checkpointId: `FROM_R${cpR}`,
          label: cpLabel,
          fromRound: cpR, toRound: maxRound,
          meanRankError: Math.round((absRE / n) * 100) / 100,
          meanPointsError: Math.round((absPE / n) * 100) / 100,
          spearmanCorrelation: Math.round((1 - (6 * sumD2) / (n * (n * n - 1))) * 1000) / 1000,
          zoneAccuracyPercent: Math.round((zHits / n) * 1000) / 10,
          exactRankHits: ex, withinTwoRanksHits: w2, rows
        });
      }
    }

    // 7. Competing Prediction Models Arena (6 distinct model philosophies strictly since App Launch!)
    report.leadingModelId = 'ADAPTIVE_LEARNER';
    report.leadingModelSummary = '';
    report.modelComparisons = [];
    {
      const mDefs = [
        ['ADAPTIVE_LEARNER', 'Adaptive Self-Learner', 'Online-calibrated weights, club residuals, home bias & tempo learned since launch', '#10B981'],
        ['BALANCED', 'Balanced 18-Factor Hybrid', 'Equal blend of Elo, Form, Home/Away, H2H, Weather, Travel & Set-Pieces', '#38BDF8'],
        ['FORM_MOMENTUM', 'Form & Momentum Hunter', 'Heavily favours recent 8-game form & hot/cold trajectories over long-term Elo', '#F59E0B'],
        ['ELO_POWER', 'Elo & Pure Class', 'Trusts rolling club strength (Elo + H2H class) and ignores noisy short-term streaks', '#A78BFA'],
        ['FORTRESS_TRAVEL', 'Home Fortress & Travel Grind', 'Favours venue splits, home-cauldron bias, stadium exposure & away travel miles', '#FB7185'],
        ['WEATHER_GRIT', 'Weather, Set-Pieces & Grit', 'Favours matchday rain/wind/cold fit, empirical wet-pitch PPG & aerial set-pieces', '#2DD4BF']
      ];
      const M = mDefs.length;
      const eloM = {}, rPM = {}, rGM = {}, hPM = {}, aPM = {}, hshM = {}, dryM = {}, h2hM = {}, resM = {};
      dataset.teams.forEach(t => {
        eloM[t.id] = 1500; rPM[t.id] = []; rGM[t.id] = []; hPM[t.id] = []; aPM[t.id] = [];
        hshM[t.id] = []; dryM[t.id] = []; resM[t.id] = [0, 0, 0];
      });
      const totE = Array(M).fill(0), totH = Array(M).fill(0), totEx = Array(M).fill(0), totCl = Array(M).fill(0), totBr = Array(M).fill(0);
      const perMRnd = Array.from({ length: M }, () => []);
      let mEval = 0, mPH = 0, mAH = 0, mPG = 0, mAG = 0;

      for (const rnd of rounds) {
        const ms = byRound.get(rnd);
        const rN = Array(M).fill(0), rH = Array(M).fill(0), rB = Array(M).fill(0);
        const hc = mEval >= 12 ? Math.max(-0.16, Math.min(0.16, ((mAH - mPH) / mEval) * 0.75)) : 0;
        const tc = (mEval >= 12 && mPG > 0) ? Math.max(0.88, Math.min(1.14, 0.55 + 0.45 * (mAG / mPG))) : 1;

        for (const m of ms) {
          const home = teamMap[m.homeTeamId], away = teamMap[m.awayTeamId];
          if (!home || !away) continue;
          const hE = eloM[home.id], aE = eloM[away.id];
          const hF = rollForm(rPM[home.id], rGM[home.id]), aF = rollForm(rPM[away.id], rGM[away.id]);
          const hV = rollVen(hPM[home.id], 1.55), aV = rollVen(aPM[away.id], 1.15);
          const pk = home.id < away.id ? `${home.id}|${away.id}` : `${away.id}|${home.id}`;
          let h2hS = 0;
          if (h2hM[pk]?.length) {
            const last = h2hM[pk][h2hM[pk].length - 1];
            const same = last.homeTeamId === home.id;
            const lgH = same ? last.homeGoals : last.awayGoals, lgA = same ? last.awayGoals : last.homeGoals;
            h2hS = lgH > lgA ? 0.65 : (lgA > lgH ? -0.65 : 0);
          }
          const tKm = haversineKm(home.stadium.latitude, home.stadium.longitude, away.stadium.latitude, away.stadium.longitude);
          const tS = tKm > 200 ? Math.min(0.35, ((tKm - 200) / 260) * 0.35) : 0;
          const spS = clamp((home.setPieceStrength - away.setPieceStrength) * 1.15);
          const wT = m.weatherTag || 'DRY';
          const harsh = isHarshWeatherTag(wT);
          const wS = computePreMatchWeatherSignal(home, away, wT, hshM[home.id], dryM[home.id], hshM[away.id], dryM[away.id]);

          if (rnd >= APP_LAUNCH_ROUND || isPostLaunchMatch(m)) {
            const eS = clamp((hE - aE) / 200);
            const fS = clamp((hF - aF) * 0.95);
            const vS = clamp((hV - aV) * 0.90 + 0.14);
            const balNet = eS * 0.42 + fS * 0.44 + vS * 0.40 + h2hS * 0.22 + tS * 0.15 + spS * 0.14 + wS * 0.24;
            const nets = [
              balNet + (clubResFn(resM[home.id]) - clubResFn(resM[away.id])) + hc,
              balNet,
              eS * 0.16 + fS * 0.86 + vS * 0.34 + h2hS * 0.10 + wS * 0.12,
              eS * 0.86 + fS * 0.14 + vS * 0.22 + h2hS * 0.28,
              eS * 0.26 + fS * 0.22 + vS * 0.78 + tS * 0.48 + wS * 0.20 + 0.10,
              eS * 0.24 + fS * 0.24 + vS * 0.30 + spS * 0.52 + wS * 0.72
            ];
            const tempos = [tc * (harsh ? 0.94 : 1), harsh ? 0.94 : 1, 1.02, 1.0, 1.0, harsh ? 0.89 : 0.96];
            const act = m.homeGoals > m.awayGoals ? 'H' : (m.homeGoals < m.awayGoals ? 'A' : 'D');
            const yH = act === 'H' ? 1 : 0, yD = act === 'D' ? 1 : 0, yA = act === 'A' ? 1 : 0;

            for (let k = 0; k < M; k++) {
              const lh = Math.max(0.40, Math.min(3.1, LEAGUE_AVG_HOME * Math.exp(nets[k] * 0.48) * tempos[k]));
              const la = Math.max(0.32, Math.min(2.8, LEAGUE_AVG_AWAY * Math.exp(-nets[k] * 0.48) * tempos[k]));
              const p = poissonCompute(lh, la);
              const pOut = classifyOutcome(p.homeWinProb, p.drawProb, p.awayWinProb, p.topScorelines[0].homeGoals, p.topScorelines[0].awayGoals);
              let pH = p.topScorelines[0].homeGoals, pA = p.topScorelines[0].awayGoals;
              if (pOut === 'H' && pH <= pA) { pH = Math.max(1, Math.round(lh)); pA = Math.max(0, pH - 1); }
              else if (pOut === 'A' && pA <= pH) { pA = Math.max(1, Math.round(la)); pH = Math.max(0, pA - 1); }
              else if (pOut === 'D' && pH !== pA) { pH = pA = Math.round((lh + la) / 2); }
              const hit = pOut === act;
              const ex = pH === m.homeGoals && pA === m.awayGoals;
              const cl = hit && (Math.abs(pH - m.homeGoals) + Math.abs(pA - m.awayGoals) <= 1);
              const br = (p.homeWinProb - yH) ** 2 + (p.drawProb - yD) ** 2 + (p.awayWinProb - yA) ** 2;
              totE[k]++; rN[k]++;
              if (hit) { totH[k]++; rH[k]++; }
              if (ex) totEx[k]++;
              if (cl) totCl[k]++;
              totBr[k] += br; rB[k] += br;
              if (k === 1) {
                mEval++; mPH += p.homeWinProb; mAH += yH; mPG += (lh + la); mAG += (m.homeGoals + m.awayGoals);
                const aHP = m.homeGoals > m.awayGoals ? 3 : (m.homeGoals === m.awayGoals ? 1 : 0);
                const aAP = m.awayGoals > m.homeGoals ? 3 : (m.awayGoals === m.homeGoals ? 1 : 0);
                resM[home.id][0] += aHP; resM[home.id][1] += (3 * p.homeWinProb + p.drawProb); resM[home.id][2]++;
                resM[away.id][0] += aAP; resM[away.id][1] += (3 * p.awayWinProb + p.drawProb); resM[away.id][2]++;
              }
            }
          }

          const hP = m.homeGoals > m.awayGoals ? 3 : (m.homeGoals === m.awayGoals ? 1 : 0);
          const aP = m.awayGoals > m.homeGoals ? 3 : (m.awayGoals === m.homeGoals ? 1 : 0);
          pushW(rPM[home.id], hP); pushW(rPM[away.id], aP);
          pushW(rGM[home.id], m.homeGoals - m.awayGoals); pushW(rGM[away.id], m.awayGoals - m.homeGoals);
          pushW(hPM[home.id], hP); pushW(aPM[away.id], aP);
          if (harsh) { hshM[home.id].push(hP); hshM[away.id].push(aP); } else { dryM[home.id].push(hP); dryM[away.id].push(aP); }
          (h2hM[pk] = h2hM[pk] || []).push(m);
          const expE = 1 / (1 + Math.pow(10, (aE - (hE + 35)) / 400));
          const dE = 24 * ((hP === 3 ? 1 : hP === 1 ? 0.5 : 0) - expE);
          eloM[home.id] += dE; eloM[away.id] -= dE;
        }
        for (let k = 0; k < M; k++) if (rN[k] > 0) perMRnd[k].push({ rnd, n: rN[k], h: rH[k], b: rB[k] });
      }

      // Overlay EXACT locked-before-kickoff grades from prediction_ledger.json when available so Front Page, Previous Results & Learning match 100%!
      const ledgerGraded = Object.values(dataset.predictionLedger?.entries || {})
        .filter(e => e.status === 'GRADED' && isPostLaunchMatch(e))
        .sort((a, b) => String(a.kickoffIso || '').localeCompare(String(b.kickoffIso || '')));

      const list = [];
      if (ledgerGraded.length > 0) {
        const ledgerRounds = [...new Set(ledgerGraded.map(e => Number(e.round || APP_LAUNCH_ROUND)))].sort((a, b) => a - b);
        for (let k = 0; k < M; k++) {
          const mid = mDefs[k][0];
          let n = 0, hits = 0, exs = 0, cls = 0, bSum = 0;
          const blocks = [];
          for (const rnd of ledgerRounds) {
            let rn = 0, rh = 0, rb = 0;
            for (const e of ledgerGraded) {
              if (Number(e.round || APP_LAUNCH_ROUND) !== rnd) continue;
              const g = e.modelGrades?.[mid];
              if (!g) continue;
              n++; rn++;
              if (g.outcomeCorrect) { hits++; rh++; }
              if (g.exactScoreCorrect) exs++;
              if (g.closeScoreCorrect) cls++;
              bSum += g.brierError; rb += g.brierError;
            }
            if (rn > 0) {
              blocks.push({
                label: `R${rnd}`, startRound: rnd, endRound: rnd, matches: rn,
                accuracyPercent: Math.round((rh / rn) * 1000) / 10,
                brierScore: Math.round((rb / rn) * 1000) / 1000
              });
            }
          }
          if (!n) continue;
          const firstB = blocks[0], lastB = blocks[blocks.length - 1];
          list.push({
            modelId: mid, modelName: mDefs[k][1], styleSummary: mDefs[k][2], accentColorHex: mDefs[k][3],
            matchesEvaluated: n, outcomesCorrect: hits,
            outcomeAccuracyPercent: Math.round((hits / n) * 1000) / 10,
            brierScore: Math.round((bSum / n) * 1000) / 1000,
            exactScorePercent: Math.round((exs / n) * 1000) / 10,
            closeScorePercent: Math.round((cls / n) * 1000) / 10,
            recentAccuracyPercent: lastB ? lastB.accuracyPercent : 0,
            recentBrier: lastB ? lastB.brierScore : 0,
            trendDeltaAccuracy: (firstB && lastB) ? Math.round((lastB.accuracyPercent - firstB.accuracyPercent) * 10) / 10 : 0,
            recommendedLeader: false,
            overTimeBlocks: blocks
          });
        }

        // Sync headline KPIs & match audits to the active model's exact locked pre-kickoff grades!
        const activeKey = cfg.activeModelProfile || 'ADAPTIVE_LEARNER';
        let aN = 0, aHits = 0, aEx = 0, aCl = 0, aBr = 0, aHiT = 0, aHiH = 0, aMdT = 0, aMdH = 0;
        const lockedAudits = [];
        for (const e of ledgerGraded) {
          const mp = e.modelPredictions?.[activeKey] || e.modelPredictions?.ADAPTIVE_LEARNER;
          const mg = e.modelGrades?.[activeKey] || e.modelGrades?.ADAPTIVE_LEARNER;
          if (!mp || !mg) continue;
          aN++;
          if (mg.outcomeCorrect) aHits++;
          if (mg.exactScoreCorrect) aEx++;
          if (mg.closeScoreCorrect) aCl++;
          aBr += mg.brierError;
          const maxP = Math.max(mp.homeProb || 0, mp.drawProb || 0, mp.awayProb || 0);
          if (maxP >= 0.52) { aHiT++; if (mg.outcomeCorrect) aHiH++; }
          else if (maxP >= 0.42) { aMdT++; if (mg.outcomeCorrect) aMdH++; }
          lockedAudits.push({
            dateIso: (e.kickoffIso || '').slice(0, 10),
            round: Number(e.round || APP_LAUNCH_ROUND),
            homeTeamName: e.homeTeamName || teamMap[e.homeTeamId]?.name || e.homeTeamId,
            awayTeamName: e.awayTeamName || teamMap[e.awayTeamId]?.name || e.awayTeamId,
            predictedHomeGoals: mp.predHomeGoals ?? 0,
            predictedAwayGoals: mp.predAwayGoals ?? 0,
            actualHomeGoals: e.actualHomeGoals ?? 0,
            actualAwayGoals: e.actualAwayGoals ?? 0,
            predictedOutcome: mp.predictedOutcome || 'D',
            actualOutcome: e.actualOutcome || 'D',
            homeProb: mp.homeProb ?? 0.34,
            drawProb: mp.drawProb ?? 0.32,
            awayProb: mp.awayProb ?? 0.34,
            outcomeCorrect: !!mg.outcomeCorrect,
            exactScoreCorrect: !!mg.exactScoreCorrect,
            brierError: mg.brierError ?? 0,
            weatherTag: e.actualWeatherTag || 'DRY'
          });
        }
        if (aN > 0) {
          report.matchesEvaluated = aN;
          report.outcomesCorrect = aHits;
          report.outcomeAccuracyPercent = Math.round((aHits / aN) * 1000) / 10;
          report.exactScoresCorrect = aEx;
          report.exactScorePercent = Math.round((aEx / aN) * 1000) / 10;
          report.closeScoresCorrect = aCl;
          report.closeScorePercent = Math.round((aCl / aN) * 1000) / 10;
          report.brierScore = Math.round((aBr / aN) * 1000) / 1000;
          if (aHiT > 0) report.highConfidenceAccuracyPercent = Math.round((aHiH / aHiT) * 1000) / 10;
          if (aMdT > 0) report.mediumConfidenceAccuracyPercent = Math.round((aMdH / aMdT) * 1000) / 10;
          report.recentAudits = lockedAudits.reverse();
          if (report.learnedInsights.length > 0) {
            report.learnedInsights[0] = `Since app launch (02/12/2026 • ${aN} locked-before-kickoff matches): ${report.outcomeAccuracyPercent.toFixed(1)}% outcome accuracy (${aHits}/${aN}), ${report.exactScorePercent.toFixed(1)}% exact scores (${aEx}/${aN}), ${report.brierScore.toFixed(3)} Brier score.`;
          }
        }
      } else {
        for (let k = 0; k < M; k++) {
          if (!totE[k]) continue;
          const blocks = [];
          const rm = perMRnd[k];
          const bSize = rm.length <= 8 ? 1 : 3;
          for (let i = 0; i < rm.length; i += bSize) {
            const sl = rm.slice(i, i + bSize);
            const sR = sl[0].rnd, eR = sl[sl.length - 1].rnd;
            const n = sl.reduce((s, x) => s + x.n, 0);
            const h = sl.reduce((s, x) => s + x.h, 0);
            const b = sl.reduce((s, x) => s + x.b, 0);
            blocks.push({
              label: sR === eR ? `R${sR}` : `R${sR}–R${eR}`,
              startRound: sR, endRound: eR, matches: n,
              accuracyPercent: Math.round((h / n) * 1000) / 10,
              brierScore: Math.round((b / n) * 1000) / 1000
            });
          }
          const firstB = blocks[0], lastB = blocks[blocks.length - 1];
          list.push({
            modelId: mDefs[k][0], modelName: mDefs[k][1], styleSummary: mDefs[k][2], accentColorHex: mDefs[k][3],
            matchesEvaluated: totE[k], outcomesCorrect: totH[k],
            outcomeAccuracyPercent: Math.round((totH[k] / totE[k]) * 1000) / 10,
            brierScore: Math.round((totBr[k] / totE[k]) * 1000) / 1000,
            exactScorePercent: Math.round((totEx[k] / totE[k]) * 1000) / 10,
            closeScorePercent: Math.round((totCl[k] / totE[k]) * 1000) / 10,
            recentAccuracyPercent: lastB ? lastB.accuracyPercent : 0,
            recentBrier: lastB ? lastB.brierScore : 0,
            trendDeltaAccuracy: (firstB && lastB) ? Math.round((lastB.accuracyPercent - firstB.accuracyPercent) * 10) / 10 : 0,
            recommendedLeader: false,
            overTimeBlocks: blocks
          });
        }
      }

      list.sort((a, b) => a.brierScore - b.brierScore || b.outcomeAccuracyPercent - a.outcomeAccuracyPercent);
      if (list.length) {
        list[0].recommendedLeader = true;
        report.leadingModelId = list[0].modelId;
        report.leadingModelSummary = `${list[0].modelName} leads since app launch (02/12/2026, ${list[0].matchesEvaluated} matches) with ${list[0].brierScore.toFixed(3)} Brier score and ${list[0].outcomeAccuracyPercent.toFixed(1)}% outcome accuracy (${list[0].recentAccuracyPercent.toFixed(1)}% in latest round).`;
      }
      report.modelComparisons = list;
    }

    return report;
  }

  function predictFixture(f, home, away, dataset, standingMap, learning, cfg) {
    const factors = [];
    const results = dataset.seasonResults;
    const hf = computeForm(home.id, results, 8, false, false);
    const af = computeForm(away.id, results, 8, false, false);
    const hh = computeForm(home.id, results, 8, true, false);
    const aa = computeForm(away.id, results, 8, false, true);

    if (cfg.enableEloPower) {
      const d = clamp((home.eloRating - away.eloRating) / 240);
      factors.push({ name: 'Club Power Rating (Elo)', category: 'FORM', homeAdvantageDelta: d, weight: 1.0, weightedContribution: d * 0.42, explanation: `${home.shortName} Elo ${Math.round(home.eloRating)} vs ${away.shortName} Elo ${Math.round(away.eloRating)}.` });
    }
    if (cfg.enableRecentForm) {
      const d = clamp((hf.score - af.score) * 0.95);
      factors.push({ name: 'Recent Form Trajectory', category: 'FORM', homeAdvantageDelta: d, weight: cfg.formWeight, weightedContribution: d * cfg.formWeight * 0.44, explanation: `${home.shortName} ${hf.ppg.toFixed(2)} PPG (GD ${hf.goalDiff >= 0 ? '+' : ''}${hf.goalDiff}) vs ${away.shortName} ${af.ppg.toFixed(2)} PPG (GD ${af.goalDiff >= 0 ? '+' : ''}${af.goalDiff}).` });
    }
    if (cfg.enableHomeAwaySplits) {
      const d = clamp((hh.score - aa.score) * 0.90 + 0.14);
      factors.push({ name: 'Home Fortress vs Away Form', category: 'HOME_AWAY', homeAdvantageDelta: d, weight: cfg.homeAwayWeight, weightedContribution: d * cfg.homeAwayWeight * 0.42, explanation: `${home.shortName} home PPG ${hh.ppg.toFixed(2)} vs ${away.shortName} away PPG ${aa.ppg.toFixed(2)}.` });
    }

    const meetings = [...dataset.historicalH2hResults, ...results]
      .filter(r => (r.homeTeamId === home.id && r.awayTeamId === away.id) || (r.homeTeamId === away.id && r.awayTeamId === home.id))
      .sort((a, b) => b.dateIso.localeCompare(a.dateIso))
      .slice(0, 6);
    const h2hRecentSummaries = [];
    let h2hDelta = 0;
    if (meetings.length) {
      let wS = 0, wSum = 0;
      meetings.forEach((m, i) => {
        const rec = Math.pow(0.82, i);
        const same = m.homeTeamId === home.id;
        const hg = same ? m.homeGoals : m.awayGoals;
        const ag = same ? m.awayGoals : m.homeGoals;
        const sig = hg > ag ? (0.75 + Math.min(0.25, (hg - ag - 1) * 0.12)) : (ag > hg ? -(0.75 + Math.min(0.25, (ag - hg - 1) * 0.12)) : 0);
        wS += sig * rec; wSum += rec;
        const hLbl = m.homeTeamId === home.id ? home.shortName : away.shortName;
        const aLbl = m.awayTeamId === away.id ? away.shortName : home.shortName;
        const dUk = /^(\d{4})-(\d{2})-(\d{2})/.test(m.dateIso || '') ? `${m.dateIso.slice(8, 10)}/${m.dateIso.slice(5, 7)}/${m.dateIso.slice(0, 4)}` : m.dateIso;
        h2hRecentSummaries.push(`${dUk}: ${hLbl} ${m.homeGoals}-${m.awayGoals} ${aLbl}`);
      });
      h2hDelta = clamp((wS / wSum) * Math.min(1, meetings.length / 4));
    }
    if (cfg.enableHeadToHead) {
      factors.push({ name: 'Recent Head-to-Head', category: 'H2H', homeAdvantageDelta: h2hDelta, weight: cfg.h2hWeight, weightedContribution: h2hDelta * cfg.h2hWeight * 0.28, explanation: h2hRecentSummaries.length ? `Analyzed ${h2hRecentSummaries.length} recent meeting(s); latest: ${h2hRecentSummaries[0]}.` : 'No 2026/27 meeting yet; neutral H2H baseline.' });
    }

    const homeInjuries = dataset.injuries.filter(i => i.teamId === home.id);
    const awayInjuries = dataset.injuries.filter(i => i.teamId === away.id);
    if (cfg.enableInjuries) {
      const injCost = list => list.reduce((s, i) => s + (i.impactRating / 10) * (i.status === 'DOUBTFUL' ? 0.45 : 1.0) * (i.position === 'GK' ? 1.25 : i.position === 'FWD' ? 1.15 : i.position === 'DEF' ? 1.10 : 1.0), 0);
      const hPen = injCost(homeInjuries) * (1.25 - 0.50 * home.squadDepth);
      const aPen = injCost(awayInjuries) * (1.25 - 0.50 * away.squadDepth);
      const d = clamp((aPen - hPen) / 2.2);
      factors.push({ name: 'Automatic Injuries & Suspensions', category: 'INJURIES', homeAdvantageDelta: d, weight: cfg.injuryWeight, weightedContribution: d * cfg.injuryWeight * 0.36, explanation: (!homeInjuries.length && !awayInjuries.length) ? 'No major active injuries or bans detected by live BBC/ESPN feeds.' : `${home.shortName} ${homeInjuries.length} absence(s) vs ${away.shortName} ${awayInjuries.length} absence(s).` });
    }

    if (cfg.enableManagerBounce) {
      const d = clamp((mgrBounceScore(home) - mgrBounceScore(away)) * 1.15);
      const tag = t => t.caretakerOrUnderPressure ? ', pressure' : (t.managerMatchesInCharge <= 6 ? ', new-manager bounce' : '');
      factors.push({ name: 'Manager Bounce & Dugout Stability', category: 'MANAGER_NEWS', homeAdvantageDelta: d, weight: cfg.managerNewsWeight, weightedContribution: d * cfg.managerNewsWeight * 0.26, explanation: `${home.shortName}: ${home.managerName} (game #${home.managerMatchesInCharge}${tag(home)}) vs ${away.shortName}: ${away.managerName} (game #${away.managerMatchesInCharge}${tag(away)}).` });
    }

    const relatedNews = dataset.newsItems.filter(n => n.teamId === home.id || n.teamId === away.id);
    if (cfg.enableClubNews) {
      let hn = 0, an = 0;
      relatedNews.forEach(n => { if (n.teamId === home.id) hn += n.sentimentImpact * 0.35; else an += n.sentimentImpact * 0.35; });
      const d = clamp(hn - an);
      factors.push({ name: 'Live Breaking News & Morale', category: 'MANAGER_NEWS', homeAdvantageDelta: d, weight: cfg.managerNewsWeight, weightedContribution: d * cfg.managerNewsWeight * 0.22, explanation: relatedNews.length ? `${relatedNews.length} live BBC/ESPN headline(s) factored (top: "${relatedNews[0].headline}").` : 'Calm news cycle for both clubs.' });
    }

    const w = f.weather;
    let goalsMult = 1.0;
    if (cfg.enableWeatherClimate && w) {
      const exp = home.stadium.weatherExposure;
      const sev = weatherSeverity(w);
      const effSev = Math.min(1, sev * (0.72 + 0.50 * exp));
      const harshFc = sev >= 0.35;
      const hWRec = computeClubWeatherRecord(home.id, results);
      const aWRec = computeClubWeatherRecord(away.id, results);
      const wSuit = (t, rec) => {
        const tactical = 0.45 * t.wetWeatherAffinity + 0.35 * t.windResilience + 0.20 * t.setPieceStrength
          - 0.18 * t.possessionStyle * Math.max(Math.min(1, (w.precipitationMm || 0) / 8), Math.min(1, Math.max(0, ((w.windSpeedKmh || 0) - 15) / 30)));
        const cnt = harshFc ? rec.harshGames : rec.dryGames;
        if (cnt >= 2) {
          const empNorm = (harshFc ? rec.harshPpg : rec.dryPpg) / 3;
          const empW = Math.min(0.45, cnt * 0.09);
          return (1 - empW) * tactical + empW * empNorm;
        }
        return tactical;
      };
      let d = (wSuit(home, hWRec) - wSuit(away, aWRec)) * effSev + effSev * exp * 0.14;
      if (effSev < 0.22) d += (home.possessionStyle - away.possessionStyle) * home.stadium.pitchQuality * 0.12;
      d = clamp(d);
      goalsMult = Math.max(0.84, Math.min(1.04, 1 - effSev * 0.13));
      const windVal = cfg.useMiles ? Math.round(w.windSpeedKmh * 0.621371) : Math.round(w.windSpeedKmh);
      const windUnit = cfg.useMiles ? 'mph' : 'km/h';
      const empNote = harshFc && (hWRec.harshGames >= 2 || aWRec.harshGames >= 2)
        ? ` 2026/27 wet/windy/cold form: ${home.shortName} ${hWRec.harshPpg.toFixed(2)} PPG (${hWRec.harshGames}g) vs ${away.shortName} ${aWRec.harshPpg.toFixed(2)} PPG (${aWRec.harshGames}g).`
        : (!harshFc && (hWRec.dryGames >= 2 || aWRec.dryGames >= 2)
          ? ` 2026/27 dry-pitch form: ${home.shortName} ${hWRec.dryPpg.toFixed(2)} PPG (${hWRec.dryGames}g) vs ${away.shortName} ${aWRec.dryPpg.toFixed(2)} PPG (${aWRec.dryGames}g).`
          : '');
      factors.push({ name: 'Live Weather & Team Climate Fit', category: 'WEATHER', homeAdvantageDelta: d, weight: cfg.weatherWeight, weightedContribution: d * cfg.weatherWeight * 0.28, explanation: `${w.summary} (${w.temperatureC.toFixed(1)}°C, wind ${windVal} ${windUnit}, rain ${w.precipitationMm.toFixed(1)} mm) at ${home.stadium.name}.${empNote}` });
    }

    if (cfg.enableStadiumPitch) {
      const st = home.stadium;
      const d = clamp((home.possessionStyle - away.possessionStyle) * (st.pitchQuality - 0.72) * 1.4 + (st.capacity >= 28000 ? 0.08 : 0.03) + st.weatherExposure * 0.07);
      factors.push({ name: 'Stadium Exposure & Pitch Surface', category: 'WEATHER', homeAdvantageDelta: d, weight: cfg.weatherWeight, weightedContribution: d * cfg.weatherWeight * 0.16, explanation: `${st.name} (cap ${st.capacity.toLocaleString()}, exposure ${Math.round(st.weatherExposure * 100)}%, pitch ${Math.round(st.pitchQuality * 100)}%, alt ${st.altitudeMeters}m).` });
    }

    const travelDistanceKm = haversineKm(home.stadium.latitude, home.stadium.longitude, away.stadium.latitude, away.stadium.longitude);
    if (cfg.enableTravelFatigue) {
      const d = travelDistanceKm > 200 ? clamp(((travelDistanceKm - 200) / 260) * 0.35) : 0;
      const distVal = cfg.useMiles ? Math.round(travelDistanceKm * 0.621371) : Math.round(travelDistanceKm);
      const distUnit = cfg.useMiles ? 'mi' : 'km';
      factors.push({ name: 'Away Travel Distance Fatigue', category: 'WILDCARD', homeAdvantageDelta: d, weight: cfg.wildcardWeight, weightedContribution: d * cfg.wildcardWeight * 0.18, explanation: `${away.shortName} travel ${distVal} ${distUnit} to ${home.stadium.city}.` });
    }

    if (cfg.enableRestCongestion) {
      const restDiff = (f.homeRestDays || 6) - (f.awayRestDays || 6);
      const depthEdge = (home.squadDepth - away.squadDepth) * ((f.homeRestDays <= 4 || f.awayRestDays <= 4) ? 0.25 : 0.08);
      const d = clamp(restDiff * 0.11 + depthEdge);
      factors.push({ name: 'Fixture Congestion & Rest Days', category: 'WILDCARD', homeAdvantageDelta: d, weight: cfg.wildcardWeight, weightedContribution: d * cfg.wildcardWeight * 0.18, explanation: `Rest split: ${home.shortName} ${f.homeRestDays}d vs ${away.shortName} ${f.awayRestDays}d (squad depth ${Math.round(home.squadDepth * 100)}% vs ${Math.round(away.squadDepth * 100)}%).` });
    }

    const derbyMatch = home.rivalTeamIds.includes(away.id) || away.rivalTeamIds.includes(home.id);
    if (cfg.enableDerbyIntensity && derbyMatch) {
      factors.push({ name: 'Local Derby & Rivalry Intensity', category: 'WILDCARD', homeAdvantageDelta: 0.14, weight: cfg.wildcardWeight, weightedContribution: 0.14 * cfg.wildcardWeight * 0.18, explanation: 'Fierce local derby compresses talent gap and lifts home atmosphere.' });
    }

    if (cfg.enableXgFinishing) {
      const hConv = hf.gsAvg / Math.max(1, hf.sotFor), aConv = af.gsAvg / Math.max(1, af.sotFor);
      const d = clamp((hf.sotDiff - af.sotDiff) * 0.14 - (hConv - aConv) * 0.45);
      factors.push({ name: 'Shot Quality & xG Regression', category: 'FORM', homeAdvantageDelta: d, weight: cfg.formWeight, weightedContribution: d * cfg.formWeight * 0.18, explanation: `SOT differential ${hf.sotDiff >= 0 ? '+' : ''}${hf.sotDiff.toFixed(1)} vs ${af.sotDiff >= 0 ? '+' : ''}${af.sotDiff.toFixed(1)}; finishing regression applied.` });
    }

    if (cfg.enableSetPiecesDiscipline) {
      const d = clamp((home.setPieceStrength - away.setPieceStrength) * 1.15);
      factors.push({ name: 'Set-Piece Threat & Discipline', category: 'WILDCARD', homeAdvantageDelta: d, weight: cfg.wildcardWeight, weightedContribution: d * cfg.wildcardWeight * 0.16, explanation: `Set-piece aerial rating ${Math.round(home.setPieceStrength * 100)}% vs ${Math.round(away.setPieceStrength * 100)}%.` });
    }

    if (cfg.enableStakesPressure) {
      const hs = standingMap[home.id], as = standingMap[away.id];
      const urg = st => !st ? 0 : (st.position <= 3 ? 0.25 : (st.position >= 6 && st.position <= 11 ? 0.22 : (st.position >= 20 ? 0.26 : 0.06)));
      const d = clamp((urg(hs) - urg(as)) * 0.55);
      factors.push({ name: 'Table Stakes (Top-8 Playoffs & Survival)', category: 'WILDCARD', homeAdvantageDelta: d, weight: cfg.wildcardWeight, weightedContribution: d * cfg.wildcardWeight * 0.15, explanation: hs && as ? `#${hs.position} ${home.shortName} vs #${as.position} ${away.shortName} — Top-2 Promo, 3rd–8th Playoffs & Relegation stakes.` : 'Balanced mid-season stakes.' });
    }

    if (cfg.enableFloodlightQuirks) {
      const fl = f.televisedEvening ? 0.08 : 0;
      const hHash = [...(home.id + (f.kickoffIso || '').slice(0, 10))].reduce((a, c) => (a * 31 + c.charCodeAt(0)) & 0x7fffffff, 7) % 100;
      const aHash = [...(away.id + (f.kickoffIso || '').slice(0, 10))].reduce((a, c) => (a * 31 + c.charCodeAt(0)) & 0x7fffffff, 7) % 100;
      const q = Math.max(-0.14, Math.min(0.14, ((hHash - aHash) / 100) * 0.10));
      const d = clamp(fl + q);
      factors.push({ name: 'Floodlights & Wildcard Quirks', category: 'WILDCARD', homeAdvantageDelta: d, weight: cfg.wildcardWeight, weightedContribution: d * cfg.wildcardWeight * 0.14, explanation: `${f.televisedEvening ? 'Under-the-lights TV kickoff • ' : ''}Kickoff day superstition & winter Championship chaos (${q >= 0 ? '+' : ''}${q.toFixed(2)}).` });
    }

    // 18. Self-Learning Trend & Residual Calibration
    let tempoScale = 1.0, drawShift = 0.0;
    if (cfg.enableSelfLearning && learning && learning.matchesEvaluated >= 12) {
      const hAdj = learning.clubAdjustments[home.id] || 0;
      const aAdj = learning.clubAdjustments[away.id] || 0;
      const learnDelta = clamp((hAdj - aAdj) * 2.2 + learning.homeAdvantageCorrection * 1.4);
      const learnContrib = (hAdj - aAdj) + learning.homeAdvantageCorrection;
      tempoScale = learning.goalsTempoMultiplier || 1.0;
      drawShift = learning.drawCalibrationShift || 0;

      factors.forEach(fb => {
        let mult = null;
        if (fb.name.includes('Elo')) mult = learning.factorMultipliers.elo;
        else if (fb.name.includes('Recent Form')) mult = learning.factorMultipliers.form;
        else if (fb.name.includes('Home Fortress')) mult = learning.factorMultipliers.venue;
        else if (fb.name.includes('Head-to-Head')) mult = learning.factorMultipliers.h2h;
        else if (fb.name.includes('Travel')) mult = learning.factorMultipliers.travel;
        else if (fb.name.includes('Set-Piece')) mult = learning.factorMultipliers.setPieces;
        else if (fb.name.includes('Weather')) mult = learning.factorMultipliers.weather;
        if (mult) fb.weightedContribution *= mult;
      });

      factors.push({
        name: 'Self-Learning Trend & Residual Calibration',
        category: 'LEARNING',
        homeAdvantageDelta: learnDelta,
        weight: 1.0,
        weightedContribution: learnContrib,
        explanation: `Learned since launch (${learning.matchesEvaluated} games, ${learning.outcomeAccuracyPercent.toFixed(1)}% acc): ${home.shortName} residual ${hAdj >= 0 ? '+' : ''}${hAdj.toFixed(2)}, ${away.shortName} residual ${aAdj >= 0 ? '+' : ''}${aAdj.toFixed(2)}, home bias ${learning.homeAdvantageCorrection >= 0 ? '+' : ''}${learning.homeAdvantageCorrection.toFixed(2)}, tempo ${tempoScale.toFixed(2)}x.`
      });
    }

    const netEdge = factors.reduce((s, x) => s + x.weightedContribution, 0);
    const compressedEdge = 1.15 * Math.tanh(netEdge / 1.15);
    const hAtk = 0.45 * Math.max(0.55, Math.min(1.65, hh.gsAvg / LEAGUE_AVG_HOME)) + 0.55;
    const hDef = 0.45 * Math.max(0.55, Math.min(1.65, hh.gaAvg / LEAGUE_AVG_AWAY)) + 0.55;
    const aAtk = 0.45 * Math.max(0.55, Math.min(1.65, aa.gsAvg / LEAGUE_AVG_AWAY)) + 0.55;
    const aDef = 0.45 * Math.max(0.55, Math.min(1.65, aa.gaAvg / LEAGUE_AVG_HOME)) + 0.55;

    let lh = LEAGUE_AVG_HOME * hAtk * aDef * Math.exp(compressedEdge * 0.48) * goalsMult * tempoScale;
    let la = LEAGUE_AVG_AWAY * aAtk * hDef * Math.exp(-compressedEdge * 0.48) * goalsMult * tempoScale;
    if (cfg.enableDerbyIntensity && derbyMatch) {
      const avg = (lh + la) / 2;
      lh = 0.88 * lh + 0.12 * avg; la = 0.88 * la + 0.12 * avg;
    }
    lh = Math.max(0.35, Math.min(3.4, lh));
    la = Math.max(0.30, Math.min(3.1, la));

    const pois = poissonCompute(lh, la);
    if (Math.abs(drawShift) > 0.001) {
      pois.drawProb = Math.max(0.14, Math.min(0.42, pois.drawProb + drawShift));
      const rem = 1 - pois.drawProb, haSum = pois.homeWinProb + pois.awayWinProb;
      if (haSum > 0) { pois.homeWinProb = rem * (pois.homeWinProb / haSum); pois.awayWinProb = rem * (pois.awayWinProb / haSum); }
    }
    let finalH = pois.homeWinProb, finalD = pois.drawProb, finalA = pois.awayWinProb;
    let valueBetNote = 'Model and market broadly aligned.';
    let upsetAlert = false;

    if (cfg.enableBookmakerOdds && f.odds && f.odds.homeWinOdds > 1.01) {
      const { probs: imp, vig } = impliedOdds(f.odds);
      const mb = cfg.bookmakerBlendWeight;
      const mDelta = imp[0] - imp[2];
      factors.push({ name: `Bookmaker Market Signal (${f.odds.bookmaker})`, category: 'BOOKMAKER_ODDS', homeAdvantageDelta: clamp(mDelta * 1.6), weight: mb, weightedContribution: mDelta * mb, explanation: `Odds ${f.odds.homeWinOdds.toFixed(2)} / ${f.odds.drawOdds.toFixed(2)} / ${f.odds.awayWinOdds.toFixed(2)} -> Implied ${Math.round(imp[0] * 100)}% H / ${Math.round(imp[1] * 100)}% D / ${Math.round(imp[2] * 100)}% A (vig ${vig.toFixed(1)}%).` });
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

    const outCode = classifyOutcome(finalH, finalD, finalA, pois.topScorelines[0].homeGoals, pois.topScorelines[0].awayGoals);
    const predictedOutcome = outCode === 'H' ? 'HOME_WIN' : (outCode === 'A' ? 'AWAY_WIN' : 'DRAW');
    const confidenceScore = Math.round(Math.max(38, Math.min(93, 35 + (Math.max(finalH, finalD, finalA) - Math.min(finalH, finalD, finalA)) * 95)));

    let predH = pois.topScorelines[0].homeGoals, predA = pois.topScorelines[0].awayGoals;
    if (predictedOutcome === 'HOME_WIN' && predH <= predA) { predH = Math.max(1, Math.round(lh)); predA = Math.max(0, Math.min(predH - 1, Math.floor(la))); }
    else if (predictedOutcome === 'AWAY_WIN' && predA <= predH) { predA = Math.max(1, Math.round(la)); predH = Math.max(0, Math.min(predA - 1, Math.floor(lh))); }
    else if (predictedOutcome === 'DRAW' && predH !== predA) { predH = predA = Math.round((lh + la) / 2); }

    const strongest = factors.slice().sort((a, b) => Math.abs(b.weightedContribution) - Math.abs(a.weightedContribution))[0];
    const lead = predictedOutcome === 'HOME_WIN' ? `${home.name} edge this matchup` : predictedOutcome === 'AWAY_WIN' ? `${away.name} are projected to win on the road` : 'A tight Championship draw is projected';
    const tacticalSummary = `${lead} (${predH}-${predA}, xG ${lh.toFixed(2)} - ${la.toFixed(2)}) across ${factors.length} active factors.${strongest ? ` Top driver: ${strongest.name} — ${strongest.explanation}` : ''}${upsetAlert ? ' [UPSET WATCH]' : ''}`;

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

  /** 2026/27 EFL Championship zones: 1–2 Automatic Promotion, 3–8 Expanded Playoffs, 22–24 Relegation. */
  function zoneFor(pos) {
    return pos <= 2 ? 'AUTO_PROMOTION' : pos <= 8 ? 'PLAYOFFS' : pos >= 22 ? 'RELEGATION' : 'MIDTABLE';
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

  function simulateAllHorizons(dataset, currentTable, learning, cfg) {
    const teams = dataset.teams;
    const n = teams.length;
    const teamIdx = Object.fromEntries(teams.map((t, i) => [t.id, i]));
    const curById = Object.fromEntries(currentTable.map(r => [r.teamId, r]));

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

    const quickMatch = (th, ta) => {
      let net = 0;
      let eloM = 1, formM = 1, venM = 1, spM = 1, tempo = 1;
      if (cfg.enableSelfLearning && learning && learning.matchesEvaluated >= 12) {
        eloM = learning.factorMultipliers.elo || 1;
        formM = learning.factorMultipliers.form || 1;
        venM = learning.factorMultipliers.venue || 1;
        spM = learning.factorMultipliers.setPieces || 1;
        tempo = learning.goalsTempoMultiplier || 1;
        net += (learning.clubAdjustments[th.id] || 0) - (learning.clubAdjustments[ta.id] || 0) + (learning.homeAdvantageCorrection || 0);
      }
      if (cfg.enableEloPower) net += ((th.eloRating - ta.eloRating) / 240) * 0.45 * eloM;
      if (cfg.enableRecentForm) net += (formR[th.id] - formR[ta.id]) * cfg.formWeight * 0.42 * formM;
      if (cfg.enableHomeAwaySplits) net += (homeR[th.id] - awayR[ta.id] + 0.18) * cfg.homeAwayWeight * 0.36 * venM;
      if (cfg.enableInjuries) net += (injR[ta.id] - injR[th.id]) * cfg.injuryWeight * 0.15;
      if (cfg.enableManagerBounce) net += (mgrBounceScore(th) - mgrBounceScore(ta)) * cfg.managerNewsWeight * 0.18;
      if (cfg.enableSetPiecesDiscipline) net += (th.setPieceStrength - ta.setPieceStrength) * cfg.wildcardWeight * 0.12 * spM;
      const lh = Math.max(0.45, Math.min(3.1, LEAGUE_AVG_HOME * Math.exp(net * 0.48) * tempo));
      const la = Math.max(0.35, Math.min(2.8, LEAGUE_AVG_AWAY * Math.exp(-net * 0.48) * tempo));
      const p = poissonCompute(lh, la);
      return [p.homeWinProb, p.homeWinProb + p.drawProb, lh - la];
    };

    // Build chronological remaining fixtures (prefer real 336 ESPN scheduled fixtures!)
    const ordered = [];
    if (dataset.remainingFixtures && dataset.remainingFixtures.length >= 24) {
      dataset.remainingFixtures.slice().sort((a, b) => (a.dateIso || '').localeCompare(b.dateIso || '')).forEach(rf => {
        const hi = teamIdx[rf.homeTeamId], ai = teamIdx[rf.awayTeamId];
        if (hi === undefined || ai === undefined) return;
        const [hCut, dCut, eGd] = quickMatch(teams[hi], teams[ai]);
        ordered.push({ h: hi, a: ai, hCut, dCut, eGd, dateIso: rf.dateIso || '2027-05-01' });
      });
    } else {
      const played = new Set(dataset.seasonResults.map(r => `${r.homeTeamId}|${r.awayTeamId}`));
      for (const f of dataset.upcomingRoundFixtures) {
        const hi = teamIdx[f.homeTeamId], ai = teamIdx[f.awayTeamId];
        if (hi === undefined || ai === undefined) continue;
        played.add(`${f.homeTeamId}|${f.awayTeamId}`);
        const [hCut, dCut, eGd] = quickMatch(teams[hi], teams[ai]);
        ordered.push({ h: hi, a: ai, hCut, dCut, eGd, dateIso: (f.kickoffIso || '2026-12-05').slice(0, 10) });
      }
      const unplayed = [];
      for (let h = 0; h < n; h++) {
        for (let a = 0; a < n; a++) {
          if (h !== a && !played.has(`${teams[h].id}|${teams[a].id}`)) unplayed.push([h, a]);
        }
      }
      const startMs = Date.UTC(2026, 11, 12);
      unplayed.forEach(([h, a], idx) => {
        const [hCut, dCut, eGd] = quickMatch(teams[h], teams[a]);
        const estDate = new Date(startMs + Math.round((idx / Math.max(1, unplayed.length)) * 140) * 86400000).toISOString().slice(0, 10);
        ordered.push({ h, a, hCut, dCut, eGd, dateIso: estDate });
      });
    }

    // Build milestones: After Next Round + End of Each Month + Final Table
    const milestones = [];
    if (ordered.length) {
      const nextRoundCount = Math.min(12, ordered.length);
      milestones.push({ id: 'NEXT_ROUND', label: `After Round ${dataset.currentRound}`, cutoffDateIso: ordered[nextRoundCount - 1].dateIso, count: nextRoundCount });
      const monthLastIdx = new Map();
      ordered.forEach((sf, i) => { if (sf.dateIso && sf.dateIso.length >= 7) monthLastIdx.set(sf.dateIso.slice(0, 7), i + 1); });
      const monthNames = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
      for (const [ym, cnt] of monthLastIdx.entries()) {
        if (cnt <= nextRoundCount || cnt >= ordered.length) continue;
        const [yr, mo] = ym.split('-');
        const label = `End of ${monthNames[parseInt(mo, 10) - 1] || mo} ${yr}`;
        milestones.push({ id: ym, label, cutoffDateIso: `${ym}-31`, count: cnt });
      }
      milestones.push({ id: 'FINAL', label: 'Final Table (May 2027)', cutoffDateIso: ordered[ordered.length - 1].dateIso, count: ordered.length });
    }

    const mCount = milestones.length;
    const basePts = teams.map(t => curById[t.id]?.points || 0);
    const baseGd = teams.map(t => curById[t.id]?.goalDifference || 0);
    const runs = Math.max(200, Math.min(4000, cfg.monteCarloRuns || 1500));

    let toggleBits = 0;
    FACTOR_DEFS.forEach((d, i) => { if (cfg[d.key]) toggleBits |= (1 << i); });
    const rng = createRng(202627 ^ (dataset.seasonResults.length * 31) ^ (dataset.injuries.length * 131) ^ toggleBits);

    const sumPts = Array.from({ length: mCount }, () => new Float64Array(n));
    const sumGd = Array.from({ length: mCount }, () => new Float64Array(n));
    const titleH = Array.from({ length: mCount }, () => new Int32Array(n));
    const promoH = Array.from({ length: mCount }, () => new Int32Array(n));
    const playH = Array.from({ length: mCount }, () => new Int32Array(n));
    const relH = Array.from({ length: mCount }, () => new Int32Array(n));
    const idxArr = Array.from({ length: n }, (_, i) => i);

    const record = (m, sp, sg) => {
      idxArr.sort((i1, i2) => sp[i2] - sp[i1] || sg[i2] - sg[i1]);
      for (let pos = 0; pos < n; pos++) {
        const i = idxArr[pos], rk = pos + 1;
        sumPts[m][i] += sp[i]; sumGd[m][i] += sg[i];
        if (rk === 1) titleH[m][i]++;
        if (rk <= 2) promoH[m][i]++;
        else if (rk <= 8) playH[m][i]++; // Expanded Playoffs: 3rd–8th!
        if (rk >= n - 2) relH[m][i]++;
      }
    };

    for (let r = 0; r < runs; r++) {
      const sp = basePts.slice(), sg = baseGd.slice();
      let mIdx = 0;
      for (let k = 0; k < ordered.length; k++) {
        const sf = ordered[k];
        const u = rng();
        if (u < sf.hCut) {
          sp[sf.h] += 3;
          const m = 1 + Math.max(0, sf.eGd) * 0.45 + (rng() < 0.35 ? 1 : 0);
          sg[sf.h] += m; sg[sf.a] -= m;
        } else if (u < sf.dCut) {
          sp[sf.h] += 1; sp[sf.a] += 1;
        } else {
          sp[sf.a] += 3;
          const m = 1 + Math.max(0, -sf.eGd) * 0.45 + (rng() < 0.30 ? 1 : 0);
          sg[sf.a] += m; sg[sf.h] -= m;
        }
        const playedSoFar = k + 1;
        while (mIdx < mCount && playedSoFar >= milestones[mIdx].count) {
          record(mIdx, sp, sg);
          mIdx++;
        }
      }
      while (mIdx < mCount) { record(mIdx, sp, sg); mIdx++; }
    }

    return milestones.map((ms, m) => {
      const rows = teams.map((t, i) => {
        const cur = curById[t.id];
        return {
          teamId: t.id, teamName: t.name, shortName: t.shortName, colorHex: t.primaryColorHex,
          currentPosition: cur?.position || i + 1,
          currentPoints: cur?.points || 0,
          predictedFinalPoints: Math.round((sumPts[m][i] / runs) * 10) / 10,
          predictedGoalDifference: Math.round((sumGd[m][i] / runs) * 10) / 10,
          titleProbability: Math.round((titleH[m][i] / runs) * 1000) / 10,
          autoPromotionProbability: Math.round((promoH[m][i] / runs) * 1000) / 10,
          playoffProbability: Math.round((playH[m][i] / runs) * 1000) / 10,
          relegationProbability: Math.round((relH[m][i] / runs) * 1000) / 10
        };
      });
      rows.sort((a, b) => b.predictedFinalPoints - a.predictedFinalPoints || b.predictedGoalDifference - a.predictedGoalDifference || a.teamName.localeCompare(b.teamName));
      rows.forEach((r, i) => {
        r.predictedPosition = i + 1;
        r.positionChange = r.currentPosition - r.predictedPosition;
        r.projectedZone = zoneFor(r.predictedPosition);
      });
      return { id: ms.id, label: ms.label, cutoffDateIso: ms.cutoffDateIso, matchesIncluded: ms.count, rows };
    });
  }

  function loadPersisted() {
    try {
      const raw = localStorage.getItem(STORAGE_KEY);
      if (raw) {
        const parsed = JSON.parse(raw);
        return {
          config: { ...defaultConfig(), ...(parsed.config || {}) },
          customOddsByFixtureId: parsed.customOddsByFixtureId || {}
        };
      }
    } catch (_) {}
    return { config: defaultConfig(), customOddsByFixtureId: {} };
  }

  function savePersisted(state) {
    try { localStorage.setItem(STORAGE_KEY, JSON.stringify(state)); } catch (_) {}
  }

  let persisted = loadPersisted();
  let dataset = createSeedDataset();

  function buildSnapshot() {
    const fixtures = dataset.upcomingRoundFixtures.map(f => ({
      ...f,
      odds: persisted.customOddsByFixtureId[f.id] || f.odds
    }));
    const activeDataset = { ...dataset, upcomingRoundFixtures: fixtures };
    const teamMap = Object.fromEntries(activeDataset.teams.map(t => [t.id, t]));
    const currentTable = computeCurrentTable(activeDataset);
    const standingMap = Object.fromEntries(currentTable.map(r => [r.teamId, r]));
    const learningReport = runSelfLearningAnalysis(activeDataset, persisted.config);
    let roundPredictions = fixtures.map(f => predictFixture(f, teamMap[f.homeTeamId], teamMap[f.awayTeamId], activeDataset, standingMap, learningReport, persisted.config));

    // Build ALL live graded finished cards (across all rounds, newest first) + per-round live scorecards!
    const ledger = activeDataset.predictionLedger;
    const activeKey = persisted.config.activeModelProfile || 'ADAPTIVE_LEARNER';
    const displayRound = (ledger && ledger.activeFrontPageRound) ? ledger.activeFrontPageRound : activeDataset.currentRound;
    const completedRoundCards = [];
    const gradedFixtureIds = new Set();
    const roundTallies = new Map();

    if (ledger && ledger.entries) {
      Object.values(ledger.entries).forEach(ent => {
        if (ent.status !== 'GRADED' || !isPostLaunchMatch(ent)) return;
        gradedFixtureIds.add(ent.fixtureId);
        const ht = teamMap[ent.homeTeamId], at = teamMap[ent.awayTeamId];
        if (!ht || !at) return;
        const mp = (ent.modelPredictions && (ent.modelPredictions[activeKey] || ent.modelPredictions.ADAPTIVE_LEARNER)) || {};
        const mg = (ent.modelGrades && (ent.modelGrades[activeKey] || ent.modelGrades.ADAPTIVE_LEARNER)) || {};
        const gradeResult = mg.exactScoreCorrect ? 'EXACT' : (mg.outcomeCorrect ? 'CORRECT' : 'WRONG');

        const rNum = Number(ent.round || displayRound);
        if (!roundTallies.has(rNum)) roundTallies.set(rNum, { round: rNum, graded: 0, correct: 0, exact: 0, wrong: 0 });
        const rt = roundTallies.get(rNum);
        rt.graded++;
        if (gradeResult === 'EXACT') { rt.exact++; rt.correct++; }
        else if (gradeResult === 'CORRECT') { rt.correct++; }
        else { rt.wrong++; }

        const ctx = ent.contextSnapshot || null;
        completedRoundCards.push({
          fixtureId: ent.fixtureId,
          round: rNum,
          kickoffIso: ent.kickoffIso,
          lockedAtIso: ent.frozenAtIso || ent.lastPreKickoffRefreshIso || ent.lockedAtIso || null,
          homeTeamId: ht.id, homeTeamName: ht.name, homeShortName: ht.shortName, homeColorHex: ht.primaryColorHex,
          awayTeamId: at.id, awayTeamName: at.name, awayShortName: at.shortName, awayColorHex: at.primaryColorHex,
          stadiumName: ht.stadium ? ht.stadium.name : '',
          finished: true,
          actualHomeGoals: ent.actualHomeGoals ?? 0,
          actualAwayGoals: ent.actualAwayGoals ?? 0,
          actualOutcome: ent.actualOutcome || (ent.actualHomeGoals > ent.actualAwayGoals ? 'H' : (ent.actualHomeGoals < ent.actualAwayGoals ? 'A' : 'D')),
          predictedHomeGoals: mp.predHomeGoals ?? 0,
          predictedAwayGoals: mp.predAwayGoals ?? 0,
          predictedOutcome: mp.predictedOutcome === 'H' ? 'HOME_WIN' : (mp.predictedOutcome === 'A' ? 'AWAY_WIN' : 'DRAW'),
          homeWinProbability: mp.homeProb ?? 0.34,
          drawProbability: mp.drawProb ?? 0.32,
          awayWinProbability: mp.awayProb ?? 0.34,
          pureModelHomeProb: mp.homeProb ?? 0.34,
          pureModelDrawProb: mp.drawProb ?? 0.32,
          pureModelAwayProb: mp.awayProb ?? 0.34,
          expectedHomeGoals: mp.predHomeGoals ?? 1.0,
          expectedAwayGoals: mp.predAwayGoals ?? 1.0,
          bttsProbability: 0.5, over25Probability: 0.5,
          gradeResult,
          confidenceScore: Math.round(Math.max(mp.homeProb || 0, mp.drawProb || 0, mp.awayProb || 0) * 100),
          upsetAlert: false,
          derbyMatch: ht.rivalTeamIds.includes(at.id) || at.rivalTeamIds.includes(ht.id),
          valueBetNote: `Locked pre-kickoff prediction (${activeKey.replace('_', ' ')}): ${mp.predHomeGoals ?? 0}-${mp.predAwayGoals ?? 0} • Result: ${gradeResult}`,
          tacticalSummary: `Full-Time: ${ht.name} ${ent.actualHomeGoals ?? 0} - ${ent.actualAwayGoals ?? 0} ${at.name}. Pre-kickoff locked call was ${mp.predHomeGoals ?? 0} - ${mp.predAwayGoals ?? 0}.`,
          travelDistanceKm: haversineKm(ht.stadium.latitude, ht.stadium.longitude, at.stadium.latitude, at.stadium.longitude),
          contextSnapshot: ctx,
          weather: ctx ? {
            temperatureC: Number(ctx.tempC ?? 8),
            windSpeedKmh: Number(ctx.windKmh ?? 16),
            windGustKmh: Number(ctx.windKmh ?? 16) * 1.35,
            precipitationMm: Number(ctx.rainMm ?? 0),
            precipitationProbability: Number(ctx.rainMm ?? 0) > 0.5 ? 70 : 20,
            summary: ctx.weatherSummary || 'Pre-kickoff weather snapshot',
            source: 'Pre-Kickoff Snapshot'
          } : null,
          bookmakerOdds: ctx?.odds || null,
          allModelPredictions: ent.modelPredictions || null,
          allModelGrades: ent.modelGrades || null,
          topScorelines: [], factors: [], h2hRecentSummaries: [], homeInjuries: [], awayInjuries: [], relatedNews: []
        });
      });
    }

    completedRoundCards.sort((a, b) => (b.kickoffIso || '').localeCompare(a.kickoffIso || ''));
    if (gradedFixtureIds.size > 0) {
      roundPredictions = roundPredictions.filter(p => !gradedFixtureIds.has(p.fixtureId));
    }
    const liveRoundSummaries = [...roundTallies.values()]
      .sort((a, b) => b.round - a.round)
      .map(rt => ({
        ...rt,
        accuracyPercent: rt.graded ? Math.round((rt.correct / rt.graded) * 1000) / 10 : 0,
        exactPercent: rt.graded ? Math.round((rt.exact / rt.graded) * 1000) / 10 : 0
      }));

    const predictedHorizons = simulateAllHorizons(activeDataset, currentTable, learningReport, persisted.config);
    const predictedTable = predictedHorizons.length ? predictedHorizons[predictedHorizons.length - 1].rows : [];

    const favId = persisted.config.favouriteTeamId;
    const favouriteTeam = teamMap[favId] || activeDataset.teams[0];
    return {
      leagueName: activeDataset.leagueName,
      season: activeDataset.season,
      currentRound: displayRound,
      lastSyncedIso: activeDataset.lastSyncedIso,
      syncStatusSummary: activeDataset.syncStatusSummary,
      config: { ...persisted.config },
      teams: activeDataset.teams,
      roundPredictions,
      completedRoundCards,
      liveRoundSummaries,
      currentTable,
      predictedTable,
      predictedHorizons,
      learningReport,
      allInjuries: activeDataset.injuries,
      allNews: activeDataset.newsItems,
      favouriteTeam,
      favouriteCurrentStanding: currentTable.find(r => r.teamId === favouriteTeam.id),
      favouritePredictedRow: predictedTable.find(r => r.teamId === favouriteTeam.id),
      favouriteNextMatch: roundPredictions.find(p => p.homeTeamId === favouriteTeam.id || p.awayTeamId === favouriteTeam.id),
      favouriteInjuries: activeDataset.injuries.filter(i => i.teamId === favouriteTeam.id),
      favouriteNews: activeDataset.newsItems.filter(n => n.teamId === favouriteTeam.id),
      favouriteWeatherRecord: computeClubWeatherRecord(favouriteTeam.id, activeDataset.seasonResults),
      predictionLedger: activeDataset.predictionLedger || null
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

  async function syncLiveData() {
    const sources = [];
    const teamMap = Object.fromEntries(dataset.teams.map(t => [t.id, t]));
    const byEspnId = Object.fromEntries(dataset.teams.filter(t => t.espnId).map(t => [String(t.espnId), t]));

    const RAW_GH = 'https://raw.githubusercontent.com/tfjackson2000-sudo/championship-football-predictor/main/pc-html';
    async function fetchFreshestJson(relPath, tsField) {
      const bust = `?t=${Date.now()}`;
      const [rawRes, relRes] = await Promise.allSettled([
        fetch(`${RAW_GH}/${relPath}${bust}`).then(r => r.ok ? r.json() : null),
        fetch(`${relPath}${bust}`).then(r => r.ok ? r.json() : null)
      ]);
      const a = rawRes.status === 'fulfilled' ? rawRes.value : null;
      const b = relRes.status === 'fulfilled' ? relRes.value : null;
      if (a && b) return String(a[tsField] || '') >= String(b[tsField] || '') ? a : b;
      return a || b;
    }

    // 1. Load freshest automated 6-hourly live_intel.json (directly from GitHub main + local Pages fallback!)
    try {
      const intel = await fetchFreshestJson('live_intel.json', 'generatedIso');
      if (intel) {
        if (intel.currentRound) dataset.currentRound = intel.currentRound;
        if (intel.pointDeductions) dataset.pointDeductions = intel.pointDeductions;
        if (intel.eloRatings) {
          for (const [tid, elo] of Object.entries(intel.eloRatings)) {
            if (teamMap[tid]) teamMap[tid].eloRating = elo;
          }
        }
        if (intel.managers) {
          for (const [tid, m] of Object.entries(intel.managers)) {
            if (teamMap[tid]) {
              teamMap[tid].managerName = m.managerName;
              teamMap[tid].managerMatchesInCharge = m.managerMatchesInCharge;
              teamMap[tid].caretakerOrUnderPressure = !!m.caretakerOrUnderPressure;
            }
          }
        }
        if (intel.seasonResults?.length) dataset.seasonResults = intel.seasonResults;
        if (intel.remainingFixtures?.length) dataset.remainingFixtures = intel.remainingFixtures;
        if (intel.upcomingRoundFixtures?.length) {
          dataset.upcomingRoundFixtures = intel.upcomingRoundFixtures.map(f => ({
            ...f,
            weather: f.weather || { temperatureC: 7.2, windSpeedKmh: 20, windGustKmh: 32, precipitationMm: 1.5, precipitationProbability: 45, conditionCode: 'CLOUDY', summary: 'Syncing Weather...', source: 'Baseline' },
            odds: f.odds || synthesizeOdds(teamMap[f.homeTeamId], teamMap[f.awayTeamId], intel.generatedIso)
          }));
        }
        if (Array.isArray(intel.injuries)) dataset.injuries = intel.injuries;
        if (Array.isArray(intel.newsItems) && intel.newsItems.length) dataset.newsItems = intel.newsItems;
        sources.push(`Auto Intel (${dataset.seasonResults.length} results, ${dataset.remainingFixtures.length} future fixtures, ${dataset.injuries.length} auto-injuries, ${dataset.newsItems.length} BBC/ESPN headlines)`);
      }
    } catch (_) {}

    // 1b. Load freshest Locked-Before-Kickoff Live Prediction Ledger (prediction_ledger.json)
    try {
      const ledger = await fetchFreshestJson('prediction_ledger.json', 'lastUpdatedIso');
      if (ledger) {
        dataset.predictionLedger = ledger;
      }
    } catch (_) {}

    // 1c. Real-time ESPN live full-time grading (so matches that JUST finished grade immediately without waiting up to 6h for the bot!)
    try {
      const fmtDay = d => d.toISOString().slice(0, 10).replace(/-/g, '');
      const nowD = new Date();
      const yestD = new Date(nowD.getTime() - 86400000);
      const dayResponses = await Promise.allSettled([
        fetch(`https://site.api.espn.com/apis/site/v2/sports/soccer/eng.2/scoreboard?dates=${fmtDay(yestD)}`),
        fetch(`https://site.api.espn.com/apis/site/v2/sports/soccer/eng.2/scoreboard?dates=${fmtDay(nowD)}`)
      ]);
      let liveGradedNow = 0;
      for (const dr of dayResponses) {
        if (dr.status !== 'fulfilled' || !dr.value.ok) continue;
        const sb = await dr.value.json();
        for (const ev of (sb.events || [])) {
          const comp = ev.competitions?.[0];
          if (comp?.status?.type?.name !== 'STATUS_FULL_TIME') continue;
          const fid = `espn_${ev.id}`;
          const hc = (comp.competitors || []).find(c => c.homeAway === 'home');
          const ac = (comp.competitors || []).find(c => c.homeAway === 'away');
          const hClub = hc ? byEspnId[String(hc.team?.id || '')] : null;
          const aClub = ac ? byEspnId[String(ac.team?.id || '')] : null;
          if (!hClub || !aClub) continue;
          const hg = Math.round(Number(typeof hc.score === 'object' ? hc.score?.value : hc.score) || 0);
          const ag = Math.round(Number(typeof ac.score === 'object' ? ac.score?.value : ac.score) || 0);
          const dIso = (ev.date || '').slice(0, 10);

          // Remove from upcoming if still listed
          dataset.upcomingRoundFixtures = dataset.upcomingRoundFixtures.filter(f => f.id !== fid);
          if (!dataset.seasonResults.some(r => r.homeTeamId === hClub.id && r.awayTeamId === aClub.id && r.dateIso === dIso)) {
            dataset.seasonResults.push({
              dateIso: dIso, season: '2026/27', round: dataset.currentRound,
              homeTeamId: hClub.id, awayTeamId: aClub.id, homeGoals: hg, awayGoals: ag,
              homeShotsOnTarget: hg + 3, awayShotsOnTarget: ag + 2, weatherTag: 'DRY'
            });
          }

          // Grade ungraded ledger entry on the spot!
          const ent = dataset.predictionLedger?.entries?.[fid];
          if (ent && ent.status !== 'GRADED' && ent.modelPredictions) {
            const act = hg > ag ? 'H' : (ag > hg ? 'A' : 'D');
            const yh = act === 'H' ? 1 : 0, yd = act === 'D' ? 1 : 0, ya = act === 'A' ? 1 : 0;
            ent.status = 'GRADED';
            ent.gradedAtIso = new Date().toISOString();
            ent.actualHomeGoals = hg;
            ent.actualAwayGoals = ag;
            ent.actualOutcome = act;
            ent.modelGrades = {};
            for (const [mid, mp] of Object.entries(ent.modelPredictions)) {
              const hit = mp.predictedOutcome === act;
              const ex = mp.predHomeGoals === hg && mp.predAwayGoals === ag;
              const cl = hit && (Math.abs(mp.predHomeGoals - hg) + Math.abs(mp.predAwayGoals - ag) <= 1);
              const br = (mp.homeProb - yh) ** 2 + (mp.drawProb - yd) ** 2 + (mp.awayProb - ya) ** 2;
              ent.modelGrades[mid] = { outcomeCorrect: hit, exactScoreCorrect: ex, closeScoreCorrect: cl, brierError: Math.round(br * 1000) / 1000 };
            }
            liveGradedNow++;
          }
        }
      }
      if (liveGradedNow > 0 && dataset.predictionLedger) {
        const ents = Object.values(dataset.predictionLedger.entries || {});
        dataset.predictionLedger.totalGraded = ents.filter(e => e.status === 'GRADED').length;
        dataset.predictionLedger.totalPending = ents.filter(e => e.status !== 'GRADED').length;
        for (const s of (dataset.predictionLedger.liveModelSummary || [])) {
          let n = 0, hits = 0, exs = 0, cls = 0, bSum = 0;
          for (const e of ents) {
            if (e.status !== 'GRADED') continue;
            const g = e.modelGrades?.[s.modelId];
            if (!g) continue;
            n++; if (g.outcomeCorrect) hits++; if (g.exactScoreCorrect) exs++; if (g.closeScoreCorrect) cls++; bSum += g.brierError;
          }
          s.gradedMatches = n; s.outcomesCorrect = hits;
          s.accuracyPercent = n ? Math.round((hits / n) * 1000) / 10 : 0;
          s.exactScorePercent = n ? Math.round((exs / n) * 1000) / 10 : 0;
          s.closeScorePercent = n ? Math.round((cls / n) * 1000) / 10 : 0;
          s.brierScore = n ? Math.round((bSum / n) * 1000) / 1000 : 0;
        }
      }
    } catch (_) {}

    // 2. Refresh freshest live standings & upcoming DraftKings odds directly from ESPN API
    try {
      const stResp = await fetch('https://site.api.espn.com/apis/v2/sports/soccer/eng.2/standings');
      if (stResp.ok) {
        const stJson = await stResp.json();
        const entries = stJson?.children?.[0]?.standings?.entries || [];
        const liveDeds = {};
        for (const e of entries) {
          const club = byEspnId[String(e.team?.id || '')];
          if (!club) continue;
          const stats = Object.fromEntries((e.stats || []).map(s => [s.name, Number(s.value || 0)]));
          const gp = Math.round(stats.gamesPlayed || 0);
          const pts = Math.round(stats.points || 0);
          const gd = Math.round(stats.pointDifferential || 0);
          const ded = Math.round(Math.abs(stats.deductions || 0));
          if (ded > 0) liveDeds[club.id] = ded;
          if (gp >= 4) {
            club.eloRating = Math.round(Math.max(1340, Math.min(1720, 1500 + ((pts + ded) / gp - 1.38) * 140 + (gd / gp) * 35)));
          }
        }
        if (entries.length) {
          dataset.pointDeductions = liveDeds;
          sources.push('ESPN Live Table');
        }
      }
    } catch (_) {}

    // 3. Live Open-Meteo Stadium Weather for every upcoming round fixture
    let liveWeatherCount = 0;
    await Promise.all(dataset.upcomingRoundFixtures.map(async f => {
      const home = teamMap[f.homeTeamId];
      if (!home) return;
      try {
        const url = `https://api.open-meteo.com/v1/forecast?latitude=${home.stadium.latitude}&longitude=${home.stadium.longitude}&daily=weather_code,temperature_2m_max,precipitation_sum,precipitation_probability_max,wind_speed_10m_max,wind_gusts_10m_max&timezone=Europe%2FLondon&forecast_days=7`;
        const resp = await fetch(url);
        if (!resp.ok) return;
        const d = (await resp.json()).daily;
        if (!d || !d.time) return;
        const idx = Math.max(0, d.time.indexOf((f.kickoffIso || '').slice(0, 10)));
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

    dataset.lastSyncedIso = new Date().toISOString();
    dataset.syncStatusSummary = sources.length
      ? `Auto-synced (${new Date().toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' })}): ${sources.join(' • ')}`
      : 'Offline mode — baseline loaded';
    return buildSnapshot();
  }

  return {
    FACTOR_DEFS,
    getSnapshot: () => buildSnapshot(),
    syncLiveData,
    setFavouriteTeam: id => { persisted.config.favouriteTeamId = id; savePersisted(persisted); return buildSnapshot(); },
    updateConfig: cfg => { persisted.config = { ...persisted.config, ...cfg }; savePersisted(persisted); return buildSnapshot(); },
    toggleFactor: (key, enabled) => { persisted.config[key] = !!enabled; savePersisted(persisted); return buildSnapshot(); },
    applyModelProfile: profileId => {
      const id = profileId || 'ADAPTIVE_LEARNER';
      FACTOR_DEFS.forEach(d => { persisted.config[d.key] = true; });
      Object.assign(persisted.config, {
        activeModelProfile: id,
        formWeight: 1.15, homeAwayWeight: 1.10, h2hWeight: 0.85,
        injuryWeight: 1.10, managerNewsWeight: 1.00, weatherWeight: 0.95,
        bookmakerBlendWeight: 0.25, wildcardWeight: 0.80, enableSelfLearning: true
      });
      if (id === 'BALANCED') {
        persisted.config.enableSelfLearning = false;
      } else if (id === 'FORM_MOMENTUM') {
        Object.assign(persisted.config, { formWeight: 1.75, homeAwayWeight: 1.25, h2hWeight: 0.50, weatherWeight: 0.70, wildcardWeight: 0.65, enableSelfLearning: false });
      } else if (id === 'ELO_POWER') {
        Object.assign(persisted.config, { formWeight: 0.45, homeAwayWeight: 0.75, h2hWeight: 1.20, weatherWeight: 0.55, wildcardWeight: 0.40, enableFloodlightQuirks: false, enableSelfLearning: false });
      } else if (id === 'FORTRESS_TRAVEL') {
        Object.assign(persisted.config, { homeAwayWeight: 1.75, formWeight: 0.90, weatherWeight: 1.10, wildcardWeight: 1.45, enableSelfLearning: false });
      } else if (id === 'WEATHER_GRIT') {
        Object.assign(persisted.config, { weatherWeight: 1.85, wildcardWeight: 1.55, formWeight: 0.85, homeAwayWeight: 1.00, bookmakerBlendWeight: 0.15, enableSelfLearning: false });
      }
      savePersisted(persisted);
      return buildSnapshot();
    },
    computeClubWeatherRecord,
    applyPreset: mode => {
      if (mode === 'ALL') {
        FACTOR_DEFS.forEach(d => { persisted.config[d.key] = true; });
      } else if (mode === 'PURE_FOOTBALL') {
        FACTOR_DEFS.forEach(d => { persisted.config[d.key] = true; });
        persisted.config.enableBookmakerOdds = false;
        persisted.config.enableFloodlightQuirks = false;
      }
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
      persisted = { config: { ...defaultConfig(), favouriteTeamId: fav }, customOddsByFixtureId: {} };
      savePersisted(persisted);
      return buildSnapshot();
    }
  };
})();
