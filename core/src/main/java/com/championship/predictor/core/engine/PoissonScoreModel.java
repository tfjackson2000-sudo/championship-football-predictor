package com.championship.predictor.core.engine;

import com.championship.predictor.core.model.ScorelineProbability;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Dixon-Coles adjusted bivariate Poisson scoreline engine tailored for the EFL Championship.
 */
public class PoissonScoreModel {
    private static final int MAX_GOALS = 7;
    /** Mild low-score correlation parameter typical of English Championship matches. */
    private static final double RHO = -0.065;

    public static class PoissonResult {
        public final double homeWinProb;
        public final double drawProb;
        public final double awayWinProb;
        public final double bttsProb;
        public final double over25Prob;
        public final int bestHomeGoals;
        public final int bestAwayGoals;
        public final List<ScorelineProbability> topScorelines;

        public PoissonResult(double homeWinProb, double drawProb, double awayWinProb,
                             double bttsProb, double over25Prob,
                             int bestHomeGoals, int bestAwayGoals,
                             List<ScorelineProbability> topScorelines) {
            this.homeWinProb = homeWinProb;
            this.drawProb = drawProb;
            this.awayWinProb = awayWinProb;
            this.bttsProb = bttsProb;
            this.over25Prob = over25Prob;
            this.bestHomeGoals = bestHomeGoals;
            this.bestAwayGoals = bestAwayGoals;
            this.topScorelines = topScorelines;
        }
    }

    public PoissonResult compute(double lambdaHome, double lambdaAway) {
        double lh = Math.max(0.25, Math.min(4.2, lambdaHome));
        double la = Math.max(0.20, Math.min(4.0, lambdaAway));

        double[][] matrix = new double[MAX_GOALS + 1][MAX_GOALS + 1];
        double totalProb = 0.0;

        for (int h = 0; h <= MAX_GOALS; h++) {
            double ph = poissonPmf(h, lh);
            for (int a = 0; a <= MAX_GOALS; a++) {
                double pa = poissonPmf(a, la);
                double tau = dixonColesTau(h, a, lh, la);
                double p = Math.max(0.0, ph * pa * tau);
                matrix[h][a] = p;
                totalProb += p;
            }
        }

        double homeWin = 0.0;
        double draw = 0.0;
        double awayWin = 0.0;
        double btts = 0.0;
        double over25 = 0.0;
        List<ScorelineProbability> allScores = new ArrayList<>();

        for (int h = 0; h <= MAX_GOALS; h++) {
            for (int a = 0; a <= MAX_GOALS; a++) {
                double p = totalProb > 0 ? matrix[h][a] / totalProb : 0.0;
                if (h > a) homeWin += p;
                else if (h == a) draw += p;
                else awayWin += p;

                if (h > 0 && a > 0) btts += p;
                if (h + a >= 3) over25 += p;
                allScores.add(new ScorelineProbability(h, a, p));
            }
        }

        allScores.sort(Comparator.comparingDouble(ScorelineProbability::getProbability).reversed());
        List<ScorelineProbability> top = new ArrayList<>(allScores.subList(0, Math.min(6, allScores.size())));
        ScorelineProbability best = top.get(0);

        return new PoissonResult(
                homeWin, draw, awayWin,
                btts, over25,
                best.getHomeGoals(), best.getAwayGoals(),
                top
        );
    }

    private double dixonColesTau(int h, int a, double lh, double la) {
        if (h == 0 && a == 0) return Math.max(0.5, 1.0 - lh * la * RHO);
        if (h == 0 && a == 1) return Math.max(0.5, 1.0 + lh * RHO);
        if (h == 1 && a == 0) return Math.max(0.5, 1.0 + la * RHO);
        if (h == 1 && a == 1) return Math.max(0.5, 1.0 - RHO);
        return 1.0;
    }

    private double poissonPmf(int k, double lambda) {
        double logP = k * Math.log(lambda) - lambda - logFactorial(k);
        return Math.exp(logP);
    }

    private double logFactorial(int n) {
        double sum = 0.0;
        for (int i = 2; i <= n; i++) {
            sum += Math.log(i);
        }
        return sum;
    }
}
