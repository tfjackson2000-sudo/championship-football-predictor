package com.championship.predictor.core.data;

import com.championship.predictor.core.engine.ChampionshipPredictionEngine;
import com.championship.predictor.core.engine.LeagueTableSimulator;
import com.championship.predictor.core.engine.SelfLearningAnalyzer;
import com.championship.predictor.core.model.BookmakerOdds;
import com.championship.predictor.core.model.Fixture;
import com.championship.predictor.core.model.InjuryReport;
import com.championship.predictor.core.model.LeagueDataset;
import com.championship.predictor.core.model.LeagueStanding;
import com.championship.predictor.core.model.MatchPrediction;
import com.championship.predictor.core.model.NewsItem;
import com.championship.predictor.core.model.PredictedTableRow;
import com.championship.predictor.core.model.PredictorConfig;
import com.championship.predictor.core.model.SelfLearningReport;
import com.championship.predictor.core.model.TableHorizon;
import com.championship.predictor.core.model.Team;

import java.io.File;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Unified application facade shared 100% identically by both the Android App and PC Web App.
 * Guarantees mirrored predictions, tables, factor breakdowns, and favourite team insights.
 */
public class PredictorFacade {

    public static class DashboardSnapshot {
        public String leagueName;
        public String season;
        public int currentRound;
        public String lastSyncedIso;
        public String syncStatusSummary;
        public PredictorConfig config;
        public List<Team> teams;
        public List<MatchPrediction> roundPredictions;
        public List<MatchPrediction> completedRoundCards;
        public List<LeagueStanding> currentTable;
        public List<PredictedTableRow> predictedTable;
        public List<TableHorizon> predictedHorizons;
        public SelfLearningReport learningReport;
        public String liveLedgerSummary;
        public int liveGradedMatches;
        public int livePendingMatches;
        public int liveExactCount;
        public int liveCorrectCount;
        public double liveExactScorePercent;
        public double liveCorrectResultPercent;
        public String liveRoundBreakdown;
        public List<InjuryReport> allInjuries;
        public List<NewsItem> allNews;

        // Favourite team quick-access bundle
        public Team favouriteTeam;
        public LeagueStanding favouriteCurrentStanding;
        public PredictedTableRow favouritePredictedRow;
        public MatchPrediction favouriteNextMatch;
        public List<InjuryReport> favouriteInjuries;
        public List<NewsItem> favouriteNews;
    }

    private final LocalStateStore store;
    private final ChampionshipPredictionEngine engine = new ChampionshipPredictionEngine();
    private final LeagueTableSimulator tableSimulator = new LeagueTableSimulator();
    private final SelfLearningAnalyzer selfLearningAnalyzer = new SelfLearningAnalyzer();
    private final LiveDataSyncService syncService = new LiveDataSyncService();

    private LocalStateStore.PersistedState persisted;
    private LeagueDataset dataset;

    public PredictorFacade(File storageDir) {
        this.store = new LocalStateStore(storageDir);
        this.persisted = store.load();
        this.dataset = ChampionshipSeedData.createDefaultDataset();
        applyCustomOverrides();
    }

    public synchronized DashboardSnapshot getDashboardSnapshot() {
        applyCustomOverrides();
        PredictorConfig cfg = persisted.config.copy();

        syncService.refreshCachedLedgerForModel(dataset, cfg.getActiveModelProfile());
        List<LeagueStanding> currentTable = tableSimulator.computeCurrentTable(dataset);
        SelfLearningReport learningReport = selfLearningAnalyzer.analyze(dataset, cfg);
        syncService.overlayLockedStatsOntoReport(learningReport, cfg.getActiveModelProfile());
        List<MatchPrediction> roundPredictions = engine.predictUpcomingRound(dataset, currentTable, learningReport, cfg);
        int displayRound = dataset.getActiveFrontPageRound() > 0 ? dataset.getActiveFrontPageRound() : dataset.getCurrentRound();
        List<MatchPrediction> completedRoundCards = dataset.getCompletedRoundCards() != null
                ? new ArrayList<>(dataset.getCompletedRoundCards())
                : new ArrayList<>();
        if (!completedRoundCards.isEmpty()) {
            java.util.Set<String> gradedIds = new java.util.HashSet<>();
            for (MatchPrediction cp : completedRoundCards) gradedIds.add(cp.getFixtureId());
            List<MatchPrediction> upcomingOnly = new ArrayList<>();
            for (MatchPrediction mp : roundPredictions) {
                if (!gradedIds.contains(mp.getFixtureId())) upcomingOnly.add(mp);
            }
            roundPredictions = upcomingOnly;
        }
        List<TableHorizon> predictedHorizons = tableSimulator.simulateAllHorizons(dataset, currentTable, engine, learningReport, cfg);
        List<PredictedTableRow> predictedTable = predictedHorizons.isEmpty()
                ? new ArrayList<>()
                : predictedHorizons.get(predictedHorizons.size() - 1).getRows();

        DashboardSnapshot snap = new DashboardSnapshot();
        snap.leagueName = dataset.getLeagueName();
        snap.season = dataset.getSeason();
        snap.currentRound = displayRound;
        snap.lastSyncedIso = dataset.getLastSyncedIso();
        snap.syncStatusSummary = dataset.getSyncStatusSummary();
        snap.config = cfg;
        snap.teams = new ArrayList<>(dataset.getTeams());
        snap.roundPredictions = roundPredictions;
        snap.completedRoundCards = completedRoundCards;
        snap.currentTable = currentTable;
        snap.predictedTable = predictedTable;
        snap.predictedHorizons = predictedHorizons;
        snap.learningReport = learningReport;
        snap.liveLedgerSummary = dataset.getLiveLedgerSummary();
        snap.liveGradedMatches = dataset.getLiveGradedMatches();
        snap.livePendingMatches = dataset.getLivePendingMatches();
        snap.liveExactCount = dataset.getLiveExactCount();
        snap.liveCorrectCount = dataset.getLiveCorrectCount();
        snap.liveExactScorePercent = dataset.getLiveExactScorePercent();
        snap.liveCorrectResultPercent = dataset.getLiveCorrectResultPercent();
        snap.liveRoundBreakdown = dataset.getLiveRoundBreakdown();
        snap.allInjuries = new ArrayList<>(dataset.getInjuries());
        snap.allNews = new ArrayList<>(dataset.getNewsItems());

        String favId = cfg.getFavouriteTeamId();
        Map<String, Team> teamMap = dataset.teamMap();
        Team fav = teamMap.get(favId);
        if (fav == null && !dataset.getTeams().isEmpty()) {
            fav = dataset.getTeams().get(0);
            favId = fav.getId();
        }
        snap.favouriteTeam = fav;

        for (LeagueStanding s : currentTable) {
            if (s.getTeamId().equals(favId)) {
                snap.favouriteCurrentStanding = s;
                break;
            }
        }
        for (PredictedTableRow pr : predictedTable) {
            if (pr.getTeamId().equals(favId)) {
                snap.favouritePredictedRow = pr;
                break;
            }
        }
        for (MatchPrediction mp : roundPredictions) {
            if (mp.getHomeTeamId().equals(favId) || mp.getAwayTeamId().equals(favId)) {
                snap.favouriteNextMatch = mp;
                break;
            }
        }
        snap.favouriteInjuries = new ArrayList<>();
        for (InjuryReport inj : dataset.getInjuries()) {
            if (inj.getTeamId().equals(favId)) snap.favouriteInjuries.add(inj);
        }
        snap.favouriteNews = new ArrayList<>();
        for (NewsItem n : dataset.getNewsItems()) {
            if (n.getTeamId().equals(favId)) snap.favouriteNews.add(n);
        }

        return snap;
    }

    public synchronized DashboardSnapshot syncLiveData() {
        LeagueDataset freshBase = ChampionshipSeedData.createDefaultDataset();
        this.dataset = syncService.syncLive(freshBase, persisted.config);
        applyCustomOverrides();
        return getDashboardSnapshot();
    }

    public synchronized DashboardSnapshot updateConfig(PredictorConfig newConfig) {
        if (newConfig != null) {
            this.persisted.config = newConfig.copy();
            store.save(this.persisted);
        }
        return getDashboardSnapshot();
    }

    public synchronized DashboardSnapshot setFavouriteTeam(String teamId) {
        if (teamId != null && !teamId.trim().isEmpty()) {
            this.persisted.config.setFavouriteTeamId(teamId.trim());
            store.save(this.persisted);
        }
        return getDashboardSnapshot();
    }

    public synchronized DashboardSnapshot applyModelProfile(String profileId) {
        this.persisted.config.applyModelProfile(profileId);
        store.save(this.persisted);
        return getDashboardSnapshot();
    }

    public synchronized DashboardSnapshot addCustomInjury(String teamId, String playerName, String position,
                                                          String status, int impactRating, String reason) {
        InjuryReport inj = new InjuryReport(
                "custom_inj_" + UUID.randomUUID().toString().substring(0, 8),
                teamId,
                playerName,
                position == null || position.isEmpty() ? "MID" : position.toUpperCase(),
                status == null || status.isEmpty() ? "OUT" : status.toUpperCase(),
                Math.max(1, Math.min(10, impactRating)),
                reason == null ? "User reported" : reason,
                "TBD"
        );
        persisted.customInjuries.add(0, inj);
        store.save(persisted);
        return getDashboardSnapshot();
    }

    public synchronized DashboardSnapshot removeInjury(String injuryId) {
        persisted.customInjuries.removeIf(i -> i.getId().equals(injuryId));
        dataset.getInjuries().removeIf(i -> i.getId().equals(injuryId));
        store.save(persisted);
        return getDashboardSnapshot();
    }

    public synchronized DashboardSnapshot addCustomNews(String teamId, String headline, String category, double sentiment) {
        NewsItem item = new NewsItem(
                "custom_news_" + UUID.randomUUID().toString().substring(0, 8),
                teamId,
                headline,
                "Custom intelligence alert added by user.",
                "User Intel",
                Instant.now().toString(),
                category == null || category.isEmpty() ? "MANAGER_CHANGE" : category.toUpperCase(),
                Math.max(-1.0, Math.min(1.0, sentiment))
        );
        persisted.customNews.add(0, item);
        store.save(persisted);
        return getDashboardSnapshot();
    }

    public synchronized DashboardSnapshot updateFixtureOdds(String fixtureId, String bookmaker,
                                                            double homeOdds, double drawOdds, double awayOdds) {
        if (fixtureId != null && homeOdds > 1.01 && drawOdds > 1.01 && awayOdds > 1.01) {
            BookmakerOdds bo = new BookmakerOdds(
                    bookmaker == null || bookmaker.trim().isEmpty() ? "Custom Bookie" : bookmaker.trim(),
                    homeOdds, drawOdds, awayOdds, Instant.now().toString()
            );
            persisted.customOddsByFixtureId.put(fixtureId, bo);
            store.save(persisted);
        }
        return getDashboardSnapshot();
    }

    public synchronized DashboardSnapshot resetDefaults() {
        String fav = persisted.config.getFavouriteTeamId();
        persisted = new LocalStateStore.PersistedState();
        persisted.config.setFavouriteTeamId(fav);
        store.save(persisted);
        this.dataset = ChampionshipSeedData.createDefaultDataset();
        return getDashboardSnapshot();
    }

    public synchronized PredictorConfig getConfig() {
        return persisted.config.copy();
    }

    private void applyCustomOverrides() {
        // Merge custom injuries without duplicating
        for (InjuryReport custom : persisted.customInjuries) {
            boolean exists = false;
            for (InjuryReport cur : dataset.getInjuries()) {
                if (cur.getId().equals(custom.getId())) {
                    exists = true;
                    break;
                }
            }
            if (!exists) {
                dataset.getInjuries().add(0, custom);
            }
        }

        // Merge custom news without duplicating
        for (NewsItem custom : persisted.customNews) {
            boolean exists = false;
            for (NewsItem cur : dataset.getNewsItems()) {
                if (cur.getId().equals(custom.getId())) {
                    exists = true;
                    break;
                }
            }
            if (!exists) {
                dataset.getNewsItems().add(0, custom);
            }
        }

        // Apply custom odds overrides per fixture
        for (Fixture f : dataset.getUpcomingRoundFixtures()) {
            BookmakerOdds override = persisted.customOddsByFixtureId.get(f.getId());
            if (override != null && override.isValid()) {
                f.setOdds(override);
            }
        }
    }
}
