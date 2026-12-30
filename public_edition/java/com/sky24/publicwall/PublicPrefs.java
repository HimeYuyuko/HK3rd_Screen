package com.sky24.publicwall;

import android.content.Context;
import android.content.SharedPreferences;

import com.sky24.core.ClockRenderer;
import com.sky24.core.WeatherState;

import java.io.File;

public final class PublicPrefs {
    public static final String FILE = "sky24_public_prefs";
    public static final String KEY_HOME_VER = "home_img_ver";
    public static final String KEY_LOCK_VER = "lock_img_ver";
    public static final String KEY_HOME_SCALE = "home_scale_pct";
    public static final String KEY_LOCK_SCALE = "lock_scale_pct";
    public static final String KEY_HOME_OFFX = "home_offx_pct";
    public static final String KEY_LOCK_OFFX = "lock_offx_pct";
    public static final String KEY_HOME_OFFY = "home_offy_pct";
    public static final String KEY_LOCK_OFFY = "lock_offy_pct";
    public static final String KEY_AUTO_CUTOUT = "auto_cutout";
    public static final String KEY_LOCK_CLOCK = "lock_clock_enabled";
    public static final String KEY_CLOCK_FONT = "clock_font";
    public static final String KEY_CLOCK_Y = "clock_y_pct";
    public static final String KEY_DYNAMIC_FX = "dynamic_fx";
    public static final String KEY_WEATHER_MODE = "weather_mode";
    public static final String KEY_CITY_ID = "city_id";

    private PublicPrefs() {}

    public static SharedPreferences get(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static File getSlotFile(Context ctx, boolean isLock) {
        return new File(ctx.getApplicationContext().getFilesDir(),
                isLock ? "cutout_lock.webp" : "cutout_home.webp");
    }

    public static long getSlotVer(Context ctx, boolean isLock) {
        return get(ctx).getLong(isLock ? KEY_LOCK_VER : KEY_HOME_VER, 0L);
    }

    public static void bumpSlotVer(Context ctx, boolean isLock) {
        get(ctx).edit().putLong(isLock ? KEY_LOCK_VER : KEY_HOME_VER, System.currentTimeMillis()).apply();
    }

    public static int getScalePct(Context ctx, boolean isLock) {
        return get(ctx).getInt(isLock ? KEY_LOCK_SCALE : KEY_HOME_SCALE, 95);
    }

    public static int getOffXPct(Context ctx, boolean isLock) {
        return get(ctx).getInt(isLock ? KEY_LOCK_OFFX : KEY_HOME_OFFX, 0);
    }

    public static int getOffYPct(Context ctx, boolean isLock) {
        return get(ctx).getInt(isLock ? KEY_LOCK_OFFY : KEY_HOME_OFFY, 0);
    }

    public static boolean isAutoCutout(Context ctx) {
        return get(ctx).getBoolean(KEY_AUTO_CUTOUT, true);
    }

    public static boolean isLockClockEnabled(Context ctx) {
        return get(ctx).getBoolean(KEY_LOCK_CLOCK, true);
    }

    public static String getClockFont(Context ctx) {
        return get(ctx).getString(KEY_CLOCK_FONT, ClockRenderer.FONT_ORBITRON);
    }

    public static int getClockYPct(Context ctx) {
        return get(ctx).getInt(KEY_CLOCK_Y, 20);
    }

    public static boolean isDynamicFxEnabled(Context ctx) {
        return get(ctx).getBoolean(KEY_DYNAMIC_FX, true);
    }

    public static String getWeatherMode(Context ctx) {
        return get(ctx).getString(KEY_WEATHER_MODE, WeatherState.MODE_AUTO);
    }

    public static String getCityId(Context ctx) {
        return get(ctx).getString(KEY_CITY_ID, "seoul");
    }
}
