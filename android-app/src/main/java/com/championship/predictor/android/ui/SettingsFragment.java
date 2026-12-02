package com.championship.predictor.android.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.championship.predictor.android.AppStateViewModel;
import com.championship.predictor.android.R;
import com.championship.predictor.core.model.PredictorConfig;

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

        TextView tvMcRuns = view.findViewById(R.id.tvMcRuns);
        SeekBar sbMcRuns = view.findViewById(R.id.sbMcRuns);
        EditText etFdKey = view.findViewById(R.id.etFootballDataKey);
        EditText etOddsKey = view.findViewById(R.id.etOddsApiKey);
        Button btnSave = view.findViewById(R.id.btnSaveSettings);
        Button btnReset = view.findViewById(R.id.btnFactoryReset);

        sbMcRuns.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int runs = 500 + progress * 100;
                tvMcRuns.setText("Monte Carlo Season Runs: " + runs);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        viewModel.getSnapshot().observe(getViewLifecycleOwner(), snap -> {
            if (snap == null || snap.config == null) return;
            latestConfig = snap.config.copy();
            if (!populated) {
                int prog = Math.max(0, Math.min(35, (latestConfig.getMonteCarloRuns() - 500) / 100));
                sbMcRuns.setProgress(prog);
                tvMcRuns.setText("Monte Carlo Season Runs: " + latestConfig.getMonteCarloRuns());
                etFdKey.setText(latestConfig.getFootballDataOrgApiKey());
                etOddsKey.setText(latestConfig.getTheOddsApiKey());
                populated = true;
            }
        });

        btnSave.setOnClickListener(v -> {
            PredictorConfig c = latestConfig.copy();
            c.setMonteCarloRuns(500 + sbMcRuns.getProgress() * 100);
            c.setFootballDataOrgApiKey(etFdKey.getText().toString().trim());
            c.setTheOddsApiKey(etOddsKey.getText().toString().trim());
            viewModel.updateConfig(c);
            Toast.makeText(requireContext(), "Settings saved", Toast.LENGTH_SHORT).show();
        });

        btnReset.setOnClickListener(v -> {
            populated = false;
            viewModel.resetDefaults();
            Toast.makeText(requireContext(), "Defaults restored", Toast.LENGTH_SHORT).show();
        });
    }
}
