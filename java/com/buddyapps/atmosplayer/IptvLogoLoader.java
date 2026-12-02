package com.buddyapps.atmosplayer;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Lightweight asynchronous channel logo loader with memory LruCache, disk cache,
 * safe downsampling, and clean 2-letter monogram fallback matching prism-tv styling.
 */
public final class IptvLogoLoader {

    private static final int MAX_DIM_PX = 180;
    private static final LruCache<String, Bitmap> MEM_CACHE = new LruCache<String, Bitmap>(160);
    private static final ExecutorService POOL = Executors.newFixedThreadPool(4);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static final int[] MONO_COLORS = {
            Color.parseColor("#1D4ED8"), Color.parseColor("#7C3AED"),
            Color.parseColor("#0F766E"), Color.parseColor("#B45309"),
            Color.parseColor("#BE123C"), Color.parseColor("#0369A1")
    };

    private IptvLogoLoader() {}

    public static void loadLogo(Context ctx, String channelName, String logoUrl,
                                final ImageView iv, final TextView monoTv) {
        final String cleanUrl = logoUrl != null ? logoUrl.trim() : "";
        iv.setTag(cleanUrl);
        monoTv.setText(buildMonogram(channelName));
        int idx = Math.abs((channelName != null ? channelName : "").hashCode()) % MONO_COLORS.length;
        monoTv.setTextColor(MONO_COLORS[idx]);

        if (cleanUrl.isEmpty() || !cleanUrl.startsWith("http")) {
            iv.setImageDrawable(null);
            iv.setVisibility(View.GONE);
            monoTv.setVisibility(View.VISIBLE);
            return;
        }

        Bitmap mem = MEM_CACHE.get(cleanUrl);
        if (mem != null && !mem.isRecycled()) {
            iv.setImageBitmap(mem);
            iv.setVisibility(View.VISIBLE);
            monoTv.setVisibility(View.GONE);
            return;
        }

        iv.setImageDrawable(null);
        iv.setVisibility(View.GONE);
        monoTv.setVisibility(View.VISIBLE);

        final Context appCtx = ctx.getApplicationContext();
        POOL.execute(new Runnable() {
            @Override
            public void run() {
                final Bitmap bmp = fetchOrLoadCachedBitmap(appCtx, cleanUrl);
                if (bmp != null) {
                    MEM_CACHE.put(cleanUrl, bmp);
                }
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        Object curTag = iv.getTag();
                        if (!(curTag instanceof String) || !cleanUrl.equals(curTag)) return;
                        if (bmp != null && !bmp.isRecycled()) {
                            iv.setImageBitmap(bmp);
                            iv.setVisibility(View.VISIBLE);
                            monoTv.setVisibility(View.GONE);
                        }
                    }
                });
            }
        });
    }

    private static String buildMonogram(String name) {
        if (name == null || name.trim().isEmpty()) return "TV";
        String clean = name.replaceAll("\\([^)]*\\)", "").trim();
        String[] parts = clean.split("\\s+");
        if (parts.length >= 2) {
            String a = parts[0].replaceAll("[^a-zA-Z0-9]", "");
            String b = parts[1].replaceAll("[^a-zA-Z0-9]", "");
            if (!a.isEmpty() && !b.isEmpty()) {
                return ("" + a.charAt(0) + b.charAt(0)).toUpperCase(Locale.US);
            }
        }
        String alnum = clean.replaceAll("[^a-zA-Z0-9]", "");
        if (alnum.length() >= 2) return alnum.substring(0, 2).toUpperCase(Locale.US);
        if (alnum.length() == 1) return alnum.toUpperCase(Locale.US);
        return "TV";
    }

    private static Bitmap fetchOrLoadCachedBitmap(Context ctx, String urlStr) {
        File dir = new File(ctx.getCacheDir(), "iptv_logos");
        if (!dir.exists()) dir.mkdirs();
        File diskFile = new File(dir, "logo_" + Integer.toHexString(urlStr.hashCode()) + ".img");
        if (diskFile.exists() && diskFile.length() > 64) {
            Bitmap b = decodeBoundedFile(diskFile.getAbsolutePath());
            if (b != null) return b;
        }
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setInstanceFollowRedirects(true);
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(8000);
            conn.setRequestProperty("User-Agent", IptvStore.DEFAULT_STREAM_UA);
            if (conn.getResponseCode() < 200 || conn.getResponseCode() >= 300) return null;

            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            int total = 0;
            InputStream in = conn.getInputStream();
            while ((n = in.read(buf)) > 0) {
                bos.write(buf, 0, n);
                total += n;
                if (total > 2 * 1024 * 1024) return null; // safety cap 2MB per logo
            }
            byte[] bytes = bos.toByteArray();
            Bitmap bmp = decodeBoundedBytes(bytes);
            if (bmp != null) {
                try (FileOutputStream fos = new FileOutputStream(diskFile)) {
                    fos.write(bytes);
                } catch (Throwable ignored) {}
            }
            return bmp;
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (conn != null) try { conn.disconnect(); } catch (Throwable ignored) {}
        }
    }

    private static Bitmap decodeBoundedFile(String path) {
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, opts);
            opts.inSampleSize = calcSample(opts.outWidth, opts.outHeight);
            opts.inJustDecodeBounds = false;
            return BitmapFactory.decodeFile(path, opts);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Bitmap decodeBoundedBytes(byte[] bytes) {
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
            opts.inSampleSize = calcSample(opts.outWidth, opts.outHeight);
            opts.inJustDecodeBounds = false;
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static int calcSample(int w, int h) {
        int sample = 1;
        while ((w / sample) > MAX_DIM_PX || (h / sample) > MAX_DIM_PX) {
            sample *= 2;
        }
        return sample;
    }
}
