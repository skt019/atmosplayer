package com.buddyapps.iplay;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.ConnectivityManager;
import android.net.DhcpInfo;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.RouteInfo;
import android.net.Uri;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Friendly Multi-Device Music Sharing Engine (v9.3 — Zero Bluetooth):
 *  1) Offline Wi-Fi / Hotspot + Any Browser Web Player:
 *     - Built-in HTTP/1.1 server (18765) serving BOTH iPlay Guest Sync (/sync, /track/{idx}) AND
 *       a responsive HTML5 Browser Sync Player (GET /) so friends can join even from Chrome/Safari!
 *     - Multi-subnet UDP beacon (18766) + active 24-thread /24 LAN auto-scanner (ignores cellular ccmni/rmnet).
 *  2) Online Internet Party Room (6-Digit Room Code):
 *     - Shares offline songs & live play/pause/seek state anywhere over Mobile Data or separate Wi-Fi
 *       via free zero-auth HTTPS relay (tmpfiles.org / catbox.moe) + ntfy.sh room signaling!
 */
public class PartySyncManager {

    public static final int HTTP_PORT = 18765;
    public static final int UDP_PORT = 18766;
    private static final String[] MQTT_BROKERS = {"broker.emqx.io", "broker.hivemq.com", "test.mosquitto.org"};
    private static final String MQTT_TOPIC_PREFIX = "iplay/party/";

    public interface Listener {
        void onStateChanged();
        void onHostsDiscovered(List<DiscoveredHost> hosts);
        void onLog(String msg);
    }

    public interface HostPlaybackDelegate {
        void onTogglePlayPause();
        void onNext();
        void onPrev();
        void onSeekTo(long posMs);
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

    private static volatile PartySyncManager activeInstance;
    private static volatile HostPlaybackDelegate activeDelegate;

    public static PartySyncManager getActiveInstance() {
        return activeInstance;
    }

    public static void setHostPlaybackDelegate(HostPlaybackDelegate del) {
        activeDelegate = del;
    }

    /** Called by MusicPlaybackService on play, pause, prepare, seek, or track change. */
    public static void onLiveServiceEvent(MusicPlaybackService svc) {
        PartySyncManager mgr = activeInstance;
        if (mgr == null || !mgr.isHost) return;
        mgr.syncSnapshotFromService(svc, true);
    }

    /** Called by PlayerActivity whenever audio/music is playing without MusicPlaybackService. */
    public static void onLivePlayerEvent(List<VideoItem> tracks, int index, boolean playing, long posMs) {
        PartySyncManager mgr = activeInstance;
        if (mgr == null || !mgr.isHost || tracks == null || tracks.isEmpty()) return;
        MusicPlaybackService svc = MusicPlaybackService.getInstance();
        if (svc != null && svc.hasQueue()) return;
        mgr.syncSnapshotFromTracks(tracks, index, playing, posMs, true);
    }

    private final Context appCtx;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Listener listener;

    private volatile boolean isHost = false;
    private volatile boolean isGuest = false;
    private volatile boolean isOnlineMode = false;
    private volatile String onlineRoomCode = "";
    private volatile String statusText = "Ready to Share Music";
    private volatile String deviceHostName;

    // Host state
    private final List<VideoItem> hostTracks = new ArrayList<>();
    private volatile int hostIndex = 0;
    private volatile boolean hostPlaying = false;
    private volatile long hostPosMs = 0L;
    private volatile long hostAnchorEpochMs = 0L;
    private volatile String lastSyncedFirstUri = "";
    private volatile int lastSyncedCount = 0;
    private volatile String hostTrackKey = "";
    private volatile long lastSeekCorrectMs = 0L;

    // Wi-Fi server
    private ServerSocket serverSocket;
    private Thread httpAcceptThread;
    private Thread udpBeaconThread;
    private final ExecutorService workers = Executors.newCachedThreadPool();
    private final ConcurrentHashMap<String, Long> wifiGuestsLastSeen = new ConcurrentHashMap<>();
    private final Object wifiDownloadLock = new Object();

    // Online Room state (Host + Guest over persistent MQTT v3.1.1 + catbox.moe/temp.sh audio relay)
    private final ConcurrentHashMap<String, String> onlineUploadedUrls = new ConcurrentHashMap<>();
    private final Set<String> onlineUploadingKeys = ConcurrentHashMap.newKeySet();
    private Thread onlineHostPulseThread;
    private Thread onlineGuestPollThread;
    private Socket mqttHostSock;
    private Socket mqttGuestSock;
    private final Object mqttWriteLock = new Object();
    private volatile long onlineClockDeltaMs = 0L; // UTC serverEpoch - localEpoch
    private volatile String onlineLastDeliveredMsg = "";

    // Discovery (Wi-Fi / Hotspot)
    private volatile boolean discovering = false;
    private Thread udpListenThread;
    private Thread gatewayProbeThread;
    private WifiManager.MulticastLock multicastLock;
    private final Map<String, DiscoveredHost> discoveredMap = new ConcurrentHashMap<>();

    // Guest playback state
    private String guestHostIp;
    private int guestHostPort = HTTP_PORT;
    private UniversalPlayer guestPlayer;
    private Thread guestPollThread;
    private volatile int guestLoadedIndex = -999;
    private volatile String guestLoadedTrackKey = "";
    private volatile String guestDownloadingTrackKey = "";
    private volatile boolean guestPrepared = false;
    private volatile long clockOffsetMs = 0L;
    private volatile String guestTrackTitle = "";
    private volatile boolean guestHostPlaying = false;
    private volatile long guestHostPosMs = 0L;
    private volatile long guestHostEpochMs = 0L;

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
    public boolean isOnlineMode() { return isOnlineMode; }
    public String getOnlineRoomCode() { return onlineRoomCode; }
    public String getStatusText() { return statusText; }

    public String getShareWebUrl() {
        String ip = getLocalIpAddress();
        if (ip == null || ip.isEmpty()) return "";
        return "http://" + ip + ":" + HTTP_PORT + "/";
    }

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
        long cutoff = System.currentTimeMillis() - 8000L;
        int c = 0;
        for (Map.Entry<String, Long> e : wifiGuestsLastSeen.entrySet()) {
            if (e.getValue() >= cutoff) c++;
            else wifiGuestsLastSeen.remove(e.getKey());
        }
        return c;
    }

    /**
     * Returns true Wi-Fi / Portable Hotspot LAN IPv4 address.
     * Explicitly skips cellular/464XLAT interfaces (v4-ccmni*, rmnet*, clat*) that return 192.0.0.4!
     */
    public String getLocalIpAddress() {
        try {
            ConnectivityManager cm = (ConnectivityManager) appCtx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null && Build.VERSION.SDK_INT >= 23) {
                Network[] nets = cm.getAllNetworks();
                for (Network net : nets) {
                    NetworkCapabilities nc = cm.getNetworkCapabilities(net);
                    if (nc == null || !nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) continue;
                    LinkProperties lp = cm.getLinkProperties(net);
                    if (lp == null) continue;
                    for (LinkAddress la : lp.getLinkAddresses()) {
                        InetAddress a = la.getAddress();
                        if (a instanceof Inet4Address && !a.isLoopbackAddress() && isPrivateLanIp(a.getHostAddress())) {
                            return a.getHostAddress();
                        }
                    }
                }
            }
            // Scan physical interfaces for Portable Hotspot (ap0 / swlan0 / softap) or wlan0
            Enumeration<NetworkInterface> en = NetworkInterface.getNetworkInterfaces();
            String apIp = null;
            String wlanIp = null;
            String otherLan = null;
            while (en != null && en.hasMoreElements()) {
                NetworkInterface intf = en.nextElement();
                if (!intf.isUp() || intf.isLoopback()) continue;
                String n = intf.getName() != null ? intf.getName().toLowerCase(Locale.US) : "";
                if (n.contains("rmnet") || n.contains("ccmni") || n.contains("clat")
                        || n.startsWith("v4-") || n.contains("tun") || n.contains("dummy")) {
                    continue;
                }
                Enumeration<InetAddress> addrs = intf.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress addr = addrs.nextElement();
                    if (!(addr instanceof Inet4Address) || addr.isLoopbackAddress()) continue;
                    String host = addr.getHostAddress();
                    if (!isPrivateLanIp(host)) continue;
                    if (n.contains("ap") || n.contains("swlan") || n.contains("softap") || n.contains("p2p")) {
                        if (apIp == null) apIp = host;
                    } else if (n.contains("wlan")) {
                        if (wlanIp == null) wlanIp = host;
                    } else if (otherLan == null) {
                        otherLan = host;
                    }
                }
            }
            if (apIp != null) return apIp;
            if (wlanIp != null) return wlanIp;
            if (otherLan != null) return otherLan;

            WifiManager wm = (WifiManager) appCtx.getSystemService(Context.WIFI_SERVICE);
            if (wm != null) {
                WifiInfo wi = wm.getConnectionInfo();
                if (wi != null && wi.getIpAddress() != 0) {
                    int ip = wi.getIpAddress();
                    String s = String.format(Locale.US, "%d.%d.%d.%d",
                            (ip & 0xff), (ip >> 8 & 0xff), (ip >> 16 & 0xff), (ip >> 24 & 0xff));
                    if (isPrivateLanIp(s)) return s;
                }
            }
        } catch (Throwable ignored) {}
        return "";
    }

    private static boolean isPrivateLanIp(String ip) {
        if (ip == null) return false;
        if (ip.startsWith("192.168.")) return true;
        if (ip.startsWith("10.")) return true;
        if (ip.startsWith("172.")) {
            String[] parts = ip.split("\\.");
            if (parts.length >= 2) {
                try {
                    int second = Integer.parseInt(parts[1]);
                    return second >= 16 && second <= 31;
                } catch (Throwable ignored) {}
            }
        }
        return false;
    }

    // =========================================================================
    //  OFFLINE WI-FI / HOTSPOT + WEB BROWSER HOSTING
    // =========================================================================

    public void startWifiHost(List<VideoItem> fallbackPlaylist, int fallbackIndex) {
        MusicPlaybackService svc = MusicPlaybackService.getInstance();
        if (svc != null && svc.hasQueue()) {
            startHostInternal(null, 0, false, svc);
        } else if (fallbackPlaylist != null && !fallbackPlaylist.isEmpty()) {
            startHostInternal(fallbackPlaylist,
                    Math.max(0, Math.min(fallbackPlaylist.size() - 1, fallbackIndex)), false, null);
        } else {
            startHostInternal(null, 0, false, null);
        }
    }

    public void startOnlineHost(List<VideoItem> fallbackPlaylist, int fallbackIndex) {
        MusicPlaybackService svc = MusicPlaybackService.getInstance();
        if (svc != null && svc.hasQueue()) {
            startHostInternal(null, 0, true, svc);
        } else if (fallbackPlaylist != null && !fallbackPlaylist.isEmpty()) {
            startHostInternal(fallbackPlaylist,
                    Math.max(0, Math.min(fallbackPlaylist.size() - 1, fallbackIndex)), true, null);
        } else {
            startHostInternal(null, 0, true, null);
        }
    }

    public void startHost(List<VideoItem> playlist, int startIndex, boolean onlineMode) {
        if (playlist == null || playlist.isEmpty()) return;
        MusicPlaybackService svc = MusicPlaybackService.getInstance();
        startHostInternal(playlist, Math.max(0, Math.min(playlist.size() - 1, startIndex)), onlineMode, svc);
    }

    private void startHostInternal(List<VideoItem> playlist, int startIndex,
                                   boolean online, MusicPlaybackService svc) {
        stopAll();
        activeInstance = this;
        isHost = true;
        isGuest = false;
        isOnlineMode = online;
        wifiGuestsLastSeen.clear();

        if (playlist != null && !playlist.isEmpty()) {
            synchronized (hostTracks) {
                hostTracks.clear();
                hostTracks.addAll(playlist);
            }
            // Never trust a caller-provided index: a filtered/rebuilt queue can be shorter.
            int safeStart = Math.max(0, Math.min(playlist.size() - 1, startIndex));
            hostIndex = safeStart;
            VideoItem firstItem = playlist.get(0);
            lastSyncedFirstUri = (firstItem != null && firstItem.uriString != null) ? firstItem.uriString : "";
            lastSyncedCount = playlist.size();
            VideoItem curItem = playlist.get(safeStart);
            String curU = (curItem != null && curItem.uriString != null) ? curItem.uriString : "";
            hostTrackKey = hostIndex + "_" + (curU.hashCode() & 0x7fffffff);

            boolean alreadySameTrack = svc != null && svc.hasQueue()
                    && curItem != null && curItem.uriString != null
                    && curItem.uriString.equals(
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

        if (isOnlineMode) {
            onlineRoomCode = generateRoomCode();
            startOnlineHostLoop();
            log("🌐 Online Room " + onlineRoomCode + " Created! Uploading active track...");
        } else {
            startHttpServer();
            startUdpBeacon();
            String ip = getLocalIpAddress();
            log(ip.isEmpty()
                    ? "⚠️ Wi-Fi / Hotspot OFF dikh raha hai — Hotspot ON karein ya Online Room use karein!"
                    : "📶 Wi-Fi Server ON: http://" + ip + ":" + HTTP_PORT);
        }
        updateHostStatusSummary();
        notifyState();
    }

    private static String generateRoomCode() {
        SecureRandom rnd = new SecureRandom();
        return String.format(Locale.US, "%06d", 100000 + rnd.nextInt(900000));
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
        hostIndex = clampedIdx;
        hostTrackKey = newKey;
        hostPlaying = playing;
        hostPosMs = Math.max(0L, posMs);
        hostAnchorEpochMs = System.currentTimeMillis();

        if (pushToGuests) {
            if (isOnlineMode) pushOnlineStateAsync();
            else sendUdpBeaconAsync();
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
                if (pushToGuests && isOnlineMode) pushOnlineStateAsync();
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
        hostIndex = nextIdx;
        hostTrackKey = nextIdx + "_" + (curUri.hashCode() & 0x7fffffff);
        hostPlaying = svc.isPlaying();
        hostPosMs = svc.getCurrentPosition();
        hostAnchorEpochMs = System.currentTimeMillis();

        if (pushToGuests) {
            if (isOnlineMode) pushOnlineStateAsync();
            else sendUdpBeaconAsync();
            updateHostStatusSummary();
            notifyState();
        }
    }

    private void updateHostStatusSummary() {
        if (!isHost) return;
        String title = getCurrentTrackTitle();
        String label = title.isEmpty() ? "Ready (Ab koi bhi song bajao)" : title;
        if (isOnlineMode) {
            statusText = "🌐 ONLINE ROOM: " + onlineRoomCode + "\nPlaying: " + label;
        } else {
            String ip = getLocalIpAddress();
            int w = getWifiGuestCount();
            statusText = "🟢 WI-FI HOST LIVE • " + label
                    + "\n" + (ip.isEmpty() ? "Turn ON Hotspot or Wi-Fi" : "Link: http://" + ip + ":" + HTTP_PORT + "/")
                    + "  •  Listeners: " + w;
        }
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
        if (isOnlineMode) pushOnlineStateAsync();
        else sendUdpBeaconAsync();
        notifyState();
    }

    public void toggleHostPlayPause() {
        if (!isHost) return;
        MusicPlaybackService svc = MusicPlaybackService.getInstance();
        if (svc != null && svc.hasQueue()) { svc.togglePlayPause(); return; }
        HostPlaybackDelegate del = activeDelegate;
        if (del != null) del.onTogglePlayPause();
    }

    public void nextHostTrack() {
        if (!isHost) return;
        MusicPlaybackService svc = MusicPlaybackService.getInstance();
        if (svc != null && svc.hasQueue()) { svc.playNext(true); return; }
        HostPlaybackDelegate del = activeDelegate;
        if (del != null) del.onNext();
    }

    public void prevHostTrack() {
        if (!isHost) return;
        MusicPlaybackService svc = MusicPlaybackService.getInstance();
        if (svc != null && svc.hasQueue()) { svc.playPrev(); return; }
        HostPlaybackDelegate del = activeDelegate;
        if (del != null) del.onPrev();
    }

    public void seekHostTo(long ms) {
        if (!isHost) return;
        MusicPlaybackService svc = MusicPlaybackService.getInstance();
        if (svc != null && svc.hasQueue()) { svc.seekTo((int) Math.max(0, ms)); return; }
        HostPlaybackDelegate del = activeDelegate;
        if (del != null) del.onSeekTo(ms);
    }

    private long getCurrentHostPosMs() {
        MusicPlaybackService svc = MusicPlaybackService.getInstance();
        if (svc != null && svc.hasQueue()) return svc.getCurrentPosition();
        if (!hostPlaying) return hostPosMs;
        return Math.max(0L, hostPosMs + (System.currentTimeMillis() - hostAnchorEpochMs));
    }

    // -------------------------------------------------------------------------
    // HTTP Server (Supports iPlay App Sync + Built-in Browser HTML5 Player)
    // -------------------------------------------------------------------------

    private void startHttpServer() {
        try {
            serverSocket = new ServerSocket();
            serverSocket.setReuseAddress(true);
            serverSocket.bind(new InetSocketAddress(HTTP_PORT));
            httpAcceptThread = new Thread(new Runnable() {
                @Override
                public void run() {
                    while (isHost && !isOnlineMode && serverSocket != null && !serverSocket.isClosed()) {
                        try {
                            final Socket client = serverSocket.accept();
                            workers.execute(new Runnable() {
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
            log("Server port note: " + e.getMessage());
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
            if (requestLine == null || requestLine.isEmpty()) { client.close(); return; }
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
                sendTextResponse(out, "200 OK", "application/json", "{\"epoch\":" + System.currentTimeMillis() + "}");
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
                int idx = safeParseInt(numStr, 0);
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
                // Built-in Responsive Browser Sync Player so ANY friend's Chrome/Safari plays seamlessly!
                sendTextResponse(out, "200 OK", "text/html", buildWebGuestHtml());
            }
            out.flush();
            client.close();
        } catch (Throwable ignored) {
            try { client.close(); } catch (Throwable ignored2) {}
        }
    }

    private String buildWebGuestHtml() {
        return "<!DOCTYPE html><html><head><meta charset='utf-8'>"
                + "<meta name='viewport' content='width=device-width,initial-scale=1'>"
                + "<title>iPlay Live Music Share</title>"
                + "<style>body{margin:0;background:#070B14;color:#F8FAFC;font-family:system-ui,sans-serif;"
                + "display:flex;align-items:center;justify-content:center;min-height:100vh;padding:20px;box-sizing:border-box}"
                + ".card{width:100%;max-width:400px;background:linear-gradient(145deg,#131D34,#0B1120);"
                + "border:1px solid #263554;border-radius:22px;padding:24px;text-align:center;box-shadow:0 20px 50px rgba(0,0,0,.6)}"
                + ".badge{display:inline-block;padding:4px 12px;border-radius:99px;background:#0EA5E922;color:#38BDF8;font-size:12px;font-weight:700}"
                + "h2{margin:14px 0 6px;font-size:20px}p{color:#94A3B8;font-size:13px;margin:0 0 18px}"
                + ".btn{width:100%;padding:14px;border:0;border-radius:14px;background:linear-gradient(90deg,#06B6D4,#6366F1);"
                + "color:#fff;font-size:16px;font-weight:700;cursor:pointer;margin-bottom:12px}"
                + "audio{width:100%;margin-top:8px;border-radius:12px}</style></head><body><div class='card'>"
                + "<div class='badge'>🎵 iPlay Live Wi-Fi Sync</div>"
                + "<h2 id='t'>Connecting to " + escHtml(deviceHostName) + "...</h2>"
                + "<p id='s'>Waiting for song...</p>"
                + "<button class='btn' id='go'>🔊 Tap to Start Live Sync</button>"
                + "<audio id='au' controls></audio>"
                + "</div><script>"
                + "var au=document.getElementById('au'),t=document.getElementById('t'),s=document.getElementById('s'),"
                + "btn=document.getElementById('go'),curKey='',unlocked=false;"
                + "btn.onclick=function(){unlocked=true;btn.style.display='none';au.play().catch(function(){});poll();};"
                + "function poll(){fetch('/sync').then(function(r){return r.json()}).then(function(d){"
                + "t.textContent=d.title||'Waiting for song...';s.textContent=(d.playing?'▶ Live Synced':'⏸ Paused')+' • Host: '+(d.host||'iPlay');"
                + "if(d.trackUrl&&d.trackKey!==curKey){curKey=d.trackKey;au.src=d.trackUrl;au.currentTime=(d.posMs||0)/1000;"
                + "if(unlocked&&d.playing)au.play().catch(function(){});}else if(curKey&&unlocked){"
                + "var exp=(d.posMs||0)/1000;if(d.playing){if(au.paused)au.play().catch(function(){});"
                + "if(Math.abs(au.currentTime-exp)>0.9)au.currentTime=exp;}else if(!au.paused)au.pause();}"
                + "}).catch(function(){});}setInterval(poll,1200);poll();"
                + "</script></body></html>";
    }

    private static String escHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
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
                if (f.exists()) { if (totalLen <= 0) totalLen = f.length(); is = new FileInputStream(f); }
            } else if ("file".equalsIgnoreCase(uri.getScheme()) && uri.getPath() != null) {
                File f = new File(uri.getPath());
                if (f.exists()) { if (totalLen <= 0) totalLen = f.length(); is = new FileInputStream(f); }
            }
            if (is == null) is = cr.openInputStream(uri);
            if (is == null) {
                sendTextResponse(out, "404 Not Found", "text/plain", "Cannot open track");
                return;
            }

            long start = Math.max(0, reqStart);
            if (totalLen <= 0) {
                String hdr = "HTTP/1.1 200 OK\r\nContent-Type: " + detectAudioMime(item)
                        + "\r\nAccept-Ranges: none\r\nConnection: close\r\n\r\n";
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
            sb.append("HTTP/1.1 ").append(status).append("\r\n")
                    .append("Content-Type: ").append(detectAudioMime(item)).append("\r\n")
                    .append("Accept-Ranges: bytes\r\n")
                    .append("Content-Length: ").append(contentLen).append("\r\n");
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
                while (isHost && !isOnlineMode) {
                    sendUdpBeaconPacket();
                    updateHostStatusSummary();
                    notifyState();
                    try { Thread.sleep(1500); } catch (InterruptedException e) { break; }
                }
            }
        }, "iPlay-UdpBeacon");
        udpBeaconThread.start();
    }

    private void sendUdpBeaconAsync() {
        if (!isHost || isOnlineMode || serverSocket == null) return;
        workers.execute(new Runnable() {
            @Override public void run() { sendUdpBeaconPacket(); }
        });
    }

    private void sendUdpBeaconPacket() {
        if (!isHost || isOnlineMode || serverSocket == null) return;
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
                    String nn = nif.getName() != null ? nif.getName().toLowerCase(Locale.US) : "";
                    if (nn.contains("ccmni") || nn.contains("rmnet") || nn.startsWith("v4-")) continue;
                    for (InterfaceAddress ia : nif.getInterfaceAddresses()) {
                        InetAddress bcast = ia.getBroadcast();
                        if (bcast instanceof Inet4Address && isPrivateLanIp(bcast.getHostAddress())) {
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

    // =========================================================================
    //  ONLINE PARTY ROOM (Zero Rate-Limit Persistent MQTT v3.1.1 + Catbox/Temp.sh)
    // =========================================================================

    private void calibrateOnlineUtcClock() {
        HttpURLConnection conn = null;
        try {
            long t0 = System.currentTimeMillis();
            conn = (HttpURLConnection) new URL("https://www.google.com/generate_204").openConnection();
            conn.setRequestMethod("HEAD");
            conn.setConnectTimeout(2500);
            conn.setReadTimeout(2500);
            conn.getResponseCode();
            long t1 = System.currentTimeMillis();
            long dateMs = conn.getDate();
            if (dateMs > 0) {
                onlineClockDeltaMs = dateMs - (t0 + Math.max(0L, t1 - t0) / 2L);
            }
        } catch (Throwable ignored) {
        } finally {
            if (conn != null) try { conn.disconnect(); } catch (Throwable ignored) {}
        }
    }

    private void startOnlineHostLoop() {
        onlineHostPulseThread = new Thread(new Runnable() {
            @Override
            public void run() {
                calibrateOnlineUtcClock();
                long lastPingMs = System.currentTimeMillis();
                while (isHost && isOnlineMode) {
                    pushOnlineStateSync();
                    long now = System.currentTimeMillis();
                    if (mqttHostSock != null && (now - lastPingMs) > 20000L) {
                        sendMqttPing(mqttHostSock);
                        lastPingMs = now;
                    }
                    updateHostStatusSummary();
                    notifyState();
                    try { Thread.sleep(2000); } catch (InterruptedException e) { break; }
                }
            }
        }, "iPlay-OnlineHost");
        onlineHostPulseThread.start();
    }

    private void pushOnlineStateAsync() {
        if (!isHost || !isOnlineMode) return;
        workers.execute(new Runnable() {
            @Override public void run() { pushOnlineStateSync(); }
        });
    }

    private void pushOnlineStateSync() {
        if (!isHost || !isOnlineMode || onlineRoomCode.isEmpty()) return;
        VideoItem cur;
        synchronized (hostTracks) {
            cur = (hostIndex >= 0 && hostIndex < hostTracks.size()) ? hostTracks.get(hostIndex) : null;
        }
        String audioUrl = "";
        if (cur != null && cur.uriString != null && !cur.uriString.isEmpty()) {
            audioUrl = onlineUploadedUrls.get(cur.uriString);
            if (audioUrl == null) {
                if (onlineUploadingKeys.add(cur.uriString)) {
                    log("☁️ Uploading song to Online Room " + onlineRoomCode + "...");
                    String uploaded = uploadTrackOnline(cur);
                    onlineUploadingKeys.remove(cur.uriString);
                    if (uploaded != null && !uploaded.isEmpty()) {
                        onlineUploadedUrls.put(cur.uriString, uploaded);
                        audioUrl = uploaded;
                        log("✅ Room " + onlineRoomCode + " Ready! Friend ab Code daalkar join kar sakta hai.");
                    } else {
                        log("⚠️ Upload failed — check Internet or try Wi-Fi mode.");
                    }
                }
            }
        }
        String title = cur != null && cur.title != null ? cur.title : getCurrentTrackTitle();
        String artist = cur != null && cur.artist != null ? cur.artist : "iPlay";
        String ext = cur != null ? guessExtension(cur) : "mp3";
        String curKey = hostTrackKey != null ? hostTrackKey : "";
        long srvEpoch = System.currentTimeMillis() + onlineClockDeltaMs;
        String payload = "{"
                + "\"host\":\"" + escJson(deviceHostName) + "\","
                + "\"trackIndex\":" + hostIndex + ","
                + "\"trackKey\":\"" + escJson(curKey) + "\","
                + "\"ext\":\"" + escJson(ext) + "\","
                + "\"title\":\"" + escJson(title) + "\","
                + "\"artist\":\"" + escJson(artist) + "\","
                + "\"audioUrl\":\"" + escJson(audioUrl != null ? audioUrl : "") + "\","
                + "\"playing\":" + isHostPlayingNow() + ","
                + "\"posMs\":" + getCurrentHostPosMs() + ","
                + "\"epochMs\":" + srvEpoch
                + "}";

        // Avoid redundant publish when paused unless upload just finished
        String dedupSig = hostTrackKey + "|" + isHostPlayingNow() + "|" + (audioUrl != null ? audioUrl : "") + "|" + (getCurrentHostPosMs() / 4000L);
        if (dedupSig.equals(onlineLastDeliveredMsg)) return;

        synchronized (mqttWriteLock) {
            try {
                if (mqttHostSock == null || mqttHostSock.isClosed()) {
                    mqttHostSock = mqttConnect("iplay_h_" + onlineRoomCode + "_" + (System.currentTimeMillis() % 10000));
                }
                if (mqttHostSock != null) {
                    mqttPublishRetained(mqttHostSock, MQTT_TOPIC_PREFIX + onlineRoomCode, payload);
                    onlineLastDeliveredMsg = dedupSig;
                }
            } catch (Throwable e) {
                try { if (mqttHostSock != null) mqttHostSock.close(); } catch (Throwable ignored) {}
                mqttHostSock = null;
            }
        }
    }

    private String uploadTrackOnline(VideoItem item) {
        String u = uploadToCatbox(item);
        if (u != null && !u.isEmpty()) return u;
        return uploadToTempSh(item);
    }

    private String uploadToCatbox(VideoItem item) {
        return multipartUpload("https://catbox.moe/user/api.php", "fileToUpload", item, "fileupload");
    }

    private String uploadToTempSh(VideoItem item) {
        return multipartUpload("https://temp.sh/upload", "file", item, null);
    }

    private String multipartUpload(String endpoint, String fieldName, VideoItem item, String reqTypeVal) {
        HttpURLConnection conn = null;
        InputStream in = null;
        ParcelFileDescriptor pfd = null;
        try {
            Uri uri = Uri.parse(item.uriString);
            pfd = appCtx.getContentResolver().openFileDescriptor(uri, "r");
            long sz = resolveContentLength(uri, pfd);
            if (sz > 38L * 1024L * 1024L) {
                log("Song >38MB — offline Wi-Fi recommended for huge files.");
                return null;
            }
            if (pfd != null) in = new FileInputStream(pfd.getFileDescriptor());
            else if (item.uriString.startsWith("/")) in = new FileInputStream(new File(item.uriString));
            else if ("file".equalsIgnoreCase(uri.getScheme()) && uri.getPath() != null) in = new FileInputStream(new File(uri.getPath()));
            if (in == null) in = appCtx.getContentResolver().openInputStream(uri);
            if (in == null) return null;

            String boundary = "----iPlayParty" + System.currentTimeMillis();
            String ext = guessExtension(item);
            String fname = "iplay_track." + ext;

            conn = (HttpURLConnection) new URL(endpoint).openConnection();
            conn.setDoOutput(true);
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(60000);
            conn.setRequestMethod("POST");
            conn.setChunkedStreamingMode(16384);
            conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
            conn.setRequestProperty("User-Agent", "curl/8.5.0");

            try (DataOutputStream dos = new DataOutputStream(conn.getOutputStream())) {
                if (reqTypeVal != null) {
                    dos.writeBytes("--" + boundary + "\r\n");
                    dos.writeBytes("Content-Disposition: form-data; name=\"reqtype\"\r\n\r\n");
                    dos.writeBytes(reqTypeVal + "\r\n");
                }
                dos.writeBytes("--" + boundary + "\r\n");
                dos.writeBytes("Content-Disposition: form-data; name=\"" + fieldName + "\"; filename=\"" + fname + "\"\r\n");
                dos.writeBytes("Content-Type: " + detectAudioMime(item) + "\r\n\r\n");
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) {
                    dos.write(buf, 0, n);
                }
                dos.writeBytes("\r\n--" + boundary + "--\r\n");
                dos.flush();
            }

            int code = conn.getResponseCode();
            if (code >= 200 && code < 300) {
                BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
                StringBuilder sb = new StringBuilder();
                String ln;
                while ((ln = br.readLine()) != null) sb.append(ln);
                br.close();
                String resp = sb.toString().trim();
                return resp.startsWith("http") ? resp : null;
            }
        } catch (Throwable ignored) {
        } finally {
            try { if (in != null) in.close(); } catch (Throwable ignored) {}
            try { if (pfd != null) pfd.close(); } catch (Throwable ignored) {}
            if (conn != null) try { conn.disconnect(); } catch (Throwable ignored) {}
        }
        return null;
    }

    public void joinOnlineRoom(final String code) {
        final String cleanCode = code != null ? code.replaceAll("[^0-9A-Za-z]", "") : "";
        if (cleanCode.isEmpty()) return;
        stopAll();
        activeInstance = this;
        isGuest = true;
        isHost = false;
        isOnlineMode = true;
        onlineRoomCode = cleanCode;
        guestLoadedIndex = -999;
        guestLoadedTrackKey = "";
        guestDownloadingTrackKey = "";
        guestPrepared = false;
        lastSeekCorrectMs = 0L;
        statusText = "🌐 Joining Online Room " + cleanCode + "...";
        notifyState();

        onlineGuestPollThread = new Thread(new Runnable() {
            @Override
            public void run() {
                calibrateOnlineUtcClock();
                while (isGuest && isOnlineMode) {
                    Socket sock = null;
                    try {
                        sock = mqttConnect("iplay_g_" + cleanCode + "_" + (System.currentTimeMillis() % 10000));
                        if (sock == null) {
                            log("⚠️ Network unavailable — retrying Room " + cleanCode + "...");
                            Thread.sleep(2500);
                            continue;
                        }
                        mqttGuestSock = sock;
                        sock.setSoTimeout(30000);
                        mqttSubscribe(sock, MQTT_TOPIC_PREFIX + cleanCode);
                        mainHandler.post(new Runnable() {
                            @Override public void run() {
                                if (!isGuest || !isOnlineMode) return;
                                statusText = "🌐 Connected Room " + cleanCode + " • Waiting for song…";
                                notifyState();
                            }
                        });
                        DataInputStream dis = new DataInputStream(new BufferedInputStream(sock.getInputStream()));
                        long lastPing = System.currentTimeMillis();
                        while (isGuest && isOnlineMode && !sock.isClosed()) {
                            try {
                                String payload = readNextMqttPublish(dis);
                                if (payload != null && !payload.isEmpty() && payload.contains("\"title\"")) {
                                    applyOnlineSyncJson(payload);
                                }
                            } catch (SocketTimeoutException ignored) {
                                // Trigger periodic drift check even while idle on socket
                                if (!guestLoadedTrackKey.isEmpty()) {
                                    final boolean pl = guestHostPlaying;
                                    long localEst = guestHostEpochMs - onlineClockDeltaMs;
                                    long el = Math.max(0L, System.currentTimeMillis() - localEst);
                                    final long exp = pl ? (guestHostPosMs + el) : guestHostPosMs;
                                    mainHandler.post(new Runnable() {
                                        @Override public void run() {
                                            if (isGuest && isOnlineMode) syncGuestPlayerPosition(pl, exp, "🌐 Room " + cleanCode);
                                        }
                                    });
                                }
                            }
                            long now = System.currentTimeMillis();
                            if ((now - lastPing) > 20000L) {
                                sendMqttPing(sock);
                                lastPing = now;
                            }
                        }
                    } catch (Throwable e) {
                        if (isGuest && isOnlineMode) log("Reconnecting Room " + cleanCode + "...");
                    } finally {
                        try { if (sock != null) sock.close(); } catch (Throwable ignored) {}
                        mqttGuestSock = null;
                    }
                    try { Thread.sleep(1500); } catch (InterruptedException e) { break; }
                }
            }
        }, "iPlay-OnlineGuest");
        onlineGuestPollThread.start();
    }

    private Socket mqttConnect(String clientId) {
        for (String host : MQTT_BROKERS) {
            Socket s = null;
            try {
                s = new Socket();
                s.connect(new InetSocketAddress(host, 1883), 4500);
                s.setSoTimeout(5000);
                byte[] cid = clientId.getBytes(StandardCharsets.UTF_8);
                ByteArrayOutputStream vhPl = new ByteArrayOutputStream();
                vhPl.write(0x00); vhPl.write(0x04); vhPl.write('M'); vhPl.write('Q'); vhPl.write('T'); vhPl.write('T');
                vhPl.write(0x04); // Protocol level 4 (MQTT 3.1.1)
                vhPl.write(0x02); // Clean session
                vhPl.write(0x00); vhPl.write(0x3C); // Keepalive 60s
                vhPl.write((cid.length >> 8) & 0xFF); vhPl.write(cid.length & 0xFF);
                vhPl.write(cid);

                byte[] body = vhPl.toByteArray();
                OutputStream os = s.getOutputStream();
                os.write(0x10);
                writeMqttVarLen(os, body.length);
                os.write(body);
                os.flush();

                InputStream is = s.getInputStream();
                byte[] ack = new byte[4];
                int n = 0;
                while (n < 4) {
                    int r = is.read(ack, n, 4 - n);
                    if (r <= 0) break;
                    n += r;
                }
                if (n == 4 && (ack[0] & 0xFF) == 0x20 && ack[3] == 0x00) {
                    return s;
                }
                s.close();
            } catch (Throwable ignored) {
                if (s != null) try { s.close(); } catch (Throwable ignored2) {}
            }
        }
        return null;
    }

    private void mqttPublishRetained(Socket sock, String topic, String payload) throws IOException {
        byte[] tBytes = topic.getBytes(StandardCharsets.UTF_8);
        byte[] pBytes = payload.getBytes(StandardCharsets.UTF_8);
        int remLen = 2 + tBytes.length + pBytes.length;
        OutputStream os = sock.getOutputStream();
        os.write(0x31); // PUBLISH QoS 0 + RETAIN=1
        writeMqttVarLen(os, remLen);
        os.write((tBytes.length >> 8) & 0xFF); os.write(tBytes.length & 0xFF);
        os.write(tBytes);
        os.write(pBytes);
        os.flush();
    }

    private void mqttSubscribe(Socket sock, String topic) throws IOException {
        byte[] tBytes = topic.getBytes(StandardCharsets.UTF_8);
        int remLen = 2 + 2 + tBytes.length + 1;
        OutputStream os = sock.getOutputStream();
        os.write(0x82); // SUBSCRIBE QoS 1 frame
        writeMqttVarLen(os, remLen);
        os.write(0x00); os.write(0x01); // Packet ID 1
        os.write((tBytes.length >> 8) & 0xFF); os.write(tBytes.length & 0xFF);
        os.write(tBytes);
        os.write(0x00); // QoS 0
        os.flush();
    }

    private void sendMqttPing(Socket sock) {
        if (sock == null || sock.isClosed()) return;
        try {
            OutputStream os = sock.getOutputStream();
            os.write(0xC0); os.write(0x00); os.flush();
        } catch (Throwable ignored) {}
    }

    private String readNextMqttPublish(DataInputStream dis) throws IOException {
        int cmd = dis.readUnsignedByte();
        int remLen = readMqttVarLen(dis);
        if (remLen <= 0 || remLen > 262144) {
            if (remLen > 0) dis.skipBytes(remLen);
            return null;
        }
        byte[] buf = new byte[remLen];
        dis.readFully(buf);
        if ((cmd & 0xF0) == 0x30) {
            if (remLen < 2) return null;
            int tLen = ((buf[0] & 0xFF) << 8) | (buf[1] & 0xFF);
            int offset = 2 + tLen + (((cmd & 0x06) != 0) ? 2 : 0);
            if (offset < remLen) {
                return new String(buf, offset, remLen - offset, StandardCharsets.UTF_8);
            }
        }
        return null;
    }

    private static void writeMqttVarLen(OutputStream os, int len) throws IOException {
        do {
            int d = len % 128;
            len /= 128;
            if (len > 0) d |= 0x80;
            os.write(d);
        } while (len > 0);
    }

    private static int readMqttVarLen(DataInputStream dis) throws IOException {
        int mult = 1, val = 0, enc;
        do {
            enc = dis.readUnsignedByte();
            val += (enc & 0x7F) * mult;
            mult *= 128;
            if (mult > 2097152) throw new IOException("Bad MQTT var len");
        } while ((enc & 0x80) != 0);
        return val;
    }

    private void applyOnlineSyncJson(String json) {
        final int idx = (int) extractJsonLong(json, "trackIndex");
        final String trackKey = extractJsonString(json, "trackKey");
        final String trackExt = extractJsonString(json, "ext");
        final String audioUrl = extractJsonString(json, "audioUrl");
        final boolean playing = json.contains("\"playing\":true");
        final long hostPos = extractJsonLong(json, "posMs");
        final long hostEpoch = extractJsonLong(json, "epochMs");
        final String title = extractJsonString(json, "title");
        final String hostName = extractJsonString(json, "host");
        guestTrackTitle = title;

        if (audioUrl == null || !audioUrl.startsWith("http")) {
            mainHandler.post(new Runnable() {
                @Override public void run() {
                    if (!isGuest || !isOnlineMode) return;
                    statusText = "🌐 Online (" + (hostName.isEmpty() ? onlineRoomCode : hostName)
                            + "): Preparing " + (title.isEmpty() ? "song…" : title + "…");
                    notifyState();
                }
            });
            return;
        }

        final String effectiveKey = (trackKey != null && !trackKey.isEmpty()) ? trackKey : String.valueOf(audioUrl.hashCode());
        guestHostPlaying = playing;
        guestHostPosMs = hostPos;
        guestHostEpochMs = hostEpoch;

        long localEstAtHostEpoch = hostEpoch - onlineClockDeltaMs;
        long elapsedSinceSample = Math.max(0, System.currentTimeMillis() - localEstAtHostEpoch);
        final long expectedPosMs = playing ? (hostPos + elapsedSinceSample) : hostPos;

        if (!effectiveKey.equals(guestLoadedTrackKey)) {
            if (!effectiveKey.equals(guestDownloadingTrackKey)) {
                guestDownloadingTrackKey = effectiveKey;
                final String safeExt = (trackExt != null && !trackExt.isEmpty()) ? trackExt.replaceAll("[^a-zA-Z0-9]", "") : "mp3";
                mainHandler.post(new Runnable() {
                    @Override public void run() {
                        if (!isGuest || !isOnlineMode) return;
                        statusText = "⏬ Downloading Online Track: " + title + "...";
                        notifyState();
                    }
                });
                workers.execute(new Runnable() {
                    @Override public void run() {
                        String playableUri = downloadTrackToCache(audioUrl, "online_" + effectiveKey, safeExt);
                        if (playableUri == null) playableUri = audioUrl;
                        if (!isGuest || !isOnlineMode || !effectiveKey.equals(guestDownloadingTrackKey)) return;
                        long localEst2 = guestHostEpochMs - onlineClockDeltaMs;
                        long el2 = Math.max(0, System.currentTimeMillis() - localEst2);
                        final long posNow = guestHostPlaying ? (guestHostPosMs + el2) : guestHostPosMs;
                        final boolean playNow = guestHostPlaying;
                        final String finalUri = playableUri;
                        mainHandler.post(new Runnable() {
                            @Override public void run() {
                                if (!isGuest || !isOnlineMode) return;
                                guestLoadedIndex = idx;
                                guestLoadedTrackKey = effectiveKey;
                                guestDownloadingTrackKey = "";
                                guestPrepared = false;
                                lastSeekCorrectMs = System.currentTimeMillis();
                                startGuestPlayer(finalUri, posNow, playNow);
                                statusText = "🌐 Online Synced (" + hostName + "): " + title;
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
                if (!isGuest || !isOnlineMode) return;
                syncGuestPlayerPosition(playing, expectedPosMs, "🌐 Online Sync (" + hostName + "): " + title);
            }
        });
    }

    // =========================================================================
    //  OFFLINE WI-FI DISCOVERY (UDP + Hotspot Gateway + 24-Thread /24 Scanner)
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
                                if (ip != null && isPrivateLanIp(ip) && !ip.equals(getLocalIpAddress())) {
                                    discoveredMap.put(ip, new DiscoveredHost(ip, port, name, song, System.currentTimeMillis()));
                                    notifyHosts();
                                }
                            }
                        } catch (SocketTimeoutException ignored) {
                            pruneOldHosts();
                        }
                    }
                } catch (Throwable ignored) {
                } finally {
                    if (sock != null) sock.close();
                }
            }
        }, "iPlay-UdpDiscover");
        udpListenThread.start();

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
                        if ((cycle % 2 == 0) && selfIp != null && isPrivateLanIp(selfIp)) {
                            int dot = selfIp.lastIndexOf('.');
                            if (dot > 0) {
                                final String prefix = selfIp.substring(0, dot + 1);
                                final CountDownLatch latch = new CountDownLatch(253);
                                for (int hostNum = 1; hostNum <= 254; hostNum++) {
                                    final String cand = prefix + hostNum;
                                    if (cand.equals(selfIp) || gateways.contains(cand)) {
                                        latch.countDown();
                                        continue;
                                    }
                                    try {
                                        scanPool.execute(new Runnable() {
                                            @Override public void run() {
                                                try { if (discovering) probeSyncEndpoint(cand, 220); }
                                                finally { latch.countDown(); }
                                            }
                                        });
                                    } catch (Throwable ignored) {
                                        latch.countDown();
                                    }
                                }
                                try { latch.await(1600, TimeUnit.MILLISECONDS); } catch (Throwable ignored) {}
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
                for (Network net : cm.getAllNetworks()) {
                    NetworkCapabilities nc = cm.getNetworkCapabilities(net);
                    if (nc == null || !nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) continue;
                    LinkProperties lp = cm.getLinkProperties(net);
                    if (lp == null) continue;
                    for (RouteInfo ri : lp.getRoutes()) {
                        InetAddress gw = ri.getGateway();
                        if (gw instanceof Inet4Address && !gw.isAnyLocalAddress()
                                && !gw.isLoopbackAddress() && isPrivateLanIp(gw.getHostAddress())) {
                            ips.add(gw.getHostAddress());
                        }
                    }
                }
            }
            WifiManager wm = (WifiManager) appCtx.getSystemService(Context.WIFI_SERVICE);
            if (wm != null) {
                DhcpInfo dhcp = wm.getDhcpInfo();
                if (dhcp != null && dhcp.gateway != 0) {
                    int gw = dhcp.gateway;
                    String s = String.format(Locale.US, "%d.%d.%d.%d",
                            (gw & 0xff), (gw >> 8 & 0xff), (gw >> 16 & 0xff), (gw >> 24 & 0xff));
                    if (isPrivateLanIp(s)) ips.add(s);
                }
            }
        } catch (Throwable ignored) {}
        String selfIp = getLocalIpAddress();
        if (selfIp != null && isPrivateLanIp(selfIp)) {
            int dot = selfIp.lastIndexOf('.');
            if (dot > 0) ips.add(selfIp.substring(0, dot + 1) + "1");
        }
        ips.add("192.168.43.1");
        ips.add("192.168.137.1");
        ips.add("192.168.49.1");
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
    //  OFFLINE WI-FI GUEST JOIN
    // =========================================================================

    public void joinHost(final String hostIpOrUrl, final int port) {
        String cleanIp = hostIpOrUrl != null ? hostIpOrUrl.trim() : "";
        if (cleanIp.startsWith("http://")) cleanIp = cleanIp.substring(7);
        else if (cleanIp.startsWith("https://")) cleanIp = cleanIp.substring(8);
        int slash = cleanIp.indexOf('/');
        if (slash > 0) cleanIp = cleanIp.substring(0, slash);
        int colon = cleanIp.indexOf(':');
        if (colon > 0) cleanIp = cleanIp.substring(0, colon);
        if (cleanIp.isEmpty()) return;

        stopAll();
        activeInstance = this;
        isGuest = true;
        isHost = false;
        isOnlineMode = false;
        guestHostIp = cleanIp;
        guestHostPort = port > 0 ? port : HTTP_PORT;
        guestLoadedIndex = -999;
        guestLoadedTrackKey = "";
        guestDownloadingTrackKey = "";
        guestPrepared = false;
        lastSeekCorrectMs = 0L;
        statusText = "📶 Connecting Wi-Fi to " + cleanIp + "...";
        notifyState();

        guestPollThread = new Thread(new Runnable() {
            @Override
            public void run() {
                calibrateClockOffsetWifi();
                long lastCalibMs = System.currentTimeMillis();
                while (isGuest && !isOnlineMode) {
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
                        log("Wi-Fi waiting (" + guestHostIp + "): " + e.getMessage());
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
                    if (!isGuest || isOnlineMode) return;
                    statusText = "🟢 Connected to " + (hostName.isEmpty() ? guestHostIp : hostName)
                            + " • Host ke song play hone ka wait kar raha hai…";
                    notifyState();
                }
            });
            return;
        }

        final String effectiveKey = (trackKey != null && !trackKey.isEmpty()) ? trackKey : String.valueOf(idx);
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
                        if (!isGuest || isOnlineMode) return;
                        statusText = "⏬ Loading from " + hostName + ": " + title + "...";
                        notifyState();
                    }
                });
                workers.execute(new Runnable() {
                    @Override public void run() {
                        String playableUri = downloadTrackToCache(httpTrackUrl, "wifi_" + effectiveKey, safeExt);
                        if (playableUri == null) playableUri = httpTrackUrl;
                        if (!isGuest || isOnlineMode || !effectiveKey.equals(guestDownloadingTrackKey)) return;
                        long localEst2 = guestHostEpochMs - clockOffsetMs;
                        long el2 = Math.max(0, System.currentTimeMillis() - localEst2);
                        final long posNow = guestHostPlaying ? (guestHostPosMs + el2) : guestHostPosMs;
                        final boolean playNow = guestHostPlaying;
                        final String finalUri = playableUri;
                        mainHandler.post(new Runnable() {
                            @Override public void run() {
                                if (!isGuest || isOnlineMode) return;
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
                if (!isGuest || isOnlineMode) return;
                syncGuestPlayerPosition(playing, expectedPosMs, "🟢 Wi-Fi Sync (" + hostName + "): " + title);
            }
        });
    }

    private String downloadTrackToCache(String urlStr, String key, String ext) {
        HttpURLConnection conn = null;
        File outFile = new File(appCtx.getCacheDir(), "iplay_party_" + key.replaceAll("[^a-zA-Z0-9_]", "_") + "." + ext);
        if (outFile.exists() && outFile.length() > 16384) {
            return Uri.fromFile(outFile).toString();
        }
        synchronized (wifiDownloadLock) {
            try {
                conn = (HttpURLConnection) new URL(urlStr).openConnection();
                conn.setInstanceFollowRedirects(true);
                if (urlStr.contains("temp.sh/")) {
                    conn.setRequestMethod("POST");
                }
                conn.setRequestProperty("User-Agent", "curl/8.5.0");
                conn.setConnectTimeout(6000);
                conn.setReadTimeout(25000);
                if (conn.getResponseCode() < 200 || conn.getResponseCode() >= 300) return null;
                String ct = conn.getContentType();
                if (ct != null && ct.toLowerCase(Locale.US).contains("text/html")) return null;
                long len = conn.getContentLengthLong();
                if (len > 38L * 1024L * 1024L) return null;
                File tmp = new File(appCtx.getCacheDir(), "tmp_" + outFile.getName());
                try (InputStream in = new BufferedInputStream(conn.getInputStream(), 32768);
                     FileOutputStream fos = new FileOutputStream(tmp)) {
                    byte[] buf = new byte[32768];
                    long total = 0;
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        if (!isGuest) return null;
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
    //  GUEST LOCK-STEP AUDIO PLAYER
    // =========================================================================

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
            long threshold = isOnlineMode ? 850L : 450L;
            if (Math.abs(drift) > threshold && (now - lastSeekCorrectMs) > 4000) {
                guestPlayer.seekTo((int) Math.max(0, expectedPosMs + (isOnlineMode ? 120 : 40)));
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

    public void stopAll() {
        isHost = false;
        isGuest = false;
        isOnlineMode = false;
        onlineRoomCode = "";
        onlineLastDeliveredMsg = "";
        stopDiscovery();

        if (udpBeaconThread != null) { udpBeaconThread.interrupt(); udpBeaconThread = null; }
        if (guestPollThread != null) { guestPollThread.interrupt(); guestPollThread = null; }
        if (onlineHostPulseThread != null) { onlineHostPulseThread.interrupt(); onlineHostPulseThread = null; }
        if (onlineGuestPollThread != null) { onlineGuestPollThread.interrupt(); onlineGuestPollThread = null; }

        try { if (serverSocket != null) serverSocket.close(); } catch (Throwable ignored) {}
        serverSocket = null;
        try { if (mqttHostSock != null) mqttHostSock.close(); } catch (Throwable ignored) {}
        mqttHostSock = null;
        try { if (mqttGuestSock != null) mqttGuestSock.close(); } catch (Throwable ignored) {}
        mqttGuestSock = null;

        releaseGuestPlayer();
        wifiGuestsLastSeen.clear();
        guestLoadedIndex = -999;
        guestLoadedTrackKey = "";
        guestDownloadingTrackKey = "";
        hostTrackKey = "";
        lastSeekCorrectMs = 0L;
        statusText = "Ready to Share Music";
        notifyState();
    }

    // =========================================================================
    //  HELPERS
    // =========================================================================

    private String guessExtension(VideoItem item) {
        String s = ((item.title != null ? item.title : "") + " " + (item.uriString != null ? item.uriString : "")).toLowerCase(Locale.US);
        if (s.contains(".flac")) return "flac";
        if (s.contains(".m4a")) return "m4a";
        if (s.contains(".ogg")) return "ogg";
        if (s.contains(".wav")) return "wav";
        if (s.contains(".aac")) return "aac";
        return "mp3";
    }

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
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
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

    private static String httpGetWithServerTime(String urlStr, int timeoutMs, long[] serverEpochOut) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setConnectTimeout(timeoutMs);
        conn.setReadTimeout(timeoutMs);
        conn.setRequestMethod("GET");
        conn.setRequestProperty("User-Agent", "iPlay/9.3");
        try {
            if (conn.getResponseCode() != 200) return null;
            long hdrDate = conn.getDate();
            if (hdrDate > 0 && serverEpochOut != null) serverEpochOut[0] = hdrDate;
            BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line).append('\n');
            br.close();
            return sb.toString();
        } finally {
            conn.disconnect();
        }
    }

    private static String httpPostText(String urlStr, String body, int timeoutMs, long[] serverEpochOut) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setDoOutput(true);
        conn.setConnectTimeout(timeoutMs);
        conn.setReadTimeout(timeoutMs);
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "text/plain; charset=utf-8");
        conn.setRequestProperty("User-Agent", "iPlay/9.3");
        try {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(bytes);
                os.flush();
            }
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) return null;
            BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            String ln;
            while ((ln = br.readLine()) != null) sb.append(ln);
            br.close();
            String resp = sb.toString();
            long tSec = extractJsonLong(resp, "time");
            if (tSec > 0 && serverEpochOut != null) serverEpochOut[0] = tSec * 1000L;
            return resp;
        } finally {
            conn.disconnect();
        }
    }

    private static void sendTextResponse(OutputStream out, String status, String ctype, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        String hdr = "HTTP/1.1 " + status + "\r\nContent-Type: " + ctype
                + "; charset=utf-8\r\nContent-Length: " + bytes.length + "\r\nConnection: close\r\n\r\n";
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
}
