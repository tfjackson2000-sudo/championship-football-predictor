package com.championship.predictor.core.engine;

import com.championship.predictor.core.model.BookmakerOdds;
import com.championship.predictor.core.model.FactorBreakdown;
import com.championship.predictor.core.model.Fixture;
import com.championship.predictor.core.model.InjuryReport;
import com.championship.predictor.core.model.LeagueDataset;
import com.championship.predictor.core.model.MatchPrediction;
import com.championship.predictor.core.model.MatchResult;
import com.championship.predictor.core.model.NewsItem;
import com.championship.predictor.core.model.PredictorConfig;
import com.championship.predictor.core.model.Team;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Multi-factor EFL Championship match prediction engine.
 * Synthesizes Elo strength, exponentially-decayed recent form, home/away venue splits,
 * recent H2H history, injuries, manager bounce & club news, weather & stadium exposure,
 * travel/rest/derby/wildcard factors, Dixon-Coles Poisson scoring, and bookmaker implied odds.
 */
public class ChampionshipPredictionEngine {
    private static final double LEAGUE_AVG_HOME_GOALS = 1.44;
    private static final double LEAGUE_AVG_AWAY_GOALS = 1.12;

    private final PoissonScoreModel poissonModel = new PoissonScoreModel();
    private final WeatherImpactAnalyzer weatherAnalyzer = new WeatherImpactAnalyzer();
    private final NewsAndManagerAnalyzer newsAndManagerAnalyzer = new NewsAndManagerAnalyzer();
    private final WildcardFactorAnalyzer wildcardAnalyzer = new WildcardFactorAnalyzer();

    public List<MatchPrediction> predictUpcomingRound(LeagueDataset dataset, PredictorConfig config) {
        Map<String, Team> teamMap = dataset.teamMap();
        List<MatchPrediction> predictions = new ArrayList<>();
        for (Fixture fixture : dataset.getUpcomingRoundFixtures()) {
            Team home = teamMap.get(fixture.getHomeTeamId());
            Team away = teamMap.get(fixture.getAwayTeamId());
            if (home != null && away != null) {
                predictions.add(predictFixture(fixture, home, away, dataset, config));
            }
        }
        return predictions;
    }

    public MatchPrediction predictFixture(Fixture fixture, Team home, Team away,
                                          LeagueDataset dataset, PredictorConfig config) {
        List<MatchResult> seasonResults = dataset.getSeasonResults();
        List<FactorBreakdown> factors = new ArrayList<>();

        // 1. Base Elo & Season Attack/Defence Strength
        double eloDelta = (home.getEloRating() - away.getEloRating()) / 240.0;
        double baseStrengthDelta = Math.max(-1.0, Math.min(1.0, eloDelta));
        factors.add(new FactorBreakdown(
                "Club Power Rating (Elo)",
                "FORM",
                baseStrengthDelta,
                1.0,
                baseStrengthDelta * 0.42,
                String.format(Locale.UK, "%s Elo %.0f vs %s Elo %.0f.",
                        home.getShortName(), home.getEloRating(), away.getShortName(), away.getEloRating())
        ));

        // 2. Time-decayed Recent Form (last 8 matches: points + goal diff + shots-on-target efficiency)
        FormStats homeForm = computeRecentForm(home.getId(), seasonResults, 8, false, false);
        FormStats awayForm = computeRecentForm(away.getId(), seasonResults, 8, false, false);
        double formDelta = Math.max(-1.0, Math.min(1.0, (homeForm.compositeScore - awayForm.compositeScore) * 0.95));
        double formWeighted = formDelta * config.getFormWeight() * 0.45;
        factors.add(new FactorBreakdown(
                "Recent Form & Shot Quality",
                "FORM",
                formDelta,
                config.getFormWeight(),
                formWeighted,
                String.format(Locale.UK, "%s %.2f PPG (GD %+d) vs %s %.2f PPG (GD %+d) over recent matches.",
                        home.getShortName(), homeForm.ppg, homeForm.goalDiff,
                        away.getShortName(), awayForm.ppg, awayForm.goalDiff)
        ));

        // 3. Dedicated Home vs Away Venue Form Split
        FormStats homeAtHome = computeRecentForm(home.getId(), seasonResults, 8, true, false);
        FormStats awayAtAway = computeRecentForm(away.getId(), seasonResults, 8, false, true);
        double venueDelta = Math.max(-1.0, Math.min(1.0, (homeAtHome.compositeScore - awayAtAway.compositeScore) * 0.90 + 0.14));
        double venueWeighted = venueDelta * config.getHomeAwayWeight() * 0.42;
        factors.add(new FactorBreakdown(
                "Home Fortress vs Away Form",
                "HOME_AWAY",
                venueDelta,
                config.getHomeAwayWeight(),
                venueWeighted,
                String.format(Locale.UK, "%s home PPG: %.2f | %s away PPG: %.2f.",
                        home.getShortName(), homeAtHome.ppg, away.getShortName(), awayAtAway.ppg)
        ));

        // 4. Head-to-Head (Recent meetings between these exact clubs)
        List<String> h2hSummaries = new ArrayList<>();
        double h2hDelta = computeHeadToHead(home, away, seasonResults, dataset.getHistoricalH2hResults(), h2hSummaries);
        double h2hWeighted = h2hDelta * config.getH2hWeight() * 0.28;
        String h2hText = h2hSummaries.isEmpty()
                ? "Limited recent meetings between these clubs; neutral H2H baseline."
                : String.format(Locale.UK, "Analyzed %d recent meeting(s); latest: %s.", h2hSummaries.size(), h2hSummaries.get(0));
        factors.add(new FactorBreakdown("Recent Head-to-Head", "H2H", h2hDelta, config.getH2hWeight(), h2hWeighted, h2hText));

        // 5. Injuries & Suspensions
        List<InjuryReport> homeInjuries = new ArrayList<>();
        List<InjuryReport> awayInjuries = new ArrayList<>();
        FactorBreakdown injuryFb = newsAndManagerAnalyzer.analyzeInjuries(
                home, away, dataset.getInjuries(), config.getInjuryWeight(), homeInjuries, awayInjuries);
        factors.add(injuryFb);

        // 6. Manager Changes, Bounce & Big Club News
        List<NewsItem> relatedNews = new ArrayList<>();
        FactorBreakdown managerNewsFb = newsAndManagerAnalyzer.analyzeManagerAndNews(
                home, away, dataset.getNewsItems(), config.getManagerNewsWeight(), relatedNews);
        factors.add(managerNewsFb);

        // 7. Weather & Team Climate Fit
        WeatherImpactAnalyzer.WeatherAnalysis weatherAnalysis = weatherAnalyzer.analyze(
                home, away, fixture.getWeather(), seasonResults, config.getWeatherWeight());
        factors.add(weatherAnalysis.breakdown);

        // 8. Travel, Rest, Derby & Optional Wildcard / Non-Relevant Factors
        WildcardFactorAnalyzer.WildcardAnalysis wildcardAnalysis = wildcardAnalyzer.analyze(
                home, away, fixture, config.getWildcardWeight(), config.isIncludeNonRelevantQuirks());
        factors.add(wildcardAnalysis.breakdown);

        // Aggregate total log-strength advantage
        double netEdge = 0.0;
        for (FactorBreakdown f : factors) {
            netEdge += f.getWeightedContribution();
        }

        // Convert attack/defence rates + netEdge into expected goals (lambda)
        double homeAttackRate = Math.max(0.55, Math.min(1.65, homeAtHome.goalsScoredAvg / LEAGUE_AVG_HOME_GOALS));
        double homeDefRate = Math.max(0.55, Math.min(1.65, homeAtHome.goalsConcededAvg / LEAGUE_AVG_AWAY_GOALS));
        double awayAttackRate = Math.max(0.55, Math.min(1.65, awayAtAway.goalsScoredAvg / LEAGUE_AVG_AWAY_GOALS));
        double awayDefRate = Math.max(0.55, Math.min(1.65, awayAtAway.goalsConcededAvg / LEAGUE_AVG_HOME_GOALS));

        // Shrink team attack/defense rates toward 1.0 to avoid small-sample extremes
        double hAtk = 0.45 * homeAttackRate + 0.55;
        double hDef = 0.45 * homeDefRate + 0.55;
        double aAtk = 0.45 * awayAttackRate + 0.55;
        double aDef = 0.45 * awayDefRate + 0.55;

        double lambdaHome = LEAGUE_AVG_HOME_GOALS * hAtk * aDef * Math.exp(netEdge * 0.52) * weatherAnalysis.totalGoalsMultiplier;
        double lambdaAway = LEAGUE_AVG_AWAY_GOALS * aAtk * hDef * Math.exp(-netEdge * 0.52) * weatherAnalysis.totalGoalsMultiplier;

        // Derby tightening slightly compresses huge gaps
        if (wildcardAnalysis.derbyMatch) {
            double avg = (lambdaHome + lambdaAway) / 2.0;
            lambdaHome = 0.88 * lambdaHome + 0.12 * avg;
            lambdaAway = 0.88 * lambdaAway + 0.12 * avg;
        }

        lambdaHome = Math.max(0.35, Math.min(3.4, lambdaHome));
        lambdaAway = Math.max(0.30, Math.min(3.1, lambdaAway));

        PoissonScoreModel.PoissonResult poisson = poissonModel.compute(lambdaHome, lambdaAway);

        double pureH = poisson.homeWinProb;
        double pureD = poisson.drawProb;
        double pureA = poisson.awayWinProb;

        double finalH = pureH;
        double finalD = pureD;
        double finalA = pureA;
        String valueNote = "Model and market broadly aligned.";

        // 9. Bookmaker Odds Integration (Bayesian Linear/Log Pool Blend + Value Edge Detection)
        BookmakerOdds odds = fixture.getOdds();
        if (odds != null && odds.isValid()) {
            double[] implied = odds.getImpliedProbabilities();
            double marketBlend = config.getBookmakerBlendWeight();
            double marketDelta = implied[0] - implied[2]; // + favors home, - favors away
            factors.add(new FactorBreakdown(
                    "Bookmaker Market Signal (" + odds.getBookmaker() + ")",
                    "BOOKMAKER_ODDS",
                    Math.max(-1.0, Math.min(1.0, marketDelta * 1.6)),
                    marketBlend,
                    marketDelta * marketBlend,
                    String.format(Locale.UK, "Odds %.2f / %.2f / %.2f -> Implied %.0f%% H / %.0f%% D / %.0f%% A (vig %.1f%%).",
                            odds.getHomeWinOdds(), odds.getDrawOdds(), odds.getAwayWinOdds(),
                            implied[0] * 100, implied[1] * 100, implied[2] * 100, odds.getOverroundPercent())
            ));

            if (marketBlend > 0.001) {
                finalH = (1.0 - marketBlend) * pureH + marketBlend * implied[0];
                finalD = (1.0 - marketBlend) * pureD + marketBlend * implied[1];
                finalA = (1.0 - marketBlend) * pureA + marketBlend * implied[2];
                double norm = finalH + finalD + finalA;
                finalH /= norm;
                finalD /= norm;
                finalA /= norm;
            }

            // Detect value discrepancy between pure deep-dive model and bookies
            double edgeH = pureH - implied[0];
            double edgeD = pureD - implied[1];
            double edgeA = pureA - implied[2];
            if (edgeH >= 0.07) {
                valueNote = String.format(Locale.UK, "Value Edge: Model rates %s +%.1f%% higher than %s.",
                        home.getShortName(), edgeH * 100, odds.getBookmaker());
            } else if (edgeA >= 0.07) {
                valueNote = String.format(Locale.UK, "Value Edge: Model rates %s +%.1f%% higher than %s.",
                        away.getShortName(), edgeA * 100, odds.getBookmaker());
            } else if (edgeD >= 0.06) {
                valueNote = String.format(Locale.UK, "Value Edge: Draw rated +%.1f%% above market price.", edgeD * 100);
            }
        }

        String outcome;
        double topProb;
        if (finalH >= finalD && finalH >= finalA) {
            outcome = "HOME_WIN";
            topProb = finalH;
        } else if (finalA >= finalH && finalA >= finalD) {
            outcome = "AWAY_WIN";
            topProb = finalA;
        } else {
            outcome = "DRAW";
            topProb = finalD;
        }

        // Confidence reflects decisiveness & agreement among factors
        double separation = topProb - Math.min(finalH, Math.min(finalD, finalA));
        int confidence = (int) Math.round(Math.max(38, Math.min(93, 35 + separation * 95)));

        // Upset alert if underdog in Elo/market is strongly backed or tight
        boolean upsetAlert = false;
        if (odds != null && odds.isValid()) {
            double[] imp = odds.getImpliedProbabilities();
            if ((imp[0] > 0.48 && pureA > 0.36) || (imp[2] > 0.45 && pureH > 0.38)) {
                upsetAlert = true;
            }
        } else if (Math.abs(home.getEloRating() - away.getEloRating()) > 65
                && ((home.getEloRating() > away.getEloRating() && finalA > 0.35)
                || (away.getEloRating() > home.getEloRating() && finalH > 0.40))) {
            upsetAlert = true;
        }

        // Choose most likely scoreline consistent with expected goals
        int predH = poisson.bestHomeGoals;
        int predA = poisson.bestAwayGoals;
        if ("HOME_WIN".equals(outcome) && predH <= predA) {
            predH = Math.max(1, (int) Math.round(lambdaHome));
            predA = Math.max(0, Math.min(predH - 1, (int) Math.floor(lambdaAway)));
        } else if ("AWAY_WIN".equals(outcome) && predA <= predH) {
            predA = Math.max(1, (int) Math.round(lambdaAway));
            predH = Math.max(0, Math.min(predA - 1, (int) Math.floor(lambdaHome)));
        } else if ("DRAW".equals(outcome) && predH != predA) {
            int g = (int) Math.round((lambdaHome + lambdaAway) / 2.0);
            predH = g;
            predA = g;
        }

        MatchPrediction pred = new MatchPrediction();
        pred.setFixtureId(fixture.getId());
        pred.setRound(fixture.getRound());
        pred.setKickoffIso(fixture.getKickoffIso());
        pred.setHomeTeamId(home.getId());
        pred.setHomeTeamName(home.getName());
        pred.setHomeShortName(home.getShortName());
        pred.setHomeColorHex(home.getPrimaryColorHex());
        pred.setAwayTeamId(away.getId());
        pred.setAwayTeamName(away.getName());
        pred.setAwayShortName(away.getShortName());
        pred.setAwayColorHex(away.getPrimaryColorHex());
        pred.setStadiumName(home.getStadium() != null ? home.getStadium().getName() : "Home Ground");

        pred.setHomeWinProbability(round3(finalH));
        pred.setDrawProbability(round3(finalD));
        pred.setAwayWinProbability(round3(finalA));
        pred.setPureModelHomeProb(round3(pureH));
        pred.setPureModelDrawProb(round3(pureD));
        pred.setPureModelAwayProb(round3(pureA));

        pred.setExpectedHomeGoals(round2(lambdaHome));
        pred.setExpectedAwayGoals(round2(lambdaAway));
        pred.setPredictedHomeGoals(predH);
        pred.setPredictedAwayGoals(predA);
        pred.setBttsProbability(round3(poisson.bttsProb));
        pred.setOver25Probability(round3(poisson.over25Prob));
        pred.setPredictedOutcome(outcome);
        pred.setConfidenceScore(confidence);
        pred.setUpsetAlert(upsetAlert);
        pred.setValueBetNote(valueNote);
        pred.setWeather(fixture.getWeather());
        pred.setBookmakerOdds(odds);
        pred.setTravelDistanceKm(wildcardAnalysis.travelDistanceKm);
        pred.setDerbyMatch(wildcardAnalysis.derbyMatch);
        pred.setTopScorelines(poisson.topScorelines);
        pred.setFactors(factors);
        pred.setH2hRecentSummaries(h2hSummaries);
        pred.setHomeInjuries(homeInjuries);
        pred.setAwayInjuries(awayInjuries);
        pred.setRelatedNews(relatedNews);
        pred.setTacticalSummary(buildNarrative(pred, home, away, factors));

        return pred;
    }

    /** Fast lightweight strength prediction for Monte Carlo remaining-season simulations. */
    public double[] quickWinDrawAwayProbabilities(Team home, Team away,
                                                  Map<String, Double> liveFormRating,
                                                  Map<String, Double> homeRating,
                                                  Map<String, Double> awayRating,
                                                  double injuryHomePenalty,
                                                  double injuryAwayPenalty,
                                                  PredictorConfig config) {
        double eloDelta = (home.getEloRating() - away.getEloRating()) / 240.0;
        double formDelta = (liveFormRating.getOrDefault(home.getId(), 0.0) - liveFormRating.getOrDefault(away.getId(), 0.0)) * config.getFormWeight() * 0.42;
        double venueDelta = (homeRating.getOrDefault(home.getId(), 0.1) - awayRating.getOrDefault(away.getId(), -0.1) + 0.18) * config.getHomeAwayWeight() * 0.36;
        double injDelta = (injuryAwayPenalty - injuryHomePenalty) * config.getInjuryWeight() * 0.15;

        double net = eloDelta * 0.45 + formDelta + venueDelta + injDelta;
        double lh = Math.max(0.45, Math.min(3.1, LEAGUE_AVG_HOME_GOALS * Math.exp(net * 0.48)));
        double la = Math.max(0.35, Math.min(2.8, LEAGUE_AVG_AWAY_GOALS * Math.exp(-net * 0.48)));
        PoissonScoreModel.PoissonResult res = poissonModel.compute(lh, la);
        return new double[] { res.homeWinProb, res.drawProb, res.awayWinProb, lh, la };
    }

    private String buildNarrative(MatchPrediction pred, Team home, Team away, List<FactorBreakdown> factors) {
        FactorBreakdown strongest = factors.stream()
                .max(Comparator.comparingDouble(f -> Math.abs(f.getWeightedContribution())))
                .orElse(null);

        String winnerPhrase;
        if ("HOME_WIN".equals(pred.getPredictedOutcome())) {
            winnerPhrase = home.getName() + " edge this matchup";
        } else if ("AWAY_WIN".equals(pred.getPredictedOutcome())) {
            winnerPhrase = away.getName() + " are projected to take all three points on the road";
        } else {
            winnerPhrase = "A tight Championship stalemate is projected";
        }

        StringBuilder sb = new StringBuilder();
        sb.append(winnerPhrase)
          .append(String.format(Locale.UK, " (%d-%d, xG %.2f - %.2f). ",
                  pred.getPredictedHomeGoals(), pred.getPredictedAwayGoals(),
                  pred.getExpectedHomeGoals(), pred.getExpectedAwayGoals()));
        if (strongest != null) {
            sb.append("Biggest driver: ").append(strongest.getName())
              .append(" — ").append(strongest.getExplanation());
        }
        if (pred.isUpsetAlert()) {
            sb.append(" [UPSET WATCH]");
        }
        return sb.toString();
    }

    private static class FormStats {
        double ppg = 1.35;
        int goalDiff = 0;
        double goalsScoredAvg = 1.25;
        double goalsConcededAvg = 1.25;
        double compositeScore = 0.0;
    }

    private FormStats computeRecentForm(String teamId, List<MatchResult> results, int maxGames,
                                        boolean homeOnly, boolean awayOnly) {
        List<MatchResult> relevant = new ArrayList<>();
        if (results != null) {
            for (MatchResult r : results) {
                boolean isHome = teamId.equals(r.getHomeTeamId());
                boolean isAway = teamId.equals(r.getAwayTeamId());
                if (homeOnly && !isHome) continue;
                if (awayOnly && !isAway) continue;
                if (isHome || isAway) {
                    relevant.add(r);
                }
            }
        }
        relevant.sort(Comparator.comparing(MatchResult::getDateIso));
        int start = Math.max(0, relevant.size() - maxGames);
        List<MatchResult> window = relevant.subList(start, relevant.size());

        FormStats stats = new FormStats();
        if (window.isEmpty()) return stats;

        double weightedPts = 0.0;
        double weightedGd = 0.0;
        double weightedSotDiff = 0.0;
        double weightSum = 0.0;
        int rawPts = 0;
        int gf = 0;
        int ga = 0;

        for (int i = 0; i < window.size(); i++) {
            MatchResult r = window.get(i);
            // Exponential decay favoring newest matches
            double recency = Math.pow(0.86, window.size() - 1 - i);
            boolean isHome = teamId.equals(r.getHomeTeamId());
            int scored = isHome ? r.getHomeGoals() : r.getAwayGoals();
            int conceded = isHome ? r.getAwayGoals() : r.getHomeGoals();
            int sotFor = isHome ? r.getHomeShotsOnTarget() : r.getAwayShotsOnTarget();
            int sotAgainst = isHome ? r.getAwayShotsOnTarget() : r.getHomeShotsOnTarget();

            int pts = scored > conceded ? 3 : (scored == conceded ? 1 : 0);
            rawPts += pts;
            gf += scored;
            ga += conceded;

            weightedPts += pts * recency;
            weightedGd += Math.max(-3, Math.min(3, scored - conceded)) * recency;
            weightedSotDiff += Math.max(-6, Math.min(6, sotFor - sotAgainst)) * recency;
            weightSum += recency;
        }

        int n = window.size();
        stats.ppg = (double) rawPts / n;
        stats.goalDiff = gf - ga;
        stats.goalsScoredAvg = (double) gf / n;
        stats.goalsConcededAvg = (double) ga / n;

        double avgPtsNorm = ((weightedPts / weightSum) - 1.35) / 1.65;
        double avgGdNorm = (weightedGd / weightSum) / 2.2;
        double avgSotNorm = (weightedSotDiff / weightSum) / 5.0;

        stats.compositeScore = 0.58 * avgPtsNorm + 0.27 * avgGdNorm + 0.15 * avgSotNorm;
        return stats;
    }

    private double computeHeadToHead(Team home, Team away,
                                     List<MatchResult> seasonResults,
                                     List<MatchResult> historicalH2h,
                                     List<String> outSummaries) {
        List<MatchResult> meetings = new ArrayList<>();
        collectMeetings(meetings, historicalH2h, home.getId(), away.getId());
        collectMeetings(meetings, seasonResults, home.getId(), away.getId());
        meetings.sort(Comparator.comparing(MatchResult::getDateIso));
        Collections.reverse(meetings); // newest first

        if (meetings.isEmpty()) return 0.0;

        int limit = Math.min(6, meetings.size());
        double weightedScore = 0.0;
        double weightSum = 0.0;

        for (int i = 0; i < limit; i++) {
            MatchResult r = meetings.get(i);
            double recency = Math.pow(0.82, i);
            boolean sameVenue = home.getId().equals(r.getHomeTeamId());
            int hGoals = sameVenue ? r.getHomeGoals() : r.getAwayGoals();
            int aGoals = sameVenue ? r.getAwayGoals() : r.getHomeGoals();

            double matchSignal = 0.0;
            if (hGoals > aGoals) matchSignal = 0.75 + Math.min(0.25, (hGoals - aGoals - 1) * 0.12);
            else if (aGoals > hGoals) matchSignal = -(0.75 + Math.min(0.25, (aGoals - hGoals - 1) * 0.12));

            weightedScore += matchSignal * recency;
            weightSum += recency;

            String homeLabel = r.getHomeTeamId().equals(home.getId()) ? home.getShortName() : away.getShortName();
            String awayLabel = r.getAwayTeamId().equals(away.getId()) ? away.getShortName() : home.getShortName();
            outSummaries.add(String.format(Locale.UK, "%s: %s %d-%d %s",
                    r.getDateIso(), homeLabel, r.getHomeGoals(), r.getAwayGoals(), awayLabel));
        }

        double sampleConfidence = Math.min(1.0, limit / 4.0);
        return Math.max(-1.0, Math.min(1.0, (weightedScore / weightSum) * sampleConfidence));
    }

    private void collectMeetings(List<MatchResult> target, List<MatchResult> source, String idA, String idB) {
        if (source == null) return;
        for (MatchResult r : source) {
            boolean match = (idA.equals(r.getHomeTeamId()) && idB.equals(r.getAwayTeamId()))
                    || (idB.equals(r.getHomeTeamId()) && idA.equals(r.getAwayTeamId()));
            if (match) {
                target.add(r);
            }
        }
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private static double round3(double v) {
        return Math.round(v * 1000.0) / 1000.0;
    }
}
