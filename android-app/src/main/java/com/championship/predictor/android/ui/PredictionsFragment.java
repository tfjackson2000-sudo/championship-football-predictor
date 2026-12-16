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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

public class PredictionsFragment extends Fragment {
    private static final String[] UPCOMING_SORTS = {
            "Sort: Kickoff Time",
            "Sort: My Club First",
            "Sort: Highest Confidence",
            "Sort: Biggest Upset Risk",
            "Sort: Highest xG (Goals)",
            "Sort: Home Team (A–Z)"
    };
    private static final String[] RESULTS_SORTS = {
            "Sort: Newest First",
            "Sort: Oldest First",
            "Sort: My Club First",
            "Sort: Exact Scores First",
            "Sort: Home Team (A–Z)"
    };

    private AppStateViewModel viewModel;
    private FixtureAdapter adapter;
    private boolean showingResultsMode = false;
    private String upcomingFilter = "ALL";
    private String resultsFilter = "ALL"; // ALL, EXACT, CORRECT, WRONG, FAV
    private int selectedResultsRound = 0; // 0 = All Rounds Since Launch
    private int upcomingSortIndex = 0;
    private int resultsSortIndex = 0;
    private boolean updatingSpinners = false;
    private final List<Integer> availableResultRounds = new ArrayList<>();

    private PredictorFacade.DashboardSnapshot latestSnapshot;
    private TextView tvRoundHeader;
    private TextView tvHeadlineStatsLabel;
    private TextView tvStatExact;
    private TextView tvStatResult;
    private TextView tvStatWrong;
    private View cardBenchmarkComparison;
    private TextView tvBenchVerdict;
    private TextView tvBenchPredResult, tvBenchPredExact;
    private TextView tvBenchFavResult, tvBenchFavExact;
    private TextView tvBenchRandResult, tvBenchRandExact;
    private Button btnModeUpcoming, btnModeResults;
    private Button btnAll, btnResults, btnUpset, btnValue, btnFav;
    private Spinner spResultsRound, spSort;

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
        cardBenchmarkComparison = view.findViewById(R.id.cardBenchmarkComparison);
        tvBenchVerdict = view.findViewById(R.id.tvBenchVerdict);
        tvBenchPredResult = view.findViewById(R.id.tvBenchPredResult);
        tvBenchPredExact = view.findViewById(R.id.tvBenchPredExact);
        tvBenchFavResult = view.findViewById(R.id.tvBenchFavResult);
        tvBenchFavExact = view.findViewById(R.id.tvBenchFavExact);
        tvBenchRandResult = view.findViewById(R.id.tvBenchRandResult);
        tvBenchRandExact = view.findViewById(R.id.tvBenchRandExact);

        btnModeUpcoming = view.findViewById(R.id.btnModeUpcoming);
        btnModeResults = view.findViewById(R.id.btnModeResults);
        btnModeUpcoming.setOnClickListener(v -> switchMode(false));
        btnModeResults.setOnClickListener(v -> switchMode(true));

        View statsStrip = view.findViewById(R.id.headlineStatsStrip);
        if (statsStrip != null) {
            statsStrip.setOnClickListener(v -> {
                if (!showingResultsMode) {
                    switchMode(true);
                } else {
                    com.google.android.material.bottomnavigation.BottomNavigationView nav =
                            requireActivity().findViewById(R.id.bottomNav);
                    if (nav != null) nav.setSelectedItemId(R.id.nav_intel);
                }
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

        btnAll.setOnClickListener(v -> {
            if (showingResultsMode) resultsFilter = "ALL"; else upcomingFilter = "ALL";
            renderList();
        });
        btnResults.setOnClickListener(v -> {
            if (showingResultsMode) { resultsFilter = "EXACT"; renderList(); }
            else switchMode(true);
        });
        btnUpset.setOnClickListener(v -> {
            if (showingResultsMode) resultsFilter = "CORRECT"; else upcomingFilter = "UPSET";
            renderList();
        });
        btnValue.setOnClickListener(v -> {
            if (showingResultsMode) resultsFilter = "WRONG"; else upcomingFilter = "VALUE";
            renderList();
        });
        btnFav.setOnClickListener(v -> {
            if (showingResultsMode) resultsFilter = "FAV"; else upcomingFilter = "FAV";
            renderList();
        });

        spResultsRound = view.findViewById(R.id.spinnerResultsRound);
        spResultsRound.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View v, int position, long id) {
                if (updatingSpinners) return;
                selectedResultsRound = (position <= 0 || position > availableResultRounds.size())
                        ? 0 : availableResultRounds.get(position - 1);
                renderList();
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });

        spSort = view.findViewById(R.id.spinnerPredSort);
        spSort.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View v, int position, long id) {
                if (updatingSpinners) return;
                if (showingResultsMode) resultsSortIndex = position;
                else upcomingSortIndex = position;
                renderList();
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });

        refreshSortSpinnerAdapter();

        viewModel.getSnapshot().observe(getViewLifecycleOwner(), snap -> {
            latestSnapshot = snap;
            refreshResultsRoundSpinner();
            renderList();
        });
    }

    private void switchMode(boolean toResults) {
        if (showingResultsMode == toResults) return;
        showingResultsMode = toResults;
        refreshSortSpinnerAdapter();
        refreshResultsRoundSpinner();
        renderList();
    }

    private void refreshSortSpinnerAdapter() {
        if (spSort == null || getContext() == null) return;
        updatingSpinners = true;
        String[] labels = showingResultsMode ? RESULTS_SORTS : UPCOMING_SORTS;
        ArrayAdapter<String> sortAdapter = new ArrayAdapter<>(requireContext(),
                android.R.layout.simple_spinner_dropdown_item, labels);
        spSort.setAdapter(sortAdapter);
        int idx = showingResultsMode ? resultsSortIndex : upcomingSortIndex;
        if (idx >= 0 && idx < labels.length) spSort.setSelection(idx, false);
        updatingSpinners = false;
    }

    private void refreshResultsRoundSpinner() {
        if (spResultsRound == null || getContext() == null || latestSnapshot == null) return;
        List<MatchPrediction> completed = latestSnapshot.completedRoundCards != null
                ? latestSnapshot.completedRoundCards : Collections.emptyList();
        TreeSet<Integer> rSet = new TreeSet<>(Collections.reverseOrder());
        for (MatchPrediction cp : completed) {
            if (cp.getRound() > 0) rSet.add(cp.getRound());
        }
        availableResultRounds.clear();
        availableResultRounds.addAll(rSet);
        if (selectedResultsRound != 0 && !availableResultRounds.contains(selectedResultsRound)) {
            selectedResultsRound = 0;
        }

        List<String> labels = new ArrayList<>();
        labels.add("All Rounds (" + completed.size() + ")");
        for (int r : availableResultRounds) {
            int cnt = 0, hits = 0;
            for (MatchPrediction cp : completed) {
                if (cp.getRound() == r) {
                    cnt++;
                    if ("EXACT".equals(cp.getGradeResult()) || "CORRECT".equals(cp.getGradeResult())) hits++;
                }
            }
            labels.add("Round " + r + " (" + hits + "/" + cnt + ")");
        }

        updatingSpinners = true;
        ArrayAdapter<String> rndAdapter = new ArrayAdapter<>(requireContext(),
                android.R.layout.simple_spinner_dropdown_item, labels);
        spResultsRound.setAdapter(rndAdapter);
        int selPos = selectedResultsRound == 0 ? 0 : (availableResultRounds.indexOf(selectedResultsRound) + 1);
        if (selPos >= 0 && selPos < labels.size()) spResultsRound.setSelection(selPos, false);
        updatingSpinners = false;
    }

    private void updateModeAndFilterStyles(int upcomingCount, int completedCount) {
        styleFilterBtn(btnModeUpcoming, !showingResultsMode);
        styleFilterBtn(btnModeResults, showingResultsMode);
        if (btnModeUpcoming != null) {
            btnModeUpcoming.setText("⚽ Upcoming (" + upcomingCount + ")");
        }
        if (btnModeResults != null) {
            btnModeResults.setText(completedCount > 0 ? "✅ Previous (" + completedCount + ")" : "✅ Previous Results");
        }

        if (!showingResultsMode) {
            if (spResultsRound != null) spResultsRound.setVisibility(View.GONE);
            if (btnResults != null) btnResults.setVisibility(View.GONE);
            if (btnAll != null) btnAll.setText("All (" + upcomingCount + ")");
            if (btnUpset != null) btnUpset.setText("Upsets");
            if (btnValue != null) btnValue.setText("Value");
            if (btnFav != null) btnFav.setText("My Club");
            styleFilterBtn(btnAll, "ALL".equals(upcomingFilter));
            styleFilterBtn(btnUpset, "UPSET".equals(upcomingFilter));
            styleFilterBtn(btnValue, "VALUE".equals(upcomingFilter));
            styleFilterBtn(btnFav, "FAV".equals(upcomingFilter));
        } else {
            if (spResultsRound != null) spResultsRound.setVisibility(View.VISIBLE);
            if (btnResults != null) btnResults.setVisibility(View.VISIBLE);
            if (btnAll != null) btnAll.setText("All");
            if (btnResults != null) btnResults.setText("Exact");
            if (btnUpset != null) btnUpset.setText("Correct");
            if (btnValue != null) btnValue.setText("Wrong");
            if (btnFav != null) btnFav.setText("My Club");
            styleFilterBtn(btnAll, "ALL".equals(resultsFilter));
            styleFilterBtn(btnResults, "EXACT".equals(resultsFilter));
            styleFilterBtn(btnUpset, "CORRECT".equals(resultsFilter));
            styleFilterBtn(btnValue, "WRONG".equals(resultsFilter));
            styleFilterBtn(btnFav, "FAV".equals(resultsFilter));
        }
    }

    private void styleFilterBtn(Button b, boolean active) {
        if (b == null) return;
        b.setBackgroundTintList(ColorStateList.valueOf(
                active ? Color.parseColor("#10B981") : Color.parseColor("#182640")));
        b.setTextColor(active ? Color.parseColor("#03150E") : Color.parseColor("#CBD5E1"));
    }

    private void renderList() {
        if (latestSnapshot == null) return;
        List<MatchPrediction> upcomingList = latestSnapshot.roundPredictions != null
                ? latestSnapshot.roundPredictions : Collections.emptyList();
        List<MatchPrediction> completedList = latestSnapshot.completedRoundCards != null
                ? latestSnapshot.completedRoundCards : Collections.emptyList();

        updateModeAndFilterStyles(upcomingList.size(), completedList.size());

        // Scoped scorecard stats: either selected round in Results mode, or all post-launch fixtures!
        List<MatchPrediction> statPool = new ArrayList<>();
        for (MatchPrediction cp : completedList) {
            if (!showingResultsMode || selectedResultsRound == 0 || cp.getRound() == selectedResultsRound) {
                statPool.add(cp);
            }
        }
        int graded = statPool.size();
        int pending = latestSnapshot.livePendingMatches > 0 ? latestSnapshot.livePendingMatches : upcomingList.size();

        if (graded > 0) {
            int exactCnt = 0, hitCnt = 0;
            for (MatchPrediction cp : statPool) {
                if ("EXACT".equals(cp.getGradeResult())) { exactCnt++; hitCnt++; }
                else if ("CORRECT".equals(cp.getGradeResult())) { hitCnt++; }
            }
            int wrongCnt = Math.max(0, graded - hitCnt);
            double exactPct = (exactCnt * 100.0) / graded;
            double hitPct = (hitCnt * 100.0) / graded;
            double wrongPct = Math.max(0.0, 100.0 - hitPct);
            String scopeTitle = (showingResultsMode && selectedResultsRound > 0)
                    ? ("🔒 Round " + selectedResultsRound + " Record (" + graded + " games)")
                    : ("🔒 Since Launch 02/12/2026 (" + graded + " games)");
            String rndBreak = (!showingResultsMode && latestSnapshot.liveRoundBreakdown != null && !latestSnapshot.liveRoundBreakdown.isEmpty())
                    ? "  •  " + latestSnapshot.liveRoundBreakdown : "";
            tvHeadlineStatsLabel.setText(scopeTitle + rndBreak);
            tvStatExact.setText(String.format(Locale.UK, "%.1f%% (%d/%d)", exactPct, exactCnt, graded));
            tvStatResult.setText(String.format(Locale.UK, "%.1f%% (%d/%d)", hitPct, hitCnt, graded));
            tvStatWrong.setText(String.format(Locale.UK, "%.1f%% (%d/%d)", wrongPct, wrongCnt, graded));

            if (showingResultsMode && cardBenchmarkComparison != null) {
                cardBenchmarkComparison.setVisibility(View.VISIBLE);
                int favHits = 0, favExact = 0;
                for (MatchPrediction cp : statPool) {
                    int hg = cp.getActualHomeGoals();
                    int ag = cp.getActualAwayGoals();
                    String act = hg > ag ? "H" : (ag > hg ? "A" : "D");
                    String fOut = "H";
                    int fH = 1, fA = 0;
                    com.championship.predictor.core.model.BookmakerOdds bo = cp.getBookmakerOdds();
                    if (bo != null && bo.getHomeWinOdds() > 1.01 && bo.getAwayWinOdds() > 1.01) {
                        double ho = bo.getHomeWinOdds();
                        double dw = bo.getDrawOdds() > 1.01 ? bo.getDrawOdds() : 3.30;
                        double ao = bo.getAwayWinOdds();
                        if (ho <= ao && ho <= dw) { fOut = "H"; fH = 1; fA = 0; }
                        else if (ao < ho && ao <= dw) { fOut = "A"; fH = 0; fA = 1; }
                        else { fOut = "D"; fH = 1; fA = 1; }
                    }
                    if (fOut.equals(act)) favHits++;
                    if (hg == fH && ag == fA) favExact++;
                }
                double favHitPct = (favHits * 100.0) / graded;
                double favExPct = (favExact * 100.0) / graded;
                int randHits = Math.round(graded / 3.0f);
                int randExact = Math.round(graded / 16.0f);
                double randHitPct = 100.0 / 3.0;
                double randExPct = 100.0 / 16.0;
                double diffRandPct = hitPct - randHitPct;
                int diffRandHits = hitCnt - randHits;
                int diffRandEx = exactCnt - randExact;

                String lead;
                if (diffRandPct >= 0.5) {
                    lead = String.format(Locale.UK, "✓ +%1$.1f%% (%2$+d results%3$s) vs Random Guess",
                            diffRandPct, diffRandHits,
                            diffRandEx > 0 ? String.format(Locale.UK, " & +%d exact", diffRandEx) : "");
                } else if (diffRandPct <= -0.5) {
                    lead = String.format(Locale.UK, "⚠ %.1f%% vs Random Guess (%d vs ~%d results)",
                            diffRandPct, hitCnt, randHits);
                } else {
                    lead = String.format(Locale.UK, "→ Level with Random Guess (%d vs ~%d)%s",
                            hitCnt, randHits, diffRandEx > 0 ? " • +" + diffRandEx + " exact" : "");
                }
                String favNote;
                if (hitCnt > favHits) {
                    favNote = String.format(Locale.UK, " • +%d results vs Bookie Fav (exact %d vs %d)",
                            hitCnt - favHits, exactCnt, favExact);
                } else if (hitCnt == favHits) {
                    favNote = exactCnt > favExact
                            ? String.format(Locale.UK, " • matches Bookie Fav results, leads exact (%d vs %d)", exactCnt, favExact)
                            : String.format(Locale.UK, " • matches Bookie Fav (%d/%d results, exact %d vs %d)", hitCnt, graded, exactCnt, favExact);
                } else {
                    favNote = String.format(Locale.UK, " • Bookie Fav %d/%d (exact %d vs %d)",
                            favHits, graded, exactCnt, favExact);
                }
                tvBenchVerdict.setText(lead + favNote);
                tvBenchVerdict.setTextColor(Color.parseColor(diffRandPct >= 0 ? "#10B981" : "#FCA5A5"));

                tvBenchPredResult.setText(String.format(Locale.UK, "%.1f%% (%d/%d)", hitPct, hitCnt, graded));
                tvBenchPredExact.setText(String.format(Locale.UK, "Exact: %.1f%% (%d)", exactPct, exactCnt));
                tvBenchFavResult.setText(String.format(Locale.UK, "%.1f%% (%d/%d)", favHitPct, favHits, graded));
                tvBenchFavExact.setText(String.format(Locale.UK, "Exact: %.1f%% (%d)", favExPct, favExact));
                tvBenchRandResult.setText(String.format(Locale.UK, "%.1f%% (~%d/%d)", randHitPct, randHits, graded));
                tvBenchRandExact.setText(String.format(Locale.UK, "Exact: %.1f%% (~%d)", randExPct, randExact));
            } else if (cardBenchmarkComparison != null) {
                cardBenchmarkComparison.setVisibility(View.GONE);
            }
        } else {
            if (cardBenchmarkComparison != null) cardBenchmarkComparison.setVisibility(View.GONE);
            tvHeadlineStatsLabel.setText(String.format(Locale.UK,
                    "🔒 Since Launch 02/12/2026 (0 graded • %d pending)", pending));
            tvStatExact.setText("—");
            tvStatResult.setText("—");
            tvStatWrong.setText("—");
        }

        String favId = latestSnapshot.config != null ? latestSnapshot.config.getFavouriteTeamId() : "";
        List<MatchPrediction> filtered = new ArrayList<>();

        if (!showingResultsMode) {
            tvRoundHeader.setText("Round " + latestSnapshot.currentRound + " Upcoming Fixtures");
            for (MatchPrediction p : upcomingList) {
                if ("UPSET".equals(upcomingFilter) && !p.isUpsetAlert()) continue;
                if ("VALUE".equals(upcomingFilter) && (p.getValueBetNote() == null || !p.getValueBetNote().startsWith("Value Edge"))) continue;
                if ("FAV".equals(upcomingFilter) && !favId.equals(p.getHomeTeamId()) && !favId.equals(p.getAwayTeamId())) continue;
                filtered.add(p);
            }
            filtered.sort((a, b) -> {
                if (upcomingSortIndex == 1) {
                    int af = (favId.equals(a.getHomeTeamId()) || favId.equals(a.getAwayTeamId())) ? 0 : 1;
                    int bf = (favId.equals(b.getHomeTeamId()) || favId.equals(b.getAwayTeamId())) ? 0 : 1;
                    if (af != bf) return Integer.compare(af, bf);
                } else if (upcomingSortIndex == 2) {
                    return Integer.compare(b.getConfidenceScore(), a.getConfidenceScore());
                } else if (upcomingSortIndex == 3) {
                    int c = Boolean.compare(b.isUpsetAlert(), a.isUpsetAlert());
                    return c != 0 ? c : Integer.compare(a.getConfidenceScore(), b.getConfidenceScore());
                } else if (upcomingSortIndex == 4) {
                    return Double.compare(b.getExpectedHomeGoals() + b.getExpectedAwayGoals(),
                            a.getExpectedHomeGoals() + a.getExpectedAwayGoals());
                } else if (upcomingSortIndex == 5) {
                    return a.getHomeTeamName().compareTo(b.getHomeTeamName());
                }
                String ka = a.getKickoffIso() != null ? a.getKickoffIso() : "";
                String kb = b.getKickoffIso() != null ? b.getKickoffIso() : "";
                int c = ka.compareTo(kb);
                return c != 0 ? c : a.getHomeTeamName().compareTo(b.getHomeTeamName());
            });
        } else {
            tvRoundHeader.setText(selectedResultsRound > 0
                    ? ("Round " + selectedResultsRound + " Results & Locked Predictions")
                    : ("Previous Results Since Launch (" + completedList.size() + ")"));
            for (MatchPrediction cp : completedList) {
                if (selectedResultsRound > 0 && cp.getRound() != selectedResultsRound) continue;
                if ("EXACT".equals(resultsFilter) && !"EXACT".equals(cp.getGradeResult())) continue;
                if ("CORRECT".equals(resultsFilter) && !"EXACT".equals(cp.getGradeResult()) && !"CORRECT".equals(cp.getGradeResult())) continue;
                if ("WRONG".equals(resultsFilter) && !"WRONG".equals(cp.getGradeResult())) continue;
                if ("FAV".equals(resultsFilter) && !favId.equals(cp.getHomeTeamId()) && !favId.equals(cp.getAwayTeamId())) continue;
                filtered.add(cp);
            }
            filtered.sort((a, b) -> {
                String ka = a.getKickoffIso() != null ? a.getKickoffIso() : "";
                String kb = b.getKickoffIso() != null ? b.getKickoffIso() : "";
                if (resultsSortIndex == 1) {
                    int c = ka.compareTo(kb);
                    return c != 0 ? c : a.getHomeTeamName().compareTo(b.getHomeTeamName());
                } else if (resultsSortIndex == 2) {
                    int af = (favId.equals(a.getHomeTeamId()) || favId.equals(a.getAwayTeamId())) ? 0 : 1;
                    int bf = (favId.equals(b.getHomeTeamId()) || favId.equals(b.getAwayTeamId())) ? 0 : 1;
                    if (af != bf) return Integer.compare(af, bf);
                } else if (resultsSortIndex == 3) {
                    int ra = "EXACT".equals(a.getGradeResult()) ? 0 : ("CORRECT".equals(a.getGradeResult()) ? 1 : 2);
                    int rb = "EXACT".equals(b.getGradeResult()) ? 0 : ("CORRECT".equals(b.getGradeResult()) ? 1 : 2);
                    if (ra != rb) return Integer.compare(ra, rb);
                } else if (resultsSortIndex == 4) {
                    return a.getHomeTeamName().compareTo(b.getHomeTeamName());
                }
                int c = kb.compareTo(ka);
                return c != 0 ? c : a.getHomeTeamName().compareTo(b.getHomeTeamName());
            });
        }

        boolean useMiles = latestSnapshot.config == null || latestSnapshot.config.isUseMiles();
        boolean useFrac = latestSnapshot.config != null && latestSnapshot.config.isUseFractionalOdds();
        adapter.submitList(filtered, favId, useMiles, useFrac);
    }
}
