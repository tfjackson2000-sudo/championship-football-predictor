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
        public String weatherTag;

        public BacktestMatchEntry() {}
    }

    public static class ModelBlockPoint {
        public String label;
        public int startRound;
        public int endRound;
        public int matches;
        public double accuracyPercent;
        public double brierScore;

        public ModelBlockPoint() {}
    }

    public static class ModelComparisonEntry {
        public String modelId;
        public String modelName;
        public String styleSummary;
        public String accentColorHex;
        public int matchesEvaluated;
        public int outcomesCorrect;
        public double outcomeAccuracyPercent;
        public double brierScore;
        public double exactScorePercent;
        public double closeScorePercent;
        public double recentAccuracyPercent;
        public double recentBrier;
        public double trendDeltaAccuracy;
        public boolean recommendedLeader;
        public List<ModelBlockPoint> overTimeBlocks = new ArrayList<>();

        public ModelComparisonEntry() {}
    }

    public static class LearningTrendBlock {
        public String label;                // e.g. "R5–R7"
        public int startRound;
        public int endRound;
        public int matches;
        public double baselineAccuracyPercent;
        public double learnedAccuracyPercent;
        public double baselineBrier;
        public double learnedBrier;
        public double brierImprovement;     // positive = self-learning beat baseline!

        public LearningTrendBlock() {}
    }

    public static class TableComparisonRow {
        public String teamId;
        public String teamName;
        public String shortName;
        public int actualPosition;
        public int predictedPosition;
        public int rankError;               // predictedPosition - actualPosition (0 = exact)
        public int actualPoints;
        public double predictedPoints;
        public double pointsError;          // actualPoints - predictedPoints
        public boolean zoneMatched;

        public TableComparisonRow() {}
    }

    public static class HistoricalTableBacktest {
        public String checkpointId;         // e.g. "FROM_R6"
        public String label;                // e.g. "Predicted after R6 -> Actual R18"
        public int fromRound;
        public int toRound;
        public double meanRankError;        // Average absolute rank error across 24 clubs
        public double meanPointsError;      // Average absolute points error
        public double spearmanCorrelation;  // -1..+1 rank order correlation
        public double zoneAccuracyPercent;  // % of clubs in correct zone (1-2 / 3-8 / 9-21 / 22-24)
        public int exactRankHits;
        public int withinTwoRanksHits;
        public List<TableComparisonRow> rows = new ArrayList<>();

        public HistoricalTableBacktest() {}
    }

    public boolean active;
    /** True when all metrics are restricted strictly to post-launch fixtures (since 02/12/2026 • Round 19+). */
    public boolean postLaunchOnly;
    public String evaluationScopeLabel = "Since App Launch (02/12/2026 • Round 19+)";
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

    // Learning-over-time trend & historical league table backtests
    public String learningVerdict = "STABLE"; // "IMPROVING", "STABLE", "STRUGGLING"
    public String learningVerdictSummary = "";
    public double baselineOverallBrier;
    public double learnedOverallBrier;
    public double baselineOverallAccuracyPercent;
    public double learnedOverallAccuracyPercent;
    public List<LearningTrendBlock> learningTrendBlocks = new ArrayList<>();
    public List<HistoricalTableBacktest> tableBacktests = new ArrayList<>();

    // Real historical weather split stats (2026/27 Harsh vs Dry matches)
    public int harshWeatherMatches;
    public int dryWeatherMatches;
    public double harshAvgGoals;
    public double dryAvgGoals;
    public double harshHomeWinPercent;
    public double dryHomeWinPercent;

    // Competing prediction models head-to-head comparison over time
    public String leadingModelId = "ADAPTIVE_LEARNER";
    public String leadingModelSummary = "";
    public List<ModelComparisonEntry> modelComparisons = new ArrayList<>();

    public SelfLearningReport() {}
}
