package com.sky24.publicwall;

import android.app.Activity;
import android.app.WallpaperManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import com.sky24.core.BaseWallpaperService;
import com.sky24.core.ClockRenderer;
import com.sky24.core.SceneRenderer;
import com.sky24.core.WeatherState;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final int REQ_PICK_IMAGE = 1001;
    private static final String[] WEATHER_MODES = {
            WeatherState.MODE_AUTO, WeatherState.CLEAR, WeatherState.CLOUDY, WeatherState.RAIN, WeatherState.SNOW
    };

    private final ExecutorService cutoutExec = Executors.newSingleThreadExecutor();
    private SceneRenderer scene;
    private View previewView;
    private TextView statusBanner;
    private SeekBar scaleBar, offXBar, offYBar;
    private boolean previewLockMode = true;
    private int previewHour;
    private boolean busyCutout = false;

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Window w = getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);

        previewHour = BaseWallpaperService.hourNow();

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF0A0E1C);

        previewView = new View(this) {
            @Override
            protected void onDraw(Canvas canvas) {
                if (scene != null && scene.draw(canvas, getWidth(), getHeight())) {
                    postInvalidateOnAnimation();
                }
            }
        };
        root.addView(previewView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        scene = new SceneRenderer(this, () -> previewView.postInvalidateOnAnimation(), new PublicCharSource(this));
        scene.setLocked(previewLockMode);
        scene.setPreviewHourOverride(previewHour);
        scene.setHour(previewHour);

        // Top processing banner (hidden until auto-cutout runs)
        statusBanner = makeText("", 13, Color.WHITE);
        statusBanner.setGravity(Gravity.CENTER);
        statusBanner.setPadding(dp(16), dp(10), dp(16), dp(10));
        GradientDrawable bannerBg = new GradientDrawable();
        bannerBg.setColor(0xDD101C36);
        bannerBg.setCornerRadius(dp(14));
        bannerBg.setStroke(dp(1), 0xAA8BE9FF);
        statusBanner.setBackground(bannerBg);
        statusBanner.setVisibility(View.GONE);
        FrameLayout.LayoutParams bannerLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        bannerLp.topMargin = dp(48);
        root.addView(statusBanner, bannerLp);

        // Bottom translucent scrollable control panel
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(16), dp(12), dp(16), dp(34));
        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setColor(0xCC0D1426);
        panelBg.setCornerRadii(new float[]{dp(20), dp(20), dp(20), dp(20), 0, 0, 0, 0});
        panelBg.setStroke(dp(1), 0x558BE9FF);
        panel.setBackground(panelBg);

        // Row 1: Hour label + Lock/Home preview toggle
        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView hourLabel = makeText(String.format(Locale.US, "미리보기 %02d:00", previewHour), 14, 0xFF8BE9FF);
        topRow.addView(hourLabel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button modeBtn = makeChipButton("잠금화면 편집중");
        modeBtn.setOnClickListener(v -> {
            previewLockMode = !previewLockMode;
            modeBtn.setText(previewLockMode ? "잠금화면 편집중" : "홈화면 편집중");
            scene.setLocked(previewLockMode);
            syncSlidersToCurrentMode();
            previewView.postInvalidateOnAnimation();
        });
        topRow.addView(modeBtn);
        panel.addView(topRow);

        // Row 2: 24h scrubber
        SeekBar hourBar = new SeekBar(this);
        hourBar.setMax(23);
        hourBar.setProgress(previewHour);
        hourBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                previewHour = progress;
                hourLabel.setText(String.format(Locale.US, "미리보기 %02d:00", previewHour));
                scene.setPreviewHourOverride(previewHour);
                scene.setHour(previewHour);
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        panel.addView(hourBar, marginParams(0, dp(2), 0, dp(6)));

        // Row 3: Gallery Pick + Clear + Auto-Cutout checkbox
        LinearLayout imgRow = new LinearLayout(this);
        imgRow.setOrientation(LinearLayout.HORIZONTAL);
        imgRow.setGravity(Gravity.CENTER_VERTICAL);

        Button pickBtn = makeChipButton("갤러리 이미지 선택");
        pickBtn.setOnClickListener(v -> {
            if (busyCutout) {
                Toast.makeText(this, "자동 누끼 처리 중입니다. 잠시만 기다려 주세요.", Toast.LENGTH_SHORT).show();
                return;
            }
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            pick.setType("image/*");
            startActivityForResult(pick, REQ_PICK_IMAGE);
        });
        imgRow.addView(pickBtn, new LinearLayout.LayoutParams(0, dp(36), 1f));

        Button clearBtn = makeChipButton("삭제");
        clearBtn.setOnClickListener(v -> {
            File f = PublicPrefs.getSlotFile(this, previewLockMode);
            if (f.exists()) f.delete();
            PublicPrefs.bumpSlotVer(this, previewLockMode);
            scene.reloadSettings(false);
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
        clp.leftMargin = dp(6);
        imgRow.addView(clearBtn, clp);

        CheckBox cutoutCb = new CheckBox(this);
        cutoutCb.setText("자동 누끼");
        cutoutCb.setTextColor(Color.WHITE);
        cutoutCb.setTextSize(12);
        cutoutCb.setChecked(PublicPrefs.isAutoCutout(this));
        cutoutCb.setOnCheckedChangeListener((b, c) ->
                PublicPrefs.get(this).edit().putBoolean(PublicPrefs.KEY_AUTO_CUTOUT, c).apply());
        LinearLayout.LayoutParams cblp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cblp.leftMargin = dp(6);
        imgRow.addView(cutoutCb, cblp);
        panel.addView(imgRow, marginParams(0, 0, 0, dp(6)));

        // Row 4: Character Scale / X / Y sliders (per Lock/Home)
        scaleBar = addSliderRow(panel, "캐릭터 크기", 100, (p) -> {
            String k = previewLockMode ? PublicPrefs.KEY_LOCK_SCALE : PublicPrefs.KEY_HOME_SCALE;
            PublicPrefs.get(this).edit().putInt(k, 50 + p).apply(); // 50..150%
            scene.reloadSettings(false);
        });
        offXBar = addSliderRow(panel, "좌우 위치", 200, (p) -> {
            String k = previewLockMode ? PublicPrefs.KEY_LOCK_OFFX : PublicPrefs.KEY_HOME_OFFX;
            PublicPrefs.get(this).edit().putInt(k, p - 100).apply(); // -100..+100
            scene.reloadSettings(false);
        });
        offYBar = addSliderRow(panel, "상하 위치", 200, (p) -> {
            String k = previewLockMode ? PublicPrefs.KEY_LOCK_OFFY : PublicPrefs.KEY_HOME_OFFY;
            PublicPrefs.get(this).edit().putInt(k, p - 100).apply(); // -100..+100
            scene.reloadSettings(false);
        });
        syncSlidersToCurrentMode();

        // Row 5: Weather mode & City selectors
        panel.addView(makeWeatherRow());
        panel.addView(makeCityRow());

        // Row 6: Lock SF Clock toggle + Dynamic FX + Font switch
        LinearLayout optRow = new LinearLayout(this);
        optRow.setOrientation(LinearLayout.HORIZONTAL);
        optRow.setGravity(Gravity.CENTER_VERTICAL);

        CheckBox clockCb = new CheckBox(this);
        clockCb.setText("잠금 SF시계");
        clockCb.setTextColor(Color.WHITE);
        clockCb.setTextSize(12);
        clockCb.setChecked(PublicPrefs.isLockClockEnabled(this));
        clockCb.setOnCheckedChangeListener((b, checked) -> {
            PublicPrefs.get(this).edit().putBoolean(PublicPrefs.KEY_LOCK_CLOCK, checked).apply();
            scene.reloadSettings(false);
        });
        optRow.addView(clockCb);

        CheckBox fxCb = new CheckBox(this);
        fxCb.setText("날씨·별빛");
        fxCb.setTextColor(Color.WHITE);
        fxCb.setTextSize(12);
        fxCb.setChecked(PublicPrefs.isDynamicFxEnabled(this));
        fxCb.setOnCheckedChangeListener((b, checked) -> {
            PublicPrefs.get(this).edit().putBoolean(PublicPrefs.KEY_DYNAMIC_FX, checked).apply();
            scene.reloadSettings(false);
        });
        optRow.addView(fxCb);

        Button fontBtn = makeChipButton(ClockRenderer.FONT_OXANIUM.equals(PublicPrefs.getClockFont(this))
                ? "Oxanium" : "Orbitron");
        fontBtn.setOnClickListener(v -> {
            String next = ClockRenderer.FONT_OXANIUM.equals(PublicPrefs.getClockFont(this))
                    ? ClockRenderer.FONT_ORBITRON : ClockRenderer.FONT_OXANIUM;
            PublicPrefs.get(this).edit().putString(PublicPrefs.KEY_CLOCK_FONT, next).apply();
            fontBtn.setText(ClockRenderer.FONT_OXANIUM.equals(next) ? "Oxanium" : "Orbitron");
            scene.reloadSettings(false);
        });
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(32));
        fp.leftMargin = dp(6);
        optRow.addView(fontBtn, fp);
        panel.addView(optRow, marginParams(0, dp(2), 0, dp(2)));

        // Row 7: Clock vertical height slider
        SeekBar clockYBar = addSliderRow(panel, "시계 위치", 30, (p) -> {
            PublicPrefs.get(this).edit().putInt(PublicPrefs.KEY_CLOCK_Y, 12 + p).apply();
            scene.reloadSettings(false);
        });
        clockYBar.setProgress(Math.max(0, Math.min(30, PublicPrefs.getClockYPct(this) - 12)));

        // Row 8: Apply live wallpaper button
        Button applyBtn = new Button(this);
        applyBtn.setText("라이브 배경화면 적용하기");
        applyBtn.setTextColor(0xFF071120);
        applyBtn.setTextSize(15);
        GradientDrawable ctaBg = new GradientDrawable();
        ctaBg.setColor(0xFF8BE9FF);
        ctaBg.setCornerRadius(dp(12));
        applyBtn.setBackground(ctaBg);
        applyBtn.setOnClickListener(v -> openWallpaperChooser());
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        alp.topMargin = dp(8);
        panel.addView(applyBtn, alp);

        scroll.addView(panel);
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(370), Gravity.BOTTOM);
        root.addView(scroll, slp);
        setContentView(root);
    }

    private void syncSlidersToCurrentMode() {
        scaleBar.setProgress(Math.max(0, Math.min(100, PublicPrefs.getScalePct(this, previewLockMode) - 50)));
        offXBar.setProgress(Math.max(0, Math.min(200, PublicPrefs.getOffXPct(this, previewLockMode) + 100)));
        offYBar.setProgress(Math.max(0, Math.min(200, PublicPrefs.getOffYPct(this, previewLockMode) + 100)));
    }

    private interface IntConsumer { void accept(int value); }

    private SeekBar addSliderRow(LinearLayout parent, String label, int max, IntConsumer onChange) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(makeText(label, 12, 0xFFCCD6EE), new LinearLayout.LayoutParams(dp(74), ViewGroup.LayoutParams.WRAP_CONTENT));
        SeekBar sb = new SeekBar(this);
        sb.setMax(max);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                if (fromUser) onChange.accept(progress);
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        row.addView(sb, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        parent.addView(row, marginParams(0, dp(1), 0, dp(1)));
        return sb;
    }

    private LinearLayout makeWeatherRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(makeText("날씨 효과", 12, 0xFFCCD6EE), new LinearLayout.LayoutParams(dp(74), ViewGroup.LayoutParams.WRAP_CONTENT));

        List<String> labels = new ArrayList<>();
        String cur = PublicPrefs.getWeatherMode(this);
        int sel = 0;
        for (int i = 0; i < WEATHER_MODES.length; i++) {
            labels.add(WeatherState.displayKorean(WEATHER_MODES[i]));
            if (WEATHER_MODES[i].equals(cur)) sel = i;
        }
        Spinner sp = makeStyledSpinner(labels, sel, pos -> {
            PublicPrefs.get(this).edit().putString(PublicPrefs.KEY_WEATHER_MODE, WEATHER_MODES[pos]).apply();
            scene.reloadSettings(true);
        });
        row.addView(sp, new LinearLayout.LayoutParams(0, dp(36), 1f));
        return row;
    }

    private LinearLayout makeCityRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(makeText("실시간 지역", 12, 0xFFCCD6EE), new LinearLayout.LayoutParams(dp(74), ViewGroup.LayoutParams.WRAP_CONTENT));

        List<String> labels = new ArrayList<>();
        String cur = PublicPrefs.getCityId(this);
        int sel = 0;
        for (int i = 0; i < WeatherState.CITIES.length; i++) {
            labels.add(WeatherState.CITIES[i].label);
            if (WeatherState.CITIES[i].id.equals(cur)) sel = i;
        }
        Spinner sp = makeStyledSpinner(labels, sel, pos -> {
            PublicPrefs.get(this).edit().putString(PublicPrefs.KEY_CITY_ID, WeatherState.CITIES[pos].id).apply();
            scene.reloadSettings(true);
        });
        row.addView(sp, new LinearLayout.LayoutParams(0, dp(36), 1f));
        return row;
    }

    private Spinner makeStyledSpinner(List<String> items, int selIdx, IntConsumer onPick) {
        Spinner sp = new Spinner(this);
        ArrayAdapter<String> ad = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, items);
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        sp.setAdapter(ad);
        sp.setSelection(selIdx);
        sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            boolean first = true;
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                if (view instanceof TextView) {
                    ((TextView) view).setTextColor(Color.WHITE);
                    ((TextView) view).setTextSize(12);
                }
                if (first) { first = false; return; }
                onPick.accept(pos);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
        return sp;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_PICK_IMAGE || resultCode != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        final Uri uri = data.getData();
        final boolean targetLock = previewLockMode;
        final boolean autoCut = PublicPrefs.isAutoCutout(this);

        busyCutout = true;
        statusBanner.setText(autoCut ? "AI 자동 누끼 처리 중... (1~3초)" : "이미지 불러오는 중...");
        statusBanner.setVisibility(View.VISIBLE);

        cutoutExec.execute(() -> {
            String err = null;
            try {
                AnimeCutoutEngine.processAndSave(this, uri, targetLock, autoCut);
            } catch (Exception e) {
                err = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            }
            final String finalErr = err;
            runOnUiThread(() -> {
                busyCutout = false;
                statusBanner.setVisibility(View.GONE);
                if (finalErr != null) {
                    Toast.makeText(this, "처리 실패: " + finalErr, Toast.LENGTH_LONG).show();
                } else {
                    scene.reloadSettings(false);
                    Toast.makeText(this, (targetLock ? "잠금화면" : "홈화면") + " 이미지 적용 완료!", Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private TextView makeText(String s, int sp, int color) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        return tv;
    }

    private Button makeChipButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(11);
        b.setTextColor(Color.WHITE);
        b.setAllCaps(false);
        b.setPadding(dp(10), dp(4), dp(10), dp(4));
        b.setMinHeight(0);
        b.setMinimumHeight(dp(30));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0x338BE9FF);
        bg.setCornerRadius(dp(10));
        bg.setStroke(dp(1), 0x888BE9FF);
        b.setBackground(bg);
        return b;
    }

    private LinearLayout.LayoutParams marginParams(int l, int t, int r, int b) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(l, t, r, b);
        return lp;
    }

    private void openWallpaperChooser() {
        Intent i = new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER);
        i.putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                new ComponentName(this, PublicWallpaperService.class));
        try {
            startActivity(i);
        } catch (ActivityNotFoundException e) {
            try {
                startActivity(new Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER));
            } catch (ActivityNotFoundException ex) {
                Toast.makeText(this, "기기 배경화면 설정에서 '24시 하늘 배경화면'을 선택해 주세요.", Toast.LENGTH_LONG).show();
            }
        }
    }

    @Override protected void onResume() { super.onResume(); if (scene != null) scene.resume(); }
    @Override protected void onPause() { if (scene != null) scene.pause(); super.onPause(); }
    @Override protected void onDestroy() {
        if (scene != null) scene.close();
        cutoutExec.shutdownNow();
        super.onDestroy();
    }
}
