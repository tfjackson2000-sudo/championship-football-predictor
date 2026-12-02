package com.championship.predictor.core.model;

public class ScorelineProbability {
    private int homeGoals;
    private int awayGoals;
    private double probability;

    public ScorelineProbability() {}

    public ScorelineProbability(int homeGoals, int awayGoals, double probability) {
        this.homeGoals = homeGoals;
        this.awayGoals = awayGoals;
        this.probability = probability;
    }

    public String getScoreLabel() {
        return homeGoals + " - " + awayGoals;
    }

    public int getHomeGoals() { return homeGoals; }
    public void setHomeGoals(int homeGoals) { this.homeGoals = homeGoals; }

    public int getAwayGoals() { return awayGoals; }
    public void setAwayGoals(int awayGoals) { this.awayGoals = awayGoals; }

    public double getProbability() { return probability; }
    public void setProbability(double probability) { this.probability = probability; }
}
