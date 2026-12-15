package com.championship.predictor.core.engine;

import com.championship.predictor.core.model.LeagueDataset;
import com.championship.predictor.core.model.MatchResult;
import com.championship.predictor.core.model.PredictorConfig;
import com.championship.predictor.core.model.SelfLearningReport;
import com.championship.predictor.core.model.Team;
import com.championship.predictor.core.util.GeoUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Walk-forward backtester & adaptive self-learning engine.
 * Evaluates pre-match predictions against actual played 2026/27 EFL Championship results
 * (strictly using only prior matches at each point in time — zero future leakage),
 * identifies working vs failing trends and per-club blind spots, and outputs bounded
 * calibration amendments automatically applied to future match predictions & monthly tables.
 */
public class SelfLearningAnalyzer {
    public static final String APP_LAUNCH_DATE_ISO = "2026-12-02";
    public static final int APP_LAUNCH_ROUND = 19;
    private static final double BASE_HOME_GOALS = 1.44;
    private static final double BASE_AWAY_GOALS = 1.12;

    private final PoissonScoreModel poisson = new PoissonScoreModel();

    public static boolean isPostLaunchMatch(MatchResult m) {
        if (m == null) return false;
        if (m.getRound() >= APP_LAUNCH_ROUND) return true;
        return m.getDateIso() != null && m.getDateIso().compareTo(APP_LAUNCH_DATE_ISO) >= 0;
    }

    public SelfLearningReport analyze(LeagueDataset dataset, PredictorConfig config) {
        SelfLearningReport report = new SelfLearningReport();
        report.active = config.isEnableSelfLearning();

        List<MatchResult> all = new ArrayList<>(dataset.getSeasonResults());
        all.sort(Comparator.comparing(MatchResult::getDateIso));
        Map<String, Team> teamMap = dataset.teamMap();

        if (all.size() < 48) {
            report.learnedInsights.add("Insufficient played matches yet for walk-forward calibration (need 48+ matches).");
            return report;
        }

        // Rolling online state updated strictly AFTER each match is evaluated (zero leakage!)
        Map<String, double[]> eloLive = new HashMap<>(); // [elo]
        Map<String, List<Integer>> recentPts = new HashMap<>();
        Map<String, List<Integer>> recentGd = new HashMap<>();
        Map<String, List<Integer>> homePts = new HashMap<>();
        Map<String, List<Integer>> awayPts = new HashMap<>();
        Map<String, List<Integer>> harshPts = new HashMap<>();
        Map<String, List<Integer>> dryPts = new HashMap<>();
        Map<String, List<MatchResult>> h2hHistory = new HashMap<>();

        for (Team t : dataset.getTeams()) {
            eloLive.put(t.getId(), new double[]{ 1500.0 });
            recentPts.put(t.getId(), new ArrayList<>());
            recentGd.put(t.getId(), new ArrayList<>());
            homePts.put(t.getId(), new ArrayList<>());
            awayPts.put(t.getId(), new ArrayList<>());
            harshPts.put(t.getId(), new ArrayList<>());
            dryPts.put(t.getId(), new ArrayList<>());
        }

        // Factor skill trackers: key -> [hits, decisiveCount]
        String[][] factorDefs = {
                { "elo", "Rolling Power Rating (Elo)" },
                { "form", "Recent Form Trajectory" },
                { "venue", "Home Fortress vs Away Form" },
                { "h2h", "Head-to-Head History" },
                { "travel", "Away Travel Distance Fatigue" },
                { "setPieces", "Set-Piece & Aerial Edge" },
                { "weather", "Weather & Team Climate Fit" }
        };
        Map<String, int[]> factorHits = new LinkedHashMap<>();
        for (String[] fd : factorDefs) factorHits.put(fd[0], new int[]{0, 0});

        // Per-club expected vs actual points trackers
        Map<String, double[]> clubStats = new HashMap<>(); // [actualPts, expectedPts, count]
        for (Team t : dataset.getTeams()) clubStats.put(t.getId(), new double[]{0.0, 0.0, 0.0});

        int postLaunchCount = 0;
        for (MatchResult m : all) {
            if (isPostLaunchMatch(m)) postLaunchCount++;
        }
        boolean postLaunchOnly = postLaunchCount > 0;
        report.postLaunchOnly = postLaunchOnly;
        report.evaluationScopeLabel = postLaunchOnly
                ? "Since App Launch (02/12/2026 • Round 19+)"
                : "Pre-Sync Baseline Warmup";

        int warmupMatches = 48; // Used only when no post-launch matches are loaded yet (offline static seed)
        int evaluated = 0, correctOutcome = 0, exactScores = 0, closeScores = 0;
        int highConfTotal = 0, highConfHits = 0, medConfTotal = 0, medConfHits = 0;
        double brierSum = 0.0;
        double sumPredHomeWin = 0.0, sumActHomeWin = 0.0;
        double sumPredDraw = 0.0, sumActDraw = 0.0;
        double sumPredGoals = 0.0, sumActGoals = 0.0;
        int harshCount = 0, dryCount = 0, harshGoals = 0, dryGoals = 0, harshHomeWins = 0, dryHomeWins = 0;

        List<SelfLearningReport.BacktestMatchEntry> allAudits = new ArrayList<>();

        for (int idx = 0; idx < all.size(); idx++) {
            MatchResult m = all.get(idx);
            Team home = teamMap.get(m.getHomeTeamId());
            Team away = teamMap.get(m.getAwayTeamId());
            if (home == null || away == null) continue;

            double hElo = eloLive.get(home.getId())[0];
            double aElo = eloLive.get(away.getId())[0];
            double hForm = rollingFormScore(recentPts.get(home.getId()), recentGd.get(home.getId()));
            double aForm = rollingFormScore(recentPts.get(away.getId()), recentGd.get(away.getId()));
            double hVenue = rollingVenueScore(homePts.get(home.getId()), 1.55);
            double aVenue = rollingVenueScore(awayPts.get(away.getId()), 1.15);

            String pairKey = home.getId().compareTo(away.getId()) < 0
                    ? home.getId() + "|" + away.getId() : away.getId() + "|" + home.getId();
            double h2hSig = rollingH2hSignal(h2hHistory.get(pairKey), home.getId());

            double travelKm = (home.getStadium() != null && away.getStadium() != null)
                    ? GeoUtils.haversineKm(home.getStadium().getLatitude(), home.getStadium().getLongitude(),
                    away.getStadium().getLatitude(), away.getStadium().getLongitude()) : 140.0;
            double travelSig = travelKm > 200.0 ? Math.min(0.35, ((travelKm - 200.0) / 260.0) * 0.35) : 0.0;
            double spSig = Math.max(-1.0, Math.min(1.0, (home.getSetPieceStrength() - away.getSetPieceStrength()) * 1.15));
            String wTag = m.getWeatherTag() != null ? m.getWeatherTag() : "DRY";
            boolean isHarsh = WeatherImpactAnalyzer.isHarshWeatherTag(wTag);
            double weatherSig = computePreMatchWeatherSignal(home, away, wTag,
                    harshPts.get(home.getId()), dryPts.get(home.getId()),
                    harshPts.get(away.getId()), dryPts.get(away.getId()));

            boolean shouldEvaluate = postLaunchOnly ? isPostLaunchMatch(m) : (idx >= warmupMatches);
            if (shouldEvaluate) {
                if (isHarsh) {
                    harshCount++;
                    harshGoals += (m.getHomeGoals() + m.getAwayGoals());
                    if (m.getHomeGoals() > m.getAwayGoals()) harshHomeWins++;
                } else {
                    dryCount++;
                    dryGoals += (m.getHomeGoals() + m.getAwayGoals());
                    if (m.getHomeGoals() > m.getAwayGoals()) dryHomeWins++;
                }
                double eloSig = Math.max(-1.0, Math.min(1.0, (hElo - aElo) / 200.0));
                double formSig = Math.max(-1.0, Math.min(1.0, (hForm - aForm) * 0.95));
                double venueSig = Math.max(-1.0, Math.min(1.0, (hVenue - aVenue) * 0.90 + 0.14));

                double net = eloSig * 0.42 + formSig * 0.44 + venueSig * 0.40
                        + h2hSig * 0.22 + travelSig * 0.15 + spSig * 0.14 + weatherSig * 0.24;
                double wGoalsMult = isHarsh ? 0.94 : 1.0;
                double lh = Math.max(0.40, Math.min(3.1, BASE_HOME_GOALS * Math.exp(net * 0.48) * wGoalsMult));
                double la = Math.max(0.32, Math.min(2.8, BASE_AWAY_GOALS * Math.exp(-net * 0.48) * wGoalsMult));

                PoissonScoreModel.PoissonResult p = poisson.compute(lh, la);
                String predOut = classifyOutcome(p);
                String actOut = m.getHomeGoals() > m.getAwayGoals() ? "H"
                        : (m.getHomeGoals() < m.getAwayGoals() ? "A" : "D");

                int predH = p.bestHomeGoals, predA = p.bestAwayGoals;
                if ("H".equals(predOut) && predH <= predA) { predH = Math.max(1, (int) Math.round(lh)); predA = Math.max(0, predH - 1); }
                else if ("A".equals(predOut) && predA <= predH) { predA = Math.max(1, (int) Math.round(la)); predH = Math.max(0, predA - 1); }
                else if ("D".equals(predOut) && predH != predA) { predH = predA = (int) Math.round((lh + la) / 2.0); }

                boolean hit = predOut.equals(actOut);
                boolean exact = predH == m.getHomeGoals() && predA == m.getAwayGoals();
                boolean close = hit && Math.abs(predH - m.getHomeGoals()) + Math.abs(predA - m.getAwayGoals()) <= 1;

                double yH = "H".equals(actOut) ? 1.0 : 0.0;
                double yD = "D".equals(actOut) ? 1.0 : 0.0;
                double yA = "A".equals(actOut) ? 1.0 : 0.0;
                double brier = Math.pow(p.homeWinProb - yH, 2)
                        + Math.pow(p.drawProb - yD, 2)
                        + Math.pow(p.awayWinProb - yA, 2);

                evaluated++;
                if (hit) correctOutcome++;
                if (exact) exactScores++;
                if (close) closeScores++;
                brierSum += brier;

                double maxP = Math.max(p.homeWinProb, Math.max(p.drawProb, p.awayWinProb));
                if (maxP >= 0.52) { highConfTotal++; if (hit) highConfHits++; }
                else if (maxP >= 0.42) { medConfTotal++; if (hit) medConfHits++; }

                sumPredHomeWin += p.homeWinProb; sumActHomeWin += yH;
                sumPredDraw += p.drawProb; sumActDraw += yD;
                sumPredGoals += (lh + la); sumActGoals += (m.getHomeGoals() + m.getAwayGoals());

                // Track per-factor directional skill on non-draw / decisive signals
                recordFactorSkill(factorHits.get("elo"), eloSig, actOut);
                recordFactorSkill(factorHits.get("form"), formSig, actOut);
                recordFactorSkill(factorHits.get("venue"), venueSig - 0.14, actOut);
                recordFactorSkill(factorHits.get("h2h"), h2hSig, actOut);
                recordFactorSkill(factorHits.get("travel"), travelSig, actOut);
                recordFactorSkill(factorHits.get("setPieces"), spSig, actOut);
                recordFactorSkillWithThreshold(factorHits.get("weather"), weatherSig, actOut, 0.06);

                // Track per-club expected vs actual points (to learn club-specific blind spots!)
                double expHomePts = 3.0 * p.homeWinProb + p.drawProb;
                double expAwayPts = 3.0 * p.awayWinProb + p.drawProb;
                int actHomePts = m.getHomeGoals() > m.getAwayGoals() ? 3 : (m.getHomeGoals() == m.getAwayGoals() ? 1 : 0);
                int actAwayPts = m.getAwayGoals() > m.getHomeGoals() ? 3 : (m.getHomeGoals() == m.getAwayGoals() ? 1 : 0);

                double[] hs = clubStats.get(home.getId());
                hs[0] += actHomePts; hs[1] += expHomePts; hs[2] += 1;
                double[] as = clubStats.get(away.getId());
                as[0] += actAwayPts; as[1] += expAwayPts; as[2] += 1;

                SelfLearningReport.BacktestMatchEntry entry = new SelfLearningReport.BacktestMatchEntry();
                entry.dateIso = m.getDateIso();
                entry.round = m.getRound();
                entry.homeTeamName = home.getName();
                entry.awayTeamName = away.getName();
                entry.predictedHomeGoals = predH;
                entry.predictedAwayGoals = predA;
                entry.actualHomeGoals = m.getHomeGoals();
                entry.actualAwayGoals = m.getAwayGoals();
                entry.predictedOutcome = predOut;
                entry.actualOutcome = actOut;
                entry.homeProb = round3(p.homeWinProb);
                entry.drawProb = round3(p.drawProb);
                entry.awayProb = round3(p.awayWinProb);
                entry.outcomeCorrect = hit;
                entry.exactScoreCorrect = exact;
                entry.brierError = round3(brier);
                entry.weatherTag = wTag;
                allAudits.add(entry);
            }

            // Update rolling state STRICTLY AFTER evaluating this match
            int hP = m.getHomeGoals() > m.getAwayGoals() ? 3 : (m.getHomeGoals() == m.getAwayGoals() ? 1 : 0);
            int aP = m.getAwayGoals() > m.getHomeGoals() ? 3 : (m.getHomeGoals() == m.getAwayGoals() ? 1 : 0);
            pushWindow(recentPts.get(home.getId()), hP, 8);
            pushWindow(recentPts.get(away.getId()), aP, 8);
            pushWindow(recentGd.get(home.getId()), m.getHomeGoals() - m.getAwayGoals(), 8);
            pushWindow(recentGd.get(away.getId()), m.getAwayGoals() - m.getHomeGoals(), 8);
            pushWindow(homePts.get(home.getId()), hP, 8);
            pushWindow(awayPts.get(away.getId()), aP, 8);
            if (isHarsh) {
                harshPts.get(home.getId()).add(hP);
                harshPts.get(away.getId()).add(aP);
            } else {
                dryPts.get(home.getId()).add(hP);
                dryPts.get(away.getId()).add(aP);
            }
            h2hHistory.computeIfAbsent(pairKey, k -> new ArrayList<>()).add(m);

            // Standard K=24 Elo update
            double expectedH = 1.0 / (1.0 + Math.pow(10.0, (aElo - (hElo + 35.0)) / 400.0));
            double actualH = hP == 3 ? 1.0 : (hP == 1 ? 0.5 : 0.0);
            double deltaElo = 24.0 * (actualH - expectedH);
            eloLive.get(home.getId())[0] = hElo + deltaElo;
            eloLive.get(away.getId())[0] = aElo - deltaElo;
        }

        if (evaluated == 0) return report;

        report.matchesEvaluated = evaluated;
        report.outcomesCorrect = correctOutcome;
        report.outcomeAccuracyPercent = round1((double) correctOutcome / evaluated * 100.0);
        report.exactScoresCorrect = exactScores;
        report.exactScorePercent = round1((double) exactScores / evaluated * 100.0);
        report.closeScoresCorrect = closeScores;
        report.closeScorePercent = round1((double) closeScores / evaluated * 100.0);
        report.brierScore = round3(brierSum / evaluated);
        report.highConfidenceAccuracyPercent = highConfTotal > 0 ? round1((double) highConfHits / highConfTotal * 100.0) : 0.0;
        report.mediumConfidenceAccuracyPercent = medConfTotal > 0 ? round1((double) medConfHits / medConfTotal * 100.0) : 0.0;
        report.harshWeatherMatches = harshCount;
        report.dryWeatherMatches = dryCount;
        report.harshAvgGoals = harshCount > 0 ? round2((double) harshGoals / harshCount) : 0.0;
        report.dryAvgGoals = dryCount > 0 ? round2((double) dryGoals / dryCount) : 0.0;
        report.harshHomeWinPercent = harshCount > 0 ? round1((double) harshHomeWins / harshCount * 100.0) : 0.0;
        report.dryHomeWinPercent = dryCount > 0 ? round1((double) dryHomeWins / dryCount * 100.0) : 0.0;

        // 1. Learn systemic league calibrations (bounded with shrinkage so we never overreact)
        double homeBiasDiff = (sumActHomeWin - sumPredHomeWin) / evaluated;
        report.homeAdvantageCorrection = round3(Math.max(-0.18, Math.min(0.18, homeBiasDiff * 0.85)));

        double drawBiasDiff = (sumActDraw - sumPredDraw) / evaluated;
        report.drawCalibrationShift = round3(Math.max(-0.06, Math.min(0.06, drawBiasDiff * 0.55)));

        double goalsRatio = sumPredGoals > 0 ? (sumActGoals / sumPredGoals) : 1.0;
        report.goalsTempoMultiplier = round3(Math.max(0.88, Math.min(1.14, 0.55 + 0.45 * goalsRatio)));

        // 2. Learn per-factor adaptive weight multipliers
        for (String[] fd : factorDefs) {
            int[] st = factorHits.get(fd[0]);
            double rate = st[1] > 0 ? (double) st[0] / st[1] : 0.50;
            double confidence = Math.min(1.0, st[1] / 35.0);
            // Center at 50% directional accuracy; boost above, damp below
            double mult = 1.0 + (rate - 0.50) * 1.40 * confidence;
            mult = round2(Math.max(0.68, Math.min(1.42, mult)));
            String status = mult >= 1.08 ? "BOOSTED" : (mult <= 0.92 ? "DAMPED" : "NEUTRAL");
            report.factorMultipliers.put(fd[0], mult);
            report.factorSkills.add(new SelfLearningReport.FactorSkill(
                    fd[0], fd[1], st[1], round1(rate * 100.0), mult, status));
        }

        // 3. Learn per-club overperformance / underperformance residual corrections
        List<SelfLearningReport.ClubBias> biases = new ArrayList<>();
        int minClubGames = postLaunchOnly ? 2 : 4;
        for (Team t : dataset.getTeams()) {
            double[] cs = clubStats.get(t.getId());
            int cnt = (int) cs[2];
            if (cnt < minClubGames) continue;
            double actPpg = cs[0] / cnt;
            double expPpg = cs[1] / cnt;
            double resPpg = actPpg - expPpg;
            double shrink = Math.min(1.0, cnt / (postLaunchOnly ? 6.0 : 14.0));
            double adj = round3(Math.max(-0.24, Math.min(0.24, resPpg * 0.28 * shrink)));
            report.clubAdjustments.put(t.getId(), adj);
            biases.add(new SelfLearningReport.ClubBias(
                    t.getId(), t.getName(), t.getShortName(), cnt,
                    round2(actPpg), round2(expPpg), round2(resPpg), adj));
        }

        biases.sort(Comparator.comparingDouble((SelfLearningReport.ClubBias b) -> b.residualPpg).reversed());
        for (int i = 0; i < Math.min(5, biases.size()); i++) {
            if (biases.get(i).residualPpg > 0.05) report.topOverperformers.add(biases.get(i));
        }
        for (int i = biases.size() - 1; i >= Math.max(0, biases.size() - 5); i--) {
            if (biases.get(i).residualPpg < -0.05) report.topUnderperformers.add(biases.get(i));
        }

        // 4. Generate plain-English Good & Bad Trend Insights (post-launch scope!)
        report.learnedInsights.add(String.format(Locale.UK,
                "%s across %d real matches: %.1f%% outcome accuracy, %.3f Brier score (random = 0.667), %.1f%% high-confidence hit rate.",
                postLaunchOnly ? "Since app launch (02/12/2026)" : "Walk-forward evaluation",
                evaluated, report.outcomeAccuracyPercent, report.brierScore, report.highConfidenceAccuracyPercent));

        if (Math.abs(homeBiasDiff) >= 0.025) {
            report.learnedInsights.add(String.format(Locale.UK,
                    "%s trend: 2026/27 home wins are %.1f%% %s than baseline — applied %+.3f home-edge calibration to upcoming matches.",
                    homeBiasDiff > 0 ? "Home fortress" : "Away resilience",
                    Math.abs(homeBiasDiff) * 100.0, homeBiasDiff > 0 ? "higher" : "lower", report.homeAdvantageCorrection));
        }
        if (Math.abs(report.goalsTempoMultiplier - 1.0) >= 0.025) {
            report.learnedInsights.add(String.format(Locale.UK,
                    "Scoring tempo trend: actual 2026/27 Championship matches average %.2f goals/game vs %.2f expected — xG tempo scaled by %.2fx.",
                    sumActGoals / evaluated, sumPredGoals / evaluated, report.goalsTempoMultiplier));
        }

        int minFactorGames = postLaunchOnly ? 6 : 12;
        SelfLearningReport.FactorSkill bestF = report.factorSkills.stream()
                .filter(f -> f.decisiveMatches >= minFactorGames)
                .max(Comparator.comparingDouble(f -> f.hitRatePercent)).orElse(null);
        SelfLearningReport.FactorSkill worstF = report.factorSkills.stream()
                .filter(f -> f.decisiveMatches >= minFactorGames)
                .min(Comparator.comparingDouble(f -> f.hitRatePercent)).orElse(null);
        if (bestF != null) {
            report.learnedInsights.add(String.format(Locale.UK,
                    "Strongest 2026/27 signal: %s (%.1f%% directional hit rate) — automatically boosted to %.2fx weight.",
                    bestF.factorName, bestF.hitRatePercent, bestF.learnedMultiplier));
        }
        if (worstF != null && worstF.hitRatePercent < 50.0) {
            report.learnedInsights.add(String.format(Locale.UK,
                    "Noisiest 2026/27 signal: %s (%.1f%% hit rate) — automatically damped to %.2fx weight to reduce false signals.",
                    worstF.factorName, worstF.hitRatePercent, worstF.learnedMultiplier));
        }
        if (!report.topOverperformers.isEmpty()) {
            SelfLearningReport.ClubBias b = report.topOverperformers.get(0);
            report.learnedInsights.add(String.format(Locale.UK,
                    "Biggest overperformer vs model: %s (%.2f actual PPG vs %.2f expected) — future predictions boosted (%+.2f).",
                    b.teamName, b.actualPpg, b.expectedPpg, b.appliedAdjustment));
        }
        if (!report.topUnderperformers.isEmpty()) {
            SelfLearningReport.ClubBias b = report.topUnderperformers.get(0);
            report.learnedInsights.add(String.format(Locale.UK,
                    "Biggest underperformer vs model: %s (%.2f actual PPG vs %.2f expected) — future predictions tempered (%+.2f).",
                    b.teamName, b.actualPpg, b.expectedPpg, b.appliedAdjustment));
        }
        if (harshCount >= 3 && dryCount >= 3) {
            Double wMult = report.factorMultipliers.getOrDefault("weather", 1.0);
            report.learnedInsights.add(String.format(Locale.UK,
                    "Weather impact since launch: %d wet/windy/cold matches averaged %.2f goals (%.1f%% home wins) vs %.2f goals (%.1f%% home wins) in %d dry games — Weather Fit weighted at %.2fx.",
                    harshCount, report.harshAvgGoals, report.harshHomeWinPercent,
                    report.dryAvgGoals, report.dryHomeWinPercent, dryCount, wMult));
        }

        // Keep newest 36 matches first for the Audit Log
        Collections.reverse(allAudits);
        report.recentAudits = new ArrayList<>(allAudits.subList(0, Math.min(36, allAudits.size())));

        // 5. Evaluate Learning-Over-Time Curve (True Online Self-Learning vs Baseline across chronological round blocks!)
        computeLearningTrendOverTime(all, dataset, report);

        // 6. Historical League Table Backtests (Past Predicted Table vs Actual Current Table at R6, R10, R14!)
        computeHistoricalTableBacktests(all, dataset, report);

        // 7. Competing Prediction Models Arena (6 distinct model philosophies compared head-to-head over time!)
        computeModelComparisons(all, dataset, report);

        return report;
    }

    private void computeLearningTrendOverTime(List<MatchResult> all, LeagueDataset dataset, SelfLearningReport report) {
        Map<String, Team> teamMap = dataset.teamMap();
        Map<String, double[]> eloLive = new HashMap<>();
        Map<String, List<Integer>> rPts = new HashMap<>(), rGd = new HashMap<>(), hPts = new HashMap<>(), aPts = new HashMap<>();
        Map<String, double[]> onlineClubRes = new HashMap<>(); // [actPts, expPts, cnt]
        for (Team t : dataset.getTeams()) {
            eloLive.put(t.getId(), new double[]{1500.0});
            rPts.put(t.getId(), new ArrayList<>());
            rGd.put(t.getId(), new ArrayList<>());
            hPts.put(t.getId(), new ArrayList<>());
            aPts.put(t.getId(), new ArrayList<>());
            onlineClubRes.put(t.getId(), new double[]{0.0, 0.0, 0.0});
        }

        // Group matches by round
        Map<Integer, List<MatchResult>> byRound = new LinkedHashMap<>();
        for (MatchResult m : all) {
            byRound.computeIfAbsent(m.getRound(), k -> new ArrayList<>()).add(m);
        }
        List<Integer> rounds = new ArrayList<>(byRound.keySet());
        Collections.sort(rounds);

        double cumPredHome = 0, cumActHome = 0, cumPredGoals = 0, cumActGoals = 0;
        int cumEval = 0;
        double baseBrierTot = 0, learnBrierTot = 0;
        int baseHitsTot = 0, learnHitsTot = 0;

        // Per-round metrics stored so we can aggregate into clean 3-round blocks
        List<double[]> roundMetrics = new ArrayList<>(); // [round, n, baseHits, learnHits, baseBrier, learnBrier]

        for (int rnd : rounds) {
            List<MatchResult> matches = byRound.get(rnd);
            int rN = 0, rBaseH = 0, rLearnH = 0;
            double rBaseB = 0, rLearnB = 0;

            // Current online learned parameters strictly from PRIOR evaluated rounds only!
            double homeCorr = cumEval >= 12 ? Math.max(-0.16, Math.min(0.16, ((cumActHome - cumPredHome) / cumEval) * 0.75)) : 0.0;
            double tempoCorr = cumEval >= 12 && cumPredGoals > 0
                    ? Math.max(0.88, Math.min(1.14, 0.55 + 0.45 * (cumActGoals / cumPredGoals))) : 1.0;

            for (MatchResult m : matches) {
                Team home = teamMap.get(m.getHomeTeamId());
                Team away = teamMap.get(m.getAwayTeamId());
                if (home == null || away == null) continue;

                double hElo = eloLive.get(home.getId())[0], aElo = eloLive.get(away.getId())[0];
                double hForm = rollingFormScore(rPts.get(home.getId()), rGd.get(home.getId()));
                double aForm = rollingFormScore(rPts.get(away.getId()), rGd.get(away.getId()));
                double hVen = rollingVenueScore(hPts.get(home.getId()), 1.55);
                double aVen = rollingVenueScore(aPts.get(away.getId()), 1.15);

                boolean evalRound = report.postLaunchOnly ? (rnd >= APP_LAUNCH_ROUND) : (rnd >= 5);
                if (evalRound) {
                    double baseNet = Math.max(-1, Math.min(1, (hElo - aElo) / 200.0)) * 0.42
                            + Math.max(-1, Math.min(1, (hForm - aForm) * 0.95)) * 0.44
                            + Math.max(-1, Math.min(1, (hVen - aVen) * 0.90 + 0.14)) * 0.40;
                    double bLh = Math.max(0.40, Math.min(3.1, BASE_HOME_GOALS * Math.exp(baseNet * 0.48)));
                    double bLa = Math.max(0.32, Math.min(2.8, BASE_AWAY_GOALS * Math.exp(-baseNet * 0.48)));
                    PoissonScoreModel.PoissonResult bp = poisson.compute(bLh, bLa);

                    // Online self-learned prediction using strictly prior rounds' club residuals & biases
                    double hAdj = clubResidual(onlineClubRes.get(home.getId()));
                    double aAdj = clubResidual(onlineClubRes.get(away.getId()));
                    double learnNet = baseNet + (hAdj - aAdj) + homeCorr;
                    double lLh = Math.max(0.40, Math.min(3.1, BASE_HOME_GOALS * Math.exp(learnNet * 0.48) * tempoCorr));
                    double lLa = Math.max(0.32, Math.min(2.8, BASE_AWAY_GOALS * Math.exp(-learnNet * 0.48) * tempoCorr));
                    PoissonScoreModel.PoissonResult lp = poisson.compute(lLh, lLa);

                    String actOut = m.getHomeGoals() > m.getAwayGoals() ? "H" : (m.getHomeGoals() < m.getAwayGoals() ? "A" : "D");
                    double yH = "H".equals(actOut) ? 1.0 : 0.0;
                    double yD = "D".equals(actOut) ? 1.0 : 0.0;
                    double yA = "A".equals(actOut) ? 1.0 : 0.0;

                    String bPred = classifyOutcome(bp);
                    String lPred = classifyOutcome(lp);

                    double bBrier = Math.pow(bp.homeWinProb - yH, 2) + Math.pow(bp.drawProb - yD, 2) + Math.pow(bp.awayWinProb - yA, 2);
                    double lBrier = Math.pow(lp.homeWinProb - yH, 2) + Math.pow(lp.drawProb - yD, 2) + Math.pow(lp.awayWinProb - yA, 2);

                    rN++;
                    if (bPred.equals(actOut)) { rBaseH++; baseHitsTot++; }
                    if (lPred.equals(actOut)) { rLearnH++; learnHitsTot++; }
                    rBaseB += bBrier; baseBrierTot += bBrier;
                    rLearnB += lBrier; learnBrierTot += lBrier;

                    cumEval++;
                    cumPredHome += bp.homeWinProb; cumActHome += yH;
                    cumPredGoals += (bLh + bLa); cumActGoals += (m.getHomeGoals() + m.getAwayGoals());

                    int actHP = m.getHomeGoals() > m.getAwayGoals() ? 3 : (m.getHomeGoals() == m.getAwayGoals() ? 1 : 0);
                    int actAP = m.getAwayGoals() > m.getHomeGoals() ? 3 : (m.getAwayGoals() == m.getHomeGoals() ? 1 : 0);
                    double[] hcs = onlineClubRes.get(home.getId());
                    hcs[0] += actHP; hcs[1] += (3.0 * bp.homeWinProb + bp.drawProb); hcs[2] += 1;
                    double[] acs = onlineClubRes.get(away.getId());
                    acs[0] += actAP; acs[1] += (3.0 * bp.awayWinProb + bp.drawProb); acs[2] += 1;
                }

                int hP = m.getHomeGoals() > m.getAwayGoals() ? 3 : (m.getHomeGoals() == m.getAwayGoals() ? 1 : 0);
                int aP = m.getAwayGoals() > m.getHomeGoals() ? 3 : (m.getAwayGoals() == m.getHomeGoals() ? 1 : 0);
                pushWindow(rPts.get(home.getId()), hP, 8); pushWindow(rPts.get(away.getId()), aP, 8);
                pushWindow(rGd.get(home.getId()), m.getHomeGoals() - m.getAwayGoals(), 8);
                pushWindow(rGd.get(away.getId()), m.getAwayGoals() - m.getHomeGoals(), 8);
                pushWindow(hPts.get(home.getId()), hP, 8); pushWindow(aPts.get(away.getId()), aP, 8);
                double expH = 1.0 / (1.0 + Math.pow(10.0, (aElo - (hElo + 35.0)) / 400.0));
                double dElo = 24.0 * ((hP == 3 ? 1.0 : hP == 1 ? 0.5 : 0.0) - expH);
                eloLive.get(home.getId())[0] = hElo + dElo;
                eloLive.get(away.getId())[0] = aElo - dElo;
            }
            if (rN > 0) roundMetrics.add(new double[]{rnd, rN, rBaseH, rLearnH, rBaseB, rLearnB});
        }

        if (cumEval == 0) return;
        report.baselineOverallBrier = round3(baseBrierTot / cumEval);
        report.learnedOverallBrier = round3(learnBrierTot / cumEval);
        report.baselineOverallAccuracyPercent = round1((double) baseHitsTot / cumEval * 100.0);
        report.learnedOverallAccuracyPercent = round1((double) learnHitsTot / cumEval * 100.0);

        // Show individual rounds when <= 8 post-launch rounds exist, then group into 2- or 3-round blocks
        int blockSize = roundMetrics.size() <= 8 ? 1 : (roundMetrics.size() <= 14 ? 2 : 3);
        for (int i = 0; i < roundMetrics.size(); i += blockSize) {
            int end = Math.min(roundMetrics.size(), i + blockSize);
            int startR = (int) roundMetrics.get(i)[0];
            int endR = (int) roundMetrics.get(end - 1)[0];
            int n = 0, bH = 0, lH = 0;
            double bB = 0, lB = 0;
            for (int k = i; k < end; k++) {
                double[] rm = roundMetrics.get(k);
                n += (int) rm[1]; bH += (int) rm[2]; lH += (int) rm[3]; bB += rm[4]; lB += rm[5];
            }
            SelfLearningReport.LearningTrendBlock blk = new SelfLearningReport.LearningTrendBlock();
            blk.startRound = startR; blk.endRound = endR; blk.matches = n;
            blk.label = startR == endR ? ("R" + startR) : ("R" + startR + "–R" + endR);
            blk.baselineAccuracyPercent = round1((double) bH / n * 100.0);
            blk.learnedAccuracyPercent = round1((double) lH / n * 100.0);
            blk.baselineBrier = round3(bB / n);
            blk.learnedBrier = round3(lB / n);
            blk.brierImprovement = round3((bB - lB) / n);
            report.learningTrendBlocks.add(blk);
        }

        // Honest Learning Verdict comparing recent blocks vs early blocks & learned vs baseline Brier
        double brierGain = report.baselineOverallBrier - report.learnedOverallBrier;
        double recentGain = 0.0;
        if (report.learningTrendBlocks.size() >= 2) {
            SelfLearningReport.LearningTrendBlock first = report.learningTrendBlocks.get(0);
            SelfLearningReport.LearningTrendBlock last = report.learningTrendBlocks.get(report.learningTrendBlocks.size() - 1);
            recentGain = first.learnedBrier - last.learnedBrier;
        }
        if (brierGain >= 0.004 || recentGain >= 0.020) {
            report.learningVerdict = "IMPROVING";
            report.learningVerdictSummary = String.format(Locale.UK,
                    "Learning well: Online Self-Learning Brier %.3f vs Baseline %.3f (Δ %+.3f) with recent block trend improving.",
                    report.learnedOverallBrier, report.baselineOverallBrier, brierGain);
        } else if (brierGain <= -0.012) {
            report.learningVerdict = "STRUGGLING";
            report.learningVerdictSummary = String.format(Locale.UK,
                    "Needs caution: Championship volatility made self-learning slightly noisier than baseline (Brier %.3f vs %.3f); try toggling Self-Learning OFF to compare.",
                    report.learnedOverallBrier, report.baselineOverallBrier);
        } else {
            report.learningVerdict = "STABLE";
            report.learningVerdictSummary = String.format(Locale.UK,
                    "Tracking steady: Self-Learning Brier %.3f vs Baseline %.3f (%.1f%% vs %.1f%% accuracy) across %d matches.",
                    report.learnedOverallBrier, report.baselineOverallBrier,
                    report.learnedOverallAccuracyPercent, report.baselineOverallAccuracyPercent, cumEval);
        }
    }

    /**
     * Tests historical league table prediction accuracy:
     * Freezes knowledge at past checkpoints (e.g., After R6, After R10, After R14),
     * predicts the table at the latest played round using ONLY prior results,
     * and compares predicted vs actual positions & points across all 24 clubs!
     */
    private void computeHistoricalTableBacktests(List<MatchResult> all, LeagueDataset dataset, SelfLearningReport report) {
        int maxRound = 0;
        for (MatchResult m : all) if (m.getRound() > maxRound) maxRound = m.getRound();
        if (maxRound < 8) return;

        List<Team> teams = dataset.getTeams();
        Map<String, Team> teamMap = dataset.teamMap();
        Map<String, Integer> deds = dataset.getPointDeductions() != null ? dataset.getPointDeductions() : Collections.emptyMap();

        // Compute ACTUAL current standings from all played results
        Map<String, int[]> actualMap = computeStandingsUpToRound(all, maxRound, teams, deds);
        List<String> actualOrder = rankTeams(actualMap, teamMap);
        Map<String, Integer> actualPos = new HashMap<>();
        for (int i = 0; i < actualOrder.size(); i++) actualPos.put(actualOrder.get(i), i + 1);

        // Choose checkpoints strictly at or after App Launch (R18 launch baseline -> Actual current table) when postLaunchOnly!
        List<Integer> checkpoints = new ArrayList<>();
        if (report.postLaunchOnly) {
            int launchBase = APP_LAUNCH_ROUND - 1; // R18 = standings on launch day (02/12/2026)
            if (launchBase < maxRound) checkpoints.add(launchBase);
            for (int r = APP_LAUNCH_ROUND; r < maxRound; r++) {
                if (checkpoints.size() < 4 && (r == APP_LAUNCH_ROUND || r == maxRound - 1 || (r - APP_LAUNCH_ROUND) % 2 == 0)) {
                    if (!checkpoints.contains(r)) checkpoints.add(r);
                }
            }
        } else {
            int c1 = Math.max(5, maxRound / 3);
            int c2 = Math.max(c1 + 3, (maxRound * 2) / 3);
            int c3 = Math.max(c2 + 2, maxRound - 4);
            if (c1 < maxRound - 1) checkpoints.add(c1);
            if (c2 < maxRound - 1 && !checkpoints.contains(c2)) checkpoints.add(c2);
            if (c3 < maxRound - 1 && !checkpoints.contains(c3)) checkpoints.add(c3);
        }

        for (int cpRound : checkpoints) {
            Map<String, int[]> cpTable = computeStandingsUpToRound(all, cpRound, teams, deds);
            // Derive Elo strictly from matches <= cpRound
            Map<String, Double> cpElo = new HashMap<>();
            for (Team t : teams) {
                int[] st = cpTable.get(t.getId());
                double gp = Math.max(1, st[0]);
                double ppg = (st[1] + Math.abs(deds.getOrDefault(t.getId(), 0))) / gp;
                double gdPg = st[2] / gp;
                cpElo.put(t.getId(), 1500.0 + (ppg - 1.38) * 130.0 + gdPg * 30.0);
            }

            // Expected points & GD accumulated across all real fixtures played from cpRound+1 .. maxRound
            Map<String, Double> predPts = new HashMap<>();
            Map<String, Double> predGd = new HashMap<>();
            for (Team t : teams) {
                int[] st = cpTable.get(t.getId());
                predPts.put(t.getId(), (double) st[1]);
                predGd.put(t.getId(), (double) st[2]);
            }
            for (MatchResult m : all) {
                if (m.getRound() <= cpRound || m.getRound() > maxRound) continue;
                Double hE = cpElo.get(m.getHomeTeamId()), aE = cpElo.get(m.getAwayTeamId());
                if (hE == null || aE == null) continue;
                double net = ((hE - aE) / 230.0) * 0.55 + 0.14;
                double lh = Math.max(0.45, Math.min(3.0, BASE_HOME_GOALS * Math.exp(net * 0.48)));
                double la = Math.max(0.35, Math.min(2.7, BASE_AWAY_GOALS * Math.exp(-net * 0.48)));
                PoissonScoreModel.PoissonResult p = poisson.compute(lh, la);
                predPts.merge(m.getHomeTeamId(), 3.0 * p.homeWinProb + p.drawProb, Double::sum);
                predPts.merge(m.getAwayTeamId(), 3.0 * p.awayWinProb + p.drawProb, Double::sum);
                predGd.merge(m.getHomeTeamId(), lh - la, Double::sum);
                predGd.merge(m.getAwayTeamId(), la - lh, Double::sum);
            }

            List<String> predOrder = new ArrayList<>();
            for (Team t : teams) predOrder.add(t.getId());
            predOrder.sort((a, b) -> {
                int c = Double.compare(predPts.get(b), predPts.get(a));
                return c != 0 ? c : Double.compare(predGd.get(b), predGd.get(a));
            });
            Map<String, Integer> predPos = new HashMap<>();
            for (int i = 0; i < predOrder.size(); i++) predPos.put(predOrder.get(i), i + 1);

            SelfLearningReport.HistoricalTableBacktest bt = new SelfLearningReport.HistoricalTableBacktest();
            bt.checkpointId = "FROM_R" + cpRound;
            bt.label = (cpRound == APP_LAUNCH_ROUND - 1 ? "At Launch (R18)" : ("After R" + cpRound)) + " → Actual R" + maxRound;
            bt.fromRound = cpRound;
            bt.toRound = maxRound;

            double absRankErr = 0, absPtsErr = 0, sumD2 = 0;
            int zoneHits = 0, exact = 0, withinTwo = 0;
            for (String tid : actualOrder) {
                Team t = teamMap.get(tid);
                int aPos = actualPos.get(tid);
                int pPos = predPos.get(tid);
                int diff = pPos - aPos;
                int aPts = actualMap.get(tid)[1];
                double pPts = round1(predPts.get(tid));
                boolean zMatch = LeagueTableSimulator.zoneForPosition(aPos)
                        .equals(LeagueTableSimulator.zoneForPosition(pPos));

                absRankErr += Math.abs(diff);
                absPtsErr += Math.abs(aPts - pPts);
                sumD2 += (double) diff * diff;
                if (zMatch) zoneHits++;
                if (diff == 0) exact++;
                if (Math.abs(diff) <= 2) withinTwo++;

                SelfLearningReport.TableComparisonRow row = new SelfLearningReport.TableComparisonRow();
                row.teamId = tid;
                row.teamName = t.getName();
                row.shortName = t.getShortName();
                row.actualPosition = aPos;
                row.predictedPosition = pPos;
                row.rankError = diff;
                row.actualPoints = aPts;
                row.predictedPoints = pPts;
                row.pointsError = round1(aPts - pPts);
                row.zoneMatched = zMatch;
                bt.rows.add(row);
            }

            int n = teams.size();
            bt.meanRankError = round2(absRankErr / n);
            bt.meanPointsError = round2(absPtsErr / n);
            bt.spearmanCorrelation = round3(1.0 - (6.0 * sumD2) / (n * ((double) n * n - 1.0)));
            bt.zoneAccuracyPercent = round1((double) zoneHits / n * 100.0);
            bt.exactRankHits = exact;
            bt.withinTwoRanksHits = withinTwo;
            report.tableBacktests.add(bt);
        }
    }

    private Map<String, int[]> computeStandingsUpToRound(List<MatchResult> all, int maxRound,
                                                         List<Team> teams, Map<String, Integer> deds) {
        Map<String, int[]> map = new HashMap<>(); // [played, pts, gd, gf]
        for (Team t : teams) map.put(t.getId(), new int[]{0, 0, 0, 0});
        for (MatchResult m : all) {
            if (m.getRound() > maxRound) continue;
            int[] h = map.get(m.getHomeTeamId()), a = map.get(m.getAwayTeamId());
            if (h == null || a == null) continue;
            h[0]++; a[0]++;
            h[2] += (m.getHomeGoals() - m.getAwayGoals());
            a[2] += (m.getAwayGoals() - m.getHomeGoals());
            h[3] += m.getHomeGoals(); a[3] += m.getAwayGoals();
            if (m.getHomeGoals() > m.getAwayGoals()) h[1] += 3;
            else if (m.getHomeGoals() < m.getAwayGoals()) a[1] += 3;
            else { h[1] += 1; a[1] += 1; }
        }
        for (Map.Entry<String, Integer> e : deds.entrySet()) {
            int[] st = map.get(e.getKey());
            if (st != null) st[1] = Math.max(0, st[1] - Math.abs(e.getValue()));
        }
        return map;
    }

    private List<String> rankTeams(Map<String, int[]> map, Map<String, Team> teamMap) {
        List<String> ids = new ArrayList<>(map.keySet());
        ids.sort((a, b) -> {
            int[] sa = map.get(a), sb = map.get(b);
            int c = Integer.compare(sb[1], sa[1]);
            if (c != 0) return c;
            c = Integer.compare(sb[2], sa[2]);
            if (c != 0) return c;
            c = Integer.compare(sb[3], sa[3]);
            return c != 0 ? c : teamMap.get(a).getName().compareTo(teamMap.get(b).getName());
        });
        return ids;
    }

    private double clubResidual(double[] cs) {
        if (cs == null || cs[2] < 3) return 0.0;
        double resPpg = (cs[0] - cs[1]) / cs[2];
        double shrink = Math.min(1.0, cs[2] / 12.0);
        return Math.max(-0.22, Math.min(0.22, resPpg * 0.25 * shrink));
    }

    private void recordFactorSkill(int[] counter, double signal, String actualOutcome) {
        recordFactorSkillWithThreshold(counter, signal, actualOutcome, 0.12);
    }

    private void recordFactorSkillWithThreshold(int[] counter, double signal, String actualOutcome, double minAbs) {
        if (Math.abs(signal) < minAbs || "D".equals(actualOutcome)) return;
        counter[1]++;
        if ((signal > 0 && "H".equals(actualOutcome)) || (signal < 0 && "A".equals(actualOutcome))) {
            counter[0]++;
        }
    }

    private double computePreMatchWeatherSignal(Team home, Team away, String weatherTag,
                                                List<Integer> homeHarshPts, List<Integer> homeDryPts,
                                                List<Integer> awayHarshPts, List<Integer> awayDryPts) {
        String tag = weatherTag == null ? "DRY" : weatherTag.toUpperCase(Locale.ROOT);
        boolean harsh = WeatherImpactAnalyzer.isHarshWeatherTag(tag);
        double baseSev = "WET_WINDY".equals(tag) ? 0.85
                : ("WET".equals(tag) || "HEAVY_RAIN".equals(tag) ? 0.65
                : ("WINDY".equals(tag) ? 0.62 : ("COLD".equals(tag) ? 0.45 : 0.12)));
        double exposure = home.getStadium() != null ? home.getStadium().getWeatherExposure() : 0.65;
        double pitchQuality = home.getStadium() != null ? home.getStadium().getPitchQuality() : 0.76;
        double effSev = Math.min(1.0, baseSev * (0.72 + 0.50 * exposure));

        double hSuit = preMatchTeamWeatherSuit(home, harsh, harsh ? homeHarshPts : homeDryPts);
        double aSuit = preMatchTeamWeatherSuit(away, harsh, harsh ? awayHarshPts : awayDryPts);

        double delta;
        if (harsh) {
            delta = (hSuit - aSuit) * effSev * 1.45 + effSev * exposure * 0.14;
        } else {
            delta = (home.getPossessionStyle() - away.getPossessionStyle()) * pitchQuality * 0.22
                    + (hSuit - aSuit) * 0.20;
        }
        return Math.max(-1.0, Math.min(1.0, delta));
    }

    private double preMatchTeamWeatherSuit(Team t, boolean harsh, List<Integer> priorPts) {
        double tactical = 0.45 * t.getWetWeatherAffinity()
                + 0.35 * t.getWindResilience()
                + 0.20 * t.getSetPieceStrength()
                - (harsh ? 0.18 * t.getPossessionStyle() : 0.0);
        if (priorPts != null && priorPts.size() >= 2) {
            double sum = 0.0;
            for (int p : priorPts) sum += p;
            double empNorm = (sum / priorPts.size()) / 3.0;
            double empW = Math.min(0.45, priorPts.size() * 0.09);
            return (1.0 - empW) * tactical + empW * empNorm;
        }
        return tactical;
    }

    /**
     * Compares 6 competing prediction model philosophies strictly walk-forward across all 2026/27 rounds
     * and chronological 3-round blocks so the user can see which style wins over time.
     */
    private void computeModelComparisons(List<MatchResult> all, LeagueDataset dataset, SelfLearningReport report) {
        String[][] defs = {
                { "ADAPTIVE_LEARNER", "Adaptive Self-Learner", "Online-calibrated weights, club residuals, home bias & tempo from prior rounds", "#10B981" },
                { "BALANCED", "Balanced 18-Factor Hybrid", "Equal blend of Elo, Form, Home/Away, H2H, Weather, Travel & Set-Pieces", "#38BDF8" },
                { "FORM_MOMENTUM", "Form & Momentum Hunter", "Heavily favours recent 8-game form & hot/cold trajectories over long-term Elo", "#F59E0B" },
                { "ELO_POWER", "Elo & Pure Class", "Trusts rolling club strength (Elo + H2H class) and ignores short-term streaks", "#A78BFA" },
                { "FORTRESS_TRAVEL", "Home Fortress & Travel Grind", "Favours venue splits, home-cauldron bias, stadium exposure & away travel miles", "#FB7185" },
                { "WEATHER_GRIT", "Weather, Set-Pieces & Grit", "Favours matchday rain/wind/cold fit, empirical wet-pitch PPG & aerial set-pieces", "#2DD4BF" }
        };

        Map<String, Team> teamMap = dataset.teamMap();
        Map<String, double[]> eloLive = new HashMap<>();
        Map<String, List<Integer>> rPts = new HashMap<>(), rGd = new HashMap<>(), hPts = new HashMap<>(), aPts = new HashMap<>();
        Map<String, List<Integer>> harshPts = new HashMap<>(), dryPts = new HashMap<>();
        Map<String, List<MatchResult>> h2hHist = new HashMap<>();
        Map<String, double[]> onlineRes = new HashMap<>();
        for (Team t : dataset.getTeams()) {
            eloLive.put(t.getId(), new double[]{1500.0});
            rPts.put(t.getId(), new ArrayList<>());
            rGd.put(t.getId(), new ArrayList<>());
            hPts.put(t.getId(), new ArrayList<>());
            aPts.put(t.getId(), new ArrayList<>());
            harshPts.put(t.getId(), new ArrayList<>());
            dryPts.put(t.getId(), new ArrayList<>());
            onlineRes.put(t.getId(), new double[]{0.0, 0.0, 0.0});
        }

        Map<Integer, List<MatchResult>> byRound = new LinkedHashMap<>();
        for (MatchResult m : all) byRound.computeIfAbsent(m.getRound(), k -> new ArrayList<>()).add(m);
        List<Integer> rounds = new ArrayList<>(byRound.keySet());
        Collections.sort(rounds);

        int M = defs.length;
        int[] totEval = new int[M], totHit = new int[M], totExact = new int[M], totClose = new int[M];
        double[] totBrier = new double[M];
        List<List<double[]>> perModelRounds = new ArrayList<>(); // [round, n, hits, brier]
        for (int i = 0; i < M; i++) perModelRounds.add(new ArrayList<>());

        int cumEval = 0;
        double cumPredH = 0, cumActH = 0, cumPredG = 0, cumActG = 0;

        for (int rnd : rounds) {
            List<MatchResult> matches = byRound.get(rnd);
            int[] rN = new int[M], rH = new int[M];
            double[] rB = new double[M];

            double homeCorr = cumEval >= 12 ? Math.max(-0.16, Math.min(0.16, ((cumActH - cumPredH) / cumEval) * 0.75)) : 0.0;
            double tempoCorr = cumEval >= 12 && cumPredG > 0
                    ? Math.max(0.88, Math.min(1.14, 0.55 + 0.45 * (cumActG / cumPredG))) : 1.0;

            for (MatchResult m : matches) {
                Team home = teamMap.get(m.getHomeTeamId()), away = teamMap.get(m.getAwayTeamId());
                if (home == null || away == null) continue;

                double hElo = eloLive.get(home.getId())[0], aElo = eloLive.get(away.getId())[0];
                double hForm = rollingFormScore(rPts.get(home.getId()), rGd.get(home.getId()));
                double aForm = rollingFormScore(rPts.get(away.getId()), rGd.get(away.getId()));
                double hVen = rollingVenueScore(hPts.get(home.getId()), 1.55);
                double aVen = rollingVenueScore(aPts.get(away.getId()), 1.15);
                String pk = home.getId().compareTo(away.getId()) < 0
                        ? home.getId() + "|" + away.getId() : away.getId() + "|" + home.getId();
                double h2hSig = rollingH2hSignal(h2hHist.get(pk), home.getId());
                double travelKm = (home.getStadium() != null && away.getStadium() != null)
                        ? GeoUtils.haversineKm(home.getStadium().getLatitude(), home.getStadium().getLongitude(),
                        away.getStadium().getLatitude(), away.getStadium().getLongitude()) : 140.0;
                double travelSig = travelKm > 200.0 ? Math.min(0.35, ((travelKm - 200.0) / 260.0) * 0.35) : 0.0;
                double spSig = Math.max(-1.0, Math.min(1.0, (home.getSetPieceStrength() - away.getSetPieceStrength()) * 1.15));
                String wTag = m.getWeatherTag() != null ? m.getWeatherTag() : "DRY";
                boolean isHarsh = WeatherImpactAnalyzer.isHarshWeatherTag(wTag);
                double weatherSig = computePreMatchWeatherSignal(home, away, wTag,
                        harshPts.get(home.getId()), dryPts.get(home.getId()),
                        harshPts.get(away.getId()), dryPts.get(away.getId()));

                boolean evalModelRound = report.postLaunchOnly ? (rnd >= APP_LAUNCH_ROUND) : (rnd >= 5);
                if (evalModelRound) {
                    double eloSig = Math.max(-1.0, Math.min(1.0, (hElo - aElo) / 200.0));
                    double formSig = Math.max(-1.0, Math.min(1.0, (hForm - aForm) * 0.95));
                    double venSig = Math.max(-1.0, Math.min(1.0, (hVen - aVen) * 0.90 + 0.14));

                    double balNet = eloSig * 0.42 + formSig * 0.44 + venSig * 0.40 + h2hSig * 0.22
                            + travelSig * 0.15 + spSig * 0.14 + weatherSig * 0.24;
                    double adaptNet = balNet + (clubResidual(onlineRes.get(home.getId())) - clubResidual(onlineRes.get(away.getId()))) + homeCorr;
                    double formNet = eloSig * 0.16 + formSig * 0.86 + venSig * 0.34 + h2hSig * 0.10 + weatherSig * 0.12;
                    double eloNet = eloSig * 0.86 + formSig * 0.14 + venSig * 0.22 + h2hSig * 0.28;
                    double fortNet = eloSig * 0.26 + formSig * 0.22 + venSig * 0.78 + travelSig * 0.48 + weatherSig * 0.20 + 0.10;
                    double gritNet = eloSig * 0.24 + formSig * 0.24 + venSig * 0.30 + spSig * 0.52 + weatherSig * 0.72;

                    double[] nets = { adaptNet, balNet, formNet, eloNet, fortNet, gritNet };
                    double[] tempos = {
                            tempoCorr * (isHarsh ? 0.94 : 1.0),
                            isHarsh ? 0.94 : 1.0,
                            1.02,
                            1.0,
                            1.0,
                            isHarsh ? 0.89 : 0.96
                    };

                    String actOut = m.getHomeGoals() > m.getAwayGoals() ? "H" : (m.getHomeGoals() < m.getAwayGoals() ? "A" : "D");
                    double yH = "H".equals(actOut) ? 1.0 : 0.0;
                    double yD = "D".equals(actOut) ? 1.0 : 0.0;
                    double yA = "A".equals(actOut) ? 1.0 : 0.0;

                    for (int k = 0; k < M; k++) {
                        double lh = Math.max(0.40, Math.min(3.1, BASE_HOME_GOALS * Math.exp(nets[k] * 0.48) * tempos[k]));
                        double la = Math.max(0.32, Math.min(2.8, BASE_AWAY_GOALS * Math.exp(-nets[k] * 0.48) * tempos[k]));
                        PoissonScoreModel.PoissonResult p = poisson.compute(lh, la);
                        String predOut = classifyOutcome(p);
                        int predH = p.bestHomeGoals, predA = p.bestAwayGoals;
                        if ("H".equals(predOut) && predH <= predA) { predH = Math.max(1, (int) Math.round(lh)); predA = Math.max(0, predH - 1); }
                        else if ("A".equals(predOut) && predA <= predH) { predA = Math.max(1, (int) Math.round(la)); predH = Math.max(0, predA - 1); }
                        else if ("D".equals(predOut) && predH != predA) { predH = predA = (int) Math.round((lh + la) / 2.0); }

                        boolean hit = predOut.equals(actOut);
                        boolean exact = predH == m.getHomeGoals() && predA == m.getAwayGoals();
                        boolean close = hit && (Math.abs(predH - m.getHomeGoals()) + Math.abs(predA - m.getAwayGoals()) <= 1);
                        double br = Math.pow(p.homeWinProb - yH, 2) + Math.pow(p.drawProb - yD, 2) + Math.pow(p.awayWinProb - yA, 2);

                        totEval[k]++; rN[k]++;
                        if (hit) { totHit[k]++; rH[k]++; }
                        if (exact) totExact[k]++;
                        if (close) totClose[k]++;
                        totBrier[k] += br; rB[k] += br;

                        // Feed strictly balanced baseline errors into online learner for FUTURE rounds
                        if (k == 1) {
                            cumEval++;
                            cumPredH += p.homeWinProb; cumActH += yH;
                            cumPredG += (lh + la); cumActG += (m.getHomeGoals() + m.getAwayGoals());
                            int actHP = m.getHomeGoals() > m.getAwayGoals() ? 3 : (m.getHomeGoals() == m.getAwayGoals() ? 1 : 0);
                            int actAP = m.getAwayGoals() > m.getHomeGoals() ? 3 : (m.getAwayGoals() == m.getHomeGoals() ? 1 : 0);
                            double[] hcs = onlineRes.get(home.getId());
                            hcs[0] += actHP; hcs[1] += (3.0 * p.homeWinProb + p.drawProb); hcs[2] += 1;
                            double[] acs = onlineRes.get(away.getId());
                            acs[0] += actAP; acs[1] += (3.0 * p.awayWinProb + p.drawProb); acs[2] += 1;
                        }
                    }
                }

                int hP = m.getHomeGoals() > m.getAwayGoals() ? 3 : (m.getHomeGoals() == m.getAwayGoals() ? 1 : 0);
                int aP = m.getAwayGoals() > m.getHomeGoals() ? 3 : (m.getAwayGoals() == m.getHomeGoals() ? 1 : 0);
                pushWindow(rPts.get(home.getId()), hP, 8); pushWindow(rPts.get(away.getId()), aP, 8);
                pushWindow(rGd.get(home.getId()), m.getHomeGoals() - m.getAwayGoals(), 8);
                pushWindow(rGd.get(away.getId()), m.getAwayGoals() - m.getHomeGoals(), 8);
                pushWindow(hPts.get(home.getId()), hP, 8); pushWindow(aPts.get(away.getId()), aP, 8);
                if (isHarsh) { harshPts.get(home.getId()).add(hP); harshPts.get(away.getId()).add(aP); }
                else { dryPts.get(home.getId()).add(hP); dryPts.get(away.getId()).add(aP); }
                h2hHist.computeIfAbsent(pk, k -> new ArrayList<>()).add(m);
                double expH = 1.0 / (1.0 + Math.pow(10.0, (aElo - (hElo + 35.0)) / 400.0));
                double dElo = 24.0 * ((hP == 3 ? 1.0 : hP == 1 ? 0.5 : 0.0) - expH);
                eloLive.get(home.getId())[0] = hElo + dElo;
                eloLive.get(away.getId())[0] = aElo - dElo;
            }
            for (int k = 0; k < M; k++) {
                if (rN[k] > 0) perModelRounds.get(k).add(new double[]{ rnd, rN[k], rH[k], rB[k] });
            }
        }

        List<SelfLearningReport.ModelComparisonEntry> list = new ArrayList<>();
        for (int k = 0; k < M; k++) {
            if (totEval[k] == 0) continue;
            SelfLearningReport.ModelComparisonEntry mc = new SelfLearningReport.ModelComparisonEntry();
            mc.modelId = defs[k][0];
            mc.modelName = defs[k][1];
            mc.styleSummary = defs[k][2];
            mc.accentColorHex = defs[k][3];
            mc.matchesEvaluated = totEval[k];
            mc.outcomesCorrect = totHit[k];
            mc.outcomeAccuracyPercent = round1((double) totHit[k] / totEval[k] * 100.0);
            mc.brierScore = round3(totBrier[k] / totEval[k]);
            mc.exactScorePercent = round1((double) totExact[k] / totEval[k] * 100.0);
            mc.closeScorePercent = round1((double) totClose[k] / totEval[k] * 100.0);

            List<double[]> rm = perModelRounds.get(k);
            int mBlockSize = rm.size() <= 8 ? 1 : (rm.size() <= 14 ? 2 : 3);
            for (int i = 0; i < rm.size(); i += mBlockSize) {
                int end = Math.min(rm.size(), i + mBlockSize);
                int sR = (int) rm.get(i)[0], eR = (int) rm.get(end - 1)[0];
                int n = 0, h = 0;
                double b = 0;
                for (int j = i; j < end; j++) {
                    n += (int) rm.get(j)[1]; h += (int) rm.get(j)[2]; b += rm.get(j)[3];
                }
                SelfLearningReport.ModelBlockPoint pt = new SelfLearningReport.ModelBlockPoint();
                pt.label = sR == eR ? ("R" + sR) : ("R" + sR + "–R" + eR);
                pt.startRound = sR; pt.endRound = eR; pt.matches = n;
                pt.accuracyPercent = round1((double) h / n * 100.0);
                pt.brierScore = round3(b / n);
                mc.overTimeBlocks.add(pt);
            }
            if (!mc.overTimeBlocks.isEmpty()) {
                SelfLearningReport.ModelBlockPoint first = mc.overTimeBlocks.get(0);
                SelfLearningReport.ModelBlockPoint last = mc.overTimeBlocks.get(mc.overTimeBlocks.size() - 1);
                mc.recentAccuracyPercent = last.accuracyPercent;
                mc.recentBrier = last.brierScore;
                mc.trendDeltaAccuracy = round1(last.accuracyPercent - first.accuracyPercent);
            }
            list.add(mc);
        }

        // Rank models by Brier Score (lowest = best calibrated), then Outcome Accuracy
        list.sort((a, b) -> {
            int c = Double.compare(a.brierScore, b.brierScore);
            return c != 0 ? c : Double.compare(b.outcomeAccuracyPercent, a.outcomeAccuracyPercent);
        });
        if (!list.isEmpty()) {
            SelfLearningReport.ModelComparisonEntry leader = list.get(0);
            leader.recommendedLeader = true;
            report.leadingModelId = leader.modelId;
            report.leadingModelSummary = String.format(Locale.UK,
                    "%s leads since launch with %.3f Brier score and %.1f%% outcome accuracy (%.1f%% in latest round).",
                    leader.modelName, leader.brierScore, leader.outcomeAccuracyPercent, leader.recentAccuracyPercent);
        }
        report.modelComparisons = list;
    }

    private void pushWindow(List<Integer> list, int val, int max) {
        list.add(val);
        if (list.size() > max) list.remove(0);
    }

    private double rollingFormScore(List<Integer> pts, List<Integer> gd) {
        if (pts.isEmpty()) return 0.0;
        double wP = 0, wG = 0, wS = 0;
        for (int i = 0; i < pts.size(); i++) {
            double r = Math.pow(0.86, pts.size() - 1 - i);
            wP += pts.get(i) * r;
            wG += Math.max(-3, Math.min(3, gd.get(i))) * r;
            wS += r;
        }
        return 0.65 * (((wP / wS) - 1.35) / 1.65) + 0.35 * ((wG / wS) / 2.2);
    }

    private double rollingVenueScore(List<Integer> pts, double baseline) {
        if (pts.isEmpty()) return 0.0;
        double sum = 0;
        for (int p : pts) sum += p;
        return ((sum / pts.size()) - baseline) / 1.6;
    }

    private double rollingH2hSignal(List<MatchResult> list, String homeId) {
        if (list == null || list.isEmpty()) return 0.0;
        MatchResult last = list.get(list.size() - 1);
        boolean same = homeId.equals(last.getHomeTeamId());
        int hg = same ? last.getHomeGoals() : last.getAwayGoals();
        int ag = same ? last.getAwayGoals() : last.getHomeGoals();
        return hg > ag ? 0.65 : (ag > hg ? -0.65 : 0.0);
    }

    private static String classifyOutcome(PoissonScoreModel.PoissonResult p) {
        boolean topDraw = p.bestHomeGoals == p.bestAwayGoals;
        boolean drawCall = (p.drawProb >= p.homeWinProb && p.drawProb >= p.awayWinProb)
                || (Math.abs(p.homeWinProb - p.awayWinProb) <= 0.11 && p.drawProb >= 0.25)
                || (topDraw && Math.abs(p.homeWinProb - p.awayWinProb) <= 0.15 && p.drawProb >= 0.245);
        if (drawCall) return "D";
        return p.homeWinProb >= p.awayWinProb ? "H" : "A";
    }

    private static double round1(double v) { return Math.round(v * 10.0) / 10.0; }
    private static double round2(double v) { return Math.round(v * 100.0) / 100.0; }
    private static double round3(double v) { return Math.round(v * 1000.0) / 1000.0; }
}
