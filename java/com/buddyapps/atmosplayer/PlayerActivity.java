package com.buddyapps.atmosplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Fullscreen Video & Music player with Auto-Rotation, Audio Track switcher,
 * Subtitle switcher, Dolby Atmos Studio overlay, Resume Playback, Shuffle/Repeat,
 * Speed/Aspect controls, and Brightness/Volume gestures.
 */
public class PlayerActivity extends Activity implements SurfaceHolder.Callback {
    public static final String EXTRA_VIDEO_URIS = "video_uris";
    public static final String EXTRA_VIDEO_TITLES = "video_titles";
    public static final String EXTRA_VIDEO_ARTISTS = "video_artists";
    public static final String EXTRA_IS_AUDIO_FLAGS = "is_audio_flags";
    public static final String EXTRA_START_INDEX = "start_index";

    private static final int ASPECT_FIT = 0;
    private static final int ASPECT_FILL = 1;
    private static final int ASPECT_16_9 = 2;
    private static final int ASPECT_4_3 = 3;
    private static final String[] ASPECT_LABELS = {"Auto Fit", "Fill", "16:9", "4:3"};
    private static final float[] SPEEDS = {0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f};

    private FrameLayout rootLayout;
    private SurfaceView surfaceView;
    private SurfaceHolder surfaceHolder;
    private boolean surfaceReady = false;

    private LinearLayout musicCardView;
    private ImageView musicFallbackArtIv;
    private ImageView musicArtIv;
    private TextView musicTitleTv;
    private TextView musicArtistTv;
    private TextView musicAtmosChipTv;
    private TextView musicUpNextTv;
    private final View[] eqVisBars = new View[5];

    private MediaPlayer mediaPlayer;
    private DolbyAudioEngine atmosEngine;
    private SettingsStore settings;

    private final ArrayList<String> queueUris = new ArrayList<>();
    private final ArrayList<String> queueTitles = new ArrayList<>();
    private final ArrayList<String> queueArtists = new ArrayList<>();
    private final ArrayList<Boolean> queueIsAudio = new ArrayList<>();
    private int currentIndex = 0;

    private boolean isPrepared = false;
    private boolean isSeeking = false;
    private boolean controlsVisible = true;
    private boolean isScreenLocked = false;
    private int aspectMode = ASPECT_FIT;
    private int speedIndex = 2; // 1.0x
    private int videoWidth = 16;
    private int videoHeight = 9;
    private int manualRotateState = 0; // 0=from settings/auto, 1=landscape, 2=portrait
    private int sleepMinutes = 0;

    private LinearLayout topBar;
    private LinearLayout bottomBar;
    private LinearLayout centerControls;
    private FrameLayout overlayContainer;
    private TextView titleTv;
    private TextView queueCountTv;
    private TextView clockBatteryTv;
    private TextView atmosBadgeTv;
    private TextView sleepBtn;
    private TextView rotateBtn;
    private TextView playPauseCenterBtn;
    private TextView playPauseSmallBtn;
    private TextView rwBtn;
    private TextView ffBtn;
    private TextView currentTimeTv;
    private TextView totalTimeTv;
    private TextView speedBtn;
    private TextView aspectBtn;
    private TextView audioTrackBtn;
    private TextView repeatBtn;
    private TextView shuffleBtn;
    private TextView gestureHudTv;
    private TextView unlockBtn;
    private SeekBar seekBar;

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
    private final Runnable hideUnlockRunnable = new Runnable() {
        @Override public void run() {
            if (unlockBtn != null) unlockBtn.setVisibility(View.GONE);
        }
    };
    private final Runnable eqVisRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isForeground || !isCurrentAudio() || !isPrepared || mediaPlayer == null) return;
            boolean playing = false;
            try { playing = mediaPlayer.isPlaying(); } catch (Exception ignored) {}
            if (!playing) return;
            for (int i = 0; i < eqVisBars.length; i++) {
                View b = eqVisBars[i];
                if (b != null) {
                    int hDp = 6 + random.nextInt(20);
                    LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) b.getLayoutParams();
                    lp.height = UiHelper.dp(PlayerActivity.this, hDp);
                    b.setLayoutParams(lp);
                }
            }
            handler.postDelayed(this, 140);
        }
    };
    private final Runnable sleepStopRunnable = new Runnable() {
        @Override
        public void run() {
            sleepMinutes = 0;
            if (sleepBtn != null) sleepBtn.setText("⏱");
            if (isPrepared && mediaPlayer != null) {
                try {
                    if (mediaPlayer.isPlaying()) {
                        mediaPlayer.pause();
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
            if (!isForeground || !isPrepared || mediaPlayer == null) return;
            boolean playing = false;
            try { playing = mediaPlayer.isPlaying(); } catch (Exception ignored) {}
            if (!playing) return;
            updateProgress();
            updateClockBattery(false);
            handler.postDelayed(this, 500);
        }
    };

    private boolean isForeground = false;
    private long lastClockBatteryMs = 0L;
    private AudioManager audioManager;
    private float swipeStartY;
    private float swipeStartX;
    private boolean swipingVertical = false;
    private int startVolume;
    private float startBrightness;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        hideSystemBars();

        settings = new SettingsStore(this);
        UiHelper.applyTheme(this);
        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        atmosEngine = new DolbyAudioEngine(this);

        aspectMode = settings.getDefaultAspect();
        float defSpeed = settings.getDefaultSpeed();
        for (int i = 0; i < SPEEDS.length; i++) {
            if (Math.abs(SPEEDS[i] - defSpeed) < 0.05f) {
                speedIndex = i;
                break;
            }
        }

        parseIntent(getIntent());
        buildUi();
        applyConfiguredOrientation();

        if (queueUris.isEmpty()) {
            Toast.makeText(this, "No media provided", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        updateClockBattery(true);
        scheduleHideControls();
        if (isCurrentAudio() && mediaPlayer == null) {
            playAtIndex(currentIndex);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        isForeground = true;
        refreshHeaderState();
        updateModeVisibility();
        applyConfiguredOrientation();
        updateClockBattery(true);
        if (isPrepared && mediaPlayer != null) {
            try {
                atmosEngine.attachToSession(mediaPlayer.getAudioSessionId());
                atmosEngine.applySpeakerBalance(mediaPlayer);
            } catch (Exception ignored) {}
        }
        updatePlayPauseLabels();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        saveCurrentPosition();
        parseIntent(intent);
        if (!queueUris.isEmpty()) {
            playAtIndex(currentIndex);
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        handler.postDelayed(new Runnable() {
            @Override public void run() { updateSurfaceSize(); }
        }, 120);
    }

    private void parseIntent(Intent intent) {
        queueUris.clear();
        queueTitles.clear();
        queueArtists.clear();
        queueIsAudio.clear();
        currentIndex = 0;

        if (intent == null) return;
        if (intent.getBooleanExtra("use_queue_transfer", false)
                && QueueTransfer.uris != null && !QueueTransfer.uris.isEmpty()) {
            queueUris.addAll(QueueTransfer.uris);
            if (QueueTransfer.titles != null) queueTitles.addAll(QueueTransfer.titles);
            if (QueueTransfer.artists != null) queueArtists.addAll(QueueTransfer.artists);
            if (QueueTransfer.isAudioFlags != null) {
                for (boolean b : QueueTransfer.isAudioFlags) queueIsAudio.add(b);
            }
            while (queueTitles.size() < queueUris.size()) queueTitles.add("Media");
            while (queueArtists.size() < queueUris.size()) queueArtists.add("Unknown Artist");
            while (queueIsAudio.size() < queueUris.size()) queueIsAudio.add(false);
            currentIndex = Math.max(0, Math.min(queueUris.size() - 1, QueueTransfer.startIndex));
            QueueTransfer.clear();
            return;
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
            boolean isAud = (mime != null && mime.startsWith("audio/")) || u.toString().contains("/audio/");
            queueUris.add(u.toString());
            String seg = u.getLastPathSegment();
            queueTitles.add(seg != null ? seg : "Media");
            queueArtists.add("Phone Audio");
            queueIsAudio.add(isAud);
        }
    }

    private boolean isCurrentAudio() {
        return currentIndex >= 0 && currentIndex < queueIsAudio.size() && queueIsAudio.get(currentIndex);
    }

    private void buildUi() {
        rootLayout = new FrameLayout(this);
        rootLayout.setBackgroundColor(Color.BLACK);

        surfaceView = new SurfaceView(this);
        FrameLayout.LayoutParams svLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER);
        surfaceView.setLayoutParams(svLp);
        surfaceHolder = surfaceView.getHolder();
        surfaceHolder.addCallback(this);
        rootLayout.addView(surfaceView);

        // Music Now Playing Studio Card (shown when playing audio/music)
        musicCardView = new LinearLayout(this);
        musicCardView.setOrientation(LinearLayout.VERTICAL);
        musicCardView.setGravity(Gravity.CENTER);
        Bitmap studioBackdrop = loadAssetBitmap("studio_atmos_backdrop.png", 2);
        if (studioBackdrop != null) {
            musicCardView.setBackground(new BitmapDrawable(getResources(), studioBackdrop));
        } else {
            musicCardView.setBackgroundColor(UiHelper.BG_DARK);
        }
        musicCardView.setPadding(UiHelper.dp(this, 24), UiHelper.dp(this, 76),
                UiHelper.dp(this, 24), UiHelper.dp(this, 136));
        musicCardView.setVisibility(View.GONE);

        FrameLayout artFrame = new FrameLayout(this);
        LinearLayout.LayoutParams afLp = new LinearLayout.LayoutParams(
                UiHelper.dp(this, 224), UiHelper.dp(this, 224));
        artFrame.setLayoutParams(afLp);
        artFrame.setBackground(UiHelper.borderedRectPx(
                this, UiHelper.BG_CARD, UiHelper.ACCENT, 2, 24));
        artFrame.setClipToOutline(true);

        musicFallbackArtIv = new ImageView(this);
        musicFallbackArtIv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        musicFallbackArtIv.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        Bitmap coverArt = loadAssetBitmap("studio_music_cover.png", 2);
        if (coverArt != null) {
            musicFallbackArtIv.setImageBitmap(coverArt);
        }
        artFrame.addView(musicFallbackArtIv);

        TextView notePlaceholder = new TextView(this);
        notePlaceholder.setText("♫");
        notePlaceholder.setTextSize(56);
        notePlaceholder.setTextColor(UiHelper.ACCENT);
        notePlaceholder.setGravity(Gravity.CENTER);
        artFrame.addView(notePlaceholder);

        musicArtIv = new ImageView(this);
        musicArtIv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        musicArtIv.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        artFrame.addView(musicArtIv);
        musicCardView.addView(artFrame);

        musicTitleTv = new TextView(this);
        musicTitleTv.setTextColor(Color.WHITE);
        musicTitleTv.setTextSize(19);
        musicTitleTv.setTypeface(null, Typeface.BOLD);
        musicTitleTv.setGravity(Gravity.CENTER);
        musicTitleTv.setMaxLines(2);
        LinearLayout.LayoutParams mtLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mtLp.topMargin = UiHelper.dp(this, 18);
        musicTitleTv.setLayoutParams(mtLp);
        musicCardView.addView(musicTitleTv);

        musicArtistTv = new TextView(this);
        musicArtistTv.setTextColor(Color.parseColor("#CBD5E1"));
        musicArtistTv.setTextSize(13);
        musicArtistTv.setGravity(Gravity.CENTER);
        musicArtistTv.setSingleLine(true);
        LinearLayout.LayoutParams maLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        maLp.topMargin = UiHelper.dp(this, 5);
        musicArtistTv.setLayoutParams(maLp);
        musicCardView.addView(musicArtistTv);

        // Live 5-Bar Audio Equalizer Visualizer
        LinearLayout eqVisRow = new LinearLayout(this);
        eqVisRow.setOrientation(LinearLayout.HORIZONTAL);
        eqVisRow.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        LinearLayout.LayoutParams eqLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, UiHelper.dp(this, 30));
        eqLp.topMargin = UiHelper.dp(this, 12);
        eqVisRow.setLayoutParams(eqLp);
        for (int i = 0; i < eqVisBars.length; i++) {
            View bar = new View(this);
            bar.setBackground(UiHelper.roundRectPx(this, (i % 2 == 0) ? UiHelper.ACCENT : UiHelper.PURPLE, 3));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    UiHelper.dp(this, 5), UiHelper.dp(this, 8 + (i % 3) * 5));
            if (i > 0) blp.leftMargin = UiHelper.dp(this, 5);
            bar.setLayoutParams(blp);
            eqVisBars[i] = bar;
            eqVisRow.addView(bar);
        }
        musicCardView.addView(eqVisRow);

        musicAtmosChipTv = new TextView(this);
        musicAtmosChipTv.setTextSize(11);
        musicAtmosChipTv.setTypeface(null, Typeface.BOLD);
        musicAtmosChipTv.setTextColor(UiHelper.ACCENT);
        musicAtmosChipTv.setBackground(UiHelper.borderedRectPx(
                this, UiHelper.ACCENT_DIM, UiHelper.ACCENT, 1, 16));
        musicAtmosChipTv.setPadding(UiHelper.dp(this, 12), UiHelper.dp(this, 5),
                UiHelper.dp(this, 12), UiHelper.dp(this, 5));
        LinearLayout.LayoutParams acLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        acLp.topMargin = UiHelper.dp(this, 10);
        musicAtmosChipTv.setLayoutParams(acLp);
        musicAtmosChipTv.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showAtmosOverlay(); }
        });
        musicCardView.addView(musicAtmosChipTv);

        musicUpNextTv = new TextView(this);
        musicUpNextTv.setTextColor(Color.parseColor("#94A3B8"));
        musicUpNextTv.setTextSize(11);
        musicUpNextTv.setGravity(Gravity.CENTER);
        musicUpNextTv.setSingleLine(true);
        LinearLayout.LayoutParams unLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        unLp.topMargin = UiHelper.dp(this, 10);
        musicUpNextTv.setLayoutParams(unLp);
        musicCardView.addView(musicUpNextTv);
        rootLayout.addView(musicCardView);

        // Touch / gesture overlay
        View touchLayer = new View(this);
        touchLayer.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setupTouchGestures(touchLayer);
        rootLayout.addView(touchLayer);

        // Top Bar with cinema top-down gradient scrim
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

        TextView backBtn = makeTopAction("←");
        backBtn.setTextSize(20);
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
        titleBox.addView(titleTv);

        LinearLayout subRow = new LinearLayout(this);
        subRow.setOrientation(LinearLayout.HORIZONTAL);
        queueCountTv = new TextView(this);
        queueCountTv.setTextColor(Color.parseColor("#CBD5E1"));
        queueCountTv.setTextSize(11);
        subRow.addView(queueCountTv);

        clockBatteryTv = new TextView(this);
        clockBatteryTv.setTextColor(UiHelper.ACCENT);
        clockBatteryTv.setTextSize(11);
        LinearLayout.LayoutParams cbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cbLp.leftMargin = UiHelper.dp(this, 8);
        clockBatteryTv.setLayoutParams(cbLp);
        subRow.addView(clockBatteryTv);
        titleBox.addView(subRow);
        topBar.addView(titleBox);

        atmosBadgeTv = new TextView(this);
        atmosBadgeTv.setTextSize(11);
        atmosBadgeTv.setTypeface(null, Typeface.BOLD);
        atmosBadgeTv.setPadding(UiHelper.dp(this, 9), UiHelper.dp(this, 6),
                UiHelper.dp(this, 9), UiHelper.dp(this, 6));
        atmosBadgeTv.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showAtmosOverlay(); }
        });
        topBar.addView(atmosBadgeTv);

        rotateBtn = makeTopAction("⟳");
        rotateBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { cycleOrientation(); }
        });
        topBar.addView(rotateBtn);

        TextView lockBtn = makeTopAction("🔒");
        lockBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setScreenLocked(true); }
        });
        topBar.addView(lockBtn);

        sleepBtn = makeTopAction("⏱");
        sleepBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showSleepTimerDialog(); }
        });
        topBar.addView(sleepBtn);

        TextView queueBtn = makeTopAction("☰");
        queueBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showQueueOverlay(); }
        });
        topBar.addView(queueBtn);

        TextView settingsBtn = makeTopAction("⚙");
        settingsBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(PlayerActivity.this, SettingsActivity.class));
            }
        });
        topBar.addView(settingsBtn);
        rootLayout.addView(topBar);

        // Center Controls
        centerControls = new LinearLayout(this);
        centerControls.setOrientation(LinearLayout.HORIZONTAL);
        centerControls.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams ccLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        centerControls.setLayoutParams(ccLp);

        int step = settings.getSeekStepSec();
        rwBtn = makeCircleBtn("-" + step + "s", 52, 12);
        rwBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { seekBy(-settings.getSeekStepSec() * 1000); }
        });
        centerControls.addView(rwBtn);

        playPauseCenterBtn = makeCircleBtn("❚❚", 68, 22);
        LinearLayout.LayoutParams ppLp = (LinearLayout.LayoutParams) playPauseCenterBtn.getLayoutParams();
        ppLp.leftMargin = UiHelper.dp(this, 22);
        ppLp.rightMargin = UiHelper.dp(this, 22);
        playPauseCenterBtn.setLayoutParams(ppLp);
        playPauseCenterBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { togglePlayPause(); }
        });
        centerControls.addView(playPauseCenterBtn);

        ffBtn = makeCircleBtn("+" + step + "s", 52, 12);
        ffBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { seekBy(settings.getSeekStepSec() * 1000); }
        });
        centerControls.addView(ffBtn);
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

        // Bottom Bar
        bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.VERTICAL);
        bottomBar.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{Color.argb(242, 6, 8, 14), Color.argb(185, 6, 8, 14), Color.TRANSPARENT}));
        bottomBar.setPadding(UiHelper.dp(this, 12), UiHelper.dp(this, 16),
                UiHelper.dp(this, 12), UiHelper.dp(this, 24));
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
                if (fromUser && isPrepared) {
                    String posStr = VideoItem.formatDuration(progress);
                    currentTimeTv.setText(posStr);
                    showHud(posStr + " / " + totalTimeTv.getText());
                }
            }
            @Override
            public void onStartTrackingTouch(SeekBar sb) {
                isSeeking = true;
                handler.removeCallbacks(hideControlsRunnable);
            }
            @Override
            public void onStopTrackingTouch(SeekBar sb) {
                isSeeking = false;
                if (isPrepared && mediaPlayer != null) mediaPlayer.seekTo(sb.getProgress());
                scheduleHideControls();
            }
        });
        seekRow.addView(seekBar);

        totalTimeTv = new TextView(this);
        totalTimeTv.setText("0:00");
        totalTimeTv.setTextColor(Color.parseColor("#CBD5E1"));
        totalTimeTv.setTextSize(12);
        seekRow.addView(totalTimeTv);
        bottomBar.addView(seekRow);

        // Controls row 1: Prev, Play/Pause, Next, Speed, Aspect
        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brLp.topMargin = UiHelper.dp(this, 6);
        btnRow.setLayoutParams(brLp);

        TextView prevBtn = makeBottomAction("⏮ Prev");
        prevBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { playPrev(); }
        });
        btnRow.addView(prevBtn);

        playPauseSmallBtn = makeBottomAction("Pause");
        playPauseSmallBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { togglePlayPause(); }
        });
        btnRow.addView(playPauseSmallBtn);

        TextView nextBtn = makeBottomAction("Next ⏭");
        nextBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { playNext(true); }
        });
        btnRow.addView(nextBtn);

        audioTrackBtn = makeBottomAction("♪ Audio");
        audioTrackBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showAudioAndSubtitleDialog(); }
        });
        btnRow.addView(audioTrackBtn);

        speedBtn = makeBottomAction(SPEEDS[speedIndex] + "x");
        speedBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { cycleSpeed(); }
        });
        btnRow.addView(speedBtn);

        aspectBtn = makeBottomAction(ASPECT_LABELS[aspectMode]);
        aspectBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { cycleAspect(); }
        });
        btnRow.addView(aspectBtn);
        bottomBar.addView(btnRow);

        // Controls row 2: Shuffle, Repeat, Subtitles
        LinearLayout btnRow2 = new LinearLayout(this);
        btnRow2.setOrientation(LinearLayout.HORIZONTAL);
        btnRow2.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams br2Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        br2Lp.topMargin = UiHelper.dp(this, 2);
        btnRow2.setLayoutParams(br2Lp);

        shuffleBtn = makeBottomAction("Shuffle: OFF");
        shuffleBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                settings.setShuffle(!settings.isShuffle());
                refreshHeaderState();
                showHud("Shuffle " + (settings.isShuffle() ? "ON" : "OFF"));
            }
        });
        btnRow2.addView(shuffleBtn);

        repeatBtn = makeBottomAction("Repeat: Off");
        repeatBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { cycleRepeatMode(); }
        });
        btnRow2.addView(repeatBtn);

        TextView subBtn = makeBottomAction("CC Subtitles");
        subBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showSubtitleTrackDialog(); }
        });
        btnRow2.addView(subBtn);
        bottomBar.addView(btnRow2);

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

        setContentView(rootLayout);
        refreshHeaderState();
    }

    private TextView makeTopAction(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(17);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(UiHelper.dp(this, 8), UiHelper.dp(this, 6),
                UiHelper.dp(this, 8), UiHelper.dp(this, 6));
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

    private void setupTouchGestures(View touchLayer) {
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
        });

        touchLayer.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                detector.onTouchEvent(event);
                if (isScreenLocked || !settings.isSwipeGestures() || isCurrentAudio()) return true;
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    swipeStartX = event.getX();
                    swipeStartY = event.getY();
                    swipingVertical = false;
                    startVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
                    WindowManager.LayoutParams wlp = getWindow().getAttributes();
                    startBrightness = wlp.screenBrightness < 0 ? 0.5f : wlp.screenBrightness;
                } else if (action == MotionEvent.ACTION_MOVE) {
                    float dx = event.getX() - swipeStartX;
                    float dy = swipeStartY - event.getY();
                    if (!swipingVertical && Math.abs(dy) > UiHelper.dp(PlayerActivity.this, 24)
                            && Math.abs(dy) > Math.abs(dx) * 1.4f) {
                        swipingVertical = true;
                    }
                    if (swipingVertical) {
                        int h = Math.max(1, rootLayout.getHeight());
                        float delta = dy / (h * 0.65f);
                        if (swipeStartX < rootLayout.getWidth() * 0.5f) {
                            float nb = Math.max(0.05f, Math.min(1.0f, startBrightness + delta));
                            WindowManager.LayoutParams wlp = getWindow().getAttributes();
                            wlp.screenBrightness = nb;
                            getWindow().setAttributes(wlp);
                            int pct = Math.round(nb * 100);
                            showHud("☀ Brightness " + pct + "% " + makeBar(pct));
                        } else {
                            int maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                            int nv = Math.max(0, Math.min(maxVol, Math.round(startVolume + delta * maxVol)));
                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, nv, 0);
                            int pct = maxVol > 0 ? Math.round((nv * 100f) / maxVol) : 0;
                            showHud("🔊 Volume " + pct + "% " + makeBar(pct));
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

    private void refreshHeaderState() {
        if (currentIndex >= 0 && currentIndex < queueTitles.size()) {
            titleTv.setText(queueTitles.get(currentIndex));
            queueCountTv.setText((currentIndex + 1) + " / " + queueUris.size());
        }
        boolean on = atmosEngine.isAtmosEnabled();
        String ch = atmosEngine.isAtmos71Enabled() ? " 7.1" : "";
        atmosBadgeTv.setText(on ? "Atmos" + ch + " · " + atmosEngine.getProfile() : "Atmos OFF");
        atmosEngine.applySpeakerBalance(mediaPlayer);
        atmosBadgeTv.setTextColor(on ? Color.BLACK : Color.parseColor("#CBD5E1"));
        atmosBadgeTv.setBackground(on
                ? UiHelper.roundRectPx(this, UiHelper.ACCENT, 14)
                : UiHelper.borderedRectPx(this, Color.parseColor("#1D2436"), UiHelper.BORDER_SUBTLE, 1, 14));

        int step = settings.getSeekStepSec();
        rwBtn.setText("-" + step + "s");
        ffBtn.setText("+" + step + "s");
        shuffleBtn.setText("Shuffle: " + (settings.isShuffle() ? "ON" : "OFF"));
        shuffleBtn.setTextColor(settings.isShuffle() ? UiHelper.ACCENT : Color.WHITE);
        repeatBtn.setText("Repeat: " + settings.getRepeatMode());
        repeatBtn.setTextColor(SettingsStore.REPEAT_OFF.equals(settings.getRepeatMode()) ? Color.WHITE : UiHelper.ACCENT);
        clockBatteryTv.setVisibility(settings.isShowClockBattery() ? View.VISIBLE : View.GONE);
        if (musicAtmosChipTv != null) {
            musicAtmosChipTv.setText(on
                    ? "⚡ Dolby Atmos" + ch + " • " + atmosEngine.getProfile() + " • " + atmosEngine.getSpeakerSummary()
                    : "Dolby Atmos OFF (Tap to enable)");
        }
    }

    private void updateModeVisibility() {
        boolean audio = isCurrentAudio();
        surfaceView.setVisibility(audio ? View.GONE : View.VISIBLE);
        musicCardView.setVisibility(audio ? View.VISIBLE : View.GONE);
        aspectBtn.setVisibility(audio ? View.GONE : View.VISIBLE);
        if (audio) {
            setControlsVisible(true);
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
            VideoItem dummy = new VideoItem();
            dummy.isAudio = true;
            dummy.uriString = queueUris.get(currentIndex);
            ThumbnailLoader.load(this, dummy, musicArtIv);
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
            rotateBtn.setText("⟳ Land");
            return;
        } else if (manualRotateState == 2) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            rotateBtn.setText("⟳ Port");
            return;
        }

        String mode = settings.getRotateMode();
        if (SettingsStore.ROTATE_LANDSCAPE.equals(mode)) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
            rotateBtn.setText("⟳ Land");
        } else if (SettingsStore.ROTATE_PORTRAIT.equals(mode)) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            rotateBtn.setText("⟳ Port");
        } else if (SettingsStore.ROTATE_MATCH_VIDEO.equals(mode)) {
            if (!isCurrentAudio() && isPrepared && videoWidth > videoHeight) {
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
            } else if (!isCurrentAudio() && isPrepared && videoHeight > videoWidth) {
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT);
            } else {
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR);
            }
            rotateBtn.setText("⟳ Auto");
        } else {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR);
            rotateBtn.setText("⟳ Auto");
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
        currentIndex = (index + queueUris.size()) % queueUris.size();
        refreshHeaderState();
        updateModeVisibility();
        releasePlayer();
        isPrepared = false;

        final boolean audio = isCurrentAudio();
        if (!audio && !surfaceReady) return;

        final String uriStr = queueUris.get(currentIndex);
        final Uri uri = Uri.parse(uriStr);
        mediaPlayer = new MediaPlayer();
        try {
            mediaPlayer.setAudioAttributes(DolbyAudioEngine.buildMediaAudioAttributes(audio));
            if (!audio && surfaceReady) {
                mediaPlayer.setDisplay(surfaceHolder);
            }
            mediaPlayer.setDataSource(this, uri);
            mediaPlayer.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override
                public void onPrepared(MediaPlayer mp) {
                    isPrepared = true;
                    if (!audio) {
                        videoWidth = Math.max(1, mp.getVideoWidth());
                        videoHeight = Math.max(1, mp.getVideoHeight());
                        updateSurfaceSize();
                        if (manualRotateState == 0 && SettingsStore.ROTATE_MATCH_VIDEO.equals(settings.getRotateMode())) {
                            applyConfiguredOrientation();
                        }
                    }
                    int dur = Math.max(0, mp.getDuration());
                    seekBar.setMax(dur);
                    totalTimeTv.setText(VideoItem.formatDuration(dur));

                    int saved = settings.getSavedPosition(uriStr);
                    if (saved > 2000 && saved < dur - 3000) {
                        mp.seekTo(saved);
                    }

                    autoSelectPreferredAudioTrack(mp);
                    atmosEngine.attachToSession(mp.getAudioSessionId());
                    atmosEngine.applySpeakerBalance(mp);
                    applySpeed();
                    mp.start();
                    updatePlayPauseLabels();
                    scheduleHideControls();
                }
            });
            mediaPlayer.setOnVideoSizeChangedListener(new MediaPlayer.OnVideoSizeChangedListener() {
                @Override
                public void onVideoSizeChanged(MediaPlayer mp, int width, int height) {
                    if (!audio && width > 0 && height > 0) {
                        videoWidth = width;
                        videoHeight = height;
                        updateSurfaceSize();
                    }
                }
            });
            mediaPlayer.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override
                public void onCompletion(MediaPlayer mp) {
                    settings.savePosition(uriStr, mp.getDuration(), mp.getDuration());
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
            });
            mediaPlayer.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override
                public boolean onError(MediaPlayer mp, int what, int extra) {
                    Toast.makeText(PlayerActivity.this,
                            "Cannot play this media format", Toast.LENGTH_SHORT).show();
                    return true;
                }
            });
            mediaPlayer.prepareAsync();
        } catch (Exception e) {
            Toast.makeText(this, "Error opening file: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void autoSelectPreferredAudioTrack(MediaPlayer mp) {
        String pref = settings.getPreferredAudioLang();
        if (SettingsStore.AUDIO_LANG_AUTO.equals(pref)) return;
        String targetCode = SettingsStore.AUDIO_LANG_HINDI.equals(pref) ? "hi" : "en";
        try {
            MediaPlayer.TrackInfo[] tracks = mp.getTrackInfo();
            for (int i = 0; i < tracks.length; i++) {
                if (tracks[i].getTrackType() == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO) {
                    String lang = tracks[i].getLanguage();
                    if (lang != null && lang.toLowerCase().startsWith(targetCode)) {
                        mp.selectTrack(i);
                        return;
                    }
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
            MediaPlayer.TrackInfo[] tracks = mediaPlayer.getTrackInfo();
            final List<Integer> indices = new ArrayList<>();
            final List<String> labels = new ArrayList<>();
            int selectedTrack = -1;
            try {
                selectedTrack = mediaPlayer.getSelectedTrack(MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO);
            } catch (Throwable ignored) {}

            int num = 1;
            for (int i = 0; i < tracks.length; i++) {
                if (tracks[i].getTrackType() == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO) {
                    String lang = tracks[i].getLanguage();
                    String langLabel = (lang == null || lang.isEmpty() || "und".equalsIgnoreCase(lang))
                            ? "Audio Track " + num
                            : "Track " + num + " • " + lang.toUpperCase();
                    if (i == selectedTrack) langLabel += "  ✓";
                    indices.add(i);
                    labels.add(langLabel);
                    num++;
                }
            }
            if (indices.isEmpty()) {
                Toast.makeText(this, "Only 1 default audio stream in this file", Toast.LENGTH_SHORT).show();
                return;
            }
            new AlertDialog.Builder(this)
                    .setTitle("Select Audio Track")
                    .setItems(labels.toArray(new String[0]), new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            try {
                                mediaPlayer.selectTrack(indices.get(which));
                                showHud("Audio: " + labels.get(which).replace("  ✓", ""));
                            } catch (Throwable t) {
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
            MediaPlayer.TrackInfo[] tracks = mediaPlayer.getTrackInfo();
            final List<Integer> indices = new ArrayList<>();
            final List<String> labels = new ArrayList<>();
            indices.add(-1);
            labels.add("Off (No Subtitles)");
            int num = 1;
            for (int i = 0; i < tracks.length; i++) {
                int type = tracks[i].getTrackType();
                if (type == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_TIMEDTEXT
                        || type == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_SUBTITLE) {
                    String lang = tracks[i].getLanguage();
                    String l = (lang == null || lang.isEmpty() || "und".equalsIgnoreCase(lang))
                            ? "Subtitle " + num : "Subtitle " + num + " • " + lang.toUpperCase();
                    indices.add(i);
                    labels.add(l);
                    num++;
                }
            }
            new AlertDialog.Builder(this)
                    .setTitle("Subtitles")
                    .setItems(labels.toArray(new String[0]), new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            int idx = indices.get(which);
                            try {
                                if (idx < 0) {
                                    for (int j = 1; j < indices.size(); j++) {
                                        try { mediaPlayer.deselectTrack(indices.get(j)); } catch (Throwable ignored) {}
                                    }
                                    showHud("Subtitles OFF");
                                } else {
                                    mediaPlayer.selectTrack(idx);
                                    showHud(labels.get(which));
                                }
                            } catch (Throwable ignored) {}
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
        float containerRatio = (float) containerW / (float) containerH;
        if (aspectMode == ASPECT_FILL) {
            if (targetRatio > containerRatio) {
                outH = containerH;
                outW = Math.round(containerH * targetRatio);
            } else {
                outW = containerW;
                outH = Math.round(containerW / targetRatio);
            }
        } else {
            if (targetRatio > containerRatio) {
                outW = containerW;
                outH = Math.round(containerW / targetRatio);
            } else {
                outH = containerH;
                outW = Math.round(containerH * targetRatio);
            }
        }
        surfaceView.setLayoutParams(new FrameLayout.LayoutParams(outW, outH, Gravity.CENTER));
    }

    private void togglePlayPause() {
        if (!isPrepared || mediaPlayer == null) return;
        if (mediaPlayer.isPlaying()) {
            mediaPlayer.pause();
            handler.removeCallbacks(hideControlsRunnable);
            setControlsVisible(true);
        } else {
            mediaPlayer.start();
            scheduleHideControls();
        }
        updatePlayPauseLabels();
    }

    private void updatePlayPauseLabels() {
        boolean playing = false;
        try {
            playing = isPrepared && mediaPlayer != null && mediaPlayer.isPlaying();
        } catch (Exception ignored) {}
        playPauseCenterBtn.setText(playing ? "❚❚" : "▶");
        playPauseSmallBtn.setText(playing ? "Pause" : "Play");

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

    private static String makeBar(int pct) {
        int filled = Math.max(0, Math.min(10, Math.round(pct / 10f)));
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < 10; i++) sb.append(i < filled ? "▮" : "▯");
        sb.append("]");
        return sb.toString();
    }

    private void showSleepTimerDialog() {
        final String[] opts = {"Off", "15 minutes", "30 minutes", "45 minutes", "60 minutes"};
        final int[] mins = {0, 15, 30, 45, 60};
        new AlertDialog.Builder(this)
                .setTitle("Sleep Timer")
                .setItems(opts, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        handler.removeCallbacks(sleepStopRunnable);
                        sleepMinutes = mins[which];
                        if (sleepMinutes > 0) {
                            handler.postDelayed(sleepStopRunnable, sleepMinutes * 60L * 1000L);
                            if (sleepBtn != null) sleepBtn.setText("⏱" + sleepMinutes);
                            showHud("Sleep Timer: " + sleepMinutes + "m");
                        } else {
                            if (sleepBtn != null) sleepBtn.setText("⏱");
                            showHud("Sleep Timer Off");
                        }
                    }
                })
                .show();
    }

    private void seekBy(int deltaMs) {
        if (!isPrepared || mediaPlayer == null) return;
        int dur = Math.max(0, mediaPlayer.getDuration());
        int target = Math.max(0, Math.min(dur, mediaPlayer.getCurrentPosition() + deltaMs));
        mediaPlayer.seekTo(target);
        updateProgress();
        scheduleHideControls();
    }

    private void playNext(boolean userInitiated) {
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
        if (Build.VERSION.SDK_INT >= 23 && isPrepared && mediaPlayer != null) {
            try {
                boolean wasPlaying = mediaPlayer.isPlaying();
                PlaybackParams params = mediaPlayer.getPlaybackParams();
                params.setSpeed(SPEEDS[speedIndex]);
                mediaPlayer.setPlaybackParams(params);
                if (!wasPlaying) mediaPlayer.pause();
            } catch (Throwable ignored) {}
        }
    }

    private void cycleAspect() {
        aspectMode = (aspectMode + 1) % ASPECT_LABELS.length;
        aspectBtn.setText(ASPECT_LABELS[aspectMode]);
        updateSurfaceSize();
        showHud("Aspect: " + ASPECT_LABELS[aspectMode]);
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

    private void showAtmosOverlay() {
        overlayContainer.removeAllViews();
        int sessionId = (mediaPlayer != null && isPrepared) ? mediaPlayer.getAudioSessionId() : 0;
        ScrollView panel = DolbyDialogHelper.buildPanelView(
                this, atmosEngine, sessionId,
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
                this, UiHelper.BG_CARD, UiHelper.BORDER_SUBTLE, 1, 16));
        int pad = UiHelper.dp(this, 14);
        box.setPadding(pad, pad, pad, pad);
        box.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {}
        });

        TextView hdr = new TextView(this);
        hdr.setText("Up Next (" + queueTitles.size() + ")");
        hdr.setTextColor(UiHelper.TEXT_PRIMARY);
        hdr.setTextSize(16);
        hdr.setTypeface(null, Typeface.BOLD);
        hdr.setPadding(0, 0, 0, UiHelper.dp(this, 10));
        box.addView(hdr);

        ListView lv = new ListView(this);
        lv.setDividerHeight(UiHelper.dp(this, 1));
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(
                this, android.R.layout.simple_list_item_1, queueTitles) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                TextView tv = (TextView) super.getView(position, convertView, parent);
                boolean active = position == currentIndex;
                tv.setText((position + 1) + ". " + queueTitles.get(position));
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
        lv.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiHelper.dp(this, 300)));
        box.addView(lv);

        overlayContainer.addView(box, new FrameLayout.LayoutParams(
                UiHelper.dp(this, 340), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        overlayContainer.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideControlsRunnable);
    }

    private void hideOverlay() {
        overlayContainer.setVisibility(View.GONE);
        overlayContainer.removeAllViews();
        scheduleHideControls();
    }

    private void setScreenLocked(boolean locked) {
        isScreenLocked = locked;
        if (locked) {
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
        if (visible) {
            topBar.setVisibility(View.VISIBLE);
            bottomBar.setVisibility(View.VISIBLE);
            centerControls.setVisibility(View.VISIBLE);
            topBar.animate().alpha(1f).setDuration(150).withEndAction(null).start();
            bottomBar.animate().alpha(1f).setDuration(150).withEndAction(null).start();
            centerControls.animate().alpha(1f).setDuration(150).withEndAction(null).start();
        } else {
            topBar.animate().alpha(0f).setDuration(150).withEndAction(new Runnable() {
                @Override public void run() { if (!controlsVisible) topBar.setVisibility(View.GONE); }
            }).start();
            bottomBar.animate().alpha(0f).setDuration(150).withEndAction(new Runnable() {
                @Override public void run() { if (!controlsVisible) bottomBar.setVisibility(View.GONE); }
            }).start();
            centerControls.animate().alpha(0f).setDuration(150).withEndAction(new Runnable() {
                @Override public void run() { if (!controlsVisible) centerControls.setVisibility(View.GONE); }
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
        if (isPrepared && mediaPlayer != null && !isSeeking) {
            try {
                int pos = mediaPlayer.getCurrentPosition();
                seekBar.setProgress(pos);
                currentTimeTv.setText(VideoItem.formatDuration(pos));
            } catch (Exception ignored) {}
        }
    }

    private void saveCurrentPosition() {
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
        View decor = getWindow().getDecorView();
        decor.setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        surfaceReady = true;
        if (mediaPlayer == null && !isCurrentAudio()) {
            playAtIndex(currentIndex);
        } else if (!isCurrentAudio() && mediaPlayer != null) {
            mediaPlayer.setDisplay(holder);
        }
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        updateSurfaceSize();
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        surfaceReady = false;
    }

    private void releasePlayer() {
        if (mediaPlayer != null) {
            try { if (mediaPlayer.isPlaying()) mediaPlayer.stop(); } catch (Exception ignored) {}
            try { mediaPlayer.release(); } catch (Exception ignored) {}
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
        handler.removeCallbacks(hideControlsRunnable);
        handler.removeCallbacks(hideHudRunnable);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        saveCurrentPosition();
        boolean keepPlaying = !settings.isZeroBackgroundBattery()
                && isCurrentAudio() && settings.isBackgroundAudio();
        if (!keepPlaying && isPrepared && mediaPlayer != null) {
            try {
                if (mediaPlayer.isPlaying()) mediaPlayer.pause();
            } catch (Exception ignored) {}
            updatePlayPauseLabels();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        boolean keepPlaying = !settings.isZeroBackgroundBattery()
                && isCurrentAudio() && settings.isBackgroundAudio();
        if (!keepPlaying) {
            atmosEngine.releaseEffects();
        }
    }

    @Override
    protected void onDestroy() {
        saveCurrentPosition();
        handler.removeCallbacksAndMessages(null);
        releasePlayer();
        super.onDestroy();
    }
}
