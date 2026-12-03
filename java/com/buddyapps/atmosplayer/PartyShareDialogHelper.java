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
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * Friendly Multi-Device Music Sharing UI (v9.3 — Zero Bluetooth):
 *  - Mode 1: Offline Wi-Fi / Hotspot + Any Browser Web Player (http://<ip>:18765/)
 *  - Mode 2: Online 6-Digit Party Room Code (works anywhere over 4G/5G Mobile Data or separate Wi-Fi)
 */
public final class PartyShareDialogHelper {

    private static PartySyncManager sharedManager;
    private static int selectedTab = 0; // 0 = Offline Wi-Fi, 1 = Online Room

    private PartyShareDialogHelper() {}

    public static synchronized PartySyncManager getSharedManager(Activity act) {
        if (sharedManager == null) {
            sharedManager = new PartySyncManager(act.getApplicationContext());
        }
        return sharedManager;
    }

    public static void showDialog(final Activity act, final List<VideoItem> allMusicInput) {
        showDialog(act, allMusicInput, 0);
    }

    public static void showDialog(final Activity act, final List<VideoItem> allMusicInput, final int activeIdxHint) {
        if (act == null || act.isFinishing() || act.isDestroyed()) return;
        final List<VideoItem> allMusic = new ArrayList<>();
        if (allMusicInput != null) allMusic.addAll(allMusicInput);
        final PartySyncManager mgr = getSharedManager(act);
        if (mgr.isOnlineMode()) selectedTab = 1;

        ScrollView scroll = new ScrollView(act);
        scroll.setBackground(UiHelper.borderedRectPx(
                act, UiHelper.BG_MODAL, UiHelper.blendColor(UiHelper.BORDER_SUBTLE, UiHelper.ACCENT, 0.35f), 1, 18));

        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(act, 16);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root);

        // Friendly Colorful Header
        LinearLayout hdrRow = new LinearLayout(act);
        hdrRow.setOrientation(LinearLayout.HORIZONTAL);
        hdrRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView icoBadge = new TextView(act);
        icoBadge.setText("🎧");
        icoBadge.setTextSize(19);
        icoBadge.setGravity(Gravity.CENTER);
        icoBadge.setBackground(UiHelper.makeGradientPill(
                act, Color.parseColor("#EC4899"), Color.parseColor("#6366F1"),
                Color.argb(120, 255, 255, 255), 12));
        LinearLayout.LayoutParams ibLp = new LinearLayout.LayoutParams(dp(act, 38), dp(act, 38));
        ibLp.rightMargin = dp(act, 10);
        icoBadge.setLayoutParams(ibLp);
        hdrRow.addView(icoBadge);

        LinearLayout hdrCol = new LinearLayout(act);
        hdrCol.setOrientation(LinearLayout.VERTICAL);
        TextView titleTv = new TextView(act);
        titleTv.setText("Share Music Together");
        titleTv.setTextColor(UiHelper.TEXT_PRIMARY);
        titleTv.setTextSize(17);
        titleTv.setTypeface(null, Typeface.BOLD);
        hdrCol.addView(titleTv);

        final TextView nowPlayingTv = new TextView(act);
        nowPlayingTv.setTextColor(UiHelper.ACCENT);
        nowPlayingTv.setTextSize(11.5f);
        nowPlayingTv.setSingleLine(true);
        hdrCol.addView(nowPlayingTv);
        hdrRow.addView(hdrCol);
        root.addView(hdrRow);

        // Live Status Card
        final TextView statusTv = new TextView(act);
        statusTv.setTextColor(Color.parseColor("#6EE7B7"));
        statusTv.setTextSize(12);
        statusTv.setPadding(dp(act, 12), dp(act, 10), dp(act, 12), dp(act, 10));
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        stLp.topMargin = dp(act, 10);
        statusTv.setLayoutParams(stLp);
        statusTv.setBackground(UiHelper.borderedRectPx(
                act, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 12));
        root.addView(statusTv);

        // Load library songs in background if opened from Settings with null/empty list
        if (allMusic.isEmpty()) {
            new Thread(new Runnable() {
                @Override public void run() {
                    try {
                        MediaRepository.LibraryData lib = MediaRepository.loadLibrary(act, false);
                        if (lib != null && lib.allMusic != null && !lib.allMusic.isEmpty()) {
                            allMusic.addAll(lib.allMusic);
                        }
                    } catch (Throwable ignored) {}
                }
            }).start();
        }

        // Mode Switcher Pills: [ 📶 Offline Wi-Fi / Browser ]  [ 🌐 Online Party Code ]
        LinearLayout tabRow = new LinearLayout(act);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        trLp.topMargin = dp(act, 10);
        tabRow.setLayoutParams(trLp);

        final Button tabWifiBtn = makeGradBtn(act, "📶 Offline Wi-Fi", "#0284C7", "#2563EB");
        final Button tabOnlineBtn = makeGradBtn(act, "🌐 Online Room", "#1E293B", "#1E293B");
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tLp.setMargins(dp(act, 3), 0, dp(act, 3), 0);
        tabRow.addView(tabWifiBtn, tLp);
        tabRow.addView(tabOnlineBtn, tLp);
        root.addView(tabRow);

        // ---------------------------------------------------------------------
        // PANEL 0: Offline Wi-Fi / Hotspot + Built-in Browser Sync Player
        // ---------------------------------------------------------------------
        final LinearLayout wifiPanel = new LinearLayout(act);
        wifiPanel.setOrientation(LinearLayout.VERTICAL);
        wifiPanel.setPadding(0, dp(act, 8), 0, 0);
        root.addView(wifiPanel);

        TextView wifiTip = new TextView(act);
        wifiTip.setText("• Same Wi-Fi ya Hotspot connect karke niche 'Share Playing Song' dabayein.\n• Friend phone iPlay app ya Chrome Browser se link kholke sun sakta hai (Bina Internet!).");
        wifiTip.setTextColor(UiHelper.TEXT_SECONDARY);
        wifiTip.setTextSize(11);
        wifiTip.setPadding(0, 0, 0, dp(act, 8));
        wifiPanel.addView(wifiTip);

        final Button startWifiBtn = makeGradBtn(act, "📡 Share Playing Song on Wi-Fi", "#0EA5E9", "#6366F1");
        wifiPanel.addView(startWifiBtn);

        final LinearLayout wifiShareInviteRow = new LinearLayout(act);
        wifiShareInviteRow.setOrientation(LinearLayout.HORIZONTAL);
        Button shareWifiLinkBtn = makeGradBtn(act, "📤 Share Browser Link", "#059669", "#10B981");
        Button copyWifiLinkBtn = makeGradBtn(act, "📋 Copy Link", "#334155", "#1E293B");
        LinearLayout.LayoutParams halfLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        halfLp.setMargins(dp(act, 3), dp(act, 4), dp(act, 3), 0);
        wifiShareInviteRow.addView(shareWifiLinkBtn, halfLp);
        wifiShareInviteRow.addView(copyWifiLinkBtn, halfLp);
        wifiShareInviteRow.setVisibility(View.GONE);
        wifiPanel.addView(wifiShareInviteRow);

        LinearLayout wifiUtilRow = new LinearLayout(act);
        wifiUtilRow.setOrientation(LinearLayout.HORIZONTAL);
        Button pickWifiSongBtn = makeGradBtn(act, "🎵 Pick Song", "#334155", "#1E293B");
        Button scanWifiBtn = makeGradBtn(act, "🔍 Scan Hosts", "#1D4ED8", "#2563EB");
        Button hotspotSettingsBtn = makeGradBtn(act, "📶 Hotspot/Wi-Fi", "#0F766E", "#0D9488");
        LinearLayout.LayoutParams thirdLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        thirdLp.setMargins(dp(act, 2), dp(act, 6), dp(act, 2), 0);
        wifiUtilRow.addView(pickWifiSongBtn, thirdLp);
        wifiUtilRow.addView(scanWifiBtn, thirdLp);
        wifiUtilRow.addView(hotspotSettingsBtn, thirdLp);
        wifiPanel.addView(wifiUtilRow);

        TextView discHdr = new TextView(act);
        discHdr.setText("Nearby Wi-Fi / Hotspot Hosts (Tap to Join):");
        discHdr.setTextColor(UiHelper.TEXT_PRIMARY);
        discHdr.setTextSize(12);
        discHdr.setTypeface(null, Typeface.BOLD);
        discHdr.setPadding(0, dp(act, 10), 0, dp(act, 4));
        wifiPanel.addView(discHdr);

        final LinearLayout discoveredContainer = new LinearLayout(act);
        discoveredContainer.setOrientation(LinearLayout.VERTICAL);
        wifiPanel.addView(discoveredContainer);

        LinearLayout manualRow = new LinearLayout(act);
        manualRow.setOrientation(LinearLayout.HORIZONTAL);
        manualRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams mrLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        mrLp.topMargin = dp(act, 6);
        manualRow.setLayoutParams(mrLp);

        final EditText ipInput = new EditText(act);
        ipInput.setHint("Paste IP or http://192.168.43.1:18765");
        ipInput.setTextColor(UiHelper.TEXT_PRIMARY);
        ipInput.setHintTextColor(UiHelper.TEXT_SECONDARY);
        ipInput.setTextSize(12);
        ipInput.setSingleLine(true);
        ipInput.setBackground(UiHelper.borderedRectPx(act, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 9));
        ipInput.setPadding(dp(act, 10), dp(act, 8), dp(act, 10), dp(act, 8));
        LinearLayout.LayoutParams ipLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        ipLp.rightMargin = dp(act, 6);
        manualRow.addView(ipInput, ipLp);

        Button manualJoinBtn = makeGradBtn(act, "Join", "#059669", "#10B981");
        manualRow.addView(manualJoinBtn);
        wifiPanel.addView(manualRow);

        // ---------------------------------------------------------------------
        // PANEL 1: Online 6-Digit Party Room (Internet Sync Anywhere!)
        // ---------------------------------------------------------------------
        final LinearLayout onlinePanel = new LinearLayout(act);
        onlinePanel.setOrientation(LinearLayout.VERTICAL);
        onlinePanel.setPadding(0, dp(act, 8), 0, 0);
        root.addView(onlinePanel);

        TextView onlineTip = new TextView(act);
        onlineTip.setText("• Bina same Wi-Fi ke duniya mein kahin bhi friends ke saath music share karein!\n• Host 6-Digit Room Code banata hai -> Friend Code dalkar Live Sync me sunta hai.");
        onlineTip.setTextColor(UiHelper.TEXT_SECONDARY);
        onlineTip.setTextSize(11);
        onlineTip.setPadding(0, 0, 0, dp(act, 8));
        onlinePanel.addView(onlineTip);

        final Button startOnlineBtn = makeGradBtn(act, "🌐 Start Online Music Room (6-Digit Code)", "#7C3AED", "#EC4899");
        final Button pickOnlineSongBtn = makeGradBtn(act, "🎵 Pick Song for Online Room", "#334155", "#1E293B");
        onlinePanel.addView(startOnlineBtn);
        onlinePanel.addView(pickOnlineSongBtn);

        final TextView roomCodeBanner = new TextView(act);
        roomCodeBanner.setTextColor(Color.WHITE);
        roomCodeBanner.setTextSize(18);
        roomCodeBanner.setTypeface(null, Typeface.BOLD);
        roomCodeBanner.setGravity(Gravity.CENTER);
        roomCodeBanner.setPadding(dp(act, 12), dp(act, 12), dp(act, 12), dp(act, 12));
        LinearLayout.LayoutParams rcbLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rcbLp.topMargin = dp(act, 8);
        roomCodeBanner.setLayoutParams(rcbLp);
        roomCodeBanner.setBackground(UiHelper.makeGradientCard(
                act, Color.parseColor("#312E81"), Color.parseColor("#4C1D95"),
                Color.parseColor("#A78BFA"), 1, 14));
        roomCodeBanner.setVisibility(View.GONE);
        onlinePanel.addView(roomCodeBanner);

        final LinearLayout onlineInviteRow = new LinearLayout(act);
        onlineInviteRow.setOrientation(LinearLayout.HORIZONTAL);
        Button shareOnlineCodeBtn = makeGradBtn(act, "📤 Share Room Code", "#059669", "#10B981");
        Button copyOnlineCodeBtn = makeGradBtn(act, "📋 Copy Code", "#334155", "#1E293B");
        onlineInviteRow.addView(shareOnlineCodeBtn, halfLp);
        onlineInviteRow.addView(copyOnlineCodeBtn, halfLp);
        onlineInviteRow.setVisibility(View.GONE);
        onlinePanel.addView(onlineInviteRow);

        TextView joinOnlineHdr = new TextView(act);
        joinOnlineHdr.setText("Friend Ka 6-Digit Room Code Daalein:");
        joinOnlineHdr.setTextColor(UiHelper.TEXT_PRIMARY);
        joinOnlineHdr.setTextSize(12);
        joinOnlineHdr.setTypeface(null, Typeface.BOLD);
        joinOnlineHdr.setPadding(0, dp(act, 12), 0, dp(act, 4));
        onlinePanel.addView(joinOnlineHdr);

        LinearLayout joinOnlineRow = new LinearLayout(act);
        joinOnlineRow.setOrientation(LinearLayout.HORIZONTAL);
        joinOnlineRow.setGravity(Gravity.CENTER_VERTICAL);
        final EditText roomInput = new EditText(act);
        roomInput.setHint("e.g. 482915");
        roomInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        roomInput.setTextColor(UiHelper.TEXT_PRIMARY);
        roomInput.setHintTextColor(UiHelper.TEXT_SECONDARY);
        roomInput.setTextSize(14);
        roomInput.setSingleLine(true);
        roomInput.setBackground(UiHelper.borderedRectPx(act, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 10));
        roomInput.setPadding(dp(act, 12), dp(act, 9), dp(act, 12), dp(act, 9));
        joinOnlineRow.addView(roomInput, ipLp);
        Button joinOnlineBtn = makeGradBtn(act, "▶ Join Room", "#059669", "#10B981");
        joinOnlineRow.addView(joinOnlineBtn);
        onlinePanel.addView(joinOnlineRow);

        // ---------------------------------------------------------------------
        // SHARED HOST CONTROLS & STOP BUTTON
        // ---------------------------------------------------------------------
        final LinearLayout hostCtrlRow = new LinearLayout(act);
        hostCtrlRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams hcrLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hcrLp.topMargin = dp(act, 10);
        hostCtrlRow.setLayoutParams(hcrLp);
        Button prevBtn = makeGradBtn(act, "⏮ Prev", "#1E293B", "#334155");
        final Button playPauseBtn = makeGradBtn(act, "⏯ Pause All", "#0D9488", "#0EA5E9");
        Button nextBtn = makeGradBtn(act, "⏭ Next", "#1E293B", "#334155");
        LinearLayout.LayoutParams ctrlLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        ctrlLp.setMargins(dp(act, 2), 0, dp(act, 2), 0);
        hostCtrlRow.addView(prevBtn, ctrlLp);
        hostCtrlRow.addView(playPauseBtn, ctrlLp);
        hostCtrlRow.addView(nextBtn, ctrlLp);
        root.addView(hostCtrlRow);

        final Button stopBtn = makeGradBtn(act, "⏹ Stop Sharing / Disconnect", "#DC2626", "#991B1B");
        LinearLayout.LayoutParams stopLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        stopLp.topMargin = dp(act, 10);
        stopBtn.setLayoutParams(stopLp);
        root.addView(stopBtn);

        final TextView logTv = new TextView(act);
        logTv.setTextColor(UiHelper.TEXT_SECONDARY);
        logTv.setTextSize(11);
        logTv.setPadding(0, dp(act, 8), 0, 0);
        root.addView(logTv);

        final Runnable refreshState = new Runnable() {
            @Override
            public void run() {
                MusicPlaybackService svc = MusicPlaybackService.getInstance();
                boolean hasServiceSong = svc != null && svc.hasQueue();
                boolean hasPlayerSong = allMusicInput != null && !allMusicInput.isEmpty() && activeIdxHint >= 0;
                if (hasServiceSong) {
                    nowPlayingTv.setText("▶ Now Playing: " + svc.getCurrentTitle());
                } else if (hasPlayerSong) {
                    int idx = Math.max(0, Math.min(allMusicInput.size() - 1, activeIdxHint));
                    String t = allMusicInput.get(idx).title != null ? allMusicInput.get(idx).title : "Playing Track";
                    nowPlayingTv.setText("▶ Active in Player: " + t);
                } else {
                    nowPlayingTv.setText("Play any song in iPlay -> auto-syncs live!");
                }

                statusTv.setText(mgr.getStatusText());
                wifiPanel.setVisibility(selectedTab == 0 ? View.VISIBLE : View.GONE);
                onlinePanel.setVisibility(selectedTab == 1 ? View.VISIBLE : View.GONE);
                styleGradBtn(tabWifiBtn, selectedTab == 0 ? "#0284C7" : "#1E293B", selectedTab == 0 ? "#6366F1" : "#1E293B");
                styleGradBtn(tabOnlineBtn, selectedTab == 1 ? "#7C3AED" : "#1E293B", selectedTab == 1 ? "#EC4899" : "#1E293B");

                boolean showWifiShareRow = mgr.isHost() && !mgr.isOnlineMode() && !mgr.getLocalIpAddress().isEmpty();
                wifiShareInviteRow.setVisibility(showWifiShareRow ? View.VISIBLE : View.GONE);

                boolean showOnlineRoom = mgr.isHost() && mgr.isOnlineMode() && !mgr.getOnlineRoomCode().isEmpty();
                roomCodeBanner.setVisibility(showOnlineRoom ? View.VISIBLE : View.GONE);
                onlineInviteRow.setVisibility(showOnlineRoom ? View.VISIBLE : View.GONE);
                if (showOnlineRoom) {
                    roomCodeBanner.setText("ROOM CODE:  " + mgr.getOnlineRoomCode());
                }

                hostCtrlRow.setVisibility(mgr.isHost() ? View.VISIBLE : View.GONE);
                stopBtn.setVisibility((mgr.isHost() || mgr.isGuest()) ? View.VISIBLE : View.GONE);
                playPauseBtn.setText(mgr.isHostPlayingNow() ? "⏸ Pause All" : "▶ Play All");
            }
        };
        refreshState.run();

        mgr.setListener(new PartySyncManager.Listener() {
            @Override public void onStateChanged() {
                if (act.isFinishing() || act.isDestroyed()) return;
                refreshState.run();
            }
            @Override public void onHostsDiscovered(List<PartySyncManager.DiscoveredHost> hosts) {
                if (act.isFinishing() || act.isDestroyed()) return;
                discoveredContainer.removeAllViews();
                if (hosts.isEmpty()) {
                    TextView tv = new TextView(act);
                    String ip = mgr.getLocalIpAddress();
                    tv.setText(ip.isEmpty()
                            ? "Wi-Fi / Hotspot OFF hai. Offline ke liye Wi-Fi/Hotspot ON karein, ya upar 'Online Room' use karein!"
                            : "Abhi nearby Wi-Fi/Hotspot Host scan ho raha hai…");
                    tv.setTextColor(UiHelper.TEXT_SECONDARY);
                    tv.setTextSize(11);
                    discoveredContainer.addView(tv);
                    return;
                }
                for (final PartySyncManager.DiscoveredHost h : hosts) {
                    Button joinB = makeGradBtn(act, "▶ Join Wi-Fi: " + h.hostName + " • " + h.trackTitle, "#059669", "#10B981");
                    joinB.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            mgr.joinHost(h.ip, h.port);
                        }
                    });
                    discoveredContainer.addView(joinB);
                }
            }
            @Override public void onLog(String msg) {
                if (act.isFinishing() || act.isDestroyed()) return;
                logTv.setText(msg);
            }
        });

        tabWifiBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                selectedTab = 0;
                if (!mgr.isHost() && !mgr.isGuest()) mgr.startDiscovery();
                refreshState.run();
            }
        });
        tabOnlineBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                selectedTab = 1;
                refreshState.run();
            }
        });

        startWifiBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                mgr.startWifiHost(allMusicInput, activeIdxHint);
                refreshState.run();
            }
        });
        pickWifiSongBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                showSongPickerForHost(act, mgr, allMusic, false);
            }
        });
        scanWifiBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                mgr.startDiscovery();
                logTv.setText("🔍 Scanning Wi-Fi & Hotspot LAN...");
            }
        });
        hotspotSettingsBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try { act.startActivity(new Intent(Settings.ACTION_WIRELESS_SETTINGS)); }
                catch (Throwable t) { try { act.startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS)); } catch (Throwable ignored) {} }
            }
        });
        shareWifiLinkBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String url = mgr.getShareWebUrl();
                if (url.isEmpty()) return;
                shareTextIntent(act, "🎵 Join my iPlay Wi-Fi Music Party!\nOpen in Browser or iPlay app:\n" + url);
            }
        });
        copyWifiLinkBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String url = mgr.getShareWebUrl();
                if (!url.isEmpty()) copyToClipboard(act, "iPlay Wi-Fi Link", url);
            }
        });
        manualJoinBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String ip = ipInput.getText().toString().trim();
                if (ip.isEmpty()) ip = "192.168.43.1";
                mgr.joinHost(ip, PartySyncManager.HTTP_PORT);
            }
        });

        startOnlineBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                mgr.startOnlineHost(allMusicInput, activeIdxHint);
                refreshState.run();
            }
        });
        pickOnlineSongBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                showSongPickerForHost(act, mgr, allMusic, true);
            }
        });
        shareOnlineCodeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String c = mgr.getOnlineRoomCode();
                if (!c.isEmpty()) {
                    shareTextIntent(act, "🌐 Join my iPlay Online Music Party!\nOpen iPlay → Music Share → Online Room and enter Code: " + c);
                }
            }
        });
        copyOnlineCodeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String c = mgr.getOnlineRoomCode();
                if (!c.isEmpty()) copyToClipboard(act, "iPlay Room Code", c);
            }
        });
        joinOnlineBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String c = roomInput.getText().toString().trim();
                if (c.length() < 4) {
                    Toast.makeText(act, "Friend ka 6-digit Room Code daalein", Toast.LENGTH_SHORT).show();
                    return;
                }
                mgr.joinOnlineRoom(c);
            }
        });

        prevBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { mgr.prevHostTrack(); }
        });
        playPauseBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { mgr.toggleHostPlayPause(); }
        });
        nextBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { mgr.nextHostTrack(); }
        });
        stopBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                mgr.stopAll();
                refreshState.run();
            }
        });

        if (!mgr.isHost() && !mgr.isGuest()) {
            mgr.startDiscovery();
        }

        AlertDialog dlg = new AlertDialog.Builder(act)
                .setView(scroll)
                .setPositiveButton("Minimize (Keep Playing)", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        mgr.stopDiscovery();
                    }
                })
                .create();
        dlg.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override public void onDismiss(DialogInterface dialog) {
                mgr.stopDiscovery();
                mgr.setListener(null);
            }
        });
        dlg.show();
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
    }

    private static void showSongPickerForHost(final Activity act, final PartySyncManager mgr,
                                              final List<VideoItem> allMusic, final boolean onlineMode) {
        if (allMusic.isEmpty()) {
            Toast.makeText(act, "Loading music library… try again in 1s", Toast.LENGTH_SHORT).show();
            return;
        }
        int limit = Math.min(allMusic.size(), 80);
        String[] labels = new String[limit];
        for (int i = 0; i < limit; i++) {
            VideoItem it = allMusic.get(i);
            labels[i] = (it.title != null ? it.title : it.displayName)
                    + (it.artist != null && !it.artist.isEmpty() ? " — " + it.artist : "");
        }
        new AlertDialog.Builder(act)
                .setTitle("Pick Song to Play & Share")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        mgr.startHost(allMusic, which, onlineMode);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static void shareTextIntent(Activity act, String msg) {
        try {
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_TEXT, msg);
            act.startActivity(Intent.createChooser(send, "Share Music Invite"));
        } catch (Throwable e) {
            Toast.makeText(act, "Share failed: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private static void copyToClipboard(Activity act, String label, String text) {
        try {
            ClipboardManager cm = (ClipboardManager) act.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText(label, text));
                Toast.makeText(act, "Copied: " + text, Toast.LENGTH_SHORT).show();
            }
        } catch (Throwable ignored) {}
    }

    private static Button makeGradBtn(Activity act, String text, String c1, String c2) {
        Button b = new Button(act);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(12);
        b.setTypeface(null, Typeface.BOLD);
        b.setPadding(dp(act, 10), dp(act, 9), dp(act, 10), dp(act, 9));
        styleGradBtn(b, c1, c2);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(act, 4);
        b.setLayoutParams(lp);
        return b;
    }

    private static void styleGradBtn(Button b, String c1, String c2) {
        GradientDrawable gd = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{Color.parseColor(c1), Color.parseColor(c2)});
        gd.setCornerRadius(dp(b.getContext(), 11));
        gd.setStroke(dp(b.getContext(), 1), Color.argb(65, 255, 255, 255));
        b.setBackground(gd);
    }

    private static int dp(Context ctx, int d) {
        return Math.round(d * ctx.getResources().getDisplayMetrics().density);
    }
}
