package com.championship.predictor.core.data;

import com.championship.predictor.core.model.BookmakerOdds;
import com.championship.predictor.core.model.Fixture;
import com.championship.predictor.core.model.LeagueDataset;
import com.championship.predictor.core.model.MatchResult;
import com.championship.predictor.core.model.NewsItem;
import com.championship.predictor.core.model.PredictorConfig;
import com.championship.predictor.core.model.SelfLearningReport;
import com.championship.predictor.core.model.Team;
import com.championship.predictor.core.model.WeatherCondition;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Coordinates live synchronization across:
 * 1. ESPN Public Championship API (live 24-team standings, deductions, ALL played 2026/27 matches,
 *    upcoming round fixtures + live DraftKings bookmaker odds, and Championship news)
 * 2. Open-Meteo Live Stadium Weather for every upcoming fixture venue
 * 3. BBC Sport & Sky Sports Championship RSS news feeds
 * 4. Optional user API keys (football-data.org & The Odds API)
 */
public class LiveDataSyncService {
    private final LiveIntelFetcher liveIntelFetcher = new LiveIntelFetcher();
    private final EspnChampionshipFetcher espnFetcher = new EspnChampionshipFetcher();
    private final OpenMeteoWeatherFetcher weatherFetcher = new OpenMeteoWeatherFetcher();
    private final FootballDataCsvFetcher csvFetcher = new FootballDataCsvFetcher();
    private final RssNewsFetcher rssFetcher = new RssNewsFetcher();
    private final OptionalApiFetcher optionalApiFetcher = new OptionalApiFetcher();

    public LeagueDataset syncLive(LeagueDataset baseDataset, PredictorConfig config) {
        ExecutorService pool = Executors.newFixedThreadPool(8);
        List<String> syncedSources = new ArrayList<>();
        try {
            List<Team> teams = baseDataset.getTeams();
            Map<String, Team> teamMap = baseDataset.teamMap();

            // 0. Pull automated 6-hourly live intelligence snapshot (BBC injuries/appeals/managers + full 336 fixture calendar!)
            if (liveIntelFetcher.fetchAndMerge(baseDataset)) {
                syncedSources.add("Auto Live Intel (Injuries, Managers & Full Season Calendar)");
            }

            // 1. Live ESPN refresh for freshest standings/results/odds
            Future<List<NewsItem>> rssFuture = pool.submit(() -> rssFetcher.fetchLatestChampionshipNews(teams));
            Future<List<MatchResult>> prevCsvFuture = pool.submit(() -> csvFetcher.fetchSeasonCsv("2526", "2025/26", teams));
            Future<List<Fixture>> optFixturesFuture = pool.submit(
                    () -> optionalApiFetcher.fetchUpcomingFixturesFromFootballDataOrg(config.getFootballDataOrgApiKey(), teams));
            Future<Map<String, BookmakerOdds>> optOddsFuture = pool.submit(
                    () -> optionalApiFetcher.fetchLiveOddsFromTheOddsApi(config.getTheOddsApiKey(), teams));

            List<String> espnSynced = espnFetcher.syncIntoDataset(baseDataset, pool);
            syncedSources.addAll(espnSynced);
            // Re-grade live prediction ledger against freshest real-time ESPN full-time results!
            liveIntelFetcher.refreshLedgerAndGradeLive(baseDataset, config != null ? config.getActiveModelProfile() : "ADAPTIVE_LEARNER", true);

            // 2. Historical H2H enrichment from prior season CSV (if reachable)
            List<MatchResult> prevResults = safeGet(prevCsvFuture, new ArrayList<>());
            if (!prevResults.isEmpty()) {
                List<MatchResult> mergedH2h = new ArrayList<>(prevResults);
                mergedH2h.addAll(baseDataset.getHistoricalH2hResults());
                baseDataset.setHistoricalH2hResults(mergedH2h);
                syncedSources.add("H2H Archive (" + prevResults.size() + ")");
            }

            // 3. Optional live fixtures override from football-data.org
            List<Fixture> liveFixtures = safeGet(optFixturesFuture, new ArrayList<>());
            if (liveFixtures.size() >= 6) {
                for (Fixture f : liveFixtures) {
                    if (f.getOdds() == null) {
                        f.setOdds(ChampionshipSeedData.synthesizeOdds(
                                teamMap.get(f.getHomeTeamId()), teamMap.get(f.getAwayTeamId()), Instant.now().toString()));
                    }
                }
                baseDataset.setUpcomingRoundFixtures(liveFixtures);
                baseDataset.setCurrentRound(liveFixtures.get(0).getRound());
                syncedSources.add("football-data.org fixtures");
            }

            // 4. Optional live UK bookmaker odds from The Odds API
            Map<String, BookmakerOdds> liveOdds = safeGet(optOddsFuture, java.util.Collections.emptyMap());
            if (!liveOdds.isEmpty()) {
                int matched = 0;
                for (Fixture f : baseDataset.getUpcomingRoundFixtures()) {
                    BookmakerOdds bo = liveOdds.get(f.getHomeTeamId() + "|" + f.getAwayTeamId());
                    if (bo != null && bo.isValid()) {
                        f.setOdds(bo);
                        matched++;
                    }
                }
                if (matched > 0) syncedSources.add("The Odds API (" + matched + " matches)");
            }

            // 5. Live Open-Meteo stadium weather for every real upcoming fixture
            int liveWeatherCount = 0;
            List<Future<Boolean>> weatherFutures = new ArrayList<>();
            for (Fixture f : baseDataset.getUpcomingRoundFixtures()) {
                Team home = teamMap.get(f.getHomeTeamId());
                if (home != null && home.getStadium() != null) {
                    weatherFutures.add(pool.submit(() -> {
                        WeatherCondition wc = weatherFetcher.fetchForStadium(home.getStadium(), f.getKickoffIso());
                        if (wc != null) {
                            f.setWeather(wc);
                            return true;
                        }
                        return false;
                    }));
                }
            }
            for (Future<Boolean> wf : weatherFutures) {
                if (Boolean.TRUE.equals(safeGet(wf, false))) {
                    liveWeatherCount++;
                }
            }
            if (liveWeatherCount > 0) {
                syncedSources.add("Open-Meteo Weather (" + liveWeatherCount + " stadiums)");
            }

            // 6. Live BBC Sport & Sky Sports RSS news
            List<NewsItem> rssNews = safeGet(rssFuture, new ArrayList<>());
            if (!rssNews.isEmpty()) {
                List<NewsItem> mergedNews = new ArrayList<>(rssNews);
                mergedNews.addAll(baseDataset.getNewsItems());
                baseDataset.setNewsItems(mergedNews);
                syncedSources.add("BBC/Sky News (" + rssNews.size() + ")");
            }

            baseDataset.setLastSyncedIso(Instant.now().toString());
            if (syncedSources.isEmpty()) {
                baseDataset.setSyncStatusSummary("Offline mode — using December 2026 Championship baseline");
            } else {
                baseDataset.setSyncStatusSummary("Live synced: " + String.join(" • ", syncedSources));
            }
        } finally {
            pool.shutdownNow();
        }
        return baseDataset;
    }

    public void refreshCachedLedgerForModel(LeagueDataset dataset, String activeModelId) {
        liveIntelFetcher.refreshCachedLedgerForModel(dataset, activeModelId);
    }

    public void overlayLockedStatsOntoReport(SelfLearningReport report, String activeModelId) {
        liveIntelFetcher.overlayLockedStatsOntoReport(report, activeModelId);
    }

    private <T> T safeGet(Future<T> future, T fallback) {
        try {
            return future.get();
        } catch (Exception e) {
            return fallback;
        }
    }
}
