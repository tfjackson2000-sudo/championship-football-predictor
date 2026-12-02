package com.championship.predictor.core.model;

public class Stadium {
    private String name;
    private String city;
    private double latitude;
    private double longitude;
    private int capacity;
    /** 0.0 (sheltered bowl) to 1.0 (highly wind/rain exposed like bet365 / Turf Moor / Riverside). */
    private double weatherExposure;
    /** 0.0 (heavy winter pitch) to 1.0 (carpet hybrid turf). */
    private double pitchQuality;
    private int altitudeMeters;

    public Stadium() {}

    public Stadium(String name, String city, double latitude, double longitude,
                   int capacity, double weatherExposure, double pitchQuality, int altitudeMeters) {
        this.name = name;
        this.city = city;
        this.latitude = latitude;
        this.longitude = longitude;
        this.capacity = capacity;
        this.weatherExposure = weatherExposure;
        this.pitchQuality = pitchQuality;
        this.altitudeMeters = altitudeMeters;
    }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }

    public double getLatitude() { return latitude; }
    public void setLatitude(double latitude) { this.latitude = latitude; }

    public double getLongitude() { return longitude; }
    public void setLongitude(double longitude) { this.longitude = longitude; }

    public int getCapacity() { return capacity; }
    public void setCapacity(int capacity) { this.capacity = capacity; }

    public double getWeatherExposure() { return weatherExposure; }
    public void setWeatherExposure(double weatherExposure) { this.weatherExposure = weatherExposure; }

    public double getPitchQuality() { return pitchQuality; }
    public void setPitchQuality(double pitchQuality) { this.pitchQuality = pitchQuality; }

    public int getAltitudeMeters() { return altitudeMeters; }
    public void setAltitudeMeters(int altitudeMeters) { this.altitudeMeters = altitudeMeters; }
}
