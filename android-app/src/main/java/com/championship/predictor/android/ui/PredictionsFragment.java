package com.championship.predictor.android.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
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
        boolean useMiles = latestSnapshot.config == null || latestSnapshot.config.isUseMiles();
        boolean useFrac = latestSnapshot.config != null && latestSnapshot.config.isUseFractionalOdds();
        adapter.submitList(filtered, favId, useMiles, useFrac);
    }
}
