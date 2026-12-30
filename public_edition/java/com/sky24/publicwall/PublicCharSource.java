package com.sky24.publicwall;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import com.sky24.core.CharSource;
import com.sky24.core.SceneRenderer;

import java.io.File;

final class PublicCharSource implements CharSource {
    private final Context ctx;

    PublicCharSource(Context ctx) {
        this.ctx = ctx.getApplicationContext();
    }

    @Override
    public String getCacheKey(int hour, boolean locked) {
        long ver = PublicPrefs.getSlotVer(ctx, locked);
        int sc = PublicPrefs.getScalePct(ctx, locked);
        int ox = PublicPrefs.getOffXPct(ctx, locked);
        int oy = PublicPrefs.getOffYPct(ctx, locked);
        return (locked ? "L:" : "H:") + ver + ":" + sc + ":" + ox + ":" + oy;
    }

    @Override
    public CharLayer load(int hour, boolean locked) {
        File f = PublicPrefs.getSlotFile(ctx, locked);
        if (!f.exists() || f.length() == 0) return null;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap bmp = BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
        if (bmp == null) return null;

        // Fit bottom-aligned inside 1152x2048 reference canvas, scaled & shifted by user sliders
        float baseMaxW = SceneRenderer.REF_W * 0.96f;
        float baseMaxH = SceneRenderer.REF_H * 0.68f;
        float fit = Math.min(baseMaxW / bmp.getWidth(), baseMaxH / bmp.getHeight());
        float userScale = PublicPrefs.getScalePct(ctx, locked) / 100.0f;
        float dw = bmp.getWidth() * fit * userScale;
        float dh = bmp.getHeight() * fit * userScale;

        float offX = (PublicPrefs.getOffXPct(ctx, locked) / 100.0f) * SceneRenderer.REF_W * 0.5f;
        float offY = (PublicPrefs.getOffYPct(ctx, locked) / 100.0f) * SceneRenderer.REF_H * 0.4f;

        float x = (SceneRenderer.REF_W - dw) * 0.5f + offX;
        float y = (SceneRenderer.REF_H - dh) + offY;
        return new CharLayer(bmp, x, y, dw, dh);
    }

    @Override public boolean isLockClockEnabled() { return PublicPrefs.isLockClockEnabled(ctx); }
    @Override public String getClockFont() { return PublicPrefs.getClockFont(ctx); }
    @Override public int getClockYPct() { return PublicPrefs.getClockYPct(ctx); }
    @Override public boolean isDynamicFxEnabled() { return PublicPrefs.isDynamicFxEnabled(ctx); }
    @Override public String getWeatherMode() { return PublicPrefs.getWeatherMode(ctx); }
    @Override public String getCityId() { return PublicPrefs.getCityId(ctx); }
}
