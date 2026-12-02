package com.championship.predictor.core.engine;

import com.championship.predictor.core.model.FactorBreakdown;
import com.championship.predictor.core.model.Fixture;
import com.championship.predictor.core.model.Team;
import com.championship.predictor.core.util.GeoUtils;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Locale;

/**
 * Models both secondary relevant Championship edges (away travel distance across England/Wales,
 * fixture congestion/rest days, derby intensity, promoted/relegated momentum, floodlit evening games)
 * AND optional "possibly non-relevant" wildcard quirks (kickoff day superstition, winter grind chaos).
 */
public class WildcardFactorAnalyzer {

    public static class WildcardAnalysis {
        public final FactorBreakdown breakdown;
        public final double travelDistanceKm;
        public final boolean derbyMatch;

        public WildcardAnalysis(FactorBreakdown breakdown, double travelDistanceKm, boolean derbyMatch) {
            this.breakdown = breakdown;
            this.travelDistanceKm = travelDistanceKm;
            this.derbyMatch = derbyMatch;
        }
    }

    public WildcardAnalysis analyze(Team home, Team away, Fixture fixture,
                                    double weight, boolean includeNonRelevantQuirks) {
        double travelKm = 140.0;
        if (home.getStadium() != null && away.getStadium() != null) {
            travelKm = GeoUtils.haversineKm(
                    home.getStadium().getLatitude(), home.getStadium().getLongitude(),
                    away.getStadium().getLatitude(), away.getStadium().getLongitude()
            );
        }

        boolean isDerby = (home.getRivalTeamIds() != null && home.getRivalTeamIds().contains(away.getId()))
                || (away.getRivalTeamIds() != null && away.getRivalTeamIds().contains(home.getId()));

        double delta = 0.0;
        StringBuilder details = new StringBuilder();

        // 1. Travel fatigue for away side on long trips (e.g. Swansea -> Middlesbrough, Portsmouth -> Blackburn)
        if (travelKm > 220.0) {
            double travelEdge = Math.min(0.28, ((travelKm - 220.0) / 250.0) * 0.25);
            delta += travelEdge;
            details.append(String.format(Locale.UK, "Long %.0f km away trip tests %s. ", travelKm, away.getShortName()));
        } else {
            details.append(String.format(Locale.UK, "Short %.0f km journey. ", travelKm));
        }

        // 2. Rest days & Championship fixture congestion
        int restDiff = fixture.getHomeRestDays() - fixture.getAwayRestDays();
        if (restDiff != 0) {
            double restEdge = Math.max(-0.26, Math.min(0.26, restDiff * 0.09));
            delta += restEdge;
            details.append(String.format(Locale.UK, "Rest split: %dd vs %dd. ",
                    fixture.getHomeRestDays(), fixture.getAwayRestDays()));
        }

        // 3. Derby cauldron + crowd capacity atmosphere
        if (isDerby) {
            delta += 0.10; // Slight boost to home roar, though form book partially compresses
            details.append("Rivalry derby intensity elevates crowd & physicality. ");
        }

        // 4. Floodlit / televised evening match boost for passionate home venues
        if (fixture.isTelevisedEvening()) {
            double capBoost = home.getStadium() != null && home.getStadium().getCapacity() >= 25000 ? 0.09 : 0.04;
            delta += capBoost;
            details.append("Under-the-lights evening kickoff lifts home atmosphere. ");
        }

        // 5. Season status psychology (newly promoted fearlessness vs relegated parachute pressure)
        double statusDelta = statusMomentum(home.getSeasonStatus()) - statusMomentum(away.getSeasonStatus());
        delta += statusDelta;

        // 6. Optional "possibly non-relevant" wildcard quirks
        if (includeNonRelevantQuirks) {
            double quirkDelta = computeQuirkFactor(home, away, fixture);
            delta += quirkDelta;
            String dayLabel = extractDayName(fixture.getKickoffIso());
            details.append(String.format(Locale.UK, "Wildcard quirk (%s slot + winter grind index): %+.2f.",
                    dayLabel, quirkDelta));
        }

        double clamped = Math.max(-1.0, Math.min(1.0, delta));
        double weighted = clamped * weight * 0.24;

        FactorBreakdown fb = new FactorBreakdown(
                "Travel, Rest, Derby & Wildcard Factors",
                "WILDCARD",
                clamped,
                weight,
                weighted,
                details.toString().trim()
        );
        return new WildcardAnalysis(fb, travelKm, isDerby);
    }

    private double statusMomentum(String status) {
        if ("PROMOTED_L1".equalsIgnoreCase(status)) return 0.05; // Momentum & low pressure
        if ("RELEGATED_PL".equalsIgnoreCase(status)) return 0.03; // Talent edge despite pressure
        return 0.0;
    }

    /**
     * Deterministic subtle wildcard/superstition signal (bounded to ±0.14 so it adds flavor
     * without overriding genuine football fundamentals): kickoff day affinity & winter grind variance.
     */
    private double computeQuirkFactor(Team home, Team away, Fixture fixture) {
        String datePart = fixture.getKickoffIso() != null && fixture.getKickoffIso().length() >= 10
                ? fixture.getKickoffIso().substring(0, 10)
                : "2026-12-05";
        int dayOrdinal = 6;
        try {
            DayOfWeek dow = LocalDate.parse(datePart).getDayOfWeek();
            dayOrdinal = dow.getValue();
        } catch (Exception ignored) {
            // keep default Saturday
        }

        int homeHash = Math.abs((home.getId() + ":" + dayOrdinal).hashCode()) % 100;
        int awayHash = Math.abs((away.getId() + ":" + dayOrdinal).hashCode()) % 100;
        double dayQuirk = ((homeHash - awayHash) / 100.0) * 0.09;

        // Set-piece chaos bonus in winter months
        double setPieceEdge = (home.getSetPieceStrength() - away.getSetPieceStrength()) * 0.07;
        return Math.max(-0.14, Math.min(0.14, dayQuirk + setPieceEdge));
    }

    private String extractDayName(String kickoffIso) {
        if (kickoffIso == null || kickoffIso.length() < 10) return "Matchday";
        try {
            DayOfWeek dow = LocalDate.parse(kickoffIso.substring(0, 10)).getDayOfWeek();
            String raw = dow.name();
            return raw.charAt(0) + raw.substring(1).toLowerCase(Locale.UK);
        } catch (Exception e) {
            return "Matchday";
        }
    }
}
