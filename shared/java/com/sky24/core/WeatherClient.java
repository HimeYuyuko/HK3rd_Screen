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
 * Fully automatic zero-config weather client:
 * 1) Automatically resolves approximate coordinates via IP geolocation (get.geojs.io, cached 6h)
 *    with TimeZone fallback — no manual city picker and no GPS permission needed.
 * 2) Fetches real-time weather from Open-Meteo HTTPS API (cached 30m).
 */
public final class WeatherClient {
    private static final String TAG = "Sky24Weather";
    private static final String PREF_CACHE = "sky24_weather_auto_cache";
    private static final String KEY_STATE = "cached_state";
    private static final String KEY_TEMP = "cached_temp";
    private static final String KEY_TIME = "cached_time_ms";
    private static final String KEY_LAT = "geo_lat";
    private static final String KEY_LON = "geo_lon";
    private static final String KEY_GEO_TIME = "geo_time_ms";
    private static final long WEATHER_TTL_MS = 30L * 60L * 1000L;
    private static final long GEO_TTL_MS = 6L * 60L * 60L * 1000L;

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

    public static void refreshIfStale(Context ctx, boolean force, Callback cb) {
        Context app = ctx.getApplicationContext();
        SharedPreferences sp = app.getSharedPreferences(PREF_CACHE, Context.MODE_PRIVATE);
        long last = sp.getLong(KEY_TIME, 0L);
        long now = System.currentTimeMillis();
        if (!force && (now - last) < WEATHER_TTL_MS) {
            if (cb != null) cb.onWeatherUpdated(getCachedState(app), getCachedTemp(app));
            return;
        }

        IO.execute(() -> {
            try {
                double[] coords = resolveCoords(sp, force);
                String urlStr = String.format(
                        Locale.US,
                        "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current_weather=true",
                        coords[0], coords[1]);
                String body = httpGet(urlStr);
                if (body == null) return;
                JSONObject root = new JSONObject(body);
                JSONObject cw = root.optJSONObject("current_weather");
                if (cw != null) {
                    int code = cw.optInt("weathercode", 0);
                    float temp = (float) cw.optDouble("temperature", Double.NaN);
                    String state = WeatherState.fromWmoCode(code);
                    sp.edit()
                            .putString(KEY_STATE, state)
                            .putFloat(KEY_TEMP, temp)
                            .putLong(KEY_TIME, System.currentTimeMillis())
                            .apply();
                    if (cb != null) cb.onWeatherUpdated(state, temp);
                }
            } catch (Exception e) {
                Log.w(TAG, "Auto weather fetch skipped: " + e.getMessage());
            }
        });
    }

    private static double[] resolveCoords(SharedPreferences sp, boolean force) {
        long geoAge = System.currentTimeMillis() - sp.getLong(KEY_GEO_TIME, 0L);
        if (!force && geoAge < GEO_TTL_MS && sp.contains(KEY_LAT) && sp.contains(KEY_LON)) {
            return new double[]{
                    Double.longBitsToDouble(sp.getLong(KEY_LAT, 0L)),
                    Double.longBitsToDouble(sp.getLong(KEY_LON, 0L))
            };
        }
        try {
            String geoJson = httpGet("https://get.geojs.io/v1/ip/geo.json");
            if (geoJson != null) {
                JSONObject obj = new JSONObject(geoJson);
                double lat = Double.parseDouble(obj.getString("latitude"));
                double lon = Double.parseDouble(obj.getString("longitude"));
                sp.edit()
                        .putLong(KEY_LAT, Double.doubleToRawLongBits(lat))
                        .putLong(KEY_LON, Double.doubleToRawLongBits(lon))
                        .putLong(KEY_GEO_TIME, System.currentTimeMillis())
                        .apply();
                return new double[]{lat, lon};
            }
        } catch (Exception e) {
            Log.w(TAG, "IP geo fallback to TimeZone: " + e.getMessage());
        }
        return WeatherState.fallbackLatLonFromTimeZone();
    }

    private static String httpGet(String urlStr) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(5000);
            conn.setRequestMethod("GET");
            if (conn.getResponseCode() != 200) return null;
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
            }
            return sb.toString();
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }
}
