package com.sky24.core;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;

import java.util.Random;

/**
 * Real-time 24h atmospheric + weather effect layer:
 * - CLEAR:  Twinkling stars + shooting star + Honkai stardust at night; airy morning clouds by day.
 * - CLOUDY: Fuller multi-layer drifting clouds + subtle overcast atmospheric tint.
 * - RAIN:   Slanted anime rain streaks (near/far depth) + moody overcast sky veil + mist.
 * - SNOW:   Swaying 3-depth parallax snowflakes gently falling + cool wintry shimmer.
 */
public final class SkyEffects {
    private static final int STAR_COUNT = 72;
    private static final int CLOUD_COUNT = 12;
    private static final int MOTE_COUNT = 22;
    private static final int RAIN_COUNT = 88;
    private static final int SNOW_COUNT = 68;

    private final float[] starX = new float[STAR_COUNT];
    private final float[] starY = new float[STAR_COUNT];
    private final float[] starSize = new float[STAR_COUNT];
    private final float[] starPhase = new float[STAR_COUNT];
    private final float[] starSpeed = new float[STAR_COUNT];
    private final int[] starColor = new int[STAR_COUNT];

    private final float[] cloudX = new float[CLOUD_COUNT];
    private final float[] cloudY = new float[CLOUD_COUNT];
    private final float[] cloudW = new float[CLOUD_COUNT];
    private final float[] cloudH = new float[CLOUD_COUNT];
    private final float[] cloudSpeed = new float[CLOUD_COUNT];
    private final float[] cloudAlpha = new float[CLOUD_COUNT];

    private final float[] moteX = new float[MOTE_COUNT];
    private final float[] moteY = new float[MOTE_COUNT];
    private final float[] moteR = new float[MOTE_COUNT];
    private final float[] moteSpeed = new float[MOTE_COUNT];
    private final float[] motePhase = new float[MOTE_COUNT];

    private final float[] rainX = new float[RAIN_COUNT];
    private final float[] rainY = new float[RAIN_COUNT];
    private final float[] rainLen = new float[RAIN_COUNT];
    private final float[] rainSpeed = new float[RAIN_COUNT];
    private final float[] rainDepth = new float[RAIN_COUNT];

    private final float[] snowX = new float[SNOW_COUNT];
    private final float[] snowY = new float[SNOW_COUNT];
    private final float[] snowR = new float[SNOW_COUNT];
    private final float[] snowSpeed = new float[SNOW_COUNT];
    private final float[] snowPhase = new float[SNOW_COUNT];
    private final float[] snowDepth = new float[SNOW_COUNT];

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private long nextMeteorAtMs = 0L;
    private long meteorStartMs = -1L;
    private float meteorX0, meteorY0, meteorDx, meteorDy;
    private final Random rng = new Random(20260328L);

    public SkyEffects() {
        Random r = new Random(42019L);
        int[] starPalette = {0xFFFFFFFF, 0xFFE3F2FF, 0xFFD9E6FF, 0xFFF3E2FF, 0xFFFFF4DC};
        for (int i = 0; i < STAR_COUNT; i++) {
            starX[i] = r.nextFloat();
            starY[i] = 0.02f + (float) Math.pow(r.nextFloat(), 1.15) * 0.56f;
            starSize[i] = 1.1f + r.nextFloat() * 2.2f;
            starPhase[i] = r.nextFloat() * 6.28318f;
            starSpeed[i] = 1.0f + r.nextFloat() * 2.2f;
            starColor[i] = starPalette[r.nextInt(starPalette.length)];
        }
        for (int i = 0; i < CLOUD_COUNT; i++) {
            cloudX[i] = r.nextFloat();
            cloudY[i] = 0.10f + r.nextFloat() * 0.48f;
            cloudW[i] = 0.30f + r.nextFloat() * 0.38f;
            cloudH[i] = 0.032f + r.nextFloat() * 0.042f;
            cloudSpeed[i] = 0.0025f + r.nextFloat() * 0.0055f;
            cloudAlpha[i] = 0.35f + r.nextFloat() * 0.48f;
        }
        for (int i = 0; i < MOTE_COUNT; i++) {
            moteX[i] = r.nextFloat();
            moteY[i] = 0.25f + r.nextFloat() * 0.65f;
            moteR[i] = 1.5f + r.nextFloat() * 3.0f;
            moteSpeed[i] = 0.006f + r.nextFloat() * 0.012f;
            motePhase[i] = r.nextFloat() * 6.28318f;
        }
        for (int i = 0; i < RAIN_COUNT; i++) {
            rainX[i] = r.nextFloat();
            rainY[i] = r.nextFloat();
            rainDepth[i] = 0.45f + r.nextFloat() * 0.85f;
            rainLen[i] = (0.028f + r.nextFloat() * 0.036f) * rainDepth[i];
            rainSpeed[i] = (0.95f + r.nextFloat() * 0.75f) * rainDepth[i];
        }
        for (int i = 0; i < SNOW_COUNT; i++) {
            snowX[i] = r.nextFloat();
            snowY[i] = r.nextFloat();
            snowDepth[i] = 0.40f + r.nextFloat() * 0.90f;
            snowR[i] = (1.8f + r.nextFloat() * 3.8f) * snowDepth[i];
            snowSpeed[i] = (0.035f + r.nextFloat() * 0.055f) * snowDepth[i];
            snowPhase[i] = r.nextFloat() * 6.28318f;
        }
        linePaint.setStrokeCap(Paint.Cap.ROUND);
    }

    private static float starStrength(int hour) {
        switch (hour) {
            case 22: case 23: case 0: case 1: case 2: case 3: return 1.0f;
            case 21: return 0.85f;
            case 20: return 0.68f;
            case 4:  return 0.65f;
            case 19: return 0.42f;
            case 5:  return 0.35f;
            case 18: return 0.20f;
            default: return 0.0f;
        }
    }

    private static float cloudStrength(int hour) {
        switch (hour) {
            case 8: case 9: case 10: return 0.95f;
            case 7: case 11: return 0.75f;
            case 16: case 17: return 0.70f;
            case 6: case 15: case 18: return 0.52f;
            case 12: case 13: case 14: return 0.30f;
            default: return 0.14f;
        }
    }

    /** Back layer drawn behind clock and character (atmosphere tint, clouds, stars, meteors). */
    public void drawBack(Canvas canvas, int w, int h, int hour, String weather,
                         long nowMs, float parallaxX, float parallaxY) {
        float tSec = nowMs / 1000.0f;
        float px = parallaxX * w * 0.032f;
        float py = parallaxY * w * 0.024f;
        float scale = w / 1080.0f;

        boolean isCloudy = WeatherState.CLOUDY.equals(weather);
        boolean isRain = WeatherState.RAIN.equals(weather);
        boolean isSnow = WeatherState.SNOW.equals(weather);
        boolean isNight = (hour >= 19 || hour <= 4);

        // Subtle atmospheric mood veil for overcast / rainy / snowy weather
        if (isRain) {
            paint.setColor(isNight ? 0x38081224 : 0x36243652);
            canvas.drawRect(0, 0, w, h, paint);
        } else if (isCloudy) {
            paint.setColor(isNight ? 0x200A1428 : 0x22304566);
            canvas.drawRect(0, 0, w, h, paint);
        } else if (isSnow) {
            paint.setColor(isNight ? 0x18142038 : 0x18DCEEFF);
            canvas.drawRect(0, 0, w, h, paint);
        }

        // Drifting clouds (amplified when CLOUDY / RAIN / SNOW)
        float cStr = cloudStrength(hour);
        if (isCloudy || isRain) cStr = Math.max(cStr, 0.95f);
        else if (isSnow) cStr = Math.max(cStr, 0.72f);

        if (cStr > 0.05f) {
            boolean isSunset = (hour >= 16 && hour <= 18) && !isRain;
            boolean isDawn = (hour >= 5 && hour <= 6) && !isRain;
            int rgb = isRain ? (isNight ? 0x004A5E7A : 0x009DB0C8)
                    : isSunset ? 0x00FFD2B8
                    : isDawn ? 0x00FFE3EE
                    : isNight ? 0x008AA8E0
                    : 0x00FFFFFF;

            int activeClouds = Math.max(2, Math.min(CLOUD_COUNT, Math.round(CLOUD_COUNT * cStr)));
            float alphaMult = (isCloudy || isRain) ? 62.0f : 40.0f;
            for (int i = 0; i < activeClouds; i++) {
                float cx = ((cloudX[i] + tSec * cloudSpeed[i] * (isRain ? 1.5f : 1.0f)) % 1.48f) - 0.24f;
                float x = cx * w + px * 0.85f;
                float y = cloudY[i] * h + py * 0.85f;
                float rx = cloudW[i] * w * 0.5f;
                float ry = cloudH[i] * h * 0.5f;
                int alpha = Math.round(alphaMult * cStr * cloudAlpha[i]);
                if (alpha <= 2) continue;

                canvas.save();
                canvas.translate(x, y);
                canvas.scale(1.0f, ry / Math.max(1f, rx));
                paint.setShader(new RadialGradient(
                        0f, 0f, rx,
                        new int[]{(alpha << 24) | rgb, ((alpha / 3) << 24) | rgb, rgb},
                        new float[]{0f, 0.55f, 1f},
                        Shader.TileMode.CLAMP));
                canvas.drawCircle(0f, 0f, rx, paint);
                canvas.restore();
            }
            paint.setShader(null);
        }

        // Twinkling stars + shooting star + Honkai stardust (dimmed when raining/cloudy)
        float sStr = starStrength(hour);
        if (isRain) sStr *= 0.15f;
        else if (isCloudy) sStr *= 0.40f;
        else if (isSnow) sStr *= 0.55f;

        if (sStr > 0.02f) {
            for (int i = 0; i < STAR_COUNT; i++) {
                float tw = 0.35f + 0.65f * (0.5f + 0.5f * (float) Math.sin(tSec * starSpeed[i] + starPhase[i]));
                int a = Math.round(235.0f * sStr * tw);
                if (a < 8) continue;
                float x = starX[i] * w + px;
                float y = starY[i] * h + py;
                float r = starSize[i] * scale;

                paint.setColor((a << 24) | (starColor[i] & 0x00FFFFFF));
                canvas.drawCircle(x, y, r, paint);
                if (r > 2.3f * scale && tw > 0.78f) {
                    int ga = Math.round(a * 0.32f);
                    paint.setColor((ga << 24) | (starColor[i] & 0x00FFFFFF));
                    canvas.drawLine(x - r * 3.0f, y, x + r * 3.0f, y, paint);
                    canvas.drawLine(x, y - r * 3.0f, x, y + r * 3.0f, paint);
                }
            }

            if (sStr >= 0.55f) {
                if (nextMeteorAtMs == 0L) nextMeteorAtMs = nowMs + 3500L;
                if (meteorStartMs < 0 && nowMs >= nextMeteorAtMs) {
                    meteorStartMs = nowMs;
                    meteorX0 = (0.18f + rng.nextFloat() * 0.68f) * w;
                    meteorY0 = (0.05f + rng.nextFloat() * 0.26f) * h;
                    float dir = rng.nextBoolean() ? -1f : 1f;
                    meteorDx = dir * (0.24f + rng.nextFloat() * 0.14f) * w;
                    meteorDy = (0.11f + rng.nextFloat() * 0.09f) * h;
                }
                if (meteorStartMs >= 0) {
                    float mp = (nowMs - meteorStartMs) / 720.0f;
                    if (mp >= 1.0f) {
                        meteorStartMs = -1L;
                        nextMeteorAtMs = nowMs + 7500L + rng.nextInt(7000);
                    } else {
                        float ease = 1.0f - (1.0f - mp) * (1.0f - mp);
                        float hx = meteorX0 + meteorDx * ease + px;
                        float hy = meteorY0 + meteorDy * ease + py;
                        float tailT = Math.max(0f, ease - 0.30f);
                        float tx = meteorX0 + meteorDx * tailT + px;
                        float ty = meteorY0 + meteorDy * tailT + py;
                        float env = (float) Math.sin(mp * Math.PI) * sStr;
                        int ma = Math.round(230 * env);
                        linePaint.setStrokeWidth(2.6f * scale);
                        linePaint.setShader(new LinearGradient(
                                hx, hy, tx, ty,
                                (ma << 24) | 0x00E8F7FF,
                                0x0088CCFF,
                                Shader.TileMode.CLAMP));
                        canvas.drawLine(hx, hy, tx, ty, linePaint);
                        linePaint.setShader(null);
                    }
                }
            }

            for (int i = 0; i < MOTE_COUNT; i++) {
                float yNorm = 0.92f - ((moteY[i] + tSec * moteSpeed[i]) % 0.72f);
                float xNorm = moteX[i] + 0.018f * (float) Math.sin(tSec * 0.7f + motePhase[i]);
                float fade = (float) Math.sin(((0.92f - yNorm) / 0.72f) * Math.PI);
                int a = Math.round(92.0f * sStr * fade);
                if (a < 6) continue;
                int tint = (i % 2 == 0) ? 0x00B8ECFF : 0x00E4C8FF;
                paint.setColor((a << 24) | tint);
                canvas.drawCircle(xNorm * w + px * 0.7f, yNorm * h + py * 0.7f, moteR[i] * scale, paint);
            }
        }
    }

    /** Foreground precipitation layer drawn OVER character for immersive rain/snow depth! */
    public void drawFrontWeather(Canvas canvas, int w, int h, int hour, String weather,
                                 long nowMs, float parallaxX, float parallaxY) {
        float tSec = nowMs / 1000.0f;
        float scale = w / 1080.0f;
        boolean isNight = (hour >= 19 || hour <= 4);

        if (WeatherState.RAIN.equals(weather)) {
            int baseRgb = isNight ? 0x00B8DCFF : 0x00E8F4FF;
            for (int i = 0; i < RAIN_COUNT; i++) {
                float d = rainDepth[i];
                float yNorm = (rainY[i] + tSec * rainSpeed[i]) % 1.12f - 0.06f;
                float slant = -0.14f; // crisp anime wind-slanted rain
                float xNorm = ((rainX[i] + yNorm * slant) % 1.15f + 1.15f) % 1.15f - 0.07f;
                float x = xNorm * w + parallaxX * w * 0.036f * d;
                float y = yNorm * h + parallaxY * w * 0.020f * d;
                float dy = rainLen[i] * h;
                float dx = dy * slant;

                int alpha = Math.round((75f + 95f * d));
                linePaint.setStrokeWidth((1.1f + 1.2f * d) * scale);
                linePaint.setColor((alpha << 24) | baseRgb);
                canvas.drawLine(x, y, x + dx, y + dy, linePaint);
            }
        } else if (WeatherState.SNOW.equals(weather)) {
            for (int i = 0; i < SNOW_COUNT; i++) {
                float d = snowDepth[i];
                float yNorm = (snowY[i] + tSec * snowSpeed[i]) % 1.08f - 0.04f;
                float sway = 0.022f * d * (float) Math.sin(tSec * (1.1f + d * 0.7f) + snowPhase[i]);
                float xNorm = ((snowX[i] + sway) % 1.08f + 1.08f) % 1.08f - 0.04f;
                float x = xNorm * w + parallaxX * w * 0.038f * d;
                float y = yNorm * h + parallaxY * w * 0.026f * d;
                float r = snowR[i] * scale;

                int alpha = Math.round(110f + 125f * d);
                paint.setShader(new RadialGradient(
                        x, y, Math.max(1f, r),
                        new int[]{(alpha << 24) | 0x00FFFFFF, ((alpha / 2) << 24) | 0x00E4F4FF, 0x00FFFFFF},
                        new float[]{0f, 0.55f, 1f},
                        Shader.TileMode.CLAMP));
                canvas.drawCircle(x, y, r, paint);
            }
            paint.setShader(null);
        }
    }
}
