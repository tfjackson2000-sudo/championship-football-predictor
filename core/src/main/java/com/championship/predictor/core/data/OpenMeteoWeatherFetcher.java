package com.championship.predictor.core.data;

import com.championship.predictor.core.model.Stadium;
import com.championship.predictor.core.model.WeatherCondition;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.Locale;

/**
 * Fetches live zero-key stadium weather forecasts from Open-Meteo (https://open-meteo.com).
 */
public class OpenMeteoWeatherFetcher {

    public WeatherCondition fetchForStadium(Stadium stadium, String matchDateIso) {
        if (stadium == null) return null;
        try {
            String url = String.format(Locale.US,
                    "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f"
                            + "&daily=weather_code,temperature_2m_max,precipitation_sum,precipitation_probability_max,wind_speed_10m_max,wind_gusts_10m_max"
                            + "&timezone=Europe%%2FLondon&forecast_days=7",
                    stadium.getLatitude(), stadium.getLongitude());

            String body = HttpHelper.get(url, null);
            JsonObject root = JsonParser.parseString(body).getAsJsonObject();
            JsonObject daily = root.getAsJsonObject("daily");
            if (daily == null) return null;

            JsonArray times = daily.getAsJsonArray("time");
            int idx = 0;
            String targetDate = matchDateIso != null && matchDateIso.length() >= 10
                    ? matchDateIso.substring(0, 10) : "";
            if (times != null && !targetDate.isEmpty()) {
                for (int i = 0; i < times.size(); i++) {
                    if (targetDate.equals(times.get(i).getAsString())) {
                        idx = i;
                        break;
                    }
                }
            }

            double temp = getDouble(daily, "temperature_2m_max", idx, 8.0);
            double rain = getDouble(daily, "precipitation_sum", idx, 0.0);
            int precipProb = (int) Math.round(getDouble(daily, "precipitation_probability_max", idx, 25.0));
            double wind = getDouble(daily, "wind_speed_10m_max", idx, 16.0);
            double gust = getDouble(daily, "wind_gusts_10m_max", idx, 26.0);
            int wmoCode = (int) Math.round(getDouble(daily, "weather_code", idx, 3.0));

            String code = mapWmoCode(wmoCode, rain, wind);
            String summary = describeWeather(code, temp, wind, rain);
            return new WeatherCondition(temp, wind, gust, rain, precipProb, code, summary, "Open-Meteo Live");
        } catch (Exception e) {
            return null;
        }
    }

    private double getDouble(JsonObject obj, String key, int idx, double def) {
        try {
            JsonArray arr = obj.getAsJsonArray(key);
            if (arr != null && idx < arr.size() && !arr.get(idx).isJsonNull()) {
                return arr.get(idx).getAsDouble();
            }
        } catch (Exception ignored) {}
        return def;
    }

    private String mapWmoCode(int wmo, double rain, double wind) {
        if (wmo >= 95) return "STORM";
        if (wmo >= 71 && wmo <= 77) return "SNOW";
        if (rain >= 8.0 || wmo == 65 || wmo == 82) return "HEAVY_RAIN";
        if (rain >= 1.5 || (wmo >= 51 && wmo <= 67) || (wmo >= 80 && wmo <= 81)) return "RAIN";
        if (wind >= 32.0) return "WINDY";
        if (wmo == 45 || wmo == 48) return "FOG";
        if (wmo >= 2) return "CLOUDY";
        return "CLEAR";
    }

    private String describeWeather(String code, double temp, double wind, double rain) {
        switch (code) {
            case "STORM": return "Stormy & Blustery";
            case "SNOW": return "Wintry Sleet / Snow";
            case "HEAVY_RAIN": return "Heavy Driving Rain";
            case "RAIN": return wind >= 28.0 ? "Wet & Windy" : "Rain Showers";
            case "WINDY": return "High Gusty Winds";
            case "FOG": return "Misty / Foggy";
            case "CLOUDY": return temp < 5.0 ? "Cold & Overcast" : "Cloudy";
            default: return temp < 5.0 ? "Crisp & Clear" : "Clear & Dry";
        }
    }
}
