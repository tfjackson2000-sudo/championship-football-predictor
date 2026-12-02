package com.championship.predictor.core.data;

import com.championship.predictor.core.model.BookmakerOdds;
import com.championship.predictor.core.model.InjuryReport;
import com.championship.predictor.core.model.NewsItem;
import com.championship.predictor.core.model.PredictorConfig;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Saves and restores user configuration (favourite team, factor weights, API keys)
 * plus custom user-entered injuries, news alerts, and bookmaker odds overrides to JSON.
 * Works identically on both Android internal storage and PC home directory.
 */
public class LocalStateStore {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private final File stateFile;

    public static class PersistedState {
        public PredictorConfig config = new PredictorConfig();
        public List<InjuryReport> customInjuries = new ArrayList<>();
        public List<NewsItem> customNews = new ArrayList<>();
        public Map<String, BookmakerOdds> customOddsByFixtureId = new LinkedHashMap<>();
    }

    public LocalStateStore(File storageDir) {
        if (storageDir != null && !storageDir.exists()) {
            storageDir.mkdirs();
        }
        this.stateFile = new File(storageDir, "predictor_state.json");
    }

    public PersistedState load() {
        if (!stateFile.exists()) {
            return new PersistedState();
        }
        try (InputStreamReader reader = new InputStreamReader(new FileInputStream(stateFile), StandardCharsets.UTF_8)) {
            PersistedState loaded = GSON.fromJson(reader, PersistedState.class);
            if (loaded == null) return new PersistedState();
            if (loaded.config == null) loaded.config = new PredictorConfig();
            if (loaded.customInjuries == null) loaded.customInjuries = new ArrayList<>();
            if (loaded.customNews == null) loaded.customNews = new ArrayList<>();
            if (loaded.customOddsByFixtureId == null) loaded.customOddsByFixtureId = new LinkedHashMap<>();
            return loaded;
        } catch (Exception e) {
            return new PersistedState();
        }
    }

    public void save(PersistedState state) {
        try {
            File parent = stateFile.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            try (OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(stateFile), StandardCharsets.UTF_8)) {
                GSON.toJson(state, writer);
            }
        } catch (Exception ignored) {}
    }
}
