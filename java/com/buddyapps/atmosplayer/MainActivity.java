package com.buddyapps.atmosplayer;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * AtmosPlay v2.0 Library Hub:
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

    private static final int TAB_RECENT = 0;
    private static final int TAB_FOLDERS = 1;
    private static final int TAB_MUSIC = 2;
    private static final int TAB_PLAYLISTS = 3;
    private static final int TAB_ALL = 4;

    private static final int RECENT_ALL = 0;
    private static final int RECENT_DOWNLOADS = 1;
    private static final int RECENT_7D = 2;
    private static final int RECENT_TODAY = 3;

    private static final int MUSIC_ALL = 0;
    private static final int MUSIC_RECENT = 1;
    private static final int MUSIC_DOWNLOADS = 2;
    private static final int MUSIC_FOLDERS = 3;

    private static final int FOLDER_SORT_RECENT = 0;
    private static final int FOLDER_SORT_NAME = 1;
    private static final int FOLDER_SORT_COUNT = 2;

    private static final int VIDEO_SORT_NEWEST = 0;
    private static final int VIDEO_SORT_NAME = 1;
    private static final int VIDEO_SORT_SIZE = 2;
    private static final int VIDEO_SORT_DURATION = 3;

    private DolbyAudioEngine atmosEngine;
    private PlaylistStore playlistStore;
    private SettingsStore settings;
    private MediaRepository.LibraryData library = new MediaRepository.LibraryData();

    private final ExecutorService bgExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private int activeTab = TAB_RECENT;
    private int recentFilter = RECENT_ALL;
    private int musicFilter = MUSIC_ALL;
    private int folderSort = FOLDER_SORT_RECENT;
    private int allSort = VIDEO_SORT_NEWEST;

    private FolderItem openedFolder = null;
    private FolderItem openedMusicFolder = null;
    private PlaylistStore.Playlist openedPlaylist = null;
    private VideoItem pendingDeleteItem = null;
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
    private final TextView[] navBtns = new TextView[5];

    private final List<Object> displayRows = new ArrayList<>();
    private LibraryAdapter listAdapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        atmosEngine = new DolbyAudioEngine(this);
        playlistStore = new PlaylistStore(this);
        settings = new SettingsStore(this);
        appliedTheme = settings.getTheme();
        UiHelper.applyTheme(this);
        buildUi();
        checkPermissionsAndLoad();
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
        if (hasAnyMediaPermission() && (!hasLoadedLibrary || MediaRepository.consumeLibraryDirty())) {
            reloadLibraryAsync(false);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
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
        rootLayout.setBackgroundColor(UiHelper.BG_DARK);

        // Top App Bar
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(UiHelper.BG_NAV);
        topBar.setPadding(UiHelper.dp(this, 16), UiHelper.dp(this, 32),
                UiHelper.dp(this, 8), UiHelper.dp(this, 10));

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView appTitle = new TextView(this);
        appTitle.setText("AtmosPlay");
        appTitle.setTextSize(20);
        appTitle.setTypeface(null, Typeface.BOLD);
        appTitle.setTextColor(UiHelper.TEXT_PRIMARY);
        titleCol.addView(appTitle);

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
        refreshBtn.setTextSize(20);
        refreshBtn.setTextColor(UiHelper.TEXT_PRIMARY);
        refreshBtn.setGravity(Gravity.CENTER);
        refreshBtn.setPadding(UiHelper.dp(this, 10), UiHelper.dp(this, 4),
                UiHelper.dp(this, 6), UiHelper.dp(this, 4));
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
        moreBtn.setTextSize(22);
        moreBtn.setTypeface(null, Typeface.BOLD);
        moreBtn.setTextColor(UiHelper.TEXT_PRIMARY);
        moreBtn.setGravity(Gravity.CENTER);
        moreBtn.setPadding(UiHelper.dp(this, 10), UiHelper.dp(this, 4),
                UiHelper.dp(this, 12), UiHelper.dp(this, 4));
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
                this, UiHelper.BG_CARD, UiHelper.BORDER_SUBTLE, 1, 12));
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiHelper.dp(this, 40));
        swLp.setMargins(UiHelper.dp(this, 12), UiHelper.dp(this, 8),
                UiHelper.dp(this, 12), UiHelper.dp(this, 4));
        searchWrap.setLayoutParams(swLp);
        searchWrap.setPadding(UiHelper.dp(this, 12), 0, UiHelper.dp(this, 10), 0);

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
                rebuildVisibleRows();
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
        listView.setPadding(UiHelper.dp(this, 12), UiHelper.dp(this, 4),
                UiHelper.dp(this, 12), UiHelper.dp(this, 16));
        listAdapter = new LibraryAdapter();
        listView.setAdapter(listAdapter);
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
        rootLayout.addView(UiHelper.makeDivider(this));

        // Bottom Navigation (5 tabs)
        LinearLayout navBar = new LinearLayout(this);
        navBar.setOrientation(LinearLayout.HORIZONTAL);
        navBar.setBackgroundColor(UiHelper.BG_NAV);
        navBar.setPadding(UiHelper.dp(this, 4), UiHelper.dp(this, 6),
                UiHelper.dp(this, 4), UiHelper.dp(this, 14));

        String[] labels = {"Recent", "Folders", "Music", "Playlists", "All"};
        for (int i = 0; i < 5; i++) {
            final int tabIdx = i;
            TextView tv = new TextView(this);
            tv.setText(labels[i]);
            tv.setTextSize(12);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(UiHelper.dp(this, 2), UiHelper.dp(this, 10),
                    UiHelper.dp(this, 2), UiHelper.dp(this, 10));
            tv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            tv.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { switchTab(tabIdx); }
            });
            navBtns[i] = tv;
            navBar.addView(tv);
        }
        rootLayout.addView(navBar);

        UiHelper.applySystemBarInsets(rootLayout, topBar, navBar);
        setContentView(rootLayout);
        refreshAtmosPill();
        refreshNavStyle();
        rebuildSubHeader();
        rebuildVisibleRows();
    }

    private void showTopThreeDotMenu(View anchor) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiHelper.borderedRectPx(
                this, UiHelper.BG_CARD, UiHelper.BORDER_SUBTLE, 1, 12));
        int padV = UiHelper.dp(this, 6);
        card.setPadding(0, padV, 0, padV);

        final PopupWindow popup = new PopupWindow(
                card, UiHelper.dp(this, 232), ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setOutsideTouchable(true);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setElevation(UiHelper.dp(this, 8));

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
        addMenuRow(card, "🔄 Rescan Videos & Music", new Runnable() {
            @Override public void run() {
                popup.dismiss();
                reloadLibraryAsync(true);
                Toast.makeText(MainActivity.this, "Rescanning phone storage…", Toast.LENGTH_SHORT).show();
            }
        });

        card.addView(UiHelper.makeDivider(this));

        LinearLayout aboutBox = new LinearLayout(this);
        aboutBox.setOrientation(LinearLayout.VERTICAL);
        aboutBox.setPadding(UiHelper.dp(this, 14), UiHelper.dp(this, 7),
                UiHelper.dp(this, 14), UiHelper.dp(this, 4));

        TextView verTv = new TextView(this);
        verTv.setText("AtmosPlay v2.4");
        verTv.setTextSize(9.5f);
        verTv.setTypeface(null, Typeface.BOLD);
        verTv.setTextColor(UiHelper.TEXT_SECONDARY);
        aboutBox.addView(verTv);

        TextView devTv = new TextView(this);
        devTv.setText("Developer: Santosh Thakur");
        devTv.setTextSize(9.5f);
        devTv.setTextColor(UiHelper.TEXT_SECONDARY);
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
            email.putExtra(Intent.EXTRA_SUBJECT, "AtmosPlay Feedback");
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

    private void refreshAtmosPill() {
        boolean on = atmosEngine.isAtmosEnabled();
        String ch = atmosEngine.isAtmos71Enabled() ? " 7.1" : "";
        atmosPillTv.setText(on ? "Atmos" + ch + " · " + atmosEngine.getProfile() : "Atmos OFF");
        atmosPillTv.setTextColor(on
                ? (UiHelper.isLightTheme(this) ? Color.WHITE : UiHelper.BG_DARK)
                : UiHelper.TEXT_SECONDARY);
        atmosPillTv.setBackground(on
                ? UiHelper.roundRectPx(this, UiHelper.ACCENT, 16)
                : UiHelper.borderedRectPx(this, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 16));
    }

    private void switchTab(int tab) {
        activeTab = tab;
        openedFolder = null;
        openedMusicFolder = null;
        openedPlaylist = null;
        refreshNavStyle();
        rebuildSubHeader();
        rebuildVisibleRows();
    }

    private void refreshNavStyle() {
        for (int i = 0; i < 5; i++) {
            boolean sel = i == activeTab;
            navBtns[i].setTextColor(sel ? UiHelper.ACCENT : UiHelper.TEXT_SECONDARY);
            navBtns[i].setTypeface(null, sel ? Typeface.BOLD : Typeface.NORMAL);
            navBtns[i].setBackground(sel ? UiHelper.roundRectPx(this, UiHelper.ACCENT_DIM, 12) : null);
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
                    for (PlaylistStore.Playlist p : playlistStore.getAll()) {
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
                LinearLayout chips = new LinearLayout(this);
                chips.setOrientation(LinearLayout.HORIZONTAL);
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
                LinearLayout chips = new LinearLayout(this);
                chips.setOrientation(LinearLayout.HORIZONTAL);
                String[] mLabels = {"All Songs", "Recent", "Downloads", "Folders"};
                for (int i = 0; i < 4; i++) {
                    final int idx = i;
                    TextView p = UiHelper.makePill(this, mLabels[i], musicFilter == idx);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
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
                subHeaderBox.addView(chips);
                if (musicFilter != MUSIC_FOLDERS) {
                    String title = musicFilter == MUSIC_DOWNLOADS ? "Downloaded Music"
                            : (musicFilter == MUSIC_RECENT ? "Recent Music" : "All Music");
                    addPlayAllStrip(title, getFilteredMusicItems());
                }
            }

        } else if (activeTab == TAB_PLAYLISTS) {
            if (openedPlaylist != null) {
                LinearLayout bar = new LinearLayout(this);
                bar.setOrientation(LinearLayout.HORIZONTAL);
                bar.setGravity(Gravity.CENTER_VERTICAL);

                TextView back = UiHelper.makePill(this, "← Playlists", false);
                back.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        openedPlaylist = null;
                        rebuildSubHeader();
                        rebuildVisibleRows();
                    }
                });
                bar.addView(back);

                TextView pname = new TextView(this);
                pname.setText(openedPlaylist.name);
                pname.setTextColor(UiHelper.TEXT_PRIMARY);
                pname.setTextSize(15);
                pname.setTypeface(null, Typeface.BOLD);
                pname.setSingleLine(true);
                LinearLayout.LayoutParams pnLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                pnLp.leftMargin = UiHelper.dp(this, 8);
                pname.setLayoutParams(pnLp);
                bar.addView(pname);

                TextView addBtn = UiHelper.makePill(this, "+ Add", false);
                addBtn.setVisibility(openedPlaylist.isSmart ? View.GONE : View.VISIBLE);
                addBtn.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { showAddMediaToPlaylistDialog(openedPlaylist); }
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
            } else {
                LinearLayout bar = new LinearLayout(this);
                bar.setOrientation(LinearLayout.HORIZONTAL);
                bar.setGravity(Gravity.CENTER_VERTICAL);

                TextView hdr = new TextView(this);
                hdr.setText("Your Playlists");
                hdr.setTextColor(UiHelper.TEXT_PRIMARY);
                hdr.setTextSize(15);
                hdr.setTypeface(null, Typeface.BOLD);
                hdr.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                bar.addView(hdr);

                TextView newBtn = UiHelper.makePill(this, "+ New Playlist", true);
                newBtn.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { showCreatePlaylistDialog(null); }
                });
                bar.addView(newBtn);
                subHeaderBox.addView(bar);
            }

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

    private void addPlayAllStrip(String label, final List<VideoItem> list) {
        LinearLayout strip = new LinearLayout(this);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.topMargin = UiHelper.dp(this, 8);
        strip.setLayoutParams(sLp);

        TextView countTv = new TextView(this);
        countTv.setText(label + " (" + list.size() + ")");
        countTv.setTextColor(UiHelper.TEXT_SECONDARY);
        countTv.setTextSize(12);
        countTv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        strip.addView(countTv);

        if (!list.isEmpty()) {
            TextView playAll = UiHelper.makePill(this, "▶ Play All", false);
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
                p.subtitle = "Your saved favourites";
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

        ordered.addAll(others);
        return ordered;
    }

    private List<VideoItem> getPlaylistMedia(PlaylistStore.Playlist p) {
        List<VideoItem> out = new ArrayList<>();
        if (p == null) return out;
        if (PlaylistStore.ID_MOVIE.equals(p.id)) return getSmartMovies();
        if (PlaylistStore.ID_SHORT.equals(p.id)) return getSmartShorts();
        for (String uri : p.videoUris) {
            VideoItem v = library.byUri.get(uri);
            if (v != null && matchesSearch(v)) out.add(v);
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
                emptyTv.setText(openedPlaylist.isSmart
                        ? "No matching videos found for " + openedPlaylist.name
                        : "Playlist is empty. Tap + Add to add videos or songs.");
            } else {
                for (PlaylistStore.Playlist p : buildAllPlaylistCards()) {
                    if (searchQuery.isEmpty() || p.name.toLowerCase().contains(searchQuery)) {
                        displayRows.add(p);
                    }
                }
                emptyTv.setText("No playlists yet. Tap + New Playlist.");
            }

        } else if (activeTab == TAB_ALL) {
            displayRows.addAll(getFilteredAllVideos());
            emptyTv.setText("No videos found");
        }

        listAdapter.notifyDataSetChanged();
        if (hasAnyMediaPermission()) {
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
        for (int i = 0; i < queue.size(); i++) {
            VideoItem v = queue.get(i);
            uris.add(v.uriString);
            titles.add(v.title);
            artists.add(v.artist != null ? v.artist : v.folderName);
            audioFlags[i] = v.isAudio;
        }
        Intent intent = new Intent(this, PlayerActivity.class);
        intent.putStringArrayListExtra(PlayerActivity.EXTRA_VIDEO_URIS, uris);
        intent.putStringArrayListExtra(PlayerActivity.EXTRA_VIDEO_TITLES, titles);
        intent.putStringArrayListExtra(PlayerActivity.EXTRA_VIDEO_ARTISTS, artists);
        intent.putExtra(PlayerActivity.EXTRA_IS_AUDIO_FLAGS, audioFlags);
        intent.putExtra(PlayerActivity.EXTRA_START_INDEX, startIndex);
        startActivity(intent);
    }

    private void showMediaMenu(final VideoItem item, final List<VideoItem> contextQueue, final int idx) {
        List<String> opts = new ArrayList<>();
        opts.add(item.isAudio ? "Play Song" : "Play Video");
        opts.add("Add to Playlist");
        if (activeTab == TAB_PLAYLISTS && openedPlaylist != null && !openedPlaylist.isSmart) {
            opts.add("Remove from Playlist");
        }
        opts.add("File Info");
        if (settings.isAllowMediaDelete()) {
            opts.add("Delete from Device");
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
                        } else if ("Add to Playlist".equals(choice)) {
                            showPickPlaylistDialog(item);
                        } else if ("Remove from Playlist".equals(choice) && openedPlaylist != null) {
                            playlistStore.removeVideoFromPlaylist(openedPlaylist.id, item.uriString);
                            reloadPlaylistState();
                        } else if ("File Info".equals(choice)) {
                            showMediaInfoDialog(item);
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
        }
    }

    private void reloadPlaylistState() {
        if (openedPlaylist != null && !openedPlaylist.isSmart) {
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
        @Override public int getViewTypeCount() { return 3; }

        @Override
        public int getItemViewType(int position) {
            Object obj = displayRows.get(position);
            if (obj instanceof FolderItem) return 1;
            if (obj instanceof PlaylistStore.Playlist) return 2;
            return 0;
        }

        @Override
        public View getView(final int position, View convertView, ViewGroup parent) {
            Object item = displayRows.get(position);
            if (item instanceof FolderItem) return buildFolderRow((FolderItem) item);
            if (item instanceof PlaylistStore.Playlist) return buildPlaylistRow((PlaylistStore.Playlist) item);
            return buildMediaRow((VideoItem) item, position);
        }

        private View buildMediaRow(final VideoItem v, final int position) {
            LinearLayout card = new LinearLayout(MainActivity.this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setBackground(UiHelper.borderedRectPx(
                    MainActivity.this, UiHelper.BG_CARD, UiHelper.BORDER_SUBTLE, 1, 12));
            int pad = UiHelper.dp(MainActivity.this, 10);
            card.setPadding(pad, pad, pad, pad);

            LinearLayout wrapper = new LinearLayout(MainActivity.this);
            wrapper.setOrientation(LinearLayout.VERTICAL);
            wrapper.setPadding(0, UiHelper.dp(MainActivity.this, 4), 0, UiHelper.dp(MainActivity.this, 4));
            wrapper.addView(card);

            FrameLayout thumbBox = new FrameLayout(MainActivity.this);
            int thumbW = v.isAudio ? UiHelper.dp(MainActivity.this, 68) : UiHelper.dp(MainActivity.this, 114);
            int thumbH = v.isAudio ? UiHelper.dp(MainActivity.this, 68) : UiHelper.dp(MainActivity.this, 70);
            thumbBox.setLayoutParams(new LinearLayout.LayoutParams(thumbW, thumbH));
            thumbBox.setBackground(UiHelper.roundRectPx(MainActivity.this, UiHelper.BG_ELEVATED, 8));

            if (v.isAudio) {
                TextView note = new TextView(MainActivity.this);
                note.setText("♫");
                note.setTextSize(26);
                note.setTextColor(UiHelper.ACCENT);
                note.setGravity(Gravity.CENTER);
                thumbBox.addView(note);
            }

            ImageView iv = new ImageView(MainActivity.this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            ThumbnailLoader.load(MainActivity.this, v, iv);
            thumbBox.addView(iv);

            TextView durBadge = UiHelper.makeBadge(
                    MainActivity.this,
                    VideoItem.formatDuration(v.durationMs),
                    Color.argb(200, 0, 0, 0),
                    Color.WHITE);
            FrameLayout.LayoutParams dbLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM | Gravity.END);
            dbLp.setMargins(0, 0, UiHelper.dp(MainActivity.this, 4), UiHelper.dp(MainActivity.this, 4));
            durBadge.setLayoutParams(dbLp);
            thumbBox.addView(durBadge);
            card.addView(thumbBox);

            LinearLayout infoCol = new LinearLayout(MainActivity.this);
            infoCol.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            icLp.leftMargin = UiHelper.dp(MainActivity.this, 10);
            infoCol.setLayoutParams(icLp);

            TextView titleTv = new TextView(MainActivity.this);
            titleTv.setText(v.title);
            titleTv.setTextColor(UiHelper.TEXT_PRIMARY);
            titleTv.setTextSize(14);
            titleTv.setTypeface(null, Typeface.BOLD);
            titleTv.setMaxLines(2);
            infoCol.addView(titleTv);

            LinearLayout badges = new LinearLayout(MainActivity.this);
            badges.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bLp.topMargin = UiHelper.dp(MainActivity.this, 5);
            badges.setLayoutParams(bLp);

            String res = v.getResolutionLabel();
            if (!res.isEmpty()) {
                badges.addView(UiHelper.makeBadge(MainActivity.this, res, UiHelper.ACCENT_DIM, UiHelper.ACCENT));
            }
            if (v.isInDownloadFolder()) {
                TextView dl = UiHelper.makeBadge(MainActivity.this, "Downloaded",
                        Color.parseColor("#133A2E"), UiHelper.GREEN);
                LinearLayout.LayoutParams dlLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                dlLp.leftMargin = UiHelper.dp(MainActivity.this, 5);
                dl.setLayoutParams(dlLp);
                badges.addView(dl);
            }
            infoCol.addView(badges);

            TextView metaTv = new TextView(MainActivity.this);
            String rel = MediaRepository.formatRelativeTime(Math.max(v.dateAddedSec, v.dateModifiedSec));
            String prefix = v.isAudio ? (v.artist + " • " + v.folderName) : v.folderName;
            metaTv.setText(prefix + " • " + VideoItem.formatSize(v.sizeBytes)
                    + (rel.isEmpty() ? "" : " • " + rel));
            metaTv.setTextColor(UiHelper.TEXT_SECONDARY);
            metaTv.setTextSize(11);
            metaTv.setSingleLine(true);
            LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mLp.topMargin = UiHelper.dp(MainActivity.this, 4);
            metaTv.setLayoutParams(mLp);
            infoCol.addView(metaTv);
            card.addView(infoCol);

            TextView menuBtn = new TextView(MainActivity.this);
            menuBtn.setText("⋮");
            menuBtn.setTextColor(UiHelper.TEXT_SECONDARY);
            menuBtn.setTextSize(20);
            menuBtn.setGravity(Gravity.CENTER);
            menuBtn.setPadding(UiHelper.dp(MainActivity.this, 10), UiHelper.dp(MainActivity.this, 8),
                    UiHelper.dp(MainActivity.this, 6), UiHelper.dp(MainActivity.this, 8));
            menuBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View view) { showMediaMenu(v, currentMediaList(), position); }
            });
            card.addView(menuBtn);

            card.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View view) { openPlayer(currentMediaList(), position); }
            });
            return wrapper;
        }

        private List<VideoItem> currentMediaList() {
            List<VideoItem> list = new ArrayList<>();
            for (Object o : displayRows) {
                if (o instanceof VideoItem) list.add((VideoItem) o);
            }
            return list;
        }

        private View buildFolderRow(final FolderItem f) {
            LinearLayout card = new LinearLayout(MainActivity.this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setBackground(UiHelper.borderedRectPx(
                    MainActivity.this, UiHelper.BG_CARD, UiHelper.BORDER_SUBTLE, 1, 12));
            int pad = UiHelper.dp(MainActivity.this, 12);
            card.setPadding(pad, pad, pad, pad);

            LinearLayout wrapper = new LinearLayout(MainActivity.this);
            wrapper.setOrientation(LinearLayout.VERTICAL);
            wrapper.setPadding(0, UiHelper.dp(MainActivity.this, 4), 0, UiHelper.dp(MainActivity.this, 4));
            wrapper.addView(card);

            TextView icon = new TextView(MainActivity.this);
            icon.setText(activeTab == TAB_MUSIC ? "🎵" : "📁");
            icon.setTextSize(22);
            icon.setGravity(Gravity.CENTER);
            icon.setBackground(UiHelper.roundRectPx(MainActivity.this, UiHelper.ACCENT_DIM, 10));
            icon.setLayoutParams(new LinearLayout.LayoutParams(
                    UiHelper.dp(MainActivity.this, 46), UiHelper.dp(MainActivity.this, 46)));
            card.addView(icon);

            LinearLayout col = new LinearLayout(MainActivity.this);
            col.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            cLp.leftMargin = UiHelper.dp(MainActivity.this, 12);
            col.setLayoutParams(cLp);

            TextView nameTv = new TextView(MainActivity.this);
            nameTv.setText(f.name);
            nameTv.setTextColor(UiHelper.TEXT_PRIMARY);
            nameTv.setTextSize(15);
            nameTv.setTypeface(null, Typeface.BOLD);
            nameTv.setSingleLine(true);
            col.addView(nameTv);

            TextView pathTv = new TextView(MainActivity.this);
            pathTv.setText(f.path);
            pathTv.setTextColor(UiHelper.TEXT_SECONDARY);
            pathTv.setTextSize(11);
            pathTv.setSingleLine(true);
            col.addView(pathTv);

            TextView statsTv = new TextView(MainActivity.this);
            statsTv.setText(f.videos.size() + (activeTab == TAB_MUSIC ? " songs • " : " videos • ")
                    + VideoItem.formatSize(f.totalSizeBytes)
                    + " • " + MediaRepository.formatRelativeTime(f.latestDateSec));
            statsTv.setTextColor(UiHelper.ACCENT);
            statsTv.setTextSize(11);
            LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            stLp.topMargin = UiHelper.dp(MainActivity.this, 3);
            statsTv.setLayoutParams(stLp);
            col.addView(statsTv);
            card.addView(col);

            TextView arrow = new TextView(MainActivity.this);
            arrow.setText("›");
            arrow.setTextColor(UiHelper.TEXT_SECONDARY);
            arrow.setTextSize(22);
            arrow.setPadding(UiHelper.dp(MainActivity.this, 8), 0, UiHelper.dp(MainActivity.this, 4), 0);
            card.addView(arrow);

            card.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (activeTab == TAB_MUSIC) openedMusicFolder = f;
                    else openedFolder = f;
                    rebuildSubHeader();
                    rebuildVisibleRows();
                }
            });
            return wrapper;
        }

        private View buildPlaylistRow(final PlaylistStore.Playlist p) {
            LinearLayout card = new LinearLayout(MainActivity.this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setBackground(UiHelper.borderedRectPx(
                    MainActivity.this, UiHelper.BG_CARD, UiHelper.BORDER_SUBTLE, 1, 12));
            int pad = UiHelper.dp(MainActivity.this, 12);
            card.setPadding(pad, pad, pad, pad);

            LinearLayout wrapper = new LinearLayout(MainActivity.this);
            wrapper.setOrientation(LinearLayout.VERTICAL);
            wrapper.setPadding(0, UiHelper.dp(MainActivity.this, 4), 0, UiHelper.dp(MainActivity.this, 4));
            wrapper.addView(card);

            TextView icon = new TextView(MainActivity.this);
            String sym = "♫";
            if (PlaylistStore.ID_FAVOURITE.equals(p.id)) sym = "★";
            else if (PlaylistStore.ID_MOVIE.equals(p.id)) sym = "🎬";
            else if (PlaylistStore.ID_SHORT.equals(p.id)) sym = "⚡";
            icon.setText(sym);
            icon.setTextColor(UiHelper.PURPLE);
            icon.setTextSize(20);
            icon.setTypeface(null, Typeface.BOLD);
            icon.setGravity(Gravity.CENTER);
            icon.setBackground(UiHelper.roundRectPx(MainActivity.this, UiHelper.ACCENT_DIM, 10));
            icon.setLayoutParams(new LinearLayout.LayoutParams(
                    UiHelper.dp(MainActivity.this, 46), UiHelper.dp(MainActivity.this, 46)));
            card.addView(icon);

            LinearLayout col = new LinearLayout(MainActivity.this);
            col.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            cLp.leftMargin = UiHelper.dp(MainActivity.this, 12);
            col.setLayoutParams(cLp);

            TextView nameTv = new TextView(MainActivity.this);
            nameTv.setText(p.name);
            nameTv.setTextColor(UiHelper.TEXT_PRIMARY);
            nameTv.setTextSize(15);
            nameTv.setTypeface(null, Typeface.BOLD);
            col.addView(nameTv);

            TextView countTv = new TextView(MainActivity.this);
            String sub = (p.subtitle != null && !p.subtitle.isEmpty()) ? " • " + p.subtitle : "";
            countTv.setText(getPlaylistMedia(p).size() + " items" + sub);
            countTv.setTextColor(UiHelper.TEXT_SECONDARY);
            countTv.setTextSize(12);
            col.addView(countTv);
            card.addView(col);

            TextView menuBtn = new TextView(MainActivity.this);
            menuBtn.setText("⋮");
            menuBtn.setTextColor(UiHelper.TEXT_SECONDARY);
            menuBtn.setTextSize(20);
            menuBtn.setPadding(UiHelper.dp(MainActivity.this, 10), UiHelper.dp(MainActivity.this, 6),
                    UiHelper.dp(MainActivity.this, 6), UiHelper.dp(MainActivity.this, 6));
            menuBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { showPlaylistMenu(p); }
            });
            card.addView(menuBtn);

            card.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openedPlaylist = p;
                    rebuildSubHeader();
                    rebuildVisibleRows();
                }
            });
            return wrapper;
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
            rebuildSubHeader();
            rebuildVisibleRows();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        bgExecutor.shutdownNow();
        super.onDestroy();
    }
}
