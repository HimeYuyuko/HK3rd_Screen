package com.sky24.publicwall;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import com.sky24.core.CharSource;
import com.sky24.core.SceneRenderer;

import java.io.File;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Multi-photo pool source for Public Edition with DAILY RANDOM 24-HOUR EVEN DISTRIBUTION
 * (matching Personal Edition's daily shuffle!) + optional pinned preview file when tapping thumbnails.
 */
final class PublicCharSource implements CharSource {
    private final Context ctx;
    private final boolean strictTabMode;
    private volatile File pinnedPreviewFile = null;

    PublicCharSource(Context ctx) {
        this(ctx, false);
    }

    PublicCharSource(Context ctx, boolean strictTabMode) {
        this.ctx = ctx.getApplicationContext();
        this.strictTabMode = strictTabMode;
    }

    void setPinnedPreviewFile(File file) {
        this.pinnedPreviewFile = file;
    }

    private static long todayKey() {
        Calendar c = Calendar.getInstance();
        return c.get(Calendar.YEAR) * 10000L
                + (c.get(Calendar.MONTH) + 1) * 100L
                + c.get(Calendar.DAY_OF_MONTH);
    }

    private boolean resolvePoolIsLock(boolean requestedLock) {
        List<File> primary = PublicPrefs.listPoolFiles(ctx, requestedLock);
        if (!primary.isEmpty() || strictTabMode) return requestedLock;
        List<File> other = PublicPrefs.listPoolFiles(ctx, !requestedLock);
        return other.isEmpty() ? requestedLock : !requestedLock;
    }

    private File pickFile(int hour, boolean locked) {
        File pinned = pinnedPreviewFile;
        if (pinned != null && pinned.exists()) {
            return pinned;
        }
        boolean poolLock = resolvePoolIsLock(locked);
        List<File> pool = PublicPrefs.listPoolFiles(ctx, poolLock);
        if (pool.isEmpty()) return null;
        int n = pool.size();
        int h = ((hour % 24) + 24) % 24;

        long day = todayKey();
        int salt = PublicPrefs.getShuffleSalt(ctx);
        long seed = day * 1000003L + (locked ? 7919L : 3571L) + salt * 9973L;

        List<File> shuffled = new ArrayList<>(pool);
        Collections.shuffle(shuffled, new Random(seed));

        int slotIdx = (h * n) / 24;
        if (slotIdx >= n) slotIdx = n - 1;
        return shuffled.get(slotIdx);
    }

    @Override
    public String getCacheKey(int hour, boolean locked) {
        if (!PublicPrefs.isScreenEnabled(ctx, locked)) return (locked ? "L:disabled" : "H:disabled");
        boolean poolLock = resolvePoolIsLock(locked);
        File f = pickFile(hour, locked);
        String fname = f != null ? f.getName() : "none";
        int sc = PublicPrefs.getScalePct(ctx, poolLock);
        int ox = PublicPrefs.getOffXPct(ctx, poolLock);
        int oy = PublicPrefs.getOffYPct(ctx, poolLock);
        return (locked ? "L:" : "H:") + (poolLock ? "PL:" : "PH:") + todayKey()
                + ":" + PublicPrefs.getShuffleSalt(ctx)
                + ":" + PublicPrefs.getPoolVer(ctx, poolLock) + ":" + fname + ":" + sc + ":" + ox + ":" + oy;
    }

    @Override
    public CharLayer load(int hour, boolean locked) {
        boolean poolLock = resolvePoolIsLock(locked);
        File f = pickFile(hour, locked);
        if (f == null || !f.exists() || f.length() == 0) return null;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap bmp = BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
        if (bmp == null) return null;

        float baseMaxW = SceneRenderer.REF_W * 0.96f;
        float baseMaxH = SceneRenderer.REF_H * 0.68f;
        float fit = Math.min(baseMaxW / bmp.getWidth(), baseMaxH / bmp.getHeight());
        float userScale = PublicPrefs.getScalePct(ctx, poolLock) / 100.0f;
        float dw = bmp.getWidth() * fit * userScale;
        float dh = bmp.getHeight() * fit * userScale;

        float offX = (PublicPrefs.getOffXPct(ctx, poolLock) / 100.0f) * SceneRenderer.REF_W * 0.5f;
        float offY = (PublicPrefs.getOffYPct(ctx, poolLock) / 100.0f) * SceneRenderer.REF_H * 0.4f;

        float x = (SceneRenderer.REF_W - dw) * 0.5f + offX;
        float y = (SceneRenderer.REF_H - dh) + offY;
        return new CharLayer(bmp, x, y, dw, dh);
    }

    @Override
    public boolean shouldPreviewAsLock() {
        boolean lockHas = PublicPrefs.isScreenEnabled(ctx, true) && !PublicPrefs.listPoolFiles(ctx, true).isEmpty();
        boolean homeHas = PublicPrefs.isScreenEnabled(ctx, false) && !PublicPrefs.listPoolFiles(ctx, false).isEmpty();
        boolean lastLock = PublicPrefs.isLastTabLock(ctx);
        if (lastLock && lockHas) return true;
        if (!lastLock && homeHas) return false;
        if (lockHas) return true;
        if (homeHas) return false;
        return PublicPrefs.isScreenEnabled(ctx, true);
    }

    @Override public boolean isScreenEnabled(boolean locked) { return PublicPrefs.isScreenEnabled(ctx, locked); }
    @Override public boolean isLockClockEnabled() { return PublicPrefs.isLockClockEnabled(ctx); }
    @Override public String getClockFont() { return PublicPrefs.getClockFont(ctx); }
    @Override public int getClockYPct() { return PublicPrefs.getClockYPct(ctx); }
    @Override public boolean isDynamicFxEnabled() { return PublicPrefs.isDynamicFxEnabled(ctx); }
    @Override public String getWeatherMode() { return PublicPrefs.getWeatherMode(ctx); }
}
