package com.championship.predictor.android.ui;

import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;

import com.championship.predictor.android.AppStateViewModel;
import com.championship.predictor.android.R;
import com.championship.predictor.core.model.FactorBreakdown;
import com.championship.predictor.core.model.InjuryReport;
import com.championship.predictor.core.model.MatchPrediction;
import com.championship.predictor.core.model.NewsItem;
import com.championship.predictor.core.model.ScorelineProbability;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

import java.util.Locale;

public class MatchDetailBottomSheet extends BottomSheetDialogFragment {
    private static final String ARG_FIXTURE_ID = "fixture_id";

    public static MatchDetailBottomSheet newInstance(String fixtureId) {
        MatchDetailBottomSheet sheet = new MatchDetailBottomSheet();
        Bundle args = new Bundle();
        args.putString(ARG_FIXTURE_ID, fixtureId);
        sheet.setArguments(args);
        return sheet;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.bottom_sheet_match_detail, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        String fixtureId = getArguments() != null ? getArguments().getString(ARG_FIXTURE_ID, "") : "";
        AppStateViewModel viewModel = new ViewModelProvider(requireActivity()).get(AppStateViewModel.class);

        TextView tvMeta = view.findViewById(R.id.tvDetailMeta);
        TextView tvHeadline = view.findViewById(R.id.tvDetailHeadline);
        TextView tvNarrative = view.findViewById(R.id.tvDetailNarrative);
        TextView tvValue = view.findViewById(R.id.tvDetailValueNote);
        TextView tvStats = view.findViewById(R.id.tvDetailStatsBox);
        LinearLayout containerFactors = view.findViewById(R.id.containerFactors);
        TextView tvExtras = view.findViewById(R.id.tvDetailExtras);
        EditText etH = view.findViewById(R.id.etOddsH);
        EditText etD = view.findViewById(R.id.etOddsD);
        EditText etA = view.findViewById(R.id.etOddsA);
        Button btnSaveOdds = view.findViewById(R.id.btnSaveOdds);

        viewModel.getSnapshot().observe(getViewLifecycleOwner(), snap -> {
            if (snap == null) return;
            MatchPrediction match = null;
            for (MatchPrediction p : snap.roundPredictions) {
                if (fixtureId.equals(p.getFixtureId())) {
                    match = p;
                    break;
                }
            }
            if (match == null && snap.completedRoundCards != null) {
                for (MatchPrediction p : snap.completedRoundCards) {
                    if (fixtureId.equals(p.getFixtureId())) {
                        match = p;
                        break;
                    }
                }
            }
            if (match == null) return;

            boolean useMiles = snap.config == null || snap.config.isUseMiles();
            double dist = useMiles ? match.getTravelDistanceKm() * 0.621371 : match.getTravelDistanceKm();
            String distUnit = useMiles ? "mi" : "km";
            tvMeta.setText(String.format(Locale.UK, "%sRound %d • %s • Away trip %.0f %s%s",
                    match.isFinished() ? "FT • " : "",
                    match.getRound(), match.getStadiumName(), dist, distUnit,
                    match.isDerbyMatch() ? " • DERBY" : ""));
            if (match.isFinished()) {
                tvHeadline.setText(String.format(Locale.UK, "%s %d - %d %s  (Pred %d-%d)",
                        match.getHomeTeamName(), match.getActualHomeGoals(),
                        match.getActualAwayGoals(), match.getAwayTeamName(),
                        match.getPredictedHomeGoals(), match.getPredictedAwayGoals()));
            } else {
                tvHeadline.setText(String.format(Locale.UK, "%s %d - %d %s",
                        match.getHomeTeamName(), match.getPredictedHomeGoals(),
                        match.getPredictedAwayGoals(), match.getAwayTeamName()));
            }
            String lockBanner = "";
            if ("LOCKED".equals(match.getLedgerLockStatus())) {
                lockBanner = "\n🔒 LOCKED pre-kickoff (" + match.getLedgerLockTimestamp() + ") — frozen 1h before KO.";
            } else if ("LOGGED".equals(match.getLedgerLockStatus())) {
                lockBanner = "\n🔄 Provisional prediction (updated " + match.getLedgerLockTimestamp() + ") — locks permanently 1h before KO.";
            } else if ("GRADED".equals(match.getLedgerLockStatus())) {
                lockBanner = "\n🔒 Frozen before kickoff (" + match.getLedgerLockTimestamp() + ") & graded automatically at FT.";
            }
            tvNarrative.setText(match.getTacticalSummary() + lockBanner);
            tvValue.setText(match.getValueBetNote());

            if (match.isFinished()) {
                tvStats.setText(String.format(Locale.UK,
                        "Actual FT Score: %d - %d   •   Locked Pre-Kickoff Call: %d - %d [%s]\n"
                                + "Locked Model Probs (H/D/A): %.0f%% / %.0f%% / %.0f%%",
                        match.getActualHomeGoals(), match.getActualAwayGoals(),
                        match.getPredictedHomeGoals(), match.getPredictedAwayGoals(),
                        match.getGradeResult(),
                        match.getHomeWinProbability() * 100, match.getDrawProbability() * 100, match.getAwayWinProbability() * 100));
            } else {
                StringBuilder topScores = new StringBuilder();
                for (ScorelineProbability sp : match.getTopScorelines()) {
                    if (topScores.length() > 0) topScores.append("  |  ");
                    topScores.append(String.format(Locale.UK, "%d-%d (%.0f%%)",
                            sp.getHomeGoals(), sp.getAwayGoals(), sp.getProbability() * 100));
                }
                tvStats.setText(String.format(Locale.UK,
                        "Final H/D/A: %.0f%% / %.0f%% / %.0f%%\n"
                                + "Pure Model (pre-odds): %.0f%% / %.0f%% / %.0f%%\n"
                                + "Expected Goals: %.2f - %.2f  •  BTTS %.0f%%  •  Over 2.5 %.0f%%\n"
                                + "Top Scorelines: %s",
                        match.getHomeWinProbability() * 100, match.getDrawProbability() * 100, match.getAwayWinProbability() * 100,
                        match.getPureModelHomeProb() * 100, match.getPureModelDrawProb() * 100, match.getPureModelAwayProb() * 100,
                        match.getExpectedHomeGoals(), match.getExpectedAwayGoals(),
                        match.getBttsProbability() * 100, match.getOver25Probability() * 100,
                        topScores.toString()));
            }

            int oddsVis = match.isFinished() ? View.GONE : View.VISIBLE;
            etH.setVisibility(oddsVis);
            etD.setVisibility(oddsVis);
            etA.setVisibility(oddsVis);
            btnSaveOdds.setVisibility(oddsVis);

            containerFactors.removeAllViews();
            for (FactorBreakdown f : match.getFactors()) {
                TextView row = new TextView(requireContext());
                String side = f.getHomeAdvantageDelta() >= 0
                        ? match.getHomeShortName() + " +" + Math.round(f.getHomeAdvantageDelta() * 100)
                        : match.getAwayShortName() + " +" + Math.round(Math.abs(f.getHomeAdvantageDelta()) * 100);
                row.setText(f.getName() + "  [" + side + "]\n" + f.getExplanation());
                row.setTextColor(f.getHomeAdvantageDelta() >= 0 ? Color.parseColor("#A7F3D0") : Color.parseColor("#BAE6FD"));
                row.setTextSize(12f);
                row.setPadding(16, 12, 16, 12);
                row.setBackgroundResource(R.drawable.bg_pill);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = 10;
                row.setLayoutParams(lp);
                containerFactors.addView(row);
            }

            StringBuilder ext = new StringBuilder();
            ext.append("RECENT H2H:\n");
            if (match.getH2hRecentSummaries().isEmpty()) {
                ext.append("• No recent meetings recorded.\n");
            } else {
                for (String s : match.getH2hRecentSummaries()) {
                    ext.append("• ").append(s).append("\n");
                }
            }
            ext.append("\nINJURIES:\n");
            if (match.getHomeInjuries().isEmpty() && match.getAwayInjuries().isEmpty()) {
                ext.append("• No major reported absences.\n");
            } else {
                for (InjuryReport i : match.getHomeInjuries()) {
                    ext.append("• ").append(match.getHomeShortName()).append(": ")
                       .append(i.getPlayerName()).append(" (").append(i.getStatus()).append(" - ").append(i.getReason()).append(")\n");
                }
                for (InjuryReport i : match.getAwayInjuries()) {
                    ext.append("• ").append(match.getAwayShortName()).append(": ")
                       .append(i.getPlayerName()).append(" (").append(i.getStatus()).append(" - ").append(i.getReason()).append(")\n");
                }
            }
            if (!match.getRelatedNews().isEmpty()) {
                ext.append("\nCLUB NEWS:\n");
                for (NewsItem n : match.getRelatedNews()) {
                    ext.append("• ").append(n.getHeadline()).append(" (").append(n.getSource()).append(")\n");
                }
            }
            tvExtras.setText(ext.toString().trim());

            if (match.getBookmakerOdds() != null && etH.getText().toString().isEmpty()) {
                etH.setText(String.format(Locale.US, "%.2f", match.getBookmakerOdds().getHomeWinOdds()));
                etD.setText(String.format(Locale.US, "%.2f", match.getBookmakerOdds().getDrawOdds()));
                etA.setText(String.format(Locale.US, "%.2f", match.getBookmakerOdds().getAwayWinOdds()));
            }
        });

        btnSaveOdds.setOnClickListener(v -> {
            try {
                double oh = Double.parseDouble(etH.getText().toString().trim());
                double od = Double.parseDouble(etD.getText().toString().trim());
                double oa = Double.parseDouble(etA.getText().toString().trim());
                viewModel.updateFixtureOdds(fixtureId, "Custom Bookie", oh, od, oa);
                Toast.makeText(requireContext(), "Odds updated & recalculated", Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                Toast.makeText(requireContext(), "Enter valid decimal odds (> 1.01)", Toast.LENGTH_SHORT).show();
            }
        });
    }
}
