package com.buddyapps.atmosplayer;

import android.app.Activity;
import android.content.Intent;

import java.util.List;

/**
 * Clean launcher facade for MusicShareActivity so callers in MainActivity,
 * PlayerActivity, and SettingsActivity open the dedicated full-screen Music Share Studio.
 */
public final class PartyShareDialogHelper {

    private static PartySyncManager sharedManager;
    private static List<VideoItem> pendingList;
    private static int pendingIndex = 0;

    private PartyShareDialogHelper() {}

    public static synchronized PartySyncManager getSharedManager(Activity act) {
        if (sharedManager == null) {
            sharedManager = new PartySyncManager(act.getApplicationContext());
        }
        return sharedManager;
    }

    public static synchronized List<VideoItem> consumePendingList() {
        List<VideoItem> out = pendingList;
        pendingList = null;
        return out;
    }

    public static synchronized int consumePendingIndex() {
        int out = pendingIndex;
        pendingIndex = 0;
        return out;
    }

    public static void showDialog(final Activity act, final List<VideoItem> allMusicInput) {
        showDialog(act, allMusicInput, 0);
    }

    public static void showDialog(final Activity act, final List<VideoItem> allMusicInput, final int activeIdxHint) {
        if (act == null || act.isFinishing() || act.isDestroyed()) return;
        synchronized (PartyShareDialogHelper.class) {
            pendingList = allMusicInput;
            pendingIndex = activeIdxHint;
        }
        act.startActivity(new Intent(act, MusicShareActivity.class));
    }
}
