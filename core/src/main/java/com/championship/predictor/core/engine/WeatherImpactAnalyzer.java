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

    public static class ClubWeatherRecord {
        public final int harshGames;
        public final double harshPpg;
        public final int dryGames;
        public final double dryPpg;

        public ClubWeatherRecord(int harshGames, double harshPpg, int dryGames, double dryPpg) {
            this.harshGames = harshGames;
            this.harshPpg = harshPpg;
            this.dryGames = dryGames;
            this.dryPpg = dryPpg;
        }
    }

    public static boolean isHarshWeatherTag(String tag) {
        if (tag == null) return false;
        String u = tag.toUpperCase(Locale.ROOT);
        return "WET".equals(u) || "WET_WINDY".equals(u) || "WINDY".equals(u)
                || "COLD".equals(u) || "HEAVY_RAIN".equals(u);
    }

    public static ClubWeatherRecord computeClubWeatherRecord(String teamId, List<MatchResult> results) {
        int hGames = 0, dGames = 0;
        double hPts = 0.0, dPts = 0.0;
        if (results != null && teamId != null) {
            for (MatchResult r : results) {
                boolean isHome = teamId.equals(r.getHomeTeamId());
                boolean isAway = teamId.equals(r.getAwayTeamId());
                if (!isHome && !isAway) continue;
                int gf = isHome ? r.getHomeGoals() : r.getAwayGoals();
                int ga = isHome ? r.getAwayGoals() : r.getHomeGoals();
                int pts = gf > ga ? 3 : (gf == ga ? 1 : 0);
                if (isHarshWeatherTag(r.getWeatherTag())) {
                    hGames++;
                    hPts += pts;
                } else {
                    dGames++;
                    dPts += pts;
                }
            }
        }
        return new ClubWeatherRecord(
                hGames, hGames > 0 ? hPts / hGames : 0.0,
                dGames, dGames > 0 ? dPts / dGames : 0.0
        );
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

        ClubWeatherRecord hRec = computeClubWeatherRecord(home.getId(), seasonResults);
        ClubWeatherRecord aRec = computeClubWeatherRecord(away.getId(), seasonResults);
        boolean harshFc = weather.getSeverityScore() >= 0.35;
        if (harshFc && (hRec.harshGames >= 2 || aRec.harshGames >= 2)) {
            exp.append(String.format(Locale.UK, " 2026/27 wet/windy/cold form: %s %.2f PPG (%dg) vs %s %.2f PPG (%dg).",
                    home.getShortName(), hRec.harshPpg, hRec.harshGames,
                    away.getShortName(), aRec.harshPpg, aRec.harshGames));
        } else if (!harshFc && (hRec.dryGames >= 2 || aRec.dryGames >= 2)) {
            exp.append(String.format(Locale.UK, " 2026/27 dry-pitch form: %s %.2f PPG (%dg) vs %s %.2f PPG (%dg).",
                    home.getShortName(), hRec.dryPpg, hRec.dryGames,
                    away.getShortName(), aRec.dryPpg, aRec.dryGames));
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

        // Blend with actual recorded PPG in WET / WET_WINDY / WINDY / COLD vs DRY matches this season
        ClubWeatherRecord rec = computeClubWeatherRecord(team.getId(), results);
        boolean harshForecast = weather.getSeverityScore() >= 0.35;
        int histCount = harshForecast ? rec.harshGames : rec.dryGames;
        if (histCount >= 2) {
            double histPpgNorm = (harshForecast ? rec.harshPpg : rec.dryPpg) / 3.0; // 0.0 .. 1.0
            double empiricalWeight = Math.min(0.45, histCount * 0.09);
            return (1.0 - empiricalWeight) * tacticalScore + empiricalWeight * histPpgNorm;
        }
        return tacticalScore;
    }
}
