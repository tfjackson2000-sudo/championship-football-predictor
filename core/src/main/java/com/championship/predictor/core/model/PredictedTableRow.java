package com.championship.predictor.core.model;

public class PredictedTableRow {
    private int predictedPosition;
    private int currentPosition;
    /** Positive means team is projected to climb places (e.g. current 8th -> predicted 5th = +3). */
    private int positionChange;
    private String teamId;
    private String teamName;
    private String shortName;
    private String colorHex;
    private int currentPoints;
    private double predictedFinalPoints;
    private double predictedGoalDifference;
    private double titleProbability;
    private double autoPromotionProbability;
    private double playoffProbability;
    private double relegationProbability;
    private String projectedZone;

    public PredictedTableRow() {}

    public int getPredictedPosition() { return predictedPosition; }
    public void setPredictedPosition(int predictedPosition) { this.predictedPosition = predictedPosition; }

    public int getCurrentPosition() { return currentPosition; }
    public void setCurrentPosition(int currentPosition) { this.currentPosition = currentPosition; }

    public int getPositionChange() { return positionChange; }
    public void setPositionChange(int positionChange) { this.positionChange = positionChange; }

    public String getTeamId() { return teamId; }
    public void setTeamId(String teamId) { this.teamId = teamId; }

    public String getTeamName() { return teamName; }
    public void setTeamName(String teamName) { this.teamName = teamName; }

    public String getShortName() { return shortName; }
    public void setShortName(String shortName) { this.shortName = shortName; }

    public String getColorHex() { return colorHex; }
    public void setColorHex(String colorHex) { this.colorHex = colorHex; }

    public int getCurrentPoints() { return currentPoints; }
    public void setCurrentPoints(int currentPoints) { this.currentPoints = currentPoints; }

    public double getPredictedFinalPoints() { return predictedFinalPoints; }
    public void setPredictedFinalPoints(double predictedFinalPoints) { this.predictedFinalPoints = predictedFinalPoints; }

    public double getPredictedGoalDifference() { return predictedGoalDifference; }
    public void setPredictedGoalDifference(double predictedGoalDifference) { this.predictedGoalDifference = predictedGoalDifference; }

    public double getTitleProbability() { return titleProbability; }
    public void setTitleProbability(double titleProbability) { this.titleProbability = titleProbability; }

    public double getAutoPromotionProbability() { return autoPromotionProbability; }
    public void setAutoPromotionProbability(double autoPromotionProbability) { this.autoPromotionProbability = autoPromotionProbability; }

    public double getPlayoffProbability() { return playoffProbability; }
    public void setPlayoffProbability(double playoffProbability) { this.playoffProbability = playoffProbability; }

    public double getRelegationProbability() { return relegationProbability; }
    public void setRelegationProbability(double relegationProbability) { this.relegationProbability = relegationProbability; }

    public String getProjectedZone() { return projectedZone; }
    public void setProjectedZone(String projectedZone) { this.projectedZone = projectedZone; }
}
