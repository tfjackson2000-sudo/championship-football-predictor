package com.championship.predictor.android.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.championship.predictor.android.AppStateViewModel;
import com.championship.predictor.android.R;
import com.championship.predictor.core.model.InjuryReport;
import com.championship.predictor.core.model.NewsItem;
import com.championship.predictor.core.model.Team;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class IntelligenceFragment extends Fragment {

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_intel, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        AppStateViewModel viewModel = new ViewModelProvider(requireActivity()).get(AppStateViewModel.class);
        TextView tvInj = view.findViewById(R.id.tvAutoInjuriesList);
        TextView tvNews = view.findViewById(R.id.tvAutoNewsList);
        TextView tvMgrs = view.findViewById(R.id.tvAutoManagersList);

        viewModel.getSnapshot().observe(getViewLifecycleOwner(), snap -> {
            if (snap == null) return;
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
