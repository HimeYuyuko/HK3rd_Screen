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
 * Reusable WallpaperService base for both Public Edition and Personal 48-slot Edition.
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

        private SceneRenderer scene;
        private KeyguardManager keyguard;
        private boolean visible = false;
        private boolean ready = false;
        private boolean scheduled = false;
        private int width, height;

        private final BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (scene == null || intent == null) return;
                String action = intent.getAction();
                if (Intent.ACTION_USER_PRESENT.equals(action)) {
                    scene.setLocked(false);
                } else if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                    scene.setLocked(true);
                } else if (Intent.ACTION_SCREEN_ON.equals(action)) {
                    scene.setLocked(isDeviceLocked());
                } else {
                    scene.setHour(hourNow());
                    scene.reloadSettings(false);
                }
                wake();
            }
        };

        private boolean isDeviceLocked() {
            return keyguard != null && keyguard.isKeyguardLocked();
        }

        @Override
        public void onCreate(SurfaceHolder surfaceHolder) {
            super.onCreate(surfaceHolder);
            keyguard = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
            scene = new SceneRenderer(BaseWallpaperService.this, this, createCharSource());
            scene.setLocked(isDeviceLocked());
            scene.setHour(hourNow());
            getEditionPrefs().registerOnSharedPreferenceChangeListener(this);
        }

        @Override
        public void onDestroy() {
            getEditionPrefs().unregisterOnSharedPreferenceChangeListener(this);
            setVisibleInternal(false);
            if (scene != null) {
                scene.close();
                scene = null;
            }
            super.onDestroy();
        }

        @Override
        public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
            if (scene != null) {
                scene.reloadSettings(false);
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
                IntentFilter f = new IntentFilter();
                f.addAction(Intent.ACTION_TIME_TICK);
                f.addAction(Intent.ACTION_TIME_CHANGED);
                f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
                f.addAction(Intent.ACTION_SCREEN_OFF);
                f.addAction(Intent.ACTION_SCREEN_ON);
                f.addAction(Intent.ACTION_USER_PRESENT);
                if (Build.VERSION.SDK_INT >= 33) {
                    registerReceiver(receiver, f, Context.RECEIVER_EXPORTED);
                } else {
                    registerReceiver(receiver, f);
                }
                scene.resume();
                scene.setLocked(isDeviceLocked());
                scene.setHour(hourNow());
                wake();
            } else {
                try {
                    unregisterReceiver(receiver);
                } catch (IllegalArgumentException ignored) {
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
            if (!visible || scheduled) return;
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
