package com.championship.predictor.android.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.championship.predictor.android.AppStateViewModel;
import com.championship.predictor.android.R;
import com.championship.predictor.core.model.InjuryReport;
import com.championship.predictor.core.model.NewsItem;
import com.championship.predictor.core.model.PredictorConfig;
import com.championship.predictor.core.model.SelfLearningReport;
import com.championship.predictor.core.model.Team;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class IntelligenceFragment extends Fragment {
    private static final String[] MODEL_IDS = {
            "ADAPTIVE_LEARNER", "BALANCED", "FORM_MOMENTUM", "ELO_POWER", "FORTRESS_TRAVEL", "WEATHER_GRIT"
    };
    private static final String[] MODEL_LABELS = {
            "Adaptive Self-Learner (Auto-Calibrated)",
            "Balanced 18-Factor Hybrid",
            "Form & Momentum Hunter",
            "Elo & Pure Class",
            "Home Fortress & Travel Grind",
            "Weather, Set-Pieces & Grit"
    };
    private PredictorConfig latestConfig = new PredictorConfig();
    private boolean updatingSwitch = false;
    private boolean updatingModelSpinner = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_intel, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        AppStateViewModel viewModel = new ViewModelProvider(requireActivity()).get(AppStateViewModel.class);

        Button btnLearning = view.findViewById(R.id.btnModeLearning);
        Button btnIntel = view.findViewById(R.id.btnModeAutoIntel);
        View panelLearning = view.findViewById(R.id.panelLearning);
        View panelAutoIntel = view.findViewById(R.id.panelAutoIntel);

        Switch swSelfLearn = view.findViewById(R.id.swSelfLearningQuick);
        Spinner spModelProfile = view.findViewById(R.id.spModelProfile);
        TextView tvLearningKpis = view.findViewById(R.id.tvLearningKpis);
        TextView tvLearningTrends = view.findViewById(R.id.tvLearningTrends);
        TextView tvLearningAudit = view.findViewById(R.id.tvLearningAudit);

        ArrayAdapter<String> modelAdapter = new ArrayAdapter<>(requireContext(),
                android.R.layout.simple_spinner_item, MODEL_LABELS);
        modelAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spModelProfile.setAdapter(modelAdapter);
        spModelProfile.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View v, int position, long id) {
                if (updatingModelSpinner || position < 0 || position >= MODEL_IDS.length) return;
                String chosen = MODEL_IDS[position];
                if (!chosen.equals(latestConfig.getActiveModelProfile())) {
                    viewModel.applyModelProfile(chosen);
                }
            }
            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        TextView tvInj = view.findViewById(R.id.tvAutoInjuriesList);
        TextView tvNews = view.findViewById(R.id.tvAutoNewsList);
        TextView tvMgrs = view.findViewById(R.id.tvAutoManagersList);

        btnLearning.setOnClickListener(v -> {
            panelLearning.setVisibility(View.VISIBLE);
            panelAutoIntel.setVisibility(View.GONE);
        });
        btnIntel.setOnClickListener(v -> {
            panelLearning.setVisibility(View.GONE);
            panelAutoIntel.setVisibility(View.VISIBLE);
        });

        swSelfLearn.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (updatingSwitch) return;
            PredictorConfig c = latestConfig.copy();
            c.setEnableSelfLearning(isChecked);
            viewModel.updateConfig(c);
        });

        viewModel.getSnapshot().observe(getViewLifecycleOwner(), snap -> {
            if (snap == null) return;
            if (snap.config != null) {
                latestConfig = snap.config.copy();
                updatingSwitch = true;
                swSelfLearn.setChecked(latestConfig.isEnableSelfLearning());
                updatingSwitch = false;
                updatingModelSpinner = true;
                String curProfile = latestConfig.getActiveModelProfile();
                for (int i = 0; i < MODEL_IDS.length; i++) {
                    if (MODEL_IDS[i].equals(curProfile)) {
                        spModelProfile.setSelection(i, false);
                        break;
                    }
                }
                updatingModelSpinner = false;
            }

            // Render Self-Learning & Accuracy Report (Strictly Since App Launch • 02/12/2026 • Round 19+)
            SelfLearningReport lr = snap.learningReport;
            if (lr != null && lr.postLaunchOnly && lr.matchesEvaluated > 0) {
                tvLearningKpis.setText(String.format(Locale.UK,
                        "Verdict: [%s]\n%s\n\n"
                                + "Since App Launch (02/12/2026): %d Real Locked Matches\n"
                                + "Outcome Accuracy: %.1f%% (%d/%d)   •   High-Conf: %.1f%%\n"
                                + "Online Learned vs Baseline Brier: %.3f vs %.3f (Random = 0.667)\n"
                                + "Exact Score: %.1f%%   •   Close Score: %.1f%%\n"
                                + "Learned Home Bias: %+.3f   •   Goals Tempo: %.2fx",
                        lr.learningVerdict, lr.learningVerdictSummary,
                        lr.matchesEvaluated, lr.outcomeAccuracyPercent, lr.outcomesCorrect, lr.matchesEvaluated,
                        lr.highConfidenceAccuracyPercent, lr.learnedOverallBrier, lr.baselineOverallBrier,
                        lr.exactScorePercent, lr.closeScorePercent,
                        lr.homeAdvantageCorrection, lr.goalsTempoMultiplier));

                StringBuilder tr = new StringBuilder();
                if (snap.liveLedgerSummary != null && !snap.liveLedgerSummary.isEmpty()) {
                    tr.append(snap.liveLedgerSummary).append("\n\n");
                }
                if (!lr.modelComparisons.isEmpty()) {
                    tr.append("COMPETING PREDICTION MODELS ARENA (OVER TIME):\n");
                    tr.append(lr.leadingModelSummary).append("\n");
                    for (int i = 0; i < lr.modelComparisons.size(); i++) {
                        SelfLearningReport.ModelComparisonEntry m = lr.modelComparisons.get(i);
                        String badge = m.recommendedLeader ? " [LEADER]" : "";
                        String active = m.modelId.equals(latestConfig.getActiveModelProfile()) ? " *ACTIVE*" : "";
                        tr.append(String.format(Locale.UK, "#%d %s%s%s: %.1f%% acc | Brier %.3f | Latest %.1f%% (Δ %+.1f%%)\n",
                                i + 1, m.modelName, badge, active,
                                m.outcomeAccuracyPercent, m.brierScore, m.recentAccuracyPercent, m.trendDeltaAccuracy));
                    }
                    tr.append("\n");
                }
                if (lr.harshWeatherMatches > 0 && lr.dryWeatherMatches > 0) {
                    tr.append(String.format(Locale.UK,
                            "2026/27 REAL WEATHER SPLIT:\n• Wet/Windy/Cold (%d games): %.2f goals/g, %.1f%% Home Wins\n• Dry/Mild (%d games): %.2f goals/g, %.1f%% Home Wins\n\n",
                            lr.harshWeatherMatches, lr.harshAvgGoals, lr.harshHomeWinPercent,
                            lr.dryWeatherMatches, lr.dryAvgGoals, lr.dryHomeWinPercent));
                }
                tr.append("LEARNING TREND OVER TIME (ROUND BLOCKS):\n");
                for (SelfLearningReport.LearningTrendBlock b : lr.learningTrendBlocks) {
                    tr.append(String.format(Locale.UK, "• %s (%d games): Learned %.1f%% (Brier %.3f) vs Base %.1f%% (%.3f) [Δ %+.3f]\n",
                            b.label, b.matches, b.learnedAccuracyPercent, b.learnedBrier,
                            b.baselineAccuracyPercent, b.baselineBrier, b.brierImprovement));
                }

                if (!lr.tableBacktests.isEmpty()) {
                    tr.append("\nHISTORICAL LEAGUE TABLE BACKTESTS (PAST PRED vs ACTUAL):\n");
                    for (SelfLearningReport.HistoricalTableBacktest bt : lr.tableBacktests) {
                        tr.append(String.format(Locale.UK, "• %s: Avg Rank Error ±%.2f | Corr ρ=%.3f | Zone Acc %.1f%% | Within ±2: %d/24\n",
                                bt.label, bt.meanRankError, bt.spearmanCorrelation, bt.zoneAccuracyPercent, bt.withinTwoRanksHits));
                    }
                    SelfLearningReport.HistoricalTableBacktest primaryBt = lr.tableBacktests.get(0);
                    tr.append("\n24-CLUB TABLE AUDIT (").append(primaryBt.label).append("):\n");
                    for (SelfLearningReport.TableComparisonRow row : primaryBt.rows) {
                        String diff = row.rankError == 0 ? "EXACT"
                                : (row.rankError > 0 ? "▲+" + row.rankError : "▼" + row.rankError);
                        tr.append(String.format(Locale.UK, "#%2d (Pred #%2d, %5s) %-18s Act %2d vs Pred %4.1f\n",
                                row.actualPosition, row.predictedPosition, diff,
                                row.shortName + " " + row.teamName.substring(0, Math.min(13, row.teamName.length())),
                                row.actualPoints, row.predictedPoints));
                    }
                }

                tr.append("\nKEY INSIGHTS:\n");
                for (String ins : lr.learnedInsights) tr.append("• ").append(ins).append("\n");

                tr.append("\nFACTOR SKILL & LEARNED WEIGHTS:\n");
                for (SelfLearningReport.FactorSkill f : lr.factorSkills) {
                    tr.append(String.format(Locale.UK, "• %s: %.1f%% hit (%d games) -> %.2fx [%s]\n",
                            f.factorName, f.hitRatePercent, f.decisiveMatches, f.learnedMultiplier, f.status));
                }
                if (!lr.topOverperformers.isEmpty()) {
                    tr.append("\nBEATING MODEL (BOOSTED):\n");
                    for (SelfLearningReport.ClubBias b : lr.topOverperformers) {
                        tr.append(String.format(Locale.UK, "• %s: %.2f actual vs %.2f exp PPG (%+.2f)\n",
                                b.teamName, b.actualPpg, b.expectedPpg, b.appliedAdjustment));
                    }
                }
                if (!lr.topUnderperformers.isEmpty()) {
                    tr.append("\nUNDERPERFORMING MODEL (TEMPERED):\n");
                    for (SelfLearningReport.ClubBias b : lr.topUnderperformers) {
                        tr.append(String.format(Locale.UK, "• %s: %.2f actual vs %.2f exp PPG (%+.2f)\n",
                                b.teamName, b.actualPpg, b.expectedPpg, b.appliedAdjustment));
                    }
                }
                tvLearningTrends.setText(tr.toString().trim());

                StringBuilder au = new StringBuilder();
                int lim = Math.min(36, lr.recentAudits.size());
                for (int i = 0; i < lim; i++) {
                    SelfLearningReport.BacktestMatchEntry e = lr.recentAudits.get(i);
                    String mark = e.exactScoreCorrect ? "[EXACT]" : (e.outcomeCorrect ? "[HIT]  " : "[MISS] ");
                    String wTag = e.weatherTag != null ? e.weatherTag : "DRY";
                    String ukDate = (e.dateIso != null && e.dateIso.length() >= 10)
                            ? e.dateIso.substring(8, 10) + "/" + e.dateIso.substring(5, 7) + "/" + e.dateIso.substring(0, 4)
                            : (e.dateIso != null ? e.dateIso : "");
                    au.append(String.format(Locale.UK, "%s %s [%s] %s vs %s\n        Pred %d-%d (%s) | Act %d-%d (%s)\n",
                            mark, ukDate, wTag, e.homeTeamName, e.awayTeamName,
                            e.predictedHomeGoals, e.predictedAwayGoals, e.predictedOutcome,
                            e.actualHomeGoals, e.actualAwayGoals, e.actualOutcome));
                }
                tvLearningAudit.setText(au.toString().trim());
            } else {
                tvLearningKpis.setText("Syncing live post-launch fixtures (since 02/12/2026 • Round 19+)...");
                tvLearningTrends.setText("Waiting for live post-launch sync...");
                tvLearningAudit.setText("Waiting for live post-launch sync...");
            }

            // Render Live Auto-Intel
            Map<String, String> clubNames = new HashMap<>();
            List<Team> sortedTeams = new ArrayList<>(snap.teams);
            sortedTeams.sort(Comparator.comparing(Team::getName));
            for (Team t : sortedTeams) clubNames.put(t.getId(), t.getName());

            StringBuilder injSb = new StringBuilder();
            if (snap.allInjuries == null || snap.allInjuries.isEmpty()) {
                injSb.append("No active injuries or suspensions detected by live feeds.");
            } else {
                for (InjuryReport i : snap.allInjuries) {
                    injSb.append(String.format(Locale.UK, "• %s (%s) [%s, %d/10]\n   %s\n\n",
                            i.getPlayerName(), clubNames.getOrDefault(i.getTeamId(), i.getTeamId()),
                            i.getStatus(), i.getImpactRating(), i.getReason()));
                }
            }
            tvInj.setText(injSb.toString().trim());

            StringBuilder newsSb = new StringBuilder();
            if (snap.allNews == null || snap.allNews.isEmpty()) {
                newsSb.append("Syncing live BBC Sport & ESPN Championship headlines...");
            } else {
                int limit = Math.min(20, snap.allNews.size());
                for (int i = 0; i < limit; i++) {
                    NewsItem n = snap.allNews.get(i);
                    newsSb.append(String.format(Locale.UK, "• [%s] %s\n   %s • %s (%+.2f)\n\n",
                            clubNames.getOrDefault(n.getTeamId(), n.getTeamId()),
                            n.getHeadline(), n.getSource(), n.getCategory(), n.getSentimentImpact()));
                }
            }
            tvNews.setText(newsSb.toString().trim());

            StringBuilder mgrSb = new StringBuilder();
            for (Team t : sortedTeams) {
                String tag = t.isCaretakerOrUnderPressure() ? " [Pressure/Interim]"
                        : (t.getManagerMatchesInCharge() <= 6 ? " [New Manager Bounce]" : "");
                mgrSb.append(String.format(Locale.UK, "• %s: %s (Game #%d)%s\n",
                        t.getName(), t.getManagerName(), t.getManagerMatchesInCharge(), tag));
            }
            tvMgrs.setText(mgrSb.toString().trim());
        });
    }
}
