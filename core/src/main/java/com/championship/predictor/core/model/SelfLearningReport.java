package com.championship.predictor.core.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Results of walk-forward historical backtesting (Predictions vs Actual 2026/27 Results)
 * plus the learned calibration adjustments applied to future predictions.
 */
public class SelfLearningReport {
    public static class FactorSkill {
        public String factorKey;
        public String factorName;
        public int decisiveMatches;
        public double hitRatePercent;
        public double learnedMultiplier; // 0.65 .. 1.45
        public String status; // "BOOSTED", "NEUTRAL", "DAMPED"

        public FactorSkill() {}

        public FactorSkill(String factorKey, String factorName, int decisiveMatches,
                           double hitRatePercent, double learnedMultiplier, String status) {
            this.factorKey = factorKey;
            this.factorName = factorName;
            this.decisiveMatches = decisiveMatches;
            this.hitRatePercent = hitRatePercent;
            this.learnedMultiplier = learnedMultiplier;
            this.status = status;
        }
    }

    public static class ClubBias {
        public String teamId;
        public String teamName;
        public String shortName;
        public int evaluatedMatches;
        public double actualPpg;
        public double expectedPpg;
        public double residualPpg;       // positive = club beats model, negative = underperforms
        public double appliedAdjustment; // bounded log-strength amendment for future matches

        public ClubBias() {}

        public ClubBias(String teamId, String teamName, String shortName, int evaluatedMatches,
                        double actualPpg, double expectedPpg, double residualPpg, double appliedAdjustment) {
            this.teamId = teamId;
            this.teamName = teamName;
            this.shortName = shortName;
            this.evaluatedMatches = evaluatedMatches;
            this.actualPpg = actualPpg;
            this.expectedPpg = expectedPpg;
            this.residualPpg = residualPpg;
            this.appliedAdjustment = appliedAdjustment;
        }
    }

    public static class BacktestMatchEntry {
        public String dateIso;
        public int round;
        public String homeTeamName;
        public String awayTeamName;
        public int predictedHomeGoals;
        public int predictedAwayGoals;
        public int actualHomeGoals;
        public int actualAwayGoals;
        public String predictedOutcome; // H, D, A
        public String actualOutcome;    // H, D, A
        public double homeProb;
        public double drawProb;
        public double awayProb;
        public boolean outcomeCorrect;
        public boolean exactScoreCorrect;
        public double brierError;

        public BacktestMatchEntry() {}
    }

    public boolean active;
    public int matchesEvaluated;
    public int outcomesCorrect;
    public double outcomeAccuracyPercent;
    public int exactScoresCorrect;
    public double exactScorePercent;
    public int closeScoresCorrect;
    public double closeScorePercent;
    public double brierScore;
    public double highConfidenceAccuracyPercent;
    public double mediumConfidenceAccuracyPercent;

    // Learned systemic corrections applied to future matches
    public double homeAdvantageCorrection; // added to home log-edge
    public double goalsTempoMultiplier = 1.0; // scales expected goals to actual league tempo
    public double drawCalibrationShift;    // adjusts draw probability tendency
    public Map<String, Double> factorMultipliers = new LinkedHashMap<>();
    public Map<String, Double> clubAdjustments = new LinkedHashMap<>();

    public List<FactorSkill> factorSkills = new ArrayList<>();
    public List<ClubBias> topOverperformers = new ArrayList<>();
    public List<ClubBias> topUnderperformers = new ArrayList<>();
    public List<String> learnedInsights = new ArrayList<>();
    public List<BacktestMatchEntry> recentAudits = new ArrayList<>();

    public SelfLearningReport() {}
}
