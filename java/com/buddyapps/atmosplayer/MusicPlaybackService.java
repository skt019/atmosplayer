package com.buddyapps.atmosplayer;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.Icon;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaMetadataRetriever;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Foreground media playback service for background audio/music playback
 * with Dolby Atmos audio engine, MediaSession lock-screen controls,
 * notification playback actions, and sleep timer support.
 */
public class MusicPlaybackService extends Service {
    public static final String CHANNEL_ID = "atmos_music_playback";
    public static final int NOTIF_ID = 7101;

    public static final String ACTION_PLAY_PENDING = "com.buddyapps.atmosplayer.ACTION_PLAY_PENDING";
    public static final String ACTION_TOGGLE = "com.buddyapps.atmosplayer.ACTION_TOGGLE";
    public static final String ACTION_NEXT = "com.buddyapps.atmosplayer.ACTION_NEXT";
    public static final String ACTION_PREV = "com.buddyapps.atmosplayer.ACTION_PREV";
    public static final String ACTION_STOP = "com.buddyapps.atmosplayer.ACTION_STOP";
    public static final String ACTION_SYNC_FG = "com.buddyapps.atmosplayer.ACTION_SYNC_FG";

    public interface Listener {
        void onTrackChanged(int index);
        void onPrepared(int durationMs);
        void onPlayStateChanged(boolean playing);
        void onAudioRouteChanged();
        void onSleepTimerExpired();
        void onSwitchToVideo(int index);
        void onServiceStopped();
        void onError(String message);
    }

    private static MusicPlaybackService instance;
    private static Listener uiListener;
    private static Runnable miniBarListener;

    // Staging queue passed before service start
    private static final List<String> pendingUris = new ArrayList<>();
    private static final List<String> pendingTitles = new ArrayList<>();
    private static final List<String> pendingArtists = new ArrayList<>();
    private static final List<Boolean> pendingIsAudio = new ArrayList<>();
    private static final List<Long> pendingAlbumIds = new ArrayList<>();
    private static int pendingStartIndex = 0;
    private static float pendingSpeed = 1.0f;

    public static MusicPlaybackService getInstance() {
        return instance;
    }

    public static void setListener(Listener l) {
        uiListener = l;
    }

    public static void setMiniBarListener(Runnable cb) {
        miniBarListener = cb;
    }

    public static void playQueue(
            Context ctx,
            List<String> uris,
            List<String> titles,
            List<String> artists,
            List<Boolean> isAudioFlags,
            List<Long> albumIds,
            int startIndex,
            float speed) {
        synchronized (pendingUris) {
            pendingUris.clear();
            pendingTitles.clear();
            pendingArtists.clear();
            pendingIsAudio.clear();
            pendingAlbumIds.clear();
            if (uris != null) pendingUris.addAll(uris);
            if (titles != null) pendingTitles.addAll(titles);
            if (artists != null) pendingArtists.addAll(artists);
            if (isAudioFlags != null) pendingIsAudio.addAll(isAudioFlags);
            if (albumIds != null) pendingAlbumIds.addAll(albumIds);
            pendingStartIndex = startIndex;
            pendingSpeed = speed;
        }
        SettingsStore st = new SettingsStore(ctx);
        Intent intent = new Intent(ctx, MusicPlaybackService.class);
        intent.setAction(ACTION_PLAY_PENDING);
        startAppropriate(ctx, intent, isBgAllowed(st));
    }

    public static void syncBackgroundPlaySetting(Context ctx) {
        MusicPlaybackService svc = instance;
        if (svc == null) return;
        SettingsStore st = new SettingsStore(ctx);
        if (isBgAllowed(st)) {
            Intent intent = new Intent(ctx, MusicPlaybackService.class);
            intent.setAction(ACTION_SYNC_FG);
            startAppropriate(ctx, intent, true);
        } else {
            svc.demoteFromForeground();
        }
    }

    public static void sendAction(Context ctx, String action) {
        if (instance == null && ACTION_STOP.equals(action)) return;
        Intent intent = new Intent(ctx, MusicPlaybackService.class);
        intent.setAction(action);
        SettingsStore st = new SettingsStore(ctx);
        boolean asFg = !ACTION_STOP.equals(action) && isBgAllowed(st);
        if (ACTION_STOP.equals(action) && instance != null && instance.isForegroundStarted) {
            // Normal startService when stopping from foreground UI or use foreground if needed
            try {
                ctx.startService(intent);
            } catch (Throwable ignored) {
                startAppropriate(ctx, intent, true);
            }
        } else {
            startAppropriate(ctx, intent, asFg);
        }
    }

    public static void stopPlayback(Context ctx) {
        if (instance == null) return;
        instance.stopSelfCleanly();
    }

    private static boolean isBgAllowed(SettingsStore st) {
        return st != null && st.isBackgroundAudio() && !st.isZeroBackgroundBattery();
    }

    private static void startAppropriate(Context ctx, Intent intent, boolean foreground) {
        if (foreground && Build.VERSION.SDK_INT >= 26) {
            ctx.startForegroundService(intent);
        } else {
            ctx.startService(intent);
        }
    }

    private final List<String> queueUris = new ArrayList<>();
    private final List<String> queueTitles = new ArrayList<>();
    private final List<String> queueArtists = new ArrayList<>();
    private final List<Boolean> queueIsAudio = new ArrayList<>();
    private final List<Long> queueAlbumIds = new ArrayList<>();
    private int currentIndex = 0;

    private SettingsStore settings;
    private DolbyAudioEngine atmosEngine;
    private AudioManager audioManager;
    private AudioFocusRequest audioFocusRequest;
    private UniversalPlayer mediaPlayer;
    private boolean isPrepared = false;
    private float speed = 1.0f;
    private float pitch = 1.0f;
    private boolean stopAfterTrack = false;
    private boolean pausedByAudioFocus = false;
    private boolean isForegroundStarted = false;
    private int sleepMinutes = 0;
    private float spatial8dPhase = 0f;

    private final Runnable spatial8dRunnable = new Runnable() {
        @Override
        public void run() {
            if (settings == null || !settings.isSpatial8dEnabled() || atmosEngine == null) return;
            if (isPrepared && mediaPlayer != null) {
                try {
                    if (mediaPlayer.isPlaying()) {
                        spatial8dPhase = (spatial8dPhase + 0.115f) % 628.318f;
                        float s = 0.5f + 0.5f * (float) Math.sin(spatial8dPhase);
                        float depth = 0.74f + 0.26f * (float) Math.cos(spatial8dPhase);
                        float panL = Math.max(0.02f, Math.min(1.0f, (float) Math.pow(s, 1.45) * depth));
                        float panR = Math.max(0.02f, Math.min(1.0f, (float) Math.pow(1.0f - s, 1.45) * depth));
                        atmosEngine.setSpatialPan(panL, panR);
                        atmosEngine.applyPanBalanceOnly(mediaPlayer);
                    }
                } catch (Throwable ignored) {}
            }
            handler.postDelayed(this, 60);
        }
    };

    private MediaSession mediaSession;
    private NotificationManager notifManager;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    private final ExecutorService artExecutor = Executors.newSingleThreadExecutor();
    private int cachedArtIndex = -1;
    private Bitmap cachedArtBitmap = null;
    private boolean noisyRegistered = false;
    private boolean deviceCbRegistered = false;

    private final Runnable routeReattachRunnable = new Runnable() {
        @Override
        public void run() {
            if (isPrepared && mediaPlayer != null && atmosEngine != null) {
                atmosEngine.reattachSession();
                atmosEngine.applySpeakerBalance(mediaPlayer);
                updateNotificationAndSession();
            }
            if (uiListener != null) {
                uiListener.onAudioRouteChanged();
            }
        }
    };

    private final BroadcastReceiver noisyReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || !AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(intent.getAction())) return;
            if (settings != null && settings.isPauseOnBluetoothDisconnect()
                    && isPrepared && mediaPlayer != null) {
                try {
                    if (mediaPlayer.isPlaying()) {
                        mediaPlayer.pause();
                        saveCurrentPosition();
                        updateNotificationAndSession();
                        notifyPlayState(false);
                    }
                } catch (Throwable ignored) {}
            }
        }
    };

    private final AudioDeviceCallback audioDeviceCallback = new AudioDeviceCallback() {
        @Override
        public void onAudioDevicesAdded(AudioDeviceInfo[] addedDevices) {
            if (containsRouteDevice(addedDevices)) {
                handler.removeCallbacks(routeReattachRunnable);
                handler.postDelayed(routeReattachRunnable, 280);
            }
        }

        @Override
        public void onAudioDevicesRemoved(AudioDeviceInfo[] removedDevices) {
            if (containsRouteDevice(removedDevices)) {
                handler.removeCallbacks(routeReattachRunnable);
                handler.postDelayed(routeReattachRunnable, 280);
            }
        }
    };

    private static boolean containsRouteDevice(AudioDeviceInfo[] devs) {
        if (devs == null) return false;
        for (AudioDeviceInfo d : devs) {
            if (d == null || !d.isSink()) continue;
            int t = d.getType();
            if (t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                    || t == 26
                    || t == 27
                    || t == AudioDeviceInfo.TYPE_HEARING_AID
                    || t == AudioDeviceInfo.TYPE_WIRED_HEADSET
                    || t == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
                    || t == AudioDeviceInfo.TYPE_USB_HEADSET) {
                return true;
            }
        }
        return false;
    }

    private final Runnable sleepStopRunnable = new Runnable() {
        @Override
        public void run() {
            sleepMinutes = 0;
            if (isPrepared && mediaPlayer != null) {
                try {
                    if (mediaPlayer.isPlaying()) {
                        mediaPlayer.pause();
                    }
                } catch (Exception ignored) {}
            }
            updateNotificationAndSession();
            notifyMiniBar();
            if (uiListener != null) {
                uiListener.onPlayStateChanged(false);
                uiListener.onSleepTimerExpired();
            }
        }
    };

    private final AudioManager.OnAudioFocusChangeListener focusListener =
            new AudioManager.OnAudioFocusChangeListener() {
                @Override
                public void onAudioFocusChange(int focusChange) {
                    if (mediaPlayer == null || !isPrepared) return;
                    try {
                        if (focusChange == AudioManager.AUDIOFOCUS_LOSS
                                || focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                            if (mediaPlayer.isPlaying()) {
                                pausedByAudioFocus = (focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT);
                                mediaPlayer.pause();
                                updateNotificationAndSession();
                                notifyPlayState(false);
                            }
                        } else if (focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
                            mediaPlayer.setVolume(0.25f, 0.25f);
                        } else if (focusChange == AudioManager.AUDIOFOCUS_GAIN) {
                            atmosEngine.applySpeakerBalance(mediaPlayer);
                            if (pausedByAudioFocus && !mediaPlayer.isPlaying()) {
                                pausedByAudioFocus = false;
                                mediaPlayer.start();
                                updateNotificationAndSession();
                                notifyPlayState(true);
                            }
                        }
                    } catch (Throwable ignored) {}
                }
            };

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        settings = new SettingsStore(this);
        atmosEngine = new DolbyAudioEngine(this);
        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        notifManager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        ensureNotificationChannel();
        initMediaSession();
        registerBluetoothAndAudioHooks();
    }

    private void registerBluetoothAndAudioHooks() {
        try {
            IntentFilter f = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(noisyReceiver, f, Context.RECEIVER_EXPORTED);
            } else {
                registerReceiver(noisyReceiver, f);
            }
            noisyRegistered = true;
        } catch (Throwable ignored) {}
        if (audioManager != null) {
            try {
                audioManager.registerAudioDeviceCallback(audioDeviceCallback, handler);
                deviceCbRegistered = true;
            } catch (Throwable ignored) {}
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : null;

        // Guarantee foreground start within system timeout when started via startForegroundService
        if (isBgAllowed(settings) || ACTION_SYNC_FG.equals(action)) {
            promoteToForeground();
        }

        if (ACTION_STOP.equals(action)) {
            stopSelfCleanly();
            return START_NOT_STICKY;
        } else if (ACTION_PLAY_PENDING.equals(action)) {
            loadPendingAndPlay();
        } else if (ACTION_TOGGLE.equals(action)) {
            togglePlayPause();
        } else if (ACTION_NEXT.equals(action)) {
            playNext(true);
        } else if (ACTION_PREV.equals(action)) {
            playPrev();
        } else if (ACTION_SYNC_FG.equals(action)) {
            updateNotificationAndSession();
        }
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        boolean playing = false;
        try {
            playing = isPrepared && mediaPlayer != null && mediaPlayer.isPlaying();
        } catch (Throwable ignored) {}
        if (!playing || !isBgAllowed(settings)) {
            stopSelfCleanly();
        }
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (noisyRegistered) {
            try { unregisterReceiver(noisyReceiver); } catch (Throwable ignored) {}
            noisyRegistered = false;
        }
        if (deviceCbRegistered && audioManager != null) {
            try { audioManager.unregisterAudioDeviceCallback(audioDeviceCallback); } catch (Throwable ignored) {}
            deviceCbRegistered = false;
        }
        releaseMedia();
        if (mediaSession != null) {
            try {
                mediaSession.setActive(false);
                mediaSession.release();
            } catch (Throwable ignored) {}
            mediaSession = null;
        }
        artExecutor.shutdownNow();
        handler.removeCallbacks(spatial8dRunnable);
        if (atmosEngine != null) atmosEngine.setSpatial8dMode(false);
        instance = null;
        notifyMiniBar();
        super.onDestroy();
    }

    private void ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26 && notifManager != null) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID,
                    "Background Music Playback",
                    NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("Controls for music playing in the background");
            ch.setShowBadge(false);
            notifManager.createNotificationChannel(ch);
        }
    }

    private void initMediaSession() {
        mediaSession = new MediaSession(this, "iPlayMusic");
        mediaSession.setCallback(new MediaSession.Callback() {
            @Override
            public void onPlay() {
                if (!isPlaying()) togglePlayPause();
            }

            @Override
            public void onPause() {
                if (isPlaying()) togglePlayPause();
            }

            @Override
            public void onSkipToNext() {
                playNext(true);
            }

            @Override
            public void onSkipToPrevious() {
                playPrev();
            }

            @Override
            public void onSeekTo(long pos) {
                seekTo((int) pos);
            }

            @Override
            public void onFastForward() {
                seekTo(getCurrentPosition() + 10_000);
            }

            @Override
            public void onRewind() {
                seekTo(getCurrentPosition() - 10_000);
            }

            @Override
            public void onStop() {
                stopSelfCleanly();
            }
        });
        mediaSession.setActive(true);
    }

    private void loadPendingAndPlay() {
        synchronized (pendingUris) {
            if (pendingUris.isEmpty()) return;
            queueUris.clear();
            queueTitles.clear();
            queueArtists.clear();
            queueIsAudio.clear();
            queueAlbumIds.clear();
            queueUris.addAll(pendingUris);
            queueTitles.addAll(pendingTitles);
            queueArtists.addAll(pendingArtists);
            queueIsAudio.addAll(pendingIsAudio);
            queueAlbumIds.addAll(pendingAlbumIds);
            currentIndex = Math.max(0, Math.min(queueUris.size() - 1, pendingStartIndex));
            speed = pendingSpeed;
        }
        playAtIndex(currentIndex);
    }

    public boolean hasQueue() {
        return !queueUris.isEmpty() && currentIndex >= 0 && currentIndex < queueUris.size();
    }

    public List<String> getQueueUris() { return new ArrayList<>(queueUris); }
    public List<String> getQueueTitles() { return new ArrayList<>(queueTitles); }
    public List<String> getQueueArtists() { return new ArrayList<>(queueArtists); }
    public List<Boolean> getQueueIsAudio() { return new ArrayList<>(queueIsAudio); }
    public List<Long> getQueueAlbumIds() { return new ArrayList<>(queueAlbumIds); }
    public int getCurrentIndex() { return currentIndex; }
    public float getSpeed() { return speed; }
    public float getPitch() { return pitch; }
    public boolean isStopAfterTrack() { return stopAfterTrack; }
    public int getSleepMinutes() { return sleepMinutes; }
    public boolean isPrepared() { return isPrepared; }
    public UniversalPlayer getMediaPlayer() { return mediaPlayer; }
    public DolbyAudioEngine getAtmosEngine() { return atmosEngine; }

    public int getAudioSessionId() {
        return (isPrepared && mediaPlayer != null) ? mediaPlayer.getAudioSessionId() : 0;
    }

    public String getCurrentTitle() {
        return (currentIndex >= 0 && currentIndex < queueTitles.size())
                ? queueTitles.get(currentIndex) : "Music";
    }

    public String getCurrentArtist() {
        return (currentIndex >= 0 && currentIndex < queueArtists.size())
                ? queueArtists.get(currentIndex) : "iPlay";
    }

    public boolean isPlaying() {
        try {
            return isPrepared && mediaPlayer != null && mediaPlayer.isPlaying();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public int getDuration() {
        try {
            return (isPrepared && mediaPlayer != null) ? Math.max(0, mediaPlayer.getDuration()) : 0;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    public int getCurrentPosition() {
        try {
            return (isPrepared && mediaPlayer != null) ? Math.max(0, mediaPlayer.getCurrentPosition()) : 0;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    public void seekTo(int ms) {
        if (!isPrepared || mediaPlayer == null) return;
        try {
            int dur = getDuration();
            int clamped = Math.max(0, Math.min(dur, ms));
            mediaPlayer.seekTo(clamped);
            updateNotificationAndSession();
            PartySyncManager.onLiveServiceEvent(this);
        } catch (Throwable ignored) {}
    }

    public void setPlaybackSpeed(float newSpeed) {
        speed = Math.max(0.25f, Math.min(4.0f, newSpeed));
        applySpeed();
    }

    public void setPlaybackPitch(float newPitch) {
        pitch = Math.max(0.5f, Math.min(2.0f, newPitch));
        if (settings != null) settings.setAudioPitch(pitch);
        applySpeed();
    }

    public void setStopAfterTrack(boolean stop) {
        this.stopAfterTrack = stop;
    }

    public synchronized boolean moveQueueItemToNext(int fromIdx) {
        if (fromIdx < 0 || fromIdx >= queueUris.size() || fromIdx == currentIndex) return false;
        String u = queueUris.remove(fromIdx);
        String t = queueTitles.remove(fromIdx);
        String a = queueArtists.remove(fromIdx);
        boolean ia = fromIdx < queueIsAudio.size() ? queueIsAudio.remove(fromIdx) : true;
        long aid = fromIdx < queueAlbumIds.size() ? queueAlbumIds.remove(fromIdx) : 0L;
        if (fromIdx < currentIndex) currentIndex--;
        int insertAt = Math.min(queueUris.size(), currentIndex + 1);
        queueUris.add(insertAt, u);
        queueTitles.add(insertAt, t);
        queueArtists.add(insertAt, a);
        queueIsAudio.add(insertAt, ia);
        queueAlbumIds.add(insertAt, aid);
        return true;
    }

    public synchronized boolean removeQueueItem(int idx) {
        if (queueUris.size() <= 1 || idx < 0 || idx >= queueUris.size() || idx == currentIndex) return false;
        queueUris.remove(idx);
        queueTitles.remove(idx);
        queueArtists.remove(idx);
        if (idx < queueIsAudio.size()) queueIsAudio.remove(idx);
        if (idx < queueAlbumIds.size()) queueAlbumIds.remove(idx);
        if (idx < currentIndex) currentIndex--;
        return true;
    }

    public void setSleepTimerMinutes(int mins) {
        handler.removeCallbacks(sleepStopRunnable);
        sleepMinutes = mins;
        if (sleepMinutes > 0) {
            handler.postDelayed(sleepStopRunnable, sleepMinutes * 60L * 1000L);
        }
    }

    public void playAtIndex(int index) {
        if (queueUris.isEmpty()) return;
        saveCurrentPosition();
        currentIndex = (index + queueUris.size()) % queueUris.size();

        boolean audio = currentIndex < queueIsAudio.size() && queueIsAudio.get(currentIndex);
        if (!audio) {
            if (uiListener != null) {
                int targetIdx = currentIndex;
                stopSelfCleanly();
                uiListener.onSwitchToVideo(targetIdx);
                return;
            }
            // In background: skip video items in mixed queue and find next audio
            int audioIdx = findNextAudioIndex(currentIndex);
            if (audioIdx < 0) {
                stopSelfCleanly();
                return;
            }
            currentIndex = audioIdx;
        }

        if (uiListener != null) uiListener.onTrackChanged(currentIndex);
        loadAlbumArtAsync(currentIndex);

        releaseMedia();
        isPrepared = false;

        final String uriStr = queueUris.get(currentIndex);
        mediaPlayer = new UniversalPlayer(this, true);
        mediaPlayer.setWakeLockEnabled(true);
        mediaPlayer.setCallbacks(new UniversalPlayer.Callbacks() {
            @Override
            public void onPrepared(UniversalPlayer p) {
                if (mediaPlayer != p) return;
                isPrepared = true;
                int dur = Math.max(0, p.getDuration());
                int saved = settings.getSavedPosition(uriStr);
                if (saved > 2000 && saved < dur - 3000) {
                    p.seekTo(saved);
                }
                int sid = p.getAudioSessionId();
                if (sid > 0) atmosEngine.attachToSession(sid);
                atmosEngine.setSpatial8dMode(settings != null && settings.isSpatial8dEnabled());
                atmosEngine.applySpeakerBalance(p);
                updateSpatial8dLoop();
                applySpeed();
                requestAudioFocus();
                p.start();
                handler.removeCallbacks(routeReattachRunnable);
                handler.postDelayed(new Runnable() {
                    @Override public void run() {
                        if (isPrepared && mediaPlayer != null && atmosEngine != null) {
                            if (atmosEngine.getActiveOutputRoute().isBluetooth) {
                                atmosEngine.reattachSession();
                            } else {
                                atmosEngine.applyCurrentSettings();
                            }
                            atmosEngine.applySpeakerBalance(mediaPlayer);
                        }
                    }
                }, 240);
                if (isBgAllowed(settings)) {
                    promoteToForeground();
                }
                updateNotificationAndSession();
                notifyMiniBar();
                if (uiListener != null) {
                    uiListener.onPrepared(dur);
                    uiListener.onPlayStateChanged(true);
                }
                PartySyncManager.onLiveServiceEvent(MusicPlaybackService.this);
            }

            @Override
            public void onVideoSizeChanged(UniversalPlayer p, int width, int height) {}

            @Override
            public void onCompletion(UniversalPlayer p) {
                if (mediaPlayer != p) return;
                settings.savePosition(uriStr, p.getDuration(), p.getDuration());
                String rep = settings.getRepeatMode();
                if (stopAfterTrack) {
                    stopAfterTrack = false;
                    updateNotificationAndSession();
                    notifyPlayState(false);
                    if (uiListener != null) uiListener.onSleepTimerExpired();
                } else if (SettingsStore.REPEAT_ONE.equals(rep)) {
                    playAtIndex(currentIndex);
                } else if (settings.isAutoPlayNext()) {
                    if (SettingsStore.REPEAT_ALL.equals(rep)
                            || currentIndex < queueUris.size() - 1
                            || settings.isShuffle()) {
                        playNext(false);
                    } else {
                        updateNotificationAndSession();
                        notifyPlayState(false);
                    }
                } else {
                    updateNotificationAndSession();
                    notifyPlayState(false);
                }
            }

            @Override
            public void onError(UniversalPlayer p, String message) {
                if (uiListener != null) uiListener.onError(message);
            }
        });
        mediaPlayer.openAndPrepareAsync(uriStr);
        updateNotificationAndSession();
        notifyMiniBar();
    }

    private int findNextAudioIndex(int fromIndex) {
        for (int offset = 0; offset < queueUris.size(); offset++) {
            int idx = (fromIndex + offset) % queueUris.size();
            if (idx < queueIsAudio.size() && queueIsAudio.get(idx)) {
                return idx;
            }
        }
        return -1;
    }

    public void togglePlayPause() {
        if (!isPrepared || mediaPlayer == null) return;
        try {
            if (mediaPlayer.isPlaying()) {
                mediaPlayer.pause();
                saveCurrentPosition();
                updateNotificationAndSession();
                notifyPlayState(false);
                PartySyncManager.onLiveServiceEvent(this);
            } else {
                int dur = getDuration();
                if (dur > 1000 && mediaPlayer.getCurrentPosition() >= dur - 800) {
                    mediaPlayer.seekTo(0);
                }
                requestAudioFocus();
                mediaPlayer.start();
                updateSpatial8dLoop();
                if (isBgAllowed(settings)) {
                    promoteToForeground();
                }
                updateNotificationAndSession();
                notifyPlayState(true);
                PartySyncManager.onLiveServiceEvent(this);
            }
        } catch (Throwable ignored) {}
    }

    public void playNext(boolean userInitiated) {
        if (queueUris.isEmpty()) return;
        if (queueUris.size() == 1) {
            if (!userInitiated && SettingsStore.REPEAT_ALL.equals(settings.getRepeatMode())) {
                playAtIndex(currentIndex);
            }
            return;
        }
        if (settings.isShuffle()) {
            int next = currentIndex;
            int guard = 0;
            while (next == currentIndex && guard < 12) {
                next = random.nextInt(queueUris.size());
                guard++;
            }
            playAtIndex(next);
        } else {
            playAtIndex(currentIndex + 1);
        }
    }

    public void playPrev() {
        if (queueUris.isEmpty()) return;
        if (getCurrentPosition() > 4000) {
            seekTo(0);
            return;
        }
        if (queueUris.size() == 1) {
            seekTo(0);
            return;
        }
        playAtIndex(currentIndex - 1);
    }

    public void saveCurrentPosition() {
        if (isPrepared && mediaPlayer != null && currentIndex >= 0 && currentIndex < queueUris.size()) {
            try {
                settings.savePosition(
                        queueUris.get(currentIndex),
                        mediaPlayer.getCurrentPosition(),
                        mediaPlayer.getDuration());
            } catch (Exception ignored) {}
        }
    }

    public void stopSelfCleanly() {
        saveCurrentPosition();
        handler.removeCallbacks(sleepStopRunnable);
        sleepMinutes = 0;
        releaseMedia();
        demoteFromForeground();
        if (uiListener != null) uiListener.onServiceStopped();
        notifyMiniBar();
        stopSelf();
    }

    private void applySpeed() {
        if (isPrepared && mediaPlayer != null) {
            mediaPlayer.setSpeedAndPitch(speed, pitch);
        }
    }

    private void requestAudioFocus() {
        if (audioManager == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                if (audioFocusRequest == null) {
                    audioFocusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                            .setAudioAttributes(DolbyAudioEngine.buildMediaAudioAttributes(true))
                            .setOnAudioFocusChangeListener(focusListener)
                            .build();
                }
                audioManager.requestAudioFocus(audioFocusRequest);
            } else {
                audioManager.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
            }
        } catch (Throwable ignored) {}
    }

    private void abandonAudioFocus() {
        if (audioManager == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 26 && audioFocusRequest != null) {
                audioManager.abandonAudioFocusRequest(audioFocusRequest);
            } else {
                audioManager.abandonAudioFocus(focusListener);
            }
        } catch (Throwable ignored) {}
    }

    private void releaseMedia() {
        abandonAudioFocus();
        if (mediaPlayer != null) {
            mediaPlayer.release();
            mediaPlayer = null;
        }
        isPrepared = false;
        atmosEngine.releaseEffects();
        PartySyncManager.onLiveServiceEvent(this);
    }

    private void promoteToForeground() {
        Notification notif = buildNotification();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        } else {
            startForeground(NOTIF_ID, notif);
        }
        isForegroundStarted = true;
    }

    private void demoteFromForeground() {
        if (isForegroundStarted) {
            stopForeground(STOP_FOREGROUND_REMOVE);
            isForegroundStarted = false;
        } else if (notifManager != null) {
            notifManager.cancel(NOTIF_ID);
        }
    }

    public void refreshNotification() {
        updateNotificationAndSession();
    }

    public void setSpatial8dEnabled(boolean on) {
        if (settings != null) settings.setSpatial8dEnabled(on);
        if (atmosEngine != null) {
            atmosEngine.setSpatial8dMode(on);
            if (isPrepared && mediaPlayer != null) {
                atmosEngine.applySpeakerBalance(mediaPlayer);
            }
        }
        updateSpatial8dLoop();
    }

    public boolean isSpatial8dEnabled() {
        return settings != null && settings.isSpatial8dEnabled();
    }

    private void updateSpatial8dLoop() {
        handler.removeCallbacks(spatial8dRunnable);
        if (settings != null && settings.isSpatial8dEnabled()) {
            handler.post(spatial8dRunnable);
        }
    }

    public void refreshDolbyEffects() {
        if (atmosEngine != null) {
            atmosEngine.applyCurrentSettings();
            if (isPrepared && mediaPlayer != null) {
                atmosEngine.applySpeakerBalance(mediaPlayer);
            }
        }
        updateNotificationAndSession();
    }

    public void reapplySpeakerBalance() {
        if (atmosEngine != null && isPrepared && mediaPlayer != null) {
            atmosEngine.applySpeakerBalance(mediaPlayer);
        }
    }

    private void updateNotificationAndSession() {
        boolean playing = isPlaying();
        if (mediaSession != null) {
            try {
                long actions = PlaybackState.ACTION_PLAY
                        | PlaybackState.ACTION_PAUSE
                        | PlaybackState.ACTION_PLAY_PAUSE
                        | PlaybackState.ACTION_SKIP_TO_NEXT
                        | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                        | PlaybackState.ACTION_FAST_FORWARD
                        | PlaybackState.ACTION_REWIND
                        | PlaybackState.ACTION_SEEK_TO
                        | PlaybackState.ACTION_STOP;
                int state = playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED;
                PlaybackState pb = new PlaybackState.Builder()
                        .setActions(actions)
                        .setState(state, getCurrentPosition(), playing ? speed : 0f)
                        .build();
                mediaSession.setPlaybackState(pb);

                MediaMetadata.Builder mb = new MediaMetadata.Builder()
                        .putString(MediaMetadata.METADATA_KEY_TITLE, getCurrentTitle())
                        .putString(MediaMetadata.METADATA_KEY_ARTIST, getCurrentArtist())
                        .putString(MediaMetadata.METADATA_KEY_ALBUM, "iPlay Dolby Atmos")
                        .putLong(MediaMetadata.METADATA_KEY_DURATION, getDuration());
                if (cachedArtIndex == currentIndex && cachedArtBitmap != null && !cachedArtBitmap.isRecycled()) {
                    mb.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, cachedArtBitmap);
                }
                mediaSession.setMetadata(mb.build());
            } catch (Throwable ignored) {}
        }

        if (isForegroundStarted && notifManager != null) {
            notifManager.notify(NOTIF_ID, buildNotification());
        }
    }

    private Notification buildNotification() {
        boolean playing = isPlaying();
        Intent openIntent = new Intent(this, PlayerActivity.class);
        openIntent.putExtra(PlayerActivity.EXTRA_RECONNECT_SERVICE, true);
        openIntent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentPi = PendingIntent.getActivity(
                this, 100, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Action prevAction = new Notification.Action.Builder(
                Icon.createWithResource(this, android.R.drawable.ic_media_previous),
                "Previous",
                serviceActionPi(ACTION_PREV, 101)).build();
        Notification.Action playAction = new Notification.Action.Builder(
                Icon.createWithResource(this, playing
                        ? android.R.drawable.ic_media_pause
                        : android.R.drawable.ic_media_play),
                playing ? "Pause" : "Play",
                serviceActionPi(ACTION_TOGGLE, 102)).build();
        Notification.Action nextAction = new Notification.Action.Builder(
                Icon.createWithResource(this, android.R.drawable.ic_media_next),
                "Next",
                serviceActionPi(ACTION_NEXT, 103)).build();
        Notification.Action stopAction = new Notification.Action.Builder(
                Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
                "Close",
                serviceActionPi(ACTION_STOP, 104)).build();

        String sub = getCurrentArtist();
        if (atmosEngine != null) {
            DolbyAudioEngine.OutputRouteInfo route = atmosEngine.getActiveOutputRoute();
            if (route.isBluetooth) sub = sub + " • 🎧 " + route.deviceName;
            if (atmosEngine.isAtmosEnabled()) sub = sub + " • Dolby Atmos";
        }

        Notification.Builder nb = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        nb.setSmallIcon(playing ? android.R.drawable.ic_media_play : android.R.drawable.ic_media_pause)
                .setContentTitle(getCurrentTitle())
                .setContentText(sub)
                .setContentIntent(contentPi)
                .setOngoing(playing)
                .setOnlyAlertOnce(true)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .addAction(prevAction)
                .addAction(playAction)
                .addAction(nextAction)
                .addAction(stopAction);

        if (cachedArtIndex == currentIndex && cachedArtBitmap != null && !cachedArtBitmap.isRecycled()) {
            nb.setLargeIcon(cachedArtBitmap);
        } else {
            try {
                Bitmap logo = BitmapFactory.decodeResource(getResources(), R.drawable.ic_launcher);
                if (logo != null) nb.setLargeIcon(logo);
            } catch (Throwable ignored) {}
        }
        if (mediaSession != null) {
            nb.setStyle(new Notification.MediaStyle()
                    .setMediaSession(mediaSession.getSessionToken())
                    .setShowActionsInCompactView(0, 1, 2));
        }
        return nb.build();
    }

    private PendingIntent serviceActionPi(String action, int reqCode) {
        Intent i = new Intent(this, MusicPlaybackService.class);
        i.setAction(action);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        if (Build.VERSION.SDK_INT >= 26) {
            return PendingIntent.getForegroundService(this, reqCode, i, flags);
        }
        return PendingIntent.getService(this, reqCode, i, flags);
    }

    private void notifyPlayState(boolean playing) {
        notifyMiniBar();
        if (uiListener != null) uiListener.onPlayStateChanged(playing);
    }

    private void notifyMiniBar() {
        if (miniBarListener != null) {
            handler.post(miniBarListener);
        }
    }

    private void loadAlbumArtAsync(final int idx) {
        if (idx < 0 || idx >= queueUris.size()) return;
        final String uriStr = queueUris.get(idx);
        final long albumId = idx < queueAlbumIds.size() ? queueAlbumIds.get(idx) : 0L;
        artExecutor.execute(new Runnable() {
            @Override
            public void run() {
                Bitmap bmp = null;
                if (albumId > 0) {
                    try {
                        Uri artUri = ContentUris.withAppendedId(
                                Uri.parse("content://media/external/audio/albumart"), albumId);
                        InputStream is = getContentResolver().openInputStream(artUri);
                        if (is != null) {
                            bmp = decodeBounded(is, 256);
                            is.close();
                        }
                    } catch (Throwable ignored) {}
                }
                if (bmp == null) {
                    MediaMetadataRetriever mmr = new MediaMetadataRetriever();
                    try {
                        mmr.setDataSource(MusicPlaybackService.this, Uri.parse(uriStr));
                        byte[] data = mmr.getEmbeddedPicture();
                        if (data != null && data.length > 0) {
                            BitmapFactory.Options o = new BitmapFactory.Options();
                            o.inSampleSize = 2;
                            bmp = BitmapFactory.decodeByteArray(data, 0, data.length, o);
                        }
                    } catch (Throwable ignored) {
                    } finally {
                        try { mmr.release(); } catch (Throwable ignored) {}
                    }
                }
                final Bitmap finalBmp = bmp;
                handler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (idx == currentIndex) {
                            cachedArtIndex = idx;
                            cachedArtBitmap = finalBmp;
                            updateNotificationAndSession();
                        }
                    }
                });
            }
        });
    }

    private static Bitmap decodeBounded(InputStream is, int maxPx) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inPreferredConfig = Bitmap.Config.RGB_565;
        Bitmap raw = BitmapFactory.decodeStream(is, null, o);
        if (raw == null) return null;
        int w = raw.getWidth();
        int h = raw.getHeight();
        if (w <= maxPx && h <= maxPx) return raw;
        float s = maxPx / (float) Math.max(w, h);
        Bitmap scaled = Bitmap.createScaledBitmap(raw, Math.max(1, Math.round(w * s)),
                Math.max(1, Math.round(h * s)), true);
        if (scaled != raw) raw.recycle();
        return scaled;
    }
}
