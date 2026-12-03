package com.buddyapps.iplay;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Full settings screen for Video Player, Music/Audio Player, Dolby Atmos,
 * Gestures, and App Theme customization.
 */
public class SettingsActivity extends Activity {
    private static final int REQ_DELETE_MEDIA = 3101;

    private SettingsStore settings;
    private DolbyAudioEngine atmosEngine;
    private IptvStore iptvStore;
    private LinearLayout rootLayout;
    private LinearLayout contentList;
    private final List<VideoItem> pendingDeleteItems = new ArrayList<>();
    private Runnable pendingDeleteUiRefresh = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        settings = new SettingsStore(this);
        atmosEngine = new DolbyAudioEngine(this);
        iptvStore = new IptvStore(this);
        buildUi();
    }

    private void buildUi() {
        UiHelper.applyTheme(this);

        rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        UiHelper.applyRootBackdrop(rootLayout, this);

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        UiHelper.applyGlassDock(topBar, this, false);
        topBar.setPadding(UiHelper.dp(this, 10), UiHelper.dp(this, 36),
                UiHelper.dp(this, 16), UiHelper.dp(this, 12));

        TextView backBtn = new TextView(this);
        backBtn.setText("←");
        backBtn.setTextSize(18);
        backBtn.setTypeface(null, Typeface.BOLD);
        backBtn.setTextColor(UiHelper.TEXT_PRIMARY);
        backBtn.setGravity(Gravity.CENTER);
        backBtn.setBackground(UiHelper.borderedRectPx(
                this, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 18));
        backBtn.setElevation(UiHelper.dp(this, 2));
        LinearLayout.LayoutParams bbLp = new LinearLayout.LayoutParams(
                UiHelper.dp(this, 34), UiHelper.dp(this, 34));
        bbLp.rightMargin = UiHelper.dp(this, 10);
        backBtn.setLayoutParams(bbLp);
        backBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        topBar.addView(backBtn);

        android.widget.ImageView setLogoIv = UiHelper.makeAppLogoView(this, 28);
        LinearLayout.LayoutParams slLp = (LinearLayout.LayoutParams) setLogoIv.getLayoutParams();
        slLp.rightMargin = UiHelper.dp(this, 9);
        setLogoIv.setLayoutParams(slLp);
        topBar.addView(setLogoIv);

        TextView titleTv = new TextView(this);
        titleTv.setText("iPlay Settings");
        titleTv.setTextSize(19);
        titleTv.setTypeface(null, Typeface.BOLD);
        titleTv.setTextColor(UiHelper.TEXT_PRIMARY);
        topBar.addView(titleTv);

        TextView proTag = new TextView(this);
        proTag.setText("PRO");
        proTag.setTextSize(9.5f);
        proTag.setTypeface(null, Typeface.BOLD);
        proTag.setTextColor(UiHelper.contrastTextOn(UiHelper.blendColor(UiHelper.ACCENT, UiHelper.PURPLE, 0.5f)));
        proTag.setBackground(UiHelper.makeGradientPill(
                this, UiHelper.ACCENT, UiHelper.PURPLE, UiHelper.withAlpha(android.graphics.Color.WHITE, 90), 8));
        proTag.setPadding(UiHelper.dp(this, 6), UiHelper.dp(this, 1), UiHelper.dp(this, 6), UiHelper.dp(this, 1));
        LinearLayout.LayoutParams ptLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ptLp.leftMargin = UiHelper.dp(this, 7);
        proTag.setLayoutParams(ptLp);
        topBar.addView(proTag);

        rootLayout.addView(topBar);
        rootLayout.addView(UiHelper.makeDivider(this));

        ScrollView scroll = new ScrollView(this);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        contentList = new LinearLayout(this);
        contentList.setOrientation(LinearLayout.VERTICAL);
        int pad = UiHelper.dp(this, 14);
        contentList.setPadding(pad, pad, pad, UiHelper.dp(this, 28));
        scroll.addView(contentList);
        rootLayout.addView(scroll);

        UiHelper.applySystemBarInsets(rootLayout, topBar, contentList);
        populateSettings();
        setContentView(rootLayout);
        UiHelper.enableFullDisplayWindow(this);
        rootLayout.requestApplyInsets();
    }

    private void populateSettings() {
        contentList.removeAllViews();

        // 0. Friendly Music Sharing (Wi-Fi / Hotspot / Online Room)
        addSectionHeader("Music Sharing (Wi-Fi + Online Room)");
        addActionRow("🎧 Music Sharing Studio",
                "Offline Wi-Fi / Browser Link + 🌐 Online 6-Digit Room Sync (No Bluetooth Needed)",
                new Runnable() {
                    @Override public void run() {
                        PartyShareDialogHelper.showDialog(SettingsActivity.this, null);
                    }
                });

        // 1. Appearance & Theme
        addSectionHeader("Appearance & Theme Studio");
        addActionRow("🎨 App Theme Studio",
                "Current: " + settings.getTheme() + " • Tap for live color swatches (13 themes)",
                new Runnable() {
                    @Override public void run() { showThemeStudioDialog(); }
                });
        addSwitchRow("Show Clock & Battery in Player",
                "Display time and battery inside fullscreen player",
                settings.isShowClockBattery(), new SwitchCb() {
                    @Override public void onToggle(boolean on) { settings.setShowClockBattery(on); }
                });

        // 2. Video Playback
        addSectionHeader("Video Playback");
        addChoiceRow("Auto-Rotation Mode", settings.getRotateMode(), SettingsStore.ROTATE_MODES, new ChoiceCb() {
            @Override public void onPicked(int idx, String val) { settings.setRotateMode(val); }
        });
        final String[] aspectLabels = {"Auto Fit", "Full Screen (Stretch)", "16:9", "4:3"};
        int curAspect = Math.max(0, Math.min(aspectLabels.length - 1, settings.getDefaultAspect()));
        addChoiceRow("Default Aspect Ratio", aspectLabels[curAspect], aspectLabels, new ChoiceCb() {
            @Override public void onPicked(int idx, String val) { settings.setDefaultAspect(idx); }
        });
        final String[] speedLabels = {"0.75x", "1.0x", "1.25x", "1.5x", "2.0x"};
        final float[] speedVals = {0.75f, 1.0f, 1.25f, 1.5f, 2.0f};
        addChoiceRow("Default Playback Speed", settings.getDefaultSpeed() + "x", speedLabels, new ChoiceCb() {
            @Override public void onPicked(int idx, String val) { settings.setDefaultSpeed(speedVals[idx]); }
        });
        addSwitchRow("Resume Playback",
                "Remember last played timestamp for videos",
                settings.isResumeEnabled(), new SwitchCb() {
                    @Override public void onToggle(boolean on) { settings.setResumeEnabled(on); }
                });
        addSwitchRow("Auto-Play Next Video / Song",
                "Continue automatically to next item in folder or playlist",
                settings.isAutoPlayNext(), new SwitchCb() {
                    @Override public void onToggle(boolean on) { settings.setAutoPlayNext(on); }
                });
        addSwitchRow("Auto Pop-up Video (PiP)",
                "Shrink playing video into a floating pop-up window when switching apps",
                settings.isPipEnabled(), new SwitchCb() {
                    @Override public void onToggle(boolean on) { settings.setPipEnabled(on); }
                });

        // 3. Audio, Music & Dolby Atmos
        addSectionHeader("Audio, Music & Dolby Atmos");
        addSwitchRow("Dolby Atmos 7.1 Surround",
                "Enable 7.1 channel wide cinema virtual surround soundstage",
                atmosEngine.isAtmos71Enabled(), new SwitchCb() {
                    @Override public void onToggle(boolean on) {
                        atmosEngine.setAtmos71Enabled(on);
                    }
                });
        addActionRow("Dolby Atmos 7.1 Speaker Setup",
                atmosEngine.getSpeakerSummary() + " • Configure FL/FR/C/LFE/SL/SR/RL/RR",
                new Runnable() {
                    @Override public void run() {
                        DolbyDialogHelper.showSpeakerSetupDialog(
                                SettingsActivity.this, atmosEngine, new Runnable() {
                                    @Override public void run() { populateSettings(); }
                                });
                    }
                });
        addChoiceRow("7.1 Virtual Effect Mode",
                DolbyAudioEngine.VIRTUAL_MODES[atmosEngine.getVirtualModeIndex()],
                DolbyAudioEngine.VIRTUAL_MODES, new ChoiceCb() {
                    @Override public void onPicked(int idx, String val) {
                        atmosEngine.setVirtualModeIndex(idx);
                    }
                });
        addSwitchRow("Digital Studio Mastering (MBC)",
                "3-band dynamic range enhancer & anti-distortion limiter",
                atmosEngine.isStudioMbcEnabled(), new SwitchCb() {
                    @Override public void onToggle(boolean on) {
                        atmosEngine.setStudioMbcEnabled(on);
                    }
                });
        addSwitchRow("Bluetooth 3D Binaural Tuning",
                "Auto-engage Binaural 3D surround & acoustic boost on Bluetooth audio",
                atmosEngine.isBluetoothAtmosBoostEnabled(), new SwitchCb() {
                    @Override public void onToggle(boolean on) {
                        atmosEngine.setBluetoothAtmosBoostEnabled(on);
                    }
                });
        addSwitchRow("Auto-Pause on Bluetooth Disconnect",
                "Automatically pause music/video if Bluetooth headphones disconnect",
                settings.isPauseOnBluetoothDisconnect(), new SwitchCb() {
                    @Override public void onToggle(boolean on) {
                        settings.setPauseOnBluetoothDisconnect(on);
                    }
                });
        addActionRow("Dolby Atmos Studio",
                atmosEngine.getSystemSpatialStatus() + " • EQ, Bass, Night Mode, 3D Reverb",
                new Runnable() {
                    @Override public void run() {
                        DolbyDialogHelper.showDialog(SettingsActivity.this, atmosEngine, 0, new Runnable() {
                            @Override public void run() { populateSettings(); }
                        });
                    }
                });
        addChoiceRow("Preferred Audio Track Language", settings.getPreferredAudioLang(),
                SettingsStore.AUDIO_LANGS, new ChoiceCb() {
                    @Override public void onPicked(int idx, String val) { settings.setPreferredAudioLang(val); }
                });
        addSwitchRow("Background Music Playback",
                "Keep music playing when exiting or minimizing the app (with notification controls)",
                settings.isBackgroundAudio(), new SwitchCb() {
                    @Override public void onToggle(boolean on) {
                        boolean wasZero = settings.isZeroBackgroundBattery();
                        settings.setBackgroundAudio(on);
                        MusicPlaybackService.syncBackgroundPlaySetting(SettingsActivity.this);
                        if (on && wasZero) {
                            Toast.makeText(SettingsActivity.this,
                                    "Zero Background Battery Saver turned off for background audio",
                                    Toast.LENGTH_SHORT).show();
                            populateSettings();
                        }
                    }
                });
        addChoiceRow("Repeat Mode", settings.getRepeatMode(), SettingsStore.REPEAT_MODES, new ChoiceCb() {
            @Override public void onPicked(int idx, String val) { settings.setRepeatMode(val); }
        });
        addSwitchRow("Shuffle Queue",
                "Play music and playlists in shuffled order",
                settings.isShuffle(), new SwitchCb() {
                    @Override public void onToggle(boolean on) { settings.setShuffle(on); }
                });

        // 4. Gestures & Player Controls
        addSectionHeader("Gestures & Controls");
        addSwitchRow("Swipe Brightness & Volume",
                "Swipe left side for brightness, right side for volume",
                settings.isSwipeGestures(), new SwitchCb() {
                    @Override public void onToggle(boolean on) { settings.setSwipeGestures(on); }
                });
        addSwitchRow("Double-Tap to Seek",
                "Double-tap left/right to skip backward or forward",
                settings.isDoubleTapSeek(), new SwitchCb() {
                    @Override public void onToggle(boolean on) { settings.setDoubleTapSeek(on); }
                });
        final String[] stepLabels = {"5 seconds", "10 seconds", "15 seconds", "30 seconds"};
        final int[] stepVals = {5, 10, 15, 30};
        addChoiceRow("Seek / Skip Step", settings.getSeekStepSec() + " seconds", stepLabels, new ChoiceCb() {
            @Override public void onPicked(int idx, String val) { settings.setSeekStepSec(stepVals[idx]); }
        });
        final String[] hideLabels = {"2 seconds", "4 seconds", "6 seconds"};
        final int[] hideVals = {2, 4, 6};
        addChoiceRow("Controls Auto-Hide Delay", settings.getControlsHideSec() + " seconds", hideLabels, new ChoiceCb() {
            @Override public void onPicked(int idx, String val) { settings.setControlsHideSec(hideVals[idx]); }
        });

        // 5. Library, Storage & Battery Saver
        addSectionHeader("Library, Storage & Battery");
        addSwitchRow("Zero Background Battery Saver",
                "Stop playback, timers & audio DSP completely in background (0% idle drain)",
                settings.isZeroBackgroundBattery(), new SwitchCb() {
                    @Override public void onToggle(boolean on) {
                        settings.setZeroBackgroundBattery(on);
                        MusicPlaybackService.syncBackgroundPlaySetting(SettingsActivity.this);
                        if (on) populateSettings();
                    }
                });
        addSwitchRow("Show Short Clips (< 5 sec)",
                "Include very short status/ringtone clips in library",
                settings.isShowShortClips(), new SwitchCb() {
                    @Override public void onToggle(boolean on) { settings.setShowShortClips(on); }
                });
        addSwitchRow("Allow Delete Video & Music",
                "Show Delete option in video and music menus",
                settings.isAllowMediaDelete(), new SwitchCb() {
                    @Override public void onToggle(boolean on) { settings.setAllowMediaDelete(on); }
                });
        addActionRow("Delete Videos or Music",
                "Select and delete video or audio/music files from device",
                new Runnable() {
                    @Override public void run() {
                        if (!settings.isAllowMediaDelete()) {
                            Toast.makeText(SettingsActivity.this,
                                    "Enable 'Allow Delete Video & Music' first", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        showDeleteMediaManager();
                    }
                });
        addActionRow("Rescan Phone Folders",
                "Refresh newly downloaded videos and music files",
                new Runnable() {
                    @Override public void run() {
                        Toast.makeText(SettingsActivity.this, "Scanning storage…", Toast.LENGTH_SHORT).show();
                        MediaRepository.scanCommonFolders(SettingsActivity.this, new Runnable() {
                            @Override public void run() {
                                MediaRepository.markLibraryDirty();
                                runOnUiThread(new Runnable() {
                                    @Override public void run() {
                                        Toast.makeText(SettingsActivity.this, "Media library refreshed", Toast.LENGTH_SHORT).show();
                                    }
                                });
                            }
                        });
                    }
                });
        addActionRow("Clear Resume History",
                "Reset saved playback timestamps for all videos",
                new Runnable() {
                    @Override public void run() {
                        settings.clearSavedPositions();
                        Toast.makeText(SettingsActivity.this, "Resume history cleared", Toast.LENGTH_SHORT).show();
                    }
                });

        // 6. Live IPTV (Indian Channels & Custom Editable M3U URLs)
        addSectionHeader("Live IPTV (India & Custom M3U)");
        String curIptvUrl = iptvStore.getPrimaryUrl();
        int iptvCount = iptvStore.getTotalChannelCount();
        addActionRow("Edit IPTV Source URL(s)",
                (curIptvUrl.isEmpty() ? "No URL set (Deleted)" : curIptvUrl) + " • " + iptvCount + " channels",
                new Runnable() {
                    @Override public void run() { showEditIptvUrlDialog(); }
                });
        addActionRow("Update Indian IPTV Channels",
                "Reload uploaded 1,268-channel playlist & configured custom M3U URLs",
                new Runnable() {
                    @Override public void run() { runIptvSyncInSettings(); }
                });
        addActionRow("Delete IPTV URL & Channels",
                "Remove saved IPTV M3U URL and clear channel list cleanly",
                new Runnable() {
                    @Override public void run() { confirmDeleteIptvSettings(); }
                });
        addActionRow("Restore Uploaded IPTV Playlist (1,268 Channels)",
                "Your complete uploaded Indian IPTV playlist with channel logos",
                new Runnable() {
                    @Override public void run() {
                        iptvStore.restoreDefaultIndiaSource();
                        runIptvSyncInSettings();
                    }
                });

        // 7. App Updates (Direct GitHub Releases)
        addSectionHeader("App Updates (GitHub)");
        addSwitchRow("Auto Update Check (GitHub)",
                "Automatically check skt019/iPlay on GitHub and show update popup when a new APK is published",
                settings.isAutoUpdateEnabled(), new SwitchCb() {
                    @Override public void onToggle(boolean on) {
                        settings.setAutoUpdateEnabled(on);
                        Toast.makeText(SettingsActivity.this,
                                on ? "Auto Update Enabled" : "Auto Update Turned Off",
                                Toast.LENGTH_SHORT).show();
                    }
                });
        addActionRow("Check for Updates Now",
                "Installed: v" + UpdateChecker.getInstalledVersionName(this) + " • Opens official download page in browser",
                new Runnable() {
                    @Override public void run() {
                        UpdateChecker.checkForUpdates(SettingsActivity.this, true);
                    }
                });

        // Compact small-text Developer & Contact Us footer
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fLp.topMargin = UiHelper.dp(this, 20);
        fLp.bottomMargin = UiHelper.dp(this, 8);
        footer.setLayoutParams(fLp);

        LinearLayout devRow = new LinearLayout(this);
        devRow.setOrientation(LinearLayout.HORIZONTAL);
        devRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams drLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        drLp.bottomMargin = UiHelper.dp(this, 4);
        devRow.setLayoutParams(drLp);

        android.widget.ImageView footLogoIv = UiHelper.makeAppLogoView(this, 22);
        LinearLayout.LayoutParams flLp = (LinearLayout.LayoutParams) footLogoIv.getLayoutParams();
        flLp.rightMargin = UiHelper.dp(this, 7);
        footLogoIv.setLayoutParams(flLp);
        devRow.addView(footLogoIv);

        TextView devTv = new TextView(this);
        devTv.setTextSize(10.8f);
        devTv.setTypeface(null, Typeface.BOLD);
        devTv.setTextColor(UiHelper.TEXT_SECONDARY);
        UiHelper.applyDarkRainbowDevText(
                devTv,
                "iPlay v" + UpdateChecker.getInstalledVersionName(this) + "  •  Developer: Santosh Thakur",
                "Santosh Thakur");
        devRow.addView(devTv);
        footer.addView(devRow);

        TextView contactTv = new TextView(this);
        contactTv.setText("Contact Us: skt019@gmail.com");
        contactTv.setTextSize(10);
        contactTv.setTextColor(UiHelper.ACCENT);
        contactTv.setGravity(Gravity.CENTER);
        contactTv.setPadding(0, UiHelper.dp(this, 2), 0, UiHelper.dp(this, 4));
        contactTv.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openContactEmail(); }
        });
        footer.addView(contactTv);
        contentList.addView(footer);
    }

    private void showEditIptvUrlDialog() {
        final EditText et = new EditText(this);
        List<String> urls = iptvStore.getSourceUrls();
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < urls.size(); i++) {
            if (i > 0) cur.append("\n");
            cur.append(urls.get(i));
        }
        et.setText(cur.toString());
        et.setHint(IptvStore.DEFAULT_INDIA_M3U_URL);
        et.setMinLines(2);
        et.setMaxLines(5);
        et.setTextColor(UiHelper.TEXT_PRIMARY);
        et.setHintTextColor(UiHelper.TEXT_SECONDARY);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setPadding(UiHelper.dp(this, 16), UiHelper.dp(this, 10), UiHelper.dp(this, 16), 0);
        wrap.addView(et, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        new AlertDialog.Builder(this)
                .setTitle("Edit / Add IPTV M3U URL(s)")
                .setMessage("One M3U / GitHub Raw URL per line. Clear text to remove.")
                .setView(wrap)
                .setPositiveButton("Save & Update", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        String raw = et.getText() != null ? et.getText().toString().trim() : "";
                        iptvStore.setSingleSourceUrl(raw);
                        if (raw.isEmpty()) {
                            populateSettings();
                            Toast.makeText(SettingsActivity.this, "IPTV URL cleared", Toast.LENGTH_SHORT).show();
                        } else {
                            runIptvSyncInSettings();
                        }
                    }
                })
                .setNeutralButton("Delete URL", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        iptvStore.deleteAllSourcesAndChannels();
                        populateSettings();
                        Toast.makeText(SettingsActivity.this, "IPTV URL & channels deleted", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void runIptvSyncInSettings() {
        Toast.makeText(this, "Updating IPTV channels from URL…", Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            @Override public void run() {
                final IptvStore.SyncResult res = iptvStore.updateFromConfiguredUrlsSync();
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (isFinishing() || isDestroyed()) return;
                        populateSettings();
                        Toast.makeText(SettingsActivity.this, res.message, Toast.LENGTH_LONG).show();
                    }
                });
            }
        }).start();
    }

    private void confirmDeleteIptvSettings() {
        new AlertDialog.Builder(this)
                .setTitle("Delete IPTV URL & Channels?")
                .setMessage("This will remove the saved Indian/custom IPTV URL and clear all downloaded IPTV channels. You can add a new URL or restore defaults anytime.")
                .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        iptvStore.deleteAllSourcesAndChannels();
                        populateSettings();
                        Toast.makeText(SettingsActivity.this, "IPTV URL & channels deleted", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void openContactEmail() {
        try {
            Intent email = new Intent(Intent.ACTION_SENDTO);
            email.setData(Uri.parse("mailto:skt019@gmail.com"));
            email.putExtra(Intent.EXTRA_SUBJECT, "iPlay Feedback");
            startActivity(email);
        } catch (Throwable t) {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("Contact Email", "skt019@gmail.com"));
            }
            Toast.makeText(this, "Contact: skt019@gmail.com (copied)", Toast.LENGTH_LONG).show();
        }
    }

    private void showDeleteMediaManager() {
        Toast.makeText(this, "Loading videos & music…", Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                final MediaRepository.LibraryData lib =
                        MediaRepository.loadLibrary(SettingsActivity.this, true);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        showDeleteMediaDialog(lib);
                    }
                });
            }
        }).start();
    }

    private void showDeleteMediaDialog(final MediaRepository.LibraryData lib) {
        final int[] filterMode = {0}; // 0=All, 1=Videos, 2=Music
        final Set<String> selectedUris = new HashSet<>();
        final AlertDialog[] dlgHolder = new AlertDialog[1];

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(UiHelper.borderedRectPx(
                this, UiHelper.BG_CARD, UiHelper.ACCENT_DIM, 1, 14));
        int pad = UiHelper.dp(this, 14);
        box.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("Delete Videos or Music");
        title.setTextColor(UiHelper.TEXT_PRIMARY);
        title.setTextSize(16);
        title.setTypeface(null, Typeface.BOLD);
        box.addView(title);

        final TextView countTv = new TextView(this);
        countTv.setText("0 selected");
        countTv.setTextColor(UiHelper.ACCENT);
        countTv.setTextSize(11);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.bottomMargin = UiHelper.dp(this, 8);
        countTv.setLayoutParams(cLp);
        box.addView(countTv);

        LinearLayout filterRow = new LinearLayout(this);
        filterRow.setOrientation(LinearLayout.HORIZONTAL);
        String[] filterNames = {"All", "Videos", "Music"};
        final TextView[] filterPills = new TextView[3];
        final LinearLayout itemsBox = new LinearLayout(this);
        itemsBox.setOrientation(LinearLayout.VERTICAL);

        final Runnable refreshList = new Runnable() {
            @Override
            public void run() {
                itemsBox.removeAllViews();
                List<VideoItem> list = new ArrayList<>();
                if (filterMode[0] == 0 || filterMode[0] == 1) list.addAll(lib.recentVideos);
                if (filterMode[0] == 0 || filterMode[0] == 2) list.addAll(lib.recentMusic);

                if (list.isEmpty()) {
                    TextView empty = new TextView(SettingsActivity.this);
                    empty.setText("No files found in this category.");
                    empty.setTextColor(UiHelper.TEXT_SECONDARY);
                    empty.setTextSize(13);
                    empty.setPadding(0, UiHelper.dp(SettingsActivity.this, 20), 0, UiHelper.dp(SettingsActivity.this, 20));
                    empty.setGravity(Gravity.CENTER);
                    itemsBox.addView(empty);
                } else {
                    for (final VideoItem item : list) {
                        LinearLayout row = new LinearLayout(SettingsActivity.this);
                        row.setOrientation(LinearLayout.HORIZONTAL);
                        row.setGravity(Gravity.CENTER_VERTICAL);
                        row.setBackground(UiHelper.borderedRectPx(
                                SettingsActivity.this, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 8));
                        int rp = UiHelper.dp(SettingsActivity.this, 8);
                        row.setPadding(rp, rp, rp, rp);
                        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        rLp.bottomMargin = UiHelper.dp(SettingsActivity.this, 5);
                        row.setLayoutParams(rLp);

                        final CheckBox cb = new CheckBox(SettingsActivity.this);
                        cb.setChecked(selectedUris.contains(item.uriString));
                        cb.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                            @Override
                            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                                if (isChecked) selectedUris.add(item.uriString);
                                else selectedUris.remove(item.uriString);
                                countTv.setText(selectedUris.size() + " selected");
                            }
                        });
                        row.addView(cb);

                        LinearLayout info = new LinearLayout(SettingsActivity.this);
                        info.setOrientation(LinearLayout.VERTICAL);
                        info.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                        TextView nameTv = new TextView(SettingsActivity.this);
                        nameTv.setText(item.title);
                        nameTv.setTextColor(UiHelper.TEXT_PRIMARY);
                        nameTv.setTextSize(13);
                        nameTv.setSingleLine(true);
                        info.addView(nameTv);

                        TextView metaTv = new TextView(SettingsActivity.this);
                        metaTv.setText((item.isAudio ? "MUSIC" : "VIDEO")
                                + " • " + VideoItem.formatDuration(item.durationMs)
                                + " • " + VideoItem.formatSize(item.sizeBytes));
                        metaTv.setTextColor(UiHelper.TEXT_SECONDARY);
                        metaTv.setTextSize(10);
                        info.addView(metaTv);
                        row.addView(info);

                        row.setOnClickListener(new View.OnClickListener() {
                            @Override public void onClick(View v) { cb.toggle(); }
                        });
                        itemsBox.addView(row);
                    }
                }
                countTv.setText(selectedUris.size() + " selected");
            }
        };

        for (int i = 0; i < 3; i++) {
            final int idx = i;
            TextView pill = UiHelper.makePill(this, filterNames[i], i == 0);
            pill.setTextSize(11);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = UiHelper.dp(this, 6);
            pill.setLayoutParams(lp);
            filterPills[i] = pill;
            pill.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    filterMode[0] = idx;
                    for (int j = 0; j < 3; j++) {
                        boolean sel = j == idx;
                        filterPills[j].setTextColor(sel
                                ? (UiHelper.isLightTheme(SettingsActivity.this) ? 0xFFFFFFFF : UiHelper.BG_DARK)
                                : UiHelper.TEXT_SECONDARY);
                        filterPills[j].setBackground(sel
                                ? UiHelper.roundRectPx(SettingsActivity.this, UiHelper.ACCENT, 18)
                                : UiHelper.borderedRectPx(SettingsActivity.this, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 18));
                    }
                    refreshList.run();
                }
            });
            filterRow.addView(pill);
        }
        box.addView(filterRow);

        ScrollView listScroll = new ScrollView(this);
        LinearLayout.LayoutParams lsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiHelper.dp(this, 310));
        lsLp.topMargin = UiHelper.dp(this, 8);
        listScroll.setLayoutParams(lsLp);
        listScroll.addView(itemsBox);
        box.addView(listScroll);

        refreshList.run();

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brLp.topMargin = UiHelper.dp(this, 10);
        btnRow.setLayoutParams(brLp);

        Button cancelBtn = new Button(this);
        cancelBtn.setText("Close");
        cancelBtn.setAllCaps(false);
        cancelBtn.setTextSize(12);
        cancelBtn.setTextColor(UiHelper.TEXT_PRIMARY);
        cancelBtn.setBackground(UiHelper.borderedRectPx(
                this, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 10));
        cancelBtn.setLayoutParams(new LinearLayout.LayoutParams(0, UiHelper.dp(this, 40), 1f));
        cancelBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { if (dlgHolder[0] != null) dlgHolder[0].dismiss(); }
        });
        btnRow.addView(cancelBtn);

        Button delBtn = new Button(this);
        delBtn.setText("Delete Selected");
        delBtn.setAllCaps(false);
        delBtn.setTextSize(12);
        delBtn.setTextColor(0xFFFFFFFF);
        delBtn.setBackground(UiHelper.roundRectPx(this, 0xFFDC2626, 10));
        LinearLayout.LayoutParams dbLp = new LinearLayout.LayoutParams(0, UiHelper.dp(this, 40), 1.4f);
        dbLp.leftMargin = UiHelper.dp(this, 8);
        delBtn.setLayoutParams(dbLp);
        delBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (selectedUris.isEmpty()) {
                    Toast.makeText(SettingsActivity.this, "Select at least one file", Toast.LENGTH_SHORT).show();
                    return;
                }
                final List<VideoItem> targets = new ArrayList<>();
                for (String u : selectedUris) {
                    VideoItem vi = lib.byUri.get(u);
                    if (vi != null) targets.add(vi);
                }
                if (targets.isEmpty()) return;

                new AlertDialog.Builder(SettingsActivity.this)
                        .setTitle("Confirm Delete")
                        .setMessage("Delete " + targets.size() + " selected file(s) from device?")
                        .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                pendingDeleteItems.clear();
                                pendingDeleteItems.addAll(targets);
                                pendingDeleteUiRefresh = new Runnable() {
                                    @Override
                                    public void run() {
                                        for (VideoItem gone : targets) {
                                            lib.recentVideos.remove(gone);
                                            lib.recentMusic.remove(gone);
                                            lib.byUri.remove(gone.uriString);
                                            selectedUris.remove(gone.uriString);
                                        }
                                        refreshList.run();
                                    }
                                };
                                MediaRepository.requestDeleteMedia(
                                        SettingsActivity.this, targets, REQ_DELETE_MEDIA,
                                        new MediaRepository.DeleteCallback() {
                                            @Override
                                            public void onComplete(int deletedCount) {
                                                Toast.makeText(SettingsActivity.this,
                                                        deletedCount > 0 ? "Deleted " + deletedCount + " file(s)" : "Could not delete file(s)",
                                                        Toast.LENGTH_SHORT).show();
                                                if (deletedCount > 0 && pendingDeleteUiRefresh != null) {
                                                    pendingDeleteUiRefresh.run();
                                                }
                                                pendingDeleteItems.clear();
                                            }
                                        });
                            }
                        })
                        .setNegativeButton("Cancel", null)
                        .show();
            }
        });
        btnRow.addView(delBtn);
        box.addView(btnRow);

        AlertDialog dlg = new AlertDialog.Builder(this).setView(box).create();
        dlgHolder[0] = dlg;
        dlg.show();
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_DELETE_MEDIA) {
            if (resultCode == RESULT_OK) {
                MediaRepository.purgeItemsFromPlaylists(this, pendingDeleteItems);
                int cnt = pendingDeleteItems.size();
                if (pendingDeleteUiRefresh != null) pendingDeleteUiRefresh.run();
                Toast.makeText(this, "Deleted " + Math.max(1, cnt) + " file(s)", Toast.LENGTH_SHORT).show();
            }
            pendingDeleteItems.clear();
        }
    }

    private void showThemeStudioDialog() {
        final AlertDialog[] dlgRef = new AlertDialog[1];
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(UiHelper.borderedRectPx(
                this, UiHelper.BG_MODAL, UiHelper.blendColor(UiHelper.BORDER_SUBTLE, UiHelper.ACCENT, 0.35f), 1, 18));
        int p = UiHelper.dp(this, 16);
        root.setPadding(p, p, p, p);

        TextView title = new TextView(this);
        title.setText("🎨 Pro Theme Studio");
        title.setTextSize(17);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextColor(UiHelper.TEXT_PRIMARY);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("Choose a signature backdrop & accent palette");
        sub.setTextSize(12);
        sub.setTextColor(UiHelper.TEXT_SECONDARY);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.topMargin = UiHelper.dp(this, 2);
        sLp.bottomMargin = UiHelper.dp(this, 10);
        sub.setLayoutParams(sLp);
        root.addView(sub);

        ScrollView scroll = new ScrollView(this);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiHelper.dp(this, 360)));
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);

        String activeTheme = settings.getTheme();
        for (final String themeName : SettingsStore.THEMES) {
            boolean isSel = themeName.equals(activeTheme);
            int[] sw = UiHelper.getThemeSwatch(themeName);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setBackground(UiHelper.borderedRectPx(
                    this,
                    isSel ? UiHelper.blendColor(UiHelper.BG_ELEVATED, sw[2], 0.18f) : UiHelper.BG_ELEVATED,
                    isSel ? sw[2] : UiHelper.BORDER_SUBTLE, 1, 13));
            card.setPadding(UiHelper.dp(this, 12), UiHelper.dp(this, 10),
                    UiHelper.dp(this, 12), UiHelper.dp(this, 10));
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cLp.bottomMargin = UiHelper.dp(this, 6);
            card.setLayoutParams(cLp);

            View swatch = new View(this);
            swatch.setBackground(UiHelper.makeGradientPill(
                    this, sw[2], sw[3], android.graphics.Color.argb(120, 255, 255, 255), 16));
            swatch.setLayoutParams(new LinearLayout.LayoutParams(
                    UiHelper.dp(this, 30), UiHelper.dp(this, 30)));
            card.addView(swatch);

            TextView nameTv = new TextView(this);
            nameTv.setText(themeName);
            nameTv.setTextSize(14);
            nameTv.setTypeface(null, isSel ? Typeface.BOLD : Typeface.NORMAL);
            nameTv.setTextColor(UiHelper.TEXT_PRIMARY);
            LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            nLp.leftMargin = UiHelper.dp(this, 12);
            nameTv.setLayoutParams(nLp);
            card.addView(nameTv);

            if (isSel) {
                TextView badge = UiHelper.makeBadge(this, "✓ ACTIVE",
                        UiHelper.withAlpha(sw[2], 45), sw[2]);
                card.addView(badge);
            }
            card.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    settings.setTheme(themeName);
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                    buildUi();
                }
            });
            list.addView(card);
        }
        root.addView(scroll);

        AlertDialog dlg = new AlertDialog.Builder(this).setView(root).create();
        dlgRef[0] = dlg;
        dlg.show();
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
    }

    private void addSectionHeader(String title) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = UiHelper.dp(this, 16);
        lp.bottomMargin = UiHelper.dp(this, 7);
        row.setLayoutParams(lp);

        View bar = new View(this);
        bar.setBackground(UiHelper.makeGradientPill(
                this, UiHelper.ACCENT, UiHelper.PURPLE, android.graphics.Color.TRANSPARENT, 4));
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                UiHelper.dp(this, 4), UiHelper.dp(this, 14));
        bLp.rightMargin = UiHelper.dp(this, 8);
        bar.setLayoutParams(bLp);
        row.addView(bar);

        TextView tv = new TextView(this);
        tv.setText(title.toUpperCase());
        tv.setTextSize(11);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setTextColor(UiHelper.ACCENT);
        row.addView(tv);
        contentList.addView(row);
    }

    private LinearLayout makeRowCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(UiHelper.borderedRectPx(
                this, UiHelper.BG_CARD, UiHelper.BORDER_SUBTLE, 1, 14));
        card.setElevation(UiHelper.dp(this, 2));
        int pad = UiHelper.dp(this, 14);
        card.setPadding(pad, pad, pad, pad);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = UiHelper.dp(this, 7);
        card.setLayoutParams(lp);
        return card;
    }

    private interface SwitchCb { void onToggle(boolean on); }
    private interface ChoiceCb { void onPicked(int idx, String val); }

    private void addRowColorBadge(LinearLayout card, String title) {
        String lo = title != null ? title.toLowerCase() : "";
        String sym = "⚙";
        String c1 = "#38BDF8", c2 = "#2563EB";
        if (lo.contains("music shar")) { sym = "🎧"; c1 = "#EC4899"; c2 = "#8B5CF6"; }
        else if (lo.contains("theme")) { sym = "🎨"; c1 = "#F59E0B"; c2 = "#EC4899"; }
        else if (lo.contains("clock") || lo.contains("battery")) { sym = "🕒"; c1 = "#06B6D4"; c2 = "#3B82F6"; }
        else if (lo.contains("rotat") || lo.contains("aspect") || lo.contains("pip") || lo.contains("speed")) { sym = "🎬"; c1 = "#0EA5E9"; c2 = "#6366F1"; }
        else if (lo.contains("resume") || lo.contains("auto-play")) { sym = "▶"; c1 = "#10B981"; c2 = "#059669"; }
        else if (lo.contains("dolby") || lo.contains("atmos") || lo.contains("binaural") || lo.contains("speaker") || lo.contains("virtual") || lo.contains("mbc")) { sym = "🔊"; c1 = "#8B5CF6"; c2 = "#06B6D4"; }
        else if (lo.contains("bluetooth") || lo.contains("background") || lo.contains("repeat") || lo.contains("audio")) { sym = "♫"; c1 = "#D946EF"; c2 = "#6366F1"; }
        else if (lo.contains("iptv")) { sym = "📺"; c1 = "#EF4444"; c2 = "#F97316"; }
        else if (lo.contains("private") || lo.contains("pin")) { sym = "🔒"; c1 = "#7C3AED"; c2 = "#4F46E5"; }
        else if (lo.contains("update") || lo.contains("github")) { sym = "🚀"; c1 = "#10B981"; c2 = "#0EA5E9"; }
        else if (lo.contains("delete")) { sym = "🗑"; c1 = "#EF4444"; c2 = "#DC2626"; }
        else if (lo.contains("zero")) { sym = "🔋"; c1 = "#22C55E"; c2 = "#0D9488"; }
        else if (lo.contains("short") || lo.contains("subtitle")) { sym = "💬"; c1 = "#FBBF24"; c2 = "#EA580C"; }

        TextView badge = new TextView(this);
        badge.setText(sym);
        badge.setTextSize(15);
        badge.setTextColor(android.graphics.Color.WHITE);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(UiHelper.makeGradientPill(
                this,
                android.graphics.Color.parseColor(c1),
                android.graphics.Color.parseColor(c2),
                UiHelper.withAlpha(android.graphics.Color.WHITE, 95), 11));
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                UiHelper.dp(this, 36), UiHelper.dp(this, 36));
        bLp.rightMargin = UiHelper.dp(this, 12);
        badge.setLayoutParams(bLp);
        card.addView(badge);
    }

    private void addSwitchRow(String title, String sub, boolean checked, final SwitchCb cb) {
        LinearLayout card = makeRowCard();
        addRowColorBadge(card, title);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tTv = new TextView(this);
        tTv.setText(title);
        tTv.setTextColor(UiHelper.TEXT_PRIMARY);
        tTv.setTextSize(14);
        tTv.setTypeface(null, Typeface.BOLD);
        col.addView(tTv);

        TextView sTv = new TextView(this);
        sTv.setText(sub);
        sTv.setTextColor(UiHelper.TEXT_SECONDARY);
        sTv.setTextSize(12);
        col.addView(sTv);
        card.addView(col);

        final Switch sw = new Switch(this);
        sw.setChecked(checked);
        sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                cb.onToggle(isChecked);
            }
        });
        card.addView(sw);
        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { sw.toggle(); }
        });
        contentList.addView(card);
    }

    private void addChoiceRow(final String title, String currentVal, final String[] options, final ChoiceCb cb) {
        LinearLayout card = makeRowCard();
        addRowColorBadge(card, title);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tTv = new TextView(this);
        tTv.setText(title);
        tTv.setTextColor(UiHelper.TEXT_PRIMARY);
        tTv.setTextSize(14);
        tTv.setTypeface(null, Typeface.BOLD);
        col.addView(tTv);

        final TextView vTv = new TextView(this);
        vTv.setText(currentVal);
        vTv.setTextColor(UiHelper.ACCENT);
        vTv.setTextSize(12);
        col.addView(vTv);
        card.addView(col);

        TextView arrow = new TextView(this);
        arrow.setText("›");
        arrow.setTextColor(UiHelper.TEXT_SECONDARY);
        arrow.setTextSize(20);
        card.addView(arrow);

        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new AlertDialog.Builder(SettingsActivity.this)
                        .setTitle(title)
                        .setItems(options, new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                vTv.setText(options[which]);
                                cb.onPicked(which, options[which]);
                            }
                        })
                        .show();
            }
        });
        contentList.addView(card);
    }

    private void addActionRow(String title, String sub, final Runnable action) {
        LinearLayout card = makeRowCard();
        addRowColorBadge(card, title);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tTv = new TextView(this);
        tTv.setText(title);
        tTv.setTextColor(UiHelper.TEXT_PRIMARY);
        tTv.setTextSize(14);
        tTv.setTypeface(null, Typeface.BOLD);
        col.addView(tTv);

        TextView sTv = new TextView(this);
        sTv.setText(sub);
        sTv.setTextColor(UiHelper.TEXT_SECONDARY);
        sTv.setTextSize(12);
        col.addView(sTv);
        card.addView(col);

        TextView arrow = new TextView(this);
        arrow.setText("›");
        arrow.setTextColor(UiHelper.ACCENT);
        arrow.setTextSize(20);
        card.addView(arrow);

        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { action.run(); }
        });
        contentList.addView(card);
    }
}
