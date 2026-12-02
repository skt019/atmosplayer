package com.buddyapps.atmosplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.provider.Settings;
import android.text.InputType;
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
 * Interactive Offline Multi-Phone Music Sharing & Sync Studio:
 * - Host Party: turns this phone into an offline Music Sync Host for 4-5+ phones over Hotspot/Wi-Fi.
 * - Join Party: auto-discovers nearby iPlay Host phones (or connects by IP) & plays in lock-step sync.
 * - Bluetooth Share & Mesh Shortcut: sends offline songs over Bluetooth/Nearby + Auracast settings shortcut.
 */
public class PartyShareDialogHelper {
    private static PartySyncManager sharedManager;

    private static synchronized PartySyncManager getManager(Activity act) {
        if (sharedManager == null) {
            sharedManager = new PartySyncManager(act.getApplicationContext());
        }
        return sharedManager;
    }

    public static void stopActiveSession() {
        if (sharedManager != null) {
            sharedManager.stopAll();
        }
    }

    public static void showDialog(final Activity activity, final List<VideoItem> initialSongs) {
        final PartySyncManager mgr = getManager(activity);
        final List<VideoItem> songPool = new ArrayList<>();
        if (initialSongs != null) songPool.addAll(initialSongs);

        ScrollView scroll = new ScrollView(activity);
        scroll.setBackground(UiHelper.borderedRectPx(
                activity, UiHelper.BG_MODAL, UiHelper.ACCENT_DIM, 1, 18));

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = UiHelper.dp(activity, 16);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root);

        TextView titleTv = new TextView(activity);
        titleTv.setText("📡 Offline Multi-Phone Music Sharing");
        titleTv.setTextSize(16.5f);
        titleTv.setTypeface(null, Typeface.BOLD);
        titleTv.setTextColor(UiHelper.TEXT_PRIMARY);
        root.addView(titleTv);

        TextView subTv = new TextView(activity);
        subTv.setText("Play the same offline song simultaneously on 4-5+ phones without Internet (Hotspot/Wi-Fi Sync + Bluetooth).");
        subTv.setTextSize(11.5f);
        subTv.setTextColor(UiHelper.TEXT_SECONDARY);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.topMargin = UiHelper.dp(activity, 4);
        subTv.setLayoutParams(sLp);
        root.addView(subTv);

        final TextView statusBanner = new TextView(activity);
        statusBanner.setTextColor(UiHelper.ACCENT);
        statusBanner.setTextSize(12);
        statusBanner.setTypeface(null, Typeface.BOLD);
        statusBanner.setPadding(UiHelper.dp(activity, 10), UiHelper.dp(activity, 8),
                UiHelper.dp(activity, 10), UiHelper.dp(activity, 8));
        statusBanner.setBackground(UiHelper.borderedRectPx(
                activity, UiHelper.BG_ELEVATED, UiHelper.ACCENT_DIM, 1, 10));
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sbLp.topMargin = UiHelper.dp(activity, 10);
        statusBanner.setLayoutParams(sbLp);
        root.addView(statusBanner);

        // Host Section
        TextView hostHdr = new TextView(activity);
        hostHdr.setText("1. HOST PARTY (THIS PHONE PLAYS & SHARES)");
        hostHdr.setTextColor(UiHelper.ACCENT);
        hostHdr.setTextSize(11);
        hostHdr.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams hhLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hhLp.topMargin = UiHelper.dp(activity, 12);
        hostHdr.setLayoutParams(hhLp);
        root.addView(hostHdr);

        TextView hostHelp = new TextView(activity);
        hostHelp.setText("Turn on Hotspot (or connect all phones to same Wi-Fi), pick a song, then let other phones tap Join!");
        hostHelp.setTextColor(UiHelper.TEXT_SECONDARY);
        hostHelp.setTextSize(11);
        root.addView(hostHelp);

        LinearLayout hostBtns = new LinearLayout(activity);
        hostBtns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams hbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hbLp.topMargin = UiHelper.dp(activity, 8);
        hostBtns.setLayoutParams(hbLp);

        Button pickStartBtn = new Button(activity);
        pickStartBtn.setText("🎵 Pick Song & Host");
        pickStartBtn.setAllCaps(false);
        pickStartBtn.setTextSize(12);
        pickStartBtn.setTypeface(null, Typeface.BOLD);
        pickStartBtn.setTextColor(UiHelper.isLightTheme(activity) ? Color.WHITE : UiHelper.BG_DARK);
        pickStartBtn.setBackground(UiHelper.roundRectPx(activity, UiHelper.ACCENT, 10));
        pickStartBtn.setLayoutParams(new LinearLayout.LayoutParams(0, UiHelper.dp(activity, 40), 1f));
        hostBtns.addView(pickStartBtn);

        final Button hostPlayPauseBtn = new Button(activity);
        hostPlayPauseBtn.setText("▶ / ❚❚");
        hostPlayPauseBtn.setAllCaps(false);
        hostPlayPauseBtn.setTextSize(11.5f);
        hostPlayPauseBtn.setTextColor(UiHelper.TEXT_PRIMARY);
        hostPlayPauseBtn.setBackground(UiHelper.borderedRectPx(
                activity, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 10));
        LinearLayout.LayoutParams ppLp = new LinearLayout.LayoutParams(
                UiHelper.dp(activity, 74), UiHelper.dp(activity, 40));
        ppLp.leftMargin = UiHelper.dp(activity, 6);
        hostPlayPauseBtn.setLayoutParams(ppLp);
        hostBtns.addView(hostPlayPauseBtn);

        Button hostNextBtn = new Button(activity);
        hostNextBtn.setText("⏭");
        hostNextBtn.setAllCaps(false);
        hostNextBtn.setTextSize(13);
        hostNextBtn.setTextColor(UiHelper.TEXT_PRIMARY);
        hostNextBtn.setBackground(UiHelper.borderedRectPx(
                activity, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 10));
        LinearLayout.LayoutParams nxLp = new LinearLayout.LayoutParams(
                UiHelper.dp(activity, 48), UiHelper.dp(activity, 40));
        nxLp.leftMargin = UiHelper.dp(activity, 6);
        hostNextBtn.setLayoutParams(nxLp);
        hostBtns.addView(hostNextBtn);
        root.addView(hostBtns);

        // Join Section
        TextView joinHdr = new TextView(activity);
        joinHdr.setText("2. JOIN PARTY ON FRIEND PHONES (AUTO-SCAN)");
        joinHdr.setTextColor(UiHelper.ACCENT);
        joinHdr.setTextSize(11);
        joinHdr.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams jhLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        jhLp.topMargin = UiHelper.dp(activity, 14);
        joinHdr.setLayoutParams(jhLp);
        root.addView(joinHdr);

        final LinearLayout discoveredBox = new LinearLayout(activity);
        discoveredBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams dbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dbLp.topMargin = UiHelper.dp(activity, 6);
        discoveredBox.setLayoutParams(dbLp);
        root.addView(discoveredBox);

        final TextView emptyScanTv = new TextView(activity);
        emptyScanTv.setText("Scanning nearby Hotspot/Wi-Fi for iPlay Host…");
        emptyScanTv.setTextColor(UiHelper.TEXT_SECONDARY);
        emptyScanTv.setTextSize(11);
        discoveredBox.addView(emptyScanTv);

        LinearLayout ipRow = new LinearLayout(activity);
        ipRow.setOrientation(LinearLayout.HORIZONTAL);
        ipRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams irLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        irLp.topMargin = UiHelper.dp(activity, 6);
        ipRow.setLayoutParams(irLp);

        final EditText ipEt = new EditText(activity);
        ipEt.setText("192.168.43.1");
        ipEt.setHint("Host IP (e.g. 192.168.43.1)");
        ipEt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        ipEt.setTextColor(UiHelper.TEXT_PRIMARY);
        ipEt.setHintTextColor(UiHelper.TEXT_SECONDARY);
        ipEt.setTextSize(12);
        ipEt.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ipRow.addView(ipEt);

        Button joinIpBtn = new Button(activity);
        joinIpBtn.setText("Join IP");
        joinIpBtn.setAllCaps(false);
        joinIpBtn.setTextSize(11.5f);
        joinIpBtn.setTextColor(UiHelper.TEXT_PRIMARY);
        joinIpBtn.setBackground(UiHelper.borderedRectPx(
                activity, UiHelper.BG_ELEVATED, UiHelper.ACCENT, 1, 10));
        LinearLayout.LayoutParams jiLp = new LinearLayout.LayoutParams(
                UiHelper.dp(activity, 78), UiHelper.dp(activity, 38));
        jiLp.leftMargin = UiHelper.dp(activity, 6);
        joinIpBtn.setLayoutParams(jiLp);
        ipRow.addView(joinIpBtn);
        root.addView(ipRow);

        // Bluetooth Offline File Share + Mesh/Auracast Shortcut
        TextView btHdr = new TextView(activity);
        btHdr.setText("3. BLUETOOTH OFFLINE SHARE & MULTI-AUDIO");
        btHdr.setTextColor(UiHelper.ACCENT);
        btHdr.setTextSize(11);
        btHdr.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams bhLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bhLp.topMargin = UiHelper.dp(activity, 14);
        btHdr.setLayoutParams(bhLp);
        root.addView(btHdr);

        TextView btNote = new TextView(activity);
        btNote.setText("Standard Bluetooth streams A2DP to 1-2 speakers (or LE Audio Auracast if supported by phone). Send song offline via Bluetooth OR open Bluetooth settings:");
        btNote.setTextColor(UiHelper.TEXT_SECONDARY);
        btNote.setTextSize(10.5f);
        root.addView(btNote);

        LinearLayout btRow = new LinearLayout(activity);
        btRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brLp.topMargin = UiHelper.dp(activity, 6);
        btRow.setLayoutParams(brLp);

        Button btSendBtn = new Button(activity);
        btSendBtn.setText("📤 Send via Bluetooth");
        btSendBtn.setAllCaps(false);
        btSendBtn.setTextSize(11);
        btSendBtn.setTextColor(UiHelper.TEXT_PRIMARY);
        btSendBtn.setBackground(UiHelper.borderedRectPx(
                activity, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 10));
        btSendBtn.setLayoutParams(new LinearLayout.LayoutParams(0, UiHelper.dp(activity, 38), 1f));
        btRow.addView(btSendBtn);

        Button btSysBtn = new Button(activity);
        btSysBtn.setText("🎧 Bluetooth Audio");
        btSysBtn.setAllCaps(false);
        btSysBtn.setTextSize(11);
        btSysBtn.setTextColor(UiHelper.TEXT_PRIMARY);
        btSysBtn.setBackground(UiHelper.borderedRectPx(
                activity, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 10));
        LinearLayout.LayoutParams bsLp = new LinearLayout.LayoutParams(0, UiHelper.dp(activity, 38), 1f);
        bsLp.leftMargin = UiHelper.dp(activity, 6);
        btSysBtn.setLayoutParams(bsLp);
        btRow.addView(btSysBtn);
        root.addView(btRow);

        // Footer buttons
        LinearLayout footRow = new LinearLayout(activity);
        footRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams frLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        frLp.topMargin = UiHelper.dp(activity, 14);
        footRow.setLayoutParams(frLp);

        Button stopBtn = new Button(activity);
        stopBtn.setText("Stop Sync");
        stopBtn.setAllCaps(false);
        stopBtn.setTextSize(12);
        stopBtn.setTextColor(Color.parseColor("#F87171"));
        stopBtn.setBackground(UiHelper.borderedRectPx(
                activity, UiHelper.BG_ELEVATED, Color.parseColor("#7F1D1D"), 1, 10));
        stopBtn.setLayoutParams(new LinearLayout.LayoutParams(0, UiHelper.dp(activity, 40), 1f));
        footRow.addView(stopBtn);

        Button closeBtn = new Button(activity);
        closeBtn.setText("Done (Keep Running)");
        closeBtn.setAllCaps(false);
        closeBtn.setTextSize(12);
        closeBtn.setTextColor(UiHelper.TEXT_PRIMARY);
        closeBtn.setBackground(UiHelper.borderedRectPx(
                activity, UiHelper.BG_ELEVATED, UiHelper.ACCENT_DIM, 1, 10));
        LinearLayout.LayoutParams clLp = new LinearLayout.LayoutParams(0, UiHelper.dp(activity, 40), 1f);
        clLp.leftMargin = UiHelper.dp(activity, 8);
        closeBtn.setLayoutParams(clLp);
        footRow.addView(closeBtn);
        root.addView(footRow);

        final Runnable refreshIdleStatus = new Runnable() {
            @Override public void run() {
                if (mgr.isHosting()) {
                    statusBanner.setText("🎙 HOSTING on " + PartySyncManager.getLocalIpv4Address()
                            + ":" + PartySyncManager.HTTP_PORT + " • Ready for 4-5+ phones");
                } else if (mgr.isJoining()) {
                    statusBanner.setText("📱 JOINED Sync Party • Streaming live in sync");
                } else {
                    statusBanner.setText("Ready • My Hotspot/LAN IP: " + PartySyncManager.getLocalIpv4Address());
                }
            }
        };
        refreshIdleStatus.run();

        mgr.setListener(new PartySyncManager.StatusListener() {
            @Override public void onHostUpdated(int connectedPhones, String localIp, String trackTitle) {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                statusBanner.setText("🎙 HOSTING (" + connectedPhones + " phones connected) • IP: "
                        + localIp + "\n♪ " + trackTitle);
            }

            @Override public void onGuestsDiscovered(List<PartySyncManager.DiscoveredHost> hosts) {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                discoveredBox.removeAllViews();
                if (hosts.isEmpty()) {
                    discoveredBox.addView(emptyScanTv);
                    return;
                }
                for (final PartySyncManager.DiscoveredHost h : hosts) {
                    TextView row = new TextView(activity);
                    row.setText("▶ Join " + h.deviceName + " (" + h.ip + ") • ♪ " + h.trackTitle);
                    row.setTextColor(UiHelper.TEXT_PRIMARY);
                    row.setTextSize(12);
                    row.setTypeface(null, Typeface.BOLD);
                    row.setPadding(UiHelper.dp(activity, 10), UiHelper.dp(activity, 8),
                            UiHelper.dp(activity, 10), UiHelper.dp(activity, 8));
                    row.setBackground(UiHelper.borderedRectPx(
                            activity, UiHelper.ACCENT_DIM, UiHelper.ACCENT, 1, 10));
                    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    rlp.bottomMargin = UiHelper.dp(activity, 5);
                    row.setLayoutParams(rlp);
                    row.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            ipEt.setText(h.ip);
                            mgr.joinHost(h.ip, h.port);
                            statusBanner.setText("Connecting to " + h.deviceName + " (" + h.ip + ")…");
                        }
                    });
                    discoveredBox.addView(row);
                }
            }

            @Override public void onGuestSynced(String trackTitle, boolean playing, int driftMs, int connectedCount) {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                statusBanner.setText((playing ? "▶ SYNCED: " : "❚❚ PAUSED: ")
                        + trackTitle + "\n" + connectedCount + " phones • Drift: " + driftMs + "ms");
            }

            @Override public void onError(String message) {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                statusBanner.setText("Status: " + message);
            }
        });

        if (!mgr.isHosting() && !mgr.isJoining()) {
            mgr.startDiscovery();
        }

        final Runnable ensureSongsLoadedAndRun = new Runnable() {
            @Override public void run() {}
        };
        pickStartBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!songPool.isEmpty()) {
                    showSongPickerForHost(activity, songPool, mgr);
                } else {
                    Toast.makeText(activity, "Loading offline songs…", Toast.LENGTH_SHORT).show();
                    new Thread(new Runnable() {
                        @Override public void run() {
                            final MediaRepository.LibraryData lib =
                                    MediaRepository.loadLibrary(activity, true);
                            activity.runOnUiThread(new Runnable() {
                                @Override public void run() {
                                    if (activity.isFinishing() || activity.isDestroyed()) return;
                                    songPool.clear();
                                    songPool.addAll(lib.allMusic);
                                    if (songPool.isEmpty()) {
                                        Toast.makeText(activity, "No offline music files found on phone", Toast.LENGTH_SHORT).show();
                                    } else {
                                        showSongPickerForHost(activity, songPool, mgr);
                                    }
                                }
                            });
                        }
                    }).start();
                }
            }
        });

        hostPlayPauseBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { mgr.toggleHostPlayPause(); }
        });
        hostNextBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (mgr.isHosting()) mgr.playHostTrack(mgr.getHostTrackIndex() + 1);
            }
        });
        joinIpBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String ip = ipEt.getText() != null ? ipEt.getText().toString().trim() : "";
                if (ip.isEmpty()) {
                    Toast.makeText(activity, "Enter Host IP", Toast.LENGTH_SHORT).show();
                    return;
                }
                mgr.joinHost(ip, PartySyncManager.HTTP_PORT);
                statusBanner.setText("Joining " + ip + "…");
            }
        });

        btSendBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!songPool.isEmpty()) {
                    showSongPickerForBluetoothShare(activity, songPool);
                } else {
                    new Thread(new Runnable() {
                        @Override public void run() {
                            final MediaRepository.LibraryData lib =
                                    MediaRepository.loadLibrary(activity, true);
                            activity.runOnUiThread(new Runnable() {
                                @Override public void run() {
                                    if (activity.isFinishing() || activity.isDestroyed()) return;
                                    songPool.clear();
                                    songPool.addAll(lib.allMusic);
                                    showSongPickerForBluetoothShare(activity, songPool);
                                }
                            });
                        }
                    }).start();
                }
            }
        });

        btSysBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    activity.startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
                } catch (Throwable t) {
                    Toast.makeText(activity, "Open Phone Settings -> Bluetooth", Toast.LENGTH_SHORT).show();
                }
            }
        });

        stopBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                mgr.stopAll();
                mgr.startDiscovery();
                refreshIdleStatus.run();
                Toast.makeText(activity, "Multi-Phone Sync stopped", Toast.LENGTH_SHORT).show();
            }
        });

        final AlertDialog dlg = new AlertDialog.Builder(activity)
                .setView(scroll)
                .create();
        closeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dlg.dismiss(); }
        });
        dlg.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override public void onDismiss(DialogInterface dialog) {
                mgr.stopDiscovery();
            }
        });
        if (!activity.isFinishing() && !activity.isDestroyed()) {
            dlg.show();
            if (dlg.getWindow() != null) {
                dlg.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            }
        }
    }

    private static void showSongPickerForHost(
            final Activity act, final List<VideoItem> songs, final PartySyncManager mgr) {
        int limit = Math.min(songs.size(), 100);
        String[] labels = new String[limit];
        for (int i = 0; i < limit; i++) {
            VideoItem s = songs.get(i);
            labels[i] = s.title + (s.artist != null && !s.artist.isEmpty() ? " • " + s.artist : "");
        }
        new AlertDialog.Builder(act)
                .setTitle("🎵 Pick Starting Song (Offline Sync)")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        MusicPlaybackService.stopPlayback(act);
                        mgr.startHost(songs, which);
                        Toast.makeText(act,
                                "Hosting! Connect friend phones to same Hotspot/Wi-Fi & tap Join",
                                Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static void showSongPickerForBluetoothShare(final Activity act, final List<VideoItem> songs) {
        if (songs == null || songs.isEmpty()) {
            Toast.makeText(act, "No offline songs found", Toast.LENGTH_SHORT).show();
            return;
        }
        int limit = Math.min(songs.size(), 80);
        String[] labels = new String[limit];
        for (int i = 0; i < limit; i++) {
            labels[i] = songs.get(i).title;
        }
        new AlertDialog.Builder(act)
                .setTitle("📤 Send Song via Bluetooth / Nearby")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        VideoItem item = songs.get(which);
                        try {
                            Intent send = new Intent(Intent.ACTION_SEND);
                            send.setType("audio/*");
                            send.putExtra(Intent.EXTRA_STREAM, Uri.parse(item.uriString));
                            send.putExtra(Intent.EXTRA_SUBJECT, item.title);
                            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            act.startActivity(Intent.createChooser(send, "Share via Bluetooth / Nearby"));
                        } catch (Throwable t) {
                            Toast.makeText(act, "Could not open Bluetooth Share", Toast.LENGTH_SHORT).show();
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }
}
