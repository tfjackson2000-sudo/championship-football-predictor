package com.championship.predictor.android.ui;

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

import java.util.ArrayList;
import java.util.List;

public class PredictionsFragment extends Fragment {
    private AppStateViewModel viewModel;
    private FixtureAdapter adapter;
    private String filterMode = "ALL";
    private int sortIndex = 0; // 0=Kickoff, 1=FavFirst, 2=Confidence, 3=Upset, 4=xG, 5=A-Z
    private PredictorFacade.DashboardSnapshot latestSnapshot;
    private TextView tvRoundHeader;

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
        SwipeRefreshLayout swipe = view.findViewById(R.id.swipeRefresh);
        RecyclerView rv = view.findViewById(R.id.rvPredictions);

        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new FixtureAdapter(prediction ->
                MatchDetailBottomSheet.newInstance(prediction.getFixtureId())
                        .show(getParentFragmentManager(), "match_detail"));
        rv.setAdapter(adapter);

        swipe.setOnRefreshListener(() -> viewModel.syncLiveData());
        viewModel.isSyncing().observe(getViewLifecycleOwner(), busy -> swipe.setRefreshing(Boolean.TRUE.equals(busy)));

        Button btnAll = view.findViewById(R.id.chipAll);
        Button btnUpset = view.findViewById(R.id.chipUpset);
        Button btnValue = view.findViewById(R.id.chipValue);
        Button btnFav = view.findViewById(R.id.chipFav);

        btnAll.setOnClickListener(v -> { filterMode = "ALL"; renderList(); });
        btnUpset.setOnClickListener(v -> { filterMode = "UPSET"; renderList(); });
        btnValue.setOnClickListener(v -> { filterMode = "VALUE"; renderList(); });
        btnFav.setOnClickListener(v -> { filterMode = "FAV"; renderList(); });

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

    private void renderList() {
        if (latestSnapshot == null) return;
        tvRoundHeader.setText("Round " + latestSnapshot.currentRound + " Match Predictions");
        String favId = latestSnapshot.config != null ? latestSnapshot.config.getFavouriteTeamId() : "";
        List<MatchPrediction> filtered = new ArrayList<>();
        for (MatchPrediction p : latestSnapshot.roundPredictions) {
            if ("UPSET".equals(filterMode) && !p.isUpsetAlert()) continue;
            if ("VALUE".equals(filterMode) && (p.getValueBetNote() == null || !p.getValueBetNote().startsWith("Value Edge"))) continue;
            if ("FAV".equals(filterMode) && !favId.equals(p.getHomeTeamId()) && !favId.equals(p.getAwayTeamId())) continue;
            filtered.add(p);
        }
        filtered.sort((a, b) -> {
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
