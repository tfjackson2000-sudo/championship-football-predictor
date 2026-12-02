package com.championship.predictor.core.data;

import com.championship.predictor.core.model.BookmakerOdds;
import com.championship.predictor.core.model.Fixture;
import com.championship.predictor.core.model.LeagueDataset;
import com.championship.predictor.core.model.MatchResult;
import com.championship.predictor.core.model.NewsItem;
import com.championship.predictor.core.model.PredictorConfig;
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
 * Coordinates parallel live synchronization across zero-key feeds (Open-Meteo stadium weather,
 * football-data.co.uk Championship CSV, BBC/Sky RSS news) plus optional user API keys,
 * always falling back gracefully to the rich 24-club Championship baseline when offline.
 */
public class LiveDataSyncService {
    private final OpenMeteoWeatherFetcher weatherFetcher = new OpenMeteoWeatherFetcher();
    private final FootballDataCsvFetcher csvFetcher = new FootballDataCsvFetcher();
    private final RssNewsFetcher rssFetcher = new RssNewsFetcher();
    private final OptionalApiFetcher optionalApiFetcher = new OptionalApiFetcher();

    public LeagueDataset syncLive(LeagueDataset baseDataset, PredictorConfig config) {
        ExecutorService pool = Executors.newFixedThreadPool(4);
        List<String> syncedSources = new ArrayList<>();
        try {
            List<Team> teams = baseDataset.getTeams();
            Map<String, Team> teamMap = baseDataset.teamMap();

            Future<List<MatchResult>> currentCsvFuture = pool.submit(
                    () -> csvFetcher.fetchSeasonCsv("2627", "2026/27", teams));
            Future<List<MatchResult>> prevCsvFuture = pool.submit(
                    () -> csvFetcher.fetchSeasonCsv("2526", "2025/26", teams));
            Future<List<NewsItem>> rssFuture = pool.submit(
                    () -> rssFetcher.fetchLatestChampionshipNews(teams));
            Future<List<Fixture>> optFixturesFuture = pool.submit(
                    () -> optionalApiFetcher.fetchUpcomingFixturesFromFootballDataOrg(config.getFootballDataOrgApiKey(), teams));
            Future<Map<String, BookmakerOdds>> optOddsFuture = pool.submit(
                    () -> optionalApiFetcher.fetchLiveOddsFromTheOddsApi(config.getTheOddsApiKey(), teams));

            // 1. Live season results from football-data.co.uk (only override if substantial live data returned)
            List<MatchResult> liveResults = safeGet(currentCsvFuture, new ArrayList<>());
            if (liveResults.size() >= 24) {
                baseDataset.setSeasonResults(liveResults);
                int maxRound = 1;
                for (MatchResult r : liveResults) {
                    if (r.getRound() > maxRound) maxRound = r.getRound();
                }
                baseDataset.setCurrentRound(maxRound + 1);
                syncedSources.add("football-data.co.uk (" + liveResults.size() + " results)");
            }

            // 2. Historical H2H enrichment from prior season CSV
            List<MatchResult> prevResults = safeGet(prevCsvFuture, new ArrayList<>());
            if (!prevResults.isEmpty()) {
                List<MatchResult> mergedH2h = new ArrayList<>(prevResults);
                mergedH2h.addAll(baseDataset.getHistoricalH2hResults());
                baseDataset.setHistoricalH2hResults(mergedH2h);
                syncedSources.add("H2H Archive (" + prevResults.size() + ")");
            }

            // 3. Optional live fixtures from football-data.org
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

            // 5. Live Open-Meteo stadium weather for every upcoming fixture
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

            // 6. Live RSS News (BBC Sport & Sky Sports)
            List<NewsItem> rssNews = safeGet(rssFuture, new ArrayList<>());
            if (!rssNews.isEmpty()) {
                List<NewsItem> mergedNews = new ArrayList<>(rssNews);
                mergedNews.addAll(baseDataset.getNewsItems());
                baseDataset.setNewsItems(mergedNews);
                syncedSources.add("BBC/Sky News (" + rssNews.size() + " headlines)");
            }

            baseDataset.setLastSyncedIso(Instant.now().toString());
            if (syncedSources.isEmpty()) {
                baseDataset.setSyncStatusSummary("Offline / Baseline mode — live feeds unreachable; using complete 2026/27 Championship dataset");
            } else {
                baseDataset.setSyncStatusSummary("Live synced: " + String.join(" • ", syncedSources));
            }
        } finally {
            pool.shutdownNow();
        }
        return baseDataset;
    }

    private <T> T safeGet(Future<T> future, T fallback) {
        try {
            return future.get();
        } catch (Exception e) {
            return fallback;
        }
    }
}
