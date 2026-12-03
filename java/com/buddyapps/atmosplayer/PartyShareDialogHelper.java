package com.buddyapps.atmosplayer;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * Multi-Phone Offline Music Sharing UI (v8.6):
 *  - Automatically mirrors active MusicPlaybackService song & controls (Host)
 *  - Mode 1: Wi-Fi / Mobile Hotspot (unlimited iPlay phones, instant streaming)
 *  - Mode 2: Bluetooth Multi-Phone RFCOMM Sync (iPlay <-> iPlay pure Bluetooth, up to ~6 phones,
 *            plus offline Bluetooth file share fallback)
 */
public final class PartyShareDialogHelper {

    private static PartySyncManager sharedManager;
    private static int selectedTab = 0; // 0 = Wi-Fi / Hotspot, 1 = Bluetooth Sync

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

        ScrollView scroll = new ScrollView(act);
        scroll.setBackgroundColor(Color.parseColor("#0D111C"));

        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(act, 16);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root);

        // Header
        TextView titleTv = new TextView(act);
        titleTv.setText("📡 iPlay Music Share & Multi-Phone Sync");
        titleTv.setTextColor(Color.WHITE);
        titleTv.setTextSize(17);
        titleTv.setTypeface(null, android.graphics.Typeface.BOLD);
        root.addView(titleTv);

        final TextView nowPlayingTv = new TextView(act);
        nowPlayingTv.setTextColor(Color.parseColor("#93C5FD"));
        nowPlayingTv.setTextSize(12);
        nowPlayingTv.setPadding(0, dp(act, 4), 0, dp(act, 8));
        root.addView(nowPlayingTv);

        // Status banner
        final TextView statusTv = new TextView(act);
        statusTv.setTextColor(Color.parseColor("#6EE7B7"));
        statusTv.setTextSize(12);
        statusTv.setPadding(dp(act, 12), dp(act, 10), dp(act, 12), dp(act, 10));
        GradientDrawable statusBg = new GradientDrawable();
        statusBg.setColor(Color.parseColor("#162336"));
        statusBg.setCornerRadius(dp(act, 10));
        statusBg.setStroke(dp(act, 1), Color.parseColor("#334155"));
        statusTv.setBackground(statusBg);
        root.addView(statusTv);

        // Live Host Mode Selection Box (Always mirrors playing song automatically!)
        LinearLayout hostBox = new LinearLayout(act);
        hostBox.setOrientation(LinearLayout.VERTICAL);
        hostBox.setPadding(dp(act, 12), dp(act, 10), dp(act, 12), dp(act, 10));
        LinearLayout.LayoutParams hostBoxLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hostBoxLp.topMargin = dp(act, 10);
        hostBox.setLayoutParams(hostBoxLp);
        GradientDrawable hostBoxBg = new GradientDrawable();
        hostBoxBg.setColor(Color.parseColor("#131C2E"));
        hostBoxBg.setCornerRadius(dp(act, 12));
        hostBoxBg.setStroke(dp(act, 1), Color.parseColor("#2563EB"));
        hostBox.setBackground(hostBoxBg);
        root.addView(hostBox);

        TextView hostHdr = new TextView(act);
        hostHdr.setText("🎙 Host Controls (Playing Music Auto-Sync)");
        hostHdr.setTextColor(Color.parseColor("#E2E8F0"));
        hostHdr.setTextSize(13);
        hostHdr.setTypeface(null, android.graphics.Typeface.BOLD);
        hostBox.addView(hostHdr);

        LinearLayout chkRow = new LinearLayout(act);
        chkRow.setOrientation(LinearLayout.HORIZONTAL);
        chkRow.setPadding(0, dp(act, 6), 0, dp(act, 6));
        final CheckBox chkWifi = new CheckBox(act);
        chkWifi.setText("Wi-Fi / Hotspot");
        chkWifi.setTextColor(Color.WHITE);
        chkWifi.setTextSize(12);
        chkWifi.setChecked(true);
        final CheckBox chkBt = new CheckBox(act);
        chkBt.setText("Bluetooth iPlay Sync");
        chkBt.setTextColor(Color.WHITE);
        chkBt.setTextSize(12);
        chkBt.setChecked(true);
        LinearLayout.LayoutParams cwLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        chkRow.addView(chkWifi, cwLp);
        chkRow.addView(chkBt, cwLp);
        hostBox.addView(chkRow);

        final Button startCurrentBtn = makeBtn(act, "📡 Start Wi-Fi Share (Auto-Sync Any Music)", "#2563EB");
        final Button pickSongBtn = makeBtn(act, "🎵 Pick Any Song to Play & Share", "#334155");
        hostBox.addView(startCurrentBtn);
        hostBox.addView(pickSongBtn);

        // If opened from Settings with empty song list, load device music asynchronously so Pick Any Song works everywhere!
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

        // Host live playback controls
        final LinearLayout hostCtrlRow = new LinearLayout(act);
        hostCtrlRow.setOrientation(LinearLayout.HORIZONTAL);
        hostCtrlRow.setPadding(0, dp(act, 6), 0, 0);
        Button prevBtn = makeBtn(act, "⏮ Prev", "#1E293B");
        final Button playPauseBtn = makeBtn(act, "⏯ Play / Pause", "#0D9488");
        Button nextBtn = makeBtn(act, "⏭ Next", "#1E293B");
        LinearLayout.LayoutParams ctrlLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        ctrlLp.setMargins(dp(act, 2), 0, dp(act, 2), 0);
        hostCtrlRow.addView(prevBtn, ctrlLp);
        hostCtrlRow.addView(playPauseBtn, ctrlLp);
        hostCtrlRow.addView(nextBtn, ctrlLp);
        hostBox.addView(hostCtrlRow);

        // Two clean mode tabs: [ Wi-Fi / Hotspot ]  [ Bluetooth Sync ]
        LinearLayout tabRow = new LinearLayout(act);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams tabRowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tabRowLp.topMargin = dp(act, 12);
        tabRow.setLayoutParams(tabRowLp);
        final Button tabWifiBtn = makeBtn(act, "📶 Wi-Fi / Hotspot", "#1D4ED8");
        final Button tabBtBtn = makeBtn(act, "🔵 Bluetooth Sync", "#1E293B");
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tLp.setMargins(dp(act, 3), 0, dp(act, 3), 0);
        tabRow.addView(tabWifiBtn, tLp);
        tabRow.addView(tabBtBtn, tLp);
        root.addView(tabRow);

        // Tab 0 Panel: Wi-Fi / Hotspot
        final LinearLayout wifiPanel = new LinearLayout(act);
        wifiPanel.setOrientation(LinearLayout.VERTICAL);
        wifiPanel.setPadding(0, dp(act, 8), 0, 0);
        root.addView(wifiPanel);

        TextView wifiTip = new TextView(act);
        wifiTip.setText("1) Host phone par Hotspot ya Wi-Fi ON karein aur upar 'Start Wi-Fi Share' dabayein.\n2) Friend phone par iPlay kholein — bina internet ke auto-discover hokar same gana sath bajega!");
        wifiTip.setTextColor(Color.parseColor("#94A3B8"));
        wifiTip.setTextSize(11);
        wifiTip.setPadding(0, 0, 0, dp(act, 8));
        wifiPanel.addView(wifiTip);

        LinearLayout wifiBtnRow = new LinearLayout(act);
        wifiBtnRow.setOrientation(LinearLayout.HORIZONTAL);
        Button scanBtn = makeBtn(act, "🔍 Scan Wi-Fi Hosts", "#1D4ED8");
        Button wifiSettingsBtn = makeBtn(act, "📶 Wi-Fi / Hotspot", "#0F766E");
        wifiBtnRow.addView(scanBtn, ctrlLp);
        wifiBtnRow.addView(wifiSettingsBtn, ctrlLp);
        wifiPanel.addView(wifiBtnRow);

        final LinearLayout discoveredContainer = new LinearLayout(act);
        discoveredContainer.setOrientation(LinearLayout.VERTICAL);
        discoveredContainer.setPadding(0, dp(act, 6), 0, dp(act, 6));
        wifiPanel.addView(discoveredContainer);

        LinearLayout manualRow = new LinearLayout(act);
        manualRow.setOrientation(LinearLayout.HORIZONTAL);
        manualRow.setGravity(Gravity.CENTER_VERTICAL);
        final EditText ipInput = new EditText(act);
        ipInput.setHint("Host IP (e.g. 192.168.43.1)");
        ipInput.setTextColor(Color.WHITE);
        ipInput.setHintTextColor(Color.parseColor("#64748B"));
        ipInput.setInputType(InputType.TYPE_CLASS_TEXT);
        ipInput.setBackgroundColor(Color.parseColor("#182235"));
        ipInput.setPadding(dp(act, 10), dp(act, 8), dp(act, 10), dp(act, 8));
        LinearLayout.LayoutParams ipLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        ipLp.rightMargin = dp(act, 8);
        manualRow.addView(ipInput, ipLp);
        Button manualJoinBtn = makeBtn(act, "Join IP", "#059669");
        manualRow.addView(manualJoinBtn);
        wifiPanel.addView(manualRow);

        // Tab 1 Panel: Bluetooth Multi-Phone iPlay Sync
        final LinearLayout btPanel = new LinearLayout(act);
        btPanel.setOrientation(LinearLayout.VERTICAL);
        btPanel.setPadding(0, dp(act, 8), 0, 0);
        root.addView(btPanel);

        TextView btNote = new TextView(act);
        btNote.setText("• Pure Bluetooth Sync (Bina Wi-Fi / Hotspot): Host ek baar 'Share Playing Song' ON kare, aur Guest phone niche Paired iPlay Phone par tap kare.\n• Bluetooth piconet me ek saath 4-6 phones par same song sync hokar bajega.");
        btNote.setTextColor(Color.parseColor("#94A3B8"));
        btNote.setTextSize(11);
        btNote.setPadding(0, 0, 0, dp(act, 8));
        btPanel.addView(btNote);

        final Button btPermBtn = makeBtn(act, "🔓 Grant Bluetooth Permission", "#D97706");
        btPanel.addView(btPermBtn);

        LinearLayout btToolsRow = new LinearLayout(act);
        btToolsRow.setOrientation(LinearLayout.HORIZONTAL);
        Button btDiscoverBtn = makeBtn(act, "👁 Visible 2m", "#0E7490");
        Button btPairSettingsBtn = makeBtn(act, "⚙ Pair Phone", "#334155");
        Button btSendFileBtn = makeBtn(act, "📤 Send File", "#7C3AED");
        btToolsRow.addView(btDiscoverBtn, ctrlLp);
        btToolsRow.addView(btPairSettingsBtn, ctrlLp);
        btToolsRow.addView(btSendFileBtn, ctrlLp);
        btPanel.addView(btToolsRow);

        TextView pairedHdr = new TextView(act);
        pairedHdr.setText("📱 Paired Bluetooth Phones (Tap to Join Host iPlay):");
        pairedHdr.setTextColor(Color.parseColor("#CBD5E1"));
        pairedHdr.setTextSize(12);
        pairedHdr.setTypeface(null, android.graphics.Typeface.BOLD);
        pairedHdr.setPadding(0, dp(act, 10), 0, dp(act, 4));
        btPanel.addView(pairedHdr);

        final LinearLayout pairedBtContainer = new LinearLayout(act);
        pairedBtContainer.setOrientation(LinearLayout.VERTICAL);
        btPanel.addView(pairedBtContainer);

        // Stop button + Log
        final Button stopBtn = makeBtn(act, "⏹ Stop Sync Sharing / Disconnect", "#DC2626");
        LinearLayout.LayoutParams stopLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        stopLp.topMargin = dp(act, 12);
        stopBtn.setLayoutParams(stopLp);
        root.addView(stopBtn);

        final TextView logTv = new TextView(act);
        logTv.setTextColor(Color.parseColor("#94A3B8"));
        logTv.setTextSize(11);
        logTv.setPadding(0, dp(act, 8), 0, 0);
        root.addView(logTv);

        final Runnable refreshTabVisibility = new Runnable() {
            @Override
            public void run() {
                wifiPanel.setVisibility(selectedTab == 0 ? View.VISIBLE : View.GONE);
                btPanel.setVisibility(selectedTab == 1 ? View.VISIBLE : View.GONE);
                styleBtn(tabWifiBtn, selectedTab == 0 ? "#1D4ED8" : "#1E293B");
                styleBtn(tabBtBtn, selectedTab == 1 ? "#1D4ED8" : "#1E293B");
                boolean btPermOk = mgr.hasBtConnectPermission() && mgr.hasBtScanPermission();
                btPermBtn.setVisibility(btPermOk ? View.GONE : View.VISIBLE);
            }
        };

        final Runnable refreshPairedList = new Runnable() {
            @Override
            public void run() {
                pairedBtContainer.removeAllViews();
                if (!mgr.hasBtConnectPermission()) {
                    TextView tv = new TextView(act);
                    tv.setText("Upar 'Grant Bluetooth Permission' dabayein.");
                    tv.setTextColor(Color.parseColor("#FBBF24"));
                    tv.setTextSize(11);
                    pairedBtContainer.addView(tv);
                    return;
                }
                List<BluetoothDevice> devs = mgr.getPairedBluetoothPhones();
                if (devs.isEmpty()) {
                    TextView tv = new TextView(act);
                    tv.setText("Koi paired Bluetooth phone nahi mila. 'Pair Phone' se pair karein.");
                    tv.setTextColor(Color.parseColor("#94A3B8"));
                    tv.setTextSize(11);
                    pairedBtContainer.addView(tv);
                    return;
                }
                for (final BluetoothDevice dev : devs) {
                    String n = "Bluetooth Device";
                    String addr = dev.getAddress();
                    try {
                        String rn = dev.getName();
                        if (rn != null && !rn.isEmpty()) n = rn;
                    } catch (SecurityException ignored) {}
                    Button joinBtBtn = makeBtn(act, "🔵 Sync Join: " + n + " (" + addr + ")", "#1E3A5F");
                    joinBtBtn.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            mgr.joinBluetoothHost(dev);
                        }
                    });
                    pairedBtContainer.addView(joinBtBtn);
                }
            }
        };

        final Runnable refreshState = new Runnable() {
            @Override
            public void run() {
                MusicPlaybackService svc = MusicPlaybackService.getInstance();
                boolean hasServiceSong = svc != null && svc.hasQueue();
                boolean hasPlayerSong = allMusicInput != null && !allMusicInput.isEmpty() && activeIdxHint >= 0;
                if (hasServiceSong) {
                    nowPlayingTv.setText("▶ Now Playing: " + svc.getCurrentTitle()
                            + (svc.isPlaying() ? " (Playing)" : " (Paused)"));
                    startCurrentBtn.setText("📡 Share Now: " + svc.getCurrentTitle());
                } else if (hasPlayerSong) {
                    int idx = Math.max(0, Math.min(allMusicInput.size() - 1, activeIdxHint));
                    String t = allMusicInput.get(idx).title != null ? allMusicInput.get(idx).title : "Playing Track";
                    nowPlayingTv.setText("▶ Active in Player: " + t);
                    startCurrentBtn.setText("📡 Share Now: " + t);
                } else {
                    nowPlayingTv.setText("🎵 Tap button below -> fir koi bhi gana bajao, sab phones par share hoga!");
                    startCurrentBtn.setText("📡 Start Wi-Fi Share (Auto-Sync Any Song)");
                }
                startCurrentBtn.setVisibility(View.VISIBLE);

                statusTv.setText("Status: " + mgr.getStatusText()
                        + (mgr.isHost() ? "\nMy Wi-Fi IP: " + mgr.getLocalIpAddress()
                        + "  |  Connected: " + mgr.getTotalConnectedGuests() : ""));
                hostCtrlRow.setVisibility(mgr.isHost() ? View.VISIBLE : View.GONE);
                stopBtn.setVisibility((mgr.isHost() || mgr.isGuest()) ? View.VISIBLE : View.GONE);
                playPauseBtn.setText(mgr.isHostPlayingNow() ? "⏸ Pause All" : "▶ Play All");
                refreshTabVisibility.run();
                if (selectedTab == 1) refreshPairedList.run();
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
                    tv.setText("Abhi koi Wi-Fi/Hotspot Host nahi mila...");
                    tv.setTextColor(Color.parseColor("#94A3B8"));
                    tv.setTextSize(11);
                    discoveredContainer.addView(tv);
                    return;
                }
                for (final PartySyncManager.DiscoveredHost h : hosts) {
                    Button joinB = makeBtn(act, "▶ Join Wi-Fi: " + h.hostName + " • " + h.trackTitle + " (" + h.ip + ")", "#059669");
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
                refreshState.run();
            }
        });
        tabBtBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                selectedTab = 1;
                refreshState.run();
            }
        });

        startCurrentBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean useWifi = chkWifi.isChecked();
                boolean useBt = chkBt.isChecked();
                if (!useWifi && !useBt) {
                    Toast.makeText(act, "Kam se kam Wi-Fi ya Bluetooth check karein", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (useBt && !mgr.hasBtConnectPermission()) {
                    requestBluetoothPermissions(act);
                    Toast.makeText(act, "Bluetooth permission allow karke dobara tap karein", Toast.LENGTH_SHORT).show();
                }
                mgr.startHostReadyOrCurrent(useWifi, useBt, allMusicInput, activeIdxHint);
                refreshState.run();
            }
        });

        pickSongBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (allMusic.isEmpty()) {
                    Toast.makeText(act, "Device par koi music files nahi mili", Toast.LENGTH_SHORT).show();
                    return;
                }
                showSongPickerForHost(act, mgr, allMusic, chkWifi.isChecked(), chkBt.isChecked());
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

        scanBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                mgr.startDiscovery();
                logTv.setText("🔍 Scanning Wi-Fi & Hotspot LAN subnet...");
            }
        });

        wifiSettingsBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    act.startActivity(new Intent(Settings.ACTION_WIRELESS_SETTINGS));
                } catch (Throwable t) {
                    try { act.startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS)); } catch (Throwable ignored) {}
                }
            }
        });

        manualJoinBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String ip = ipInput.getText().toString().trim();
                if (ip.isEmpty()) ip = "192.168.43.1";
                mgr.joinHost(ip, PartySyncManager.HTTP_PORT);
            }
        });

        btPermBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                requestBluetoothPermissions(act);
            }
        });

        btDiscoverBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    if (!mgr.hasBtAdvertisePermission() || !mgr.hasBtConnectPermission()) {
                        requestBluetoothPermissions(act);
                        return;
                    }
                    Intent disc = new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE);
                    disc.putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120);
                    act.startActivity(disc);
                } catch (Throwable e) {
                    Toast.makeText(act, "Bluetooth Discoverable error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                }
            }
        });

        btPairSettingsBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    act.startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
                } catch (Throwable ignored) {}
            }
        });

        btSendFileBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                MusicPlaybackService svc = MusicPlaybackService.getInstance();
                if (svc != null && svc.hasQueue()) {
                    List<String> uris = svc.getQueueUris();
                    int idx = svc.getCurrentIndex();
                    if (idx >= 0 && idx < uris.size()) {
                        sendFileViaSystemShare(act, Uri.parse(uris.get(idx)), svc.getCurrentTitle());
                        return;
                    }
                }
                if (!allMusic.isEmpty()) showSongPickerForBluetoothShare(act, allMusic);
            }
        });

        stopBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                mgr.stopAll();
                refreshState.run();
            }
        });

        // Auto-start discovery silently when opening dialog if not already hosting
        if (!mgr.isHost() && !mgr.isGuest()) {
            mgr.startDiscovery();
        }

        AlertDialog dlg = new AlertDialog.Builder(act)
                .setView(scroll)
                .setPositiveButton("Background / Close", new DialogInterface.OnClickListener() {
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
    }

    private static void requestBluetoothPermissions(Activity act) {
        if (Build.VERSION.SDK_INT >= 31) {
            List<String> needed = new ArrayList<>();
            if (act.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED)
                needed.add(Manifest.permission.BLUETOOTH_CONNECT);
            if (act.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED)
                needed.add(Manifest.permission.BLUETOOTH_SCAN);
            if (act.checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE) != PackageManager.PERMISSION_GRANTED)
                needed.add(Manifest.permission.BLUETOOTH_ADVERTISE);
            if (!needed.isEmpty()) {
                act.requestPermissions(needed.toArray(new String[0]), 9401);
            }
        }
    }

    private static void showSongPickerForHost(final Activity act, final PartySyncManager mgr,
                                              final List<VideoItem> allMusic,
                                              final boolean useWifi, final boolean useBt) {
        int limit = Math.min(allMusic.size(), 80);
        String[] labels = new String[limit];
        for (int i = 0; i < limit; i++) {
            VideoItem it = allMusic.get(i);
            labels[i] = (it.title != null ? it.title : it.displayName)
                    + (it.artist != null && !it.artist.isEmpty() ? " — " + it.artist : "");
        }
        new AlertDialog.Builder(act)
                .setTitle("Select Song to Host & Auto-Sync")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        mgr.startHost(allMusic, which, useWifi, useBt);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static void showSongPickerForBluetoothShare(final Activity act, final List<VideoItem> allMusic) {
        int limit = Math.min(allMusic.size(), 80);
        String[] labels = new String[limit];
        for (int i = 0; i < limit; i++) {
            VideoItem it = allMusic.get(i);
            labels[i] = (it.title != null ? it.title : it.displayName);
        }
        new AlertDialog.Builder(act)
                .setTitle("Send Offline Song File via Bluetooth")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        VideoItem picked = allMusic.get(which);
                        sendFileViaSystemShare(act, picked.getUri(), picked.title);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static void sendFileViaSystemShare(Activity act, Uri uri, String title) {
        try {
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType("audio/*");
            share.putExtra(Intent.EXTRA_STREAM, uri);
            share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            act.startActivity(Intent.createChooser(share, "Send via Bluetooth: " + (title != null ? title : "Song")));
        } catch (Throwable e) {
            Toast.makeText(act, "Share failed: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private static Button makeBtn(Activity act, String text, String bgHex) {
        Button b = new Button(act);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(12);
        b.setPadding(dp(act, 10), dp(act, 8), dp(act, 10), dp(act, 8));
        styleBtn(b, bgHex);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(act, 4);
        b.setLayoutParams(lp);
        return b;
    }

    private static void styleBtn(Button b, String bgHex) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor(bgHex));
        gd.setCornerRadius(dp(b.getContext(), 9));
        b.setBackground(gd);
    }

    private static int dp(android.content.Context ctx, int d) {
        return Math.round(d * ctx.getResources().getDisplayMetrics().density);
    }
}
