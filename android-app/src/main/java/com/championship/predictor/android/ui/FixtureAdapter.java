package com.championship.predictor.android.ui;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.championship.predictor.android.R;
import com.championship.predictor.core.model.MatchPrediction;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class FixtureAdapter extends RecyclerView.Adapter<FixtureAdapter.Holder> {

    public interface OnMatchClickListener {
        void onMatchClicked(MatchPrediction prediction);
    }

    private final List<MatchPrediction> items = new ArrayList<>();
    private String favouriteTeamId = "";
    private boolean useMiles = true;
    private boolean useFractionalOdds = false;
    private final OnMatchClickListener listener;

    public FixtureAdapter(OnMatchClickListener listener) {
        this.listener = listener;
    }

    public void submitList(List<MatchPrediction> list, String favouriteTeamId, boolean useMiles, boolean useFractionalOdds) {
        this.items.clear();
        if (list != null) this.items.addAll(list);
        this.favouriteTeamId = favouriteTeamId == null ? "" : favouriteTeamId;
        this.useMiles = useMiles;
        this.useFractionalOdds = useFractionalOdds;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_match_prediction, parent, false);
        return new Holder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        MatchPrediction p = items.get(position);
        boolean isFav = favouriteTeamId.equals(p.getHomeTeamId()) || favouriteTeamId.equals(p.getAwayTeamId());

        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(Color.parseColor(p.isFinished() ? "#0E172A" : "#111C31"));
        cardBg.setCornerRadius(28f);
        String borderHex = isFav ? "#F59E0B" : "#253657";
        if (p.isFinished()) {
            borderHex = "EXACT".equals(p.getGradeResult()) ? "#F59E0B"
                    : ("CORRECT".equals(p.getGradeResult()) ? "#10B981" : "#EF4444");
        }
        cardBg.setStroke(isFav || p.isFinished() ? 3 : 2, Color.parseColor(borderHex));
        h.cardRoot.setBackground(cardBg);

        String kickoff = formatUkKickoff(p.getKickoffIso());
        String rndTag = p.getRound() > 0 ? ("R" + p.getRound() + " • ") : "";
        h.tvMeta.setText(p.isFinished() ? ("FT • " + rndTag + kickoff) : (rndTag + kickoff));

        if (p.isFinished()) {
            if ("EXACT".equals(p.getGradeResult())) {
                h.tvBadges.setText("🎯 EXACT SCORE");
                h.tvBadges.setTextColor(Color.parseColor("#FDE68A"));
            } else if ("CORRECT".equals(p.getGradeResult())) {
                h.tvBadges.setText("✅ CORRECT");
                h.tvBadges.setTextColor(Color.parseColor("#6EE7B7"));
            } else {
                h.tvBadges.setText("❌ WRONG");
                h.tvBadges.setTextColor(Color.parseColor("#FCA5A5"));
            }
        } else {
            StringBuilder badges = new StringBuilder();
            if ("LOCKED".equals(p.getLedgerLockStatus())) badges.append("🔒 LOCKED • ");
            else if ("LOGGED".equals(p.getLedgerLockStatus())) badges.append("🔄 PROVISIONAL • ");
            if (p.isDerbyMatch()) badges.append("DERBY • ");
            badges.append(p.getConfidenceScore()).append("%");
            h.tvBadges.setText(badges.toString());
            h.tvBadges.setTextColor(Color.parseColor("#F59E0B"));
        }

        styleCrest(h.tvHomeCrest, p.getHomeShortName(), p.getHomeColorHex());
        styleCrest(h.tvAwayCrest, p.getAwayShortName(), p.getAwayColorHex());

        h.tvHomeName.setText(p.getHomeTeamName());
        h.tvAwayName.setText(p.getAwayTeamName());
        if (p.isFinished()) {
            h.tvPredScore.setText(p.getActualHomeGoals() + " - " + p.getActualAwayGoals());
            h.tvPredScore.setTextColor(Color.parseColor("#F8FAFC"));
            h.tvPredXg.setVisibility(View.VISIBLE);
            h.tvPredXg.setText("Pred " + p.getPredictedHomeGoals() + " - " + p.getPredictedAwayGoals());
        } else {
            h.tvPredScore.setText(p.getPredictedHomeGoals() + " - " + p.getPredictedAwayGoals());
            h.tvPredScore.setTextColor(Color.parseColor("#10B981"));
            h.tvPredXg.setVisibility(View.GONE);
        }

        int hp = (int) Math.round(p.getHomeWinProbability() * 100);
        int dp = (int) Math.round(p.getDrawProbability() * 100);
        int ap = Math.max(1, 100 - hp - dp);
        setBarWeight(h.barHome, Math.max(1, hp));
        setBarWeight(h.barDraw, Math.max(1, dp));
        setBarWeight(h.barAway, ap);

        h.tvProbLine.setText(String.format(Locale.UK, "%s %d%%   |   Draw %d%%   |   %s %d%%",
                p.getHomeShortName(), hp, dp, p.getAwayShortName(), ap));

        String weather = p.getWeather() != null
                ? String.format(Locale.UK, "%.1f°C • %.0f%s %s",
                p.getWeather().getTemperatureC(),
                useMiles ? p.getWeather().getWindSpeedKmh() * 0.621371 : p.getWeather().getWindSpeedKmh(),
                useMiles ? "mph" : "km/h",
                p.getWeather().getSummary())
                : "Weather N/A";
        String odds = p.getBookmakerOdds() != null
                ? String.format(Locale.UK, "%s: %s / %s / %s",
                p.getBookmakerOdds().getBookmaker(),
                com.championship.predictor.core.model.BookmakerOdds.formatPrice(p.getBookmakerOdds().getHomeWinOdds(), useFractionalOdds),
                com.championship.predictor.core.model.BookmakerOdds.formatPrice(p.getBookmakerOdds().getDrawOdds(), useFractionalOdds),
                com.championship.predictor.core.model.BookmakerOdds.formatPrice(p.getBookmakerOdds().getAwayWinOdds(), useFractionalOdds))
                : "";
        h.tvFooter.setText(weather + (odds.isEmpty() ? "" : "  •  " + odds));

        h.itemView.setOnClickListener(v -> listener.onMatchClicked(p));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    private String formatUkKickoff(String iso) {
        if (iso == null || iso.length() < 10) return iso != null ? iso : "";
        String datePart = iso.substring(8, 10) + "/" + iso.substring(5, 7) + "/" + iso.substring(0, 4);
        if (iso.length() >= 16 && iso.charAt(10) == 'T') {
            return datePart + " " + iso.substring(11, 16);
        }
        return datePart;
    }

    private void styleCrest(TextView tv, String shortName, String hex) {
        tv.setText(shortName);
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(16f);
        try {
            d.setColor(Color.parseColor(hex));
        } catch (Exception e) {
            d.setColor(Color.parseColor("#1D4ED8"));
        }
        tv.setBackground(d);
    }

    private void setBarWeight(View v, int weight) {
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) v.getLayoutParams();
        lp.weight = weight;
        v.setLayoutParams(lp);
    }

    static class Holder extends RecyclerView.ViewHolder {
        final View cardRoot;
        final TextView tvMeta;
        final TextView tvBadges;
        final TextView tvHomeCrest;
        final TextView tvAwayCrest;
        final TextView tvHomeName;
        final TextView tvAwayName;
        final TextView tvPredScore;
        final TextView tvPredXg;
        final View barHome;
        final View barDraw;
        final View barAway;
        final TextView tvProbLine;
        final TextView tvFooter;

        Holder(@NonNull View itemView) {
            super(itemView);
            cardRoot = itemView.findViewById(R.id.cardRoot);
            tvMeta = itemView.findViewById(R.id.tvMatchMeta);
            tvBadges = itemView.findViewById(R.id.tvMatchBadges);
            tvHomeCrest = itemView.findViewById(R.id.tvHomeCrest);
            tvAwayCrest = itemView.findViewById(R.id.tvAwayCrest);
            tvHomeName = itemView.findViewById(R.id.tvHomeName);
            tvAwayName = itemView.findViewById(R.id.tvAwayName);
            tvPredScore = itemView.findViewById(R.id.tvPredScore);
            tvPredXg = itemView.findViewById(R.id.tvPredXg);
            barHome = itemView.findViewById(R.id.barHome);
            barDraw = itemView.findViewById(R.id.barDraw);
            barAway = itemView.findViewById(R.id.barAway);
            tvProbLine = itemView.findViewById(R.id.tvProbLine);
            tvFooter = itemView.findViewById(R.id.tvFooterInfo);
        }
    }
}
