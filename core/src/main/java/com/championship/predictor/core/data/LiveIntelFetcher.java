package com.championship.predictor.core.data;

import com.championship.predictor.core.model.BookmakerOdds;
import com.championship.predictor.core.model.FactorBreakdown;
import com.championship.predictor.core.model.Fixture;
import com.championship.predictor.core.model.InjuryReport;
import com.championship.predictor.core.model.LeagueDataset;
import com.championship.predictor.core.model.MatchPrediction;
import com.championship.predictor.core.model.MatchResult;
import com.championship.predictor.core.model.NewsItem;
import com.championship.predictor.core.model.RemainingFixture;
import com.championship.predictor.core.model.SelfLearningReport;
import com.championship.predictor.core.model.Team;
import com.championship.predictor.core.util.GeoUtils;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Fetches the automatically refreshed live_intel.json published every 6 hours to GitHub Pages
 * (containing live ESPN standings, all 216+ played results, all 336 remaining scheduled fixtures
 * through May 2027, automatic BBC/ESPN injuries & appeal clearances, and current managers).
 */
public class LiveIntelFetcher {
    private static final String RAW_INTEL_URL =
            "https://raw.githubusercontent.com/tfjackson2000-sudo/championship-football-predictor/main/pc-html/live_intel.json";
    private static final String LIVE_INTEL_URL =
            "https://tfjackson2000-sudo.github.io/championship-football-predictor/live_intel.json";
    private static final String RAW_LEDGER_URL =
            "https://raw.githubusercontent.com/tfjackson2000-sudo/championship-football-predictor/main/pc-html/prediction_ledger.json";
    private static final String LIVE_LEDGER_URL =
            "https://tfjackson2000-sudo.github.io/championship-football-predictor/prediction_ledger.json";
    private JsonObject cachedLedgerRoot = null;

    private String fetchFreshest(String primaryRawUrl, String fallbackPagesUrl) throws Exception {
        String bust = "?t=" + System.currentTimeMillis();
        try {
            String raw = HttpHelper.get(primaryRawUrl + bust, null);
            if (raw != null && raw.trim().startsWith("{")) return raw;
        } catch (Exception ignored) {}
        return HttpHelper.get(fallbackPagesUrl + bust, null);
    }

    public boolean fetchAndMerge(LeagueDataset dataset) {
        try {
            String json = fetchFreshest(RAW_INTEL_URL, LIVE_INTEL_URL);
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            Map<String, Team> teamMap = dataset.teamMap();

            if (root.has("currentRound")) dataset.setCurrentRound(root.get("currentRound").getAsInt());

            // Deductions
            if (root.has("pointDeductions") && root.get("pointDeductions").isJsonObject()) {
                Map<String, Integer> deds = new LinkedHashMap<>();
                for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("pointDeductions").entrySet()) {
                    deds.put(e.getKey(), e.getValue().getAsInt());
                }
                dataset.setPointDeductions(deds);
            }

            // Elo ratings
            if (root.has("eloRatings") && root.get("eloRatings").isJsonObject()) {
                for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("eloRatings").entrySet()) {
                    Team t = teamMap.get(e.getKey());
                    if (t != null) t.setEloRating(e.getValue().getAsDouble());
                }
            }

            // Automatic Manager updates
            if (root.has("managers") && root.get("managers").isJsonObject()) {
                for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("managers").entrySet()) {
                    Team t = teamMap.get(e.getKey());
                    if (t != null && e.getValue().isJsonObject()) {
                        JsonObject m = e.getValue().getAsJsonObject();
                        if (m.has("managerName")) t.setManagerName(m.get("managerName").getAsString());
                        if (m.has("managerMatchesInCharge")) t.setManagerMatchesInCharge(m.get("managerMatchesInCharge").getAsInt());
                        if (m.has("caretakerOrUnderPressure")) t.setCaretakerOrUnderPressure(m.get("caretakerOrUnderPressure").getAsBoolean());
                    }
                }
            }

            // Played results
            if (root.has("seasonResults") && root.get("seasonResults").isJsonArray()) {
                List<MatchResult> played = new ArrayList<>();
                for (JsonElement el : root.getAsJsonArray("seasonResults")) {
                    JsonObject o = el.getAsJsonObject();
                    played.add(new MatchResult(
                            str(o, "dateIso", ""), str(o, "season", "2026/27"),
                            o.has("round") ? o.get("round").getAsInt() : 1,
                            str(o, "homeTeamId", ""), str(o, "awayTeamId", ""),
                            o.get("homeGoals").getAsInt(), o.get("awayGoals").getAsInt(),
                            o.get("homeGoals").getAsInt() + 8, o.get("awayGoals").getAsInt() + 7,
                            o.has("homeShotsOnTarget") ? o.get("homeShotsOnTarget").getAsInt() : 3,
                            o.has("awayShotsOnTarget") ? o.get("awayShotsOnTarget").getAsInt() : 2,
                            5, 4, 2, 2, 0, 0, str(o, "weatherTag", "DRY"), null
                    ));
                }
                if (played.size() >= 12) dataset.setSeasonResults(played);
            }

            // Remaining fixtures through May 2027 (for monthly predicted tables)
            if (root.has("remainingFixtures") && root.get("remainingFixtures").isJsonArray()) {
                List<RemainingFixture> rem = new ArrayList<>();
                for (JsonElement el : root.getAsJsonArray("remainingFixtures")) {
                    JsonObject o = el.getAsJsonObject();
                    rem.add(new RemainingFixture(
                            str(o, "id", ""), str(o, "dateIso", ""), str(o, "kickoffIso", ""),
                            str(o, "homeTeamId", ""), str(o, "awayTeamId", "")
                    ));
                }
                if (!rem.isEmpty()) dataset.setRemainingFixtures(rem);
            }

            // Upcoming round fixtures + live DraftKings odds
            if (root.has("upcomingRoundFixtures") && root.get("upcomingRoundFixtures").isJsonArray()) {
                List<Fixture> up = new ArrayList<>();
                for (JsonElement el : root.getAsJsonArray("upcomingRoundFixtures")) {
                    JsonObject o = el.getAsJsonObject();
                    BookmakerOdds bo = null;
                    if (o.has("odds") && o.get("odds").isJsonObject()) {
                        JsonObject oo = o.getAsJsonObject("odds");
                        bo = new BookmakerOdds(
                                str(oo, "bookmaker", "DraftKings Live"),
                                oo.get("homeWinOdds").getAsDouble(),
                                oo.get("drawOdds").getAsDouble(),
                                oo.get("awayWinOdds").getAsDouble(),
                                str(oo, "updatedIso", "")
                        );
                    }
                    String hId = str(o, "homeTeamId", "");
                    String aId = str(o, "awayTeamId", "");
                    if (bo == null || !bo.isValid()) {
                        bo = ChampionshipSeedData.synthesizeOdds(teamMap.get(hId), teamMap.get(aId), str(root, "generatedIso", ""));
                    }
                    up.add(new Fixture(
                            str(o, "id", ""),
                            o.has("round") ? o.get("round").getAsInt() : dataset.getCurrentRound(),
                            str(o, "kickoffIso", ""),
                            hId, aId, null, bo,
                            o.has("homeRestDays") ? o.get("homeRestDays").getAsInt() : 6,
                            o.has("awayRestDays") ? o.get("awayRestDays").getAsInt() : 6,
                            o.has("televisedEvening") && o.get("televisedEvening").getAsBoolean()
                    ));
                }
                if (!up.isEmpty()) dataset.setUpcomingRoundFixtures(up);
            }

            // Automatic live injuries & suspensions (replaces static baseline)
            if (root.has("injuries") && root.get("injuries").isJsonArray()) {
                List<InjuryReport> injs = new ArrayList<>();
                for (JsonElement el : root.getAsJsonArray("injuries")) {
                    JsonObject o = el.getAsJsonObject();
                    injs.add(new InjuryReport(
                            str(o, "id", ""), str(o, "teamId", ""), str(o, "playerName", ""),
                            str(o, "position", "FWD"), str(o, "status", "OUT"),
                            o.has("impactRating") ? o.get("impactRating").getAsInt() : 7,
                            str(o, "reason", ""), str(o, "expectedReturn", "Auto-detected")
                    ));
                }
                dataset.setInjuries(injs);
            }

            // Automatic live BBC/ESPN club news
            if (root.has("newsItems") && root.get("newsItems").isJsonArray()) {
                List<NewsItem> news = new ArrayList<>();
                for (JsonElement el : root.getAsJsonArray("newsItems")) {
                    JsonObject o = el.getAsJsonObject();
                    news.add(new NewsItem(
                            str(o, "id", ""), str(o, "teamId", ""), str(o, "headline", ""),
                            str(o, "summary", ""), str(o, "source", "BBC/ESPN Live"),
                            str(o, "publishedIso", ""), str(o, "category", "MORALE"),
                            o.has("sentimentImpact") ? o.get("sentimentImpact").getAsDouble() : 0.0
                    ));
                }
                if (!news.isEmpty()) dataset.setNewsItems(news);
            }
            fetchLiveLedgerSummary(dataset);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static final String[][] MODEL_META = {
            {"ADAPTIVE_LEARNER", "Adaptive Self-Learner", "Online-calibrated weights, club residuals, home bias & tempo learned since launch", "#10B981"},
            {"BALANCED", "Balanced 18-Factor Hybrid", "Equal blend of Elo, Form, Home/Away, H2H, Weather, Travel & Set-Pieces", "#38BDF8"},
            {"FORM_MOMENTUM", "Form & Momentum Hunter", "Heavily favours recent 8-game form & hot/cold trajectories over long-term Elo", "#F59E0B"},
            {"ELO_POWER", "Elo & Pure Class", "Trusts rolling club strength (Elo + H2H class) and ignores noisy short-term streaks", "#A78BFA"},
            {"FORTRESS_TRAVEL", "Home Fortress & Travel Grind", "Favours venue splits, home-cauldron bias, stadium exposure & away travel miles", "#FB7185"},
            {"WEATHER_GRIT", "Weather, Set-Pieces & Grit", "Favours matchday rain/wind/cold fit, empirical wet-pitch PPG & aerial set-pieces", "#2DD4BF"}
    };

    private void fetchLiveLedgerSummary(LeagueDataset dataset) {
        try {
            String lJson = fetchFreshest(RAW_LEDGER_URL, LIVE_LEDGER_URL);
            this.cachedLedgerRoot = JsonParser.parseString(lJson).getAsJsonObject();
            refreshLedgerAndGradeLive(dataset, "ADAPTIVE_LEARNER", false);
        } catch (Exception ignored) {}
    }

    public void refreshLedgerAndGradeLive(LeagueDataset dataset) {
        refreshLedgerAndGradeLive(dataset, "ADAPTIVE_LEARNER", true);
    }

    public void refreshCachedLedgerForModel(LeagueDataset dataset, String activeModelId) {
        if (this.cachedLedgerRoot != null) {
            refreshLedgerAndGradeLive(dataset, activeModelId, false);
        }
    }

    /**
     * Builds all live graded post-launch result cards (since 02/12/2026 / Round 19+, newest first)
     * and grades any just-finished match found in dataset.getSeasonResults() on the spot.
     */
    public void refreshLedgerAndGradeLive(LeagueDataset dataset, String activeModelId, boolean allowNetwork) {
        try {
            if (this.cachedLedgerRoot == null && allowNetwork) {
                String lJson = fetchFreshest(RAW_LEDGER_URL, LIVE_LEDGER_URL);
                this.cachedLedgerRoot = JsonParser.parseString(lJson).getAsJsonObject();
            }
            JsonObject root = this.cachedLedgerRoot;
            if (root == null) return;
            String activeKey = (activeModelId != null && !activeModelId.trim().isEmpty())
                    ? activeModelId.trim() : "ADAPTIVE_LEARNER";

            int activeFrontRound = root.has("activeFrontPageRound")
                    ? root.get("activeFrontPageRound").getAsInt() : dataset.getCurrentRound();
            dataset.setActiveFrontPageRound(activeFrontRound);
            Map<String, Team> teamMap = dataset.teamMap();

            // Index latest played results by home|away for instant on-device grading of just-finished games!
            Map<String, MatchResult> playedByPairDate = new LinkedHashMap<>();
            if (dataset.getSeasonResults() != null) {
                for (MatchResult mr : dataset.getSeasonResults()) {
                    playedByPairDate.put(mr.getHomeTeamId() + "|" + mr.getAwayTeamId() + "|" + mr.getDateIso(), mr);
                }
            }

            List<MatchPrediction> completedCards = new ArrayList<>();
            Map<Integer, int[]> roundTallies = new java.util.TreeMap<>(java.util.Collections.reverseOrder()); // round -> [graded, correct, exact]
            int gradedTotal = 0, pendingTotal = 0, exactTotal = 0, correctTotal = 0;

            if (root.has("entries") && root.get("entries").isJsonObject()) {
                Map<String, String> stMap = new LinkedHashMap<>();
                Map<String, String> tsMap = new LinkedHashMap<>();
                for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject("entries").entrySet()) {
                    if (!entry.getValue().isJsonObject()) continue;
                    JsonObject eo = entry.getValue().getAsJsonObject();
                    String rawStatus = str(eo, "status", "PRE_MATCH_TRACKING");
                    String koIso = str(eo, "kickoffIso", "");
                    String hid = str(eo, "homeTeamId", "");
                    String aid = str(eo, "awayTeamId", "");
                    String koDate = koIso.length() >= 10 ? koIso.substring(0, 10) : "";

                    // Check if a live ESPN result just arrived for an ungraded ledger entry!
                    MatchResult liveMatch = !koDate.isEmpty() ? playedByPairDate.get(hid + "|" + aid + "|" + koDate) : null;
                    boolean isGraded = "GRADED".equals(rawStatus) || liveMatch != null;

                    boolean pastFreeze = false;
                    try {
                        if (!koIso.isEmpty()) {
                            java.time.Instant koInst = java.time.Instant.parse(koIso.length() == 17 ? koIso.replace("Z", ":00Z") : koIso);
                            pastFreeze = java.time.Instant.now().isAfter(koInst.minusSeconds(3600));
                        }
                    } catch (Exception ignored) {}
                    String norm = isGraded ? "GRADED"
                            : ("LOCKED".equals(rawStatus) || "AWAITING_RESULT".equals(rawStatus) || pastFreeze ? "LOCKED" : "LOGGED");
                    stMap.put(entry.getKey(), norm);

                    String rawTs = str(eo, "frozenAtIso", "");
                    if (rawTs.isEmpty()) rawTs = str(eo, "lastPreKickoffRefreshIso", "");
                    if (rawTs.isEmpty()) rawTs = str(eo, "lockedAtIso", "");
                    if (rawTs.length() >= 16) {
                        rawTs = rawTs.substring(8, 10) + "/" + rawTs.substring(5, 7) + "/" + rawTs.substring(0, 4)
                                + " " + rawTs.substring(11, 16) + " UTC";
                    }
                    tsMap.put(entry.getKey(), rawTs);

                    if (!isGraded) {
                        pendingTotal++;
                        continue;
                    }

                    Team ht = teamMap.get(hid);
                    Team at = teamMap.get(aid);
                    if (ht == null || at == null) continue;

                    int entRound = eo.has("round") ? eo.get("round").getAsInt() : activeFrontRound;
                    if (entRound < 19 && koDate.compareTo("2026-12-02") < 0) continue;
                    int actHG = "GRADED".equals(rawStatus) && eo.has("actualHomeGoals")
                            ? eo.get("actualHomeGoals").getAsInt() : (liveMatch != null ? liveMatch.getHomeGoals() : 0);
                    int actAG = "GRADED".equals(rawStatus) && eo.has("actualAwayGoals")
                            ? eo.get("actualAwayGoals").getAsInt() : (liveMatch != null ? liveMatch.getAwayGoals() : 0);

                    JsonObject allMps = eo.has("modelPredictions") && eo.get("modelPredictions").isJsonObject()
                            ? eo.getAsJsonObject("modelPredictions") : null;
                    JsonObject allMgs = eo.has("modelGrades") && eo.get("modelGrades").isJsonObject()
                            ? eo.getAsJsonObject("modelGrades") : null;
                    JsonObject mpObj = allMps != null
                            ? (allMps.has(activeKey) ? allMps.getAsJsonObject(activeKey) : allMps.getAsJsonObject("ADAPTIVE_LEARNER"))
                            : null;
                    int predHG = mpObj != null && mpObj.has("predHomeGoals") ? mpObj.get("predHomeGoals").getAsInt() : 0;
                    int predAG = mpObj != null && mpObj.has("predAwayGoals") ? mpObj.get("predAwayGoals").getAsInt() : 0;
                    String predOut = mpObj != null ? str(mpObj, "predictedOutcome", "D") : "D";
                    String actOut = actHG > actAG ? "H" : (actAG > actHG ? "A" : "D");

                    boolean ex = (predHG == actHG && predAG == actAG);
                    boolean ok = predOut.equals(actOut);
                    JsonObject mgObj = allMgs != null && allMgs.has(activeKey)
                            ? allMgs.getAsJsonObject(activeKey) : null;
                    if (mgObj != null) {
                        ex = mgObj.has("exactScoreCorrect") && mgObj.get("exactScoreCorrect").getAsBoolean();
                        ok = mgObj.has("outcomeCorrect") && mgObj.get("outcomeCorrect").getAsBoolean();
                    }
                    String gradeStr = ex ? "EXACT" : (ok ? "CORRECT" : "WRONG");

                    gradedTotal++;
                    if (ex) exactTotal++;
                    if (ok) correctTotal++;
                    int[] rt = roundTallies.computeIfAbsent(entRound, k -> new int[]{0, 0, 0});
                    rt[0]++;
                    if (ok) rt[1]++;
                    if (ex) rt[2]++;

                    MatchPrediction cp = new MatchPrediction();
                    cp.setFixtureId(entry.getKey());
                    cp.setRound(entRound);
                    cp.setKickoffIso(koIso);
                    cp.setHomeTeamId(hid);
                    cp.setHomeTeamName(ht.getName());
                    cp.setHomeShortName(ht.getShortName());
                    cp.setHomeColorHex(ht.getPrimaryColorHex());
                    cp.setAwayTeamId(aid);
                    cp.setAwayTeamName(at.getName());
                    cp.setAwayShortName(at.getShortName());
                    cp.setAwayColorHex(at.getPrimaryColorHex());
                    cp.setStadiumName(ht.getStadium() != null ? ht.getStadium().getName() : "");
                    if (ht.getStadium() != null && at.getStadium() != null) {
                        cp.setTravelDistanceKm(GeoUtils.haversineKm(
                                ht.getStadium().getLatitude(), ht.getStadium().getLongitude(),
                                at.getStadium().getLatitude(), at.getStadium().getLongitude()));
                    }
                    cp.setDerbyMatch(ht.getRivalTeamIds().contains(aid) || at.getRivalTeamIds().contains(hid));
                    cp.setFinished(true);
                    cp.setLedgerLockStatus("GRADED");
                    cp.setLedgerLockTimestamp(rawTs);
                    cp.setActualHomeGoals(actHG);
                    cp.setActualAwayGoals(actAG);
                    cp.setPredictedHomeGoals(predHG);
                    cp.setPredictedAwayGoals(predAG);
                    if (mpObj != null) {
                        double hp = mpObj.has("homeProb") ? mpObj.get("homeProb").getAsDouble() : 0.34;
                        double dp = mpObj.has("drawProb") ? mpObj.get("drawProb").getAsDouble() : 0.32;
                        double ap = mpObj.has("awayProb") ? mpObj.get("awayProb").getAsDouble() : 0.34;
                        cp.setHomeWinProbability(hp);
                        cp.setDrawProbability(dp);
                        cp.setAwayWinProbability(ap);
                        cp.setPureModelHomeProb(hp);
                        cp.setPureModelDrawProb(dp);
                        cp.setPureModelAwayProb(ap);
                        cp.setConfidenceScore((int) Math.round(Math.max(hp, Math.max(dp, ap)) * 100.0));
                    }
                    cp.setGradeResult(gradeStr);
                    cp.setValueBetNote(String.format(java.util.Locale.UK,
                            "Locked pre-kickoff call (%s): %d - %d • Verdict: %s",
                            activeKey.replace('_', ' '), predHG, predAG, gradeStr));
                    cp.setTacticalSummary(String.format(java.util.Locale.UK,
                            "Full-Time: %s %d - %d %s. Pre-kickoff locked call was %d - %d.",
                            ht.getName(), actHG, actAG, at.getName(), predHG, predAG));

                    // Attach all 6 competing models' pre-kickoff calls for the Deep-Dive Bottom Sheet!
                    List<FactorBreakdown> modelRows = new ArrayList<>();
                    if (allMps != null) {
                        for (String[] mm : MODEL_META) {
                            String mid = mm[0];
                            if (!allMps.has(mid)) continue;
                            JsonObject mpo = allMps.getAsJsonObject(mid);
                            int mhg = mpo.has("predHomeGoals") ? mpo.get("predHomeGoals").getAsInt() : 0;
                            int mag = mpo.has("predAwayGoals") ? mpo.get("predAwayGoals").getAsInt() : 0;
                            String mpoOut = str(mpo, "predictedOutcome", "D");
                            double mhp = mpo.has("homeProb") ? mpo.get("homeProb").getAsDouble() : 0.34;
                            double mdp = mpo.has("drawProb") ? mpo.get("drawProb").getAsDouble() : 0.32;
                            double map = mpo.has("awayProb") ? mpo.get("awayProb").getAsDouble() : 0.34;
                            boolean mex = (mhg == actHG && mag == actAG);
                            boolean mok = mpoOut.equals(actOut);
                            double mbr = -1;
                            if (allMgs != null && allMgs.has(mid)) {
                                JsonObject mgo = allMgs.getAsJsonObject(mid);
                                mex = mgo.has("exactScoreCorrect") && mgo.get("exactScoreCorrect").getAsBoolean();
                                mok = mgo.has("outcomeCorrect") && mgo.get("outcomeCorrect").getAsBoolean();
                                if (mgo.has("brierError")) mbr = mgo.get("brierError").getAsDouble();
                            }
                            String verd = mex ? "🎯 EXACT SCORE" : (mok ? "✅ CORRECT" : "❌ WRONG");
                            String activeTag = mid.equals(activeKey) ? " [ACTIVE]" : "";
                            String expl = String.format(java.util.Locale.UK,
                                    "Locked Call: %d-%d (%s)  •  Probs %.0f%%/%.0f%%/%.0f%%%s  •  %s",
                                    mhg, mag, mpoOut, mhp * 100, mdp * 100, map * 100,
                                    mbr >= 0 ? String.format(java.util.Locale.UK, "  •  Brier %.3f", mbr) : "",
                                    verd);
                            modelRows.add(new FactorBreakdown(mm[1] + activeTag, "MODEL_AUDIT",
                                    mhp - map, 1.0, mhp - map, expl));
                        }
                    }
                    cp.setFactors(modelRows);

                    if (eo.has("contextSnapshot") && eo.get("contextSnapshot").isJsonObject()) {
                        JsonObject ctx = eo.getAsJsonObject("contextSnapshot");
                        List<String> snapNotes = new ArrayList<>();
                        snapNotes.add(String.format(java.util.Locale.UK, "Pre-kickoff weather: %s (%.1f°C, rain %.1f mm)",
                                str(ctx, "weatherSummary", "Dry / Mild"),
                                ctx.has("tempC") ? ctx.get("tempC").getAsDouble() : 8.0,
                                ctx.has("rainMm") ? ctx.get("rainMm").getAsDouble() : 0.0));
                        snapNotes.add(String.format(java.util.Locale.UK, "Pre-kickoff absences: %s %d vs %s %d",
                                ht.getShortName(), ctx.has("homeInjuriesCount") ? ctx.get("homeInjuriesCount").getAsInt() : 0,
                                at.getShortName(), ctx.has("awayInjuriesCount") ? ctx.get("awayInjuriesCount").getAsInt() : 0));
                        if (ctx.has("odds") && ctx.get("odds").isJsonObject()) {
                            JsonObject oo = ctx.getAsJsonObject("odds");
                            double ho = oo.has("homeWinOdds") ? oo.get("homeWinOdds").getAsDouble() : 0.0;
                            double dw = oo.has("drawOdds") ? oo.get("drawOdds").getAsDouble() : 0.0;
                            double ao = oo.has("awayWinOdds") ? oo.get("awayWinOdds").getAsDouble() : 0.0;
                            if (ho > 1.01 && ao > 1.01) {
                                cp.setBookmakerOdds(new BookmakerOdds(
                                        str(oo, "bookmaker", "Market"),
                                        ho, dw > 1.01 ? dw : 3.30, ao,
                                        str(oo, "updatedIso", "")));
                                snapNotes.add(String.format(java.util.Locale.UK,
                                        "Pre-kickoff line (%s): %.2f / %.2f / %.2f",
                                        str(oo, "bookmaker", "Market"), ho, dw > 1.01 ? dw : 3.30, ao));
                            }
                        }
                        cp.setH2hRecentSummaries(snapNotes);
                    }
                    completedCards.add(cp);
                }

                completedCards.sort((a, b) -> {
                    String ka = a.getKickoffIso() != null ? a.getKickoffIso() : "";
                    String kb = b.getKickoffIso() != null ? b.getKickoffIso() : "";
                    return kb.compareTo(ka);
                });
                dataset.setFixtureLedgerStatus(stMap);
                dataset.setFixtureLedgerTimestamp(tsMap);
                dataset.setCompletedRoundCards(completedCards);
            }

            dataset.setLiveGradedMatches(gradedTotal);
            dataset.setLivePendingMatches(pendingTotal);
            dataset.setLiveExactCount(exactTotal);
            dataset.setLiveCorrectCount(correctTotal);
            dataset.setLiveExactScorePercent(gradedTotal > 0 ? Math.round((exactTotal * 1000.0) / gradedTotal) / 10.0 : 0.0);
            dataset.setLiveCorrectResultPercent(gradedTotal > 0 ? Math.round((correctTotal * 1000.0) / gradedTotal) / 10.0 : 0.0);

            StringBuilder rb = new StringBuilder();
            for (Map.Entry<Integer, int[]> e : roundTallies.entrySet()) {
                if (rb.length() > 0) rb.append("  •  ");
                int[] v = e.getValue();
                rb.append("R").append(e.getKey()).append(": ").append(v[1]).append("/").append(v[0]);
                if (v[2] > 0) rb.append(" (").append(v[2]).append(" exact)");
            }
            dataset.setLiveRoundBreakdown(rb.toString());

            String started = str(root, "ledgerStartedIso", "");
            if (started.length() >= 10) {
                started = started.substring(8, 10) + "/" + started.substring(5, 7) + "/" + started.substring(0, 4);
            }
            StringBuilder sb = new StringBuilder();
            sb.append("LOCKED-BEFORE-KICKOFF LIVE LEDGER (Since ").append(started).append("):\n");
            sb.append("• ").append(gradedTotal + pendingTotal).append(" Matches Locked Pre-Kickoff (")
              .append(gradedTotal).append(" Graded, ").append(pendingTotal).append(" Pending Full-Time)\n");
            if (rb.length() > 0) {
                sb.append("• Round Breakdown: ").append(rb).append("\n");
            }
            if (gradedTotal > 0 && root.has("liveModelSummary") && root.get("liveModelSummary").isJsonArray()) {
                int rank = 1;
                for (JsonElement el : root.getAsJsonArray("liveModelSummary")) {
                    JsonObject m = el.getAsJsonObject();
                    sb.append(String.format(java.util.Locale.UK, "  #%d %s: %.1f%% acc (Brier %.3f, %d/%d)\n",
                            rank++, str(m, "modelName", ""),
                            m.has("accuracyPercent") ? m.get("accuracyPercent").getAsDouble() : 0.0,
                            m.has("brierScore") ? m.get("brierScore").getAsDouble() : 0.0,
                            m.has("outcomesCorrect") ? m.get("outcomesCorrect").getAsInt() : 0,
                            m.has("gradedMatches") ? m.get("gradedMatches").getAsInt() : 0));
                }
            } else {
                sb.append("• Upcoming round predictions are frozen pre-kickoff with live injuries, weather & odds — auto-graded after full-time.\n");
            }
            dataset.setLiveLedgerSummary(sb.toString().trim());
        } catch (Exception ignored) {}
    }

    /**
     * Overlays exact locked-before-kickoff post-launch grades (since 02/12/2026 / Round 19+)
     * onto SelfLearningReport so Intel Lab, Front Page, and Previous Results match 100%.
     */
    public void overlayLockedStatsOntoReport(SelfLearningReport report, String activeModelId) {
        if (report == null || this.cachedLedgerRoot == null || !this.cachedLedgerRoot.has("entries")) return;
        try {
            String activeKey = (activeModelId != null && !activeModelId.trim().isEmpty())
                    ? activeModelId.trim() : "ADAPTIVE_LEARNER";
            List<JsonObject> graded = new ArrayList<>();
            java.util.TreeSet<Integer> rounds = new java.util.TreeSet<>();
            for (Map.Entry<String, JsonElement> e : this.cachedLedgerRoot.getAsJsonObject("entries").entrySet()) {
                if (!e.getValue().isJsonObject()) continue;
                JsonObject eo = e.getValue().getAsJsonObject();
                if (!"GRADED".equals(str(eo, "status", ""))) continue;
                int rnd = eo.has("round") ? eo.get("round").getAsInt() : 19;
                String ko = str(eo, "kickoffIso", "");
                if (rnd < 19 && ko.compareTo("2026-12-02") < 0) continue;
                graded.add(eo);
                rounds.add(rnd);
            }
            if (graded.isEmpty()) return;
            graded.sort((a, b) -> str(a, "kickoffIso", "").compareTo(str(b, "kickoffIso", "")));

            report.postLaunchOnly = true;
            report.evaluationScopeLabel = "Since App Launch (02/12/2026 • Round 19+)";

            List<SelfLearningReport.ModelComparisonEntry> mList = new ArrayList<>();
            for (String[] mm : MODEL_META) {
                String mid = mm[0];
                int n = 0, hits = 0, exs = 0, cls = 0;
                double bSum = 0.0;
                List<SelfLearningReport.ModelBlockPoint> blocks = new ArrayList<>();
                for (int rnd : rounds) {
                    int rn = 0, rh = 0;
                    double rb = 0.0;
                    for (JsonObject eo : graded) {
                        int er = eo.has("round") ? eo.get("round").getAsInt() : 19;
                        if (er != rnd || !eo.has("modelGrades")) continue;
                        JsonObject mgs = eo.getAsJsonObject("modelGrades");
                        if (!mgs.has(mid)) continue;
                        JsonObject g = mgs.getAsJsonObject(mid);
                        n++; rn++;
                        if (g.has("outcomeCorrect") && g.get("outcomeCorrect").getAsBoolean()) { hits++; rh++; }
                        if (g.has("exactScoreCorrect") && g.get("exactScoreCorrect").getAsBoolean()) exs++;
                        if (g.has("closeScoreCorrect") && g.get("closeScoreCorrect").getAsBoolean()) cls++;
                        double br = g.has("brierError") ? g.get("brierError").getAsDouble() : 0.667;
                        bSum += br; rb += br;
                    }
                    if (rn > 0) {
                        SelfLearningReport.ModelBlockPoint pt = new SelfLearningReport.ModelBlockPoint();
                        pt.label = "R" + rnd;
                        pt.startRound = rnd;
                        pt.endRound = rnd;
                        pt.matches = rn;
                        pt.accuracyPercent = Math.round((rh * 1000.0) / rn) / 10.0;
                        pt.brierScore = Math.round((rb / rn) * 1000.0) / 1000.0;
                        blocks.add(pt);
                    }
                }
                if (n == 0) continue;
                SelfLearningReport.ModelComparisonEntry mc = new SelfLearningReport.ModelComparisonEntry();
                mc.modelId = mid;
                mc.modelName = mm[1];
                mc.styleSummary = mm[2];
                mc.accentColorHex = mm[3];
                mc.matchesEvaluated = n;
                mc.outcomesCorrect = hits;
                mc.outcomeAccuracyPercent = Math.round((hits * 1000.0) / n) / 10.0;
                mc.brierScore = Math.round((bSum / n) * 1000.0) / 1000.0;
                mc.exactScorePercent = Math.round((exs * 1000.0) / n) / 10.0;
                mc.closeScorePercent = Math.round((cls * 1000.0) / n) / 10.0;
                if (!blocks.isEmpty()) {
                    SelfLearningReport.ModelBlockPoint first = blocks.get(0);
                    SelfLearningReport.ModelBlockPoint last = blocks.get(blocks.size() - 1);
                    mc.recentAccuracyPercent = last.accuracyPercent;
                    mc.recentBrier = last.brierScore;
                    mc.trendDeltaAccuracy = Math.round((last.accuracyPercent - first.accuracyPercent) * 10.0) / 10.0;
                }
                mc.overTimeBlocks = blocks;
                mList.add(mc);
            }
            if (!mList.isEmpty()) {
                mList.sort((a, b) -> {
                    int c = Double.compare(a.brierScore, b.brierScore);
                    return c != 0 ? c : Double.compare(b.outcomeAccuracyPercent, a.outcomeAccuracyPercent);
                });
                mList.get(0).recommendedLeader = true;
                report.leadingModelId = mList.get(0).modelId;
                report.leadingModelSummary = String.format(java.util.Locale.UK,
                        "%s leads since app launch (02/12/2026, %d locked matches) with %.3f Brier and %.1f%% accuracy.",
                        mList.get(0).modelName, mList.get(0).matchesEvaluated,
                        mList.get(0).brierScore, mList.get(0).outcomeAccuracyPercent);
                report.modelComparisons = mList;
            }

            // Overlay active model KPIs & recent audits
            int aN = 0, aHits = 0, aEx = 0, aCl = 0, aHiT = 0, aHiH = 0;
            double aBr = 0.0;
            List<SelfLearningReport.BacktestMatchEntry> audits = new ArrayList<>();
            for (int i = graded.size() - 1; i >= 0; i--) {
                JsonObject eo = graded.get(i);
                if (!eo.has("modelPredictions") || !eo.has("modelGrades")) continue;
                JsonObject mps = eo.getAsJsonObject("modelPredictions");
                JsonObject mgs = eo.getAsJsonObject("modelGrades");
                String key = mps.has(activeKey) ? activeKey : "ADAPTIVE_LEARNER";
                if (!mps.has(key) || !mgs.has(key)) continue;
                JsonObject mp = mps.getAsJsonObject(key);
                JsonObject mg = mgs.getAsJsonObject(key);
                aN++;
                boolean ok = mg.has("outcomeCorrect") && mg.get("outcomeCorrect").getAsBoolean();
                boolean ex = mg.has("exactScoreCorrect") && mg.get("exactScoreCorrect").getAsBoolean();
                boolean cl = mg.has("closeScoreCorrect") && mg.get("closeScoreCorrect").getAsBoolean();
                double br = mg.has("brierError") ? mg.get("brierError").getAsDouble() : 0.667;
                if (ok) aHits++;
                if (ex) aEx++;
                if (cl) aCl++;
                aBr += br;
                double hp = mp.has("homeProb") ? mp.get("homeProb").getAsDouble() : 0.34;
                double dp = mp.has("drawProb") ? mp.get("drawProb").getAsDouble() : 0.32;
                double ap = mp.has("awayProb") ? mp.get("awayProb").getAsDouble() : 0.34;
                if (Math.max(hp, Math.max(dp, ap)) >= 0.52) {
                    aHiT++;
                    if (ok) aHiH++;
                }
                SelfLearningReport.BacktestMatchEntry ae = new SelfLearningReport.BacktestMatchEntry();
                String ko = str(eo, "kickoffIso", "");
                ae.dateIso = ko.length() >= 10 ? ko.substring(0, 10) : ko;
                ae.round = eo.has("round") ? eo.get("round").getAsInt() : 19;
                ae.homeTeamName = str(eo, "homeTeamName", "");
                ae.awayTeamName = str(eo, "awayTeamName", "");
                ae.predictedHomeGoals = mp.has("predHomeGoals") ? mp.get("predHomeGoals").getAsInt() : 0;
                ae.predictedAwayGoals = mp.has("predAwayGoals") ? mp.get("predAwayGoals").getAsInt() : 0;
                ae.actualHomeGoals = eo.has("actualHomeGoals") ? eo.get("actualHomeGoals").getAsInt() : 0;
                ae.actualAwayGoals = eo.has("actualAwayGoals") ? eo.get("actualAwayGoals").getAsInt() : 0;
                ae.predictedOutcome = str(mp, "predictedOutcome", "D");
                ae.actualOutcome = str(eo, "actualOutcome", "D");
                ae.homeProb = hp;
                ae.drawProb = dp;
                ae.awayProb = ap;
                ae.outcomeCorrect = ok;
                ae.exactScoreCorrect = ex;
                ae.brierError = br;
                ae.weatherTag = str(eo, "actualWeatherTag", "DRY");
                audits.add(ae);
            }
            if (aN > 0) {
                report.matchesEvaluated = aN;
                report.outcomesCorrect = aHits;
                report.outcomeAccuracyPercent = Math.round((aHits * 1000.0) / aN) / 10.0;
                report.exactScoresCorrect = aEx;
                report.exactScorePercent = Math.round((aEx * 1000.0) / aN) / 10.0;
                report.closeScoresCorrect = aCl;
                report.closeScorePercent = Math.round((aCl * 1000.0) / aN) / 10.0;
                report.brierScore = Math.round((aBr / aN) * 1000.0) / 1000.0;
                if (aHiT > 0) report.highConfidenceAccuracyPercent = Math.round((aHiH * 1000.0) / aHiT) / 10.0;
                report.recentAudits = audits;
            }
        } catch (Exception ignored) {}
    }

    private String str(JsonObject o, String k, String def) {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : def;
    }
}
