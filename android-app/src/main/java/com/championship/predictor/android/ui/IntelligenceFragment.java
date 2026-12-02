package com.championship.predictor.android.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.championship.predictor.android.AppStateViewModel;
import com.championship.predictor.android.R;
import com.championship.predictor.core.model.PredictorConfig;
import com.championship.predictor.core.model.Team;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public class IntelligenceFragment extends Fragment {
    private final List<Team> teams = new ArrayList<>();
    private PredictorConfig latestConfig = new PredictorConfig();
    private boolean initialized = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_intel, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        AppStateViewModel viewModel = new ViewModelProvider(requireActivity()).get(AppStateViewModel.class);

        SeekBar sbForm = view.findViewById(R.id.sbForm);
        SeekBar sbHomeAway = view.findViewById(R.id.sbHomeAway);
        SeekBar sbH2h = view.findViewById(R.id.sbH2h);
        SeekBar sbInjury = view.findViewById(R.id.sbInjury);
        SeekBar sbNews = view.findViewById(R.id.sbNews);
        SeekBar sbWeather = view.findViewById(R.id.sbWeather);
        SeekBar sbBookies = view.findViewById(R.id.sbBookies);
        SeekBar sbWildcard = view.findViewById(R.id.sbWildcard);
        CheckBox cbQuirks = view.findViewById(R.id.cbQuirks);

        TextView lblForm = view.findViewById(R.id.lblForm);
        TextView lblHomeAway = view.findViewById(R.id.lblHomeAway);
        TextView lblH2h = view.findViewById(R.id.lblH2h);
        TextView lblInjury = view.findViewById(R.id.lblInjury);
        TextView lblNews = view.findViewById(R.id.lblNews);
        TextView lblWeather = view.findViewById(R.id.lblWeather);
        TextView lblBookies = view.findViewById(R.id.lblBookies);
        TextView lblWildcard = view.findViewById(R.id.lblWildcard);

        bindWeightSlider(sbForm, lblForm, "Recent Form", false);
        bindWeightSlider(sbHomeAway, lblHomeAway, "Home / Away Splits", false);
        bindWeightSlider(sbH2h, lblH2h, "Head-to-Head History", false);
        bindWeightSlider(sbInjury, lblInjury, "Injuries & Suspensions", false);
        bindWeightSlider(sbNews, lblNews, "Manager Changes & Club News", false);
        bindWeightSlider(sbWeather, lblWeather, "Weather & Climate Fit", false);
        bindWeightSlider(sbBookies, lblBookies, "Bookmaker Odds Blend", true);
        bindWeightSlider(sbWildcard, lblWildcard, "Travel, Rest, Derby & Wildcards", false);

        Spinner spInjTeam = view.findViewById(R.id.spInjTeam);
        Spinner spNewsTeam = view.findViewById(R.id.spNewsTeam);
        EditText etInjPlayer = view.findViewById(R.id.etInjPlayer);
        EditText etInjReason = view.findViewById(R.id.etInjReason);
        EditText etNewsHeadline = view.findViewById(R.id.etNewsHeadline);

        Button btnApply = view.findViewById(R.id.btnApplyWeights);
        Button btnAddInj = view.findViewById(R.id.btnAddInjury);
        Button btnAddNewsPos = view.findViewById(R.id.btnAddNewsPositive);
        Button btnAddNewsNeg = view.findViewById(R.id.btnAddNewsNegative);

        viewModel.getSnapshot().observe(getViewLifecycleOwner(), snap -> {
            if (snap == null) return;
            latestConfig = snap.config.copy();
            if (!initialized) {
                teams.clear();
                teams.addAll(snap.teams);
                teams.sort(Comparator.comparing(Team::getName));
                List<String> names = new ArrayList<>();
                for (Team t : teams) names.add(t.getName());
                ArrayAdapter<String> arr = new ArrayAdapter<>(requireContext(),
                        android.R.layout.simple_spinner_dropdown_item, names);
                spInjTeam.setAdapter(arr);
                spNewsTeam.setAdapter(arr);

                sbForm.setProgress((int) Math.round(latestConfig.getFormWeight() * 100));
                sbHomeAway.setProgress((int) Math.round(latestConfig.getHomeAwayWeight() * 100));
                sbH2h.setProgress((int) Math.round(latestConfig.getH2hWeight() * 100));
                sbInjury.setProgress((int) Math.round(latestConfig.getInjuryWeight() * 100));
                sbNews.setProgress((int) Math.round(latestConfig.getManagerNewsWeight() * 100));
                sbWeather.setProgress((int) Math.round(latestConfig.getWeatherWeight() * 100));
                sbBookies.setProgress((int) Math.round(latestConfig.getBookmakerBlendWeight() * 100));
                sbWildcard.setProgress((int) Math.round(latestConfig.getWildcardWeight() * 100));
                cbQuirks.setChecked(latestConfig.isIncludeNonRelevantQuirks());
                initialized = true;
            }
        });

        btnApply.setOnClickListener(v -> {
            PredictorConfig c = latestConfig.copy();
            c.setFormWeight(sbForm.getProgress() / 100.0);
            c.setHomeAwayWeight(sbHomeAway.getProgress() / 100.0);
            c.setH2hWeight(sbH2h.getProgress() / 100.0);
            c.setInjuryWeight(sbInjury.getProgress() / 100.0);
            c.setManagerNewsWeight(sbNews.getProgress() / 100.0);
            c.setWeatherWeight(sbWeather.getProgress() / 100.0);
            c.setBookmakerBlendWeight(sbBookies.getProgress() / 100.0);
            c.setWildcardWeight(sbWildcard.getProgress() / 100.0);
            c.setIncludeNonRelevantQuirks(cbQuirks.isChecked());
            viewModel.updateConfig(c);
            Toast.makeText(requireContext(), "Recalculated round & full 24-team table!", Toast.LENGTH_SHORT).show();
        });

        btnAddInj.setOnClickListener(v -> {
            if (teams.isEmpty()) return;
            String player = etInjPlayer.getText().toString().trim();
            if (player.isEmpty()) {
                Toast.makeText(requireContext(), "Enter player name", Toast.LENGTH_SHORT).show();
                return;
            }
            String teamId = teams.get(spInjTeam.getSelectedItemPosition()).getId();
            String reason = etInjReason.getText().toString().trim();
            viewModel.addInjury(teamId, player, "FWD", "OUT", 8, reason.isEmpty() ? "Injury" : reason);
            etInjPlayer.setText("");
            etInjReason.setText("");
            Toast.makeText(requireContext(), "Injury factored into predictions", Toast.LENGTH_SHORT).show();
        });

        btnAddNewsPos.setOnClickListener(v -> submitNews(viewModel, spNewsTeam, etNewsHeadline, 0.50));
        btnAddNewsNeg.setOnClickListener(v -> submitNews(viewModel, spNewsTeam, etNewsHeadline, -0.50));
    }

    private void submitNews(AppStateViewModel vm, Spinner sp, EditText et, double sentiment) {
        if (teams.isEmpty()) return;
        String headline = et.getText().toString().trim();
        if (headline.isEmpty()) {
            Toast.makeText(requireContext(), "Enter a headline", Toast.LENGTH_SHORT).show();
            return;
        }
        String teamId = teams.get(sp.getSelectedItemPosition()).getId();
        vm.addNews(teamId, headline, "MANAGER_CHANGE", sentiment);
        et.setText("");
        Toast.makeText(requireContext(), "Club news alert applied", Toast.LENGTH_SHORT).show();
    }

    private void bindWeightSlider(SeekBar sb, TextView lbl, String title, boolean isPercent) {
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (isPercent) {
                    lbl.setText(String.format(Locale.UK, "%s: %d%%", title, progress));
                } else {
                    lbl.setText(String.format(Locale.UK, "%s: %.2fx", title, progress / 100.0));
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
    }
}
