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

import com.championship.predictor.android.AppStateViewModel;
import com.championship.predictor.android.R;
import com.championship.predictor.core.data.PredictorFacade;

public class LeagueTableFragment extends Fragment {
    private boolean showPredicted = false;
    private TableAdapter adapter;
    private TextView tvHeader;
    private TextView tvSubtitle;
    private PredictorFacade.DashboardSnapshot latestSnapshot;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_league_table, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        AppStateViewModel viewModel = new ViewModelProvider(requireActivity()).get(AppStateViewModel.class);
        Button btnCurrent = view.findViewById(R.id.btnModeCurrent);
        Button btnPredicted = view.findViewById(R.id.btnModePredicted);
        tvHeader = view.findViewById(R.id.tvTableHeader);
        tvSubtitle = view.findViewById(R.id.tvTableSubtitle);
        RecyclerView rv = view.findViewById(R.id.rvLeagueTable);

        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new TableAdapter();
        rv.setAdapter(adapter);

        btnCurrent.setOnClickListener(v -> { showPredicted = false; render(); });
        btnPredicted.setOnClickListener(v -> { showPredicted = true; render(); });

        viewModel.getSnapshot().observe(getViewLifecycleOwner(), snap -> {
            latestSnapshot = snap;
            render();
        });
    }

    private void render() {
        if (latestSnapshot == null) return;
        String favId = latestSnapshot.config != null ? latestSnapshot.config.getFavouriteTeamId() : "";
        if (!showPredicted) {
            tvSubtitle.setText("Current full 24-team table • Green: Top 2 • Blue: Playoffs • Red: Relegation");
            tvHeader.setText("#   Club                            P   GD  Pts  Form");
            adapter.setCurrentData(latestSnapshot.currentTable, favId);
        } else {
            int runs = latestSnapshot.config != null ? latestSnapshot.config.getMonteCarloRuns() : 1500;
            tvSubtitle.setText("Monte Carlo predicted final table (" + runs + " full-season simulations)");
            tvHeader.setText("#   Club (Move)                    ProjPts  Top6%  Rel%");
            adapter.setPredictedData(latestSnapshot.predictedTable, favId);
        }
    }
}
