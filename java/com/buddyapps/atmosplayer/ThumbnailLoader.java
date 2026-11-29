package com.buddyapps.atmosplayer;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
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
        final String key = item.uriString;
        target.setTag(key);
        Bitmap cached = CACHE.get(key);
        if (cached != null && !cached.isRecycled()) {
            target.setImageBitmap(cached);
            return;
        }
        target.setImageDrawable(null);
        if (paused || flinging || NO_ART.contains(key)) return;

        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                if (paused || flinging || !key.equals(target.getTag())) return;
                Bitmap bmp = item.isAudio
                        ? fetchAlbumArt(context.getApplicationContext(), item)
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
                        }
                    });
                } else {
                    if (NO_ART.size() > 500) NO_ART.clear();
                    NO_ART.add(key);
                }
            }
        });
    }

    private static Bitmap fetchAlbumArt(Context context, VideoItem item) {
        ContentResolver cr = context.getContentResolver();
        if (item.albumId > 0) {
            Uri albumArtUri = ContentUris.withAppendedId(
                    Uri.parse("content://media/external/audio/albumart"), item.albumId);
            if (Build.VERSION.SDK_INT >= 29) {
                try {
                    return cr.loadThumbnail(albumArtUri, new Size(240, 240), null);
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
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            mmr.setDataSource(context, item.getUri());
            byte[] pic = mmr.getEmbeddedPicture();
            if (pic != null && pic.length > 0) {
                return BitmapFactory.decodeByteArray(pic, 0, pic.length);
            }
        } catch (Exception ignored) {
        } finally {
            try { mmr.release(); } catch (Exception ignored) {}
        }
        return null;
    }

    @SuppressWarnings("deprecation")
    private static Bitmap fetchVideoBitmap(Context context, VideoItem item) {
        ContentResolver cr = context.getContentResolver();
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                return cr.loadThumbnail(item.getUri(), new Size(360, 220), null);
            } catch (Exception ignored) {}
        }
        try {
            if (item.id > 0) {
                Bitmap b = MediaStore.Video.Thumbnails.getThumbnail(
                        cr, item.id, MediaStore.Video.Thumbnails.MINI_KIND, null);
                if (b != null) return b;
            }
        } catch (Exception ignored) {}
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            mmr.setDataSource(context, item.getUri());
            return mmr.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
        } catch (Exception ignored) {
            return null;
        } finally {
            try { mmr.release(); } catch (Exception ignored) {}
        }
    }
}
