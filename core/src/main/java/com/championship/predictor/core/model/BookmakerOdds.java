package com.championship.predictor.core.model;

public class BookmakerOdds {
    private String bookmaker;
    private double homeWinOdds;
    private double drawOdds;
    private double awayWinOdds;
    private String updatedIso;

    public BookmakerOdds() {}

    public BookmakerOdds(String bookmaker, double homeWinOdds, double drawOdds, double awayWinOdds, String updatedIso) {
        this.bookmaker = bookmaker;
        this.homeWinOdds = homeWinOdds;
        this.drawOdds = drawOdds;
        this.awayWinOdds = awayWinOdds;
        this.updatedIso = updatedIso;
    }

    public boolean isValid() {
        return homeWinOdds > 1.01 && drawOdds > 1.01 && awayWinOdds > 1.01;
    }

    /** Vig-removed (overround-normalized) implied probabilities: [home, draw, away]. */
    public double[] getImpliedProbabilities() {
        if (!isValid()) {
            return new double[] {0.42, 0.27, 0.31};
        }
        double rawH = 1.0 / homeWinOdds;
        double rawD = 1.0 / drawOdds;
        double rawA = 1.0 / awayWinOdds;
        double total = rawH + rawD + rawA;
        return new double[] { rawH / total, rawD / total, rawA / total };
    }

    public double getOverroundPercent() {
        if (!isValid()) return 0.0;
        return ((1.0 / homeWinOdds) + (1.0 / drawOdds) + (1.0 / awayWinOdds) - 1.0) * 100.0;
    }

    /** Formats decimal odds as either Decimal ("2.50") or clean UK Fractional ("6/4"). */
    public static String formatPrice(double decimalOdds, boolean fractional) {
        if (!fractional) {
            return String.format(java.util.Locale.UK, "%.2f", decimalOdds);
        }
        double net = Math.max(0.05, decimalOdds - 1.0);
        int[] denoms = { 1, 2, 4, 5, 8, 10 };
        int bestNum = 1, bestDen = 1;
        double bestErr = Double.MAX_VALUE;
        for (int d : denoms) {
            int n = Math.max(1, (int) Math.round(net * d));
            double err = Math.abs(((double) n / d) - net);
            if (err < bestErr) {
                bestErr = err;
                bestNum = n;
                bestDen = d;
            }
        }
        int g = gcd(bestNum, bestDen);
        return (bestNum / g) + "/" + (bestDen / g);
    }

    private static int gcd(int a, int b) {
        while (b != 0) { int t = a % b; a = b; b = t; }
        return Math.max(1, a);
    }

    public String getBookmaker() { return bookmaker; }
    public void setBookmaker(String bookmaker) { this.bookmaker = bookmaker; }

    public double getHomeWinOdds() { return homeWinOdds; }
    public void setHomeWinOdds(double homeWinOdds) { this.homeWinOdds = homeWinOdds; }

    public double getDrawOdds() { return drawOdds; }
    public void setDrawOdds(double drawOdds) { this.drawOdds = drawOdds; }

    public double getAwayWinOdds() { return awayWinOdds; }
    public void setAwayWinOdds(double awayWinOdds) { this.awayWinOdds = awayWinOdds; }

    public String getUpdatedIso() { return updatedIso; }
    public void setUpdatedIso(String updatedIso) { this.updatedIso = updatedIso; }
}
