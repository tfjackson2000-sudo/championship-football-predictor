package com.championship.predictor.core.engine;

import com.championship.predictor.core.model.FactorBreakdown;
import com.championship.predictor.core.model.MatchResult;
import com.championship.predictor.core.model.Stadium;
import com.championship.predictor.core.model.Team;
import com.championship.predictor.core.model.WeatherCondition;

import java.util.List;
import java.util.Locale;

/**
 * Evaluates how weather (rain, wind gusts, cold) interacts with stadium exposure,
 * pitch surface, historical team performance in wet/windy matches, and tactical style.
 */
public class WeatherImpactAnalyzer {

    public static class WeatherAnalysis {
        public final FactorBreakdown breakdown;
        /** Multiplier applied to total match tempo / expected goals (e.g. 0.88 in storm). */
        public final double totalGoalsMultiplier;

        public WeatherAnalysis(FactorBreakdown breakdown, double totalGoalsMultiplier) {
            this.breakdown = breakdown;
            this.totalGoalsMultiplier = totalGoalsMultiplier;
        }
    }

    public WeatherAnalysis analyze(Team home, Team away, WeatherCondition weather,
                                   List<MatchResult> seasonResults, double weight) {
        return analyze(home, away, weather, seasonResults, weight, true);
    }

    public WeatherAnalysis analyze(Team home, Team away, WeatherCondition weather,
                                   List<MatchResult> seasonResults, double weight, boolean useMiles) {
        if (weather == null) {
            return new WeatherAnalysis(
                    new FactorBreakdown("Weather & Pitch Conditions", "WEATHER", 0.0, weight, 0.0,
                            "No forecast available; neutral weather baseline assumed."),
                    1.0
            );
        }

        Stadium stadium = home.getStadium();
        double exposure = stadium != null ? stadium.getWeatherExposure() : 0.5;
        double pitchQuality = stadium != null ? stadium.getPitchQuality() : 0.7;

        double severity = weather.getSeverityScore();
        // Exposed stadiums amplify wind & driving rain effects
        double effectiveSeverity = Math.min(1.0, severity * (0.72 + 0.50 * exposure));

        // Rain & wind penalize high-possession short-passing teams and reward direct/aerial/set-piece teams
        double homeStyleSuitability = computeTeamWeatherSuitability(home, weather, seasonResults);
        double awayStyleSuitability = computeTeamWeatherSuitability(away, weather, seasonResults);

        // Home familiarity bonus when conditions get treacherous on their own exposed ground
        double homeFamiliarity = effectiveSeverity * exposure * 0.14;
        double rawDelta = (homeStyleSuitability - awayStyleSuitability) * effectiveSeverity + homeFamiliarity;

        // Subtle dry/carpet pitch bonus for higher-possession side when weather is calm
        if (effectiveSeverity < 0.22) {
            double dryEdge = (home.getPossessionStyle() - away.getPossessionStyle()) * pitchQuality * 0.12;
            rawDelta += dryEdge;
        }

        double clampedDelta = Math.max(-1.0, Math.min(1.0, rawDelta));
        double weighted = clampedDelta * weight * 0.28;

        // Heavy rain/wind slightly suppresses fluid scoring, though gusts can create set-piece chaos
        double goalsMult = 1.0 - (effectiveSeverity * 0.13);
        goalsMult = Math.max(0.84, Math.min(1.04, goalsMult));

        StringBuilder exp = new StringBuilder();
        double displayWind = useMiles ? weather.getWindSpeedKmh() * 0.621371 : weather.getWindSpeedKmh();
        String windUnit = useMiles ? "mph" : "km/h";
        exp.append(String.format(Locale.UK, "%s (%.1f°C, wind %.0f %s, rain %.1f mm) at %s. ",
                weather.getSummary() != null ? weather.getSummary() : weather.getConditionCode(),
                weather.getTemperatureC(), displayWind, windUnit, weather.getPrecipitationMm(),
                stadium != null ? stadium.getName() : "stadium"));

        if (effectiveSeverity >= 0.45) {
            if (clampedDelta > 0.08) {
                exp.append(home.getShortName()).append(" handle rough/wet conditions better (exposure ")
                   .append(Math.round(exposure * 100)).append("%) while ")
                   .append(away.getShortName()).append("'s passing rhythm may suffer.");
            } else if (clampedDelta < -0.08) {
                exp.append(away.getShortName()).append("'s physical/direct profile actually suits these harsh conditions better than ")
                   .append(home.getShortName()).append(".");
            } else {
                exp.append("Both sides cope similarly with testing winter weather; tighter scoring expected.");
            }
        } else {
            exp.append("Benign playing surface favors technical execution and normal tempo.");
        }

        FactorBreakdown fb = new FactorBreakdown(
                "Weather & Team Climate Fit",
                "WEATHER",
                clampedDelta,
                weight,
                weighted,
                exp.toString()
        );
        return new WeatherAnalysis(fb, goalsMult);
    }

    private double computeTeamWeatherSuitability(Team team, WeatherCondition weather, List<MatchResult> results) {
        double wetWeight = Math.min(1.0, weather.getPrecipitationMm() / 8.0);
        double windWeight = Math.min(1.0, Math.max(0.0, (weather.getWindSpeedKmh() - 15.0) / 30.0));
        double tacticalScore = 0.45 * team.getWetWeatherAffinity()
                + 0.35 * team.getWindResilience()
                + 0.20 * team.getSetPieceStrength()
                - 0.18 * team.getPossessionStyle() * Math.max(wetWeight, windWeight);

        // Blend with actual recorded PPG in WET / WINDY / COLD matches this season if available
        double histPoints = 0.0;
        int histCount = 0;
        if (results != null) {
            boolean harshForecast = weather.getSeverityScore() >= 0.35;
            for (MatchResult r : results) {
                if (r.getWeatherTag() == null) continue;
                boolean matchHarsh = "WET".equalsIgnoreCase(r.getWeatherTag())
                        || "WINDY".equalsIgnoreCase(r.getWeatherTag())
                        || "COLD".equalsIgnoreCase(r.getWeatherTag());
                if (matchHarsh != harshForecast) continue;

                if (team.getId().equals(r.getHomeTeamId())) {
                    histCount++;
                    histPoints += r.getHomeGoals() > r.getAwayGoals() ? 3 : (r.getHomeGoals() == r.getAwayGoals() ? 1 : 0);
                } else if (team.getId().equals(r.getAwayTeamId())) {
                    histCount++;
                    histPoints += r.getAwayGoals() > r.getHomeGoals() ? 3 : (r.getAwayGoals() == r.getHomeGoals() ? 1 : 0);
                }
            }
        }
        if (histCount >= 2) {
            double histPpgNorm = (histPoints / histCount) / 3.0; // 0.0 .. 1.0
            return 0.65 * tacticalScore + 0.35 * histPpgNorm;
        }
        return tacticalScore;
    }
}
