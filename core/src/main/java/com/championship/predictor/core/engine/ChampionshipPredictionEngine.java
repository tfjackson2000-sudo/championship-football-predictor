package com.championship.predictor.core.engine;

import com.championship.predictor.core.model.BookmakerOdds;
import com.championship.predictor.core.model.FactorBreakdown;
import com.championship.predictor.core.model.Fixture;
import com.championship.predictor.core.model.InjuryReport;
import com.championship.predictor.core.model.LeagueDataset;
import com.championship.predictor.core.model.LeagueStanding;
import com.championship.predictor.core.model.MatchPrediction;
import com.championship.predictor.core.model.MatchResult;
import com.championship.predictor.core.model.NewsItem;
import com.championship.predictor.core.model.PredictorConfig;
import com.championship.predictor.core.model.SelfLearningReport;
import com.championship.predictor.core.model.Stadium;
import com.championship.predictor.core.model.Team;
import com.championship.predictor.core.model.WeatherCondition;
import com.championship.predictor.core.util.GeoUtils;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Deep 17-factor EFL Championship match prediction engine.
 * Every individual intelligence factor can be toggled ON/OFF in Settings.
 */
public class ChampionshipPredictionEngine {
    private static final double LEAGUE_AVG_HOME_GOALS = 1.44;
    private static final double LEAGUE_AVG_AWAY_GOALS = 1.12;

    private final PoissonScoreModel poissonModel = new PoissonScoreModel();
    private final WeatherImpactAnalyzer weatherAnalyzer = new WeatherImpactAnalyzer();
    private final NewsAndManagerAnalyzer newsAndManagerAnalyzer = new NewsAndManagerAnalyzer();

    public List<MatchPrediction> predictUpcomingRound(LeagueDataset dataset, PredictorConfig config) {
        return predictUpcomingRound(dataset, null, config);
    }

    public List<MatchPrediction> predictUpcomingRound(LeagueDataset dataset, List<LeagueStanding> currentTable, PredictorConfig config) {
        return predictUpcomingRound(dataset, currentTable, null, config);
    }

    public List<MatchPrediction> predictUpcomingRound(LeagueDataset dataset, List<LeagueStanding> currentTable,
                                                      SelfLearningReport learning, PredictorConfig config) {
        Map<String, Team> teamMap = dataset.teamMap();
        Map<String, LeagueStanding> standingMap = new HashMap<>();
        if (currentTable != null) {
            for (LeagueStanding s : currentTable) standingMap.put(s.getTeamId(), s);
        }
        List<MatchPrediction> predictions = new ArrayList<>();
        for (Fixture fixture : dataset.getUpcomingRoundFixtures()) {
            Team home = teamMap.get(fixture.getHomeTeamId());
            Team away = teamMap.get(fixture.getAwayTeamId());
            if (home != null && away != null) {
                predictions.add(predictFixture(fixture, home, away, dataset, standingMap, learning, config));
            }
        }
        return predictions;
    }

    public MatchPrediction predictFixture(Fixture fixture, Team home, Team away,
                                          LeagueDataset dataset, PredictorConfig config) {
        return predictFixture(fixture, home, away, dataset, Collections.emptyMap(), null, config);
    }

    public MatchPrediction predictFixture(Fixture fixture, Team home, Team away,
                                          LeagueDataset dataset,
                                          Map<String, LeagueStanding> standingMap,
                                          SelfLearningReport learning,
                                          PredictorConfig config) {
        List<MatchResult> seasonResults = dataset.getSeasonResults();
        List<FactorBreakdown> factors = new ArrayList<>();

        FormStats homeForm = computeRecentForm(home.getId(), seasonResults, 8, false, false);
        FormStats awayForm = computeRecentForm(away.getId(), seasonResults, 8, false, false);
        FormStats homeAtHome = computeRecentForm(home.getId(), seasonResults, 8, true, false);
        FormStats awayAtAway = computeRecentForm(away.getId(), seasonResults, 8, false, true);

        // 1. Club Power Rating (Elo)
        if (config.isEnableEloPower()) {
            double eloDelta = clamp((home.getEloRating() - away.getEloRating()) / 240.0);
            factors.add(new FactorBreakdown(
                    "Club Power Rating (Elo)", "FORM", eloDelta, 1.0, eloDelta * 0.42,
                    String.format(Locale.UK, "%s Elo %.0f vs %s Elo %.0f.",
                            home.getShortName(), home.getEloRating(), away.getShortName(), away.getEloRating())
            ));
        }

        // 2. Recent Form Trajectory (Last 8 Matches)
        if (config.isEnableRecentForm()) {
            double formDelta = clamp((homeForm.compositeScore - awayForm.compositeScore) * 0.95);
            factors.add(new FactorBreakdown(
                    "Recent Form Trajectory", "FORM", formDelta, config.getFormWeight(),
                    formDelta * config.getFormWeight() * 0.44,
                    String.format(Locale.UK, "%s %.2f PPG (GD %+d) vs %s %.2f PPG (GD %+d) over recent games.",
                            home.getShortName(), homeForm.ppg, homeForm.goalDiff,
                            away.getShortName(), awayForm.ppg, awayForm.goalDiff)
            ));
        }

        // 3. Home Fortress vs Away Travel Splits
        if (config.isEnableHomeAwaySplits()) {
            double venueDelta = clamp((homeAtHome.compositeScore - awayAtAway.compositeScore) * 0.90 + 0.14);
            factors.add(new FactorBreakdown(
                    "Home Fortress vs Away Form", "HOME_AWAY", venueDelta, config.getHomeAwayWeight(),
                    venueDelta * config.getHomeAwayWeight() * 0.42,
                    String.format(Locale.UK, "%s home PPG %.2f vs %s away PPG %.2f.",
                            home.getShortName(), homeAtHome.ppg, away.getShortName(), awayAtAway.ppg)
            ));
        }

        // 4. Recent Head-to-Head History
        List<String> h2hSummaries = new ArrayList<>();
        double h2hDelta = computeHeadToHead(home, away, seasonResults, dataset.getHistoricalH2hResults(), h2hSummaries);
        if (config.isEnableHeadToHead()) {
            String h2hText = h2hSummaries.isEmpty()
                    ? "Limited recent meetings between these clubs; neutral H2H baseline."
                    : String.format(Locale.UK, "Analyzed %d recent meeting(s); latest: %s.", h2hSummaries.size(), h2hSummaries.get(0));
            factors.add(new FactorBreakdown("Recent Head-to-Head", "H2H", h2hDelta, config.getH2hWeight(),
                    h2hDelta * config.getH2hWeight() * 0.28, h2hText));
        }

        // 5. Automatic Injuries & Suspensions
        List<InjuryReport> homeInjuries = new ArrayList<>();
        List<InjuryReport> awayInjuries = new ArrayList<>();
        FactorBreakdown injFb = newsAndManagerAnalyzer.analyzeInjuries(
                home, away, dataset.getInjuries(), config.getInjuryWeight(), homeInjuries, awayInjuries);
        if (config.isEnableInjuries()) {
            factors.add(injFb);
        }

        // 6. Manager Changes, New-Manager Bounce & Sack Pressure
        if (config.isEnableManagerBounce()) {
            double hBounce = managerBounceScore(home);
            double aBounce = managerBounceScore(away);
            double mDelta = clamp((hBounce - aBounce) * 1.15);
            String mExp = String.format(Locale.UK, "%s: %s (game #%d%s) vs %s: %s (game #%d%s).",
                    home.getShortName(), home.getManagerName(), home.getManagerMatchesInCharge(),
                    home.isCaretakerOrUnderPressure() ? ", pressure" : (home.getManagerMatchesInCharge() <= 6 ? ", bounce" : ""),
                    away.getShortName(), away.getManagerName(), away.getManagerMatchesInCharge(),
                    away.isCaretakerOrUnderPressure() ? ", pressure" : (away.getManagerMatchesInCharge() <= 6 ? ", bounce" : ""));
            factors.add(new FactorBreakdown("Manager Bounce & Dugout Stability", "MANAGER_NEWS", mDelta,
                    config.getManagerNewsWeight(), mDelta * config.getManagerNewsWeight() * 0.26, mExp));
        }

        // 7. Live Breaking Club News & Morale Sentiment
        List<NewsItem> relatedNews = new ArrayList<>();
        double hNews = 0.0, aNews = 0.0;
        if (dataset.getNewsItems() != null) {
            for (NewsItem item : dataset.getNewsItems()) {
                if (home.getId().equals(item.getTeamId())) {
                    relatedNews.add(item);
                    hNews += item.getSentimentImpact() * 0.35;
                } else if (away.getId().equals(item.getTeamId())) {
                    relatedNews.add(item);
                    aNews += item.getSentimentImpact() * 0.35;
                }
            }
        }
        if (config.isEnableClubNews()) {
            double nDelta = clamp(hNews - aNews);
            String nExp = relatedNews.isEmpty()
                    ? "Quiet news cycle around both clubs."
                    : String.format(Locale.UK, "%d live club headline(s) factored (top: \"%s\").",
                            relatedNews.size(), relatedNews.get(0).getHeadline());
            factors.add(new FactorBreakdown("Live Breaking News & Morale", "MANAGER_NEWS", nDelta,
                    config.getManagerNewsWeight(), nDelta * config.getManagerNewsWeight() * 0.22, nExp));
        }

        // 8. Live Stadium Weather & Team Climate Fit
        double weatherGoalsMult = 1.0;
        if (config.isEnableWeatherClimate()) {
            WeatherImpactAnalyzer.WeatherAnalysis wa = weatherAnalyzer.analyze(
                    home, away, fixture.getWeather(), seasonResults, config.getWeatherWeight(), config.isUseMiles());
            factors.add(wa.breakdown);
            weatherGoalsMult = wa.totalGoalsMultiplier;
        }

        // 9. Stadium Wind Exposure, Altitude & Pitch Surface Quality
        if (config.isEnableStadiumPitch() && home.getStadium() != null) {
            Stadium st = home.getStadium();
            double stylePitchEdge = (home.getPossessionStyle() - away.getPossessionStyle()) * (st.getPitchQuality() - 0.72) * 1.4;
            double cauldronEdge = (st.getCapacity() >= 28000 ? 0.08 : 0.03) + (st.getWeatherExposure() * 0.07);
            double spDelta = clamp(stylePitchEdge + cauldronEdge);
            factors.add(new FactorBreakdown("Stadium Exposure & Pitch Surface", "WEATHER", spDelta,
                    config.getWeatherWeight(), spDelta * config.getWeatherWeight() * 0.16,
                    String.format(Locale.UK, "%s (cap %,d, exposure %.0f%%, pitch %.0f%%, alt %dm).",
                            st.getName(), st.getCapacity(), st.getWeatherExposure() * 100,
                            st.getPitchQuality() * 100, st.getAltitudeMeters())));
        }

        // 10. Away Travel Distance Fatigue (Haversine km)
        double travelKm = 140.0;
        if (home.getStadium() != null && away.getStadium() != null) {
            travelKm = GeoUtils.haversineKm(
                    home.getStadium().getLatitude(), home.getStadium().getLongitude(),
                    away.getStadium().getLatitude(), away.getStadium().getLongitude());
        }
        if (config.isEnableTravelFatigue()) {
            double tDelta = travelKm > 200.0 ? clamp(((travelKm - 200.0) / 260.0) * 0.35) : 0.0;
            double distDisplay = config.isUseMiles() ? travelKm * 0.621371 : travelKm;
            String distUnit = config.isUseMiles() ? "mi" : "km";
            factors.add(new FactorBreakdown("Away Travel Distance Fatigue", "WILDCARD", tDelta,
                    config.getWildcardWeight(), tDelta * config.getWildcardWeight() * 0.18,
                    String.format(Locale.UK, "%s travel %.0f %s to %s.",
                            away.getShortName(), distDisplay, distUnit, home.getStadium() != null ? home.getStadium().getCity() : "venue")));
        }

        // 11. Fixture Congestion & Rest-Day Differential
        if (config.isEnableRestCongestion()) {
            int restDiff = fixture.getHomeRestDays() - fixture.getAwayRestDays();
            double depthEdge = (home.getSquadDepth() - away.getSquadDepth()) * (fixture.getHomeRestDays() <= 4 || fixture.getAwayRestDays() <= 4 ? 0.25 : 0.08);
            double rDelta = clamp(restDiff * 0.11 + depthEdge);
            factors.add(new FactorBreakdown("Fixture Congestion & Rest Days", "WILDCARD", rDelta,
                    config.getWildcardWeight(), rDelta * config.getWildcardWeight() * 0.18,
                    String.format(Locale.UK, "Rest split: %s %dd vs %s %dd (squad depth %.0f%% vs %.0f%%).",
                            home.getShortName(), fixture.getHomeRestDays(), away.getShortName(), fixture.getAwayRestDays(),
                            home.getSquadDepth() * 100, away.getSquadDepth() * 100)));
        }

        // 12. Local Derby & Fierce Rivalry Intensity
        boolean isDerby = (home.getRivalTeamIds() != null && home.getRivalTeamIds().contains(away.getId()))
                || (away.getRivalTeamIds() != null && away.getRivalTeamIds().contains(home.getId()));
        if (config.isEnableDerbyIntensity() && isDerby) {
            factors.add(new FactorBreakdown("Local Derby & Rivalry Intensity", "WILDCARD", 0.14,
                    config.getWildcardWeight(), 0.14 * config.getWildcardWeight() * 0.18,
                    "Fierce local derby compresses talent gap and amplifies home cauldron intensity."));
        }

        // 13. Shot Efficiency, xG Finishing Regression & Goalkeeper Variance
        if (config.isEnableXgFinishing()) {
            double hConv = homeForm.shotsOnTargetFor > 0 ? (homeForm.goalsScoredAvg / Math.max(1.0, homeForm.shotsOnTargetFor)) : 0.30;
            double aConv = awayForm.shotsOnTargetFor > 0 ? (awayForm.goalsScoredAvg / Math.max(1.0, awayForm.shotsOnTargetFor)) : 0.30;
            double xgDelta = clamp((homeForm.sotDiffAvg - awayForm.sotDiffAvg) * 0.14 - (hConv - aConv) * 0.45);
            factors.add(new FactorBreakdown("Shot Quality & xG Regression", "FORM", xgDelta,
                    config.getFormWeight(), xgDelta * config.getFormWeight() * 0.18,
                    String.format(Locale.UK, "SOT differential %+.1f vs %+.1f; finishing regression check applied.",
                            homeForm.sotDiffAvg, awayForm.sotDiffAvg)));
        }

        // 14. Set-Piece Threat, Aerial Dominance & Discipline Risk
        if (config.isEnableSetPiecesDiscipline()) {
            double spEdge = clamp((home.getSetPieceStrength() - away.getSetPieceStrength()) * 1.15);
            factors.add(new FactorBreakdown("Set-Piece Threat & Discipline", "WILDCARD", spEdge,
                    config.getWildcardWeight(), spEdge * config.getWildcardWeight() * 0.16,
                    String.format(Locale.UK, "Set-piece rating %.0f%% vs %.0f%% (crucial in tight Championship duels).",
                            home.getSetPieceStrength() * 100, away.getSetPieceStrength() * 100)));
        }

        // 15. Table-Stakes Pressure (Title / Expanded Top-8 Playoffs / Relegation 6-Pointers)
        if (config.isEnableStakesPressure()) {
            LeagueStanding hs = standingMap.get(home.getId());
            LeagueStanding as = standingMap.get(away.getId());
            double hUrg = stakesUrgency(hs);
            double aUrg = stakesUrgency(as);
            double stDelta = clamp((hUrg - aUrg) * 0.55);
            String stDesc = (hs != null && as != null)
                    ? String.format(Locale.UK, "#%d %s vs #%d %s — Promotion (1–2), Playoffs (3–8) & Relegation (22–24) stakes.",
                            hs.getPosition(), home.getShortName(), as.getPosition(), away.getShortName())
                    : "Mid-season Championship table stakes balanced.";
            factors.add(new FactorBreakdown("Table Stakes (Top-8 Playoffs & Survival)", "WILDCARD", stDelta,
                    config.getWildcardWeight(), stDelta * config.getWildcardWeight() * 0.15, stDesc));
        }

        // 16. Evening Floodlights & Wildcard ("Possibly Non-Relevant") Quirks
        if (config.isEnableFloodlightQuirks()) {
            double fl = fixture.isTelevisedEvening() ? 0.08 : 0.0;
            double q = computeQuirkFactor(home, away, fixture);
            double fqDelta = clamp(fl + q);
            factors.add(new FactorBreakdown("Floodlights & Wildcard Quirks", "WILDCARD", fqDelta,
                    config.getWildcardWeight(), fqDelta * config.getWildcardWeight() * 0.14,
                    String.format(Locale.UK, "%s%s kickoff quirk & winter Championship chaos index (%+.2f).",
                            fixture.isTelevisedEvening() ? "Under-the-lights evening slot • " : "",
                            extractDayName(fixture.getKickoffIso()), q)));
        }

        // 17. Self-Learning Adaptive Calibration (amends future predictions from 2026/27 backtest accuracy!)
        double tempoScale = 1.0;
        double drawShift = 0.0;
        if (config.isEnableSelfLearning() && learning != null && learning.matchesEvaluated >= 24) {
            double hAdj = learning.clubAdjustments.getOrDefault(home.getId(), 0.0);
            double aAdj = learning.clubAdjustments.getOrDefault(away.getId(), 0.0);
            double learnDelta = clamp((hAdj - aAdj) * 2.2 + learning.homeAdvantageCorrection * 1.4);
            double learnContrib = (hAdj - aAdj) + learning.homeAdvantageCorrection;
            tempoScale = learning.goalsTempoMultiplier;
            drawShift = learning.drawCalibrationShift;

            // Also apply learned factor skill multipliers to existing factor contributions
            for (FactorBreakdown fb : factors) {
                Double mult = null;
                if (fb.getName().contains("Elo")) mult = learning.factorMultipliers.get("elo");
                else if (fb.getName().contains("Recent Form")) mult = learning.factorMultipliers.get("form");
                else if (fb.getName().contains("Home Fortress")) mult = learning.factorMultipliers.get("venue");
                else if (fb.getName().contains("Head-to-Head")) mult = learning.factorMultipliers.get("h2h");
                else if (fb.getName().contains("Travel")) mult = learning.factorMultipliers.get("travel");
                else if (fb.getName().contains("Set-Piece")) mult = learning.factorMultipliers.get("setPieces");
                else if (fb.getName().contains("Weather")) mult = learning.factorMultipliers.get("weather");
                if (mult != null) {
                    fb.setWeightedContribution(fb.getWeightedContribution() * mult);
                }
            }

            factors.add(new FactorBreakdown(
                    "Self-Learning Trend & Residual Calibration",
                    "LEARNING",
                    learnDelta,
                    1.0,
                    learnContrib,
                    String.format(Locale.UK, "Learned from %d real 2026/27 games (%.1f%% acc): %s residual %+.2f, %s residual %+.2f, home bias %+.2f, tempo %.2fx.",
                            learning.matchesEvaluated, learning.outcomeAccuracyPercent,
                            home.getShortName(), hAdj, away.getShortName(), aAdj,
                            learning.homeAdvantageCorrection, tempoScale)
            ));
        }

        double netEdge = 0.0;
        for (FactorBreakdown f : factors) netEdge += f.getWeightedContribution();
        // Soft-saturate correlated multi-factor sums so probabilities stay Championship-realistic
        double compressedEdge = 1.15 * Math.tanh(netEdge / 1.15);

        double hAtk = 0.45 * Math.max(0.55, Math.min(1.65, homeAtHome.goalsScoredAvg / LEAGUE_AVG_HOME_GOALS)) + 0.55;
        double hDef = 0.45 * Math.max(0.55, Math.min(1.65, homeAtHome.goalsConcededAvg / LEAGUE_AVG_AWAY_GOALS)) + 0.55;
        double aAtk = 0.45 * Math.max(0.55, Math.min(1.65, awayAtAway.goalsScoredAvg / LEAGUE_AVG_AWAY_GOALS)) + 0.55;
        double aDef = 0.45 * Math.max(0.55, Math.min(1.65, awayAtAway.goalsConcededAvg / LEAGUE_AVG_HOME_GOALS)) + 0.55;

        double lambdaHome = LEAGUE_AVG_HOME_GOALS * hAtk * aDef * Math.exp(compressedEdge * 0.48) * weatherGoalsMult * tempoScale;
        double lambdaAway = LEAGUE_AVG_AWAY_GOALS * aAtk * hDef * Math.exp(-compressedEdge * 0.48) * weatherGoalsMult * tempoScale;

        if (config.isEnableDerbyIntensity() && isDerby) {
            double avg = (lambdaHome + lambdaAway) / 2.0;
            lambdaHome = 0.88 * lambdaHome + 0.12 * avg;
            lambdaAway = 0.88 * lambdaAway + 0.12 * avg;
        }

        lambdaHome = Math.max(0.35, Math.min(3.4, lambdaHome));
        lambdaAway = Math.max(0.30, Math.min(3.1, lambdaAway));

        PoissonScoreModel.PoissonResult poisson = poissonModel.compute(lambdaHome, lambdaAway);
        double pureH = poisson.homeWinProb, pureD = poisson.drawProb, pureA = poisson.awayWinProb;
        if (Math.abs(drawShift) > 0.001) {
            pureD = Math.max(0.14, Math.min(0.42, pureD + drawShift));
            double rem = 1.0 - pureD;
            double haSum = pureH + pureA;
            if (haSum > 0) {
                pureH = rem * (pureH / haSum);
                pureA = rem * (pureA / haSum);
            }
        }
        double finalH = pureH, finalD = pureD, finalA = pureA;
        String valueNote = "Model and market broadly aligned.";

        // 17. Bookmaker Odds Blend
        BookmakerOdds odds = fixture.getOdds();
        if (config.isEnableBookmakerOdds() && odds != null && odds.isValid()) {
            double[] implied = odds.getImpliedProbabilities();
            double marketBlend = config.getBookmakerBlendWeight();
            double marketDelta = implied[0] - implied[2];
            factors.add(new FactorBreakdown(
                    "Bookmaker Market Signal (" + odds.getBookmaker() + ")", "BOOKMAKER_ODDS",
                    clamp(marketDelta * 1.6), marketBlend, marketDelta * marketBlend,
                    String.format(Locale.UK, "Odds %.2f / %.2f / %.2f -> Implied %.0f%% H / %.0f%% D / %.0f%% A (vig %.1f%%).",
                            odds.getHomeWinOdds(), odds.getDrawOdds(), odds.getAwayWinOdds(),
                            implied[0] * 100, implied[1] * 100, implied[2] * 100, odds.getOverroundPercent())
            ));

            if (marketBlend > 0.001) {
                finalH = (1.0 - marketBlend) * pureH + marketBlend * implied[0];
                finalD = (1.0 - marketBlend) * pureD + marketBlend * implied[1];
                finalA = (1.0 - marketBlend) * pureA + marketBlend * implied[2];
                double norm = finalH + finalD + finalA;
                finalH /= norm; finalD /= norm; finalA /= norm;
            }
            if (pureH - implied[0] >= 0.07) {
                valueNote = String.format(Locale.UK, "Value Edge: Model rates %s +%.1f%% higher than %s.",
                        home.getShortName(), (pureH - implied[0]) * 100, odds.getBookmaker());
            } else if (pureA - implied[2] >= 0.07) {
                valueNote = String.format(Locale.UK, "Value Edge: Model rates %s +%.1f%% higher than %s.",
                        away.getShortName(), (pureA - implied[2]) * 100, odds.getBookmaker());
            } else if (pureD - implied[1] >= 0.06) {
                valueNote = String.format(Locale.UK, "Value Edge: Draw rated +%.1f%% above market price.", (pureD - implied[1]) * 100);
            }
        }

        // Realistic 3-way football outcome classifier (in football, Draw is ~26-28% so naive argmax rarely calls draws!)
        boolean topScoreIsDraw = poisson.bestHomeGoals == poisson.bestAwayGoals;
        boolean predictDraw = (finalD >= finalH && finalD >= finalA)
                || (Math.abs(finalH - finalA) <= 0.11 && finalD >= 0.25)
                || (topScoreIsDraw && Math.abs(finalH - finalA) <= 0.15 && finalD >= 0.245);
        String outcome = predictDraw ? "DRAW" : (finalH >= finalA ? "HOME_WIN" : "AWAY_WIN");
        double topProb = Math.max(finalH, Math.max(finalD, finalA));
        double separation = topProb - Math.min(finalH, Math.min(finalD, finalA));
        int confidence = (int) Math.round(Math.max(38, Math.min(93, 35 + separation * 95)));

        boolean upsetAlert = false;
        if (odds != null && odds.isValid()) {
            double[] imp = odds.getImpliedProbabilities();
            if ((imp[0] > 0.48 && pureA > 0.36) || (imp[2] > 0.45 && pureH > 0.38)) upsetAlert = true;
        }

        int predH = poisson.bestHomeGoals;
        int predA = poisson.bestAwayGoals;
        if ("HOME_WIN".equals(outcome) && predH <= predA) {
            predH = Math.max(1, (int) Math.round(lambdaHome));
            predA = Math.max(0, Math.min(predH - 1, (int) Math.floor(lambdaAway)));
        } else if ("AWAY_WIN".equals(outcome) && predA <= predH) {
            predA = Math.max(1, (int) Math.round(lambdaAway));
            predH = Math.max(0, Math.min(predA - 1, (int) Math.floor(lambdaHome)));
        } else if ("DRAW".equals(outcome) && predH != predA) {
            predH = predA = (int) Math.round((lambdaHome + lambdaAway) / 2.0);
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
        pred.setTravelDistanceKm(travelKm);
        pred.setDerbyMatch(isDerby);
        if (dataset.getFixtureLedgerStatus() != null && dataset.getFixtureLedgerStatus().containsKey(fixture.getId())) {
            pred.setLedgerLockStatus(dataset.getFixtureLedgerStatus().get(fixture.getId()));
            pred.setLedgerLockTimestamp(dataset.getFixtureLedgerTimestamp() != null
                    ? dataset.getFixtureLedgerTimestamp().getOrDefault(fixture.getId(), "") : "");
        }
        pred.setTopScorelines(poisson.topScorelines);
        pred.setFactors(factors);
        pred.setH2hRecentSummaries(h2hSummaries);
        pred.setHomeInjuries(homeInjuries);
        pred.setAwayInjuries(awayInjuries);
        pred.setRelatedNews(relatedNews);
        pred.setTacticalSummary(buildNarrative(pred, home, away, factors));
        return pred;
    }

    /** Fast lightweight strength prediction honoring active toggles & self-learning calibrations. */
    public double[] quickWinDrawAwayProbabilities(Team home, Team away,
                                                  Map<String, Double> liveFormRating,
                                                  Map<String, Double> homeRating,
                                                  Map<String, Double> awayRating,
                                                  double injuryHomePenalty,
                                                  double injuryAwayPenalty,
                                                  SelfLearningReport learning,
                                                  PredictorConfig config) {
        double net = 0.0;
        double eloMult = 1.0, formMult = 1.0, venueMult = 1.0, spMult = 1.0, tempo = 1.0;
        if (config.isEnableSelfLearning() && learning != null && learning.matchesEvaluated >= 24) {
            eloMult = learning.factorMultipliers.getOrDefault("elo", 1.0);
            formMult = learning.factorMultipliers.getOrDefault("form", 1.0);
            venueMult = learning.factorMultipliers.getOrDefault("venue", 1.0);
            spMult = learning.factorMultipliers.getOrDefault("setPieces", 1.0);
            tempo = learning.goalsTempoMultiplier;
            net += (learning.clubAdjustments.getOrDefault(home.getId(), 0.0)
                    - learning.clubAdjustments.getOrDefault(away.getId(), 0.0))
                    + learning.homeAdvantageCorrection;
        }
        if (config.isEnableEloPower()) {
            net += ((home.getEloRating() - away.getEloRating()) / 240.0) * 0.45 * eloMult;
        }
        if (config.isEnableRecentForm()) {
            net += (liveFormRating.getOrDefault(home.getId(), 0.0) - liveFormRating.getOrDefault(away.getId(), 0.0)) * config.getFormWeight() * 0.42 * formMult;
        }
        if (config.isEnableHomeAwaySplits()) {
            net += (homeRating.getOrDefault(home.getId(), 0.1) - awayRating.getOrDefault(away.getId(), -0.1) + 0.18) * config.getHomeAwayWeight() * 0.36 * venueMult;
        }
        if (config.isEnableInjuries()) {
            net += (injuryAwayPenalty - injuryHomePenalty) * config.getInjuryWeight() * 0.15;
        }
        if (config.isEnableManagerBounce()) {
            net += (managerBounceScore(home) - managerBounceScore(away)) * config.getManagerNewsWeight() * 0.18;
        }
        if (config.isEnableSetPiecesDiscipline()) {
            net += (home.getSetPieceStrength() - away.getSetPieceStrength()) * config.getWildcardWeight() * 0.12 * spMult;
        }
        double lh = Math.max(0.45, Math.min(3.1, LEAGUE_AVG_HOME_GOALS * Math.exp(net * 0.48) * tempo));
        double la = Math.max(0.35, Math.min(2.8, LEAGUE_AVG_AWAY_GOALS * Math.exp(-net * 0.48) * tempo));
        PoissonScoreModel.PoissonResult res = poissonModel.compute(lh, la);
        return new double[] { res.homeWinProb, res.drawProb, res.awayWinProb, lh, la };
    }

    private double managerBounceScore(Team t) {
        double sc = 0.0;
        int m = t.getManagerMatchesInCharge();
        if (m >= 1 && m <= 6 && !t.isCaretakerOrUnderPressure()) {
            sc += 0.36 * (1.0 - (m - 1) / 7.0);
        }
        if (t.isCaretakerOrUnderPressure()) sc -= 0.24;
        return sc;
    }

    private double stakesUrgency(LeagueStanding st) {
        if (st == null) return 0.0;
        int p = st.getPosition();
        if (p <= 3) return 0.25;         // Title & automatic promotion race
        if (p >= 6 && p <= 11) return 0.22; // Expanded Top-8 Playoff battle
        if (p >= 20) return 0.26;        // Relegation survival fight
        return 0.06;
    }

    private double computeQuirkFactor(Team home, Team away, Fixture fixture) {
        String d = fixture.getKickoffIso() != null && fixture.getKickoffIso().length() >= 10
                ? fixture.getKickoffIso().substring(0, 10) : "2026-12-05";
        int hh = Math.abs((home.getId() + ":" + d).hashCode()) % 100;
        int ah = Math.abs((away.getId() + ":" + d).hashCode()) % 100;
        return Math.max(-0.14, Math.min(0.14, ((hh - ah) / 100.0) * 0.10));
    }

    private String extractDayName(String iso) {
        if (iso == null || iso.length() < 10) return "Matchday";
        try {
            String raw = LocalDate.parse(iso.substring(0, 10)).getDayOfWeek().name();
            return raw.charAt(0) + raw.substring(1).toLowerCase(Locale.UK);
        } catch (Exception e) {
            return "Matchday";
        }
    }

    private String buildNarrative(MatchPrediction pred, Team home, Team away, List<FactorBreakdown> factors) {
        FactorBreakdown strongest = factors.stream()
                .max(Comparator.comparingDouble(f -> Math.abs(f.getWeightedContribution())))
                .orElse(null);
        String winnerPhrase = "HOME_WIN".equals(pred.getPredictedOutcome())
                ? home.getName() + " edge this matchup"
                : ("AWAY_WIN".equals(pred.getPredictedOutcome())
                ? away.getName() + " are projected to win on the road"
                : "A tight Championship draw is projected");
        StringBuilder sb = new StringBuilder();
        sb.append(winnerPhrase)
          .append(String.format(Locale.UK, " (%d-%d, xG %.2f - %.2f) across %d active factors. ",
                  pred.getPredictedHomeGoals(), pred.getPredictedAwayGoals(),
                  pred.getExpectedHomeGoals(), pred.getExpectedAwayGoals(), factors.size()));
        if (strongest != null) {
            sb.append("Top driver: ").append(strongest.getName()).append(" — ").append(strongest.getExplanation());
        }
        if (pred.isUpsetAlert()) sb.append(" [UPSET WATCH]");
        return sb.toString();
    }

    private static class FormStats {
        double ppg = 1.35;
        int goalDiff = 0;
        double goalsScoredAvg = 1.25;
        double goalsConcededAvg = 1.25;
        double shotsOnTargetFor = 4.0;
        double sotDiffAvg = 0.0;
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
                if (isHome || isAway) relevant.add(r);
            }
        }
        relevant.sort(Comparator.comparing(MatchResult::getDateIso));
        int start = Math.max(0, relevant.size() - maxGames);
        List<MatchResult> window = relevant.subList(start, relevant.size());

        FormStats stats = new FormStats();
        if (window.isEmpty()) return stats;

        double wPts = 0, wGd = 0, wSot = 0, wSum = 0;
        int rawPts = 0, gf = 0, ga = 0, sotForSum = 0, sotDiffSum = 0;

        for (int i = 0; i < window.size(); i++) {
            MatchResult r = window.get(i);
            double rec = Math.pow(0.86, window.size() - 1 - i);
            boolean isHome = teamId.equals(r.getHomeTeamId());
            int sc = isHome ? r.getHomeGoals() : r.getAwayGoals();
            int co = isHome ? r.getAwayGoals() : r.getHomeGoals();
            int sf = isHome ? r.getHomeShotsOnTarget() : r.getAwayShotsOnTarget();
            int sa = isHome ? r.getAwayShotsOnTarget() : r.getHomeShotsOnTarget();
            int pts = sc > co ? 3 : (sc == co ? 1 : 0);
            rawPts += pts; gf += sc; ga += co; sotForSum += sf; sotDiffSum += (sf - sa);
            wPts += pts * rec;
            wGd += Math.max(-3, Math.min(3, sc - co)) * rec;
            wSot += Math.max(-6, Math.min(6, sf - sa)) * rec;
            wSum += rec;
        }
        int n = window.size();
        stats.ppg = (double) rawPts / n;
        stats.goalDiff = gf - ga;
        stats.goalsScoredAvg = (double) gf / n;
        stats.goalsConcededAvg = (double) ga / n;
        stats.shotsOnTargetFor = (double) sotForSum / n;
        stats.sotDiffAvg = (double) sotDiffSum / n;
        stats.compositeScore = 0.58 * (((wPts / wSum) - 1.35) / 1.65)
                + 0.27 * ((wGd / wSum) / 2.2)
                + 0.15 * ((wSot / wSum) / 5.0);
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
        Collections.reverse(meetings);
        if (meetings.isEmpty()) return 0.0;

        int limit = Math.min(6, meetings.size());
        double weightedScore = 0.0, weightSum = 0.0;
        for (int i = 0; i < limit; i++) {
            MatchResult r = meetings.get(i);
            double rec = Math.pow(0.82, i);
            boolean sameVenue = home.getId().equals(r.getHomeTeamId());
            int hg = sameVenue ? r.getHomeGoals() : r.getAwayGoals();
            int ag = sameVenue ? r.getAwayGoals() : r.getHomeGoals();
            double sig = hg > ag ? (0.75 + Math.min(0.25, (hg - ag - 1) * 0.12))
                    : (ag > hg ? -(0.75 + Math.min(0.25, (ag - hg - 1) * 0.12)) : 0.0);
            weightedScore += sig * rec;
            weightSum += rec;
            String hLbl = r.getHomeTeamId().equals(home.getId()) ? home.getShortName() : away.getShortName();
            String aLbl = r.getAwayTeamId().equals(away.getId()) ? away.getShortName() : home.getShortName();
            String dIso = r.getDateIso();
            String dUk = (dIso != null && dIso.length() >= 10)
                    ? dIso.substring(8, 10) + "/" + dIso.substring(5, 7) + "/" + dIso.substring(0, 4)
                    : (dIso != null ? dIso : "");
            outSummaries.add(String.format(Locale.UK, "%s: %s %d-%d %s",
                    dUk, hLbl, r.getHomeGoals(), r.getAwayGoals(), aLbl));
        }
        return clamp((weightedScore / weightSum) * Math.min(1.0, limit / 4.0));
    }

    private void collectMeetings(List<MatchResult> target, List<MatchResult> source, String idA, String idB) {
        if (source == null) return;
        for (MatchResult r : source) {
            if ((idA.equals(r.getHomeTeamId()) && idB.equals(r.getAwayTeamId()))
                    || (idB.equals(r.getHomeTeamId()) && idA.equals(r.getAwayTeamId()))) {
                target.add(r);
            }
        }
    }

    private static double clamp(double v) { return Math.max(-1.0, Math.min(1.0, v)); }
    private static double round2(double v) { return Math.round(v * 100.0) / 100.0; }
    private static double round3(double v) { return Math.round(v * 1000.0) / 1000.0; }
}
