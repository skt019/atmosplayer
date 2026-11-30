package com.buddyapps.atmosplayer;

import java.util.ArrayList;

/**
 * In-memory queue handoff between MainActivity and PlayerActivity
 * so large playlists (1,000+ songs/videos) open instantly without Binder limits.
 */
public class QueueTransfer {
    public static ArrayList<String> uris;
    public static ArrayList<String> titles;
    public static ArrayList<String> artists;
    public static boolean[] isAudioFlags;
    public static long[] albumIds;
    public static int startIndex;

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

    public static void clear() {
        uris = null;
        titles = null;
        artists = null;
        isAudioFlags = null;
        albumIds = null;
        startIndex = 0;
    }
}
