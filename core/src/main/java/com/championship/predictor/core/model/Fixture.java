package com.championship.predictor.core.model;

public class Fixture {
    private String id;
    private int round;
    private String kickoffIso;
    private String homeTeamId;
    private String awayTeamId;
    private WeatherCondition weather;
    private BookmakerOdds odds;
    private int homeRestDays;
    private int awayRestDays;
    private boolean televisedEvening;

    public Fixture() {}

    public Fixture(String id, int round, String kickoffIso, String homeTeamId, String awayTeamId,
                   WeatherCondition weather, BookmakerOdds odds, int homeRestDays, int awayRestDays,
                   boolean televisedEvening) {
        this.id = id;
        this.round = round;
        this.kickoffIso = kickoffIso;
        this.homeTeamId = homeTeamId;
        this.awayTeamId = awayTeamId;
        this.weather = weather;
        this.odds = odds;
        this.homeRestDays = homeRestDays;
        this.awayRestDays = awayRestDays;
        this.televisedEvening = televisedEvening;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public int getRound() { return round; }
    public void setRound(int round) { this.round = round; }

    public String getKickoffIso() { return kickoffIso; }
    public void setKickoffIso(String kickoffIso) { this.kickoffIso = kickoffIso; }

    public String getHomeTeamId() { return homeTeamId; }
    public void setHomeTeamId(String homeTeamId) { this.homeTeamId = homeTeamId; }

    public String getAwayTeamId() { return awayTeamId; }
    public void setAwayTeamId(String awayTeamId) { this.awayTeamId = awayTeamId; }

    public WeatherCondition getWeather() { return weather; }
    public void setWeather(WeatherCondition weather) { this.weather = weather; }

    public BookmakerOdds getOdds() { return odds; }
    public void setOdds(BookmakerOdds odds) { this.odds = odds; }

    public int getHomeRestDays() { return homeRestDays; }
    public void setHomeRestDays(int homeRestDays) { this.homeRestDays = homeRestDays; }

    public int getAwayRestDays() { return awayRestDays; }
    public void setAwayRestDays(int awayRestDays) { this.awayRestDays = awayRestDays; }

    public boolean isTelevisedEvening() { return televisedEvening; }
    public void setTelevisedEvening(boolean televisedEvening) { this.televisedEvening = televisedEvening; }
}
