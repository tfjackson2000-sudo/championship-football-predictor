package com.championship.predictor.core.model;

public class RemainingFixture {
    private String id;
    private String dateIso;
    private String kickoffIso;
    private String homeTeamId;
    private String awayTeamId;

    public RemainingFixture() {}

    public RemainingFixture(String id, String dateIso, String kickoffIso, String homeTeamId, String awayTeamId) {
        this.id = id;
        this.dateIso = dateIso;
        this.kickoffIso = kickoffIso;
        this.homeTeamId = homeTeamId;
        this.awayTeamId = awayTeamId;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getDateIso() { return dateIso; }
    public void setDateIso(String dateIso) { this.dateIso = dateIso; }

    public String getKickoffIso() { return kickoffIso; }
    public void setKickoffIso(String kickoffIso) { this.kickoffIso = kickoffIso; }

    public String getHomeTeamId() { return homeTeamId; }
    public void setHomeTeamId(String homeTeamId) { this.homeTeamId = homeTeamId; }

    public String getAwayTeamId() { return awayTeamId; }
    public void setAwayTeamId(String awayTeamId) { this.awayTeamId = awayTeamId; }
}
