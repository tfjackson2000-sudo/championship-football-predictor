package com.championship.predictor.android.ui;

import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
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

public class LeagueTableFragment extends Fragment {
    private String selectedHorizonId = "CURRENT";
    private TableAdapter adapter;
    private LinearLayout containerHorizons;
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
        Button b = new Button(requireContext());
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(11f);
        boolean active = id.equals(selectedHorizonId);
        b.setBackgroundColor(active ? Color.parseColor("#10B981") : Color.parseColor("#182640"));
        b.setTextColor(active ? Color.parseColor("#03150E") : Color.parseColor("#F1F5F9"));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, 96);
        lp.rightMargin = 14;
        b.setLayoutParams(lp);
        b.setOnClickListener(v -> {
            selectedHorizonId = id;
            render();
        });
        containerHorizons.addView(b);
    }
}
