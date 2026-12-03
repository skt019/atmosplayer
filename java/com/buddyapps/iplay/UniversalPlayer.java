package com.buddyapps.iplay;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.PowerManager;
import android.view.Surface;
import org.videolan.libvlc.LibVLC;
import org.videolan.libvlc.Media;
import org.videolan.libvlc.interfaces.IMedia;
import org.videolan.libvlc.interfaces.IVLCVout;
import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Dual-engine Universal Media Player:
 *  - Uses hardware Android MediaPlayer for standard Android-supported streams (direct AudioSession DSP + Pitch).
 *  - Automatically uses or seamlessly falls back to bundled LibVLC (FFmpeg) for MKV, AVI, FLV, WMV,
 *    MOV, TS, M2TS, VOB, MPG, RMVB, DivX, AC3, E-AC3, DTS, TrueHD, ALAC, APE, WMA, WV, DSF, AIFF, etc.
 */
public class UniversalPlayer {

    public interface Callbacks {
        void onPrepared(UniversalPlayer p);
        void onVideoSizeChanged(UniversalPlayer p, int width, int height);
        void onCompletion(UniversalPlayer p);
        void onError(UniversalPlayer p, String message);
    }

    public static final class StreamVariant {
        public final String label;
        public final int height;
        public final int bandwidth;
        public final String url;

        public StreamVariant(String label, int height, int bandwidth, String url) {
            this.label = label;
            this.height = height;
            this.bandwidth = bandwidth;
            this.url = url;
        }
    }

    public interface VariantCallback {
        void onVariantsLoaded(List<StreamVariant> variants);
    }

    public static final class TrackOption {
        public final int id;
        public final String label;
        public final String language;
        public final boolean selected;

        public TrackOption(int id, String label, String language, boolean selected) {
            this.id = id;
            this.label = label;
            this.language = language;
            this.selected = selected;
        }
    }

    private static final Set<String> FORCE_VLC_EXTS = new HashSet<>(Arrays.asList(
            ".avi", ".flv", ".f4v", ".wmv", ".asf", ".vob", ".mpg", ".mpeg",
            ".mpe", ".mpv", ".m2v", ".m2ts", ".mts", ".m2t", ".rmvb", ".rm",
            ".divx", ".xvid", ".ogv", ".mxf", ".dat", ".264", ".265", ".hevc",
            ".ivf", ".wtv", ".vro", ".wma", ".ac3", ".eac3", ".dts", ".truehd",
            ".thd", ".mlp", ".ape", ".wv", ".wvc", ".alac", ".aiff", ".aif",
            ".aifc", ".dsf", ".dff", ".mpc", ".spx", ".mka", ".mp2", ".mp1",
            ".caf", ".ra"
    ));

    private static final Set<String> PROBE_VLC_EXTS = new HashSet<>(Arrays.asList(
            ".mkv", ".mov", ".ts", ".mp4", ".m4v", ".webm"
    ));

    private static volatile LibVLC sharedLibVlc;
    private static volatile boolean vlcInitTried = false;
    /** Sequential off-UI executor so native LibVLC stop/release never ANRs or races the UI thread. */
    private static final ExecutorService CLEANUP_EXEC = Executors.newSingleThreadExecutor();

    public static synchronized boolean isVlcAvailable(Context ctx) {
        return getSharedLibVlc(ctx) != null;
    }

    private static synchronized LibVLC getSharedLibVlc(Context ctx) {
        if (sharedLibVlc != null) return sharedLibVlc;
        if (vlcInitTried) return null;
        vlcInitTried = true;
        try {
            ArrayList<String> opts = new ArrayList<>();
            opts.add("--aout=android_audiotrack");
            opts.add("--audio-time-stretch");
            opts.add("--no-stats");
            opts.add("--file-caching=450");
            opts.add("--network-caching=900");
            opts.add("--live-caching=850");
            opts.add("--http-user-agent=" + IptvStore.DEFAULT_STREAM_UA);
            sharedLibVlc = new LibVLC(ctx.getApplicationContext(), opts);
            sharedLibVlc.setUserAgent("Mozilla/5.0", IptvStore.DEFAULT_STREAM_UA);
        } catch (Throwable ignored) {
            sharedLibVlc = null;
        }
        return sharedLibVlc;
    }

    private final Context appCtx;
    private final boolean audioOnly;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Callbacks callbacks;

    private MediaPlayer sysMp;
    private org.videolan.libvlc.MediaPlayer vlcMp;
    private ParcelFileDescriptor vlcPfd;
    private AssetFileDescriptor vlcAfd;

    private Surface boundSurface;
    private int surfaceW = 0;
    private int surfaceH = 0;

    private String currentUriStr = "";
    private String masterUriStr = "";
    private String streamUserAgent = "";
    private String streamReferrer = "";
    private boolean usingVlc = false;
    private boolean fallbackTried = false;
    private boolean vlcSwTried = false;
    private boolean sysHttpTried = false;
    private int preferredQualityHeight = 0; // 0 = Auto
    private boolean prepared = false;
    private boolean released = false;
    private boolean keepWakeLock = false;
    private PowerManager.WakeLock wakeLock;
    private final Runnable vlcStallWatchdog = new Runnable() {
        @Override public void run() {
            if (!released && !prepared && usingVlc && isHttpStream(currentUriStr)) {
                handleStreamStageFailure("Stream timed out or offline");
            }
        }
    };
    private final Runnable sysStallWatchdog = new Runnable() {
        @Override public void run() {
            if (!released && !prepared && !usingVlc && isHttpStream(currentUriStr)) {
                if (!fallbackTried && isVlcAvailable(appCtx)) {
                    fallbackToVlc();
                } else {
                    handleStreamStageFailure("Stream timed out or offline");
                }
            }
        }
    };

    private int cachedVideoW = 0;
    private int cachedVideoH = 0;
    public static final int DECODER_AUTO = 0;
    public static final int DECODER_HW = 1;
    public static final int DECODER_SW = 2;

    private int cachedDuration = 0;
    private float currentSpeed = 1.0f;
    private float currentPitch = 1.0f;
    private float appliedSpeed = 1.0f;
    private float appliedPitch = 1.0f;
    private int decoderMode = DECODER_AUTO;
    private int pendingResumeMs = 0;
    private Uri pendingSubUri = null;
    private long subtitleDelayMs = 0L;
    private long audioDelayMs = 0L;
    private int softwareVolumePct = 100;

    public UniversalPlayer(Context ctx, boolean audioOnly) {
        this.appCtx = ctx.getApplicationContext();
        this.audioOnly = audioOnly;
    }

    public void setCallbacks(Callbacks cb) {
        this.callbacks = cb;
    }

    public void setWakeLockEnabled(boolean enabled) {
        this.keepWakeLock = enabled;
        if (!enabled) releaseWakeLock();
    }

    public boolean isUsingVlc() {
        return usingVlc;
    }

    public int getDecoderMode() {
        return decoderMode;
    }

    public String getShortEngineBadge() {
        if (usingVlc) {
            return decoderMode == DECODER_SW ? "SW" : "HW+";
        }
        return "HW";
    }

    public String getEngineLabel() {
        if (usingVlc) {
            return decoderMode == DECODER_SW ? "Universal LibVLC SW" : "Universal LibVLC HW+";
        }
        return "Android HW MediaPlayer";
    }

    public void switchDecoderMode(int mode) {
        this.decoderMode = Math.max(DECODER_AUTO, Math.min(DECODER_SW, mode));
        if (currentUriStr == null || currentUriStr.isEmpty() || released) return;
        int curPos = getCurrentPosition();
        this.pendingResumeMs = curPos;
        if (this.decoderMode == DECODER_HW && !shouldStartWithVlc(currentUriStr) && pendingSubUri == null) {
            startSystem(currentUriStr);
        } else if (isVlcAvailable(appCtx)) {
            startVlc(currentUriStr);
        } else {
            startSystem(currentUriStr);
        }
    }

    public boolean isPrepared() {
        return prepared && !released;
    }

    public int getAudioSessionId() {
        if (!usingVlc && prepared && sysMp != null) {
            try { return sysMp.getAudioSessionId(); } catch (Throwable ignored) {}
        }
        return 0;
    }

    public void setSurface(Surface surface) {
        this.boundSurface = surface;
        if (released || audioOnly) return;
        if (!usingVlc && sysMp != null) {
            try { sysMp.setSurface(surface); } catch (Throwable ignored) {}
        } else if (usingVlc && vlcMp != null) {
            try {
                IVLCVout vout = vlcMp.getVLCVout();
                if (surface == null) {
                    if (vout.areViewsAttached()) vout.detachViews();
                } else {
                    if (vout.areViewsAttached()) vout.detachViews();
                    vout.setVideoSurface(surface, null);
                    if (surfaceW > 0 && surfaceH > 0) vout.setWindowSize(surfaceW, surfaceH);
                    vout.attachViews(vlcLayoutListener);
                }
            } catch (Throwable ignored) {}
        }
    }

    public void setSurfaceContainerSize(int w, int h) {
        this.surfaceW = Math.max(0, w);
        this.surfaceH = Math.max(0, h);
        if (usingVlc && vlcMp != null && surfaceW > 0 && surfaceH > 0) {
            try {
                IVLCVout vout = vlcMp.getVLCVout();
                if (vout.areViewsAttached()) {
                    vout.setWindowSize(surfaceW, surfaceH);
                }
            } catch (Throwable ignored) {}
        }
    }

    /** Stretch LibVLC video output cleanly to target container aspect (no black bars, no cropping). */
    public void setDisplayAspectMode(boolean stretchOrFixedRatio, int outW, int outH) {
        if (usingVlc && vlcMp != null && !released) {
            try {
                vlcMp.setScale(0f);
                if (stretchOrFixedRatio && outW > 0 && outH > 0) {
                    vlcMp.setAspectRatio(outW + ":" + outH);
                } else {
                    vlcMp.setAspectRatio(null);
                }
            } catch (Throwable ignored) {}
        }
    }

    public void openAndPrepareAsync(String uriStr) {
        released = false;
        prepared = false;
        fallbackTried = false;
        vlcSwTried = false;
        sysHttpTried = false;
        preferredQualityHeight = 0;
        pendingResumeMs = 0;
        pendingSubUri = null;
        subtitleDelayMs = 0L;
        audioDelayMs = 0L;
        currentUriStr = uriStr != null ? uriStr : "";
        masterUriStr = currentUriStr;
        String[] hdrs = QueueTransfer.getStreamHeaders(currentUriStr);
        streamUserAgent = (hdrs != null && hdrs.length > 0 && hdrs[0] != null && !hdrs[0].isEmpty())
                ? hdrs[0] : (isHttpStream(currentUriStr) ? IptvStore.DEFAULT_STREAM_UA : "");
        streamReferrer = (hdrs != null && hdrs.length > 1 && hdrs[1] != null) ? hdrs[1] : "";
        cachedVideoW = 0;
        cachedVideoH = 0;
        cachedDuration = 0;

        boolean useVlc = !isHttpStream(currentUriStr)
                ? (isVlcAvailable(appCtx) && (decoderMode == DECODER_SW || shouldStartWithVlc(currentUriStr)))
                : (shouldUseVlcFirstForHttpStream(currentUriStr) && isVlcAvailable(appCtx));
        if (useVlc) {
            startVlc(currentUriStr);
        } else {
            if (isHttpStream(currentUriStr)) sysHttpTried = true;
            startSystem(currentUriStr);
        }
    }

    private boolean shouldUseVlcFirstForHttpStream(String uriStr) {
        if (decoderMode == DECODER_SW) return true;
        if (uriStr == null) return false;
        String lo = uriStr.toLowerCase(Locale.US);
        // Raw transport/legacy containers & non-HTTP schemas need LibVLC first
        if (lo.startsWith("rtsp://") || lo.startsWith("rtmp://") || lo.startsWith("udp://")) return true;
        if (lo.endsWith(".ts") || lo.endsWith(".flv") || lo.endsWith(".mkv") || lo.endsWith(".avi")) return true;
        // For HLS (.m3u8) & IPTV streams, Android native HW MediaPlayer starts in <1s vs 2.5s+ VLC prebuffer!
        return false;
    }

    public static boolean isHttpStream(String uri) {
        if (uri == null) return false;
        return uri.startsWith("http://") || uri.startsWith("https://")
                || uri.startsWith("rtsp://") || uri.startsWith("rtmp://");
    }

    public String getMasterUriStr() { return masterUriStr; }
    public int getPreferredQualityHeight() { return preferredQualityHeight; }

    public void switchStreamQuality(int height, String variantUrl) {
        this.preferredQualityHeight = Math.max(0, height);
        String target = (variantUrl != null && !variantUrl.isEmpty()) ? variantUrl : masterUriStr;
        if (target == null || target.isEmpty() || released) return;
        this.currentUriStr = target;
        this.vlcSwTried = false;
        this.sysHttpTried = false;
        this.fallbackTried = false;
        int pos = getCurrentPosition();
        // Keep seek position for VOD, jump to live head for HLS .m3u8 streams
        this.pendingResumeMs = (target.toLowerCase(Locale.US).contains(".m3u8")) ? 0 : pos;
        boolean preferSystem = (decoderMode != DECODER_SW) && !shouldUseVlcFirstForHttpStream(target);
        if (preferSystem) {
            sysHttpTried = true;
            startSystem(target);
        } else if (isVlcAvailable(appCtx)) {
            startVlc(target);
        } else {
            sysHttpTried = true;
            startSystem(target);
        }
    }

    public void fetchHlsVariantsAsync(final VariantCallback cb) {
        if (cb == null || !isHttpStream(masterUriStr)) return;
        new Thread(new Runnable() {
            @Override public void run() {
                final List<StreamVariant> variants = parseHlsMasterVariantsSync(
                        masterUriStr, streamUserAgent, streamReferrer);
                mainHandler.post(new Runnable() {
                    @Override public void run() {
                        if (!released) cb.onVariantsLoaded(variants);
                    }
                });
            }
        }).start();
    }

    private static final Pattern RES_PAT = Pattern.compile("RESOLUTION=\\s*(\\d+)x(\\d+)");
    private static final Pattern BW_PAT = Pattern.compile("BANDWIDTH=\\s*(\\d+)");

    private static List<StreamVariant> parseHlsMasterVariantsSync(String masterUrl, String ua, String ref) {
        List<StreamVariant> result = new ArrayList<>();
        result.add(new StreamVariant("Auto (Recommended)", 0, 0, masterUrl));
        try {
            String current = masterUrl;
            String body = null;
            for (int hop = 0; hop < 4; hop++) {
                HttpURLConnection conn = (HttpURLConnection) new URL(current).openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(4500);
                conn.setReadTimeout(4500);
                conn.setRequestProperty("User-Agent", (ua != null && !ua.isEmpty()) ? ua : IptvStore.DEFAULT_STREAM_UA);
                if (ref != null && !ref.isEmpty()) conn.setRequestProperty("Referer", ref);
                int code = conn.getResponseCode();
                if (code == 301 || code == 302 || code == 307 || code == 308) {
                    String loc = conn.getHeaderField("Location");
                    conn.disconnect();
                    if (loc == null || loc.isEmpty()) break;
                    current = new URL(new URL(current), loc).toString();
                    continue;
                }
                if (code >= 200 && code < 300) {
                    StringBuilder sb = new StringBuilder();
                    try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"))) {
                        String ln;
                        int count = 0;
                        while ((ln = br.readLine()) != null && count < 200) {
                            sb.append(ln).append('\n');
                            count++;
                        }
                    }
                    body = sb.toString();
                }
                conn.disconnect();
                break;
            }
            if (body == null || !body.contains("#EXT-X-STREAM-INF")) return result;

            URL baseUrl = new URL(current);
            String[] lines = body.split("[\\r\\n]+");
            LinkedHashMap<Integer, StreamVariant> byTier = new LinkedHashMap<>();
            int pendingH = 0;
            int pendingBw = 0;
            boolean expectUrl = false;
            for (String raw : lines) {
                String ln = raw.trim();
                if (ln.isEmpty()) continue;
                if (ln.startsWith("#EXT-X-STREAM-INF")) {
                    pendingH = 0;
                    pendingBw = 0;
                    Matcher rm = RES_PAT.matcher(ln);
                    if (rm.find()) {
                        try { pendingH = Integer.parseInt(rm.group(2)); } catch (Throwable ignored) {}
                    }
                    Matcher bm = BW_PAT.matcher(ln);
                    if (bm.find()) {
                        try { pendingBw = Integer.parseInt(bm.group(1)); } catch (Throwable ignored) {}
                    }
                    expectUrl = true;
                } else if (!ln.startsWith("#") && expectUrl) {
                    expectUrl = false;
                    if (pendingH > 0) {
                        int bucket = bucketHeight(pendingH);
                        String abs = new URL(baseUrl, ln).toString();
                        String lbl = bucket >= 1080 ? "1080p Full HD"
                                : (bucket >= 720 ? "720p HD"
                                : (bucket >= 480 ? "480p SD"
                                : (bucket >= 360 ? "360p"
                                : (bucket >= 240 ? "240p Data Saver" : bucket + "p"))));
                        if (!byTier.containsKey(bucket)) {
                            byTier.put(bucket, new StreamVariant(lbl, bucket, pendingBw, abs));
                        }
                    }
                }
            }
            List<StreamVariant> parsed = new ArrayList<>(byTier.values());
            Collections.sort(parsed, new Comparator<StreamVariant>() {
                @Override public int compare(StreamVariant a, StreamVariant b) {
                    return Integer.compare(b.height, a.height);
                }
            });
            result.addAll(parsed);
        } catch (Throwable ignored) {}
        return result;
    }

    private static int bucketHeight(int h) {
        if (h >= 1000) return 1080;
        if (h >= 680) return 720;
        if (h >= 450) return 480;
        if (h >= 320) return 360;
        if (h >= 210) return 240;
        return 180;
    }

    private boolean shouldStartWithVlc(String uriStr) {
        if (uriStr == null || uriStr.isEmpty()) return false;
        if (uriStr.startsWith("http://") || uriStr.startsWith("https://")
                || uriStr.startsWith("rtsp://") || uriStr.startsWith("rtmp://")
                || uriStr.startsWith("udp://")) {
            return true;
        }
        String ext = MediaRepository.getExtensionLower(uriStr);
        if (ext.isEmpty()) {
            String probed = queryDisplayNameExt(uriStr);
            if (!probed.isEmpty()) ext = probed;
        }
        if (FORCE_VLC_EXTS.contains(ext)) return true;
        if (PROBE_VLC_EXTS.contains(ext)) {
            return hasUnsupportedTrackInMediaExtractor(uriStr);
        }
        return false;
    }

    private String queryDisplayNameExt(String uriStr) {
        if (!uriStr.startsWith("content://")) return "";
        android.database.Cursor c = null;
        try {
            c = appCtx.getContentResolver().query(
                    Uri.parse(uriStr),
                    new String[]{android.provider.OpenableColumns.DISPLAY_NAME},
                    null, null, null);
            if (c != null && c.moveToFirst()) {
                return MediaRepository.getExtensionLower(c.getString(0));
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) c.close();
        }
        return "";
    }

    private boolean hasUnsupportedTrackInMediaExtractor(String uriStr) {
        if (uriStr.startsWith(DolbyAudioEngine.ASSET_PREFIX)) return false;
        MediaExtractor mex = new MediaExtractor();
        try {
            mex.setDataSource(appCtx, Uri.parse(uriStr), null);
            int count = mex.getTrackCount();
            if (count == 0) return true;
            for (int i = 0; i < count; i++) {
                MediaFormat fmt = mex.getTrackFormat(i);
                String mime = fmt.getString(MediaFormat.KEY_MIME);
                if (mime == null) continue;
                String m = mime.toLowerCase(Locale.US);
                if (m.contains("ac3") || m.contains("eac3") || m.contains("dts")
                        || m.contains("truehd") || m.contains("mlp") || m.contains("alac")
                        || m.contains("wma") || m.contains("ape") || m.contains("mpeg2")
                        || m.contains("mp4v") || m.contains("divx") || m.contains("xvid")
                        || m.contains("wmv") || m.contains("vc1")) {
                    return true;
                }
            }
            return false;
        } catch (Throwable t) {
            return true;
        } finally {
            try { mex.release(); } catch (Throwable ignored) {}
        }
    }

    private boolean containerHasAudioTrack(String uriStr) {
        if (uriStr.startsWith(DolbyAudioEngine.ASSET_PREFIX)) return true;
        MediaExtractor mex = new MediaExtractor();
        try {
            mex.setDataSource(appCtx, Uri.parse(uriStr), null);
            for (int i = 0; i < mex.getTrackCount(); i++) {
                String mime = mex.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) return true;
            }
        } catch (Throwable ignored) {
        } finally {
            try { mex.release(); } catch (Throwable ignored) {}
        }
        return false;
    }

    private void startSystem(final String uriStr) {
        releaseInternalPlayers();
        usingVlc = false;
        prepared = false;
        appliedSpeed = 1.0f;
        appliedPitch = 1.0f;
        sysMp = new MediaPlayer();
        try {
            if (keepWakeLock) {
                sysMp.setWakeMode(appCtx, PowerManager.PARTIAL_WAKE_LOCK);
            }
            sysMp.setAudioAttributes(DolbyAudioEngine.buildMediaAudioAttributes(audioOnly));
            if (!audioOnly && boundSurface != null) {
                sysMp.setSurface(boundSurface);
            }
            if (isHttpStream(uriStr)) {
                Map<String, String> headers = new HashMap<>();
                headers.put("User-Agent", (streamUserAgent != null && !streamUserAgent.isEmpty())
                        ? streamUserAgent : IptvStore.DEFAULT_STREAM_UA);
                if (streamReferrer != null && !streamReferrer.isEmpty()) {
                    headers.put("Referer", streamReferrer);
                }
                sysMp.setDataSource(appCtx, Uri.parse(uriStr), headers);
            } else {
                DolbyAudioEngine.setMediaDataSource(appCtx, sysMp, uriStr);
            }
            sysMp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override
                public void onPrepared(MediaPlayer mp) {
                    if (released || sysMp != mp) return;
                    mainHandler.removeCallbacks(sysStallWatchdog);
                    // Detect silent AC3/DTS track or blank video codec on Android MediaPlayer & seamlessly switch to LibVLC
                    if (!fallbackTried && isVlcAvailable(appCtx)) {
                        try {
                            if (!audioOnly && !isHttpStream(uriStr)
                                    && mp.getVideoWidth() <= 0
                                    && !MediaRepository.isKnownAudioExtension(uriStr)) {
                                fallbackToVlc();
                                return;
                            }
                            MediaPlayer.TrackInfo[] infos = mp.getTrackInfo();
                            int sysAudioCount = 0;
                            if (infos != null) {
                                for (MediaPlayer.TrackInfo ti : infos) {
                                    if (ti.getTrackType() == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO) {
                                        sysAudioCount++;
                                    }
                                }
                            }
                            if (sysAudioCount == 0 && !audioOnly && containerHasAudioTrack(uriStr)) {
                                fallbackToVlc();
                                return;
                            }
                        } catch (Throwable ignored) {}
                    }
                    prepared = true;
                    cachedDuration = Math.max(0, mp.getDuration());
                    if (!audioOnly) {
                        cachedVideoW = Math.max(0, mp.getVideoWidth());
                        cachedVideoH = Math.max(0, mp.getVideoHeight());
                    }
                    if (callbacks != null) callbacks.onPrepared(UniversalPlayer.this);
                }
            });
            sysMp.setOnVideoSizeChangedListener(new MediaPlayer.OnVideoSizeChangedListener() {
                @Override
                public void onVideoSizeChanged(MediaPlayer mp, int width, int height) {
                    if (released || sysMp != mp || audioOnly) return;
                    if (width > 0 && height > 0) {
                        cachedVideoW = width;
                        cachedVideoH = height;
                        if (callbacks != null) callbacks.onVideoSizeChanged(UniversalPlayer.this, width, height);
                    }
                }
            });
            sysMp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override
                public void onCompletion(MediaPlayer mp) {
                    if (released || sysMp != mp) return;
                    if (callbacks != null) callbacks.onCompletion(UniversalPlayer.this);
                }
            });
            sysMp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override
                public boolean onError(MediaPlayer mp, int what, int extra) {
                    if (released || sysMp != mp) return true;
                    mainHandler.removeCallbacks(sysStallWatchdog);
                    if (!fallbackTried && isVlcAvailable(appCtx)) {
                        fallbackToVlc();
                        return true;
                    }
                    if (callbacks != null) callbacks.onError(UniversalPlayer.this, "Cannot play this media format");
                    return true;
                }
            });
            if (isHttpStream(uriStr)) {
                mainHandler.postDelayed(sysStallWatchdog, 4200L);
            }
            sysMp.prepareAsync();
        } catch (Throwable e) {
            if (!fallbackTried && isVlcAvailable(appCtx)) {
                fallbackToVlc();
            } else if (callbacks != null) {
                callbacks.onError(this, "Error opening file: " + e.getMessage());
            }
        }
    }

    private void fallbackToVlc() {
        fallbackTried = true;
        startVlc(currentUriStr);
    }

    private void startVlc(final String uriStr) {
        releaseInternalPlayers();
        LibVLC vlc = getSharedLibVlc(appCtx);
        if (vlc == null) {
            if (callbacks != null) callbacks.onError(this, "Universal decoder unavailable on this CPU");
            return;
        }
        usingVlc = true;
        prepared = false;
        appliedSpeed = 1.0f;
        appliedPitch = 1.0f;

        try {
            vlcMp = new org.videolan.libvlc.MediaPlayer(vlc);
            mainHandler.removeCallbacks(vlcStallWatchdog);
            try { vlcMp.setAudioOutput("android_audiotrack"); } catch (Throwable ignored) {}
            if (!audioOnly && boundSurface != null) {
                IVLCVout vout = vlcMp.getVLCVout();
                vout.setVideoSurface(boundSurface, null);
                if (surfaceW > 0 && surfaceH > 0) vout.setWindowSize(surfaceW, surfaceH);
                vout.attachViews(vlcLayoutListener);
            }

            Media media = buildVlcMedia(vlc, uriStr);
            if (media == null) {
                if (callbacks != null) callbacks.onError(this, "Cannot open media source");
                return;
            }
            if (isHttpStream(uriStr)) {
                media.addOption(":http-reconnect");
                media.addOption(":network-caching=950");
                media.addOption(":live-caching=900");
                media.addOption(":prefetch-buffer-size=1024");
                String ua = (streamUserAgent != null && !streamUserAgent.isEmpty())
                        ? streamUserAgent : IptvStore.DEFAULT_STREAM_UA;
                media.addOption(":http-user-agent=" + ua);
                if (streamReferrer != null && !streamReferrer.isEmpty()) {
                    media.addOption(":http-referrer=" + streamReferrer);
                }
                if (preferredQualityHeight > 0) {
                    media.addOption(":preferred-resolution=" + preferredQualityHeight);
                }
            }
            if (audioOnly) {
                media.setHWDecoderEnabled(false, false);
                media.addOption(":no-video");
            } else if (decoderMode == DECODER_SW || vlcSwTried) {
                media.setHWDecoderEnabled(false, false);
            } else {
                media.setHWDecoderEnabled(true, false);
            }
            vlcMp.setMedia(media);
            media.release();

            vlcMp.setEventListener(new org.videolan.libvlc.MediaPlayer.EventListener() {
                @Override
                public void onEvent(org.videolan.libvlc.MediaPlayer.Event event) {
                    if (released || vlcMp == null) return;
                    if (event.type == org.videolan.libvlc.MediaPlayer.Event.Playing) {
                        if (!prepared) {
                            mainHandler.post(new Runnable() {
                                @Override public void run() {
                                    if (released || vlcMp == null || prepared) return;
                                    mainHandler.removeCallbacks(vlcStallWatchdog);
                                    prepared = true;
                                    cachedDuration = (int) Math.max(0L, vlcMp.getLength());
                                    if (!audioOnly && cachedVideoW <= 0) {
                                        try {
                                            IMedia.VideoTrack vt = vlcMp.getCurrentVideoTrack();
                                            if (vt != null && vt.width > 0 && vt.height > 0) {
                                                cachedVideoW = vt.width;
                                                cachedVideoH = vt.height;
                                            }
                                        } catch (Throwable ignored) {}
                                    }
                                    if (pendingResumeMs > 1500) {
                                        try { vlcMp.setTime(pendingResumeMs, true); } catch (Throwable ignored) {}
                                        pendingResumeMs = 0;
                                    }
                                    if (pendingSubUri != null) {
                                        try { vlcMp.addSlave(IMedia.Slave.Type.Subtitle, pendingSubUri, true); } catch (Throwable ignored) {}
                                        pendingSubUri = null;
                                    }
                                    if (subtitleDelayMs != 0) {
                                        try { vlcMp.setSpuDelay(subtitleDelayMs * 1000L); } catch (Throwable ignored) {}
                                    }
                                    if (audioDelayMs != 0) {
                                        try { vlcMp.setAudioDelay(audioDelayMs * 1000L); } catch (Throwable ignored) {}
                                    }
                                    if (softwareVolumePct > 100) {
                                        try { vlcMp.setVolume(softwareVolumePct); } catch (Throwable ignored) {}
                                    }
                                    if (keepWakeLock) acquireWakeLock();
                                    if (callbacks != null) callbacks.onPrepared(UniversalPlayer.this);
                                }
                            });
                        }
                    } else if (event.type == org.videolan.libvlc.MediaPlayer.Event.LengthChanged) {
                        final int len = (int) Math.max(0L, event.getLengthChanged());
                        if (len > 0) cachedDuration = len;
                    } else if (event.type == org.videolan.libvlc.MediaPlayer.Event.EndReached) {
                        mainHandler.post(new Runnable() {
                            @Override public void run() {
                                if (released || vlcMp == null) return;
                                releaseWakeLock();
                                if (callbacks != null) callbacks.onCompletion(UniversalPlayer.this);
                            }
                        });
                    } else if (event.type == org.videolan.libvlc.MediaPlayer.Event.EncounteredError) {
                        mainHandler.post(new Runnable() {
                            @Override public void run() {
                                if (released) return;
                                mainHandler.removeCallbacks(vlcStallWatchdog);
                                releaseWakeLock();
                                handleStreamStageFailure("Cannot play this channel/stream");
                            }
                        });
                    }
                }
            });

            if (keepWakeLock) acquireWakeLock();
            if (isHttpStream(uriStr)) {
                mainHandler.postDelayed(vlcStallWatchdog, 4500L);
            }
            vlcMp.play();
        } catch (Throwable t) {
            mainHandler.removeCallbacks(vlcStallWatchdog);
            releaseWakeLock();
            handleStreamStageFailure("Error opening stream: " + t.getMessage());
        }
    }

    private void handleStreamStageFailure(String msg) {
        if (released) return;
        // For IPTV HTTP/HTTPS streams, jump cleanly to Android MediaPlayer HTTP stack first
        // (supports custom Referer/UA & redirects natively without a duplicate 7.5s wait)
        if (isHttpStream(currentUriStr) && !prepared && usingVlc && !sysHttpTried) {
            sysHttpTried = true;
            fallbackTried = true;
            startSystem(currentUriStr);
            return;
        }
        // Retry with FFmpeg SW decoder if HW+ / system stack failed
        if (isHttpStream(currentUriStr) && !prepared && !vlcSwTried && decoderMode != DECODER_SW) {
            vlcSwTried = true;
            startVlc(currentUriStr);
            return;
        }
        if (callbacks != null) {
            callbacks.onError(UniversalPlayer.this, msg);
        }
    }

    private Media buildVlcMedia(LibVLC vlc, String uriStr) {
        try {
            if (uriStr.startsWith(DolbyAudioEngine.ASSET_PREFIX)) {
                String assetPath = uriStr.substring(DolbyAudioEngine.ASSET_PREFIX.length());
                vlcAfd = appCtx.getAssets().openFd(assetPath);
                return new Media(vlc, vlcAfd);
            }
            if (uriStr.startsWith("/")) {
                return new Media(vlc, uriStr);
            }
            if (uriStr.startsWith("file://")) {
                String p = Uri.parse(uriStr).getPath();
                if (p != null) return new Media(vlc, p);
            }
            if (uriStr.startsWith("content://")) {
                try {
                    vlcPfd = appCtx.getContentResolver().openFileDescriptor(Uri.parse(uriStr), "r");
                    if (vlcPfd != null) {
                        return new Media(vlc, vlcPfd.getFileDescriptor());
                    }
                } catch (Throwable ignored) {}
            }
            return new Media(vlc, Uri.parse(uriStr));
        } catch (Throwable ignored) {
            return null;
        }
    }

    private final IVLCVout.OnNewVideoLayoutListener vlcLayoutListener = new IVLCVout.OnNewVideoLayoutListener() {
        @Override
        public void onNewVideoLayout(IVLCVout vlcVout, int width, int height,
                                       int visibleWidth, int visibleHeight, int sarNum, int sarDen) {
            int vw = visibleWidth > 0 ? visibleWidth : width;
            int vh = visibleHeight > 0 ? visibleHeight : height;
            if (sarDen > 0 && sarNum > 0 && sarNum != sarDen) {
                vw = Math.round(vw * (sarNum / (float) sarDen));
            }
            if (vw > 0 && vh > 0) {
                cachedVideoW = vw;
                cachedVideoH = vh;
                mainHandler.post(new Runnable() {
                    @Override public void run() {
                        if (!released && callbacks != null && !audioOnly) {
                            callbacks.onVideoSizeChanged(UniversalPlayer.this, cachedVideoW, cachedVideoH);
                        }
                    }
                });
            }
        }
    };

    public void start() {
        if (released || !prepared) return;
        try {
            if (usingVlc && vlcMp != null) {
                if (!vlcMp.isPlaying()) {
                    if (keepWakeLock) acquireWakeLock();
                    vlcMp.play();
                }
            } else if (sysMp != null && !sysMp.isPlaying()) {
                sysMp.start();
            }
        } catch (Throwable ignored) {}
    }

    public void pause() {
        if (released || !prepared) return;
        try {
            if (usingVlc && vlcMp != null) {
                if (vlcMp.isPlaying()) {
                    vlcMp.pause();
                }
                releaseWakeLock();
            } else if (sysMp != null && sysMp.isPlaying()) {
                sysMp.pause();
            }
        } catch (Throwable ignored) {}
    }

    public void stop() {
        try {
            if (usingVlc && vlcMp != null) {
                vlcMp.stop();
                releaseWakeLock();
            } else if (sysMp != null && sysMp.isPlaying()) {
                sysMp.stop();
            }
        } catch (Throwable ignored) {}
    }

    public boolean isPlaying() {
        if (released || !prepared) return false;
        try {
            if (usingVlc && vlcMp != null) return vlcMp.isPlaying();
            if (sysMp != null) return sysMp.isPlaying();
        } catch (Throwable ignored) {}
        return false;
    }

    public int getCurrentPosition() {
        if (released || !prepared) return 0;
        try {
            if (usingVlc && vlcMp != null) {
                long t = vlcMp.getTime();
                return t > 0 ? (int) t : 0;
            }
            if (sysMp != null) return Math.max(0, sysMp.getCurrentPosition());
        } catch (Throwable ignored) {}
        return 0;
    }

    public int getDuration() {
        if (released || !prepared) return 0;
        try {
            if (usingVlc && vlcMp != null) {
                long len = vlcMp.getLength();
                if (len > 0) cachedDuration = (int) len;
                return Math.max(0, cachedDuration);
            }
            if (sysMp != null) {
                int d = Math.max(0, sysMp.getDuration());
                if (d > 0) cachedDuration = d;
                return d;
            }
        } catch (Throwable ignored) {}
        return Math.max(0, cachedDuration);
    }

    public int getVideoWidth() {
        if (!usingVlc && sysMp != null) {
            try {
                int w = sysMp.getVideoWidth();
                if (w > 0) return w;
            } catch (Throwable ignored) {}
        }
        return cachedVideoW;
    }

    public int getVideoHeight() {
        if (!usingVlc && sysMp != null) {
            try {
                int h = sysMp.getVideoHeight();
                if (h > 0) return h;
            } catch (Throwable ignored) {}
        }
        return cachedVideoH;
    }

    public void seekTo(int ms) {
        if (released || !prepared) return;
        try {
            int dur = getDuration();
            int clamped = dur > 0 ? Math.max(0, Math.min(dur, ms)) : Math.max(0, ms);
            if (usingVlc && vlcMp != null) {
                vlcMp.setTime(clamped, true);
            } else if (sysMp != null) {
                sysMp.seekTo(clamped);
            }
        } catch (Throwable ignored) {}
    }

    public void setVolume(float left, float right) {
        if (released) return;
        try {
            if (usingVlc && vlcMp != null) {
                int base = Math.max(100, softwareVolumePct);
                int pct = Math.max(0, Math.min(200, Math.round(Math.max(left, right) * base)));
                vlcMp.setVolume(pct);
            } else if (sysMp != null) {
                sysMp.setVolume(left, right);
            }
        } catch (Throwable ignored) {}
    }

    public void setSpeedAndPitch(float speed, float pitch) {
        this.currentSpeed = Math.max(0.25f, Math.min(3.0f, speed));
        this.currentPitch = Math.max(0.5f, Math.min(2.0f, pitch));
        if (released || !prepared) return;
        // Never reconfigure an already-correct pipeline: setPlaybackParams() at 1.0x on many
        // devices restarts the audio sink and causes a visible start-up stall.
        if (Math.abs(this.currentSpeed - appliedSpeed) < 0.001f
                && Math.abs(this.currentPitch - appliedPitch) < 0.001f) {
            return;
        }
        try {
            if (usingVlc && vlcMp != null) {
                vlcMp.setRate(this.currentSpeed);
            } else if (Build.VERSION.SDK_INT >= 23 && sysMp != null) {
                boolean wasPlaying = sysMp.isPlaying();
                PlaybackParams params = sysMp.getPlaybackParams();
                params.setSpeed(this.currentSpeed);
                params.setPitch(this.currentPitch);
                sysMp.setPlaybackParams(params);
                if (!wasPlaying) sysMp.pause();
            }
            appliedSpeed = this.currentSpeed;
            appliedPitch = this.currentPitch;
        } catch (Throwable ignored) {}
    }

    /** Sync Dolby Atmos EQ / Bass / Clarity / Dialogue / Night profile into LibVLC's 10-band Equalizer. */
    public void applyDolbyToVlcIfNeeded(DolbyAudioEngine eng) {
        if (!usingVlc || vlcMp == null || eng == null || released) return;
        try {
            if (!eng.isAtmosEnabled()) {
                vlcMp.setEqualizer(null);
                return;
            }
            org.videolan.libvlc.MediaPlayer.Equalizer eq = org.videolan.libvlc.MediaPlayer.Equalizer.create();
            if (eq == null) return;
            DolbyAudioEngine.OutputRouteInfo route = eng.getActiveOutputRoute();
            boolean isBt = route.isBluetooth;
            boolean btTune = isBt && eng.isBluetoothAtmosBoostEnabled();
            float btScale = isBt ? (btTune ? 0.85f : 0.72f) : 1.0f;

            String prof = eng.getProfile();
            float lfeScale = eng.getEffectiveLfeScale();
            float centerScale = eng.getEffectiveCenterScale();
            float surroundScale = eng.getEffectiveSurroundScale();
            float bassDb = (eng.getBassStrength() / 1000f) * 6.5f * btScale * lfeScale;
            float midDb = (eng.getDialogueBoost() / 1000f) * 4.5f * btScale * (0.25f + 0.75f * centerScale);
            float highDb = (eng.getCrystalClarity() / 1000f) * 5.0f * btScale;
            float lfeDeltaDb = (lfeScale - 0.75f) * 8.0f * btScale;
            float centerDeltaDb = (centerScale - 0.75f) * 7.2f * btScale;
            float surroundAirDeltaDb = (surroundScale - 0.75f) * 5.4f * btScale;
            boolean night = eng.isNightMode();
            int volBoost = eng.getVolumeBoostPct();
            float preampDb = Math.max(-4f, Math.min(8f, (volBoost - 100) * 0.14f + (night ? 3.5f : 0f)));
            eq.setPreAmp(preampDb);

            int bands = org.videolan.libvlc.MediaPlayer.Equalizer.getBandCount();
            for (int b = 0; b < bands; b++) {
                float hz = org.videolan.libvlc.MediaPlayer.Equalizer.getBandFrequency(b);
                float db;
                if (DolbyAudioEngine.PROFILE_CUSTOM.equals(prof)) {
                    int idx = Math.min(4, (b * 5) / Math.max(1, bands));
                    db = eng.getCustomBandLevel(idx) / 100f;
                } else if (hz <= 180f) {
                    db = DolbyAudioEngine.PROFILE_VOICE.equals(prof) ? -3.0f : (3.2f * btScale + bassDb * 0.65f);
                } else if (hz <= 650f) {
                    db = DolbyAudioEngine.PROFILE_CINEMA71.equals(prof) ? 2.2f : 1.0f;
                } else if (hz <= 3500f) {
                    db = (DolbyAudioEngine.PROFILE_VOICE.equals(prof) ? 4.5f : 2.2f) + midDb * 0.6f;
                } else {
                    db = 3.2f * btScale + highDb * 0.65f;
                }
                if (hz <= 180f) db += lfeDeltaDb;
                else if (hz >= 450f && hz <= 3500f) db += centerDeltaDb;
                else if (hz > 3500f) db += surroundAirDeltaDb;
                if (night) {
                    if (hz <= 180f) db -= 3.2f;
                    else if (hz >= 600f && hz <= 3500f) db += 2.2f;
                }
                eq.setAmp(b, Math.max(-12f, Math.min(12f, db)));
            }
            vlcMp.setEqualizer(eq);
        } catch (Throwable ignored) {}
    }

    public List<TrackOption> getAudioTracks() {
        List<TrackOption> out = new ArrayList<>();
        if (released || !prepared) return out;
        try {
            if (usingVlc && vlcMp != null) {
                int sel = vlcMp.getAudioTrack();
                org.videolan.libvlc.MediaPlayer.TrackDescription[] descs = vlcMp.getAudioTracks();
                if (descs != null) {
                    for (org.videolan.libvlc.MediaPlayer.TrackDescription td : descs) {
                        if (td.id < 0) continue; // Disable pseudo-track
                        String name = td.name != null && !td.name.isEmpty() ? td.name : ("Track " + (out.size() + 1));
                        out.add(new TrackOption(td.id, name, "", td.id == sel));
                    }
                }
            } else if (sysMp != null) {
                MediaPlayer.TrackInfo[] tracks = sysMp.getTrackInfo();
                int sel = -1;
                try { sel = sysMp.getSelectedTrack(MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO); } catch (Throwable ignored) {}
                int num = 1;
                for (int i = 0; i < tracks.length; i++) {
                    if (tracks[i].getTrackType() == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO) {
                        String lang = tracks[i].getLanguage();
                        String lbl = (lang == null || lang.isEmpty() || "und".equalsIgnoreCase(lang))
                                ? "Audio Track " + num : "Track " + num + " • " + lang.toUpperCase(Locale.US);
                        out.add(new TrackOption(i, lbl, lang != null ? lang : "", i == sel));
                        num++;
                    }
                }
            }
        } catch (Throwable ignored) {}
        return out;
    }

    public boolean selectAudioTrack(int id) {
        if (released || !prepared) return false;
        try {
            if (usingVlc && vlcMp != null) {
                return vlcMp.setAudioTrack(id);
            } else if (sysMp != null) {
                sysMp.selectTrack(id);
                return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public List<TrackOption> getSubtitleTracks() {
        List<TrackOption> out = new ArrayList<>();
        if (released || !prepared) return out;
        try {
            if (usingVlc && vlcMp != null) {
                int sel = vlcMp.getSpuTrack();
                org.videolan.libvlc.MediaPlayer.TrackDescription[] descs = vlcMp.getSpuTracks();
                if (descs != null) {
                    for (org.videolan.libvlc.MediaPlayer.TrackDescription td : descs) {
                        if (td.id < 0) continue;
                        String name = td.name != null && !td.name.isEmpty() ? td.name : ("Subtitle " + (out.size() + 1));
                        out.add(new TrackOption(td.id, name, "", td.id == sel));
                    }
                }
            } else if (sysMp != null) {
                MediaPlayer.TrackInfo[] tracks = sysMp.getTrackInfo();
                int sel = -1;
                try { sel = sysMp.getSelectedTrack(MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_TIMEDTEXT); } catch (Throwable ignored) {}
                int num = 1;
                for (int i = 0; i < tracks.length; i++) {
                    int t = tracks[i].getTrackType();
                    if (t == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_TIMEDTEXT
                            || t == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_SUBTITLE) {
                        String lang = tracks[i].getLanguage();
                        String lbl = (lang == null || lang.isEmpty() || "und".equalsIgnoreCase(lang))
                                ? "Subtitle " + num : "Subtitle " + num + " • " + lang.toUpperCase(Locale.US);
                        out.add(new TrackOption(i, lbl, lang != null ? lang : "", i == sel));
                        num++;
                    }
                }
            }
        } catch (Throwable ignored) {}
        return out;
    }

    public boolean selectSubtitleTrack(int id) {
        if (released || !prepared) return false;
        try {
            if (usingVlc && vlcMp != null) {
                return vlcMp.setSpuTrack(id);
            } else if (sysMp != null) {
                if (id < 0) {
                    for (TrackOption opt : getSubtitleTracks()) {
                        try { sysMp.deselectTrack(opt.id); } catch (Throwable ignored) {}
                    }
                } else {
                    sysMp.selectTrack(id);
                }
                return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public void addExternalSubtitle(Uri subUri) {
        if (subUri == null) return;
        this.pendingSubUri = subUri;
        if (usingVlc && vlcMp != null && prepared) {
            try {
                vlcMp.addSlave(IMedia.Slave.Type.Subtitle, subUri, true);
                this.pendingSubUri = null;
            } catch (Throwable ignored) {}
        } else if (!usingVlc && isVlcAvailable(appCtx)) {
            this.decoderMode = DECODER_AUTO;
            this.pendingResumeMs = getCurrentPosition();
            startVlc(currentUriStr);
        }
    }

    public long getSubtitleDelayMs() { return subtitleDelayMs; }

    public void setSubtitleDelayMs(long ms) {
        this.subtitleDelayMs = Math.max(-10000L, Math.min(10000L, ms));
        if (usingVlc && vlcMp != null && prepared) {
            try { vlcMp.setSpuDelay(this.subtitleDelayMs * 1000L); } catch (Throwable ignored) {}
        } else if (!usingVlc && ms != 0 && isVlcAvailable(appCtx)) {
            this.pendingResumeMs = getCurrentPosition();
            startVlc(currentUriStr);
        }
    }

    public long getAudioDelayMs() { return audioDelayMs; }

    public void setAudioDelayMs(long ms) {
        this.audioDelayMs = Math.max(-10000L, Math.min(10000L, ms));
        if (usingVlc && vlcMp != null && prepared) {
            try { vlcMp.setAudioDelay(this.audioDelayMs * 1000L); } catch (Throwable ignored) {}
        } else if (!usingVlc && ms != 0 && isVlcAvailable(appCtx)) {
            this.pendingResumeMs = getCurrentPosition();
            startVlc(currentUriStr);
        }
    }

    public int getSoftwareVolumePercent() { return softwareVolumePct; }

    public void setSoftwareVolumePercent(int pct) {
        this.softwareVolumePct = Math.max(0, Math.min(200, pct));
        if (usingVlc && vlcMp != null) {
            try { vlcMp.setVolume(this.softwareVolumePct); } catch (Throwable ignored) {}
        }
    }

    public List<TrackOption> getChapters() {
        List<TrackOption> out = new ArrayList<>();
        if (released || !prepared || !usingVlc || vlcMp == null) return out;
        try {
            int cur = vlcMp.getChapter();
            org.videolan.libvlc.MediaPlayer.Chapter[] chaps = vlcMp.getChapters(-1);
            if (chaps != null) {
                for (int i = 0; i < chaps.length; i++) {
                    org.videolan.libvlc.MediaPlayer.Chapter cd = chaps[i];
                    String nm = (cd != null && cd.name != null && !cd.name.isEmpty())
                            ? cd.name : ("Chapter " + (i + 1));
                    out.add(new TrackOption(i, nm + " (" + VideoItem.formatDuration(cd != null ? cd.timeOffset : 0) + ")", "", i == cur));
                }
            }
        } catch (Throwable ignored) {}
        return out;
    }

    public boolean jumpToChapter(int idx) {
        if (released || !prepared || !usingVlc || vlcMp == null || idx < 0) return false;
        try {
            vlcMp.setChapter(idx);
            return true;
        } catch (Throwable ignored) {}
        return false;
    }

    public String getCompactStreamTag() {
        if (usingVlc && vlcMp != null) {
            try {
                IMedia m = vlcMp.getMedia();
                if (m != null) {
                    for (int i = 0; i < m.getTrackCount(); i++) {
                        IMedia.Track t = m.getTrack(i);
                        if (t instanceof IMedia.AudioTrack && audioOnly) {
                            IMedia.AudioTrack at = (IMedia.AudioTrack) t;
                            String c = at.codec != null ? at.codec.toUpperCase(Locale.US) : "AUDIO";
                            return c + (at.rate > 0 ? " · " + (at.rate / 1000) + "kHz" : "");
                        }
                    }
                }
            } catch (Throwable ignored) {}
            return getShortEngineBadge();
        }
        String ext = MediaRepository.getExtensionLower(currentUriStr).replace(".", "").toUpperCase(Locale.US);
        return (ext.isEmpty() ? (audioOnly ? "AUDIO" : "VIDEO") : ext) + " · " + getShortEngineBadge();
    }

    public String getDetailedCodecInfo() {
        StringBuilder sb = new StringBuilder();
        sb.append("Engine: ").append(getEngineLabel());
        if (usingVlc && vlcMp != null) {
            try {
                IMedia.VideoTrack vt = vlcMp.getCurrentVideoTrack();
                if (vt != null) {
                    sb.append("\nVideo: ").append(vt.codec != null ? vt.codec.toUpperCase(Locale.US) : "Video")
                            .append("  •  ").append(vt.width).append("×").append(vt.height);
                }
                org.videolan.libvlc.MediaPlayer.TrackDescription[] aTracks = vlcMp.getAudioTracks();
                int aSel = vlcMp.getAudioTrack();
                IMedia media = vlcMp.getMedia();
                if (media != null) {
                    int tc = media.getTrackCount();
                    for (int i = 0; i < tc; i++) {
                        IMedia.Track t = media.getTrack(i);
                        if (t instanceof IMedia.AudioTrack && (aSel < 0 || t.id == aSel)) {
                            IMedia.AudioTrack at = (IMedia.AudioTrack) t;
                            sb.append("\nAudio: ").append(at.codec != null ? at.codec.toUpperCase(Locale.US) : "Audio")
                                    .append("  •  ").append(at.rate).append(" Hz")
                                    .append("  •  ").append(at.channels).append(" ch");
                            if (at.bitrate > 0) sb.append("  •  ").append(at.bitrate / 1000).append(" kbps");
                            break;
                        }
                    }
                } else if (aTracks != null && aTracks.length > 0) {
                    sb.append("\nAudio Tracks: ").append(aTracks.length);
                }
            } catch (Throwable ignored) {}
        }
        return sb.toString();
    }

    private void acquireWakeLock() {
        try {
            if (wakeLock == null) {
                PowerManager pm = (PowerManager) appCtx.getSystemService(Context.POWER_SERVICE);
                if (pm != null) {
                    wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "iPlay:UniversalAudio");
                }
            }
            if (wakeLock != null && !wakeLock.isHeld()) {
                wakeLock.acquire(4 * 60 * 60 * 1000L);
            }
        } catch (Throwable ignored) {}
    }

    private void releaseWakeLock() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        } catch (Throwable ignored) {}
    }

    private void releaseInternalPlayers() {
        mainHandler.removeCallbacks(vlcStallWatchdog);
        mainHandler.removeCallbacks(sysStallWatchdog);
        final MediaPlayer oldSys = sysMp;
        sysMp = null;
        final org.videolan.libvlc.MediaPlayer oldVlc = vlcMp;
        vlcMp = null;
        final ParcelFileDescriptor oldPfd = vlcPfd;
        vlcPfd = null;
        final AssetFileDescriptor oldAfd = vlcAfd;
        vlcAfd = null;
        prepared = false;

        if (oldVlc != null) {
            try { oldVlc.setEventListener(null); } catch (Throwable ignored) {}
            try {
                IVLCVout vout = oldVlc.getVLCVout();
                if (vout.areViewsAttached()) vout.detachViews();
            } catch (Throwable ignored) {}
        }
        if (oldSys != null || oldVlc != null || oldPfd != null || oldAfd != null) {
            CLEANUP_EXEC.execute(new Runnable() {
                @Override public void run() {
                    if (oldSys != null) {
                        try { if (oldSys.isPlaying()) oldSys.stop(); } catch (Throwable ignored) {}
                        try { oldSys.setSurface(null); } catch (Throwable ignored) {}
                        try { oldSys.release(); } catch (Throwable ignored) {}
                    }
                    if (oldVlc != null) {
                        try { oldVlc.stop(); } catch (Throwable ignored) {}
                        try { oldVlc.release(); } catch (Throwable ignored) {}
                    }
                    if (oldPfd != null) {
                        try { oldPfd.close(); } catch (Throwable ignored) {}
                    }
                    if (oldAfd != null) {
                        try { oldAfd.close(); } catch (Throwable ignored) {}
                    }
                }
            });
        }
    }

    public void release() {
        released = true;
        releaseWakeLock();
        releaseInternalPlayers();
    }
}
