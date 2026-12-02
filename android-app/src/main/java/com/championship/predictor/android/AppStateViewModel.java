package com.championship.predictor.android;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.championship.predictor.core.data.PredictorFacade;
import com.championship.predictor.core.model.PredictorConfig;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class AppStateViewModel extends AndroidViewModel {
    private final PredictorFacade facade;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final MutableLiveData<PredictorFacade.DashboardSnapshot> snapshotLiveData = new MutableLiveData<>();
    private final MutableLiveData<Boolean> syncingLiveData = new MutableLiveData<>(false);

    public AppStateViewModel(@NonNull Application application) {
        super(application);
        this.facade = new PredictorFacade(application.getFilesDir());
        loadInitial();
        syncLiveData();
    }

    public LiveData<PredictorFacade.DashboardSnapshot> getSnapshot() {
        return snapshotLiveData;
    }

    public LiveData<Boolean> isSyncing() {
        return syncingLiveData;
    }

    public void loadInitial() {
        executor.execute(() -> snapshotLiveData.postValue(facade.getDashboardSnapshot()));
    }

    public void syncLiveData() {
        syncingLiveData.postValue(true);
        executor.execute(() -> {
            try {
                PredictorFacade.DashboardSnapshot snap = facade.syncLiveData();
                snapshotLiveData.postValue(snap);
            } finally {
                syncingLiveData.postValue(false);
            }
        });
    }

    public void setFavouriteTeam(String teamId) {
        executor.execute(() -> snapshotLiveData.postValue(facade.setFavouriteTeam(teamId)));
    }

    public void updateConfig(PredictorConfig cfg) {
        executor.execute(() -> snapshotLiveData.postValue(facade.updateConfig(cfg)));
    }

    public void applyModelProfile(String profileId) {
        executor.execute(() -> snapshotLiveData.postValue(facade.applyModelProfile(profileId)));
    }

    public void addInjury(String teamId, String player, String pos, String status, int impact, String reason) {
        executor.execute(() -> snapshotLiveData.postValue(
                facade.addCustomInjury(teamId, player, pos, status, impact, reason)));
    }

    public void addNews(String teamId, String headline, String category, double sentiment) {
        executor.execute(() -> snapshotLiveData.postValue(
                facade.addCustomNews(teamId, headline, category, sentiment)));
    }

    public void updateFixtureOdds(String fixtureId, String bookmaker, double h, double d, double a) {
        executor.execute(() -> snapshotLiveData.postValue(
                facade.updateFixtureOdds(fixtureId, bookmaker, h, d, a)));
    }

    public void resetDefaults() {
        executor.execute(() -> snapshotLiveData.postValue(facade.resetDefaults()));
    }

    @Override
    protected void onCleared() {
        super.onCleared();
        executor.shutdownNow();
    }
}
