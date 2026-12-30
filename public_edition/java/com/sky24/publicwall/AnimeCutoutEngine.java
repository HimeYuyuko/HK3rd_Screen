package com.sky24.publicwall;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Build;
import android.util.Log;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.FloatBuffer;
import java.util.Collections;
import java.util.Locale;

/**
 * On-device offline anime cutout engine (isnet-anime INT8 ONNX).
 * Supports JPG, PNG, WebP, HEIC with automatic EXIF orientation via Android 9+ ImageDecoder,
 * and saves each processed image as a unique entry inside pool_lock/ or pool_home/.
 */
final class AnimeCutoutEngine {
    private static final String TAG = "Sky24Cutout";
    private static final String MODEL_ASSET = "models/isnet-anime-int8.onnx";
    private static final String MODEL_FILE = "isnet-anime-int8.onnx";
    private static final int MODEL_DIM = 1024;
    private static final int MAX_OUT_DIM = 1600;
    private static int seqCounter = 0;

    private AnimeCutoutEngine() {}

    static final class BatchSession implements AutoCloseable {
        private OrtSession.SessionOptions opts;
        private OrtSession session;

        OrtSession getOrCreate(Context ctx) throws Exception {
            if (session == null) {
                File modelFile = ensureModelFile(ctx);
                OrtEnvironment env = OrtEnvironment.getEnvironment();
                opts = new OrtSession.SessionOptions();
                opts.setIntraOpNumThreads(Math.min(4, Math.max(2, Runtime.getRuntime().availableProcessors() / 2)));
                session = env.createSession(modelFile.getAbsolutePath(), opts);
            }
            return session;
        }

        @Override
        public void close() {
            if (session != null) {
                try { session.close(); } catch (Exception ignored) {}
                session = null;
            }
            if (opts != null) {
                try { opts.close(); } catch (Exception ignored) {}
                opts = null;
            }
        }
    }

    static File processAndAdd(Context ctx, Uri uri, boolean isLock, boolean runAutoCutout) throws Exception {
        try (BatchSession batch = new BatchSession()) {
            return processAndAdd(ctx, uri, isLock, runAutoCutout, batch);
        }
    }

    static File processAndAdd(Context ctx, Uri uri, boolean isLock, boolean runAutoCutout, BatchSession batch) throws Exception {
        Bitmap src = decodeDownsampled(ctx, uri, MAX_OUT_DIM);
        if (src == null) throw new IOException("Cannot decode image");

        Bitmap result;
        try {
            if (runAutoCutout) {
                result = runIsnetAnime(ctx, src, batch);
                src.recycle();
            } else {
                result = tightCropAlpha(src);
                if (result != src) src.recycle();
            }
        } catch (Exception e) {
            src.recycle();
            throw e;
        }

        File poolDir = PublicPrefs.getPoolDir(ctx, isLock);
        String name = String.format(Locale.US, "img_%d_%03d.webp", System.currentTimeMillis(), (++seqCounter) % 1000);
        File outFile = new File(poolDir, name);
        File tmpFile = new File(poolDir, name + ".tmp");
        try (FileOutputStream fos = new FileOutputStream(tmpFile)) {
            result.compress(Bitmap.CompressFormat.WEBP, 90, fos);
        } finally {
            result.recycle();
        }
        if (!tmpFile.renameTo(outFile)) {
            throw new IOException("Save failed");
        }
        PublicPrefs.bumpPoolVer(ctx, isLock);
        return outFile;
    }

    private static Bitmap decodeDownsampled(Context ctx, Uri uri, int maxDim) throws IOException {
        if (Build.VERSION.SDK_INT >= 28) {
            ImageDecoder.Source source = ImageDecoder.createSource(ctx.getContentResolver(), uri);
            return ImageDecoder.decodeBitmap(source, (decoder, info, src) -> {
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                int w = info.getSize().getWidth();
                int h = info.getSize().getHeight();
                if (w > maxDim || h > maxDim) {
                    float sc = maxDim / (float) Math.max(w, h);
                    decoder.setTargetSize(Math.max(1, Math.round(w * sc)), Math.max(1, Math.round(h * sc)));
                }
            });
        }
        // Fallback for Android 8.0/8.1 (API 26-27)
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream in = ctx.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException("Stream open failed");
            BitmapFactory.decodeStream(in, null, bounds);
        }
        int sample = 1;
        while ((bounds.outWidth / sample) > maxDim * 2 || (bounds.outHeight / sample) > maxDim * 2) {
            sample *= 2;
        }
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap raw;
        try (InputStream in = ctx.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException("Stream open failed");
            raw = BitmapFactory.decodeStream(in, null, opts);
        }
        if (raw == null) return null;
        int w = raw.getWidth();
        int h = raw.getHeight();
        if (w <= maxDim && h <= maxDim) return raw;
        float sc = maxDim / (float) Math.max(w, h);
        Bitmap scaled = Bitmap.createScaledBitmap(
                raw, Math.max(1, Math.round(w * sc)), Math.max(1, Math.round(h * sc)), true);
        if (scaled != raw) raw.recycle();
        return scaled;
    }

    private static File ensureModelFile(Context ctx) throws IOException {
        File dir = ctx.getApplicationContext().getNoBackupFilesDir();
        File dst = new File(dir, MODEL_FILE);
        if (dst.exists() && dst.length() > 10_000_000L) return dst;
        File tmp = new File(dir, MODEL_FILE + ".tmp");
        try (InputStream in = ctx.getAssets().open(MODEL_ASSET);
             FileOutputStream out = new FileOutputStream(tmp)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
        if (dst.exists()) dst.delete();
        if (!tmp.renameTo(dst)) throw new IOException("Model copy failed");
        return dst;
    }

    private static Bitmap runIsnetAnime(Context ctx, Bitmap src, BatchSession batch) throws Exception {
        int origW = src.getWidth();
        int origH = src.getHeight();

        Bitmap resized = Bitmap.createScaledBitmap(src, MODEL_DIM, MODEL_DIM, true);
        int[] px = new int[MODEL_DIM * MODEL_DIM];
        resized.getPixels(px, 0, MODEL_DIM, 0, 0, MODEL_DIM, MODEL_DIM);
        if (resized != src) resized.recycle();

        int plane = MODEL_DIM * MODEL_DIM;
        FloatBuffer fb = FloatBuffer.allocate(3 * plane);
        float[] arr = fb.array();
        for (int i = 0; i < plane; i++) {
            int c = px[i];
            arr[i] = ((c >> 16) & 0xFF) / 255.0f - 0.5f;
            arr[plane + i] = ((c >> 8) & 0xFF) / 255.0f - 0.5f;
            arr[2 * plane + i] = (c & 0xFF) / 255.0f - 0.5f;
        }
        px = null;

        float[] maskArr;
        OrtEnvironment env = OrtEnvironment.getEnvironment();
        OrtSession session = batch.getOrCreate(ctx);
        try (OnnxTensor inputTensor = OnnxTensor.createTensor(env, fb, new long[]{1, 3, MODEL_DIM, MODEL_DIM});
             OrtSession.Result res = session.run(Collections.singletonMap("img", inputTensor))) {
            OnnxTensor outTensor = (OnnxTensor) res.get(0);
            FloatBuffer outBuf = outTensor.getFloatBuffer();
            maskArr = new float[plane];
            outBuf.get(maskArr);
        }

        float minV = Float.POSITIVE_INFINITY;
        float maxV = Float.NEGATIVE_INFINITY;
        for (float v : maskArr) {
            if (v < minV) minV = v;
            if (v > maxV) maxV = v;
        }
        float invRange = 1.0f / Math.max(1e-6f, maxV - minV);
        int[] maskPx = new int[plane];
        for (int i = 0; i < plane; i++) {
            float norm = (maskArr[i] - minV) * invRange;
            if (norm < 0.04f) norm = 0f;
            else if (norm > 0.96f) norm = 1f;
            int a = Math.round(norm * 255.0f);
            maskPx[i] = (a << 24) | 0x00FFFFFF;
        }
        maskArr = null;

        Bitmap mask1024 = Bitmap.createBitmap(maskPx, MODEL_DIM, MODEL_DIM, Bitmap.Config.ARGB_8888);
        maskPx = null;
        Bitmap maskOrig = Bitmap.createScaledBitmap(mask1024, origW, origH, true);
        if (maskOrig != mask1024) mask1024.recycle();

        int total = origW * origH;
        int[] srcPx = new int[total];
        int[] mPx = new int[total];
        src.getPixels(srcPx, 0, origW, 0, 0, origW, origH);
        maskOrig.getPixels(mPx, 0, origW, 0, 0, origW, origH);
        maskOrig.recycle();

        for (int i = 0; i < total; i++) {
            int origA = (srcPx[i] >>> 24) & 0xFF;
            int maskA = (mPx[i] >>> 24) & 0xFF;
            int finalA = (origA * maskA) / 255;
            srcPx[i] = (finalA << 24) | (srcPx[i] & 0x00FFFFFF);
        }
        mPx = null;

        Bitmap masked = Bitmap.createBitmap(srcPx, origW, origH, Bitmap.Config.ARGB_8888);
        srcPx = null;
        Bitmap cropped = tightCropAlpha(masked);
        if (cropped != masked) masked.recycle();
        Log.i(TAG, "Cutout complete: " + origW + "x" + origH + " -> " + cropped.getWidth() + "x" + cropped.getHeight());
        return cropped;
    }

    private static Bitmap tightCropAlpha(Bitmap bmp) {
        int w = bmp.getWidth();
        int h = bmp.getHeight();
        int[] px = new int[w * h];
        bmp.getPixels(px, 0, w, 0, 0, w, h);
        int minX = w, minY = h, maxX = -1, maxY = -1;
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                int a = (px[row + x] >>> 24) & 0xFF;
                if (a > 14) {
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                }
            }
        }
        if (maxX < minX || maxY < minY) return bmp;
        int pad = 6;
        minX = Math.max(0, minX - pad);
        minY = Math.max(0, minY - pad);
        maxX = Math.min(w - 1, maxX + pad);
        maxY = Math.min(h - 1, maxY + pad);
        int cw = maxX - minX + 1;
        int ch = maxY - minY + 1;
        if (cw == w && ch == h) return bmp;
        return Bitmap.createBitmap(bmp, minX, minY, cw, ch);
    }
}
