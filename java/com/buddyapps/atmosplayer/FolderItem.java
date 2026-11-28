package com.buddyapps.atmosplayer;

import java.util.ArrayList;
import java.util.List;

/**
 * Represents a folder on the phone containing video files.
 */
public class FolderItem {
    public String key;
    public String name;
    public String path;
    public long totalSizeBytes;
    public long latestDateSec;
    public final List<VideoItem> videos = new ArrayList<>();

    public FolderItem(String key, String name, String path) {
        this.key = key;
        this.name = name;
        this.path = path;
    }

    public void addVideo(VideoItem v) {
        videos.add(v);
        totalSizeBytes += Math.max(0L, v.sizeBytes);
        long t = Math.max(v.dateAddedSec, v.dateModifiedSec);
        if (t > latestDateSec) {
            latestDateSec = t;
        }
    }
}
