package com.championship.predictor.android.ui;

import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.championship.predictor.android.AppStateViewModel;
import com.championship.predictor.android.R;
import com.championship.predictor.core.model.PredictorConfig;

import java.util.function.BiConsumer;
import java.util.function.Function;

public class SettingsFragment extends Fragment {
    private PredictorConfig latestConfig = new PredictorConfig();
    private boolean populated = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_settings, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        AppStateViewModel viewModel = new ViewModelProvider(requireActivity()).get(AppStateViewModel.class);

        TextView tvToggleHeader = view.findViewById(R.id.tvToggleHeader);
        LinearLayout containerToggles = view.findViewById(R.id.containerFactorToggles);
        Button btnEnableAll = view.findViewById(R.id.btnEnableAllFactors);
        Button btnPureFootball = view.findViewById(R.id.btnPureFootballPreset);

        Switch swUseMiles = view.findViewById(R.id.swUseMiles);
        Switch swFracOdds = view.findViewById(R.id.swFractionalOdds);
        TextView tvMcRuns = view.findViewById(R.id.tvMcRuns);
        SeekBar sbMcRuns = view.findViewById(R.id.sbMcRuns);
        EditText etOddsKey = view.findViewById(R.id.etOddsApiKey);
        Button btnSave = view.findViewById(R.id.btnSaveSettings);
        Button btnReset = view.findViewById(R.id.btnFactoryReset);

        swUseMiles.setOnCheckedChangeListener((b, isChecked) -> {
            if (!populated) return;
            PredictorConfig c = latestConfig.copy();
            c.setUseMiles(isChecked);
            viewModel.updateConfig(c);
        });
        swFracOdds.setOnCheckedChangeListener((b, isChecked) -> {
            if (!populated) return;
            PredictorConfig c = latestConfig.copy();
            c.setUseFractionalOdds(isChecked);
            viewModel.updateConfig(c);
        });

        sbMcRuns.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                tvMcRuns.setText("Monte Carlo Season Runs: " + (500 + progress * 100));
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        viewModel.getSnapshot().observe(getViewLifecycleOwner(), snap -> {
            if (snap == null || snap.config == null) return;
            latestConfig = snap.config.copy();
            rebuildToggles(containerToggles, tvToggleHeader, viewModel, latestConfig);

            if (!populated) {
                swUseMiles.setChecked(latestConfig.isUseMiles());
                swFracOdds.setChecked(latestConfig.isUseFractionalOdds());
                int prog = Math.max(0, Math.min(35, (latestConfig.getMonteCarloRuns() - 500) / 100));
                sbMcRuns.setProgress(prog);
                tvMcRuns.setText("Monte Carlo Season Runs: " + latestConfig.getMonteCarloRuns());
                etOddsKey.setText(latestConfig.getTheOddsApiKey());
                populated = true;
            }
        });

        btnEnableAll.setOnClickListener(v -> {
            PredictorConfig c = latestConfig.copy();
            setAllToggles(c, true);
            viewModel.updateConfig(c);
            Toast.makeText(requireContext(), "All 17 intelligence factors enabled", Toast.LENGTH_SHORT).show();
        });

        btnPureFootball.setOnClickListener(v -> {
            PredictorConfig c = latestConfig.copy();
            setAllToggles(c, true);
            c.setEnableBookmakerOdds(false);
            c.setEnableFloodlightQuirks(false);
            viewModel.updateConfig(c);
            Toast.makeText(requireContext(), "Pure football mode (bookies & quirks off)", Toast.LENGTH_SHORT).show();
        });

        btnSave.setOnClickListener(v -> {
            PredictorConfig c = latestConfig.copy();
            c.setMonteCarloRuns(500 + sbMcRuns.getProgress() * 100);
            c.setTheOddsApiKey(etOddsKey.getText().toString().trim());
            viewModel.updateConfig(c);
            Toast.makeText(requireContext(), "Settings saved & tables recalculated", Toast.LENGTH_SHORT).show();
        });

        btnReset.setOnClickListener(v -> {
            populated = false;
            viewModel.resetDefaults();
            Toast.makeText(requireContext(), "Defaults restored", Toast.LENGTH_SHORT).show();
        });
    }

    private void rebuildToggles(LinearLayout container, TextView header, AppStateViewModel vm, PredictorConfig cfg) {
        container.removeAllViews();
        int active = 0;
        active += addToggle(container, "1. Club Power Rating (Elo)", cfg.isEnableEloPower(), (c, v) -> c.setEnableEloPower(v), vm);
        active += addToggle(container, "2. Recent Form (Last 8 Games)", cfg.isEnableRecentForm(), (c, v) -> c.setEnableRecentForm(v), vm);
        active += addToggle(container, "3. Home Fortress vs Away Splits", cfg.isEnableHomeAwaySplits(), (c, v) -> c.setEnableHomeAwaySplits(v), vm);
        active += addToggle(container, "4. Recent Head-to-Head History", cfg.isEnableHeadToHead(), (c, v) -> c.setEnableHeadToHead(v), vm);
        active += addToggle(container, "5. Shot Quality & xG Regression", cfg.isEnableXgFinishing(), (c, v) -> c.setEnableXgFinishing(v), vm);
        active += addToggle(container, "6. Automatic Injuries & Suspensions", cfg.isEnableInjuries(), (c, v) -> c.setEnableInjuries(v), vm);
        active += addToggle(container, "7. Manager Changes & New-Manager Bounce", cfg.isEnableManagerBounce(), (c, v) -> c.setEnableManagerBounce(v), vm);
        active += addToggle(container, "8. Live Breaking Club News & Morale", cfg.isEnableClubNews(), (c, v) -> c.setEnableClubNews(v), vm);
        active += addToggle(container, "9. Live Stadium Weather & Climate Fit", cfg.isEnableWeatherClimate(), (c, v) -> c.setEnableWeatherClimate(v), vm);
        active += addToggle(container, "10. Stadium Exposure & Pitch Quality", cfg.isEnableStadiumPitch(), (c, v) -> c.setEnableStadiumPitch(v), vm);
        active += addToggle(container, "11. Away Travel Distance Fatigue (km)", cfg.isEnableTravelFatigue(), (c, v) -> c.setEnableTravelFatigue(v), vm);
        active += addToggle(container, "12. Fixture Congestion & Rest Days", cfg.isEnableRestCongestion(), (c, v) -> c.setEnableRestCongestion(v), vm);
        active += addToggle(container, "13. Local Derby & Rivalry Intensity", cfg.isEnableDerbyIntensity(), (c, v) -> c.setEnableDerbyIntensity(v), vm);
        active += addToggle(container, "14. Set-Piece Threat & Discipline", cfg.isEnableSetPiecesDiscipline(), (c, v) -> c.setEnableSetPiecesDiscipline(v), vm);
        active += addToggle(container, "15. Table Stakes (Top-8 Playoffs & Drop)", cfg.isEnableStakesPressure(), (c, v) -> c.setEnableStakesPressure(v), vm);
        active += addToggle(container, "16. Bookmaker Odds Market Blend", cfg.isEnableBookmakerOdds(), (c, v) -> c.setEnableBookmakerOdds(v), vm);
        active += addToggle(container, "17. Floodlights & Wildcard Quirks", cfg.isEnableFloodlightQuirks(), (c, v) -> c.setEnableFloodlightQuirks(v), vm);
        active += addToggle(container, "18. Self-Learning Trend & Residual Calibration", cfg.isEnableSelfLearning(), (c, v) -> c.setEnableSelfLearning(v), vm);
        header.setText("Intelligence Factor Toggles (" + active + "/18 Active)");
    }

    private int addToggle(LinearLayout container, String label, boolean checked,
                          BiConsumer<PredictorConfig, Boolean> setter, AppStateViewModel vm) {
        Switch sw = new Switch(requireContext());
        sw.setText(label);
        sw.setTextColor(Color.parseColor("#F1F5F9"));
        sw.setTextSize(13f);
        sw.setChecked(checked);
        sw.setPadding(8, 12, 8, 12);
        sw.setOnCheckedChangeListener((buttonView, isChecked) -> {
            PredictorConfig updated = latestConfig.copy();
            setter.accept(updated, isChecked);
            vm.updateConfig(updated);
        });
        container.addView(sw);
        return checked ? 1 : 0;
    }

    private void setAllToggles(PredictorConfig c, boolean val) {
        c.setEnableEloPower(val);
        c.setEnableRecentForm(val);
        c.setEnableHomeAwaySplits(val);
        c.setEnableHeadToHead(val);
        c.setEnableXgFinishing(val);
        c.setEnableInjuries(val);
        c.setEnableManagerBounce(val);
        c.setEnableClubNews(val);
        c.setEnableWeatherClimate(val);
        c.setEnableStadiumPitch(val);
        c.setEnableTravelFatigue(val);
        c.setEnableRestCongestion(val);
        c.setEnableDerbyIntensity(val);
        c.setEnableSetPiecesDiscipline(val);
        c.setEnableStakesPressure(val);
        c.setEnableBookmakerOdds(val);
        c.setEnableFloodlightQuirks(val);
        c.setEnableSelfLearning(val);
    }
}
