package com.championship.predictor.core.data;

import com.championship.predictor.core.model.BookmakerOdds;
import com.championship.predictor.core.model.MatchResult;
import com.championship.predictor.core.model.Team;
import com.championship.predictor.core.util.TeamNameMatcher;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Fetches free zero-key EFL Championship results, match stats, and Bet365/Market Avg odds
 * directly from football-data.co.uk (E1.csv).
 */
public class FootballDataCsvFetcher {

    public List<MatchResult> fetchSeasonCsv(String seasonCode, String seasonLabel, List<Team> teams) {
        List<MatchResult> out = new ArrayList<>();
        try {
            String url = "https://www.football-data.co.uk/mmz4281/" + seasonCode + "/E1.csv";
            String csv = HttpHelper.get(url, null);
            if (csv == null || csv.isEmpty()) return out;

            String[] lines = csv.split("\\r?\\n");
            if (lines.length < 2) return out;

            String[] headers = lines[0].replace("\uFEFF", "").split(",");
            Map<String, Integer> idx = new HashMap<>();
            for (int i = 0; i < headers.length; i++) {
                idx.put(headers[i].trim(), i);
            }

            int matchNum = 0;
            for (int r = 1; r < lines.length; r++) {
                String line = lines[r].trim();
                if (line.isEmpty()) continue;
                String[] cols = line.split(",", -1);
                String homeRaw = col(cols, idx, "HomeTeam");
                String awayRaw = col(cols, idx, "AwayTeam");
                String fthg = col(cols, idx, "FTHG");
                String ftag = col(cols, idx, "FTAG");
                if (homeRaw.isEmpty() || awayRaw.isEmpty() || fthg.isEmpty() || ftag.isEmpty()) continue;

                String homeId = TeamNameMatcher.matchTeamId(homeRaw, teams);
                String awayId = TeamNameMatcher.matchTeamId(awayRaw, teams);
                if (homeId == null || awayId == null) continue;

                matchNum++;
                String dateIso = parseUkDateToIso(col(cols, idx, "Date"));
                int hg = parseInt(fthg, 0);
                int ag = parseInt(ftag, 0);
                int hs = parseInt(col(cols, idx, "HS"), hg + 8);
                int as = parseInt(col(cols, idx, "AS"), ag + 7);
                int hst = parseInt(col(cols, idx, "HST"), hg + 3);
                int ast = parseInt(col(cols, idx, "AST"), ag + 2);
                int hc = parseInt(col(cols, idx, "HC"), 5);
                int ac = parseInt(col(cols, idx, "AC"), 4);
                int hy = parseInt(col(cols, idx, "HY"), 2);
                int ay = parseInt(col(cols, idx, "AY"), 2);
                int hr = parseInt(col(cols, idx, "HR"), 0);
                int ar = parseInt(col(cols, idx, "AR"), 0);

                double b365h = parseDouble(col(cols, idx, "B365H"), parseDouble(col(cols, idx, "AvgH"), 0.0));
                double b365d = parseDouble(col(cols, idx, "B365D"), parseDouble(col(cols, idx, "AvgD"), 0.0));
                double b365a = parseDouble(col(cols, idx, "B365A"), parseDouble(col(cols, idx, "AvgA"), 0.0));
                BookmakerOdds odds = (b365h > 1.01 && b365d > 1.01 && b365a > 1.01)
                        ? new BookmakerOdds("Bet365", b365h, b365d, b365a, dateIso)
                        : null;

                int approxRound = Math.max(1, (matchNum - 1) / 12 + 1);
                out.add(new MatchResult(
                        dateIso, seasonLabel, approxRound,
                        homeId, awayId, hg, ag, hs, as, hst, ast,
                        hc, ac, hy, ay, hr, ar, "DRY", odds
                ));
            }
        } catch (Exception ignored) {
            // Graceful fallback handled by LiveDataSyncService
        }
        return out;
    }

    private String col(String[] cols, Map<String, Integer> idx, String name) {
        Integer i = idx.get(name);
        if (i == null || i < 0 || i >= cols.length) return "";
        return cols[i].trim();
    }

    private int parseInt(String s, int def) {
        try { return Integer.parseInt(s.trim()); } catch (Exception e) { return def; }
    }

    private double parseDouble(String s, double def) {
        try { return Double.parseDouble(s.trim()); } catch (Exception e) { return def; }
    }

    private String parseUkDateToIso(String ukDate) {
        if (ukDate == null || ukDate.isEmpty()) return "2026-10-01";
        String[] parts = ukDate.split("/");
        if (parts.length == 3) {
            String d = parts[0].length() == 1 ? "0" + parts[0] : parts[0];
            String m = parts[1].length() == 1 ? "0" + parts[1] : parts[1];
            String y = parts[2].length() == 2 ? "20" + parts[2] : parts[2];
            return y + "-" + m + "-" + d;
        }
        return ukDate;
    }
}
