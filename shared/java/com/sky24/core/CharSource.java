package com.sky24.core;

import android.graphics.Bitmap;

/**
 * Abstraction for loading the foreground character layer for (hour, isLocked).
 */
public interface CharSource {
    final class CharLayer {
        public final Bitmap bitmap;
        public final float x, y, w, h;

        public CharLayer(Bitmap bitmap, float x, float y, float w, float h) {
            this.bitmap = bitmap;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
        }
    }

    String getCacheKey(int hour, boolean locked);
    CharLayer load(int hour, boolean locked);

    boolean isScreenEnabled(boolean locked);
    default boolean shouldPreviewAsLock() { return isScreenEnabled(true); }
    boolean isLockClockEnabled();
    String getClockFont();
    int getClockYPct();
    boolean isDynamicFxEnabled();
    String getWeatherMode();
}
