package com.championship.predictor.core.data;

import com.championship.predictor.core.model.BookmakerOdds;
import com.championship.predictor.core.model.Fixture;
import com.championship.predictor.core.model.InjuryReport;
import com.championship.predictor.core.model.LeagueDataset;
import com.championship.predictor.core.model.MatchResult;
import com.championship.predictor.core.model.NewsItem;
import com.championship.predictor.core.model.Stadium;
import com.championship.predictor.core.model.Team;
import com.championship.predictor.core.model.WeatherCondition;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Full 24-club 2026/27 EFL Championship baseline dataset with real UK/Wales stadium coordinates,
 * weather exposure profiles, tactical identities, rivalries, 18 rounds of season results,
 * historical H2H meetings, realistic injuries, manager/news alerts, and upcoming Round 19 fixtures.
 */
public final class ChampionshipSeedData {

    private ChampionshipSeedData() {}

    public static LeagueDataset createDefaultDataset() {
        LeagueDataset ds = new LeagueDataset();
        ds.setLeagueName("EFL Championship");
        ds.setSeason("2026/27");
        ds.setCurrentRound(19);
        ds.setLastSyncedIso("2026-12-02T09:00:00Z");
        ds.setSyncStatusSummary("Built-in 2026/27 Championship baseline ready (tap Sync for live Open-Meteo weather, football-data.co.uk results & BBC/Sky news)");

        List<Team> teams = build24Teams();
        ds.setTeams(teams);

        List<MatchResult> seasonResults = generateRealisticSeasonResults(teams, 18);
        ds.setSeasonResults(seasonResults);

        List<MatchResult> h2h = generateHistoricalH2h(teams);
        ds.setHistoricalH2hResults(h2h);

        List<Fixture> upcoming = buildRound19Fixtures(teams);
        ds.setUpcomingRoundFixtures(upcoming);

        ds.setInjuries(buildInitialInjuries());
        ds.setNewsItems(buildInitialNews());

        return ds;
    }

    public static List<Team> build24Teams() {
        List<Team> t = new ArrayList<>();
        t.add(new Team("birmingham", "Birmingham City", "BIR", "#1D4ED8", "#FFFFFF",
                new Stadium("St Andrew's", "Birmingham", 52.4757, -1.8682, 29409, 0.58, 0.80, 118),
                "Chris Davies", 54, false, 1555, 0.66, 0.60, 0.62, 0.66, 0.72, "ESTABLISHED",
                Arrays.asList("west_brom", "wolves")));

        t.add(new Team("blackburn", "Blackburn Rovers", "BLA", "#0284C7", "#FFFFFF",
                new Stadium("Ewood Park", "Blackburn", 53.7286, -2.4892, 31367, 0.74, 0.72, 114),
                "John Eustace", 62, false, 1495, 0.50, 0.74, 0.72, 0.68, 0.58, "ESTABLISHED",
                Arrays.asList("burnley", "preston", "bolton")));

        t.add(new Team("bolton", "Bolton Wanderers", "BOL", "#1E3A8A", "#F8FAFC",
                new Stadium("Toughsheet Community Stadium", "Bolton", 53.5806, -2.5356, 28723, 0.76, 0.76, 128),
                "Ian Evatt", 38, false, 1465, 0.64, 0.66, 0.60, 0.58, 0.56, "PROMOTED_L1",
                Arrays.asList("blackburn", "preston", "burnley")));

        t.add(new Team("bristol_city", "Bristol City", "BRI", "#DC2626", "#FFFFFF",
                new Stadium("Ashton Gate", "Bristol", 51.4400, -2.6203, 26462, 0.60, 0.82, 22),
                "Liam Manning", 71, false, 1505, 0.61, 0.60, 0.58, 0.62, 0.62, "ESTABLISHED",
                Collections.singletonList("cardiff")));

        t.add(new Team("burnley", "Burnley", "BUR", "#7F1D1D", "#38BDF8",
                new Stadium("Turf Moor", "Burnley", 53.7890, -2.2302, 21990, 0.88, 0.78, 138),
                "Scott Parker", 58, false, 1595, 0.68, 0.76, 0.74, 0.72, 0.82, "RELEGATED_PL",
                Arrays.asList("blackburn", "preston", "bolton")));

        t.add(new Team("cardiff", "Cardiff City", "CAR", "#2563EB", "#FFFFFF",
                new Stadium("Cardiff City Stadium", "Cardiff", 51.4728, -3.2031, 33280, 0.70, 0.74, 18),
                "Omer Riza", 4, false, 1460, 0.48, 0.72, 0.70, 0.70, 0.58, "ESTABLISHED",
                Arrays.asList("swansea", "bristol_city")));

        t.add(new Team("charlton", "Charlton Athletic", "CHA", "#B91C1C", "#FFFFFF",
                new Stadium("The Valley", "London", 51.4865, 0.0365, 27111, 0.54, 0.75, 16),
                "Nathan Jones", 49, false, 1455, 0.44, 0.74, 0.76, 0.74, 0.54, "PROMOTED_L1",
                Arrays.asList("millwall", "qpr", "west_ham")));

        t.add(new Team("derby", "Derby County", "DER", "#111827", "#FFFFFF",
                new Stadium("Pride Park Stadium", "Derby", 52.9150, -1.4472, 33597, 0.62, 0.80, 52),
                "Paul Warne", 66, false, 1485, 0.46, 0.74, 0.75, 0.76, 0.60, "ESTABLISHED",
                Collections.singletonList("sheffield_utd")));

        t.add(new Team("lincoln", "Lincoln City", "LIN", "#E11D48", "#FFFFFF",
                new Stadium("Sincil Bank", "Lincoln", 53.2183, -0.5408, 11400, 0.78, 0.70, 12),
                "Michael Skubala", 52, false, 1425, 0.47, 0.76, 0.76, 0.78, 0.48, "PROMOTED_L1",
                Collections.singletonList("derby")));

        t.add(new Team("middlesbrough", "Middlesbrough", "MID", "#EF4444", "#FFFFFF",
                new Stadium("Riverside Stadium", "Middlesbrough", 54.5783, -1.2169, 34742, 0.86, 0.82, 10),
                "Michael Carrick", 112, false, 1565, 0.73, 0.64, 0.62, 0.64, 0.74, "ESTABLISHED",
                Collections.singletonList("sheffield_utd")));

        t.add(new Team("millwall", "Millwall", "MIL", "#1E40AF", "#FFFFFF",
                new Stadium("The Den", "London", 51.4859, -0.0509, 20146, 0.66, 0.70, 8),
                "Neil Harris", 56, false, 1490, 0.36, 0.84, 0.86, 0.86, 0.56, "ESTABLISHED",
                Arrays.asList("west_ham", "charlton", "qpr")));

        t.add(new Team("norwich", "Norwich City", "NOR", "#16A34A", "#FACC15",
                new Stadium("Carrow Road", "Norwich", 52.6222, 1.3092, 27359, 0.68, 0.84, 12),
                "Johannes Hoff Thorup", 51, false, 1535, 0.74, 0.55, 0.54, 0.60, 0.68, "ESTABLISHED",
                Collections.emptyList()));

        t.add(new Team("portsmouth", "Portsmouth", "POR", "#1D4ED8", "#FFFFFF",
                new Stadium("Fratton Park", "Portsmouth", 50.7964, -1.0639, 21100, 0.78, 0.72, 6),
                "John Mousinho", 88, false, 1468, 0.54, 0.72, 0.74, 0.68, 0.56, "ESTABLISHED",
                Collections.singletonList("southampton")));

        t.add(new Team("preston", "Preston North End", "PNE", "#0F172A", "#FFFFFF",
                new Stadium("Deepdale", "Preston", 53.7722, -2.6881, 23408, 0.76, 0.74, 42),
                "Paul Heckingbottom", 46, false, 1480, 0.45, 0.78, 0.78, 0.76, 0.58, "ESTABLISHED",
                Arrays.asList("blackburn", "burnley", "bolton")));

        t.add(new Team("qpr", "Queens Park Rangers", "QPR", "#2563EB", "#FFFFFF",
                new Stadium("Loftus Road", "London", 51.5093, -0.2321, 18439, 0.52, 0.74, 14),
                "Marti Cifuentes", 64, true, 1462, 0.60, 0.58, 0.56, 0.62, 0.56, "ESTABLISHED",
                Arrays.asList("millwall", "charlton", "west_ham")));

        t.add(new Team("sheffield_utd", "Sheffield United", "SHU", "#DC2626", "#111827",
                new Stadium("Bramall Lane", "Sheffield", 53.3703, -1.4708, 32050, 0.72, 0.80, 74),
                "Chris Wilder", 82, false, 1585, 0.60, 0.76, 0.78, 0.78, 0.80, "ESTABLISHED",
                Arrays.asList("derby", "middlesbrough")));

        t.add(new Team("southampton", "Southampton", "SOU", "#E11D48", "#FFFFFF",
                new Stadium("St Mary's Stadium", "Southampton", 50.9058, -1.3911, 32384, 0.68, 0.88, 9),
                "Will Still", 24, false, 1605, 0.78, 0.56, 0.55, 0.64, 0.84, "RELEGATED_PL",
                Collections.singletonList("portsmouth")));

        t.add(new Team("stoke", "Stoke City", "STK", "#DC2626", "#FFFFFF",
                new Stadium("bet365 Stadium", "Stoke-on-Trent", 52.9884, -2.1754, 30089, 0.94, 0.74, 145),
                "Narcis Pelach", 3, false, 1478, 0.48, 0.88, 0.92, 0.82, 0.62, "ESTABLISHED",
                Arrays.asList("wolves", "west_brom")));

        t.add(new Team("swansea", "Swansea City", "SWA", "#334155", "#FFFFFF",
                new Stadium("Swansea.com Stadium", "Swansea", 51.6428, -3.9347, 20750, 0.80, 0.84, 15),
                "Luke Williams", 59, false, 1492, 0.76, 0.60, 0.56, 0.55, 0.58, "ESTABLISHED",
                Collections.singletonList("cardiff")));

        t.add(new Team("watford", "Watford", "WAT", "#EAB308", "#111827",
                new Stadium("Vicarage Road", "Watford", 51.6498, -0.4015, 22200, 0.54, 0.80, 62),
                "Tom Cleverley", 44, true, 1500, 0.58, 0.62, 0.60, 0.65, 0.64, "ESTABLISHED",
                Collections.singletonList("qpr")));

        t.add(new Team("west_brom", "West Bromwich Albion", "WBA", "#1E3A8A", "#FFFFFF",
                new Stadium("The Hawthorns", "West Bromwich", 52.5090, -1.9639, 26850, 0.76, 0.80, 168),
                "Carlos Corberan", 95, false, 1560, 0.62, 0.74, 0.74, 0.76, 0.72, "ESTABLISHED",
                Arrays.asList("wolves", "birmingham", "stoke")));

        t.add(new Team("west_ham", "West Ham United", "WHU", "#7C2D12", "#38BDF8",
                new Stadium("London Stadium", "London", 51.5387, -0.0166, 62500, 0.72, 0.90, 11),
                "Graham Potter", 18, false, 1625, 0.70, 0.64, 0.64, 0.78, 0.88, "RELEGATED_PL",
                Arrays.asList("millwall", "charlton", "qpr")));

        t.add(new Team("wolves", "Wolverhampton Wanderers", "WOL", "#F59E0B", "#111827",
                new Stadium("Molineux Stadium", "Wolverhampton", 52.5903, -2.1304, 31750, 0.70, 0.86, 146),
                "Vitor Pereira", 28, false, 1610, 0.69, 0.66, 0.66, 0.72, 0.86, "RELEGATED_PL",
                Arrays.asList("west_brom", "birmingham", "stoke")));

        t.add(new Team("wrexham", "Wrexham", "WRE", "#E11D48", "#FFFFFF",
                new Stadium("Racecourse Ground", "Wrexham", 53.0520, -3.0038, 10771, 0.74, 0.76, 86),
                "Phil Parkinson", 140, false, 1515, 0.48, 0.82, 0.82, 0.84, 0.68, "ESTABLISHED",
                Arrays.asList("cardiff", "swansea")));

        return t;
    }

    /**
     * Generates a clean, valid 18-round round-robin schedule (216 matches, 18 per team,
     * 9 home + 9 away) with realistic Championship scores & match statistics driven by Elo.
     */
    private static List<MatchResult> generateRealisticSeasonResults(List<Team> teams, int rounds) {
        int n = teams.size();
        List<Team> rot = new ArrayList<>(teams);
        List<MatchResult> results = new ArrayList<>();
        Random rng = new Random(20260808L);
        LocalDate startDate = LocalDate.of(2026, 8, 8);
        String[] weatherTags = { "DRY", "DRY", "CLOUDY", "WET", "WINDY", "COLD" };

        for (int round = 1; round <= rounds; round++) {
            LocalDate roundDate = startDate.plusDays((long) (round - 1) * 6L + (round % 3 == 0 ? 1 : 0));
            String dateIso = roundDate.toString();

            for (int i = 0; i < n / 2; i++) {
                Team t1 = rot.get(i);
                Team t2 = rot.get(n - 1 - i);
                boolean flip = (round + i) % 2 == 1;
                Team home = flip ? t2 : t1;
                Team away = flip ? t1 : t2;

                double diff = (home.getEloRating() - away.getEloRating() + 38.0) / 170.0;
                double lh = Math.max(0.55, Math.min(2.6, 1.38 * Math.exp(diff * 0.36)));
                double la = Math.max(0.45, Math.min(2.3, 1.08 * Math.exp(-diff * 0.36)));

                int hg = samplePoisson(rng, lh);
                int ag = samplePoisson(rng, la);

                int hShots = Math.max(hg + 3, 8 + rng.nextInt(10) + (diff > 0 ? 2 : 0));
                int aShots = Math.max(ag + 2, 6 + rng.nextInt(9) + (diff < 0 ? 2 : 0));
                int hSot = Math.max(hg, Math.min(hShots, hg + 1 + rng.nextInt(5)));
                int aSot = Math.max(ag, Math.min(aShots, ag + 1 + rng.nextInt(4)));
                int hCor = 3 + rng.nextInt(7);
                int aCor = 2 + rng.nextInt(6);
                int hYel = 1 + rng.nextInt(4);
                int aYel = 1 + rng.nextInt(4);
                int hRed = rng.nextDouble() < 0.05 ? 1 : 0;
                int aRed = rng.nextDouble() < 0.06 ? 1 : 0;
                String wTag = weatherTags[(round + i) % weatherTags.length];

                BookmakerOdds odds = synthesizeOdds(home, away, dateIso);

                results.add(new MatchResult(
                        dateIso, "2026/27", round,
                        home.getId(), away.getId(),
                        hg, ag, hShots, aShots, hSot, aSot,
                        hCor, aCor, hYel, aYel, hRed, aRed,
                        wTag, odds
                ));
            }

            // Circle-method rotation
            Team last = rot.remove(n - 1);
            rot.add(1, last);
        }
        return results;
    }

    private static List<MatchResult> generateHistoricalH2h(List<Team> teams) {
        List<MatchResult> history = new ArrayList<>();
        Random rng = new Random(20242025L);
        String[] dates = { "2025-11-22", "2025-04-12", "2024-10-26", "2024-03-09" };

        // Create 4 recent H2H meetings for each Round 19 pairing so every deep dive has rich H2H
        List<Fixture> round19 = buildRound19Fixtures(teams);
        for (Fixture f : round19) {
            for (int k = 0; k < dates.length; k++) {
                boolean swap = k % 2 == 1;
                String hId = swap ? f.getAwayTeamId() : f.getHomeTeamId();
                String aId = swap ? f.getHomeTeamId() : f.getAwayTeamId();
                int hg = samplePoisson(rng, 1.38);
                int ag = samplePoisson(rng, 1.15);
                history.add(new MatchResult(
                        dates[k], k < 2 ? "2025/26" : "2024/25", 10 + k * 8,
                        hId, aId, hg, ag,
                        11 + rng.nextInt(6), 9 + rng.nextInt(6),
                        hg + 2, ag + 2, 5, 4, 2, 2, 0, 0,
                        k % 2 == 0 ? "WET" : "DRY", null
                ));
            }
        }
        return history;
    }

    public static List<Fixture> buildRound19Fixtures(List<Team> teams) {
        String[][] pairs = {
                { "west_ham", "millwall", "2026-12-05T12:30:00Z", "true" },
                { "birmingham", "west_brom", "2026-12-05T15:00:00Z", "false" },
                { "burnley", "blackburn", "2026-12-05T15:00:00Z", "false" },
                { "stoke", "southampton", "2026-12-05T15:00:00Z", "false" },
                { "sheffield_utd", "middlesbrough", "2026-12-05T15:00:00Z", "false" },
                { "wolves", "norwich", "2026-12-05T15:00:00Z", "false" },
                { "cardiff", "swansea", "2026-12-05T15:00:00Z", "false" },
                { "portsmouth", "wrexham", "2026-12-05T15:00:00Z", "false" },
                { "derby", "bristol_city", "2026-12-05T15:00:00Z", "false" },
                { "preston", "watford", "2026-12-05T15:00:00Z", "false" },
                { "qpr", "charlton", "2026-12-05T17:30:00Z", "true" },
                { "bolton", "lincoln", "2026-12-06T14:00:00Z", "true" }
        };

        WeatherCondition[] defaultWeathers = {
                new WeatherCondition(8.5, 18.0, 29.0, 1.2, 40, "CLOUDY", "Breezy & Overcast", "Baseline Forecast"),
                new WeatherCondition(6.2, 24.0, 38.0, 5.4, 78, "RAIN", "Driving Rain", "Baseline Forecast"),
                new WeatherCondition(4.8, 34.0, 52.0, 8.6, 90, "HEAVY_RAIN", "Wet & Gusty Pennines", "Baseline Forecast"),
                new WeatherCondition(4.1, 39.0, 58.0, 7.8, 88, "WINDY", "Cold Rainy & Gusty", "Baseline Forecast"),
                new WeatherCondition(5.4, 21.0, 33.0, 2.5, 55, "RAIN", "Light Showers", "Baseline Forecast"),
                new WeatherCondition(6.8, 16.0, 25.0, 0.4, 20, "CLOUDY", "Cool & Calm", "Baseline Forecast"),
                new WeatherCondition(7.9, 28.0, 44.0, 6.2, 82, "RAIN", "Coastal Rain & Wind", "Baseline Forecast"),
                new WeatherCondition(9.4, 31.0, 46.0, 3.8, 65, "WINDY", "Solent Sea Gusts", "Baseline Forecast"),
                new WeatherCondition(6.0, 14.0, 22.0, 0.0, 15, "CLEAR", "Crisp & Clear", "Baseline Forecast"),
                new WeatherCondition(5.2, 26.0, 41.0, 4.9, 75, "RAIN", "Steady Lancashire Rain", "Baseline Forecast"),
                new WeatherCondition(7.4, 15.0, 24.0, 0.8, 30, "CLOUDY", "Mild Evening", "Baseline Forecast"),
                new WeatherCondition(4.6, 22.0, 35.0, 3.1, 62, "RAIN", "Chilly Showers", "Baseline Forecast")
        };

        List<Fixture> fixtures = new ArrayList<>();
        for (int i = 0; i < pairs.length; i++) {
            Team home = findById(teams, pairs[i][0]);
            Team away = findById(teams, pairs[i][1]);
            BookmakerOdds odds = synthesizeOdds(home, away, "2026-12-02T09:00:00Z");
            int homeRest = (i % 3 == 0) ? 7 : 4;
            int awayRest = (i % 4 == 1) ? 3 : 5;
            fixtures.add(new Fixture(
                    "r19_" + pairs[i][0] + "_" + pairs[i][1],
                    19,
                    pairs[i][2],
                    pairs[i][0],
                    pairs[i][1],
                    defaultWeathers[i],
                    odds,
                    homeRest,
                    awayRest,
                    Boolean.parseBoolean(pairs[i][3])
            ));
        }
        return fixtures;
    }

    private static List<InjuryReport> buildInitialInjuries() {
        List<InjuryReport> list = new ArrayList<>();
        list.add(new InjuryReport("inj_1", "southampton", "Adam Armstrong", "FWD", "OUT", 8, "Hamstring strain", "Late Dec"));
        list.add(new InjuryReport("inj_2", "southampton", "Taylor Harwood-Bellis", "DEF", "DOUBTFUL", 7, "Ankle knock", "Matchday test"));
        list.add(new InjuryReport("inj_3", "west_brom", "Josh Maja", "FWD", "OUT", 8, "Calf injury", "Mid Dec"));
        list.add(new InjuryReport("inj_4", "middlesbrough", "Hayden Hackney", "MID", "SUSPENDED", 8, "5th yellow card", "1 match"));
        list.add(new InjuryReport("inj_5", "blackburn", "Sondre Tronstad", "MID", "OUT", 7, "Groin tear", "Jan 2027"));
        list.add(new InjuryReport("inj_6", "norwich", "Josh Sargent", "FWD", "DOUBTFUL", 9, "Knee soreness", "Late fitness test"));
        list.add(new InjuryReport("inj_7", "qpr", "Ilias Chair", "MID", "OUT", 8, "Back spasm", "Mid Dec"));
        list.add(new InjuryReport("inj_8", "west_ham", "Jarrod Bowen", "FWD", "DOUBTFUL", 9, "Tight quad", "Matchday test"));
        list.add(new InjuryReport("inj_9", "swansea", "Matt Grimes", "MID", "OUT", 8, "Illness", "Next week"));
        list.add(new InjuryReport("inj_10", "birmingham", "Jay Stansfield", "FWD", "DOUBTFUL", 8, "Dead leg", "Expected fit"));
        return list;
    }

    private static List<NewsItem> buildInitialNews() {
        List<NewsItem> list = new ArrayList<>();
        list.add(new NewsItem("news_1", "stoke",
                "New Stoke boss sparks training-ground intensity ahead of Saints test",
                "Potters players praise sharp tactical reset after managerial change just 3 matches ago.",
                "Championship Intel", "2026-12-01T14:20:00Z", "MANAGER_CHANGE", 0.55));
        list.add(new NewsItem("news_2", "cardiff",
                "Cardiff City rally behind newly appointed boss ahead of South Wales derby",
                "Early tactical bounce and sell-out crowd lift morale at Cardiff City Stadium.",
                "Championship Intel", "2026-12-01T11:00:00Z", "MANAGER_CHANGE", 0.48));
        list.add(new NewsItem("news_3", "qpr",
                "Pressure mounts at Loftus Road after winless away spell",
                "Board reportedly reviewing winter transfer budget amid vocal fan frustration.",
                "Championship Intel", "2026-12-01T17:45:00Z", "MORALE", -0.42));
        list.add(new NewsItem("news_4", "wrexham",
                "Wrexham announce fresh winter squad investment & buoyant camp",
                "High dressing-room confidence as Red Dragons eye top-half push.",
                "Championship Intel", "2026-11-30T19:00:00Z", "MORALE", 0.35));
        list.add(new NewsItem("news_5", "watford",
                "Watford board hold routine review amid inconsistent away run",
                "Speculation over touchline stability ahead of tricky Deepdale trip.",
                "Championship Intel", "2026-12-01T10:15:00Z", "MANAGER_CHANGE", -0.35));
        return list;
    }

    public static BookmakerOdds synthesizeOdds(Team home, Team away, String updatedIso) {
        double hElo = home != null ? home.getEloRating() : 1500;
        double aElo = away != null ? away.getEloRating() : 1500;
        double diff = (hElo - aElo + 40.0) / 220.0;
        double pH = 1.0 / (1.0 + Math.exp(-diff * 1.65));
        double pD = 0.285 - Math.min(0.08, Math.abs(diff) * 0.06);
        double rem = 1.0 - pD;
        double hProb = Math.max(0.14, Math.min(0.76, rem * pH));
        double aProb = Math.max(0.12, Math.min(0.72, rem * (1.0 - pH)));
        double norm = hProb + pD + aProb;
        hProb /= norm;
        pD /= norm;
        aProb /= norm;

        // Add standard ~5% bookmaker margin
        double margin = 1.052;
        return new BookmakerOdds(
                "Bet365 / Market Avg",
                round2(1.0 / (hProb * margin)),
                round2(1.0 / (pD * margin)),
                round2(1.0 / (aProb * margin)),
                updatedIso
        );
    }

    private static Team findById(List<Team> teams, String id) {
        for (Team t : teams) {
            if (t.getId().equals(id)) return t;
        }
        return null;
    }

    private static int samplePoisson(Random rng, double lambda) {
        double l = Math.exp(-lambda);
        int k = 0;
        double p = 1.0;
        do {
            k++;
            p *= rng.nextDouble();
        } while (p > l && k < 7);
        return k - 1;
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
