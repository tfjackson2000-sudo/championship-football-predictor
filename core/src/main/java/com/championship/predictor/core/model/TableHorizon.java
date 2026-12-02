package com.championship.predictor.core.model;

import java.util.ArrayList;
import java.util.List;

/**
 * A projected 24-team Championship league table snapshot at a specific milestone:
 * After Next Round, End of each month (Dec..Apr), or Final Season Table (May).
 */
public class TableHorizon {
    private String id;
    private String label;
    private String cutoffDateIso;
    private int matchesIncluded;
    private List<PredictedTableRow> rows = new ArrayList<>();

    public TableHorizon() {}

    public TableHorizon(String id, String label, String cutoffDateIso, int matchesIncluded, List<PredictedTableRow> rows) {
        this.id = id;
        this.label = label;
        this.cutoffDateIso = cutoffDateIso;
        this.matchesIncluded = matchesIncluded;
        this.rows = rows != null ? rows : new ArrayList<>();
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }

    public String getCutoffDateIso() { return cutoffDateIso; }
    public void setCutoffDateIso(String cutoffDateIso) { this.cutoffDateIso = cutoffDateIso; }

    public int getMatchesIncluded() { return matchesIncluded; }
    public void setMatchesIncluded(int matchesIncluded) { this.matchesIncluded = matchesIncluded; }

    public List<PredictedTableRow> getRows() { return rows; }
    public void setRows(List<PredictedTableRow> rows) { this.rows = rows; }
}
