package com.championship.predictor.core.data;

import com.championship.predictor.core.model.NewsItem;
import com.championship.predictor.core.model.Team;
import com.championship.predictor.core.util.TeamNameMatcher;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Fetches free zero-key BBC Sport & Sky Sports Championship RSS feeds,
 * links stories to Championship clubs, and classifies manager changes, injuries & morale shifts.
 */
public class RssNewsFetcher {
    private static final String[] FEEDS = {
            "https://feeds.bbci.co.uk/sport/football/championship/rss.xml",
            "https://www.skysports.com/rss/12040"
    };

    public List<NewsItem> fetchLatestChampionshipNews(List<Team> teams) {
        Map<String, NewsItem> deduped = new LinkedHashMap<>();
        for (String feedUrl : FEEDS) {
            try {
                String xml = HttpHelper.get(feedUrl, null);
                if (xml == null || xml.isEmpty()) continue;
                String sourceLabel = feedUrl.contains("bbci") ? "BBC Sport RSS" : "Sky Sports RSS";
                parseFeed(xml, sourceLabel, teams, deduped);
            } catch (Exception ignored) {
                // Continue trying remaining feeds
            }
        }
        return new ArrayList<>(deduped.values());
    }

    private void parseFeed(String xml, String sourceLabel, List<Team> teams, Map<String, NewsItem> out) throws Exception {
        DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
        try {
            dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        } catch (Exception ignored) {}
        DocumentBuilder builder = dbf.newDocumentBuilder();
        Document doc = builder.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));

        NodeList items = doc.getElementsByTagName("item");
        int max = Math.min(35, items.getLength());
        for (int i = 0; i < max; i++) {
            Element el = (Element) items.item(i);
            String title = childText(el, "title");
            String desc = childText(el, "description");
            String pub = childText(el, "pubDate");
            if (title.isEmpty()) continue;

            String combined = title + " " + desc;
            String teamId = TeamNameMatcher.detectTeamInText(combined, teams);
            if (teamId == null) continue;

            String category = classifyCategory(combined);
            double sentiment = estimateSentiment(combined, category);
            String key = teamId + "|" + title.toLowerCase(Locale.UK);
            if (!out.containsKey(key)) {
                out.put(key, new NewsItem(
                        "rss_" + Math.abs(key.hashCode()),
                        teamId,
                        title,
                        desc.length() > 180 ? desc.substring(0, 177) + "..." : desc,
                        sourceLabel,
                        pub.isEmpty() ? Instant.now().toString() : pub,
                        category,
                        sentiment
                ));
            }
        }
    }

    private String childText(Element parent, String tag) {
        NodeList list = parent.getElementsByTagName(tag);
        if (list.getLength() == 0) return "";
        String txt = list.item(0).getTextContent();
        return txt == null ? "" : txt.replaceAll("<[^>]+>", "").trim();
    }

    private String classifyCategory(String text) {
        String lower = text.toLowerCase(Locale.UK);
        if (containsAny(lower, "sack", "sacked", "appoint", "appointed", "new manager", "new boss", "head coach", "caretaker", "interim", "departs")) {
            return "MANAGER_CHANGE";
        }
        if (containsAny(lower, "injury", "injured", "ruled out", "hamstring", "knee", "ankle", "surgery", "sidelined", "suspended", "red card", "ban")) {
            return "INJURY";
        }
        if (containsAny(lower, "takeover", "owner", "investment", "administration", "points deduction", "embargo", "psr")) {
            return "TAKEOVER";
        }
        if (containsAny(lower, "fine", "charged", "discipline", "bust-up", "unrest")) {
            return "DISCIPLINE";
        }
        return "MORALE";
    }

    private double estimateSentiment(String text, String category) {
        String lower = text.toLowerCase(Locale.UK);
        if ("MANAGER_CHANGE".equals(category)) {
            if (containsAny(lower, "appoint", "appointed", "new boss", "unveiled")) return 0.42;
            if (containsAny(lower, "sack", "sacked", "part ways", "pressure", "turmoil")) return -0.35;
        }
        if ("INJURY".equals(category)) {
            if (containsAny(lower, "returns", "fit", "boost", "back in training")) return 0.30;
            return -0.32;
        }
        if ("TAKEOVER".equals(category)) {
            if (containsAny(lower, "deduction", "administration", "embargo", "crisis")) return -0.65;
            return 0.38;
        }
        if (containsAny(lower, "boost", "unbeaten", "thrash", "momentum", "confident", "signs", "deal")) {
            return 0.25;
        }
        if (containsAny(lower, "crisis", "slump", "pressure", "blow", "frustrated", "concern")) {
            return -0.25;
        }
        return 0.05;
    }

    private boolean containsAny(String haystack, String... needles) {
        for (String n : needles) {
            if (haystack.contains(n)) return true;
        }
        return false;
    }
}
