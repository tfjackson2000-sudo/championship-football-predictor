package com.championship.predictor.core.model;

public class PredictorConfig {
    private String favouriteTeamId = "swansea";

    // 17 Individually Toggleable Deep Intelligence Factors (ON by default)
    private boolean enableEloPower = true;
    private boolean enableRecentForm = true;
    private boolean enableHomeAwaySplits = true;
    private boolean enableHeadToHead = true;
    private boolean enableInjuries = true;
    private boolean enableManagerBounce = true;
    private boolean enableClubNews = true;
    private boolean enableWeatherClimate = true;
    private boolean enableStadiumPitch = true;
    private boolean enableBookmakerOdds = true;
    private boolean enableTravelFatigue = true;
    private boolean enableRestCongestion = true;
    private boolean enableDerbyIntensity = true;
    private boolean enableXgFinishing = true;
    private boolean enableSetPiecesDiscipline = true;
    private boolean enableStakesPressure = true;
    private boolean enableFloodlightQuirks = true;
    private boolean enableSelfLearning = true;

    // Fine-grained weights (0.0 to 2.0)
    private double formWeight = 1.15;
    private double homeAwayWeight = 1.10;
    private double h2hWeight = 0.85;
    private double injuryWeight = 1.10;
    private double managerNewsWeight = 1.00;
    private double weatherWeight = 0.95;
    /** 0.0 (pure model) to 0.65 (heavy market blend). Default 0.25. */
    private double bookmakerBlendWeight = 0.25;
    private double wildcardWeight = 0.80;
    private boolean includeNonRelevantQuirks = true;

    /** Monte Carlo full-season simulation runs (200 to 5000). */
    private int monteCarloRuns = 1500;

    /** Active model profile preset (ADAPTIVE_LEARNER, BALANCED, FORM_MOMENTUM, ELO_POWER, FORTRESS_TRAVEL, WEATHER_GRIT). */
    private String activeModelProfile = "ADAPTIVE_LEARNER";

    /** Display units: true = Miles & mph (UK default), false = km & km/h. */
    private boolean useMiles = true;
    /** Odds display: false = Decimal (2.50), true = UK Fractional (6/4). */
    private boolean useFractionalOdds = false;

    // Optional API keys
    private String footballDataOrgApiKey = "";
    private String theOddsApiKey = "";

    public PredictorConfig() {}

    public PredictorConfig copy() {
        PredictorConfig c = new PredictorConfig();
        c.favouriteTeamId = this.favouriteTeamId;
        c.enableEloPower = this.enableEloPower;
        c.enableRecentForm = this.enableRecentForm;
        c.enableHomeAwaySplits = this.enableHomeAwaySplits;
        c.enableHeadToHead = this.enableHeadToHead;
        c.enableInjuries = this.enableInjuries;
        c.enableManagerBounce = this.enableManagerBounce;
        c.enableClubNews = this.enableClubNews;
        c.enableWeatherClimate = this.enableWeatherClimate;
        c.enableStadiumPitch = this.enableStadiumPitch;
        c.enableBookmakerOdds = this.enableBookmakerOdds;
        c.enableTravelFatigue = this.enableTravelFatigue;
        c.enableRestCongestion = this.enableRestCongestion;
        c.enableDerbyIntensity = this.enableDerbyIntensity;
        c.enableXgFinishing = this.enableXgFinishing;
        c.enableSetPiecesDiscipline = this.enableSetPiecesDiscipline;
        c.enableStakesPressure = this.enableStakesPressure;
        c.enableFloodlightQuirks = this.enableFloodlightQuirks;
        c.enableSelfLearning = this.enableSelfLearning;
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
        c.activeModelProfile = this.activeModelProfile;
        c.useMiles = this.useMiles;
        c.useFractionalOdds = this.useFractionalOdds;
        c.footballDataOrgApiKey = this.footballDataOrgApiKey;
        c.theOddsApiKey = this.theOddsApiKey;
        return c;
    }

    public String getFavouriteTeamId() { return favouriteTeamId; }
    public void setFavouriteTeamId(String favouriteTeamId) { this.favouriteTeamId = favouriteTeamId; }

    public boolean isEnableEloPower() { return enableEloPower; }
    public void setEnableEloPower(boolean v) { this.enableEloPower = v; }

    public boolean isEnableRecentForm() { return enableRecentForm; }
    public void setEnableRecentForm(boolean v) { this.enableRecentForm = v; }

    public boolean isEnableHomeAwaySplits() { return enableHomeAwaySplits; }
    public void setEnableHomeAwaySplits(boolean v) { this.enableHomeAwaySplits = v; }

    public boolean isEnableHeadToHead() { return enableHeadToHead; }
    public void setEnableHeadToHead(boolean v) { this.enableHeadToHead = v; }

    public boolean isEnableInjuries() { return enableInjuries; }
    public void setEnableInjuries(boolean v) { this.enableInjuries = v; }

    public boolean isEnableManagerBounce() { return enableManagerBounce; }
    public void setEnableManagerBounce(boolean v) { this.enableManagerBounce = v; }

    public boolean isEnableClubNews() { return enableClubNews; }
    public void setEnableClubNews(boolean v) { this.enableClubNews = v; }

    public boolean isEnableWeatherClimate() { return enableWeatherClimate; }
    public void setEnableWeatherClimate(boolean v) { this.enableWeatherClimate = v; }

    public boolean isEnableStadiumPitch() { return enableStadiumPitch; }
    public void setEnableStadiumPitch(boolean v) { this.enableStadiumPitch = v; }

    public boolean isEnableBookmakerOdds() { return enableBookmakerOdds; }
    public void setEnableBookmakerOdds(boolean v) { this.enableBookmakerOdds = v; }

    public boolean isEnableTravelFatigue() { return enableTravelFatigue; }
    public void setEnableTravelFatigue(boolean v) { this.enableTravelFatigue = v; }

    public boolean isEnableRestCongestion() { return enableRestCongestion; }
    public void setEnableRestCongestion(boolean v) { this.enableRestCongestion = v; }

    public boolean isEnableDerbyIntensity() { return enableDerbyIntensity; }
    public void setEnableDerbyIntensity(boolean v) { this.enableDerbyIntensity = v; }

    public boolean isEnableXgFinishing() { return enableXgFinishing; }
    public void setEnableXgFinishing(boolean v) { this.enableXgFinishing = v; }

    public boolean isEnableSetPiecesDiscipline() { return enableSetPiecesDiscipline; }
    public void setEnableSetPiecesDiscipline(boolean v) { this.enableSetPiecesDiscipline = v; }

    public boolean isEnableStakesPressure() { return enableStakesPressure; }
    public void setEnableStakesPressure(boolean v) { this.enableStakesPressure = v; }

    public boolean isEnableFloodlightQuirks() { return enableFloodlightQuirks; }
    public void setEnableFloodlightQuirks(boolean v) { this.enableFloodlightQuirks = v; }

    public boolean isEnableSelfLearning() { return enableSelfLearning; }
    public void setEnableSelfLearning(boolean v) { this.enableSelfLearning = v; }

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

    public String getActiveModelProfile() { return activeModelProfile; }
    public void setActiveModelProfile(String activeModelProfile) {
        this.activeModelProfile = (activeModelProfile == null || activeModelProfile.isEmpty()) ? "ADAPTIVE_LEARNER" : activeModelProfile;
    }

    /** Applies one of the 6 competing prediction model philosophies to weights & toggles. */
    public void applyModelProfile(String profileId) {
        String id = profileId == null ? "ADAPTIVE_LEARNER" : profileId;
        this.activeModelProfile = id;
        // Start from clean balanced defaults
        this.enableEloPower = true;
        this.enableRecentForm = true;
        this.enableHomeAwaySplits = true;
        this.enableHeadToHead = true;
        this.enableInjuries = true;
        this.enableManagerBounce = true;
        this.enableClubNews = true;
        this.enableWeatherClimate = true;
        this.enableStadiumPitch = true;
        this.enableBookmakerOdds = true;
        this.enableTravelFatigue = true;
        this.enableRestCongestion = true;
        this.enableDerbyIntensity = true;
        this.enableXgFinishing = true;
        this.enableSetPiecesDiscipline = true;
        this.enableStakesPressure = true;
        this.enableFloodlightQuirks = true;
        this.formWeight = 1.15;
        this.homeAwayWeight = 1.10;
        this.h2hWeight = 0.85;
        this.injuryWeight = 1.10;
        this.managerNewsWeight = 1.00;
        this.weatherWeight = 0.95;
        this.bookmakerBlendWeight = 0.25;
        this.wildcardWeight = 0.80;
        this.enableSelfLearning = true;

        switch (id) {
            case "BALANCED":
                this.enableSelfLearning = false;
                break;
            case "FORM_MOMENTUM":
                this.formWeight = 1.75;
                this.homeAwayWeight = 1.25;
                this.h2hWeight = 0.50;
                this.weatherWeight = 0.70;
                this.wildcardWeight = 0.65;
                this.enableSelfLearning = false;
                break;
            case "ELO_POWER":
                this.formWeight = 0.45;
                this.homeAwayWeight = 0.75;
                this.h2hWeight = 1.20;
                this.weatherWeight = 0.55;
                this.wildcardWeight = 0.40;
                this.enableFloodlightQuirks = false;
                this.enableSelfLearning = false;
                break;
            case "FORTRESS_TRAVEL":
                this.homeAwayWeight = 1.75;
                this.formWeight = 0.90;
                this.weatherWeight = 1.10;
                this.wildcardWeight = 1.45;
                this.enableSelfLearning = false;
                break;
            case "WEATHER_GRIT":
                this.weatherWeight = 1.85;
                this.wildcardWeight = 1.55;
                this.formWeight = 0.85;
                this.homeAwayWeight = 1.00;
                this.bookmakerBlendWeight = 0.15;
                this.enableSelfLearning = false;
                break;
            case "ADAPTIVE_LEARNER":
            default:
                this.activeModelProfile = "ADAPTIVE_LEARNER";
                this.enableSelfLearning = true;
                break;
        }
    }

    public boolean isUseMiles() { return useMiles; }
    public void setUseMiles(boolean useMiles) { this.useMiles = useMiles; }

    public boolean isUseFractionalOdds() { return useFractionalOdds; }
    public void setUseFractionalOdds(boolean useFractionalOdds) { this.useFractionalOdds = useFractionalOdds; }

    public String getFootballDataOrgApiKey() { return footballDataOrgApiKey; }
    public void setFootballDataOrgApiKey(String footballDataOrgApiKey) { this.footballDataOrgApiKey = footballDataOrgApiKey == null ? "" : footballDataOrgApiKey.trim(); }

    public String getTheOddsApiKey() { return theOddsApiKey; }
    public void setTheOddsApiKey(String theOddsApiKey) { this.theOddsApiKey = theOddsApiKey == null ? "" : theOddsApiKey.trim(); }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }
}
