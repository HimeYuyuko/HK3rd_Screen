package com.sky24.publicwall;

import android.app.Activity;
import android.app.WallpaperInfo;
import android.app.WallpaperManager;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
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
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final int REQ_PICK_IMAGE = 1001;
    private static final int REQ_APPLY_WALLPAPER = 1002;
    private static final String[] WEATHER_MODES = {
            WeatherState.MODE_AUTO, WeatherState.CLEAR, WeatherState.CLOUDY, WeatherState.RAIN, WeatherState.SNOW
    };

    private final ExecutorService cutoutExec = Executors.newSingleThreadExecutor();
    private PublicCharSource charSource;
    private SceneRenderer scene;
    private View previewView;
    private TextView statusBanner;
    private TextView updateBanner;
    private Button lockTabBtn, homeTabBtn;
    private LinearLayout thumbContainer;
    private SeekBar scaleBar, offXBar, offYBar;
    private boolean previewLockMode = true;
    private int previewHour;
    private boolean busyCutout = false;
    private boolean awaitingApplyResult = false;
    private String selectedThumbName = null;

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
        previewLockMode = PublicPrefs.isLastTabLock(this);
        charSource = new PublicCharSource(this, true);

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

        scene = new SceneRenderer(this, () -> previewView.postInvalidateOnAnimation(), charSource);
        scene.setLocked(previewLockMode, true);
        scene.setPreviewHourOverride(previewHour);
        scene.setHour(previewHour, true);

        // Top processing banner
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

        // Clickable update banner (shown only when a newer GitHub Release exists)
        updateBanner = makeText("", 12, 0xFF071120);
        updateBanner.setGravity(Gravity.CENTER);
        updateBanner.setPadding(dp(14), dp(8), dp(14), dp(8));
        GradientDrawable ubg = new GradientDrawable();
        ubg.setColor(0xEE8BE9FF);
        ubg.setCornerRadius(dp(16));
        updateBanner.setBackground(ubg);
        updateBanner.setVisibility(View.GONE);
        FrameLayout.LayoutParams ulp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        ulp.topMargin = dp(46);
        root.addView(updateBanner, ulp);

        // Bottom translucent scrollable panel
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(14), dp(12), dp(14), dp(34));
        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setColor(0xD20C1324);
        panelBg.setCornerRadii(new float[]{dp(20), dp(20), dp(20), dp(20), 0, 0, 0, 0});
        panelBg.setStroke(dp(1), 0x558BE9FF);
        panel.setBackground(panelBg);

        // Row 1: Clear Lock / Home Tab Selector showing exact photo counts!
        LinearLayout tabRow = new LinearLayout(this);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        lockTabBtn = makeTabButton();
        homeTabBtn = makeTabButton();
        lockTabBtn.setOnClickListener(v -> switchTab(true));
        homeTabBtn.setOnClickListener(v -> switchTab(false));
        LinearLayout.LayoutParams tlp1 = new LinearLayout.LayoutParams(0, dp(36), 1f);
        tlp1.rightMargin = dp(4);
        LinearLayout.LayoutParams tlp2 = new LinearLayout.LayoutParams(0, dp(36), 1f);
        tlp2.leftMargin = dp(4);
        tabRow.addView(lockTabBtn, tlp1);
        tabRow.addView(homeTabBtn, tlp2);
        panel.addView(tabRow, marginParams(0, 0, 0, dp(6)));

        // Row 2: Visual Thumbnail Strip of added photos (tap to preview, tap X to delete!)
        HorizontalScrollView thumbScroll = new HorizontalScrollView(this);
        thumbScroll.setHorizontalScrollBarEnabled(false);
        thumbContainer = new LinearLayout(this);
        thumbContainer.setOrientation(LinearLayout.HORIZONTAL);
        thumbContainer.setGravity(Gravity.CENTER_VERTICAL);
        thumbScroll.addView(thumbContainer);
        panel.addView(thumbScroll, marginParams(0, dp(2), 0, dp(6)));

        // Row 3: Gallery/Photos Add + Clear All + Auto-Cutout checkbox
        LinearLayout imgRow = new LinearLayout(this);
        imgRow.setOrientation(LinearLayout.HORIZONTAL);
        imgRow.setGravity(Gravity.CENTER_VERTICAL);

        Button pickBtn = makeChipButton(getString(R.string.btn_add_gallery));
        pickBtn.setOnClickListener(v -> openGalleryPicker());
        imgRow.addView(pickBtn, new LinearLayout.LayoutParams(0, dp(36), 1f));

        Button clearBtn = makeChipButton(getString(R.string.btn_clear_all));
        clearBtn.setOnClickListener(v -> {
            PublicPrefs.clearPool(this, previewLockMode);
            selectedThumbName = null;
            charSource.setPinnedPreviewFile(null);
            refreshTabAndThumbnails();
            scene.reloadSettings(false, true);
            Toast.makeText(this, R.string.toast_cleared, Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
        clp.leftMargin = dp(6);
        imgRow.addView(clearBtn, clp);

        CheckBox cutoutCb = makeCheck(getString(R.string.chk_auto_cutout), PublicPrefs.isAutoCutout(this),
                c -> PublicPrefs.get(this).edit().putBoolean(PublicPrefs.KEY_AUTO_CUTOUT, c).apply());
        LinearLayout.LayoutParams cblp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cblp.leftMargin = dp(4);
        imgRow.addView(cutoutCb, cblp);
        panel.addView(imgRow, marginParams(0, 0, 0, dp(6)));

        // Row 4: Preview Hour label + Version tag + Shuffle Today button + 24h scrubber
        LinearLayout hrRow = new LinearLayout(this);
        hrRow.setOrientation(LinearLayout.HORIZONTAL);
        hrRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView hourLabel = makeText(getString(R.string.preview_hour, previewHour), 13, 0xFF8BE9FF);
        hrRow.addView(hourLabel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView verLabel = makeText("v" + getAppVersionName(), 11, 0xAA9BB0D4);
        verLabel.setPadding(dp(6), dp(4), dp(8), dp(4));
        verLabel.setOnClickListener(v -> checkForUpdates(true));
        hrRow.addView(verLabel);
        Button shuffleBtn = makeChipButton(getString(R.string.btn_reshuffle));
        shuffleBtn.setOnClickListener(v -> {
            selectedThumbName = null;
            charSource.setPinnedPreviewFile(null);
            PublicPrefs.bumpShuffleSalt(this);
            refreshTabAndThumbnails();
            scene.reloadSettings(false, true);
            Toast.makeText(this, R.string.toast_reshuffled, Toast.LENGTH_SHORT).show();
        });
        hrRow.addView(shuffleBtn);
        panel.addView(hrRow);

        SeekBar hourBar = new SeekBar(this);
        hourBar.setMax(23);
        hourBar.setProgress(previewHour);
        hourBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                previewHour = progress;
                selectedThumbName = null;
                charSource.setPinnedPreviewFile(null);
                hourLabel.setText(getString(R.string.preview_hour, previewHour));
                scene.setPreviewHourOverride(previewHour);
                scene.setHour(previewHour, true);
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        panel.addView(hourBar, marginParams(0, dp(2), 0, dp(4)));

        // Row 5: Independent Enable Checkboxes (Lock Screen Only / Home Screen Only / Both)
        LinearLayout targetRow = new LinearLayout(this);
        targetRow.setOrientation(LinearLayout.HORIZONTAL);
        targetRow.addView(makeCheck(getString(R.string.chk_lock_enable), PublicPrefs.isScreenEnabled(this, true), c -> {
            PublicPrefs.get(this).edit().putBoolean(PublicPrefs.KEY_ENABLE_LOCK, c).apply();
            scene.reloadSettings(false, true);
        }));
        targetRow.addView(makeCheck(getString(R.string.chk_home_enable), PublicPrefs.isScreenEnabled(this, false), c -> {
            PublicPrefs.get(this).edit().putBoolean(PublicPrefs.KEY_ENABLE_HOME, c).apply();
            scene.reloadSettings(false, true);
        }));
        panel.addView(targetRow);

        // Row 6: Character Scale / X / Y sliders (per Lock/Home tab)
        scaleBar = addSliderRow(panel, getString(R.string.lbl_char_scale), 100, p -> {
            String k = previewLockMode ? PublicPrefs.KEY_LOCK_SCALE : PublicPrefs.KEY_HOME_SCALE;
            PublicPrefs.get(this).edit().putInt(k, 50 + p).apply();
            scene.reloadSettings(false, true);
        });
        offXBar = addSliderRow(panel, getString(R.string.lbl_char_x), 200, p -> {
            String k = previewLockMode ? PublicPrefs.KEY_LOCK_OFFX : PublicPrefs.KEY_HOME_OFFX;
            PublicPrefs.get(this).edit().putInt(k, p - 100).apply();
            scene.reloadSettings(false, true);
        });
        offYBar = addSliderRow(panel, getString(R.string.lbl_char_y), 200, p -> {
            String k = previewLockMode ? PublicPrefs.KEY_LOCK_OFFY : PublicPrefs.KEY_HOME_OFFY;
            PublicPrefs.get(this).edit().putInt(k, p - 100).apply();
            scene.reloadSettings(false, true);
        });
        syncSlidersToCurrentMode();

        // Row 7: Weather mode (Auto-IP live weather, no manual city picker!)
        panel.addView(makeWeatherRow());

        // Row 8: Lock SF Clock + Dynamic FX + Font switch
        LinearLayout optRow = new LinearLayout(this);
        optRow.setOrientation(LinearLayout.HORIZONTAL);
        optRow.setGravity(Gravity.CENTER_VERTICAL);
        optRow.addView(makeCheck(getString(R.string.chk_lock_clock), PublicPrefs.isLockClockEnabled(this), c -> {
            PublicPrefs.get(this).edit().putBoolean(PublicPrefs.KEY_LOCK_CLOCK, c).apply();
            scene.reloadSettings(false, true);
        }));
        optRow.addView(makeCheck(getString(R.string.chk_dynamic_fx), PublicPrefs.isDynamicFxEnabled(this), c -> {
            PublicPrefs.get(this).edit().putBoolean(PublicPrefs.KEY_DYNAMIC_FX, c).apply();
            scene.reloadSettings(false, true);
        }));
        Button fontBtn = makeChipButton(ClockRenderer.FONT_OXANIUM.equals(PublicPrefs.getClockFont(this))
                ? "Oxanium" : "Orbitron");
        fontBtn.setOnClickListener(v -> {
            String next = ClockRenderer.FONT_OXANIUM.equals(PublicPrefs.getClockFont(this))
                    ? ClockRenderer.FONT_ORBITRON : ClockRenderer.FONT_OXANIUM;
            PublicPrefs.get(this).edit().putString(PublicPrefs.KEY_CLOCK_FONT, next).apply();
            fontBtn.setText(ClockRenderer.FONT_OXANIUM.equals(next) ? "Oxanium" : "Orbitron");
            scene.reloadSettings(false, true);
        });
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32));
        fp.leftMargin = dp(6);
        optRow.addView(fontBtn, fp);
        panel.addView(optRow);

        // Row 9: Clock Y position
        SeekBar clockYBar = addSliderRow(panel, getString(R.string.lbl_clock_y), 30, p -> {
            PublicPrefs.get(this).edit().putInt(PublicPrefs.KEY_CLOCK_Y, 12 + p).apply();
            scene.reloadSettings(false, true);
        });
        clockYBar.setProgress(Math.max(0, Math.min(30, PublicPrefs.getClockYPct(this) - 12)));

        // Row 10: Apply Live Wallpaper CTA (auto-closes app when applied!)
        Button applyBtn = new Button(this);
        applyBtn.setText(R.string.btn_apply);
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
                ViewGroup.LayoutParams.MATCH_PARENT, dp(410), Gravity.BOTTOM);
        root.addView(scroll, slp);
        setContentView(root);

        refreshTabAndThumbnails();
        checkForUpdates(false);
    }

    private void checkForUpdates(boolean manual) {
        final String cur = getAppVersionName();
        UpdateChecker.checkAsync(cur, (hasUpdate, latest, url) -> runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            if (hasUpdate && url != null) {
                updateBanner.setText(getString(R.string.update_banner, latest));
                updateBanner.setVisibility(View.VISIBLE);
                updateBanner.setOnClickListener(v -> {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                    } catch (ActivityNotFoundException ignored) {}
                });
            } else if (manual) {
                Toast.makeText(this, getString(R.string.toast_up_to_date, cur), Toast.LENGTH_SHORT).show();
            }
        }));
    }

    private void switchTab(boolean toLock) {
        previewLockMode = toLock;
        PublicPrefs.setLastTabLock(this, toLock);
        selectedThumbName = null;
        charSource.setPinnedPreviewFile(null);
        scene.setLocked(previewLockMode, true);
        syncSlidersToCurrentMode();
        refreshTabAndThumbnails();
        previewView.postInvalidateOnAnimation();
    }

    private void refreshTabAndThumbnails() {
        List<File> lockFiles = PublicPrefs.listPoolFiles(this, true);
        List<File> homeFiles = PublicPrefs.listPoolFiles(this, false);
        lockTabBtn.setText(getString(R.string.tab_lock, lockFiles.size()));
        homeTabBtn.setText(getString(R.string.tab_home, homeFiles.size()));
        styleTabButton(lockTabBtn, previewLockMode);
        styleTabButton(homeTabBtn, !previewLockMode);

        thumbContainer.removeAllViews();
        List<File> active = previewLockMode ? lockFiles : homeFiles;
        if (active.isEmpty()) {
            TextView empty = makeText(getString(R.string.empty_pool_hint), 11, 0xAA9BB0D4);
            empty.setPadding(dp(8), dp(14), dp(8), dp(14));
            thumbContainer.addView(empty);
            return;
        }

        for (int i = 0; i < active.size(); i++) {
            final File f = active.get(i);
            final int idx = i + 1;
            FrameLayout card = new FrameLayout(this);
            boolean isSel = f.getName().equals(selectedThumbName);
            GradientDrawable cbg = new GradientDrawable();
            cbg.setColor(0x55182848);
            cbg.setCornerRadius(dp(10));
            cbg.setStroke(dp(isSel ? 2 : 1), isSel ? 0xFF8BE9FF : 0x558BE9FF);
            card.setBackground(cbg);
            card.setPadding(dp(3), dp(3), dp(3), dp(3));

            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            Bitmap thumb = decodeThumb(f, dp(64));
            if (thumb != null) iv.setImageBitmap(thumb);
            card.addView(iv, new FrameLayout.LayoutParams(dp(58), dp(74)));

            // Index badge bottom-left
            TextView badge = makeText("#" + idx, 9, Color.WHITE);
            badge.setPadding(dp(4), dp(1), dp(4), dp(1));
            badge.setBackgroundColor(0xAA000000);
            card.addView(badge, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START));

            // Red X delete button top-right
            TextView del = makeText("✕", 11, Color.WHITE);
            del.setGravity(Gravity.CENTER);
            GradientDrawable dbg = new GradientDrawable();
            dbg.setColor(0xDDCC3344);
            dbg.setShape(GradientDrawable.OVAL);
            del.setBackground(dbg);
            del.setOnClickListener(v -> {
                if (f.getName().equals(selectedThumbName)) {
                    selectedThumbName = null;
                    charSource.setPinnedPreviewFile(null);
                }
                PublicPrefs.deletePoolFile(this, previewLockMode, f);
                refreshTabAndThumbnails();
                scene.reloadSettings(false, true);
                Toast.makeText(this, R.string.toast_deleted, Toast.LENGTH_SHORT).show();
            });
            card.addView(del, new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.TOP | Gravity.END));

            // Tap card to preview this exact cutout
            card.setOnClickListener(v -> {
                selectedThumbName = f.getName();
                charSource.setPinnedPreviewFile(f);
                refreshTabAndThumbnails();
                scene.reloadSettings(false, true);
            });

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(64), dp(80));
            lp.rightMargin = dp(6);
            thumbContainer.addView(card, lp);
        }
    }

    private Bitmap decodeThumb(File f, int reqSize) {
        BitmapFactory.Options b = new BitmapFactory.Options();
        b.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getAbsolutePath(), b);
        int sample = 1;
        while ((b.outWidth / sample) > reqSize * 2 || (b.outHeight / sample) > reqSize * 2) sample *= 2;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        return BitmapFactory.decodeFile(f.getAbsolutePath(), o);
    }

    /** Opens chooser specifically targeting Samsung Gallery / Google Photos (supports multi-select!) */
    private void openGalleryPicker() {
        if (busyCutout) {
            Toast.makeText(this, R.string.toast_busy, Toast.LENGTH_SHORT).show();
            return;
        }
        Intent pick = new Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
        pick.setType("image/*");
        pick.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        Intent chooser = Intent.createChooser(pick, getString(R.string.picker_title));
        try {
            startActivityForResult(chooser, REQ_PICK_IMAGE);
        } catch (ActivityNotFoundException e) {
            Intent fallback = new Intent(Intent.ACTION_GET_CONTENT);
            fallback.setType("image/*");
            fallback.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            startActivityForResult(Intent.createChooser(fallback, getString(R.string.picker_title)), REQ_PICK_IMAGE);
        }
    }

    private void syncSlidersToCurrentMode() {
        scaleBar.setProgress(Math.max(0, Math.min(100, PublicPrefs.getScalePct(this, previewLockMode) - 50)));
        offXBar.setProgress(Math.max(0, Math.min(200, PublicPrefs.getOffXPct(this, previewLockMode) + 100)));
        offYBar.setProgress(Math.max(0, Math.min(200, PublicPrefs.getOffYPct(this, previewLockMode) + 100)));
    }

    private interface IntConsumer { void accept(int value); }
    private interface BoolConsumer { void accept(boolean value); }

    private CheckBox makeCheck(String title, boolean init, BoolConsumer onToggle) {
        CheckBox cb = new CheckBox(this);
        cb.setText(title);
        cb.setTextColor(Color.WHITE);
        cb.setTextSize(12);
        cb.setChecked(init);
        cb.setOnCheckedChangeListener((b, c) -> onToggle.accept(c));
        return cb;
    }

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
        row.addView(makeText(getString(R.string.lbl_weather), 12, 0xFFCCD6EE),
                new LinearLayout.LayoutParams(dp(74), ViewGroup.LayoutParams.WRAP_CONTENT));

        List<String> labels = new ArrayList<>();
        labels.add(getString(R.string.weather_auto));
        labels.add(getString(R.string.weather_clear));
        labels.add(getString(R.string.weather_cloudy));
        labels.add(getString(R.string.weather_rain));
        labels.add(getString(R.string.weather_snow));

        String cur = PublicPrefs.getWeatherMode(this);
        int sel = 0;
        for (int i = 0; i < WEATHER_MODES.length; i++) {
            if (WEATHER_MODES[i].equals(cur)) sel = i;
        }
        Spinner sp = new Spinner(this);
        ArrayAdapter<String> ad = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, labels);
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        sp.setAdapter(ad);
        sp.setSelection(sel);
        sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            boolean first = true;
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                if (view instanceof TextView) {
                    ((TextView) view).setTextColor(Color.WHITE);
                    ((TextView) view).setTextSize(12);
                }
                if (first) { first = false; return; }
                PublicPrefs.get(MainActivity.this).edit().putString(PublicPrefs.KEY_WEATHER_MODE, WEATHER_MODES[pos]).apply();
                scene.reloadSettings(true, true);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
        row.addView(sp, new LinearLayout.LayoutParams(0, dp(36), 1f));
        return row;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_APPLY_WALLPAPER) {
            awaitingApplyResult = false;
            if (resultCode == RESULT_OK || isOurWallpaperActive()) {
                finish();
            }
            return;
        }
        if (requestCode != REQ_PICK_IMAGE || resultCode != RESULT_OK || data == null) return;

        final List<Uri> uris = new ArrayList<>();
        ClipData clip = data.getClipData();
        if (clip != null && clip.getItemCount() > 0) {
            for (int i = 0; i < clip.getItemCount(); i++) {
                Uri u = clip.getItemAt(i).getUri();
                if (u != null) uris.add(u);
            }
        } else if (data.getData() != null) {
            uris.add(data.getData());
        }
        if (uris.isEmpty()) return;

        final boolean targetLock = previewLockMode;
        final boolean autoCut = PublicPrefs.isAutoCutout(this);
        busyCutout = true;
        statusBanner.setText(getString(autoCut ? R.string.status_cutout_progress : R.string.status_loading_progress, 1, uris.size()));
        statusBanner.setVisibility(View.VISIBLE);

        cutoutExec.execute(() -> {
            int ok = 0;
            String lastErr = null;
            File lastAdded = null;
            try (AnimeCutoutEngine.BatchSession batch = new AnimeCutoutEngine.BatchSession()) {
                for (int i = 0; i < uris.size(); i++) {
                    final int step = i + 1;
                    runOnUiThread(() -> statusBanner.setText(getString(
                            autoCut ? R.string.status_cutout_progress : R.string.status_loading_progress, step, uris.size())));
                    try {
                        lastAdded = AnimeCutoutEngine.processAndAdd(this, uris.get(i), targetLock, autoCut, batch);
                        ok++;
                    } catch (Exception e) {
                        lastErr = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                    }
                }
            }
            if (ok > 0) {
                PublicPrefs.setLastTabLock(this, targetLock);
            }
            final int okCount = ok;
            final String errStr = lastErr;
            final File showFile = lastAdded;
            runOnUiThread(() -> {
                busyCutout = false;
                statusBanner.setVisibility(View.GONE);
                if (okCount > 0) {
                    selectedThumbName = showFile != null ? showFile.getName() : null;
                    charSource.setPinnedPreviewFile(showFile);
                    refreshTabAndThumbnails();
                    scene.reloadSettings(false, true);
                    String targetName = getString(targetLock ? R.string.target_lock_name : R.string.target_home_name);
                    Toast.makeText(this, getString(R.string.toast_added, okCount, targetName), Toast.LENGTH_SHORT).show();
                } else if (errStr != null) {
                    Toast.makeText(this, getString(R.string.toast_failed, errStr), Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    private String getAppVersionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "1.01";
        }
    }

    private boolean isOurWallpaperActive() {
        try {
            WallpaperInfo info = WallpaperManager.getInstance(this).getWallpaperInfo();
            return info != null && getPackageName().equals(info.getPackageName());
        } catch (RuntimeException e) {
            return false;
        }
    }

    private void openWallpaperChooser() {
        Intent i = new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER);
        i.putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                new ComponentName(this, PublicWallpaperService.class));
        awaitingApplyResult = true;
        try {
            startActivityForResult(i, REQ_APPLY_WALLPAPER);
        } catch (ActivityNotFoundException e) {
            awaitingApplyResult = false;
            try {
                startActivity(new Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER));
            } catch (ActivityNotFoundException ex) {
                Toast.makeText(this, R.string.toast_chooser_fallback, Toast.LENGTH_LONG).show();
            }
        }
    }

    private Button makeTabButton() {
        Button b = new Button(this);
        b.setTextSize(12);
        b.setAllCaps(false);
        b.setPadding(dp(8), dp(4), dp(8), dp(4));
        return b;
    }

    private void styleTabButton(Button b, boolean active) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(10));
        if (active) {
            bg.setColor(0xFF8BE9FF);
            b.setTextColor(0xFF071120);
        } else {
            bg.setColor(0x288BE9FF);
            bg.setStroke(dp(1), 0x668BE9FF);
            b.setTextColor(Color.WHITE);
        }
        b.setBackground(bg);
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

    @Override
    protected void onResume() {
        super.onResume();
        if (awaitingApplyResult && isOurWallpaperActive()) {
            awaitingApplyResult = false;
            finish();
            return;
        }
        if (scene != null) scene.resume();
    }

    @Override protected void onPause() { if (scene != null) scene.pause(); super.onPause(); }
    @Override protected void onDestroy() {
        if (scene != null) scene.close();
        cutoutExec.shutdownNow();
        super.onDestroy();
    }
}
