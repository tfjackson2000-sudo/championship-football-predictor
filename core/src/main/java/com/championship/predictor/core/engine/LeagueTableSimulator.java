package com.championship.predictor.core.engine;

import com.championship.predictor.core.model.Fixture;
import com.championship.predictor.core.model.InjuryReport;
import com.championship.predictor.core.model.LeagueDataset;
import com.championship.predictor.core.model.LeagueStanding;
import com.championship.predictor.core.model.MatchResult;
import com.championship.predictor.core.model.PredictedTableRow;
import com.championship.predictor.core.model.PredictorConfig;
import com.championship.predictor.core.model.RemainingFixture;
import com.championship.predictor.core.model.SelfLearningReport;
import com.championship.predictor.core.model.TableHorizon;
import com.championship.predictor.core.model.Team;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Computes the official current 24-team EFL Championship league table AND executes a
 * multi-horizon Monte Carlo simulation (After Next Round + End of Each Month + Final Table)
 * using the 2026/27 expanded playoff rules (1st–2nd Auto Promotion, 3rd–8th Playoffs, 22nd–24th Relegation).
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
                s.setPoints(Math.max(0, s.getPoints() - Math.abs(deductions.get(s.getTeamId()))));
            }
            s.setGoalDifference(s.getGoalsFor() - s.getGoalsAgainst());
            s.setPointsPerGame(s.getPlayed() > 0
                    ? Math.round(((double) s.getPoints() / s.getPlayed()) * 100.0) / 100.0 : 0.0);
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
        List<TableHorizon> horizons = simulateAllHorizons(dataset, currentTable, engine, config);
        return horizons.isEmpty() ? new ArrayList<>() : horizons.get(horizons.size() - 1).getRows();
    }

    public List<TableHorizon> simulateAllHorizons(LeagueDataset dataset,
                                                  List<LeagueStanding> currentTable,
                                                  ChampionshipPredictionEngine engine,
                                                  PredictorConfig config) {
        return simulateAllHorizons(dataset, currentTable, engine, null, config);
    }

    /**
     * Single-pass multi-horizon Monte Carlo simulation:
     * Produces projected 24-team tables After Next Round, at the End of Every Month through April,
     * and the Final Full-Season Table (May) in one fast, mutually consistent pass.
     */
    public List<TableHorizon> simulateAllHorizons(LeagueDataset dataset,
                                                  List<LeagueStanding> currentTable,
                                                  ChampionshipPredictionEngine engine,
                                                  SelfLearningReport learning,
                                                  PredictorConfig config) {
        List<Team> teams = dataset.getTeams();
        int n = teams.size();
        Map<String, Integer> teamIndex = new HashMap<>();
        Map<String, LeagueStanding> currentById = new HashMap<>();
        for (int i = 0; i < n; i++) teamIndex.put(teams.get(i).getId(), i);
        for (LeagueStanding s : currentTable) currentById.put(s.getTeamId(), s);

        // Precompute lightweight ratings once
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

        // Build chronologically ordered remaining fixtures (prefer real ESPN scheduled dates!)
        List<SimFixture> ordered = new ArrayList<>();
        if (dataset.getRemainingFixtures() != null && dataset.getRemainingFixtures().size() >= 24) {
            List<RemainingFixture> sortedRem = new ArrayList<>(dataset.getRemainingFixtures());
            sortedRem.sort(Comparator.comparing(r -> r.getDateIso() != null ? r.getDateIso() : "2027-05-01"));
            for (RemainingFixture rf : sortedRem) {
                Integer hi = teamIndex.get(rf.getHomeTeamId());
                Integer ai = teamIndex.get(rf.getAwayTeamId());
                if (hi == null || ai == null) continue;
                Team home = teams.get(hi), away = teams.get(ai);
                double[] p = engine.quickWinDrawAwayProbabilities(home, away, formMap, homeMap, awayMap,
                        injuryMap.getOrDefault(home.getId(), 0.0), injuryMap.getOrDefault(away.getId(), 0.0), learning, config);
                ordered.add(new SimFixture(hi, ai, p[0], p[0] + p[1], p[3] - p[4],
                        rf.getDateIso() != null ? rf.getDateIso() : "2027-05-01"));
            }
        } else {
            // Fallback: upcoming 12 fixtures first, then remaining double-round-robin spread evenly across Dec..May
            Set<String> seen = new HashSet<>();
            for (MatchResult r : dataset.getSeasonResults()) seen.add(r.getHomeTeamId() + "|" + r.getAwayTeamId());

            for (Fixture f : dataset.getUpcomingRoundFixtures()) {
                String k = f.getHomeTeamId() + "|" + f.getAwayTeamId();
                if (seen.contains(k)) continue;
                Integer hi = teamIndex.get(f.getHomeTeamId());
                Integer ai = teamIndex.get(f.getAwayTeamId());
                if (hi == null || ai == null) continue;
                seen.add(k);
                Team home = teams.get(hi), away = teams.get(ai);
                double[] p = engine.quickWinDrawAwayProbabilities(home, away, formMap, homeMap, awayMap,
                        injuryMap.getOrDefault(home.getId(), 0.0), injuryMap.getOrDefault(away.getId(), 0.0), learning, config);
                String d = f.getKickoffIso() != null && f.getKickoffIso().length() >= 10 ? f.getKickoffIso().substring(0, 10) : "2026-12-05";
                ordered.add(new SimFixture(hi, ai, p[0], p[0] + p[1], p[3] - p[4], d));
            }
            List<int[]> unplayed = new ArrayList<>();
            for (int h = 0; h < n; h++) {
                for (int a = 0; a < n; a++) {
                    if (h == a) continue;
                    String k = teams.get(h).getId() + "|" + teams.get(a).getId();
                    if (!seen.contains(k)) unplayed.add(new int[]{h, a});
                }
            }
            LocalDate start = LocalDate.of(2026, 12, 12);
            int total = Math.max(1, unplayed.size());
            for (int idx = 0; idx < unplayed.size(); idx++) {
                int h = unplayed.get(idx)[0], a = unplayed.get(idx)[1];
                Team home = teams.get(h), away = teams.get(a);
                double[] p = engine.quickWinDrawAwayProbabilities(home, away, formMap, homeMap, awayMap,
                        injuryMap.getOrDefault(home.getId(), 0.0), injuryMap.getOrDefault(away.getId(), 0.0), learning, config);
                LocalDate est = start.plusDays((long) ((double) idx / total * 140.0));
                ordered.add(new SimFixture(h, a, p[0], p[0] + p[1], p[3] - p[4], est.toString()));
            }
        }

        // Build milestone cutoffs: After Next Round + each distinct month until end of season + Final
        List<Milestone> milestones = buildMilestones(ordered, dataset.getCurrentRound());
        int mCount = milestones.size();
        int[] basePts = new int[n];
        int[] baseGd = new int[n];
        for (int i = 0; i < n; i++) {
            LeagueStanding st = currentById.get(teams.get(i).getId());
            basePts[i] = st != null ? st.getPoints() : 0;
            baseGd[i] = st != null ? st.getGoalDifference() : 0;
        }

        double[][] sumPts = new double[mCount][n];
        double[][] sumGd = new double[mCount][n];
        int[][] titleHits = new int[mCount][n];
        int[][] promoHits = new int[mCount][n];
        int[][] playoffHits = new int[mCount][n];
        int[][] relHits = new int[mCount][n];

        int runs = config.getMonteCarloRuns();
        long seed = 202627L
                ^ (dataset.getSeasonResults().size() * 31L)
                ^ (dataset.getInjuries().size() * 131L)
                ^ Double.doubleToLongBits(config.getFormWeight() + config.getHomeAwayWeight()
                + (config.isEnableEloPower() ? 1 : 0) + (config.isEnableWeatherClimate() ? 2 : 0)
                + (config.isEnableInjuries() ? 4 : 0) + (config.isEnableManagerBounce() ? 8 : 0));
        Random rng = new Random(seed);

        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) order[i] = i;
        int[] simPts = new int[n];
        double[] simGd = new double[n];

        for (int r = 0; r < runs; r++) {
            for (int i = 0; i < n; i++) {
                simPts[i] = basePts[i];
                simGd[i] = baseGd[i];
            }

            int mIdx = 0;
            for (int fIdx = 0; fIdx < ordered.size(); fIdx++) {
                SimFixture sf = ordered.get(fIdx);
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

                int playedSoFar = fIdx + 1;
                while (mIdx < mCount && playedSoFar >= milestones.get(mIdx).fixtureCount) {
                    recordSnapshot(order, simPts, simGd, n,
                            sumPts[mIdx], sumGd[mIdx], titleHits[mIdx], promoHits[mIdx], playoffHits[mIdx], relHits[mIdx]);
                    mIdx++;
                }
            }
            while (mIdx < mCount) {
                recordSnapshot(order, simPts, simGd, n,
                        sumPts[mIdx], sumGd[mIdx], titleHits[mIdx], promoHits[mIdx], playoffHits[mIdx], relHits[mIdx]);
                mIdx++;
            }
        }

        List<TableHorizon> results = new ArrayList<>();
        for (int m = 0; m < mCount; m++) {
            Milestone ms = milestones.get(m);
            List<PredictedTableRow> rows = new ArrayList<>();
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
                row.setPredictedFinalPoints(Math.round((sumPts[m][i] / runs) * 10.0) / 10.0);
                row.setPredictedGoalDifference(Math.round((sumGd[m][i] / runs) * 10.0) / 10.0);
                row.setTitleProbability(Math.round(((double) titleHits[m][i] / runs) * 1000.0) / 10.0);
                row.setAutoPromotionProbability(Math.round(((double) promoHits[m][i] / runs) * 1000.0) / 10.0);
                row.setPlayoffProbability(Math.round(((double) playoffHits[m][i] / runs) * 1000.0) / 10.0);
                row.setRelegationProbability(Math.round(((double) relHits[m][i] / runs) * 1000.0) / 10.0);
                rows.add(row);
            }
            rows.sort(Comparator.comparingDouble(PredictedTableRow::getPredictedFinalPoints).reversed()
                    .thenComparing(Comparator.comparingDouble(PredictedTableRow::getPredictedGoalDifference).reversed())
                    .thenComparing(PredictedTableRow::getTeamName));
            for (int i = 0; i < rows.size(); i++) {
                int predPos = i + 1;
                rows.get(i).setPredictedPosition(predPos);
                rows.get(i).setPositionChange(rows.get(i).getCurrentPosition() - predPos);
                rows.get(i).setProjectedZone(zoneForPosition(predPos));
            }
            results.add(new TableHorizon(ms.id, ms.label, ms.cutoffIso, ms.fixtureCount, rows));
        }

        return results;
    }

    private void recordSnapshot(Integer[] order, int[] simPts, double[] simGd, int n,
                                double[] sumPts, double[] sumGd,
                                int[] titleHits, int[] promoHits, int[] playoffHits, int[] relHits) {
        Arrays.sort(order, (i1, i2) -> {
            int c = Integer.compare(simPts[i2], simPts[i1]);
            return c != 0 ? c : Double.compare(simGd[i2], simGd[i1]);
        });
        for (int pos = 0; pos < n; pos++) {
            int idx = order[pos];
            sumPts[idx] += simPts[idx];
            sumGd[idx] += simGd[idx];
            int rank = pos + 1;
            if (rank == 1) titleHits[idx]++;
            if (rank <= 2) promoHits[idx]++;
            else if (rank <= 8) playoffHits[idx]++; // Expanded 2026/27 Playoffs: 3rd to 8th!
            if (rank >= n - 2) relHits[idx]++;
        }
    }

    private List<Milestone> buildMilestones(List<SimFixture> ordered, int currentRound) {
        List<Milestone> list = new ArrayList<>();
        if (ordered.isEmpty()) return list;

        int nextRoundCount = Math.min(12, ordered.size());
        list.add(new Milestone("NEXT_ROUND", "After Round " + currentRound, ordered.get(nextRoundCount - 1).dateIso, nextRoundCount));

        // Group end-of-month milestones across remaining season
        Map<String, Integer> lastIdxByYm = new LinkedHashMap<>();
        for (int i = 0; i < ordered.size(); i++) {
            String d = ordered.get(i).dateIso;
            if (d != null && d.length() >= 7) {
                lastIdxByYm.put(d.substring(0, 7), i + 1);
            }
        }
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("MMM yyyy", Locale.UK);
        int lastTotal = ordered.size();
        for (Map.Entry<String, Integer> e : lastIdxByYm.entrySet()) {
            int count = e.getValue();
            if (count <= nextRoundCount) continue;
            if (count == lastTotal) continue; // Handled by FINAL
            String ym = e.getKey();
            String pretty = ym;
            try { pretty = "End of " + YearMonth.parse(ym).format(fmt); } catch (Exception ignored) {}
            list.add(new Milestone(ym, pretty, ym + "-31", count));
        }

        list.add(new Milestone("FINAL", "Final Table (46 Games)", ordered.get(lastTotal - 1).dateIso, lastTotal));
        return list;
    }

    private static void appendForm(List<String> form, String res) {
        form.add(res);
        if (form.size() > 5) form.remove(0);
    }

    /** 2026/27 EFL Championship zones: 1–2 Automatic Promotion, 3–8 Expanded Playoffs, 22–24 Relegation. */
    public static String zoneForPosition(int pos) {
        if (pos <= 2) return "AUTO_PROMOTION";
        if (pos <= 8) return "PLAYOFFS";
        if (pos >= 22) return "RELEGATION";
        return "MIDTABLE";
    }

    private static class Milestone {
        final String id, label, cutoffIso;
        final int fixtureCount;
        Milestone(String id, String label, String cutoffIso, int fixtureCount) {
            this.id = id; this.label = label; this.cutoffIso = cutoffIso; this.fixtureCount = fixtureCount;
        }
    }

    private static class SimFixture {
        final int homeIdx, awayIdx;
        final double homeWinCutoff, drawCutoff, expectedGd;
        final String dateIso;
        SimFixture(int homeIdx, int awayIdx, double homeWinCutoff, double drawCutoff, double expectedGd, String dateIso) {
            this.homeIdx = homeIdx; this.awayIdx = awayIdx;
            this.homeWinCutoff = homeWinCutoff; this.drawCutoff = drawCutoff;
            this.expectedGd = expectedGd; this.dateIso = dateIso;
        }
    }
}
