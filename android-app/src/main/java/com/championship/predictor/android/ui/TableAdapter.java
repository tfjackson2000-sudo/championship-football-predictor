package com.championship.predictor.android.ui;

import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.championship.predictor.android.R;
import com.championship.predictor.core.model.LeagueStanding;
import com.championship.predictor.core.model.PredictedTableRow;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class TableAdapter extends RecyclerView.Adapter<TableAdapter.Holder> {
    private boolean predictedMode = false;
    private String favouriteTeamId = "";
    private final List<LeagueStanding> currentRows = new ArrayList<>();
    private final List<PredictedTableRow> predictedRows = new ArrayList<>();

    public void setCurrentData(List<LeagueStanding> rows, String favId) {
        this.predictedMode = false;
        this.favouriteTeamId = favId == null ? "" : favId;
        this.currentRows.clear();
        if (rows != null) this.currentRows.addAll(rows);
        notifyDataSetChanged();
    }

    public void setPredictedData(List<PredictedTableRow> rows, String favId) {
        this.predictedMode = true;
        this.favouriteTeamId = favId == null ? "" : favId;
        this.predictedRows.clear();
        if (rows != null) this.predictedRows.addAll(rows);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_table_row, parent, false);
        return new Holder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        if (!predictedMode) {
            LeagueStanding r = currentRows.get(position);
            boolean isFav = favouriteTeamId.equals(r.getTeamId());
            h.root.setBackgroundColor(isFav ? Color.parseColor("#26F59E0B")
                    : (position % 2 == 0 ? Color.parseColor("#111C31") : Color.parseColor("#0F172A")));
            h.zoneStripe.setBackgroundColor(zoneColor(r.getZone()));
            h.tvPos.setText(String.valueOf(r.getPosition()));
            h.tvClub.setText((isFav ? "★ " : "") + r.getTeamName());
            String form = String.join("", r.getRecentForm());
            h.tvMetrics.setText(String.format(Locale.UK, "%2d  %+3d  %2d  %s",
                    r.getPlayed(), r.getGoalDifference(), r.getPoints(), form));
        } else {
            PredictedTableRow r = predictedRows.get(position);
            boolean isFav = favouriteTeamId.equals(r.getTeamId());
            h.root.setBackgroundColor(isFav ? Color.parseColor("#26F59E0B")
                    : (position % 2 == 0 ? Color.parseColor("#111C31") : Color.parseColor("#0F172A")));
            h.zoneStripe.setBackgroundColor(zoneColor(r.getProjectedZone()));
            h.tvPos.setText(String.valueOf(r.getPredictedPosition()));
            String move = r.getPositionChange() > 0 ? " ▲" + r.getPositionChange()
                    : (r.getPositionChange() < 0 ? " ▼" + Math.abs(r.getPositionChange()) : "");
            h.tvClub.setText((isFav ? "★ " : "") + r.getTeamName() + move);
            h.tvMetrics.setText(String.format(Locale.UK, "%4.1f  P:%.0f%% R:%.0f%%",
                    r.getPredictedFinalPoints(),
                    r.getAutoPromotionProbability() + r.getPlayoffProbability(),
                    r.getRelegationProbability()));
        }
    }

    @Override
    public int getItemCount() {
        return predictedMode ? predictedRows.size() : currentRows.size();
    }

    private int zoneColor(String zone) {
        if ("AUTO_PROMOTION".equals(zone)) return Color.parseColor("#10B981");
        if ("PLAYOFFS".equals(zone)) return Color.parseColor("#38BDF8");
        if ("RELEGATION".equals(zone)) return Color.parseColor("#EF4444");
        return Color.parseColor("#334155");
    }

    static class Holder extends RecyclerView.ViewHolder {
        final View root;
        final View zoneStripe;
        final TextView tvPos;
        final TextView tvClub;
        final TextView tvMetrics;

        Holder(@NonNull View itemView) {
            super(itemView);
            root = itemView.findViewById(R.id.tableRowRoot);
            zoneStripe = itemView.findViewById(R.id.viewZoneStripe);
            tvPos = itemView.findViewById(R.id.tvRowPos);
            tvClub = itemView.findViewById(R.id.tvRowClub);
            tvMetrics = itemView.findViewById(R.id.tvRowMetrics);
        }
    }
}
