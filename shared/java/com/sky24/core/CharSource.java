package com.sky24.core;

import android.graphics.Bitmap;

/**
 * Abstraction for loading the foreground character layer for (hour, isLocked).
 * - Public Edition loads user's gallery/auto-cutout WebP from internal storage + scale/offset.
 * - Personal Edition loads bundled 48-slot (24h home + 24h lock) WebPs + layout.txt from assets.
 */
public interface CharSource {
    final class CharLayer {
        public final Bitmap bitmap;
        /** Placement in 1152x2048 reference canvas coordinates */
        public final float x, y, w, h;

        public CharLayer(Bitmap bitmap, float x, float y, float w, float h) {
            this.bitmap = bitmap;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
        }
    }

    /** Returns a stable cache key representing the active character & transform for (hour, locked). */
    String getCacheKey(int hour, boolean locked);

    /** Loads the bitmap and reference-canvas layout rect on a background thread. May return null. */
    CharLayer load(int hour, boolean locked);

    /** Edition settings queried by SceneRenderer */
    boolean isLockClockEnabled();
    String getClockFont();
    int getClockYPct();
    boolean isDynamicFxEnabled();
    String getWeatherMode();
    String getCityId();
}
