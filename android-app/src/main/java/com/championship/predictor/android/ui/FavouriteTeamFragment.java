package com.championship.predictor.android.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.championship.predictor.android.AppStateViewModel;
import com.championship.predictor.android.R;
import com.championship.predictor.core.model.InjuryReport;
import com.championship.predictor.core.model.MatchPrediction;
import com.championship.predictor.core.model.NewsItem;
import com.championship.predictor.core.model.Team;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public class FavouriteTeamFragment extends Fragment {
    private final List<Team> sortedTeams = new ArrayList<>();
    private boolean spinnerInitialized = false;
    private String nextMatchFixtureId = null;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_favourite_team, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        AppStateViewModel viewModel = new ViewModelProvider(requireActivity()).get(AppStateViewModel.class);

        Spinner spinner = view.findViewById(R.id.spinnerFavouriteClub);
        TextView tvClubName = view.findViewById(R.id.tvFavClubName);
        TextView tvClubMeta = view.findViewById(R.id.tvFavClubMeta);
        TextView tvKpis = view.findViewById(R.id.tvFavProjectionKpis);
        View cardNextMatch = view.findViewById(R.id.cardFavNextMatch);
        TextView tvNextBody = view.findViewById(R.id.tvFavNextMatchBody);
        TextView tvIntelBody = view.findViewById(R.id.tvFavIntelBody);

        cardNextMatch.setOnClickListener(v -> {
            if (nextMatchFixtureId != null) {
                MatchDetailBottomSheet.newInstance(nextMatchFixtureId)
                        .show(getParentFragmentManager(), "fav_match_detail");
            }
        });

        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View v, int position, long id) {
                if (!spinnerInitialized || position < 0 || position >= sortedTeams.size()) return;
                String chosenId = sortedTeams.get(position).getId();
                viewModel.setFavouriteTeam(chosenId);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        viewModel.getSnapshot().observe(getViewLifecycleOwner(), snap -> {
            if (snap == null || snap.teams == null) return;

            if (!spinnerInitialized) {
                sortedTeams.clear();
                sortedTeams.addAll(snap.teams);
                sortedTeams.sort(Comparator.comparing(Team::getName));
                List<String> names = new ArrayList<>();
                int selectedIdx = 0;
                for (int i = 0; i < sortedTeams.size(); i++) {
                    names.add(sortedTeams.get(i).getName());
                    if (snap.favouriteTeam != null && sortedTeams.get(i).getId().equals(snap.favouriteTeam.getId())) {
                        selectedIdx = i;
                    }
                }
                ArrayAdapter<String> arr = new ArrayAdapter<>(requireContext(),
                        android.R.layout.simple_spinner_dropdown_item, names);
                spinner.setAdapter(arr);
                spinner.setSelection(selectedIdx, false);
                spinnerInitialized = true;
            }

            Team fav = snap.favouriteTeam;
            if (fav == null) return;

            tvClubName.setText("★ " + fav.getName());
            tvClubMeta.setText(String.format(Locale.UK,
                    "%s (%s) • Manager: %s (%d games)\nElo %.0f • Wet Weather Fit %.0f%% • Wind Fit %.0f%%",
                    fav.getStadium().getName(), fav.getStadium().getCity(),
                    fav.getManagerName(), fav.getManagerMatchesInCharge(),
                    fav.getEloRating(), fav.getWetWeatherAffinity() * 100, fav.getWindResilience() * 100));

            if (snap.favouriteCurrentStanding != null && snap.favouritePredictedRow != null) {
                String form = String.join(" ", snap.favouriteCurrentStanding.getRecentForm());
                StringBuilder traj = new StringBuilder();
                if (snap.predictedHorizons != null) {
                    for (com.championship.predictor.core.model.TableHorizon h : snap.predictedHorizons) {
                        for (com.championship.predictor.core.model.PredictedTableRow r : h.getRows()) {
                            if (fav.getId().equals(r.getTeamId())) {
                                if (traj.length() > 0) traj.append("  •  ");
                                traj.append(h.getLabel().replace("End of ", "")).append(": #").append(r.getPredictedPosition());
                                break;
                            }
                        }
                    }
                }
                tvKpis.setText(String.format(Locale.UK,
                        "Current: #%d (%d pts)   |   Projected Final: #%d (%.1f pts)\n"
                                + "Auto-Promo (1–2): %.1f%%  •  Playoffs (3–8): %.1f%%  •  Rel: %.1f%%\n"
                                + "Last 5 Form: %s\n"
                                + "Monthly Path: %s",
                        snap.favouriteCurrentStanding.getPosition(),
                        snap.favouriteCurrentStanding.getPoints(),
                        snap.favouritePredictedRow.getPredictedPosition(),
                        snap.favouritePredictedRow.getPredictedFinalPoints(),
                        snap.favouritePredictedRow.getAutoPromotionProbability(),
                        snap.favouritePredictedRow.getPlayoffProbability(),
                        snap.favouritePredictedRow.getRelegationProbability(),
                        form,
                        traj.toString()));
            }

            MatchPrediction next = snap.favouriteNextMatch;
            if (next != null) {
                nextMatchFixtureId = next.getFixtureId();
                tvNextBody.setText(String.format(Locale.UK,
                        "Round %d: %s %d - %d %s\nProbs: %.0f%% H / %.0f%% D / %.0f%% A\n\n%s",
                        next.getRound(), next.getHomeTeamName(), next.getPredictedHomeGoals(),
                        next.getPredictedAwayGoals(), next.getAwayTeamName(),
                        next.getHomeWinProbability() * 100, next.getDrawProbability() * 100,
                        next.getAwayWinProbability() * 100, next.getTacticalSummary()));
            } else {
                nextMatchFixtureId = null;
                tvNextBody.setText("No upcoming fixture found in current round.");
            }

            StringBuilder intel = new StringBuilder();
            intel.append("INJURIES:\n");
            if (snap.favouriteInjuries == null || snap.favouriteInjuries.isEmpty()) {
                intel.append("• Clean bill of health reported.\n");
            } else {
                for (InjuryReport i : snap.favouriteInjuries) {
                    intel.append("• ").append(i.getPlayerName()).append(" [").append(i.getPosition()).append(" - ")
                         .append(i.getStatus()).append(", Impact ").append(i.getImpactRating()).append("/10]: ")
                         .append(i.getReason()).append("\n");
                }
            }
            intel.append("\nNEWS & DUGOUT:\n");
            if (snap.favouriteNews == null || snap.favouriteNews.isEmpty()) {
                intel.append("• No recent headlines.\n");
            } else {
                for (NewsItem n : snap.favouriteNews) {
                    intel.append("• ").append(n.getHeadline()).append(" (").append(n.getSource()).append(")\n");
                }
            }
            tvIntelBody.setText(intel.toString().trim());
        });
    }
}
