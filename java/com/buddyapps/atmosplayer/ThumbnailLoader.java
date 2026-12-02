package com.buddyapps.atmosplayer;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.LruCache;
import android.util.Size;
import android.widget.ImageView;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Loads and caches video thumbnails and music album artwork asynchronously.
 */
public class ThumbnailLoader {
    private static final int MAX_CACHE_KB = Math.max(16 * 1024,
            Math.min(36 * 1024, (int) (Runtime.getRuntime().maxMemory() / 1024L / 8L)));
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(MAX_CACHE_KB) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value.getByteCount() / 1024;
        }
    };
    private static final Set<String> NO_ART = Collections.synchronizedSet(new HashSet<String>());
    private static final ThreadPoolExecutor EXECUTOR = new ThreadPoolExecutor(
            3, 3, 10L, TimeUnit.SECONDS, new LinkedBlockingQueue<Runnable>());
    static {
        EXECUTOR.allowCoreThreadTimeOut(true);
    }
    private static volatile boolean paused = false;
    private static volatile boolean flinging = false;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    public static void setPaused(boolean p) {
        paused = p;
    }

    public static void setFlinging(boolean f) {
        flinging = f;
    }

    public static void load(final Context context, final VideoItem item, final ImageView target) {
        loadInternal(context, item, target, null, false);
    }

    public static void loadFullArt(final Context context, final VideoItem item, final ImageView target) {
        loadInternal(context, item, target, null, true);
    }

    public static void loadFullArt(
            final Context context,
            final VideoItem item,
            final ImageView target,
            final ImageView secondaryTarget) {
        loadInternal(context, item, target, secondaryTarget, true);
    }

    private static void loadInternal(
            final Context context,
            final VideoItem item,
            final ImageView target,
            final ImageView secondaryTarget,
            final boolean fullRes) {
        final String key = (fullRes ? "full:" : "") + item.uriString;
        target.setTag(key);
        if (secondaryTarget != null) secondaryTarget.setTag(key);
        Bitmap cached = CACHE.get(key);
        if (cached != null && !cached.isRecycled()) {
            target.setImageBitmap(cached);
            if (secondaryTarget != null) secondaryTarget.setImageBitmap(cached);
            return;
        }
        if (fullRes) {
            // Show fast list thumbnail immediately while full-res loads if available
            Bitmap small = CACHE.get(item.uriString);
            if (small != null && !small.isRecycled()) {
                target.setImageBitmap(small);
                if (secondaryTarget != null) secondaryTarget.setImageBitmap(small);
            } else {
                target.setImageDrawable(null);
                if (secondaryTarget != null) secondaryTarget.setImageDrawable(null);
            }
        } else {
            target.setImageDrawable(null);
            if (secondaryTarget != null) secondaryTarget.setImageDrawable(null);
        }
        if ((!fullRes && (paused || flinging)) || NO_ART.contains(key)) return;

        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                if ((!fullRes && (paused || flinging)) || !key.equals(target.getTag())) return;
                Bitmap bmp = item.isAudio
                        ? fetchAlbumArt(context.getApplicationContext(), item, fullRes ? 1080 : 240)
                        : fetchVideoBitmap(context.getApplicationContext(), item);
                if (bmp != null) {
                    CACHE.put(key, bmp);
                    final Bitmap finalBmp = bmp;
                    MAIN.post(new Runnable() {
                        @Override
                        public void run() {
                            if (key.equals(target.getTag())) {
                                target.setImageBitmap(finalBmp);
                            }
                            if (secondaryTarget != null && key.equals(secondaryTarget.getTag())) {
                                secondaryTarget.setImageBitmap(finalBmp);
                            }
                        }
                    });
                } else if (!fullRes) {
                    if (NO_ART.size() > 500) NO_ART.clear();
                    NO_ART.add(key);
                }
            }
        });
    }

    private static Bitmap fetchAlbumArt(Context context, VideoItem item, int targetDim) {
        ContentResolver cr = context.getContentResolver();
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            mmr.setDataSource(context, item.getUri());
            byte[] pic = mmr.getEmbeddedPicture();
            if (pic != null && pic.length > 0) {
                if (targetDim <= 300) {
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inSampleSize = 2;
                    Bitmap b = BitmapFactory.decodeByteArray(pic, 0, pic.length, o);
                    if (b != null) return b;
                }
                Bitmap b = BitmapFactory.decodeByteArray(pic, 0, pic.length);
                if (b != null) return b;
            }
        } catch (Exception ignored) {
        } finally {
            try { mmr.release(); } catch (Exception ignored) {}
        }

        if (Build.VERSION.SDK_INT >= 29) {
            try {
                Bitmap b = cr.loadThumbnail(item.getUri(), new Size(targetDim, targetDim), null);
                if (b != null) return b;
            } catch (Exception ignored) {}
        }

        long albumId = item.albumId;
        if (albumId <= 0) {
            Cursor c = null;
            try {
                c = cr.query(item.getUri(), new String[]{MediaStore.Audio.Media.ALBUM_ID}, null, null, null);
                if (c != null && c.moveToFirst()) {
                    albumId = c.getLong(0);
                }
            } catch (Exception ignored) {
            } finally {
                if (c != null) c.close();
            }
        }

        if (albumId > 0) {
            Uri albumArtUri = ContentUris.withAppendedId(
                    Uri.parse("content://media/external/audio/albumart"), albumId);
            if (Build.VERSION.SDK_INT >= 29) {
                try {
                    Bitmap b = cr.loadThumbnail(albumArtUri, new Size(targetDim, targetDim), null);
                    if (b != null) return b;
                } catch (Exception ignored) {}
            }
            try {
                java.io.InputStream is = cr.openInputStream(albumArtUri);
                if (is != null) {
                    Bitmap b = BitmapFactory.decodeStream(is);
                    is.close();
                    if (b != null) return b;
                }
            } catch (Exception ignored) {}
        }
        return null;
    }

    @SuppressWarnings("deprecation")
    private static Bitmap fetchVideoBitmap(Context context, VideoItem item) {
        Uri uri = item.getUri();
        boolean isFileUri = "file".equalsIgnoreCase(uri.getScheme());
        ContentResolver cr = context.getContentResolver();
        if (!isFileUri && Build.VERSION.SDK_INT >= 29) {
            try {
                Bitmap b = cr.loadThumbnail(uri, new Size(360, 220), null);
                if (b != null) return b;
            } catch (Exception ignored) {}
        }
        try {
            if (!isFileUri && item.id > 0) {
                Bitmap b = MediaStore.Video.Thumbnails.getThumbnail(
                        cr, item.id, MediaStore.Video.Thumbnails.MINI_KIND, null);
                if (b != null) return b;
            }
        } catch (Exception ignored) {}
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            if (isFileUri && item.path != null && !item.path.isEmpty()) {
                mmr.setDataSource(item.path);
            } else {
                mmr.setDataSource(context, uri);
            }
            return mmr.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
        } catch (Exception ignored) {
            return null;
        } finally {
            try { mmr.release(); } catch (Exception ignored) {}
        }
    }
}
