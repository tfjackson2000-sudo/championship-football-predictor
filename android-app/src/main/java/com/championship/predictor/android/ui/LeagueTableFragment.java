package com.championship.predictor.android.ui;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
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
import com.championship.predictor.core.model.TableHorizon;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

public class LeagueTableFragment extends Fragment {
    private String selectedHorizonId = "CURRENT";
    private TableAdapter adapter;
    private ChipGroup containerHorizons;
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
        containerHorizons = view.findViewById(R.id.containerHorizons);
        tvHeader = view.findViewById(R.id.tvTableHeader);
        tvSubtitle = view.findViewById(R.id.tvTableSubtitle);
        RecyclerView rv = view.findViewById(R.id.rvLeagueTable);

        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new TableAdapter();
        rv.setAdapter(adapter);

        viewModel.getSnapshot().observe(getViewLifecycleOwner(), snap -> {
            latestSnapshot = snap;
            render();
        });
    }

    private void render() {
        if (latestSnapshot == null) return;
        String favId = latestSnapshot.config != null ? latestSnapshot.config.getFavouriteTeamId() : "";

        containerHorizons.removeAllViews();
        addHorizonButton("CURRENT", "Current");
        if (latestSnapshot.predictedHorizons != null) {
            for (TableHorizon h : latestSnapshot.predictedHorizons) {
                addHorizonButton(h.getId(), h.getLabel());
            }
        }

        if ("CURRENT".equals(selectedHorizonId)) {
            tvSubtitle.setText("Current full 24-team table • Green: 1–2 • Blue: 3–8 Playoffs • Red: 22–24");
            tvHeader.setText("#   Club                            P   GD  Pts  Form");
            adapter.setCurrentData(latestSnapshot.currentTable, favId);
        } else {
            TableHorizon chosen = null;
            if (latestSnapshot.predictedHorizons != null) {
                for (TableHorizon h : latestSnapshot.predictedHorizons) {
                    if (selectedHorizonId.equals(h.getId())) {
                        chosen = h;
                        break;
                    }
                }
                if (chosen == null && !latestSnapshot.predictedHorizons.isEmpty()) {
                    chosen = latestSnapshot.predictedHorizons.get(latestSnapshot.predictedHorizons.size() - 1);
                }
            }
            if (chosen != null) {
                int runs = latestSnapshot.config != null ? latestSnapshot.config.getMonteCarloRuns() : 1500;
                tvSubtitle.setText(chosen.getLabel() + " (" + runs + " runs, " + chosen.getMatchesIncluded() + " matches • Playoffs 3rd–8th)");
                tvHeader.setText("#   Club (Move)                    ProjPts  Top8%  Rel%");
                adapter.setPredictedData(chosen.getRows(), favId);
            }
        }
    }

    private void addHorizonButton(String id, String label) {
        Chip chip = new Chip(requireContext());
        String shortLabel = label
                .replace("After Round ", "R")
                .replace("End of ", "")
                .replace("Final Table (May 2027)", "Final")
                .replace(" 2026", "")
                .replace(" 2027", "");
        chip.setText(shortLabel);
        chip.setTextSize(11f);
        chip.setEnsureMinTouchTargetSize(false);
        chip.setChipMinHeight(30f * getResources().getDisplayMetrics().density);
        boolean active = id.equals(selectedHorizonId);
        chip.setChipBackgroundColor(ColorStateList.valueOf(
                active ? Color.parseColor("#10B981") : Color.parseColor("#182640")));
        chip.setTextColor(active ? Color.parseColor("#03150E") : Color.parseColor("#F1F5F9"));
        chip.setChipStrokeColor(ColorStateList.valueOf(
                active ? Color.parseColor("#10B981") : Color.parseColor("#253657")));
        chip.setChipStrokeWidth(1f * getResources().getDisplayMetrics().density);
        chip.setOnClickListener(v -> {
            selectedHorizonId = id;
            render();
        });
        containerHorizons.addView(chip);
    }
}
