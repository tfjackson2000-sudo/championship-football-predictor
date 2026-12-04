package com.championship.predictor.core.model;

import java.util.ArrayList;
import java.util.List;

public class MatchPrediction {
    private String fixtureId;
    private int round;
    private String kickoffIso;
    private String homeTeamId;
    private String homeTeamName;
    private String homeShortName;
    private String homeColorHex;
    private String awayTeamId;
    private String awayTeamName;
    private String awayShortName;
    private String awayColorHex;
    private String stadiumName;

    private double homeWinProbability;
    private double drawProbability;
    private double awayWinProbability;

    /** Pure statistical model probs BEFORE bookmaker odds blending, so users can spot value bets! */
    private double pureModelHomeProb;
    private double pureModelDrawProb;
    private double pureModelAwayProb;

    private double expectedHomeGoals;
    private double expectedAwayGoals;
    private int predictedHomeGoals;
    private int predictedAwayGoals;

    private double bttsProbability;
    private double over25Probability;
    /** "HOME_WIN", "DRAW", "AWAY_WIN" */
    private String predictedOutcome;
    /** 0 to 100 confidence score */
    private int confidenceScore;
    private boolean upsetAlert;
    private String valueBetNote;
    private String tacticalSummary;

    private WeatherCondition weather;
    private BookmakerOdds bookmakerOdds;
    private double travelDistanceKm;
    private boolean derbyMatch;
    /** Live ledger lock indicator: "LOCKED", "LOGGED", "GRADED", or "" */
    private String ledgerLockStatus = "";
    private String ledgerLockTimestamp = "";
    /** Finished-match grading fields for completed matches staying at the bottom of the current round. */
    private boolean finished;
    private int actualHomeGoals;
    private int actualAwayGoals;
    /** "EXACT", "CORRECT", "WRONG", or "" */
    private String gradeResult = "";

    private List<ScorelineProbability> topScorelines = new ArrayList<>();
    private List<FactorBreakdown> factors = new ArrayList<>();
    private List<String> h2hRecentSummaries = new ArrayList<>();
    private List<InjuryReport> homeInjuries = new ArrayList<>();
    private List<InjuryReport> awayInjuries = new ArrayList<>();
    private List<NewsItem> relatedNews = new ArrayList<>();

    public MatchPrediction() {}

    public String getFixtureId() { return fixtureId; }
    public void setFixtureId(String fixtureId) { this.fixtureId = fixtureId; }

    public int getRound() { return round; }
    public void setRound(int round) { this.round = round; }

    public String getKickoffIso() { return kickoffIso; }
    public void setKickoffIso(String kickoffIso) { this.kickoffIso = kickoffIso; }

    public String getHomeTeamId() { return homeTeamId; }
    public void setHomeTeamId(String homeTeamId) { this.homeTeamId = homeTeamId; }

    public String getHomeTeamName() { return homeTeamName; }
    public void setHomeTeamName(String homeTeamName) { this.homeTeamName = homeTeamName; }

    public String getHomeShortName() { return homeShortName; }
    public void setHomeShortName(String homeShortName) { this.homeShortName = homeShortName; }

    public String getHomeColorHex() { return homeColorHex; }
    public void setHomeColorHex(String homeColorHex) { this.homeColorHex = homeColorHex; }

    public String getAwayTeamId() { return awayTeamId; }
    public void setAwayTeamId(String awayTeamId) { this.awayTeamId = awayTeamId; }

    public String getAwayTeamName() { return awayTeamName; }
    public void setAwayTeamName(String awayTeamName) { this.awayTeamName = awayTeamName; }

    public String getAwayShortName() { return awayShortName; }
    public void setAwayShortName(String awayShortName) { this.awayShortName = awayShortName; }

    public String getAwayColorHex() { return awayColorHex; }
    public void setAwayColorHex(String awayColorHex) { this.awayColorHex = awayColorHex; }

    public String getStadiumName() { return stadiumName; }
    public void setStadiumName(String stadiumName) { this.stadiumName = stadiumName; }

    public double getHomeWinProbability() { return homeWinProbability; }
    public void setHomeWinProbability(double homeWinProbability) { this.homeWinProbability = homeWinProbability; }

    public double getDrawProbability() { return drawProbability; }
    public void setDrawProbability(double drawProbability) { this.drawProbability = drawProbability; }

    public double getAwayWinProbability() { return awayWinProbability; }
    public void setAwayWinProbability(double awayWinProbability) { this.awayWinProbability = awayWinProbability; }

    public double getPureModelHomeProb() { return pureModelHomeProb; }
    public void setPureModelHomeProb(double pureModelHomeProb) { this.pureModelHomeProb = pureModelHomeProb; }

    public double getPureModelDrawProb() { return pureModelDrawProb; }
    public void setPureModelDrawProb(double pureModelDrawProb) { this.pureModelDrawProb = pureModelDrawProb; }

    public double getPureModelAwayProb() { return pureModelAwayProb; }
    public void setPureModelAwayProb(double pureModelAwayProb) { this.pureModelAwayProb = pureModelAwayProb; }

    public double getExpectedHomeGoals() { return expectedHomeGoals; }
    public void setExpectedHomeGoals(double expectedHomeGoals) { this.expectedHomeGoals = expectedHomeGoals; }

    public double getExpectedAwayGoals() { return expectedAwayGoals; }
    public void setExpectedAwayGoals(double expectedAwayGoals) { this.expectedAwayGoals = expectedAwayGoals; }

    public int getPredictedHomeGoals() { return predictedHomeGoals; }
    public void setPredictedHomeGoals(int predictedHomeGoals) { this.predictedHomeGoals = predictedHomeGoals; }

    public int getPredictedAwayGoals() { return predictedAwayGoals; }
    public void setPredictedAwayGoals(int predictedAwayGoals) { this.predictedAwayGoals = predictedAwayGoals; }

    public double getBttsProbability() { return bttsProbability; }
    public void setBttsProbability(double bttsProbability) { this.bttsProbability = bttsProbability; }

    public double getOver25Probability() { return over25Probability; }
    public void setOver25Probability(double over25Probability) { this.over25Probability = over25Probability; }

    public String getPredictedOutcome() { return predictedOutcome; }
    public void setPredictedOutcome(String predictedOutcome) { this.predictedOutcome = predictedOutcome; }

    public int getConfidenceScore() { return confidenceScore; }
    public void setConfidenceScore(int confidenceScore) { this.confidenceScore = confidenceScore; }

    public boolean isUpsetAlert() { return upsetAlert; }
    public void setUpsetAlert(boolean upsetAlert) { this.upsetAlert = upsetAlert; }

    public String getValueBetNote() { return valueBetNote; }
    public void setValueBetNote(String valueBetNote) { this.valueBetNote = valueBetNote; }

    public String getTacticalSummary() { return tacticalSummary; }
    public void setTacticalSummary(String tacticalSummary) { this.tacticalSummary = tacticalSummary; }

    public WeatherCondition getWeather() { return weather; }
    public void setWeather(WeatherCondition weather) { this.weather = weather; }

    public BookmakerOdds getBookmakerOdds() { return bookmakerOdds; }
    public void setBookmakerOdds(BookmakerOdds bookmakerOdds) { this.bookmakerOdds = bookmakerOdds; }

    public double getTravelDistanceKm() { return travelDistanceKm; }
    public void setTravelDistanceKm(double travelDistanceKm) { this.travelDistanceKm = travelDistanceKm; }

    public boolean isDerbyMatch() { return derbyMatch; }
    public void setDerbyMatch(boolean derbyMatch) { this.derbyMatch = derbyMatch; }

    public String getLedgerLockStatus() { return ledgerLockStatus; }
    public void setLedgerLockStatus(String ledgerLockStatus) { this.ledgerLockStatus = ledgerLockStatus; }

    public String getLedgerLockTimestamp() { return ledgerLockTimestamp; }
    public void setLedgerLockTimestamp(String ledgerLockTimestamp) { this.ledgerLockTimestamp = ledgerLockTimestamp; }

    public boolean isFinished() { return finished; }
    public void setFinished(boolean finished) { this.finished = finished; }

    public int getActualHomeGoals() { return actualHomeGoals; }
    public void setActualHomeGoals(int actualHomeGoals) { this.actualHomeGoals = actualHomeGoals; }

    public int getActualAwayGoals() { return actualAwayGoals; }
    public void setActualAwayGoals(int actualAwayGoals) { this.actualAwayGoals = actualAwayGoals; }

    public String getGradeResult() { return gradeResult; }
    public void setGradeResult(String gradeResult) { this.gradeResult = gradeResult; }

    public List<ScorelineProbability> getTopScorelines() { return topScorelines; }
    public void setTopScorelines(List<ScorelineProbability> topScorelines) { this.topScorelines = topScorelines; }

    public List<FactorBreakdown> getFactors() { return factors; }
    public void setFactors(List<FactorBreakdown> factors) { this.factors = factors; }

    public List<String> getH2hRecentSummaries() { return h2hRecentSummaries; }
    public void setH2hRecentSummaries(List<String> h2hRecentSummaries) { this.h2hRecentSummaries = h2hRecentSummaries; }

    public List<InjuryReport> getHomeInjuries() { return homeInjuries; }
    public void setHomeInjuries(List<InjuryReport> homeInjuries) { this.homeInjuries = homeInjuries; }

    public List<InjuryReport> getAwayInjuries() { return awayInjuries; }
    public void setAwayInjuries(List<InjuryReport> awayInjuries) { this.awayInjuries = awayInjuries; }

    public List<NewsItem> getRelatedNews() { return relatedNews; }
    public void setRelatedNews(List<NewsItem> relatedNews) { this.relatedNews = relatedNews; }
}
