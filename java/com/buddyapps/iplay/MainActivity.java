package com.buddyapps.iplay;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * iPlay Library Hub:
 * - Recent (All Recent, Downloads, 7 Days, Today)
 * - Folders (All video folders on phone)
 * - Music (All songs/audio on phone, recent audio downloads, audio folders)
 * - Playlists (Supports both videos & music)
 * - All Videos
 * - Top bar 3-dot menu with Settings (⚙), Dolby Atmos Studio, Theme, Rescan
 */
public class MainActivity extends Activity {
    private static final int REQ_MEDIA_PERM = 2001;
    private static final int REQ_DELETE_MEDIA = 2002;
    private static final int REQ_HIDE_TO_PRIVATE = 2003;

    private static final int TAB_RECENT = 0;
    private static final int TAB_FOLDERS = 1;
    private static final int TAB_MUSIC = 2;
    private static final int TAB_PLAYLISTS = 3;
    private static final int TAB_IPTV = 4;
    private static final int TAB_ALL = 5;

    private static final int RECENT_ALL = 0;
    private static final int RECENT_DOWNLOADS = 1;
    private static final int RECENT_7D = 2;
    private static final int RECENT_TODAY = 3;

    private static final int MUSIC_ALL = 0;
    private static final int MUSIC_ARTISTS = 1;
    private static final int MUSIC_ALBUMS = 2;
    private static final int MUSIC_RECENT = 3;
    private static final int MUSIC_DOWNLOADS = 4;
    private static final int MUSIC_FOLDERS = 5;

    private static final int FOLDER_SORT_RECENT = 0;
    private static final int FOLDER_SORT_NAME = 1;
    private static final int FOLDER_SORT_COUNT = 2;

    private static final int VIDEO_SORT_NEWEST = 0;
    private static final int VIDEO_SORT_NAME = 1;
    private static final int VIDEO_SORT_SIZE = 2;
    private static final int VIDEO_SORT_DURATION = 3;

    private static final int FAV_FILTER_VIDEO = 0;
    private static final int FAV_FILTER_MUSIC = 1;

    private DolbyAudioEngine atmosEngine;
    private PlaylistStore playlistStore;
    private PrivateVaultStore privateVault;
    private IptvStore iptvStore;
    private SettingsStore settings;
    private String iptvCategoryFilter = "All";
    private boolean iptvFavOnly = false;
    private boolean iptvAutoSyncedOnce = false;
    private final List<Integer> tabHistory = new ArrayList<>();
    private long lastBackExitTapMs = 0L;
    private MediaRepository.LibraryData library = new MediaRepository.LibraryData();

    private final ExecutorService bgExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private int activeTab = TAB_RECENT;
    private int recentFilter = RECENT_ALL;
    private int musicFilter = MUSIC_ALL;
    private int folderSort = FOLDER_SORT_RECENT;
    private int allSort = VIDEO_SORT_NEWEST;
    private int favFilter = FAV_FILTER_VIDEO;

    private FolderItem openedFolder = null;
    private FolderItem openedMusicFolder = null;
    private PlaylistStore.Playlist openedPlaylist = null;
    private boolean privateUnlocked = false;
    private VideoItem pendingDeleteItem = null;
    private final List<VideoItem> pendingPrivateSrcs = new ArrayList<>();
    private final List<VideoItem> pendingPrivateVaultCopies = new ArrayList<>();
    private String searchQuery = "";
    private String appliedTheme = "";
    private boolean hasLoadedLibrary = false;

    private LinearLayout rootLayout;
    private TextView subtitleTv;
    private TextView atmosPillTv;
    private EditText searchEt;
    private TextView clearSearchTv;
    private LinearLayout subHeaderBox;
    private ListView listView;
    private LinearLayout permissionBox;
    private TextView emptyTv;
    private LinearLayout miniPlayerBar;
    private TextView miniTitleTv;
    private TextView miniSubTv;
    private TextView miniPlayPauseBtn;
    private final LinearLayout[] navTabs = new LinearLayout[6];
    private final Nav3dIconView[] navIcons = new Nav3dIconView[6];
    private final TextView[] navLabels = new TextView[6];

    private final List<Object> displayRows = new ArrayList<>();
    private final List<VideoItem> cachedMediaList = new ArrayList<>();
    private LibraryAdapter listAdapter;
    private final Runnable searchDebounceRunnable = new Runnable() {
        @Override public void run() { rebuildVisibleRows(); }
    };
    private final Runnable miniBarUpdateRunnable = new Runnable() {
        @Override public void run() { updateMiniPlayerBar(); }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        atmosEngine = new DolbyAudioEngine(this);
        playlistStore = new PlaylistStore(this);
        privateVault = new PrivateVaultStore(this);
        iptvStore = new IptvStore(this);
        settings = new SettingsStore(this);
        appliedTheme = settings.getTheme();
        UiHelper.applyTheme(this);
        buildUi();
        UiHelper.enableFullDisplayWindow(this);
        rootLayout.post(new Runnable() {
            @Override public void run() {
                checkAndShowWhatsNew(false);
                UpdateChecker.autoCheckOnLaunch(MainActivity.this);
            }
        });
        checkPermissionsAndLoad();
    }

    private void checkAndShowWhatsNew(boolean forceShow) {
        int curCode = 32;
        String verName = "7.2";
        try {
            android.content.pm.PackageInfo pi =
                    getPackageManager().getPackageInfo(getPackageName(), 0);
            curCode = (int) pi.getLongVersionCode();
            if (pi.versionName != null) verName = pi.versionName;
        } catch (Throwable ignored) {}

        int lastSeen = settings.getLastSeenVersionCode();
        if (!forceShow && lastSeen >= curCode) return;
        settings.setLastSeenVersionCode(curCode);

        ScrollView sv = new ScrollView(this);
        sv.setBackground(UiHelper.borderedRectPx(
                this, UiHelper.BG_MODAL, UiHelper.ACCENT_DIM, 1, 16));
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = UiHelper.dp(this, 18);
        box.setPadding(pad, pad, pad, pad);
        sv.addView(box);

        TextView badge = UiHelper.makeBadge(this, "NEW UPDATE", UiHelper.ACCENT_DIM, UiHelper.ACCENT);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.bottomMargin = UiHelper.dp(this, 6);
        badge.setLayoutParams(bLp);
        box.addView(badge);

        LinearLayout hdrRow = new LinearLayout(this);
        hdrRow.setOrientation(LinearLayout.HORIZONTAL);
        hdrRow.setGravity(Gravity.CENTER_VERTICAL);
        ImageView hdrLogo = UiHelper.makeAppLogoView(this, 30);
        LinearLayout.LayoutParams hlLp = (LinearLayout.LayoutParams) hdrLogo.getLayoutParams();
        hlLp.rightMargin = UiHelper.dp(this, 10);
        hdrLogo.setLayoutParams(hlLp);
        hdrRow.addView(hdrLogo);

        TextView hdr = new TextView(this);
        hdr.setText("What's New in iPlay Pro v" + verName);
        hdr.setTextColor(UiHelper.TEXT_PRIMARY);
        hdr.setTextSize(17);
        hdr.setTypeface(null, Typeface.BOLD);
        hdrRow.addView(hdr);
        box.addView(hdrRow);

        String[] notes = {
                "• Official Package Name Upgraded: Now running cleanly as com.buddyapps.iplay (v" + verName + ").",
                "• Full-Screen Music Share Studio: Dedicated screen (zero popup keyboard bugs!) with giant 6-Digit Room Code entry RIGHT AT THE TOP so you can type & join immediately.",
                "• Zero-Limit Real-Time Sync Engine: Persistent MQTT v3.1.1 + Catbox/Temp.sh direct audio relay, Offline Wi-Fi + Browser Link, Vibrant Colourful Icons & 1,278 Fast IPTV Channels."
        };
        for (String line : notes) {
            TextView tv = new TextView(this);
            tv.setText(line);
            tv.setTextColor(UiHelper.TEXT_SECONDARY);
            tv.setTextSize(12.5f);
            LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lLp.topMargin = UiHelper.dp(this, 7);
            tv.setLayoutParams(lLp);
            box.addView(tv);
        }

        final AlertDialog[] holder = new AlertDialog[1];
        Button okBtn = new Button(this);
        okBtn.setText("Continue to App");
        okBtn.setAllCaps(false);
        okBtn.setTextSize(13);
        okBtn.setTypeface(null, Typeface.BOLD);
        okBtn.setTextColor(UiHelper.isLightTheme(this) ? Color.WHITE : UiHelper.BG_DARK);
        okBtn.setBackground(UiHelper.roundRectPx(this, UiHelper.ACCENT, 12));
        LinearLayout.LayoutParams okLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiHelper.dp(this, 42));
        okLp.topMargin = UiHelper.dp(this, 14);
        okBtn.setLayoutParams(okLp);
        okBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { if (holder[0] != null) holder[0].dismiss(); }
        });
        box.addView(okBtn);

        AlertDialog dlg = new AlertDialog.Builder(this).setView(sv).create();
        holder[0] = dlg;
        dlg.show();
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        ThumbnailLoader.setPaused(false);
        if (!settings.getTheme().equals(appliedTheme)) {
            appliedTheme = settings.getTheme();
            UiHelper.applyTheme(this);
            buildUi();
        }
        refreshAtmosPill();
        MusicPlaybackService.setMiniBarListener(miniBarUpdateRunnable);
        updateMiniPlayerBar();
        if (hasAnyMediaPermission() && (!hasLoadedLibrary || MediaRepository.consumeLibraryDirty())) {
            reloadLibraryAsync(false);
        } else if (activeTab == TAB_PLAYLISTS) {
            reloadPlaylistState();
        } else if (activeTab == TAB_IPTV) {
            rebuildSubHeader();
            rebuildVisibleRows();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        MusicPlaybackService.setMiniBarListener(null);
        ThumbnailLoader.setPaused(true);
        mainHandler.removeCallbacksAndMessages(null);
    }

    private String[] requiredPermissions() {
        if (Build.VERSION.SDK_INT >= 33) {
            return new String[]{
                    Manifest.permission.READ_MEDIA_VIDEO,
                    Manifest.permission.READ_MEDIA_AUDIO
            };
        }
        return new String[]{Manifest.permission.READ_EXTERNAL_STORAGE};
    }

    private boolean hasAllPermissions() {
        for (String p : requiredPermissions()) {
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) return false;
        }
        return true;
    }

    private boolean hasAnyMediaPermission() {
        for (String p : requiredPermissions()) {
            if (checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED) return true;
        }
        return false;
    }

    private void checkPermissionsAndLoad() {
        if (hasAllPermissions()) {
            permissionBox.setVisibility(View.GONE);
            listView.setVisibility(View.VISIBLE);
            reloadLibraryAsync(true);
        } else if (hasAnyMediaPermission()) {
            permissionBox.setVisibility(View.GONE);
            listView.setVisibility(View.VISIBLE);
            requestPermissions(requiredPermissions(), REQ_MEDIA_PERM);
            reloadLibraryAsync(true);
        } else {
            permissionBox.setVisibility(View.VISIBLE);
            listView.setVisibility(View.GONE);
            emptyTv.setVisibility(View.GONE);
            requestPermissions(requiredPermissions(), REQ_MEDIA_PERM);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_MEDIA_PERM) {
            if (hasAnyMediaPermission()) {
                permissionBox.setVisibility(View.GONE);
                listView.setVisibility(View.VISIBLE);
                reloadLibraryAsync(true);
            } else {
                permissionBox.setVisibility(View.VISIBLE);
                listView.setVisibility(View.GONE);
                Toast.makeText(this, "Media permission is needed to load videos & music.", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void buildUi() {
        rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        UiHelper.applyRootBackdrop(rootLayout, this);

        // Top App Bar
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        UiHelper.applyGlassDock(topBar, this, false);
        topBar.setPadding(UiHelper.dp(this, 14), UiHelper.dp(this, 32),
                UiHelper.dp(this, 8), UiHelper.dp(this, 10));

        ImageView topLogoIv = UiHelper.makeAppLogoView(this, 36);
        LinearLayout.LayoutParams tlLp = (LinearLayout.LayoutParams) topLogoIv.getLayoutParams();
        tlLp.rightMargin = UiHelper.dp(this, 10);
        topLogoIv.setLayoutParams(tlLp);
        topBar.addView(topLogoIv);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout titleBadgeRow = new LinearLayout(this);
        titleBadgeRow.setOrientation(LinearLayout.HORIZONTAL);
        titleBadgeRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView appTitle = new TextView(this);
        appTitle.setText("iPlay");
        appTitle.setTextSize(20);
        appTitle.setTypeface(null, Typeface.BOLD);
        appTitle.setTextColor(UiHelper.TEXT_PRIMARY);
        titleBadgeRow.addView(appTitle);

        TextView proTag = new TextView(this);
        proTag.setText("PRO");
        proTag.setTextSize(9.5f);
        proTag.setTypeface(null, Typeface.BOLD);
        proTag.setTextColor(UiHelper.contrastTextOn(UiHelper.blendColor(UiHelper.ACCENT, UiHelper.PURPLE, 0.5f)));
        proTag.setBackground(UiHelper.makeGradientPill(
                this, UiHelper.ACCENT, UiHelper.PURPLE, UiHelper.withAlpha(Color.WHITE, 90), 8));
        proTag.setPadding(UiHelper.dp(this, 6), UiHelper.dp(this, 1), UiHelper.dp(this, 6), UiHelper.dp(this, 1));
        LinearLayout.LayoutParams ptLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ptLp.leftMargin = UiHelper.dp(this, 6);
        proTag.setLayoutParams(ptLp);
        titleBadgeRow.addView(proTag);
        titleCol.addView(titleBadgeRow);

        subtitleTv = new TextView(this);
        subtitleTv.setText("Scanning library…");
        subtitleTv.setTextSize(11);
        subtitleTv.setTextColor(UiHelper.TEXT_SECONDARY);
        titleCol.addView(subtitleTv);
        topBar.addView(titleCol);

        atmosPillTv = new TextView(this);
        atmosPillTv.setTextSize(11);
        atmosPillTv.setTypeface(null, Typeface.BOLD);
        atmosPillTv.setPadding(UiHelper.dp(this, 10), UiHelper.dp(this, 6),
                UiHelper.dp(this, 10), UiHelper.dp(this, 6));
        atmosPillTv.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                DolbyDialogHelper.showDialog(MainActivity.this, atmosEngine, 0, new Runnable() {
                    @Override public void run() { refreshAtmosPill(); }
                });
            }
        });
        topBar.addView(atmosPillTv);

        TextView refreshBtn = new TextView(this);
        refreshBtn.setText("↻");
        refreshBtn.setTextSize(17);
        refreshBtn.setTypeface(null, Typeface.BOLD);
        refreshBtn.setTextColor(Color.parseColor("#38BDF8"));
        refreshBtn.setGravity(Gravity.CENTER);
        refreshBtn.setBackground(UiHelper.makeGradientCard(
                this,
                UiHelper.blendColor(UiHelper.BG_ELEVATED, Color.parseColor("#0284C7"), 0.25f),
                UiHelper.BG_ELEVATED,
                UiHelper.withAlpha(Color.parseColor("#38BDF8"), 120), 1, 18));
        LinearLayout.LayoutParams rbLp = new LinearLayout.LayoutParams(
                UiHelper.dp(this, 34), UiHelper.dp(this, 34));
        rbLp.leftMargin = UiHelper.dp(this, 6);
        refreshBtn.setLayoutParams(rbLp);
        refreshBtn.setElevation(UiHelper.dp(this, 2));
        refreshBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (hasAnyMediaPermission()) {
                    Toast.makeText(MainActivity.this, "Scanning videos & music…", Toast.LENGTH_SHORT).show();
                    reloadLibraryAsync(true);
                } else {
                    checkPermissionsAndLoad();
                }
            }
        });
        topBar.addView(refreshBtn);

        final TextView moreBtn = new TextView(this);
        moreBtn.setText("⋮");
        moreBtn.setTextSize(18);
        moreBtn.setTypeface(null, Typeface.BOLD);
        moreBtn.setTextColor(Color.parseColor("#C084FC"));
        moreBtn.setGravity(Gravity.CENTER);
        moreBtn.setBackground(UiHelper.makeGradientCard(
                this,
                UiHelper.blendColor(UiHelper.BG_ELEVATED, Color.parseColor("#7C3AED"), 0.25f),
                UiHelper.BG_ELEVATED,
                UiHelper.withAlpha(Color.parseColor("#C084FC"), 120), 1, 18));
        LinearLayout.LayoutParams mbLp = new LinearLayout.LayoutParams(
                UiHelper.dp(this, 34), UiHelper.dp(this, 34));
        mbLp.leftMargin = UiHelper.dp(this, 6);
        mbLp.rightMargin = UiHelper.dp(this, 4);
        moreBtn.setLayoutParams(mbLp);
        moreBtn.setElevation(UiHelper.dp(this, 2));
        moreBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showTopThreeDotMenu(moreBtn); }
        });
        topBar.addView(moreBtn);
        rootLayout.addView(topBar);
        rootLayout.addView(UiHelper.makeDivider(this));

        // Search bar
        LinearLayout searchWrap = new LinearLayout(this);
        searchWrap.setOrientation(LinearLayout.HORIZONTAL);
        searchWrap.setGravity(Gravity.CENTER_VERTICAL);
        searchWrap.setBackground(UiHelper.borderedRectPx(
                this, UiHelper.BG_ELEVATED, UiHelper.blendColor(UiHelper.BORDER_SUBTLE, UiHelper.ACCENT, 0.2f), 1, 16));
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiHelper.dp(this, 42));
        swLp.setMargins(UiHelper.dp(this, 12), UiHelper.dp(this, 8),
                UiHelper.dp(this, 12), UiHelper.dp(this, 4));
        searchWrap.setLayoutParams(swLp);
        searchWrap.setElevation(UiHelper.dp(this, 3));
        searchWrap.setPadding(UiHelper.dp(this, 12), 0, UiHelper.dp(this, 10), 0);

        TextView searchIcon = new TextView(this);
        searchIcon.setText("🔍");
        searchIcon.setTextSize(13);
        searchIcon.setPadding(0, 0, UiHelper.dp(this, 8), 0);
        searchWrap.addView(searchIcon);

        searchEt = new EditText(this);
        searchEt.setHint("Search videos, music, or folders…");
        searchEt.setHintTextColor(UiHelper.TEXT_SECONDARY);
        searchEt.setTextColor(UiHelper.TEXT_PRIMARY);
        searchEt.setTextSize(14);
        searchEt.setBackgroundColor(Color.TRANSPARENT);
        searchEt.setSingleLine(true);
        searchEt.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        searchEt.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchQuery = s != null ? s.toString().trim().toLowerCase() : "";
                clearSearchTv.setVisibility(searchQuery.isEmpty() ? View.GONE : View.VISIBLE);
                mainHandler.removeCallbacks(searchDebounceRunnable);
                if (searchQuery.isEmpty()) {
                    rebuildVisibleRows();
                } else {
                    mainHandler.postDelayed(searchDebounceRunnable, 160);
                }
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        searchWrap.addView(searchEt);

        clearSearchTv = new TextView(this);
        clearSearchTv.setText("✕");
        clearSearchTv.setTextColor(UiHelper.TEXT_SECONDARY);
        clearSearchTv.setTextSize(15);
        clearSearchTv.setPadding(UiHelper.dp(this, 8), UiHelper.dp(this, 4),
                UiHelper.dp(this, 4), UiHelper.dp(this, 4));
        clearSearchTv.setVisibility(View.GONE);
        clearSearchTv.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { searchEt.setText(""); }
        });
        searchWrap.addView(clearSearchTv);
        rootLayout.addView(searchWrap);

        // Dynamic sub-header
        subHeaderBox = new LinearLayout(this);
        subHeaderBox.setOrientation(LinearLayout.VERTICAL);
        subHeaderBox.setPadding(UiHelper.dp(this, 12), UiHelper.dp(this, 4),
                UiHelper.dp(this, 12), UiHelper.dp(this, 6));
        rootLayout.addView(subHeaderBox);

        // Content Frame
        FrameLayout contentFrame = new FrameLayout(this);
        contentFrame.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        listView = new ListView(this);
        listView.setDivider(null);
        listView.setDividerHeight(0);
        listView.setClipToPadding(false);
        listView.setFastScrollEnabled(true);
        listView.setScrollingCacheEnabled(false);
        listView.setPadding(UiHelper.dp(this, 12), UiHelper.dp(this, 4),
                UiHelper.dp(this, 12), UiHelper.dp(this, 16));
        listAdapter = new LibraryAdapter();
        listView.setAdapter(listAdapter);
        listView.setOnScrollListener(new AbsListView.OnScrollListener() {
            private boolean wasFlinging = false;
            @Override
            public void onScrollStateChanged(AbsListView view, int scrollState) {
                boolean isFling = (scrollState == SCROLL_STATE_FLING);
                ThumbnailLoader.setFlinging(isFling);
                if (wasFlinging && scrollState == SCROLL_STATE_IDLE) {
                    listAdapter.notifyDataSetChanged();
                }
                wasFlinging = isFling;
            }
            @Override
            public void onScroll(AbsListView view, int firstVisibleItem, int visibleItemCount, int totalItemCount) {}
        });
        contentFrame.addView(listView);

        emptyTv = new TextView(this);
        emptyTv.setText("No media found");
        emptyTv.setTextColor(UiHelper.TEXT_SECONDARY);
        emptyTv.setTextSize(15);
        emptyTv.setGravity(Gravity.CENTER);
        emptyTv.setPadding(UiHelper.dp(this, 24), UiHelper.dp(this, 24),
                UiHelper.dp(this, 24), UiHelper.dp(this, 24));
        emptyTv.setVisibility(View.GONE);
        contentFrame.addView(emptyTv);

        permissionBox = new LinearLayout(this);
        permissionBox.setOrientation(LinearLayout.VERTICAL);
        permissionBox.setGravity(Gravity.CENTER);
        permissionBox.setPadding(UiHelper.dp(this, 24), UiHelper.dp(this, 24),
                UiHelper.dp(this, 24), UiHelper.dp(this, 24));
        permissionBox.setVisibility(View.GONE);

        TextView permTitle = new TextView(this);
        permTitle.setText("Allow Video & Music Access");
        permTitle.setTextColor(UiHelper.TEXT_PRIMARY);
        permTitle.setTextSize(18);
        permTitle.setTypeface(null, Typeface.BOLD);
        permTitle.setGravity(Gravity.CENTER);
        permissionBox.addView(permTitle);

        TextView permDesc = new TextView(this);
        permDesc.setText("Grant access to show all video folders, recent downloads, music tracks, and playlists.");
        permDesc.setTextColor(UiHelper.TEXT_SECONDARY);
        permDesc.setTextSize(14);
        permDesc.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams pdLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pdLp.topMargin = UiHelper.dp(this, 8);
        pdLp.bottomMargin = UiHelper.dp(this, 16);
        permDesc.setLayoutParams(pdLp);
        permissionBox.addView(permDesc);

        Button grantBtn = new Button(this);
        grantBtn.setText("Allow Access");
        grantBtn.setAllCaps(false);
        grantBtn.setTextColor(UiHelper.isLightTheme(this) ? Color.WHITE : UiHelper.BG_DARK);
        grantBtn.setBackground(UiHelper.roundRectPx(this, UiHelper.ACCENT, 12));
        grantBtn.setPadding(UiHelper.dp(this, 20), UiHelper.dp(this, 10),
                UiHelper.dp(this, 20), UiHelper.dp(this, 10));
        grantBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { requestPermissions(requiredPermissions(), REQ_MEDIA_PERM); }
        });
        permissionBox.addView(grantBtn);
        contentFrame.addView(permissionBox);

        rootLayout.addView(contentFrame);

        // Background Music Now-Playing Mini Bar
        miniPlayerBar = new LinearLayout(this);
        miniPlayerBar.setOrientation(LinearLayout.HORIZONTAL);
        miniPlayerBar.setGravity(Gravity.CENTER_VERTICAL);
        UiHelper.applyGlassDock(miniPlayerBar, this, true);
        miniPlayerBar.setPadding(UiHelper.dp(this, 12), UiHelper.dp(this, 7),
                UiHelper.dp(this, 8), UiHelper.dp(this, 7));
        miniPlayerBar.setVisibility(View.GONE);
        miniPlayerBar.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Intent i = new Intent(MainActivity.this, PlayerActivity.class);
                i.putExtra(PlayerActivity.EXTRA_RECONNECT_SERVICE, true);
                startActivity(i);
            }
        });

        ImageView miniIcon = UiHelper.makeAppLogoView(this, 34);
        miniPlayerBar.addView(miniIcon);

        LinearLayout miniTextCol = new LinearLayout(this);
        miniTextCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams mtLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        mtLp.leftMargin = UiHelper.dp(this, 10);
        mtLp.rightMargin = UiHelper.dp(this, 6);
        miniTextCol.setLayoutParams(mtLp);

        miniTitleTv = new TextView(this);
        miniTitleTv.setTextColor(UiHelper.TEXT_PRIMARY);
        miniTitleTv.setTextSize(13);
        miniTitleTv.setTypeface(null, Typeface.BOLD);
        miniTitleTv.setSingleLine(true);
        miniTitleTv.setEllipsize(TextUtils.TruncateAt.END);
        miniTextCol.addView(miniTitleTv);

        miniSubTv = new TextView(this);
        miniSubTv.setTextColor(UiHelper.ACCENT);
        miniSubTv.setTextSize(10.5f);
        miniSubTv.setSingleLine(true);
        miniSubTv.setEllipsize(TextUtils.TruncateAt.END);
        miniTextCol.addView(miniSubTv);
        miniPlayerBar.addView(miniTextCol);

        miniPlayPauseBtn = new TextView(this);
        miniPlayPauseBtn.setText("❚❚");
        miniPlayPauseBtn.setTextSize(13);
        miniPlayPauseBtn.setTypeface(null, Typeface.BOLD);
        miniPlayPauseBtn.setTextColor(UiHelper.contrastTextOn(UiHelper.ACCENT));
        miniPlayPauseBtn.setGravity(Gravity.CENTER);
        miniPlayPauseBtn.setBackground(UiHelper.makeGradientPill(
                this, UiHelper.ACCENT, UiHelper.blendColor(UiHelper.ACCENT, UiHelper.PURPLE, 0.45f),
                UiHelper.withAlpha(Color.WHITE, 90), 18));
        miniPlayPauseBtn.setLayoutParams(new LinearLayout.LayoutParams(
                UiHelper.dp(this, 34), UiHelper.dp(this, 34)));
        miniPlayPauseBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                MusicPlaybackService.sendAction(MainActivity.this, MusicPlaybackService.ACTION_TOGGLE);
            }
        });
        miniPlayerBar.addView(miniPlayPauseBtn);

        TextView miniNextBtn = new TextView(this);
        miniNextBtn.setText("⏭");
        miniNextBtn.setTextSize(14);
        miniNextBtn.setTextColor(UiHelper.TEXT_PRIMARY);
        miniNextBtn.setGravity(Gravity.CENTER);
        miniNextBtn.setBackground(UiHelper.borderedRectPx(
                this, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 16));
        LinearLayout.LayoutParams mnLp = new LinearLayout.LayoutParams(
                UiHelper.dp(this, 32), UiHelper.dp(this, 32));
        mnLp.leftMargin = UiHelper.dp(this, 6);
        miniNextBtn.setLayoutParams(mnLp);
        miniNextBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                MusicPlaybackService.sendAction(MainActivity.this, MusicPlaybackService.ACTION_NEXT);
            }
        });
        miniPlayerBar.addView(miniNextBtn);

        TextView miniCloseBtn = new TextView(this);
        miniCloseBtn.setText("✕");
        miniCloseBtn.setTextSize(12);
        miniCloseBtn.setTextColor(UiHelper.TEXT_SECONDARY);
        miniCloseBtn.setGravity(Gravity.CENTER);
        miniCloseBtn.setBackground(UiHelper.borderedRectPx(
                this, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 16));
        LinearLayout.LayoutParams mcLp = new LinearLayout.LayoutParams(
                UiHelper.dp(this, 32), UiHelper.dp(this, 32));
        mcLp.leftMargin = UiHelper.dp(this, 5);
        miniCloseBtn.setLayoutParams(mcLp);
        miniCloseBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                MusicPlaybackService.stopPlayback(MainActivity.this);
            }
        });
        miniPlayerBar.addView(miniCloseBtn);
        rootLayout.addView(miniPlayerBar);

        rootLayout.addView(UiHelper.makeDivider(this));

        // Bottom Navigation (6 tabs with glossy 3D Glass Icons — IPTV between Playlists and All)
        LinearLayout navBar = new LinearLayout(this);
        navBar.setOrientation(LinearLayout.HORIZONTAL);
        UiHelper.applyGlassDock(navBar, this, true);
        navBar.setPadding(UiHelper.dp(this, 4), UiHelper.dp(this, 6),
                UiHelper.dp(this, 4), UiHelper.dp(this, 12));

        String[] labels = {"Recent", "Folders", "Music", "Playlists", "IPTV", "All"};
        for (int i = 0; i < 6; i++) {
            final int tabIdx = i;
            LinearLayout tabItem = new LinearLayout(this);
            tabItem.setOrientation(LinearLayout.VERTICAL);
            tabItem.setGravity(Gravity.CENTER);
            tabItem.setPadding(UiHelper.dp(this, 2), UiHelper.dp(this, 5),
                    UiHelper.dp(this, 2), UiHelper.dp(this, 5));
            LinearLayout.LayoutParams tiLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            tiLp.leftMargin = i > 0 ? UiHelper.dp(this, 2) : 0;
            tabItem.setLayoutParams(tiLp);

            Nav3dIconView icon3d = new Nav3dIconView(this, i);
            icon3d.setLayoutParams(new LinearLayout.LayoutParams(
                    UiHelper.dp(this, 28), UiHelper.dp(this, 25)));
            tabItem.addView(icon3d);

            TextView tv = new TextView(this);
            tv.setText(labels[i]);
            tv.setTextSize(9.8f);
            tv.setGravity(Gravity.CENTER);
            tv.setSingleLine(true);
            LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lblLp.topMargin = UiHelper.dp(this, 2);
            tv.setLayoutParams(lblLp);
            tabItem.addView(tv);

            tabItem.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { switchTab(tabIdx); }
            });
            navTabs[i] = tabItem;
            navIcons[i] = icon3d;
            navLabels[i] = tv;
            navBar.addView(tabItem);
        }
        rootLayout.addView(navBar);

        UiHelper.applySystemBarInsets(rootLayout, topBar, navBar);
        setContentView(rootLayout);
        rootLayout.requestApplyInsets();
        refreshAtmosPill();
        refreshNavStyle();
        rebuildSubHeader();
        rebuildVisibleRows();
        updateMiniPlayerBar();
    }

    private void updateMiniPlayerBar() {
        if (miniPlayerBar == null) return;
        MusicPlaybackService svc = MusicPlaybackService.getInstance();
        if (svc == null || !svc.hasQueue()) {
            miniPlayerBar.setVisibility(View.GONE);
            return;
        }
        miniPlayerBar.setVisibility(View.VISIBLE);
        miniTitleTv.setText(svc.getCurrentTitle());
        boolean playing = svc.isPlaying();
        miniSubTv.setText(svc.getCurrentArtist() + (playing ? " • Playing in Background" : " • Paused"));
        miniPlayPauseBtn.setText(playing ? "❚❚" : "▶");
    }

    private void showTopThreeDotMenu(View anchor) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiHelper.borderedRectPx(
                this, UiHelper.BG_MODAL, UiHelper.BORDER_SUBTLE, 1, 12));
        int padV = UiHelper.dp(this, 6);
        card.setPadding(0, padV, 0, padV);

        final PopupWindow popup = new PopupWindow(
                card, UiHelper.dp(this, 232), ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setOutsideTouchable(true);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setElevation(UiHelper.dp(this, 8));

        addMenuRow(card, "🌐 Play Stream / IPTV URL", new Runnable() {
            @Override public void run() {
                popup.dismiss();
                openStreamUrlDialog();
            }
        });
        addMenuRow(card, "📡 Music Sharing (Multi-Phone)", new Runnable() {
            @Override public void run() {
                popup.dismiss();
                PartyShareDialogHelper.showDialog(MainActivity.this, library.allMusic);
            }
        });
        addMenuRow(card, "⚙  Settings", new Runnable() {
            @Override public void run() {
                popup.dismiss();
                startActivity(new Intent(MainActivity.this, SettingsActivity.class));
            }
        });
        addMenuRow(card, "⚡ Dolby Atmos Studio", new Runnable() {
            @Override public void run() {
                popup.dismiss();
                DolbyDialogHelper.showDialog(MainActivity.this, atmosEngine, 0, new Runnable() {
                    @Override public void run() { refreshAtmosPill(); }
                });
            }
        });
        addMenuRow(card, "🎨 Change Theme", new Runnable() {
            @Override public void run() {
                popup.dismiss();
                showQuickThemePicker();
            }
        });
        addMenuRow(card, "📊 Library Stats", new Runnable() {
            @Override public void run() {
                popup.dismiss();
                showLibraryStatsDialog();
            }
        });
        addMenuRow(card, "🔄 Rescan Videos & Music", new Runnable() {
            @Override public void run() {
                popup.dismiss();
                reloadLibraryAsync(true);
                Toast.makeText(MainActivity.this, "Rescanning phone storage…", Toast.LENGTH_SHORT).show();
            }
        });
        addMenuRow(card, "✨ What's New", new Runnable() {
            @Override public void run() {
                popup.dismiss();
                checkAndShowWhatsNew(true);
            }
        });
        addMenuRow(card, "⬆ Check for Updates", new Runnable() {
            @Override public void run() {
                popup.dismiss();
                UpdateChecker.checkForUpdates(MainActivity.this, true);
            }
        });

        card.addView(UiHelper.makeDivider(this));

        LinearLayout aboutBox = new LinearLayout(this);
        aboutBox.setOrientation(LinearLayout.VERTICAL);
        aboutBox.setPadding(UiHelper.dp(this, 14), UiHelper.dp(this, 7),
                UiHelper.dp(this, 14), UiHelper.dp(this, 4));

        LinearLayout verRow = new LinearLayout(this);
        verRow.setOrientation(LinearLayout.HORIZONTAL);
        verRow.setGravity(Gravity.CENTER_VERTICAL);
        ImageView menuLogoIv = UiHelper.makeAppLogoView(this, 22);
        LinearLayout.LayoutParams mlLp = (LinearLayout.LayoutParams) menuLogoIv.getLayoutParams();
        mlLp.rightMargin = UiHelper.dp(this, 7);
        menuLogoIv.setLayoutParams(mlLp);
        verRow.addView(menuLogoIv);

        TextView verTv = new TextView(this);
        verTv.setText("iPlay v" + UpdateChecker.getInstalledVersionName(this));
        verTv.setTextSize(10.5f);
        verTv.setTypeface(null, Typeface.BOLD);
        verTv.setTextColor(UiHelper.TEXT_PRIMARY);
        verRow.addView(verTv);
        aboutBox.addView(verRow);

        TextView devTv = new TextView(this);
        devTv.setTextSize(10f);
        devTv.setTypeface(null, Typeface.BOLD);
        devTv.setTextColor(UiHelper.TEXT_SECONDARY);
        UiHelper.applyDarkRainbowDevText(devTv, "Developer: Santosh Thakur", "Santosh Thakur");
        aboutBox.addView(devTv);

        TextView contactTv = new TextView(this);
        contactTv.setText("Contact Us: skt019@gmail.com");
        contactTv.setTextSize(9.5f);
        contactTv.setTextColor(UiHelper.ACCENT);
        contactTv.setPadding(0, UiHelper.dp(this, 1), 0, UiHelper.dp(this, 2));
        contactTv.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                popup.dismiss();
                openContactEmail();
            }
        });
        aboutBox.addView(contactTv);
        card.addView(aboutBox);

        popup.showAsDropDown(anchor, 0, UiHelper.dp(this, 4), Gravity.END);
    }

    private void addMenuRow(LinearLayout parent, String label, final Runnable action) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(14);
        tv.setTextColor(UiHelper.TEXT_PRIMARY);
        tv.setPadding(UiHelper.dp(this, 14), UiHelper.dp(this, 10),
                UiHelper.dp(this, 14), UiHelper.dp(this, 10));
        tv.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { action.run(); }
        });
        parent.addView(tv);
    }

    private void openContactEmail() {
        try {
            Intent email = new Intent(Intent.ACTION_SENDTO);
            email.setData(android.net.Uri.parse("mailto:skt019@gmail.com"));
            email.putExtra(Intent.EXTRA_SUBJECT, "iPlay Feedback");
            startActivity(email);
        } catch (Throwable t) {
            android.content.ClipboardManager cm =
                    (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(android.content.ClipData.newPlainText(
                        "Contact Email", "skt019@gmail.com"));
            }
            Toast.makeText(MainActivity.this,
                    "Contact: skt019@gmail.com (copied)", Toast.LENGTH_LONG).show();
        }
    }

    private void showQuickThemePicker() {
                new AlertDialog.Builder(this)
                .setTitle("Select App Theme")
                .setItems(SettingsStore.THEMES, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        settings.setTheme(SettingsStore.THEMES[which]);
                        appliedTheme = settings.getTheme();
                        UiHelper.applyTheme(MainActivity.this);
                        buildUi();
                        rebuildVisibleRows();
                    }
                })
                .show();
    }

    private void showLibraryStatsDialog() {
        long vidBytes = 0L, musBytes = 0L, privBytes = 0L;
        for (VideoItem v : library.allVideos) vidBytes += Math.max(0L, v.sizeBytes);
        for (VideoItem m : library.allMusic) musBytes += Math.max(0L, m.sizeBytes);
        List<VideoItem> priv = privateVault.getVaultItems();
        for (VideoItem p : priv) privBytes += Math.max(0L, p.sizeBytes);

        int[] favCounts = {0, 0};
        for (PlaylistStore.Playlist p : playlistStore.getAll()) {
            if (PlaylistStore.ID_FAVOURITE.equals(p.id)) {
                favCounts = countFavouriteSplit(p);
                break;
            }
        }
        DolbyAudioEngine.OutputRouteInfo route = atmosEngine.getActiveOutputRoute();
        String msg = "🎬 Total Videos: " + library.allVideos.size() + " (" + VideoItem.formatSize(vidBytes) + ")\n"
                + "♫ Total Music: " + library.allMusic.size() + " (" + VideoItem.formatSize(musBytes) + ")\n"
                + "📁 Video Folders: " + library.folders.size() + "  •  Music Folders: " + library.musicFolders.size() + "\n"
                + "★ Favourites: " + favCounts[0] + " videos, " + favCounts[1] + " music\n"
                + "🔒 Private Vault: " + (privateVault.hasPin() ? "PIN Protected" : "No PIN Set")
                + " (" + priv.size() + " hidden • " + VideoItem.formatSize(privBytes) + ")\n\n"
                + "🎧 Audio Output: " + route.fullStatus + "\n"
                + "⚡ Dolby Engine: " + atmosEngine.getSystemSpatialStatus() + "\n"
                + "🛡 Privacy: No Track • No Ads";
        new AlertDialog.Builder(this)
                .setTitle("📊 iPlay Library & Audio Stats")
                .setMessage(msg)
                .setPositiveButton("Close", null)
                .show();
    }

    private void refreshAtmosPill() {
        boolean on = atmosEngine.isAtmosEnabled();
        String ch = atmosEngine.isAtmos71Enabled() ? " 7.1" : "";
        atmosPillTv.setText(on ? "Atmos" + ch + " · " + atmosEngine.getProfile() : "Atmos OFF");
        if (on) {
            int endCol = UiHelper.blendColor(UiHelper.ACCENT, UiHelper.PURPLE, 0.45f);
            atmosPillTv.setTextColor(UiHelper.contrastTextOn(UiHelper.blendColor(UiHelper.ACCENT, endCol, 0.5f)));
            atmosPillTv.setBackground(UiHelper.makeGradientPill(
                    this, UiHelper.ACCENT, endCol, UiHelper.withAlpha(Color.WHITE, 90), 16));
            atmosPillTv.setElevation(UiHelper.dp(this, 4));
        } else {
            atmosPillTv.setTextColor(UiHelper.TEXT_SECONDARY);
            atmosPillTv.setBackground(UiHelper.borderedRectPx(
                    this, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 16));
            atmosPillTv.setElevation(0f);
        }
    }

    private void switchTab(int tab) {
        switchTabInternal(tab, true);
    }

    private void switchTabInternal(int tab, boolean recordHistory) {
        if (recordHistory && tab != activeTab) {
            tabHistory.remove(Integer.valueOf(activeTab));
            tabHistory.add(activeTab);
            if (tabHistory.size() > 20) tabHistory.remove(0);
        }
        activeTab = tab;
        openedFolder = null;
        openedMusicFolder = null;
        openedPlaylist = null;
        privateUnlocked = false;
        if (searchEt != null) {
            searchEt.setHint(tab == TAB_IPTV
                    ? "Search TV channels (Sony, Star Plus, Sony Max…)"
                    : "Search videos, music, or folders…");
        }
        refreshNavStyle();
        rebuildSubHeader();
        rebuildVisibleRows();
        if (tab == TAB_IPTV) {
            if (!hasAllPermissions()) {
                permissionBox.setVisibility(View.GONE);
                listView.setVisibility(View.VISIBLE);
            }
            if (!iptvAutoSyncedOnce && !iptvStore.getSourceUrls().isEmpty()
                    && iptvStore.getLastUpdatedMs() == 0L) {
                iptvAutoSyncedOnce = true;
                syncIptvChannelsAsync(true);
            }
        } else if (!hasAnyMediaPermission()) {
            permissionBox.setVisibility(View.VISIBLE);
            listView.setVisibility(View.GONE);
            emptyTv.setVisibility(View.GONE);
        }
    }

    private void refreshNavStyle() {
        for (int i = 0; i < 6; i++) {
            boolean sel = i == activeTab;
            navIcons[i].setSelectedTab(sel);
            navIcons[i].setScaleX(sel ? 1.12f : 1.0f);
            navIcons[i].setScaleY(sel ? 1.12f : 1.0f);
            navLabels[i].setTextColor(sel ? UiHelper.ACCENT : UiHelper.TEXT_SECONDARY);
            navLabels[i].setTypeface(null, sel ? Typeface.BOLD : Typeface.NORMAL);
            navTabs[i].setBackground(sel
                    ? UiHelper.makeGradientCard(this,
                    UiHelper.withAlpha(UiHelper.ACCENT, UiHelper.isLightTheme(this) ? 45 : 58),
                    UiHelper.withAlpha(UiHelper.PURPLE, UiHelper.isLightTheme(this) ? 35 : 44),
                    UiHelper.ACCENT, 1, 15)
                    : null);
            navTabs[i].setElevation(sel ? UiHelper.dp(this, 6) : 0f);
        }
    }

    private void reloadLibraryAsync(final boolean triggerScan) {
        bgExecutor.execute(new Runnable() {
            @Override
            public void run() {
                if (triggerScan) {
                    MediaRepository.scanCommonFolders(MainActivity.this, new Runnable() {
                        @Override public void run() { loadAndPost(); }
                    });
                } else {
                    loadAndPost();
                }
            }
        });
    }

    private void loadAndPost() {
        final MediaRepository.LibraryData loaded = MediaRepository.loadLibrary(
                MainActivity.this, settings.isShowShortClips());
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                hasLoadedLibrary = true;
                library = loaded;
                subtitleTv.setText(library.allVideos.size() + " videos • "
                        + library.allMusic.size() + " music • "
                        + library.folders.size() + " folders");
                if (openedFolder != null) {
                    FolderItem matched = null;
                    for (FolderItem f : library.folders) {
                        if (f.key.equals(openedFolder.key)) { matched = f; break; }
                    }
                    openedFolder = matched;
                }
                if (openedMusicFolder != null) {
                    FolderItem matched = null;
                    for (FolderItem f : library.musicFolders) {
                        if (f.key.equals(openedMusicFolder.key)) { matched = f; break; }
                    }
                    openedMusicFolder = matched;
                }
                if (openedPlaylist != null) {
                    PlaylistStore.Playlist matched = null;
                    for (PlaylistStore.Playlist p : buildAllPlaylistCards()) {
                        if (p.id.equals(openedPlaylist.id)) { matched = p; break; }
                    }
                    openedPlaylist = matched;
                }
                rebuildSubHeader();
                rebuildVisibleRows();
            }
        });
    }

    private void rebuildSubHeader() {
        subHeaderBox.removeAllViews();

        if (activeTab == TAB_RECENT) {
            LinearLayout chips = new LinearLayout(this);
            chips.setOrientation(LinearLayout.HORIZONTAL);
            String[] fLabels = {"All Recent", "Downloads", "7 Days", "Today"};
            for (int i = 0; i < 4; i++) {
                final int idx = i;
                TextView p = UiHelper.makePill(this, fLabels[i], recentFilter == idx);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (i > 0) lp.leftMargin = UiHelper.dp(this, 6);
                p.setLayoutParams(lp);
                p.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        recentFilter = idx;
                        rebuildSubHeader();
                        rebuildVisibleRows();
                    }
                });
                chips.addView(p);
            }
            subHeaderBox.addView(chips);
            String title = recentFilter == RECENT_DOWNLOADS ? "Downloaded Videos"
                    : (recentFilter == RECENT_7D ? "Last 7 Days"
                    : (recentFilter == RECENT_TODAY ? "Added Today" : "Recent Videos"));
            addPlayAllStrip(title, getFilteredRecentVideos());

        } else if (activeTab == TAB_FOLDERS) {
            if (openedFolder != null) {
                addFolderBreadcrumb("← Folders", openedFolder, getFilteredFolderVideos(), new Runnable() {
                    @Override public void run() {
                        openedFolder = null;
                        rebuildSubHeader();
                        rebuildVisibleRows();
                    }
                });
            } else {
                addProHeroCard("📁",
                        "Video Folders • " + library.folders.size(),
                        library.allVideos.size() + " videos organized by device folders",
                        UiHelper.withAlpha(UiHelper.ACCENT, UiHelper.isLightTheme(this) ? 35 : 46),
                        UiHelper.withAlpha(UiHelper.PURPLE, UiHelper.isLightTheme(this) ? 28 : 34),
                        UiHelper.ACCENT,
                        null, null, null, null);
                LinearLayout chips = new LinearLayout(this);
                chips.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                cLp.topMargin = UiHelper.dp(this, 8);
                chips.setLayoutParams(cLp);
                String[] sLabels = {"Latest", "Name A–Z", "Most Videos"};
                for (int i = 0; i < 3; i++) {
                    final int idx = i;
                    TextView p = UiHelper.makePill(this, sLabels[i], folderSort == idx);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    if (i > 0) lp.leftMargin = UiHelper.dp(this, 6);
                    p.setLayoutParams(lp);
                    p.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            folderSort = idx;
                            rebuildSubHeader();
                            rebuildVisibleRows();
                        }
                    });
                    chips.addView(p);
                }
                subHeaderBox.addView(chips);
            }

        } else if (activeTab == TAB_MUSIC) {
            if (openedMusicFolder != null) {
                addFolderBreadcrumb("← Music Folders", openedMusicFolder, getFilteredMusicFolderItems(), new Runnable() {
                    @Override public void run() {
                        openedMusicFolder = null;
                        rebuildSubHeader();
                        rebuildVisibleRows();
                    }
                });
            } else {
                addProHeroCard("🎧",
                        "Audio Studio • 7.1 Atmos",
                        library.allMusic.size() + " tracks • Multi-Device Wi-Fi / BT Sync",
                        UiHelper.withAlpha(UiHelper.PURPLE, UiHelper.isLightTheme(this) ? 36 : 52),
                        UiHelper.withAlpha(UiHelper.ACCENT, UiHelper.isLightTheme(this) ? 30 : 42),
                        UiHelper.PURPLE,
                        "📡 Sync", new Runnable() {
                            @Override public void run() {
                                PartyShareDialogHelper.showDialog(MainActivity.this, library.allMusic);
                            }
                        },
                        "🔀 Shuffle", new Runnable() {
                            @Override public void run() {
                                List<VideoItem> list = getFilteredMusicItems();
                                if (list.isEmpty()) {
                                    Toast.makeText(MainActivity.this, "No music tracks in view", Toast.LENGTH_SHORT).show();
                                    return;
                                }
                                List<VideoItem> shuf = new ArrayList<>(list);
                                Collections.shuffle(shuf);
                                openPlayer(shuf, 0);
                            }
                        });
                HorizontalScrollView chipScroll = new HorizontalScrollView(this);
                chipScroll.setHorizontalScrollBarEnabled(false);
                LinearLayout.LayoutParams csLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                csLp.topMargin = UiHelper.dp(this, 8);
                chipScroll.setLayoutParams(csLp);
                LinearLayout chips = new LinearLayout(this);
                chips.setOrientation(LinearLayout.HORIZONTAL);
                String[] mLabels = {"All Songs", "Artists", "Albums", "Recent", "Downloads", "Folders"};
                for (int i = 0; i < mLabels.length; i++) {
                    final int idx = i;
                    TextView p = UiHelper.makePill(this, mLabels[i], musicFilter == idx);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    if (i > 0) lp.leftMargin = UiHelper.dp(this, 6);
                    p.setLayoutParams(lp);
                    p.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            musicFilter = idx;
                            rebuildSubHeader();
                            rebuildVisibleRows();
                        }
                    });
                    chips.addView(p);
                }
                chipScroll.addView(chips);
                subHeaderBox.addView(chipScroll);
                if (musicFilter != MUSIC_FOLDERS) {
                    String title;
                    if (musicFilter == MUSIC_DOWNLOADS) title = "Downloaded Music";
                    else if (musicFilter == MUSIC_RECENT) title = "Recent Music";
                    else if (musicFilter == MUSIC_ARTISTS) title = "By Artist";
                    else if (musicFilter == MUSIC_ALBUMS) title = "By Album";
                    else title = "All Music";
                    addPlayAllStrip(title, getFilteredMusicItems());
                }
            }

        } else if (activeTab == TAB_PLAYLISTS) {
            if (openedPlaylist != null) {
                final boolean isPrivate = PlaylistStore.ID_PRIVATE.equals(openedPlaylist.id);
                final boolean isFavourite = PlaylistStore.ID_FAVOURITE.equals(openedPlaylist.id);
                LinearLayout bar = new LinearLayout(this);
                bar.setOrientation(LinearLayout.HORIZONTAL);
                bar.setGravity(Gravity.CENTER_VERTICAL);

                TextView back = UiHelper.makePill(this, "← Playlists", false);
                back.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        openedPlaylist = null;
                        privateUnlocked = false;
                        rebuildSubHeader();
                        rebuildVisibleRows();
                    }
                });
                bar.addView(back);

                TextView pname = new TextView(this);
                pname.setText(isPrivate ? "🔒 Private" : (isFavourite ? "★ Favourite" : openedPlaylist.name));
                pname.setTextColor(UiHelper.TEXT_PRIMARY);
                pname.setTextSize(15);
                pname.setTypeface(null, Typeface.BOLD);
                pname.setSingleLine(true);
                LinearLayout.LayoutParams pnLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                pnLp.leftMargin = UiHelper.dp(this, 8);
                pname.setLayoutParams(pnLp);
                bar.addView(pname);

                TextView addBtn = UiHelper.makePill(this, isPrivate ? "+ Add Videos" : "+ Add", false);
                addBtn.setVisibility(openedPlaylist.isSmart ? View.GONE : View.VISIBLE);
                addBtn.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (isPrivate) showAddVideosToPrivateDialog();
                        else showAddMediaToPlaylistDialog(openedPlaylist);
                    }
                });
                bar.addView(addBtn);

                TextView playBtn = UiHelper.makePill(this, "▶ Play", true);
                LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                pbLp.leftMargin = UiHelper.dp(this, 6);
                playBtn.setLayoutParams(pbLp);
                playBtn.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { openPlayer(getPlaylistMedia(openedPlaylist), 0); }
                });
                bar.addView(playBtn);
                subHeaderBox.addView(bar);

                if (isFavourite) {
                    int[] counts = countFavouriteSplit(openedPlaylist);
                    LinearLayout favRow = new LinearLayout(this);
                    favRow.setOrientation(LinearLayout.HORIZONTAL);
                    LinearLayout.LayoutParams frLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    frLp.topMargin = UiHelper.dp(this, 8);
                    favRow.setLayoutParams(frLp);

                    TextView vidTab = UiHelper.makePill(this, "🎬 Videos (" + counts[0] + ")",
                            favFilter == FAV_FILTER_VIDEO);
                    LinearLayout.LayoutParams vl = new LinearLayout.LayoutParams(
                            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    vl.rightMargin = UiHelper.dp(this, 6);
                    vidTab.setLayoutParams(vl);
                    vidTab.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            favFilter = FAV_FILTER_VIDEO;
                            rebuildSubHeader();
                            rebuildVisibleRows();
                        }
                    });
                    favRow.addView(vidTab);

                    TextView musTab = UiHelper.makePill(this, "♫ Music (" + counts[1] + ")",
                            favFilter == FAV_FILTER_MUSIC);
                    musTab.setLayoutParams(new LinearLayout.LayoutParams(
                            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    musTab.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            favFilter = FAV_FILTER_MUSIC;
                            rebuildSubHeader();
                            rebuildVisibleRows();
                        }
                    });
                    favRow.addView(musTab);
                    subHeaderBox.addView(favRow);
                }

                if (isPrivate) {
                    LinearLayout privActions = new LinearLayout(this);
                    privActions.setOrientation(LinearLayout.HORIZONTAL);
                    LinearLayout.LayoutParams paLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    paLp.topMargin = UiHelper.dp(this, 8);
                    privActions.setLayoutParams(paLp);

                    TextView lockBtn = UiHelper.makePill(this, "🔒 Lock Now", false);
                    LinearLayout.LayoutParams lbLp = new LinearLayout.LayoutParams(
                            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    lbLp.rightMargin = UiHelper.dp(this, 6);
                    lockBtn.setLayoutParams(lbLp);
                    lockBtn.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) { lockPrivateVault(); }
                    });
                    privActions.addView(lockBtn);

                    TextView pinBtn = UiHelper.makePill(this, "🔑 Change 4-Digit PIN", false);
                    pinBtn.setLayoutParams(new LinearLayout.LayoutParams(
                            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    pinBtn.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            showSetPinDialog(true, null);
                        }
                    });
                    privActions.addView(pinBtn);
                    subHeaderBox.addView(privActions);
                }
            } else {
                addProHeroCard("★",
                        "Collections & Vault",
                        playlistStore.getAll().size() + " playlists • 4-Digit PIN Private Vault",
                        UiHelper.withAlpha(UiHelper.AMBER, UiHelper.isLightTheme(this) ? 35 : 46),
                        UiHelper.withAlpha(UiHelper.PURPLE, UiHelper.isLightTheme(this) ? 30 : 40),
                        UiHelper.AMBER,
                        "+ New Playlist", new Runnable() {
                            @Override public void run() { showCreatePlaylistDialog(null); }
                        },
                        null, null);
            }

        } else if (activeTab == TAB_IPTV) {
            if (!"All".equalsIgnoreCase(iptvCategoryFilter) && !iptvFavOnly) {
                LinearLayout navRow = new LinearLayout(this);
                navRow.setOrientation(LinearLayout.HORIZONTAL);
                navRow.setGravity(Gravity.CENTER_VERTICAL);
                TextView backCat = UiHelper.makePill(this, "← All Categories", false);
                backCat.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        iptvCategoryFilter = "All";
                        rebuildSubHeader();
                        rebuildVisibleRows();
                    }
                });
                navRow.addView(backCat);

                TextView catTitle = new TextView(this);
                catTitle.setText("ALL_CHANNELS".equals(iptvCategoryFilter)
                        ? ("📺 All Channels (" + iptvStore.getTotalChannelCount() + ")")
                        : (categoryEmoji(iptvCategoryFilter) + " " + iptvCategoryFilter));
                catTitle.setTextColor(UiHelper.TEXT_PRIMARY);
                catTitle.setTextSize(15);
                catTitle.setTypeface(null, Typeface.BOLD);
                LinearLayout.LayoutParams ctLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                ctLp.leftMargin = UiHelper.dp(this, 10);
                catTitle.setLayoutParams(ctLp);
                navRow.addView(catTitle);
                subHeaderBox.addView(navRow);
            } else {
                HorizontalScrollView catScroll = new HorizontalScrollView(this);
                catScroll.setHorizontalScrollBarEnabled(false);
                LinearLayout chips = new LinearLayout(this);
                chips.setOrientation(LinearLayout.HORIZONTAL);

                int favCount = iptvStore.getFavouriteUrls().size();
                List<String> cats = new ArrayList<>();
                cats.add("All");
                cats.add("ALL_CHANNELS");
                cats.add("★ Favourites");
                for (IptvStore.CategorySummary cs : iptvStore.getCategorySummaries()) {
                    if (!cats.contains(cs.name)) cats.add(cs.name);
                }
                for (int i = 0; i < cats.size(); i++) {
                    final String cName = cats.get(i);
                    final boolean isFavChip = "★ Favourites".equals(cName);
                    final boolean isAllChChip = "ALL_CHANNELS".equals(cName);
                    boolean selected = isFavChip ? iptvFavOnly : (!iptvFavOnly && cName.equalsIgnoreCase(iptvCategoryFilter));
                    String lbl = isFavChip
                            ? ("★ Favourites (" + favCount + ")")
                            : (isAllChChip ? ("📺 All Channels (" + iptvStore.getTotalChannelCount() + ")")
                            : ("All".equals(cName) ? "📂 Categories" : categoryEmoji(cName) + " " + cName));
                    TextView p = UiHelper.makePill(this, lbl, selected);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    if (i > 0) lp.leftMargin = UiHelper.dp(this, 6);
                    p.setLayoutParams(lp);
                    p.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            if (isFavChip) {
                                iptvFavOnly = true;
                            } else {
                                iptvFavOnly = false;
                                iptvCategoryFilter = cName;
                            }
                            rebuildSubHeader();
                            rebuildVisibleRows();
                        }
                    });
                    chips.addView(p);
                }
                catScroll.addView(chips);
                subHeaderBox.addView(catScroll);
            }

            LinearLayout bar = new LinearLayout(this);
            bar.setOrientation(LinearLayout.HORIZONTAL);
            bar.setGravity(Gravity.CENTER_VERTICAL);
            bar.setBackground(UiHelper.makeGradientCard(
                    this,
                    UiHelper.withAlpha(Color.parseColor("#DC2626"), UiHelper.isLightTheme(this) ? 24 : 38),
                    UiHelper.withAlpha(UiHelper.ACCENT, UiHelper.isLightTheme(this) ? 24 : 34),
                    UiHelper.blendColor(UiHelper.BORDER_SUBTLE, Color.parseColor("#EF4444"), 0.35f),
                    1, 13));
            bar.setElevation(UiHelper.dp(this, 3));
            bar.setPadding(UiHelper.dp(this, 10), UiHelper.dp(this, 8),
                    UiHelper.dp(this, 10), UiHelper.dp(this, 8));
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bLp.topMargin = UiHelper.dp(this, 8);
            bar.setLayoutParams(bLp);

            boolean workOnly = iptvStore.isWorkingOnlyFilter();
            TextView workChip = UiHelper.makePill(this, workOnly ? "✓ Working" : "All Streams", workOnly);
            workChip.setTextSize(10.5f);
            workChip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    iptvStore.setWorkingOnlyFilter(!iptvStore.isWorkingOnlyFilter());
                    rebuildSubHeader();
                    rebuildVisibleRows();
                }
            });
            bar.addView(workChip);

            TextView infoTv = new TextView(this);
            int total = iptvStore.getTotalChannelCount();
            boolean hasSrc = !iptvStore.getSourceUrls().isEmpty();
            infoTv.setText(hasSrc
                    ? "  ● " + total + " Live"
                    : "  No URL");
            infoTv.setTextColor(UiHelper.TEXT_PRIMARY);
            infoTv.setTextSize(11);
            infoTv.setTypeface(null, Typeface.BOLD);
            infoTv.setSingleLine(true);
            infoTv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            bar.addView(infoTv);

            TextView verifyBtn = UiHelper.makePill(this, "⚡ Verify", false);
            verifyBtn.setTextSize(10.5f);
            verifyBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { verifyIptvChannelsAsync(); }
            });
            bar.addView(verifyBtn);

            TextView syncBtn = UiHelper.makePill(this, "🔄 Sync", true);
            syncBtn.setTextSize(10.5f);
            LinearLayout.LayoutParams syLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            syLp.leftMargin = UiHelper.dp(this, 5);
            syncBtn.setLayoutParams(syLp);
            syncBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { syncIptvChannelsAsync(false); }
            });
            bar.addView(syncBtn);

            TextView srcBtn = UiHelper.makePill(this, "⚙", false);
            srcBtn.setTextSize(10.5f);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sLp.leftMargin = UiHelper.dp(this, 5);
            srcBtn.setLayoutParams(sLp);
            srcBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { showQuickIptvUrlDialog(); }
            });
            bar.addView(srcBtn);
            subHeaderBox.addView(bar);

        } else if (activeTab == TAB_ALL) {
            LinearLayout chips = new LinearLayout(this);
            chips.setOrientation(LinearLayout.HORIZONTAL);
            String[] sLabels = {"Newest", "Name", "Size", "Duration"};
            for (int i = 0; i < 4; i++) {
                final int idx = i;
                TextView p = UiHelper.makePill(this, sLabels[i], allSort == idx);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (i > 0) lp.leftMargin = UiHelper.dp(this, 6);
                p.setLayoutParams(lp);
                p.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        allSort = idx;
                        rebuildSubHeader();
                        rebuildVisibleRows();
                    }
                });
                chips.addView(p);
            }
            subHeaderBox.addView(chips);
            addPlayAllStrip("All Videos", getFilteredAllVideos());
        }
    }

    private void addFolderBreadcrumb(String backLabel, FolderItem folder, final List<VideoItem> items, final Runnable onBack) {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);

        TextView back = UiHelper.makePill(this, backLabel, false);
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { onBack.run(); }
        });
        bar.addView(back);

        TextView fname = new TextView(this);
        fname.setText(folder.name + " (" + folder.videos.size() + ")");
        fname.setTextColor(UiHelper.TEXT_PRIMARY);
        fname.setTextSize(15);
        fname.setTypeface(null, Typeface.BOLD);
        fname.setSingleLine(true);
        LinearLayout.LayoutParams fnLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        fnLp.leftMargin = UiHelper.dp(this, 10);
        fname.setLayoutParams(fnLp);
        bar.addView(fname);

        TextView playBtn = UiHelper.makePill(this, "▶ Play All", true);
        playBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openPlayer(items, 0); }
        });
        bar.addView(playBtn);
        subHeaderBox.addView(bar);
    }

    private void addProHeroCard(String icon, String title, String subtitle,
                                int startTint, int endTint, int accentTint,
                                String cta1Label, final Runnable cta1Action,
                                String cta2Label, final Runnable cta2Action) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(UiHelper.makeGradientCard(
                this,
                UiHelper.blendColor(UiHelper.BG_CARD, startTint, 0.45f),
                UiHelper.blendColor(UiHelper.BG_ELEVATED, endTint, 0.45f),
                UiHelper.blendColor(UiHelper.BORDER_SUBTLE, accentTint, 0.45f),
                1, 15));
        card.setElevation(UiHelper.dp(this, 4));
        card.setPadding(UiHelper.dp(this, 10), UiHelper.dp(this, 9),
                UiHelper.dp(this, 10), UiHelper.dp(this, 9));

        TextView iconTv = new TextView(this);
        iconTv.setText(icon);
        iconTv.setTextSize(18);
        iconTv.setGravity(Gravity.CENTER);
        iconTv.setBackground(UiHelper.makeGradientPill(
                this,
                UiHelper.withAlpha(accentTint, UiHelper.isLightTheme(this) ? 45 : 65),
                UiHelper.withAlpha(UiHelper.PURPLE, UiHelper.isLightTheme(this) ? 30 : 48),
                UiHelper.withAlpha(accentTint, 120), 12));
        iconTv.setLayoutParams(new LinearLayout.LayoutParams(
                UiHelper.dp(this, 38), UiHelper.dp(this, 38)));
        card.addView(iconTv);

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tcLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tcLp.leftMargin = UiHelper.dp(this, 10);
        tcLp.rightMargin = UiHelper.dp(this, 6);
        textCol.setLayoutParams(tcLp);

        TextView titleTv = new TextView(this);
        titleTv.setText(title);
        titleTv.setTextColor(UiHelper.TEXT_PRIMARY);
        titleTv.setTextSize(13.5f);
        titleTv.setTypeface(null, Typeface.BOLD);
        titleTv.setSingleLine(true);
        textCol.addView(titleTv);

        TextView subTv = new TextView(this);
        subTv.setText(subtitle);
        subTv.setTextColor(UiHelper.TEXT_SECONDARY);
        subTv.setTextSize(10.5f);
        subTv.setSingleLine(true);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(subTv);
        card.addView(textCol);

        if (cta1Label != null && cta1Action != null) {
            TextView b1 = UiHelper.makePill(this, cta1Label, true);
            b1.setTextSize(10.5f);
            b1.setPadding(UiHelper.dp(this, 9), UiHelper.dp(this, 5), UiHelper.dp(this, 9), UiHelper.dp(this, 5));
            b1.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { cta1Action.run(); }
            });
            card.addView(b1);
        }
        if (cta2Label != null && cta2Action != null) {
            TextView b2 = UiHelper.makePill(this, cta2Label, false);
            b2.setTextSize(10.5f);
            b2.setPadding(UiHelper.dp(this, 9), UiHelper.dp(this, 5), UiHelper.dp(this, 9), UiHelper.dp(this, 5));
            LinearLayout.LayoutParams b2Lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            b2Lp.leftMargin = UiHelper.dp(this, 5);
            b2.setLayoutParams(b2Lp);
            b2.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { cta2Action.run(); }
            });
            card.addView(b2);
        }
        subHeaderBox.addView(card);
    }

    private void addPlayAllStrip(String label, final List<VideoItem> list) {
        LinearLayout strip = new LinearLayout(this);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        strip.setBackground(UiHelper.borderedRectPx(
                this, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 13));
        strip.setElevation(UiHelper.dp(this, 2));
        strip.setPadding(UiHelper.dp(this, 10), UiHelper.dp(this, 6),
                UiHelper.dp(this, 8), UiHelper.dp(this, 6));
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.topMargin = UiHelper.dp(this, 8);
        strip.setLayoutParams(sLp);

        TextView countTv = new TextView(this);
        countTv.setText(label + " • " + list.size() + " items");
        countTv.setTextColor(UiHelper.TEXT_PRIMARY);
        countTv.setTextSize(12);
        countTv.setTypeface(null, Typeface.BOLD);
        countTv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        strip.addView(countTv);

        if (!list.isEmpty()) {
            TextView shufBtn = UiHelper.makePill(this, "🔀", false);
            shufBtn.setTextSize(11);
            shufBtn.setPadding(UiHelper.dp(this, 9), UiHelper.dp(this, 4), UiHelper.dp(this, 9), UiHelper.dp(this, 4));
            LinearLayout.LayoutParams shLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            shLp.rightMargin = UiHelper.dp(this, 6);
            shufBtn.setLayoutParams(shLp);
            shufBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    List<VideoItem> copy = new ArrayList<>(list);
                    Collections.shuffle(copy);
                    openPlayer(copy, 0);
                }
            });
            strip.addView(shufBtn);

            TextView playAll = UiHelper.makePill(this, "▶ Play All", true);
            playAll.setTextSize(11);
            playAll.setPadding(UiHelper.dp(this, 10), UiHelper.dp(this, 4), UiHelper.dp(this, 10), UiHelper.dp(this, 4));
            playAll.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { openPlayer(list, 0); }
            });
            strip.addView(playAll);
        }
        subHeaderBox.addView(strip);
    }

    private List<VideoItem> getFilteredRecentVideos() {
        List<VideoItem> source = (recentFilter == RECENT_DOWNLOADS)
                ? library.recentDownloads : library.recentVideos;
        long nowSec = System.currentTimeMillis() / 1000L;
        List<VideoItem> out = new ArrayList<>();
        for (VideoItem v : source) {
            long t = Math.max(v.dateAddedSec, v.dateModifiedSec);
            if (recentFilter == RECENT_7D && (nowSec - t) > 7L * 86400L) continue;
            if (recentFilter == RECENT_TODAY && (nowSec - t) > 86400L) continue;
            if (matchesSearch(v)) out.add(v);
        }
        return out;
    }

    private List<VideoItem> getFilteredFolderVideos() {
        if (openedFolder == null) return Collections.emptyList();
        List<VideoItem> out = new ArrayList<>();
        for (VideoItem v : openedFolder.videos) {
            if (matchesSearch(v)) out.add(v);
        }
        return out;
    }

    private List<VideoItem> getFilteredMusicItems() {
        List<VideoItem> source = (musicFilter == MUSIC_DOWNLOADS) ? library.musicDownloads
                : (musicFilter == MUSIC_RECENT ? library.recentMusic : library.allMusic);
        List<VideoItem> out = new ArrayList<>();
        for (VideoItem m : source) {
            if (matchesSearch(m)) out.add(m);
        }
        if (musicFilter == MUSIC_ALL) {
            Collections.sort(out, new Comparator<VideoItem>() {
                @Override public int compare(VideoItem a, VideoItem b) {
                    return a.title.compareToIgnoreCase(b.title);
                }
            });
        } else if (musicFilter == MUSIC_ARTISTS) {
            Collections.sort(out, new Comparator<VideoItem>() {
                @Override public int compare(VideoItem a, VideoItem b) {
                    String aa = a.artist != null ? a.artist : "";
                    String ba = b.artist != null ? b.artist : "";
                    int c = aa.compareToIgnoreCase(ba);
                    return c != 0 ? c : a.title.compareToIgnoreCase(b.title);
                }
            });
        } else if (musicFilter == MUSIC_ALBUMS) {
            Collections.sort(out, new Comparator<VideoItem>() {
                @Override public int compare(VideoItem a, VideoItem b) {
                    String aa = a.album != null ? a.album : "";
                    String ba = b.album != null ? b.album : "";
                    int c = aa.compareToIgnoreCase(ba);
                    return c != 0 ? c : a.title.compareToIgnoreCase(b.title);
                }
            });
        }
        return out;
    }

    private List<VideoItem> getFilteredMusicFolderItems() {
        if (openedMusicFolder == null) return Collections.emptyList();
        List<VideoItem> out = new ArrayList<>();
        for (VideoItem m : openedMusicFolder.videos) {
            if (matchesSearch(m)) out.add(m);
        }
        return out;
    }

    private List<VideoItem> getSmartMovies() {
        List<VideoItem> out = new ArrayList<>();
        long minDurMs = 20L * 60L * 1000L;
        for (VideoItem v : library.recentVideos) {
            if (v.durationMs >= minDurMs && matchesSearch(v)) out.add(v);
        }
        return out;
    }

    private List<VideoItem> getSmartShorts() {
        List<VideoItem> out = new ArrayList<>();
        long maxDurMs = 2L * 60L * 1000L;
        for (VideoItem v : library.recentVideos) {
            if (v.durationMs > 0L && v.durationMs <= maxDurMs && matchesSearch(v)) out.add(v);
        }
        return out;
    }

    private List<PlaylistStore.Playlist> buildAllPlaylistCards() {
        List<PlaylistStore.Playlist> stored = playlistStore.getAll();
        List<PlaylistStore.Playlist> ordered = new ArrayList<>();

        PlaylistStore.Playlist fav = null;
        List<PlaylistStore.Playlist> others = new ArrayList<>();
        for (PlaylistStore.Playlist p : stored) {
            if (PlaylistStore.ID_FAVOURITE.equals(p.id)) {
                int[] counts = countFavouriteSplit(p);
                p.subtitle = counts[0] + " videos • " + counts[1] + " music";
                fav = p;
            } else {
                others.add(p);
            }
        }
        if (fav != null) ordered.add(fav);

        PlaylistStore.Playlist movie = new PlaylistStore.Playlist();
        movie.id = PlaylistStore.ID_MOVIE;
        movie.name = "Movie";
        movie.subtitle = "Videos 20+ min";
        movie.isSmart = true;
        ordered.add(movie);

        PlaylistStore.Playlist shorts = new PlaylistStore.Playlist();
        shorts.id = PlaylistStore.ID_SHORT;
        shorts.name = "Short";
        shorts.subtitle = "Videos up to 2 min";
        shorts.isSmart = true;
        ordered.add(shorts);

        PlaylistStore.Playlist priv = new PlaylistStore.Playlist();
        priv.id = PlaylistStore.ID_PRIVATE;
        priv.name = "Private";
        priv.subtitle = privateUnlocked
                ? "Unlocked • Hidden from phone"
                : (privateVault.hasPin() ? "4-Digit PIN Locked" : "Set 4-Digit PIN to Hide Videos");
        priv.isSmart = false;
        ordered.add(priv);

        ordered.addAll(others);
        return ordered;
    }

    private VideoItem resolvePlaylistMediaItem(String uri) {
        if (uri == null || uri.isEmpty()) return null;
        VideoItem v = library.byUri.get(uri);
        if (v != null) return v;
        for (VideoItem item : library.allVideos) {
            if (uri.equals(item.uriString) || uri.equals(item.path)) return item;
        }
        for (VideoItem item : library.allMusic) {
            if (uri.equals(item.uriString) || uri.equals(item.path)) return item;
        }
        // Fallback when item is a <5s short clip hidden by !showShortClips or opened externally
        android.net.Uri u = android.net.Uri.parse(uri);
        String name = u.getLastPathSegment();
        if (name == null || name.isEmpty()) name = "Saved Media";
        boolean isAud = MediaRepository.isKnownAudioExtension(uri)
                || uri.contains("/audio/");
        VideoItem fallback = new VideoItem();
        fallback.uriString = uri;
        fallback.displayName = name;
        fallback.title = name;
        fallback.isAudio = isAud;
        fallback.artist = isAud ? "Music" : "";
        fallback.folderName = "Saved";
        fallback.mimeType = isAud ? "audio/*" : "video/*";
        return fallback;
    }

    private int[] countFavouriteSplit(PlaylistStore.Playlist fav) {
        int vids = 0;
        int mus = 0;
        if (fav != null) {
            for (String uri : fav.videoUris) {
                VideoItem v = resolvePlaylistMediaItem(uri);
                if (v != null) {
                    if (v.isAudio) mus++;
                    else vids++;
                }
            }
        }
        return new int[]{vids, mus};
    }

    private List<VideoItem> getPlaylistMedia(PlaylistStore.Playlist p) {
        List<VideoItem> out = new ArrayList<>();
        if (p == null) return out;
        if (PlaylistStore.ID_MOVIE.equals(p.id)) return getSmartMovies();
        if (PlaylistStore.ID_SHORT.equals(p.id)) return getSmartShorts();
        if (PlaylistStore.ID_PRIVATE.equals(p.id)) {
            if (!privateUnlocked) return out;
            for (VideoItem v : privateVault.getVaultItems()) {
                if (matchesSearch(v)) out.add(v);
            }
            return out;
        }
        boolean splitFav = PlaylistStore.ID_FAVOURITE.equals(p.id)
                && openedPlaylist != null
                && PlaylistStore.ID_FAVOURITE.equals(openedPlaylist.id);
        boolean wantMusic = (favFilter == FAV_FILTER_MUSIC);
        for (String uri : p.videoUris) {
            VideoItem v = resolvePlaylistMediaItem(uri);
            if (v != null && (!splitFav || v.isAudio == wantMusic) && matchesSearch(v)) out.add(v);
        }
        return out;
    }

    private List<VideoItem> getFilteredAllVideos() {
        List<VideoItem> out = new ArrayList<>();
        for (VideoItem v : library.allVideos) {
            if (matchesSearch(v)) out.add(v);
        }
        Collections.sort(out, new Comparator<VideoItem>() {
            @Override
            public int compare(VideoItem a, VideoItem b) {
                if (allSort == VIDEO_SORT_NAME) return a.title.compareToIgnoreCase(b.title);
                if (allSort == VIDEO_SORT_SIZE) return Long.compare(b.sizeBytes, a.sizeBytes);
                if (allSort == VIDEO_SORT_DURATION) return Long.compare(b.durationMs, a.durationMs);
                long ta = Math.max(a.dateAddedSec, a.dateModifiedSec);
                long tb = Math.max(b.dateAddedSec, b.dateModifiedSec);
                return Long.compare(tb, ta);
            }
        });
        return out;
    }

    private boolean matchesSearch(VideoItem v) {
        if (searchQuery.isEmpty()) return true;
        String t = v.title != null ? v.title.toLowerCase() : "";
        String d = v.displayName != null ? v.displayName.toLowerCase() : "";
        String f = v.folderName != null ? v.folderName.toLowerCase() : "";
        String a = v.artist != null ? v.artist.toLowerCase() : "";
        return t.contains(searchQuery) || d.contains(searchQuery)
                || f.contains(searchQuery) || a.contains(searchQuery);
    }

    private void rebuildVisibleRows() {
        displayRows.clear();

        if (activeTab == TAB_RECENT) {
            displayRows.addAll(getFilteredRecentVideos());
            emptyTv.setText(recentFilter == RECENT_DOWNLOADS
                    ? "No downloaded videos found yet" : "No recent videos found");

        } else if (activeTab == TAB_FOLDERS) {
            if (openedFolder != null) {
                displayRows.addAll(getFilteredFolderVideos());
                emptyTv.setText("No videos in this folder");
            } else {
                List<FolderItem> folders = new ArrayList<>();
                for (FolderItem f : library.folders) {
                    if (searchQuery.isEmpty() || f.name.toLowerCase().contains(searchQuery)
                            || (f.path != null && f.path.toLowerCase().contains(searchQuery))) {
                        folders.add(f);
                    }
                }
                Collections.sort(folders, new Comparator<FolderItem>() {
                    @Override public int compare(FolderItem a, FolderItem b) {
                        if (folderSort == FOLDER_SORT_NAME) return a.name.compareToIgnoreCase(b.name);
                        if (folderSort == FOLDER_SORT_COUNT) return Integer.compare(b.videos.size(), a.videos.size());
                        return Long.compare(b.latestDateSec, a.latestDateSec);
                    }
                });
                displayRows.addAll(folders);
                emptyTv.setText("No video folders found on phone");
            }

        } else if (activeTab == TAB_MUSIC) {
            if (openedMusicFolder != null) {
                displayRows.addAll(getFilteredMusicFolderItems());
                emptyTv.setText("No songs in this folder");
            } else if (musicFilter == MUSIC_FOLDERS) {
                for (FolderItem f : library.musicFolders) {
                    if (searchQuery.isEmpty() || f.name.toLowerCase().contains(searchQuery)
                            || (f.path != null && f.path.toLowerCase().contains(searchQuery))) {
                        displayRows.add(f);
                    }
                }
                emptyTv.setText("No music folders found");
            } else {
                displayRows.addAll(getFilteredMusicItems());
                emptyTv.setText("No music/audio files found on phone");
            }

        } else if (activeTab == TAB_PLAYLISTS) {
            if (openedPlaylist != null) {
                displayRows.addAll(getPlaylistMedia(openedPlaylist));
                if (PlaylistStore.ID_PRIVATE.equals(openedPlaylist.id)) {
                    emptyTv.setText("Private vault is empty. Tap + Add Videos or use ⋮ -> Move to Private on any video.");
                } else if (PlaylistStore.ID_FAVOURITE.equals(openedPlaylist.id)) {
                    emptyTv.setText(favFilter == FAV_FILTER_MUSIC
                            ? "No favourite music yet. Tap ☆ in Music Player or ⋮ -> ★ Add to Favourite on any song."
                            : "No favourite videos yet. Tap ⋮ -> ★ Add to Favourite on any video.");
                } else {
                    emptyTv.setText(openedPlaylist.isSmart
                            ? "No matching videos found for " + openedPlaylist.name
                            : "Playlist is empty. Tap + Add to add videos or songs.");
                }
            } else {
                for (PlaylistStore.Playlist p : buildAllPlaylistCards()) {
                    if (searchQuery.isEmpty() || p.name.toLowerCase().contains(searchQuery)) {
                        displayRows.add(p);
                    }
                }
                emptyTv.setText("No playlists yet. Tap + New Playlist.");
            }

        } else if (activeTab == TAB_IPTV) {
            if ("All".equalsIgnoreCase(iptvCategoryFilter) && !iptvFavOnly && searchQuery.isEmpty()) {
                // Always pin ALL ★ Favourite channels right at the TOP above Categories!
                displayRows.addAll(iptvStore.getChannelsOrdered("All", "", true));
                // Category-wise folders right underneath Favourites
                displayRows.addAll(iptvStore.getCategorySummaries());
            } else {
                displayRows.addAll(iptvStore.getChannelsOrdered(iptvCategoryFilter, searchQuery, iptvFavOnly));
            }
            if (iptvStore.getSourceUrls().isEmpty() && iptvStore.getTotalChannelCount() == 0) {
                emptyTv.setText("IPTV URL cleared. Add your Indian/Custom M3U URL in Settings or tap ⚙ above.");
            } else {
                emptyTv.setText(iptvFavOnly
                        ? "No favourite IPTV channels yet. Tap ☆ on any channel to pin it at the top."
                        : "No matching IPTV channels found. Tap 🔄 Sync to load channels.");
            }

        } else if (activeTab == TAB_ALL) {
            displayRows.addAll(getFilteredAllVideos());
            emptyTv.setText("No videos found");
        }

        cachedMediaList.clear();
        for (Object o : displayRows) {
            if (o instanceof VideoItem) cachedMediaList.add((VideoItem) o);
        }
        listAdapter.notifyDataSetChanged();
        if (hasAnyMediaPermission() || activeTab == TAB_IPTV) {
            emptyTv.setVisibility(displayRows.isEmpty() ? View.VISIBLE : View.GONE);
        }
    }

    private void openPlayer(List<VideoItem> queue, int startIndex) {
        if (queue == null || queue.isEmpty()) {
            Toast.makeText(this, "No media to play", Toast.LENGTH_SHORT).show();
            return;
        }
        ArrayList<String> uris = new ArrayList<>();
        ArrayList<String> titles = new ArrayList<>();
        ArrayList<String> artists = new ArrayList<>();
        boolean[] audioFlags = new boolean[queue.size()];
        long[] albumIds = new long[queue.size()];
        for (int i = 0; i < queue.size(); i++) {
            VideoItem v = queue.get(i);
            uris.add(v.uriString);
            titles.add(v.title);
            artists.add(v.artist != null ? v.artist : v.folderName);
            audioFlags[i] = v.isAudio;
            albumIds[i] = v.albumId;
        }
        QueueTransfer.set(uris, titles, artists, audioFlags, albumIds, startIndex);
        Intent intent = new Intent(this, PlayerActivity.class);
        intent.putExtra(PlayerActivity.EXTRA_START_INDEX, startIndex);
        intent.putExtra("use_queue_transfer", true);
        startActivity(intent);
    }

    private boolean isInFavourite(String uri) {
        if (uri == null) return false;
        for (PlaylistStore.Playlist p : playlistStore.getAll()) {
            if (PlaylistStore.ID_FAVOURITE.equals(p.id)) {
                return p.videoUris.contains(uri);
            }
        }
        return false;
    }

    private void showMediaMenu(final VideoItem item, final List<VideoItem> contextQueue, final int idx) {
        final boolean inPrivate = activeTab == TAB_PLAYLISTS
                && openedPlaylist != null
                && PlaylistStore.ID_PRIVATE.equals(openedPlaylist.id);
        final boolean isFav = isInFavourite(item.uriString);
        List<String> opts = new ArrayList<>();
        opts.add(item.isAudio ? "Play Song" : "Play Video");
        if (inPrivate) {
            opts.add("🔓 Restore to Phone");
            opts.add("File Info");
            opts.add("🗑 Delete Permanently");
        } else {
            opts.add(isFav ? "★ Remove from Favourite" : "★ Add to Favourite");
            opts.add("Add to Playlist");
            if (!item.isAudio) {
                opts.add("🔒 Move to Private");
            }
            if (activeTab == TAB_PLAYLISTS && openedPlaylist != null && !openedPlaylist.isSmart) {
                opts.add("Remove from Playlist");
            }
            opts.add("File Info");
            opts.add("📤 Share");
            if (settings.isAllowMediaDelete()) {
                opts.add("Delete from Device");
            }
        }

        final String[] arr = opts.toArray(new String[0]);
        new AlertDialog.Builder(this)
                .setTitle(item.title)
                .setItems(arr, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String choice = arr[which];
                        if ("Play Video".equals(choice) || "Play Song".equals(choice)) {
                            openPlayer(contextQueue, idx);
                        } else if ("🔓 Restore to Phone".equals(choice)) {
                            confirmRestoreFromPrivate(item);
                        } else if ("🗑 Delete Permanently".equals(choice)) {
                            confirmDeleteVaultItem(item);
                        } else if ("🔒 Move to Private".equals(choice)) {
                            confirmAndMoveSingleToPrivate(item);
                        } else if ("★ Add to Favourite".equals(choice)) {
                            playlistStore.addVideoToPlaylist(PlaylistStore.ID_FAVOURITE, item.uriString);
                            Toast.makeText(MainActivity.this, "Added to Favourite ★", Toast.LENGTH_SHORT).show();
                            if (activeTab == TAB_PLAYLISTS) reloadPlaylistState();
                        } else if ("★ Remove from Favourite".equals(choice)) {
                            playlistStore.removeVideoFromPlaylist(PlaylistStore.ID_FAVOURITE, item.uriString);
                            Toast.makeText(MainActivity.this, "Removed from Favourite", Toast.LENGTH_SHORT).show();
                            if (activeTab == TAB_PLAYLISTS) reloadPlaylistState();
                        } else if ("Add to Playlist".equals(choice)) {
                            showPickPlaylistDialog(item);
                        } else if ("Remove from Playlist".equals(choice) && openedPlaylist != null) {
                            playlistStore.removeVideoFromPlaylist(openedPlaylist.id, item.uriString);
                            reloadPlaylistState();
                        } else if ("File Info".equals(choice)) {
                            showMediaInfoDialog(item);
                        } else if ("📤 Share".equals(choice)) {
                            shareMediaItem(item);
                        } else if ("Delete from Device".equals(choice)) {
                            confirmAndDeleteSingleMedia(item);
                        }
                    }
                })
                .show();
    }

    private void confirmAndDeleteSingleMedia(final VideoItem item) {
        new AlertDialog.Builder(this)
                .setTitle("Delete " + (item.isAudio ? "Music" : "Video"))
                .setMessage("Delete \"" + item.title + "\" permanently from device?")
                .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        pendingDeleteItem = item;
                        MediaRepository.requestDeleteMedia(
                                MainActivity.this,
                                Collections.singletonList(item),
                                REQ_DELETE_MEDIA,
                                new MediaRepository.DeleteCallback() {
                                    @Override
                                    public void onComplete(int deletedCount) {
                                        pendingDeleteItem = null;
                                        if (deletedCount > 0) {
                                            Toast.makeText(MainActivity.this, "Deleted", Toast.LENGTH_SHORT).show();
                                            reloadLibraryAsync(false);
                                        } else {
                                            Toast.makeText(MainActivity.this, "Could not delete file", Toast.LENGTH_SHORT).show();
                                        }
                                    }
                                });
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_DELETE_MEDIA) {
            if (resultCode == RESULT_OK) {
                if (pendingDeleteItem != null) {
                    MediaRepository.purgeItemsFromPlaylists(this, Collections.singletonList(pendingDeleteItem));
                }
                Toast.makeText(this, "Deleted from device", Toast.LENGTH_SHORT).show();
                reloadLibraryAsync(false);
            }
            pendingDeleteItem = null;
        } else if (requestCode == REQ_HIDE_TO_PRIVATE) {
            if (resultCode == RESULT_OK && !pendingPrivateVaultCopies.isEmpty()) {
                privateVault.commitVaultItems(pendingPrivateVaultCopies);
                MediaRepository.purgeItemsFromPlaylists(this, pendingPrivateSrcs);
                int moved = pendingPrivateVaultCopies.size();
                Toast.makeText(this,
                        "Moved " + moved + (moved == 1 ? " video" : " videos") + " to 🔒 Private",
                        Toast.LENGTH_LONG).show();
                pendingPrivateSrcs.clear();
                pendingPrivateVaultCopies.clear();
                reloadLibraryAsync(false);
            } else {
                privateVault.discardUncommitted(pendingPrivateVaultCopies);
                pendingPrivateSrcs.clear();
                pendingPrivateVaultCopies.clear();
                Toast.makeText(this, "Cancelled — video kept visible on phone", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void reloadPlaylistState() {
        if (openedPlaylist != null && !openedPlaylist.isSmart
                && !PlaylistStore.ID_PRIVATE.equals(openedPlaylist.id)) {
            for (PlaylistStore.Playlist p : playlistStore.getAll()) {
                if (p.id.equals(openedPlaylist.id)) { openedPlaylist = p; break; }
            }
        }
        rebuildSubHeader();
        rebuildVisibleRows();
    }

    private void showPickPlaylistDialog(final VideoItem item) {
        final List<PlaylistStore.Playlist> pls = playlistStore.getAll();
        String[] names = new String[pls.size() + 1];
        for (int i = 0; i < pls.size(); i++) {
            names[i] = pls.get(i).name + " (" + pls.get(i).videoUris.size() + ")";
        }
        names[pls.size()] = "+ Create New Playlist";

        new AlertDialog.Builder(this)
                .setTitle("Add to Playlist")
                .setItems(names, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == pls.size()) {
                            showCreatePlaylistDialog(item);
                        } else {
                            PlaylistStore.Playlist chosen = pls.get(which);
                            boolean added = playlistStore.addVideoToPlaylist(chosen.id, item.uriString);
                            Toast.makeText(MainActivity.this,
                                    added ? "Added to " + chosen.name : "Already in " + chosen.name,
                                    Toast.LENGTH_SHORT).show();
                            if (activeTab == TAB_PLAYLISTS) reloadPlaylistState();
                        }
                    }
                })
                .show();
    }

    private void showCreatePlaylistDialog(final VideoItem autoAddItem) {
        final EditText et = new EditText(this);
        et.setHint("Playlist name");
        et.setSingleLine(true);
        int pad = UiHelper.dp(this, 16);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setPadding(pad, pad / 2, pad, 0);
        wrap.addView(et, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        new AlertDialog.Builder(this)
                .setTitle("New Playlist")
                .setView(wrap)
                .setPositiveButton("Create", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String name = et.getText().toString().trim();
                        if (name.isEmpty()) return;
                        PlaylistStore.Playlist created = playlistStore.createPlaylist(name);
                        if (autoAddItem != null) {
                            playlistStore.addVideoToPlaylist(created.id, autoAddItem.uriString);
                            Toast.makeText(MainActivity.this,
                                    "Added to " + created.name, Toast.LENGTH_SHORT).show();
                        }
                        if (activeTab == TAB_PLAYLISTS) {
                            rebuildSubHeader();
                            rebuildVisibleRows();
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showPlaylistMenu(final PlaylistStore.Playlist playlist) {
        if (PlaylistStore.ID_PRIVATE.equals(playlist.id)) {
            final List<String> privOpts = new ArrayList<>();
            if (privateUnlocked) {
                privOpts.add("Open Private Vault");
                privOpts.add("Play All");
                privOpts.add("Change 4-Digit PIN");
                privOpts.add("Lock Private Vault");
            } else {
                privOpts.add(privateVault.hasPin() ? "🔓 Unlock with 4-Digit PIN" : "🔑 Set 4-Digit PIN & Open");
            }
            final String[] pArr = privOpts.toArray(new String[0]);
            new AlertDialog.Builder(this)
                    .setTitle("🔒 Private")
                    .setItems(pArr, new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            String ch = pArr[which];
                            if ("Play All".equals(ch)) {
                                openPlayer(getPlaylistMedia(playlist), 0);
                            } else if ("Change 4-Digit PIN".equals(ch)) {
                                showSetPinDialog(true, null);
                            } else if ("Lock Private Vault".equals(ch)) {
                                lockPrivateVault();
                            } else {
                                openPlaylistWithPinCheck(playlist);
                            }
                        }
                    })
                    .show();
            return;
        }
        final List<String> optList = new ArrayList<>();
        optList.add("Play All");
        if (!playlist.isSmart) {
            optList.add("Rename");
            if (!PlaylistStore.ID_FAVOURITE.equals(playlist.id)) {
                optList.add("Delete");
            }
        }
        final String[] opts = optList.toArray(new String[0]);
        new AlertDialog.Builder(this)
                .setTitle(playlist.name)
                .setItems(opts, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String ch = opts[which];
                        if ("Play All".equals(ch)) openPlayer(getPlaylistMedia(playlist), 0);
                        else if ("Rename".equals(ch)) showRenamePlaylistDialog(playlist);
                        else if ("Delete".equals(ch)) {
                            playlistStore.deletePlaylist(playlist.id);
                            rebuildVisibleRows();
                        }
                    }
                })
                .show();
    }

    private void showRenamePlaylistDialog(final PlaylistStore.Playlist playlist) {
        final EditText et = new EditText(this);
        et.setText(playlist.name);
        et.setSingleLine(true);
        int pad = UiHelper.dp(this, 16);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setPadding(pad, pad / 2, pad, 0);
        wrap.addView(et, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        new AlertDialog.Builder(this)
                .setTitle("Rename Playlist")
                .setView(wrap)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String name = et.getText().toString().trim();
                        if (!name.isEmpty()) {
                            playlistStore.renamePlaylist(playlist.id, name);
                            reloadPlaylistState();
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showAddMediaToPlaylistDialog(final PlaylistStore.Playlist playlist) {
        final List<VideoItem> all = new ArrayList<>();
        all.addAll(library.recentVideos);
        all.addAll(library.recentMusic);
        if (all.isEmpty()) {
            Toast.makeText(this, "No videos or music found on phone", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[all.size()];
        final boolean[] checked = new boolean[all.size()];
        for (int i = 0; i < all.size(); i++) {
            VideoItem v = all.get(i);
            labels[i] = (v.isAudio ? "♫ " : "🎬 ") + v.title + " (" + v.folderName + ")";
            checked[i] = playlist.videoUris.contains(v.uriString);
        }
        new AlertDialog.Builder(this)
                .setTitle("Add Media to " + playlist.name)
                .setMultiChoiceItems(labels, checked, new DialogInterface.OnMultiChoiceClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which, boolean isChecked) {
                        checked[which] = isChecked;
                    }
                })
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        for (int i = 0; i < all.size(); i++) {
                            String uri = all.get(i).uriString;
                            if (checked[i]) playlistStore.addVideoToPlaylist(playlist.id, uri);
                            else playlistStore.removeVideoFromPlaylist(playlist.id, uri);
                        }
                        reloadPlaylistState();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showMediaInfoDialog(VideoItem v) {
        String info = "Title: " + v.displayName
                + (v.isAudio ? "\nArtist: " + v.artist + "\nAlbum: " + v.album : "")
                + "\nFolder: " + v.folderName
                + "\nPath: " + v.path
                + "\nDuration: " + VideoItem.formatDuration(v.durationMs)
                + "\nSize: " + VideoItem.formatSize(v.sizeBytes)
                + (v.isAudio ? "" : "\nResolution: " + v.width + " × " + v.height)
                + "\nAdded: " + MediaRepository.formatRelativeTime(Math.max(v.dateAddedSec, v.dateModifiedSec));
        new AlertDialog.Builder(this)
                .setTitle("Media Info")
                .setMessage(info)
                .setPositiveButton("Close", null)
                .show();
    }

    private class LibraryAdapter extends BaseAdapter {
        @Override public int getCount() { return displayRows.size(); }
        @Override public Object getItem(int position) { return displayRows.get(position); }
        @Override public long getItemId(int position) { return position; }
        @Override public int getViewTypeCount() { return 5; }

        @Override
        public int getItemViewType(int position) {
            Object obj = displayRows.get(position);
            if (obj instanceof FolderItem) return 1;
            if (obj instanceof PlaylistStore.Playlist) return 2;
            if (obj instanceof IptvStore.Channel) return 3;
            if (obj instanceof IptvStore.CategorySummary) return 4;
            return 0;
        }

        @Override
        public View getView(final int position, View convertView, ViewGroup parent) {
            Object item = displayRows.get(position);
            if (item instanceof FolderItem) return bindFolderRow((FolderItem) item, convertView);
            if (item instanceof PlaylistStore.Playlist) return bindPlaylistRow((PlaylistStore.Playlist) item, convertView);
            if (item instanceof IptvStore.Channel) return bindIptvRow((IptvStore.Channel) item, position, convertView);
            if (item instanceof IptvStore.CategorySummary) return bindIptvCategoryRow((IptvStore.CategorySummary) item, convertView);
            return bindMediaRow((VideoItem) item, position, convertView);
        }

        private class MediaHolder {
            LinearLayout wrapper;
            LinearLayout card;
            FrameLayout thumbBox;
            TextView noteTv;
            ImageView iv;
            TextView durBadge;
            FrameLayout resumeTrack;
            View resumeFill;
            TextView titleTv;
            TextView resBadge;
            TextView dlBadge;
            TextView resumeBadge;
            TextView metaTv;
            TextView menuBtn;
            VideoItem boundItem;
            int boundPos;
            boolean wasAudio = false;
        }

        private View bindMediaRow(VideoItem v, int position, View convertView) {
            final MediaHolder h;
            if (convertView == null || !(convertView.getTag() instanceof MediaHolder)) {
                h = new MediaHolder();
                h.card = new LinearLayout(MainActivity.this);
                h.card.setOrientation(LinearLayout.HORIZONTAL);
                h.card.setGravity(Gravity.CENTER_VERTICAL);
                h.card.setBackground(UiHelper.borderedRectPx(
                        MainActivity.this, UiHelper.BG_CARD, UiHelper.BORDER_SUBTLE, 1, 14));
                h.card.setElevation(UiHelper.dp(MainActivity.this, 3));
                int pad = UiHelper.dp(MainActivity.this, 10);
                h.card.setPadding(pad, pad, pad, pad);

                h.wrapper = new LinearLayout(MainActivity.this);
                h.wrapper.setOrientation(LinearLayout.VERTICAL);
                h.wrapper.setPadding(0, UiHelper.dp(MainActivity.this, 4), 0, UiHelper.dp(MainActivity.this, 4));
                h.wrapper.addView(h.card);

                h.thumbBox = new FrameLayout(MainActivity.this);
                h.thumbBox.setBackground(UiHelper.makeGradientCard(
                        MainActivity.this,
                        UiHelper.blendColor(UiHelper.BG_ELEVATED, UiHelper.ACCENT, 0.14f),
                        UiHelper.BG_ELEVATED,
                        UiHelper.withAlpha(UiHelper.ACCENT, 70),
                        1, 10));
                h.thumbBox.setClipToOutline(true);

                h.noteTv = new TextView(MainActivity.this);
                h.noteTv.setText("♫");
                h.noteTv.setTextSize(26);
                h.noteTv.setTextColor(UiHelper.ACCENT);
                h.noteTv.setGravity(Gravity.CENTER);
                h.thumbBox.addView(h.noteTv);

                h.iv = new ImageView(MainActivity.this);
                h.iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                h.iv.setLayoutParams(new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                h.thumbBox.addView(h.iv);

                h.durBadge = UiHelper.makeBadge(
                        MainActivity.this, "0:00", Color.argb(200, 0, 0, 0), Color.WHITE);
                FrameLayout.LayoutParams dbLp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.BOTTOM | Gravity.END);
                dbLp.setMargins(0, 0, UiHelper.dp(MainActivity.this, 4), UiHelper.dp(MainActivity.this, 6));
                h.durBadge.setLayoutParams(dbLp);
                h.thumbBox.addView(h.durBadge);

                h.resumeTrack = new FrameLayout(MainActivity.this);
                h.resumeTrack.setBackgroundColor(Color.argb(140, 0, 0, 0));
                h.resumeTrack.setLayoutParams(new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, UiHelper.dp(MainActivity.this, 3), Gravity.BOTTOM));
                h.resumeFill = new View(MainActivity.this);
                h.resumeFill.setBackgroundColor(UiHelper.ACCENT);
                h.resumeTrack.addView(h.resumeFill);
                h.thumbBox.addView(h.resumeTrack);
                h.card.addView(h.thumbBox);

                LinearLayout infoCol = new LinearLayout(MainActivity.this);
                infoCol.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                icLp.leftMargin = UiHelper.dp(MainActivity.this, 10);
                infoCol.setLayoutParams(icLp);

                h.titleTv = new TextView(MainActivity.this);
                h.titleTv.setTextColor(UiHelper.TEXT_PRIMARY);
                h.titleTv.setTextSize(14);
                h.titleTv.setTypeface(null, Typeface.BOLD);
                h.titleTv.setMaxLines(2);
                infoCol.addView(h.titleTv);

                LinearLayout badges = new LinearLayout(MainActivity.this);
                badges.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                bLp.topMargin = UiHelper.dp(MainActivity.this, 5);
                badges.setLayoutParams(bLp);

                h.resBadge = UiHelper.makeBadge(MainActivity.this, "", UiHelper.ACCENT_DIM, UiHelper.ACCENT);
                badges.addView(h.resBadge);

                h.dlBadge = UiHelper.makeBadge(MainActivity.this, "Downloaded",
                        Color.parseColor("#133A2E"), UiHelper.GREEN);
                LinearLayout.LayoutParams dlLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                dlLp.leftMargin = UiHelper.dp(MainActivity.this, 5);
                h.dlBadge.setLayoutParams(dlLp);
                badges.addView(h.dlBadge);

                h.resumeBadge = UiHelper.makeBadge(MainActivity.this, "Resume",
                        Color.parseColor("#3B2A12"), UiHelper.AMBER);
                LinearLayout.LayoutParams rsLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rsLp.leftMargin = UiHelper.dp(MainActivity.this, 5);
                h.resumeBadge.setLayoutParams(rsLp);
                badges.addView(h.resumeBadge);
                infoCol.addView(badges);

                h.metaTv = new TextView(MainActivity.this);
                h.metaTv.setTextColor(UiHelper.TEXT_SECONDARY);
                h.metaTv.setTextSize(11);
                h.metaTv.setSingleLine(true);
                LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                mLp.topMargin = UiHelper.dp(MainActivity.this, 4);
                h.metaTv.setLayoutParams(mLp);
                infoCol.addView(h.metaTv);
                h.card.addView(infoCol);

                h.menuBtn = new TextView(MainActivity.this);
                h.menuBtn.setText("⋮");
                h.menuBtn.setTextColor(UiHelper.TEXT_SECONDARY);
                h.menuBtn.setTextSize(20);
                h.menuBtn.setGravity(Gravity.CENTER);
                h.menuBtn.setPadding(UiHelper.dp(MainActivity.this, 10), UiHelper.dp(MainActivity.this, 8),
                        UiHelper.dp(MainActivity.this, 6), UiHelper.dp(MainActivity.this, 8));
                h.menuBtn.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View view) {
                        if (h.boundItem != null) showMediaMenu(h.boundItem, cachedMediaList, h.boundPos);
                    }
                });
                h.card.addView(h.menuBtn);

                h.card.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View view) {
                        openPlayer(cachedMediaList, h.boundPos);
                    }
                });
                h.card.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override public boolean onLongClick(View view) {
                        if (h.boundItem != null) showMediaMenu(h.boundItem, cachedMediaList, h.boundPos);
                        return true;
                    }
                });

                h.wasAudio = !v.isAudio; // force initial size set
                h.wrapper.setTag(h);
            } else {
                h = (MediaHolder) convertView.getTag();
            }

            h.boundItem = v;
            h.boundPos = position;

            int thumbW = v.isAudio ? UiHelper.dp(MainActivity.this, 68) : UiHelper.dp(MainActivity.this, 114);
            int thumbH = v.isAudio ? UiHelper.dp(MainActivity.this, 68) : UiHelper.dp(MainActivity.this, 70);
            if (h.thumbBox.getLayoutParams() == null || h.wasAudio != v.isAudio) {
                h.thumbBox.setLayoutParams(new LinearLayout.LayoutParams(thumbW, thumbH));
                h.wasAudio = v.isAudio;
            }
            h.noteTv.setVisibility(v.isAudio ? View.VISIBLE : View.GONE);
            ThumbnailLoader.load(MainActivity.this, v, h.iv);

            h.durBadge.setText(VideoItem.formatDuration(v.durationMs));
            h.titleTv.setText(v.title);

            String res = v.getResolutionLabel();
            if (res.isEmpty()) {
                h.resBadge.setVisibility(View.GONE);
            } else {
                h.resBadge.setVisibility(View.VISIBLE);
                h.resBadge.setText(res);
            }
            h.dlBadge.setVisibility(v.isInDownloadFolder() ? View.VISIBLE : View.GONE);

            int savedMs = (!v.isAudio && v.durationMs > 0) ? settings.getSavedPosition(v.uriString) : 0;
            if (savedMs > 2000 && savedMs < v.durationMs - 3000) {
                h.resumeTrack.setVisibility(View.VISIBLE);
                float ratio = Math.max(0.05f, Math.min(1f, savedMs / (float) v.durationMs));
                h.resumeFill.setLayoutParams(new FrameLayout.LayoutParams(
                        Math.max(1, Math.round(thumbW * ratio)),
                        ViewGroup.LayoutParams.MATCH_PARENT));
                h.resumeBadge.setVisibility(View.VISIBLE);
                h.resumeBadge.setText("Resume " + VideoItem.formatDuration(savedMs));
            } else {
                h.resumeTrack.setVisibility(View.GONE);
                h.resumeBadge.setVisibility(View.GONE);
            }

            String rel = MediaRepository.formatRelativeTime(Math.max(v.dateAddedSec, v.dateModifiedSec));
            String prefix = v.isAudio ? (v.artist + " • " + v.folderName) : v.folderName;
            h.metaTv.setText(prefix + " • " + VideoItem.formatSize(v.sizeBytes)
                    + (rel.isEmpty() ? "" : " • " + rel));
            return h.wrapper;
        }

        private class FolderHolder {
            LinearLayout wrapper;
            TextView icon;
            TextView nameTv;
            TextView pathTv;
            TextView statsTv;
            FolderItem boundFolder;
        }

        private View bindFolderRow(FolderItem f, View convertView) {
            final FolderHolder h;
            if (convertView == null || !(convertView.getTag() instanceof FolderHolder)) {
                h = new FolderHolder();
                LinearLayout card = new LinearLayout(MainActivity.this);
                card.setOrientation(LinearLayout.HORIZONTAL);
                card.setGravity(Gravity.CENTER_VERTICAL);
                card.setBackground(UiHelper.borderedRectPx(
                        MainActivity.this, UiHelper.BG_CARD, UiHelper.BORDER_SUBTLE, 1, 14));
                card.setElevation(UiHelper.dp(MainActivity.this, 2));
                int pad = UiHelper.dp(MainActivity.this, 12);
                card.setPadding(pad, pad, pad, pad);

                h.wrapper = new LinearLayout(MainActivity.this);
                h.wrapper.setOrientation(LinearLayout.VERTICAL);
                h.wrapper.setPadding(0, UiHelper.dp(MainActivity.this, 4), 0, UiHelper.dp(MainActivity.this, 4));
                h.wrapper.addView(card);

                h.icon = new TextView(MainActivity.this);
                h.icon.setTextSize(22);
                h.icon.setGravity(Gravity.CENTER);
                h.icon.setBackground(UiHelper.makeGradientPill(
                        MainActivity.this,
                        UiHelper.withAlpha(UiHelper.ACCENT, 55),
                        UiHelper.withAlpha(UiHelper.PURPLE, 42),
                        UiHelper.withAlpha(UiHelper.ACCENT, 95), 12));
                h.icon.setLayoutParams(new LinearLayout.LayoutParams(
                        UiHelper.dp(MainActivity.this, 46), UiHelper.dp(MainActivity.this, 46)));
                card.addView(h.icon);

                LinearLayout col = new LinearLayout(MainActivity.this);
                col.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                cLp.leftMargin = UiHelper.dp(MainActivity.this, 12);
                col.setLayoutParams(cLp);

                h.nameTv = new TextView(MainActivity.this);
                h.nameTv.setTextColor(UiHelper.TEXT_PRIMARY);
                h.nameTv.setTextSize(15);
                h.nameTv.setTypeface(null, Typeface.BOLD);
                h.nameTv.setSingleLine(true);
                col.addView(h.nameTv);

                h.pathTv = new TextView(MainActivity.this);
                h.pathTv.setTextColor(UiHelper.TEXT_SECONDARY);
                h.pathTv.setTextSize(11);
                h.pathTv.setSingleLine(true);
                col.addView(h.pathTv);

                h.statsTv = new TextView(MainActivity.this);
                h.statsTv.setTextColor(UiHelper.ACCENT);
                h.statsTv.setTextSize(11);
                LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                stLp.topMargin = UiHelper.dp(MainActivity.this, 3);
                h.statsTv.setLayoutParams(stLp);
                col.addView(h.statsTv);
                card.addView(col);

                TextView arrow = new TextView(MainActivity.this);
                arrow.setText("›");
                arrow.setTextColor(UiHelper.TEXT_SECONDARY);
                arrow.setTextSize(22);
                arrow.setPadding(UiHelper.dp(MainActivity.this, 8), 0, UiHelper.dp(MainActivity.this, 4), 0);
                card.addView(arrow);

                card.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (h.boundFolder == null) return;
                        if (activeTab == TAB_MUSIC) openedMusicFolder = h.boundFolder;
                        else openedFolder = h.boundFolder;
                        rebuildSubHeader();
                        rebuildVisibleRows();
                    }
                });
                h.wrapper.setTag(h);
            } else {
                h = (FolderHolder) convertView.getTag();
            }

            h.boundFolder = f;
            boolean isMus = activeTab == TAB_MUSIC;
            h.icon.setText(isMus ? "🎵" : "📁");
            h.icon.setBackground(UiHelper.makeGradientPill(
                    MainActivity.this,
                    Color.parseColor(isMus ? "#EC4899" : "#F59E0B"),
                    Color.parseColor(isMus ? "#8B5CF6" : "#EA580C"),
                    UiHelper.withAlpha(Color.WHITE, 95), 12));
            h.nameTv.setText(f.name);
            h.pathTv.setText(f.path);
            h.statsTv.setText(f.videos.size() + (activeTab == TAB_MUSIC ? " songs • " : " videos • ")
                    + VideoItem.formatSize(f.totalSizeBytes)
                    + " • " + MediaRepository.formatRelativeTime(f.latestDateSec));
            return h.wrapper;
        }

        private class PlaylistHolder {
            LinearLayout wrapper;
            TextView icon;
            TextView nameTv;
            TextView countTv;
            PlaylistStore.Playlist boundPlaylist;
        }

        private View bindPlaylistRow(PlaylistStore.Playlist p, View convertView) {
            final PlaylistHolder h;
            if (convertView == null || !(convertView.getTag() instanceof PlaylistHolder)) {
                h = new PlaylistHolder();
                LinearLayout card = new LinearLayout(MainActivity.this);
                card.setOrientation(LinearLayout.HORIZONTAL);
                card.setGravity(Gravity.CENTER_VERTICAL);
                card.setBackground(UiHelper.borderedRectPx(
                        MainActivity.this, UiHelper.BG_CARD, UiHelper.BORDER_SUBTLE, 1, 14));
                card.setElevation(UiHelper.dp(MainActivity.this, 2));
                int pad = UiHelper.dp(MainActivity.this, 12);
                card.setPadding(pad, pad, pad, pad);

                h.wrapper = new LinearLayout(MainActivity.this);
                h.wrapper.setOrientation(LinearLayout.VERTICAL);
                h.wrapper.setPadding(0, UiHelper.dp(MainActivity.this, 4), 0, UiHelper.dp(MainActivity.this, 4));
                h.wrapper.addView(card);

                h.icon = new TextView(MainActivity.this);
                h.icon.setTextColor(UiHelper.PURPLE);
                h.icon.setTextSize(20);
                h.icon.setTypeface(null, Typeface.BOLD);
                h.icon.setGravity(Gravity.CENTER);
                h.icon.setBackground(UiHelper.roundRectPx(MainActivity.this, UiHelper.ACCENT_DIM, 10));
                h.icon.setLayoutParams(new LinearLayout.LayoutParams(
                        UiHelper.dp(MainActivity.this, 46), UiHelper.dp(MainActivity.this, 46)));
                card.addView(h.icon);

                LinearLayout col = new LinearLayout(MainActivity.this);
                col.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                cLp.leftMargin = UiHelper.dp(MainActivity.this, 12);
                col.setLayoutParams(cLp);

                h.nameTv = new TextView(MainActivity.this);
                h.nameTv.setTextColor(UiHelper.TEXT_PRIMARY);
                h.nameTv.setTextSize(15);
                h.nameTv.setTypeface(null, Typeface.BOLD);
                col.addView(h.nameTv);

                h.countTv = new TextView(MainActivity.this);
                h.countTv.setTextColor(UiHelper.TEXT_SECONDARY);
                h.countTv.setTextSize(12);
                col.addView(h.countTv);
                card.addView(col);

                TextView menuBtn = new TextView(MainActivity.this);
                menuBtn.setText("⋮");
                menuBtn.setTextColor(UiHelper.TEXT_SECONDARY);
                menuBtn.setTextSize(20);
                menuBtn.setPadding(UiHelper.dp(MainActivity.this, 10), UiHelper.dp(MainActivity.this, 6),
                        UiHelper.dp(MainActivity.this, 6), UiHelper.dp(MainActivity.this, 6));
                menuBtn.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (h.boundPlaylist != null) showPlaylistMenu(h.boundPlaylist);
                    }
                });
                card.addView(menuBtn);

                card.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (h.boundPlaylist == null) return;
                        openPlaylistWithPinCheck(h.boundPlaylist);
                    }
                });
                h.wrapper.setTag(h);
            } else {
                h = (PlaylistHolder) convertView.getTag();
            }

            h.boundPlaylist = p;
            String sym = "♫";
            int iconTint = UiHelper.ACCENT;
            if (PlaylistStore.ID_FAVOURITE.equals(p.id)) {
                sym = "★";
                iconTint = UiHelper.AMBER;
            } else if (PlaylistStore.ID_MOVIE.equals(p.id)) {
                sym = "🎬";
                iconTint = Color.parseColor("#0EA5E9");
            } else if (PlaylistStore.ID_SHORT.equals(p.id)) {
                sym = "⚡";
                iconTint = UiHelper.GREEN;
            } else if (PlaylistStore.ID_PRIVATE.equals(p.id)) {
                sym = privateUnlocked ? "🔓" : "🔒";
                iconTint = UiHelper.PURPLE;
            }
            h.icon.setText(sym);
            h.icon.setTextColor(Color.WHITE);
            h.icon.setBackground(UiHelper.makeGradientPill(
                    MainActivity.this,
                    UiHelper.withAlpha(iconTint, 185),
                    UiHelper.withAlpha(UiHelper.blendColor(iconTint, UiHelper.BG_DARK, 0.35f), 210),
                    UiHelper.withAlpha(Color.WHITE, 90), 12));
            h.nameTv.setText(p.name);
            if (PlaylistStore.ID_PRIVATE.equals(p.id)) {
                if (privateUnlocked) {
                    h.countTv.setText(getPlaylistMedia(p).size() + " private videos • Unlocked");
                } else {
                    h.countTv.setText(privateVault.hasPin()
                            ? "4-Digit PIN Protected • Tap to Unlock"
                            : "Tap to set 4-Digit PIN");
                }
            } else {
                String sub = (p.subtitle != null && !p.subtitle.isEmpty()) ? " • " + p.subtitle : "";
                h.countTv.setText(getPlaylistMedia(p).size() + " items" + sub);
            }
            return h.wrapper;
        }

        private class IptvHolder {
            LinearLayout wrapper;
            FrameLayout logoTile;
            TextView logoMono;
            ImageView logoIv;
            TextView nameTv;
            TextView favBadge;
            TextView liveBadge;
            TextView groupBadge;
            TextView starBtn;
            IptvStore.Channel boundChannel;
        }

        private View bindIptvRow(IptvStore.Channel ch, int pos, View convertView) {
            final IptvHolder h;
            if (convertView == null || !(convertView.getTag() instanceof IptvHolder)) {
                h = new IptvHolder();
                LinearLayout card = new LinearLayout(MainActivity.this);
                card.setOrientation(LinearLayout.HORIZONTAL);
                card.setGravity(Gravity.CENTER_VERTICAL);
                card.setBackground(UiHelper.borderedRectPx(
                        MainActivity.this, UiHelper.BG_CARD, UiHelper.BORDER_SUBTLE, 1, 14));
                card.setElevation(UiHelper.dp(MainActivity.this, 2));
                int pad = UiHelper.dp(MainActivity.this, 10);
                card.setPadding(pad, pad, pad, pad);

                h.wrapper = new LinearLayout(MainActivity.this);
                h.wrapper.setOrientation(LinearLayout.VERTICAL);
                h.wrapper.setPadding(0, UiHelper.dp(MainActivity.this, 4), 0, UiHelper.dp(MainActivity.this, 4));
                h.wrapper.addView(card);

                h.logoTile = new FrameLayout(MainActivity.this);
                h.logoTile.setBackground(UiHelper.roundRectPx(MainActivity.this, Color.parseColor("#F3F3F7"), 10));
                h.logoTile.setClipToOutline(true);
                h.logoTile.setElevation(UiHelper.dp(MainActivity.this, 1));
                h.logoTile.setLayoutParams(new LinearLayout.LayoutParams(
                        UiHelper.dp(MainActivity.this, 56), UiHelper.dp(MainActivity.this, 40)));

                h.logoMono = new TextView(MainActivity.this);
                h.logoMono.setTextSize(14);
                h.logoMono.setTypeface(null, Typeface.BOLD);
                h.logoMono.setGravity(Gravity.CENTER);
                h.logoTile.addView(h.logoMono, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

                h.logoIv = new ImageView(MainActivity.this);
                h.logoIv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                int lpPad = UiHelper.dp(MainActivity.this, 4);
                h.logoIv.setPadding(lpPad, lpPad, lpPad, lpPad);
                h.logoTile.addView(h.logoIv, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

                card.addView(h.logoTile);

                LinearLayout col = new LinearLayout(MainActivity.this);
                col.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                cLp.leftMargin = UiHelper.dp(MainActivity.this, 10);
                col.setLayoutParams(cLp);

                h.nameTv = new TextView(MainActivity.this);
                h.nameTv.setTextColor(UiHelper.TEXT_PRIMARY);
                h.nameTv.setTextSize(14.5f);
                h.nameTv.setTypeface(null, Typeface.BOLD);
                h.nameTv.setSingleLine(true);
                h.nameTv.setEllipsize(TextUtils.TruncateAt.END);
                col.addView(h.nameTv);

                LinearLayout badgeRow = new LinearLayout(MainActivity.this);
                badgeRow.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                brLp.topMargin = UiHelper.dp(MainActivity.this, 4);
                badgeRow.setLayoutParams(brLp);

                h.favBadge = UiHelper.makeBadge(MainActivity.this, "★ FAVOURITE",
                        Color.parseColor("#422006"), UiHelper.AMBER);
                LinearLayout.LayoutParams fbLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                fbLp.rightMargin = UiHelper.dp(MainActivity.this, 5);
                h.favBadge.setLayoutParams(fbLp);
                badgeRow.addView(h.favBadge);

                h.liveBadge = UiHelper.makeBadge(MainActivity.this, "● LIVE",
                        Color.parseColor("#450A0A"), Color.parseColor("#F87171"));
                LinearLayout.LayoutParams lbLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lbLp.rightMargin = UiHelper.dp(MainActivity.this, 5);
                h.liveBadge.setLayoutParams(lbLp);
                badgeRow.addView(h.liveBadge);

                h.groupBadge = UiHelper.makeBadge(MainActivity.this, "General",
                        UiHelper.ACCENT_DIM, UiHelper.ACCENT);
                badgeRow.addView(h.groupBadge);
                col.addView(badgeRow);
                card.addView(col);

                h.starBtn = new TextView(MainActivity.this);
                h.starBtn.setTextSize(22);
                h.starBtn.setGravity(Gravity.CENTER);
                h.starBtn.setPadding(UiHelper.dp(MainActivity.this, 10), UiHelper.dp(MainActivity.this, 6),
                        UiHelper.dp(MainActivity.this, 6), UiHelper.dp(MainActivity.this, 6));
                h.starBtn.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (h.boundChannel == null) return;
                        boolean added = iptvStore.toggleFavourite(h.boundChannel.url);
                        Toast.makeText(MainActivity.this,
                                added ? "★ Pinned to top of IPTV" : "Removed from IPTV Favourites",
                                Toast.LENGTH_SHORT).show();
                        rebuildSubHeader();
                        rebuildVisibleRows();
                    }
                });
                card.addView(h.starBtn);

                TextView menuBtn = new TextView(MainActivity.this);
                menuBtn.setText("⋮");
                menuBtn.setTextColor(UiHelper.TEXT_SECONDARY);
                menuBtn.setTextSize(19);
                menuBtn.setPadding(UiHelper.dp(MainActivity.this, 6), UiHelper.dp(MainActivity.this, 6),
                        UiHelper.dp(MainActivity.this, 4), UiHelper.dp(MainActivity.this, 6));
                menuBtn.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (h.boundChannel != null) showIptvChannelMenu(h.boundChannel);
                    }
                });
                card.addView(menuBtn);

                card.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (h.boundChannel != null) playIptvChannel(h.boundChannel);
                    }
                });
                h.wrapper.setTag(h);
            } else {
                h = (IptvHolder) convertView.getTag();
            }

            h.boundChannel = ch;
            IptvLogoLoader.loadLogo(MainActivity.this, ch.name, ch.logo, h.logoIv, h.logoMono);
            h.nameTv.setText(ch.name);
            h.favBadge.setVisibility(ch.isFavourite ? View.VISIBLE : View.GONE);
            if (ch.verifiedLive == 1) {
                h.liveBadge.setText("✓ LIVE");
                h.liveBadge.setBackground(UiHelper.roundRectPx(MainActivity.this, Color.parseColor("#064E3B"), 7));
                h.liveBadge.setTextColor(Color.parseColor("#34D399"));
            } else if (ch.verifiedLive == 0) {
                h.liveBadge.setText("OFFLINE");
                h.liveBadge.setBackground(UiHelper.roundRectPx(MainActivity.this, Color.parseColor("#334155"), 7));
                h.liveBadge.setTextColor(Color.parseColor("#94A3B8"));
            } else {
                h.liveBadge.setText("● LIVE");
                h.liveBadge.setBackground(UiHelper.roundRectPx(MainActivity.this, Color.parseColor("#450A0A"), 7));
                h.liveBadge.setTextColor(Color.parseColor("#F87171"));
            }
            h.groupBadge.setText(ch.group != null && !ch.group.isEmpty() ? ch.group : "Live TV");
            h.starBtn.setText(ch.isFavourite ? "★" : "☆");
            h.starBtn.setTextColor(ch.isFavourite ? UiHelper.AMBER : UiHelper.TEXT_SECONDARY);
            return h.wrapper;
        }

        private class IptvCategoryHolder {
            LinearLayout wrapper;
            TextView icon;
            TextView titleTv;
            TextView statsTv;
            IptvStore.CategorySummary boundCat;
        }

        private View bindIptvCategoryRow(IptvStore.CategorySummary cs, View convertView) {
            final IptvCategoryHolder h;
            if (convertView == null || !(convertView.getTag() instanceof IptvCategoryHolder)) {
                h = new IptvCategoryHolder();
                LinearLayout card = new LinearLayout(MainActivity.this);
                card.setOrientation(LinearLayout.HORIZONTAL);
                card.setGravity(Gravity.CENTER_VERTICAL);
                card.setBackground(UiHelper.borderedRectPx(
                        MainActivity.this, UiHelper.BG_ELEVATED, UiHelper.blendColor(UiHelper.BORDER_SUBTLE, UiHelper.ACCENT, 0.3f), 1, 15));
                card.setElevation(UiHelper.dp(MainActivity.this, 3));
                int pad = UiHelper.dp(MainActivity.this, 12);
                card.setPadding(pad, pad, pad, pad);

                h.wrapper = new LinearLayout(MainActivity.this);
                h.wrapper.setOrientation(LinearLayout.VERTICAL);
                h.wrapper.setPadding(0, UiHelper.dp(MainActivity.this, 4), 0, UiHelper.dp(MainActivity.this, 4));
                h.wrapper.addView(card);

                h.icon = new TextView(MainActivity.this);
                h.icon.setTextSize(21);
                h.icon.setGravity(Gravity.CENTER);
                h.icon.setBackground(UiHelper.roundRectPx(MainActivity.this, UiHelper.ACCENT_DIM, 10));
                h.icon.setLayoutParams(new LinearLayout.LayoutParams(
                        UiHelper.dp(MainActivity.this, 44), UiHelper.dp(MainActivity.this, 44)));
                card.addView(h.icon);

                LinearLayout col = new LinearLayout(MainActivity.this);
                col.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                cLp.leftMargin = UiHelper.dp(MainActivity.this, 12);
                col.setLayoutParams(cLp);

                h.titleTv = new TextView(MainActivity.this);
                h.titleTv.setTextColor(UiHelper.TEXT_PRIMARY);
                h.titleTv.setTextSize(15);
                h.titleTv.setTypeface(null, Typeface.BOLD);
                col.addView(h.titleTv);

                h.statsTv = new TextView(MainActivity.this);
                h.statsTv.setTextColor(UiHelper.ACCENT);
                h.statsTv.setTextSize(11.5f);
                col.addView(h.statsTv);
                card.addView(col);

                TextView arrow = new TextView(MainActivity.this);
                arrow.setText("›");
                arrow.setTextColor(UiHelper.TEXT_SECONDARY);
                arrow.setTextSize(22);
                arrow.setPadding(UiHelper.dp(MainActivity.this, 8), 0, UiHelper.dp(MainActivity.this, 4), 0);
                card.addView(arrow);

                card.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (h.boundCat == null) return;
                        iptvFavOnly = false;
                        iptvCategoryFilter = h.boundCat.name;
                        rebuildSubHeader();
                        rebuildVisibleRows();
                    }
                });
                h.wrapper.setTag(h);
            } else {
                h = (IptvCategoryHolder) convertView.getTag();
            }

            h.boundCat = cs;
            h.icon.setText(categoryEmoji(cs.name));
            int catTint = iptvCategoryTint(cs.name);
            h.icon.setBackground(UiHelper.makeGradientPill(
                    MainActivity.this,
                    UiHelper.withAlpha(catTint, 70),
                    UiHelper.withAlpha(UiHelper.PURPLE, 42),
                    UiHelper.withAlpha(catTint, 125), 12));
            h.titleTv.setText(cs.name);
            String extra = cs.workingCount > 0 ? (" • " + cs.workingCount + " verified live") : "";
            h.statsTv.setText(cs.count + " Indian TV channels" + extra);
            return h.wrapper;
        }
    }

    private int iptvCategoryTint(String name) {
        if (name == null) return UiHelper.ACCENT;
        String lo = name.toLowerCase();
        if (lo.contains("news")) return Color.parseColor("#EF4444");
        if (lo.contains("sport") || lo.contains("cricket")) return UiHelper.GREEN;
        if (lo.contains("movie") || lo.contains("cinema")) return UiHelper.PURPLE;
        if (lo.contains("music")) return Color.parseColor("#EC4899");
        if (lo.contains("bhojpuri") || lo.contains("devotion") || lo.contains("bhakti")) return UiHelper.AMBER;
        if (lo.contains("kids") || lo.contains("cartoon")) return Color.parseColor("#38BDF8");
        if (lo.contains("hindi") || lo.contains("entertainment")) return Color.parseColor("#06B6D4");
        return UiHelper.ACCENT;
    }

    private void openPlaylistWithPinCheck(final PlaylistStore.Playlist playlist) {
        if (!PlaylistStore.ID_PRIVATE.equals(playlist.id)) {
            PlaylistStore.Playlist fresh = playlist;
            for (PlaylistStore.Playlist item : playlistStore.getAll()) {
                if (item.id.equals(playlist.id)) { fresh = item; break; }
            }
            openedPlaylist = fresh;
            rebuildSubHeader();
            rebuildVisibleRows();
            return;
        }
        if (!privateVault.hasPin()) {
            showSetPinDialog(false, new Runnable() {
                @Override public void run() {
                    privateUnlocked = true;
                    openedPlaylist = playlist;
                    rebuildSubHeader();
                    rebuildVisibleRows();
                }
            });
        } else if (!privateUnlocked) {
            showEnterPinDialog(new Runnable() {
                @Override public void run() {
                    privateUnlocked = true;
                    openedPlaylist = playlist;
                    rebuildSubHeader();
                    rebuildVisibleRows();
                }
            });
        } else {
            openedPlaylist = playlist;
            rebuildSubHeader();
            rebuildVisibleRows();
        }
    }

    private void lockPrivateVault() {
        privateUnlocked = false;
        if (openedPlaylist != null && PlaylistStore.ID_PRIVATE.equals(openedPlaylist.id)) {
            openedPlaylist = null;
        }
        Toast.makeText(this, "🔒 Private Vault Locked", Toast.LENGTH_SHORT).show();
        rebuildSubHeader();
        rebuildVisibleRows();
    }

    private EditText makeFourDigitPinInput(String hint) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        et.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});
        et.setGravity(Gravity.CENTER);
        et.setTextSize(20);
        et.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        return et;
    }

    private void showSetPinDialog(final boolean changingExisting, final Runnable onReady) {
        if (changingExisting && privateVault.hasPin()) {
            showEnterPinDialog(new Runnable() {
                @Override public void run() {
                    showCreateNewPinDialog(true, onReady);
                }
            }, "Verify Current 4-Digit PIN");
        } else {
            showCreateNewPinDialog(false, onReady);
        }
    }

    private void showCreateNewPinDialog(final boolean isChange, final Runnable onReady) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = UiHelper.dp(this, 18);
        box.setPadding(pad, UiHelper.dp(this, 10), pad, UiHelper.dp(this, 6));

        TextView msg = new TextView(this);
        msg.setText(isChange
                ? "Enter a new 4-digit PIN (0–9) for your 🔒 Private vault."
                : "Create a 4-digit password to lock 🔒 Private. Videos moved here will be hidden from your phone.");
        msg.setTextSize(13);
        msg.setTextColor(UiHelper.TEXT_SECONDARY);
        box.addView(msg);

        final EditText pin1 = makeFourDigitPinInput("Enter 4-digit PIN");
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp1.topMargin = UiHelper.dp(this, 12);
        box.addView(pin1, lp1);

        final EditText pin2 = makeFourDigitPinInput("Confirm 4-digit PIN");
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp2.topMargin = UiHelper.dp(this, 8);
        box.addView(pin2, lp2);

        final TextView errTv = new TextView(this);
        errTv.setTextColor(Color.parseColor("#FF6B6B"));
        errTv.setTextSize(12);
        errTv.setVisibility(View.GONE);
        LinearLayout.LayoutParams eLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        eLp.topMargin = UiHelper.dp(this, 6);
        box.addView(errTv, eLp);

        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle(isChange ? "🔑 Change 4-Digit PIN" : "🔒 Set 4-Digit Private PIN")
                .setView(box)
                .setPositiveButton("Save PIN", null)
                .setNegativeButton("Cancel", null)
                .create();
        dlg.show();
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String p1 = pin1.getText().toString().trim();
                String p2 = pin2.getText().toString().trim();
                if (!PrivateVaultStore.isValidFourDigitPin(p1)) {
                    errTv.setText("PIN must be exactly 4 digits (0-9).");
                    errTv.setVisibility(View.VISIBLE);
                    return;
                }
                if (!p1.equals(p2)) {
                    errTv.setText("Both PIN entries do not match.");
                    errTv.setVisibility(View.VISIBLE);
                    return;
                }
                privateVault.setPin(p1);
                dlg.dismiss();
                Toast.makeText(MainActivity.this,
                        isChange ? "4-Digit PIN updated" : "4-Digit Private PIN set 🔒",
                        Toast.LENGTH_SHORT).show();
                if (onReady != null) onReady.run();
            }
        });
    }

    private void showEnterPinDialog(final Runnable onUnlocked) {
        showEnterPinDialog(onUnlocked, "🔒 Unlock Private Playlist");
    }

    private void showEnterPinDialog(final Runnable onUnlocked, String title) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = UiHelper.dp(this, 18);
        box.setPadding(pad, UiHelper.dp(this, 10), pad, UiHelper.dp(this, 6));

        TextView msg = new TextView(this);
        msg.setText("Enter your 4-digit password to continue.");
        msg.setTextSize(13);
        msg.setTextColor(UiHelper.TEXT_SECONDARY);
        box.addView(msg);

        final EditText pinEt = makeFourDigitPinInput("••••");
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = UiHelper.dp(this, 12);
        box.addView(pinEt, lp);

        final TextView errTv = new TextView(this);
        errTv.setTextColor(Color.parseColor("#FF6B6B"));
        errTv.setTextSize(12);
        errTv.setVisibility(View.GONE);
        LinearLayout.LayoutParams eLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        eLp.topMargin = UiHelper.dp(this, 6);
        box.addView(errTv, eLp);

        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(box)
                .setPositiveButton("Unlock", null)
                .setNegativeButton("Cancel", null)
                .create();
        dlg.show();
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String pin = pinEt.getText().toString().trim();
                if (!PrivateVaultStore.isValidFourDigitPin(pin)) {
                    errTv.setText("Enter a 4-digit PIN.");
                    errTv.setVisibility(View.VISIBLE);
                    return;
                }
                if (!privateVault.verifyPin(pin)) {
                    errTv.setText("Incorrect 4-digit PIN. Try again.");
                    errTv.setVisibility(View.VISIBLE);
                    pinEt.setText("");
                    return;
                }
                dlg.dismiss();
                if (onUnlocked != null) onUnlocked.run();
            }
        });
    }

    private void confirmAndMoveSingleToPrivate(final VideoItem item) {
        if (item == null || item.isAudio) return;
        if (!privateVault.hasPin()) {
            showSetPinDialog(false, new Runnable() {
                @Override public void run() { confirmAndMoveSingleToPrivate(item); }
            });
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("🔒 Move to Private")
                .setMessage("\"" + item.title + "\" will be moved into your PIN-locked 🔒 Private playlist and removed from Gallery, File Manager & public tabs.")
                .setPositiveButton("Move to Private", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        moveVideosToPrivate(Collections.singletonList(item));
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showAddVideosToPrivateDialog() {
        final List<VideoItem> all = new ArrayList<>(library.recentVideos);
        if (all.isEmpty()) {
            Toast.makeText(this, "No public videos found on phone", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[all.size()];
        final boolean[] checked = new boolean[all.size()];
        for (int i = 0; i < all.size(); i++) {
            VideoItem v = all.get(i);
            labels[i] = v.title + " (" + v.folderName + " • " + VideoItem.formatDuration(v.durationMs) + ")";
        }
        new AlertDialog.Builder(this)
                .setTitle("🔒 Move Videos to Private")
                .setMultiChoiceItems(labels, checked, new DialogInterface.OnMultiChoiceClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which, boolean isChecked) {
                        checked[which] = isChecked;
                    }
                })
                .setPositiveButton("Hide in Private", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        List<VideoItem> picked = new ArrayList<>();
                        for (int i = 0; i < all.size(); i++) {
                            if (checked[i]) picked.add(all.get(i));
                        }
                        if (!picked.isEmpty()) {
                            moveVideosToPrivate(picked);
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void moveVideosToPrivate(final List<VideoItem> sources) {
        if (sources == null || sources.isEmpty()) return;
        if (!privateVault.hasPin()) {
            showSetPinDialog(false, new Runnable() {
                @Override public void run() { moveVideosToPrivate(sources); }
            });
            return;
        }

        final AlertDialog waitDlg = new AlertDialog.Builder(this)
                .setTitle("🔒 Securing Video...")
                .setMessage("Moving into PIN-locked Private Vault...")
                .setCancelable(false)
                .create();
        waitDlg.show();

        bgExecutor.execute(new Runnable() {
            @Override
            public void run() {
                final List<VideoItem> copiedSrcs = new ArrayList<>();
                final List<VideoItem> vaultCopies = new ArrayList<>();
                for (VideoItem src : sources) {
                    VideoItem vc = privateVault.prepareVaultCopy(src);
                    if (vc != null) {
                        copiedSrcs.add(src);
                        vaultCopies.add(vc);
                    }
                }
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (waitDlg.isShowing()) waitDlg.dismiss();
                        if (vaultCopies.isEmpty()) {
                            Toast.makeText(MainActivity.this,
                                    "Could not copy video to Private Vault", Toast.LENGTH_LONG).show();
                            return;
                        }
                        pendingPrivateSrcs.clear();
                        pendingPrivateSrcs.addAll(copiedSrcs);
                        pendingPrivateVaultCopies.clear();
                        pendingPrivateVaultCopies.addAll(vaultCopies);

                        MediaRepository.requestDeleteMedia(
                                MainActivity.this,
                                copiedSrcs,
                                REQ_HIDE_TO_PRIVATE,
                                new MediaRepository.DeleteCallback() {
                                    @Override
                                    public void onComplete(int deletedCount) {
                                        if (deletedCount > 0 && deletedCount >= pendingPrivateVaultCopies.size()) {
                                            privateVault.commitVaultItems(pendingPrivateVaultCopies);
                                            MediaRepository.purgeItemsFromPlaylists(MainActivity.this, pendingPrivateSrcs);
                                            Toast.makeText(MainActivity.this,
                                                    "Moved " + deletedCount + (deletedCount == 1 ? " video" : " videos") + " to 🔒 Private",
                                                    Toast.LENGTH_LONG).show();
                                            pendingPrivateSrcs.clear();
                                            pendingPrivateVaultCopies.clear();
                                            reloadLibraryAsync(false);
                                        } else {
                                            privateVault.discardUncommitted(pendingPrivateVaultCopies);
                                            pendingPrivateSrcs.clear();
                                            pendingPrivateVaultCopies.clear();
                                            Toast.makeText(MainActivity.this,
                                                    "Could not remove original file from public storage",
                                                    Toast.LENGTH_LONG).show();
                                        }
                                    }
                                });
                    }
                });
            }
        });
    }

    private void confirmRestoreFromPrivate(final VideoItem vaultItem) {
        new AlertDialog.Builder(this)
                .setTitle("🔓 Restore to Phone")
                .setMessage("Restore \"" + vaultItem.title + "\" back to Movies/iPlay so it appears in Gallery and public library again?")
                .setPositiveButton("Restore", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        final AlertDialog waitDlg = new AlertDialog.Builder(MainActivity.this)
                                .setTitle("🔓 Restoring Video...")
                                .setMessage("Exporting to Movies/iPlay...")
                                .setCancelable(false)
                                .create();
                        waitDlg.show();
                        bgExecutor.execute(new Runnable() {
                            @Override
                            public void run() {
                                final boolean ok = privateVault.restoreToPhoneSync(vaultItem);
                                mainHandler.post(new Runnable() {
                                    @Override
                                    public void run() {
                                        if (waitDlg.isShowing()) waitDlg.dismiss();
                                        Toast.makeText(MainActivity.this,
                                                ok ? "Restored to Movies/iPlay" : "Failed to restore video",
                                                Toast.LENGTH_LONG).show();
                                        if (ok) reloadLibraryAsync(false);
                                    }
                                });
                            }
                        });
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void confirmDeleteVaultItem(final VideoItem vaultItem) {
        new AlertDialog.Builder(this)
                .setTitle("🗑 Delete Permanently")
                .setMessage("Delete \"" + vaultItem.title + "\" permanently from Private Vault? This cannot be undone.")
                .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        privateVault.deleteVaultItem(vaultItem);
                        Toast.makeText(MainActivity.this, "Deleted permanently", Toast.LENGTH_SHORT).show();
                        rebuildSubHeader();
                        rebuildVisibleRows();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void openStreamUrlDialog() {
        final EditText et = new EditText(this);
        et.setHint("https://example.com/stream.m3u8 or .mp4 / .mp3");
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        et.setTextColor(UiHelper.TEXT_PRIMARY);
        et.setHintTextColor(UiHelper.TEXT_SECONDARY);
        int pad = UiHelper.dp(this, 16);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setPadding(pad, UiHelper.dp(this, 8), pad, 0);
        wrap.addView(et, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        new AlertDialog.Builder(this)
                .setTitle("🌐 Play Network Stream / IPTV URL")
                .setMessage("Enter HTTP/HTTPS/RTSP/M3U8 video or audio URL:")
                .setView(wrap)
                .setPositiveButton("Play Stream", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        String url = et.getText() != null ? et.getText().toString().trim() : "";
                        if (url.isEmpty() || !url.contains("://")) {
                            Toast.makeText(MainActivity.this, "Enter a valid stream URL", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        VideoItem stream = new VideoItem();
                        stream.uriString = url;
                        String last = Uri.parse(url).getLastPathSegment();
                        stream.title = (last != null && !last.isEmpty()) ? last : "Network Stream";
                        stream.artist = "Live Network Stream";
                        String low = url.toLowerCase(java.util.Locale.US);
                        stream.isAudio = low.endsWith(".mp3") || low.endsWith(".aac")
                                || low.endsWith(".flac") || low.endsWith(".ogg") || low.endsWith(".m4a");
                        openPlayer(Collections.singletonList(stream), 0);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void shareMediaItem(VideoItem item) {
        if (item == null || item.uriString == null) return;
        try {
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType(item.isAudio ? "audio/*" : "video/*");
            share.putExtra(Intent.EXTRA_STREAM, Uri.parse(item.uriString));
            share.putExtra(Intent.EXTRA_SUBJECT, item.title);
            share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(share, "Share " + item.title));
        } catch (Throwable t) {
            Toast.makeText(this, "Could not share media", Toast.LENGTH_SHORT).show();
        }
    }

    private void syncIptvChannelsAsync(final boolean silent) {
        if (!silent) {
            Toast.makeText(this, "Updating Indian IPTV channels from URL…", Toast.LENGTH_SHORT).show();
        }
        bgExecutor.execute(new Runnable() {
            @Override public void run() {
                final IptvStore.SyncResult res = iptvStore.updateFromConfiguredUrlsSync();
                mainHandler.post(new Runnable() {
                    @Override public void run() {
                        if (isFinishing() || isDestroyed()) return;
                        if (activeTab == TAB_IPTV) {
                            rebuildSubHeader();
                            rebuildVisibleRows();
                        }
                        if (!silent || res.success) {
                            Toast.makeText(MainActivity.this, res.message, Toast.LENGTH_SHORT).show();
                        }
                    }
                });
            }
        });
    }

    private void showQuickIptvUrlDialog() {
        final EditText et = new EditText(this);
        et.setText(iptvStore.getPrimaryUrl());
        et.setHint(IptvStore.DEFAULT_INDIA_M3U_URL);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        et.setTextColor(UiHelper.TEXT_PRIMARY);
        et.setHintTextColor(UiHelper.TEXT_SECONDARY);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setPadding(UiHelper.dp(this, 16), UiHelper.dp(this, 8), UiHelper.dp(this, 16), 0);
        wrap.addView(et, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        new AlertDialog.Builder(this)
                .setTitle("🌐 Edit IPTV M3U Source URL")
                .setMessage("Edit or replace GitHub Indian IPTV M3U link, or tap Delete URL to clear:")
                .setView(wrap)
                .setPositiveButton("Save & Update", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        String u = et.getText() != null ? et.getText().toString().trim() : "";
                        iptvStore.setSingleSourceUrl(u);
                        if (u.isEmpty()) {
                            rebuildSubHeader();
                            rebuildVisibleRows();
                        } else {
                            syncIptvChannelsAsync(false);
                        }
                    }
                })
                .setNeutralButton("Delete URL", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        iptvStore.deleteAllSourcesAndChannels();
                        rebuildSubHeader();
                        rebuildVisibleRows();
                        Toast.makeText(MainActivity.this, "IPTV URL & channels deleted", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static String categoryEmoji(String cat) {
        if ("News".equalsIgnoreCase(cat)) return "📰";
        if ("Music".equalsIgnoreCase(cat)) return "🎵";
        if ("Movies".equalsIgnoreCase(cat)) return "🎬";
        if ("Entertainment".equalsIgnoreCase(cat)) return "🎭";
        if ("Sports".equalsIgnoreCase(cat)) return "⚽";
        if ("Kids".equalsIgnoreCase(cat)) return "🧒";
        if ("Religious".equalsIgnoreCase(cat)) return "🙏";
        if ("Business".equalsIgnoreCase(cat)) return "💼";
        if ("Lifestyle".equalsIgnoreCase(cat)) return "✨";
        if ("Education".equalsIgnoreCase(cat)) return "📚";
        if ("Documentary".equalsIgnoreCase(cat)) return "🌍";
        if ("Comedy".equalsIgnoreCase(cat)) return "😂";
        return "📺";
    }

    private void verifyIptvChannelsAsync() {
        final String scope = "All".equalsIgnoreCase(iptvCategoryFilter) ? null : iptvCategoryFilter;
        Toast.makeText(this,
                scope != null ? "Checking live channels in " + scope + "…" : "Checking working Indian channels…",
                Toast.LENGTH_SHORT).show();
        bgExecutor.execute(new Runnable() {
            @Override public void run() {
                final IptvStore.SyncResult res = iptvStore.verifyLiveChannelsSync(scope);
                mainHandler.post(new Runnable() {
                    @Override public void run() {
                        if (isFinishing() || isDestroyed()) return;
                        if (activeTab == TAB_IPTV) {
                            rebuildSubHeader();
                            rebuildVisibleRows();
                        }
                        Toast.makeText(MainActivity.this, res.message, Toast.LENGTH_LONG).show();
                    }
                });
            }
        });
    }

    private void playIptvChannel(IptvStore.Channel target) {
        if (target == null || target.url == null || target.url.isEmpty()) {
            Toast.makeText(this, "This channel has no playable stream URL", Toast.LENGTH_SHORT).show();
            return;
        }
        QueueTransfer.putStreamHeaders(target.url, target.userAgent, target.referrer);
        List<VideoItem> queue = new ArrayList<>();
        int startIdx = 0;
        for (Object obj : displayRows) {
            if (obj instanceof IptvStore.Channel) {
                IptvStore.Channel ch = (IptvStore.Channel) obj;
                if (ch.url == null || ch.url.isEmpty()) continue;
                QueueTransfer.putStreamHeaders(ch.url, ch.userAgent, ch.referrer);
                VideoItem vi = new VideoItem();
                vi.uriString = ch.url;
                vi.title = ch.name;
                vi.artist = (ch.group != null && !ch.group.isEmpty() ? ch.group : "Live TV") + " • IPTV";
                vi.isAudio = false;
                if (ch.url.equals(target.url)) startIdx = queue.size();
                queue.add(vi);
            }
        }
        if (queue.isEmpty()) {
            VideoItem vi = new VideoItem();
            vi.uriString = target.url;
            vi.title = target.name;
            vi.artist = "Live IPTV";
            queue.add(vi);
        }
        openPlayer(queue, startIdx);
    }

    private void showIptvChannelMenu(final IptvStore.Channel ch) {
        final String favLbl = ch.isFavourite ? "★ Remove from Top Favourites" : "☆ Pin to Top Favourites";
        String[] opts = {"▶ Watch Live Channel", favLbl, "🗑 Delete Channel"};
        new AlertDialog.Builder(this)
                .setTitle(ch.name)
                .setItems(opts, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) {
                            playIptvChannel(ch);
                        } else if (which == 1) {
                            boolean added = iptvStore.toggleFavourite(ch.url);
                            Toast.makeText(MainActivity.this,
                                    added ? "★ Pinned to top of IPTV" : "Removed from IPTV Favourites",
                                    Toast.LENGTH_SHORT).show();
                            rebuildSubHeader();
                            rebuildVisibleRows();
                        } else {
                            iptvStore.deleteChannel(ch.url);
                            rebuildSubHeader();
                            rebuildVisibleRows();
                            Toast.makeText(MainActivity.this, "Channel deleted", Toast.LENGTH_SHORT).show();
                        }
                    }
                })
                .show();
    }

    /** Custom-drawn glossy 3D isometric bottom navigation icon view. */
    private static final class Nav3dIconView extends View {
        private final int tabIndex;
        private boolean selected;
        private final float d;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();
        private final Path path = new Path();

        Nav3dIconView(android.content.Context ctx, int tabIndex) {
            super(ctx);
            this.tabIndex = tabIndex;
            this.d = ctx.getResources().getDisplayMetrics().density;
        }

        void setSelectedTab(boolean sel) {
            if (this.selected != sel) {
                this.selected = sel;
                invalidate();
            }
        }

        private float dp(float v) { return v * d; }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;

            float cx = w * 0.5f;
            float cy = h * 0.5f;
            int topCol, botCol;
            if (tabIndex == 0) {
                topCol = selected ? Color.parseColor("#38BDF8") : Color.parseColor("#0EA5E9");
                botCol = selected ? Color.parseColor("#2563EB") : Color.parseColor("#1D4ED8");
            } else if (tabIndex == 1) {
                topCol = selected ? Color.parseColor("#FDE047") : Color.parseColor("#FBBF24");
                botCol = selected ? Color.parseColor("#EA580C") : Color.parseColor("#D97706");
            } else if (tabIndex == 2) {
                topCol = selected ? Color.parseColor("#F472B6") : Color.parseColor("#EC4899");
                botCol = selected ? Color.parseColor("#8B5CF6") : Color.parseColor("#7C3AED");
            } else if (tabIndex == 3) {
                topCol = selected ? Color.parseColor("#34D399") : Color.parseColor("#10B981");
                botCol = selected ? Color.parseColor("#06B6D4") : Color.parseColor("#0284C7");
            } else if (tabIndex == 4) {
                topCol = selected ? Color.parseColor("#FB7185") : Color.parseColor("#F43F5E");
                botCol = selected ? Color.parseColor("#9333EA") : Color.parseColor("#BE123C");
            } else {
                topCol = selected ? Color.parseColor("#C084FC") : Color.parseColor("#A855F7");
                botCol = selected ? Color.parseColor("#38BDF8") : Color.parseColor("#3B82F6");
            }

            // Soft 3D ambient floor shadow below icon
            paint.setShader(null);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(selected ? UiHelper.withAlpha(topCol, 130) : Color.argb(75, 0, 0, 0));
            rf.set(cx - dp(9f), h - dp(4.5f), cx + dp(9f), h - dp(1f));
            canvas.drawOval(rf, paint);

            LinearGradient bodyGrad = new LinearGradient(
                    0f, dp(2f), w, h - dp(4f), topCol, botCol, Shader.TileMode.CLAMP);

            if (tabIndex == 0) {
                // 3D Rounded Clock-Play Disc with extruded depth rim
                paint.setShader(null);
                paint.setColor(Color.argb(180, 15, 23, 42));
                canvas.drawCircle(cx, cy + dp(1.5f), dp(9.5f), paint);

                paint.setShader(bodyGrad);
                canvas.drawCircle(cx, cy - dp(0.6f), dp(9.5f), paint);
                paint.setShader(null);

                // Glossy top-left arc reflection
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(1.4f));
                paint.setColor(Color.argb(selected ? 190 : 100, 255, 255, 255));
                rf.set(cx - dp(8.2f), cy - dp(8.8f), cx + dp(8.2f), cy + dp(7.6f));
                canvas.drawArc(rf, 200f, 115f, false, paint);

                // Inner play prism
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.WHITE);
                path.reset();
                path.moveTo(cx - dp(2.4f), cy - dp(4.6f));
                path.lineTo(cx + dp(4.8f), cy - dp(0.5f));
                path.lineTo(cx - dp(2.4f), cy + dp(3.6f));
                path.close();
                canvas.drawPath(path, paint);
            } else if (tabIndex == 1) {
                // 3D Layered Folder with back tab + extruded front glass flap
                paint.setShader(null);
                paint.setColor(Color.argb(170, 120, 53, 15));
                rf.set(cx - dp(10.5f), cy - dp(7.5f), cx + dp(1.5f), cy - dp(2.5f));
                canvas.drawRoundRect(rf, dp(2.5f), dp(2.5f), paint);
                rf.set(cx - dp(10.5f), cy - dp(5.5f), cx + dp(10.5f), cy + dp(7.8f));
                canvas.drawRoundRect(rf, dp(3.5f), dp(3.5f), paint);

                paint.setShader(bodyGrad);
                rf.set(cx - dp(10.5f), cy - dp(3.8f), cx + dp(10.5f), cy + dp(6.8f));
                canvas.drawRoundRect(rf, dp(3.5f), dp(3.5f), paint);
                paint.setShader(null);

                // Specular glass edge highlight on folder flap
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(1.2f));
                paint.setColor(Color.argb(selected ? 210 : 110, 255, 255, 255));
                canvas.drawLine(cx - dp(8.5f), cy - dp(2.8f), cx + dp(8.5f), cy - dp(2.8f), paint);
                paint.setStyle(Paint.Style.FILL);
            } else if (tabIndex == 2) {
                // 3D Studio Double-Beamed Music Note
                paint.setShader(null);
                paint.setColor(Color.argb(170, 15, 23, 42));
                canvas.drawOval(new RectF(cx - dp(9.5f), cy + dp(1.8f), cx - dp(2.0f), cy + dp(8.5f)), paint);
                canvas.drawOval(new RectF(cx + dp(1.5f), cy + dp(0.3f), cx + dp(9.0f), cy + dp(7.0f)), paint);

                paint.setShader(bodyGrad);
                rf.set(cx - dp(9.5f), cy + dp(1.0f), cx - dp(2.0f), cy + dp(7.5f));
                canvas.drawOval(rf, paint);
                rf.set(cx + dp(1.5f), cy - dp(0.5f), cx + dp(9.0f), cy + dp(6.0f));
                canvas.drawOval(rf, paint);

                paint.setStrokeWidth(dp(2.4f));
                paint.setStyle(Paint.Style.STROKE);
                canvas.drawLine(cx - dp(2.6f), cy + dp(4.0f), cx - dp(2.6f), cy - dp(7.5f), paint);
                canvas.drawLine(cx + dp(8.4f), cy + dp(2.5f), cx + dp(8.4f), cy - dp(9.2f), paint);
                paint.setStyle(Paint.Style.FILL);
                path.reset();
                path.moveTo(cx - dp(3.8f), cy - dp(7.8f));
                path.lineTo(cx + dp(9.5f), cy - dp(9.8f));
                path.lineTo(cx + dp(9.5f), cy - dp(6.2f));
                path.lineTo(cx - dp(3.8f), cy - dp(4.2f));
                path.close();
                canvas.drawPath(path, paint);
                paint.setShader(null);

                // Gloss specular dot on note heads
                paint.setColor(Color.argb(selected ? 210 : 120, 255, 255, 255));
                canvas.drawCircle(cx - dp(6.8f), cy + dp(3.2f), dp(1.2f), paint);
                canvas.drawCircle(cx + dp(4.2f), cy + dp(1.7f), dp(1.2f), paint);
            } else if (tabIndex == 3) {
                // 3D Stacked Playlist Deck
                paint.setShader(null);
                paint.setColor(Color.argb(125, 148, 163, 184));
                rf.set(cx - dp(6.8f), cy - dp(9.2f), cx + dp(9.5f), cy + dp(4.2f));
                canvas.drawRoundRect(rf, dp(3f), dp(3f), paint);

                paint.setColor(Color.argb(175, 56, 189, 248));
                rf.set(cx - dp(8.6f), cy - dp(7.0f), cx + dp(7.7f), cy + dp(5.8f));
                canvas.drawRoundRect(rf, dp(3f), dp(3f), paint);

                paint.setShader(bodyGrad);
                rf.set(cx - dp(10.5f), cy - dp(4.5f), cx + dp(5.8f), cy + dp(7.8f));
                canvas.drawRoundRect(rf, dp(3.2f), dp(3.2f), paint);
                paint.setShader(null);

                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(1.2f));
                paint.setColor(Color.argb(selected ? 220 : 120, 255, 255, 255));
                canvas.drawRoundRect(rf, dp(3.2f), dp(3.2f), paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.WHITE);
                canvas.drawRect(cx - dp(7.2f), cy - dp(0.6f), cx + dp(2.2f), cy + dp(0.9f), paint);
                canvas.drawRect(cx - dp(7.2f), cy + dp(2.6f), cx - dp(0.2f), cy + dp(4.1f), paint);
            } else if (tabIndex == 4) {
                // 3D Live IPTV Broadcast Screen + Twin Cyan Antennas
                paint.setShader(null);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(1.6f));
                paint.setColor(selected ? Color.parseColor("#38BDF8") : Color.parseColor("#22D3EE"));
                canvas.drawLine(cx, cy - dp(4.8f), cx - dp(4.5f), cy - dp(9.5f), paint);
                canvas.drawLine(cx, cy - dp(4.8f), cx + dp(4.5f), cy - dp(9.5f), paint);
                paint.setStyle(Paint.Style.FILL);

                paint.setColor(Color.argb(170, 15, 23, 42));
                rf.set(cx - dp(9.5f), cy - dp(4.2f), cx + dp(10.2f), cy + dp(7.8f));
                canvas.drawRoundRect(rf, dp(3.0f), dp(3.0f), paint);

                paint.setShader(bodyGrad);
                rf.set(cx - dp(10.5f), cy - dp(5.2f), cx + dp(9.5f), cy + dp(6.8f));
                canvas.drawRoundRect(rf, dp(3.0f), dp(3.0f), paint);
                paint.setShader(null);

                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(1.1f));
                paint.setColor(Color.argb(selected ? 215 : 155, 255, 255, 255));
                canvas.drawRoundRect(rf, dp(3.0f), dp(3.0f), paint);
                paint.setStyle(Paint.Style.FILL);

                // Glowing live broadcast dot + play arrow
                paint.setColor(Color.parseColor("#FEF08A"));
                canvas.drawCircle(cx - dp(4.2f), cy + dp(0.8f), dp(2.0f), paint);
                paint.setColor(Color.WHITE);
                path.reset();
                path.moveTo(cx + dp(0.2f), cy - dp(2.0f));
                path.lineTo(cx + dp(5.2f), cy + dp(0.8f));
                path.lineTo(cx + dp(0.2f), cy + dp(3.6f));
                path.close();
                canvas.drawPath(path, paint);
            } else {
                // 3D Cinema Film Strip & Sprockets
                paint.setShader(null);
                paint.setColor(Color.argb(170, 15, 23, 42));
                rf.set(cx - dp(9.5f), cy - dp(7.5f), cx + dp(10.5f), cy + dp(8.2f));
                canvas.drawRoundRect(rf, dp(3.2f), dp(3.2f), paint);

                paint.setShader(bodyGrad);
                rf.set(cx - dp(10.5f), cy - dp(8.5f), cx + dp(9.5f), cy + dp(6.8f));
                canvas.drawRoundRect(rf, dp(3.2f), dp(3.2f), paint);
                paint.setShader(null);

                paint.setColor(Color.argb(selected ? 225 : 150, 255, 255, 255));
                for (int s = -1; s <= 1; s++) {
                    float sx = cx - dp(0.5f) + s * dp(5.6f);
                    canvas.drawRect(sx - dp(1.4f), cy - dp(7.0f), sx + dp(1.4f), cy - dp(5.0f), paint);
                    canvas.drawRect(sx - dp(1.4f), cy + dp(3.5f), sx + dp(1.4f), cy + dp(5.5f), paint);
                }
                path.reset();
                path.moveTo(cx - dp(2.8f), cy - dp(3.2f));
                path.lineTo(cx + dp(3.2f), cy - dp(0.8f));
                path.lineTo(cx - dp(2.8f), cy + dp(1.8f));
                path.close();
                canvas.drawPath(path, paint);
            }
        }
    }

    @Override
    public void onBackPressed() {
        if (activeTab == TAB_FOLDERS && openedFolder != null) {
            openedFolder = null;
            rebuildSubHeader();
            rebuildVisibleRows();
        } else if (activeTab == TAB_MUSIC && openedMusicFolder != null) {
            openedMusicFolder = null;
            rebuildSubHeader();
            rebuildVisibleRows();
        } else if (activeTab == TAB_PLAYLISTS && openedPlaylist != null) {
            openedPlaylist = null;
            privateUnlocked = false;
            rebuildSubHeader();
            rebuildVisibleRows();
        } else if (activeTab == TAB_IPTV && (!"All".equalsIgnoreCase(iptvCategoryFilter) || iptvFavOnly)) {
            iptvCategoryFilter = "All";
            iptvFavOnly = false;
            rebuildSubHeader();
            rebuildVisibleRows();
        } else if (!tabHistory.isEmpty()) {
            int prevTab = tabHistory.remove(tabHistory.size() - 1);
            switchTabInternal(prevTab, false);
        } else if (activeTab != TAB_RECENT) {
            switchTabInternal(TAB_RECENT, false);
        } else {
            long now = System.currentTimeMillis();
            if (now - lastBackExitTapMs < 2000L) {
                super.onBackPressed();
            } else {
                lastBackExitTapMs = now;
                Toast.makeText(this, "Press Back again to exit iPlay", Toast.LENGTH_SHORT).show();
            }
        }
    }

    @Override
    protected void onDestroy() {
        bgExecutor.shutdownNow();
        super.onDestroy();
    }
}
