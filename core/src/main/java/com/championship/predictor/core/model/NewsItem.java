package com.championship.predictor.core.model;

public class NewsItem {
    private String id;
    private String teamId;
    private String headline;
    private String summary;
    private String source;
    private String publishedIso;
    /** MANAGER_CHANGE, INJURY, TAKEOVER, MORALE, DISCIPLINE, TACTICAL, TRANSFER */
    private String category;
    /** -1.0 (major disruption) to +1.0 (major boost / bounce). */
    private double sentimentImpact;

    public NewsItem() {}

    public NewsItem(String id, String teamId, String headline, String summary, String source,
                    String publishedIso, String category, double sentimentImpact) {
        this.id = id;
        this.teamId = teamId;
        this.headline = headline;
        this.summary = summary;
        this.source = source;
        this.publishedIso = publishedIso;
        this.category = category;
        this.sentimentImpact = sentimentImpact;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getTeamId() { return teamId; }
    public void setTeamId(String teamId) { this.teamId = teamId; }

    public String getHeadline() { return headline; }
    public void setHeadline(String headline) { this.headline = headline; }

    public String getSummary() { return summary; }
    public void setSummary(String summary) { this.summary = summary; }

    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }

    public String getPublishedIso() { return publishedIso; }
    public void setPublishedIso(String publishedIso) { this.publishedIso = publishedIso; }

    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }

    public double getSentimentImpact() { return sentimentImpact; }
    public void setSentimentImpact(double sentimentImpact) { this.sentimentImpact = sentimentImpact; }
}
