package com.championship.predictor.core.model;

public class PredictorConfig {
    private String favouriteTeamId = "birmingham";

    // Tunable factor weights (0.0 to 2.0, default 1.0)
    private double formWeight = 1.15;
    private double homeAwayWeight = 1.10;
    private double h2hWeight = 0.85;
    private double injuryWeight = 1.10;
    private double managerNewsWeight = 1.00;
    private double weatherWeight = 0.95;
    /** 0.0 (pure model, ignore bookies) to 0.65 (heavy market blend). Default 0.25. */
    private double bookmakerBlendWeight = 0.25;
    /** Weight for relevant & non-obvious wildcard factors (travel, rest, derby, quirks). */
    private double wildcardWeight = 0.75;
    private boolean includeNonRelevantQuirks = true;

    /** Monte Carlo full-season simulation runs (200 to 5000). */
    private int monteCarloRuns = 1500;

    // Optional API keys (app works fully without them via zero-key feeds + fallback)
    private String footballDataOrgApiKey = "";
    private String theOddsApiKey = "";

    public PredictorConfig() {}

    public PredictorConfig copy() {
        PredictorConfig c = new PredictorConfig();
        c.favouriteTeamId = this.favouriteTeamId;
        c.formWeight = this.formWeight;
        c.homeAwayWeight = this.homeAwayWeight;
        c.h2hWeight = this.h2hWeight;
        c.injuryWeight = this.injuryWeight;
        c.managerNewsWeight = this.managerNewsWeight;
        c.weatherWeight = this.weatherWeight;
        c.bookmakerBlendWeight = this.bookmakerBlendWeight;
        c.wildcardWeight = this.wildcardWeight;
        c.includeNonRelevantQuirks = this.includeNonRelevantQuirks;
        c.monteCarloRuns = this.monteCarloRuns;
        c.footballDataOrgApiKey = this.footballDataOrgApiKey;
        c.theOddsApiKey = this.theOddsApiKey;
        return c;
    }

    public String getFavouriteTeamId() { return favouriteTeamId; }
    public void setFavouriteTeamId(String favouriteTeamId) { this.favouriteTeamId = favouriteTeamId; }

    public double getFormWeight() { return formWeight; }
    public void setFormWeight(double formWeight) { this.formWeight = clamp(formWeight, 0.0, 2.0); }

    public double getHomeAwayWeight() { return homeAwayWeight; }
    public void setHomeAwayWeight(double homeAwayWeight) { this.homeAwayWeight = clamp(homeAwayWeight, 0.0, 2.0); }

    public double getH2hWeight() { return h2hWeight; }
    public void setH2hWeight(double h2hWeight) { this.h2hWeight = clamp(h2hWeight, 0.0, 2.0); }

    public double getInjuryWeight() { return injuryWeight; }
    public void setInjuryWeight(double injuryWeight) { this.injuryWeight = clamp(injuryWeight, 0.0, 2.0); }

    public double getManagerNewsWeight() { return managerNewsWeight; }
    public void setManagerNewsWeight(double managerNewsWeight) { this.managerNewsWeight = clamp(managerNewsWeight, 0.0, 2.0); }

    public double getWeatherWeight() { return weatherWeight; }
    public void setWeatherWeight(double weatherWeight) { this.weatherWeight = clamp(weatherWeight, 0.0, 2.0); }

    public double getBookmakerBlendWeight() { return bookmakerBlendWeight; }
    public void setBookmakerBlendWeight(double bookmakerBlendWeight) { this.bookmakerBlendWeight = clamp(bookmakerBlendWeight, 0.0, 0.65); }

    public double getWildcardWeight() { return wildcardWeight; }
    public void setWildcardWeight(double wildcardWeight) { this.wildcardWeight = clamp(wildcardWeight, 0.0, 2.0); }

    public boolean isIncludeNonRelevantQuirks() { return includeNonRelevantQuirks; }
    public void setIncludeNonRelevantQuirks(boolean includeNonRelevantQuirks) { this.includeNonRelevantQuirks = includeNonRelevantQuirks; }

    public int getMonteCarloRuns() { return monteCarloRuns; }
    public void setMonteCarloRuns(int monteCarloRuns) { this.monteCarloRuns = Math.max(200, Math.min(5000, monteCarloRuns)); }

    public String getFootballDataOrgApiKey() { return footballDataOrgApiKey; }
    public void setFootballDataOrgApiKey(String footballDataOrgApiKey) { this.footballDataOrgApiKey = footballDataOrgApiKey == null ? "" : footballDataOrgApiKey.trim(); }

    public String getTheOddsApiKey() { return theOddsApiKey; }
    public void setTheOddsApiKey(String theOddsApiKey) { this.theOddsApiKey = theOddsApiKey == null ? "" : theOddsApiKey.trim(); }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }
}
