package com.championship.predictor.core.model;

public class MatchResult {
    private String dateIso;
    private String season;
    private int round;
    private String homeTeamId;
    private String awayTeamId;
    private int homeGoals;
    private int awayGoals;
    private int homeShots;
    private int awayShots;
    private int homeShotsOnTarget;
    private int awayShotsOnTarget;
    private int homeCorners;
    private int awayCorners;
    private int homeYellowCards;
    private int awayYellowCards;
    private int homeRedCards;
    private int awayRedCards;
    /** Optional weather tag: DRY, WET, WINDY, COLD */
    private String weatherTag;
    private BookmakerOdds closingOdds;

    public MatchResult() {}

    public MatchResult(String dateIso, String season, int round, String homeTeamId, String awayTeamId,
                       int homeGoals, int awayGoals, int homeShots, int awayShots,
                       int homeShotsOnTarget, int awayShotsOnTarget,
                       int homeCorners, int awayCorners,
                       int homeYellowCards, int awayYellowCards,
                       int homeRedCards, int awayRedCards,
                       String weatherTag, BookmakerOdds closingOdds) {
        this.dateIso = dateIso;
        this.season = season;
        this.round = round;
        this.homeTeamId = homeTeamId;
        this.awayTeamId = awayTeamId;
        this.homeGoals = homeGoals;
        this.awayGoals = awayGoals;
        this.homeShots = homeShots;
        this.awayShots = awayShots;
        this.homeShotsOnTarget = homeShotsOnTarget;
        this.awayShotsOnTarget = awayShotsOnTarget;
        this.homeCorners = homeCorners;
        this.awayCorners = awayCorners;
        this.homeYellowCards = homeYellowCards;
        this.awayYellowCards = awayYellowCards;
        this.homeRedCards = homeRedCards;
        this.awayRedCards = awayRedCards;
        this.weatherTag = weatherTag;
        this.closingOdds = closingOdds;
    }

    public String getDateIso() { return dateIso; }
    public void setDateIso(String dateIso) { this.dateIso = dateIso; }

    public String getSeason() { return season; }
    public void setSeason(String season) { this.season = season; }

    public int getRound() { return round; }
    public void setRound(int round) { this.round = round; }

    public String getHomeTeamId() { return homeTeamId; }
    public void setHomeTeamId(String homeTeamId) { this.homeTeamId = homeTeamId; }

    public String getAwayTeamId() { return awayTeamId; }
    public void setAwayTeamId(String awayTeamId) { this.awayTeamId = awayTeamId; }

    public int getHomeGoals() { return homeGoals; }
    public void setHomeGoals(int homeGoals) { this.homeGoals = homeGoals; }

    public int getAwayGoals() { return awayGoals; }
    public void setAwayGoals(int awayGoals) { this.awayGoals = awayGoals; }

    public int getHomeShots() { return homeShots; }
    public void setHomeShots(int homeShots) { this.homeShots = homeShots; }

    public int getAwayShots() { return awayShots; }
    public void setAwayShots(int awayShots) { this.awayShots = awayShots; }

    public int getHomeShotsOnTarget() { return homeShotsOnTarget; }
    public void setHomeShotsOnTarget(int homeShotsOnTarget) { this.homeShotsOnTarget = homeShotsOnTarget; }

    public int getAwayShotsOnTarget() { return awayShotsOnTarget; }
    public void setAwayShotsOnTarget(int awayShotsOnTarget) { this.awayShotsOnTarget = awayShotsOnTarget; }

    public int getHomeCorners() { return homeCorners; }
    public void setHomeCorners(int homeCorners) { this.homeCorners = homeCorners; }

    public int getAwayCorners() { return awayCorners; }
    public void setAwayCorners(int awayCorners) { this.awayCorners = awayCorners; }

    public int getHomeYellowCards() { return homeYellowCards; }
    public void setHomeYellowCards(int homeYellowCards) { this.homeYellowCards = homeYellowCards; }

    public int getAwayYellowCards() { return awayYellowCards; }
    public void setAwayYellowCards(int awayYellowCards) { this.awayYellowCards = awayYellowCards; }

    public int getHomeRedCards() { return homeRedCards; }
    public void setHomeRedCards(int homeRedCards) { this.homeRedCards = homeRedCards; }

    public int getAwayRedCards() { return awayRedCards; }
    public void setAwayRedCards(int awayRedCards) { this.awayRedCards = awayRedCards; }

    public String getWeatherTag() { return weatherTag; }
    public void setWeatherTag(String weatherTag) { this.weatherTag = weatherTag; }

    public BookmakerOdds getClosingOdds() { return closingOdds; }
    public void setClosingOdds(BookmakerOdds closingOdds) { this.closingOdds = closingOdds; }
}
