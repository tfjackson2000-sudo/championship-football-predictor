let snapshot = null;
let predFilter = 'ALL';
let predSort = 'KICKOFF';
let resultsRoundFilter = 'ALL';
let resultsOutcomeFilter = 'ALL';
let resultsSort = 'NEWEST';
let selectedHorizonId = 'CURRENT';
let selectedTableBacktestId = null;
let modelChartMetric = 'ACCURACY';
let activeModalFixtureId = null;

function setModelChartMetric(metric) {
  modelChartMetric = metric;
  renderLearningTab();
}

function activateModelProfile(profileId) {
  snapshot = ChampionshipEngine.applyModelProfile(profileId);
  renderAll();
}

function weatherTagBadge(tag) {
  const u = String(tag || 'DRY').toUpperCase();
  if (u === 'WET_WINDY') return '<span class="badge upset" title="Heavy rain + high wind">⛈️ Wet+Wind</span>';
  if (u === 'WET' || u === 'HEAVY_RAIN') return '<span class="badge" style="color:#38bdf8;" title="Rainy / heavy pitch">🌧️ Wet</span>';
  if (u === 'WINDY') return '<span class="badge" style="color:#f59e0b;" title="Gusty winds">💨 Windy</span>';
  if (u === 'COLD') return '<span class="badge" style="color:#93c5fd;" title="Cold pitch">❄️ Cold</span>';
  return '<span class="badge" style="opacity:0.75;" title="Dry / mild conditions">☀️ Dry</span>';
}

function loadSnapshot() {
  snapshot = ChampionshipEngine.getSnapshot();
  renderAll();
}

function renderAll() {
  if (!snapshot) return;
  const activeCount = ChampionshipEngine.FACTOR_DEFS.filter(d => snapshot.config[d.key]).length;
  const activeModelObj = (snapshot.learningReport?.modelComparisons || []).find(m => m.modelId === (snapshot.config.activeModelProfile || 'ADAPTIVE_LEARNER'));
  const activeModelLabel = activeModelObj ? activeModelObj.modelName : 'Adaptive Self-Learner';
  document.getElementById('headerTitle').textContent = `${snapshot.leagueName} Predictor`;
  document.getElementById('headerSub').textContent = `${snapshot.season} • Round ${snapshot.currentRound} • ${activeModelLabel} • ${activeCount}/${ChampionshipEngine.FACTOR_DEFS.length} Factors`;
  document.getElementById('syncBanner').textContent = snapshot.syncStatusSummary || 'Ready';
  document.getElementById('roundHeading').textContent = `Round ${snapshot.currentRound} Match Predictions`;
  document.getElementById('activeFactorCount').textContent = `${activeCount}/${ChampionshipEngine.FACTOR_DEFS.length}`;

  if (snapshot.favouriteTeam) {
    document.getElementById('favPillLabel').textContent = snapshot.favouriteTeam.name;
    document.getElementById('favDot').style.background = snapshot.favouriteTeam.primaryColorHex || '#f59e0b';
  }

  const totalGraded = (snapshot.completedRoundCards || []).length;
  const tabBtnResults = document.getElementById('tabBtnResults');
  if (tabBtnResults) {
    tabBtnResults.textContent = totalGraded > 0 ? `✅ Previous Results (${totalGraded})` : '✅ Previous Results';
  }

  populateTeamDropdowns();
  renderPredictions();
  renderResultsTab();
  renderLeagueTable();
  renderFavouriteHub();
  renderLearningTab();
  renderLiveIntel();
  renderSettingsAndToggles();

  if (activeModalFixtureId) {
    const match = snapshot.roundPredictions.find(p => p.fixtureId === activeModalFixtureId)
      || (snapshot.completedRoundCards || []).find(p => p.fixtureId === activeModalFixtureId);
    if (match) renderMatchModal(match);
  }
}

function switchTab(tab) {
  document.querySelectorAll('.tab-btn').forEach(b => b.classList.toggle('active', b.dataset.tab === tab));
  document.querySelectorAll('.tab-panel').forEach(p => p.classList.toggle('active', p.id === `tab-${tab}`));
}

function openResultsForRound(rnd, ev) {
  if (ev) ev.stopPropagation();
  resultsRoundFilter = String(rnd || 'ALL');
  switchTab('results');
  renderResultsTab();
}

function setPredictionFilter(mode) {
  predFilter = mode;
  ['All', 'Upset', 'Value', 'Fav'].forEach(k => {
    const el = document.getElementById('filter' + k);
    if (el) el.classList.toggle('active', mode === k.toUpperCase());
  });
  renderPredictions();
}

function setResultsRoundFilter(rnd) {
  resultsRoundFilter = String(rnd || 'ALL');
  const sel = document.getElementById('resRoundSelect');
  if (sel && sel.value !== resultsRoundFilter) sel.value = resultsRoundFilter;
  renderResultsTab();
}

function setResultsOutcomeFilter(mode) {
  resultsOutcomeFilter = mode;
  const map = { ALL: 'resFilterAll', EXACT: 'resFilterExact', CORRECT: 'resFilterCorrect', WRONG: 'resFilterWrong', FAV: 'resFilterFav' };
  Object.entries(map).forEach(([k, id]) => {
    const el = document.getElementById(id);
    if (el) el.classList.toggle('active', k === mode);
  });
  renderResultsTab();
}

function setResultsSort(mode) {
  resultsSort = mode;
  renderResultsTab();
}

function setPredictionSort(mode) {
  predSort = mode;
  renderPredictions();
}

function selectHorizon(id) {
  selectedHorizonId = id;
  renderLeagueTable();
}

function populateTeamDropdowns() {
  const favId = snapshot.config.favouriteTeamId;
  ['favSelect', 'settingsFavSelect'].forEach(selId => {
    const el = document.getElementById(selId);
    if (!el) return;
    el.innerHTML = snapshot.teams
      .slice()
      .sort((a, b) => a.name.localeCompare(b.name))
      .map(t => `<option value="${t.id}">${esc(t.name)}</option>`)
      .join('');
    el.value = favId;
  });
}

function fmtDist(km) {
  const useMiles = snapshot?.config?.useMiles !== false;
  return useMiles ? `${Math.round(km * 0.621371)} mi` : `${Math.round(km)} km`;
}

function fmtWind(kmh) {
  const useMiles = snapshot?.config?.useMiles !== false;
  return useMiles ? `${Math.round(kmh * 0.621371)} mph` : `${Math.round(kmh)} km/h`;
}

function fmtOdds(dec) {
  if (!snapshot?.config?.useFractionalOdds) return Number(dec).toFixed(2);
  const net = Math.max(0.05, Number(dec) - 1);
  const denoms = [1, 2, 4, 5, 8, 10];
  let bestN = 1, bestD = 1, bestErr = Infinity;
  for (const d of denoms) {
    const n = Math.max(1, Math.round(net * d));
    const err = Math.abs(n / d - net);
    if (err < bestErr) { bestErr = err; bestN = n; bestD = d; }
  }
  const gcd = (a, b) => b ? gcd(b, a % b) : a;
  const g = gcd(bestN, bestD);
  return `${bestN / g}/${bestD / g}`;
}

function getMatchLockInfo(fixtureId, kickoffIso) {
  const entry = snapshot?.predictionLedger?.entries?.[fixtureId] || null;
  if (!entry) return { state: 'UNLOGGED', badgeHtml: '', detailText: 'Not yet logged in the 6-hourly pre-kickoff ledger.' };
  const koMs = kickoffIso ? Date.parse(kickoffIso) : NaN;
  const freezeMs = !isNaN(koMs) ? (koMs - 60 * 60 * 1000) : NaN;
  const pastFreeze = !isNaN(freezeMs) && Date.now() >= freezeMs;

  if (entry.status === 'GRADED') {
    return {
      state: 'GRADED',
      entry,
      badgeHtml: `<span class="badge conf" title="Graded against frozen pre-kickoff call">✅ GRADED</span>`,
      detailText: `✅ Graded against frozen pre-kickoff call (logged ${formatUkDateTime(entry.lockedAtIso)} UTC).`
    };
  }
  if (entry.status === 'LOCKED' || entry.status === 'AWAITING_RESULT' || pastFreeze) {
    const frozenAt = entry.frozenAtIso || entry.lastPreKickoffRefreshIso || entry.lockedAtIso;
    return {
      state: 'LOCKED',
      entry,
      badgeHtml: `<span class="badge value" title="Permanently locked pre-kickoff (${formatUkDateTime(frozenAt)} UTC)">🔒 LOCKED</span>`,
      detailText: `🔒 Permanently locked pre-kickoff (${formatUkDateTime(frozenAt)} UTC) — frozen 1 hour before kickoff & cannot be altered.`
    };
  }
  return {
    state: 'PROVISIONAL',
    entry,
    badgeHtml: `<span class="badge" style="color:var(--sky);border-color:rgba(56,189,248,0.45);" title="Provisional prediction (updated ${formatUkDateTime(entry.lastPreKickoffRefreshIso || entry.lockedAtIso)} UTC) — permanently locks 1h before kickoff">🔄 PROVISIONAL</span>`,
    detailText: `🔄 Provisional prediction (updated ${formatUkDateTime(entry.lastPreKickoffRefreshIso || entry.lockedAtIso)} UTC). Auto-updates for late injury, weather & odds news until 1 hour before kickoff, then locks permanently.`
  };
}

function computeBenchmarkComparison(cards) {
  const n = (cards || []).length;
  if (!n) return null;
  const predHits = cards.filter(c => c.gradeResult === 'EXACT' || c.gradeResult === 'CORRECT').length;
  const predExact = cards.filter(c => c.gradeResult === 'EXACT').length;

  let favHits = 0, favExact = 0;
  for (const c of cards) {
    const hg = Number(c.actualHomeGoals ?? 0);
    const ag = Number(c.actualAwayGoals ?? 0);
    const act = hg > ag ? 'H' : (ag > hg ? 'A' : 'D');
    const odds = c.bookmakerOdds || c.contextSnapshot?.odds || null;
    let fOut = 'H', fH = 1, fA = 0;
    if (odds && Number(odds.homeWinOdds) > 1.01 && Number(odds.awayWinOdds) > 1.01) {
      const ho = Number(odds.homeWinOdds), dw = Number(odds.drawOdds || 3.3), ao = Number(odds.awayWinOdds);
      if (ho <= ao && ho <= dw) { fOut = 'H'; fH = 1; fA = 0; }
      else if (ao < ho && ao <= dw) { fOut = 'A'; fH = 0; fA = 1; }
      else { fOut = 'D'; fH = 1; fA = 1; }
    }
    if (fOut === act) favHits++;
    if (hg === fH && ag === fA) favExact++;
  }

  const randHitsRound = Math.round(n / 3);
  const randExactRound = Math.round(n / 16);
  const randHitPct = 100 / 3;
  const randExactPct = 100 / 16;

  return {
    n,
    predHits, predExact,
    predHitPct: (predHits / n) * 100,
    predExactPct: (predExact / n) * 100,
    favHits, favExact,
    favHitPct: (favHits / n) * 100,
    favExactPct: (favExact / n) * 100,
    randHitsRound, randExactRound,
    randHitPct, randExactPct
  };
}

function buildResultsBenchmarkHtml(cards, scopeLabel) {
  const bm = computeBenchmarkComparison(cards);
  if (!bm) return '';

  const activeModelObj = (snapshot.learningReport?.modelComparisons || []).find(
    m => m.modelId === (snapshot.config.activeModelProfile || 'ADAPTIVE_LEARNER')
  );
  const modelName = activeModelObj ? activeModelObj.modelName : 'Adaptive Self-Learner';

  const diffRandHits = bm.predHits - bm.randHitsRound;
  const diffRandPct = bm.predHitPct - bm.randHitPct;
  const diffRandEx = bm.predExact - bm.randExactRound;

  let leadPart;
  if (diffRandPct >= 0.5) {
    leadPart = `✓ Beating a Random Guess by +${diffRandPct.toFixed(1)}% (${diffRandHits >= 0 ? '+' + diffRandHits : diffRandHits} results${diffRandEx > 0 ? ' & +' + diffRandEx + ' exact scores' : ''})`;
  } else if (diffRandPct <= -0.5) {
    leadPart = `⚠ Upset-heavy spell: ${diffRandPct.toFixed(1)}% vs Random Guess (${bm.predHits} vs ~${bm.randHitsRound} results)`;
  } else {
    leadPart = `→ Level with Random Guess on results (${bm.predHits} vs ~${bm.randHitsRound})${diffRandEx > 0 ? ', ahead +' + diffRandEx + ' on exact scores' : ''}`;
  }

  let favPart;
  if (bm.predHits > bm.favHits) {
    favPart = ` — and ahead of the Bookie Favourite (+${bm.predHits - bm.favHits} results; ${bm.predExact} vs ${bm.favExact} exact scores).`;
  } else if (bm.predHits === bm.favHits) {
    if (bm.predExact > bm.favExact) {
      favPart = ` — matching the Bookie Favourite on results (${bm.predHits}/${bm.n}) while beating it on exact scores (${bm.predExact} vs ${bm.favExact}).`;
    } else if (bm.predExact === bm.favExact) {
      favPart = ` — matching the Bookie Favourite on both results (${bm.predHits}/${bm.n}) and exact scores (${bm.predExact}/${bm.n}).`;
    } else {
      favPart = ` — matching the Bookie Favourite on results (${bm.predHits}/${bm.n}; exact scores ${bm.predExact} vs ${bm.favExact}).`;
    }
  } else {
    favPart = ` — vs ${bm.favHits}/${bm.n} (${bm.favHitPct.toFixed(1)}%) for the Bookie Favourite (exact scores: ${bm.predExact} vs ${bm.favExact}).`;
  }

  const verdictColor = diffRandPct >= 0 ? 'var(--emerald)' : '#fca5a5';

  return `
    <div class="benchmark-card">
      <div class="benchmark-head">
        <div>
          <div style="font-size:0.98rem;font-weight:800;">🧠 Informed Predictor vs 📊 Bookie Favourite vs 🎲 Random Guess</div>
          <div style="font-size:0.84rem;color:${verdictColor};font-weight:600;margin-top:3px;">${esc(leadPart + favPart)}</div>
        </div>
        <span class="badge">${esc(scopeLabel)} • ${bm.n} Matches</span>
      </div>

      <div class="benchmark-grid">
        <div class="bench-col bench-highlight">
          <div class="bench-title">
            <span>🧠 Our Predictor</span>
            <span class="badge conf">${esc(modelName)}</span>
          </div>
          <div class="bench-sub">18-factor locked pre-kickoff call (form, Elo, injuries, weather &amp; odds)</div>
          <div class="bench-metric-row">
            <span>✅ Correct Result</span>
            <strong style="color:var(--emerald);">${bm.predHitPct.toFixed(1)}% <span class="muted">(${bm.predHits}/${bm.n})</span></strong>
          </div>
          <div class="bench-bar-track"><div class="bench-bar-fill" style="width:${Math.min(100, bm.predHitPct).toFixed(1)}%;background:var(--emerald);"></div></div>
          <div class="bench-metric-row" style="margin-bottom:4px;">
            <span>🎯 Exact Score</span>
            <strong style="color:var(--gold);">${bm.predExactPct.toFixed(1)}% <span class="muted">(${bm.predExact}/${bm.n})</span></strong>
          </div>
          <div class="bench-bar-track" style="margin-bottom:0;"><div class="bench-bar-fill" style="width:${Math.min(100, bm.predExactPct * 2.5).toFixed(1)}%;background:var(--gold);"></div></div>
        </div>

        <div class="bench-col">
          <div class="bench-title">
            <span>📊 Bookie Favourite</span>
            <span class="badge">Market Pick</span>
          </div>
          <div class="bench-sub">Standard informed pick: always backing pre-match lowest odds (1-0 / 0-1)</div>
          <div class="bench-metric-row">
            <span>✅ Correct Result</span>
            <strong style="color:var(--sky);">${bm.favHitPct.toFixed(1)}% <span class="muted">(${bm.favHits}/${bm.n})</span></strong>
          </div>
          <div class="bench-bar-track"><div class="bench-bar-fill" style="width:${Math.min(100, bm.favHitPct).toFixed(1)}%;background:var(--sky);"></div></div>
          <div class="bench-metric-row" style="margin-bottom:4px;">
            <span>🎯 Exact Score</span>
            <strong>${bm.favExactPct.toFixed(1)}% <span class="muted">(${bm.favExact}/${bm.n})</span></strong>
          </div>
          <div class="bench-bar-track" style="margin-bottom:0;"><div class="bench-bar-fill" style="width:${Math.min(100, bm.favExactPct * 2.5).toFixed(1)}%;background:var(--sky);opacity:0.7;"></div></div>
        </div>

        <div class="bench-col">
          <div class="bench-title">
            <span>🎲 Random Guess</span>
            <span class="badge" style="opacity:0.8;">Pure Chance</span>
          </div>
          <div class="bench-sub">Blind 1-in-3 H/D/A guess &amp; random 0–3 goals scoreline (1-in-16)</div>
          <div class="bench-metric-row">
            <span>✅ Correct Result</span>
            <strong class="muted">${bm.randHitPct.toFixed(1)}% <span>(~${bm.randHitsRound}/${bm.n})</span></strong>
          </div>
          <div class="bench-bar-track"><div class="bench-bar-fill" style="width:${bm.randHitPct.toFixed(1)}%;background:#64748b;"></div></div>
          <div class="bench-metric-row" style="margin-bottom:4px;">
            <span>🎯 Exact Score</span>
            <strong class="muted">${bm.randExactPct.toFixed(1)}% <span>(~${bm.randExactRound}/${bm.n})</span></strong>
          </div>
          <div class="bench-bar-track" style="margin-bottom:0;"><div class="bench-bar-fill" style="width:${(bm.randExactPct * 2.5).toFixed(1)}%;background:#64748b;"></div></div>
        </div>
      </div>
    </div>
  `;
}

function buildPostLaunchScorecardHtml(mode) {
  const allCompleted = snapshot.completedRoundCards || [];
  const totalGradedCount = allCompleted.length;
  const pending = snapshot.predictionLedger?.totalPending || (snapshot.roundPredictions ? snapshot.roundPredictions.length : 12);

  // Scope stats either to all post-launch fixtures (for front page) or selected round (in Results tab)
  const scoped = (mode === 'RESULTS' && resultsRoundFilter !== 'ALL')
    ? allCompleted.filter(c => String(c.round) === String(resultsRoundFilter))
    : allCompleted;

  if (totalGradedCount === 0) {
    return `
      <div class="kpi-box"><div class="kpi-label">🎯 Correct Score</div><div class="kpi-value" style="color:var(--gold);">—</div></div>
      <div class="kpi-box"><div class="kpi-label">✅ Correct Result</div><div class="kpi-value" style="color:var(--emerald);">—</div></div>
      <div class="kpi-box"><div class="kpi-label">❌ Wrong</div><div class="kpi-value" style="color:#fca5a5;">—</div></div>
      <div style="grid-column:1/-1;font-size:0.78rem;color:var(--muted);padding:0 2px;">🔒 Syncing post-launch results since 02/12/2026 (${pending} upcoming matches pending full-time)...</div>
    `;
  }

  const graded = scoped.length || totalGradedCount;
  const exactCnt = scoped.filter(c => c.gradeResult === 'EXACT').length;
  const hitCnt = scoped.filter(c => c.gradeResult === 'EXACT' || c.gradeResult === 'CORRECT').length;
  const wrongCnt = Math.max(0, graded - hitCnt);
  const exactPct = graded ? (exactCnt / graded) * 100 : 0;
  const hitPct = graded ? (hitCnt / graded) * 100 : 0;
  const wrongPct = Math.max(0, 100 - hitPct);
  const scopeNote = (mode === 'RESULTS' && resultsRoundFilter !== 'ALL')
    ? `Round ${resultsRoundFilter}`
    : 'Since Launch (02/12/2026)';

  const roundChips = (snapshot.liveRoundSummaries || []).map(rs => {
    const isSel = mode === 'RESULTS' && String(resultsRoundFilter) === String(rs.round);
    return `<button type="button" class="chip ${isSel ? 'active' : ''}" style="font-size:0.74rem;padding:3px 9px;" onclick="openResultsForRound('${rs.round}', event)">R${rs.round}: <strong style="color:var(--emerald);">${rs.correct}/${rs.graded}</strong> (${rs.accuracyPercent.toFixed(0)}%)${rs.exact > 0 ? ` • <strong style="color:var(--gold);">${rs.exact} Exact</strong>` : ''}</button>`;
  }).join('');

  const allChip = mode === 'RESULTS'
    ? `<button type="button" class="chip ${resultsRoundFilter === 'ALL' ? 'active' : ''}" style="font-size:0.74rem;padding:3px 9px;" onclick="setResultsRoundFilter('ALL')">All Rounds (${totalGradedCount})</button>`
    : '';

  const viewAllCta = mode === 'FRONT'
    ? `<span class="badge conf" style="margin-left:auto;font-size:0.76rem;padding:4px 10px;">✅ View All ${totalGradedCount} Previous Results →</span>`
    : '';

  return `
    <div class="kpi-box"><div class="kpi-label">🎯 Correct Score (${esc(scopeNote)})</div><div class="kpi-value" style="color:var(--gold);">${exactPct.toFixed(1)}% <span class="muted" style="font-size:0.82rem;">(${exactCnt}/${graded})</span></div></div>
    <div class="kpi-box"><div class="kpi-label">✅ Correct Result (${esc(scopeNote)})</div><div class="kpi-value" style="color:var(--emerald);">${hitPct.toFixed(1)}% <span class="muted" style="font-size:0.82rem;">(${hitCnt}/${graded})</span></div></div>
    <div class="kpi-box"><div class="kpi-label">❌ Wrong (${esc(scopeNote)})</div><div class="kpi-value" style="color:#fca5a5;">${wrongPct.toFixed(1)}% <span class="muted" style="font-size:0.82rem;">(${wrongCnt}/${graded})</span></div></div>
    <div style="grid-column:1/-1;display:flex;gap:6px;flex-wrap:wrap;align-items:center;padding:2px 2px 0;">
      <span class="muted" style="font-size:0.76rem;font-weight:600;">Since Launch:</span>
      ${allChip}
      ${roundChips}
      ${viewAllCta}
    </div>
  `;
}

function renderMatchCardHtml(p, favId) {
  const isFav = p.homeTeamId === favId || p.awayTeamId === favId;
  const hPct = Math.round(p.homeWinProbability * 100);
  const dPct = Math.round(p.drawProbability * 100);
  const aPct = Math.max(0, 100 - hPct - dPct);

  if (p.finished) {
    const gradeBadge = p.gradeResult === 'EXACT'
      ? '<span class="badge value">🎯 EXACT SCORE</span>'
      : (p.gradeResult === 'CORRECT'
        ? '<span class="badge conf">✅ CORRECT</span>'
        : '<span class="badge upset">❌ WRONG</span>');
    const cardCls = p.gradeResult === 'EXACT' ? 'finished-exact'
      : (p.gradeResult === 'CORRECT' ? 'finished-correct' : 'finished-wrong');
    return `
      <div class="match-card finished-card ${cardCls} ${isFav ? 'fav-match' : ''}" onclick="openMatchModal('${p.fixtureId}')">
        <div class="match-meta">
          <span>FT • R${p.round} • ${formatUkDateTime(p.kickoffIso)}</span>
          <div class="badges-row">
            ${p.derbyMatch ? '<span class="badge derby">DERBY</span>' : ''}
            ${gradeBadge}
          </div>
        </div>
        <div class="match-teams-row">
          <div class="team-col">
            <div class="crest" style="background:${p.homeColorHex}">${esc(p.homeShortName)}</div>
            <div class="team-name">${esc(p.homeTeamName)}</div>
          </div>
          <div class="score-pill">
            <div class="score-main" style="color:#f8fafc;">${p.actualHomeGoals} - ${p.actualAwayGoals}</div>
            <div class="score-xg">Pred ${p.predictedHomeGoals} - ${p.predictedAwayGoals}</div>
          </div>
          <div class="team-col away">
            <div class="team-name">${esc(p.awayTeamName)}</div>
            <div class="crest" style="background:${p.awayColorHex}">${esc(p.awayShortName)}</div>
          </div>
        </div>
        <div class="prob-bar">
          <div class="prob-h" style="width:${hPct}%"></div>
          <div class="prob-d" style="width:${dPct}%"></div>
          <div class="prob-a" style="width:${aPct}%"></div>
        </div>
        <div class="prob-labels">
          <span>${esc(p.homeShortName)} ${hPct}%</span>
          <span>Draw ${dPct}%</span>
          <span>${esc(p.awayShortName)} ${aPct}%</span>
        </div>
      </div>
    `;
  }

  const lockInfo = getMatchLockInfo(p.fixtureId, p.kickoffIso);
  return `
    <div class="match-card ${isFav ? 'fav-match' : ''}" onclick="openMatchModal('${p.fixtureId}')">
      <div class="match-meta">
        <span>R${p.round} • ${formatUkDateTime(p.kickoffIso)}</span>
        <div class="badges-row">
          ${p.derbyMatch ? '<span class="badge derby">DERBY</span>' : ''}
          ${lockInfo.badgeHtml}
          <span class="badge conf">${p.confidenceScore}%</span>
        </div>
      </div>

      <div class="match-teams-row">
        <div class="team-col">
          <div class="crest" style="background:${p.homeColorHex}">${esc(p.homeShortName)}</div>
          <div class="team-name">${esc(p.homeTeamName)}</div>
        </div>
        <div class="score-pill">
          <div class="score-main">${p.predictedHomeGoals} - ${p.predictedAwayGoals}</div>
        </div>
        <div class="team-col away">
          <div class="team-name">${esc(p.awayTeamName)}</div>
          <div class="crest" style="background:${p.awayColorHex}">${esc(p.awayShortName)}</div>
        </div>
      </div>

      <div class="prob-bar">
        <div class="prob-h" style="width:${hPct}%"></div>
        <div class="prob-d" style="width:${dPct}%"></div>
        <div class="prob-a" style="width:${aPct}%"></div>
      </div>
      <div class="prob-labels">
        <span>${esc(p.homeShortName)} ${hPct}%</span>
        <span>Draw ${dPct}%</span>
        <span>${esc(p.awayShortName)} ${aPct}%</span>
      </div>
    </div>
  `;
}

function renderPredictions() {
  const grid = document.getElementById('predictionsGrid');
  const favId = snapshot.config.favouriteTeamId;
  const strip = document.getElementById('headlineStatsStrip');
  if (strip) strip.innerHTML = buildPostLaunchScorecardHtml('FRONT');

  const allBtn = document.getElementById('filterAll');
  if (allBtn) allBtn.textContent = `All Upcoming (${(snapshot.roundPredictions || []).length})`;

  let items = (snapshot.roundPredictions || []).slice();
  if (predFilter === 'UPSET') items = items.filter(p => p.upsetAlert);
  else if (predFilter === 'VALUE') items = items.filter(p => p.valueBetNote && p.valueBetNote.startsWith('Value Edge'));
  else if (predFilter === 'FAV') items = items.filter(p => p.homeTeamId === favId || p.awayTeamId === favId);

  items.sort((a, b) => {
    if (predSort === 'FAV_FIRST') {
      const af = (a.homeTeamId === favId || a.awayTeamId === favId) ? 0 : 1;
      const bf = (b.homeTeamId === favId || b.awayTeamId === favId) ? 0 : 1;
      return af - bf || (a.kickoffIso || '').localeCompare(b.kickoffIso || '') || a.homeTeamName.localeCompare(b.homeTeamName);
    }
    if (predSort === 'CONFIDENCE') return b.confidenceScore - a.confidenceScore;
    if (predSort === 'UPSET') {
      const au = a.upsetAlert ? 1 : 0, bu = b.upsetAlert ? 1 : 0;
      return bu - au || a.confidenceScore - b.confidenceScore;
    }
    if (predSort === 'GOALS') return (b.expectedHomeGoals + b.expectedAwayGoals) - (a.expectedHomeGoals + a.expectedAwayGoals);
    if (predSort === 'ALPHA') return a.homeTeamName.localeCompare(b.homeTeamName);
    return (a.kickoffIso || '').localeCompare(b.kickoffIso || '') || a.homeTeamName.localeCompare(b.homeTeamName);
  });

  if (items.length === 0) {
    grid.innerHTML = `<div class="card"><p class="muted">No upcoming matches match this filter right now. Check <strong>✅ Previous Results</strong> for completed fixtures.</p></div>`;
    return;
  }
  grid.innerHTML = items.map(p => renderMatchCardHtml(p, favId)).join('');
}

function renderResultsTab() {
  const grid = document.getElementById('resultsGrid');
  if (!grid) return;
  const favId = snapshot.config.favouriteTeamId;
  const allCompleted = (snapshot.completedRoundCards || []).slice();
  const availRounds = [...new Set(allCompleted.map(c => Number(c.round)))].sort((a, b) => b - a);
  if (resultsRoundFilter !== 'ALL' && !availRounds.includes(Number(resultsRoundFilter))) {
    resultsRoundFilter = 'ALL';
  }

  // Populate Round selector dropdown
  const roundSel = document.getElementById('resRoundSelect');
  if (roundSel) {
    roundSel.innerHTML = `<option value="ALL">All Rounds Since Launch (${allCompleted.length})</option>`
      + availRounds.map(r => {
        const rs = (snapshot.liveRoundSummaries || []).find(x => x.round === r);
        const sub = rs ? `${rs.correct}/${rs.graded} hit` : `${allCompleted.filter(c => c.round === r).length} games`;
        return `<option value="${r}">Round ${r} (${sub})</option>`;
      }).join('');
    roundSel.value = String(resultsRoundFilter);
  }

  const strip = document.getElementById('resultsStatsStrip');
  if (strip) strip.innerHTML = buildPostLaunchScorecardHtml('RESULTS');

  const roundFiltered = resultsRoundFilter === 'ALL'
    ? allCompleted
    : allCompleted.filter(c => Number(c.round) === Number(resultsRoundFilter));

  const benchEl = document.getElementById('resultsBenchmarkCard');
  if (benchEl) {
    const scopeLbl = resultsRoundFilter === 'ALL' ? 'Since Launch (02/12/2026)' : `Round ${resultsRoundFilter}`;
    benchEl.innerHTML = buildResultsBenchmarkHtml(roundFiltered, scopeLbl);
  }

  const heading = document.getElementById('resultsHeading');
  if (heading) {
    heading.textContent = resultsRoundFilter === 'ALL'
      ? `Previous Results Since App Launch (${allCompleted.length} Matches)`
      : `Round ${resultsRoundFilter} Results & Locked Predictions (${roundFiltered.length} Matches)`;
  }

  // Update verdict filter button counts
  const exactCnt = roundFiltered.filter(c => c.gradeResult === 'EXACT').length;
  const corrCnt = roundFiltered.filter(c => c.gradeResult === 'EXACT' || c.gradeResult === 'CORRECT').length;
  const wrongCnt = roundFiltered.filter(c => c.gradeResult === 'WRONG').length;
  const setTxt = (id, t) => { const el = document.getElementById(id); if (el) el.textContent = t; };
  setTxt('resFilterAll', `All (${roundFiltered.length})`);
  setTxt('resFilterExact', `🎯 Exact (${exactCnt})`);
  setTxt('resFilterCorrect', `✅ Correct (${corrCnt})`);
  setTxt('resFilterWrong', `❌ Wrong (${wrongCnt})`);

  let shown = roundFiltered.slice();
  if (resultsOutcomeFilter === 'EXACT') shown = shown.filter(c => c.gradeResult === 'EXACT');
  else if (resultsOutcomeFilter === 'CORRECT') shown = shown.filter(c => c.gradeResult === 'EXACT' || c.gradeResult === 'CORRECT');
  else if (resultsOutcomeFilter === 'WRONG') shown = shown.filter(c => c.gradeResult === 'WRONG');
  else if (resultsOutcomeFilter === 'FAV') shown = shown.filter(c => c.homeTeamId === favId || c.awayTeamId === favId);

  const verdictRank = g => g === 'EXACT' ? 0 : (g === 'CORRECT' ? 1 : 2);
  shown.sort((a, b) => {
    if (resultsSort === 'OLDEST') return (a.kickoffIso || '').localeCompare(b.kickoffIso || '') || a.homeTeamName.localeCompare(b.homeTeamName);
    if (resultsSort === 'FAV_FIRST') {
      const af = (a.homeTeamId === favId || a.awayTeamId === favId) ? 0 : 1;
      const bf = (b.homeTeamId === favId || b.awayTeamId === favId) ? 0 : 1;
      return af - bf || (b.kickoffIso || '').localeCompare(a.kickoffIso || '');
    }
    if (resultsSort === 'VERDICT') return verdictRank(a.gradeResult) - verdictRank(b.gradeResult) || (b.kickoffIso || '').localeCompare(a.kickoffIso || '');
    if (resultsSort === 'CONFIDENCE') return b.confidenceScore - a.confidenceScore || (b.kickoffIso || '').localeCompare(a.kickoffIso || '');
    if (resultsSort === 'ALPHA') return a.homeTeamName.localeCompare(b.homeTeamName);
    return (b.kickoffIso || '').localeCompare(a.kickoffIso || '') || a.homeTeamName.localeCompare(b.homeTeamName);
  });

  if (shown.length === 0) {
    grid.innerHTML = `<div class="card"><p class="muted">${allCompleted.length === 0 ? 'Syncing live post-launch results since 02/12/2026...' : 'No completed matches match this filter.'}</p></div>`;
    return;
  }
  grid.innerHTML = shown.map(p => renderMatchCardHtml(p, favId)).join('');
}

function renderLeagueTable() {
  const bar = document.getElementById('horizonBar');
  const horizons = snapshot.predictedHorizons || [];
  const pills = [{ id: 'CURRENT', label: 'Current Table' }, ...horizons.map(h => ({ id: h.id, label: h.label }))];
  if (!pills.some(p => p.id === selectedHorizonId)) selectedHorizonId = 'CURRENT';

  bar.innerHTML = pills.map(p => `
    <button class="chip ${selectedHorizonId === p.id ? 'active' : ''}" onclick="selectHorizon('${p.id}')">${esc(p.label)}</button>
  `).join('');

  const table = document.getElementById('leagueTable');
  const favId = snapshot.config.favouriteTeamId;

  if (selectedHorizonId === 'CURRENT') {
    document.getElementById('tableSub').textContent = 'Live 2026/27 EFL Championship standings (incl. official point deductions & expanded 3rd–8th Playoffs).';
    table.innerHTML = `
      <thead>
        <tr>
          <th>#</th><th>Club</th><th>P</th><th>W</th><th>D</th><th>L</th>
          <th>GF</th><th>GA</th><th>GD</th><th>Pts</th><th>H/A Pts</th><th>Form (Last 5)</th>
        </tr>
      </thead>
      <tbody>
        ${snapshot.currentTable.map(r => `
          <tr class="${r.teamId === favId ? 'fav-row' : ''}">
            <td class="pos-cell ${r.zone}">${r.position}</td>
            <td>
              <div style="display:flex;align-items:center;gap:8px;">
                <span class="crest" style="width:24px;height:24px;font-size:0.65rem;background:${r.colorHex}">${esc(r.shortName)}</span>
                <strong>${esc(r.teamName)}</strong>
              </div>
            </td>
            <td>${r.played}</td><td>${r.won}</td><td>${r.drawn}</td><td>${r.lost}</td>
            <td>${r.goalsFor}</td><td>${r.goalsAgainst}</td>
            <td>${r.goalDifference >= 0 ? '+' : ''}${r.goalDifference}</td>
            <td><strong>${r.points}</strong></td>
            <td class="muted">${r.homePoints} / ${r.awayPoints}</td>
            <td><div class="form-strip">${(r.recentForm || []).map(f => `<span class="form-dot ${f}">${f}</span>`).join('')}</div></td>
          </tr>
        `).join('')}
      </tbody>
    `;
  } else {
    const h = horizons.find(x => x.id === selectedHorizonId) || horizons[horizons.length - 1];
    if (!h) return;
    document.getElementById('tableSub').textContent = `${h.label} — simulated ${snapshot.config.monteCarloRuns}x across ${h.matchesIncluded} scheduled Championship matches (Playoffs: 3rd–8th).`;
    table.innerHTML = `
      <thead>
        <tr>
          <th>Proj #</th><th>Move</th><th>Club</th><th>Cur Pts</th>
          <th>Proj Pts</th><th>Proj GD</th><th>Title %</th><th>Top 2 %</th><th>Playoffs (3–8) %</th><th>Relegation %</th>
        </tr>
      </thead>
      <tbody>
        ${h.rows.map(r => {
          const deltaHtml = r.positionChange > 0
            ? `<span class="delta-up">▲ +${r.positionChange}</span>`
            : (r.positionChange < 0 ? `<span class="delta-down">▼ ${r.positionChange}</span>` : `<span class="delta-flat">—</span>`);
          return `
            <tr class="${r.teamId === favId ? 'fav-row' : ''}">
              <td class="pos-cell ${r.projectedZone}">${r.predictedPosition}</td>
              <td>${deltaHtml}</td>
              <td>
                <div style="display:flex;align-items:center;gap:8px;">
                  <span class="crest" style="width:24px;height:24px;font-size:0.65rem;background:${r.colorHex}">${esc(r.shortName)}</span>
                  <strong>${esc(r.teamName)}</strong>
                </div>
              </td>
              <td class="muted">${r.currentPoints}</td>
              <td><strong>${r.predictedFinalPoints.toFixed(1)}</strong></td>
              <td>${r.predictedGoalDifference >= 0 ? '+' : ''}${r.predictedGoalDifference.toFixed(1)}</td>
              <td>${r.titleProbability.toFixed(1)}%</td>
              <td style="color:var(--emerald);font-weight:700;">${r.autoPromotionProbability.toFixed(1)}%</td>
              <td style="color:var(--sky);font-weight:700;">${r.playoffProbability.toFixed(1)}%</td>
              <td style="color:#fca5a5;font-weight:700;">${r.relegationProbability.toFixed(1)}%</td>
            </tr>
          `;
        }).join('')}
      </tbody>
    `;
  }
}

function renderFavouriteHub() {
  const container = document.getElementById('favouriteHubContent');
  const team = snapshot.favouriteTeam;
  const cur = snapshot.favouriteCurrentStanding;
  const pred = snapshot.favouritePredictedRow;
  const next = snapshot.favouriteNextMatch;
  if (!team || !cur || !pred) return;

  const monthlyChips = (snapshot.predictedHorizons || []).map(h => {
    const row = h.rows.find(r => r.teamId === team.id);
    if (!row) return '';
    return `<div class="score-chip">${esc(h.label)}: <strong style="color:var(--emerald)">#${row.predictedPosition}</strong> <span class="muted">(${row.predictedFinalPoints.toFixed(1)} pts)</span></div>`;
  }).join('');

  container.innerHTML = `
    <div class="card" style="border-color:${team.primaryColorHex};margin-bottom:16px;">
      <div style="display:flex;align-items:center;gap:14px;flex-wrap:wrap;justify-content:space-between;">
        <div style="display:flex;align-items:center;gap:14px;">
          <div class="crest" style="width:54px;height:54px;font-size:1rem;background:${team.primaryColorHex}">${esc(team.shortName)}</div>
          <div>
            <h2 style="font-size:1.4rem;">${esc(team.name)}</h2>
            <p class="muted">${esc(team.stadium.name)} (${team.stadium.city}) • Manager: ${esc(team.managerName)} (Game #${team.managerMatchesInCharge}${team.managerMatchesInCharge <= 6 && !team.caretakerOrUnderPressure ? ' 🔥 New-Manager Bounce' : ''}) • Elo ${Math.round(team.eloRating)}</p>
          </div>
        </div>
        <div class="form-strip">${(cur.recentForm || []).map(f => `<span class="form-dot ${f}">${f}</span>`).join('')}</div>
      </div>

      <div class="kpi-grid">
        <div class="kpi-box"><div class="kpi-label">Current Rank</div><div class="kpi-value">#${cur.position} (${cur.points} pts)</div></div>
        <div class="kpi-box"><div class="kpi-label">Projected Final</div><div class="kpi-value" style="color:var(--emerald)">#${pred.predictedPosition} (${pred.predictedFinalPoints.toFixed(1)} pts)</div></div>
        <div class="kpi-box"><div class="kpi-label">Auto Promotion (1–2)</div><div class="kpi-value">${pred.autoPromotionProbability.toFixed(1)}%</div></div>
        <div class="kpi-box"><div class="kpi-label">Playoffs (3rd–8th)</div><div class="kpi-value" style="color:var(--sky)">${pred.playoffProbability.toFixed(1)}%</div></div>
        <div class="kpi-box"><div class="kpi-label">Relegation (22–24)</div><div class="kpi-value" style="color:#fca5a5">${pred.relegationProbability.toFixed(1)}%</div></div>
        <div class="kpi-box"><div class="kpi-label">Wet/Windy vs Dry PPG</div><div class="kpi-value" style="font-size:1.05rem;">${snapshot.favouriteWeatherRecord && snapshot.favouriteWeatherRecord.harshGames > 0 ? `${snapshot.favouriteWeatherRecord.harshPpg.toFixed(2)} <span class="muted" style="font-size:0.75rem;">(${snapshot.favouriteWeatherRecord.harshGames}g)</span> vs ${snapshot.favouriteWeatherRecord.dryPpg.toFixed(2)} <span class="muted" style="font-size:0.75rem;">(${snapshot.favouriteWeatherRecord.dryGames}g)</span>` : `${Math.round(team.wetWeatherAffinity * 100)}% / ${Math.round(team.windResilience * 100)}%`}</div></div>
      </div>

      <div style="margin-top:10px;">
        <div class="muted" style="margin-bottom:6px;font-weight:600;">Month-by-Month Projected Trajectory:</div>
        <div class="score-chips">${monthlyChips}</div>
      </div>
    </div>

    ${next ? `
      <div class="card" style="margin-bottom:16px;cursor:pointer;" onclick="openMatchModal('${next.fixtureId}')">
        <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:8px;">
          <h3>Next Match Prediction (Round ${next.round})</h3>
          <span class="badge conf">Tap for 17-Factor Deep Dive →</span>
        </div>
        <p style="font-size:1.05rem;font-weight:700;margin-bottom:6px;">
          ${esc(next.homeTeamName)} ${next.predictedHomeGoals} - ${next.predictedAwayGoals} ${esc(next.awayTeamName)}
          <span class="muted">(${Math.round(next.homeWinProbability * 100)}% H / ${Math.round(next.drawProbability * 100)}% D / ${Math.round(next.awayWinProbability * 100)}% A)</span>
        </p>
        <p class="muted">${esc(next.tacticalSummary)}</p>
      </div>
    ` : ''}

    <div class="intel-grid">
      <div class="card">
        <h3>Auto-Detected Club Injuries &amp; Suspensions</h3>
        ${(snapshot.favouriteInjuries || []).length === 0
          ? '<p class="muted">No active injuries or suspensions detected for this club.</p>'
          : snapshot.favouriteInjuries.map(i => `
            <div class="intel-item" style="margin-bottom:8px;">
              <div>
                <strong>${esc(i.playerName)}</strong> <span class="badge">${i.position}</span> <span class="badge upset">${i.status}</span>
                <div class="muted">${esc(i.reason)} • Impact ${i.impactRating}/10</div>
              </div>
            </div>
          `).join('')}
      </div>
      <div class="card">
        <h3>Live BBC &amp; ESPN Club Headlines</h3>
        ${(snapshot.favouriteNews || []).length === 0
          ? '<p class="muted">No recent headlines for this club.</p>'
          : snapshot.favouriteNews.map(n => `
            <div class="intel-item" style="margin-bottom:8px;">
              <div>
                <strong>${esc(n.headline)}</strong>
                <div class="muted">${esc(n.source)} • ${n.category} • Sentiment ${n.sentimentImpact >= 0 ? '+' : ''}${n.sentimentImpact.toFixed(2)}</div>
              </div>
            </div>
          `).join('')}
      </div>
    </div>
  `;
}

function selectTableBacktest(id) {
  selectedTableBacktestId = id;
  renderLearningTab();
}

function buildModelsComparisonSvg(models, metric) {
  if (!models || !models.length || !models[0].overTimeBlocks || models[0].overTimeBlocks.length < 2) {
    return '<p class="muted">Need 2+ round blocks to compare models over time.</p>';
  }
  const blocks = models[0].overTimeBlocks;
  const W = 720, H = 230, padL = 48, padR = 22, padT = 20, padB = 34;
  const innerW = W - padL - padR, innerH = H - padT - padB;
  const xFor = i => padL + (i / (blocks.length - 1)) * innerW;

  const isBrier = metric === 'BRIER';
  const yMin = isBrier ? 0.40 : 15;
  const yMax = isBrier ? 0.80 : 80;
  // For Brier, lower is better so put smaller numbers HIGHER on the chart!
  const yFor = v => {
    const clamped = Math.max(yMin, Math.min(yMax, v));
    const norm = (clamped - yMin) / (yMax - yMin);
    return isBrier ? (padT + norm * innerH) : (padT + innerH - norm * innerH);
  };
  const gridVals = isBrier ? [0.45, 0.55, 0.65, 0.75] : [20, 40, 60, 80];

  return `
    <svg viewBox="0 0 ${W} ${H}" style="width:100%;max-width:780px;height:auto;display:block;">
      ${gridVals.map(v => `
        <line x1="${padL}" y1="${yFor(v).toFixed(1)}" x2="${W - padR}" y2="${yFor(v).toFixed(1)}" stroke="#253657" stroke-dasharray="4 4" />
        <text x="4" y="${(yFor(v) + 4).toFixed(1)}" fill="#94a3b8" font-size="11">${isBrier ? v.toFixed(2) : v + '%'}</text>
      `).join('')}
      ${models.map(m => {
        const pts = m.overTimeBlocks.map((b, i) => `${xFor(i).toFixed(1)},${yFor(isBrier ? b.brierScore : b.accuracyPercent).toFixed(1)}`).join(' ');
        const sw = m.recommendedLeader ? 3.2 : 2.1;
        return `
          <polyline fill="none" stroke="${m.accentColorHex}" stroke-width="${sw}" opacity="${m.recommendedLeader ? 1 : 0.85}" points="${pts}" />
          ${m.overTimeBlocks.map((b, i) => `<circle cx="${xFor(i).toFixed(1)}" cy="${yFor(isBrier ? b.brierScore : b.accuracyPercent).toFixed(1)}" r="${m.recommendedLeader ? 4.5 : 3.2}" fill="${m.accentColorHex}"><title>${esc(m.modelName)} (${esc(b.label)}): ${b.accuracyPercent.toFixed(1)}% acc, ${b.brierScore.toFixed(3)} Brier</title></circle>`).join('')}
        `;
      }).join('')}
      ${blocks.map((b, i) => `<text x="${xFor(i).toFixed(1)}" y="${H - 10}" text-anchor="middle" fill="#cbd5e1" font-size="11">${esc(b.label)}</text>`).join('')}
    </svg>
    <div style="display:flex;gap:12px;flex-wrap:wrap;font-size:0.8rem;color:var(--muted);margin-top:8px;">
      ${models.map(m => `<span><strong style="color:${m.accentColorHex};">━━</strong> ${esc(m.modelName)}${m.recommendedLeader ? ' 🏆' : ''}</span>`).join('')}
      <span style="margin-left:auto;font-style:italic;">${isBrier ? '↑ Higher line = lower (better) Brier error' : '↑ Higher line = higher outcome accuracy %'}</span>
    </div>
  `;
}

function buildLearningTrendSvg(blocks) {
  if (!blocks || blocks.length < 2) return '<p class="muted">Need 2+ round blocks to plot learning curve.</p>';
  const W = 680, H = 200, padL = 44, padR = 20, padT = 20, padB = 34;
  const innerW = W - padL - padR, innerH = H - padT - padB;
  const xFor = i => padL + (i / (blocks.length - 1)) * innerW;
  const yAcc = v => padT + innerH - (Math.max(0, Math.min(100, v)) / 100) * innerH;
  const basePts = blocks.map((b, i) => `${xFor(i).toFixed(1)},${yAcc(b.baselineAccuracyPercent).toFixed(1)}`).join(' ');
  const learnPts = blocks.map((b, i) => `${xFor(i).toFixed(1)},${yAcc(b.learnedAccuracyPercent).toFixed(1)}`).join(' ');

  return `
    <svg viewBox="0 0 ${W} ${H}" style="width:100%;max-width:720px;height:auto;display:block;">
      ${[20, 40, 60, 80].map(v => `
        <line x1="${padL}" y1="${yAcc(v)}" x2="${W - padR}" y2="${yAcc(v)}" stroke="#253657" stroke-dasharray="4 4" />
        <text x="6" y="${yAcc(v) + 4}" fill="#94a3b8" font-size="11">${v}%</text>
      `).join('')}
      <polyline fill="none" stroke="#94a3b8" stroke-width="2.2" stroke-dasharray="6 4" points="${basePts}" />
      <polyline fill="none" stroke="#10b981" stroke-width="3" points="${learnPts}" />
      ${blocks.map((b, i) => `
        <circle cx="${xFor(i)}" cy="${yAcc(b.baselineAccuracyPercent)}" r="4" fill="#94a3b8" />
        <circle cx="${xFor(i)}" cy="${yAcc(b.learnedAccuracyPercent)}" r="5" fill="#10b981" />
        <text x="${xFor(i)}" y="${H - 10}" text-anchor="middle" fill="#cbd5e1" font-size="11">${esc(b.label)}</text>
      `).join('')}
    </svg>
    <div style="display:flex;gap:16px;font-size:0.8rem;color:var(--muted);margin-top:4px;">
      <span><strong style="color:var(--emerald);">━━</strong> Online Self-Learning Accuracy %</span>
      <span><strong style="color:#94a3b8;">╌╌</strong> Unadapted Baseline Accuracy %</span>
    </div>
  `;
}

function renderLiveLedgerSection(ledger, activeModelId) {
  if (!ledger || !ledger.entries) return '';
  const allEntries = Object.values(ledger.entries).sort((a, b) => (b.kickoffIso || '').localeCompare(a.kickoffIso || ''));
  const graded = allEntries.filter(e => e.status === 'GRADED');
  const pending = allEntries.filter(e => e.status !== 'GRADED').sort((a, b) => (a.kickoffIso || '').localeCompare(b.kickoffIso || ''));
  const activeKey = activeModelId || 'ADAPTIVE_LEARNER';
  const snapKeys = Object.keys(ledger.tableSnapshots || {});

  return `
    <div class="card" style="margin-bottom:16px;border-color:rgba(56,189,248,0.5);">
      <div class="section-head" style="margin-bottom:10px;">
        <div>
          <h3>🔒 Live Locked-Before-Kickoff Track Record (Since App Launch • 02/12/2026)</h3>
          <p class="muted">Every match since launch (Round 19+) is automatically stamped &amp; locked on GitHub <strong>1 hour before kickoff</strong> using real live injuries, weather, manager news &amp; bookmaker odds — then graded automatically after full-time.</p>
        </div>
        <div style="display:flex;gap:8px;align-items:center;flex-wrap:wrap;">
          <span class="badge conf">${graded.length} Graded • ${pending.length} Upcoming</span>
          <button type="button" class="btn-ghost" style="padding:6px 12px;font-size:0.8rem;" onclick="switchTab('results')">✅ View All ${graded.length} Match Cards →</button>
        </div>
      </div>

      <div class="kpi-grid" style="margin:10px 0 14px;">
        <div class="kpi-box"><div class="kpi-label">Ledger Started</div><div class="kpi-value" style="font-size:1.05rem;">${esc(formatUkDate(ledger.ledgerStartedIso))}</div></div>
        <div class="kpi-box"><div class="kpi-label">Locked Pre-Kickoff</div><div class="kpi-value" style="color:var(--sky);">${ledger.totalLocked || allEntries.length} <span class="muted" style="font-size:0.78rem;">matches</span></div></div>
        <div class="kpi-box"><div class="kpi-label">Graded Live Results</div><div class="kpi-value" style="color:var(--emerald);">${graded.length}</div></div>
        <div class="kpi-box"><div class="kpi-label">Locked Table Snapshots</div><div class="kpi-value">${snapKeys.length ? esc(snapKeys.join(', ')) : '—'}</div></div>
      </div>

      ${graded.length > 0 && (ledger.liveModelSummary || []).length ? `
        <h4 style="margin:8px 0 6px;font-size:0.9rem;color:var(--emerald);">Live-Logged 6-Model Leaderboard (Locked Pre-Kickoff Only)</h4>
        <div class="table-wrap" style="margin-bottom:14px;">
          <table class="data-table">
            <thead><tr><th>#</th><th>Model</th><th>Graded</th><th>Outcome Acc</th><th>Brier ↓</th><th>Exact / Close</th></tr></thead>
            <tbody>
              ${ledger.liveModelSummary.map((m, idx) => `
                <tr class="${m.modelId === activeKey ? 'fav-row' : ''}">
                  <td><strong>#${idx + 1}</strong></td>
                  <td><strong>${esc(m.modelName)}</strong></td>
                  <td>${m.gradedMatches}</td>
                  <td><strong>${m.accuracyPercent.toFixed(1)}%</strong> <span class="muted">(${m.outcomesCorrect}/${m.gradedMatches})</span></td>
                  <td><strong>${m.brierScore.toFixed(3)}</strong></td>
                  <td class="muted">${m.exactScorePercent.toFixed(1)}% / ${m.closeScorePercent.toFixed(1)}%</td>
                </tr>
              `).join('')}
            </tbody>
          </table>
        </div>
      ` : `<p class="muted" style="margin-bottom:12px;">Round 19 matches are locked below! As soon as full-time whistles blow (Dec 4–6), the 6-hourly bot automatically grades all 6 models here without touching the pre-kickoff predictions.</p>`}

      <div class="table-wrap">
        <table class="data-table">
          <thead>
            <tr>
              <th>Kickoff</th>
              <th>Fixture</th>
              <th>Pre-Match Context</th>
              <th>Locked Call (${esc(activeKey.replace('_', ' '))})</th>
              <th>Locked At (UTC)</th>
              <th>Status / Actual</th>
            </tr>
          </thead>
          <tbody>
            ${[...graded.slice(0, 12), ...pending.slice(0, 12)].map(e => {
              const mp = (e.modelPredictions && (e.modelPredictions[activeKey] || e.modelPredictions.ADAPTIVE_LEARNER)) || null;
              const mg = (e.modelGrades && (e.modelGrades[activeKey] || e.modelGrades.ADAPTIVE_LEARNER)) || null;
              const ctx = e.contextSnapshot || {};
              const li = getMatchLockInfo(e.fixtureId, e.kickoffIso);
              const statusCell = e.status === 'GRADED'
                ? `<strong>${e.actualHomeGoals}-${e.actualAwayGoals} (${e.actualOutcome})</strong> ${mg ? (mg.exactScoreCorrect ? '<span class="badge value">🎯 EXACT</span>' : (mg.outcomeCorrect ? '<span class="badge conf">✓ HIT</span>' : '<span class="badge upset">✕ MISS</span>')) : ''}`
                : (li.state === 'LOCKED'
                  ? `<span class="badge value">🔒 LOCKED (Frozen)</span>`
                  : `<span class="badge" style="color:var(--sky);">🔄 Provisional (Locks 1h pre-KO)</span>`);
              return `
                <tr>
                  <td class="muted">${esc(formatUkDateTime(e.kickoffIso))}</td>
                  <td><strong>${esc(e.homeTeamName)}</strong> vs <strong>${esc(e.awayTeamName)}</strong></td>
                  <td class="muted" style="font-size:0.78rem;">${esc(ctx.weatherSummary || '—')} (${ctx.tempC ?? '?'}°C) • Inj ${ctx.homeInjuriesCount ?? 0}v${ctx.awayInjuriesCount ?? 0}</td>
                  <td>${mp ? `<strong>${mp.predHomeGoals}-${mp.predAwayGoals} (${mp.predictedOutcome})</strong> <span class="muted">${Math.round(mp.homeProb * 100)}/${Math.round(mp.drawProb * 100)}/${Math.round(mp.awayProb * 100)}%</span>` : '—'}</td>
                  <td class="muted" style="font-size:0.78rem;">${esc(formatUkDateTime(e.lockedAtIso))}</td>
                  <td>${statusCell}</td>
                </tr>
              `;
            }).join('')}
          </tbody>
        </table>
      </div>
    </div>
  `;
}

function renderLearningTab() {
  const chk = document.getElementById('chkSelfLearnQuick');
  if (chk) chk.checked = !!snapshot.config.enableSelfLearning;
  const container = document.getElementById('learningContent');
  const lr = snapshot.learningReport;
  if (!lr || !lr.matchesEvaluated) {
    container.innerHTML = `<div class="card"><p class="muted">Syncing live post-launch fixtures (since 02/12/2026 • Round 19+)...</p></div>`;
    return;
  }

  const verdictColor = lr.learningVerdict === 'IMPROVING' ? 'var(--emerald)' : (lr.learningVerdict === 'STRUGGLING' ? '#fca5a5' : 'var(--sky)');
  const verdictBadge = lr.learningVerdict === 'IMPROVING' ? '▲ LEARNING WELL' : (lr.learningVerdict === 'STRUGGLING' ? '▼ NEEDS TUNING' : '→ HOLDING STEADY');

  const bts = lr.tableBacktests || [];
  if (!selectedTableBacktestId || !bts.some(x => x.checkpointId === selectedTableBacktestId)) {
    selectedTableBacktestId = bts.length ? bts[0].checkpointId : null;
  }
  const activeBt = bts.find(x => x.checkpointId === selectedTableBacktestId) || bts[0];
  const favId = snapshot.config.favouriteTeamId;

  container.innerHTML = `
    ${renderLiveLedgerSection(snapshot.predictionLedger, snapshot.config.activeModelProfile)}

    <div class="card" style="border-color:${verdictColor};margin-bottom:16px;">
      <div style="display:flex;justify-content:space-between;align-items:center;gap:12px;flex-wrap:wrap;">
        <div>
          <div class="muted" style="text-transform:uppercase;font-size:0.75rem;">📈 Post-Launch Self-Learning Verdict (${esc(lr.evaluationScopeLabel || 'Since App Launch • 02/12/2026 • Round 19+')})</div>
          <h3 style="margin:4px 0;color:${verdictColor};">${verdictBadge}</h3>
          <p class="muted">${esc(lr.learningVerdictSummary)}</p>
        </div>
        <div style="text-align:right;">
          <div class="muted" style="font-size:0.78rem;">Online Learned vs Baseline Brier</div>
          <div style="font-size:1.3rem;font-weight:800;">${lr.learnedOverallBrier.toFixed(3)} <span class="muted" style="font-size:0.9rem;">vs ${lr.baselineOverallBrier.toFixed(3)}</span></div>
        </div>
      </div>
    </div>

    <div class="kpi-grid" style="margin-top:0;">
      <div class="kpi-box"><div class="kpi-label">Matches Since Launch</div><div class="kpi-value">${lr.matchesEvaluated}</div></div>
      <div class="kpi-box"><div class="kpi-label">Outcome Accuracy</div><div class="kpi-value" style="color:var(--emerald)">${lr.outcomeAccuracyPercent.toFixed(1)}% <span class="muted" style="font-size:0.85rem;">(${lr.outcomesCorrect}/${lr.matchesEvaluated})</span></div></div>
      <div class="kpi-box"><div class="kpi-label">High-Confidence Hit</div><div class="kpi-value" style="color:var(--sky)">${lr.highConfidenceAccuracyPercent.toFixed(1)}%</div></div>
      <div class="kpi-box"><div class="kpi-label">Brier Score</div><div class="kpi-value">${lr.brierScore.toFixed(3)} <span class="muted" style="font-size:0.75rem;">(random 0.667)</span></div></div>
      <div class="kpi-box"><div class="kpi-label">Exact / Close Score</div><div class="kpi-value">${lr.exactScorePercent.toFixed(1)}% / ${lr.closeScorePercent.toFixed(1)}%</div></div>
      <div class="kpi-box"><div class="kpi-label">Learned Home / Tempo</div><div class="kpi-value" style="font-size:1.1rem;">${lr.homeAdvantageCorrection >= 0 ? '+' : ''}${lr.homeAdvantageCorrection.toFixed(2)} / ${lr.goalsTempoMultiplier.toFixed(2)}x</div></div>
    </div>

    ${(lr.modelComparisons || []).length ? `
      <div class="card" style="margin-bottom:16px;border-color:rgba(16,185,129,0.45);">
        <div class="section-head" style="margin-bottom:10px;">
          <div>
            <h3>Competing Prediction Models Arena (Head-to-Head Over Time)</h3>
            <p class="muted">${esc(lr.leadingModelSummary || 'Comparing 6 distinct prediction philosophies walk-forward across real 2026/27 matches.')}</p>
          </div>
          <div class="filter-pills">
            <button class="chip ${modelChartMetric === 'ACCURACY' ? 'active' : ''}" onclick="setModelChartMetric('ACCURACY')">Accuracy % Over Time</button>
            <button class="chip ${modelChartMetric === 'BRIER' ? 'active' : ''}" onclick="setModelChartMetric('BRIER')">Brier Score Over Time</button>
          </div>
        </div>

        <div style="margin-bottom:14px;">
          ${buildModelsComparisonSvg(lr.modelComparisons, modelChartMetric)}
        </div>

        <div class="table-wrap">
          <table class="data-table">
            <thead>
              <tr>
                <th>#</th>
                <th>Model Philosophy</th>
                <th>Outcome Acc</th>
                <th>Brier ↓</th>
                <th>Exact / Close</th>
                <th>Latest Block</th>
                <th>Trend</th>
                <th>Use Live</th>
              </tr>
            </thead>
            <tbody>
              ${lr.modelComparisons.map((m, i) => {
                const isActive = (snapshot.config.activeModelProfile || 'ADAPTIVE_LEARNER') === m.modelId;
                const trCls = m.trendDeltaAccuracy > 0.5 ? 'delta-up' : (m.trendDeltaAccuracy < -0.5 ? 'delta-down' : 'muted');
                const trArrow = m.trendDeltaAccuracy > 0.5 ? '▲' : (m.trendDeltaAccuracy < -0.5 ? '▼' : '→');
                return `
                  <tr class="${isActive ? 'fav-row' : ''}">
                    <td><strong>#${i + 1}</strong></td>
                    <td>
                      <div style="display:flex;align-items:center;gap:8px;">
                        <span style="display:inline-block;width:10px;height:10px;border-radius:50%;background:${m.accentColorHex};flex-shrink:0;"></span>
                        <div>
                          <strong>${esc(m.modelName)}</strong> ${m.recommendedLeader ? '<span class="badge value">🏆 LEADER</span>' : ''}
                          <div class="muted" style="font-size:0.78rem;">${esc(m.styleSummary)}</div>
                        </div>
                      </div>
                    </td>
                    <td><strong>${m.outcomeAccuracyPercent.toFixed(1)}%</strong> <span class="muted">(${m.outcomesCorrect}/${m.matchesEvaluated})</span></td>
                    <td><strong>${m.brierScore.toFixed(3)}</strong></td>
                    <td class="muted">${m.exactScorePercent.toFixed(1)}% / ${m.closeScorePercent.toFixed(1)}%</td>
                    <td><strong>${m.recentAccuracyPercent.toFixed(1)}%</strong> <span class="muted">(${m.recentBrier.toFixed(3)})</span></td>
                    <td class="${trCls}">${trArrow} ${m.trendDeltaAccuracy >= 0 ? '+' : ''}${m.trendDeltaAccuracy.toFixed(1)}%</td>
                    <td>
                      ${isActive
                        ? '<span class="badge conf">✓ Active</span>'
                        : `<button class="btn-secondary" style="padding:4px 10px;font-size:0.78rem;" onclick="activateModelProfile('${m.modelId}')">Activate</button>`}
                    </td>
                  </tr>
                `;
              }).join('')}
            </tbody>
          </table>
        </div>
      </div>
    ` : ''}

    <div class="intel-grid" style="margin-bottom:16px;">
      <div class="card">
        <h3>Learning Trend Over Time (Accuracy by Round Block)</h3>
        ${buildLearningTrendSvg(lr.learningTrendBlocks)}
      </div>
      <div class="card">
        <h3>Round-by-Round Learning Progress (Brier &amp; Accuracy)</h3>
        <div class="table-wrap" style="border:none;">
          <table class="data-table">
            <thead><tr><th>Block</th><th>Games</th><th>Baseline Acc</th><th>Learned Acc</th><th>Base Brier</th><th>Learn Brier</th><th>Gain</th></tr></thead>
            <tbody>
              ${(lr.learningTrendBlocks || []).map(b => `
                <tr>
                  <td><strong>${esc(b.label)}</strong></td>
                  <td>${b.matches}</td>
                  <td class="muted">${b.baselineAccuracyPercent.toFixed(1)}%</td>
                  <td><strong>${b.learnedAccuracyPercent.toFixed(1)}%</strong></td>
                  <td class="muted">${b.baselineBrier.toFixed(3)}</td>
                  <td><strong>${b.learnedBrier.toFixed(3)}</strong></td>
                  <td><span class="${b.brierImprovement >= 0 ? 'delta-up' : 'delta-down'}">${b.brierImprovement >= 0 ? '+' : ''}${b.brierImprovement.toFixed(3)}</span></td>
                </tr>
              `).join('')}
            </tbody>
          </table>
        </div>
      </div>
    </div>

    ${activeBt ? `
      <div class="card" style="margin-bottom:16px;">
        <div class="section-head" style="margin-bottom:10px;">
          <div>
            <h3>Historical League Table Backtest: Past Predicted vs Actual Table</h3>
            <p class="muted">Freezes knowledge strictly at a past round, predicts today's Round ${activeBt.toRound} table, and scores how right or wrong we were across all 24 clubs.</p>
          </div>
          <div class="filter-pills">
            ${bts.map(bt => `<button class="chip ${bt.checkpointId === activeBt.checkpointId ? 'active' : ''}" onclick="selectTableBacktest('${bt.checkpointId}')">${esc(bt.label)}</button>`).join('')}
          </div>
        </div>

        <div class="kpi-grid" style="margin:10px 0 14px;">
          <div class="kpi-box"><div class="kpi-label">Avg Rank Error</div><div class="kpi-value" style="color:var(--sky);">±${activeBt.meanRankError.toFixed(2)} <span class="muted" style="font-size:0.8rem;">places</span></div></div>
          <div class="kpi-box"><div class="kpi-label">Rank Correlation (ρ)</div><div class="kpi-value" style="color:var(--emerald);">${activeBt.spearmanCorrelation.toFixed(3)}</div></div>
          <div class="kpi-box"><div class="kpi-label">Zone Accuracy (1–2 / 3–8 / 22–24)</div><div class="kpi-value">${activeBt.zoneAccuracyPercent.toFixed(1)}%</div></div>
          <div class="kpi-box"><div class="kpi-label">Within ±2 Places</div><div class="kpi-value">${activeBt.withinTwoRanksHits}/24 <span class="muted" style="font-size:0.8rem;">(${activeBt.exactRankHits} exact)</span></div></div>
          <div class="kpi-box"><div class="kpi-label">Avg Points Error</div><div class="kpi-value">±${activeBt.meanPointsError.toFixed(1)} pts</div></div>
        </div>

        <div class="table-wrap">
          <table class="data-table">
            <thead><tr><th>Actual #</th><th>Pred # (at R${activeBt.fromRound})</th><th>Rank Diff</th><th>Club</th><th>Actual Pts</th><th>Pred Pts</th><th>Pts Diff</th><th>Zone Call</th></tr></thead>
            <tbody>
              ${activeBt.rows.map(r => {
                const errStr = r.rankError === 0 ? '<span class="badge value">🎯 EXACT</span>'
                  : (r.rankError > 0 ? `<span class="delta-up">▲ Beat pred by ${r.rankError}</span>` : `<span class="delta-down">▼ Below pred by ${Math.abs(r.rankError)}</span>`);
                return `
                  <tr class="${r.teamId === favId ? 'fav-row' : ''}">
                    <td><strong>#${r.actualPosition}</strong></td>
                    <td class="muted">#${r.predictedPosition}</td>
                    <td>${errStr}</td>
                    <td><strong>${esc(r.teamName)}</strong></td>
                    <td><strong>${r.actualPoints}</strong></td>
                    <td class="muted">${r.predictedPoints.toFixed(1)}</td>
                    <td class="${r.pointsError >= 0 ? 'delta-up' : 'delta-down'}">${r.pointsError >= 0 ? '+' : ''}${r.pointsError.toFixed(1)}</td>
                    <td>${r.zoneMatched ? '<span class="badge conf">✓ Correct</span>' : '<span class="badge upset">✕ Missed</span>'}</td>
                  </tr>
                `;
              }).join('')}
            </tbody>
          </table>
        </div>
      </div>
    ` : ''}

    <div class="card" style="margin-bottom:16px;">
      <h3>Learned Good &amp; Bad Trends (Automatically Amending Future Rounds)</h3>
      ${(lr.harshWeatherMatches > 0 && lr.dryWeatherMatches > 0) ? `
        <div class="kpi-grid" style="margin:10px 0 12px;">
          <div class="kpi-box"><div class="kpi-label">Wet / Windy / Cold Games</div><div class="kpi-value" style="color:var(--sky);">${lr.harshWeatherMatches} <span class="muted" style="font-size:0.8rem;">of ${lr.harshWeatherMatches + lr.dryWeatherMatches}</span></div></div>
          <div class="kpi-box"><div class="kpi-label">Harsh Weather Avg Goals</div><div class="kpi-value">${lr.harshAvgGoals.toFixed(2)} <span class="muted" style="font-size:0.8rem;">vs ${lr.dryAvgGoals.toFixed(2)} Dry</span></div></div>
          <div class="kpi-box"><div class="kpi-label">Harsh Weather Home Win %</div><div class="kpi-value">${lr.harshHomeWinPercent.toFixed(1)}% <span class="muted" style="font-size:0.8rem;">vs ${lr.dryHomeWinPercent.toFixed(1)}% Dry</span></div></div>
        </div>
      ` : ''}
      <div class="intel-list">
        ${(lr.learnedInsights || []).map(txt => `<div class="intel-item"><div>• ${esc(txt)}</div></div>`).join('')}
      </div>
    </div>

    <div class="intel-grid" style="margin-bottom:16px;">
      <div class="card">
        <h3>Factor Skill &amp; Learned Multipliers</h3>
        <div class="table-wrap" style="border:none;">
          <table class="data-table">
            <thead><tr><th>Signal</th><th>Games</th><th>Hit %</th><th>Learned Weight</th><th>Action</th></tr></thead>
            <tbody>
              ${(lr.factorSkills || []).map(f => `
                <tr>
                  <td><strong>${esc(f.factorName)}</strong></td>
                  <td>${f.decisiveMatches}</td>
                  <td>${f.hitRatePercent.toFixed(1)}%</td>
                  <td><strong>${f.learnedMultiplier.toFixed(2)}x</strong></td>
                  <td><span class="badge ${f.status === 'BOOSTED' ? 'conf' : (f.status === 'DAMPED' ? 'upset' : '')}">${f.status}</span></td>
                </tr>
              `).join('')}
            </tbody>
          </table>
        </div>
      </div>

      <div class="card">
        <h3>Club Blind-Spots (Actual vs Model Expected PPG)</h3>
        <div style="margin-bottom:8px;font-weight:700;color:var(--emerald);font-size:0.86rem;">Beating Expectations (Boosted for Future Rounds):</div>
        ${(lr.topOverperformers || []).map(c => `
          <div class="intel-item" style="margin-bottom:6px;">
            <div><strong>${esc(c.teamName)}</strong> <span class="muted">(${c.actualPpg.toFixed(2)} actual vs ${c.expectedPpg.toFixed(2)} exp PPG)</span></div>
            <span class="delta-up">+${c.appliedAdjustment.toFixed(2)}</span>
          </div>
        `).join('') || '<p class="muted">None detected.</p>'}
        <div style="margin:12px 0 8px;font-weight:700;color:#fca5a5;font-size:0.86rem;">Underperforming Expectations (Tempered for Future Rounds):</div>
        ${(lr.topUnderperformers || []).map(c => `
          <div class="intel-item" style="margin-bottom:6px;">
            <div><strong>${esc(c.teamName)}</strong> <span class="muted">(${c.actualPpg.toFixed(2)} actual vs ${c.expectedPpg.toFixed(2)} exp PPG)</span></div>
            <span class="delta-down">${c.appliedAdjustment.toFixed(2)}</span>
          </div>
        `).join('') || '<p class="muted">None detected.</p>'}
      </div>
    </div>

    <div class="card">
      <h3>Predictions vs Actual Results Audit Since App Launch (${(lr.recentAudits || []).length} Matches)</h3>
      <div class="table-wrap" style="border:none;">
        <table class="data-table">
          <thead><tr><th>Date</th><th>Weather</th><th>Fixture</th><th>Pre-Match Pred</th><th>Actual</th><th>Model Probs (H/D/A)</th><th>Brier</th><th>Result</th></tr></thead>
          <tbody>
            ${(lr.recentAudits || []).map(a => `
              <tr>
                <td class="muted">${esc(formatUkDate(a.dateIso))}</td>
                <td>${weatherTagBadge(a.weatherTag)}</td>
                <td><strong>${esc(a.homeTeamName)}</strong> vs <strong>${esc(a.awayTeamName)}</strong></td>
                <td>${a.predictedHomeGoals}-${a.predictedAwayGoals} (${a.predictedOutcome})</td>
                <td><strong>${a.actualHomeGoals}-${a.actualAwayGoals} (${a.actualOutcome})</strong></td>
                <td class="muted">${Math.round(a.homeProb * 100)}% / ${Math.round(a.drawProb * 100)}% / ${Math.round(a.awayProb * 100)}%</td>
                <td class="muted">${a.brierError.toFixed(3)}</td>
                <td>${a.exactScoreCorrect ? '<span class="badge value">🎯 EXACT</span>' : (a.outcomeCorrect ? '<span class="badge conf">✓ HIT</span>' : '<span class="badge upset">✕ MISS</span>')}</td>
              </tr>
            `).join('')}
          </tbody>
        </table>
      </div>
    </div>
  `;
}

function renderLiveIntel() {
  const teamMap = Object.fromEntries(snapshot.teams.map(t => [t.id, t.name]));
  document.getElementById('injCount').textContent = snapshot.allInjuries.length;
  document.getElementById('allInjuriesList').innerHTML = snapshot.allInjuries.length === 0
    ? '<p class="muted">No active injuries/bans currently flagged by live feeds.</p>'
    : snapshot.allInjuries.map(i => `
      <div class="intel-item">
        <div>
          <strong>${esc(i.playerName)}</strong> (${esc(teamMap[i.teamId] || i.teamId)}) <span class="badge upset">${i.status}</span>
          <div class="muted">${i.position} • Impact ${i.impactRating}/10 • ${esc(i.reason)}</div>
        </div>
      </div>
    `).join('');

  document.getElementById('newsCount').textContent = snapshot.allNews.length;
  document.getElementById('allNewsList').innerHTML = snapshot.allNews.slice(0, 30).map(n => `
    <div class="intel-item">
      <div>
        <strong>${esc(n.headline)}</strong>
        <div class="muted">${esc(teamMap[n.teamId] || n.teamId)} • ${n.category} • ${esc(n.source)} • Sentiment ${n.sentimentImpact >= 0 ? '+' : ''}${n.sentimentImpact.toFixed(2)}</div>
      </div>
    </div>
  `).join('');

  document.getElementById('managersGrid').innerHTML = snapshot.teams
    .slice()
    .sort((a, b) => a.name.localeCompare(b.name))
    .map(t => {
      const badge = t.caretakerOrUnderPressure
        ? '<span class="badge upset">Pressure / Interim</span>'
        : (t.managerMatchesInCharge <= 6 ? '<span class="badge conf">New Manager Bounce</span>' : '<span class="badge">Settled</span>');
      return `
        <div class="intel-item">
          <div>
            <strong>${esc(t.name)}</strong>
            <div class="muted">${esc(t.managerName)} (Game #${t.managerMatchesInCharge})</div>
          </div>
          ${badge}
        </div>
      `;
    }).join('');
}

function renderSettingsAndToggles() {
  const cfg = snapshot.config;
  const groups = {};
  ChampionshipEngine.FACTOR_DEFS.forEach(d => {
    if (!groups[d.group]) groups[d.group] = [];
    groups[d.group].push(d);
  });

  document.getElementById('factorTogglesContainer').innerHTML = Object.entries(groups).map(([grp, defs]) => `
    <div class="card">
      <h3>${esc(grp)}</h3>
      <div class="toggle-list">
        ${defs.map(d => `
          <label class="toggle-row">
            <div>
              <div style="font-weight:700;font-size:0.92rem;">${esc(d.label)}</div>
              <div class="muted" style="font-size:0.8rem;">${esc(d.desc)}</div>
            </div>
            <input type="checkbox" class="switch-input" ${cfg[d.key] ? 'checked' : ''}
                   onchange="toggleFactor('${d.key}', this.checked)" />
          </label>
        `).join('')}
      </div>
    </div>
  `).join('');

  const sliderDefs = [
    ['formWeight', 'Form & Shot Quality Weight', 0, 2, 0.05, cfg.formWeight],
    ['homeAwayWeight', 'Home / Away Splits Weight', 0, 2, 0.05, cfg.homeAwayWeight],
    ['h2hWeight', 'Head-to-Head Weight', 0, 2, 0.05, cfg.h2hWeight],
    ['injuryWeight', 'Automatic Injuries Weight', 0, 2, 0.05, cfg.injuryWeight],
    ['managerNewsWeight', 'Manager Bounce & News Weight', 0, 2, 0.05, cfg.managerNewsWeight],
    ['weatherWeight', 'Weather & Pitch Weight', 0, 2, 0.05, cfg.weatherWeight],
    ['bookmakerBlendWeight', 'Bookmaker Odds Blend (0%–65%)', 0, 0.65, 0.05, cfg.bookmakerBlendWeight],
    ['wildcardWeight', 'Travel, Rest, Derby, Stakes & Quirks', 0, 2, 0.05, cfg.wildcardWeight]
  ];
  document.getElementById('slidersContainer').innerHTML = sliderDefs.map(([k, label, min, max, step, val]) => `
    <div class="slider-row">
      <div style="display:flex;justify-content:space-between;">
        <span>${label}</span>
        <strong id="val_${k}">${k === 'bookmakerBlendWeight' ? Math.round(val * 100) + '%' : val.toFixed(2) + 'x'}</strong>
      </div>
      <input type="range" id="sl_${k}" min="${min}" max="${max}" step="${step}" value="${val}"
             oninput="document.getElementById('val_${k}').textContent='${k}'==='bookmakerBlendWeight'?Math.round(this.value*100)+'%':Number(this.value).toFixed(2)+'x'" />
    </div>
  `).join('');

  document.getElementById('mcRunsInput').value = cfg.monteCarloRuns;
  document.getElementById('mcRunsLabel').textContent = cfg.monteCarloRuns;
  document.getElementById('apiOddsKey').value = cfg.theOddsApiKey || '';
  const chkMiles = document.getElementById('chkUseMiles');
  if (chkMiles) chkMiles.checked = cfg.useMiles !== false;
  const chkFrac = document.getElementById('chkFractionalOdds');
  if (chkFrac) chkFrac.checked = !!cfg.useFractionalOdds;
}

function openMatchModal(fixtureId) {
  const match = snapshot.roundPredictions.find(p => p.fixtureId === fixtureId)
    || (snapshot.completedRoundCards || []).find(p => p.fixtureId === fixtureId);
  if (!match) return;
  activeModalFixtureId = fixtureId;
  renderMatchModal(match);
  document.getElementById('matchModal').classList.remove('hidden');
}

function closeMatchModal() {
  activeModalFixtureId = null;
  document.getElementById('matchModal').classList.add('hidden');
}

function closeModalOnBackdrop(e) {
  if (e.target.id === 'matchModal') closeMatchModal();
}

function renderMatchModal(p) {
  const odds = p.bookmakerOdds || { bookmaker: 'Market', homeWinOdds: 2.2, drawOdds: 3.3, awayWinOdds: 3.1 };
  const lockInfo = getMatchLockInfo(p.fixtureId, p.kickoffIso);

  if (p.finished) {
    const gradeBadge = p.gradeResult === 'EXACT'
      ? '<span class="badge value">🎯 EXACT SCORE</span>'
      : (p.gradeResult === 'CORRECT'
        ? '<span class="badge conf">✅ CORRECT RESULT</span>'
        : '<span class="badge upset">❌ WRONG</span>');
    const ctx = p.contextSnapshot || {};
    const activeKey = snapshot.config.activeModelProfile || 'ADAPTIVE_LEARNER';
    const modelLabels = {
      ADAPTIVE_LEARNER: 'Adaptive Self-Learner',
      BALANCED: 'Balanced 18-Factor Hybrid',
      FORM_MOMENTUM: 'Form & Momentum Hunter',
      ELO_POWER: 'Elo & Pure Class',
      FORTRESS_TRAVEL: 'Home Fortress & Travel Grind',
      WEATHER_GRIT: 'Weather, Set-Pieces & Grit'
    };
    const allMps = p.allModelPredictions || {};
    const allMgs = p.allModelGrades || {};
    const modelRowsHtml = Object.keys(modelLabels).map(mid => {
      const mp = allMps[mid];
      const mg = allMgs[mid];
      if (!mp) return '';
      const vBadge = mg?.exactScoreCorrect
        ? '<span class="badge value">🎯 EXACT</span>'
        : (mg?.outcomeCorrect ? '<span class="badge conf">✅ CORRECT</span>' : '<span class="badge upset">❌ WRONG</span>');
      return `
        <tr class="${mid === activeKey ? 'fav-row' : ''}">
          <td><strong>${esc(modelLabels[mid])}</strong>${mid === activeKey ? ' <span class="badge conf">Active</span>' : ''}</td>
          <td><strong>${mp.predHomeGoals} - ${mp.predAwayGoals}</strong> <span class="muted">(${mp.predictedOutcome})</span></td>
          <td class="muted">${Math.round((mp.homeProb || 0) * 100)}% / ${Math.round((mp.drawProb || 0) * 100)}% / ${Math.round((mp.awayProb || 0) * 100)}%</td>
          <td class="muted">${mg?.brierError != null ? mg.brierError.toFixed(3) : '—'}</td>
          <td>${vBadge}</td>
        </tr>
      `;
    }).join('');

    const wSummary = ctx.weatherSummary
      ? `${ctx.weatherSummary} (${Number(ctx.tempC ?? 8).toFixed(1)}°C, ${fmtWind(Number(ctx.windKmh ?? 16))}, ${Number(ctx.rainMm ?? 0).toFixed(1)} mm)`
      : 'Dry / Mild';
    const oddsSummary = ctx.odds && ctx.odds.homeWinOdds
      ? `${ctx.odds.bookmaker || 'Market'}: ${fmtOdds(ctx.odds.homeWinOdds)} / ${fmtOdds(ctx.odds.drawOdds)} / ${fmtOdds(ctx.odds.awayWinOdds)}`
      : 'Standard pre-match line';

    document.getElementById('matchModalContent').innerHTML = `
      <div style="margin-bottom:14px;">
        <div class="muted">Full-Time • Round ${p.round} • ${formatKickoff(p.kickoffIso)} • ${esc(p.stadiumName)} • Away travel ${fmtDist(p.travelDistanceKm)} ${p.derbyMatch ? '• 🔥 RIVALRY DERBY' : ''}</div>
        <h2 style="font-size:1.45rem;margin:6px 0;">${esc(p.homeTeamName)} ${p.actualHomeGoals} - ${p.actualAwayGoals} ${esc(p.awayTeamName)} ${gradeBadge}</h2>
        <p style="margin-bottom:6px;font-size:0.84rem;color:var(--sky);">🔒 Permanently locked before kickoff (${p.lockedAtIso ? formatUkDateTime(p.lockedAtIso) + ' UTC' : 'pre-kickoff'}) — frozen 1 hour before kickoff &amp; never altered after.</p>
      </div>

      <div class="kpi-grid">
        <div class="kpi-box"><div class="kpi-label">Actual FT Score</div><div class="kpi-value">${p.actualHomeGoals} - ${p.actualAwayGoals}</div></div>
        <div class="kpi-box"><div class="kpi-label">Locked Prediction</div><div class="kpi-value" style="color:var(--emerald);">${p.predictedHomeGoals} - ${p.predictedAwayGoals}</div></div>
        <div class="kpi-box"><div class="kpi-label">Locked Probs (H/D/A)</div><div class="kpi-value" style="font-size:1.05rem;">${Math.round(p.homeWinProbability * 100)}% / ${Math.round(p.drawProbability * 100)}% / ${Math.round(p.awayWinProbability * 100)}%</div></div>
        <div class="kpi-box"><div class="kpi-label">Pre-Match Absences</div><div class="kpi-value" style="font-size:1.05rem;">${esc(p.homeShortName)} ${ctx.homeInjuriesCount ?? 0} • ${esc(p.awayShortName)} ${ctx.awayInjuriesCount ?? 0}</div></div>
      </div>

      <div class="intel-grid" style="margin:12px 0 16px;">
        <div class="card">
          <h3>Pre-Kickoff Weather Snapshot</h3>
          <p class="muted">${esc(wSummary)}</p>
        </div>
        <div class="card">
          <h3>Pre-Kickoff Bookmaker Line</h3>
          <p class="muted">${esc(oddsSummary)}</p>
        </div>
      </div>

      ${modelRowsHtml ? `
        <h3 style="margin:14px 0 8px;">How All 6 Competing Models Predicted This Match Pre-Kickoff</h3>
        <div class="table-wrap">
          <table class="data-table">
            <thead><tr><th>Model Philosophy</th><th>Locked Call</th><th>H / D / A</th><th>Brier ↓</th><th>Result</th></tr></thead>
            <tbody>${modelRowsHtml}</tbody>
          </table>
        </div>
      ` : ''}
    `;
    return;
  }
  document.getElementById('matchModalContent').innerHTML = `
    <div style="margin-bottom:14px;">
      <div class="muted">Round ${p.round} • ${formatKickoff(p.kickoffIso)} • ${esc(p.stadiumName)} • Away travel ${fmtDist(p.travelDistanceKm)} ${p.derbyMatch ? '• 🔥 RIVALRY DERBY' : ''}</div>
      <h2 style="font-size:1.45rem;margin:6px 0;">${esc(p.homeTeamName)} ${p.predictedHomeGoals} - ${p.predictedAwayGoals} ${esc(p.awayTeamName)} ${lockInfo.badgeHtml}</h2>
      <p style="margin-bottom:6px;font-size:0.84rem;color:var(--sky);">${esc(lockInfo.detailText)}</p>
      <p>${esc(p.tacticalSummary)}</p>
      <p style="margin-top:6px;color:var(--gold);font-weight:600;">${esc(p.valueBetNote)}</p>
    </div>

    <div class="kpi-grid">
      <div class="kpi-box"><div class="kpi-label">Final Prob (H/D/A)</div><div class="kpi-value" style="font-size:1.05rem;">${Math.round(p.homeWinProbability * 100)}% / ${Math.round(p.drawProbability * 100)}% / ${Math.round(p.awayWinProbability * 100)}%</div></div>
      <div class="kpi-box"><div class="kpi-label">Pure Model (Pre-Odds)</div><div class="kpi-value" style="font-size:1.05rem;color:var(--sky);">${Math.round(p.pureModelHomeProb * 100)}% / ${Math.round(p.pureModelDrawProb * 100)}% / ${Math.round(p.pureModelAwayProb * 100)}%</div></div>
      <div class="kpi-box"><div class="kpi-label">Expected Goals (xG)</div><div class="kpi-value" style="font-size:1.05rem;color:var(--emerald);">${p.expectedHomeGoals.toFixed(2)} - ${p.expectedAwayGoals.toFixed(2)}</div></div>
      <div class="kpi-box"><div class="kpi-label">BTTS / Over 2.5</div><div class="kpi-value" style="font-size:1.05rem;">${Math.round(p.bttsProbability * 100)}% / ${Math.round(p.over25Probability * 100)}%</div></div>
    </div>

    <h3 style="margin-top:12px;">Most Likely Exact Scorelines (Dixon-Coles Poisson)</h3>
    <div class="score-chips">
      ${(p.topScorelines || []).map(s => `<div class="score-chip">${s.homeGoals}-${s.awayGoals} <span class="muted">(${(s.probability * 100).toFixed(1)}%)</span></div>`).join('')}
    </div>

    <h3 style="margin:14px 0 8px;">Active Factor Breakdown (${p.factors.length} enabled — toggle in Settings)</h3>
    ${(p.factors || []).map(f => {
      const pct = Math.min(50, Math.abs(f.homeAdvantageDelta) * 50);
      const isHome = f.homeAdvantageDelta >= 0;
      const fillStyle = isHome
        ? `left:${50 - pct}%;width:${pct}%;background:var(--emerald);`
        : `left:50%;width:${pct}%;background:var(--sky);`;
      const edgeLabel = isHome ? `${p.homeShortName} +${(f.homeAdvantageDelta * 100).toFixed(0)}` : `${p.awayShortName} +${(Math.abs(f.homeAdvantageDelta) * 100).toFixed(0)}`;
      return `
        <div class="factor-item">
          <div class="factor-top">
            <span>${esc(f.name)}</span>
            <span style="color:${isHome ? 'var(--emerald)' : 'var(--sky)'}">${edgeLabel}</span>
          </div>
          <div class="factor-bar-track"><div class="factor-bar-fill" style="${fillStyle}"></div></div>
          <div class="muted">${esc(f.explanation)}</div>
        </div>
      `;
    }).join('')}

    <div class="intel-grid" style="margin-top:14px;">
      <div class="card">
        <h3>Recent Head-to-Head &amp; Auto Injuries</h3>
        ${(p.h2hRecentSummaries || []).map(s => `<div class="muted" style="margin-bottom:4px;">• ${esc(s)}</div>`).join('') || '<div class="muted">No 2026/27 H2H meeting yet.</div>'}
        <hr class="divider" />
        ${([...(p.homeInjuries || []), ...(p.awayInjuries || [])]).map(i => `<div class="muted" style="margin-bottom:4px;">🩹 <strong>${esc(i.playerName)}</strong> (${i.status}): ${esc(i.reason)}</div>`).join('') || '<div class="muted">No major injuries detected for either club.</div>'}
      </div>
      <div class="card">
        <h3>Live Odds (${esc(odds.bookmaker)})</h3>
        <div class="form-grid">
          <input id="modBookie" class="text-input" value="${esc(odds.bookmaker)}" placeholder="Bookmaker" />
          <input id="modH" type="number" step="0.05" class="text-input" value="${odds.homeWinOdds}" />
          <input id="modD" type="number" step="0.05" class="text-input" value="${odds.drawOdds}" />
          <input id="modA" type="number" step="0.05" class="text-input" value="${odds.awayWinOdds}" />
        </div>
        <button class="btn-primary full-width" onclick="saveFixtureOdds('${p.fixtureId}')">Override Odds &amp; Recalculate</button>
      </div>
    </div>
  `;
}

async function triggerLiveSync() {
  const btn = document.getElementById('syncBtn');
  btn.disabled = true;
  btn.textContent = '⟳ Syncing...';
  try {
    snapshot = await ChampionshipEngine.syncLiveData();
    renderAll();
  } finally {
    btn.disabled = false;
    btn.textContent = '⟳ Refresh Live Intel';
  }
}

function toggleFactor(key, checked) {
  snapshot = ChampionshipEngine.toggleFactor(key, checked);
  renderAll();
}

function toggleUnit(key, checked) {
  snapshot = ChampionshipEngine.updateConfig({ [key]: checked });
  renderAll();
}

function applyPreset(mode) {
  snapshot = ChampionshipEngine.applyPreset(mode);
  renderAll();
}

function changeFavourite(teamId) {
  snapshot = ChampionshipEngine.setFavouriteTeam(teamId);
  renderAll();
}

function saveWeights() {
  const cfg = { ...snapshot.config };
  ['formWeight', 'homeAwayWeight', 'h2hWeight', 'injuryWeight', 'managerNewsWeight', 'weatherWeight', 'bookmakerBlendWeight', 'wildcardWeight']
    .forEach(k => { cfg[k] = parseFloat(document.getElementById('sl_' + k).value); });
  snapshot = ChampionshipEngine.updateConfig(cfg);
  renderAll();
}

function saveSettings() {
  const cfg = { ...snapshot.config };
  cfg.favouriteTeamId = document.getElementById('settingsFavSelect').value;
  cfg.monteCarloRuns = parseInt(document.getElementById('mcRunsInput').value, 10);
  cfg.theOddsApiKey = document.getElementById('apiOddsKey').value.trim();
  snapshot = ChampionshipEngine.updateConfig(cfg);
  renderAll();
}

function saveFixtureOdds(fixtureId) {
  snapshot = ChampionshipEngine.updateOdds(
    fixtureId,
    document.getElementById('modBookie').value.trim() || 'Custom Bookie',
    parseFloat(document.getElementById('modH').value),
    parseFloat(document.getElementById('modD').value),
    parseFloat(document.getElementById('modA').value)
  );
  renderAll();
}

function resetDefaults() {
  snapshot = ChampionshipEngine.resetDefaults();
  renderAll();
}

function formatUkDate(iso) {
  if (!iso || iso.length < 10) return iso || '';
  const m = /^(\d{4})-(\d{2})-(\d{2})/.exec(iso);
  return m ? `${m[3]}/${m[2]}/${m[1]}` : iso;
}

function formatUkDateTime(iso) {
  if (!iso) return '';
  const m = /^(\d{4})-(\d{2})-(\d{2})T(\d{2}:\d{2})/.exec(iso);
  if (m) return `${m[3]}/${m[2]}/${m[1]} ${m[4]}`;
  return formatUkDate(iso);
}

function formatKickoff(iso) {
  if (!iso) return '';
  const m = /^(\d{4})-(\d{2})-(\d{2})T(\d{2}:\d{2})/.exec(iso);
  return m ? `${m[3]}/${m[2]}/${m[1]} ${m[4]} UTC` : formatUkDate(iso);
}

function esc(s) {
  return String(s == null ? '' : s)
    .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
}

loadSnapshot();
triggerLiveSync();
