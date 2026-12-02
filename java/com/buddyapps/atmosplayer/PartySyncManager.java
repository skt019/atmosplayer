package com.buddyapps.atmosplayer;

import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

/**
 * Offline Multi-Phone Synchronized Music Sharing Engine:
 * Allows 1 Host phone + 4-5+ Guest phones connected over Hotspot / Wi-Fi / LAN
 * (zero internet needed) to auto-discover each other, stream offline MP3/FLAC/AAC tracks
 * directly from the Host's embedded HTTP Range Server, and play in millisecond lock-step.
 */
public class PartySyncManager {
    public static final int HTTP_PORT = 18765;
    public static final int UDP_PORT = 18766;

    public static final class DiscoveredHost {
        public final String deviceName;
        public final String ip;
        public final int port;
        public final String trackTitle;
        public final int guestCount;
        public long lastSeenMs;

        DiscoveredHost(String name, String ip, int port, String title, int guests) {
            this.deviceName = name;
            this.ip = ip;
            this.port = port;
            this.trackTitle = title;
            this.guestCount = guests;
            this.lastSeenMs = System.currentTimeMillis();
        }
    }

    public interface StatusListener {
        void onHostUpdated(int connectedPhones, String localIp, String trackTitle);
        void onGuestsDiscovered(List<DiscoveredHost> hosts);
        void onGuestSynced(String trackTitle, boolean playing, int driftMs, int connectedCount);
        void onError(String message);
    }

    private final Context appCtx;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService pool = Executors.newCachedThreadPool();

    private volatile boolean hosting = false;
    private volatile boolean joining = false;
    private volatile boolean discovering = false;

    private ServerSocket serverSocket;
    private DatagramSocket discoverySocket;

    private final List<VideoItem> hostQueue = new ArrayList<>();
    private volatile int hostTrackIdx = 0;
    private volatile boolean hostPlaying = false;
    private volatile int hostPosMs = 0;
    private volatile long hostStateEpochMs = 0L;
    private final Map<String, Long> recentGuests = new HashMap<>();

    private UniversalPlayer hostLocalPlayer;
    private UniversalPlayer guestPlayer;
    private volatile String joinedHostIp = "";
    private volatile int joinedPort = HTTP_PORT;
    private volatile int guestLoadedTrackIdx = -1;
    private volatile long clockOffsetMs = 0L;

    private final Map<String, DiscoveredHost> discoveredMap = new HashMap<>();
    private StatusListener listener;

    private final Runnable hostBeaconRunnable = new Runnable() {
        @Override public void run() {
            if (!hosting) return;
            pool.execute(new Runnable() {
                @Override public void run() {
                    sendUdpBeacon();
                }
            });
            if (hostLocalPlayer != null && hostLocalPlayer.isPrepared()) {
                try {
                    hostPlaying = hostLocalPlayer.isPlaying();
                    hostPosMs = Math.max(0, hostLocalPlayer.getCurrentPosition());
                    hostStateEpochMs = System.currentTimeMillis();
                } catch (Throwable ignored) {}
            }
            notifyHostUi();
            mainHandler.postDelayed(this, 900);
        }
    };

    private final Runnable guestPollRunnable = new Runnable() {
        @Override public void run() {
            if (!joining) return;
            pool.execute(new Runnable() {
                @Override public void run() {
                    pollHostAndSync();
                }
            });
            mainHandler.postDelayed(this, 650);
        }
    };

    public PartySyncManager(Context ctx) {
        this.appCtx = ctx.getApplicationContext();
    }

    public void setListener(StatusListener l) {
        this.listener = l;
    }

    public boolean isHosting() { return hosting; }
    public boolean isJoining() { return joining; }
    public int getHostTrackIndex() { return hostTrackIdx; }
    public boolean isHostPlaying() { return hostPlaying; }
    public List<VideoItem> getHostQueue() { return new ArrayList<>(hostQueue); }

    public synchronized void startHost(List<VideoItem> queue, int startIndex) {
        stopAll();
        if (queue == null || queue.isEmpty()) return;
        hostQueue.clear();
        hostQueue.addAll(queue);
        hostTrackIdx = Math.max(0, Math.min(queue.size() - 1, startIndex));
        hosting = true;
        hostPlaying = false;
        hostPosMs = 0;
        hostStateEpochMs = System.currentTimeMillis();

        pool.execute(new Runnable() {
            @Override public void run() {
                runHttpServer();
            }
        });
        mainHandler.post(hostBeaconRunnable);
        playHostTrack(hostTrackIdx);
    }

    public void playHostTrack(int idx) {
        if (!hosting || hostQueue.isEmpty()) return;
        hostTrackIdx = (idx + hostQueue.size()) % hostQueue.size();
        VideoItem item = hostQueue.get(hostTrackIdx);
        releaseHostPlayer();
        hostPlaying = false;
        hostPosMs = 0;
        hostStateEpochMs = System.currentTimeMillis();

        hostLocalPlayer = new UniversalPlayer(appCtx, true);
        hostLocalPlayer.setWakeLockEnabled(true);
        hostLocalPlayer.setCallbacks(new UniversalPlayer.Callbacks() {
            @Override public void onPrepared(UniversalPlayer p) {
                if (!hosting || hostLocalPlayer != p) return;
                p.start();
                hostPlaying = true;
                hostPosMs = Math.max(0, p.getCurrentPosition());
                hostStateEpochMs = System.currentTimeMillis();
                notifyHostUi();
            }
            @Override public void onVideoSizeChanged(UniversalPlayer p, int w, int h) {}
            @Override public void onCompletion(UniversalPlayer p) {
                if (hosting) playHostTrack(hostTrackIdx + 1);
            }
            @Override public void onError(UniversalPlayer p, String message) {
                if (listener != null) mainHandler.post(new Runnable() {
                    @Override public void run() { listener.onError("Host playback error"); }
                });
            }
        });
        hostLocalPlayer.openAndPrepareAsync(item.uriString);
        notifyHostUi();
    }

    public void toggleHostPlayPause() {
        if (!hosting || hostLocalPlayer == null || !hostLocalPlayer.isPrepared()) return;
        if (hostLocalPlayer.isPlaying()) {
            hostLocalPlayer.pause();
            hostPlaying = false;
        } else {
            hostLocalPlayer.start();
            hostPlaying = true;
        }
        hostPosMs = Math.max(0, hostLocalPlayer.getCurrentPosition());
        hostStateEpochMs = System.currentTimeMillis();
        notifyHostUi();
    }

    public void startDiscovery() {
        stopDiscovery();
        discovering = true;
        discoveredMap.clear();
        pool.execute(new Runnable() {
            @Override public void run() {
                try {
                    discoverySocket = new DatagramSocket(UDP_PORT);
                    discoverySocket.setBroadcast(true);
                    discoverySocket.setSoTimeout(1500);
                    byte[] buf = new byte[1024];
                    while (discovering) {
                        try {
                            DatagramPacket pkt = new DatagramPacket(buf, buf.length);
                            discoverySocket.receive(pkt);
                            String msg = new String(pkt.getData(), 0, pkt.getLength(), "UTF-8").trim();
                            if (msg.startsWith("IPLAY_PARTY|")) {
                                String[] parts = msg.split("\\|", 5);
                                if (parts.length >= 4) {
                                    String name = parts[1];
                                    int port = HTTP_PORT;
                                    try { port = Integer.parseInt(parts[2]); } catch (Throwable ignored) {}
                                    String title = parts[3];
                                    int guests = parts.length >= 5 ? parseIntSafe(parts[4], 0) : 0;
                                    String senderIp = pkt.getAddress() != null ? pkt.getAddress().getHostAddress() : "";
                                    if (!senderIp.isEmpty() && !isMyOwnIp(senderIp)) {
                                        discoveredMap.put(senderIp, new DiscoveredHost(name, senderIp, port, title, guests));
                                    }
                                }
                            }
                        } catch (Throwable ignored) {}
                        pruneAndNotifyDiscovered();
                    }
                } catch (Throwable ignored) {
                } finally {
                    if (discoverySocket != null) {
                        try { discoverySocket.close(); } catch (Throwable ignored) {}
                        discoverySocket = null;
                    }
                }
            }
        });
    }

    public void stopDiscovery() {
        discovering = false;
        if (discoverySocket != null) {
            try { discoverySocket.close(); } catch (Throwable ignored) {}
            discoverySocket = null;
        }
    }

    public synchronized void joinHost(String ip, int port) {
        stopAll();
        joinedHostIp = ip != null ? ip.trim() : "";
        joinedPort = port > 0 ? port : HTTP_PORT;
        if (joinedHostIp.isEmpty()) return;
        joining = true;
        guestLoadedTrackIdx = -1;
        clockOffsetMs = 0L;

        pool.execute(new Runnable() {
            @Override public void run() {
                calibrateClockOffset();
                mainHandler.post(guestPollRunnable);
            }
        });
    }

    public synchronized void stopAll() {
        hosting = false;
        joining = false;
        stopDiscovery();
        mainHandler.removeCallbacks(hostBeaconRunnable);
        mainHandler.removeCallbacks(guestPollRunnable);
        releaseHostPlayer();
        releaseGuestPlayer();
        if (serverSocket != null) {
            try { serverSocket.close(); } catch (Throwable ignored) {}
            serverSocket = null;
        }
        recentGuests.clear();
    }

    private void releaseHostPlayer() {
        if (hostLocalPlayer != null) {
            hostLocalPlayer.release();
            hostLocalPlayer = null;
        }
    }

    private void releaseGuestPlayer() {
        if (guestPlayer != null) {
            guestPlayer.release();
            guestPlayer = null;
        }
    }

    private void notifyHostUi() {
        long cutoff = System.currentTimeMillis() - 6000L;
        int count = 0;
        synchronized (recentGuests) {
            for (Long ts : recentGuests.values()) {
                if (ts != null && ts >= cutoff) count++;
            }
        }
        final int finalCount = count;
        final String ip = getLocalIpv4Address();
        final String t = (hostTrackIdx >= 0 && hostTrackIdx < hostQueue.size())
                ? hostQueue.get(hostTrackIdx).title : "";
        if (listener != null) {
            mainHandler.post(new Runnable() {
                @Override public void run() {
                    if (listener != null && hosting) listener.onHostUpdated(finalCount, ip, t);
                }
            });
        }
    }

    private void pruneAndNotifyDiscovered() {
        long cutoff = System.currentTimeMillis() - 4500L;
        List<DiscoveredHost> list = new ArrayList<>();
        for (Map.Entry<String, DiscoveredHost> e : new HashMap<>(discoveredMap).entrySet()) {
            if (e.getValue().lastSeenMs >= cutoff) list.add(e.getValue());
            else discoveredMap.remove(e.getKey());
        }
        final List<DiscoveredHost> snap = list;
        if (listener != null && discovering) {
            mainHandler.post(new Runnable() {
                @Override public void run() {
                    if (listener != null && discovering) listener.onGuestsDiscovered(snap);
                }
            });
        }
    }

    private void calibrateClockOffset() {
        long bestRtt = Long.MAX_VALUE;
        long bestOffset = 0L;
        for (int i = 0; i < 4; i++) {
            try {
                long t0 = System.currentTimeMillis();
                String resp = httpGetText("http://" + joinedHostIp + ":" + joinedPort + "/ping", 2000);
                long t1 = System.currentTimeMillis();
                if (resp != null && !resp.isEmpty()) {
                    long srv = new JSONObject(resp).optLong("serverMs", 0L);
                    long rtt = t1 - t0;
                    if (srv > 0 && rtt < bestRtt) {
                        bestRtt = rtt;
                        bestOffset = srv - ((t0 + t1) / 2L);
                    }
                }
            } catch (Throwable ignored) {}
        }
        clockOffsetMs = bestOffset;
    }

    private void pollHostAndSync() {
        if (!joining) return;
        try {
            String raw = httpGetText("http://" + joinedHostIp + ":" + joinedPort + "/sync", 2500);
            if (raw == null || raw.isEmpty()) return;
            JSONObject o = new JSONObject(raw);
            final String title = o.optString("title", "Synced Track");
            final int tIdx = o.optInt("trackIdx", 0);
            final boolean shouldPlay = o.optBoolean("playing", false);
            long srvPos = o.optLong("posMs", 0L);
            long srvTs = o.optLong("serverMs", 0L);
            final int guests = o.optInt("guests", 1);

            long estHostNow = srvTs > 0
                    ? srvPos + (shouldPlay ? Math.max(0L, (System.currentTimeMillis() + clockOffsetMs) - srvTs) : 0L)
                    : srvPos;
            final int targetPosMs = (int) Math.max(0L, estHostNow);

            mainHandler.post(new Runnable() {
                @Override public void run() {
                    if (!joining) return;
                    if (tIdx != guestLoadedTrackIdx || guestPlayer == null) {
                        guestLoadedTrackIdx = tIdx;
                        loadGuestStream("http://" + joinedHostIp + ":" + joinedPort + "/track/" + tIdx,
                                title, shouldPlay, targetPosMs, guests);
                        return;
                    }
                    if (!guestPlayer.isPrepared()) return;
                    try {
                        boolean curPlaying = guestPlayer.isPlaying();
                        if (shouldPlay && !curPlaying) guestPlayer.start();
                        else if (!shouldPlay && curPlaying) guestPlayer.pause();

                        int myPos = guestPlayer.getCurrentPosition();
                        int drift = targetPosMs - myPos;
                        if (shouldPlay && Math.abs(drift) > 260) {
                            guestPlayer.seekTo(targetPosMs);
                        }
                        if (listener != null) {
                            listener.onGuestSynced(title, shouldPlay, Math.abs(drift), guests);
                        }
                    } catch (Throwable ignored) {}
                }
            });
        } catch (final Throwable t) {
            if (listener != null && joining) {
                mainHandler.post(new Runnable() {
                    @Override public void run() {
                        if (listener != null && joining) {
                            listener.onError("Connecting to Host (" + joinedHostIp + ")…");
                        }
                    }
                });
            }
        }
    }

    private void loadGuestStream(String url, final String title, final boolean shouldPlay,
                                 final int initialPosMs, final int guests) {
        releaseGuestPlayer();
        guestPlayer = new UniversalPlayer(appCtx, true);
        guestPlayer.setWakeLockEnabled(true);
        guestPlayer.setCallbacks(new UniversalPlayer.Callbacks() {
            @Override public void onPrepared(UniversalPlayer p) {
                if (!joining || guestPlayer != p) return;
                if (initialPosMs > 300) p.seekTo(initialPosMs);
                if (shouldPlay) p.start();
                if (listener != null) listener.onGuestSynced(title, shouldPlay, 0, guests);
            }
            @Override public void onVideoSizeChanged(UniversalPlayer p, int w, int h) {}
            @Override public void onCompletion(UniversalPlayer p) {}
            @Override public void onError(UniversalPlayer p, String message) {
                if (listener != null) listener.onError(message);
            }
        });
        guestPlayer.openAndPrepareAsync(url);
    }

    private void runHttpServer() {
        try {
            serverSocket = new ServerSocket(HTTP_PORT);
            while (hosting && serverSocket != null && !serverSocket.isClosed()) {
                final Socket client = serverSocket.accept();
                pool.execute(new Runnable() {
                    @Override public void run() {
                        handleHttpClient(client);
                    }
                });
            }
        } catch (Throwable ignored) {}
    }

    private void handleHttpClient(Socket sock) {
        try {
            String remoteIp = sock.getInetAddress() != null ? sock.getInetAddress().getHostAddress() : "";
            if (!remoteIp.isEmpty()) {
                synchronized (recentGuests) {
                    recentGuests.put(remoteIp, System.currentTimeMillis());
                }
            }
            BufferedReader br = new BufferedReader(new InputStreamReader(sock.getInputStream(), "UTF-8"));
            String reqLine = br.readLine();
            if (reqLine == null || reqLine.isEmpty()) { sock.close(); return; }
            String rangeHdr = null;
            String hdr;
            while ((hdr = br.readLine()) != null && !hdr.isEmpty()) {
                if (hdr.toLowerCase(Locale.US).startsWith("range:")) {
                    rangeHdr = hdr.substring(6).trim();
                }
            }
            String[] parts = reqLine.split(" ");
            String path = parts.length > 1 ? parts[1] : "/";
            OutputStream os = sock.getOutputStream();

            if ("/ping".equals(path)) {
                String json = "{\"serverMs\":" + System.currentTimeMillis() + "}";
                writeJsonResponse(os, json);
            } else if ("/sync".equals(path)) {
                int pos = (hostLocalPlayer != null && hostLocalPlayer.isPrepared())
                        ? Math.max(0, hostLocalPlayer.getCurrentPosition()) : hostPosMs;
                boolean playing = hostLocalPlayer != null && hostLocalPlayer.isPrepared()
                        && hostLocalPlayer.isPlaying();
                VideoItem cur = (hostTrackIdx >= 0 && hostTrackIdx < hostQueue.size())
                        ? hostQueue.get(hostTrackIdx) : null;
                JSONObject o = new JSONObject();
                o.put("trackIdx", hostTrackIdx);
                o.put("title", cur != null && cur.title != null ? cur.title : "Music");
                o.put("artist", cur != null && cur.artist != null ? cur.artist : "");
                o.put("playing", playing);
                o.put("posMs", pos);
                o.put("serverMs", System.currentTimeMillis());
                long cutoff = System.currentTimeMillis() - 6000L;
                int gCount = 0;
                synchronized (recentGuests) {
                    for (Long ts : recentGuests.values()) if (ts != null && ts >= cutoff) gCount++;
                }
                o.put("guests", gCount);
                writeJsonResponse(os, o.toString());
            } else if (path.startsWith("/track/")) {
                int idx = parseIntSafe(path.substring("/track/".length()), 0);
                if (idx >= 0 && idx < hostQueue.size()) {
                    streamOfflineTrack(os, hostQueue.get(idx), rangeHdr);
                } else {
                    os.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\n\r\n".getBytes("UTF-8"));
                }
            } else {
                writeJsonResponse(os, "{\"app\":\"iPlay\"}");
            }
            os.flush();
        } catch (Throwable ignored) {
        } finally {
            try { sock.close(); } catch (Throwable ignored) {}
        }
    }

    private void streamOfflineTrack(OutputStream os, VideoItem item, String rangeHdr) throws Exception {
        long totalLen = -1L;
        InputStream in = null;
        try {
            Uri u = Uri.parse(item.uriString);
            if ("file".equalsIgnoreCase(u.getScheme())) {
                File f = new File(u.getPath());
                totalLen = f.length();
                in = new BufferedInputStream(new FileInputStream(f), 32768);
            } else {
                try (android.os.ParcelFileDescriptor pfd = appCtx.getContentResolver().openFileDescriptor(u, "r")) {
                    if (pfd != null) totalLen = pfd.getStatSize();
                } catch (Throwable ignored) {}
                in = new BufferedInputStream(appCtx.getContentResolver().openInputStream(u), 32768);
            }
            if (in == null) {
                os.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\n\r\n".getBytes("UTF-8"));
                return;
            }
            long start = 0L;
            long end = totalLen > 0 ? totalLen - 1 : -1L;
            boolean isPartial = false;
            if (rangeHdr != null && rangeHdr.startsWith("bytes=") && totalLen > 0) {
                isPartial = true;
                String spec = rangeHdr.substring(6).trim();
                int dash = spec.indexOf('-');
                if (dash >= 0) {
                    String sStr = spec.substring(0, dash).trim();
                    String eStr = spec.substring(dash + 1).trim();
                    if (!sStr.isEmpty()) start = Math.max(0L, Long.parseLong(sStr));
                    if (!eStr.isEmpty()) end = Math.min(totalLen - 1, Long.parseLong(eStr));
                }
            }
            long toSend = (totalLen > 0 && end >= start) ? (end - start + 1) : -1L;
            StringBuilder hdr = new StringBuilder();
            hdr.append(isPartial ? "HTTP/1.1 206 Partial Content\r\n" : "HTTP/1.1 200 OK\r\n");
            hdr.append("Content-Type: audio/mpeg\r\n");
            hdr.append("Accept-Ranges: bytes\r\n");
            if (toSend >= 0) hdr.append("Content-Length: ").append(toSend).append("\r\n");
            if (isPartial && totalLen > 0) {
                hdr.append("Content-Range: bytes ").append(start).append("-").append(end)
                        .append("/").append(totalLen).append("\r\n");
            }
            hdr.append("Connection: close\r\n\r\n");
            os.write(hdr.toString().getBytes("UTF-8"));

            if (start > 0) {
                long skipped = 0;
                while (skipped < start) {
                    long s = in.skip(start - skipped);
                    if (s <= 0) break;
                    skipped += s;
                }
            }
            byte[] buf = new byte[16384];
            long remaining = toSend;
            while (hosting) {
                int maxRead = (remaining >= 0 && remaining < buf.length) ? (int) remaining : buf.length;
                if (maxRead <= 0) break;
                int n = in.read(buf, 0, maxRead);
                if (n < 0) break;
                os.write(buf, 0, n);
                if (remaining >= 0) remaining -= n;
            }
        } finally {
            if (in != null) try { in.close(); } catch (Throwable ignored) {}
        }
    }

    private void writeJsonResponse(OutputStream os, String json) throws Exception {
        byte[] bytes = json.getBytes("UTF-8");
        String hdr = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: "
                + bytes.length + "\r\nConnection: close\r\n\r\n";
        os.write(hdr.getBytes("UTF-8"));
        os.write(bytes);
    }

    private void sendUdpBeacon() {
        long cutoff = System.currentTimeMillis() - 6000L;
        int count = 0;
        synchronized (recentGuests) {
            for (Long ts : recentGuests.values()) if (ts != null && ts >= cutoff) count++;
        }
        String t = (hostTrackIdx >= 0 && hostTrackIdx < hostQueue.size())
                ? hostQueue.get(hostTrackIdx).title : "iPlay Music";
        String payload = "IPLAY_PARTY|" + Build.MODEL + "|" + HTTP_PORT + "|" + t + "|" + count;
        try {
            byte[] data = payload.getBytes("UTF-8");
            try (DatagramSocket ds = new DatagramSocket()) {
                ds.setBroadcast(true);
                ds.send(new DatagramPacket(data, data.length,
                        InetAddress.getByName("255.255.255.255"), UDP_PORT));
                Enumeration<NetworkInterface> nis = NetworkInterface.getNetworkInterfaces();
                while (nis != null && nis.hasMoreElements()) {
                    NetworkInterface ni = nis.nextElement();
                    if (!ni.isUp() || ni.isLoopback()) continue;
                    for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
                        InetAddress bcast = ia.getBroadcast();
                        if (bcast != null) {
                            try { ds.send(new DatagramPacket(data, data.length, bcast, UDP_PORT)); } catch (Throwable ignored) {}
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    public static String getLocalIpv4Address() {
        try {
            Enumeration<NetworkInterface> nis = NetworkInterface.getNetworkInterfaces();
            String fallback = "192.168.43.1";
            while (nis != null && nis.hasMoreElements()) {
                NetworkInterface ni = nis.nextElement();
                if (!ni.isUp() || ni.isLoopback()) continue;
                Enumeration<InetAddress> addrs = ni.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress addr = addrs.nextElement();
                    if (addr instanceof Inet4Address && !addr.isLoopbackAddress()) {
                        String host = addr.getHostAddress();
                        if (ni.getName().contains("ap") || ni.getName().contains("wlan")) return host;
                        fallback = host;
                    }
                }
            }
            return fallback;
        } catch (Throwable ignored) {
            return "192.168.43.1";
        }
    }

    private boolean isMyOwnIp(String ip) {
        if (ip == null) return false;
        try {
            Enumeration<NetworkInterface> nis = NetworkInterface.getNetworkInterfaces();
            while (nis != null && nis.hasMoreElements()) {
                Enumeration<InetAddress> addrs = nis.nextElement().getInetAddresses();
                while (addrs.hasMoreElements()) {
                    if (ip.equals(addrs.nextElement().getHostAddress())) return true;
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static String httpGetText(String urlStr, int timeoutMs) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setConnectTimeout(timeoutMs);
        conn.setReadTimeout(timeoutMs);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (InputStream is = conn.getInputStream()) {
            byte[] b = new byte[1024];
            int n;
            while ((n = is.read(b)) > 0) bos.write(b, 0, n);
        } finally {
            conn.disconnect();
        }
        return bos.toString("UTF-8");
    }

    private static int parseIntSafe(String s, int def) {
        try { return Integer.parseInt(s.trim()); } catch (Throwable ignored) { return def; }
    }
}
