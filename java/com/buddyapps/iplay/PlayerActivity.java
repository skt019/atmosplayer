package com.buddyapps.iplay;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.app.PictureInPictureParams;
import android.app.RemoteAction;
import android.content.BroadcastReceiver;
import android.content.ContentValues;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Insets;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SurfaceTexture;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.graphics.drawable.LayerDrawable;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.InputType;
import android.text.TextUtils;
import android.util.Rational;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Fullscreen Video & Music player with Auto-Rotation, Audio Track switcher,
 * Subtitle switcher, Dolby Atmos Studio overlay, Resume Playback, Shuffle/Repeat,
 * Speed/Aspect controls, and Brightness/Volume gestures.
 */
public class PlayerActivity extends Activity implements TextureView.SurfaceTextureListener {
    public static final String EXTRA_VIDEO_URIS = "video_uris";
    public static final String EXTRA_VIDEO_TITLES = "video_titles";
    public static final String EXTRA_VIDEO_ARTISTS = "video_artists";
    public static final String EXTRA_IS_AUDIO_FLAGS = "is_audio_flags";
    public static final String EXTRA_START_INDEX = "start_index";
    public static final String EXTRA_RECONNECT_SERVICE = "reconnect_service";
    private static final int REQ_NOTIF_PERM = 4401;
    private static final int REQ_PICK_SUB = 4402;
    private static final int REQ_PICK_LRC = 4403;
    private static final String ACTION_PIP_CONTROL = "com.buddyapps.iplay.PIP_CONTROL";
    private static final String EXTRA_PIP_CMD = "pip_cmd";
    private static final int PIP_CMD_TOGGLE = 1;
    private static final int PIP_CMD_PREV = 2;
    private static final int PIP_CMD_NEXT = 3;

    private static final int ASPECT_FIT = 0;
    private static final int ASPECT_FULL_STRETCH = 1;
    private static final int ASPECT_16_9 = 2;
    private static final int ASPECT_4_3 = 3;
    private static final String[] ASPECT_LABELS = {"Fit", "Full Stretch", "16:9", "4:3"};
    private static final float[] SPEEDS = {0.25f, 0.5f, 0.75f, 0.85f, 1.0f, 1.25f, 1.5f, 2.0f, 3.0f};

    private FrameLayout rootLayout;
    private TextureView videoTextureView;
    private Surface videoSurface;
    private boolean surfaceReady = false;
    private final Paint enhancePaint = new Paint();

    private FrameLayout musicCardView;
    private FrameLayout musicStageFrame;
    private FrameLayout musicCenterArtCard;
    private ImageView musicCenterFallbackIv;
    private ImageView musicCenterArtIv;
    private ImageView musicFallbackArtIv;
    private ImageView musicArtIv;
    private TextView musicTitleTv;
    private TextView musicArtistTv;
    private TextView musicOutputBadgeTv;
    private TextView musicFavBtn;
    private TextView topFavBtn;
    private TextView decoderChipTv;
    private TextView qualityChipTv;
    private TextView quickQualityChipTv;
    private int selectedQualityHeight = 0;
    private final List<UniversalPlayer.StreamVariant> currentStreamVariants = new ArrayList<>();
    private boolean variantsFetchInFlight = false;
    private Runnable pendingVariantAction = null;
    private TextView musicCodecPillTv;
    private HorizontalScrollView videoQuickBar;
    private boolean showRemainingTime = false;
    private boolean swipingHorizontal = false;
    private int swipeSeekTargetMs = 0;
    private int swipingVolBoostPct = 100;
    private float vinylAngle = 0f;
    private boolean spatial8dEnabled = false;
    private float spatial8dPhase = 0f;
    private TextView spatial8dBtn;
    private TextView music3dBtn;
    private TextView musicBgPlayBtn;
    private TextView musicAtmosChipTv;
    private TextView musicUpNextTv;
    private PlaylistStore playlistStore;
    private final View[] eqVisBars = new View[5];
    private float eqPulsePhase = 0f;
    private boolean requestedNotifPerm = false;
    private boolean noisyRegistered = false;
    private boolean deviceCbRegistered = false;

    private UniversalPlayer mediaPlayer;
    private DolbyAudioEngine atmosEngine;
    private SettingsStore settings;

    private final ArrayList<String> queueUris = new ArrayList<>();
    private final ArrayList<String> queueTitles = new ArrayList<>();
    private final ArrayList<String> queueArtists = new ArrayList<>();
    private final ArrayList<Boolean> queueIsAudio = new ArrayList<>();
    private final ArrayList<Long> queueAlbumIds = new ArrayList<>();
    private int currentIndex = 0;

    private boolean isPrepared = false;
    private boolean isSeeking = false;
    private boolean controlsVisible = true;
    private boolean isScreenLocked = false;
    private int aspectMode = ASPECT_FIT;
    private int speedIndex = 4; // 1.0x
    private float currentPitch = 1.0f;
    private int videoWidth = 16;
    private int videoHeight = 9;
    private int manualRotateState = 0; // 0=from settings/auto, 1=landscape, 2=portrait
    private int sleepMinutes = 0;
    private boolean stopAfterCurrentTrack = false;
    private int abLoopStartMs = -1;
    private int abLoopEndMs = -1;
    private float videoZoom = 1.0f;
    private boolean videoMirrored = false;
    private boolean hold2xActive = false;

    private LinearLayout topBar;
    private LinearLayout bottomBar;
    private LinearLayout centerControls;
    private FrameLayout overlayContainer;
    private TextView titleTv;
    private TextView queueCountTv;
    private TextView clockBatteryTv;
    private TextView atmosBadgeTv;
    private TextView moreTopBtn;
    private TextView playPauseCenterBtn;
    private TextView musicPlayPauseBtn;
    private TextView rwBtn;
    private TextView ffBtn;
    private TextView currentTimeTv;
    private TextView totalTimeTv;
    private TextView musicCurrentTimeTv;
    private TextView musicTotalTimeTv;
    private MusicWaveSeekBarView musicWaveSeekBar;
    private TextView speedBtn;
    private TextView aspectBtn;
    private TextView enhanceBtn;
    private TextView subBtn;
    private TextView pipBtn;
    private TextView sleepBtn;
    private TextView audioTrackBtn;
    private TextView repeatBtn;
    private TextView shuffleBtn;
    private LinearLayout musicInfoDeck;
    private LinearLayout bottomActionRow;
    private MusicVirtualEffectView musicVirtualView;
    private TextView gestureHudTv;
    private SwipeOsdView swipeOsdView;
    private FrameLayout seekPreviewCard;
    private ImageView seekPreviewIv;
    private TextView seekPreviewTimeTv;
    private TextView unlockBtn;
    private SeekBar seekBar;

    private final ExecutorService previewExecutor = Executors.newSingleThreadExecutor();
    private final Object previewLock = new Object();
    private MediaMetadataRetriever previewRetriever;
    private String previewRetrieverUri = "";
    private volatile int pendingPreviewMs = -1;
    private final AtomicBoolean previewWorkerRunning = new AtomicBoolean(false);
    private long lastPreviewFetchMs = 0L;
    private int lastFetchedTargetMs = -1;
    private boolean pipReceiverRegistered = false;

    private final BroadcastReceiver pipReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || !ACTION_PIP_CONTROL.equals(intent.getAction())) return;
            int cmd = intent.getIntExtra(EXTRA_PIP_CMD, 0);
            if (cmd == PIP_CMD_TOGGLE) {
                togglePlayPause();
            } else if (cmd == PIP_CMD_PREV) {
                playPrev();
            } else if (cmd == PIP_CMD_NEXT) {
                playNext(true);
            }
        }
    };

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();

    private final Runnable hideControlsRunnable = new Runnable() {
        @Override
        public void run() {
            if (isCurrentAudio()) return;
            if (isPrepared && mediaPlayer != null && mediaPlayer.isPlaying()
                    && overlayContainer.getVisibility() != View.VISIBLE) {
                setControlsVisible(false);
            }
        }
    };
    private final Runnable hideHudRunnable = new Runnable() {
        @Override public void run() { gestureHudTv.setVisibility(View.GONE); }
    };
    private final Runnable hideSwipeOsdRunnable = new Runnable() {
        @Override public void run() {
            if (swipeOsdView != null && swipeOsdView.getVisibility() == View.VISIBLE) {
                swipeOsdView.animate().alpha(0f).setDuration(180).withEndAction(new Runnable() {
                    @Override public void run() {
                        if (swipeOsdView != null && swipeOsdView.getAlpha() < 0.05f) {
                            swipeOsdView.setVisibility(View.GONE);
                        }
                    }
                }).start();
            }
        }
    };
    private final Runnable hideUnlockRunnable = new Runnable() {
        @Override public void run() {
            if (unlockBtn != null) unlockBtn.setVisibility(View.GONE);
        }
    };
    private final Runnable eqVisRunnable = new Runnable() {
        @Override
        public void run() {
            UniversalPlayer mp = activePlayer();
            if (!isForeground || !isCurrentAudio() || !activePrepared() || mp == null) return;
            boolean playing = false;
            try { playing = mp.isPlaying(); } catch (Exception ignored) {}
            if (!playing) return;
            eqPulsePhase = (eqPulsePhase + 0.28f) % 628.318f;
            if (!isServiceAudioActive() && settings.isSpatial8dEnabled()) {
                spatial8dPhase = (spatial8dPhase + 0.125f) % 628.318f;
                float s = 0.5f + 0.5f * (float) Math.sin(spatial8dPhase);
                float depth = 0.74f + 0.26f * (float) Math.cos(spatial8dPhase);
                float panL = Math.max(0.02f, Math.min(1.0f, (float) Math.pow(s, 1.45) * depth));
                float panR = Math.max(0.02f, Math.min(1.0f, (float) Math.pow(1.0f - s, 1.45) * depth));
                DolbyAudioEngine eng = activeAtmosEngine();
                eng.setSpatial8dMode(true);
                eng.setSpatialPan(panL, panR);
                eng.applyPanBalanceOnly(mp);
            }
            for (int i = 0; i < eqVisBars.length; i++) {
                View b = eqVisBars[i];
                if (b != null) {
                    int h = b.getHeight();
                    if (h > 0) b.setPivotY(h);
                    float scale = 0.28f + 0.72f * (0.35f + 0.65f * random.nextFloat());
                    b.setScaleY(scale);
                }
            }
            if (musicCenterArtCard != null) {
                float pulse = 1.0f + 0.018f * (float) Math.sin(eqPulsePhase * 1.4f);
                musicCenterArtCard.setScaleX(pulse);
                musicCenterArtCard.setScaleY(pulse);
                if (settings.getMusicVisStyle() == 3) {
                    vinylAngle = (vinylAngle + 2.8f) % 360f;
                    musicCenterArtCard.setRotation(vinylAngle);
                } else if (musicCenterArtCard.getRotation() != 0f) {
                    musicCenterArtCard.setRotation(0f);
                }
            }
            handler.postDelayed(this, 80);
        }
    };
    private final Runnable sleepStopRunnable = new Runnable() {
        @Override
        public void run() {
            sleepMinutes = 0;
            updateSleepBtnLabel();
            UniversalPlayer mp = activePlayer();
            if (activePrepared() && mp != null) {
                try {
                    if (mp.isPlaying()) {
                        mp.pause();
                        updatePlayPauseLabels();
                        showHud("Sleep Timer: Playback Paused");
                    }
                } catch (Exception ignored) {}
            }
        }
    };
    private final Runnable progressRunnable = new Runnable() {
        @Override
        public void run() {
            UniversalPlayer mp = activePlayer();
            if (!isForeground || !activePrepared() || mp == null) return;
            boolean playing = false;
            try { playing = mp.isPlaying(); } catch (Exception ignored) {}
            if (!playing) return;
            updateProgress();
            updateClockBattery(false);
            handler.postDelayed(this, 500);
        }
    };

    private final MusicPlaybackService.Listener serviceListener = new MusicPlaybackService.Listener() {
        @Override
        public void onTrackChanged(int index) {
            currentIndex = index;
            isPrepared = false;
            refreshHeaderState();
            updateModeVisibility();
        }

        @Override
        public void onPrepared(int durationMs) {
            isPrepared = true;
            if (seekBar != null) seekBar.setMax(durationMs);
            String durStr = VideoItem.formatDuration(durationMs);
            if (totalTimeTv != null) totalTimeTv.setText(durStr);
            if (musicTotalTimeTv != null) musicTotalTimeTv.setText(durStr);
            if (musicWaveSeekBar != null) musicWaveSeekBar.setProgress(0, durationMs);
            updateProgress();
            updatePlayPauseLabels();
        }

        @Override
        public void onPlayStateChanged(boolean playing) {
            updatePlayPauseLabels();
        }

        @Override
        public void onAudioRouteChanged() {
            refreshHeaderState();
        }

        @Override
        public void onSleepTimerExpired() {
            sleepMinutes = 0;
            stopAfterCurrentTrack = false;
            updateSleepBtnLabel();
            showHud("Sleep Timer: Playback Paused");
        }

        @Override
        public void onSwitchToVideo(int index) {
            playAtIndex(index);
        }

        @Override
        public void onServiceStopped() {
            if (isCurrentAudio()) {
                isPrepared = false;
                updatePlayPauseLabels();
            }
        }

        @Override
        public void onError(String message) {
            Toast.makeText(PlayerActivity.this, message, Toast.LENGTH_SHORT).show();
        }
    };

    private boolean isForeground = false;
    private long lastClockBatteryMs = 0L;
    private AudioManager audioManager;
    private AudioFocusRequest audioFocusRequest;
    private boolean pausedByAudioFocus = false;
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
                                updatePlayPauseLabels();
                            }
                        } else if (focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
                            mediaPlayer.setVolume(0.25f, 0.25f);
                        } else if (focusChange == AudioManager.AUDIOFOCUS_GAIN) {
                            atmosEngine.applySpeakerBalance(mediaPlayer);
                            if (pausedByAudioFocus && !mediaPlayer.isPlaying()) {
                                pausedByAudioFocus = false;
                                mediaPlayer.start();
                                updatePlayPauseLabels();
                            }
                        }
                    } catch (Throwable ignored) {}
                }
            };
    private float swipeStartY;
    private float swipeStartX;
    private boolean swipingVertical = false;
    private int startVolume;
    private float startBrightness;

    private final Runnable routeReattachRunnable = new Runnable() {
        @Override
        public void run() {
            UniversalPlayer mp = activePlayer();
            if (!isServiceAudioActive() && isPrepared && mp != null && atmosEngine != null) {
                atmosEngine.reattachSession();
                atmosEngine.applySpeakerBalance(mp);
            }
            refreshHeaderState();
        }
    };

    private final BroadcastReceiver noisyReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || !AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(intent.getAction())) return;
            if (settings == null || !settings.isPauseOnBluetoothDisconnect()) return;
            if (!isServiceAudioActive() && isPrepared && mediaPlayer != null) {
                try {
                    if (mediaPlayer.isPlaying()) {
                        mediaPlayer.pause();
                        updatePlayPauseLabels();
                        setControlsVisible(true);
                        showHud("🎧 Audio disconnected — Paused");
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

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        settings = new SettingsStore(this);
        playlistStore = new PlaylistStore(this);
        UiHelper.applyTheme(this);
        ThumbnailLoader.setPaused(false);
        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        atmosEngine = new DolbyAudioEngine(this);

        aspectMode = Math.max(0, Math.min(ASPECT_LABELS.length - 1, settings.getDefaultAspect()));
        currentPitch = settings.getAudioPitch();
        float defSpeed = settings.getDefaultSpeed();
        for (int i = 0; i < SPEEDS.length; i++) {
            if (Math.abs(SPEEDS[i] - defSpeed) < 0.05f) {
                speedIndex = i;
                break;
            }
        }

        boolean reconnected = parseIntent(getIntent());
        if (queueUris.isEmpty()) {
            if (getIntent() != null && getIntent().getBooleanExtra(EXTRA_RECONNECT_SERVICE, false)) {
                Intent hub = new Intent(this, MainActivity.class);
                hub.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(hub);
            } else {
                Toast.makeText(this, "No media provided", Toast.LENGTH_SHORT).show();
            }
            finish();
            return;
        }

        buildUi();
        applyConfiguredOrientation();
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(pipReceiver, new IntentFilter(ACTION_PIP_CONTROL), Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(pipReceiver, new IntentFilter(ACTION_PIP_CONTROL));
        }
        pipReceiverRegistered = true;

        try {
            IntentFilter noisyFilter = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(noisyReceiver, noisyFilter, Context.RECEIVER_EXPORTED);
            } else {
                registerReceiver(noisyReceiver, noisyFilter);
            }
            noisyRegistered = true;
        } catch (Throwable ignored) {}
        if (audioManager != null) {
            try {
                audioManager.registerAudioDeviceCallback(audioDeviceCallback, handler);
                deviceCbRegistered = true;
            } catch (Throwable ignored) {}
        }

        updateClockBattery(true);
        scheduleHideControls();
        if (reconnected) {
            MusicPlaybackService.setListener(serviceListener);
            syncFromServiceUi();
        } else if (isCurrentAudio() && mediaPlayer == null) {
            playAtIndex(currentIndex);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        UiHelper.applyTheme(this);
        ThumbnailLoader.setPaused(false);
        isForeground = true;
        if (isCurrentAudio()) {
            MusicPlaybackService.setListener(serviceListener);
            if (MusicPlaybackService.getInstance() != null && MusicPlaybackService.getInstance().hasQueue()) {
                syncFromServiceUi();
            }
        }
        refreshHeaderState();
        updateModeVisibility();
        applyConfiguredOrientation();
        applyVideoEnhanceFilter();
        updateClockBattery(true);
        UniversalPlayer mp = activePlayer();
        if (activePrepared() && mp != null) {
            try {
                DolbyAudioEngine eng = activeAtmosEngine();
                int sid = mp.getAudioSessionId();
                if (sid > 0) eng.attachToSession(sid);
                eng.applySpeakerBalance(mp);
            } catch (Exception ignored) {}
        }
        updatePlayPauseLabels();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.getBooleanExtra(EXTRA_RECONNECT_SERVICE, false)
                && MusicPlaybackService.getInstance() != null
                && MusicPlaybackService.getInstance().hasQueue()) {
            parseIntent(intent);
            MusicPlaybackService.setListener(serviceListener);
            syncFromServiceUi();
            return;
        }
        saveCurrentPosition();
        parseIntent(intent);
        if (!queueUris.isEmpty()) {
            playAtIndex(currentIndex);
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (musicStageFrame != null && isCurrentAudio()) {
            musicStageFrame.setVisibility(newConfig.screenHeightDp >= 500 ? View.VISIBLE : View.GONE);
        }
        handler.postDelayed(new Runnable() {
            @Override public void run() { updateSurfaceSize(); }
        }, 120);
    }

    private boolean parseIntent(Intent intent) {
        queueUris.clear();
        queueTitles.clear();
        queueArtists.clear();
        queueIsAudio.clear();
        queueAlbumIds.clear();
        currentIndex = 0;

        if (intent == null) return false;
        if (intent.getBooleanExtra(EXTRA_RECONNECT_SERVICE, false)
                && MusicPlaybackService.getInstance() != null
                && MusicPlaybackService.getInstance().hasQueue()) {
            MusicPlaybackService svc = MusicPlaybackService.getInstance();
            queueUris.addAll(svc.getQueueUris());
            queueTitles.addAll(svc.getQueueTitles());
            queueArtists.addAll(svc.getQueueArtists());
            queueIsAudio.addAll(svc.getQueueIsAudio());
            queueAlbumIds.addAll(svc.getQueueAlbumIds());
            currentIndex = Math.max(0, Math.min(queueUris.size() - 1, svc.getCurrentIndex()));
            float svcSpd = svc.getSpeed();
            for (int i = 0; i < SPEEDS.length; i++) {
                if (Math.abs(SPEEDS[i] - svcSpd) < 0.05f) {
                    speedIndex = i;
                    break;
                }
            }
            return true;
        }
        if (intent.getBooleanExtra("use_queue_transfer", false)
                && QueueTransfer.uris != null && !QueueTransfer.uris.isEmpty()) {
            queueUris.addAll(QueueTransfer.uris);
            if (QueueTransfer.titles != null) queueTitles.addAll(QueueTransfer.titles);
            if (QueueTransfer.artists != null) queueArtists.addAll(QueueTransfer.artists);
            if (QueueTransfer.isAudioFlags != null) {
                for (boolean b : QueueTransfer.isAudioFlags) queueIsAudio.add(b);
            }
            if (QueueTransfer.albumIds != null) {
                for (long aid : QueueTransfer.albumIds) queueAlbumIds.add(aid);
            }
            while (queueTitles.size() < queueUris.size()) queueTitles.add("Media");
            while (queueArtists.size() < queueUris.size()) queueArtists.add("Unknown Artist");
            while (queueIsAudio.size() < queueUris.size()) queueIsAudio.add(false);
            while (queueAlbumIds.size() < queueUris.size()) queueAlbumIds.add(0L);
            currentIndex = Math.max(0, Math.min(queueUris.size() - 1, QueueTransfer.startIndex));
            QueueTransfer.clear();
            return false;
        }
        ArrayList<String> uris = intent.getStringArrayListExtra(EXTRA_VIDEO_URIS);
        ArrayList<String> titles = intent.getStringArrayListExtra(EXTRA_VIDEO_TITLES);
        ArrayList<String> artists = intent.getStringArrayListExtra(EXTRA_VIDEO_ARTISTS);
        boolean[] audioFlags = intent.getBooleanArrayExtra(EXTRA_IS_AUDIO_FLAGS);

        if (uris != null && !uris.isEmpty()) {
            queueUris.addAll(uris);
            for (int i = 0; i < uris.size(); i++) {
                String u = uris.get(i);
                queueTitles.add((titles != null && i < titles.size()) ? titles.get(i) : Uri.parse(u).getLastPathSegment());
                queueArtists.add((artists != null && i < artists.size()) ? artists.get(i) : "Unknown Artist");
                boolean isAud = (audioFlags != null && i < audioFlags.length)
                        ? audioFlags[i]
                        : u.contains("/audio/");
                queueIsAudio.add(isAud);
            }
            currentIndex = Math.max(0, Math.min(uris.size() - 1,
                    intent.getIntExtra(EXTRA_START_INDEX, 0)));
        } else if (intent.getData() != null) {
            Uri u = intent.getData();
            String mime = intent.getType();
            boolean isAud = (mime != null && mime.startsWith("audio/"))
                    || u.toString().contains("/audio/")
                    || MediaRepository.isKnownAudioExtension(u.toString());
            queueUris.add(u.toString());
            String seg = u.getLastPathSegment();
            queueTitles.add(seg != null ? seg : "Media");
            queueArtists.add("Phone Audio");
            queueIsAudio.add(isAud);
        }
        return false;
    }

    private boolean isServiceAudioActive() {
        return isCurrentAudio() && MusicPlaybackService.getInstance() != null;
    }

    private UniversalPlayer activePlayer() {
        MusicPlaybackService svc = isServiceAudioActive() ? MusicPlaybackService.getInstance() : null;
        return svc != null ? svc.getMediaPlayer() : mediaPlayer;
    }

    private boolean activePrepared() {
        MusicPlaybackService svc = isServiceAudioActive() ? MusicPlaybackService.getInstance() : null;
        return svc != null ? svc.isPrepared() : isPrepared;
    }

    private DolbyAudioEngine activeAtmosEngine() {
        MusicPlaybackService svc = isServiceAudioActive() ? MusicPlaybackService.getInstance() : null;
        return svc != null ? svc.getAtmosEngine() : atmosEngine;
    }

    private void syncFromServiceUi() {
        MusicPlaybackService svc = MusicPlaybackService.getInstance();
        if (svc == null || !svc.hasQueue()) return;
        currentIndex = Math.max(0, Math.min(queueUris.size() - 1, svc.getCurrentIndex()));
        isPrepared = svc.isPrepared();
        sleepMinutes = svc.getSleepMinutes();
        updateSleepBtnLabel();
        int dur = svc.getDuration();
        if (seekBar != null && dur > 0) seekBar.setMax(dur);
        String durStr = VideoItem.formatDuration(dur);
        if (totalTimeTv != null) totalTimeTv.setText(durStr);
        if (musicTotalTimeTv != null) musicTotalTimeTv.setText(durStr);
        if (musicWaveSeekBar != null) musicWaveSeekBar.setProgress(svc.getCurrentPosition(), dur);
        if (speedBtn != null) speedBtn.setText(SPEEDS[speedIndex] + "x");
        refreshHeaderState();
        updateModeVisibility();
        updateProgress();
        updatePlayPauseLabels();
    }

    private void requestNotificationPermissionOnce() {
        if (requestedNotifPerm) return;
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestedNotifPerm = true;
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF_PERM);
        }
    }

    private void toggleBackgroundAudio() {
        boolean next = !(settings.isBackgroundAudio() && !settings.isZeroBackgroundBattery());
        settings.setBackgroundAudio(next);
        MusicPlaybackService.syncBackgroundPlaySetting(this);
        if (next) {
            requestNotificationPermissionOnce();
            showHud("🎵 Background Play ON (keeps playing outside app)");
        } else {
            showHud("Background Play OFF");
        }
        refreshHeaderState();
    }

    private boolean isCurrentAudio() {
        return currentIndex >= 0 && currentIndex < queueIsAudio.size() && queueIsAudio.get(currentIndex);
    }

    private void buildUi() {
        rootLayout = new FrameLayout(this);
        rootLayout.setBackgroundColor(Color.BLACK);

        videoTextureView = new TextureView(this);
        FrameLayout.LayoutParams svLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER);
        videoTextureView.setLayoutParams(svLp);
        videoTextureView.setSurfaceTextureListener(this);
        rootLayout.addView(videoTextureView);
        applyVideoEnhanceFilter();

        // Touch / gesture overlay (placed BELOW musicCardView so Music controls receive all taps)
        View touchLayer = new View(this);
        touchLayer.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setupTouchGestures(touchLayer);
        rootLayout.addView(touchLayer);

        // Full-Screen Atmospheric Now Playing Music Interface
        musicCardView = new FrameLayout(this);
        musicCardView.setBackgroundColor(Color.parseColor("#060912"));
        musicCardView.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        musicCardView.setVisibility(View.GONE);

        // Soft full-screen ambient backdrop artwork (blurred/dimmed tone behind scrim)
        musicFallbackArtIv = new ImageView(this);
        musicFallbackArtIv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        musicFallbackArtIv.setAlpha(0.55f);
        musicFallbackArtIv.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        String coverAssetPath = SettingsStore.STUDIO_COVERS[settings.getStudioCoverIndex()];
        Bitmap coverArt = loadAssetBitmap(coverAssetPath, 2);
        if (coverArt != null) {
            musicFallbackArtIv.setImageBitmap(coverArt);
        }
        musicCardView.addView(musicFallbackArtIv);

        musicArtIv = new ImageView(this);
        musicArtIv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        musicArtIv.setAlpha(0.50f);
        musicArtIv.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        musicCardView.addView(musicArtIv);

        // Rich midnight gradient scrim over ambient art
        View musicScrim = new View(this);
        musicScrim.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        GradientDrawable scrimGrad = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{
                        Color.argb(215, 6, 9, 18),
                        Color.argb(120, 10, 15, 32),
                        Color.argb(200, 6, 9, 18),
                        Color.argb(250, 5, 7, 14)
                });
        musicScrim.setBackground(scrimGrad);
        musicCardView.addView(musicScrim);

        // Vertical Stage + Frosted Glass Info Deck container (never overlaps on any screen height)
        LinearLayout musicBodyCol = new LinearLayout(this);
        musicBodyCol.setOrientation(LinearLayout.VERTICAL);
        musicBodyCol.setPadding(0, UiHelper.dp(this, 72), 0, 0);
        musicBodyCol.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Flexible Center Stage: 3D Soundstage Visualizer orbiting framed Album Art Card
        musicStageFrame = new FrameLayout(this);
        musicStageFrame.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        musicVirtualView = new MusicVirtualEffectView(this);
        musicVirtualView.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        musicStageFrame.addView(musicVirtualView);

        final int artSizePx = UiHelper.dp(this, 158);
        final float artRadius = UiHelper.dp(this, 79);
        musicCenterArtCard = new FrameLayout(this);
        FrameLayout.LayoutParams artCardLp = new FrameLayout.LayoutParams(artSizePx, artSizePx, Gravity.CENTER);
        musicCenterArtCard.setLayoutParams(artCardLp);
        musicCenterArtCard.setBackground(UiHelper.borderedRectPx(
                this, Color.parseColor("#11172B"), Color.argb(160, 56, 189, 248), 2, 79));
        musicCenterArtCard.setElevation(UiHelper.dp(this, 16));
        musicCenterArtCard.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), artRadius);
            }
        });
        musicCenterArtCard.setClipToOutline(true);

        musicCenterFallbackIv = new ImageView(this);
        musicCenterFallbackIv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        musicCenterFallbackIv.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (coverArt != null) {
            musicCenterFallbackIv.setImageBitmap(coverArt);
        }
        musicCenterArtCard.addView(musicCenterFallbackIv);

        musicCenterArtIv = new ImageView(this);
        musicCenterArtIv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        musicCenterArtIv.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        musicCenterArtCard.addView(musicCenterArtIv);
        musicCenterArtCard.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int nextVis = (settings.getMusicVisStyle() + 1) % 4;
                settings.setMusicVisStyle(nextVis);
                if (musicVirtualView != null) musicVirtualView.setVisStyle(nextVis);
                if (nextVis != 3 && musicCenterArtCard != null) musicCenterArtCard.setRotation(0f);
                String[] vNames = {"7.1 Orbit Stage", "Neon Spectrum Halo", "Pulse Rings", "Vinyl Turntable"};
                showHud("🌊 Visual: " + vNames[nextVis]);
            }
        });
        musicStageFrame.addView(musicCenterArtCard);

        musicCodecPillTv = new TextView(this);
        musicCodecPillTv.setText("🎵 Dolby Atmos 7.1 • Tap Art for Visual");
        musicCodecPillTv.setTextColor(Color.parseColor("#E2E8F0"));
        musicCodecPillTv.setTextSize(10.5f);
        musicCodecPillTv.setTypeface(null, Typeface.BOLD);
        musicCodecPillTv.setPadding(UiHelper.dp(this, 12), UiHelper.dp(this, 4),
                UiHelper.dp(this, 12), UiHelper.dp(this, 4));
        musicCodecPillTv.setBackground(UiHelper.borderedRectPx(
                this, Color.argb(175, 13, 18, 34), Color.argb(90, 56, 189, 248), 1, 14));
        FrameLayout.LayoutParams mcpLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        mcpLp.bottomMargin = UiHelper.dp(this, 8);
        musicCodecPillTv.setLayoutParams(mcpLp);
        musicCodecPillTv.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showLyricsAndCodecDialog(); }
        });
        musicStageFrame.addView(musicCodecPillTv);

        musicBodyCol.addView(musicStageFrame);

        // Frosted Glass Bottom-Docked Info + Visualizer + 3D Sound + Wave Progress Bar + Transport Deck
        musicInfoDeck = new LinearLayout(this);
        musicInfoDeck.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable deckBg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Color.argb(205, 13, 18, 34), Color.argb(248, 6, 9, 17)});
        deckBg.setCornerRadii(new float[]{
                UiHelper.dp(this, 26), UiHelper.dp(this, 26),
                UiHelper.dp(this, 26), UiHelper.dp(this, 26),
                0, 0, 0, 0
        });
        deckBg.setStroke(UiHelper.dp(this, 1), Color.argb(55, 56, 189, 248));
        musicInfoDeck.setBackground(deckBg);
        musicInfoDeck.setPadding(UiHelper.dp(this, 20), UiHelper.dp(this, 16),
                UiHelper.dp(this, 20), UiHelper.dp(this, 22));
        musicInfoDeck.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Now Playing pill + smooth EQ wave + Live Bluetooth Output Device badge
        LinearLayout npRow = new LinearLayout(this);
        npRow.setOrientation(LinearLayout.HORIZONTAL);
        npRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView npTag = UiHelper.makeBadge(this, "NOW PLAYING", UiHelper.ACCENT_DIM, UiHelper.ACCENT);
        npRow.addView(npTag);

        LinearLayout eqVisRow = new LinearLayout(this);
        eqVisRow.setOrientation(LinearLayout.HORIZONTAL);
        eqVisRow.setGravity(Gravity.CENTER_VERTICAL | Gravity.BOTTOM);
        LinearLayout.LayoutParams eqLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, UiHelper.dp(this, 20));
        eqLp.leftMargin = UiHelper.dp(this, 10);
        eqVisRow.setLayoutParams(eqLp);
        for (int i = 0; i < eqVisBars.length; i++) {
            View bar = new View(this);
            bar.setBackground(UiHelper.roundRectPx(this, (i % 2 == 0) ? UiHelper.ACCENT : UiHelper.PURPLE, 3));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    UiHelper.dp(this, 3), UiHelper.dp(this, 18));
            if (i > 0) blp.leftMargin = UiHelper.dp(this, 3);
            bar.setLayoutParams(blp);
            bar.setPivotY(UiHelper.dp(this, 18));
            bar.setScaleY(0.45f);
            eqVisBars[i] = bar;
            eqVisRow.addView(bar);
        }
        npRow.addView(eqVisRow);

        View npSpacer = new View(this);
        npSpacer.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        npRow.addView(npSpacer);

        musicOutputBadgeTv = new TextView(this);
        musicOutputBadgeTv.setTextSize(10.5f);
        musicOutputBadgeTv.setTypeface(null, Typeface.BOLD);
        musicOutputBadgeTv.setSingleLine(true);
        musicOutputBadgeTv.setEllipsize(TextUtils.TruncateAt.END);
        musicOutputBadgeTv.setMaxWidth(UiHelper.dp(this, 155));
        musicOutputBadgeTv.setPadding(UiHelper.dp(this, 10), UiHelper.dp(this, 4),
                UiHelper.dp(this, 10), UiHelper.dp(this, 4));
        musicOutputBadgeTv.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showAtmosOverlay(); }
        });
        npRow.addView(musicOutputBadgeTv);
        musicInfoDeck.addView(npRow);

        // Title + Artist + 1-tap Favourite Star row
        LinearLayout metaRow = new LinearLayout(this);
        metaRow.setOrientation(LinearLayout.HORIZONTAL);
        metaRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams mrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mrLp.topMargin = UiHelper.dp(this, 10);
        metaRow.setLayoutParams(mrLp);

        LinearLayout titleArtistCol = new LinearLayout(this);
        titleArtistCol.setOrientation(LinearLayout.VERTICAL);
        titleArtistCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        musicTitleTv = new TextView(this);
        musicTitleTv.setTextColor(Color.WHITE);
        musicTitleTv.setTextSize(21);
        musicTitleTv.setTypeface(null, Typeface.BOLD);
        musicTitleTv.setGravity(Gravity.START);
        musicTitleTv.setMaxLines(2);
        musicTitleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleArtistCol.addView(musicTitleTv);

        musicArtistTv = new TextView(this);
        musicArtistTv.setTextColor(Color.parseColor("#CBD5E1"));
        musicArtistTv.setTextSize(14);
        musicArtistTv.setGravity(Gravity.START);
        musicArtistTv.setSingleLine(true);
        musicArtistTv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams maLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        maLp.topMargin = UiHelper.dp(this, 4);
        musicArtistTv.setLayoutParams(maLp);
        titleArtistCol.addView(musicArtistTv);
        metaRow.addView(titleArtistCol);

        musicFavBtn = new TextView(this);
        musicFavBtn.setText("☆");
        musicFavBtn.setTextSize(26);
        musicFavBtn.setTextColor(Color.WHITE);
        musicFavBtn.setGravity(Gravity.CENTER);
        musicFavBtn.setPadding(UiHelper.dp(this, 10), UiHelper.dp(this, 8),
                UiHelper.dp(this, 6), UiHelper.dp(this, 8));
        musicFavBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleCurrentFavourite(); }
        });
        metaRow.addView(musicFavBtn);

        TextView musicProBtn = new TextView(this);
        musicProBtn.setText("⋮");
        musicProBtn.setTextSize(22);
        musicProBtn.setTextColor(Color.parseColor("#CBD5E1"));
        musicProBtn.setGravity(Gravity.CENTER);
        musicProBtn.setPadding(UiHelper.dp(this, 8), UiHelper.dp(this, 8),
                UiHelper.dp(this, 4), UiHelper.dp(this, 8));
        musicProBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showPlayerMoreMenu(v); }
        });
        metaRow.addView(musicProBtn);
        musicInfoDeck.addView(metaRow);

        // Quick Pro Music Studio Strip (Mood/Speed+Pitch, Lyrics+Codec, Visual Style, Queue)
        HorizontalScrollView musicProScroll = new HorizontalScrollView(this);
        musicProScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout.LayoutParams mpsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mpsLp.topMargin = UiHelper.dp(this, 10);
        musicProScroll.setLayoutParams(mpsLp);

        LinearLayout musicProRow = new LinearLayout(this);
        musicProRow.setOrientation(LinearLayout.HORIZONTAL);
        musicProRow.setGravity(Gravity.CENTER_VERTICAL);
        musicProRow.addView(makeKmpChip("🎛 Mood & Pitch", new View.OnClickListener() {
            @Override public void onClick(View v) { showMoodSpeedPitchDialog(); }
        }));
        musicProRow.addView(makeKmpChip("🎤 Lyrics & Info", new View.OnClickListener() {
            @Override public void onClick(View v) { showLyricsAndCodecDialog(); }
        }));
        musicProRow.addView(makeKmpChip("🌊 Visual Mode", new View.OnClickListener() {
            @Override public void onClick(View v) {
                int nextVis = (settings.getMusicVisStyle() + 1) % 4;
                settings.setMusicVisStyle(nextVis);
                if (musicVirtualView != null) musicVirtualView.setVisStyle(nextVis);
                if (nextVis != 3 && musicCenterArtCard != null) musicCenterArtCard.setRotation(0f);
                String[] vNames = {"7.1 Orbit Stage", "Neon Spectrum Halo", "Pulse Rings", "Vinyl Turntable"};
                showHud("🌊 Visual: " + vNames[nextVis]);
            }
        }));
        spatial8dBtn = makeKmpChip("🌌 8D Orbit", new View.OnClickListener() {
            @Override public void onClick(View v) { toggle8dOrbit(); }
        });
        musicProRow.addView(spatial8dBtn);
        musicProRow.addView(makeKmpChip("⏱ Sleep", new View.OnClickListener() {
            @Override public void onClick(View v) { showSleepTimerDialog(); }
        }));
        musicProRow.addView(makeKmpChip("☰ Queue", new View.OnClickListener() {
            @Override public void onClick(View v) { showQueueOverlay(); }
        }));
        musicProRow.addView(makeKmpChip("📡 Sync Share", new View.OnClickListener() {
            @Override public void onClick(View v) { openMusicShareFromPlayer(); }
        }));
        musicProScroll.addView(musicProRow);
        musicInfoDeck.addView(musicProScroll);

        // Action Pills Row: [ 🎧 3D Sound: ON/OFF ]  [ ⚡ Music • 8/8 ch ]
        LinearLayout actionPillsRow = new LinearLayout(this);
        actionPillsRow.setOrientation(LinearLayout.HORIZONTAL);
        actionPillsRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams apLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        apLp.topMargin = UiHelper.dp(this, 12);
        actionPillsRow.setLayoutParams(apLp);

        music3dBtn = new TextView(this);
        music3dBtn.setTextSize(12);
        music3dBtn.setTypeface(null, Typeface.BOLD);
        music3dBtn.setGravity(Gravity.CENTER);
        music3dBtn.setPadding(UiHelper.dp(this, 14), UiHelper.dp(this, 8),
                UiHelper.dp(this, 14), UiHelper.dp(this, 8));
        music3dBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggle3dSound(); }
        });
        actionPillsRow.addView(music3dBtn);

        musicAtmosChipTv = new TextView(this);
        musicAtmosChipTv.setTextSize(11);
        musicAtmosChipTv.setTypeface(null, Typeface.BOLD);
        musicAtmosChipTv.setGravity(Gravity.CENTER);
        musicAtmosChipTv.setSingleLine(true);
        musicAtmosChipTv.setEllipsize(TextUtils.TruncateAt.END);
        musicAtmosChipTv.setTextColor(Color.WHITE);
        musicAtmosChipTv.setBackground(UiHelper.borderedRectPx(
                this, Color.argb(185, 20, 25, 38), UiHelper.BORDER_SUBTLE, 1, 18));
        musicAtmosChipTv.setPadding(UiHelper.dp(this, 12), UiHelper.dp(this, 8),
                UiHelper.dp(this, 12), UiHelper.dp(this, 8));
        LinearLayout.LayoutParams acLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        acLp.leftMargin = UiHelper.dp(this, 8);
        musicAtmosChipTv.setLayoutParams(acLp);
        musicAtmosChipTv.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showAtmosOverlay(); }
        });
        actionPillsRow.addView(musicAtmosChipTv);

        TextView coverPillBtn = new TextView(this);
        coverPillBtn.setText("🎨");
        coverPillBtn.setTextSize(13);
        coverPillBtn.setGravity(Gravity.CENTER);
        coverPillBtn.setBackground(UiHelper.borderedRectPx(
                this, Color.argb(185, 20, 25, 38), UiHelper.BORDER_SUBTLE, 1, 18));
        coverPillBtn.setPadding(UiHelper.dp(this, 11), UiHelper.dp(this, 7),
                UiHelper.dp(this, 11), UiHelper.dp(this, 7));
        LinearLayout.LayoutParams cpLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cpLp.leftMargin = UiHelper.dp(this, 8);
        coverPillBtn.setLayoutParams(cpLp);
        coverPillBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showStudioCoverGalleryDialog(); }
        });
        actionPillsRow.addView(coverPillBtn);
        musicInfoDeck.addView(actionPillsRow);

        LinearLayout upNextRow = new LinearLayout(this);
        upNextRow.setOrientation(LinearLayout.HORIZONTAL);
        upNextRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams unLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        unLp.topMargin = UiHelper.dp(this, 10);
        upNextRow.setLayoutParams(unLp);

        musicUpNextTv = new TextView(this);
        musicUpNextTv.setTextColor(Color.parseColor("#CBD5E1"));
        musicUpNextTv.setTextSize(11);
        musicUpNextTv.setGravity(Gravity.START);
        musicUpNextTv.setSingleLine(true);
        musicUpNextTv.setEllipsize(TextUtils.TruncateAt.END);
        musicUpNextTv.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        upNextRow.addView(musicUpNextTv);

        musicBgPlayBtn = new TextView(this);
        musicBgPlayBtn.setTextSize(10.5f);
        musicBgPlayBtn.setTypeface(null, Typeface.BOLD);
        musicBgPlayBtn.setGravity(Gravity.CENTER);
        musicBgPlayBtn.setSingleLine(true);
        musicBgPlayBtn.setPadding(UiHelper.dp(this, 10), UiHelper.dp(this, 5),
                UiHelper.dp(this, 10), UiHelper.dp(this, 5));
        LinearLayout.LayoutParams bgLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bgLp.leftMargin = UiHelper.dp(this, 8);
        musicBgPlayBtn.setLayoutParams(bgLp);
        musicBgPlayBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleBackgroundAudio(); }
        });
        upNextRow.addView(musicBgPlayBtn);
        musicInfoDeck.addView(upNextRow);

        // Music Progress Bar with live Up & Down Virtual Effect (placed directly above Prev / Pause / Next)
        LinearLayout musicProgressRow = new LinearLayout(this);
        musicProgressRow.setOrientation(LinearLayout.HORIZONTAL);
        musicProgressRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams mpRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mpRowLp.topMargin = UiHelper.dp(this, 14);
        musicProgressRow.setLayoutParams(mpRowLp);

        musicCurrentTimeTv = new TextView(this);
        musicCurrentTimeTv.setText("0:00");
        musicCurrentTimeTv.setTextColor(Color.WHITE);
        musicCurrentTimeTv.setTextSize(11.5f);
        musicCurrentTimeTv.setTypeface(null, Typeface.BOLD);
        musicCurrentTimeTv.setMinWidth(UiHelper.dp(this, 36));
        musicProgressRow.addView(musicCurrentTimeTv);

        musicWaveSeekBar = new MusicWaveSeekBarView(this, new MusicWaveSeekBarView.SeekCb() {
            @Override
            public void onSeekPreview(int posMs) {
                isSeeking = true;
                String posStr = VideoItem.formatDuration(posMs);
                if (musicCurrentTimeTv != null) musicCurrentTimeTv.setText(posStr);
                if (currentTimeTv != null) currentTimeTv.setText(posStr);
                String tot = musicTotalTimeTv != null ? musicTotalTimeTv.getText().toString() : "0:00";
                showHud(posStr + " / " + tot);
            }

            @Override
            public void onSeekCommit(int posMs) {
                isSeeking = false;
                if (isServiceAudioActive()) {
                    MusicPlaybackService.getInstance().seekTo(posMs);
                } else if (isPrepared && mediaPlayer != null) {
                    mediaPlayer.seekTo(posMs);
                    notifyPartySyncFromPlayer(mediaPlayer.isPlaying(), posMs);
                }
                updateProgress();
            }
        });
        LinearLayout.LayoutParams mwLp = new LinearLayout.LayoutParams(
                0, UiHelper.dp(this, 40), 1f);
        mwLp.leftMargin = UiHelper.dp(this, 8);
        mwLp.rightMargin = UiHelper.dp(this, 8);
        musicWaveSeekBar.setLayoutParams(mwLp);
        musicProgressRow.addView(musicWaveSeekBar);

        musicTotalTimeTv = new TextView(this);
        musicTotalTimeTv.setText("0:00");
        musicTotalTimeTv.setTextColor(Color.parseColor("#CBD5E1"));
        musicTotalTimeTv.setTextSize(11.5f);
        musicTotalTimeTv.setGravity(Gravity.END);
        musicTotalTimeTv.setMinWidth(UiHelper.dp(this, 36));
        musicProgressRow.addView(musicTotalTimeTv);
        musicInfoDeck.addView(musicProgressRow);

        // Upper Circular Icon Transport Deck for Music (YouTube Music / Spotify style)
        LinearLayout musicTransportRow = new LinearLayout(this);
        musicTransportRow.setOrientation(LinearLayout.HORIZONTAL);
        musicTransportRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams mtDeckLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mtDeckLp.topMargin = UiHelper.dp(this, 14);
        musicTransportRow.setLayoutParams(mtDeckLp);

        shuffleBtn = makeCircleBtn("🔀", 42, 15);
        shuffleBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                settings.setShuffle(!settings.isShuffle());
                refreshHeaderState();
                showHud("Shuffle " + (settings.isShuffle() ? "ON" : "OFF"));
            }
        });
        musicTransportRow.addView(shuffleBtn);

        TextView mPrevBtn = makeCircleBtn("⏮", 48, 18);
        LinearLayout.LayoutParams mpLp = (LinearLayout.LayoutParams) mPrevBtn.getLayoutParams();
        mpLp.leftMargin = UiHelper.dp(this, 14);
        mPrevBtn.setLayoutParams(mpLp);
        mPrevBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { playPrev(); }
        });
        musicTransportRow.addView(mPrevBtn);

        musicPlayPauseBtn = makeCircleBtn("❚❚", 66, 22);
        GradientDrawable playGrad = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{UiHelper.ACCENT, Color.parseColor("#818CF8")});
        playGrad.setCornerRadius(UiHelper.dp(this, 33));
        musicPlayPauseBtn.setBackground(playGrad);
        musicPlayPauseBtn.setElevation(UiHelper.dp(this, 8));
        musicPlayPauseBtn.setTextColor(Color.BLACK);
        LinearLayout.LayoutParams mppLp = (LinearLayout.LayoutParams) musicPlayPauseBtn.getLayoutParams();
        mppLp.leftMargin = UiHelper.dp(this, 16);
        mppLp.rightMargin = UiHelper.dp(this, 16);
        musicPlayPauseBtn.setLayoutParams(mppLp);
        musicPlayPauseBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { togglePlayPause(); }
        });
        musicTransportRow.addView(musicPlayPauseBtn);

        TextView mNextBtn = makeCircleBtn("⏭", 48, 18);
        LinearLayout.LayoutParams mnLp = (LinearLayout.LayoutParams) mNextBtn.getLayoutParams();
        mnLp.rightMargin = UiHelper.dp(this, 14);
        mNextBtn.setLayoutParams(mnLp);
        mNextBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { playNext(true); }
        });
        musicTransportRow.addView(mNextBtn);

        repeatBtn = makeCircleBtn("🔁", 42, 15);
        repeatBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { cycleRepeatMode(); }
        });
        musicTransportRow.addView(repeatBtn);
        musicInfoDeck.addView(musicTransportRow);

        musicBodyCol.addView(musicInfoDeck);
        musicCardView.addView(musicBodyCol);
        rootLayout.addView(musicCardView);

        // Top Bar with cinema top-down gradient scrim (uncluttered so title never wraps/crops)
        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Color.argb(235, 6, 8, 14), Color.argb(140, 6, 8, 14), Color.TRANSPARENT}));
        topBar.setPadding(UiHelper.dp(this, 8), UiHelper.dp(this, 26),
                UiHelper.dp(this, 8), UiHelper.dp(this, 14));
        topBar.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        TextView backBtn = makeTopIconBtn(GLYPH_BACK, Color.WHITE);
        backBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        topBar.addView(backBtn);

        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tbLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tbLp.leftMargin = UiHelper.dp(this, 6);
        tbLp.rightMargin = UiHelper.dp(this, 6);
        titleBox.setLayoutParams(tbLp);

        titleTv = new TextView(this);
        titleTv.setTextColor(Color.WHITE);
        titleTv.setTextSize(14);
        titleTv.setTypeface(null, Typeface.BOLD);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleBox.addView(titleTv);

        LinearLayout subRow = new LinearLayout(this);
        subRow.setOrientation(LinearLayout.HORIZONTAL);
        queueCountTv = new TextView(this);
        queueCountTv.setTextColor(Color.parseColor("#CBD5E1"));
        queueCountTv.setTextSize(11);
        queueCountTv.setSingleLine(true);
        subRow.addView(queueCountTv);

        clockBatteryTv = new TextView(this);
        clockBatteryTv.setTextColor(UiHelper.ACCENT);
        clockBatteryTv.setTextSize(11);
        clockBatteryTv.setSingleLine(true);
        LinearLayout.LayoutParams cbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cbLp.leftMargin = UiHelper.dp(this, 8);
        clockBatteryTv.setLayoutParams(cbLp);
        subRow.addView(clockBatteryTv);
        titleBox.addView(subRow);
        topBar.addView(titleBox);

        decoderChipTv = new TextView(this);
        decoderChipTv.setText("HW");
        decoderChipTv.setTextSize(10.5f);
        decoderChipTv.setTypeface(null, Typeface.BOLD);
        decoderChipTv.setTextColor(Color.WHITE);
        decoderChipTv.setSingleLine(true);
        decoderChipTv.setPadding(UiHelper.dp(this, 8), UiHelper.dp(this, 5),
                UiHelper.dp(this, 8), UiHelper.dp(this, 5));
        decoderChipTv.setBackground(UiHelper.borderedRectPx(
                this, Color.argb(175, 16, 22, 38), Color.argb(120, 129, 140, 248), 1, 12));
        LinearLayout.LayoutParams decLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        decLp.rightMargin = UiHelper.dp(this, 5);
        decoderChipTv.setLayoutParams(decLp);
        decoderChipTv.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { cycleDecoderMode(); }
        });
        topBar.addView(decoderChipTv);

        qualityChipTv = new TextView(this);
        qualityChipTv.setText("Auto");
        qualityChipTv.setTextSize(10.5f);
        qualityChipTv.setTypeface(null, Typeface.BOLD);
        qualityChipTv.setTextColor(Color.WHITE);
        qualityChipTv.setSingleLine(true);
        qualityChipTv.setPadding(UiHelper.dp(this, 8), UiHelper.dp(this, 5),
                UiHelper.dp(this, 8), UiHelper.dp(this, 5));
        qualityChipTv.setBackground(UiHelper.borderedRectPx(
                this, Color.argb(175, 16, 22, 38), UiHelper.ACCENT_DIM, 1, 12));
        LinearLayout.LayoutParams qLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qLp.rightMargin = UiHelper.dp(this, 5);
        qualityChipTv.setLayoutParams(qLp);
        qualityChipTv.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showVideoQualityDialog(); }
        });
        topBar.addView(qualityChipTv);

        atmosBadgeTv = new TextView(this);
        atmosBadgeTv.setTextSize(11);
        atmosBadgeTv.setTypeface(null, Typeface.BOLD);
        atmosBadgeTv.setSingleLine(true);
        atmosBadgeTv.setPadding(UiHelper.dp(this, 9), UiHelper.dp(this, 6),
                UiHelper.dp(this, 9), UiHelper.dp(this, 6));
        atmosBadgeTv.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showAtmosOverlay(); }
        });
        topBar.addView(atmosBadgeTv);

        pipBtn = makeTopIconBtn(GLYPH_PIP, Color.parseColor("#38BDF8"));
        pipBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { enterVideoPipMode(); }
        });
        topBar.addView(pipBtn);

        topFavBtn = makeTopIconBtn(GLYPH_STAR_OUTLINE, Color.parseColor("#FBBF24"));
        topFavBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleCurrentFavourite(); }
        });
        topBar.addView(topFavBtn);

        sleepBtn = makeTopIconBtn(GLYPH_SLEEP, Color.parseColor("#C084FC"));
        sleepBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showSleepTimerDialog(); }
        });
        topBar.addView(sleepBtn);

        TextView queueBtn = makeTopIconBtn(GLYPH_QUEUE, Color.parseColor("#34D399"));
        queueBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showQueueOverlay(); }
        });
        topBar.addView(queueBtn);

        moreTopBtn = makeTopIconBtn(GLYPH_MORE, Color.parseColor("#F472B6"));
        moreTopBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showPlayerMoreMenu(v); }
        });
        topBar.addView(moreTopBtn);
        rootLayout.addView(topBar);

        // KMPlayer Signature Scrollable Frosted Quick Tools Ribbon right below TopBar
        videoQuickBar = new HorizontalScrollView(this);
        videoQuickBar.setHorizontalScrollBarEnabled(false);
        FrameLayout.LayoutParams vqbLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        vqbLp.topMargin = UiHelper.dp(this, 68);
        videoQuickBar.setLayoutParams(vqbLp);

        LinearLayout vqRow = new LinearLayout(this);
        vqRow.setOrientation(LinearLayout.HORIZONTAL);
        vqRow.setPadding(UiHelper.dp(this, 10), UiHelper.dp(this, 2),
                UiHelper.dp(this, 10), UiHelper.dp(this, 2));
        quickQualityChipTv = makeKmpChip("📺 Quality", new View.OnClickListener() {
            @Override public void onClick(View v) { showVideoQualityDialog(); }
        });
        vqRow.addView(quickQualityChipTv);
        vqRow.addView(makeKmpChip("🔍 Zoom", new View.OnClickListener() {
            @Override public void onClick(View v) { showZoomMirrorDialog(); }
        }));
        vqRow.addView(makeKmpChip("🪞 Mirror", new View.OnClickListener() {
            @Override public void onClick(View v) {
                videoMirrored = !videoMirrored;
                applyVideoTransform();
                showHud(videoMirrored ? "🪞 Mirror ON" : "Mirror Normal");
            }
        }));
        vqRow.addView(makeKmpChip("📸 Snap", new View.OnClickListener() {
            @Override public void onClick(View v) { captureVideoFrame(); }
        }));
        vqRow.addView(makeKmpChip("🔁 A-B", new View.OnClickListener() {
            @Override public void onClick(View v) { handleAbLoopTap(); }
        }));
        vqRow.addView(makeKmpChip("🎧 Audio Only", new View.OnClickListener() {
            @Override public void onClick(View v) { switchVideoToAudioOnly(); }
        }));
        vqRow.addView(makeKmpChip("🔖 Marks", new View.OnClickListener() {
            @Override public void onClick(View v) { showBookmarksDialog(); }
        }));
        vqRow.addView(makeKmpChip("⏱ Step", new View.OnClickListener() {
            @Override public void onClick(View v) { showJumpAndFrameDialog(); }
        }));
        vqRow.addView(makeKmpChip("📂 +Sub", new View.OnClickListener() {
            @Override public void onClick(View v) { openSubtitlePicker(); }
        }));
        vqRow.addView(makeKmpChip("🔄 Sync", new View.OnClickListener() {
            @Override public void onClick(View v) { showSyncDelayDialog(); }
        }));
        videoQuickBar.addView(vqRow);
        rootLayout.addView(videoQuickBar);

        // YouTube-Style Center Video Transport Deck (Prev, -10s, Play/Pause, +10s, Next)
        centerControls = new LinearLayout(this);
        centerControls.setOrientation(LinearLayout.HORIZONTAL);
        centerControls.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams ccLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        centerControls.setLayoutParams(ccLp);

        TextView vPrevBtn = makeCircleIconBtn(GLYPH_PREV, 48, false);
        vPrevBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { playPrev(); }
        });
        centerControls.addView(vPrevBtn);

        int step = settings.getSeekStepSec();
        rwBtn = makeSkipCircleBtn(GLYPH_REW10, "-" + step + "s", 52);
        LinearLayout.LayoutParams rwLp = (LinearLayout.LayoutParams) rwBtn.getLayoutParams();
        rwLp.leftMargin = UiHelper.dp(this, 12);
        rwBtn.setLayoutParams(rwLp);
        rwBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { seekBy(-settings.getSeekStepSec() * 1000); }
        });
        centerControls.addView(rwBtn);

        playPauseCenterBtn = makeCircleIconBtn(GLYPH_PAUSE, 68, true);
        LinearLayout.LayoutParams ppLp = (LinearLayout.LayoutParams) playPauseCenterBtn.getLayoutParams();
        ppLp.leftMargin = UiHelper.dp(this, 16);
        ppLp.rightMargin = UiHelper.dp(this, 16);
        playPauseCenterBtn.setLayoutParams(ppLp);
        playPauseCenterBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { togglePlayPause(); }
        });
        centerControls.addView(playPauseCenterBtn);

        ffBtn = makeSkipCircleBtn(GLYPH_FWD10, "+" + step + "s", 52);
        LinearLayout.LayoutParams ffLp = (LinearLayout.LayoutParams) ffBtn.getLayoutParams();
        ffLp.rightMargin = UiHelper.dp(this, 12);
        ffBtn.setLayoutParams(ffLp);
        ffBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { seekBy(settings.getSeekStepSec() * 1000); }
        });
        centerControls.addView(ffBtn);

        TextView vNextBtn = makeCircleIconBtn(GLYPH_NEXT, 48, false);
        vNextBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { playNext(true); }
        });
        centerControls.addView(vNextBtn);
        rootLayout.addView(centerControls);

        // Gesture HUD
        gestureHudTv = new TextView(this);
        gestureHudTv.setTextColor(Color.WHITE);
        gestureHudTv.setTextSize(14);
        gestureHudTv.setTypeface(null, Typeface.BOLD);
        gestureHudTv.setPadding(UiHelper.dp(this, 16), UiHelper.dp(this, 8),
                UiHelper.dp(this, 16), UiHelper.dp(this, 8));
        gestureHudTv.setBackground(UiHelper.roundRectPx(this, Color.argb(215, 20, 25, 38), 16));
        gestureHudTv.setVisibility(View.GONE);
        FrameLayout.LayoutParams hudLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        hudLp.topMargin = UiHelper.dp(this, 96);
        gestureHudTv.setLayoutParams(hudLp);
        rootLayout.addView(gestureHudTv);

        // Graphical Volume & Brightness OSD card
        swipeOsdView = new SwipeOsdView(this);
        FrameLayout.LayoutParams osdLp = new FrameLayout.LayoutParams(
                UiHelper.dp(this, 82), UiHelper.dp(this, 214), Gravity.CENTER);
        swipeOsdView.setLayoutParams(osdLp);
        swipeOsdView.setVisibility(View.GONE);
        rootLayout.addView(swipeOsdView);

        // YouTube-style Video Frame Preview Card shown while dragging seekbar
        seekPreviewCard = new FrameLayout(this);
        seekPreviewCard.setBackground(UiHelper.borderedRectPx(
                this, Color.parseColor("#0A0E19"), UiHelper.ACCENT, 2, 12));
        seekPreviewCard.setElevation(UiHelper.dp(this, 10));
        final float pvRadius = UiHelper.dp(this, 12);
        seekPreviewCard.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), pvRadius);
            }
        });
        seekPreviewCard.setClipToOutline(true);
        FrameLayout.LayoutParams spcLp = new FrameLayout.LayoutParams(
                UiHelper.dp(this, 164), UiHelper.dp(this, 96), Gravity.BOTTOM | Gravity.START);
        spcLp.bottomMargin = UiHelper.dp(this, 104);
        seekPreviewCard.setLayoutParams(spcLp);
        seekPreviewCard.setVisibility(View.GONE);

        seekPreviewIv = new ImageView(this);
        seekPreviewIv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        seekPreviewIv.setBackgroundColor(Color.parseColor("#0B101D"));
        seekPreviewIv.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        seekPreviewCard.addView(seekPreviewIv);

        View pvScrim = new View(this);
        pvScrim.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{Color.argb(220, 4, 6, 12), Color.TRANSPARENT}));
        FrameLayout.LayoutParams pvsLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiHelper.dp(this, 36), Gravity.BOTTOM);
        pvScrim.setLayoutParams(pvsLp);
        seekPreviewCard.addView(pvScrim);

        seekPreviewTimeTv = new TextView(this);
        seekPreviewTimeTv.setText("0:00");
        seekPreviewTimeTv.setTextColor(Color.WHITE);
        seekPreviewTimeTv.setTextSize(12);
        seekPreviewTimeTv.setTypeface(null, Typeface.BOLD);
        seekPreviewTimeTv.setPadding(UiHelper.dp(this, 8), UiHelper.dp(this, 2),
                UiHelper.dp(this, 8), UiHelper.dp(this, 4));
        seekPreviewTimeTv.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        seekPreviewCard.addView(seekPreviewTimeTv);
        rootLayout.addView(seekPreviewCard);

        // KMPlayer Pro Frosted Glass Bottom Bar (Seekbar + Remaining toggle + 6 KMP Controls)
        bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable kmpBottomBg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Color.argb(226, 12, 18, 34), Color.argb(248, 5, 8, 15)});
        kmpBottomBg.setCornerRadii(new float[]{
                UiHelper.dp(this, 22), UiHelper.dp(this, 22),
                UiHelper.dp(this, 22), UiHelper.dp(this, 22),
                0, 0, 0, 0
        });
        kmpBottomBg.setStroke(UiHelper.dp(this, 1), UiHelper.withAlpha(UiHelper.ACCENT, 88));
        bottomBar.setBackground(kmpBottomBg);
        bottomBar.setElevation(UiHelper.dp(this, 12));
        bottomBar.setPadding(UiHelper.dp(this, 14), UiHelper.dp(this, 12),
                UiHelper.dp(this, 14), UiHelper.dp(this, 18));
        bottomBar.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));

        LinearLayout seekRow = new LinearLayout(this);
        seekRow.setOrientation(LinearLayout.HORIZONTAL);
        seekRow.setGravity(Gravity.CENTER_VERTICAL);

        currentTimeTv = new TextView(this);
        currentTimeTv.setText("0:00");
        currentTimeTv.setTextColor(Color.WHITE);
        currentTimeTv.setTextSize(12);
        seekRow.addView(currentTimeTv);

        seekBar = new SeekBar(this);
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sbLp.leftMargin = UiHelper.dp(this, 8);
        sbLp.rightMargin = UiHelper.dp(this, 8);
        seekBar.setLayoutParams(sbLp);
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (fromUser && activePrepared()) {
                    String posStr = VideoItem.formatDuration(progress);
                    currentTimeTv.setText(posStr);
                    if (!isCurrentAudio()) {
                        showSeekPreview(sb, progress);
                    } else {
                        showHud(posStr + " / " + totalTimeTv.getText());
                    }
                }
            }
            @Override
            public void onStartTrackingTouch(SeekBar sb) {
                isSeeking = true;
                handler.removeCallbacks(hideControlsRunnable);
                if (!isCurrentAudio() && activePrepared()) {
                    gestureHudTv.setVisibility(View.GONE);
                    showSeekPreview(sb, sb.getProgress());
                }
            }
            @Override
            public void onStopTrackingTouch(SeekBar sb) {
                isSeeking = false;
                hideSeekPreview();
                if (isServiceAudioActive()) {
                    MusicPlaybackService.getInstance().seekTo(sb.getProgress());
                } else if (isPrepared && mediaPlayer != null) {
                    mediaPlayer.seekTo(sb.getProgress());
                }
                scheduleHideControls();
            }
        });
        seekRow.addView(seekBar);

        totalTimeTv = new TextView(this);
        totalTimeTv.setText("0:00");
        totalTimeTv.setTextColor(Color.parseColor("#CBD5E1"));
        totalTimeTv.setTextSize(12);
        totalTimeTv.setPadding(UiHelper.dp(this, 4), UiHelper.dp(this, 2),
                UiHelper.dp(this, 4), UiHelper.dp(this, 2));
        totalTimeTv.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                showRemainingTime = !showRemainingTime;
                updateProgress();
                showHud(showRemainingTime ? "Showing Remaining Time" : "Showing Total Duration");
            }
        });
        seekRow.addView(totalTimeTv);

        aspectBtn = new TextView(this);
        aspectBtn.setText("⛶ " + ASPECT_LABELS[aspectMode]);
        aspectBtn.setTextColor(Color.WHITE);
        aspectBtn.setTextSize(11);
        aspectBtn.setTypeface(null, Typeface.BOLD);
        aspectBtn.setPadding(UiHelper.dp(this, 8), UiHelper.dp(this, 4),
                UiHelper.dp(this, 6), UiHelper.dp(this, 4));
        aspectBtn.setBackground(UiHelper.borderedRectPx(
                this, Color.argb(150, 25, 32, 48), UiHelper.BORDER_SUBTLE, 1, 10));
        LinearLayout.LayoutParams asLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        asLp.leftMargin = UiHelper.dp(this, 8);
        aspectBtn.setLayoutParams(asLp);
        aspectBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { cycleAspect(); }
        });
        seekRow.addView(aspectBtn);
        bottomBar.addView(seekRow);

        // KMPlayer 6-Action Transport Strip (Lock, Rotate, Audio Track, Subtitles, Speed Sheet, Enhance HD)
        bottomActionRow = new LinearLayout(this);
        LinearLayout btnRow = bottomActionRow;
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brLp.topMargin = UiHelper.dp(this, 8);
        btnRow.setLayoutParams(brLp);

        TextView lockActionBtn = makePremiumBottomAction(GLYPH_LOCK, "Lock", Color.parseColor("#FBBF24"));
        lockActionBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setScreenLocked(true); }
        });
        btnRow.addView(lockActionBtn);

        TextView rotateActionBtn = makePremiumBottomAction(GLYPH_ROTATE, "Rotate", Color.parseColor("#38BDF8"));
        rotateActionBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { cycleOrientation(); }
        });
        btnRow.addView(rotateActionBtn);

        audioTrackBtn = makePremiumBottomAction(GLYPH_AUDIO, "Audio", Color.parseColor("#C084FC"));
        audioTrackBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showAudioAndSubtitleDialog(); }
        });
        btnRow.addView(audioTrackBtn);

        subBtn = makePremiumBottomAction(GLYPH_SUB, "CC", Color.parseColor("#34D399"));
        subBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showSubtitleTrackDialog(); }
        });
        btnRow.addView(subBtn);

        speedBtn = makePremiumBottomAction(GLYPH_SPEED, SPEEDS[speedIndex] + "x", Color.parseColor("#FB923C"));
        speedBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showVideoSpeedSheet(); }
        });
        btnRow.addView(speedBtn);

        enhanceBtn = makePremiumBottomAction(GLYPH_ENHANCE, "HD", Color.parseColor("#F472B6"));
        enhanceBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showVideoEnhanceOverlay(); }
        });
        btnRow.addView(enhanceBtn);
        bottomBar.addView(btnRow);
        rootLayout.addView(bottomBar);

        // Floating Unlock button (shown when screen is locked)
        unlockBtn = new TextView(this);
        unlockBtn.setText("🔒 Screen Locked · Tap to Unlock");
        unlockBtn.setTextColor(Color.WHITE);
        unlockBtn.setTextSize(13);
        unlockBtn.setTypeface(null, Typeface.BOLD);
        unlockBtn.setPadding(UiHelper.dp(this, 16), UiHelper.dp(this, 10),
                UiHelper.dp(this, 16), UiHelper.dp(this, 10));
        unlockBtn.setBackground(UiHelper.borderedRectPx(
                this, Color.argb(220, 16, 20, 31), UiHelper.ACCENT, 1, 20));
        FrameLayout.LayoutParams ulLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        ulLp.bottomMargin = UiHelper.dp(this, 32);
        unlockBtn.setLayoutParams(ulLp);
        unlockBtn.setVisibility(View.GONE);
        unlockBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setScreenLocked(false); }
        });
        rootLayout.addView(unlockBtn);

        // Overlay container
        overlayContainer = new FrameLayout(this);
        overlayContainer.setBackgroundColor(Color.argb(180, 0, 0, 0));
        overlayContainer.setVisibility(View.GONE);
        overlayContainer.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { hideOverlay(); }
        });
        rootLayout.addView(overlayContainer);

        rootLayout.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int top = 0;
                int bottom = 0;
                int left = 0;
                int right = 0;
                if (Build.VERSION.SDK_INT >= 30) {
                    Insets sys = insets.getInsets(
                            WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                    top = sys.top;
                    bottom = sys.bottom;
                    left = sys.left;
                    right = sys.right;
                } else {
                    top = insets.getSystemWindowInsetTop();
                    bottom = insets.getSystemWindowInsetBottom();
                }
                if (topBar != null) {
                    topBar.setPadding(
                            left + UiHelper.dp(PlayerActivity.this, 8),
                            top + UiHelper.dp(PlayerActivity.this, 8),
                            right + UiHelper.dp(PlayerActivity.this, 8),
                            UiHelper.dp(PlayerActivity.this, 10));
                }
                if (videoQuickBar != null) {
                    FrameLayout.LayoutParams qLp = (FrameLayout.LayoutParams) videoQuickBar.getLayoutParams();
                    qLp.topMargin = top + UiHelper.dp(PlayerActivity.this, 56);
                    qLp.leftMargin = left;
                    qLp.rightMargin = right;
                    videoQuickBar.setLayoutParams(qLp);
                }
                if (bottomBar != null) {
                    bottomBar.setPadding(
                            left + UiHelper.dp(PlayerActivity.this, 12),
                            UiHelper.dp(PlayerActivity.this, 12),
                            right + UiHelper.dp(PlayerActivity.this, 12),
                            bottom + UiHelper.dp(PlayerActivity.this, 12));
                }
                if (musicInfoDeck != null) {
                    musicInfoDeck.setPadding(
                            left + UiHelper.dp(PlayerActivity.this, 20),
                            UiHelper.dp(PlayerActivity.this, 12),
                            right + UiHelper.dp(PlayerActivity.this, 20),
                            bottom + UiHelper.dp(PlayerActivity.this, 24));
                }
                return insets;
            }
        });
        setContentView(rootLayout);
        UiHelper.enableFullDisplayWindow(this);
        rootLayout.requestApplyInsets();
        rootLayout.post(new Runnable() {
            @Override public void run() { hideSystemBars(); }
        });
        refreshHeaderState();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemBars();
    }

    private void showPlayerMoreMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        if (!isCurrentAudio()) {
            menu.getMenu().add(0, 1, 0, "⟳  Rotate Screen");
            menu.getMenu().add(0, 2, 1, "🔒  Lock Screen");
            menu.getMenu().add(0, 3, 2, "✨  Video Enhance HD");
            menu.getMenu().add(0, 9, 3, "📸  Capture HD Frame");
            menu.getMenu().add(0, 10, 4, "🔍  Zoom & Mirror (" + String.format(Locale.US, "%.1fx", videoZoom) + (videoMirrored ? " Flip" : "") + ")");
            menu.getMenu().add(0, 11, 5, "⏱  Jump / Frame Step");
            menu.getMenu().add(0, 12, 6, "🔖  Video Bookmarks");
            menu.getMenu().add(0, 6, 7, "🎧  Listen Audio Only");
            menu.getMenu().add(0, 17, 7, "📂  Load Subtitle (.srt/.ass)");
            menu.getMenu().add(0, 18, 7, "🔄  Subtitle & Audio Delay Sync");
            menu.getMenu().add(0, 19, 7, "📑  Video Chapters");
            if (isCurrentIptvStream()) {
                menu.getMenu().add(0, 22, 7, "📺  Video Quality (" + (selectedQualityHeight > 0 ? selectedQualityHeight + "p" : "Auto") + ")");
            }
        } else {
            menu.getMenu().add(0, 7, 1, "🎨  Studio Covers (25)");
            menu.getMenu().add(0, 13, 2, "🎛  Mood, Speed & Pitch");
            menu.getMenu().add(0, 14, 3, "🎤  Lyrics & Codec Info");
            menu.getMenu().add(0, 15, 4, "🌊  Switch Visualizer Style");
            menu.getMenu().add(0, 21, 5, settings.isSpatial8dEnabled() ? "🌌  8D Spatial Orbit (ON)" : "🌌  8D Spatial Orbit");
            menu.getMenu().add(0, 23, 6, "📡  Music Share (Wi-Fi / Bluetooth)");
        }
        String favLabel = isCurrentFav() ? "★  Remove from Favourite" : "☆  Add to Favourite";
        menu.getMenu().add(0, 16, 7, favLabel);
        menu.getMenu().add(0, 20, 7, "📤  Share Media");
        String abLabel = abLoopStartMs < 0
                ? "🔁  A-B Loop (Set Point A)"
                : (abLoopEndMs < 0 ? "🔁  A-B Loop (Set Point B)" : "🔁  Clear A-B Loop");
        menu.getMenu().add(0, 8, 8, abLabel);
        menu.getMenu().add(0, 4, 9, "⏱  Sleep Timer" + (stopAfterCurrentTrack ? " (End of Track)" : (sleepMinutes > 0 ? " (" + sleepMinutes + "m)" : "")));
        menu.getMenu().add(0, 5, 10, "⚙  Player Settings");
        menu.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            @Override
            public boolean onMenuItemClick(MenuItem item) {
                int id = item.getItemId();
                if (id == 1) cycleOrientation();
                else if (id == 2) setScreenLocked(true);
                else if (id == 3) showVideoEnhanceOverlay();
                else if (id == 4) showSleepTimerDialog();
                else if (id == 5) startActivity(new Intent(PlayerActivity.this, SettingsActivity.class));
                else if (id == 6) switchVideoToAudioOnly();
                else if (id == 7) showStudioCoverGalleryDialog();
                else if (id == 8) handleAbLoopTap();
                else if (id == 9) captureVideoFrame();
                else if (id == 10) showZoomMirrorDialog();
                else if (id == 11) showJumpAndFrameDialog();
                else if (id == 12) showBookmarksDialog();
                else if (id == 13) showMoodSpeedPitchDialog();
                else if (id == 14) showLyricsAndCodecDialog();
                else if (id == 15) {
                    int nextVis = (settings.getMusicVisStyle() + 1) % 4;
                    settings.setMusicVisStyle(nextVis);
                    if (musicVirtualView != null) musicVirtualView.setVisStyle(nextVis);
                    if (nextVis != 3 && musicCenterArtCard != null) musicCenterArtCard.setRotation(0f);
                    String[] vNames = {"7.1 Orbit Stage", "Neon Spectrum Halo", "Pulse Rings", "Vinyl Turntable"};
                    showHud("🌊 Visual: " + vNames[nextVis]);
                } else if (id == 16) {
                    toggleCurrentFavourite();
                } else if (id == 17) {
                    openSubtitlePicker();
                } else if (id == 18) {
                    showSyncDelayDialog();
                } else if (id == 19) {
                    showChaptersDialog();
                } else if (id == 20) {
                    shareCurrentMedia();
                } else if (id == 21) {
                    toggle8dOrbit();
                } else if (id == 22) {
                    showVideoQualityDialog();
                } else if (id == 23) {
                    openMusicShareFromPlayer();
                }
                return true;
            }
        });
        menu.show();
    }

    private void openMusicShareFromPlayer() {
        List<VideoItem> list = buildShareTrackList();
        PartySyncManager.setHostPlaybackDelegate(playerShareDelegate);
        PartyShareDialogHelper.showDialog(this, list, currentIndex);
    }

    private List<VideoItem> buildShareTrackList() {
        List<VideoItem> list = new ArrayList<>();
        for (int i = 0; i < queueUris.size(); i++) {
            boolean isAud = i < queueIsAudio.size() ? queueIsAudio.get(i) : true;
            if (!isAud) continue;
            VideoItem item = new VideoItem();
            item.isAudio = true;
            item.uriString = queueUris.get(i);
            item.title = i < queueTitles.size() ? queueTitles.get(i) : "Music";
            item.artist = i < queueArtists.size() ? queueArtists.get(i) : "Unknown";
            item.albumId = i < queueAlbumIds.size() ? queueAlbumIds.get(i) : 0L;
            list.add(item);
        }
        return list;
    }

    private void notifyPartySyncFromPlayer(boolean playing, long posMs) {
        if (!isCurrentAudio()) return;
        PartySyncManager.setHostPlaybackDelegate(playerShareDelegate);
        List<VideoItem> tracks = buildShareTrackList();
        if (!tracks.isEmpty()) {
            int mappedIdx = Math.max(0, Math.min(tracks.size() - 1, currentIndex));
            PartySyncManager.onLivePlayerEvent(tracks, mappedIdx, playing, posMs);
        }
    }

    private final PartySyncManager.HostPlaybackDelegate playerShareDelegate =
            new PartySyncManager.HostPlaybackDelegate() {
                @Override public void onTogglePlayPause() { runOnUiThread(new Runnable() { @Override public void run() { togglePlayPause(); } }); }
                @Override public void onNext() { runOnUiThread(new Runnable() { @Override public void run() { playNext(true); } }); }
                @Override public void onPrev() { runOnUiThread(new Runnable() { @Override public void run() { playPrev(); } }); }
                @Override public void onSeekTo(final long posMs) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (isPrepared && mediaPlayer != null) {
                                mediaPlayer.seekTo((int) posMs);
                                notifyPartySyncFromPlayer(mediaPlayer.isPlaying(), posMs);
                            }
                        }
                    });
                }
            };

    private void showStudioCoverGalleryDialog() {
        final String[] labels = {
                "Dolby Atmos Default", "Liquid Glass Aurora", "Aurora Vinyl", "Cyberwave Synth",
                "Crimson Cinema", "Emerald Zen", "Cosmic Nebula", "Obsidian Gold",
                "Sunset Synth", "Midnight Sapphire", "Violet Prism", "Neon Tokyo",
                "Solar Flare", "Arctic Crystal", "Ruby Velvet", "Jade Lotus",
                "Cobalt Atmos", "Rose Quartz", "Eclipse Halo", "Electric Lime",
                "Amber Lounge", "Deep Ocean", "Platinum Frost", "Midnight Bloom", "Velvet Indigo"
        };
        int cur = settings.getStudioCoverIndex();
        new AlertDialog.Builder(this)
                .setTitle("🎨 Select HD Studio Cover (" + labels.length + ")")
                .setSingleChoiceItems(labels, cur, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        settings.setStudioCoverIndex(which);
                        Bitmap bmp = loadAssetBitmap(SettingsStore.STUDIO_COVERS[which], 2);
                        if (bmp != null) {
                            if (musicFallbackArtIv != null) musicFallbackArtIv.setImageBitmap(bmp);
                            if (musicCenterFallbackIv != null) musicCenterFallbackIv.setImageBitmap(bmp);
                        }
                        dialog.dismiss();
                        showHud("🎨 " + labels[which]);
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void applyVideoTransform() {
        if (videoTextureView == null) return;
        videoTextureView.setScaleX((videoMirrored ? -1f : 1f) * videoZoom);
        videoTextureView.setScaleY(videoZoom);
    }

    @SuppressWarnings("deprecation")
    private void captureVideoFrame() {
        if (isCurrentAudio() || videoTextureView == null || !surfaceReady) return;
        final Bitmap bmp = videoTextureView.getBitmap();
        if (bmp == null) {
            Toast.makeText(this, "No frame available to capture", Toast.LENGTH_SHORT).show();
            return;
        }
        showHud("📸 Frame Captured!");
        previewExecutor.execute(new Runnable() {
            @Override
            public void run() {
                boolean saved = false;
                String fileName = "iPlay_" + System.currentTimeMillis() + ".jpg";
                try {
                    if (Build.VERSION.SDK_INT >= 29) {
                        ContentValues cv = new ContentValues();
                        cv.put(MediaStore.Images.Media.DISPLAY_NAME, fileName);
                        cv.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
                        cv.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/iPlay");
                        cv.put(MediaStore.Images.Media.IS_PENDING, 1);
                        Uri uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
                        if (uri != null) {
                            try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                                if (out != null) bmp.compress(Bitmap.CompressFormat.JPEG, 94, out);
                            }
                            ContentValues done = new ContentValues();
                            done.put(MediaStore.Images.Media.IS_PENDING, 0);
                            getContentResolver().update(uri, done, null, null);
                            saved = true;
                        }
                    } else {
                        File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "iPlay");
                        if (!dir.exists()) dir.mkdirs();
                        File f = new File(dir, fileName);
                        try (OutputStream out = new FileOutputStream(f)) {
                            bmp.compress(Bitmap.CompressFormat.JPEG, 94, out);
                        }
                        MediaScannerConnection.scanFile(PlayerActivity.this, new String[]{f.getAbsolutePath()}, new String[]{"image/jpeg"}, null);
                        saved = true;
                    }
                } catch (Throwable ignored) {
                } finally {
                    try { bmp.recycle(); } catch (Throwable ignored) {}
                }
                final boolean ok = saved;
                handler.post(new Runnable() {
                    @Override public void run() {
                        Toast.makeText(PlayerActivity.this,
                                ok ? "Saved HD Snapshot to Pictures/iPlay" : "Failed to save snapshot",
                                Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });
    }

    private void showZoomMirrorDialog() {
        String[] opts = {
                "Zoom 1.0x (Default)",
                "Zoom 1.25x",
                "Zoom 1.5x",
                "Zoom 2.0x",
                "Zoom 2.5x",
                (videoMirrored ? "✓ Mirror Flip ON (Tap to Disable)" : "⇄ Mirror / Flip Horizontal"),
                "Reset Zoom & Mirror"
        };
        new AlertDialog.Builder(this)
                .setTitle("🔍 Video Zoom & Mirror")
                .setItems(opts, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) videoZoom = 1.0f;
                        else if (which == 1) videoZoom = 1.25f;
                        else if (which == 2) videoZoom = 1.5f;
                        else if (which == 3) videoZoom = 2.0f;
                        else if (which == 4) videoZoom = 2.5f;
                        else if (which == 5) videoMirrored = !videoMirrored;
                        else { videoZoom = 1.0f; videoMirrored = false; }
                        applyVideoTransform();
                        showHud("🔍 " + String.format(Locale.US, "%.2fx", videoZoom) + (videoMirrored ? " • Mirror ON" : ""));
                    }
                })
                .show();
    }

    private void showJumpAndFrameDialog() {
        final UniversalPlayer mp = activePlayer();
        if (!activePrepared() || mp == null) return;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = UiHelper.dp(this, 16);
        box.setPadding(pad, UiHelper.dp(this, 10), pad, UiHelper.dp(this, 6));

        LinearLayout stepRow = new LinearLayout(this);
        stepRow.setOrientation(LinearLayout.HORIZONTAL);
        String[] sLabs = {"◀ -1 Frame", "+1 Frame ▶", "-30s", "+30s"};
        final int[] deltas = {-42, 42, -30000, 30000};
        for (int i = 0; i < 4; i++) {
            final int d = deltas[i];
            TextView pill = UiHelper.makePill(this, sLabs[i], false);
            pill.setTextSize(11);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = UiHelper.dp(this, 5);
            pill.setLayoutParams(lp);
            pill.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    seekBy(d);
                    showHud((d > 0 ? "+" : "") + (Math.abs(d) < 1000 ? d + "ms" : (d / 1000) + "s"));
                }
            });
            stepRow.addView(pill);
        }
        box.addView(stepRow);

        final EditText et = new EditText(this);
        et.setHint("Jump to MM:SS or total seconds (e.g. 12:30)");
        et.setSingleLine(true);
        LinearLayout.LayoutParams eLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        eLp.topMargin = UiHelper.dp(this, 12);
        box.addView(et, eLp);

        new AlertDialog.Builder(this)
                .setTitle("⏱ Jump to Time & Frame Step")
                .setView(box)
                .setPositiveButton("Jump", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        String txt = et.getText().toString().trim();
                        if (txt.isEmpty()) return;
                        try {
                            int sec = 0;
                            String[] parts = txt.split(":");
                            for (String part : parts) {
                                sec = sec * 60 + Integer.parseInt(part.trim());
                            }
                            int target = Math.max(0, Math.min(mp.getDuration(), sec * 1000));
                            mp.seekTo(target);
                            updateProgress();
                            showHud("⏱ " + VideoItem.formatDuration(target));
                        } catch (Exception e) {
                            Toast.makeText(PlayerActivity.this, "Use MM:SS or seconds", Toast.LENGTH_SHORT).show();
                        }
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void showBookmarksDialog() {
        if (currentIndex < 0 || currentIndex >= queueUris.size()) return;
        final String uri = queueUris.get(currentIndex);
        final UniversalPlayer mp = activePlayer();
        final List<String> bms = settings.getVideoBookmarks(uri);
        List<String> items = new ArrayList<>();
        items.add("➕ Save Bookmark at Current Time");
        for (String bm : bms) {
            int bar = bm.indexOf('|');
            int ms = bar > 0 ? Integer.parseInt(bm.substring(0, bar)) : 0;
            String lbl = bar > 0 ? bm.substring(bar + 1) : "Bookmark";
            items.add("🔖 " + VideoItem.formatDuration(ms) + " • " + lbl);
        }
        if (!bms.isEmpty()) items.add("🗑 Clear All Bookmarks");
        final String[] arr = items.toArray(new String[0]);

        new AlertDialog.Builder(this)
                .setTitle("🔖 Video Bookmarks")
                .setItems(arr, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) {
                            int pos = (activePrepared() && mp != null) ? Math.max(0, mp.getCurrentPosition()) : 0;
                            settings.addVideoBookmark(uri, pos, "Scene " + (bms.size() + 1));
                            showHud("🔖 Bookmark saved at " + VideoItem.formatDuration(pos));
                        } else if (!bms.isEmpty() && which == arr.length - 1) {
                            settings.clearVideoBookmarks(uri);
                            showHud("Bookmarks cleared");
                        } else {
                            int idx = which - 1;
                            if (idx >= 0 && idx < bms.size() && activePrepared() && mp != null) {
                                int bar = bms.get(idx).indexOf('|');
                                int ms = bar > 0 ? Integer.parseInt(bms.get(idx).substring(0, bar)) : 0;
                                if (isServiceAudioActive()) MusicPlaybackService.getInstance().seekTo(ms);
                                else mp.seekTo(ms);
                                updateProgress();
                                showHud("🔖 " + VideoItem.formatDuration(ms));
                            }
                        }
                    }
                })
                .show();
    }

    private void showMoodSpeedPitchDialog() {
        String[] presets = {
                "Normal (1.0x Speed • 1.0x Pitch)",
                "🌙 Slowed + Reverb (0.85x • Warm Pitch • Hall)",
                "⚡ Nightcore (1.18x Speed • High Pitch)",
                "🎙 Deep Vocal (0.94x Speed • Deep Pitch)",
                "⏩ Fast 1.25x (Clean Pitch)",
                "⏩ Turbo 1.5x (Clean Pitch)"
        };
        new AlertDialog.Builder(this)
                .setTitle("🎛 Speed, Pitch & Mood Studio")
                .setItems(presets, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        DolbyAudioEngine eng = activeAtmosEngine();
                        float spd = 1.0f;
                        float pch = 1.0f;
                        if (which == 1) {
                            spd = 0.85f;
                            pch = 0.90f;
                            eng.setAtmosEnabled(true);
                            eng.setReverbIndex(2); // Hall Reverb
                        } else if (which == 2) {
                            spd = 1.18f;
                            pch = 1.16f;
                            eng.setReverbIndex(0);
                        } else if (which == 3) {
                            spd = 0.94f;
                            pch = 0.86f;
                            eng.setReverbIndex(1);
                        } else if (which == 4) {
                            spd = 1.25f;
                            pch = 1.0f;
                            eng.setReverbIndex(0);
                        } else if (which == 5) {
                            spd = 1.50f;
                            pch = 1.0f;
                            eng.setReverbIndex(0);
                        } else {
                            eng.setReverbIndex(0);
                        }
                        currentPitch = pch;
                        settings.setAudioPitch(pch);
                        if (isServiceAudioActive()) {
                            MusicPlaybackService.getInstance().setPlaybackSpeed(spd);
                            MusicPlaybackService.getInstance().setPlaybackPitch(pch);
                        } else {
                            applyDirectSpeedPitch(spd, pch);
                        }
                        refreshHeaderState();
                        showHud("🎛 Speed " + spd + "x • Pitch " + pch + "x");
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void showLyricsAndCodecDialog() {
        if (currentIndex < 0 || currentIndex >= queueUris.size()) return;
        final String uriStr = queueUris.get(currentIndex);
        final String title = queueTitles.get(currentIndex);
        final String artist = currentIndex < queueArtists.size() ? queueArtists.get(currentIndex) : "Unknown";

        StringBuilder info = new StringBuilder();
        info.append("Track: ").append(title).append("\nArtist: ").append(artist);
        UniversalPlayer active = activePlayer();
        if (active != null && active.isPrepared()) {
            info.append("\n").append(active.getDetailedCodecInfo());
        }
        MediaExtractor mex = new MediaExtractor();
        String foundPath = null;
        if (!UniversalPlayer.isHttpStream(uriStr)) {
            try {
                Uri u = Uri.parse(uriStr);
                if ("file".equalsIgnoreCase(u.getScheme())) foundPath = u.getPath();
                mex.setDataSource(this, u, null);
                for (int i = 0; i < mex.getTrackCount(); i++) {
                    MediaFormat fmt = mex.getTrackFormat(i);
                    String mime = fmt.getString(MediaFormat.KEY_MIME);
                    if (mime != null && mime.startsWith("audio/")) {
                        int sr = fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE) ? fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) : 0;
                        int ch = fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT) ? fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : 0;
                        int br = fmt.containsKey(MediaFormat.KEY_BIT_RATE) ? fmt.getInteger(MediaFormat.KEY_BIT_RATE) : 0;
                        info.append("\nCodec: ").append(mime.replace("audio/", "").toUpperCase(Locale.US));
                        if (sr > 0) info.append(" • ").append(sr).append(" Hz");
                        if (ch > 0) info.append(" • ").append(ch == 2 ? "Stereo (2ch)" : (ch == 1 ? "Mono" : ch + "ch"));
                        if (br > 0) info.append(" • ").append(br / 1000).append(" kbps");
                        break;
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                try { mex.release(); } catch (Throwable ignored) {}
            }
        } else {
            try { mex.release(); } catch (Throwable ignored) {}
        }

        // Look for matching .lrc lyrics file alongside audio path
        String lrcText = null;
        if (foundPath != null) {
            int dot = foundPath.lastIndexOf('.');
            if (dot > 0) {
                File lrcFile = new File(foundPath.substring(0, dot) + ".lrc");
                if (lrcFile.exists() && lrcFile.length() > 0 && lrcFile.length() < 200_000) {
                    try (BufferedReader br = new BufferedReader(new FileReader(lrcFile))) {
                        StringBuilder sb = new StringBuilder();
                        String ln;
                        while ((ln = br.readLine()) != null) sb.append(ln).append("\n");
                        lrcText = sb.toString().trim();
                    } catch (Throwable ignored) {}
                }
            }
        }

        info.append("\n\n--- Lyrics ---\n");
        info.append(lrcText != null && !lrcText.isEmpty()
                ? lrcText
                : "No local .lrc lyric file found beside this song.\nTap 'Load .lrc File' below to browse lyrics from phone.");

        new AlertDialog.Builder(this)
                .setTitle("🎤 Lyrics & Audio Specs")
                .setMessage(info.toString())
                .setNeutralButton("Load .lrc File", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        openLyricsPicker();
                    }
                })
                .setPositiveButton("Close", null)
                .show();
    }

    private void toggle8dOrbit() {
        boolean next = !settings.isSpatial8dEnabled();
        settings.setSpatial8dEnabled(next);
        spatial8dEnabled = next;
        MusicPlaybackService svc = MusicPlaybackService.getInstance();
        if (svc != null && isServiceAudioActive()) {
            svc.setSpatial8dEnabled(next);
        } else {
            DolbyAudioEngine eng = activeAtmosEngine();
            eng.setSpatial8dMode(next);
            if (!next) eng.setSpatialPan(1.0f, 1.0f);
            UniversalPlayer mp = activePlayer();
            if (mp != null) eng.applySpeakerBalance(mp);
            if (next) {
                handler.removeCallbacks(eqVisRunnable);
                handler.post(eqVisRunnable);
            }
        }
        refreshHeaderState();
        showHud(next ? "🌌 8D Spatial Orbit Active (360° Headstage)" : "🌌 8D Spatial Orbit Off");
    }

    private void openLyricsPicker() {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            startActivityForResult(intent, REQ_PICK_LRC);
        } catch (Throwable t) {
            Toast.makeText(this, "No file picker available", Toast.LENGTH_SHORT).show();
        }
    }

    private void showChaptersDialog() {
        UniversalPlayer mp = activePlayer();
        final List<UniversalPlayer.TrackOption> chaps = (mp != null) ? mp.getChapters() : new ArrayList<UniversalPlayer.TrackOption>();
        if (chaps.isEmpty()) {
            Toast.makeText(this, "No embedded chapters in this video", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[chaps.size()];
        int sel = 0;
        for (int i = 0; i < chaps.size(); i++) {
            labels[i] = chaps.get(i).label;
            if (chaps.get(i).selected) sel = i;
        }
        new AlertDialog.Builder(this)
                .setTitle("📑 Video Chapters (" + chaps.size() + ")")
                .setSingleChoiceItems(labels, sel, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        UniversalPlayer p = activePlayer();
                        if (p != null && p.jumpToChapter(chaps.get(which).id)) {
                            showHud("📑 " + chaps.get(which).label);
                        }
                        dialog.dismiss();
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void shareCurrentMedia() {
        if (currentIndex < 0 || currentIndex >= queueUris.size()) return;
        try {
            String uriStr = queueUris.get(currentIndex);
            String title = queueTitles.get(currentIndex);
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType(isCurrentAudio() ? "audio/*" : "video/*");
            share.putExtra(Intent.EXTRA_STREAM, Uri.parse(uriStr));
            share.putExtra(Intent.EXTRA_SUBJECT, title);
            share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(share, "Share " + title));
        } catch (Throwable t) {
            Toast.makeText(this, "Could not share media", Toast.LENGTH_SHORT).show();
        }
    }

    private void cycleStudioCover() {
        int next = (settings.getStudioCoverIndex() + 1) % SettingsStore.STUDIO_COVERS.length;
        settings.setStudioCoverIndex(next);
        Bitmap bmp = loadAssetBitmap(SettingsStore.STUDIO_COVERS[next], 2);
        if (bmp != null) {
            if (musicFallbackArtIv != null) musicFallbackArtIv.setImageBitmap(bmp);
            if (musicCenterFallbackIv != null) musicCenterFallbackIv.setImageBitmap(bmp);
        }
        showHud("🎨 Studio Cover #" + (next + 1));
    }

    private void switchVideoToAudioOnly() {
        if (currentIndex < 0 || currentIndex >= queueIsAudio.size() || isCurrentAudio()) return;
        queueIsAudio.set(currentIndex, true);
        playAtIndex(currentIndex);
        showHud("🎧 Audio-Only Background Mode");
    }

    private void handleAbLoopTap() {
        UniversalPlayer mp = activePlayer();
        if (!activePrepared() || mp == null) return;
        int pos = Math.max(0, mp.getCurrentPosition());
        if (abLoopStartMs < 0) {
            abLoopStartMs = pos;
            abLoopEndMs = -1;
            showHud("🔁 Point A set at " + VideoItem.formatDuration(pos));
        } else if (abLoopEndMs < 0) {
            if (pos <= abLoopStartMs + 1000) {
                Toast.makeText(this, "Point B must be after Point A", Toast.LENGTH_SHORT).show();
                return;
            }
            abLoopEndMs = pos;
            showHud("🔁 Looping " + VideoItem.formatDuration(abLoopStartMs) + " – " + VideoItem.formatDuration(abLoopEndMs));
        } else {
            abLoopStartMs = -1;
            abLoopEndMs = -1;
            showHud("🔁 A-B Loop Cleared");
        }
    }

    private static final int GLYPH_BACK = 1;
    private static final int GLYPH_PIP = 2;
    private static final int GLYPH_STAR_OUTLINE = 3;
    private static final int GLYPH_STAR_FILLED = 4;
    private static final int GLYPH_SLEEP = 5;
    private static final int GLYPH_QUEUE = 6;
    private static final int GLYPH_MORE = 7;
    private static final int GLYPH_PREV = 8;
    private static final int GLYPH_NEXT = 9;
    private static final int GLYPH_REW10 = 10;
    private static final int GLYPH_FWD10 = 11;
    private static final int GLYPH_PLAY = 12;
    private static final int GLYPH_PAUSE = 13;
    private static final int GLYPH_LOCK = 14;
    private static final int GLYPH_ROTATE = 15;
    private static final int GLYPH_AUDIO = 16;
    private static final int GLYPH_SUB = 17;
    private static final int GLYPH_SPEED = 18;
    private static final int GLYPH_ENHANCE = 19;

    private TextView makeTopIconBtn(int glyph, int tintColor) {
        TextView tv = new TextView(this);
        tv.setGravity(Gravity.CENTER);
        int sz = UiHelper.dp(this, 34);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(sz, sz);
        lp.leftMargin = UiHelper.dp(this, 4);
        tv.setLayoutParams(lp);
        tv.setBackground(UiHelper.borderedRectPx(
                this, Color.argb(150, 16, 24, 42), UiHelper.withAlpha(tintColor, 115), 1, 11));
        setButtonGlyph(tv, glyph, 18, tintColor);
        return tv;
    }

    private TextView makeCircleIconBtn(int glyph, int sizeDp, boolean primaryOrb) {
        TextView tv = new TextView(this);
        tv.setGravity(Gravity.CENTER);
        tv.setLayoutParams(new LinearLayout.LayoutParams(
                UiHelper.dp(this, sizeDp), UiHelper.dp(this, sizeDp)));
        if (primaryOrb) {
            GradientDrawable orb = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    new int[]{UiHelper.ACCENT, Color.parseColor("#6366F1")});
            orb.setCornerRadius(UiHelper.dp(this, sizeDp / 2));
            orb.setStroke(UiHelper.dp(this, 2), Color.argb(185, 255, 255, 255));
            tv.setBackground(orb);
            tv.setElevation(UiHelper.dp(this, 8));
            setButtonGlyph(tv, glyph, 26, Color.BLACK);
        } else {
            tv.setBackground(UiHelper.borderedRectPx(
                    this, Color.argb(175, 16, 22, 38), Color.argb(115, 255, 255, 255), 1, sizeDp / 2));
            tv.setElevation(UiHelper.dp(this, 4));
            setButtonGlyph(tv, glyph, 22, Color.WHITE);
        }
        return tv;
    }

    private TextView makeSkipCircleBtn(int glyph, String label, int sizeDp) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(9.5f);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setCompoundDrawablePadding(UiHelper.dp(this, 1));
        tv.setPadding(0, UiHelper.dp(this, 5), 0, UiHelper.dp(this, 5));
        tv.setBackground(UiHelper.borderedRectPx(
                this, Color.argb(175, 16, 22, 38), Color.argb(110, 255, 255, 255), 1, sizeDp / 2));
        tv.setLayoutParams(new LinearLayout.LayoutParams(
                UiHelper.dp(this, sizeDp), UiHelper.dp(this, sizeDp)));
        Drawable g = new PlayerGlyphDrawable(this, glyph, 16, Color.parseColor("#7DD3FC"));
        g.setBounds(0, 0, g.getIntrinsicWidth(), g.getIntrinsicHeight());
        tv.setCompoundDrawables(null, g, null, null);
        return tv;
    }

    private TextView makePremiumBottomAction(int glyph, String label) {
        return makePremiumBottomAction(glyph, label, Color.WHITE);
    }

    private TextView makePremiumBottomAction(int glyph, String label, int tintColor) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(10.5f);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setSingleLine(true);
        tv.setGravity(Gravity.CENTER);
        tv.setCompoundDrawablePadding(UiHelper.dp(this, 3));
        tv.setPadding(UiHelper.dp(this, 2), UiHelper.dp(this, 6),
                UiHelper.dp(this, 2), UiHelper.dp(this, 6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = UiHelper.dp(this, 3);
        lp.rightMargin = UiHelper.dp(this, 3);
        tv.setLayoutParams(lp);
        tv.setBackground(UiHelper.borderedRectPx(
                this, Color.argb(145, 18, 25, 44), UiHelper.withAlpha(tintColor, 110), 1, 12));
        Drawable g = new PlayerGlyphDrawable(this, glyph, 17, tintColor);
        g.setBounds(0, 0, g.getIntrinsicWidth(), g.getIntrinsicHeight());
        tv.setCompoundDrawables(null, g, null, null);
        return tv;
    }

    private void setButtonGlyph(TextView tv, int glyph, int sizeDp, int tintColor) {
        if (tv == null) return;
        Drawable g = new PlayerGlyphDrawable(this, glyph, sizeDp, tintColor);
        g.setBounds(0, 0, g.getIntrinsicWidth(), g.getIntrinsicHeight());
        tv.setCompoundDrawables(g, null, null, null);
        int pad = Math.max(0, (UiHelper.dp(this, 34) - g.getIntrinsicWidth()) / 2);
        if (tv.getLayoutParams() != null && tv.getLayoutParams().width > 0) {
            pad = Math.max(0, (tv.getLayoutParams().width - g.getIntrinsicWidth()) / 2);
        }
        tv.setPadding(pad, 0, pad, 0);
    }

    private TextView makeTopAction(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(17);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(UiHelper.dp(this, 6), UiHelper.dp(this, 6),
                UiHelper.dp(this, 6), UiHelper.dp(this, 6));
        return tv;
    }

    private TextView makeCircleBtn(String label, int sizeDp, int textSize) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(textSize);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(UiHelper.borderedRectPx(
                this, Color.argb(175, 20, 25, 38), UiHelper.BORDER_SUBTLE, 1, sizeDp / 2));
        tv.setLayoutParams(new LinearLayout.LayoutParams(
                UiHelper.dp(this, sizeDp), UiHelper.dp(this, sizeDp)));
        return tv;
    }

    private TextView makeBottomAction(String label) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(11);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(UiHelper.dp(this, 2), UiHelper.dp(this, 7),
                UiHelper.dp(this, 2), UiHelper.dp(this, 7));
        tv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return tv;
    }

    private TextView makeKmpChip(String label, View.OnClickListener click) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(Color.parseColor("#E2E8F0"));
        tv.setTextSize(11);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setSingleLine(true);
        tv.setPadding(UiHelper.dp(this, 11), UiHelper.dp(this, 6),
                UiHelper.dp(this, 11), UiHelper.dp(this, 6));
        tv.setBackground(UiHelper.borderedRectPx(
                this, Color.argb(175, 16, 22, 38), Color.argb(75, 148, 163, 184), 1, 16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = UiHelper.dp(this, 7);
        tv.setLayoutParams(lp);
        tv.setOnClickListener(click);
        return tv;
    }

    private void cycleDecoderMode() {
        UniversalPlayer mp = activePlayer();
        if (mp == null || isCurrentAudio()) return;
        int cur = mp.getDecoderMode();
        int next = (cur + 1) % 3;
        mp.switchDecoderMode(next);
        String[] dNames = {"Auto (HW + VLC)", "HW MediaPlayer", "LibVLC SW FFmpeg"};
        refreshHeaderState();
        showHud("Decoder: " + dNames[next]);
        scheduleHideControls();
    }

    private void openSubtitlePicker() {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            startActivityForResult(intent, REQ_PICK_SUB);
        } catch (Throwable t) {
            Toast.makeText(this, "No file picker available", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_SUB && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri subUri = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(subUri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Throwable ignored) {}
            if (mediaPlayer != null) {
                mediaPlayer.addExternalSubtitle(subUri);
                showHud("💬 External Subtitle Loaded");
            }
        } else if (requestCode == REQ_PICK_LRC && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri lrcUri = data.getData();
            StringBuilder lrcSb = new StringBuilder();
            try (InputStream is = getContentResolver().openInputStream(lrcUri);
                 BufferedReader br = new BufferedReader(new InputStreamReader(is, "UTF-8"))) {
                String ln;
                int count = 0;
                while ((ln = br.readLine()) != null && count < 400) {
                    lrcSb.append(ln).append("\n");
                    count++;
                }
            } catch (Throwable ignored) {}
            String txt = lrcSb.toString().trim();
            if (txt.isEmpty()) {
                Toast.makeText(this, "Could not read .lrc file", Toast.LENGTH_SHORT).show();
            } else {
                new AlertDialog.Builder(this)
                        .setTitle("🎤 Synced Lyrics")
                        .setMessage(txt)
                        .setPositiveButton("Close", null)
                        .show();
            }
        }
    }

    private void showVideoSpeedSheet() {
        overlayContainer.removeAllViews();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(UiHelper.borderedRectPx(
                this, UiHelper.BG_MODAL, UiHelper.ACCENT_DIM, 1, 18));
        int pad = UiHelper.dp(this, 16);
        box.setPadding(pad, pad, pad, pad);
        box.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {} });

        final TextView hdr = new TextView(this);
        hdr.setText("⚡ Playback Speed: " + SPEEDS[speedIndex] + "x");
        hdr.setTextColor(UiHelper.TEXT_PRIMARY);
        hdr.setTextSize(16);
        hdr.setTypeface(null, Typeface.BOLD);
        box.addView(hdr);

        final SeekBar bar = new SeekBar(this);
        bar.setMax(375); // 0.25x to 4.00x
        bar.setProgress(Math.round((SPEEDS[speedIndex] - 0.25f) * 100f));
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.topMargin = UiHelper.dp(this, 12);
        bar.setLayoutParams(bLp);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (fromUser) {
                    float spd = Math.round((0.25f + progress / 100f) * 20f) / 20f;
                    hdr.setText(String.format(Locale.US, "⚡ Playback Speed: %.2fx", spd));
                    applyDirectSpeedPitch(spd, currentPitch);
                    if (speedBtn != null) speedBtn.setText(String.format(Locale.US, "%.2fx", spd));
                }
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        box.addView(bar);

        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.topMargin = UiHelper.dp(this, 12);
        chips.setLayoutParams(cLp);
        final float[] quick = {0.5f, 1.0f, 1.25f, 1.5f, 2.0f, 3.0f};
        for (int i = 0; i < quick.length; i++) {
            final float q = quick[i];
            TextView pill = UiHelper.makePill(this, q + "x", false);
            pill.setTextSize(11);
            pill.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) pLp.leftMargin = UiHelper.dp(this, 4);
            pill.setLayoutParams(pLp);
            pill.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    for (int k = 0; k < SPEEDS.length; k++) {
                        if (Math.abs(SPEEDS[k] - q) < 0.05f) { speedIndex = k; break; }
                    }
                    bar.setProgress(Math.round((q - 0.25f) * 100f));
                    hdr.setText("⚡ Playback Speed: " + q + "x");
                    applyDirectSpeedPitch(q, currentPitch);
                    if (speedBtn != null) speedBtn.setText(q + "x");
                    showHud("Speed " + q + "x");
                }
            });
            chips.addView(pill);
        }
        box.addView(chips);

        Button done = new Button(this);
        done.setText("Done");
        done.setAllCaps(false);
        done.setTextColor(UiHelper.BG_DARK);
        done.setBackground(UiHelper.roundRectPx(this, UiHelper.ACCENT, 12));
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiHelper.dp(this, 40));
        dLp.topMargin = UiHelper.dp(this, 14);
        done.setLayoutParams(dLp);
        done.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { hideOverlay(); } });
        box.addView(done);

        overlayContainer.addView(box, new FrameLayout.LayoutParams(
                UiHelper.dp(this, 352), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        overlayContainer.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideControlsRunnable);
    }

    private void showSyncDelayDialog() {
        final UniversalPlayer mp = activePlayer();
        if (mp == null || !activePrepared()) return;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = UiHelper.dp(this, 16);
        box.setPadding(pad, UiHelper.dp(this, 10), pad, UiHelper.dp(this, 6));

        final TextView subTv = new TextView(this);
        subTv.setText("Subtitle Delay: " + mp.getSubtitleDelayMs() + " ms");
        subTv.setTypeface(null, Typeface.BOLD);
        box.addView(subTv);

        LinearLayout subRow = new LinearLayout(this);
        subRow.setOrientation(LinearLayout.HORIZONTAL);
        long[] deltas = {-500, -100, 100, 500};
        for (int i = 0; i < deltas.length; i++) {
            final long d = deltas[i];
            TextView p = UiHelper.makePill(this, (d > 0 ? "+" : "") + d + "ms", false);
            p.setTextSize(11);
            p.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = UiHelper.dp(this, 4);
            p.setLayoutParams(lp);
            p.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    mp.setSubtitleDelayMs(mp.getSubtitleDelayMs() + d);
                    subTv.setText("Subtitle Delay: " + mp.getSubtitleDelayMs() + " ms");
                }
            });
            subRow.addView(p);
        }
        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        srLp.topMargin = UiHelper.dp(this, 6);
        box.addView(subRow, srLp);

        final TextView audTv = new TextView(this);
        audTv.setText("Audio Sync Delay: " + mp.getAudioDelayMs() + " ms");
        audTv.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams atLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        atLp.topMargin = UiHelper.dp(this, 14);
        box.addView(audTv, atLp);

        LinearLayout audRow = new LinearLayout(this);
        audRow.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < deltas.length; i++) {
            final long d = deltas[i];
            TextView p = UiHelper.makePill(this, (d > 0 ? "+" : "") + d + "ms", false);
            p.setTextSize(11);
            p.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = UiHelper.dp(this, 4);
            p.setLayoutParams(lp);
            p.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    mp.setAudioDelayMs(mp.getAudioDelayMs() + d);
                    audTv.setText("Audio Sync Delay: " + mp.getAudioDelayMs() + " ms");
                }
            });
            audRow.addView(p);
        }
        box.addView(audRow, srLp);

        new AlertDialog.Builder(this)
                .setTitle("🔄 Subtitle & Audio Delay Sync")
                .setView(box)
                .setNeutralButton("Reset 0ms", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        mp.setSubtitleDelayMs(0);
                        mp.setAudioDelayMs(0);
                        showHud("Sync Reset to 0 ms");
                    }
                })
                .setPositiveButton("Done", null)
                .show();
    }

    private void setupTouchGestures(View touchLayer) {
        final ScaleGestureDetector scaleDetector = new ScaleGestureDetector(
                this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                if (isScreenLocked || isCurrentAudio()) return false;
                videoZoom = Math.max(1.0f, Math.min(3.0f, videoZoom * d.getScaleFactor()));
                applyVideoTransform();
                showHud(String.format(java.util.Locale.US, "🔍 %.2fx", videoZoom));
                return true;
            }
        });

        final GestureDetector detector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                if (isScreenLocked) {
                    showUnlockButtonTemporarily();
                    return true;
                }
                if (overlayContainer.getVisibility() == View.VISIBLE) {
                    hideOverlay();
                } else if (!isCurrentAudio()) {
                    setControlsVisible(!controlsVisible);
                    if (controlsVisible) scheduleHideControls();
                }
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                if (isScreenLocked || !settings.isDoubleTapSeek()) return true;
                int stepSec = settings.getSeekStepSec();
                int w = rootLayout.getWidth();
                if (e.getX() < w * 0.45f) {
                    seekBy(-stepSec * 1000);
                    showHud("⟲ -" + stepSec + "s");
                } else if (e.getX() > w * 0.55f) {
                    seekBy(stepSec * 1000);
                    showHud("+" + stepSec + "s ⟳");
                } else {
                    togglePlayPause();
                }
                return true;
            }

            @Override
            public void onLongPress(MotionEvent e) {
                if (isScreenLocked || isCurrentAudio()) return;
                hold2xActive = true;
                applyDirectSpeedPitch(2.0f, currentPitch);
                showHud("⏩ 2.0x Hold Speed");
            }
        });

        touchLayer.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (!isScreenLocked && !isCurrentAudio()) {
                    scaleDetector.onTouchEvent(event);
                }
                detector.onTouchEvent(event);
                int action = event.getActionMasked();
                if ((action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)) {
                    if (hold2xActive) {
                        hold2xActive = false;
                        applyDirectSpeedPitch(SPEEDS[speedIndex], currentPitch);
                        showHud("▶ Speed " + SPEEDS[speedIndex] + "x");
                        return true;
                    }
                    if (swipingHorizontal) {
                        swipingHorizontal = false;
                        UniversalPlayer mp = activePlayer();
                        if (activePrepared() && mp != null) {
                            mp.seekTo(swipeSeekTargetMs);
                            updateProgress();
                        }
                        scheduleHideControls();
                        return true;
                    }
                }
                if (isScreenLocked || !settings.isSwipeGestures() || isCurrentAudio()) return true;
                if (hold2xActive || scaleDetector.isInProgress() || event.getPointerCount() > 1) return true;
                if (action == MotionEvent.ACTION_DOWN) {
                    swipeStartX = event.getX();
                    swipeStartY = event.getY();
                    swipingVertical = false;
                    swipingHorizontal = false;
                    startVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
                    UniversalPlayer mp = activePlayer();
                    swipingVolBoostPct = (mp != null) ? mp.getSoftwareVolumePercent() : 100;
                    swipeSeekTargetMs = (activePrepared() && mp != null) ? mp.getCurrentPosition() : 0;
                    WindowManager.LayoutParams wlp = getWindow().getAttributes();
                    startBrightness = wlp.screenBrightness < 0 ? 0.5f : wlp.screenBrightness;
                } else if (action == MotionEvent.ACTION_MOVE) {
                    float dx = event.getX() - swipeStartX;
                    float dy = swipeStartY - event.getY();
                    int thresh = UiHelper.dp(PlayerActivity.this, 24);
                    if (!swipingVertical && !swipingHorizontal) {
                        if (Math.abs(dy) > thresh && Math.abs(dy) > Math.abs(dx) * 1.35f) {
                            swipingVertical = true;
                        } else if (Math.abs(dx) > thresh && Math.abs(dx) > Math.abs(dy) * 1.35f) {
                            swipingHorizontal = true;
                        }
                    }
                    if (swipingHorizontal) {
                        UniversalPlayer mp = activePlayer();
                        if (activePrepared() && mp != null) {
                            int dur = Math.max(0, mp.getDuration());
                            int basePos = Math.max(0, mp.getCurrentPosition());
                            int w = Math.max(1, rootLayout.getWidth());
                            int deltaMs = Math.round((dx / (float) w) * 90000f);
                            swipeSeekTargetMs = Math.max(0, Math.min(dur, basePos + deltaMs));
                            int diffSec = (swipeSeekTargetMs - basePos) / 1000;
                            String sign = diffSec >= 0 ? "+" : "-";
                            showHud((diffSec >= 0 ? "⏩ " : "⏪ ")
                                    + sign + Math.abs(diffSec) + "s   •   "
                                    + VideoItem.formatDuration(swipeSeekTargetMs)
                                    + " / " + VideoItem.formatDuration(dur));
                        }
                    } else if (swipingVertical) {
                        int h = Math.max(1, rootLayout.getHeight());
                        float delta = dy / (h * 0.65f);
                        if (swipeStartX < rootLayout.getWidth() * 0.5f) {
                            float nb = Math.max(0.05f, Math.min(1.0f, startBrightness + delta));
                            WindowManager.LayoutParams wlp = getWindow().getAttributes();
                            wlp.screenBrightness = nb;
                            getWindow().setAttributes(wlp);
                            int pct = Math.round(nb * 100);
                            showSwipeOsd(true, nb, pct);
                        } else {
                            int maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                            int rawVol = Math.round(startVolume + delta * maxVol);
                            UniversalPlayer mp = activePlayer();
                            if (rawVol <= maxVol || mp == null || !mp.isUsingVlc()) {
                                int nv = Math.max(0, Math.min(maxVol, rawVol));
                                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, nv, 0);
                                if (mp != null) mp.setSoftwareVolumePercent(100);
                                int pct = maxVol > 0 ? Math.round((nv * 100f) / maxVol) : 0;
                                float frac = maxVol > 0 ? (nv / (float) maxVol) : 0f;
                                showSwipeOsd(false, frac, pct);
                            } else {
                                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, maxVol, 0);
                                int extraPct = Math.min(200, 100 + Math.round(((rawVol - maxVol) / (float) Math.max(1, maxVol)) * 100f));
                                mp.setSoftwareVolumePercent(extraPct);
                                showSwipeOsd(false, 1.0f, extraPct);
                            }
                        }
                    }
                }
                return true;
            }
        });
    }

    private void showHud(String text) {
        gestureHudTv.setText(text);
        gestureHudTv.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideHudRunnable);
        handler.postDelayed(hideHudRunnable, 950);
    }

    private void showSwipeOsd(boolean brightness, float fraction, int pct) {
        if (swipeOsdView == null) return;
        swipeOsdView.animate().cancel();
        swipeOsdView.setAlpha(1f);
        swipeOsdView.setState(brightness, fraction, pct);
        if (swipeOsdView.getVisibility() != View.VISIBLE) {
            swipeOsdView.setVisibility(View.VISIBLE);
        }
        handler.removeCallbacks(hideSwipeOsdRunnable);
        handler.postDelayed(hideSwipeOsdRunnable, 950);
    }

    private void refreshHeaderState() {
        if (currentIndex >= 0 && currentIndex < queueTitles.size()) {
            titleTv.setText(queueTitles.get(currentIndex));
            queueCountTv.setText((currentIndex + 1) + " / " + queueUris.size());
        }
        DolbyAudioEngine eng = activeAtmosEngine();
        boolean on = eng.isAtmosEnabled();
        String ch = eng.isAtmos71Enabled() ? " 7.1" : "";
        atmosBadgeTv.setText(on ? "Atmos" + ch + " · " + eng.getProfile() : "Atmos OFF");
        eng.applySpeakerBalance(activePlayer());
        if (on) {
            int endCol = UiHelper.blendColor(UiHelper.ACCENT, UiHelper.PURPLE, 0.45f);
            atmosBadgeTv.setTextColor(UiHelper.contrastTextOn(UiHelper.blendColor(UiHelper.ACCENT, endCol, 0.5f)));
            atmosBadgeTv.setBackground(UiHelper.makeGradientPill(
                    this, UiHelper.ACCENT, endCol, UiHelper.withAlpha(Color.WHITE, 90), 14));
        } else {
            atmosBadgeTv.setTextColor(Color.parseColor("#CBD5E1"));
            atmosBadgeTv.setBackground(UiHelper.borderedRectPx(
                    this, Color.parseColor("#1D2436"), UiHelper.BORDER_SUBTLE, 1, 14));
        }

        int step = settings.getSeekStepSec();
        rwBtn.setText("-" + step + "s");
        ffBtn.setText("+" + step + "s");
        boolean is8d = settings.isSpatial8dEnabled();
        spatial8dEnabled = is8d;
        if (spatial8dBtn != null) {
            spatial8dBtn.setText(is8d ? "🌌 8D ON" : "🌌 8D Orbit");
            spatial8dBtn.setTextColor(is8d
                    ? (UiHelper.isLightTheme(this) ? Color.WHITE : UiHelper.BG_DARK)
                    : Color.WHITE);
            spatial8dBtn.setBackground(is8d
                    ? UiHelper.roundRectPx(this, UiHelper.ACCENT, 16)
                    : UiHelper.borderedRectPx(this, Color.argb(175, 16, 22, 38), Color.argb(75, 148, 163, 184), 1, 16));
        }
        boolean shufOn = settings.isShuffle();
        shuffleBtn.setText("🔀");
        shuffleBtn.setTextColor(shufOn ? UiHelper.ACCENT : Color.parseColor("#94A3B8"));
        shuffleBtn.setBackground(shufOn
                ? UiHelper.borderedRectPx(this, UiHelper.ACCENT_DIM, UiHelper.ACCENT, 1, 21)
                : UiHelper.borderedRectPx(this, Color.argb(160, 20, 25, 38), UiHelper.BORDER_SUBTLE, 1, 21));
        String rep = settings.getRepeatMode();
        boolean repOff = SettingsStore.REPEAT_OFF.equals(rep);
        repeatBtn.setText(SettingsStore.REPEAT_ONE.equals(rep) ? "🔂" : "🔁");
        repeatBtn.setTextColor(repOff ? Color.parseColor("#94A3B8") : UiHelper.ACCENT);
        repeatBtn.setBackground(!repOff
                ? UiHelper.borderedRectPx(this, UiHelper.ACCENT_DIM, UiHelper.ACCENT, 1, 21)
                : UiHelper.borderedRectPx(this, Color.argb(160, 20, 25, 38), UiHelper.BORDER_SUBTLE, 1, 21));
        if (enhanceBtn != null) {
            String enh = settings.getVideoEnhancePreset();
            enhanceBtn.setText(SettingsStore.ENH_STANDARD.equals(enh) ? "HD" : enh);
            int col = SettingsStore.ENH_STANDARD.equals(enh) ? Color.WHITE : UiHelper.ACCENT;
            enhanceBtn.setTextColor(col);
            Drawable g = new PlayerGlyphDrawable(this, GLYPH_ENHANCE, 17, col);
            g.setBounds(0, 0, g.getIntrinsicWidth(), g.getIntrinsicHeight());
            enhanceBtn.setCompoundDrawables(null, g, null, null);
        }
        clockBatteryTv.setVisibility(settings.isShowClockBattery() ? View.VISIBLE : View.GONE);
        if (music3dBtn != null) {
            boolean sound3dOn = on && eng.isAtmos71Enabled();
            music3dBtn.setText(sound3dOn ? "🎧 3D Sound: ON" : "🎧 3D Sound: OFF");
            music3dBtn.setTextColor(sound3dOn
                    ? (UiHelper.isLightTheme(this) ? Color.WHITE : UiHelper.BG_DARK)
                    : Color.parseColor("#CBD5E1"));
            music3dBtn.setBackground(sound3dOn
                    ? UiHelper.roundRectPx(this, UiHelper.ACCENT, 18)
                    : UiHelper.borderedRectPx(this, Color.argb(170, 20, 25, 38), UiHelper.BORDER_SUBTLE, 1, 18));
        }
        if (musicAtmosChipTv != null) {
            musicAtmosChipTv.setText(on
                    ? "⚡ " + eng.getProfile() + " • " + eng.getSpeakerSummary()
                    : "⚡ Atmos Studio");
        }
        if (musicBgPlayBtn != null) {
            boolean bgOn = settings.isBackgroundAudio() && !settings.isZeroBackgroundBattery();
            musicBgPlayBtn.setText(bgOn ? "▶ Bg Play: ON" : "⏸ Bg Play: OFF");
            musicBgPlayBtn.setTextColor(bgOn
                    ? (UiHelper.isLightTheme(this) ? Color.WHITE : UiHelper.BG_DARK)
                    : Color.parseColor("#CBD5E1"));
            musicBgPlayBtn.setBackground(bgOn
                    ? UiHelper.roundRectPx(this, UiHelper.ACCENT, 14)
                    : UiHelper.borderedRectPx(this, Color.argb(170, 20, 25, 38), UiHelper.BORDER_SUBTLE, 1, 14));
        }
        if (musicOutputBadgeTv != null) {
            DolbyAudioEngine.OutputRouteInfo route = eng.getActiveOutputRoute();
            musicOutputBadgeTv.setText(route.shortBadge);
            musicOutputBadgeTv.setTextColor(route.isBluetooth
                    ? Color.parseColor("#34D399")
                    : (route.isHeadphones ? UiHelper.ACCENT : Color.parseColor("#CBD5E1")));
            musicOutputBadgeTv.setBackground(UiHelper.borderedRectPx(
                    this,
                    route.isBluetooth ? Color.argb(190, 10, 44, 34) : Color.argb(170, 20, 25, 38),
                    route.isBluetooth ? Color.parseColor("#34D399") : UiHelper.BORDER_SUBTLE,
                    1, 12));
        }
        if (decoderChipTv != null) {
            UniversalPlayer ap = activePlayer();
            decoderChipTv.setVisibility(isCurrentAudio() ? View.GONE : View.VISIBLE);
            decoderChipTv.setText(ap != null ? ap.getShortEngineBadge() : "HW");
        }
        if (musicCodecPillTv != null && isCurrentAudio()) {
            UniversalPlayer ap = activePlayer();
            String tag = (ap != null && activePrepared()) ? ap.getCompactStreamTag() : "Dolby Atmos 7.1";
            musicCodecPillTv.setText("🎵 " + tag + "  •  Tap Art for Visual");
        }
        if (isServiceAudioActive()) {
            MusicPlaybackService.getInstance().refreshNotification();
        }
        syncMusicVirtualView();
        refreshFavIcon();
    }

    private void syncMusicVirtualView() {
        if (musicVirtualView == null) return;
        UniversalPlayer mp = activePlayer();
        boolean playing = false;
        try {
            playing = isForeground && isCurrentAudio() && activePrepared() && mp != null && mp.isPlaying();
        } catch (Exception ignored) {}
        DolbyAudioEngine eng = activeAtmosEngine();
        String mode = DolbyAudioEngine.VIRTUAL_MODES[eng.getVirtualModeIndex()];
        if (musicVirtualView != null) {
            musicVirtualView.setVisStyle(settings.getMusicVisStyle());
            musicVirtualView.setState(playing, eng.isAtmosEnabled(), eng.isAtmos71Enabled(),
                    mode, eng.getSurroundStrength() / 1000f);
        }
        if (musicCenterArtCard != null && !playing) {
            musicCenterArtCard.setScaleX(1.0f);
            musicCenterArtCard.setScaleY(1.0f);
        }
        if (musicWaveSeekBar != null) {
            musicWaveSeekBar.setPlaying(playing);
        }
    }

    private void toggle3dSound() {
        DolbyAudioEngine eng = activeAtmosEngine();
        boolean currentlyOn = eng.isAtmosEnabled() && eng.isAtmos71Enabled();
        if (currentlyOn) {
            eng.setAtmosEnabled(false);
            showHud("🎧 3D Sound OFF");
        } else {
            eng.setAtmos71Enabled(true);
            eng.setAtmosEnabled(true);
            showHud("🎧 3D Sound ON (Dolby Atmos 7.1)");
        }
        refreshHeaderState();
    }

    private boolean isCurrentFav() {
        if (playlistStore == null || currentIndex < 0 || currentIndex >= queueUris.size()) return false;
        String uri = queueUris.get(currentIndex);
        for (PlaylistStore.Playlist p : playlistStore.getAll()) {
            if (PlaylistStore.ID_FAVOURITE.equals(p.id)) {
                return p.videoUris.contains(uri);
            }
        }
        return false;
    }

    private void refreshFavIcon() {
        boolean fav = isCurrentFav();
        if (musicFavBtn != null) {
            musicFavBtn.setText(fav ? "★" : "☆");
            musicFavBtn.setTextColor(fav ? UiHelper.AMBER : Color.WHITE);
        }
        if (topFavBtn != null) {
            setButtonGlyph(topFavBtn, fav ? GLYPH_STAR_FILLED : GLYPH_STAR_OUTLINE, 18,
                    fav ? UiHelper.AMBER : Color.WHITE);
        }
    }

    private void toggleCurrentFavourite() {
        if (playlistStore == null || currentIndex < 0 || currentIndex >= queueUris.size()) return;
        String uri = queueUris.get(currentIndex);
        if (isCurrentFav()) {
            playlistStore.removeVideoFromPlaylist(PlaylistStore.ID_FAVOURITE, uri);
            showHud("Removed from Favourite");
        } else {
            playlistStore.addVideoToPlaylist(PlaylistStore.ID_FAVOURITE, uri);
            showHud("Added to Favourite ★");
        }
        refreshFavIcon();
    }

    private boolean isCurrentIptvStream() {
        if (currentIndex < 0 || currentIndex >= queueUris.size()) return false;
        return UniversalPlayer.isHttpStream(queueUris.get(currentIndex));
    }

    private void updateModeVisibility() {
        boolean audio = isCurrentAudio();
        boolean iptv = !audio && isCurrentIptvStream();
        videoTextureView.setVisibility(audio ? View.GONE : View.VISIBLE);
        musicCardView.setVisibility(audio ? View.VISIBLE : View.GONE);
        aspectBtn.setVisibility(audio ? View.GONE : View.VISIBLE);
        if (pipBtn != null) pipBtn.setVisibility(audio ? View.GONE : View.VISIBLE);
        if (topFavBtn != null) topFavBtn.setVisibility(audio ? View.GONE : View.VISIBLE);
        if (decoderChipTv != null) decoderChipTv.setVisibility(audio ? View.GONE : View.VISIBLE);
        if (qualityChipTv != null) qualityChipTv.setVisibility(iptv ? View.VISIBLE : View.GONE);
        if (quickQualityChipTv != null) quickQualityChipTv.setVisibility(iptv ? View.VISIBLE : View.GONE);
        if (videoQuickBar != null) videoQuickBar.setVisibility((!audio && controlsVisible) ? View.VISIBLE : View.GONE);
        refreshFavIcon();
        if (bottomActionRow != null) bottomActionRow.setVisibility(audio ? View.GONE : View.VISIBLE);
        if (audioTrackBtn != null) audioTrackBtn.setVisibility(audio ? View.GONE : View.VISIBLE);
        if (enhanceBtn != null) enhanceBtn.setVisibility(audio ? View.GONE : View.VISIBLE);
        if (subBtn != null) subBtn.setVisibility(audio ? View.GONE : View.VISIBLE);
        if (audio) {
            hideSeekPreview();
            setControlsVisible(true);
            centerControls.setVisibility(View.GONE);
            musicTitleTv.setText(queueTitles.get(currentIndex));
            musicArtistTv.setText(queueArtists.get(currentIndex));
            if (musicUpNextTv != null) {
                if (queueTitles.size() > 1) {
                    int nextIdx = (currentIndex + 1) % queueTitles.size();
                    musicUpNextTv.setText("Up Next: " + queueTitles.get(nextIdx));
                    musicUpNextTv.setVisibility(View.VISIBLE);
                } else {
                    musicUpNextTv.setVisibility(View.GONE);
                }
            }
            refreshFavIcon();
            if (musicStageFrame != null) {
                boolean tallEnough = getResources().getConfiguration().screenHeightDp >= 500;
                musicStageFrame.setVisibility(tallEnough ? View.VISIBLE : View.GONE);
            }
            VideoItem dummy = new VideoItem();
            dummy.isAudio = true;
            dummy.uriString = queueUris.get(currentIndex);
            dummy.albumId = (currentIndex >= 0 && currentIndex < queueAlbumIds.size())
                    ? queueAlbumIds.get(currentIndex) : 0L;
            ThumbnailLoader.loadFullArt(this, dummy, musicArtIv, musicCenterArtIv);
        }
    }

    private void updateClockBattery(boolean force) {
        if (!settings.isShowClockBattery()) return;
        long now = System.currentTimeMillis();
        if (!force && (now - lastClockBatteryMs) < 15000L) return;
        lastClockBatteryMs = now;
        String time = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date());
        int pct = -1;
        try {
            Intent bat = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (bat != null) {
                int level = bat.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = bat.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                if (level >= 0 && scale > 0) pct = Math.round((level * 100f) / scale);
            }
        } catch (Throwable ignored) {}
        clockBatteryTv.setText(pct >= 0 ? time + " • " + pct + "%" : time);
    }

    private void applyConfiguredOrientation() {
        if (manualRotateState == 1) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
            return;
        } else if (manualRotateState == 2) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            return;
        }

        String mode = settings.getRotateMode();
        if (SettingsStore.ROTATE_LANDSCAPE.equals(mode)) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        } else if (SettingsStore.ROTATE_PORTRAIT.equals(mode)) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        } else if (SettingsStore.ROTATE_MATCH_VIDEO.equals(mode)) {
            if (!isCurrentAudio() && isPrepared && videoWidth > videoHeight) {
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
            } else if (!isCurrentAudio() && isPrepared && videoHeight > videoWidth) {
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT);
            } else {
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR);
            }
        } else {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR);
        }
    }

    private void cycleOrientation() {
        manualRotateState = (manualRotateState + 1) % 3;
        applyConfiguredOrientation();
        String msg = manualRotateState == 0 ? "Auto-Rotation ON"
                : (manualRotateState == 1 ? "Landscape Lock" : "Portrait Lock");
        showHud(msg);
        scheduleHideControls();
    }

    private void playAtIndex(int index) {
        if (queueUris.isEmpty()) return;
        saveCurrentPosition();
        abLoopStartMs = -1;
        abLoopEndMs = -1;
        videoZoom = 1.0f;
        videoMirrored = false;
        hold2xActive = false;
        applyVideoTransform();
        hideSeekPreview();
        if (seekPreviewIv != null) seekPreviewIv.setImageDrawable(null);
        lastFetchedTargetMs = -1;
        releasePlayer();
        isPrepared = false;
        currentIndex = (index + queueUris.size()) % queueUris.size();
        refreshHeaderState();
        updateModeVisibility();

        final boolean audio = isCurrentAudio();
        if (audio) {
            MusicPlaybackService.setListener(serviceListener);
            MusicPlaybackService.playQueue(
                    this, queueUris, queueTitles, queueArtists,
                    queueIsAudio, queueAlbumIds, currentIndex, SPEEDS[speedIndex]);
            if (MusicPlaybackService.getInstance() != null) {
                MusicPlaybackService.getInstance().setPlaybackPitch(currentPitch);
            }
            if (settings.isBackgroundAudio() && !settings.isZeroBackgroundBattery()) {
                requestNotificationPermissionOnce();
            }
            return;
        }
        if (MusicPlaybackService.getInstance() != null) {
            MusicPlaybackService.stopPlayback(this);
        }
        if (!surfaceReady) return;

        final String uriStr = queueUris.get(currentIndex);
        mediaPlayer = new UniversalPlayer(this, audio);
        if (!audio && surfaceReady && videoSurface != null) {
            mediaPlayer.setSurfaceContainerSize(rootLayout.getWidth(), rootLayout.getHeight());
            mediaPlayer.setSurface(videoSurface);
        }
        mediaPlayer.setCallbacks(new UniversalPlayer.Callbacks() {
            @Override
            public void onPrepared(UniversalPlayer p) {
                if (mediaPlayer != p) return;
                isPrepared = true;
                final boolean httpLive = UniversalPlayer.isHttpStream(uriStr);
                // IPTV / HLS live streams: start the first frame immediately so no UI or DSP
                // setup below can delay playback (this was the "IPTV takes long to start" bug).
                // Local files keep the seek-then-play order further down.
                if (httpLive) {
                    requestAudioFocus();
                    p.start();
                    // Warm the quality menu after playback is already running, so the tiny
                    // master-playlist fetch never competes with the first live frames.
                    handler.postDelayed(new Runnable() {
                        @Override public void run() {
                            if (mediaPlayer == p && UniversalPlayer.isHttpStream(p.getMasterUriStr())) {
                                loadVariantsThen(null);
                            }
                        }
                    }, 6000L);
                }
                if (!audio) {
                    videoWidth = Math.max(1, p.getVideoWidth());
                    videoHeight = Math.max(1, p.getVideoHeight());
                    updateSurfaceSize();
                    applyVideoEnhanceFilter();
                    if (manualRotateState == 0 && SettingsStore.ROTATE_MATCH_VIDEO.equals(settings.getRotateMode())) {
                        applyConfiguredOrientation();
                    }
                    updateQualityChipLabel();
                    if (httpLive) {
                        new Thread(new Runnable() {
                            @Override public void run() {
                                new IptvStore(PlayerActivity.this).markChannelResult(uriStr, true);
                            }
                        }).start();
                    }
                }
                int dur = Math.max(0, p.getDuration());
                seekBar.setMax(dur);
                totalTimeTv.setText(VideoItem.formatDuration(dur));

                if (!httpLive) {
                    int saved = settings.getSavedPosition(uriStr);
                    if (saved > 2000 && saved < dur - 3000) {
                        p.seekTo(saved);
                    }
                    requestAudioFocus();
                    p.start();
                }

                // Post-start DSP/audio-track tuning is safe for both live and local media.
                autoSelectPreferredAudioTrack(p);
                int sid = p.getAudioSessionId();
                if (sid > 0) atmosEngine.attachToSession(sid);
                atmosEngine.applySpeakerBalance(p);
                applySpeed();
                refreshHeaderState();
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
                updatePlayPauseLabels();
                scheduleHideControls();
            }

            @Override
            public void onVideoSizeChanged(UniversalPlayer p, int width, int height) {
                if (!audio && width > 0 && height > 0) {
                    videoWidth = width;
                    videoHeight = height;
                    updateSurfaceSize();
                    updateQualityChipLabel();
                }
            }

            @Override
            public void onCompletion(UniversalPlayer p) {
                if (mediaPlayer != p) return;
                settings.savePosition(uriStr, p.getDuration(), p.getDuration());
                if (stopAfterCurrentTrack) {
                    stopAfterCurrentTrack = false;
                    updateSleepBtnLabel();
                    updatePlayPauseLabels();
                    setControlsVisible(true);
                    showHud("⏱ Stopped After Track");
                    return;
                }
                String rep = settings.getRepeatMode();
                if (SettingsStore.REPEAT_ONE.equals(rep)) {
                    playAtIndex(currentIndex);
                } else if (settings.isAutoPlayNext()) {
                    if (SettingsStore.REPEAT_ALL.equals(rep) || currentIndex < queueUris.size() - 1 || settings.isShuffle()) {
                        playNext(false);
                    } else {
                        updatePlayPauseLabels();
                        setControlsVisible(true);
                    }
                } else {
                    updatePlayPauseLabels();
                    setControlsVisible(true);
                }
            }

            @Override
            public void onError(UniversalPlayer p, String message) {
                if (isFinishing() || isDestroyed() || mediaPlayer != p) return;
                if (UniversalPlayer.isHttpStream(uriStr)) {
                    new Thread(new Runnable() {
                        @Override public void run() {
                            new IptvStore(PlayerActivity.this).markChannelResult(uriStr, false);
                        }
                    }).start();
                    try {
                        new AlertDialog.Builder(PlayerActivity.this)
                                .setTitle("Channel Stream Offline")
                                .setMessage("This channel did not respond (" + message + "). Try Software Decoder retry or skip to the next channel.")
                                .setPositiveButton("Next Channel", new DialogInterface.OnClickListener() {
                                    @Override public void onClick(DialogInterface dialog, int which) {
                                        if (!isFinishing() && !isDestroyed()) playNext(true);
                                    }
                                })
                                .setNeutralButton("Retry (SW)", new DialogInterface.OnClickListener() {
                                    @Override public void onClick(DialogInterface dialog, int which) {
                                        if (!isFinishing() && !isDestroyed() && mediaPlayer != null) {
                                            mediaPlayer.switchDecoderMode(UniversalPlayer.DECODER_SW);
                                        }
                                    }
                                })
                                .setNegativeButton("Close", null)
                                .show();
                    } catch (Throwable ignored) {}
                } else {
                    Toast.makeText(PlayerActivity.this, message, Toast.LENGTH_SHORT).show();
                }
            }
        });
        selectedQualityHeight = 0;
        currentStreamVariants.clear();
        variantsFetchInFlight = false;
        pendingVariantAction = null;
        updateModeVisibility();
        updateQualityChipLabel();
        mediaPlayer.openAndPrepareAsync(uriStr);
    }

    private void updateQualityChipLabel() {
        if (qualityChipTv == null) return;
        if (selectedQualityHeight > 0) {
            qualityChipTv.setText(selectedQualityHeight + "p");
            qualityChipTv.setTextColor(UiHelper.ACCENT);
        } else if (videoHeight > 0) {
            qualityChipTv.setText("Auto · " + (videoHeight >= 1000 ? 1080 : (videoHeight >= 680 ? 720 : (videoHeight >= 450 ? 480 : 360))) + "p");
            qualityChipTv.setTextColor(Color.WHITE);
        } else {
            qualityChipTv.setText("Auto");
            qualityChipTv.setTextColor(Color.WHITE);
        }
    }

    /** Fetches HLS variants in the background, then runs the given action on the UI thread. */
    private void loadVariantsThen(final Runnable action) {
        if (mediaPlayer == null) return;
        if (currentStreamVariants.size() > 1) {
            if (action != null) action.run();
            return;
        }
        if (action != null) pendingVariantAction = action;
        if (variantsFetchInFlight) return;
        variantsFetchInFlight = true;
        final UniversalPlayer mp = mediaPlayer;
        mp.fetchHlsVariantsAsync(new UniversalPlayer.VariantCallback() {
            @Override public void onVariantsLoaded(List<UniversalPlayer.StreamVariant> variants) {
                variantsFetchInFlight = false;
                if (mediaPlayer != mp) return;
                currentStreamVariants.clear();
                if (variants != null) currentStreamVariants.addAll(variants);
                updateQualityChipLabel();
                Runnable next = pendingVariantAction;
                pendingVariantAction = null;
                if (next != null) next.run();
            }
        });
    }

    private void showVideoQualityDialog() {
        // HLS variants are loaded lazily and only once: opening a channel never waits for
        // this extra playlist round-trip, but the quality menu still shows real renditions.
        if (currentStreamVariants.isEmpty() && mediaPlayer != null
                && UniversalPlayer.isHttpStream(mediaPlayer.getMasterUriStr())) {
            Toast.makeText(this, "Loading quality options…", Toast.LENGTH_SHORT).show();
            loadVariantsThen(new Runnable() {
                @Override public void run() { showVideoQualityDialog(); }
            });
            return;
        }
        final List<UniversalPlayer.StreamVariant> options = new ArrayList<>();
        if (currentStreamVariants.size() > 1) {
            options.addAll(currentStreamVariants);
        } else {
            String master = mediaPlayer != null ? mediaPlayer.getMasterUriStr() : "";
            options.add(new UniversalPlayer.StreamVariant("Auto (Recommended)", 0, 0, master));
            options.add(new UniversalPlayer.StreamVariant("1080p Full HD", 1080, 0, master));
            options.add(new UniversalPlayer.StreamVariant("720p HD", 720, 0, master));
            options.add(new UniversalPlayer.StreamVariant("480p SD", 480, 0, master));
            options.add(new UniversalPlayer.StreamVariant("360p", 360, 0, master));
            options.add(new UniversalPlayer.StreamVariant("240p Data Saver", 240, 0, master));
        }
        String[] labels = new String[options.size()];
        int checked = 0;
        for (int i = 0; i < options.size(); i++) {
            UniversalPlayer.StreamVariant v = options.get(i);
            boolean isSel = (v.height == selectedQualityHeight);
            if (isSel) checked = i;
            String note = (i == 0 && videoHeight > 0) ? " (" + videoHeight + "p)" : "";
            labels[i] = v.label + note + (isSel ? "  ✓" : "");
        }
        new AlertDialog.Builder(this)
                .setTitle("📺 Video Quality (Resolution)")
                .setSingleChoiceItems(labels, checked, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        UniversalPlayer.StreamVariant chosen = options.get(which);
                        selectedQualityHeight = chosen.height;
                        updateQualityChipLabel();
                        if (mediaPlayer != null) {
                            if (UniversalPlayer.isHttpStream(mediaPlayer.getMasterUriStr())) {
                                mediaPlayer.switchStreamQuality(chosen.height, chosen.url);
                                showHud("📺 Quality: " + chosen.label);
                            } else {
                                showHud("📺 Quality: " + chosen.label + " (Source Native)");
                            }
                        }
                        dialog.dismiss();
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void autoSelectPreferredAudioTrack(UniversalPlayer mp) {
        String pref = settings.getPreferredAudioLang();
        if (SettingsStore.AUDIO_LANG_AUTO.equals(pref) || mp == null) return;
        String targetCode = SettingsStore.AUDIO_LANG_HINDI.equals(pref) ? "hi" : "en";
        try {
            List<UniversalPlayer.TrackOption> tracks = mp.getAudioTracks();
            for (UniversalPlayer.TrackOption t : tracks) {
                if ((t.language != null && t.language.toLowerCase(Locale.US).startsWith(targetCode))
                        || (t.label != null && t.label.toLowerCase(Locale.US).contains(targetCode))) {
                    mp.selectAudioTrack(t.id);
                    return;
                }
            }
        } catch (Throwable ignored) {}
    }

    private void showAudioAndSubtitleDialog() {
        if (!isPrepared || mediaPlayer == null) {
            Toast.makeText(this, "Player not ready yet", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            final List<UniversalPlayer.TrackOption> tracks = mediaPlayer.getAudioTracks();
            if (tracks.isEmpty()) {
                Toast.makeText(this, "Only 1 default audio stream in this file", Toast.LENGTH_SHORT).show();
                return;
            }
            final String[] labels = new String[tracks.size()];
            for (int i = 0; i < tracks.size(); i++) {
                UniversalPlayer.TrackOption t = tracks.get(i);
                labels[i] = t.label + (t.selected ? "  ✓" : "");
            }
            new AlertDialog.Builder(this)
                    .setTitle("Select Audio Track")
                    .setItems(labels, new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            UniversalPlayer.TrackOption chosen = tracks.get(which);
                            if (mediaPlayer != null && mediaPlayer.selectAudioTrack(chosen.id)) {
                                showHud("Audio: " + chosen.label);
                            } else {
                                Toast.makeText(PlayerActivity.this,
                                        "Could not switch audio track", Toast.LENGTH_SHORT).show();
                            }
                        }
                    })
                    .show();
        } catch (Throwable t) {
            Toast.makeText(this, "Audio tracks unavailable", Toast.LENGTH_SHORT).show();
        }
    }

    private void showSubtitleTrackDialog() {
        if (!isPrepared || mediaPlayer == null) return;
        try {
            final List<UniversalPlayer.TrackOption> tracks = mediaPlayer.getSubtitleTracks();
            final String[] labels = new String[tracks.size() + 3];
            labels[0] = "Off (No Subtitles)";
            labels[1] = "📂  Load External Subtitle (.srt / .ass / .vtt)";
            labels[2] = "🔄  Subtitle & Audio Delay Sync (" + mediaPlayer.getSubtitleDelayMs() + " ms)";
            for (int i = 0; i < tracks.size(); i++) {
                UniversalPlayer.TrackOption t = tracks.get(i);
                labels[i + 3] = t.label + (t.selected ? "  ✓" : "");
            }
            new AlertDialog.Builder(this)
                    .setTitle("💬 Subtitles (KMPlayer Pro)")
                    .setItems(labels, new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            if (mediaPlayer == null) return;
                            if (which == 0) {
                                mediaPlayer.selectSubtitleTrack(-1);
                                showHud("Subtitles OFF");
                            } else if (which == 1) {
                                openSubtitlePicker();
                            } else if (which == 2) {
                                showSyncDelayDialog();
                            } else {
                                UniversalPlayer.TrackOption chosen = tracks.get(which - 3);
                                mediaPlayer.selectSubtitleTrack(chosen.id);
                                showHud(chosen.label);
                            }
                        }
                    })
                    .show();
        } catch (Throwable ignored) {
            Toast.makeText(this, "No embedded subtitles found", Toast.LENGTH_SHORT).show();
        }
    }

    private void updateSurfaceSize() {
        if (isCurrentAudio()) return;
        int containerW = rootLayout.getWidth();
        int containerH = rootLayout.getHeight();
        if (containerW <= 0 || containerH <= 0 || videoWidth <= 0 || videoHeight <= 0) return;

        float targetRatio;
        if (aspectMode == ASPECT_16_9) targetRatio = 16f / 9f;
        else if (aspectMode == ASPECT_4_3) targetRatio = 4f / 3f;
        else targetRatio = (float) videoWidth / (float) videoHeight;

        int outW;
        int outH;
        boolean inPip = Build.VERSION.SDK_INT >= 26 && isInPictureInPictureMode();
        boolean stretchFull = (aspectMode == ASPECT_FULL_STRETCH && !inPip);
        boolean fixedBoxRatio = (!inPip && (aspectMode == ASPECT_16_9 || aspectMode == ASPECT_4_3));
        if (stretchFull) {
            // Stretch video edge-to-edge to full screen without cropping
            outW = containerW;
            outH = containerH;
        } else {
            float containerRatio = (float) containerW / (float) containerH;
            if (targetRatio > containerRatio) {
                outW = containerW;
                outH = Math.round(containerW / targetRatio);
            } else {
                outH = containerH;
                outW = Math.round(containerH * targetRatio);
            }
        }
        videoTextureView.setLayoutParams(new FrameLayout.LayoutParams(outW, outH, Gravity.CENTER));
        if (mediaPlayer != null) {
            mediaPlayer.setSurfaceContainerSize(outW, outH);
            mediaPlayer.setDisplayAspectMode(stretchFull || fixedBoxRatio, outW, outH);
        }
    }

    private void togglePlayPause() {
        if (isServiceAudioActive()) {
            MusicPlaybackService.getInstance().togglePlayPause();
            updatePlayPauseLabels();
            return;
        }
        if (!isPrepared || mediaPlayer == null) return;
        if (mediaPlayer.isPlaying()) {
            mediaPlayer.pause();
            handler.removeCallbacks(hideControlsRunnable);
            setControlsVisible(true);
        } else {
            int dur = Math.max(0, mediaPlayer.getDuration());
            if (dur > 1000 && mediaPlayer.getCurrentPosition() >= dur - 800) {
                mediaPlayer.seekTo(0);
            }
            requestAudioFocus();
            mediaPlayer.start();
            scheduleHideControls();
        }
        updatePlayPauseLabels();
    }

    private void updatePlayPauseLabels() {
        boolean playing = false;
        try {
            UniversalPlayer mp = activePlayer();
            playing = activePrepared() && mp != null && mp.isPlaying();
        } catch (Exception ignored) {}
        setButtonGlyph(playPauseCenterBtn, playing ? GLYPH_PAUSE : GLYPH_PLAY, 26, Color.BLACK);
        if (musicPlayPauseBtn != null) {
            musicPlayPauseBtn.setText(playing ? "❚❚" : "▶");
        }

        boolean keepScreen = isForeground && playing && !isCurrentAudio();
        if (keepScreen) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }

        handler.removeCallbacks(progressRunnable);
        handler.removeCallbacks(eqVisRunnable);
        if (isForeground && playing) {
            handler.post(progressRunnable);
            if (isCurrentAudio()) {
                handler.post(eqVisRunnable);
            }
        }
        syncMusicVirtualView();
        notifyPartySyncFromPlayer(playing, activePlayer() != null ? activePlayer().getCurrentPosition() : 0L);
        if (Build.VERSION.SDK_INT >= 26 && isInPictureInPictureMode()) {
            try { setPictureInPictureParams(buildPipParams(playing)); } catch (Throwable ignored) {}
        }
    }

    private Bitmap loadAssetBitmap(String name, int sampleSize) {
        try {
            InputStream is = getAssets().open(name);
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sampleSize;
            Bitmap bmp = BitmapFactory.decodeStream(is, null, opts);
            is.close();
            return bmp;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void updateSleepBtnLabel() {
        if (sleepBtn == null) return;
        if (stopAfterCurrentTrack) {
            sleepBtn.setCompoundDrawables(null, null, null, null);
            sleepBtn.setPadding(0, 0, 0, 0);
            sleepBtn.setText("End");
            sleepBtn.setTextSize(10);
            sleepBtn.setTextColor(UiHelper.ACCENT);
            sleepBtn.setTypeface(null, Typeface.BOLD);
        } else if (sleepMinutes > 0) {
            sleepBtn.setCompoundDrawables(null, null, null, null);
            sleepBtn.setPadding(0, 0, 0, 0);
            sleepBtn.setText(sleepMinutes + "m");
            sleepBtn.setTextSize(10.5f);
            sleepBtn.setTextColor(UiHelper.ACCENT);
            sleepBtn.setTypeface(null, Typeface.BOLD);
        } else {
            sleepBtn.setText("");
            setButtonGlyph(sleepBtn, GLYPH_SLEEP, 18, Color.WHITE);
        }
    }

    private void showSleepTimerDialog() {
        final String[] opts = {"Off", "After This Track", "15 minutes", "30 minutes", "45 minutes", "60 minutes"};
        final int[] mins = {0, -1, 15, 30, 45, 60};
        new AlertDialog.Builder(this)
                .setTitle("Sleep Timer")
                .setItems(opts, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        handler.removeCallbacks(sleepStopRunnable);
                        int choice = mins[which];
                        if (choice == -1) {
                            sleepMinutes = 0;
                            stopAfterCurrentTrack = true;
                            if (isServiceAudioActive()) {
                                MusicPlaybackService.getInstance().setSleepTimerMinutes(0);
                                MusicPlaybackService.getInstance().setStopAfterTrack(true);
                            }
                            updateSleepBtnLabel();
                            showHud("⏱ Will stop after this track");
                        } else {
                            stopAfterCurrentTrack = false;
                            sleepMinutes = choice;
                            if (isServiceAudioActive()) {
                                MusicPlaybackService.getInstance().setStopAfterTrack(false);
                                MusicPlaybackService.getInstance().setSleepTimerMinutes(sleepMinutes);
                            } else if (sleepMinutes > 0) {
                                handler.postDelayed(sleepStopRunnable, sleepMinutes * 60L * 1000L);
                            }
                            updateSleepBtnLabel();
                            showHud(sleepMinutes > 0 ? ("Sleep Timer: " + sleepMinutes + "m") : "Sleep Timer Off");
                        }
                    }
                })
                .show();
    }

    private void seekBy(int deltaMs) {
        UniversalPlayer mp = activePlayer();
        if (!activePrepared() || mp == null) return;
        int dur = Math.max(0, mp.getDuration());
        int target = Math.max(0, Math.min(dur, mp.getCurrentPosition() + deltaMs));
        if (isServiceAudioActive()) {
            MusicPlaybackService.getInstance().seekTo(target);
        } else {
            mp.seekTo(target);
        }
        updateProgress();
        scheduleHideControls();
    }

    private void playNext(boolean userInitiated) {
        if (isServiceAudioActive()) {
            MusicPlaybackService.getInstance().playNext(userInitiated);
            return;
        }
        if (queueUris.size() <= 1) {
            if (!userInitiated && SettingsStore.REPEAT_ALL.equals(settings.getRepeatMode())) {
                playAtIndex(currentIndex);
            }
            return;
        }
        if (settings.isShuffle()) {
            int next = currentIndex;
            while (next == currentIndex) {
                next = random.nextInt(queueUris.size());
            }
            playAtIndex(next);
        } else {
            playAtIndex(currentIndex + 1);
        }
    }

    private void playPrev() {
        if (isServiceAudioActive()) {
            MusicPlaybackService.getInstance().playPrev();
            return;
        }
        if (queueUris.size() <= 1) return;
        playAtIndex(currentIndex - 1);
    }

    private void cycleSpeed() {
        speedIndex = (speedIndex + 1) % SPEEDS.length;
        applySpeed();
        speedBtn.setText(SPEEDS[speedIndex] + "x");
        showHud("Speed " + SPEEDS[speedIndex] + "x");
        scheduleHideControls();
    }

    private void applySpeed() {
        applyDirectSpeedPitch(SPEEDS[speedIndex], currentPitch);
        if (speedBtn != null) speedBtn.setText(SPEEDS[speedIndex] + "x");
    }

    private void applyDirectSpeedPitch(float spd, float pch) {
        if (isServiceAudioActive()) {
            MusicPlaybackService.getInstance().setPlaybackSpeed(spd);
            MusicPlaybackService.getInstance().setPlaybackPitch(pch);
            return;
        }
        if (isPrepared && mediaPlayer != null) {
            mediaPlayer.setSpeedAndPitch(spd, pch);
        }
    }

    private void cycleAspect() {
        aspectMode = (aspectMode + 1) % ASPECT_LABELS.length;
        aspectBtn.setText("⛶ " + ASPECT_LABELS[aspectMode]);
        updateSurfaceSize();
        showHud("Display: " + ASPECT_LABELS[aspectMode]);
        scheduleHideControls();
    }

    private void cycleRepeatMode() {
        String cur = settings.getRepeatMode();
        int nextIdx = 0;
        for (int i = 0; i < SettingsStore.REPEAT_MODES.length; i++) {
            if (SettingsStore.REPEAT_MODES[i].equals(cur)) {
                nextIdx = (i + 1) % SettingsStore.REPEAT_MODES.length;
                break;
            }
        }
        String next = SettingsStore.REPEAT_MODES[nextIdx];
        settings.setRepeatMode(next);
        refreshHeaderState();
        showHud("Repeat: " + next);
    }

    private void requestAudioFocus() {
        if (audioManager == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                if (audioFocusRequest == null) {
                    audioFocusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                            .setAudioAttributes(DolbyAudioEngine.buildMediaAudioAttributes(isCurrentAudio()))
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

    private void applyVideoEnhanceFilter() {
        if (videoTextureView == null) return;
        String preset = settings.getVideoEnhancePreset();
        if (SettingsStore.ENH_STANDARD.equals(preset)
                && settings.getVideoBrightness() == 0
                && settings.getVideoContrastPct() == 100
                && settings.getVideoSaturationPct() == 100
                && settings.getVideoWarmth() == 0) {
            videoTextureView.setLayerType(View.LAYER_TYPE_NONE, null);
            return;
        }
        float bright = settings.getVideoBrightness(); // -40 .. +40
        float contrast = settings.getVideoContrastPct() / 100f; // 0.75 .. 1.45
        float sat = settings.getVideoSaturationPct() / 100f; // 0.60 .. 1.60
        float warmth = settings.getVideoWarmth(); // -25 .. +25

        ColorMatrix cm = new ColorMatrix();
        cm.setSaturation(sat);

        float translate = (-0.5f * contrast + 0.5f) * 255f + bright * 1.5f;
        float rScale = contrast + (warmth > 0 ? warmth * 0.005f : 0f);
        float gScale = contrast;
        float bScale = contrast + (warmth < 0 ? (-warmth) * 0.005f : (warmth > 0 ? -warmth * 0.004f : 0f));
        ColorMatrix contrastWarmth = new ColorMatrix(new float[]{
                rScale, 0, 0, 0, translate + Math.max(0f, warmth) * 0.6f,
                0, gScale, 0, 0, translate,
                0, 0, bScale, 0, translate + Math.max(0f, -warmth) * 0.6f,
                0, 0, 0, 1, 0
        });
        cm.postConcat(contrastWarmth);
        enhancePaint.setColorFilter(new ColorMatrixColorFilter(cm));
        videoTextureView.setLayerType(View.LAYER_TYPE_HARDWARE, enhancePaint);
    }

    private void showVideoEnhanceOverlay() {
        overlayContainer.removeAllViews();
        ScrollView scroll = new ScrollView(this);
        scroll.setBackground(UiHelper.borderedRectPx(
                this, UiHelper.BG_MODAL, UiHelper.ACCENT_DIM, 1, 16));

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = UiHelper.dp(this, 16);
        box.setPadding(pad, pad, pad, pad);
        box.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {}
        });
        scroll.addView(box);

        TextView hdr = new TextView(this);
        hdr.setText("✨ Video Enhance HD Studio");
        hdr.setTextColor(UiHelper.TEXT_PRIMARY);
        hdr.setTextSize(16);
        hdr.setTypeface(null, Typeface.BOLD);
        box.addView(hdr);

        final TextView subTv = new TextView(this);
        subTv.setText("Preset: " + settings.getVideoEnhancePreset() + " • Real-time GPU Picture Engine");
        subTv.setTextColor(UiHelper.ACCENT);
        subTv.setTextSize(11);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.bottomMargin = UiHelper.dp(this, 10);
        subTv.setLayoutParams(sLp);
        box.addView(subTv);

        final TextView[] presetBtns = new TextView[SettingsStore.VIDEO_ENHANCE_PRESETS.length];
        final SeekBar[] bars = new SeekBar[4];
        final TextView[] valTvs = new TextView[4];

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r2Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r2Lp.topMargin = UiHelper.dp(this, 6);
        row2.setLayoutParams(r2Lp);

        for (int i = 0; i < SettingsStore.VIDEO_ENHANCE_PRESETS.length; i++) {
            final String p = SettingsStore.VIDEO_ENHANCE_PRESETS[i];
            TextView pill = UiHelper.makePill(this, p, p.equals(settings.getVideoEnhancePreset()));
            pill.setTextSize(11);
            pill.setPadding(UiHelper.dp(this, 4), UiHelper.dp(this, 6),
                    UiHelper.dp(this, 4), UiHelper.dp(this, 6));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            boolean firstInRow = (i == 0 || i == 4);
            if (!firstInRow) lp.leftMargin = UiHelper.dp(this, 4);
            pill.setLayoutParams(lp);
            presetBtns[i] = pill;
            pill.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    settings.setVideoEnhancePreset(p);
                    applyVideoEnhanceFilter();
                    refreshHeaderState();
                    syncEnhanceUi(presetBtns, bars, valTvs, subTv);
                }
            });
            if (i < 4) row1.addView(pill);
            else row2.addView(pill);
        }
        box.addView(row1);
        box.addView(row2);

        String[] names = {"Brightness", "Contrast", "HD Color Boost", "Warmth / Eye Care"};
        int[] maxes = {80, 70, 100, 50};
        final int[] offsets = {-40, 75, 60, -25};
        int[] curVals = {
                settings.getVideoBrightness() + 40,
                settings.getVideoContrastPct() - 75,
                settings.getVideoSaturationPct() - 60,
                settings.getVideoWarmth() + 25
        };

        for (int i = 0; i < 4; i++) {
            final int idx = i;
            TextView lbl = new TextView(this);
            lbl.setText(names[i]);
            lbl.setTextColor(UiHelper.TEXT_SECONDARY);
            lbl.setTextSize(12);
            LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lLp.topMargin = UiHelper.dp(this, 10);
            lbl.setLayoutParams(lLp);
            box.addView(lbl);

            LinearLayout slRow = new LinearLayout(this);
            slRow.setOrientation(LinearLayout.HORIZONTAL);
            slRow.setGravity(Gravity.CENTER_VERTICAL);

            SeekBar sb = new SeekBar(this);
            sb.setMax(maxes[i]);
            sb.setProgress(Math.max(0, Math.min(maxes[i], curVals[i])));
            sb.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            bars[i] = sb;
            slRow.addView(sb);

            TextView valTv = new TextView(this);
            valTv.setTextColor(UiHelper.ACCENT);
            valTv.setTextSize(11);
            valTv.setGravity(Gravity.END);
            valTv.setLayoutParams(new LinearLayout.LayoutParams(
                    UiHelper.dp(this, 48), ViewGroup.LayoutParams.WRAP_CONTENT));
            valTvs[i] = valTv;
            slRow.addView(valTv);
            box.addView(slRow);

            sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    if (fromUser) {
                        int b = bars[0].getProgress() - 40;
                        int c = bars[1].getProgress() + 75;
                        int s = bars[2].getProgress() + 60;
                        int w = bars[3].getProgress() - 25;
                        settings.setCustomVideoEnhance(b, c, s, w);
                        applyVideoEnhanceFilter();
                        refreshHeaderState();
                        syncEnhanceUi(presetBtns, bars, valTvs, subTv);
                    }
                }
                @Override public void onStartTrackingTouch(SeekBar seekBar) {}
                @Override public void onStopTrackingTouch(SeekBar seekBar) {}
            });
        }
        syncEnhanceUi(presetBtns, bars, valTvs, subTv);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brLp.topMargin = UiHelper.dp(this, 14);
        btnRow.setLayoutParams(brLp);

        android.widget.Button resetBtn = new android.widget.Button(this);
        resetBtn.setText("Reset Standard");
        resetBtn.setAllCaps(false);
        resetBtn.setTextSize(12);
        resetBtn.setTextColor(UiHelper.TEXT_PRIMARY);
        resetBtn.setBackground(UiHelper.borderedRectPx(
                this, UiHelper.BG_ELEVATED, UiHelper.ACCENT, 1, 10));
        resetBtn.setLayoutParams(new LinearLayout.LayoutParams(0, UiHelper.dp(this, 40), 1f));
        resetBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                settings.setVideoEnhancePreset(SettingsStore.ENH_STANDARD);
                applyVideoEnhanceFilter();
                refreshHeaderState();
                syncEnhanceUi(presetBtns, bars, valTvs, subTv);
            }
        });
        btnRow.addView(resetBtn);

        android.widget.Button doneBtn = new android.widget.Button(this);
        doneBtn.setText("Done");
        doneBtn.setAllCaps(false);
        doneBtn.setTextSize(12);
        doneBtn.setTextColor(UiHelper.isLightTheme(this) ? Color.WHITE : UiHelper.BG_DARK);
        doneBtn.setBackground(UiHelper.roundRectPx(this, UiHelper.ACCENT, 10));
        LinearLayout.LayoutParams dbLp = new LinearLayout.LayoutParams(
                UiHelper.dp(this, 96), UiHelper.dp(this, 40));
        dbLp.leftMargin = UiHelper.dp(this, 8);
        doneBtn.setLayoutParams(dbLp);
        doneBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { hideOverlay(); }
        });
        btnRow.addView(doneBtn);
        box.addView(btnRow);

        overlayContainer.addView(scroll, new FrameLayout.LayoutParams(
                UiHelper.dp(this, 360), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        overlayContainer.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideControlsRunnable);
    }

    private void syncEnhanceUi(TextView[] presetBtns, SeekBar[] bars, TextView[] valTvs, TextView subTv) {
        String active = settings.getVideoEnhancePreset();
        subTv.setText("Preset: " + active + " • Real-time GPU Picture Engine");
        for (int i = 0; i < SettingsStore.VIDEO_ENHANCE_PRESETS.length; i++) {
            boolean sel = SettingsStore.VIDEO_ENHANCE_PRESETS[i].equals(active);
            presetBtns[i].setTextColor(sel
                    ? (UiHelper.isLightTheme(this) ? Color.WHITE : UiHelper.BG_DARK)
                    : UiHelper.TEXT_SECONDARY);
            presetBtns[i].setBackground(sel
                    ? UiHelper.roundRectPx(this, UiHelper.ACCENT, 18)
                    : UiHelper.borderedRectPx(this, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 18));
        }
        int b = settings.getVideoBrightness();
        int c = settings.getVideoContrastPct();
        int s = settings.getVideoSaturationPct();
        int w = settings.getVideoWarmth();
        if (bars[0].getProgress() != b + 40) bars[0].setProgress(b + 40);
        if (bars[1].getProgress() != c - 75) bars[1].setProgress(c - 75);
        if (bars[2].getProgress() != s - 60) bars[2].setProgress(s - 60);
        if (bars[3].getProgress() != w + 25) bars[3].setProgress(w + 25);
        valTvs[0].setText((b >= 0 ? "+" : "") + b);
        valTvs[1].setText(c + "%");
        valTvs[2].setText(s + "%");
        valTvs[3].setText((w >= 0 ? "+" : "") + w);
    }

    private void showAtmosOverlay() {
        overlayContainer.removeAllViews();
        UniversalPlayer mp = activePlayer();
        int sessionId = (mp != null && activePrepared()) ? mp.getAudioSessionId() : 0;
        ScrollView panel = DolbyDialogHelper.buildPanelView(
                this, activeAtmosEngine(), sessionId,
                new Runnable() {
                    @Override public void run() { refreshHeaderState(); }
                },
                new Runnable() {
                    @Override public void run() { hideOverlay(); }
                });
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                UiHelper.dp(this, 360), UiHelper.dp(this, 460), Gravity.CENTER);
        panel.setLayoutParams(lp);
        overlayContainer.addView(panel);
        overlayContainer.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideControlsRunnable);
    }

    private void showQueueOverlay() {
        overlayContainer.removeAllViews();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(UiHelper.borderedRectPx(
                this, UiHelper.BG_MODAL, UiHelper.BORDER_SUBTLE, 1, 16));
        int pad = UiHelper.dp(this, 14);
        box.setPadding(pad, pad, pad, pad);
        box.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {}
        });

        LinearLayout hdrRow = new LinearLayout(this);
        hdrRow.setOrientation(LinearLayout.HORIZONTAL);
        hdrRow.setGravity(Gravity.CENTER_VERTICAL);
        hdrRow.setPadding(0, 0, 0, UiHelper.dp(this, 8));

        final TextView hdr = new TextView(this);
        hdr.setText("Up Next (" + queueTitles.size() + ")");
        hdr.setTextColor(UiHelper.TEXT_PRIMARY);
        hdr.setTextSize(16);
        hdr.setTypeface(null, Typeface.BOLD);
        hdr.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        hdrRow.addView(hdr);

        final TextView shufPill = new TextView(this);
        shufPill.setText(settings.isShuffle() ? "🔀 Shuffle ON" : "🔀 Shuffle");
        shufPill.setTextColor(settings.isShuffle() ? Color.WHITE : UiHelper.ACCENT);
        shufPill.setTextSize(11);
        shufPill.setTypeface(null, Typeface.BOLD);
        shufPill.setPadding(UiHelper.dp(this, 10), UiHelper.dp(this, 5),
                UiHelper.dp(this, 10), UiHelper.dp(this, 5));
        shufPill.setBackground(UiHelper.borderedRectPx(this,
                settings.isShuffle() ? UiHelper.ACCENT : UiHelper.BG_ELEVATED,
                UiHelper.ACCENT, 1, 14));
        shufPill.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean next = !settings.isShuffle();
                settings.setShuffle(next);
                shufPill.setText(next ? "🔀 Shuffle ON" : "🔀 Shuffle");
                shufPill.setTextColor(next ? Color.WHITE : UiHelper.ACCENT);
                shufPill.setBackground(UiHelper.borderedRectPx(PlayerActivity.this,
                        next ? UiHelper.ACCENT : UiHelper.BG_ELEVATED, UiHelper.ACCENT, 1, 14));
                refreshHeaderState();
                showHud(next ? "🔀 Shuffle ON" : "🔀 Shuffle OFF");
            }
        });
        hdrRow.addView(shufPill);
        box.addView(hdrRow);

        TextView tip = new TextView(this);
        tip.setText("Tap to play • Long-press for Play Next or Remove");
        tip.setTextColor(UiHelper.TEXT_SECONDARY);
        tip.setTextSize(11);
        tip.setPadding(0, 0, 0, UiHelper.dp(this, 8));
        box.addView(tip);

        ListView lv = new ListView(this);
        lv.setDividerHeight(UiHelper.dp(this, 1));
        final ArrayAdapter<String> adapter = new ArrayAdapter<String>(
                this, android.R.layout.simple_list_item_1, queueTitles) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                TextView tv = (TextView) super.getView(position, convertView, parent);
                boolean active = position == currentIndex;
                tv.setText((active ? "▶ " : (position + 1) + ". ") + queueTitles.get(position));
                tv.setTextColor(active ? UiHelper.ACCENT : UiHelper.TEXT_PRIMARY);
                tv.setTextSize(13);
                tv.setSingleLine(true);
                tv.setBackgroundColor(active ? UiHelper.ACCENT_DIM : Color.TRANSPARENT);
                return tv;
            }
        };
        lv.setAdapter(adapter);
        lv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                hideOverlay();
                playAtIndex(position);
            }
        });
        lv.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(AdapterView<?> parent, View view, final int position, long id) {
                if (position == currentIndex || queueTitles.size() <= 1) return true;
                String[] acts = {"⏭ Play Next", "🗑 Remove from Queue"};
                new AlertDialog.Builder(PlayerActivity.this)
                        .setTitle(queueTitles.get(position))
                        .setItems(acts, new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                if (w == 0) {
                                    int target = position < currentIndex ? currentIndex : currentIndex + 1;
                                    if (isServiceAudioActive()) {
                                        MusicPlaybackService svc = MusicPlaybackService.getInstance();
                                        svc.moveQueueItemToNext(position);
                                        syncQueueFromService(svc);
                                    } else if (position != target) {
                                        String u = queueUris.remove(position);
                                        String t = queueTitles.remove(position);
                                        String a = queueArtists.remove(position);
                                        boolean ia = queueIsAudio.remove(position);
                                        long aid = queueAlbumIds.remove(position);
                                        if (position < currentIndex) currentIndex--;
                                        int ins = Math.min(queueUris.size(), currentIndex + 1);
                                        queueUris.add(ins, u);
                                        queueTitles.add(ins, t);
                                        queueArtists.add(ins, a);
                                        queueIsAudio.add(ins, ia);
                                        queueAlbumIds.add(ins, aid);
                                    }
                                    showHud("⏭ Moved to Play Next");
                                } else {
                                    if (isServiceAudioActive()) {
                                        MusicPlaybackService svc = MusicPlaybackService.getInstance();
                                        svc.removeQueueItem(position);
                                        syncQueueFromService(svc);
                                    } else {
                                        queueUris.remove(position);
                                        queueTitles.remove(position);
                                        queueArtists.remove(position);
                                        queueIsAudio.remove(position);
                                        queueAlbumIds.remove(position);
                                        if (position < currentIndex) currentIndex--;
                                    }
                                    showHud("Removed from queue");
                                }
                                hdr.setText("Up Next (" + queueTitles.size() + ")");
                                adapter.notifyDataSetChanged();
                            }
                        })
                        .show();
                return true;
            }
        });
        lv.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiHelper.dp(this, 300)));
        box.addView(lv);

        overlayContainer.addView(box, new FrameLayout.LayoutParams(
                UiHelper.dp(this, 344), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        overlayContainer.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideControlsRunnable);
    }

    private void syncQueueFromService(MusicPlaybackService svc) {
        if (svc == null) return;
        queueUris.clear(); queueUris.addAll(svc.getQueueUris());
        queueTitles.clear(); queueTitles.addAll(svc.getQueueTitles());
        queueArtists.clear(); queueArtists.addAll(svc.getQueueArtists());
        queueIsAudio.clear(); queueIsAudio.addAll(svc.getQueueIsAudio());
        queueAlbumIds.clear(); queueAlbumIds.addAll(svc.getQueueAlbumIds());
        currentIndex = svc.getCurrentIndex();
    }

    private void hideOverlay() {
        overlayContainer.setVisibility(View.GONE);
        overlayContainer.removeAllViews();
        scheduleHideControls();
    }

    private void setScreenLocked(boolean locked) {
        isScreenLocked = locked;
        if (locked) {
            handler.removeCallbacks(hideSwipeOsdRunnable);
            if (swipeOsdView != null) swipeOsdView.setVisibility(View.GONE);
            setControlsVisible(false);
            showUnlockButtonTemporarily();
            showHud("Screen Locked");
        } else {
            handler.removeCallbacks(hideUnlockRunnable);
            if (unlockBtn != null) unlockBtn.setVisibility(View.GONE);
            setControlsVisible(true);
            scheduleHideControls();
            showHud("Screen Unlocked");
        }
    }

    private void showUnlockButtonTemporarily() {
        if (unlockBtn == null) return;
        unlockBtn.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideUnlockRunnable);
        handler.postDelayed(hideUnlockRunnable, 2500);
    }

    private void setControlsVisible(final boolean visible) {
        controlsVisible = visible;
        final boolean audio = isCurrentAudio();
        if (visible) {
            topBar.setVisibility(View.VISIBLE);
            topBar.animate().alpha(1f).setDuration(150).withEndAction(null).start();
            if (!audio) {
                if (videoQuickBar != null) {
                    videoQuickBar.setVisibility(View.VISIBLE);
                    videoQuickBar.animate().alpha(1f).setDuration(150).withEndAction(null).start();
                }
                bottomBar.setVisibility(View.VISIBLE);
                bottomBar.animate().alpha(1f).setDuration(150).withEndAction(null).start();
                centerControls.setVisibility(View.VISIBLE);
                centerControls.animate().alpha(1f).setDuration(150).withEndAction(null).start();
            } else {
                if (videoQuickBar != null) videoQuickBar.setVisibility(View.GONE);
                bottomBar.setVisibility(View.GONE);
                centerControls.setVisibility(View.GONE);
            }
        } else {
            topBar.animate().alpha(0f).setDuration(150).withEndAction(new Runnable() {
                @Override public void run() { if (!controlsVisible) topBar.setVisibility(View.GONE); }
            }).start();
            if (videoQuickBar != null) {
                videoQuickBar.animate().alpha(0f).setDuration(150).withEndAction(new Runnable() {
                    @Override public void run() { if (!controlsVisible || isCurrentAudio()) videoQuickBar.setVisibility(View.GONE); }
                }).start();
            }
            bottomBar.animate().alpha(0f).setDuration(150).withEndAction(new Runnable() {
                @Override public void run() { if (!controlsVisible) bottomBar.setVisibility(View.GONE); }
            }).start();
            centerControls.animate().alpha(0f).setDuration(150).withEndAction(new Runnable() {
                @Override public void run() { if (!controlsVisible || isCurrentAudio()) centerControls.setVisibility(View.GONE); }
            }).start();
        }
    }

    private void scheduleHideControls() {
        handler.removeCallbacks(hideControlsRunnable);
        if (!isCurrentAudio()) {
            handler.postDelayed(hideControlsRunnable, settings.getControlsHideSec() * 1000L);
        }
    }

    private void updateProgress() {
        UniversalPlayer mp = activePlayer();
        if (activePrepared() && mp != null && !isSeeking) {
            try {
                int pos = mp.getCurrentPosition();
                int dur = Math.max(0, mp.getDuration());
                if (abLoopStartMs >= 0 && abLoopEndMs > abLoopStartMs + 500 && pos >= abLoopEndMs) {
                    if (isServiceAudioActive()) MusicPlaybackService.getInstance().seekTo(abLoopStartMs);
                    else mp.seekTo(abLoopStartMs);
                    pos = abLoopStartMs;
                }
                seekBar.setProgress(pos);
                String posStr = VideoItem.formatDuration(pos);
                currentTimeTv.setText(posStr);
                if (totalTimeTv != null && dur > 0) {
                    totalTimeTv.setText(showRemainingTime
                            ? "-" + VideoItem.formatDuration(Math.max(0, dur - pos))
                            : VideoItem.formatDuration(dur));
                }
                if (musicCurrentTimeTv != null) musicCurrentTimeTv.setText(posStr);
                if (musicTotalTimeTv != null && dur > 0) {
                    musicTotalTimeTv.setText(VideoItem.formatDuration(dur));
                }
                if (musicWaveSeekBar != null) {
                    musicWaveSeekBar.setProgress(pos, dur);
                }
            } catch (Exception ignored) {}
        }
    }

    private void saveCurrentPosition() {
        if (isServiceAudioActive()) {
            MusicPlaybackService.getInstance().saveCurrentPosition();
            return;
        }
        if (isPrepared && mediaPlayer != null && currentIndex >= 0 && currentIndex < queueUris.size()) {
            try {
                settings.savePosition(
                        queueUris.get(currentIndex),
                        mediaPlayer.getCurrentPosition(),
                        mediaPlayer.getDuration());
            } catch (Exception ignored) {}
        }
    }

    @SuppressWarnings("deprecation")
    private void hideSystemBars() {
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                View decor = getWindow().getDecorView();
                WindowInsetsController ctrl = decor != null ? decor.getWindowInsetsController() : null;
                if (ctrl != null) {
                    ctrl.setSystemBarsBehavior(
                            WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                    ctrl.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                }
            } else {
                View decor = getWindow().getDecorView();
                decor.setSystemUiVisibility(
                        View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                                | View.SYSTEM_UI_FLAG_FULLSCREEN
                                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
            }
        } catch (Throwable ignored) {}
    }

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture st, int width, int height) {
        if (videoSurface != null) {
            try { videoSurface.release(); } catch (Throwable ignored) {}
        }
        videoSurface = new Surface(st);
        surfaceReady = true;
        if (mediaPlayer == null && !isCurrentAudio()) {
            playAtIndex(currentIndex);
        } else if (!isCurrentAudio() && mediaPlayer != null) {
            mediaPlayer.setSurfaceContainerSize(width, height);
            mediaPlayer.setSurface(videoSurface);
        }
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture st, int width, int height) {
        updateSurfaceSize();
    }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
        surfaceReady = false;
        if (mediaPlayer != null) {
            try { mediaPlayer.setSurface(null); } catch (Throwable ignored) {}
        }
        if (videoSurface != null) {
            try { videoSurface.release(); } catch (Throwable ignored) {}
            videoSurface = null;
        }
        return true;
    }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture st) {}

    private void releasePlayer() {
        spatial8dEnabled = false;
        activeAtmosEngine().setSpatialPan(1.0f, 1.0f);
        abandonAudioFocus();
        if (mediaPlayer != null) {
            mediaPlayer.release();
            mediaPlayer = null;
        }
        atmosEngine.releaseEffects();
    }

    @Override
    protected void onPause() {
        super.onPause();
        isForeground = false;
        handler.removeCallbacks(progressRunnable);
        handler.removeCallbacks(eqVisRunnable);
        if (!isServiceAudioActive()) {
            activeAtmosEngine().setSpatial8dMode(false);
            activeAtmosEngine().setSpatialPan(1.0f, 1.0f);
            UniversalPlayer curP = activePlayer();
            if (curP != null) activeAtmosEngine().applySpeakerBalance(curP);
        }
        handler.removeCallbacks(hideControlsRunnable);
        handler.removeCallbacks(hideHudRunnable);
        handler.removeCallbacks(hideSwipeOsdRunnable);
        if (musicVirtualView != null) {
            musicVirtualView.setState(false, false, false, "Auto 3D", 0f);
        }
        if (musicWaveSeekBar != null) {
            musicWaveSeekBar.setPlaying(false);
        }
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        saveCurrentPosition();
        boolean inPip = Build.VERSION.SDK_INT >= 26 && isInPictureInPictureMode();
        boolean keepPlaying = !settings.isZeroBackgroundBattery()
                && isCurrentAudio() && settings.isBackgroundAudio();
        UniversalPlayer mp = activePlayer();
        if (!inPip && !keepPlaying && activePrepared() && mp != null) {
            try {
                if (mp.isPlaying()) mp.pause();
            } catch (Exception ignored) {}
            if (isServiceAudioActive()) {
                MusicPlaybackService.getInstance().refreshNotification();
            }
            updatePlayPauseLabels();
        }
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (!isCurrentAudio()
                && settings.isPipEnabled()
                && !isScreenLocked
                && isPrepared
                && mediaPlayer != null
                && mediaPlayer.isPlaying()
                && overlayContainer.getVisibility() != View.VISIBLE) {
            enterVideoPipMode();
        }
    }

    @Override
    public void onPictureInPictureModeChanged(boolean isInPictureInPictureMode, Configuration newConfig) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig);
        if (isInPictureInPictureMode) {
            handler.removeCallbacks(hideControlsRunnable);
            topBar.setVisibility(View.GONE);
            bottomBar.setVisibility(View.GONE);
            centerControls.setVisibility(View.GONE);
            gestureHudTv.setVisibility(View.GONE);
            if (swipeOsdView != null) swipeOsdView.setVisibility(View.GONE);
            hideSeekPreview();
            if (unlockBtn != null) unlockBtn.setVisibility(View.GONE);
            overlayContainer.setVisibility(View.GONE);
            rootLayout.post(new Runnable() {
                @Override public void run() { updateSurfaceSize(); }
            });
        } else {
            rootLayout.post(new Runnable() {
                @Override public void run() {
                    updateSurfaceSize();
                    if (!isCurrentAudio()) {
                        setControlsVisible(true);
                        scheduleHideControls();
                    }
                }
            });
        }
    }

    private void enterVideoPipMode() {
        if (isCurrentAudio() || isFinishing()) return;
        if (Build.VERSION.SDK_INT < 26
                || !getPackageManager().hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
            Toast.makeText(this, "Pop-up (PiP) not supported on this device", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            boolean playing = isPrepared && mediaPlayer != null && mediaPlayer.isPlaying();
            enterPictureInPictureMode(buildPipParams(playing));
        } catch (Throwable t) {
            Toast.makeText(this, "Enable Picture-in-Picture permission in system settings", Toast.LENGTH_SHORT).show();
        }
    }

    private PictureInPictureParams buildPipParams(boolean playing) {
        int w = Math.max(1, videoWidth);
        int h = Math.max(1, videoHeight);
        float ratio = (float) w / (float) h;
        if (ratio < 0.42f) {
            w = 42;
            h = 100;
        } else if (ratio > 2.38f) {
            w = 238;
            h = 100;
        }
        ArrayList<RemoteAction> actions = new ArrayList<>();
        actions.add(makePipAction(android.R.drawable.ic_media_previous, "Previous", PIP_CMD_PREV, 201));
        actions.add(makePipAction(
                playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play,
                playing ? "Pause" : "Play", PIP_CMD_TOGGLE, 202));
        actions.add(makePipAction(android.R.drawable.ic_media_next, "Next", PIP_CMD_NEXT, 203));
        return new PictureInPictureParams.Builder()
                .setAspectRatio(new Rational(w, h))
                .setActions(actions)
                .build();
    }

    private RemoteAction makePipAction(int iconRes, String title, int cmd, int reqCode) {
        Intent i = new Intent(ACTION_PIP_CONTROL).setPackage(getPackageName());
        i.putExtra(EXTRA_PIP_CMD, cmd);
        PendingIntent pi = PendingIntent.getBroadcast(
                this, reqCode, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new RemoteAction(Icon.createWithResource(this, iconRes), title, title, pi);
    }

    private void showSeekPreview(SeekBar sb, int progressMs) {
        if (seekPreviewCard == null || seekPreviewTimeTv == null || isCurrentAudio()) return;
        seekPreviewTimeTv.setText(VideoItem.formatDuration(progressMs));

        int cardW = UiHelper.dp(this, 164);
        int[] sbLoc = new int[2];
        int[] rootLoc = new int[2];
        sb.getLocationInWindow(sbLoc);
        rootLayout.getLocationInWindow(rootLoc);
        int sbLeft = sbLoc[0] - rootLoc[0] + sb.getPaddingLeft();
        int sbUsable = Math.max(1, sb.getWidth() - sb.getPaddingLeft() - sb.getPaddingRight());
        float frac = sb.getMax() > 0 ? Math.max(0f, Math.min(1f, progressMs / (float) sb.getMax())) : 0f;
        float thumbX = sbLeft + frac * sbUsable;
        int margin = UiHelper.dp(this, 10);
        int maxX = Math.max(margin, rootLayout.getWidth() - cardW - margin);
        float x = Math.max(margin, Math.min(maxX, thumbX - cardW * 0.5f));

        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) seekPreviewCard.getLayoutParams();
        int desiredBottom = Math.max(UiHelper.dp(this, 94), bottomBar.getHeight() + UiHelper.dp(this, 8));
        if (lp.bottomMargin != desiredBottom) {
            lp.bottomMargin = desiredBottom;
            seekPreviewCard.setLayoutParams(lp);
        }
        seekPreviewCard.setTranslationX(x);
        if (seekPreviewCard.getVisibility() != View.VISIBLE) {
            seekPreviewCard.setVisibility(View.VISIBLE);
        }
        requestVideoPreviewFrame(progressMs);
    }

    private void hideSeekPreview() {
        pendingPreviewMs = -1;
        if (seekPreviewCard != null && seekPreviewCard.getVisibility() == View.VISIBLE) {
            seekPreviewCard.setVisibility(View.GONE);
        }
    }

    private void requestVideoPreviewFrame(int targetMs) {
        if (currentIndex < 0 || currentIndex >= queueUris.size() || isCurrentAudio()) return;
        final String uriStr = queueUris.get(currentIndex);
        if (UniversalPlayer.isHttpStream(uriStr)) return;
        long now = System.currentTimeMillis();
        pendingPreviewMs = targetMs;
        if (previewWorkerRunning.get()) return;
        if (now - lastPreviewFetchMs < 85 && Math.abs(targetMs - lastFetchedTargetMs) < 1200) return;
        previewWorkerRunning.set(true);
        previewExecutor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    while (!isFinishing() && isSeeking && pendingPreviewMs >= 0) {
                        int reqMs = pendingPreviewMs;
                        pendingPreviewMs = -1;
                        Bitmap frame = null;
                        synchronized (previewLock) {
                            try {
                                if (previewRetriever == null || !uriStr.equals(previewRetrieverUri)) {
                                    if (previewRetriever != null) {
                                        try { previewRetriever.release(); } catch (Throwable ignored) {}
                                    }
                                    previewRetriever = new MediaMetadataRetriever();
                                    previewRetriever.setDataSource(PlayerActivity.this, Uri.parse(uriStr));
                                    previewRetrieverUri = uriStr;
                                }
                                Bitmap raw = previewRetriever.getFrameAtTime(
                                        reqMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                                if (raw != null) {
                                    int tw = 320;
                                    int th = Math.max(180, Math.round(raw.getHeight() * (tw / (float) Math.max(1, raw.getWidth()))));
                                    frame = Bitmap.createScaledBitmap(raw, tw, th, true);
                                    if (frame != raw) raw.recycle();
                                }
                            } catch (Throwable ignored) {}
                        }
                        lastPreviewFetchMs = System.currentTimeMillis();
                        lastFetchedTargetMs = reqMs;
                        if (frame != null) {
                            final Bitmap showBmp = frame;
                            handler.post(new Runnable() {
                                @Override
                                public void run() {
                                    if (isSeeking && !isCurrentAudio() && seekPreviewIv != null) {
                                        seekPreviewIv.setImageBitmap(showBmp);
                                    }
                                }
                            });
                        }
                    }
                } finally {
                    previewWorkerRunning.set(false);
                }
            }
        });
    }

    private void releasePreviewRetriever() {
        synchronized (previewLock) {
            if (previewRetriever != null) {
                try { previewRetriever.release(); } catch (Throwable ignored) {}
                previewRetriever = null;
            }
            previewRetrieverUri = "";
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        boolean keepPlaying = !settings.isZeroBackgroundBattery()
                && isCurrentAudio() && settings.isBackgroundAudio();
        if (!keepPlaying && !isCurrentAudio() && isPrepared && mediaPlayer != null) {
            try {
                if (mediaPlayer.isPlaying()) mediaPlayer.pause();
            } catch (Exception ignored) {}
            updatePlayPauseLabels();
        }
        if (!keepPlaying && !isServiceAudioActive()) {
            atmosEngine.releaseEffects();
        }
    }

    @Override
    protected void onDestroy() {
        saveCurrentPosition();
        handler.removeCallbacksAndMessages(null);
        if (pipReceiverRegistered) {
            try { unregisterReceiver(pipReceiver); } catch (Throwable ignored) {}
            pipReceiverRegistered = false;
        }
        if (noisyRegistered) {
            try { unregisterReceiver(noisyReceiver); } catch (Throwable ignored) {}
            noisyRegistered = false;
        }
        if (deviceCbRegistered && audioManager != null) {
            try { audioManager.unregisterAudioDeviceCallback(audioDeviceCallback); } catch (Throwable ignored) {}
            deviceCbRegistered = false;
        }
        previewExecutor.shutdownNow();
        releasePreviewRetriever();
        MusicPlaybackService.setListener(null);
        PartySyncManager.setHostPlaybackDelegate(null);
        releasePlayer();
        boolean keepService = isCurrentAudio()
                && settings.isBackgroundAudio()
                && !settings.isZeroBackgroundBattery();
        if (!keepService && MusicPlaybackService.getInstance() != null) {
            MusicPlaybackService.stopPlayback(this);
        }
        super.onDestroy();
    }

    /** Sleek frosted graphical vertical OSD for Brightness & Volume swipe gestures. */
    private static final class SwipeOsdView extends View {
        private final float density;
        private boolean isBrightness = true;
        private float level = 0.5f;
        private int percent = 50;
        private int gradHeight = -1;
        private boolean gradBrightness = true;

        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint trackBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint trackBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint knobPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint arcBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pctPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint subPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private final RectF cardRect = new RectF();
        private final RectF trackRect = new RectF();
        private final RectF fillRect = new RectF();
        private final RectF arcRect = new RectF();
        private final Path trackPath = new Path();
        private final Path speakerPath = new Path();

        SwipeOsdView(Context ctx) {
            super(ctx);
            density = ctx.getResources().getDisplayMetrics().density;
            bgPaint.setColor(Color.argb(220, 12, 17, 29));
            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setStrokeWidth(dp(1.25f));
            trackBgPaint.setColor(Color.argb(46, 255, 255, 255));
            trackBorderPaint.setStyle(Paint.Style.STROKE);
            trackBorderPaint.setStrokeWidth(dp(0.8f));
            trackBorderPaint.setColor(Color.argb(38, 255, 255, 255));
            knobPaint.setColor(Color.WHITE);
            iconPaint.setStrokeCap(Paint.Cap.ROUND);
            iconPaint.setStrokeJoin(Paint.Join.ROUND);
            arcBgPaint.setStyle(Paint.Style.STROKE);
            arcBgPaint.setStrokeCap(Paint.Cap.ROUND);
            arcBgPaint.setStrokeWidth(dp(2.0f));
            arcBgPaint.setColor(Color.argb(45, 255, 255, 255));
            pctPaint.setColor(Color.WHITE);
            pctPaint.setTypeface(Typeface.DEFAULT_BOLD);
            pctPaint.setTextAlign(Paint.Align.CENTER);
            pctPaint.setTextSize(dp(14.5f));
            subPaint.setColor(Color.parseColor("#94A3B8"));
            subPaint.setTypeface(Typeface.DEFAULT_BOLD);
            subPaint.setTextAlign(Paint.Align.CENTER);
            subPaint.setTextSize(dp(9.2f));
            subPaint.setLetterSpacing(0.08f);
        }

        private float dp(float v) {
            return v * density;
        }

        void setState(boolean brightness, float fraction, int pct) {
            isBrightness = brightness;
            level = Math.max(0f, Math.min(1f, fraction));
            percent = Math.max(0, Math.min(100, pct));
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;

            float pad = dp(1.5f);
            float radius = dp(24f);
            cardRect.set(pad, pad, w - pad, h - pad);
            canvas.drawRoundRect(cardRect, radius, radius, bgPaint);

            int accent = isBrightness
                    ? Color.parseColor("#FBBF24")
                    : (percent == 0 ? Color.parseColor("#F87171") : Color.parseColor("#22D3EE"));
            borderPaint.setColor(Color.argb(115, Color.red(accent), Color.green(accent), Color.blue(accent)));
            canvas.drawRoundRect(cardRect, radius, radius, borderPaint);

            float cx = w * 0.5f;
            float iconCy = dp(29f);
            if (isBrightness) {
                drawSunIcon(canvas, cx, iconCy, accent);
            } else {
                drawVolumeIcon(canvas, cx, iconCy, accent);
            }

            float trackW = dp(10f);
            float trackTop = dp(55f);
            float trackBottom = h - dp(47f);
            float trackR = trackW * 0.5f;
            trackRect.set(cx - trackR, trackTop, cx + trackR, trackBottom);
            canvas.drawRoundRect(trackRect, trackR, trackR, trackBgPaint);
            canvas.drawRoundRect(trackRect, trackR, trackR, trackBorderPaint);

            if (level > 0.005f) {
                int ih = (int) h;
                if (gradHeight != ih || gradBrightness != isBrightness) {
                    gradHeight = ih;
                    gradBrightness = isBrightness;
                    int cBottom = isBrightness ? Color.parseColor("#EA580C") : Color.parseColor("#0284C7");
                    int cTop = isBrightness ? Color.parseColor("#FDE047") : Color.parseColor("#67E8F9");
                    fillPaint.setShader(new LinearGradient(
                            0f, trackBottom, 0f, trackTop, cBottom, cTop, Shader.TileMode.CLAMP));
                }
                float fillTop = trackBottom - (trackBottom - trackTop) * level;
                trackPath.reset();
                trackPath.addRoundRect(trackRect, trackR, trackR, Path.Direction.CW);
                canvas.save();
                canvas.clipPath(trackPath);
                fillRect.set(trackRect.left, fillTop, trackRect.right, trackBottom);
                canvas.drawRect(fillRect, fillPaint);
                canvas.restore();

                float knobY = Math.max(trackTop + dp(2f), Math.min(trackBottom - dp(2f), fillTop));
                haloPaint.setColor(Color.argb(95, Color.red(accent), Color.green(accent), Color.blue(accent)));
                canvas.drawCircle(cx, knobY, dp(9.5f), haloPaint);
                canvas.drawCircle(cx, knobY, dp(5.2f), knobPaint);
            }

            String valStr = (!isBrightness && percent == 0) ? "MUTE" : (percent + "%");
            canvas.drawText(valStr, cx, h - dp(23f), pctPaint);
            canvas.drawText(isBrightness ? "BRIGHT" : "VOLUME", cx, h - dp(10.5f), subPaint);
        }

        private void drawSunIcon(Canvas canvas, float cx, float cy, int color) {
            haloPaint.setColor(Color.argb((int) (28 + 48 * level), 251, 191, 36));
            canvas.drawCircle(cx, cy, dp(15.5f), haloPaint);

            iconPaint.setStyle(Paint.Style.FILL);
            iconPaint.setColor(color);
            canvas.drawCircle(cx, cy, dp(5.0f + 1.0f * level), iconPaint);

            iconPaint.setStyle(Paint.Style.STROKE);
            iconPaint.setStrokeWidth(dp(2.0f));
            float rIn = dp(8.2f);
            float rOut = dp(11.0f + 2.2f * level);
            for (int i = 0; i < 8; i++) {
                double rad = Math.toRadians(i * 45.0);
                float cos = (float) Math.cos(rad);
                float sin = (float) Math.sin(rad);
                canvas.drawLine(cx + cos * rIn, cy + sin * rIn, cx + cos * rOut, cy + sin * rOut, iconPaint);
            }
        }

        private void drawVolumeIcon(Canvas canvas, float cx, float cy, int color) {
            haloPaint.setColor(Color.argb(percent == 0 ? 34 : 44,
                    Color.red(color), Color.green(color), Color.blue(color)));
            canvas.drawCircle(cx, cy, dp(15.5f), haloPaint);

            float sx = percent == 0 ? (cx - dp(2f)) : (cx - dp(4.5f));
            speakerPath.reset();
            speakerPath.moveTo(sx - dp(8.5f), cy - dp(3.8f));
            speakerPath.lineTo(sx - dp(3.5f), cy - dp(3.8f));
            speakerPath.lineTo(sx + dp(2.8f), cy - dp(8.8f));
            speakerPath.lineTo(sx + dp(2.8f), cy + dp(8.8f));
            speakerPath.lineTo(sx - dp(3.5f), cy + dp(3.8f));
            speakerPath.lineTo(sx - dp(8.5f), cy + dp(3.8f));
            speakerPath.close();

            iconPaint.setStyle(Paint.Style.FILL);
            iconPaint.setColor(color);
            canvas.drawPath(speakerPath, iconPaint);

            iconPaint.setStyle(Paint.Style.STROKE);
            iconPaint.setStrokeWidth(dp(2.1f));
            if (percent == 0) {
                canvas.drawLine(sx + dp(6.0f), cy - dp(3.6f), sx + dp(12.2f), cy + dp(3.6f), iconPaint);
                canvas.drawLine(sx + dp(12.2f), cy - dp(3.6f), sx + dp(6.0f), cy + dp(3.6f), iconPaint);
            } else {
                float ox = sx + dp(2.2f);
                float[] radii = {dp(5.6f), dp(9.4f), dp(13.2f)};
                int[] thresholds = {1, 34, 68};
                for (int i = 0; i < radii.length; i++) {
                    float r = radii[i];
                    arcRect.set(ox - r, cy - r, ox + r, cy + r);
                    canvas.drawArc(arcRect, -42f, 84f, false,
                            percent >= thresholds[i] ? iconPaint : arcBgPaint);
                }
            }
        }
    }

    /** Live animated 3D Virtual Soundstage effect displayed in Music Player during playback. */
    private static final class MusicVirtualEffectView extends View {
        private final float density;
        private boolean playing = false;
        private boolean atmosOn = true;
        private boolean atmos71 = true;
        private String virtualMode = "Auto 3D";
        private float strength = 0.85f;
        private float phase = 0f;
        private int visStyle = 0;

        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint nodePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint beamPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF ovalRect = new RectF();

        MusicVirtualEffectView(Context ctx) {
            super(ctx);
            density = ctx.getResources().getDisplayMetrics().density;
            ringPaint.setStyle(Paint.Style.STROKE);
            beamPaint.setStyle(Paint.Style.STROKE);
            beamPaint.setStrokeCap(Paint.Cap.ROUND);
            barPaint.setStyle(Paint.Style.STROKE);
            barPaint.setStrokeCap(Paint.Cap.ROUND);
            barPaint.setStrokeWidth(dp(2.5f));
            labelPaint.setTextAlign(Paint.Align.CENTER);
            labelPaint.setTypeface(Typeface.DEFAULT_BOLD);
            labelPaint.setTextSize(dp(10.5f));
            labelPaint.setLetterSpacing(0.10f);
        }

        private float dp(float v) { return v * density; }

        void setVisStyle(int style) {
            int clamped = ((style % 4) + 4) % 4;
            if (this.visStyle != clamped) {
                this.visStyle = clamped;
                invalidate();
            }
        }

        void setState(boolean isPlaying, boolean atmosEnabled, boolean is71, String vMode, float str) {
            boolean wasPlaying = this.playing;
            this.playing = isPlaying;
            this.atmosOn = atmosEnabled;
            this.atmos71 = is71;
            this.virtualMode = vMode != null ? vMode : "Auto 3D";
            this.strength = Math.max(0.2f, Math.min(1f, str));
            if (isPlaying && !wasPlaying) {
                postInvalidateOnAnimation();
            } else {
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;

            float cx = w * 0.5f;
            float cy = h * 0.50f;
            // Start harmonic bars right outside the 158dp centered album artwork card
            float artRadius = dp(79f);
            float baseR = Math.max(artRadius, Math.min(w, h) * 0.25f);

            if (playing) {
                phase = (phase + 0.045f) % 628.318f;
            }

            boolean spatial = atmosOn && atmos71;
            int cyan = Color.parseColor("#22D3EE");
            int violet = Color.parseColor("#818CF8");
            int magenta = Color.parseColor("#EC4899");
            float intensity = playing ? (spatial ? (0.68f + 0.32f * strength) : 0.48f) : 0.22f;

            // Soft radial glow aura behind centered album artwork
            glowPaint.setStyle(Paint.Style.FILL);
            glowPaint.setColor(Color.argb(Math.round(58 * intensity), 34, 211, 238));
            canvas.drawCircle(cx, cy, artRadius * (1.42f + (playing ? 0.14f * (float) Math.sin(phase * 1.4f) : 0f)), glowPaint);

            if (visStyle == 3) {
                // Vinyl Turntable Mode: warm vinyl platter grooves + ambient halo
                ringPaint.setStrokeWidth(dp(1.2f));
                for (int g = 1; g <= 4; g++) {
                    ringPaint.setColor(Color.argb(playing ? 55 : 25, 255, 255, 255));
                    canvas.drawCircle(cx, cy, artRadius + dp(g * 9f), ringPaint);
                }
                if (playing && getVisibility() == View.VISIBLE) postInvalidateDelayed(33);
                return;
            }

            // Expanding 3D sonic ripple rings radiating outward from artwork card
            int ringCount = (visStyle == 2) ? 4 : 3;
            for (int r = 0; r < ringCount; r++) {
                float t = ((phase * 0.28f) + r * (1f / ringCount)) % 1.0f;
                float radius = artRadius * (1.06f + t * (spatial ? 0.98f : 0.68f));
                int alpha = Math.round((1f - t) * (playing ? (spatial ? 160 : 105) : 35));
                ringPaint.setStrokeWidth(dp(r == 0 ? 1.8f : 1.3f));
                ringPaint.setColor(Color.argb(alpha,
                        (r % 3) == 1 ? 129 : ((r % 3) == 2 ? 236 : 34),
                        (r % 3) == 1 ? 140 : ((r % 3) == 2 ? 72 : 211),
                        (r % 3) == 1 ? 248 : ((r % 3) == 2 ? 153 : 238)));
                canvas.drawCircle(cx, cy, radius, ringPaint);
            }

            if (visStyle == 2) {
                // Pulse Rings Mode
                if (playing && getVisibility() == View.VISIBLE) postInvalidateDelayed(33);
                return;
            }

            // Circular harmonic spectrum bars (or Neon Spectrum Halo in visStyle == 1)
            int barCount = (visStyle == 1) ? 60 : 44;
            for (int i = 0; i < barCount; i++) {
                double ang = (Math.PI * 2.0 * i) / barCount - Math.PI * 0.5;
                float sym = (visStyle == 1) ? (float) Math.abs(Math.sin(phase * 2.8f + Math.abs(i - barCount / 2f) * 0.42f))
                        : (float) Math.abs(Math.sin(phase * 2.2f + i * 0.55f) * Math.cos(phase * 1.3f - i * 0.32f));
                float barLen = dp(4f) + sym * dp((visStyle == 1 || spatial) ? 24f : 14f) * (0.5f + 0.5f * strength);
                float r0 = artRadius + dp(6f);
                float r1 = r0 + barLen;
                float cos = (float) Math.cos(ang);
                float sin = (float) Math.sin(ang);
                int c = (i % 3 == 0) ? cyan : ((i % 3 == 1) ? violet : magenta);
                barPaint.setColor(Color.argb(Math.round((playing ? 225 : 85) * (0.55f + 0.45f * sym)),
                        Color.red(c), Color.green(c), Color.blue(c)));
                canvas.drawLine(cx + cos * r0, cy + sin * r0, cx + cos * r1, cy + sin * r1, barPaint);
            }

            // 7 orbiting virtual surround nodes in Stage mode
            if (visStyle == 0 && spatial) {
                int nodes = 7;
                float orbitRx = Math.min(w * 0.44f, artRadius * 1.82f);
                float orbitRy = Math.min(h * 0.44f, artRadius * 1.56f);
                for (int n = 0; n < nodes; n++) {
                    double a = (Math.PI * 2.0 * n) / nodes + (playing ? phase * 0.22f : 0f);
                    float nx = cx + (float) Math.cos(a) * orbitRx;
                    float ny = cy + (float) Math.sin(a) * orbitRy;
                    float pulse = playing ? (0.55f + 0.45f * (float) Math.sin(phase * 2.6f + n)) : 0.35f;

                    beamPaint.setStrokeWidth(dp(1.2f));
                    beamPaint.setColor(Color.argb(Math.round(70 * pulse), 56, 189, 248));
                    canvas.drawLine(nx, ny, cx, cy, beamPaint);

                    nodePaint.setColor(Color.argb(Math.round(220 * pulse), 34, 211, 238));
                    canvas.drawCircle(nx, ny, dp(3.4f + 1.4f * pulse), nodePaint);
                }
            }

            if (playing && getVisibility() == View.VISIBLE) {
                postInvalidateDelayed(33);
            }
        }
    }

    /**
     * Music Progress SeekBar with live Up & Down animated virtual waveform bars
     * across the played portion up to the current playback position.
     */
    private static final class MusicWaveSeekBarView extends View {
        interface SeekCb {
            void onSeekPreview(int posMs);
            void onSeekCommit(int posMs);
        }

        private static final int BAR_COUNT = 46;
        private final SeekCb cb;
        private final float density;

        private int durationMs = 0;
        private int positionMs = 0;
        private float fraction = 0f;
        private boolean playing = false;
        private boolean dragging = false;
        private float phase = 0f;
        private int lastW = -1;

        private final Paint playedPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint unplayedPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbHaloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF barRect = new RectF();

        MusicWaveSeekBarView(Context ctx, SeekCb cb) {
            super(ctx);
            this.cb = cb;
            this.density = ctx.getResources().getDisplayMetrics().density;
            unplayedPaint.setColor(Color.argb(72, 203, 213, 225));
            thumbHaloPaint.setColor(Color.argb(95, 34, 211, 238));
            thumbPaint.setColor(Color.WHITE);
        }

        private float dp(float v) { return v * density; }

        void setProgress(int posMs, int durMs) {
            if (dragging) return;
            this.durationMs = Math.max(0, durMs);
            this.positionMs = Math.max(0, Math.min(this.durationMs, posMs));
            this.fraction = this.durationMs > 0 ? (this.positionMs / (float) this.durationMs) : 0f;
            invalidate();
        }

        void setPlaying(boolean isPlaying) {
            boolean was = this.playing;
            this.playing = isPlaying;
            if (isPlaying && !was) {
                postInvalidateOnAnimation();
            } else {
                invalidate();
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            int w = getWidth();
            if (w <= 0 || durationMs <= 0) return true;
            float padH = dp(6f);
            float trackW = Math.max(1f, w - padH * 2f);
            float f = Math.max(0f, Math.min(1f, (event.getX() - padH) / trackW));
            int targetMs = Math.round(f * durationMs);

            int act = event.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN) {
                dragging = true;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                fraction = f;
                positionMs = targetMs;
                if (cb != null) cb.onSeekPreview(targetMs);
                invalidate();
            } else if (act == MotionEvent.ACTION_MOVE) {
                fraction = f;
                positionMs = targetMs;
                if (cb != null) cb.onSeekPreview(targetMs);
                invalidate();
            } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                dragging = false;
                fraction = f;
                positionMs = targetMs;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                if (cb != null) cb.onSeekCommit(targetMs);
                invalidate();
            }
            return true;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;

            if (playing) {
                phase = (phase + 0.085f) % 628.318f;
            }

            float padH = dp(6f);
            float trackW = Math.max(1f, w - padH * 2f);
            float cy = h * 0.5f;
            float maxHalfH = h * 0.42f;
            float minHalfH = dp(2.2f);

            int iw = (int) w;
            if (lastW != iw) {
                lastW = iw;
                playedPaint.setShader(new LinearGradient(
                        padH, 0f, padH + trackW, 0f,
                        new int[]{
                                Color.parseColor("#22D3EE"),
                                Color.parseColor("#818CF8"),
                                Color.parseColor("#EC4899")
                        },
                        null, Shader.TileMode.CLAMP));
            }

            float slotW = trackW / BAR_COUNT;
            float barW = Math.max(dp(2.2f), slotW * 0.56f);
            float radius = barW * 0.5f;

            for (int i = 0; i < BAR_COUNT; i++) {
                float barFrac = (i + 0.5f) / BAR_COUNT;
                float cxBar = padH + barFrac * trackW;
                boolean played = (barFrac <= fraction);

                float env = 0.28f + 0.34f * Math.abs((float) Math.sin(i * 0.65f))
                        + 0.20f * Math.abs((float) Math.cos(i * 1.18f));

                float amp;
                if (played) {
                    if (playing) {
                        float osc = 0.5f + 0.5f * (float) (Math.sin(phase * 3.6f + i * 0.55f)
                                * Math.cos(phase * 1.9f - i * 0.34f));
                        amp = Math.max(0.22f, Math.min(1f, env * 0.55f + osc * 0.65f));
                    } else {
                        amp = Math.max(0.24f, Math.min(0.85f, env));
                    }
                } else {
                    amp = 0.16f + 0.26f * env;
                }

                float halfH = Math.max(minHalfH, maxHalfH * amp);
                barRect.set(cxBar - barW * 0.5f, cy - halfH, cxBar + barW * 0.5f, cy + halfH);
                canvas.drawRoundRect(barRect, radius, radius, played ? playedPaint : unplayedPaint);
            }

            float thumbX = padH + fraction * trackW;
            canvas.drawCircle(thumbX, cy, dp(8.5f), thumbHaloPaint);
            canvas.drawCircle(thumbX, cy, dp(4.8f), thumbPaint);

            if (playing && isAttachedToWindow() && getVisibility() == View.VISIBLE) {
                postInvalidateDelayed(33);
            }
        }
    }

    /** Glossy custom vector drawable for crisp flagship video player icons. */
    private static final class PlayerGlyphDrawable extends Drawable {
        private final int type;
        private final int sizePx;
        private final float d;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF rf = new RectF();

        PlayerGlyphDrawable(Context ctx, int type, int sizeDp, int color) {
            this.type = type;
            this.d = ctx.getResources().getDisplayMetrics().density;
            this.sizePx = Math.round(sizeDp * d);
            paint.setColor(color);
            paint.setStyle(Paint.Style.FILL);
            stroke.setColor(color);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            stroke.setStrokeWidth(Math.max(1.8f, sizeDp * d * 0.11f));
        }

        @Override public int getIntrinsicWidth() { return sizePx; }
        @Override public int getIntrinsicHeight() { return sizePx; }
        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); stroke.setAlpha(alpha); }
        @Override public void setColorFilter(android.graphics.ColorFilter cf) {
            paint.setColorFilter(cf);
            stroke.setColorFilter(cf);
        }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }

        @Override
        public void draw(Canvas canvas) {
            int w = getBounds().width() > 0 ? getBounds().width() : sizePx;
            int h = getBounds().height() > 0 ? getBounds().height() : sizePx;
            float cx = w * 0.5f, cy = h * 0.5f;
            float u = Math.min(w, h) * 0.42f;

            switch (type) {
                case GLYPH_BACK:
                    path.reset();
                    path.moveTo(cx + u * 0.25f, cy - u * 0.72f);
                    path.lineTo(cx - u * 0.48f, cy);
                    path.lineTo(cx + u * 0.25f, cy + u * 0.72f);
                    canvas.drawPath(path, stroke);
                    canvas.drawLine(cx - u * 0.42f, cy, cx + u * 0.72f, cy, stroke);
                    break;
                case GLYPH_PIP:
                    rf.set(cx - u * 0.85f, cy - u * 0.65f, cx + u * 0.85f, cy + u * 0.65f);
                    canvas.drawRoundRect(rf, u * 0.22f, u * 0.22f, stroke);
                    rf.set(cx + u * 0.02f, cy + u * 0.02f, cx + u * 0.66f, cy + u * 0.48f);
                    canvas.drawRoundRect(rf, u * 0.12f, u * 0.12f, paint);
                    break;
                case GLYPH_STAR_OUTLINE:
                case GLYPH_STAR_FILLED:
                    path.reset();
                    for (int i = 0; i < 10; i++) {
                        double a = Math.toRadians(-90 + i * 36);
                        float r = (i % 2 == 0) ? u * 0.88f : u * 0.38f;
                        float px = cx + (float) Math.cos(a) * r;
                        float py = cy + (float) Math.sin(a) * r;
                        if (i == 0) path.moveTo(px, py); else path.lineTo(px, py);
                    }
                    path.close();
                    canvas.drawPath(path, type == GLYPH_STAR_FILLED ? paint : stroke);
                    break;
                case GLYPH_SLEEP:
                    rf.set(cx - u * 0.78f, cy - u * 0.78f, cx + u * 0.78f, cy + u * 0.78f);
                    canvas.drawArc(rf, 45f, 220f, false, stroke);
                    canvas.drawCircle(cx + u * 0.42f, cy - u * 0.42f, u * 0.14f, paint);
                    break;
                case GLYPH_QUEUE:
                    for (int k = -1; k <= 1; k++) {
                        float yy = cy + k * u * 0.48f;
                        canvas.drawLine(cx - u * 0.72f, yy, cx + (k == 1 ? u * 0.32f : u * 0.72f), yy, stroke);
                    }
                    break;
                case GLYPH_MORE:
                    float dr = Math.max(2f, u * 0.17f);
                    canvas.drawCircle(cx, cy - u * 0.56f, dr, paint);
                    canvas.drawCircle(cx, cy, dr, paint);
                    canvas.drawCircle(cx, cy + u * 0.56f, dr, paint);
                    break;
                case GLYPH_PREV:
                    canvas.drawLine(cx - u * 0.55f, cy - u * 0.55f, cx - u * 0.55f, cy + u * 0.55f, stroke);
                    path.reset();
                    path.moveTo(cx + u * 0.55f, cy - u * 0.58f);
                    path.lineTo(cx - u * 0.25f, cy);
                    path.lineTo(cx + u * 0.55f, cy + u * 0.58f);
                    path.close();
                    canvas.drawPath(path, paint);
                    break;
                case GLYPH_NEXT:
                    canvas.drawLine(cx + u * 0.55f, cy - u * 0.55f, cx + u * 0.55f, cy + u * 0.55f, stroke);
                    path.reset();
                    path.moveTo(cx - u * 0.55f, cy - u * 0.58f);
                    path.lineTo(cx + u * 0.25f, cy);
                    path.lineTo(cx - u * 0.55f, cy + u * 0.58f);
                    path.close();
                    canvas.drawPath(path, paint);
                    break;
                case GLYPH_REW10:
                    rf.set(cx - u * 0.72f, cy - u * 0.72f, cx + u * 0.72f, cy + u * 0.72f);
                    canvas.drawArc(rf, -50f, 250f, false, stroke);
                    path.reset();
                    path.moveTo(cx - u * 0.22f, cy - u * 0.92f);
                    path.lineTo(cx - u * 0.62f, cy - u * 0.52f);
                    path.lineTo(cx - u * 0.14f, cy - u * 0.38f);
                    path.close();
                    canvas.drawPath(path, paint);
                    break;
                case GLYPH_FWD10:
                    rf.set(cx - u * 0.72f, cy - u * 0.72f, cx + u * 0.72f, cy + u * 0.72f);
                    canvas.drawArc(rf, 230f, -250f, false, stroke);
                    path.reset();
                    path.moveTo(cx + u * 0.22f, cy - u * 0.92f);
                    path.lineTo(cx + u * 0.62f, cy - u * 0.52f);
                    path.lineTo(cx + u * 0.14f, cy - u * 0.38f);
                    path.close();
                    canvas.drawPath(path, paint);
                    break;
                case GLYPH_PLAY:
                    path.reset();
                    path.moveTo(cx - u * 0.42f, cy - u * 0.68f);
                    path.lineTo(cx + u * 0.68f, cy);
                    path.lineTo(cx - u * 0.42f, cy + u * 0.68f);
                    path.close();
                    canvas.drawPath(path, paint);
                    break;
                case GLYPH_PAUSE:
                    rf.set(cx - u * 0.52f, cy - u * 0.62f, cx - u * 0.14f, cy + u * 0.62f);
                    canvas.drawRoundRect(rf, u * 0.14f, u * 0.14f, paint);
                    rf.set(cx + u * 0.14f, cy - u * 0.62f, cx + u * 0.52f, cy + u * 0.62f);
                    canvas.drawRoundRect(rf, u * 0.14f, u * 0.14f, paint);
                    break;
                case GLYPH_LOCK:
                    rf.set(cx - u * 0.42f, cy - u * 0.85f, cx + u * 0.42f, cy - u * 0.05f);
                    canvas.drawArc(rf, 180f, 180f, false, stroke);
                    rf.set(cx - u * 0.64f, cy - u * 0.20f, cx + u * 0.64f, cy + u * 0.75f);
                    canvas.drawRoundRect(rf, u * 0.20f, u * 0.20f, stroke);
                    canvas.drawCircle(cx, cy + u * 0.28f, u * 0.13f, paint);
                    break;
                case GLYPH_ROTATE:
                    rf.set(cx - u * 0.76f, cy - u * 0.76f, cx + u * 0.76f, cy + u * 0.76f);
                    canvas.drawArc(rf, -40f, 250f, false, stroke);
                    path.reset();
                    path.moveTo(cx + u * 0.78f, cy - u * 0.78f);
                    path.lineTo(cx + u * 0.78f, cy - u * 0.25f);
                    path.lineTo(cx + u * 0.25f, cy - u * 0.35f);
                    path.close();
                    canvas.drawPath(path, paint);
                    break;
                case GLYPH_AUDIO:
                    float[] heights = {0.42f, 0.86f, 0.56f, 0.92f, 0.38f};
                    for (int k = 0; k < 5; k++) {
                        float bx = cx + (k - 2) * u * 0.36f;
                        float hh = u * heights[k];
                        canvas.drawLine(bx, cy - hh * 0.7f, bx, cy + hh * 0.7f, stroke);
                    }
                    break;
                case GLYPH_SUB:
                    rf.set(cx - u * 0.85f, cy - u * 0.58f, cx + u * 0.85f, cy + u * 0.58f);
                    canvas.drawRoundRect(rf, u * 0.22f, u * 0.22f, stroke);
                    canvas.drawLine(cx - u * 0.45f, cy + u * 0.12f, cx + u * 0.10f, cy + u * 0.12f, stroke);
                    canvas.drawLine(cx + u * 0.30f, cy + u * 0.12f, cx + u * 0.50f, cy + u * 0.12f, stroke);
                    break;
                case GLYPH_SPEED:
                    rf.set(cx - u * 0.82f, cy - u * 0.55f, cx + u * 0.82f, cy + u * 0.95f);
                    canvas.drawArc(rf, 190f, 160f, false, stroke);
                    canvas.drawLine(cx, cy + u * 0.28f, cx + u * 0.46f, cy - u * 0.26f, stroke);
                    canvas.drawCircle(cx, cy + u * 0.28f, u * 0.14f, paint);
                    break;
                case GLYPH_ENHANCE:
                    path.reset();
                    path.moveTo(cx, cy - u * 0.86f);
                    path.quadTo(cx, cy, cx + u * 0.86f, cy);
                    path.quadTo(cx, cy, cx, cy + u * 0.86f);
                    path.quadTo(cx, cy, cx - u * 0.86f, cy);
                    path.quadTo(cx, cy, cx, cy - u * 0.86f);
                    path.close();
                    canvas.drawPath(path, paint);
                    break;
            }
        }
    }
}
