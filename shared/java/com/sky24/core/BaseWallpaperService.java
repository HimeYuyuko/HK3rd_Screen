package com.sky24.core;

import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.os.Build;
import android.service.wallpaper.WallpaperService;
import android.util.Log;
import android.view.Choreographer;
import android.view.Surface;
import android.view.SurfaceHolder;

import java.util.Calendar;

/**
 * Reusable WallpaperService base.
 * Keeps SCREEN_OFF / SCREEN_ON / USER_PRESENT registered across the entire engine lifecycle
 * so the Lock frame is preloaded while the screen is dark — eliminating fade flashes on screen wake!
 */
public abstract class BaseWallpaperService extends WallpaperService {
    private static final String TAG = "Sky24Service";

    public static int hourNow() {
        return Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
    }

    protected abstract CharSource createCharSource();
    protected abstract SharedPreferences getEditionPrefs();

    @Override
    public Engine onCreateEngine() {
        return new SkyEngine();
    }

    private final class SkyEngine extends Engine
            implements SceneRenderer.Host, Choreographer.FrameCallback,
            SharedPreferences.OnSharedPreferenceChangeListener {

        private CharSource charSource;
        private SceneRenderer scene;
        private KeyguardManager keyguard;
        private boolean visible = false;
        private boolean ready = false;
        private boolean scheduled = false;
        private boolean screenReceiverRegistered = false;
        private boolean timeReceiverRegistered = false;
        private int width, height;

        /** Always-active receiver for screen lock/unlock so Lock image preloads while screen is OFF */
        private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (scene == null || intent == null || isPreview()) return;
                String action = intent.getAction();
                if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                    // Preload Lock screen frame silently while screen is dark (instant swap!)
                    scene.setHour(hourNow(), true);
                    scene.setLocked(true, true);
                } else if (Intent.ACTION_USER_PRESENT.equals(action)) {
                    scene.setLocked(false, true);
                    wake();
                } else if (Intent.ACTION_SCREEN_ON.equals(action)) {
                    scene.setHour(hourNow(), true);
                    scene.setLocked(isDeviceLocked(), true);
                    wake();
                }
            }
        };

        /** Visible-only receiver for gentle hourly crossfade while viewing */
        private final BroadcastReceiver timeReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (scene == null) return;
                scene.setHour(hourNow(), false);
                scene.reloadSettings(false, false);
                wake();
            }
        };

        private boolean isDeviceLocked() {
            return keyguard != null && keyguard.isKeyguardLocked();
        }

        private boolean effectiveLocked() {
            if (isPreview()) {
                return charSource != null && charSource.shouldPreviewAsLock();
            }
            return isDeviceLocked();
        }

        private void safeRegister(BroadcastReceiver r, IntentFilter f) {
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(r, f, Context.RECEIVER_EXPORTED);
            } else {
                registerReceiver(r, f);
            }
        }

        @Override
        public void onCreate(SurfaceHolder surfaceHolder) {
            super.onCreate(surfaceHolder);
            keyguard = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
            charSource = createCharSource();
            scene = new SceneRenderer(BaseWallpaperService.this, this, charSource);
            scene.setLocked(effectiveLocked(), true);
            scene.setHour(hourNow(), true);
            getEditionPrefs().registerOnSharedPreferenceChangeListener(this);

            IntentFilter sf = new IntentFilter();
            sf.addAction(Intent.ACTION_SCREEN_OFF);
            sf.addAction(Intent.ACTION_SCREEN_ON);
            sf.addAction(Intent.ACTION_USER_PRESENT);
            safeRegister(screenReceiver, sf);
            screenReceiverRegistered = true;
        }

        @Override
        public void onDestroy() {
            getEditionPrefs().unregisterOnSharedPreferenceChangeListener(this);
            setVisibleInternal(false);
            if (screenReceiverRegistered) {
                try { unregisterReceiver(screenReceiver); } catch (IllegalArgumentException ignored) {}
                screenReceiverRegistered = false;
            }
            if (scene != null) {
                scene.close();
                scene = null;
            }
            super.onDestroy();
        }

        @Override
        public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
            if (scene != null) {
                scene.setLocked(effectiveLocked(), true);
                scene.reloadSettings(false, true);
                wake();
            }
        }

        @Override
        public void onVisibilityChanged(boolean v) {
            setVisibleInternal(v);
        }

        private void setVisibleInternal(boolean v) {
            if (visible == v) return;
            visible = v;
            if (v) {
                IntentFilter tf = new IntentFilter();
                tf.addAction(Intent.ACTION_TIME_TICK);
                tf.addAction(Intent.ACTION_TIME_CHANGED);
                tf.addAction(Intent.ACTION_TIMEZONE_CHANGED);
                safeRegister(timeReceiver, tf);
                timeReceiverRegistered = true;

                // Instant swap on wake so waking screen NEVER flashes an old image fading out!
                scene.setLocked(effectiveLocked(), true);
                scene.setHour(hourNow(), true);
                scene.resume();
                render();
                wake();
            } else {
                if (timeReceiverRegistered) {
                    try { unregisterReceiver(timeReceiver); } catch (IllegalArgumentException ignored) {}
                    timeReceiverRegistered = false;
                }
                scene.pause();
                Choreographer.getInstance().removeFrameCallback(this);
                scheduled = false;
            }
        }

        @Override
        public void onSurfaceChanged(SurfaceHolder holder, int format, int w, int h) {
            super.onSurfaceChanged(holder, format, w, h);
            width = w;
            height = h;
            ready = true;
            if (render()) wake();
        }

        @Override
        public void onSurfaceRedrawNeeded(SurfaceHolder holder) {
            if (render()) wake();
        }

        @Override
        public void onSurfaceDestroyed(SurfaceHolder holder) {
            ready = false;
            super.onSurfaceDestroyed(holder);
        }

        @Override
        public void wake() {
            if (!ready || scheduled) return;
            if (!visible) {
                render();
                return;
            }
            scheduled = true;
            Choreographer.getInstance().postFrameCallback(this);
        }

        @Override
        public void doFrame(long frameTimeNanos) {
            scheduled = false;
            if (render()) wake();
        }

        private boolean render() {
            if (!ready || scene == null) return false;
            Surface surface = getSurfaceHolder().getSurface();
            if (surface == null || !surface.isValid()) return false;
            Canvas canvas = null;
            boolean more = false;
            try {
                canvas = surface.lockHardwareCanvas();
                more = scene.draw(canvas, width, height);
            } catch (RuntimeException e) {
                Log.w(TAG, "Frame skipped", e);
            } finally {
                if (canvas != null) {
                    try {
                        surface.unlockCanvasAndPost(canvas);
                    } catch (RuntimeException e) {
                        Log.w(TAG, "Post failed", e);
                    }
                }
            }
            return more;
        }
    }
}
