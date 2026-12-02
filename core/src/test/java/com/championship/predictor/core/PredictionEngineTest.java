package com.championship.predictor.core;

import com.championship.predictor.core.data.ChampionshipSeedData;
import com.championship.predictor.core.data.PredictorFacade;
import com.championship.predictor.core.model.LeagueDataset;
import com.championship.predictor.core.model.LeagueStanding;
import com.championship.predictor.core.model.MatchPrediction;
import com.championship.predictor.core.model.PredictedTableRow;
import com.championship.predictor.core.model.PredictorConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

public class PredictionEngineTest {

    @Test
    void seedDatasetContains24ChampionshipClubsAnd12UpcomingFixtures() {
        LeagueDataset ds = ChampionshipSeedData.createDefaultDataset();
        assertEquals(24, ds.getTeams().size(), "EFL Championship must have 24 teams");
        assertEquals(12, ds.getUpcomingRoundFixtures().size(), "Full round must have 12 fixtures");
        assertEquals(216, ds.getSeasonResults().size(), "18 rounds x 12 games = 216 results");
    }

    @Test
    void facadeProducesNormalizedPredictionsAndFull24TeamTables(@TempDir Path tempDir) {
        PredictorFacade facade = new PredictorFacade(tempDir.toFile());
        PredictorFacade.DashboardSnapshot snap = facade.getDashboardSnapshot();

        assertEquals(12, snap.roundPredictions.size());
        assertEquals(24, snap.currentTable.size());
        assertEquals(24, snap.predictedTable.size());

        for (MatchPrediction p : snap.roundPredictions) {
            double sum = p.getHomeWinProbability() + p.getDrawProbability() + p.getAwayWinProbability();
            assertEquals(1.0, sum, 0.02, "H/D/A probabilities must sum to ~1.0");
            assertTrue(p.getFactors().size() >= 8, "Each match must include deep-dive factors");
            assertFalse(p.getTopScorelines().isEmpty());
            assertTrue(p.getConfidenceScore() >= 30 && p.getConfidenceScore() <= 99);
        }

        // Verify current table positions 1..24 and predicted table positions 1..24
        for (int i = 0; i < 24; i++) {
            LeagueStanding cur = snap.currentTable.get(i);
            PredictedTableRow pred = snap.predictedTable.get(i);
            assertEquals(i + 1, cur.getPosition());
            assertEquals(i + 1, pred.getPredictedPosition());
            assertTrue(pred.getPredictedFinalPoints() >= cur.getPoints());
        }
    }

    @Test
    void favouriteTeamSelectionAndOverridesPersist(@TempDir Path tempDir) {
        File dir = tempDir.toFile();
        PredictorFacade facade = new PredictorFacade(dir);
        PredictorFacade.DashboardSnapshot snap = facade.setFavouriteTeam("stoke");
        assertEquals("stoke", snap.favouriteTeam.getId());
        assertNotNull(snap.favouriteCurrentStanding);
        assertNotNull(snap.favouritePredictedRow);
        assertNotNull(snap.favouriteNextMatch);

        // Add custom injury & verify it appears in next snapshot
        snap = facade.addCustomInjury("stoke", "Test Star Striker", "FWD", "OUT", 10, "Hamstring");
        assertTrue(snap.favouriteInjuries.stream().anyMatch(i -> "Test Star Striker".equals(i.getPlayerName())));

        // Reload facade from same dir to verify persistence
        PredictorFacade reloaded = new PredictorFacade(dir);
        PredictorConfig cfg = reloaded.getConfig();
        assertEquals("stoke", cfg.getFavouriteTeamId());
    }

    @Test
    void bookmakerOddsOverrideShiftsProbabilities(@TempDir Path tempDir) {
        PredictorFacade facade = new PredictorFacade(tempDir.toFile());
        PredictorConfig cfg = facade.getConfig();
        cfg.setBookmakerBlendWeight(0.50);
        PredictorFacade.DashboardSnapshot before = facade.updateConfig(cfg);
        MatchPrediction firstBefore = before.roundPredictions.get(0);

        PredictorFacade.DashboardSnapshot after = facade.updateFixtureOdds(
                firstBefore.getFixtureId(), "TestBookie", 1.15, 7.50, 14.00);
        MatchPrediction firstAfter = after.roundPredictions.get(0);

        assertTrue(firstAfter.getHomeWinProbability() > firstBefore.getHomeWinProbability(),
                "Strong home favourite odds must increase blended home win probability");
    }

    @Test
    void expandedPlayoffsGoDownTo8thAndMonthlyHorizonsAreGenerated(@TempDir Path tempDir) {
        assertEquals("AUTO_PROMOTION", com.championship.predictor.core.engine.LeagueTableSimulator.zoneForPosition(2));
        assertEquals("PLAYOFFS", com.championship.predictor.core.engine.LeagueTableSimulator.zoneForPosition(8));
        assertEquals("MIDTABLE", com.championship.predictor.core.engine.LeagueTableSimulator.zoneForPosition(9));
        assertEquals("RELEGATION", com.championship.predictor.core.engine.LeagueTableSimulator.zoneForPosition(22));

        PredictorFacade facade = new PredictorFacade(tempDir.toFile());
        PredictorFacade.DashboardSnapshot snap = facade.getDashboardSnapshot();
        assertNotNull(snap.predictedHorizons);
        assertTrue(snap.predictedHorizons.size() >= 3, "Must include Next Round, monthly horizons, and Final table");
        assertEquals("NEXT_ROUND", snap.predictedHorizons.get(0).getId());
        assertEquals("FINAL", snap.predictedHorizons.get(snap.predictedHorizons.size() - 1).getId());

        int allCount = snap.roundPredictions.get(0).getFactors().size();
        PredictorConfig reduced = facade.getConfig();
        reduced.setEnableWeatherClimate(false);
        reduced.setEnableBookmakerOdds(false);
        reduced.setEnableFloodlightQuirks(false);
        PredictorFacade.DashboardSnapshot afterToggle = facade.updateConfig(reduced);
        assertTrue(afterToggle.roundPredictions.get(0).getFactors().size() < allCount,
                "Toggling factors off must remove them from match predictions");
    }

    @Test
    void selfLearningWalkForwardBacktestLearnsTrendsAndAmendsFuturePredictions(@TempDir Path tempDir) {
        PredictorFacade facade = new PredictorFacade(tempDir.toFile());
        PredictorFacade.DashboardSnapshot snap = facade.getDashboardSnapshot();

        assertNotNull(snap.learningReport);
        assertEquals(168, snap.learningReport.matchesEvaluated, "216 season matches minus 48 warmup = 168 backtested");
        assertTrue(snap.learningReport.brierScore > 0.0 && snap.learningReport.brierScore < 1.0);
        assertFalse(snap.learningReport.factorSkills.isEmpty());
        assertFalse(snap.learningReport.learnedInsights.isEmpty());
        assertFalse(snap.learningReport.recentAudits.isEmpty());
        assertFalse(snap.learningReport.learningTrendBlocks.isEmpty(), "Must compute chronological learning trend blocks");
        assertFalse(snap.learningReport.tableBacktests.isEmpty(), "Must compute historical league table backtests");
        assertEquals(24, snap.learningReport.tableBacktests.get(0).rows.size(), "Table backtest must compare all 24 clubs");
        assertNotNull(snap.learningReport.learningVerdict);
        assertTrue(snap.learningReport.factorMultipliers.containsKey("weather"), "Weather must be tracked in self-learning multipliers");
        assertEquals(6, snap.learningReport.modelComparisons.size(), "Must compare all 6 competing prediction models");
        assertTrue(snap.learningReport.modelComparisons.get(0).recommendedLeader, "Top-ranked model must be flagged as leader");
        assertFalse(snap.learningReport.modelComparisons.get(0).overTimeBlocks.isEmpty(), "Models must track performance over time");

        PredictorConfig weatherPreset = facade.getConfig();
        weatherPreset.applyModelProfile("WEATHER_GRIT");
        assertEquals("WEATHER_GRIT", weatherPreset.getActiveModelProfile());
        assertTrue(weatherPreset.getWeatherWeight() > 1.5);

        boolean hasLearningFactor = snap.roundPredictions.get(0).getFactors().stream()
                .anyMatch(f -> "LEARNING".equals(f.getCategory()));
        assertTrue(hasLearningFactor, "Self-learning calibration must amend upcoming predictions when enabled");

        PredictorConfig off = facade.getConfig();
        off.setEnableSelfLearning(false);
        PredictorFacade.DashboardSnapshot snapOff = facade.updateConfig(off);
        boolean stillHas = snapOff.roundPredictions.get(0).getFactors().stream()
                .anyMatch(f -> "LEARNING".equals(f.getCategory()));
        assertFalse(stillHas, "Disabling self-learning must remove the calibration factor");
    }
}
