package com.championship.predictor.core.model;

import java.util.ArrayList;
import java.util.List;

public class Team {
    private String id;
    private String espnId;
    private String name;
    private String shortName;
    private String primaryColorHex;
    private String secondaryColorHex;
    private Stadium stadium;

    private String managerName;
    /** Number of league matches current manager has been in charge (used for New Manager Bounce). */
    private int managerMatchesInCharge;
    /** True if manager is currently under heavy pressure / interim caretaker. */
    private boolean caretakerOrUnderPressure;

    /** Base Elo rating (Championship average ~1500). */
    private double eloRating;
    /** 0.0 (direct/aerial/physical) to 1.0 (short-passing possession). */
    private double possessionStyle;
    /** 0.0 (struggles in rain/wind) to 1.0 (thrives in wet/windy/cold conditions). */
    private double wetWeatherAffinity;
    /** 0.0 (weak aerial/wind play) to 1.0 (strong direct/wind resilience). */
    private double windResilience;
    /** 0.0 to 1.0 set-piece & physical threat. */
    private double setPieceStrength;
    /** Squad depth 0.0 to 1.0 (mitigates fixture congestion & injuries). */
    private double squadDepth;
    /** "RELEGATED_PL", "ESTABLISHED", "PROMOTED_L1" */
    private String seasonStatus;
    /** Rival team IDs for derby boost. */
    private List<String> rivalTeamIds = new ArrayList<>();

    public Team() {}

    public Team(String id, String name, String shortName, String primaryColorHex, String secondaryColorHex,
                Stadium stadium, String managerName, int managerMatchesInCharge,
                boolean caretakerOrUnderPressure, double eloRating, double possessionStyle,
                double wetWeatherAffinity, double windResilience, double setPieceStrength,
                double squadDepth, String seasonStatus, List<String> rivalTeamIds) {
        this.id = id;
        this.name = name;
        this.shortName = shortName;
        this.primaryColorHex = primaryColorHex;
        this.secondaryColorHex = secondaryColorHex;
        this.stadium = stadium;
        this.managerName = managerName;
        this.managerMatchesInCharge = managerMatchesInCharge;
        this.caretakerOrUnderPressure = caretakerOrUnderPressure;
        this.eloRating = eloRating;
        this.possessionStyle = possessionStyle;
        this.wetWeatherAffinity = wetWeatherAffinity;
        this.windResilience = windResilience;
        this.setPieceStrength = setPieceStrength;
        this.squadDepth = squadDepth;
        this.seasonStatus = seasonStatus;
        this.rivalTeamIds = rivalTeamIds != null ? new ArrayList<>(rivalTeamIds) : new ArrayList<>();
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getEspnId() { return espnId; }
    public void setEspnId(String espnId) { this.espnId = espnId; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getShortName() { return shortName; }
    public void setShortName(String shortName) { this.shortName = shortName; }

    public String getPrimaryColorHex() { return primaryColorHex; }
    public void setPrimaryColorHex(String primaryColorHex) { this.primaryColorHex = primaryColorHex; }

    public String getSecondaryColorHex() { return secondaryColorHex; }
    public void setSecondaryColorHex(String secondaryColorHex) { this.secondaryColorHex = secondaryColorHex; }

    public Stadium getStadium() { return stadium; }
    public void setStadium(Stadium stadium) { this.stadium = stadium; }

    public String getManagerName() { return managerName; }
    public void setManagerName(String managerName) { this.managerName = managerName; }

    public int getManagerMatchesInCharge() { return managerMatchesInCharge; }
    public void setManagerMatchesInCharge(int managerMatchesInCharge) { this.managerMatchesInCharge = managerMatchesInCharge; }

    public boolean isCaretakerOrUnderPressure() { return caretakerOrUnderPressure; }
    public void setCaretakerOrUnderPressure(boolean caretakerOrUnderPressure) { this.caretakerOrUnderPressure = caretakerOrUnderPressure; }

    public double getEloRating() { return eloRating; }
    public void setEloRating(double eloRating) { this.eloRating = eloRating; }

    public double getPossessionStyle() { return possessionStyle; }
    public void setPossessionStyle(double possessionStyle) { this.possessionStyle = possessionStyle; }

    public double getWetWeatherAffinity() { return wetWeatherAffinity; }
    public void setWetWeatherAffinity(double wetWeatherAffinity) { this.wetWeatherAffinity = wetWeatherAffinity; }

    public double getWindResilience() { return windResilience; }
    public void setWindResilience(double windResilience) { this.windResilience = windResilience; }

    public double getSetPieceStrength() { return setPieceStrength; }
    public void setSetPieceStrength(double setPieceStrength) { this.setPieceStrength = setPieceStrength; }

    public double getSquadDepth() { return squadDepth; }
    public void setSquadDepth(double squadDepth) { this.squadDepth = squadDepth; }

    public String getSeasonStatus() { return seasonStatus; }
    public void setSeasonStatus(String seasonStatus) { this.seasonStatus = seasonStatus; }

    public List<String> getRivalTeamIds() { return rivalTeamIds; }
    public void setRivalTeamIds(List<String> rivalTeamIds) { this.rivalTeamIds = rivalTeamIds; }
}
