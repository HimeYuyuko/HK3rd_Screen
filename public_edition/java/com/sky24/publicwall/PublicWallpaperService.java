package com.sky24.publicwall;

import android.content.SharedPreferences;

import com.sky24.core.BaseWallpaperService;
import com.sky24.core.CharSource;

public final class PublicWallpaperService extends BaseWallpaperService {
    @Override
    protected CharSource createCharSource() {
        return new PublicCharSource(this);
    }

    @Override
    protected SharedPreferences getEditionPrefs() {
        return PublicPrefs.get(this);
    }
}
