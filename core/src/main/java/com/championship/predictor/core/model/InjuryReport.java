package com.championship.predictor.core.model;

public class InjuryReport {
    private String id;
    private String teamId;
    private String playerName;
    /** GK, DEF, MID, FWD */
    private String position;
    /** OUT, DOUBTFUL, SUSPENDED */
    private String status;
    /** 1 (squad rotation) to 10 (irreplaceable star / captain). */
    private int impactRating;
    private String reason;
    private String expectedReturn;

    public InjuryReport() {}

    public InjuryReport(String id, String teamId, String playerName, String position,
                        String status, int impactRating, String reason, String expectedReturn) {
        this.id = id;
        this.teamId = teamId;
        this.playerName = playerName;
        this.position = position;
        this.status = status;
        this.impactRating = impactRating;
        this.reason = reason;
        this.expectedReturn = expectedReturn;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getTeamId() { return teamId; }
    public void setTeamId(String teamId) { this.teamId = teamId; }

    public String getPlayerName() { return playerName; }
    public void setPlayerName(String playerName) { this.playerName = playerName; }

    public String getPosition() { return position; }
    public void setPosition(String position) { this.position = position; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public int getImpactRating() { return impactRating; }
    public void setImpactRating(int impactRating) { this.impactRating = impactRating; }

    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }

    public String getExpectedReturn() { return expectedReturn; }
    public void setExpectedReturn(String expectedReturn) { this.expectedReturn = expectedReturn; }
}
