package com.sky24.publicwall;

import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Checks GitHub Releases (HimeYuyuko/HK3rd_Screen) for a newer APK version.
 */
final class UpdateChecker {
    private static final String TAG = "HK3rdUpdate";
    private static final String LATEST_API =
            "https://api.github.com/repos/HimeYuyuko/HK3rd_Screen/releases/latest";
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();

    interface Callback {
        void onResult(boolean hasUpdate, String latestVersion, String downloadUrl);
    }

    private UpdateChecker() {}

    static void checkAsync(String currentVersion, Callback cb) {
        IO.execute(() -> {
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(LATEST_API).openConnection();
                conn.setConnectTimeout(5000);
                conn.setReadTimeout(5000);
                conn.setRequestProperty("Accept", "application/vnd.github+json");
                conn.setRequestProperty("User-Agent", "HK3rd-Lockscreen-Android");
                if (conn.getResponseCode() != 200) {
                    cb.onResult(false, currentVersion, null);
                    return;
                }
                StringBuilder sb = new StringBuilder();
                try (BufferedReader br = new BufferedReader(
                        new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = br.readLine()) != null) sb.append(line);
                }
                JSONObject obj = new JSONObject(sb.toString());
                String tag = obj.optString("tag_name", "").trim();
                String latest = tag.startsWith("v") || tag.startsWith("V") ? tag.substring(1) : tag;
                String url = obj.optString("html_url", "https://github.com/HimeYuyuko/HK3rd_Screen/releases/latest");
                JSONArray assets = obj.optJSONArray("assets");
                if (assets != null) {
                    for (int i = 0; i < assets.length(); i++) {
                        JSONObject a = assets.optJSONObject(i);
                        if (a != null && a.optString("name", "").toLowerCase().endsWith(".apk")) {
                            String dl = a.optString("browser_download_url", "");
                            if (!dl.isEmpty()) {
                                url = dl;
                                break;
                            }
                        }
                    }
                }
                boolean newer = !latest.isEmpty() && compareVersions(latest, currentVersion) > 0;
                cb.onResult(newer, latest.isEmpty() ? currentVersion : latest, url);
            } catch (Exception e) {
                Log.w(TAG, "Update check skipped: " + e.getMessage());
                cb.onResult(false, currentVersion, null);
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    static int compareVersions(String a, String b) {
        String[] pa = a.split("[^0-9]+");
        String[] pb = b.split("[^0-9]+");
        int n = Math.max(pa.length, pb.length);
        for (int i = 0; i < n; i++) {
            int va = (i < pa.length && !pa[i].isEmpty()) ? safeParse(pa[i]) : 0;
            int vb = (i < pb.length && !pb[i].isEmpty()) ? safeParse(pb[i]) : 0;
            if (va != vb) return Integer.compare(va, vb);
        }
        return 0;
    }

    private static int safeParse(String s) {
        try { return Integer.parseInt(s); } catch (NumberFormatException e) { return 0; }
    }
}
