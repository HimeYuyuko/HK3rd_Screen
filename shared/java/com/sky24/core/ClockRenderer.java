package com.sky24.core;

import android.content.res.AssetManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;

import java.util.Calendar;
import java.util.Locale;

/**
 * Honkai-style mechanical SF lock-screen clock (drawn BEHIND foreground character for Depth Effect).
 */
public final class ClockRenderer {
    public static final String FONT_ORBITRON = "orbitron";
    public static final String FONT_OXANIUM = "oxanium";
    private static final String[] DAYS = {"SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT"};

    private final AssetManager assets;
    private final Paint timePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint datePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private String loadedFontKey = "";
    private Typeface currentTypeface = Typeface.SANS_SERIF;

    public ClockRenderer(AssetManager assets) {
        this.assets = assets;
        timePaint.setTextAlign(Paint.Align.CENTER);
        timePaint.setFakeBoldText(true);
        timePaint.setLetterSpacing(0.06f);

        glowPaint.setTextAlign(Paint.Align.CENTER);
        glowPaint.setFakeBoldText(true);
        glowPaint.setLetterSpacing(0.06f);
        glowPaint.setStyle(Paint.Style.STROKE);

        datePaint.setTextAlign(Paint.Align.CENTER);
        datePaint.setLetterSpacing(0.18f);
        linePaint.setStrokeCap(Paint.Cap.ROUND);
    }

    private void ensureFont(String fontKey) {
        if (fontKey == null) fontKey = FONT_ORBITRON;
        if (fontKey.equals(loadedFontKey)) return;
        loadedFontKey = fontKey;
        String path = FONT_OXANIUM.equals(fontKey) ? "fonts/oxanium.ttf" : "fonts/orbitron.ttf";
        try {
            currentTypeface = Typeface.createFromAsset(assets, path);
        } catch (RuntimeException e) {
            currentTypeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD);
        }
        timePaint.setTypeface(currentTypeface);
        glowPaint.setTypeface(currentTypeface);
        datePaint.setTypeface(currentTypeface);
    }

    public void draw(Canvas canvas, int w, int h, int hourOverride, int yPct, String fontKey,
                     String weather, float tempC, float parallaxX, float parallaxY) {
        ensureFont(fontKey);

        Calendar cal = Calendar.getInstance();
        int hh = hourOverride >= 0 ? hourOverride : cal.get(Calendar.HOUR_OF_DAY);
        int mm = cal.get(Calendar.MINUTE);
        int yyyy = cal.get(Calendar.YEAR);
        int mo = cal.get(Calendar.MONTH) + 1;
        int dd = cal.get(Calendar.DAY_OF_MONTH);
        String dow = DAYS[Math.max(0, Math.min(6, cal.get(Calendar.DAY_OF_WEEK) - 1))];

        String timeStr = String.format(Locale.US, "%02d:%02d", hh, mm);
        String weatherTag = WeatherState.displayBadge(weather);
        String dateStr = Float.isNaN(tempC)
                ? String.format(Locale.US, "%04d.%02d.%02d // %s // %s", yyyy, mo, dd, dow, weatherTag)
                : String.format(Locale.US, "%04d.%02d.%02d // %s // %s %.0f°C", yyyy, mo, dd, dow, weatherTag, tempC);

        boolean isNight = (hh >= 19 || hh <= 5);
        boolean isSunset = (hh >= 16 && hh <= 18);

        float cx = w * 0.5f + parallaxX * w * 0.014f;
        float cy = h * (Math.max(12, Math.min(45, yPct)) / 100.0f) + parallaxY * w * 0.012f;

        float textSize = w * 0.215f;
        float dateSize = w * 0.032f;

        int accentRgb = isNight ? 0x008BE9FF : (isSunset ? 0x00FFD2A6 : 0x00E8F6FF);
        int shadowCol = isNight ? 0x99184A8C : (isSunset ? 0x88662244 : 0x77164078);

        glowPaint.setTextSize(textSize);
        glowPaint.setStrokeWidth(w * 0.008f);
        glowPaint.setColor(0x38000000 | accentRgb);
        canvas.drawText(timeStr, cx, cy, glowPaint);

        timePaint.setTextSize(textSize);
        timePaint.setColor(0xF6FFFFFF);
        timePaint.setShadowLayer(w * 0.018f, 0f, w * 0.004f, shadowCol);
        canvas.drawText(timeStr, cx, cy, timePaint);
        timePaint.clearShadowLayer();

        float barY = cy + textSize * 0.16f;
        float halfBar = w * 0.29f;
        linePaint.setStrokeWidth(Math.max(2f, w * 0.0026f));
        linePaint.setColor(0xAA000000 | accentRgb);
        canvas.drawLine(cx - halfBar, barY, cx + halfBar, barY, linePaint);

        float tick = w * 0.012f;
        linePaint.setColor(0xEEFFFFFF);
        canvas.drawLine(cx - halfBar, barY - tick * 0.45f, cx - halfBar, barY + tick * 0.45f, linePaint);
        canvas.drawLine(cx + halfBar, barY - tick * 0.45f, cx + halfBar, barY + tick * 0.45f, linePaint);

        datePaint.setTextSize(dateSize);
        datePaint.setColor(0xE8FFFFFF);
        datePaint.setShadowLayer(w * 0.010f, 0f, w * 0.002f, shadowCol);
        canvas.drawText(dateStr, cx, barY + dateSize * 1.55f, datePaint);
        datePaint.clearShadowLayer();
    }
}
