package com.championship.predictor.core.engine;

import com.championship.predictor.core.model.InjuryReport;
import com.championship.predictor.core.model.LeagueDataset;
import com.championship.predictor.core.model.LeagueStanding;
import com.championship.predictor.core.model.MatchResult;
import com.championship.predictor.core.model.PredictedTableRow;
import com.championship.predictor.core.model.PredictorConfig;
import com.championship.predictor.core.model.Team;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Computes the official current 24-team EFL Championship league table AND executes a
 * full-season Monte Carlo simulation over every unplayed fixture of the 46-match calendar
 * to produce the predicted final league standings & promotion/playoff/relegation odds.
 */
public class LeagueTableSimulator {

    public List<LeagueStanding> computeCurrentTable(LeagueDataset dataset) {
        Map<String, LeagueStanding> tableMap = new LinkedHashMap<>();
        for (Team team : dataset.getTeams()) {
            LeagueStanding s = new LeagueStanding();
            s.setTeamId(team.getId());
            s.setTeamName(team.getName());
            s.setShortName(team.getShortName());
            s.setColorHex(team.getPrimaryColorHex());
            tableMap.put(team.getId(), s);
        }

        List<MatchResult> sorted = new ArrayList<>(dataset.getSeasonResults());
        sorted.sort(Comparator.comparing(MatchResult::getDateIso));

        for (MatchResult r : sorted) {
            LeagueStanding home = tableMap.get(r.getHomeTeamId());
            LeagueStanding away = tableMap.get(r.getAwayTeamId());
            if (home == null || away == null) continue;

            home.setPlayed(home.getPlayed() + 1);
            away.setPlayed(away.getPlayed() + 1);

            home.setGoalsFor(home.getGoalsFor() + r.getHomeGoals());
            home.setGoalsAgainst(home.getGoalsAgainst() + r.getAwayGoals());
            away.setGoalsFor(away.getGoalsFor() + r.getAwayGoals());
            away.setGoalsAgainst(away.getGoalsAgainst() + r.getHomeGoals());

            if (r.getHomeGoals() > r.getAwayGoals()) {
                home.setWon(home.getWon() + 1);
                home.setPoints(home.getPoints() + 3);
                home.setHomePoints(home.getHomePoints() + 3);
                appendForm(home.getRecentForm(), "W");

                away.setLost(away.getLost() + 1);
                appendForm(away.getRecentForm(), "L");
            } else if (r.getHomeGoals() < r.getAwayGoals()) {
                away.setWon(away.getWon() + 1);
                away.setPoints(away.getPoints() + 3);
                away.setAwayPoints(away.getAwayPoints() + 3);
                appendForm(away.getRecentForm(), "W");

                home.setLost(home.getLost() + 1);
                appendForm(home.getRecentForm(), "L");
            } else {
                home.setDrawn(home.getDrawn() + 1);
                home.setPoints(home.getPoints() + 1);
                home.setHomePoints(home.getHomePoints() + 1);
                appendForm(home.getRecentForm(), "D");

                away.setDrawn(away.getDrawn() + 1);
                away.setPoints(away.getPoints() + 1);
                away.setAwayPoints(away.getAwayPoints() + 1);
                appendForm(away.getRecentForm(), "D");
            }
        }

        List<LeagueStanding> rows = new ArrayList<>(tableMap.values());
        Map<String, Integer> deductions = dataset.getPointDeductions();
        for (LeagueStanding s : rows) {
            if (deductions != null && deductions.containsKey(s.getTeamId())) {
                int ded = Math.abs(deductions.get(s.getTeamId()));
                s.setPoints(Math.max(0, s.getPoints() - ded));
            }
            s.setGoalDifference(s.getGoalsFor() - s.getGoalsAgainst());
            s.setPointsPerGame(s.getPlayed() > 0
                    ? Math.round(((double) s.getPoints() / s.getPlayed()) * 100.0) / 100.0
                    : 0.0);
        }

        rows.sort(Comparator.comparingInt(LeagueStanding::getPoints).reversed()
                .thenComparing(Comparator.comparingInt(LeagueStanding::getGoalDifference).reversed())
                .thenComparing(Comparator.comparingInt(LeagueStanding::getGoalsFor).reversed())
                .thenComparing(LeagueStanding::getTeamName));

        for (int i = 0; i < rows.size(); i++) {
            int pos = i + 1;
            rows.get(i).setPosition(pos);
            rows.get(i).setZone(zoneForPosition(pos));
        }

        return rows;
    }

    public List<PredictedTableRow> simulatePredictedFinalTable(LeagueDataset dataset,
                                                               List<LeagueStanding> currentTable,
                                                               ChampionshipPredictionEngine engine,
                                                               PredictorConfig config) {
        List<Team> teams = dataset.getTeams();
        int n = teams.size();
        Map<String, Integer> teamIndex = new HashMap<>();
        Map<String, LeagueStanding> currentById = new HashMap<>();
        for (int i = 0; i < n; i++) {
            teamIndex.put(teams.get(i).getId(), i);
        }
        for (LeagueStanding s : currentTable) {
            currentById.put(s.getTeamId(), s);
        }

        // Identify already-played pairings (homeId|awayId)
        Set<String> playedPairs = new HashSet<>();
        for (MatchResult r : dataset.getSeasonResults()) {
            playedPairs.add(r.getHomeTeamId() + "|" + r.getAwayTeamId());
        }

        // Precompute form/home/away/injury ratings once for ultra-fast Monte Carlo runs
        Map<String, Double> formMap = new HashMap<>();
        Map<String, Double> homeMap = new HashMap<>();
        Map<String, Double> awayMap = new HashMap<>();
        Map<String, Double> injuryMap = new HashMap<>();

        for (Team t : teams) {
            LeagueStanding st = currentById.get(t.getId());
            double ppg = st != null ? st.getPointsPerGame() : 1.35;
            formMap.put(t.getId(), (ppg - 1.35) / 1.5);
            double hPpg = st != null && st.getPlayed() > 1 ? (st.getHomePoints() / Math.max(1.0, st.getPlayed() / 2.0)) : 1.55;
            double aPpg = st != null && st.getPlayed() > 1 ? (st.getAwayPoints() / Math.max(1.0, st.getPlayed() / 2.0)) : 1.15;
            homeMap.put(t.getId(), (hPpg - 1.55) / 1.5);
            awayMap.put(t.getId(), (aPpg - 1.15) / 1.5);
            injuryMap.put(t.getId(), 0.0);
        }
        for (InjuryReport inj : dataset.getInjuries()) {
            double weight = "DOUBTFUL".equalsIgnoreCase(inj.getStatus()) ? 0.45 : 1.0;
            injuryMap.merge(inj.getTeamId(), (inj.getImpactRating() / 10.0) * weight, Double::sum);
        }

        // Build list of all remaining double-round-robin Championship fixtures & precompute probabilities
        List<SimFixture> remaining = new ArrayList<>();
        for (int h = 0; h < n; h++) {
            for (int a = 0; a < n; a++) {
                if (h == a) continue;
                Team home = teams.get(h);
                Team away = teams.get(a);
                if (!playedPairs.contains(home.getId() + "|" + away.getId())) {
                    double[] p = engine.quickWinDrawAwayProbabilities(
                            home, away, formMap, homeMap, awayMap,
                            injuryMap.getOrDefault(home.getId(), 0.0),
                            injuryMap.getOrDefault(away.getId(), 0.0),
                            config
                    );
                    remaining.add(new SimFixture(h, a, p[0], p[0] + p[1], p[3] - p[4]));
                }
            }
        }

        int[] basePts = new int[n];
        int[] baseGd = new int[n];
        for (int i = 0; i < n; i++) {
            LeagueStanding st = currentById.get(teams.get(i).getId());
            basePts[i] = st != null ? st.getPoints() : 0;
            baseGd[i] = st != null ? st.getGoalDifference() : 0;
        }

        int runs = config.getMonteCarloRuns();
        // Deterministic seed tied to dataset size + weights so PC and Android produce identical tables!
        long seed = 202627L
                ^ (dataset.getSeasonResults().size() * 31L)
                ^ (dataset.getInjuries().size() * 131L)
                ^ Double.doubleToLongBits(config.getFormWeight() + config.getHomeAwayWeight() + config.getInjuryWeight());
        Random rng = new Random(seed);

        double[] sumPts = new double[n];
        double[] sumGd = new double[n];
        int[] titleHits = new int[n];
        int[] autoPromoHits = new int[n];
        int[] playoffHits = new int[n];
        int[] relegationHits = new int[n];

        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) order[i] = i;

        int[] simPts = new int[n];
        double[] simGd = new double[n];

        for (int r = 0; r < runs; r++) {
            for (int i = 0; i < n; i++) {
                simPts[i] = basePts[i];
                simGd[i] = baseGd[i];
            }

            for (SimFixture sf : remaining) {
                double u = rng.nextDouble();
                if (u < sf.homeWinCutoff) {
                    simPts[sf.homeIdx] += 3;
                    double margin = 1.0 + Math.max(0.0, sf.expectedGd) * 0.45 + (rng.nextDouble() < 0.35 ? 1.0 : 0.0);
                    simGd[sf.homeIdx] += margin;
                    simGd[sf.awayIdx] -= margin;
                } else if (u < sf.drawCutoff) {
                    simPts[sf.homeIdx] += 1;
                    simPts[sf.awayIdx] += 1;
                } else {
                    simPts[sf.awayIdx] += 3;
                    double margin = 1.0 + Math.max(0.0, -sf.expectedGd) * 0.45 + (rng.nextDouble() < 0.30 ? 1.0 : 0.0);
                    simGd[sf.awayIdx] += margin;
                    simGd[sf.homeIdx] -= margin;
                }
            }

            java.util.Arrays.sort(order, (i1, i2) -> {
                int c = Integer.compare(simPts[i2], simPts[i1]);
                if (c != 0) return c;
                return Double.compare(simGd[i2], simGd[i1]);
            });

            for (int pos = 0; pos < n; pos++) {
                int idx = order[pos];
                sumPts[idx] += simPts[idx];
                sumGd[idx] += simGd[idx];
                int rank = pos + 1;
                if (rank == 1) titleHits[idx]++;
                if (rank <= 2) autoPromoHits[idx]++;
                else if (rank <= 6) playoffHits[idx]++;
                if (rank >= n - 2) relegationHits[idx]++;
            }
        }

        List<PredictedTableRow> predicted = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Team t = teams.get(i);
            LeagueStanding cur = currentById.get(t.getId());
            PredictedTableRow row = new PredictedTableRow();
            row.setTeamId(t.getId());
            row.setTeamName(t.getName());
            row.setShortName(t.getShortName());
            row.setColorHex(t.getPrimaryColorHex());
            row.setCurrentPosition(cur != null ? cur.getPosition() : i + 1);
            row.setCurrentPoints(cur != null ? cur.getPoints() : 0);
            row.setPredictedFinalPoints(Math.round((sumPts[i] / runs) * 10.0) / 10.0);
            row.setPredictedGoalDifference(Math.round((sumGd[i] / runs) * 10.0) / 10.0);
            row.setTitleProbability(Math.round(((double) titleHits[i] / runs) * 1000.0) / 10.0);
            row.setAutoPromotionProbability(Math.round(((double) autoPromoHits[i] / runs) * 1000.0) / 10.0);
            row.setPlayoffProbability(Math.round(((double) playoffHits[i] / runs) * 1000.0) / 10.0);
            row.setRelegationProbability(Math.round(((double) relegationHits[i] / runs) * 1000.0) / 10.0);
            predicted.add(row);
        }

        predicted.sort(Comparator.comparingDouble(PredictedTableRow::getPredictedFinalPoints).reversed()
                .thenComparing(Comparator.comparingDouble(PredictedTableRow::getPredictedGoalDifference).reversed())
                .thenComparing(PredictedTableRow::getTeamName));

        for (int i = 0; i < predicted.size(); i++) {
            int predPos = i + 1;
            PredictedTableRow row = predicted.get(i);
            row.setPredictedPosition(predPos);
            row.setPositionChange(row.getCurrentPosition() - predPos);
            row.setProjectedZone(zoneForPosition(predPos));
        }

        return predicted;
    }

    private static void appendForm(List<String> form, String res) {
        form.add(res);
        if (form.size() > 5) {
            form.remove(0);
        }
    }

    public static String zoneForPosition(int pos) {
        if (pos <= 2) return "AUTO_PROMOTION";
        if (pos <= 6) return "PLAYOFFS";
        if (pos >= 22) return "RELEGATION";
        return "MIDTABLE";
    }

    private static class SimFixture {
        final int homeIdx;
        final int awayIdx;
        final double homeWinCutoff;
        final double drawCutoff;
        final double expectedGd;

        SimFixture(int homeIdx, int awayIdx, double homeWinCutoff, double drawCutoff, double expectedGd) {
            this.homeIdx = homeIdx;
            this.awayIdx = awayIdx;
            this.homeWinCutoff = homeWinCutoff;
            this.drawCutoff = drawCutoff;
            this.expectedGd = expectedGd;
        }
    }
}
