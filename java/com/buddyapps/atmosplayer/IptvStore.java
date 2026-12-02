package com.buddyapps.atmosplayer;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Editable, updatable, deletable IPTV playlist store pre-seeded with GitHub's
 * iptv-org Indian channels M3U and per-channel Favourites pinned on top.
 */
public class IptvStore {
    public static final String DEFAULT_INDIA_M3U_URL = "https://iptv-org.github.io/iptv/countries/in.m3u";
    private static final String PREFS = "iplay_iptv_store";
    private static final String KEY_SEEDED = "iptv_seeded_v1";
    private static final String KEY_URLS = "iptv_source_urls";
    private static final String KEY_FAVS = "iptv_fav_urls";
    private static final String KEY_LAST_UPDATED_MS = "iptv_last_updated_ms";
    private static final String CACHE_FILE = "iptv_channels_cache.json";

    public static final class Channel {
        public String name;
        public String url;
        public String group;
        public String logo;
        public boolean isFavourite;
    }

    private final Context appCtx;
    private final SharedPreferences prefs;

    public IptvStore(Context ctx) {
        this.appCtx = ctx.getApplicationContext();
        this.prefs = appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        ensureInitialSeed();
    }

    private void ensureInitialSeed() {
        if (prefs.getBoolean(KEY_SEEDED, false)) return;
        List<String> defUrls = new ArrayList<>();
        defUrls.add(DEFAULT_INDIA_M3U_URL);
        saveSourceUrls(defUrls);
        // Immediate offline starter channels from GitHub iptv-org/iptv India playlist;
        // syncing from URL fetches the full ~800+ channel lineup.
        saveChannelCache(parseM3uText(STARTER_INDIA_M3U));
        prefs.edit().putBoolean(KEY_SEEDED, true).apply();
    }

    public List<String> getSourceUrls() {
        List<String> out = new ArrayList<>();
        String raw = prefs.getString(KEY_URLS, "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                String u = arr.optString(i, "").trim();
                if (!u.isEmpty()) out.add(u);
            }
        } catch (Throwable ignored) {}
        return out;
    }

    public String getPrimaryUrl() {
        List<String> urls = getSourceUrls();
        return urls.isEmpty() ? "" : urls.get(0);
    }

    public void saveSourceUrls(List<String> urls) {
        JSONArray arr = new JSONArray();
        LinkedHashSet<String> clean = new LinkedHashSet<>();
        if (urls != null) {
            for (String u : urls) {
                if (u != null && !u.trim().isEmpty()) clean.add(u.trim());
            }
        }
        for (String u : clean) arr.put(u);
        prefs.edit().putString(KEY_URLS, arr.toString()).putBoolean(KEY_SEEDED, true).apply();
    }

    public void setSingleSourceUrl(String url) {
        List<String> list = new ArrayList<>();
        if (url != null && !url.trim().isEmpty()) {
            String[] lines = url.split("[\\r\\n]+");
            for (String ln : lines) {
                String t = ln.trim();
                if (!t.isEmpty()) list.add(t);
            }
        }
        saveSourceUrls(list);
    }

    public void addSourceUrl(String url) {
        if (url == null || url.trim().isEmpty()) return;
        List<String> list = getSourceUrls();
        String trimmed = url.trim();
        if (!list.contains(trimmed)) list.add(trimmed);
        saveSourceUrls(list);
    }

    public void deleteAllSourcesAndChannels() {
        prefs.edit()
                .putString(KEY_URLS, "[]")
                .putLong(KEY_LAST_UPDATED_MS, 0L)
                .putBoolean(KEY_SEEDED, true)
                .apply();
        File f = new File(appCtx.getFilesDir(), CACHE_FILE);
        if (f.exists()) f.delete();
    }

    public void restoreDefaultIndiaSource() {
        List<String> defUrls = new ArrayList<>();
        defUrls.add(DEFAULT_INDIA_M3U_URL);
        saveSourceUrls(defUrls);
        if (loadAllRawChannels().isEmpty()) {
            saveChannelCache(parseM3uText(STARTER_INDIA_M3U));
        }
    }

    public long getLastUpdatedMs() {
        return prefs.getLong(KEY_LAST_UPDATED_MS, 0L);
    }

    public Set<String> getFavouriteUrls() {
        return new HashSet<>(prefs.getStringSet(KEY_FAVS, Collections.<String>emptySet()));
    }

    public boolean isFavourite(String url) {
        if (url == null || url.isEmpty()) return false;
        return getFavouriteUrls().contains(url);
    }

    public boolean toggleFavourite(String url) {
        if (url == null || url.isEmpty()) return false;
        Set<String> set = getFavouriteUrls();
        boolean added;
        if (set.contains(url)) {
            set.remove(url);
            added = false;
        } else {
            set.add(url);
            added = true;
        }
        prefs.edit().putStringSet(KEY_FAVS, set).apply();
        return added;
    }

    public void deleteChannel(String url) {
        if (url == null || url.isEmpty()) return;
        List<Channel> all = loadAllRawChannels();
        List<Channel> keep = new ArrayList<>();
        for (Channel c : all) {
            if (!url.equals(c.url)) keep.add(c);
        }
        saveChannelCache(keep);
        Set<String> favs = getFavouriteUrls();
        if (favs.remove(url)) {
            prefs.edit().putStringSet(KEY_FAVS, favs).apply();
        }
    }

    public int getTotalChannelCount() {
        return loadAllRawChannels().size();
    }

    public List<String> getCategories() {
        LinkedHashSet<String> cats = new LinkedHashSet<>();
        for (Channel c : loadAllRawChannels()) {
            if (c.group != null && !c.group.trim().isEmpty()) {
                cats.add(c.group.trim());
            }
        }
        List<String> sorted = new ArrayList<>(cats);
        Collections.sort(sorted, String.CASE_INSENSITIVE_ORDER);
        return sorted;
    }

    /** Returns channels matching filter/search with Favourite channels strictly pinned at TOP. */
    public List<Channel> getChannelsOrdered(String categoryFilter, String searchQuery, boolean favOnly) {
        Set<String> favs = getFavouriteUrls();
        String q = searchQuery != null ? searchQuery.trim().toLowerCase(Locale.US) : "";
        String cat = categoryFilter != null ? categoryFilter.trim() : "";

        List<Channel> favList = new ArrayList<>();
        List<Channel> restList = new ArrayList<>();
        for (Channel c : loadAllRawChannels()) {
            c.isFavourite = favs.contains(c.url);
            if (favOnly && !c.isFavourite) continue;
            if (!cat.isEmpty() && !"All".equalsIgnoreCase(cat)) {
                String cg = c.group != null ? c.group : "";
                if (!cg.equalsIgnoreCase(cat)) continue;
            }
            if (!q.isEmpty()) {
                String n = c.name != null ? c.name.toLowerCase(Locale.US) : "";
                String g = c.group != null ? c.group.toLowerCase(Locale.US) : "";
                if (!n.contains(q) && !g.contains(q)) continue;
            }
            if (c.isFavourite) favList.add(c);
            else restList.add(c);
        }

        Comparator<Channel> byName = new Comparator<Channel>() {
            @Override public int compare(Channel a, Channel b) {
                return (a.name != null ? a.name : "").compareToIgnoreCase(b.name != null ? b.name : "");
            }
        };
        Collections.sort(favList, byName);
        Collections.sort(restList, byName);

        List<Channel> combined = new ArrayList<>(favList.size() + restList.size());
        combined.addAll(favList);
        combined.addAll(restList);
        return combined;
    }

    /** Downloads & merges channels from all configured M3U URLs cleanly on a worker thread. */
    public SyncResult updateFromConfiguredUrlsSync() {
        List<String> urls = getSourceUrls();
        if (urls.isEmpty()) {
            return new SyncResult(false, 0, "No IPTV URL configured. Add or restore a URL in Settings.");
        }
        List<Channel> merged = new ArrayList<>();
        LinkedHashSet<String> seenUrls = new LinkedHashSet<>();
        int okFeeds = 0;
        String lastErr = "";
        for (String srcUrl : urls) {
            try {
                String body = fetchUrlFollowingRedirects(srcUrl, 5);
                if (body != null && !body.isEmpty()) {
                    List<Channel> parsed = parseM3uText(body);
                    for (Channel ch : parsed) {
                        if (ch.url != null && !seenUrls.contains(ch.url)) {
                            seenUrls.add(ch.url);
                            merged.add(ch);
                        }
                    }
                    if (!parsed.isEmpty()) okFeeds++;
                }
            } catch (Throwable t) {
                lastErr = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
            }
        }
        if (okFeeds > 0 && !merged.isEmpty()) {
            saveChannelCache(merged);
            prefs.edit().putLong(KEY_LAST_UPDATED_MS, System.currentTimeMillis()).apply();
            return new SyncResult(true, merged.size(), "Loaded " + merged.size() + " channels");
        }
        return new SyncResult(false, getTotalChannelCount(),
                lastErr.isEmpty() ? "Could not fetch channels from URL" : lastErr);
    }

    public static final class SyncResult {
        public final boolean success;
        public final int count;
        public final String message;
        SyncResult(boolean s, int c, String m) {
            this.success = s;
            this.count = c;
            this.message = m;
        }
    }

    private String fetchUrlFollowingRedirects(String urlStr, int maxRedirects) throws Exception {
        String current = urlStr;
        for (int i = 0; i < maxRedirects; i++) {
            HttpURLConnection conn = (HttpURLConnection) new URL(current).openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(12_000);
            conn.setReadTimeout(18_000);
            conn.setRequestProperty("User-Agent", "iPlay-Android-IPTV/8.1");
            int code = conn.getResponseCode();
            if (code == HttpURLConnection.HTTP_MOVED_TEMP
                    || code == HttpURLConnection.HTTP_MOVED_PERM
                    || code == 307 || code == 308) {
                String loc = conn.getHeaderField("Location");
                conn.disconnect();
                if (loc == null || loc.isEmpty()) break;
                current = new URL(new URL(current), loc).toString();
                continue;
            }
            if (code < 200 || code >= 300) {
                conn.disconnect();
                throw new IllegalStateException("HTTP " + code);
            }
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"))) {
                String line;
                while ((line = br.readLine()) != null) {
                    sb.append(line).append('\n');
                }
            } finally {
                conn.disconnect();
            }
            return sb.toString();
        }
        throw new IllegalStateException("Too many redirects");
    }

    private static final Pattern GROUP_PAT = Pattern.compile("group-title=\"([^\"]*)\"");
    private static final Pattern LOGO_PAT = Pattern.compile("tvg-logo=\"([^\"]*)\"");

    public static List<Channel> parseM3uText(String text) {
        List<Channel> out = new ArrayList<>();
        if (text == null || text.isEmpty()) return out;
        String[] lines = text.split("[\\r\\n]+");
        String curName = null;
        String curGroup = "General";
        String curLogo = "";
        for (String raw : lines) {
            String ln = raw.trim();
            if (ln.isEmpty()) continue;
            if (ln.startsWith("#EXTINF")) {
                curGroup = "General";
                curLogo = "";
                Matcher gm = GROUP_PAT.matcher(ln);
                if (gm.find() && gm.group(1) != null && !gm.group(1).trim().isEmpty()) {
                    String g = gm.group(1).trim();
                    int semi = g.indexOf(';');
                    curGroup = (semi > 0 ? g.substring(0, semi) : g).trim();
                }
                Matcher lm = LOGO_PAT.matcher(ln);
                if (lm.find() && lm.group(1) != null) {
                    curLogo = lm.group(1).trim();
                }
                int comma = ln.lastIndexOf(',');
                curName = (comma >= 0 && comma + 1 < ln.length())
                        ? ln.substring(comma + 1).trim() : "Live Channel";
            } else if (!ln.startsWith("#")) {
                if (ln.contains("://")) {
                    Channel ch = new Channel();
                    ch.name = (curName != null && !curName.isEmpty()) ? curName : "Live Channel";
                    ch.group = curGroup;
                    ch.logo = curLogo;
                    ch.url = ln;
                    out.add(ch);
                }
                curName = null;
            }
        }
        return out;
    }

    private List<Channel> loadAllRawChannels() {
        List<Channel> out = new ArrayList<>();
        File f = new File(appCtx.getFilesDir(), CACHE_FILE);
        if (!f.exists()) return out;
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new FileReader(f))) {
            String ln;
            while ((ln = br.readLine()) != null) sb.append(ln);
            JSONArray arr = new JSONArray(sb.toString());
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String url = o.optString("url", "");
                if (url.isEmpty()) continue;
                Channel ch = new Channel();
                ch.name = o.optString("name", "Live Channel");
                ch.url = url;
                ch.group = o.optString("group", "General");
                ch.logo = o.optString("logo", "");
                out.add(ch);
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private void saveChannelCache(List<Channel> channels) {
        try {
            JSONArray arr = new JSONArray();
            if (channels != null) {
                for (Channel ch : channels) {
                    if (ch == null || ch.url == null || ch.url.isEmpty()) continue;
                    JSONObject o = new JSONObject();
                    o.put("name", ch.name != null ? ch.name : "Live Channel");
                    o.put("url", ch.url);
                    o.put("group", ch.group != null ? ch.group : "General");
                    o.put("logo", ch.logo != null ? ch.logo : "");
                    arr.put(o);
                }
            }
            File f = new File(appCtx.getFilesDir(), CACHE_FILE);
            try (FileWriter fw = new FileWriter(f, false)) {
                fw.write(arr.toString());
            }
        } catch (Throwable ignored) {}
    }

    // Starter Indian live TV snapshot sourced from github.com/iptv-org/iptv (countries/in.m3u)
    private static final String STARTER_INDIA_M3U = "#EXTM3U\n"
            + "#EXTINF:-1 group-title=\"News\",Aaj Tak HD\n"
            + "https://feeds.intoday.in/aajtak/api/aajtakhd/master.m3u8\n"
            + "#EXTINF:-1 group-title=\"News\",Aaj Tak\n"
            + "https://d1rc86nwwc9fag.cloudfront.net/vglive-sk-791258/master.m3u8\n"
            + "#EXTINF:-1 group-title=\"Music\",9XM (1080p)\n"
            + "https://wiselp.wiseplayout.com/9XM/master.m3u8\n"
            + "#EXTINF:-1 group-title=\"Music\",9X Jalwa (1080p)\n"
            + "https://wiselp.wiseplayout.com/9X_Jalwa/master.m3u8\n"
            + "#EXTINF:-1 group-title=\"Music\",9X Tashan (1080p)\n"
            + "https://amg01281-9xmediapvtltd-9xtashan-samsungin-xz1sd.amagi.tv/playlist/amg01281-9xmediapvtltd-9xtashan-samsungin/playlist.m3u8\n"
            + "#EXTINF:-1 group-title=\"Music\",9X Jhakaas (1080p)\n"
            + "https://amg01281-9xmediapvtltd-9xjhakaas-samsungin-ci2cs.amagi.tv/playlist/amg01281-9xmediapvtltd-9xjhakaas-samsungin/playlist.m3u8\n"
            + "#EXTINF:-1 group-title=\"Music\",7X Music (1080p)\n"
            + "https://7xshreeshyam.akamaized.net/7XPunjabi/index.m3u8\n"
            + "#EXTINF:-1 group-title=\"Music\",7S Music\n"
            + "https://cdn.pishow.tv/ott/live/1257/master.m3u8\n"
            + "#EXTINF:-1 group-title=\"News\",4TV News\n"
            + "https://cdn.pishow.tv/ott/live/1007/master.m3u8\n"
            + "#EXTINF:-1 group-title=\"News\",10 TV (720p)\n"
            + "https://mumbai-edge.smartplaytv.in/10TV/index.m3u8\n"
            + "#EXTINF:-1 group-title=\"News\",24 News\n"
            + "https://mumt07.tangotv.in/zHjX9OFlTWENTYFOURNEWS/index.m3u8\n"
            + "#EXTINF:-1 group-title=\"News\",9 Plus News (1080p)\n"
            + "https://stream.ottlive.co.in/9plusnews/index.m3u8\n"
            + "#EXTINF:-1 group-title=\"News\",Aaj Ki Khabar (1080p)\n"
            + "https://stream.ottlive.co.in/aajkikhabar/index.m3u8\n"
            + "#EXTINF:-1 group-title=\"Entertainment\",Aakaash Aath\n"
            + "https://cdn.pishow.tv/ott/live/969/master.m3u8\n"
            + "#EXTINF:-1 group-title=\"Religious\",Aastha HD (720p)\n"
            + "https://aasthaott.akamaized.net/110923/smil:aasthatv.smil/index.m3u8\n"
            + "#EXTINF:-1 group-title=\"Religious\",Aastha Bhajan (720p)\n"
            + "https://d2lk5u59tns74c.cloudfront.net/out/v1/218f9e64bdce42369500e93cff50572f/index.m3u8\n";
}
