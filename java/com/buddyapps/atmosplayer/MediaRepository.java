package com.buddyapps.atmosplayer;

import android.app.Activity;
import android.app.PendingIntent;
import android.app.RecoverableSecurityException;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.IntentSender;
import android.database.Cursor;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Loads device videos, music/audio tracks, and folders from MediaStore.
 */
public class MediaRepository {
    private static volatile boolean libraryDirty = false;

    public static void markLibraryDirty() {
        libraryDirty = true;
    }

    public static boolean consumeLibraryDirty() {
        boolean d = libraryDirty;
        libraryDirty = false;
        return d;
    }

    public static class LibraryData {
        public final List<VideoItem> allVideos = new ArrayList<>();
        public final List<VideoItem> recentVideos = new ArrayList<>();
        public final List<VideoItem> recentDownloads = new ArrayList<>();
        public final List<FolderItem> folders = new ArrayList<>();

        public final List<VideoItem> allMusic = new ArrayList<>();
        public final List<VideoItem> recentMusic = new ArrayList<>();
        public final List<VideoItem> musicDownloads = new ArrayList<>();
        public final List<FolderItem> musicFolders = new ArrayList<>();

        public final Map<String, VideoItem> byUri = new HashMap<>();
    }

    public static final Set<String> VIDEO_EXTS = new HashSet<>(Arrays.asList(
            ".mp4", ".m4v", ".mkv", ".webm", ".mov", ".avi", ".flv", ".f4v",
            ".wmv", ".asf", ".3gp", ".3g2", ".ts", ".m2ts", ".mts", ".m2t",
            ".vob", ".mpg", ".mpeg", ".mpe", ".mpv", ".m2v", ".ogv", ".rmvb",
            ".rm", ".divx", ".xvid", ".mxf", ".dat", ".264", ".265", ".hevc",
            ".ivf", ".wtv", ".vro"
    ));

    public static final Set<String> AUDIO_EXTS = new HashSet<>(Arrays.asList(
            ".mp3", ".m4a", ".m4b", ".aac", ".flac", ".alac", ".wav", ".wave",
            ".ogg", ".oga", ".opus", ".wma", ".ac3", ".eac3", ".dts", ".truehd",
            ".thd", ".mlp", ".ape", ".wv", ".wvc", ".aiff", ".aif", ".aifc",
            ".amr", ".awb", ".dsf", ".dff", ".mpc", ".spx", ".mka", ".mp2",
            ".mp1", ".caf", ".au", ".snd", ".ra", ".mid", ".midi"
    ));

    public static String getExtensionLower(String nameOrUri) {
        if (nameOrUri == null) return "";
        String s = nameOrUri;
        int q = s.indexOf('?');
        if (q >= 0) s = s.substring(0, q);
        int dot = s.lastIndexOf('.');
        if (dot < 0 || dot >= s.length() - 1) return "";
        String ext = s.substring(dot).toLowerCase(Locale.US);
        return ext.length() <= 8 ? ext : "";
    }

    public static boolean isKnownVideoExtension(String nameOrUri) {
        return VIDEO_EXTS.contains(getExtensionLower(nameOrUri));
    }

    public static boolean isKnownAudioExtension(String nameOrUri) {
        return AUDIO_EXTS.contains(getExtensionLower(nameOrUri));
    }

    public static LibraryData loadLibrary(Context context, boolean showShortClips) {
        LibraryData data = new LibraryData();
        Set<String> seenPaths = new HashSet<>();
        loadVideos(context, data, showShortClips, seenPaths);
        loadMusic(context, data, showShortClips, seenPaths);
        loadAdditionalMediaFormats(context, data, showShortClips, seenPaths);
        finalizeLibraryLists(data);
        return data;
    }

    private static void loadVideos(Context context, LibraryData data, boolean showShortClips, Set<String> seenPaths) {
        ContentResolver cr = context.getContentResolver();
        List<String> projectionList = new ArrayList<>();
        projectionList.add(MediaStore.Video.Media._ID);
        projectionList.add(MediaStore.Video.Media.TITLE);
        projectionList.add(MediaStore.Video.Media.DISPLAY_NAME);
        projectionList.add(MediaStore.Video.Media.DURATION);
        projectionList.add(MediaStore.Video.Media.SIZE);
        projectionList.add(MediaStore.Video.Media.DATE_ADDED);
        projectionList.add(MediaStore.Video.Media.DATE_MODIFIED);
        projectionList.add(MediaStore.Video.Media.WIDTH);
        projectionList.add(MediaStore.Video.Media.HEIGHT);
        projectionList.add(MediaStore.Video.Media.MIME_TYPE);
        projectionList.add(MediaStore.Video.Media.BUCKET_ID);
        projectionList.add(MediaStore.Video.Media.BUCKET_DISPLAY_NAME);
        projectionList.add(MediaStore.Video.Media.DATA);
        if (Build.VERSION.SDK_INT >= 29) {
            projectionList.add(MediaStore.Video.Media.RELATIVE_PATH);
        }

        String[] projection = projectionList.toArray(new String[0]);
        String sortOrder = MediaStore.Video.Media.DATE_ADDED + " DESC, "
                + MediaStore.Video.Media.DATE_MODIFIED + " DESC";

        Cursor cursor = null;
        try {
            cursor = cr.query(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    projection, null, null, sortOrder);
            if (cursor != null) {
                int idxId = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID);
                int idxTitle = cursor.getColumnIndex(MediaStore.Video.Media.TITLE);
                int idxName = cursor.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME);
                int idxDur = cursor.getColumnIndex(MediaStore.Video.Media.DURATION);
                int idxSize = cursor.getColumnIndex(MediaStore.Video.Media.SIZE);
                int idxAdded = cursor.getColumnIndex(MediaStore.Video.Media.DATE_ADDED);
                int idxMod = cursor.getColumnIndex(MediaStore.Video.Media.DATE_MODIFIED);
                int idxW = cursor.getColumnIndex(MediaStore.Video.Media.WIDTH);
                int idxH = cursor.getColumnIndex(MediaStore.Video.Media.HEIGHT);
                int idxMime = cursor.getColumnIndex(MediaStore.Video.Media.MIME_TYPE);
                int idxBucketId = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_ID);
                int idxBucketName = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME);
                int idxData = cursor.getColumnIndex(MediaStore.Video.Media.DATA);
                int idxRelPath = Build.VERSION.SDK_INT >= 29
                        ? cursor.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH) : -1;

                while (cursor.moveToNext()) {
                    long id = cursor.getLong(idxId);
                    String displayName = idxName >= 0 ? cursor.getString(idxName) : null;
                    String title = idxTitle >= 0 ? cursor.getString(idxTitle) : null;
                    String path = idxData >= 0 ? cursor.getString(idxData) : null;
                    String relPath = idxRelPath >= 0 ? cursor.getString(idxRelPath) : null;

                    if (displayName != null && displayName.startsWith(".trashed")) continue;
                    if (path != null && path.contains("/.trashed")) continue;
                    long size = idxSize >= 0 ? cursor.getLong(idxSize) : 0L;
                    if (size <= 0L) continue;
                    long dur = idxDur >= 0 ? cursor.getLong(idxDur) : 0L;
                    if (!showShortClips && dur > 0 && dur < 5000L) continue;

                    VideoItem item = new VideoItem();
                    item.id = id;
                    item.isAudio = false;
                    item.uriString = ContentUris.withAppendedId(
                            MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id).toString();
                    item.displayName = displayName != null && !displayName.isEmpty()
                            ? displayName : (title != null ? title : "Video " + id);
                    item.title = (title != null && !title.isEmpty())
                            ? title : stripExtension(item.displayName);
                    item.durationMs = dur;
                    item.sizeBytes = size;
                    item.dateAddedSec = idxAdded >= 0 ? cursor.getLong(idxAdded) : 0L;
                    item.dateModifiedSec = idxMod >= 0 ? cursor.getLong(idxMod) : 0L;
                    item.width = idxW >= 0 ? cursor.getInt(idxW) : 0;
                    item.height = idxH >= 0 ? cursor.getInt(idxH) : 0;
                    item.mimeType = idxMime >= 0 ? cursor.getString(idxMime) : "video/*";
                    item.path = path != null ? path : (relPath != null ? relPath + item.displayName : "");

                    String bucketName = idxBucketName >= 0 ? cursor.getString(idxBucketName) : null;
                    String bucketId = idxBucketId >= 0 ? cursor.getString(idxBucketId) : null;
                    String folderPath = deriveFolderPath(path, relPath);
                    if (bucketName == null || bucketName.trim().isEmpty()) {
                        bucketName = deriveFolderName(folderPath);
                    }
                    item.folderName = bucketName;
                    item.folderPath = folderPath;
                    item.bucketId = (bucketId != null && !bucketId.isEmpty()) ? bucketId : folderPath;

                    data.allVideos.add(item);
                    data.byUri.put(item.uriString, item);
                    if (path != null && !path.isEmpty()) seenPaths.add(path);
                }
            }
        } catch (SecurityException ignored) {
        } finally {
            if (cursor != null) cursor.close();
        }
    }

    private static void loadMusic(Context context, LibraryData data, boolean showShortClips, Set<String> seenPaths) {
        ContentResolver cr = context.getContentResolver();
        List<String> projectionList = new ArrayList<>();
        projectionList.add(MediaStore.Audio.Media._ID);
        projectionList.add(MediaStore.Audio.Media.TITLE);
        projectionList.add(MediaStore.Audio.Media.DISPLAY_NAME);
        projectionList.add(MediaStore.Audio.Media.ARTIST);
        projectionList.add(MediaStore.Audio.Media.ALBUM);
        projectionList.add(MediaStore.Audio.Media.ALBUM_ID);
        projectionList.add(MediaStore.Audio.Media.DURATION);
        projectionList.add(MediaStore.Audio.Media.SIZE);
        projectionList.add(MediaStore.Audio.Media.DATE_ADDED);
        projectionList.add(MediaStore.Audio.Media.DATE_MODIFIED);
        projectionList.add(MediaStore.Audio.Media.MIME_TYPE);
        projectionList.add(MediaStore.Audio.Media.DATA);
        if (Build.VERSION.SDK_INT >= 29) {
            projectionList.add(MediaStore.Audio.Media.BUCKET_ID);
            projectionList.add(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME);
            projectionList.add(MediaStore.Audio.Media.RELATIVE_PATH);
        }

        String[] projection = projectionList.toArray(new String[0]);
        String sortOrder = MediaStore.Audio.Media.DATE_ADDED + " DESC, "
                + MediaStore.Audio.Media.DATE_MODIFIED + " DESC";

        Cursor cursor = null;
        try {
            cursor = cr.query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    projection, null, null, sortOrder);
            if (cursor != null) {
                int idxId = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID);
                int idxTitle = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE);
                int idxName = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME);
                int idxArtist = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST);
                int idxAlbum = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM);
                int idxAlbumId = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID);
                int idxDur = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION);
                int idxSize = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE);
                int idxAdded = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED);
                int idxMod = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED);
                int idxMime = cursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE);
                int idxData = cursor.getColumnIndex(MediaStore.Audio.Media.DATA);
                int idxBucketId = Build.VERSION.SDK_INT >= 29
                        ? cursor.getColumnIndex(MediaStore.Audio.Media.BUCKET_ID) : -1;
                int idxBucketName = Build.VERSION.SDK_INT >= 29
                        ? cursor.getColumnIndex(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME) : -1;
                int idxRelPath = Build.VERSION.SDK_INT >= 29
                        ? cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH) : -1;

                while (cursor.moveToNext()) {
                    long id = cursor.getLong(idxId);
                    String displayName = idxName >= 0 ? cursor.getString(idxName) : null;
                    String title = idxTitle >= 0 ? cursor.getString(idxTitle) : null;
                    String path = idxData >= 0 ? cursor.getString(idxData) : null;
                    String relPath = idxRelPath >= 0 ? cursor.getString(idxRelPath) : null;

                    if (displayName != null && displayName.startsWith(".trashed")) continue;
                    if (path != null && (path.contains("/.trashed") || path.contains("/Notifications/")
                            || path.contains("/Ringtones/") || path.contains("/Alarms/"))) continue;
                    long size = idxSize >= 0 ? cursor.getLong(idxSize) : 0L;
                    if (size <= 0L) continue;
                    long dur = idxDur >= 0 ? cursor.getLong(idxDur) : 0L;
                    if (!showShortClips && dur > 0 && dur < 5000L) continue;

                    VideoItem item = new VideoItem();
                    item.id = id;
                    item.isAudio = true;
                    item.uriString = ContentUris.withAppendedId(
                            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id).toString();
                    item.displayName = displayName != null && !displayName.isEmpty()
                            ? displayName : (title != null ? title : "Audio " + id);
                    item.title = (title != null && !title.isEmpty())
                            ? title : stripExtension(item.displayName);
                    String artist = idxArtist >= 0 ? cursor.getString(idxArtist) : null;
                    item.artist = (artist == null || artist.equals("<unknown>") || artist.trim().isEmpty())
                            ? "Unknown Artist" : artist;
                    String album = idxAlbum >= 0 ? cursor.getString(idxAlbum) : null;
                    item.album = (album == null || album.trim().isEmpty()) ? "Music" : album;
                    item.albumId = idxAlbumId >= 0 ? cursor.getLong(idxAlbumId) : 0L;
                    item.durationMs = dur;
                    item.sizeBytes = size;
                    item.dateAddedSec = idxAdded >= 0 ? cursor.getLong(idxAdded) : 0L;
                    item.dateModifiedSec = idxMod >= 0 ? cursor.getLong(idxMod) : 0L;
                    item.mimeType = idxMime >= 0 ? cursor.getString(idxMime) : "audio/*";
                    item.path = path != null ? path : (relPath != null ? relPath + item.displayName : "");

                    String bucketName = idxBucketName >= 0 ? cursor.getString(idxBucketName) : null;
                    String bucketId = idxBucketId >= 0 ? cursor.getString(idxBucketId) : null;
                    String folderPath = deriveFolderPath(path, relPath);
                    if (bucketName == null || bucketName.trim().isEmpty()) {
                        bucketName = deriveFolderName(folderPath);
                    }
                    item.folderName = bucketName;
                    item.folderPath = folderPath;
                    item.bucketId = (bucketId != null && !bucketId.isEmpty()) ? bucketId : folderPath;

                    data.allMusic.add(item);
                    data.byUri.put(item.uriString, item);
                    if (path != null && !path.isEmpty()) seenPaths.add(path);
                }
            }
        } catch (SecurityException ignored) {
        } finally {
            if (cursor != null) cursor.close();
        }
    }

    /** Pick up exotic video/audio containers Android skips from Video/Audio tables (.flv, .vob, .rmvb, .wma, .ac3, .dts, .ape, .alac, .dsf, etc.). */
    private static void loadAdditionalMediaFormats(
            Context context, LibraryData data, boolean showShortClips, Set<String> seenPaths) {
        ContentResolver cr = context.getContentResolver();
        List<String> cols = new ArrayList<>();
        cols.add(MediaStore.Files.FileColumns._ID);
        cols.add(MediaStore.Files.FileColumns.DISPLAY_NAME);
        cols.add(MediaStore.Files.FileColumns.TITLE);
        cols.add(MediaStore.Files.FileColumns.SIZE);
        cols.add(MediaStore.Files.FileColumns.DATE_ADDED);
        cols.add(MediaStore.Files.FileColumns.DATE_MODIFIED);
        cols.add(MediaStore.Files.FileColumns.MIME_TYPE);
        cols.add(MediaStore.Files.FileColumns.DATA);
        if (Build.VERSION.SDK_INT >= 29) {
            cols.add(MediaStore.Files.FileColumns.RELATIVE_PATH);
        }
        Cursor cursor = null;
        try {
            Uri filesUri = MediaStore.Files.getContentUri("external");
            cursor = cr.query(filesUri, cols.toArray(new String[0]),
                    MediaStore.Files.FileColumns.SIZE + " > 0", null,
                    MediaStore.Files.FileColumns.DATE_ADDED + " DESC");
            if (cursor != null) {
                int idxId = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID);
                int idxName = cursor.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME);
                int idxTitle = cursor.getColumnIndex(MediaStore.Files.FileColumns.TITLE);
                int idxSize = cursor.getColumnIndex(MediaStore.Files.FileColumns.SIZE);
                int idxAdded = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_ADDED);
                int idxMod = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_MODIFIED);
                int idxMime = cursor.getColumnIndex(MediaStore.Files.FileColumns.MIME_TYPE);
                int idxData = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATA);
                int idxRelPath = Build.VERSION.SDK_INT >= 29
                        ? cursor.getColumnIndex(MediaStore.Files.FileColumns.RELATIVE_PATH) : -1;

                while (cursor.moveToNext()) {
                    String path = idxData >= 0 ? cursor.getString(idxData) : null;
                    String displayName = idxName >= 0 ? cursor.getString(idxName) : null;
                    String probeName = (displayName != null && !displayName.isEmpty())
                            ? displayName : (path != null ? new File(path).getName() : null);
                    if (probeName == null || probeName.startsWith(".")) continue;
                    if (path != null && (path.contains("/.trashed") || path.contains("/Android/data/")
                            || path.contains("/Notifications/") || path.contains("/Ringtones/") || path.contains("/Alarms/"))) {
                        continue;
                    }
                    if (path != null && seenPaths.contains(path)) continue;

                    boolean isVid = isKnownVideoExtension(probeName);
                    boolean isAud = !isVid && isKnownAudioExtension(probeName);
                    if (!isVid && !isAud) continue;

                    long id = cursor.getLong(idxId);
                    long size = idxSize >= 0 ? cursor.getLong(idxSize) : 0L;
                    if (size <= 0L) continue;
                    String title = idxTitle >= 0 ? cursor.getString(idxTitle) : null;
                    String relPath = idxRelPath >= 0 ? cursor.getString(idxRelPath) : null;

                    VideoItem item = new VideoItem();
                    item.id = id;
                    item.isAudio = isAud;
                    item.uriString = (path != null && !path.isEmpty() && new File(path).canRead())
                            ? Uri.fromFile(new File(path)).toString()
                            : ContentUris.withAppendedId(filesUri, id).toString();
                    item.displayName = probeName;
                    item.title = (title != null && !title.isEmpty()) ? title : stripExtension(probeName);
                    if (isAud) {
                        item.artist = "Audio Track";
                        item.album = deriveFolderName(deriveFolderPath(path, relPath));
                    }
                    item.durationMs = 0L;
                    item.sizeBytes = size;
                    item.dateAddedSec = idxAdded >= 0 ? cursor.getLong(idxAdded) : 0L;
                    item.dateModifiedSec = idxMod >= 0 ? cursor.getLong(idxMod) : 0L;
                    String mime = idxMime >= 0 ? cursor.getString(idxMime) : null;
                    item.mimeType = (mime != null && !mime.isEmpty()) ? mime : (isAud ? "audio/*" : "video/*");
                    item.path = path != null ? path : (relPath != null ? relPath + probeName : "");

                    String folderPath = deriveFolderPath(path, relPath);
                    item.folderPath = folderPath;
                    item.folderName = deriveFolderName(folderPath);
                    item.bucketId = folderPath;

                    if (isAud) {
                        data.allMusic.add(item);
                    } else {
                        data.allVideos.add(item);
                    }
                    data.byUri.put(item.uriString, item);
                    if (path != null && !path.isEmpty()) seenPaths.add(path);
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (cursor != null) cursor.close();
        }
    }

    private static void finalizeLibraryLists(LibraryData data) {
        Map<String, FolderItem> videoFolders = new LinkedHashMap<>();
        for (VideoItem item : data.allVideos) {
            String key = (item.folderPath != null && !item.folderPath.isEmpty()) ? item.folderPath : item.bucketId;
            FolderItem f = videoFolders.get(key);
            if (f == null) {
                f = new FolderItem(key, item.folderName, item.folderPath);
                videoFolders.put(key, f);
            }
            f.addVideo(item);
        }
        data.recentVideos.addAll(data.allVideos);
        sortByRecent(data.recentVideos);
        for (VideoItem v : data.recentVideos) {
            if (v.isDownload()) data.recentDownloads.add(v);
        }
        data.folders.addAll(videoFolders.values());
        sortFoldersByRecent(data.folders);

        Map<String, FolderItem> musicFolders = new LinkedHashMap<>();
        for (VideoItem item : data.allMusic) {
            String key = (item.folderPath != null && !item.folderPath.isEmpty()) ? item.folderPath : item.bucketId;
            FolderItem f = musicFolders.get(key);
            if (f == null) {
                f = new FolderItem(key, item.folderName, item.folderPath);
                musicFolders.put(key, f);
            }
            f.addVideo(item);
        }
        data.recentMusic.addAll(data.allMusic);
        sortByRecent(data.recentMusic);
        for (VideoItem m : data.recentMusic) {
            if (m.isDownload()) data.musicDownloads.add(m);
        }
        data.musicFolders.addAll(musicFolders.values());
        sortFoldersByRecent(data.musicFolders);
    }

    private static void sortByRecent(List<VideoItem> list) {
        Collections.sort(list, new Comparator<VideoItem>() {
            @Override
            public int compare(VideoItem a, VideoItem b) {
                long ta = Math.max(a.dateAddedSec, a.dateModifiedSec);
                long tb = Math.max(b.dateAddedSec, b.dateModifiedSec);
                return Long.compare(tb, ta);
            }
        });
    }

    private static void sortFoldersByRecent(List<FolderItem> list) {
        Collections.sort(list, new Comparator<FolderItem>() {
            @Override
            public int compare(FolderItem a, FolderItem b) {
                return Long.compare(b.latestDateSec, a.latestDateSec);
            }
        });
    }

    public static void scanCommonFolders(Context context, final Runnable onDone) {
        List<String> paths = new ArrayList<>();
        File ext = Environment.getExternalStorageDirectory();
        if (ext != null && ext.exists()) {
            String[] dirs = {"Download", "Movies", "Music", "DCIM", "Pictures", "Documents", "Recordings"};
            for (String d : dirs) {
                File f = new File(ext, d);
                if (f.exists() && f.isDirectory()) {
                    collectMediaPaths(f, paths, 0);
                }
            }
        }
        if (paths.isEmpty()) {
            if (onDone != null) onDone.run();
            return;
        }
        MediaScannerConnection.scanFile(
                context.getApplicationContext(),
                paths.toArray(new String[0]),
                null,
                new MediaScannerConnection.OnScanCompletedListener() {
                    int remaining = paths.size();
                    @Override
                    public synchronized void onScanCompleted(String path, Uri uri) {
                        remaining--;
                        if (remaining <= 0 && onDone != null) {
                            onDone.run();
                        }
                    }
                }
        );
    }

    private static void collectMediaPaths(File dir, List<String> out, int depth) {
        if (depth > 3 || out.size() > 350) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            String name = f.getName();
            if (name.startsWith(".")) continue;
            if (f.isDirectory()) {
                collectMediaPaths(f, out, depth + 1);
            } else if (isMediaFileName(name)) {
                out.add(f.getAbsolutePath());
            }
        }
    }

    private static boolean isMediaFileName(String name) {
        return isKnownVideoExtension(name) || isKnownAudioExtension(name);
    }

    private static String stripExtension(String name) {
        int dot = name.lastIndexOf('.');
        return (dot > 0) ? name.substring(0, dot) : name;
    }

    private static String deriveFolderPath(String dataPath, String relPath) {
        if (dataPath != null && !dataPath.isEmpty()) {
            File parent = new File(dataPath).getParentFile();
            if (parent != null) return parent.getAbsolutePath();
        }
        if (relPath != null && !relPath.isEmpty()) {
            String trimmed = relPath.endsWith("/") ? relPath.substring(0, relPath.length() - 1) : relPath;
            return "/storage/emulated/0/" + trimmed;
        }
        return "Internal Storage";
    }

    private static String deriveFolderName(String folderPath) {
        if (folderPath == null || folderPath.isEmpty()) return "Internal Storage";
        int idx = folderPath.lastIndexOf('/');
        if (idx >= 0 && idx < folderPath.length() - 1) {
            return folderPath.substring(idx + 1);
        }
        return folderPath;
    }

    public static String formatRelativeTime(long epochSec) {
        if (epochSec <= 0) return "";
        long nowSec = System.currentTimeMillis() / 1000L;
        long diff = Math.max(0L, nowSec - epochSec);
        if (diff < 60) return "Just now";
        if (diff < 3600) return (diff / 60) + "m ago";
        if (diff < 86400) return (diff / 3600) + "h ago";
        long days = diff / 86400;
        if (days == 1) return "Yesterday";
        if (days < 7) return days + "d ago";
        if (days < 30) return (days / 7) + "w ago";
        return (days / 30) + "mo ago";
    }

    public interface DeleteCallback {
        void onComplete(int deletedCount);
    }

    public static void requestDeleteMedia(
            Activity activity,
            List<VideoItem> items,
            int requestCode,
            DeleteCallback onImmediateDone) {
        if (items == null || items.isEmpty()) {
            if (onImmediateDone != null) onImmediateDone.onComplete(0);
            return;
        }
        List<Uri> uris = new ArrayList<>();
        for (VideoItem item : items) {
            if (item != null && item.uriString != null && !item.uriString.isEmpty()) {
                uris.add(item.getUri());
            }
        }
        if (uris.isEmpty()) {
            if (onImmediateDone != null) onImmediateDone.onComplete(0);
            return;
        }
        ContentResolver cr = activity.getContentResolver();
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                PendingIntent pi = MediaStore.createDeleteRequest(cr, uris);
                activity.startIntentSenderForResult(
                        pi.getIntentSender(), requestCode, null, 0, 0, 0);
            } catch (IntentSender.SendIntentException | SecurityException e) {
                if (onImmediateDone != null) onImmediateDone.onComplete(0);
            }
            return;
        }

        int deleted = 0;
        for (VideoItem item : items) {
            try {
                int rows = cr.delete(item.getUri(), null, null);
                if (rows > 0) {
                    deleted++;
                } else if (item.path != null && !item.path.isEmpty()) {
                    File f = new File(item.path);
                    if (f.exists() && f.delete()) deleted++;
                }
            } catch (SecurityException sec) {
                if (Build.VERSION.SDK_INT >= 29 && sec instanceof RecoverableSecurityException) {
                    try {
                        RecoverableSecurityException rse = (RecoverableSecurityException) sec;
                        activity.startIntentSenderForResult(
                                rse.getUserAction().getActionIntent().getIntentSender(),
                                requestCode, null, 0, 0, 0);
                        return;
                    } catch (IntentSender.SendIntentException ignored) {}
                }
            }
        }
        if (deleted > 0) {
            purgeItemsFromPlaylists(activity, items);
        }
        if (onImmediateDone != null) onImmediateDone.onComplete(deleted);
    }

    public static void purgeItemsFromPlaylists(Context ctx, List<VideoItem> items) {
        markLibraryDirty();
        if (items == null || items.isEmpty()) return;
        List<String> uriStrs = new ArrayList<>();
        for (VideoItem v : items) {
            if (v != null && v.uriString != null) uriStrs.add(v.uriString);
        }
        new PlaylistStore(ctx).removeUrisFromAllPlaylists(uriStrs);
    }
}
