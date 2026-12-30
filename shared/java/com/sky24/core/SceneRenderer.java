package com.sky24.core;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;

/**
 * Shared 5-layer gyro parallax engine with instant wake/lock swap (no fade flash on screen wake!).
 */
public final class SceneRenderer implements SensorEventListener {
    private static final String TAG = "Sky24Scene";
    public static final float REF_W = 1152.0f;
    public static final float REF_H = 2048.0f;
    private static final float SKY_OVER = 1.10f;
    private static final float SKY_X = 0.045f;
    private static final float SKY_Y = 0.035f;
    private static final float CHAR_OVER = 1.05f;
    private static final float CHAR_X = 0.021f;
    private static final float CHAR_Y = 0.018f;
    private static final float CHAR_DROP = 0.025f;
    private static final float MAX_ANGLE = 0.35f;
    private static final float FOLLOW = 10.0f;
    private static final float RECENTER_S = 2.5f;
    private static final long FADE_MS = 1200L;

    public interface Host {
        void wake();
    }

    private static final class FrameData {
        int hour;
        String charKey;
        Bitmap sky;
        CharSource.CharLayer chara;

        void recycle() {
            if (sky != null) sky.recycle();
            if (chara != null && chara.bitmap != null) chara.bitmap.recycle();
        }
    }

    private final Context ctx;
    private final AssetManager assets;
    private final Host host;
    private final CharSource charSource;
    private final SensorManager sensors;
    private final Sensor gyro;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final HandlerThread loadThread = new HandlerThread("sky24-loader");
    private final Handler loader;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF rect = new RectF();
    private final SkyEffects effects = new SkyEffects();
    private final ClockRenderer clock;

    private FrameData cur;
    private FrameData next;
    private long fadeStart;
    private int wantHour = -1;
    private String wantCharKey = "";
    private boolean locked = false;
    private boolean pendingInstant = true;
    private int previewHourOverride = -1;
    private String activeWeather = WeatherState.CLEAR;
    private float activeTempC = Float.NaN;

    private boolean loading = false;
    private boolean closed = false;
    private float angleX, angleY, posX, posY;
    private long lastSensorNs, lastDrawMs;

    public SceneRenderer(Context ctx, Host host, CharSource charSource) {
        this.ctx = ctx.getApplicationContext();
        this.assets = this.ctx.getAssets();
        this.host = host;
        this.charSource = charSource;
        this.clock = new ClockRenderer(this.assets);
        this.sensors = (SensorManager) this.ctx.getSystemService(Context.SENSOR_SERVICE);
        this.gyro = sensors != null ? sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE) : null;
        this.loadThread.start();
        this.loader = new Handler(loadThread.getLooper());
        reloadSettings(false, true);
    }

    public void reloadSettings(boolean forceWeatherRefresh) {
        reloadSettings(forceWeatherRefresh, true);
    }

    public void reloadSettings(boolean forceWeatherRefresh, boolean instant) {
        String mode = charSource.getWeatherMode();
        if (WeatherState.MODE_AUTO.equals(mode)) {
            activeWeather = WeatherClient.getCachedState(ctx);
            activeTempC = WeatherClient.getCachedTemp(ctx);
            WeatherClient.refreshIfStale(ctx, forceWeatherRefresh, (st, temp) -> {
                main.post(() -> {
                    if (WeatherState.MODE_AUTO.equals(charSource.getWeatherMode())) {
                        activeWeather = st;
                        activeTempC = temp;
                        host.wake();
                    }
                });
            });
        } else {
            activeWeather = mode;
            activeTempC = WeatherClient.getCachedTemp(ctx);
        }
        if (wantHour >= 0) {
            String key = charSource.getCacheKey(wantHour, locked);
            if (!key.equals(wantCharKey)) {
                wantCharKey = key;
                if (instant) pendingInstant = true;
                loadIfNeeded();
            }
        }
        host.wake();
    }

    public void setLocked(boolean isLocked) {
        setLocked(isLocked, true);
    }

    public void setLocked(boolean isLocked, boolean instant) {
        if (this.locked == isLocked) return;
        this.locked = isLocked;
        if (wantHour >= 0) {
            String key = charSource.getCacheKey(wantHour, locked);
            if (!key.equals(wantCharKey)) {
                wantCharKey = key;
                if (instant) pendingInstant = true;
                loadIfNeeded();
            }
        }
        host.wake();
    }

    public void setPreviewHourOverride(int h) {
        this.previewHourOverride = h;
    }

    public void setHour(int hour) {
        setHour(hour, false);
    }

    public void setHour(int hour, boolean instant) {
        int clamped = ((hour % 24) + 24) % 24;
        String key = charSource.getCacheKey(clamped, locked);
        if (wantHour == clamped && key.equals(wantCharKey)
                && cur != null && cur.hour == clamped && key.equals(cur.charKey)) {
            return;
        }
        wantHour = clamped;
        wantCharKey = key;
        if (instant) pendingInstant = true;
        loadIfNeeded();
    }

    public void resume() {
        lastSensorNs = 0L;
        lastDrawMs = 0L;
        if (sensors != null && gyro != null) {
            sensors.registerListener(this, gyro, SensorManager.SENSOR_DELAY_GAME);
        }
        reloadSettings(false, true);
        loadIfNeeded();
    }

    public void pause() {
        if (sensors != null) sensors.unregisterListener(this);
        lastSensorNs = 0L;
        // Finish any in-progress fade cleanly while hidden so waking never replays a fade
        if (next != null) {
            if (cur != null) cur.recycle();
            cur = next;
            next = null;
        }
    }

    public void close() {
        closed = true;
        pause();
        loadThread.quitSafely();
        if (cur != null) { cur.recycle(); cur = null; }
        if (next != null) { next.recycle(); next = null; }
    }

    private void loadIfNeeded() {
        if (closed || loading || wantHour < 0) return;
        if (cur != null && next == null && cur.hour == wantHour && wantCharKey.equals(cur.charKey)) return;
        if (next != null && !pendingInstant) return;

        loading = true;
        final int targetH = wantHour;
        final boolean targetLocked = locked;
        final String targetKey = wantCharKey;
        final boolean useInstant = pendingInstant || (cur == null);
        pendingInstant = false;

        loader.post(() -> {
            FrameData fd = null;
            try {
                fd = new FrameData();
                fd.hour = targetH;
                fd.charKey = targetKey;
                fd.sky = decodeSky(targetH);
                fd.chara = charSource.isScreenEnabled(targetLocked)
                        ? charSource.load(targetH, targetLocked)
                        : null;
            } catch (IOException | OutOfMemoryError e) {
                Log.w(TAG, "Frame load failed: h=" + targetH, e);
                if (fd != null) fd.recycle();
                fd = null;
            }
            final FrameData result = fd;
            main.post(() -> onLoaded(targetH, targetKey, useInstant, result));
        });
    }

    private void onLoaded(int h, String key, boolean useInstant, FrameData result) {
        loading = false;
        if (closed) {
            if (result != null) result.recycle();
            return;
        }
        if (result == null) return;
        if (cur == null || useInstant) {
            if (cur != null) cur.recycle();
            if (next != null) { next.recycle(); next = null; }
            cur = result;
        } else {
            if (next != null) next.recycle();
            next = result;
            fadeStart = SystemClock.uptimeMillis();
        }
        host.wake();
        if (wantHour != h || !wantCharKey.equals(key)) {
            loadIfNeeded();
        }
    }

    private Bitmap decodeSky(int hour) throws IOException {
        String path = String.format(Locale.US, "bg/b%02d.webp", hour);
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        opts.inScaled = false;
        try (InputStream in = assets.open(path)) {
            Bitmap bmp = BitmapFactory.decodeStream(in, null, opts);
            if (bmp == null) throw new IOException("Sky decode failed: " + path);
            return bmp;
        }
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() != Sensor.TYPE_GYROSCOPE) return;
        if (lastSensorNs != 0L) {
            float dt = (event.timestamp - lastSensorNs) * 1e-9f;
            if (dt > 0f && dt < 0.25f) {
                angleX = clamp(angleX + event.values[1] * dt, MAX_ANGLE);
                angleY = clamp(angleY + event.values[0] * dt, MAX_ANGLE);
                host.wake();
            }
        }
        lastSensorNs = event.timestamp;
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    private static float clamp(float v, float lim) {
        return Math.max(-lim, Math.min(lim, v));
    }

    public boolean draw(Canvas canvas, int w, int h) {
        if (cur == null || w <= 0 || h <= 0) return false;

        long now = SystemClock.uptimeMillis();
        float dt = lastDrawMs == 0L ? 0.016f : Math.min(0.1f, (now - lastDrawMs) / 1000.0f);
        lastDrawMs = now;

        float decay = (float) Math.exp(-dt / RECENTER_S);
        angleX *= decay;
        angleY *= decay;
        float targetX = angleX / MAX_ANGLE;
        float targetY = angleY / MAX_ANGLE;
        float alphaStep = 1.0f - (float) Math.exp(-FOLLOW * dt);
        posX += (targetX - posX) * alphaStep;
        posY += (targetY - posY) * alphaStep;

        float fade = 0f;
        boolean fading = false;
        if (next != null) {
            float raw = (now - fadeStart) / (float) FADE_MS;
            if (raw >= 1.0f) {
                cur.recycle();
                cur = next;
                next = null;
                loadIfNeeded();
            } else {
                fade = raw * raw * (3.0f - 2.0f * raw);
                fading = true;
            }
        }

        // LAYER 1: 24h Sky Background
        drawSky(canvas, cur.sky, w, h, 1.0f);
        if (fading && next != null) {
            drawSky(canvas, next.sky, w, h, fade);
        }

        int activeHour = (fading && next != null && fade > 0.5f) ? next.hour : cur.hour;
        boolean fxOn = charSource.isDynamicFxEnabled();

        // LAYER 2: Back dynamic atmosphere
        if (fxOn) {
            effects.drawBack(canvas, w, h, activeHour, activeWeather, now, posX, posY);
        }

        // LAYER 3: Lock-Screen-Only SF Mechanical Clock (BEHIND character -> Depth Effect!)
        if (locked && charSource.isLockClockEnabled() && charSource.isScreenEnabled(true)) {
            clock.draw(canvas, w, h, previewHourOverride,
                    charSource.getClockYPct(), charSource.getClockFont(),
                    activeWeather, activeTempC, posX, posY);
        }

        // LAYER 4: Character Cutout
        if (cur.chara != null && cur.chara.bitmap != null) {
            drawChara(canvas, cur.chara, w, h, fading ? (1.0f - fade) : 1.0f);
        }
        if (fading && next != null && next.chara != null && next.chara.bitmap != null) {
            drawChara(canvas, next.chara, w, h, fade);
        }

        // LAYER 5: Front Precipitation (Rain / Snow over character)
        if (fxOn) {
            effects.drawFrontWeather(canvas, w, h, activeHour, activeWeather, now, posX, posY);
        }

        boolean moving = Math.abs(targetX - posX) > 0.003f || Math.abs(targetY - posY) > 0.003f
                || Math.abs(angleX) > 0.003f || Math.abs(angleY) > 0.003f;
        return fading || moving || fxOn;
    }

    private void drawSky(Canvas canvas, Bitmap bmp, int w, int h, float alpha) {
        if (bmp == null) return;
        float sc = Math.max(w / REF_W, h / REF_H) * SKY_OVER;
        float dw = REF_W * sc;
        float dh = REF_H * sc;
        float left = (w - dw) * 0.5f + posX * SKY_X * w;
        float top = (h - dh) * 0.5f + posY * SKY_Y * h;
        rect.set(left, top, left + dw, top + dh);
        paint.setAlpha(Math.round(alpha * 255f));
        canvas.drawBitmap(bmp, null, rect, paint);
    }

    private void drawChara(Canvas canvas, CharSource.CharLayer cl, int w, int h, float alpha) {
        float sc = Math.min(w / REF_W, h / 1450.0f) * CHAR_OVER;
        float ox = (w - REF_W * sc) * 0.5f + posX * CHAR_X * w;
        float oy = (h - REF_H * sc) + (posY * CHAR_Y + CHAR_DROP) * w;
        rect.set(
                ox + cl.x * sc,
                oy + cl.y * sc,
                ox + (cl.x + cl.w) * sc,
                oy + (cl.y + cl.h) * sc
        );
        paint.setAlpha(Math.round(alpha * 255f));
        canvas.drawBitmap(cl.bitmap, null, rect, paint);
    }
}
