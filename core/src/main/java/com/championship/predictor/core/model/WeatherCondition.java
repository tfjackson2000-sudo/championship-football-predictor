package com.championship.predictor.core.model;

public class WeatherCondition {
    private double temperatureC;
    private double windSpeedKmh;
    private double windGustKmh;
    private double precipitationMm;
    private int precipitationProbability;
    /** CLEAR, CLOUDY, RAIN, HEAVY_RAIN, WINDY, STORM, SNOW, FOG */
    private String conditionCode;
    private String summary;
    private String source;

    public WeatherCondition() {}

    public WeatherCondition(double temperatureC, double windSpeedKmh, double windGustKmh,
                            double precipitationMm, int precipitationProbability,
                            String conditionCode, String summary, String source) {
        this.temperatureC = temperatureC;
        this.windSpeedKmh = windSpeedKmh;
        this.windGustKmh = windGustKmh;
        this.precipitationMm = precipitationMm;
        this.precipitationProbability = precipitationProbability;
        this.conditionCode = conditionCode;
        this.summary = summary;
        this.source = source;
    }

    /** Returns 0.0 (benign) to 1.0 (severe wind/rain/cold). */
    public double getSeverityScore() {
        double rainScore = Math.min(1.0, precipitationMm / 12.0);
        double windScore = Math.min(1.0, Math.max(0.0, (windSpeedKmh - 15.0) / 35.0));
        double coldScore = temperatureC < 4.0 ? Math.min(1.0, (4.0 - temperatureC) / 8.0) : 0.0;
        return Math.min(1.0, 0.45 * rainScore + 0.40 * windScore + 0.15 * coldScore);
    }

    public double getTemperatureC() { return temperatureC; }
    public void setTemperatureC(double temperatureC) { this.temperatureC = temperatureC; }

    public double getWindSpeedKmh() { return windSpeedKmh; }
    public void setWindSpeedKmh(double windSpeedKmh) { this.windSpeedKmh = windSpeedKmh; }

    public double getWindGustKmh() { return windGustKmh; }
    public void setWindGustKmh(double windGustKmh) { this.windGustKmh = windGustKmh; }

    public double getPrecipitationMm() { return precipitationMm; }
    public void setPrecipitationMm(double precipitationMm) { this.precipitationMm = precipitationMm; }

    public int getPrecipitationProbability() { return precipitationProbability; }
    public void setPrecipitationProbability(int precipitationProbability) { this.precipitationProbability = precipitationProbability; }

    public String getConditionCode() { return conditionCode; }
    public void setConditionCode(String conditionCode) { this.conditionCode = conditionCode; }

    public String getSummary() { return summary; }
    public void setSummary(String summary) { this.summary = summary; }

    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
}
