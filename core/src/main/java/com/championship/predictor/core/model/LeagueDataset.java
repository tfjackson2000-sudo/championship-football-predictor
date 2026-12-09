package com.championship.predictor.core.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class LeagueDataset {
    private String leagueName = "EFL Championship";
    private String season = "2026/27";
    private int currentRound = 19;
    private String lastSyncedIso;
    private String syncStatusSummary;

    private List<Team> teams = new ArrayList<>();
    private List<MatchResult> seasonResults = new ArrayList<>();
    private List<MatchResult> historicalH2hResults = new ArrayList<>();
    private List<Fixture> upcomingRoundFixtures = new ArrayList<>();
    private List<RemainingFixture> remainingFixtures = new ArrayList<>();
    private List<InjuryReport> injuries = new ArrayList<>();
    private List<NewsItem> newsItems = new ArrayList<>();
    /** Official league point deductions (e.g. -4 stored as positive 4 or negative -4; handled via Math.abs). */
    private Map<String, Integer> pointDeductions = new LinkedHashMap<>();
    /** Plain-text summary of the locked-before-kickoff live prediction ledger. */
    private String liveLedgerSummary = "";
    /** Per-fixture ledger status ("LOCKED", "LOGGED", "GRADED") and UK timestamp string. */
    private Map<String, String> fixtureLedgerStatus = new LinkedHashMap<>();
    private Map<String, String> fixtureLedgerTimestamp = new LinkedHashMap<>();
    /** Live-only locked-before-kickoff headline stats (excludes pre-launch backtests). */
    private int liveGradedMatches = 0;
    private int livePendingMatches = 0;
    private int liveExactCount = 0;
    private int liveCorrectCount = 0;
    private double liveExactScorePercent = 0.0;
    private double liveCorrectResultPercent = 0.0;
    private String liveRoundBreakdown = "";
    private int activeFrontPageRound = 0;
    private List<MatchPrediction> completedRoundCards = new ArrayList<>();

    public LeagueDataset() {}

    public Map<String, Team> teamMap() {
        Map<String, Team> map = new LinkedHashMap<>();
        for (Team t : teams) {
            map.put(t.getId(), t);
        }
        return map;
    }

    public String getLeagueName() { return leagueName; }
    public void setLeagueName(String leagueName) { this.leagueName = leagueName; }

    public String getSeason() { return season; }
    public void setSeason(String season) { this.season = season; }

    public int getCurrentRound() { return currentRound; }
    public void setCurrentRound(int currentRound) { this.currentRound = currentRound; }

    public String getLastSyncedIso() { return lastSyncedIso; }
    public void setLastSyncedIso(String lastSyncedIso) { this.lastSyncedIso = lastSyncedIso; }

    public String getSyncStatusSummary() { return syncStatusSummary; }
    public void setSyncStatusSummary(String syncStatusSummary) { this.syncStatusSummary = syncStatusSummary; }

    public List<Team> getTeams() { return teams; }
    public void setTeams(List<Team> teams) { this.teams = teams; }

    public List<MatchResult> getSeasonResults() { return seasonResults; }
    public void setSeasonResults(List<MatchResult> seasonResults) { this.seasonResults = seasonResults; }

    public List<MatchResult> getHistoricalH2hResults() { return historicalH2hResults; }
    public void setHistoricalH2hResults(List<MatchResult> historicalH2hResults) { this.historicalH2hResults = historicalH2hResults; }

    public List<Fixture> getUpcomingRoundFixtures() { return upcomingRoundFixtures; }
    public void setUpcomingRoundFixtures(List<Fixture> upcomingRoundFixtures) { this.upcomingRoundFixtures = upcomingRoundFixtures; }

    public List<RemainingFixture> getRemainingFixtures() { return remainingFixtures; }
    public void setRemainingFixtures(List<RemainingFixture> remainingFixtures) { this.remainingFixtures = remainingFixtures; }

    public List<InjuryReport> getInjuries() { return injuries; }
    public void setInjuries(List<InjuryReport> injuries) { this.injuries = injuries; }

    public List<NewsItem> getNewsItems() { return newsItems; }
    public void setNewsItems(List<NewsItem> newsItems) { this.newsItems = newsItems; }

    public Map<String, Integer> getPointDeductions() { return pointDeductions; }
    public void setPointDeductions(Map<String, Integer> pointDeductions) { this.pointDeductions = pointDeductions; }

    public String getLiveLedgerSummary() { return liveLedgerSummary; }
    public void setLiveLedgerSummary(String liveLedgerSummary) { this.liveLedgerSummary = liveLedgerSummary; }

    public Map<String, String> getFixtureLedgerStatus() { return fixtureLedgerStatus; }
    public void setFixtureLedgerStatus(Map<String, String> fixtureLedgerStatus) { this.fixtureLedgerStatus = fixtureLedgerStatus; }

    public Map<String, String> getFixtureLedgerTimestamp() { return fixtureLedgerTimestamp; }
    public void setFixtureLedgerTimestamp(Map<String, String> fixtureLedgerTimestamp) { this.fixtureLedgerTimestamp = fixtureLedgerTimestamp; }

    public int getLiveGradedMatches() { return liveGradedMatches; }
    public void setLiveGradedMatches(int liveGradedMatches) { this.liveGradedMatches = liveGradedMatches; }

    public int getLivePendingMatches() { return livePendingMatches; }
    public void setLivePendingMatches(int livePendingMatches) { this.livePendingMatches = livePendingMatches; }

    public double getLiveExactScorePercent() { return liveExactScorePercent; }
    public void setLiveExactScorePercent(double liveExactScorePercent) { this.liveExactScorePercent = liveExactScorePercent; }

    public double getLiveCorrectResultPercent() { return liveCorrectResultPercent; }
    public void setLiveCorrectResultPercent(double liveCorrectResultPercent) { this.liveCorrectResultPercent = liveCorrectResultPercent; }

    public int getLiveExactCount() { return liveExactCount; }
    public void setLiveExactCount(int liveExactCount) { this.liveExactCount = liveExactCount; }

    public int getLiveCorrectCount() { return liveCorrectCount; }
    public void setLiveCorrectCount(int liveCorrectCount) { this.liveCorrectCount = liveCorrectCount; }

    public String getLiveRoundBreakdown() { return liveRoundBreakdown; }
    public void setLiveRoundBreakdown(String liveRoundBreakdown) { this.liveRoundBreakdown = liveRoundBreakdown; }

    public int getActiveFrontPageRound() { return activeFrontPageRound; }
    public void setActiveFrontPageRound(int activeFrontPageRound) { this.activeFrontPageRound = activeFrontPageRound; }

    public List<MatchPrediction> getCompletedRoundCards() { return completedRoundCards; }
    public void setCompletedRoundCards(List<MatchPrediction> completedRoundCards) { this.completedRoundCards = completedRoundCards; }
}
