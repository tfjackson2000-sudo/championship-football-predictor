package com.championship.predictor.core.model;

public class FactorBreakdown {
    private String name;
    /** FORM, HOME_AWAY, H2H, INJURIES, MANAGER_NEWS, WEATHER, BOOKMAKER_ODDS, WILDCARD */
    private String category;
    /** Positive favors HOME, negative favors AWAY (-1.0 to +1.0). */
    private double homeAdvantageDelta;
    /** Applied weight in the model. */
    private double weight;
    /** Weighted contribution to log-strength delta. */
    private double weightedContribution;
    private String explanation;

    public FactorBreakdown() {}

    public FactorBreakdown(String name, String category, double homeAdvantageDelta,
                           double weight, double weightedContribution, String explanation) {
        this.name = name;
        this.category = category;
        this.homeAdvantageDelta = homeAdvantageDelta;
        this.weight = weight;
        this.weightedContribution = weightedContribution;
        this.explanation = explanation;
    }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }

    public double getHomeAdvantageDelta() { return homeAdvantageDelta; }
    public void setHomeAdvantageDelta(double homeAdvantageDelta) { this.homeAdvantageDelta = homeAdvantageDelta; }

    public double getWeight() { return weight; }
    public void setWeight(double weight) { this.weight = weight; }

    public double getWeightedContribution() { return weightedContribution; }
    public void setWeightedContribution(double weightedContribution) { this.weightedContribution = weightedContribution; }

    public String getExplanation() { return explanation; }
    public void setExplanation(String explanation) { this.explanation = explanation; }
}
