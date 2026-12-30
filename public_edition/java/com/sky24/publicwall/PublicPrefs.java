package com.sky24.publicwall;

import android.content.Context;
import android.content.SharedPreferences;

import com.sky24.core.ClockRenderer;
import com.sky24.core.WeatherState;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

public final class PublicPrefs {
    public static final String FILE = "sky24_public_prefs";
    public static final String KEY_HOME_VER = "home_pool_ver";
    public static final String KEY_LOCK_VER = "lock_pool_ver";
    public static final String KEY_HOME_SCALE = "home_scale_pct";
    public static final String KEY_LOCK_SCALE = "lock_scale_pct";
    public static final String KEY_HOME_OFFX = "home_offx_pct";
    public static final String KEY_LOCK_OFFX = "lock_offx_pct";
    public static final String KEY_HOME_OFFY = "home_offy_pct";
    public static final String KEY_LOCK_OFFY = "lock_offy_pct";
    public static final String KEY_ENABLE_LOCK = "enable_lock_screen";
    public static final String KEY_ENABLE_HOME = "enable_home_screen";
    public static final String KEY_AUTO_CUTOUT = "auto_cutout";
    public static final String KEY_LOCK_CLOCK = "lock_clock_enabled";
    public static final String KEY_CLOCK_FONT = "clock_font";
    public static final String KEY_CLOCK_Y = "clock_y_pct";
    public static final String KEY_DYNAMIC_FX = "dynamic_fx";
    public static final String KEY_WEATHER_MODE = "weather_mode";
    public static final String KEY_SHUFFLE_SALT = "daily_shuffle_salt";
    public static final String KEY_LAST_TAB_LOCK = "last_tab_lock";

    private PublicPrefs() {}

    public static SharedPreferences get(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static File getPoolDir(Context ctx, boolean isLock) {
        File dir = new File(ctx.getApplicationContext().getFilesDir(), isLock ? "pool_lock" : "pool_home");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    public static List<File> listPoolFiles(Context ctx, boolean isLock) {
        File dir = getPoolDir(ctx, isLock);
        File[] arr = dir.listFiles((d, name) -> name.endsWith(".webp"));
        List<File> list = new ArrayList<>();
        if (arr != null && arr.length > 0) {
            Arrays.sort(arr, Comparator.comparing(File::getName));
            for (File f : arr) {
                if (f.isFile() && f.length() > 0) list.add(f);
            }
        }
        return list;
    }

    public static void deletePoolFile(Context ctx, boolean isLock, File file) {
        if (file != null && file.exists()) file.delete();
        bumpPoolVer(ctx, isLock);
    }

    public static void clearPool(Context ctx, boolean isLock) {
        for (File f : listPoolFiles(ctx, isLock)) {
            f.delete();
        }
        bumpPoolVer(ctx, isLock);
    }

    public static long getPoolVer(Context ctx, boolean isLock) {
        return get(ctx).getLong(isLock ? KEY_LOCK_VER : KEY_HOME_VER, 0L);
    }

    public static void bumpPoolVer(Context ctx, boolean isLock) {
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

    public static boolean isScreenEnabled(Context ctx, boolean isLock) {
        return get(ctx).getBoolean(isLock ? KEY_ENABLE_LOCK : KEY_ENABLE_HOME, true);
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

    public static int getShuffleSalt(Context ctx) {
        return get(ctx).getInt(KEY_SHUFFLE_SALT, 0);
    }

    public static void bumpShuffleSalt(Context ctx) {
        get(ctx).edit().putInt(KEY_SHUFFLE_SALT, getShuffleSalt(ctx) + 1).apply();
    }

    public static boolean isLastTabLock(Context ctx) {
        return get(ctx).getBoolean(KEY_LAST_TAB_LOCK, true);
    }

    public static void setLastTabLock(Context ctx, boolean isLock) {
        get(ctx).edit().putBoolean(KEY_LAST_TAB_LOCK, isLock).apply();
    }
}
