package com.sky24.core;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Lightweight zero-API-key real-time weather client powered by Open-Meteo HTTPS API.
 * Caches weather for 30 minutes to minimize network/battery usage and degrades gracefully offline.
 */
public final class WeatherClient {
    private static final String TAG = "Sky24Weather";
    private static final String PREF_CACHE = "sky24_weather_cache";
    private static final String KEY_STATE = "cached_state";
    private static final String KEY_TEMP = "cached_temp";
    private static final String KEY_TIME = "cached_time_ms";
    private static final String KEY_CITY = "cached_city";
    private static final long TTL_MS = 30L * 60L * 1000L;

    public interface Callback {
        void onWeatherUpdated(String weatherState, float tempC);
    }

    private static final ExecutorService IO = Executors.newSingleThreadExecutor();

    private WeatherClient() {}

    public static String getCachedState(Context ctx) {
        return ctx.getApplicationContext()
                .getSharedPreferences(PREF_CACHE, Context.MODE_PRIVATE)
                .getString(KEY_STATE, WeatherState.CLEAR);
    }

    public static float getCachedTemp(Context ctx) {
        return ctx.getApplicationContext()
                .getSharedPreferences(PREF_CACHE, Context.MODE_PRIVATE)
                .getFloat(KEY_TEMP, Float.NaN);
    }

    public static void refreshIfStale(Context ctx, String cityId, boolean force, Callback cb) {
        Context app = ctx.getApplicationContext();
        SharedPreferences sp = app.getSharedPreferences(PREF_CACHE, Context.MODE_PRIVATE);
        long last = sp.getLong(KEY_TIME, 0L);
        String lastCity = sp.getString(KEY_CITY, "");
        long now = System.currentTimeMillis();
        if (!force && cityId.equals(lastCity) && (now - last) < TTL_MS) {
            if (cb != null) cb.onWeatherUpdated(getCachedState(app), getCachedTemp(app));
            return;
        }

        WeatherState.City city = WeatherState.findCity(cityId);
        IO.execute(() -> {
            HttpURLConnection conn = null;
            try {
                String urlStr = String.format(
                        Locale.US,
                        "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current_weather=true",
                        city.lat, city.lon);
                conn = (HttpURLConnection) new URL(urlStr).openConnection();
                conn.setConnectTimeout(6000);
                conn.setReadTimeout(6000);
                conn.setRequestMethod("GET");
                if (conn.getResponseCode() == 200) {
                    StringBuilder sb = new StringBuilder();
                    try (BufferedReader br = new BufferedReader(
                            new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = br.readLine()) != null) sb.append(line);
                    }
                    JSONObject root = new JSONObject(sb.toString());
                    JSONObject cw = root.optJSONObject("current_weather");
                    if (cw != null) {
                        int code = cw.optInt("weathercode", 0);
                        float temp = (float) cw.optDouble("temperature", Double.NaN);
                        String state = WeatherState.fromWmoCode(code);
                        sp.edit()
                                .putString(KEY_STATE, state)
                                .putFloat(KEY_TEMP, temp)
                                .putLong(KEY_TIME, System.currentTimeMillis())
                                .putString(KEY_CITY, city.id)
                                .apply();
                        if (cb != null) cb.onWeatherUpdated(state, temp);
                    }
                }
            } catch (Exception e) {
                Log.w(TAG, "Weather fetch skipped (offline?): " + e.getMessage());
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }
}
