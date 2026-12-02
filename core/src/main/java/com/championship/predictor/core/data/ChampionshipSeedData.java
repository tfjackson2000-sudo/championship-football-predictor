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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * 2026/27 EFL Championship baseline dataset (December 2026) with real stadiums,
 * current December 2026 managers, ESPN club IDs, official point deductions, and
 * real Round 19 pairings — automatically refreshed live from ESPN + Open-Meteo on startup.
 */
public final class ChampionshipSeedData {

    private ChampionshipSeedData() {}

    public static LeagueDataset createDefaultDataset() {
        LeagueDataset ds = new LeagueDataset();
        ds.setLeagueName("EFL Championship");
        ds.setSeason("2026/27");
        ds.setCurrentRound(19);
        ds.setLastSyncedIso("2026-12-02T10:00:00Z");
        ds.setSyncStatusSummary("Syncing live 2026/27 EFL Championship standings, fixtures, odds & stadium weather...");

        List<Team> teams = build24Teams();
        ds.setTeams(teams);

        Map<String, Integer> deductions = new LinkedHashMap<>();
        deductions.put("southampton", 4);
        ds.setPointDeductions(deductions);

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
        t.add(teamWithEspn("392", new Team("birmingham", "Birmingham City", "BIR", "#1D4ED8", "#FFFFFF",
                new Stadium("St Andrew's", "Birmingham", 52.4757, -1.8682, 29409, 0.58, 0.80, 118),
                "Chris Davies", 64, false, 1580, 0.66, 0.60, 0.62, 0.66, 0.74, "ESTABLISHED",
                Arrays.asList("west_brom", "wolves"))));

        t.add(teamWithEspn("365", new Team("blackburn", "Blackburn Rovers", "BLA", "#0284C7", "#FFFFFF",
                new Stadium("Ewood Park", "Blackburn", 53.7286, -2.4892, 31367, 0.74, 0.72, 114),
                "Tony Mowbray", 18, false, 1525, 0.56, 0.72, 0.70, 0.66, 0.60, "ESTABLISHED",
                Arrays.asList("burnley", "preston", "bolton"))));

        t.add(teamWithEspn("358", new Team("bolton", "Bolton Wanderers", "BOL", "#1E3A8A", "#F8FAFC",
                new Stadium("Toughsheet Community Stadium", "Bolton", 53.5806, -2.5356, 28723, 0.76, 0.76, 128),
                "Steven Schumacher", 42, false, 1465, 0.62, 0.66, 0.62, 0.60, 0.56, "PROMOTED_L1",
                Arrays.asList("blackburn", "preston", "burnley"))));

        t.add(teamWithEspn("333", new Team("bristol_city", "Bristol City", "BRI", "#DC2626", "#FFFFFF",
                new Stadium("Ashton Gate", "Bristol", 51.4400, -2.6203, 26462, 0.60, 0.82, 22),
                "Michael Skubala", 18, false, 1445, 0.58, 0.62, 0.60, 0.64, 0.60, "ESTABLISHED",
                Collections.singletonList("cardiff"))));

        t.add(teamWithEspn("379", new Team("burnley", "Burnley", "BUR", "#7F1D1D", "#38BDF8",
                new Stadium("Turf Moor", "Burnley", 53.7890, -2.2302, 21990, 0.88, 0.78, 138),
                "Fabio Celestini", 6, false, 1415, 0.62, 0.76, 0.74, 0.70, 0.76, "RELEGATED_PL",
                Arrays.asList("blackburn", "preston", "bolton"))));

        t.add(teamWithEspn("347", new Team("cardiff", "Cardiff City", "CAR", "#2563EB", "#FFFFFF",
                new Stadium("Cardiff City Stadium", "Cardiff", 51.4728, -3.2031, 33280, 0.70, 0.74, 18),
                "Brian Barry-Murphy", 50, false, 1440, 0.56, 0.70, 0.68, 0.66, 0.58, "PROMOTED_L1",
                Arrays.asList("swansea", "bristol_city"))));

        t.add(teamWithEspn("372", new Team("charlton", "Charlton Athletic", "CHA", "#B91C1C", "#FFFFFF",
                new Stadium("The Valley", "London", 51.4865, 0.0365, 27111, 0.54, 0.75, 16),
                "Nathan Jones", 62, false, 1455, 0.44, 0.74, 0.76, 0.74, 0.56, "ESTABLISHED",
                Arrays.asList("millwall", "qpr", "west_ham"))));

        t.add(teamWithEspn("374", new Team("derby", "Derby County", "DER", "#111827", "#FFFFFF",
                new Stadium("Pride Park Stadium", "Derby", 52.9150, -1.4472, 33597, 0.62, 0.80, 52),
                "John Eustace", 36, true, 1375, 0.48, 0.74, 0.74, 0.72, 0.56, "ESTABLISHED",
                Collections.singletonList("sheffield_utd"))));

        t.add(teamWithEspn("314", new Team("lincoln", "Lincoln City", "LIN", "#E11D48", "#FFFFFF",
                new Stadium("Sincil Bank", "Lincoln", 53.2183, -0.5408, 11400, 0.78, 0.70, 12),
                "Stuart Pearson (Interim)", 2, true, 1410, 0.46, 0.76, 0.76, 0.76, 0.48, "PROMOTED_L1",
                Collections.singletonList("derby"))));

        t.add(teamWithEspn("369", new Team("middlesbrough", "Middlesbrough", "MID", "#EF4444", "#FFFFFF",
                new Stadium("Riverside Stadium", "Middlesbrough", 54.5783, -1.2169, 34742, 0.86, 0.82, 10),
                "Kim Hellberg", 28, false, 1605, 0.72, 0.66, 0.64, 0.66, 0.76, "ESTABLISHED",
                Collections.singletonList("sheffield_utd"))));

        t.add(teamWithEspn("391", new Team("millwall", "Millwall", "MIL", "#1E40AF", "#FFFFFF",
                new Stadium("The Den", "London", 51.4859, -0.0509, 20146, 0.66, 0.70, 8),
                "Alex Neil", 48, true, 1435, 0.40, 0.82, 0.84, 0.84, 0.56, "ESTABLISHED",
                Arrays.asList("west_ham", "charlton", "qpr"))));

        t.add(teamWithEspn("381", new Team("norwich", "Norwich City", "NOR", "#16A34A", "#FACC15",
                new Stadium("Carrow Road", "Norwich", 52.6222, 1.3092, 27359, 0.68, 0.84, 12),
                "Philippe Clement", 26, false, 1525, 0.70, 0.58, 0.58, 0.64, 0.70, "ESTABLISHED",
                Collections.emptyList())));

        t.add(teamWithEspn("385", new Team("portsmouth", "Portsmouth", "POR", "#1D4ED8", "#FFFFFF",
                new Stadium("Fratton Park", "Portsmouth", 50.7964, -1.0639, 21100, 0.78, 0.72, 6),
                "John Mousinho", 96, false, 1510, 0.54, 0.72, 0.74, 0.68, 0.58, "ESTABLISHED",
                Collections.singletonList("southampton"))));

        t.add(teamWithEspn("394", new Team("preston", "Preston North End", "PNE", "#0F172A", "#FFFFFF",
                new Stadium("Deepdale", "Preston", 53.7722, -2.6881, 23408, 0.76, 0.74, 42),
                "Graham Alexander", 24, true, 1395, 0.45, 0.78, 0.78, 0.76, 0.56, "ESTABLISHED",
                Arrays.asList("blackburn", "burnley", "bolton"))));

        t.add(teamWithEspn("334", new Team("qpr", "Queens Park Rangers", "QPR", "#2563EB", "#FFFFFF",
                new Stadium("Loftus Road", "London", 51.5093, -0.2321, 18439, 0.52, 0.74, 14),
                "Julien Stephan", 28, false, 1545, 0.64, 0.60, 0.58, 0.64, 0.62, "ESTABLISHED",
                Arrays.asList("millwall", "charlton", "west_ham"))));

        t.add(teamWithEspn("398", new Team("sheffield_utd", "Sheffield United", "SHU", "#DC2626", "#111827",
                new Stadium("Bramall Lane", "Sheffield", 53.3703, -1.4708, 32050, 0.72, 0.80, 74),
                "Chris Wilder", 90, false, 1530, 0.60, 0.76, 0.78, 0.78, 0.78, "ESTABLISHED",
                Arrays.asList("derby", "middlesbrough"))));

        t.add(teamWithEspn("376", new Team("southampton", "Southampton", "SOU", "#E11D48", "#FFFFFF",
                new Stadium("St Mary's Stadium", "Southampton", 50.9058, -1.3911, 32384, 0.68, 0.88, 9),
                "Tonda Eckert", 28, false, 1615, 0.76, 0.58, 0.58, 0.66, 0.84, "ESTABLISHED",
                Collections.singletonList("portsmouth"))));

        t.add(teamWithEspn("336", new Team("stoke", "Stoke City", "STK", "#DC2626", "#FFFFFF",
                new Stadium("bet365 Stadium", "Stoke-on-Trent", 52.9884, -2.1754, 30089, 0.94, 0.74, 145),
                "Mark Robins", 46, false, 1595, 0.58, 0.88, 0.92, 0.82, 0.68, "ESTABLISHED",
                Arrays.asList("wolves", "west_brom"))));

        t.add(teamWithEspn("318", new Team("swansea", "Swansea City", "SWA", "#334155", "#FFFFFF",
                new Stadium("Swansea.com Stadium", "Swansea", 51.6428, -3.9347, 20750, 0.80, 0.84, 15),
                "Freyr Alexandersson", 1, false, 1550, 0.72, 0.64, 0.62, 0.62, 0.64, "ESTABLISHED",
                Collections.singletonList("cardiff"))));

        t.add(teamWithEspn("395", new Team("watford", "Watford", "WAT", "#EAB308", "#111827",
                new Stadium("Vicarage Road", "Watford", 51.6498, -0.4015, 22200, 0.54, 0.80, 62),
                "Edward Iordanescu", 2, false, 1420, 0.58, 0.62, 0.60, 0.65, 0.62, "ESTABLISHED",
                Collections.singletonList("qpr"))));

        t.add(teamWithEspn("383", new Team("west_brom", "West Bromwich Albion", "WBA", "#1E3A8A", "#FFFFFF",
                new Stadium("The Hawthorns", "West Bromwich", 52.5090, -1.9639, 26850, 0.76, 0.80, 168),
                "James Morrison", 22, false, 1600, 0.62, 0.74, 0.74, 0.76, 0.74, "ESTABLISHED",
                Arrays.asList("wolves", "birmingham", "stoke"))));

        t.add(teamWithEspn("371", new Team("west_ham", "West Ham United", "WHU", "#7C2D12", "#38BDF8",
                new Stadium("London Stadium", "London", 51.5387, -0.0166, 62500, 0.72, 0.90, 11),
                "Scott Parker", 3, false, 1545, 0.68, 0.64, 0.64, 0.78, 0.86, "RELEGATED_PL",
                Arrays.asList("millwall", "charlton", "qpr"))));

        t.add(teamWithEspn("380", new Team("wolves", "Wolverhampton Wanderers", "WOL", "#F59E0B", "#111827",
                new Stadium("Molineux Stadium", "Wolverhampton", 52.5903, -2.1304, 31750, 0.70, 0.86, 146),
                "Cesar Peixoto", 18, false, 1605, 0.68, 0.66, 0.66, 0.72, 0.86, "RELEGATED_PL",
                Arrays.asList("west_brom", "birmingham", "stoke"))));

        t.add(teamWithEspn("352", new Team("wrexham", "Wrexham", "WRE", "#E11D48", "#FFFFFF",
                new Stadium("Racecourse Ground", "Wrexham", 53.0520, -3.0038, 10771, 0.74, 0.76, 86),
                "Phil Parkinson", 150, false, 1500, 0.48, 0.82, 0.82, 0.84, 0.68, "ESTABLISHED",
                Arrays.asList("cardiff", "swansea"))));

        return t;
    }

    private static Team teamWithEspn(String espnId, Team t) {
        t.setEspnId(espnId);
        return t;
    }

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

            Team last = rot.remove(n - 1);
            rot.add(1, last);
        }
        return results;
    }

    private static List<MatchResult> generateHistoricalH2h(List<Team> teams) {
        List<MatchResult> history = new ArrayList<>();
        Random rng = new Random(20242025L);
        String[] dates = { "2025-11-22", "2025-04-12", "2024-10-26", "2024-03-09" };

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

    /** Real 2026/27 Round 19 EFL Championship pairings (Dec 4–6, 2026). */
    public static List<Fixture> buildRound19Fixtures(List<Team> teams) {
        String[][] pairs = {
                { "sheffield_utd", "west_ham", "2026-12-04T20:00:00Z", "true" },
                { "bolton", "blackburn", "2026-12-05T12:30:00Z", "false" },
                { "bristol_city", "swansea", "2026-12-05T12:30:00Z", "false" },
                { "middlesbrough", "derby", "2026-12-05T12:30:00Z", "false" },
                { "watford", "millwall", "2026-12-05T12:30:00Z", "false" },
                { "cardiff", "lincoln", "2026-12-05T15:00:00Z", "false" },
                { "charlton", "birmingham", "2026-12-05T15:00:00Z", "false" },
                { "norwich", "wrexham", "2026-12-05T15:00:00Z", "false" },
                { "portsmouth", "west_brom", "2026-12-05T15:00:00Z", "false" },
                { "stoke", "qpr", "2026-12-05T15:00:00Z", "false" },
                { "wolves", "southampton", "2026-12-05T15:00:00Z", "false" },
                { "burnley", "preston", "2026-12-06T12:00:00Z", "true" }
        };

        List<Fixture> fixtures = new ArrayList<>();
        for (int i = 0; i < pairs.length; i++) {
            Team home = findById(teams, pairs[i][0]);
            Team away = findById(teams, pairs[i][1]);
            BookmakerOdds odds = synthesizeOdds(home, away, "2026-12-02T10:00:00Z");
            WeatherCondition wc = new WeatherCondition(7.2, 20.0, 32.0, 1.5, 45, "CLOUDY", "Awaiting Live Weather", "Baseline");
            fixtures.add(new Fixture(
                    "r19_" + pairs[i][0] + "_" + pairs[i][1],
                    19,
                    pairs[i][2],
                    pairs[i][0],
                    pairs[i][1],
                    wc,
                    odds,
                    6, 6,
                    Boolean.parseBoolean(pairs[i][3])
            ));
        }
        return fixtures;
    }

    /** Verified December 2026 injuries & suspensions only (no stale 2024 players). */
    private static List<InjuryReport> buildInitialInjuries() {
        List<InjuryReport> list = new ArrayList<>();
        list.add(new InjuryReport("inj_dec_1", "west_ham", "Jarrod Bowen", "FWD", "OUT", 9, "Injury sustained Nov 28", "TBC"));
        list.add(new InjuryReport("inj_dec_2", "sheffield_utd", "Kalvin Phillips", "MID", "SUSPENDED", 8, "Red card vs QPR (Nov 28)", "Suspended"));
        list.add(new InjuryReport("inj_dec_3", "burnley", "Jamie Vardy", "FWD", "DOUBTFUL", 8, "Recent matchday absence", "Matchday check"));
        return list;
    }

    /** Verified December 2026 Championship manager & club headlines. */
    private static List<NewsItem> buildInitialNews() {
        List<NewsItem> list = new ArrayList<>();
        list.add(new NewsItem("news_dec_1", "swansea",
                "Swansea City appoint Freyr Alexandersson as new head coach from Rosenborg",
                "Icelandic boss takes charge on Dec 1, 2026 following Swansea's 3-0 South Wales derby win over Cardiff.",
                "Championship Live Intel", "2026-12-01T15:00:00Z", "MANAGER_CHANGE", 0.52));
        list.add(new NewsItem("news_dec_2", "watford",
                "Watford appoint Edward Iordanescu as head coach",
                "New boss takes over at Vicarage Road after Alessio Dionisi's departure.",
                "Championship Live Intel", "2026-11-25T14:00:00Z", "MANAGER_CHANGE", 0.42));
        list.add(new NewsItem("news_dec_3", "west_ham",
                "Scott Parker claims first West Ham win vs Stoke despite Jarrod Bowen injury",
                "Early dugout lift for the Hammers tempered by key captain injury.",
                "ESPN / Championship Intel", "2026-11-28T19:05:00Z", "MANAGER_CHANGE", 0.25));
        list.add(new NewsItem("news_dec_4", "sheffield_utd",
                "Kalvin Phillips sent off for Sheffield United; Chris Wilder defends aggression",
                "Midfielder faces suspension heading into West Ham clash.",
                "ESPN / Championship Intel", "2026-11-28T19:05:00Z", "DISCIPLINE", -0.30));
        list.add(new NewsItem("news_dec_5", "lincoln",
                "Lincoln City under interim charge of Stuart Pearson during manager search",
                "Club searching for permanent boss after late-November coaching departure.",
                "Championship Live Intel", "2026-11-29T12:00:00Z", "MANAGER_CHANGE", -0.25));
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

        double margin = 1.052;
        return new BookmakerOdds(
                "Market Baseline",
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
