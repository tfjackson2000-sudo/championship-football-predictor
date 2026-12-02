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
