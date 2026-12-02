package com.championship.predictor.android;

import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.championship.predictor.android.ui.FavouriteTeamFragment;
import com.championship.predictor.android.ui.IntelligenceFragment;
import com.championship.predictor.android.ui.LeagueTableFragment;
import com.championship.predictor.android.ui.PredictionsFragment;
import com.championship.predictor.android.ui.SettingsFragment;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.button.MaterialButton;

public class MainActivity extends AppCompatActivity {
    private AppStateViewModel viewModel;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // Keep top header cleanly below Android status bar (battery/Wi-Fi/clock) on Android 15+ edge-to-edge
        WindowInsetsControllerCompat insetsCtrl = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        if (insetsCtrl != null) {
            insetsCtrl.setAppearanceLightStatusBars(false);
            insetsCtrl.setAppearanceLightNavigationBars(false);
        }

        View rootView = findViewById(R.id.mainRootLayout);
        View topHeaderBar = findViewById(R.id.topHeaderBar);
        BottomNavigationView bottomNav = findViewById(R.id.bottomNav);
        final int headerPadLeft = topHeaderBar.getPaddingLeft();
        final int headerPadTop = topHeaderBar.getPaddingTop();
        final int headerPadRight = topHeaderBar.getPaddingRight();
        final int headerPadBottom = topHeaderBar.getPaddingBottom();
        final int navPadBottom = bottomNav.getPaddingBottom();

        ViewCompat.setOnApplyWindowInsetsListener(rootView, (v, windowInsets) -> {
            Insets bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            topHeaderBar.setPadding(headerPadLeft, headerPadTop + bars.top, headerPadRight, headerPadBottom);
            bottomNav.setPadding(bottomNav.getPaddingLeft(), bottomNav.getPaddingTop(),
                    bottomNav.getPaddingRight(), navPadBottom + bars.bottom);
            return windowInsets;
        });

        viewModel = new ViewModelProvider(this).get(AppStateViewModel.class);

        TextView tvTitle = findViewById(R.id.tvTopTitle);
        TextView tvSubtitle = findViewById(R.id.tvTopSubtitle);
        TextView tvSyncStatus = findViewById(R.id.tvSyncStatus);
        MaterialButton btnSync = findViewById(R.id.btnSyncLive);

        btnSync.setOnClickListener(v -> viewModel.syncLiveData());

        viewModel.isSyncing().observe(this, syncing -> {
            boolean busy = Boolean.TRUE.equals(syncing);
            btnSync.setEnabled(!busy);
            btnSync.setText(busy ? "Syncing..." : getString(R.string.sync_now));
        });

        viewModel.getSnapshot().observe(this, snap -> {
            if (snap == null) return;
            tvTitle.setText(snap.leagueName + " Predictor");
            String favLabel = snap.favouriteTeam != null ? " • ★ " + snap.favouriteTeam.getShortName() : "";
            tvSubtitle.setText(snap.season + " • Round " + snap.currentRound + favLabel);
            tvSyncStatus.setText(snap.syncStatusSummary != null ? snap.syncStatusSummary : "Ready");
        });

        bottomNav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == R.id.nav_predictions) {
                showFragment(new PredictionsFragment());
                return true;
            } else if (id == R.id.nav_table) {
                showFragment(new LeagueTableFragment());
                return true;
            } else if (id == R.id.nav_favourite) {
                showFragment(new FavouriteTeamFragment());
                return true;
            } else if (id == R.id.nav_intel) {
                showFragment(new IntelligenceFragment());
                return true;
            } else if (id == R.id.nav_settings) {
                showFragment(new SettingsFragment());
                return true;
            }
            return false;
        });

        if (savedInstanceState == null) {
            bottomNav.setSelectedItemId(R.id.nav_predictions);
        }
    }

    private void showFragment(Fragment fragment) {
        getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.fragmentContainer, fragment)
                .commit();
    }
}
