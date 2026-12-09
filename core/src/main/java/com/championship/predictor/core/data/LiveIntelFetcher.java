package com.championship.predictor.core.data;

import com.championship.predictor.core.model.BookmakerOdds;
import com.championship.predictor.core.model.Fixture;
import com.championship.predictor.core.model.InjuryReport;
import com.championship.predictor.core.model.LeagueDataset;
import com.championship.predictor.core.model.MatchPrediction;
import com.championship.predictor.core.model.MatchResult;
import com.championship.predictor.core.model.NewsItem;
import com.championship.predictor.core.model.RemainingFixture;
import com.championship.predictor.core.model.Team;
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

    private void fetchLiveLedgerSummary(LeagueDataset dataset) {
        try {
            String lJson = fetchFreshest(RAW_LEDGER_URL, LIVE_LEDGER_URL);
            this.cachedLedgerRoot = JsonParser.parseString(lJson).getAsJsonObject();
            refreshLedgerAndGradeLive(dataset);
        } catch (Exception ignored) {}
    }

    /**
     * Builds all live graded result cards (across ALL rounds, newest first) and automatically
     * grades any just-finished match found in dataset.getSeasonResults() even before the 6h bot runs!
     */
    public void refreshLedgerAndGradeLive(LeagueDataset dataset) {
        try {
            if (this.cachedLedgerRoot == null) {
                String lJson = fetchFreshest(RAW_LEDGER_URL, LIVE_LEDGER_URL);
                this.cachedLedgerRoot = JsonParser.parseString(lJson).getAsJsonObject();
            }
            JsonObject root = this.cachedLedgerRoot;
            if (root == null) return;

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
                    int actHG = "GRADED".equals(rawStatus) && eo.has("actualHomeGoals")
                            ? eo.get("actualHomeGoals").getAsInt() : (liveMatch != null ? liveMatch.getHomeGoals() : 0);
                    int actAG = "GRADED".equals(rawStatus) && eo.has("actualAwayGoals")
                            ? eo.get("actualAwayGoals").getAsInt() : (liveMatch != null ? liveMatch.getAwayGoals() : 0);

                    JsonObject mpObj = eo.has("modelPredictions") && eo.get("modelPredictions").isJsonObject()
                            ? eo.getAsJsonObject("modelPredictions").getAsJsonObject("ADAPTIVE_LEARNER") : null;
                    int predHG = mpObj != null && mpObj.has("predHomeGoals") ? mpObj.get("predHomeGoals").getAsInt() : 0;
                    int predAG = mpObj != null && mpObj.has("predAwayGoals") ? mpObj.get("predAwayGoals").getAsInt() : 0;
                    String predOut = mpObj != null ? str(mpObj, "predictedOutcome", "D") : "D";
                    String actOut = actHG > actAG ? "H" : (actAG > actHG ? "A" : "D");

                    boolean ex = (predHG == actHG && predAG == actAG);
                    boolean ok = predOut.equals(actOut);
                    JsonObject mgObj = eo.has("modelGrades") && eo.get("modelGrades").isJsonObject()
                            ? eo.getAsJsonObject("modelGrades").getAsJsonObject("ADAPTIVE_LEARNER") : null;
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
                    cp.setFinished(true);
                    cp.setLedgerLockStatus("GRADED");
                    cp.setLedgerLockTimestamp(rawTs);
                    cp.setActualHomeGoals(actHG);
                    cp.setActualAwayGoals(actAG);
                    cp.setPredictedHomeGoals(predHG);
                    cp.setPredictedAwayGoals(predAG);
                    if (mpObj != null) {
                        cp.setHomeWinProbability(mpObj.has("homeProb") ? mpObj.get("homeProb").getAsDouble() : 0.34);
                        cp.setDrawProbability(mpObj.has("drawProb") ? mpObj.get("drawProb").getAsDouble() : 0.32);
                        cp.setAwayWinProbability(mpObj.has("awayProb") ? mpObj.get("awayProb").getAsDouble() : 0.34);
                    }
                    cp.setGradeResult(gradeStr);
                    cp.setTacticalSummary(String.format(java.util.Locale.UK,
                            "Full-Time: %s %d - %d %s (Locked pre-kickoff prediction: %d - %d • %s).",
                            ht.getName(), actHG, actAG, at.getName(), predHG, predAG, gradeStr));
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

    private String str(JsonObject o, String k, String def) {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : def;
    }
}
