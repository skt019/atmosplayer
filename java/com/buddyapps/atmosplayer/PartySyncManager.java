package com.buddyapps.atmosplayer;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothServerSocket;
import android.bluetooth.BluetoothSocket;
import android.bluetooth.le.AdvertiseCallback;
import android.bluetooth.le.AdvertiseData;
import android.bluetooth.le.AdvertiseSettings;
import android.bluetooth.le.BluetoothLeAdvertiser;
import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.ConnectivityManager;
import android.net.DhcpInfo;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.RouteInfo;
import android.net.Uri;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.ParcelUuid;
import android.provider.OpenableColumns;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Multi-Phone Offline Music Sharing & Millisecond Lock-Step Sync Engine (v8.6).
 *
 * Mirrors active MusicPlaybackService automatically (Host) and syncs with multiple iPlay Guest
 * phones over:
 *  1) Wi-Fi / Mobile Hotspot: Built-in HTTP/1.1 Range media server (18765) + UDP beacon (18766)
 *     + active DHCP Gateway IP polling (so Hotspot guests find Host even if UDP is blocked) +
 *     MulticastLock + NTP clock offset sync.
 *  2) Bluetooth Multi-Phone RFCOMM Sync + BLE Presence Beacon:
 *     Connects multiple iPlay phones purely over Bluetooth (no Wi-Fi/Hotspot required),
 *     transfers track bytes + millisecond BT_SYNC pulses + RTT clock calibration simultaneously
 *     to up to 6-7 connected phones in the Bluetooth piconet.
 */
public class PartySyncManager {

    public static final int HTTP_PORT = 18765;
    public static final int UDP_PORT = 18766;
    public static final UUID BT_SYNC_UUID = UUID.fromString("e8c9d4a2-7b1f-4c8d-9a0b-3e5f1c2d4a6b");
    public static final String BT_SERVICE_NAME = "iPlayMusicSync";

    public interface Listener {
        void onStateChanged();
        void onHostsDiscovered(List<DiscoveredHost> hosts);
        void onLog(String msg);
    }

    public static class DiscoveredHost {
        public final String ip;
        public final int port;
        public final String hostName;
        public final String trackTitle;
        public final long lastSeenMs;

        public DiscoveredHost(String ip, int port, String hostName, String trackTitle, long lastSeenMs) {
            this.ip = ip;
            this.port = port;
            this.hostName = hostName;
            this.trackTitle = trackTitle;
            this.lastSeenMs = lastSeenMs;
        }
    }

    public interface HostPlaybackDelegate {
        void onTogglePlayPause();
        void onNext();
        void onPrev();
        void onSeekTo(long posMs);
    }

    private static volatile PartySyncManager activeInstance;
    private static volatile HostPlaybackDelegate activeDelegate;

    public static PartySyncManager getActiveInstance() {
        return activeInstance;
    }

    public static void setHostPlaybackDelegate(HostPlaybackDelegate del) {
        activeDelegate = del;
    }

    /**
     * Called by MusicPlaybackService on play, pause, prepare, seek, or release.
     * Automatically pushes updated track/position/playstate to all Wi-Fi + Bluetooth Guests!
     */
    public static void onLiveServiceEvent(MusicPlaybackService svc) {
        PartySyncManager mgr = activeInstance;
        if (mgr == null || !mgr.isHost) return;
        mgr.syncSnapshotFromService(svc, true);
    }

    /**
     * Called by PlayerActivity whenever audio/music is playing directly without MusicPlaybackService
     * (e.g. Background Audio disabled), so connected Guests stay automatically in sync!
     */
    public static void onLivePlayerEvent(List<VideoItem> tracks, int index, boolean playing, long posMs) {
        PartySyncManager mgr = activeInstance;
        if (mgr == null || !mgr.isHost || tracks == null || tracks.isEmpty()) return;
        // Let MusicPlaybackService take precedence when it is actively driving audio
        MusicPlaybackService svc = MusicPlaybackService.getInstance();
        if (svc != null && svc.hasQueue()) return;
        mgr.syncSnapshotFromTracks(tracks, index, playing, posMs, true);
    }

    private static class BtGuestSession {
        final BluetoothSocket socket;
        final OutputStream out;
        final String remoteName;
        final Object writeLock = new Object();
        volatile boolean alive = true;
        int lastSentTrackIdx = -1;

        BtGuestSession(BluetoothSocket socket, String remoteName) throws IOException {
            this.socket = socket;
            this.out = socket.getOutputStream();
            this.remoteName = remoteName != null ? remoteName : "Bluetooth Phone";
        }

        void closeQuiet() {
            alive = false;
            try { socket.close(); } catch (Throwable ignored) {}
        }
    }

    private final Context appCtx;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Listener listener;

    private volatile boolean isHost = false;
    private volatile boolean isGuest = false;
    private volatile boolean isBluetoothGuest = false;
    private volatile boolean hostingBluetooth = false;
    private volatile String statusText = "Idle";
    private volatile String deviceHostName;

    // Host state (synced with MusicPlaybackService)
    private final List<VideoItem> hostTracks = new ArrayList<>();
    private volatile int hostIndex = 0;
    private volatile boolean hostPlaying = false;
    private volatile long hostPosMs = 0L;
    private volatile long hostAnchorEpochMs = 0L;
    private volatile String lastSyncedFirstUri = "";
    private volatile int lastSyncedCount = 0;
    private volatile String hostTrackKey = "";
    private volatile long lastSeekCorrectMs = 0L;

    // Wi-Fi / Hotspot server
    private ServerSocket serverSocket;
    private Thread httpAcceptThread;
    private Thread udpBeaconThread;
    private final ExecutorService httpWorkers = Executors.newCachedThreadPool();
    private final ConcurrentHashMap<String, Long> wifiGuestsLastSeen = new ConcurrentHashMap<>();
    private final Object wifiDownloadLock = new Object();

    // Bluetooth Multi-Phone Host server + BLE beacon
    private BluetoothServerSocket btServerSocket;
    private Thread btAcceptThread;
    private Thread btSyncPushThread;
    private final CopyOnWriteArrayList<BtGuestSession> btGuests = new CopyOnWriteArrayList<>();
    private final ExecutorService btSendPool = Executors.newCachedThreadPool();
    private BluetoothLeAdvertiser bleAdvertiser;
    private AdvertiseCallback bleAdvCallback;

    // Discovery state (Wi-Fi / Hotspot)
    private volatile boolean discovering = false;
    private Thread udpListenThread;
    private Thread gatewayProbeThread;
    private WifiManager.MulticastLock multicastLock;
    private final Map<String, DiscoveredHost> discoveredMap = new ConcurrentHashMap<>();

    // Guest state (Wi-Fi OR Bluetooth RFCOMM)
    private String guestHostIp;
    private int guestHostPort = HTTP_PORT;
    private String guestHostBtName;
    private UniversalPlayer guestPlayer;
    private Thread guestPollThread;
    private BluetoothSocket btGuestSocket;
    private OutputStream btGuestOut;
    private final Object btGuestWriteLock = new Object();
    private Thread btGuestReadThread;
    private Thread btGuestPingThread;

    private volatile int guestLoadedIndex = -999;
    private volatile String guestLoadedTrackKey = "";
    private volatile String guestDownloadingTrackKey = "";
    private volatile int guestDownloadingIndex = -999;
    private volatile boolean guestPrepared = false;
    private volatile long clockOffsetMs = 0L; // hostEpoch ~= localEpoch + clockOffsetMs
    private volatile String guestTrackTitle = "";
    private volatile String guestTrackArtist = "";
    private volatile long guestPingSentMs = 0L;
    private volatile boolean guestHostPlaying = false;
    private volatile long guestHostPosMs = 0L;
    private volatile long guestHostEpochMs = 0L;
    private volatile int guestTargetIdx = 0;
    private final ConcurrentHashMap<Integer, String> btCachedTrackPaths = new ConcurrentHashMap<>();

    public PartySyncManager(Context ctx) {
        this.appCtx = ctx.getApplicationContext();
        this.deviceHostName = Build.MODEL != null && !Build.MODEL.trim().isEmpty()
                ? Build.MODEL.trim() : "iPlay Phone";
        activeInstance = this;
    }

    public void setListener(Listener l) {
        this.listener = l;
    }

    public boolean isHost() { return isHost; }
    public boolean isGuest() { return isGuest; }
    public boolean isBluetoothGuest() { return isBluetoothGuest; }
    public boolean isHostingBluetooth() { return hostingBluetooth; }
    public String getStatusText() { return statusText; }
    public String getCurrentTrackTitle() {
        if (isHost) {
            MusicPlaybackService svc = MusicPlaybackService.getInstance();
            if (svc != null && svc.hasQueue()) return svc.getCurrentTitle();
            if (hostIndex >= 0 && hostIndex < hostTracks.size()) {
                return hostTracks.get(hostIndex).title != null ? hostTracks.get(hostIndex).title : "Music";
            }
        }
        if (isGuest) return guestTrackTitle != null && !guestTrackTitle.isEmpty() ? guestTrackTitle : "Synced Song";
        return "";
    }

    public boolean isHostPlayingNow() {
        MusicPlaybackService svc = MusicPlaybackService.getInstance();
        if (isHost && svc != null && svc.hasQueue()) return svc.isPlaying();
        return hostPlaying;
    }

    public int getWifiGuestCount() {
        long cutoff = System.currentTimeMillis() - 7500L;
        int c = 0;
        for (Map.Entry<String, Long> e : wifiGuestsLastSeen.entrySet()) {
            if (e.getValue() >= cutoff) c++;
            else wifiGuestsLastSeen.remove(e.getKey());
        }
        return c;
    }

    public int getBluetoothGuestCount() {
        int c = 0;
        for (BtGuestSession s : btGuests) {
            if (s.alive) c++;
        }
        return c;
    }

    public int getTotalConnectedGuests() {
        return getWifiGuestCount() + getBluetoothGuestCount();
    }

    public boolean hasBtConnectPermission() {
        if (Build.VERSION.SDK_INT < 31) return true;
        return appCtx.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
    }

    public boolean hasBtScanPermission() {
        if (Build.VERSION.SDK_INT < 31) return true;
        return appCtx.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED;
    }

    public boolean hasBtAdvertisePermission() {
        if (Build.VERSION.SDK_INT < 31) return true;
        return appCtx.checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE) == PackageManager.PERMISSION_GRANTED;
    }

    public List<BluetoothDevice> getPairedBluetoothPhones() {
        List<BluetoothDevice> list = new ArrayList<>();
        if (!hasBtConnectPermission()) return list;
        try {
            BluetoothAdapter adapter = getBtAdapter();
            if (adapter != null && adapter.isEnabled()) {
                Set<BluetoothDevice> bonded = adapter.getBondedDevices();
                if (bonded != null) list.addAll(bonded);
            }
        } catch (Throwable ignored) {}
        return list;
    }

    private BluetoothAdapter getBtAdapter() {
        try {
            BluetoothManager bm = (BluetoothManager) appCtx.getSystemService(Context.BLUETOOTH_SERVICE);
            return bm != null ? bm.getAdapter() : BluetoothAdapter.getDefaultAdapter();
        } catch (Throwable ignored) {
            return BluetoothAdapter.getDefaultAdapter();
        }
    }

    public String getLocalIpAddress() {
        try {
            // 1. Prefer ConnectivityManager active Wi-Fi/Network IPv4 (no location permission required on Android 10+)
            ConnectivityManager cm = (ConnectivityManager) appCtx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null && Build.VERSION.SDK_INT >= 23) {
                Network net = cm.getActiveNetwork();
                if (net != null) {
                    LinkProperties lp = cm.getLinkProperties(net);
                    if (lp != null) {
                        for (LinkAddress la : lp.getLinkAddresses()) {
                            InetAddress a = la.getAddress();
                            if (a instanceof Inet4Address && !a.isLoopbackAddress()) {
                                return a.getHostAddress();
                            }
                        }
                    }
                }
            }
            // 2. Scan all up NetworkInterfaces (picks up Portable Hotspot ap0/swlan0 & wlan0!)
            Enumeration<NetworkInterface> en = NetworkInterface.getNetworkInterfaces();
            String apIp = null;
            String wlanIp = null;
            String fallbackIp = null;
            while (en != null && en.hasMoreElements()) {
                NetworkInterface intf = en.nextElement();
                if (!intf.isUp() || intf.isLoopback()) continue;
                String n = intf.getName() != null ? intf.getName().toLowerCase(Locale.US) : "";
                if (n.contains("rmnet") || n.contains("ccmni") || n.contains("tun") || n.contains("dummy")) continue;
                Enumeration<InetAddress> addrs = intf.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress addr = addrs.nextElement();
                    if (!addr.isLoopbackAddress() && addr instanceof Inet4Address) {
                        String host = addr.getHostAddress();
                        if (n.contains("ap") || n.contains("swlan") || n.contains("softap") || n.contains("p2p")) {
                            if (apIp == null) apIp = host;
                        } else if (n.contains("wlan")) {
                            if (wlanIp == null) wlanIp = host;
                        } else if (fallbackIp == null) {
                            fallbackIp = host;
                        }
                    }
                }
            }
            if (wlanIp != null) return wlanIp;
            if (apIp != null) return apIp;
            if (fallbackIp != null) return fallbackIp;
            // 3. Legacy WifiManager fallback
            WifiManager wm = (WifiManager) appCtx.getSystemService(Context.WIFI_SERVICE);
            if (wm != null) {
                WifiInfo wi = wm.getConnectionInfo();
                if (wi != null && wi.getIpAddress() != 0) {
                    int ip = wi.getIpAddress();
                    return String.format(Locale.US, "%d.%d.%d.%d",
                            (ip & 0xff), (ip >> 8 & 0xff), (ip >> 16 & 0xff), (ip >> 24 & 0xff));
                }
            }
        } catch (Throwable ignored) {}
        return "192.168.43.1";
    }

    // =========================================================================
    //  HOST MODE (Automatic Mirror of MusicPlaybackService + Wi-Fi + Bluetooth)
    // =========================================================================

    /**
     * Starts sharing whatever is currently playing (MusicPlaybackService OR fallback playlist from PlayerActivity).
     * Even if no song is currently playing yet, opens Host Server in "Auto-Share Ready" mode so ANY
     * song played next in iPlay automatically streams to all connected phones!
     */
    public void startHostMirroringService(boolean enableWifiHttp, boolean enableBluetoothRfcomm) {
        startHostReadyOrCurrent(enableWifiHttp, enableBluetoothRfcomm, null, 0);
    }

    public void startHostReadyOrCurrent(boolean enableWifiHttp, boolean enableBluetoothRfcomm,
                                        List<VideoItem> fallbackPlaylist, int fallbackIndex) {
        MusicPlaybackService svc = MusicPlaybackService.getInstance();
        if (svc != null && svc.hasQueue()) {
            startHostInternal(null, 0, enableWifiHttp, enableBluetoothRfcomm, svc);
            return;
        }
        if (fallbackPlaylist != null && !fallbackPlaylist.isEmpty()) {
            startHostInternal(fallbackPlaylist, Math.max(0, Math.min(fallbackPlaylist.size() - 1, fallbackIndex)),
                    enableWifiHttp, enableBluetoothRfcomm, null);
            return;
        }
        startHostInternal(null, 0, enableWifiHttp, enableBluetoothRfcomm, null);
    }

    /**
     * Starts Host Mode using a selected playlist/track index. If MusicPlaybackService isn't already
     * playing this track, automatically launches MusicPlaybackService so Host controls it inside
     * iPlay's main Music Player!
     */
    public void startHost(List<VideoItem> playlist, int startIndex, boolean enableWifiHttp, boolean enableBluetoothRfcomm) {
        if (playlist == null || playlist.isEmpty()) return;
        MusicPlaybackService svc = MusicPlaybackService.getInstance();
        startHostInternal(playlist, Math.max(0, Math.min(playlist.size() - 1, startIndex)),
                enableWifiHttp, enableBluetoothRfcomm, svc);
    }

    private void startHostInternal(List<VideoItem> playlist, int startIndex,
                                   boolean enableWifiHttp, boolean enableBluetoothRfcomm,
                                   MusicPlaybackService svc) {
        stopAll();
        activeInstance = this;
        isHost = true;
        isGuest = false;
        isBluetoothGuest = false;
        wifiGuestsLastSeen.clear();

        if (playlist != null && !playlist.isEmpty()) {
            synchronized (hostTracks) {
                hostTracks.clear();
                hostTracks.addAll(playlist);
            }
            hostIndex = startIndex;
            lastSyncedFirstUri = playlist.get(0).uriString != null ? playlist.get(0).uriString : "";
            lastSyncedCount = playlist.size();
            String curU = playlist.get(startIndex).uriString != null ? playlist.get(startIndex).uriString : "";
            hostTrackKey = hostIndex + "_" + (curU.hashCode() & 0x7fffffff);

            // Check if MusicPlaybackService is already playing this same song; if not, start via MusicPlaybackService
            boolean alreadySameTrack = svc != null && svc.hasQueue()
                    && playlist.get(startIndex).uriString != null
                    && playlist.get(startIndex).uriString.equals(
                            svc.getQueueUris().get(Math.max(0, Math.min(svc.getCurrentIndex(), svc.getQueueUris().size() - 1))));
            if (!alreadySameTrack) {
                List<String> uris = new ArrayList<>();
                List<String> titles = new ArrayList<>();
                List<String> artists = new ArrayList<>();
                List<Boolean> flags = new ArrayList<>();
                List<Long> albumIds = new ArrayList<>();
                for (VideoItem it : playlist) {
                    uris.add(it.uriString);
                    titles.add(it.title != null ? it.title : it.displayName);
                    artists.add(it.artist != null ? it.artist : "Unknown");
                    flags.add(true);
                    albumIds.add(it.albumId);
                }
                MusicPlaybackService.playQueue(appCtx, uris, titles, artists, flags, albumIds, startIndex, 1.0f);
                hostPlaying = true;
                hostPosMs = 0L;
                hostAnchorEpochMs = System.currentTimeMillis();
            } else {
                syncSnapshotFromService(svc, false);
            }
        } else if (svc != null && svc.hasQueue()) {
            syncSnapshotFromService(svc, false);
        } else {
            synchronized (hostTracks) {
                hostTracks.clear();
            }
            hostIndex = 0;
            hostPlaying = false;
            hostPosMs = 0L;
            hostTrackKey = "";
            hostAnchorEpochMs = System.currentTimeMillis();
        }

        if (enableWifiHttp) {
            startHttpServer();
            startUdpBeacon();
        }
        if (enableBluetoothRfcomm) {
            startBluetoothRfcommServer();
            startBlePresenceBeacon();
        }

        updateHostStatusSummary();
        String title = getCurrentTrackTitle();
        log(title.isEmpty()
                ? "📡 Wi-Fi Share Ready! Ab iPlay me koi bhi song chalao — sab phones par sync bajega."
                : "📡 Host Ready (" + title + ")");
        notifyState();
    }

    public void syncSnapshotFromTracks(List<VideoItem> tracks, int index, boolean playing, long posMs, boolean pushToGuests) {
        if (!isHost || tracks == null || tracks.isEmpty()) return;
        String firstUri = tracks.get(0).uriString != null ? tracks.get(0).uriString : "";
        boolean queueChanged = tracks.size() != lastSyncedCount || !firstUri.equals(lastSyncedFirstUri);
        if (queueChanged || hostTracks.isEmpty()) {
            synchronized (hostTracks) {
                hostTracks.clear();
                hostTracks.addAll(tracks);
            }
            lastSyncedFirstUri = firstUri;
            lastSyncedCount = tracks.size();
        }
        int clampedIdx = Math.max(0, Math.min(tracks.size() - 1, index));
        String curUri = tracks.get(clampedIdx).uriString != null ? tracks.get(clampedIdx).uriString : "";
        String newKey = clampedIdx + "_" + (curUri.hashCode() & 0x7fffffff);
        boolean trackChanged = !newKey.equals(hostTrackKey);
        hostIndex = clampedIdx;
        hostTrackKey = newKey;
        hostPlaying = playing;
        hostPosMs = Math.max(0L, posMs);
        hostAnchorEpochMs = System.currentTimeMillis();

        if (pushToGuests) {
            sendUdpBeaconAsync();
            pushBtSyncToAll(trackChanged);
            updateHostStatusSummary();
            notifyState();
        }
    }

    private void syncSnapshotFromService(MusicPlaybackService svc, boolean pushToGuests) {
        if (svc == null) return;
        List<String> uris = svc.getQueueUris();
        List<String> titles = svc.getQueueTitles();
        List<String> artists = svc.getQueueArtists();
        if (uris == null || uris.isEmpty()) {
            if (isHost) {
                hostPlaying = false;
                hostAnchorEpochMs = System.currentTimeMillis();
                if (pushToGuests) pushBtSyncToAll(false);
                updateHostStatusSummary();
                notifyState();
            }
            return;
        }
        String firstUri = uris.get(0) != null ? uris.get(0) : "";
        boolean queueChanged = uris.size() != lastSyncedCount || !firstUri.equals(lastSyncedFirstUri);
        if (queueChanged || hostTracks.isEmpty()) {
            synchronized (hostTracks) {
                hostTracks.clear();
                for (int i = 0; i < uris.size(); i++) {
                    VideoItem item = new VideoItem();
                    item.isAudio = true;
                    item.uriString = uris.get(i);
                    item.title = (titles != null && i < titles.size()) ? titles.get(i) : "Music";
                    item.artist = (artists != null && i < artists.size()) ? artists.get(i) : "iPlay";
                    hostTracks.add(item);
                }
            }
            lastSyncedFirstUri = firstUri;
            lastSyncedCount = uris.size();
        }
        int nextIdx = Math.max(0, Math.min(uris.size() - 1, svc.getCurrentIndex()));
        String curUri = uris.get(nextIdx) != null ? uris.get(nextIdx) : "";
        String newKey = nextIdx + "_" + (curUri.hashCode() & 0x7fffffff);
        boolean trackChanged = !newKey.equals(hostTrackKey);
        hostIndex = nextIdx;
        hostTrackKey = newKey;
        hostPlaying = svc.isPlaying();
        hostPosMs = svc.getCurrentPosition();
        hostAnchorEpochMs = System.currentTimeMillis();

        if (pushToGuests) {
            sendUdpBeaconAsync();
            pushBtSyncToAll(trackChanged);
            updateHostStatusSummary();
            notifyState();
        }
    }

    private void updateHostStatusSummary() {
        if (!isHost) return;
        int w = getWifiGuestCount();
        int b = getBluetoothGuestCount();
        String title = getCurrentTrackTitle();
        StringBuilder sb = new StringBuilder();
        sb.append("🔴 HOST LIVE • ").append(title.isEmpty() ? "Ready (Play a Song)" : title);
        if (serverSocket != null) sb.append(" • Wi-Fi: ").append(getLocalIpAddress());
        if (hostingBluetooth) sb.append(" • BT Server ON");
        sb.append(" • Connected: ").append(w + b);
        if (w > 0 || b > 0) sb.append(" (Wi-Fi:").append(w).append(" BT:").append(b).append(")");
        statusText = sb.toString();
    }

    public void playHostTrack(int idx) {
        MusicPlaybackService svc = MusicPlaybackService.getInstance();
        if (svc != null && svc.hasQueue()) {
            svc.playAtIndex(idx);
            return;
        }
        synchronized (hostTracks) {
            if (idx < 0 || idx >= hostTracks.size()) return;
            String u = hostTracks.get(idx).uriString != null ? hostTracks.get(idx).uriString : "";
            hostTrackKey = idx + "_" + (u.hashCode() & 0x7fffffff);
        }
        hostIndex = idx;
        hostPosMs = 0L;
        hostAnchorEpochMs = System.currentTimeMillis();
        sendUdpBeaconAsync();
        pushBtSyncToAll(true);
        notifyState();
    }

    public void toggleHostPlayPause() {
        if (!isHost) return;
        MusicPlaybackService svc = MusicPlaybackService.getInstance();
        if (svc != null && svc.hasQueue()) {
            svc.togglePlayPause();
            return;
        }
        HostPlaybackDelegate del = activeDelegate;
        if (del != null) del.onTogglePlayPause();
    }

    public void nextHostTrack() {
        if (!isHost) return;
        MusicPlaybackService svc = MusicPlaybackService.getInstance();
        if (svc != null && svc.hasQueue()) {
            svc.playNext(true);
            return;
        }
        HostPlaybackDelegate del = activeDelegate;
        if (del != null) del.onNext();
    }

    public void prevHostTrack() {
        if (!isHost) return;
        MusicPlaybackService svc = MusicPlaybackService.getInstance();
        if (svc != null && svc.hasQueue()) {
            svc.playPrev();
            return;
        }
        HostPlaybackDelegate del = activeDelegate;
        if (del != null) del.onPrev();
    }

    public void seekHostTo(long ms) {
        if (!isHost) return;
        MusicPlaybackService svc = MusicPlaybackService.getInstance();
        if (svc != null && svc.hasQueue()) {
            svc.seekTo((int) Math.max(0, ms));
            return;
        }
        HostPlaybackDelegate del = activeDelegate;
        if (del != null) del.onSeekTo(ms);
    }

    private long getCurrentHostPosMs() {
        MusicPlaybackService svc = MusicPlaybackService.getInstance();
        if (svc != null && svc.hasQueue()) {
            return svc.getCurrentPosition();
        }
        if (!hostPlaying) return hostPosMs;
        return Math.max(0L, hostPosMs + (System.currentTimeMillis() - hostAnchorEpochMs));
    }

    // -------------------------------------------------------------------------
    // Wi-Fi / Hotspot HTTP Server & UDP Beacon
    // -------------------------------------------------------------------------

    private void startHttpServer() {
        try {
            serverSocket = new ServerSocket();
            serverSocket.setReuseAddress(true);
            serverSocket.bind(new InetSocketAddress(HTTP_PORT));
            httpAcceptThread = new Thread(new Runnable() {
                @Override
                public void run() {
                    while (isHost && serverSocket != null && !serverSocket.isClosed()) {
                        try {
                            final Socket client = serverSocket.accept();
                            httpWorkers.execute(new Runnable() {
                                @Override public void run() { handleHttpClient(client); }
                            });
                        } catch (IOException ignored) {
                            break;
                        }
                    }
                }
            }, "iPlay-HttpHost");
            httpAcceptThread.start();
        } catch (IOException e) {
            log("HTTP server port busy: " + e.getMessage());
        }
    }

    private void handleHttpClient(Socket client) {
        try {
            client.setSoTimeout(8000);
            String remoteIp = client.getInetAddress() != null ? client.getInetAddress().getHostAddress() : "";
            if (!remoteIp.isEmpty() && !"127.0.0.1".equals(remoteIp)) {
                wifiGuestsLastSeen.put(remoteIp, System.currentTimeMillis());
            }

            BufferedReader br = new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.US_ASCII));
            String requestLine = br.readLine();
            if (requestLine == null || requestLine.isEmpty()) {
                client.close();
                return;
            }
            String[] parts = requestLine.split(" ");
            String path = parts.length >= 2 ? parts[1] : "/";

            long rangeStart = 0;
            long rangeEnd = -1;
            boolean hasRange = false;
            String hdr;
            while ((hdr = br.readLine()) != null && !hdr.isEmpty()) {
                String low = hdr.toLowerCase(Locale.US);
                if (low.startsWith("range: bytes=")) {
                    hasRange = true;
                    String val = low.substring("range: bytes=".length()).trim();
                    int dash = val.indexOf('-');
                    if (dash >= 0) {
                        String s1 = val.substring(0, dash).trim();
                        String s2 = val.substring(dash + 1).trim();
                        try { if (!s1.isEmpty()) rangeStart = Long.parseLong(s1); } catch (Throwable ignored) {}
                        try { if (!s2.isEmpty()) rangeEnd = Long.parseLong(s2); } catch (Throwable ignored) {}
                    }
                }
            }

            OutputStream out = client.getOutputStream();
            if (path.startsWith("/ping")) {
                String body = "{\"epoch\":" + System.currentTimeMillis() + "}";
                sendTextResponse(out, "200 OK", "application/json", body);
            } else if (path.startsWith("/sync")) {
                VideoItem cur;
                synchronized (hostTracks) {
                    cur = (hostIndex >= 0 && hostIndex < hostTracks.size()) ? hostTracks.get(hostIndex) : null;
                }
                String title = cur != null && cur.title != null ? cur.title : getCurrentTrackTitle();
                String artist = cur != null && cur.artist != null ? cur.artist : "Unknown";
                String ext = cur != null ? guessExtension(cur) : "mp3";
                String curKey = hostTrackKey != null ? hostTrackKey : "";
                String json = "{"
                        + "\"host\":\"" + escJson(deviceHostName) + "\","
                        + "\"trackIndex\":" + hostIndex + ","
                        + "\"trackKey\":\"" + escJson(curKey) + "\","
                        + "\"ext\":\"" + escJson(ext) + "\","
                        + "\"title\":\"" + escJson(title) + "\","
                        + "\"artist\":\"" + escJson(artist) + "\","
                        + "\"playing\":" + isHostPlayingNow() + ","
                        + "\"posMs\":" + getCurrentHostPosMs() + ","
                        + "\"epochMs\":" + System.currentTimeMillis() + ","
                        + "\"trackUrl\":" + (cur != null ? "\"/track/" + hostIndex + "?rev=" + escJson(curKey) + "\"" : "\"\"")
                        + "}";
                sendTextResponse(out, "200 OK", "application/json", json);
            } else if (path.startsWith("/track/")) {
                int qIdx = path.indexOf('?');
                String numStr = (qIdx > 0 ? path.substring(7, qIdx) : path.substring(7)).trim();
                int idx = 0;
                try { idx = Integer.parseInt(numStr); } catch (Throwable ignored) {}
                VideoItem item;
                synchronized (hostTracks) {
                    item = (idx >= 0 && idx < hostTracks.size()) ? hostTracks.get(idx) : null;
                }
                if (item == null || item.uriString == null) {
                    sendTextResponse(out, "404 Not Found", "text/plain", "Track not found");
                } else {
                    streamOfflineTrack(out, item, hasRange, rangeStart, rangeEnd);
                }
            } else {
                sendTextResponse(out, "200 OK", "text/plain", "iPlay Sync Server Running");
            }
            out.flush();
            client.close();
        } catch (Throwable ignored) {
            try { client.close(); } catch (Throwable ignored2) {}
        }
    }

    private String detectAudioMime(VideoItem item) {
        if (item.mimeType != null && !item.mimeType.isEmpty()) return item.mimeType;
        String u = ((item.title != null ? item.title : "") + " " + (item.uriString != null ? item.uriString : "")).toLowerCase(Locale.US);
        if (u.contains(".flac")) return "audio/flac";
        if (u.contains(".m4a") || u.contains(".mp4")) return "audio/mp4";
        if (u.contains(".ogg") || u.contains(".opus")) return "audio/ogg";
        if (u.contains(".wav")) return "audio/wav";
        if (u.contains(".aac")) return "audio/aac";
        return "audio/mpeg";
    }

    private long resolveContentLength(Uri uri, ParcelFileDescriptor pfd) {
        if (pfd != null && pfd.getStatSize() > 0) return pfd.getStatSize();
        Cursor c = null;
        try {
            c = appCtx.getContentResolver().query(uri, new String[]{OpenableColumns.SIZE}, null, null, null);
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.SIZE);
                if (idx >= 0 && !c.isNull(idx)) {
                    long sz = c.getLong(idx);
                    if (sz > 0) return sz;
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) try { c.close(); } catch (Throwable ignored) {}
        }
        return -1;
    }

    private void streamOfflineTrack(OutputStream out, VideoItem item, boolean hasRange, long reqStart, long reqEnd) throws IOException {
        ContentResolver cr = appCtx.getContentResolver();
        Uri uri = Uri.parse(item.uriString);
        ParcelFileDescriptor pfd = null;
        long totalLen = item.sizeBytes;
        try {
            pfd = cr.openFileDescriptor(uri, "r");
            long resolved = resolveContentLength(uri, pfd);
            if (resolved > 0) totalLen = resolved;
        } catch (Throwable ignored) {}

        InputStream is = null;
        try {
            if (pfd != null) {
                is = new FileInputStream(pfd.getFileDescriptor());
            } else if (item.uriString.startsWith("/")) {
                File f = new File(item.uriString);
                if (f.exists()) {
                    if (totalLen <= 0) totalLen = f.length();
                    is = new FileInputStream(f);
                }
            } else if ("file".equalsIgnoreCase(uri.getScheme()) && uri.getPath() != null) {
                File f = new File(uri.getPath());
                if (f.exists()) {
                    if (totalLen <= 0) totalLen = f.length();
                    is = new FileInputStream(f);
                }
            }
            if (is == null) is = cr.openInputStream(uri);

            if (is == null) {
                sendTextResponse(out, "404 Not Found", "text/plain", "Cannot open track");
                return;
            }

            long start = Math.max(0, reqStart);
            if (totalLen <= 0) {
                String hdr = "HTTP/1.1 200 OK\r\n"
                        + "Content-Type: " + detectAudioMime(item) + "\r\n"
                        + "Accept-Ranges: none\r\n"
                        + "Connection: close\r\n\r\n";
                out.write(hdr.getBytes(StandardCharsets.US_ASCII));
                copyStream(is, out, -1);
                return;
            }

            long end = (reqEnd >= start && reqEnd < totalLen) ? reqEnd : (totalLen - 1);
            long contentLen = (end - start) + 1;
            if (start > 0) {
                long toSkip = start;
                while (toSkip > 0) {
                    long sk = is.skip(toSkip);
                    if (sk <= 0) break;
                    toSkip -= sk;
                }
            }
            String status = hasRange ? "206 Partial Content" : "200 OK";
            StringBuilder sb = new StringBuilder();
            sb.append("HTTP/1.1 ").append(status).append("\r\n");
            sb.append("Content-Type: ").append(detectAudioMime(item)).append("\r\n");
            sb.append("Accept-Ranges: bytes\r\n");
            sb.append("Content-Length: ").append(contentLen).append("\r\n");
            if (hasRange) {
                sb.append("Content-Range: bytes ").append(start).append("-").append(end).append("/").append(totalLen).append("\r\n");
            }
            sb.append("Connection: close\r\n\r\n");
            out.write(sb.toString().getBytes(StandardCharsets.US_ASCII));
            copyStream(is, out, contentLen);
        } finally {
            try { if (is != null) is.close(); } catch (Throwable ignored) {}
            try { if (pfd != null) pfd.close(); } catch (Throwable ignored) {}
        }
    }

    private void startUdpBeacon() {
        udpBeaconThread = new Thread(new Runnable() {
            @Override
            public void run() {
                while (isHost) {
                    sendUdpBeaconPacket();
                    updateHostStatusSummary();
                    mainHandler.post(new Runnable() {
                        @Override public void run() { notifyState(); }
                    });
                    try { Thread.sleep(1500); } catch (InterruptedException e) { break; }
                }
            }
        }, "iPlay-UdpBeacon");
        udpBeaconThread.start();
    }

    private void sendUdpBeaconAsync() {
        if (!isHost || serverSocket == null) return;
        httpWorkers.execute(new Runnable() {
            @Override public void run() { sendUdpBeaconPacket(); }
        });
    }

    private void sendUdpBeaconPacket() {
        if (!isHost || serverSocket == null) return;
        DatagramSocket sock = null;
        try {
            String title = getCurrentTrackTitle();
            if (title.isEmpty()) title = "Ready (Tap Play)";
            String msg = "IPLAY_PARTY|" + HTTP_PORT + "|" + deviceHostName.replace("|", " ")
                    + "|" + title.replace("|", " ");
            byte[] data = msg.getBytes(StandardCharsets.UTF_8);
            sock = new DatagramSocket();
            sock.setBroadcast(true);
            Set<String> targets = new HashSet<>();
            targets.add("255.255.255.255");
            targets.add("192.168.43.255");
            targets.add("192.168.137.255");
            targets.add("192.168.49.255");
            try {
                Enumeration<NetworkInterface> ifs = NetworkInterface.getNetworkInterfaces();
                while (ifs != null && ifs.hasMoreElements()) {
                    NetworkInterface nif = ifs.nextElement();
                    if (!nif.isUp() || nif.isLoopback()) continue;
                    for (InterfaceAddress ia : nif.getInterfaceAddresses()) {
                        InetAddress bcast = ia.getBroadcast();
                        if (bcast instanceof Inet4Address) {
                            targets.add(bcast.getHostAddress());
                        }
                    }
                }
            } catch (Throwable ignored) {}
            for (String ip : targets) {
                try {
                    sock.send(new DatagramPacket(data, data.length, InetAddress.getByName(ip), UDP_PORT));
                } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {
        } finally {
            if (sock != null) try { sock.close(); } catch (Throwable ignored) {}
        }
    }

    // -------------------------------------------------------------------------
    // Bluetooth Multi-Phone RFCOMM Sync Server + BLE Presence Beacon
    // -------------------------------------------------------------------------

    private void startBluetoothRfcommServer() {
        if (!hasBtConnectPermission()) {
            log("Bluetooth permission missing — Bluetooth sync off (Wi-Fi active).");
            return;
        }
        BluetoothAdapter adapter = getBtAdapter();
        if (adapter == null || !adapter.isEnabled()) {
            log("Bluetooth OFF hai — Wi-Fi/Hotspot Sync active hai.");
            return;
        }
        try {
            btServerSocket = adapter.listenUsingInsecureRfcommWithServiceRecord(BT_SERVICE_NAME, BT_SYNC_UUID);
            hostingBluetooth = true;
            btAcceptThread = new Thread(new Runnable() {
                @Override
                public void run() {
                    while (isHost && hostingBluetooth && btServerSocket != null) {
                        try {
                            BluetoothSocket sock = btServerSocket.accept();
                            if (sock == null) continue;
                            String name = "Phone";
                            try {
                                if (hasBtConnectPermission() && sock.getRemoteDevice() != null) {
                                    String rn = sock.getRemoteDevice().getName();
                                    if (rn != null && !rn.isEmpty()) name = rn;
                                }
                            } catch (Throwable ignored) {}
                            final BtGuestSession sess = new BtGuestSession(sock, name);
                            btGuests.add(sess);
                            log("🔵 Bluetooth Guest Connected: " + name + " (Total BT: " + btGuests.size() + ")");
                            updateHostStatusSummary();
                            notifyState();
                            startBtSessionReader(sess);
                            pushBtSyncToSession(sess, true);
                        } catch (Throwable e) {
                            break;
                        }
                    }
                }
            }, "iPlay-BtAccept");
            btAcceptThread.start();

            btSyncPushThread = new Thread(new Runnable() {
                @Override
                public void run() {
                    while (isHost && hostingBluetooth) {
                        try { Thread.sleep(2000); } catch (InterruptedException e) { break; }
                        if (!btGuests.isEmpty()) {
                            pushBtSyncToAll(false);
                        }
                    }
                }
            }, "iPlay-BtSyncPulse");
            btSyncPushThread.start();
        } catch (Throwable e) {
            hostingBluetooth = false;
            log("Bluetooth server start note: " + e.getMessage());
        }
    }

    private void startBlePresenceBeacon() {
        if (!hasBtAdvertisePermission()) return;
        try {
            BluetoothAdapter adapter = getBtAdapter();
            if (adapter == null || !adapter.isEnabled()) return;
            bleAdvertiser = adapter.getBluetoothLeAdvertiser();
            if (bleAdvertiser == null) return;
            AdvertiseSettings settings = new AdvertiseSettings.Builder()
                    .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                    .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
                    .setConnectable(false)
                    .build();
            AdvertiseData data = new AdvertiseData.Builder()
                    .setIncludeDeviceName(false)
                    .addServiceUuid(new ParcelUuid(BT_SYNC_UUID))
                    .build();
            bleAdvCallback = new AdvertiseCallback() {
                @Override public void onStartSuccess(AdvertiseSettings settingsInEffect) {
                    log("🔵 BLE Beacon broadcasting iPlay Party Sync");
                }
            };
            bleAdvertiser.startAdvertising(settings, data, bleAdvCallback);
        } catch (Throwable ignored) {}
    }

    private void startBtSessionReader(final BtGuestSession sess) {
        btSendPool.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    BufferedReader br = new BufferedReader(new InputStreamReader(sess.socket.getInputStream(), StandardCharsets.UTF_8));
                    String line;
                    while (isHost && sess.alive && (line = br.readLine()) != null) {
                        if (line.startsWith("BT_PING|")) {
                            String clientTs = line.substring(8).trim();
                            sendBtLine(sess, "BT_PONG|" + clientTs + "|" + System.currentTimeMillis());
                        } else if (line.startsWith("BT_REQ_TRACK|")) {
                            int reqIdx = 0;
                            try { reqIdx = Integer.parseInt(line.substring(13).trim()); } catch (Throwable ignored) {}
                            sendBtTrackFile(sess, reqIdx);
                        }
                    }
                } catch (Throwable ignored) {
                } finally {
                    sess.closeQuiet();
                    btGuests.remove(sess);
                    updateHostStatusSummary();
                    notifyState();
                }
            }
        });
    }

    private void sendBtLine(BtGuestSession sess, String line) {
        if (!sess.alive) return;
        synchronized (sess.writeLock) {
            try {
                sess.out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
                sess.out.flush();
            } catch (Throwable e) {
                sess.closeQuiet();
                btGuests.remove(sess);
            }
        }
    }

    private void pushBtSyncToAll(final boolean includeTrackNotice) {
        for (final BtGuestSession sess : btGuests) {
            if (!sess.alive) {
                btGuests.remove(sess);
                continue;
            }
            btSendPool.execute(new Runnable() {
                @Override public void run() { pushBtSyncToSession(sess, includeTrackNotice); }
            });
        }
    }

    private void pushBtSyncToSession(BtGuestSession sess, boolean forceTrackCheck) {
        if (!isHost || !sess.alive) return;
        VideoItem cur;
        synchronized (hostTracks) {
            cur = (hostIndex >= 0 && hostIndex < hostTracks.size()) ? hostTracks.get(hostIndex) : null;
        }
        String title = (cur != null && cur.title != null ? cur.title : getCurrentTrackTitle()).replace("|", " ").replace("\n", " ");
        String artist = (cur != null && cur.artist != null ? cur.artist : "iPlay").replace("|", " ").replace("\n", " ");
        String line = "BT_SYNC|" + hostIndex + "|" + (isHostPlayingNow() ? "1" : "0")
                + "|" + getCurrentHostPosMs() + "|" + System.currentTimeMillis()
                + "|" + title + "|" + artist;
        sendBtLine(sess, line);
    }

    private void sendBtTrackFile(BtGuestSession sess, int idx) {
        VideoItem item;
        synchronized (hostTracks) {
            item = (idx >= 0 && idx < hostTracks.size()) ? hostTracks.get(idx) : null;
        }
        if (item == null || item.uriString == null) return;
        Uri uri = Uri.parse(item.uriString);
        ParcelFileDescriptor pfd = null;
        InputStream is = null;
        try {
            pfd = appCtx.getContentResolver().openFileDescriptor(uri, "r");
            long len = resolveContentLength(uri, pfd);
            if (len <= 0) {
                // Buffer into memory cleanly if SAF stream didn't expose length (cap 30MB)
                InputStream tmp = pfd != null ? new FileInputStream(pfd.getFileDescriptor())
                        : appCtx.getContentResolver().openInputStream(uri);
                if (tmp == null) return;
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = tmp.read(buf)) > 0) bos.write(buf, 0, n);
                tmp.close();
                byte[] bytes = bos.toByteArray();
                String ext = guessExtension(item);
                String safeTitle = (item.title != null ? item.title : "Track").replace("|", " ").replace("\n", " ");
                synchronized (sess.writeLock) {
                    sess.out.write(("BT_FILE_START|" + idx + "|" + bytes.length + "|" + ext + "|" + safeTitle + "\n").getBytes(StandardCharsets.UTF_8));
                    sess.out.write(bytes);
                    sess.out.write("\nBT_FILE_END\n".getBytes(StandardCharsets.UTF_8));
                    sess.out.flush();
                }
            } else {
                is = pfd != null ? new FileInputStream(pfd.getFileDescriptor())
                        : appCtx.getContentResolver().openInputStream(uri);
                if (is == null) return;
                String ext = guessExtension(item);
                String safeTitle = (item.title != null ? item.title : "Track").replace("|", " ").replace("\n", " ");
                synchronized (sess.writeLock) {
                    sess.out.write(("BT_FILE_START|" + idx + "|" + len + "|" + ext + "|" + safeTitle + "\n").getBytes(StandardCharsets.UTF_8));
                    byte[] buf = new byte[8192];
                    long remaining = len;
                    while (remaining > 0) {
                        int n = is.read(buf, 0, (int) Math.min(buf.length, remaining));
                        if (n <= 0) break;
                        sess.out.write(buf, 0, n);
                        remaining -= n;
                    }
                    while (remaining > 0) {
                        sess.out.write(0);
                        remaining--;
                    }
                    sess.out.write("\nBT_FILE_END\n".getBytes(StandardCharsets.UTF_8));
                    sess.out.flush();
                }
            }
            sess.lastSentTrackIdx = idx;
            pushBtSyncToSession(sess, false);
        } catch (Throwable e) {
            log("BT track send err: " + e.getMessage());
        } finally {
            try { if (is != null) is.close(); } catch (Throwable ignored) {}
            try { if (pfd != null) pfd.close(); } catch (Throwable ignored) {}
        }
    }

    private String guessExtension(VideoItem item) {
        String s = ((item.title != null ? item.title : "") + " " + (item.uriString != null ? item.uriString : "")).toLowerCase(Locale.US);
        if (s.contains(".flac")) return "flac";
        if (s.contains(".m4a")) return "m4a";
        if (s.contains(".ogg")) return "ogg";
        if (s.contains(".wav")) return "wav";
        if (s.contains(".aac")) return "aac";
        return "mp3";
    }

    // =========================================================================
    //  GUEST DISCOVERY (Wi-Fi MulticastLock + UDP + Active DHCP Gateway Probe)
    // =========================================================================

    public void startDiscovery() {
        if (discovering) return;
        discovering = true;
        discoveredMap.clear();
        acquireMulticastLock();

        udpListenThread = new Thread(new Runnable() {
            @Override
            public void run() {
                DatagramSocket sock = null;
                try {
                    sock = new DatagramSocket(null);
                    sock.setReuseAddress(true);
                    sock.setBroadcast(true);
                    sock.bind(new InetSocketAddress(UDP_PORT));
                    sock.setSoTimeout(1400);
                    byte[] buf = new byte[512];
                    while (discovering) {
                        DatagramPacket pkt = new DatagramPacket(buf, buf.length);
                        try {
                            sock.receive(pkt);
                            String msg = new String(pkt.getData(), 0, pkt.getLength(), StandardCharsets.UTF_8);
                            if (msg.startsWith("IPLAY_PARTY|")) {
                                String[] p = msg.split("\\|", 4);
                                int port = p.length > 1 ? safeParseInt(p[1], HTTP_PORT) : HTTP_PORT;
                                String name = p.length > 2 ? p[2] : "iPlay Host";
                                String song = p.length > 3 ? p[3] : "";
                                String ip = pkt.getAddress().getHostAddress();
                                if (ip != null && !ip.equals(getLocalIpAddress())) {
                                    discoveredMap.put(ip, new DiscoveredHost(ip, port, name, song, System.currentTimeMillis()));
                                    notifyHosts();
                                }
                            }
                        } catch (SocketTimeoutException ignored) {
                            pruneOldHosts();
                        }
                    }
                } catch (Throwable e) {
                    log("UDP discovery note: " + e.getMessage());
                } finally {
                    if (sock != null) sock.close();
                }
            }
        }, "iPlay-UdpDiscover");
        udpListenThread.start();

        // Active HTTP /sync gateway + /24 subnet scanner: ensures Guests find Hosts on Hotspots AND routers even if UDP is blocked
        gatewayProbeThread = new Thread(new Runnable() {
            @Override
            public void run() {
                ExecutorService scanPool = Executors.newFixedThreadPool(24);
                try {
                    int cycle = 0;
                    while (discovering) {
                        final String selfIp = getLocalIpAddress();
                        Set<String> gateways = collectGatewayCandidates();
                        for (String ip : gateways) {
                            if (!discovering) break;
                            if (ip == null || ip.equals(selfIp)) continue;
                            probeSyncEndpoint(ip, 450);
                        }
                        // Scan local /24 subnet on cycle 0, 2, 4... so same-Wi-Fi phones find each other in <1s
                        if ((cycle % 2 == 0) && selfIp != null && !selfIp.equals("192.168.43.1")) {
                            int dot = selfIp.lastIndexOf('.');
                            if (dot > 0) {
                                final String prefix = selfIp.substring(0, dot + 1);
                                final java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(253);
                                for (int hostNum = 1; hostNum <= 254; hostNum++) {
                                    final String cand = prefix + hostNum;
                                    if (cand.equals(selfIp) || gateways.contains(cand)) {
                                        latch.countDown();
                                        continue;
                                    }
                                    try {
                                        scanPool.execute(new Runnable() {
                                            @Override public void run() {
                                                try {
                                                    if (discovering) probeSyncEndpoint(cand, 240);
                                                } finally {
                                                    latch.countDown();
                                                }
                                            }
                                        });
                                    } catch (Throwable ignored) {
                                        latch.countDown();
                                    }
                                }
                                try { latch.await(1800, java.util.concurrent.TimeUnit.MILLISECONDS); } catch (Throwable ignored) {}
                            }
                        }
                        cycle++;
                        try { Thread.sleep(1400); } catch (InterruptedException e) { break; }
                    }
                } finally {
                    scanPool.shutdownNow();
                }
            }
        }, "iPlay-GatewayProbe");
        gatewayProbeThread.start();
    }

    private void probeSyncEndpoint(String ip, int timeoutMs) {
        try {
            String json = httpGet("http://" + ip + ":" + HTTP_PORT + "/sync", timeoutMs);
            if (json != null && json.contains("\"epochMs\"")) {
                String name = extractJsonString(json, "host");
                String title = extractJsonString(json, "title");
                discoveredMap.put(ip, new DiscoveredHost(
                        ip, HTTP_PORT,
                        name.isEmpty() ? "iPlay Host" : name,
                        title.isEmpty() ? "Live Ready" : title,
                        System.currentTimeMillis()));
                notifyHosts();
            }
        } catch (Throwable ignored) {}
    }

    private Set<String> collectGatewayCandidates() {
        Set<String> ips = new HashSet<>();
        try {
            ConnectivityManager cm = (ConnectivityManager) appCtx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null && Build.VERSION.SDK_INT >= 23) {
                Network net = cm.getActiveNetwork();
                if (net != null) {
                    LinkProperties lp = cm.getLinkProperties(net);
                    if (lp != null) {
                        for (RouteInfo ri : lp.getRoutes()) {
                            InetAddress gw = ri.getGateway();
                            if (gw instanceof Inet4Address && !gw.isAnyLocalAddress() && !gw.isLoopbackAddress()) {
                                ips.add(gw.getHostAddress());
                            }
                        }
                    }
                }
            }
            WifiManager wm = (WifiManager) appCtx.getSystemService(Context.WIFI_SERVICE);
            if (wm != null) {
                DhcpInfo dhcp = wm.getDhcpInfo();
                if (dhcp != null && dhcp.gateway != 0) {
                    int gw = dhcp.gateway;
                    ips.add(String.format(Locale.US, "%d.%d.%d.%d",
                            (gw & 0xff), (gw >> 8 & 0xff), (gw >> 16 & 0xff), (gw >> 24 & 0xff)));
                }
            }
        } catch (Throwable ignored) {}
        String selfIp = getLocalIpAddress();
        if (selfIp != null) {
            int dot = selfIp.lastIndexOf('.');
            if (dot > 0) ips.add(selfIp.substring(0, dot + 1) + "1"); // Hotspot owner is almost always .1
        }
        ips.add("192.168.43.1");  // Standard Android Portable Hotspot
        ips.add("192.168.137.1"); // Windows / Share hotspot
        ips.add("192.168.49.1");  // Wi-Fi Direct group owner
        return ips;
    }

    private void acquireMulticastLock() {
        try {
            WifiManager wm = (WifiManager) appCtx.getSystemService(Context.WIFI_SERVICE);
            if (wm != null) {
                if (multicastLock == null) {
                    multicastLock = wm.createMulticastLock("iPlayPartyMulticast");
                    multicastLock.setReferenceCounted(false);
                }
                if (!multicastLock.isHeld()) multicastLock.acquire();
            }
        } catch (Throwable ignored) {}
    }

    private void releaseMulticastLock() {
        try {
            if (multicastLock != null && multicastLock.isHeld()) multicastLock.release();
        } catch (Throwable ignored) {}
    }

    public void stopDiscovery() {
        discovering = false;
        releaseMulticastLock();
        if (udpListenThread != null) { udpListenThread.interrupt(); udpListenThread = null; }
        if (gatewayProbeThread != null) { gatewayProbeThread.interrupt(); gatewayProbeThread = null; }
    }

    private void pruneOldHosts() {
        long now = System.currentTimeMillis();
        boolean changed = false;
        List<String> keys = new ArrayList<>(discoveredMap.keySet());
        for (String k : keys) {
            DiscoveredHost h = discoveredMap.get(k);
            if (h != null && (now - h.lastSeenMs) > 6500) {
                discoveredMap.remove(k);
                changed = true;
            }
        }
        if (changed) notifyHosts();
    }

    // =========================================================================
    //  GUEST JOIN: WI-FI / HOTSPOT
    // =========================================================================

    public void joinHost(final String hostIp, final int port) {
        stopAll();
        activeInstance = this;
        isGuest = true;
        isBluetoothGuest = false;
        isHost = false;
        guestHostIp = hostIp;
        guestHostPort = port > 0 ? port : HTTP_PORT;
        guestLoadedIndex = -999;
        guestLoadedTrackKey = "";
        guestDownloadingTrackKey = "";
        guestPrepared = false;
        lastSeekCorrectMs = 0L;
        statusText = "Connecting Wi-Fi to " + hostIp + "...";
        notifyState();

        guestPollThread = new Thread(new Runnable() {
            @Override
            public void run() {
                calibrateClockOffsetWifi();
                long lastCalibMs = System.currentTimeMillis();
                while (isGuest && !isBluetoothGuest) {
                    try {
                        if (System.currentTimeMillis() - lastCalibMs > 8000) {
                            calibrateClockOffsetWifi();
                            lastCalibMs = System.currentTimeMillis();
                        }
                        String json = httpGet("http://" + guestHostIp + ":" + guestHostPort + "/sync", 2200);
                        if (json != null && !json.isEmpty()) {
                            applyHostSyncJsonWifi(json);
                        }
                    } catch (Throwable e) {
                        log("Wi-Fi waiting for host (" + guestHostIp + "): " + e.getMessage());
                    }
                    try { Thread.sleep(1100); } catch (InterruptedException e) { break; }
                }
            }
        }, "iPlay-WifiGuest");
        guestPollThread.start();
    }

    private void calibrateClockOffsetWifi() {
        try {
            long t0 = System.currentTimeMillis();
            String resp = httpGet("http://" + guestHostIp + ":" + guestHostPort + "/ping", 1200);
            long t1 = System.currentTimeMillis();
            if (resp != null && resp.contains("epoch")) {
                long hostEpoch = extractJsonLong(resp, "epoch");
                long rtt = Math.max(0, t1 - t0);
                clockOffsetMs = hostEpoch - (t0 + rtt / 2);
            }
        } catch (Throwable ignored) {}
    }

    private void applyHostSyncJsonWifi(String json) {
        final int idx = (int) extractJsonLong(json, "trackIndex");
        final String trackKey = extractJsonString(json, "trackKey");
        final String trackExt = extractJsonString(json, "ext");
        final String trackUrl = extractJsonString(json, "trackUrl");
        final boolean playing = json.contains("\"playing\":true");
        final long hostPos = extractJsonLong(json, "posMs");
        final long hostEpoch = extractJsonLong(json, "epochMs");
        final String title = extractJsonString(json, "title");
        final String hostName = extractJsonString(json, "host");
        guestTrackTitle = title;

        if (trackUrl == null || trackUrl.isEmpty()) {
            mainHandler.post(new Runnable() {
                @Override public void run() {
                    if (!isGuest || isBluetoothGuest) return;
                    statusText = "🟢 Connected to " + (hostName.isEmpty() ? guestHostIp : hostName)
                            + " • Waiting for song…";
                    notifyState();
                }
            });
            return;
        }

        final String effectiveKey = (trackKey != null && !trackKey.isEmpty()) ? trackKey : String.valueOf(idx);
        guestTargetIdx = idx;
        guestHostPlaying = playing;
        guestHostPosMs = hostPos;
        guestHostEpochMs = hostEpoch;

        long localEstAtHostEpoch = hostEpoch - clockOffsetMs;
        long elapsedSinceSample = Math.max(0, System.currentTimeMillis() - localEstAtHostEpoch);
        final long expectedPosMs = playing ? (hostPos + elapsedSinceSample) : hostPos;

        if (!effectiveKey.equals(guestLoadedTrackKey)) {
            if (!effectiveKey.equals(guestDownloadingTrackKey)) {
                guestDownloadingTrackKey = effectiveKey;
                final String httpTrackUrl = "http://" + guestHostIp + ":" + guestHostPort + trackUrl;
                final String safeExt = (trackExt != null && !trackExt.isEmpty()) ? trackExt.replaceAll("[^a-zA-Z0-9]", "") : "mp3";
                mainHandler.post(new Runnable() {
                    @Override public void run() {
                        if (!isGuest || isBluetoothGuest) return;
                        statusText = "⏬ Loading from " + hostName + ": " + title + "...";
                        notifyState();
                    }
                });
                httpWorkers.execute(new Runnable() {
                    @Override public void run() {
                        String playableUri = downloadTrackToCache(httpTrackUrl, effectiveKey, safeExt);
                        if (playableUri == null) playableUri = httpTrackUrl;
                        if (!isGuest || isBluetoothGuest || !effectiveKey.equals(guestDownloadingTrackKey)) return;
                        long localEst2 = guestHostEpochMs - clockOffsetMs;
                        long el2 = Math.max(0, System.currentTimeMillis() - localEst2);
                        final long posNow = guestHostPlaying ? (guestHostPosMs + el2) : guestHostPosMs;
                        final boolean playNow = guestHostPlaying;
                        final String finalUri = playableUri;
                        mainHandler.post(new Runnable() {
                            @Override public void run() {
                                if (!isGuest || isBluetoothGuest) return;
                                guestLoadedIndex = idx;
                                guestLoadedTrackKey = effectiveKey;
                                guestDownloadingTrackKey = "";
                                guestPrepared = false;
                                lastSeekCorrectMs = System.currentTimeMillis();
                                startGuestPlayer(finalUri, posNow, playNow);
                                statusText = "🟢 Wi-Fi Synced (" + hostName + "): " + title;
                                notifyState();
                            }
                        });
                    }
                });
            }
            return;
        }

        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                if (!isGuest || isBluetoothGuest) return;
                syncGuestPlayerPosition(playing, expectedPosMs, "🟢 Wi-Fi Sync (" + hostName + "): " + title);
            }
        });
    }

    private String downloadTrackToCache(String urlStr, String key, String ext) {
        java.net.HttpURLConnection conn = null;
        File outFile = new File(appCtx.getCacheDir(), "iplay_wifi_" + key.replaceAll("[^a-zA-Z0-9_]", "_") + "." + ext);
        if (outFile.exists() && outFile.length() > 16384) {
            return Uri.fromFile(outFile).toString();
        }
        synchronized (wifiDownloadLock) {
            try {
                conn = (java.net.HttpURLConnection) new java.net.URL(urlStr).openConnection();
                conn.setConnectTimeout(3500);
                conn.setReadTimeout(8000);
                if (conn.getResponseCode() < 200 || conn.getResponseCode() >= 300) return null;
                long len = conn.getContentLengthLong();
                if (len > 38L * 1024L * 1024L) return null; // Stream huge lossless/long files directly
                File tmp = new File(appCtx.getCacheDir(), "tmp_" + outFile.getName());
                try (InputStream in = new BufferedInputStream(conn.getInputStream(), 32768);
                     FileOutputStream fos = new FileOutputStream(tmp)) {
                    byte[] buf = new byte[32768];
                    long total = 0;
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        if (!isGuest || isBluetoothGuest) return null;
                        fos.write(buf, 0, n);
                        total += n;
                        if (total > 38L * 1024L * 1024L) return null;
                    }
                }
                if (tmp.length() > 1024) {
                    if (outFile.exists()) outFile.delete();
                    if (tmp.renameTo(outFile)) return Uri.fromFile(outFile).toString();
                    return Uri.fromFile(tmp).toString();
                }
            } catch (Throwable ignored) {
            } finally {
                if (conn != null) try { conn.disconnect(); } catch (Throwable ignored) {}
            }
        }
        return null;
    }

    // =========================================================================
    //  GUEST JOIN: BLUETOOTH MULTI-PHONE RFCOMM
    // =========================================================================

    public void joinBluetoothHost(final BluetoothDevice device) {
        if (device == null) return;
        if (!hasBtConnectPermission()) {
            log("Bluetooth permission chahiye!");
            return;
        }
        stopAll();
        activeInstance = this;
        isGuest = true;
        isBluetoothGuest = true;
        isHost = false;
        guestLoadedIndex = -999;
        guestDownloadingIndex = -999;
        guestPrepared = false;
        btCachedTrackPaths.clear();

        String dName = "Host Phone";
        try {
            String n = device.getName();
            if (n != null && !n.isEmpty()) dName = n;
        } catch (SecurityException ignored) {}
        guestHostBtName = dName;
        statusText = "🔵 Connecting Bluetooth to " + guestHostBtName + "...";
        notifyState();

        btGuestReadThread = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    BluetoothAdapter adapter = getBtAdapter();
                    try {
                        if (adapter != null && hasBtScanPermission() && adapter.isDiscovering()) {
                            adapter.cancelDiscovery();
                        }
                    } catch (Throwable ignored) {}

                    btGuestSocket = device.createInsecureRfcommSocketToServiceRecord(BT_SYNC_UUID);
                    btGuestSocket.connect();
                    btGuestOut = btGuestSocket.getOutputStream();
                    log("🔵 Bluetooth Connected to " + guestHostBtName + "!");

                    startBtGuestPingLoop();

                    DataInputStream dis = new DataInputStream(new BufferedInputStream(btGuestSocket.getInputStream(), 16384));
                    while (isGuest && isBluetoothGuest && btGuestSocket.isConnected()) {
                        String line = readAsciiLine(dis);
                        if (line == null) break;
                        if (line.isEmpty()) continue;

                        if (line.startsWith("BT_PONG|")) {
                            String[] p = line.split("\\|");
                            if (p.length >= 3) {
                                long sent = safeParseLong(p[1], System.currentTimeMillis());
                                long hostNow = safeParseLong(p[2], System.currentTimeMillis());
                                long now = System.currentTimeMillis();
                                long rtt = Math.max(0, now - sent);
                                clockOffsetMs = hostNow - (sent + rtt / 2);
                            }
                        } else if (line.startsWith("BT_SYNC|")) {
                            handleBtSyncMessage(line);
                        } else if (line.startsWith("BT_FILE_START|")) {
                            receiveBtTrackFile(line, dis);
                        }
                    }
                } catch (Throwable e) {
                    log("Bluetooth connection ended: " + e.getMessage());
                    statusText = "Bluetooth disconnected (" + e.getMessage() + ")";
                } finally {
                    mainHandler.post(new Runnable() {
                        @Override public void run() { notifyState(); }
                    });
                }
            }
        }, "iPlay-BtGuestRead");
        btGuestReadThread.start();
    }

    private void startBtGuestPingLoop() {
        btGuestPingThread = new Thread(new Runnable() {
            @Override
            public void run() {
                while (isGuest && isBluetoothGuest && btGuestSocket != null && btGuestSocket.isConnected()) {
                    sendBtGuestLine("BT_PING|" + System.currentTimeMillis());
                    try { Thread.sleep(2500); } catch (InterruptedException e) { break; }
                }
            }
        }, "iPlay-BtGuestPing");
        btGuestPingThread.start();
    }

    private void sendBtGuestLine(String line) {
        synchronized (btGuestWriteLock) {
            try {
                if (btGuestOut != null) {
                    btGuestOut.write((line + "\n").getBytes(StandardCharsets.UTF_8));
                    btGuestOut.flush();
                }
            } catch (Throwable ignored) {}
        }
    }

    private void handleBtSyncMessage(String line) {
        String[] p = line.split("\\|", 7);
        if (p.length < 5) return;
        final int idx = safeParseInt(p[1], 0);
        final boolean playing = "1".equals(p[2]);
        final long hostPos = safeParseLong(p[3], 0L);
        final long hostEpoch = safeParseLong(p[4], System.currentTimeMillis());
        final String title = p.length > 5 ? p[5] : "Music";
        final String artist = p.length > 6 ? p[6] : "iPlay";

        guestTargetIdx = idx;
        guestHostPlaying = playing;
        guestHostPosMs = hostPos;
        guestHostEpochMs = hostEpoch;
        guestTrackTitle = title;
        guestTrackArtist = artist;

        final String cachedPath = btCachedTrackPaths.get(idx);
        if (cachedPath == null || !new File(cachedPath).exists()) {
            if (guestDownloadingIndex != idx) {
                guestDownloadingIndex = idx;
                statusText = "🔵 Receiving Bluetooth song: " + title + "...";
                sendBtGuestLine("BT_REQ_TRACK|" + idx);
                mainHandler.post(new Runnable() {
                    @Override public void run() { notifyState(); }
                });
            }
            return;
        }

        long localEst = hostEpoch - clockOffsetMs;
        long elapsed = Math.max(0L, System.currentTimeMillis() - localEst);
        final long expectedPosMs = playing ? (hostPos + elapsed) : hostPos;

        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                if (!isGuest || !isBluetoothGuest) return;
                if (idx != guestLoadedIndex) {
                    guestLoadedIndex = idx;
                    guestPrepared = false;
                    startGuestPlayer(Uri.fromFile(new File(cachedPath)).toString(), expectedPosMs, playing);
                    statusText = "🔵 BT Synced (" + guestHostBtName + "): " + title;
                    notifyState();
                    return;
                }
                syncGuestPlayerPosition(playing, expectedPosMs, "🔵 BT Sync (" + guestHostBtName + "): " + title);
            }
        });
    }

    private void receiveBtTrackFile(String headerLine, DataInputStream dis) throws IOException {
        String[] p = headerLine.split("\\|", 5);
        if (p.length < 4) return;
        final int idx = safeParseInt(p[1], 0);
        final long len = safeParseLong(p[2], 0);
        String ext = p[3].replaceAll("[^a-zA-Z0-9]", "");
        if (ext.isEmpty()) ext = "mp3";
        final String title = p.length > 4 ? p[4] : "Synced Track";

        File outFile = new File(appCtx.getCacheDir(), "iplay_bt_party_" + idx + "." + ext);
        FileOutputStream fos = new FileOutputStream(outFile);
        try {
            byte[] buf = new byte[8192];
            long remaining = len;
            while (remaining > 0) {
                int toRead = (int) Math.min(buf.length, remaining);
                int n = dis.read(buf, 0, toRead);
                if (n <= 0) throw new IOException("EOF during BT transfer");
                fos.write(buf, 0, n);
                remaining -= n;
            }
            fos.flush();
        } finally {
            fos.close();
        }

        btCachedTrackPaths.put(idx, outFile.getAbsolutePath());
        guestDownloadingIndex = -999;
        log("🔵 Bluetooth Track Ready: " + title + " (" + (len / 1024) + " KB)");

        if (idx == guestTargetIdx) {
            long localEst = guestHostEpochMs - clockOffsetMs;
            long elapsed = Math.max(0L, System.currentTimeMillis() - localEst);
            final long expectedPosMs = guestHostPlaying ? (guestHostPosMs + elapsed) : guestHostPosMs;
            final boolean playNow = guestHostPlaying;
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    if (!isGuest || !isBluetoothGuest) return;
                    guestLoadedIndex = idx;
                    guestPrepared = false;
                    startGuestPlayer(Uri.fromFile(outFile).toString(), expectedPosMs, playNow);
                    statusText = "🔵 BT Synced (" + guestHostBtName + "): " + title;
                    notifyState();
                }
            });
        }
    }

    private String readAsciiLine(DataInputStream dis) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream(128);
        int b;
        while ((b = dis.read()) != -1) {
            if (b == '\n') break;
            if (b != '\r') bos.write(b);
        }
        if (b == -1 && bos.size() == 0) return null;
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }

    // -------------------------------------------------------------------------
    // Guest Shared Lock-Step UniversalPlayer
    // -------------------------------------------------------------------------

    private void startGuestPlayer(String mediaUrl, final long initialPosMs, final boolean shouldPlay) {
        releaseGuestPlayer();
        guestPlayer = new UniversalPlayer(appCtx, true);
        guestPlayer.setWakeLockEnabled(true);
        guestPlayer.setCallbacks(new UniversalPlayer.Callbacks() {
            @Override public void onPrepared(UniversalPlayer p) {
                if (p != guestPlayer) return;
                guestPrepared = true;
                if (initialPosMs > 500) p.seekTo((int) initialPosMs);
                if (shouldPlay) p.start();
                notifyState();
            }
            @Override public void onVideoSizeChanged(UniversalPlayer p, int width, int height) {}
            @Override public void onCompletion(UniversalPlayer p) {}
            @Override public void onError(UniversalPlayer p, String error) {
                log("Guest player err: " + error);
            }
        });
        guestPlayer.openAndPrepareAsync(mediaUrl);
    }

    private void syncGuestPlayerPosition(boolean playing, long expectedPosMs, String activeBadge) {
        if (guestPlayer == null || !guestPrepared) return;
        long now = System.currentTimeMillis();
        if (playing && !guestPlayer.isPlaying()) {
            guestPlayer.seekTo((int) Math.max(0, expectedPosMs));
            guestPlayer.start();
            lastSeekCorrectMs = now;
        } else if (!playing && guestPlayer.isPlaying()) {
            guestPlayer.pause();
            guestPlayer.seekTo((int) Math.max(0, expectedPosMs));
            lastSeekCorrectMs = now;
        } else if (playing) {
            long actual = guestPlayer.getCurrentPosition();
            long drift = actual - expectedPosMs;
            if (Math.abs(drift) > 450 && (now - lastSeekCorrectMs) > 4000) {
                guestPlayer.seekTo((int) Math.max(0, expectedPosMs + 40));
                lastSeekCorrectMs = now;
            }
            statusText = activeBadge + " (" + (drift >= 0 ? "+" : "") + drift + "ms)";
            notifyState();
        }
    }

    private void releaseGuestPlayer() {
        guestPrepared = false;
        if (guestPlayer != null) {
            try { guestPlayer.release(); } catch (Throwable ignored) {}
            guestPlayer = null;
        }
    }

    // =========================================================================
    //  STOP & CLEANUP
    // =========================================================================

    public void stopAll() {
        isHost = false;
        isGuest = false;
        isBluetoothGuest = false;
        hostingBluetooth = false;
        stopDiscovery();

        if (udpBeaconThread != null) { udpBeaconThread.interrupt(); udpBeaconThread = null; }
        if (guestPollThread != null) { guestPollThread.interrupt(); guestPollThread = null; }
        if (btAcceptThread != null) { btAcceptThread.interrupt(); btAcceptThread = null; }
        if (btSyncPushThread != null) { btSyncPushThread.interrupt(); btSyncPushThread = null; }
        if (btGuestReadThread != null) { btGuestReadThread.interrupt(); btGuestReadThread = null; }
        if (btGuestPingThread != null) { btGuestPingThread.interrupt(); btGuestPingThread = null; }

        try { if (serverSocket != null) serverSocket.close(); } catch (Throwable ignored) {}
        serverSocket = null;

        try { if (btServerSocket != null) btServerSocket.close(); } catch (Throwable ignored) {}
        btServerSocket = null;

        try {
            if (bleAdvertiser != null && bleAdvCallback != null && hasBtAdvertisePermission()) {
                bleAdvertiser.stopAdvertising(bleAdvCallback);
            }
        } catch (Throwable ignored) {}
        bleAdvertiser = null;
        bleAdvCallback = null;

        for (BtGuestSession s : btGuests) s.closeQuiet();
        btGuests.clear();

        try { if (btGuestSocket != null) btGuestSocket.close(); } catch (Throwable ignored) {}
        btGuestSocket = null;
        btGuestOut = null;

        releaseGuestPlayer();
        wifiGuestsLastSeen.clear();
        guestLoadedIndex = -999;
        guestLoadedTrackKey = "";
        guestDownloadingTrackKey = "";
        hostTrackKey = "";
        lastSeekCorrectMs = 0L;
        statusText = "Stopped";
        notifyState();
    }

    // =========================================================================
    //  HELPERS
    // =========================================================================

    private void notifyState() {
        if (listener == null) return;
        mainHandler.post(new Runnable() {
            @Override public void run() { if (listener != null) listener.onStateChanged(); }
        });
    }

    private void notifyHosts() {
        if (listener == null) return;
        final List<DiscoveredHost> list = new ArrayList<>(discoveredMap.values());
        mainHandler.post(new Runnable() {
            @Override public void run() { if (listener != null) listener.onHostsDiscovered(list); }
        });
    }

    private void log(final String msg) {
        if (listener == null) return;
        mainHandler.post(new Runnable() {
            @Override public void run() { if (listener != null) listener.onLog(msg); }
        });
    }

    private static String httpGet(String urlStr, int timeoutMs) throws IOException {
        java.net.HttpURLConnection conn = (java.net.HttpURLConnection) new java.net.URL(urlStr).openConnection();
        conn.setConnectTimeout(timeoutMs);
        conn.setReadTimeout(timeoutMs);
        conn.setRequestMethod("GET");
        try {
            if (conn.getResponseCode() != 200) return null;
            BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            br.close();
            return sb.toString();
        } finally {
            conn.disconnect();
        }
    }

    private static void sendTextResponse(OutputStream out, String status, String ctype, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        String hdr = "HTTP/1.1 " + status + "\r\n"
                + "Content-Type: " + ctype + "; charset=utf-8\r\n"
                + "Content-Length: " + bytes.length + "\r\n"
                + "Connection: close\r\n\r\n";
        out.write(hdr.getBytes(StandardCharsets.US_ASCII));
        out.write(bytes);
    }

    private static void copyStream(InputStream is, OutputStream out, long maxBytes) throws IOException {
        byte[] buf = new byte[16384];
        long rem = maxBytes;
        while (true) {
            int toRead = maxBytes < 0 ? buf.length : (int) Math.min(buf.length, rem);
            if (toRead <= 0) break;
            int n = is.read(buf, 0, toRead);
            if (n <= 0) break;
            out.write(buf, 0, n);
            if (maxBytes >= 0) rem -= n;
        }
    }

    private static String escJson(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").replace("\r", " ");
    }

    private static long extractJsonLong(String json, String key) {
        String pat = "\"" + key + "\":";
        int i = json.indexOf(pat);
        if (i < 0) return 0;
        int start = i + pat.length();
        while (start < json.length() && (json.charAt(start) == ' ')) start++;
        int end = start;
        while (end < json.length() && (Character.isDigit(json.charAt(end)) || json.charAt(end) == '-')) end++;
        try { return Long.parseLong(json.substring(start, end)); } catch (Throwable ignored) { return 0; }
    }

    private static String extractJsonString(String json, String key) {
        String pat = "\"" + key + "\":\"";
        int i = json.indexOf(pat);
        if (i < 0) return "";
        int start = i + pat.length();
        int end = start;
        while (end < json.length()) {
            char c = json.charAt(end);
            if (c == '"' && (end == start || json.charAt(end - 1) != '\\')) break;
            end++;
        }
        return json.substring(start, end).replace("\\\"", "\"");
    }

    private static int safeParseInt(String s, int def) {
        try { return Integer.parseInt(s.trim()); } catch (Throwable ignored) { return def; }
    }

    private static long safeParseLong(String s, long def) {
        try { return Long.parseLong(s.trim()); } catch (Throwable ignored) { return def; }
    }
}
