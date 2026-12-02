package com.buddyapps.atmosplayer;

import java.util.ArrayList;
import java.util.HashMap;

/**
 * In-memory queue handoff between MainActivity and PlayerActivity
 * so large playlists (1,000+ songs/videos/channels) open instantly without Binder limits.
 */
public class QueueTransfer {
    public static ArrayList<String> uris;
    public static ArrayList<String> titles;
    public static ArrayList<String> artists;
    public static boolean[] isAudioFlags;
    public static long[] albumIds;
    public static int startIndex;
    /** Optional HTTP headers {userAgent, referrer} keyed by stream URI. */
    public static HashMap<String, String[]> streamHeaders = new HashMap<>();

    public static void set(
            ArrayList<String> u,
            ArrayList<String> t,
            ArrayList<String> a,
            boolean[] flags,
            long[] albums,
            int idx) {
        uris = u;
        titles = t;
        artists = a;
        isAudioFlags = flags;
        albumIds = albums;
        startIndex = idx;
    }

    public static void putStreamHeaders(String uri, String ua, String ref) {
        if (uri == null || uri.isEmpty()) return;
        String safeUa = ua != null ? ua.trim() : "";
        String safeRef = ref != null ? ref.trim() : "";
        if (!safeUa.isEmpty() || !safeRef.isEmpty()) {
            streamHeaders.put(uri, new String[]{safeUa, safeRef});
        }
    }

    public static String[] getStreamHeaders(String uri) {
        if (uri == null) return null;
        return streamHeaders.get(uri);
    }

    public static void clear() {
        uris = null;
        titles = null;
        artists = null;
        isAudioFlags = null;
        albumIds = null;
        startIndex = 0;
    }
}
