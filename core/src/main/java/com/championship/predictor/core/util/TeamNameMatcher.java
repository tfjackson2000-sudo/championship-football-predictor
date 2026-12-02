package com.championship.predictor.core.util;

import com.championship.predictor.core.model.Team;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Matches external CSV / RSS / API club strings (e.g. "West Brom", "QPR", "Sheffield Utd",
 * "Wolves", "Middlesboro", "West Ham") to canonical team IDs.
 */
public final class TeamNameMatcher {
    private static final Map<String, String> ALIASES = new HashMap<>();

    static {
        addAliases("birmingham", "birmingham", "birmingham city", "blues", "bcfc");
        addAliases("blackburn", "blackburn", "blackburn rovers", "rovers");
        addAliases("bolton", "bolton", "bolton wanderers", "bwfc", "trotters");
        addAliases("bristol_city", "bristol city", "bristol", "robins");
        addAliases("burnley", "burnley", "burnley fc", "clarets");
        addAliases("cardiff", "cardiff", "cardiff city", "bluebirds");
        addAliases("charlton", "charlton", "charlton athletic", "addicks");
        addAliases("derby", "derby", "derby county", "rams");
        addAliases("lincoln", "lincoln", "lincoln city", "imps");
        addAliases("middlesbrough", "middlesbrough", "middlesboro", "boro");
        addAliases("millwall", "millwall", "millwall fc", "lions");
        addAliases("norwich", "norwich", "norwich city", "canaries");
        addAliases("portsmouth", "portsmouth", "pompey");
        addAliases("preston", "preston", "preston north end", "pne");
        addAliases("qpr", "qpr", "queens park rangers", "queens park", "hoops");
        addAliases("sheffield_utd", "sheffield united", "sheffield utd", "sheff utd", "blades");
        addAliases("southampton", "southampton", "saints");
        addAliases("stoke", "stoke", "stoke city", "potters");
        addAliases("swansea", "swansea", "swansea city", "swans");
        addAliases("watford", "watford", "hornets");
        addAliases("west_brom", "west brom", "west bromwich", "west bromwich albion", "wba", "baggies");
        addAliases("west_ham", "west ham", "west ham united", "west ham utd", "hammers");
        addAliases("wolves", "wolves", "wolverhampton", "wolverhampton wanderers");
        addAliases("wrexham", "wrexham", "wrexham afc", "red dragons");
    }

    private TeamNameMatcher() {}

    private static void addAliases(String canonicalId, String... names) {
        for (String name : names) {
            ALIASES.put(normalize(name), canonicalId);
        }
    }

    public static String normalize(String raw) {
        if (raw == null) return "";
        return raw.toLowerCase(Locale.UK)
                .replace("&", "and")
                .replace("'", "")
                .replace(".", "")
                .replace("-", " ")
                .replaceAll("\\bfc\\b|\\bafc\\b", "")
                .replaceAll("\\s+", " ")
                .trim();
    }

    public static String matchTeamId(String rawName, List<Team> teams) {
        String norm = normalize(rawName);
        if (norm.isEmpty()) return null;
        if (ALIASES.containsKey(norm)) {
            return ALIASES.get(norm);
        }
        for (Team t : teams) {
            String tn = normalize(t.getName());
            if (tn.equals(norm) || tn.contains(norm) || norm.contains(tn)) {
                return t.getId();
            }
        }
        return null;
    }

    public static String detectTeamInText(String headlineOrText, List<Team> teams) {
        String norm = normalize(headlineOrText);
        if (norm.isEmpty()) return null;
        for (Team t : teams) {
            String tn = normalize(t.getName());
            if (norm.contains(tn)) {
                return t.getId();
            }
        }
        for (Map.Entry<String, String> e : ALIASES.entrySet()) {
            if (e.getKey().length() >= 4 && norm.contains(e.getKey())) {
                return e.getValue();
            }
        }
        return null;
    }
}
