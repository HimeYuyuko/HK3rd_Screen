package com.sky24.core;

import java.util.TimeZone;

/**
 * Weather categories + Open-Meteo WMO code mapping + TimeZone fallback coordinates.
 */
public final class WeatherState {
    public static final String MODE_AUTO = "auto";
    public static final String CLEAR = "clear";
    public static final String CLOUDY = "cloudy";
    public static final String RAIN = "rain";
    public static final String SNOW = "snow";

    private WeatherState() {}

    public static String fromWmoCode(int code) {
        if (code == 0 || code == 1) return CLEAR;
        if (code == 2 || code == 3 || code == 45 || code == 48) return CLOUDY;
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return SNOW;
        if ((code >= 51 && code <= 67) || (code >= 80 && code <= 82) || code >= 95) return RAIN;
        return CLEAR;
    }

    public static String displayBadge(String weather) {
        if (RAIN.equals(weather)) return "RAIN";
        if (SNOW.equals(weather)) return "SNOW";
        if (CLOUDY.equals(weather)) return "CLOUDY";
        return "CLEAR";
    }

    /** Sensible fallback coordinates from device TimeZone when IP geolocation is unavailable. */
    public static double[] fallbackLatLonFromTimeZone() {
        String tz = TimeZone.getDefault().getID();
        if (tz != null) {
            if (tz.contains("Seoul")) return new double[]{37.5665, 126.9780};
            if (tz.contains("Tokyo")) return new double[]{35.6762, 139.6503};
            if (tz.contains("Shanghai") || tz.contains("Hong_Kong")) return new double[]{31.2304, 121.4737};
            if (tz.contains("Taipei")) return new double[]{25.0330, 121.5654};
            if (tz.contains("Los_Angeles")) return new double[]{34.0522, -118.2437};
            if (tz.contains("New_York")) return new double[]{40.7128, -74.0060};
            if (tz.contains("London")) return new double[]{51.5072, -0.1276};
        }
        return new double[]{37.5665, 126.9780};
    }
}
