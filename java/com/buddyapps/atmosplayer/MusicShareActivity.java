package com.buddyapps.atmosplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * Dedicated Full-Screen Music Sharing Studio (v9.4 — Zero AlertDialog Keyboard Issues):
 *  1) JOIN FRIEND RIGHT AT TOP:
 *     - Giant 6-digit Room Code input box (instant numeric keyboard) + Join button
 *     - Auto-discovered Offline Wi-Fi / Hotspot hosts + manual IP input
 *  2) SHARE MY MUSIC BELOW:
 *     - 1-Tap Online 6-Digit Room Code (worldwide over Mobile Data/Wi-Fi via MQTT + Catbox/Temp.sh)
 *     - 1-Tap Offline Wi-Fi / Browser Player Link (works in iPlay OR Chrome/Safari without Internet)
 */
public class MusicShareActivity extends Activity {

    private PartySyncManager mgr;
    private final List<VideoItem> allMusic = new ArrayList<>();
    private List<VideoItem> callerPlaylist = new ArrayList<>();
    private int callerIdx = 0;

    private TextView nowPlayingTv;
    private TextView statusTv;
    private TextView logTv;
    private TextView roomCodeBanner;
    private LinearLayout onlineInviteRow;
    private LinearLayout wifiShareInviteRow;
    private LinearLayout hostCtrlRow;
    private Button playPauseBtn;
    private Button stopBtn;
    private LinearLayout discoveredContainer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        UiHelper.applyTheme(this);
        mgr = PartyShareDialogHelper.getSharedManager(this);
        List<VideoItem> passed = PartyShareDialogHelper.consumePendingList();
        if (passed != null && !passed.isEmpty()) {
            callerPlaylist = new ArrayList<>(passed);
            allMusic.addAll(passed);
        }
        callerIdx = PartyShareDialogHelper.consumePendingIndex();

        buildUi();

        if (allMusic.isEmpty()) {
            new Thread(new Runnable() {
                @Override public void run() {
                    try {
                        MediaRepository.LibraryData lib = MediaRepository.loadLibrary(MusicShareActivity.this, false);
                        if (lib != null && lib.allMusic != null && !lib.allMusic.isEmpty()) {
                            runOnUiThread(new Runnable() {
                                @Override public void run() { allMusic.addAll(lib.allMusic); }
                            });
                        }
                    } catch (Throwable ignored) {}
                }
            }).start();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (mgr != null && !mgr.isHost() && !mgr.isGuest()) {
            mgr.startDiscovery();
        }
    }

    @Override
    protected void onDestroy() {
        if (mgr != null) {
            mgr.stopDiscovery();
            mgr.setListener(null);
        }
        super.onDestroy();
    }

    private void buildUi() {
        LinearLayout rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        UiHelper.applyRootBackdrop(rootLayout, this);

        // Top Bar
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        UiHelper.applyGlassDock(topBar, this, false);
        topBar.setPadding(UiHelper.dp(this, 10), UiHelper.dp(this, 36),
                UiHelper.dp(this, 14), UiHelper.dp(this, 12));

        TextView backBtn = new TextView(this);
        backBtn.setText("←");
        backBtn.setTextSize(18);
        backBtn.setTypeface(null, Typeface.BOLD);
        backBtn.setTextColor(UiHelper.TEXT_PRIMARY);
        backBtn.setGravity(Gravity.CENTER);
        backBtn.setBackground(UiHelper.borderedRectPx(
                this, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 18));
        LinearLayout.LayoutParams bbLp = new LinearLayout.LayoutParams(
                UiHelper.dp(this, 34), UiHelper.dp(this, 34));
        bbLp.rightMargin = UiHelper.dp(this, 10);
        backBtn.setLayoutParams(bbLp);
        backBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        topBar.addView(backBtn);

        TextView ico = new TextView(this);
        ico.setText("🎧");
        ico.setTextSize(17);
        ico.setGravity(Gravity.CENTER);
        ico.setBackground(UiHelper.makeGradientPill(
                this, Color.parseColor("#EC4899"), Color.parseColor("#6366F1"),
                Color.argb(110, 255, 255, 255), 11));
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(
                UiHelper.dp(this, 34), UiHelper.dp(this, 34));
        iLp.rightMargin = UiHelper.dp(this, 10);
        ico.setLayoutParams(iLp);
        topBar.addView(ico);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView titleTv = new TextView(this);
        titleTv.setText("Music Share Studio");
        titleTv.setTextSize(18);
        titleTv.setTypeface(null, Typeface.BOLD);
        titleTv.setTextColor(UiHelper.TEXT_PRIMARY);
        titleCol.addView(titleTv);

        nowPlayingTv = new TextView(this);
        nowPlayingTv.setTextSize(11.5f);
        nowPlayingTv.setTextColor(UiHelper.ACCENT);
        nowPlayingTv.setSingleLine(true);
        nowPlayingTv.setEllipsize(TextUtils.TruncateAt.END);
        titleCol.addView(nowPlayingTv);
        topBar.addView(titleCol);
        rootLayout.addView(topBar);
        rootLayout.addView(UiHelper.makeDivider(this));

        ScrollView scroll = new ScrollView(this);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int pad = UiHelper.dp(this, 14);
        body.setPadding(pad, pad, pad, UiHelper.dp(this, 28));
        scroll.addView(body);
        rootLayout.addView(scroll);

        // Live Status Card
        statusTv = new TextView(this);
        statusTv.setTextColor(Color.parseColor("#6EE7B7"));
        statusTv.setTextSize(12.5f);
        statusTv.setTypeface(null, Typeface.BOLD);
        statusTv.setPadding(UiHelper.dp(this, 14), UiHelper.dp(this, 11),
                UiHelper.dp(this, 14), UiHelper.dp(this, 11));
        statusTv.setBackground(UiHelper.borderedRectPx(
                this, UiHelper.BG_ELEVATED, UiHelper.blendColor(UiHelper.BORDER_SUBTLE, UiHelper.ACCENT, 0.3f), 1, 14));
        body.addView(statusTv);

        // =====================================================================
        // CARD 1 (AT VERY TOP!): JOIN FRIEND'S MUSIC (6-DIGIT CODE INPUT + WI-FI)
        // =====================================================================
        LinearLayout joinCard = makeSectionCard("#059669", "🎧 Join Friend's Music (Code Daalein)");
        body.addView(joinCard);

        TextView codeHintTv = new TextView(this);
        codeHintTv.setText("Friend se mila 6-Digit Online Code yahan daalein:");
        codeHintTv.setTextColor(UiHelper.TEXT_SECONDARY);
        codeHintTv.setTextSize(11.5f);
        joinCard.addView(codeHintTv);

        LinearLayout codeRow = new LinearLayout(this);
        codeRow.setOrientation(LinearLayout.HORIZONTAL);
        codeRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams crLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        crLp.topMargin = UiHelper.dp(this, 6);
        codeRow.setLayoutParams(crLp);

        final EditText roomInput = new EditText(this);
        roomInput.setHint("Enter 6-Digit Code (e.g. 482915)");
        roomInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        roomInput.setFilters(new InputFilter[]{new InputFilter.LengthFilter(10)});
        roomInput.setTextColor(UiHelper.TEXT_PRIMARY);
        roomInput.setHintTextColor(UiHelper.TEXT_SECONDARY);
        roomInput.setTextSize(15);
        roomInput.setTypeface(null, Typeface.BOLD);
        roomInput.setSingleLine(true);
        roomInput.setBackground(UiHelper.borderedRectPx(
                this, UiHelper.BG_ELEVATED, Color.parseColor("#10B981"), 1, 12));
        roomInput.setPadding(UiHelper.dp(this, 12), UiHelper.dp(this, 11),
                UiHelper.dp(this, 12), UiHelper.dp(this, 11));
        LinearLayout.LayoutParams riLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        riLp.rightMargin = UiHelper.dp(this, 8);
        codeRow.addView(roomInput, riLp);

        Button joinOnlineBtn = makeGradBtn("▶ JOIN", "#059669", "#10B981");
        joinOnlineBtn.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        codeRow.addView(joinOnlineBtn);
        joinCard.addView(codeRow);

        // Nearby Wi-Fi / Hotspot Join Section inside Card 1
        LinearLayout wifiScanHdr = new LinearLayout(this);
        wifiScanHdr.setOrientation(LinearLayout.HORIZONTAL);
        wifiScanHdr.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams wshLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wshLp.topMargin = UiHelper.dp(this, 12);
        wifiScanHdr.setLayoutParams(wshLp);

        TextView nearbyTv = new TextView(this);
        nearbyTv.setText("📶 Offline Wi-Fi / Hotspot Nearby:");
        nearbyTv.setTextColor(UiHelper.TEXT_PRIMARY);
        nearbyTv.setTextSize(12);
        nearbyTv.setTypeface(null, Typeface.BOLD);
        nearbyTv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        wifiScanHdr.addView(nearbyTv);

        Button scanBtn = makeGradBtn("🔍 Scan", "#0284C7", "#2563EB");
        scanBtn.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        wifiScanHdr.addView(scanBtn);
        joinCard.addView(wifiScanHdr);

        discoveredContainer = new LinearLayout(this);
        discoveredContainer.setOrientation(LinearLayout.VERTICAL);
        discoveredContainer.setPadding(0, UiHelper.dp(this, 6), 0, 0);
        joinCard.addView(discoveredContainer);

        LinearLayout ipRow = new LinearLayout(this);
        ipRow.setOrientation(LinearLayout.HORIZONTAL);
        ipRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams irLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        irLp.topMargin = UiHelper.dp(this, 6);
        ipRow.setLayoutParams(irLp);

        final EditText ipInput = new EditText(this);
        ipInput.setHint("Ya Wi-Fi IP daalein (192.168.43.1)");
        ipInput.setTextColor(UiHelper.TEXT_PRIMARY);
        ipInput.setHintTextColor(UiHelper.TEXT_SECONDARY);
        ipInput.setTextSize(12.5f);
        ipInput.setSingleLine(true);
        ipInput.setBackground(UiHelper.borderedRectPx(
                this, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 10));
        ipInput.setPadding(UiHelper.dp(this, 10), UiHelper.dp(this, 9),
                UiHelper.dp(this, 10), UiHelper.dp(this, 9));
        ipRow.addView(ipInput, riLp);

        Button joinIpBtn = makeGradBtn("Join IP", "#0F766E", "#0EA5E9");
        joinIpBtn.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        ipRow.addView(joinIpBtn);
        joinCard.addView(ipRow);

        // =====================================================================
        // CARD 2: SHARE MY MUSIC (HOST: ONLINE 6-DIGIT CODE + OFFLINE WI-FI)
        // =====================================================================
        LinearLayout hostCard = makeSectionCard("#6366F1", "📡 Share My Music (Host)");
        body.addView(hostCard);

        LinearLayout hostModeRow = new LinearLayout(this);
        hostModeRow.setOrientation(LinearLayout.HORIZONTAL);
        Button startOnlineBtn = makeGradBtn("🌐 Online Code", "#7C3AED", "#EC4899");
        Button startWifiBtn = makeGradBtn("📶 Wi-Fi / Browser", "#0284C7", "#6366F1");
        LinearLayout.LayoutParams hmLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        hmLp.setMargins(UiHelper.dp(this, 3), 0, UiHelper.dp(this, 3), 0);
        hostModeRow.addView(startOnlineBtn, hmLp);
        hostModeRow.addView(startWifiBtn, hmLp);
        hostCard.addView(hostModeRow);

        LinearLayout hostToolRow = new LinearLayout(this);
        hostToolRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams htrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        htrLp.topMargin = UiHelper.dp(this, 6);
        hostToolRow.setLayoutParams(htrLp);
        Button pickSongBtn = makeGradBtn("🎵 Pick Another Song", "#334155", "#1E293B");
        Button hotspotBtn = makeGradBtn("📶 Wi-Fi / Hotspot", "#1E293B", "#0F766E");
        hostToolRow.addView(pickSongBtn, hmLp);
        hostToolRow.addView(hotspotBtn, hmLp);
        hostCard.addView(hostToolRow);

        roomCodeBanner = new TextView(this);
        roomCodeBanner.setTextColor(Color.WHITE);
        roomCodeBanner.setTextSize(19);
        roomCodeBanner.setTypeface(null, Typeface.BOLD);
        roomCodeBanner.setGravity(Gravity.CENTER);
        roomCodeBanner.setPadding(UiHelper.dp(this, 12), UiHelper.dp(this, 12),
                UiHelper.dp(this, 12), UiHelper.dp(this, 12));
        LinearLayout.LayoutParams rcbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rcbLp.topMargin = UiHelper.dp(this, 10);
        roomCodeBanner.setLayoutParams(rcbLp);
        roomCodeBanner.setBackground(UiHelper.makeGradientCard(
                this, Color.parseColor("#312E81"), Color.parseColor("#581C87"),
                Color.parseColor("#A78BFA"), 1, 14));
        roomCodeBanner.setVisibility(View.GONE);
        hostCard.addView(roomCodeBanner);

        onlineInviteRow = new LinearLayout(this);
        onlineInviteRow.setOrientation(LinearLayout.HORIZONTAL);
        Button shareOnlineBtn = makeGradBtn("📤 Share Code", "#059669", "#10B981");
        Button copyOnlineBtn = makeGradBtn("📋 Copy Code", "#334155", "#1E293B");
        onlineInviteRow.addView(shareOnlineBtn, hmLp);
        onlineInviteRow.addView(copyOnlineBtn, hmLp);
        onlineInviteRow.setVisibility(View.GONE);
        hostCard.addView(onlineInviteRow);

        wifiShareInviteRow = new LinearLayout(this);
        wifiShareInviteRow.setOrientation(LinearLayout.HORIZONTAL);
        Button shareWifiBtn = makeGradBtn("📤 Share Browser Link", "#059669", "#10B981");
        Button copyWifiBtn = makeGradBtn("📋 Copy Link", "#334155", "#1E293B");
        wifiShareInviteRow.addView(shareWifiBtn, hmLp);
        wifiShareInviteRow.addView(copyWifiBtn, hmLp);
        wifiShareInviteRow.setVisibility(View.GONE);
        hostCard.addView(wifiShareInviteRow);

        hostCtrlRow = new LinearLayout(this);
        hostCtrlRow.setOrientation(LinearLayout.HORIZONTAL);
        hostCtrlRow.setLayoutParams(htrLp);
        Button prevBtn = makeGradBtn("⏮ Prev", "#1E293B", "#334155");
        playPauseBtn = makeGradBtn("⏯ Pause All", "#0D9488", "#0EA5E9");
        Button nextBtn = makeGradBtn("⏭ Next", "#1E293B", "#334155");
        LinearLayout.LayoutParams c3Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        c3Lp.setMargins(UiHelper.dp(this, 2), 0, UiHelper.dp(this, 2), 0);
        hostCtrlRow.addView(prevBtn, c3Lp);
        hostCtrlRow.addView(playPauseBtn, c3Lp);
        hostCtrlRow.addView(nextBtn, c3Lp);
        hostCard.addView(hostCtrlRow);

        stopBtn = makeGradBtn("⏹ Stop Sharing / Disconnect", "#DC2626", "#991B1B");
        LinearLayout.LayoutParams stpLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stpLp.topMargin = UiHelper.dp(this, 10);
        stopBtn.setLayoutParams(stpLp);
        body.addView(stopBtn);

        logTv = new TextView(this);
        logTv.setTextColor(UiHelper.TEXT_SECONDARY);
        logTv.setTextSize(11.5f);
        logTv.setPadding(0, UiHelper.dp(this, 8), 0, 0);
        body.addView(logTv);

        UiHelper.applySystemBarInsets(rootLayout, topBar, body);
        setContentView(rootLayout);
        UiHelper.enableFullDisplayWindow(this);
        rootLayout.requestApplyInsets();

        // Listeners
        mgr.setListener(new PartySyncManager.Listener() {
            @Override public void onStateChanged() { refreshState(); }
            @Override public void onHostsDiscovered(List<PartySyncManager.DiscoveredHost> hosts) { renderHosts(hosts); }
            @Override public void onLog(String msg) { logTv.setText(msg); }
        });

        joinOnlineBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String code = roomInput.getText().toString().trim();
                if (code.length() < 4) {
                    Toast.makeText(MusicShareActivity.this, "Friend ka 6-digit code daalein", Toast.LENGTH_SHORT).show();
                    return;
                }
                mgr.joinOnlineRoom(code);
            }
        });
        scanBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                mgr.startDiscovery();
                logTv.setText("🔍 Scanning Wi-Fi & Hotspot hosts...");
            }
        });
        joinIpBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String ip = ipInput.getText().toString().trim();
                if (ip.isEmpty()) ip = "192.168.43.1";
                mgr.joinHost(ip, PartySyncManager.HTTP_PORT);
            }
        });
        startOnlineBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                mgr.startOnlineHost(callerPlaylist, callerIdx);
                refreshState();
            }
        });
        startWifiBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                mgr.startWifiHost(callerPlaylist, callerIdx);
                refreshState();
            }
        });
        pickSongBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showSongPicker(); }
        });
        hotspotBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try { startActivity(new Intent(Settings.ACTION_WIRELESS_SETTINGS)); }
                catch (Throwable t) { try { startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS)); } catch (Throwable ignored) {} }
            }
        });
        shareOnlineBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String c = mgr.getOnlineRoomCode();
                if (!c.isEmpty()) shareText("🌐 Join my iPlay Online Music Party!\nOpen iPlay → Music Share → Enter Code: " + c);
            }
        });
        copyOnlineBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String c = mgr.getOnlineRoomCode();
                if (!c.isEmpty()) copyText("iPlay Code", c);
            }
        });
        shareWifiBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String u = mgr.getShareWebUrl();
                if (!u.isEmpty()) shareText("🎵 Join my iPlay Wi-Fi Music Party!\nOpen in Browser or iPlay:\n" + u);
            }
        });
        copyWifiBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String u = mgr.getShareWebUrl();
                if (!u.isEmpty()) copyText("iPlay Wi-Fi Link", u);
            }
        });
        prevBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { mgr.prevHostTrack(); } });
        playPauseBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { mgr.toggleHostPlayPause(); } });
        nextBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { mgr.nextHostTrack(); } });
        stopBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                mgr.stopAll();
                refreshState();
            }
        });

        refreshState();
        renderHosts(new ArrayList<PartySyncManager.DiscoveredHost>());
    }

    private void refreshState() {
        MusicPlaybackService svc = MusicPlaybackService.getInstance();
        boolean hasSvc = svc != null && svc.hasQueue();
        boolean hasCaller = callerPlaylist != null && !callerPlaylist.isEmpty() && callerIdx >= 0;
        if (hasSvc) {
            nowPlayingTv.setText("▶ Now Playing: " + svc.getCurrentTitle());
        } else if (hasCaller) {
            int idx = Math.max(0, Math.min(callerPlaylist.size() - 1, callerIdx));
            String t = callerPlaylist.get(idx).title != null ? callerPlaylist.get(idx).title : "Playing Track";
            nowPlayingTv.setText("▶ Active in Player: " + t);
        } else {
            nowPlayingTv.setText("Play any song in iPlay -> syncs live!");
        }

        statusTv.setText(mgr.getStatusText());

        boolean showOnline = mgr.isHost() && mgr.isOnlineMode() && !mgr.getOnlineRoomCode().isEmpty();
        roomCodeBanner.setVisibility(showOnline ? View.VISIBLE : View.GONE);
        onlineInviteRow.setVisibility(showOnline ? View.VISIBLE : View.GONE);
        if (showOnline) roomCodeBanner.setText("ROOM CODE:  " + mgr.getOnlineRoomCode());

        boolean showWifi = mgr.isHost() && !mgr.isOnlineMode() && !mgr.getLocalIpAddress().isEmpty();
        wifiShareInviteRow.setVisibility(showWifi ? View.VISIBLE : View.GONE);

        hostCtrlRow.setVisibility(mgr.isHost() ? View.VISIBLE : View.GONE);
        stopBtn.setVisibility((mgr.isHost() || mgr.isGuest()) ? View.VISIBLE : View.GONE);
        playPauseBtn.setText(mgr.isHostPlayingNow() ? "⏸ Pause All" : "▶ Play All");
    }

    private void renderHosts(List<PartySyncManager.DiscoveredHost> hosts) {
        discoveredContainer.removeAllViews();
        if (hosts.isEmpty()) {
            TextView tv = new TextView(this);
            String ip = mgr.getLocalIpAddress();
            tv.setText(ip.isEmpty()
                    ? "Wi-Fi / Hotspot abhi OFF hai (Online 6-Digit Code se share karein ya Hotspot ON karein)."
                    : "Nearby Wi-Fi Hosts scan ho raha hai…");
            tv.setTextColor(UiHelper.TEXT_SECONDARY);
            tv.setTextSize(11);
            discoveredContainer.addView(tv);
            return;
        }
        for (final PartySyncManager.DiscoveredHost h : hosts) {
            Button b = makeGradBtn("▶ Join Wi-Fi: " + h.hostName + " • " + h.trackTitle, "#059669", "#10B981");
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { mgr.joinHost(h.ip, h.port); }
            });
            discoveredContainer.addView(b);
        }
    }

    private void showSongPicker() {
        if (allMusic.isEmpty()) {
            Toast.makeText(this, "Music library load ho rahi hai…", Toast.LENGTH_SHORT).show();
            return;
        }
        int limit = Math.min(allMusic.size(), 80);
        String[] labels = new String[limit];
        for (int i = 0; i < limit; i++) {
            VideoItem it = allMusic.get(i);
            labels[i] = (it.title != null ? it.title : it.displayName)
                    + (it.artist != null && !it.artist.isEmpty() ? " — " + it.artist : "");
        }
        new AlertDialog.Builder(this)
                .setTitle("Kaunsa Gana Share Karein?")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        boolean useOnline = mgr.isHost() ? mgr.isOnlineMode() : mgr.getLocalIpAddress().isEmpty();
                        mgr.startHost(allMusic, which, useOnline);
                        refreshState();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private LinearLayout makeSectionCard(String accentHex, String headerTitle) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        int ac = Color.parseColor(accentHex);
        card.setBackground(UiHelper.borderedRectPx(
                this, UiHelper.BG_CARD, UiHelper.blendColor(UiHelper.BORDER_SUBTLE, ac, 0.45f), 1, 16));
        card.setElevation(UiHelper.dp(this, 3));
        card.setPadding(UiHelper.dp(this, 14), UiHelper.dp(this, 12),
                UiHelper.dp(this, 14), UiHelper.dp(this, 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = UiHelper.dp(this, 12);
        card.setLayoutParams(lp);

        TextView hdr = new TextView(this);
        hdr.setText(headerTitle);
        hdr.setTextColor(UiHelper.TEXT_PRIMARY);
        hdr.setTextSize(15);
        hdr.setTypeface(null, Typeface.BOLD);
        hdr.setPadding(0, 0, 0, UiHelper.dp(this, 8));
        card.addView(hdr);
        return card;
    }

    private Button makeGradBtn(String text, String c1, String c2) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(12.5f);
        b.setTypeface(null, Typeface.BOLD);
        b.setPadding(UiHelper.dp(this, 12), UiHelper.dp(this, 10),
                UiHelper.dp(this, 12), UiHelper.dp(this, 10));
        GradientDrawable gd = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{Color.parseColor(c1), Color.parseColor(c2)});
        gd.setCornerRadius(UiHelper.dp(this, 12));
        gd.setStroke(UiHelper.dp(this, 1), Color.argb(75, 255, 255, 255));
        b.setBackground(gd);
        return b;
    }

    private void shareText(String msg) {
        try {
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_TEXT, msg);
            startActivity(Intent.createChooser(send, "Share Music Invite"));
        } catch (Throwable e) {
            Toast.makeText(this, "Share failed: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void copyText(String label, String txt) {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText(label, txt));
                Toast.makeText(this, "Copied: " + txt, Toast.LENGTH_SHORT).show();
            }
        } catch (Throwable ignored) {}
    }
}
