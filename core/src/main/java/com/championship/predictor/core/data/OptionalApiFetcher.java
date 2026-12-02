package com.championship.predictor.core.data;

import com.championship.predictor.core.model.BookmakerOdds;
import com.championship.predictor.core.model.Fixture;
import com.championship.predictor.core.model.Team;
import com.championship.predictor.core.util.TeamNameMatcher;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Optional enhanced live fetchers activated only if the user enters free API keys in Settings:
 * - football-data.org v4 (ELC Championship official fixtures)
 * - The Odds API v4 (soccer_efl_champ live UK bookmaker odds)
 */
public class OptionalApiFetcher {

    public List<Fixture> fetchUpcomingFixturesFromFootballDataOrg(String apiKey, List<Team> teams) {
        List<Fixture> fixtures = new ArrayList<>();
        if (apiKey == null || apiKey.trim().isEmpty()) return fixtures;
        try {
            Map<String, String> headers = new HashMap<>();
            headers.put("X-Auth-Token", apiKey.trim());
            String json = HttpHelper.get("https://api.football-data.org/v4/competitions/ELC/matches?status=SCHEDULED", headers);
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            JsonArray matches = root.getAsJsonArray("matches");
            if (matches == null || matches.size() == 0) return fixtures;

            int targetMatchday = -1;
            for (JsonElement el : matches) {
                JsonObject m = el.getAsJsonObject();
                int md = m.has("matchday") && !m.get("matchday").isJsonNull() ? m.get("matchday").getAsInt() : 0;
                if (targetMatchday < 0 && md > 0) targetMatchday = md;
                if (targetMatchday > 0 && md != targetMatchday) continue;

                String hName = m.getAsJsonObject("homeTeam").get("name").getAsString();
                String aName = m.getAsJsonObject("awayTeam").get("name").getAsString();
                String homeId = TeamNameMatcher.matchTeamId(hName, teams);
                String awayId = TeamNameMatcher.matchTeamId(aName, teams);
                if (homeId == null || awayId == null) continue;

                String utcDate = m.has("utcDate") ? m.get("utcDate").getAsString() : Instant.now().toString();
                boolean evening = utcDate.contains("T18:") || utcDate.contains("T19:") || utcDate.contains("T20:");
                fixtures.add(new Fixture(
                        "fd_" + m.get("id").getAsString(),
                        md > 0 ? md : 19,
                        utcDate,
                        homeId,
                        awayId,
                        null,
                        null,
                        5, 5,
                        evening
                ));
                if (fixtures.size() >= 12) break;
            }
        } catch (Exception ignored) {}
        return fixtures;
    }

    /** Returns map keyed by "homeId|awayId" -> live BookmakerOdds from The Odds API. */
    public Map<String, BookmakerOdds> fetchLiveOddsFromTheOddsApi(String apiKey, List<Team> teams) {
        Map<String, BookmakerOdds> map = new HashMap<>();
        if (apiKey == null || apiKey.trim().isEmpty()) return map;
        try {
            String url = "https://api.the-odds-api.com/v4/sports/soccer_efl_champ/odds/?apiKey="
                    + apiKey.trim() + "&regions=uk&markets=h2h&oddsFormat=decimal";
            String json = HttpHelper.get(url, null);
            JsonArray arr = JsonParser.parseString(json).getAsJsonArray();
            for (JsonElement el : arr) {
                JsonObject ev = el.getAsJsonObject();
                String homeName = ev.get("home_team").getAsString();
                String awayName = ev.get("away_team").getAsString();
                String homeId = TeamNameMatcher.matchTeamId(homeName, teams);
                String awayId = TeamNameMatcher.matchTeamId(awayName, teams);
                if (homeId == null || awayId == null) continue;

                JsonArray bookmakers = ev.getAsJsonArray("bookmakers");
                if (bookmakers == null || bookmakers.size() == 0) continue;

                double sumH = 0, sumD = 0, sumA = 0;
                int count = 0;
                String firstBookie = "UK Bookies Avg";

                for (JsonElement bEl : bookmakers) {
                    JsonObject b = bEl.getAsJsonObject();
                    if (count == 0 && b.has("title")) firstBookie = b.get("title").getAsString();
                    JsonArray markets = b.getAsJsonArray("markets");
                    if (markets == null || markets.size() == 0) continue;
                    JsonArray outcomes = markets.get(0).getAsJsonObject().getAsJsonArray("outcomes");
                    double oh = 0, od = 0, oa = 0;
                    for (JsonElement oEl : outcomes) {
                        JsonObject o = oEl.getAsJsonObject();
                        String nm = o.get("name").getAsString();
                        double price = o.get("price").getAsDouble();
                        if (nm.equalsIgnoreCase("Draw")) od = price;
                        else if (nm.equalsIgnoreCase(homeName)) oh = price;
                        else if (nm.equalsIgnoreCase(awayName)) oa = price;
                    }
                    if (oh > 1.01 && od > 1.01 && oa > 1.01) {
                        sumH += oh;
                        sumD += od;
                        sumA += oa;
                        count++;
                    }
                }
                if (count > 0) {
                    String label = count > 1 ? "UK Market Avg (" + count + " bookies)" : firstBookie;
                    map.put(homeId + "|" + awayId, new BookmakerOdds(
                            label,
                            Math.round((sumH / count) * 100.0) / 100.0,
                            Math.round((sumD / count) * 100.0) / 100.0,
                            Math.round((sumA / count) * 100.0) / 100.0,
                            Instant.now().toString()
                    ));
                }
            }
        } catch (Exception ignored) {}
        return map;
    }
}
