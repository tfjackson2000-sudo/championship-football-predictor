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
    private static final double BASE_HOME_GOALS = 1.44;
    private static final double BASE_AWAY_GOALS = 1.12;

    private final PoissonScoreModel poisson = new PoissonScoreModel();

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
        Map<String, List<MatchResult>> h2hHistory = new HashMap<>();

        for (Team t : dataset.getTeams()) {
            eloLive.put(t.getId(), new double[]{ 1500.0 });
            recentPts.put(t.getId(), new ArrayList<>());
            recentGd.put(t.getId(), new ArrayList<>());
            homePts.put(t.getId(), new ArrayList<>());
            awayPts.put(t.getId(), new ArrayList<>());
        }

        // Factor skill trackers: key -> [hits, decisiveCount]
        String[][] factorDefs = {
                { "elo", "Rolling Power Rating (Elo)" },
                { "form", "Recent Form Trajectory" },
                { "venue", "Home Fortress vs Away Form" },
                { "h2h", "Head-to-Head History" },
                { "travel", "Away Travel Distance Fatigue" },
                { "setPieces", "Set-Piece & Aerial Edge" }
        };
        Map<String, int[]> factorHits = new LinkedHashMap<>();
        for (String[] fd : factorDefs) factorHits.put(fd[0], new int[]{0, 0});

        // Per-club expected vs actual points trackers
        Map<String, double[]> clubStats = new HashMap<>(); // [actualPts, expectedPts, count]
        for (Team t : dataset.getTeams()) clubStats.put(t.getId(), new double[]{0.0, 0.0, 0.0});

        int warmupMatches = 48; // First 4 rounds build rolling baseline
        int evaluated = 0, correctOutcome = 0, exactScores = 0, closeScores = 0;
        int highConfTotal = 0, highConfHits = 0, medConfTotal = 0, medConfHits = 0;
        double brierSum = 0.0;
        double sumPredHomeWin = 0.0, sumActHomeWin = 0.0;
        double sumPredDraw = 0.0, sumActDraw = 0.0;
        double sumPredGoals = 0.0, sumActGoals = 0.0;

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

            if (idx >= warmupMatches) {
                double eloSig = Math.max(-1.0, Math.min(1.0, (hElo - aElo) / 200.0));
                double formSig = Math.max(-1.0, Math.min(1.0, (hForm - aForm) * 0.95));
                double venueSig = Math.max(-1.0, Math.min(1.0, (hVenue - aVenue) * 0.90 + 0.14));

                double net = eloSig * 0.42 + formSig * 0.44 + venueSig * 0.40
                        + h2hSig * 0.22 + travelSig * 0.15 + spSig * 0.14;
                double lh = Math.max(0.40, Math.min(3.1, BASE_HOME_GOALS * Math.exp(net * 0.48)));
                double la = Math.max(0.32, Math.min(2.8, BASE_AWAY_GOALS * Math.exp(-net * 0.48)));

                PoissonScoreModel.PoissonResult p = poisson.compute(lh, la);
                String predOut = (p.homeWinProb >= p.drawProb && p.homeWinProb >= p.awayWinProb) ? "H"
                        : (p.awayWinProb >= p.homeWinProb && p.awayWinProb >= p.drawProb ? "A" : "D");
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
        for (Team t : dataset.getTeams()) {
            double[] cs = clubStats.get(t.getId());
            int cnt = (int) cs[2];
            if (cnt < 4) continue;
            double actPpg = cs[0] / cnt;
            double expPpg = cs[1] / cnt;
            double resPpg = actPpg - expPpg;
            double shrink = Math.min(1.0, cnt / 14.0);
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

        // 4. Generate plain-English Good & Bad Trend Insights
        report.learnedInsights.add(String.format(Locale.UK,
                "Walk-forward backtest across %d real 2026/27 matches: %.1f%% outcome accuracy, %.3f Brier score (random = 0.667), %.1f%% high-confidence hit rate.",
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

        SelfLearningReport.FactorSkill bestF = report.factorSkills.stream()
                .filter(f -> f.decisiveMatches >= 12)
                .max(Comparator.comparingDouble(f -> f.hitRatePercent)).orElse(null);
        SelfLearningReport.FactorSkill worstF = report.factorSkills.stream()
                .filter(f -> f.decisiveMatches >= 12)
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

        // Keep newest 25 matches first for the Audit Log
        Collections.reverse(allAudits);
        report.recentAudits = new ArrayList<>(allAudits.subList(0, Math.min(25, allAudits.size())));
        return report;
    }

    private void recordFactorSkill(int[] counter, double signal, String actualOutcome) {
        if (Math.abs(signal) < 0.12 || "D".equals(actualOutcome)) return;
        counter[1]++;
        if ((signal > 0 && "H".equals(actualOutcome)) || (signal < 0 && "A".equals(actualOutcome))) {
            counter[0]++;
        }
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

    private static double round1(double v) { return Math.round(v * 10.0) / 10.0; }
    private static double round2(double v) { return Math.round(v * 100.0) / 100.0; }
    private static double round3(double v) { return Math.round(v * 1000.0) / 1000.0; }
}
