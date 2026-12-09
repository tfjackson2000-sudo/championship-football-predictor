package com.championship.predictor.android.ui;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.championship.predictor.android.AppStateViewModel;
import com.championship.predictor.android.R;
import com.championship.predictor.core.data.PredictorFacade;
import com.championship.predictor.core.model.MatchPrediction;
import com.championship.predictor.core.model.SelfLearningReport;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class PredictionsFragment extends Fragment {
    private AppStateViewModel viewModel;
    private FixtureAdapter adapter;
    private String filterMode = "ALL";
    private int sortIndex = 0; // 0=Kickoff, 1=FavFirst, 2=Confidence, 3=Upset, 4=xG, 5=A-Z
    private PredictorFacade.DashboardSnapshot latestSnapshot;
    private TextView tvRoundHeader;
    private TextView tvHeadlineStatsLabel;
    private TextView tvStatExact;
    private TextView tvStatResult;
    private TextView tvStatWrong;
    private Button btnAll, btnResults, btnUpset, btnValue, btnFav;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_predictions, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        viewModel = new ViewModelProvider(requireActivity()).get(AppStateViewModel.class);
        tvRoundHeader = view.findViewById(R.id.tvRoundHeader);
        tvHeadlineStatsLabel = view.findViewById(R.id.tvHeadlineStatsLabel);
        tvStatExact = view.findViewById(R.id.tvStatExact);
        tvStatResult = view.findViewById(R.id.tvStatResult);
        tvStatWrong = view.findViewById(R.id.tvStatWrong);
        View statsStrip = view.findViewById(R.id.headlineStatsStrip);
        if (statsStrip != null) {
            statsStrip.setOnClickListener(v -> {
                com.google.android.material.bottomnavigation.BottomNavigationView nav =
                        requireActivity().findViewById(R.id.bottomNav);
                if (nav != null) nav.setSelectedItemId(R.id.nav_intel);
            });
        }
        SwipeRefreshLayout swipe = view.findViewById(R.id.swipeRefresh);
        RecyclerView rv = view.findViewById(R.id.rvPredictions);

        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new FixtureAdapter(prediction ->
                MatchDetailBottomSheet.newInstance(prediction.getFixtureId())
                        .show(getParentFragmentManager(), "match_detail"));
        rv.setAdapter(adapter);

        swipe.setOnRefreshListener(() -> viewModel.syncLiveData());
        viewModel.isSyncing().observe(getViewLifecycleOwner(), busy -> swipe.setRefreshing(Boolean.TRUE.equals(busy)));

        btnAll = view.findViewById(R.id.chipAll);
        btnResults = view.findViewById(R.id.chipResults);
        btnUpset = view.findViewById(R.id.chipUpset);
        btnValue = view.findViewById(R.id.chipValue);
        btnFav = view.findViewById(R.id.chipFav);

        btnAll.setOnClickListener(v -> { filterMode = "ALL"; renderList(); });
        btnResults.setOnClickListener(v -> { filterMode = "RESULTS"; renderList(); });
        btnUpset.setOnClickListener(v -> { filterMode = "UPSET"; renderList(); });
        btnValue.setOnClickListener(v -> { filterMode = "VALUE"; renderList(); });
        btnFav.setOnClickListener(v -> { filterMode = "FAV"; renderList(); });
        updateFilterPillStyles();

        Spinner spSort = view.findViewById(R.id.spinnerPredSort);
        String[] sortLabels = {
                "Sort: Kickoff Time",
                "Sort: My Club First",
                "Sort: Highest Confidence",
                "Sort: Biggest Upset Risk",
                "Sort: Highest xG (Goals)",
                "Sort: Home Team (A–Z)"
        };
        spSort.setAdapter(new ArrayAdapter<>(requireContext(),
                android.R.layout.simple_spinner_dropdown_item, sortLabels));
        spSort.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View v, int position, long id) {
                sortIndex = position;
                renderList();
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });

        viewModel.getSnapshot().observe(getViewLifecycleOwner(), snap -> {
            latestSnapshot = snap;
            renderList();
        });
    }

    private void updateFilterPillStyles() {
        styleFilterBtn(btnAll, "ALL".equals(filterMode));
        styleFilterBtn(btnResults, "RESULTS".equals(filterMode));
        styleFilterBtn(btnUpset, "UPSET".equals(filterMode));
        styleFilterBtn(btnValue, "VALUE".equals(filterMode));
        styleFilterBtn(btnFav, "FAV".equals(filterMode));
    }

    private void styleFilterBtn(Button b, boolean active) {
        if (b == null) return;
        b.setBackgroundTintList(ColorStateList.valueOf(
                active ? Color.parseColor("#10B981") : Color.parseColor("#182640")));
        b.setTextColor(active ? Color.parseColor("#03150E") : Color.parseColor("#CBD5E1"));
    }

    private void renderList() {
        if (latestSnapshot == null) return;
        updateFilterPillStyles();
        int graded = latestSnapshot.liveGradedMatches;
        int pending = latestSnapshot.livePendingMatches > 0
                ? latestSnapshot.livePendingMatches
                : (latestSnapshot.roundPredictions != null ? latestSnapshot.roundPredictions.size() : 12);
        if (btnResults != null) {
            btnResults.setText(graded > 0 ? "Results (" + graded + ")" : "Results");
        }
        tvRoundHeader.setText("RESULTS".equals(filterMode)
                ? "Previous Results & Locked Predictions"
                : "Round " + latestSnapshot.currentRound + " Predictions & Results");

        if (graded > 0) {
            int exactCnt = latestSnapshot.liveExactCount;
            int hitCnt = latestSnapshot.liveCorrectCount;
            int wrongCnt = Math.max(0, graded - hitCnt);
            double wrongPct = Math.max(0.0, 100.0 - latestSnapshot.liveCorrectResultPercent);
            String rndBreak = (latestSnapshot.liveRoundBreakdown != null && !latestSnapshot.liveRoundBreakdown.isEmpty())
                    ? "  •  " + latestSnapshot.liveRoundBreakdown : "";
            tvHeadlineStatsLabel.setText(String.format(Locale.UK,
                    "🔒 Live Record (%d graded)%s", graded, rndBreak));
            tvStatExact.setText(String.format(Locale.UK, "%.1f%% (%d/%d)", latestSnapshot.liveExactScorePercent, exactCnt, graded));
            tvStatResult.setText(String.format(Locale.UK, "%.1f%% (%d/%d)", latestSnapshot.liveCorrectResultPercent, hitCnt, graded));
            tvStatWrong.setText(String.format(Locale.UK, "%.1f%% (%d/%d)", wrongPct, wrongCnt, graded));
        } else {
            tvHeadlineStatsLabel.setText(String.format(Locale.UK,
                    "🔒 Live Track Record (0 graded • %d pending)", pending));
            tvStatExact.setText("—");
            tvStatResult.setText("—");
            tvStatWrong.setText("—");
        }

        String favId = latestSnapshot.config != null ? latestSnapshot.config.getFavouriteTeamId() : "";
        List<MatchPrediction> filtered = new ArrayList<>();
        for (MatchPrediction p : latestSnapshot.roundPredictions) {
            if ("RESULTS".equals(filterMode) && !p.isFinished()) continue;
            if ("UPSET".equals(filterMode) && (p.isFinished() || !p.isUpsetAlert())) continue;
            if ("VALUE".equals(filterMode) && (p.isFinished() || p.getValueBetNote() == null || !p.getValueBetNote().startsWith("Value Edge"))) continue;
            if ("FAV".equals(filterMode) && !favId.equals(p.getHomeTeamId()) && !favId.equals(p.getAwayTeamId())) continue;
            filtered.add(p);
        }
        filtered.sort((a, b) -> {
            // Finished matches ALWAYS sit below upcoming matches, sorted newest-first!
            if (a.isFinished() != b.isFinished()) {
                return Boolean.compare(a.isFinished(), b.isFinished());
            }
            if (a.isFinished() && b.isFinished()) {
                String ka = a.getKickoffIso() != null ? a.getKickoffIso() : "";
                String kb = b.getKickoffIso() != null ? b.getKickoffIso() : "";
                return kb.compareTo(ka);
            }
            if (sortIndex == 1) {
                int af = (favId.equals(a.getHomeTeamId()) || favId.equals(a.getAwayTeamId())) ? 0 : 1;
                int bf = (favId.equals(b.getHomeTeamId()) || favId.equals(b.getAwayTeamId())) ? 0 : 1;
                if (af != bf) return Integer.compare(af, bf);
            } else if (sortIndex == 2) {
                return Integer.compare(b.getConfidenceScore(), a.getConfidenceScore());
            } else if (sortIndex == 3) {
                int c = Boolean.compare(b.isUpsetAlert(), a.isUpsetAlert());
                return c != 0 ? c : Integer.compare(a.getConfidenceScore(), b.getConfidenceScore());
            } else if (sortIndex == 4) {
                return Double.compare(b.getExpectedHomeGoals() + b.getExpectedAwayGoals(),
                        a.getExpectedHomeGoals() + a.getExpectedAwayGoals());
            } else if (sortIndex == 5) {
                return a.getHomeTeamName().compareTo(b.getHomeTeamName());
            }
            String ka = a.getKickoffIso() != null ? a.getKickoffIso() : "";
            String kb = b.getKickoffIso() != null ? b.getKickoffIso() : "";
            int c = ka.compareTo(kb);
            return c != 0 ? c : a.getHomeTeamName().compareTo(b.getHomeTeamName());
        });
        boolean useMiles = latestSnapshot.config == null || latestSnapshot.config.isUseMiles();
        boolean useFrac = latestSnapshot.config != null && latestSnapshot.config.isUseFractionalOdds();
        adapter.submitList(filtered, favId, useMiles, useFrac);
    }
}
