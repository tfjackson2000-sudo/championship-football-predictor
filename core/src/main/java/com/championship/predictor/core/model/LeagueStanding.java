package com.championship.predictor.core.model;

import java.util.ArrayList;
import java.util.List;

public class LeagueStanding {
    private int position;
    private String teamId;
    private String teamName;
    private String shortName;
    private String colorHex;
    private int played;
    private int won;
    private int drawn;
    private int lost;
    private int goalsFor;
    private int goalsAgainst;
    private int goalDifference;
    private int points;
    private int homePoints;
    private int awayPoints;
    private double pointsPerGame;
    /** Last 5 results: "W", "D", "L" (most recent last). */
    private List<String> recentForm = new ArrayList<>();
    /** "AUTO_PROMOTION", "PLAYOFFS", "MIDTABLE", "RELEGATION" */
    private String zone;

    public LeagueStanding() {}

    public int getPosition() { return position; }
    public void setPosition(int position) { this.position = position; }

    public String getTeamId() { return teamId; }
    public void setTeamId(String teamId) { this.teamId = teamId; }

    public String getTeamName() { return teamName; }
    public void setTeamName(String teamName) { this.teamName = teamName; }

    public String getShortName() { return shortName; }
    public void setShortName(String shortName) { this.shortName = shortName; }

    public String getColorHex() { return colorHex; }
    public void setColorHex(String colorHex) { this.colorHex = colorHex; }

    public int getPlayed() { return played; }
    public void setPlayed(int played) { this.played = played; }

    public int getWon() { return won; }
    public void setWon(int won) { this.won = won; }

    public int getDrawn() { return drawn; }
    public void setDrawn(int drawn) { this.drawn = drawn; }

    public int getLost() { return lost; }
    public void setLost(int lost) { this.lost = lost; }

    public int getGoalsFor() { return goalsFor; }
    public void setGoalsFor(int goalsFor) { this.goalsFor = goalsFor; }

    public int getGoalsAgainst() { return goalsAgainst; }
    public void setGoalsAgainst(int goalsAgainst) { this.goalsAgainst = goalsAgainst; }

    public int getGoalDifference() { return goalDifference; }
    public void setGoalDifference(int goalDifference) { this.goalDifference = goalDifference; }

    public int getPoints() { return points; }
    public void setPoints(int points) { this.points = points; }

    public int getHomePoints() { return homePoints; }
    public void setHomePoints(int homePoints) { this.homePoints = homePoints; }

    public int getAwayPoints() { return awayPoints; }
    public void setAwayPoints(int awayPoints) { this.awayPoints = awayPoints; }

    public double getPointsPerGame() { return pointsPerGame; }
    public void setPointsPerGame(double pointsPerGame) { this.pointsPerGame = pointsPerGame; }

    public List<String> getRecentForm() { return recentForm; }
    public void setRecentForm(List<String> recentForm) { this.recentForm = recentForm; }

    public String getZone() { return zone; }
    public void setZone(String zone) { this.zone = zone; }
}
