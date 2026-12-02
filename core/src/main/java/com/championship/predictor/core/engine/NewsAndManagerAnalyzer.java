package com.championship.predictor.core.engine;

import com.championship.predictor.core.model.FactorBreakdown;
import com.championship.predictor.core.model.InjuryReport;
import com.championship.predictor.core.model.NewsItem;
import com.championship.predictor.core.model.Team;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Quantifies player injuries/suspensions, New Manager Bounce curves,
 * managerial pressure, and big club news sentiment (takeovers, deductions, morale).
 */
public class NewsAndManagerAnalyzer {

    public FactorBreakdown analyzeInjuries(Team home, Team away,
                                           List<InjuryReport> allInjuries,
                                           double weight,
                                           List<InjuryReport> outHomeInjuries,
                                           List<InjuryReport> outAwayInjuries) {
        double homePenalty = 0.0;
        double awayPenalty = 0.0;

        if (allInjuries != null) {
            for (InjuryReport inj : allInjuries) {
                double severity = computeInjuryCost(inj);
                if (home.getId().equals(inj.getTeamId())) {
                    outHomeInjuries.add(inj);
                    homePenalty += severity;
                } else if (away.getId().equals(inj.getTeamId())) {
                    outAwayInjuries.add(inj);
                    awayPenalty += severity;
                }
            }
        }

        // Deeper squads absorb injuries better
        homePenalty *= (1.25 - 0.50 * home.getSquadDepth());
        awayPenalty *= (1.25 - 0.50 * away.getSquadDepth());

        // Positive delta favors HOME (i.e. AWAY has heavier injury crisis)
        double rawDelta = (awayPenalty - homePenalty) / 2.2;
        double clamped = Math.max(-1.0, Math.min(1.0, rawDelta));
        double weighted = clamped * weight * 0.36;

        String exp;
        if (outHomeInjuries.isEmpty() && outAwayInjuries.isEmpty()) {
            exp = "Both squads report near-full availability with no major injury absences.";
        } else {
            exp = String.format(Locale.UK, "%s missing %d player(s) (impact %.1f) vs %s missing %d player(s) (impact %.1f).",
                    home.getShortName(), outHomeInjuries.size(), homePenalty,
                    away.getShortName(), outAwayInjuries.size(), awayPenalty);
            if (clamped > 0.15) {
                exp += " Selection crisis hits " + away.getShortName() + " harder.";
            } else if (clamped < -0.15) {
                exp += " Key absences weaken " + home.getShortName() + "'s spine.";
            }
        }

        return new FactorBreakdown("Injuries & Suspensions", "INJURIES", clamped, weight, weighted, exp);
    }

    public FactorBreakdown analyzeManagerAndNews(Team home, Team away,
                                                 List<NewsItem> allNews,
                                                 double weight,
                                                 List<NewsItem> outRelatedNews) {
        double homeScore = computeManagerBounce(home);
        double awayScore = computeManagerBounce(away);

        List<String> notes = new ArrayList<>();
        if (home.getManagerMatchesInCharge() <= 6) {
            notes.add(home.getShortName() + " new-manager bounce (" + home.getManagerName() + ", game #" + home.getManagerMatchesInCharge() + ")");
        } else if (home.isCaretakerOrUnderPressure()) {
            notes.add(home.getShortName() + " manager under pressure");
        }
        if (away.getManagerMatchesInCharge() <= 6) {
            notes.add(away.getShortName() + " new-manager bounce (" + away.getManagerName() + ", game #" + away.getManagerMatchesInCharge() + ")");
        } else if (away.isCaretakerOrUnderPressure()) {
            notes.add(away.getShortName() + " manager under pressure");
        }

        if (allNews != null) {
            for (NewsItem item : allNews) {
                if (home.getId().equals(item.getTeamId())) {
                    outRelatedNews.add(item);
                    homeScore += item.getSentimentImpact() * categoryMultiplier(item.getCategory());
                } else if (away.getId().equals(item.getTeamId())) {
                    outRelatedNews.add(item);
                    awayScore += item.getSentimentImpact() * categoryMultiplier(item.getCategory());
                }
            }
        }

        double clamped = Math.max(-1.0, Math.min(1.0, (homeScore - awayScore) * 0.85));
        double weighted = clamped * weight * 0.30;

        String exp;
        if (notes.isEmpty() && outRelatedNews.isEmpty()) {
            exp = "Settled dugouts and calm off-field news for both clubs.";
        } else {
            StringBuilder sb = new StringBuilder();
            if (!notes.isEmpty()) {
                sb.append(String.join("; ", notes)).append(". ");
            }
            if (!outRelatedNews.isEmpty()) {
                sb.append(outRelatedNews.size()).append(" recent club headline(s) factored (top: \"")
                  .append(outRelatedNews.get(0).getHeadline()).append("\").");
            }
            exp = sb.toString().trim();
        }

        return new FactorBreakdown("Manager Changes & Club News", "MANAGER_NEWS", clamped, weight, weighted, exp);
    }

    private double computeInjuryCost(InjuryReport inj) {
        double statusMult;
        if ("DOUBTFUL".equalsIgnoreCase(inj.getStatus())) {
            statusMult = 0.45;
        } else if ("SUSPENDED".equalsIgnoreCase(inj.getStatus())) {
            statusMult = 1.0;
        } else {
            statusMult = 1.0;
        }

        double posMult;
        if ("GK".equalsIgnoreCase(inj.getPosition())) posMult = 1.25;
        else if ("FWD".equalsIgnoreCase(inj.getPosition())) posMult = 1.15;
        else if ("DEF".equalsIgnoreCase(inj.getPosition())) posMult = 1.10;
        else posMult = 1.0;

        return (inj.getImpactRating() / 10.0) * statusMult * posMult;
    }

    /**
     * Empirical Championship "New Manager Bounce":
     * Matches 1-5 after permanent appointment produce a measurable short-term lift (+0.18..+0.34),
     * while caretaker uncertainty or heavy sack pressure pulls down (-0.22).
     */
    private double computeManagerBounce(Team team) {
        double score = 0.0;
        int m = team.getManagerMatchesInCharge();
        if (m >= 1 && m <= 6 && !team.isCaretakerOrUnderPressure()) {
            score += 0.36 * (1.0 - (m - 1) / 7.0);
        }
        if (team.isCaretakerOrUnderPressure()) {
            score -= 0.24;
        }
        return score;
    }

    private double categoryMultiplier(String category) {
        if (category == null) return 0.30;
        switch (category.toUpperCase(Locale.UK)) {
            case "MANAGER_CHANGE": return 0.55;
            case "TAKEOVER": return 0.45;
            case "DISCIPLINE": return 0.40;
            case "INJURY": return 0.25; // Avoid double-counting full InjuryReport list
            case "MORALE": return 0.35;
            default: return 0.30;
        }
    }
}
