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
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Editable, updatable, deletable IPTV playlist store pre-seeded with GitHub's
 * iptv-org Indian channels M3U, HTTP User-Agent/Referrer extraction, Category grouping,
 * Live-Stream verification, and per-channel Favourites pinned on top.
 */
public class IptvStore {
    public static final String DEFAULT_HINDI_M3U_URL = "https://iptv-org.github.io/iptv/languages/hin.m3u";
    public static final String DEFAULT_BHOJPURI_M3U_URL = "https://iptv-org.github.io/iptv/languages/bho.m3u";
    public static final String DEFAULT_INDIA_M3U_URL = DEFAULT_HINDI_M3U_URL;
    public static final String DEFAULT_STREAM_UA =
            "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36";

    public static final String PRISM_API_MARKER = "prism-tv://iptv-org/hindi+bhojpuri";
    private static final String PREFS = "iplay_iptv_store";
    private static final String KEY_SEEDED = "iptv_seeded_hin_bho_v4";
    private static final String KEY_URLS = "iptv_source_urls";
    private static final String KEY_FAVS = "iptv_fav_urls";
    private static final String KEY_LAST_UPDATED_MS = "iptv_last_updated_ms";
    private static final String KEY_WORKING_ONLY = "iptv_working_only";
    private static final String CACHE_FILE = "iptv_channels_cache.json";

    private static final List<String> CATEGORY_ORDER = Arrays.asList(
            "News", "Entertainment", "Music", "Movies", "Sports",
            "Kids", "Religious", "Business", "Lifestyle", "Education",
            "Documentary", "Comedy", "Culture", "General"
    );

    public static final class Channel {
        public String name;
        public String url;
        public String group;
        public String logo;
        public String userAgent;
        public String referrer;
        public int verifiedLive = -1; // -1=unchecked, 1=working, 0=dead/blocked
        public boolean isFavourite;
    }

    public static final class CategorySummary {
        public final String name;
        public final int count;
        public final int workingCount;
        CategorySummary(String n, int c, int w) {
            this.name = n;
            this.count = c;
            this.workingCount = w;
        }
    }

    private final Context appCtx;
    private final SharedPreferences prefs;
    private static List<Channel> memoryCache = null;
    private static final Object CACHE_LOCK = new Object();

    public IptvStore(Context ctx) {
        this.appCtx = ctx.getApplicationContext();
        this.prefs = appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        ensureInitialSeed();
    }

    private void ensureInitialSeed() {
        if (prefs.getBoolean(KEY_SEEDED, false)) return;
        List<String> existing = getSourceUrls();
        // Upgrade untouched default URL list cleanly to Prism-TV Hindi + Bhojpuri API & M3U feeds
        boolean wasOldDefault = existing.isEmpty()
                || (existing.size() == 1 && "https://iptv-org.github.io/iptv/countries/in.m3u".equals(existing.get(0)))
                || (existing.contains(DEFAULT_HINDI_M3U_URL) && existing.contains(DEFAULT_BHOJPURI_M3U_URL));
        if (wasOldDefault) {
            restoreDefaultIndiaSource();
        } else {
            // Backfill starter channel logos on existing cache without losing custom channels
            List<Channel> cur = loadAllRawChannels();
            HashMap<String, String> logoMap = new HashMap<>();
            for (Channel st : parseM3uText(STARTER_INDIA_M3U, true)) {
                if (st.logo != null && !st.logo.isEmpty()) {
                    logoMap.put(st.url, st.logo);
                    logoMap.put(PrismCatalogSync.normName(st.name), st.logo);
                }
            }
            boolean changed = false;
            for (Channel c : cur) {
                if (c.logo == null || c.logo.isEmpty()) {
                    String found = logoMap.get(c.url);
                    if (found == null) found = logoMap.get(PrismCatalogSync.normName(c.name));
                    if (found != null) {
                        c.logo = found;
                        changed = true;
                    }
                }
            }
            if (changed) saveChannelCache(cur);
        }
        if (!prefs.contains(KEY_WORKING_ONLY)) {
            prefs.edit().putBoolean(KEY_WORKING_ONLY, true).apply();
        }
        prefs.edit().putBoolean(KEY_SEEDED, true).apply();
    }

    public boolean isWorkingOnlyFilter() {
        return prefs.getBoolean(KEY_WORKING_ONLY, true);
    }

    public void setWorkingOnlyFilter(boolean on) {
        prefs.edit().putBoolean(KEY_WORKING_ONLY, on).apply();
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

    public void deleteAllSourcesAndChannels() {
        prefs.edit()
                .putString(KEY_URLS, "[]")
                .putLong(KEY_LAST_UPDATED_MS, 0L)
                .putBoolean(KEY_SEEDED, true)
                .apply();
        synchronized (CACHE_LOCK) {
            memoryCache = new ArrayList<>();
        }
        File f = new File(appCtx.getFilesDir(), CACHE_FILE);
        if (f.exists()) f.delete();
    }

    public void restoreDefaultIndiaSource() {
        List<String> defUrls = new ArrayList<>();
        defUrls.add(PRISM_API_MARKER);
        defUrls.add(DEFAULT_HINDI_M3U_URL);
        defUrls.add(DEFAULT_BHOJPURI_M3U_URL);
        saveSourceUrls(defUrls);
        saveChannelCache(parseM3uText(STARTER_INDIA_M3U, true));
        prefs.edit().putLong(KEY_LAST_UPDATED_MS, 0L).apply();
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

    public void markChannelResult(String url, boolean worked) {
        if (url == null || url.isEmpty()) return;
        List<Channel> all = loadAllRawChannels();
        boolean changed = false;
        int nextState = worked ? 1 : 0;
        for (Channel c : all) {
            if (url.equals(c.url) && c.verifiedLive != nextState) {
                c.verifiedLive = nextState;
                changed = true;
            }
        }
        if (changed) saveChannelCache(all);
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

    public List<CategorySummary> getCategorySummaries() {
        boolean workingOnly = isWorkingOnlyFilter();
        LinkedHashMap<String, int[]> counts = new LinkedHashMap<>();
        for (String ordered : CATEGORY_ORDER) {
            counts.put(ordered, new int[]{0, 0});
        }
        for (Channel c : loadAllRawChannels()) {
            if (workingOnly && c.verifiedLive == 0) continue;
            String g = normalizeGroup(c.group);
            int[] pair = counts.get(g);
            if (pair == null) {
                pair = new int[]{0, 0};
                counts.put(g, pair);
            }
            pair[0]++;
            if (c.verifiedLive == 1) pair[1]++;
        }
        List<CategorySummary> out = new ArrayList<>();
        for (Map.Entry<String, int[]> e : counts.entrySet()) {
            if (e.getValue()[0] > 0) {
                out.add(new CategorySummary(e.getKey(), e.getValue()[0], e.getValue()[1]));
            }
        }
        return out;
    }

    public List<String> getCategories() {
        List<String> out = new ArrayList<>();
        for (CategorySummary cs : getCategorySummaries()) out.add(cs.name);
        return out;
    }

    /** Returns channels matching filter/search with Favourite channels strictly pinned at TOP. */
    public List<Channel> getChannelsOrdered(String categoryFilter, String searchQuery, boolean favOnly) {
        Set<String> favs = getFavouriteUrls();
        boolean workingOnly = isWorkingOnlyFilter();
        String q = searchQuery != null ? searchQuery.trim().toLowerCase(Locale.US) : "";
        String cat = categoryFilter != null ? categoryFilter.trim() : "";

        List<Channel> favList = new ArrayList<>();
        List<Channel> restList = new ArrayList<>();
        for (Channel c : loadAllRawChannels()) {
            c.isFavourite = favs.contains(c.url);
            if (favOnly && !c.isFavourite) continue;
            if (workingOnly && c.verifiedLive == 0) continue;
            String normGroup = normalizeGroup(c.group);
            if (!cat.isEmpty() && !"All".equalsIgnoreCase(cat)) {
                if (!normGroup.equalsIgnoreCase(cat)) continue;
            }
            if (!q.isEmpty()) {
                String n = c.name != null ? c.name.toLowerCase(Locale.US) : "";
                String g = normGroup.toLowerCase(Locale.US);
                if (!n.contains(q) && !g.contains(q)) continue;
            }
            c.group = normGroup;
            if (c.isFavourite) favList.add(c);
            else restList.add(c);
        }

        Comparator<Channel> smartCmp = new Comparator<Channel>() {
            @Override public int compare(Channel a, Channel b) {
                // Working/verified live channels appear before dead/unchecked channels
                int ra = (a.verifiedLive == 1) ? 0 : (a.verifiedLive == -1 ? 1 : 2);
                int rb = (b.verifiedLive == 1) ? 0 : (b.verifiedLive == -1 ? 1 : 2);
                if (ra != rb) return Integer.compare(ra, rb);
                return (a.name != null ? a.name : "").compareToIgnoreCase(b.name != null ? b.name : "");
            }
        };
        Collections.sort(favList, smartCmp);
        Collections.sort(restList, smartCmp);

        List<Channel> combined = new ArrayList<>(favList.size() + restList.size());
        combined.addAll(favList);
        combined.addAll(restList);
        return combined;
    }

    /** Downloads & merges channels from all configured M3U URLs, preserving verified flags. */
    public SyncResult updateFromConfiguredUrlsSync() {
        List<String> urls = getSourceUrls();
        if (urls.isEmpty()) {
            return new SyncResult(false, 0, "No IPTV URL configured. Add or restore a URL in Settings.");
        }
        HashMap<String, Integer> oldVerified = new HashMap<>();
        for (Channel old : loadAllRawChannels()) {
            if (old.verifiedLive >= 0) oldVerified.put(old.url, old.verifiedLive);
        }
        // Seed known-working starter channel states
        for (Channel st : parseM3uText(STARTER_INDIA_M3U, true)) {
            if (!oldVerified.containsKey(st.url)) oldVerified.put(st.url, 1);
        }

        List<Channel> merged = new ArrayList<>();
        LinkedHashSet<String> seenUrls = new LinkedHashSet<>();
        HashMap<String, String> prismLogos = new HashMap<>();
        int okFeeds = 0;
        String lastErr = "";

        // 1. Seed starter logo lookup
        for (Channel st : parseM3uText(STARTER_INDIA_M3U, true)) {
            if (st.logo != null && !st.logo.isEmpty()) {
                prismLogos.put(PrismCatalogSync.normName(st.name), st.logo);
            }
        }

        // 2. Sync Prism-TV iptv-org API database (Hindi + Bhojpuri + India channels + PNG Logos)
        boolean usePrismApi = urls.contains(PRISM_API_MARKER)
                || urls.contains(DEFAULT_HINDI_M3U_URL)
                || urls.contains(DEFAULT_BHOJPURI_M3U_URL);
        if (usePrismApi) {
            try {
                PrismCatalogSync.CatalogResult prismRes = PrismCatalogSync.fetchHindiBhojpuriCatalogSync();
                if (prismRes != null) {
                    prismLogos.putAll(prismRes.logoByNormalizedName);
                    for (Channel ch : prismRes.channels) {
                        if (ch.url != null && seenUrls.add(ch.url)) {
                            Integer prev = oldVerified.get(ch.url);
                            if (prev != null) ch.verifiedLive = prev;
                            merged.add(ch);
                        }
                    }
                    if (!prismRes.channels.isEmpty()) okFeeds++;
                }
            } catch (Throwable t) {
                lastErr = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
            }
        }

        // 3. Also parse every configured / user-added M3U URL
        for (String srcUrl : urls) {
            if (PRISM_API_MARKER.equals(srcUrl)) continue;
            try {
                String body = fetchUrlFollowingRedirects(srcUrl, 5);
                if (body != null && !body.isEmpty()) {
                    List<Channel> parsed = parseM3uText(body, false);
                    for (Channel ch : parsed) {
                        if (ch.url != null && !seenUrls.contains(ch.url)) {
                            seenUrls.add(ch.url);
                            Integer prev = oldVerified.get(ch.url);
                            if (prev != null) ch.verifiedLive = prev;
                            else if (ch.name != null && ch.name.toLowerCase(Locale.US).contains("geo-blocked")) {
                                ch.verifiedLive = 0;
                            }
                            if ((ch.logo == null || ch.logo.isEmpty()) && ch.name != null) {
                                String fallbackLogo = prismLogos.get(PrismCatalogSync.normName(ch.name));
                                if (fallbackLogo != null) ch.logo = fallbackLogo;
                            }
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
            // Merge curated Hindi/Bhojpuri/Sports starter streams with official PNG logos
            for (Channel st : parseM3uText(STARTER_INDIA_M3U, true)) {
                if (!seenUrls.contains(st.url)) {
                    seenUrls.add(st.url);
                    merged.add(st);
                }
            }
            // Backfill logos across all merged channels
            for (Channel ch : merged) {
                if ((ch.logo == null || ch.logo.isEmpty()) && ch.name != null) {
                    String lg = prismLogos.get(PrismCatalogSync.normName(ch.name));
                    if (lg != null) ch.logo = lg;
                }
            }
            // Fast 24-thread probe so broken streams are flagged offline immediately during Update
            ExecutorService pool = Executors.newFixedThreadPool(24);
            List<Callable<Boolean>> tasks = new ArrayList<>();
            int aliveCount = 0;
            for (final Channel ch : merged) {
                tasks.add(new Callable<Boolean>() {
                    @Override public Boolean call() {
                        if (ch.name != null && ch.name.toLowerCase(Locale.US).contains("geo-blocked")) {
                            ch.verifiedLive = 0;
                            return false;
                        }
                        boolean ok = probeStreamAlive(ch);
                        ch.verifiedLive = ok ? 1 : 0;
                        return ok;
                    }
                });
            }
            try {
                for (Future<Boolean> fut : pool.invokeAll(tasks)) {
                    if (Boolean.TRUE.equals(fut.get())) aliveCount++;
                }
            } catch (Throwable ignored) {
            } finally {
                pool.shutdownNow();
            }
            saveChannelCache(merged);
            prefs.edit().putLong(KEY_LAST_UPDATED_MS, System.currentTimeMillis()).apply();
            return new SyncResult(true, aliveCount > 0 ? aliveCount : merged.size(),
                    "Updated: " + aliveCount + " working live Hindi/Bhojpuri channels");
        }
        return new SyncResult(false, getTotalChannelCount(),
                lastErr.isEmpty() ? "Could not fetch channels from URL" : lastErr);
    }

    /** Multi-threaded live stream probe: checks which channels actually respond HTTP 200. */
    public SyncResult verifyLiveChannelsSync(String categoryFilter) {
        List<Channel> all = loadAllRawChannels();
        if (all.isEmpty()) return new SyncResult(false, 0, "No IPTV channels to verify");
        final List<Channel> targets = new ArrayList<>();
        for (Channel c : all) {
            if (categoryFilter == null || categoryFilter.isEmpty()
                    || "All".equalsIgnoreCase(categoryFilter)
                    || normalizeGroup(c.group).equalsIgnoreCase(categoryFilter)) {
                targets.add(c);
            }
        }
        ExecutorService pool = Executors.newFixedThreadPool(14);
        List<Callable<Boolean>> tasks = new ArrayList<>();
        for (final Channel ch : targets) {
            tasks.add(new Callable<Boolean>() {
                @Override public Boolean call() {
                    boolean ok = probeStreamAlive(ch);
                    ch.verifiedLive = ok ? 1 : 0;
                    return ok;
                }
            });
        }
        int working = 0;
        try {
            List<Future<Boolean>> futures = pool.invokeAll(tasks);
            for (Future<Boolean> f : futures) {
                if (Boolean.TRUE.equals(f.get())) working++;
            }
        } catch (Throwable ignored) {
        } finally {
            pool.shutdownNow();
        }
        saveChannelCache(all);
        return new SyncResult(true, working,
                "Verified: " + working + " working live out of " + targets.size());
    }

    private boolean probeStreamAlive(Channel ch) {
        if (ch == null || ch.url == null) return false;
        String current = ch.url;
        String ua = (ch.userAgent != null && !ch.userAgent.isEmpty()) ? ch.userAgent : DEFAULT_STREAM_UA;
        for (int hop = 0; hop < 3; hop++) {
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(current).openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(3500);
                conn.setReadTimeout(4000);
                conn.setRequestProperty("User-Agent", ua);
                if (ch.referrer != null && !ch.referrer.isEmpty()) {
                    conn.setRequestProperty("Referer", ch.referrer);
                }
                int code = conn.getResponseCode();
                if (code == 301 || code == 302 || code == 307 || code == 308) {
                    String loc = conn.getHeaderField("Location");
                    conn.disconnect();
                    if (loc == null || loc.isEmpty()) return false;
                    current = new URL(new URL(current), loc).toString();
                    continue;
                }
                if (code >= 200 && code < 300) {
                    byte[] buf = new byte[128];
                    int read = conn.getInputStream().read(buf);
                    conn.disconnect();
                    return read > 0;
                }
                return false;
            } catch (Throwable ignored) {
                return false;
            } finally {
                if (conn != null) {
                    try { conn.disconnect(); } catch (Throwable ignored) {}
                }
            }
        }
        return false;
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
            conn.setRequestProperty("User-Agent", DEFAULT_STREAM_UA);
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
    private static final Pattern UA_PAT = Pattern.compile("http-user-agent=\"([^\"]*)\"");
    private static final Pattern REF_PAT = Pattern.compile("http-referrer=\"([^\"]*)\"");

    private static String normalizeGroup(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "General";
        String first = raw.split(";")[0].trim();
        if (first.isEmpty() || "Undefined".equalsIgnoreCase(first)) return "General";
        if ("Animation".equalsIgnoreCase(first) || first.toLowerCase(Locale.US).contains("kids")) {
            return "Kids";
        }
        return first;
    }

    public static List<Channel> parseM3uText(String text, boolean markVerified) {
        List<Channel> out = new ArrayList<>();
        if (text == null || text.isEmpty()) return out;
        String[] lines = text.split("[\\r\\n]+");
        String curName = null;
        String curGroup = "General";
        String curLogo = "";
        String curUa = "";
        String curRef = "";
        for (String raw : lines) {
            String ln = raw.trim();
            if (ln.isEmpty()) continue;
            if (ln.startsWith("#EXTINF")) {
                curGroup = "General";
                curLogo = "";
                curUa = "";
                curRef = "";
                Matcher gm = GROUP_PAT.matcher(ln);
                if (gm.find() && gm.group(1) != null) curGroup = normalizeGroup(gm.group(1));
                Matcher lm = LOGO_PAT.matcher(ln);
                if (lm.find() && lm.group(1) != null) curLogo = lm.group(1).trim();
                Matcher uam = UA_PAT.matcher(ln);
                if (uam.find() && uam.group(1) != null) curUa = uam.group(1).trim();
                Matcher rfm = REF_PAT.matcher(ln);
                if (rfm.find() && rfm.group(1) != null) curRef = rfm.group(1).trim();
                int comma = ln.lastIndexOf(',');
                curName = (comma >= 0 && comma + 1 < ln.length())
                        ? ln.substring(comma + 1).trim() : "Live Channel";
            } else if (ln.startsWith("#EXTVLCOPT:http-user-agent=")) {
                curUa = ln.substring("#EXTVLCOPT:http-user-agent=".length()).trim();
            } else if (ln.startsWith("#EXTVLCOPT:http-referrer=")) {
                curRef = ln.substring("#EXTVLCOPT:http-referrer=".length()).trim();
            } else if (!ln.startsWith("#")) {
                if (ln.contains("://")) {
                    Channel ch = new Channel();
                    ch.name = (curName != null && !curName.isEmpty()) ? curName : "Live Channel";
                    ch.group = curGroup;
                    ch.logo = curLogo;
                    ch.userAgent = curUa;
                    ch.referrer = curRef;
                    ch.verifiedLive = markVerified ? 1 : -1;
                    ch.url = ln;
                    out.add(ch);
                }
                curName = null;
            }
        }
        return out;
    }

    private List<Channel> loadAllRawChannels() {
        synchronized (CACHE_LOCK) {
            if (memoryCache != null) {
                List<Channel> copy = new ArrayList<>(memoryCache.size());
                for (Channel src : memoryCache) {
                    Channel c = new Channel();
                    c.name = src.name;
                    c.url = src.url;
                    c.group = src.group;
                    c.logo = src.logo;
                    c.userAgent = src.userAgent;
                    c.referrer = src.referrer;
                    c.verifiedLive = src.verifiedLive;
                    c.isFavourite = src.isFavourite;
                    copy.add(c);
                }
                return copy;
            }
        }
        List<Channel> out = new ArrayList<>();
        File f = new File(appCtx.getFilesDir(), CACHE_FILE);
        if (!f.exists()) {
            synchronized (CACHE_LOCK) { memoryCache = new ArrayList<>(); }
            return out;
        }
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
                ch.group = normalizeGroup(o.optString("group", "General"));
                ch.logo = o.optString("logo", "");
                ch.userAgent = o.optString("ua", "");
                ch.referrer = o.optString("ref", "");
                ch.verifiedLive = o.optInt("ver", -1);
                out.add(ch);
            }
        } catch (Throwable ignored) {}
        synchronized (CACHE_LOCK) {
            memoryCache = new ArrayList<>(out);
        }
        return loadAllRawChannels();
    }

    private void saveChannelCache(List<Channel> channels) {
        List<Channel> snapshot = new ArrayList<>();
        if (channels != null) {
            for (Channel src : channels) {
                if (src == null || src.url == null || src.url.isEmpty()) continue;
                Channel c = new Channel();
                c.name = src.name != null ? src.name : "Live Channel";
                c.url = src.url;
                c.group = normalizeGroup(src.group);
                c.logo = src.logo != null ? src.logo : "";
                c.userAgent = src.userAgent != null ? src.userAgent : "";
                c.referrer = src.referrer != null ? src.referrer : "";
                c.verifiedLive = src.verifiedLive;
                snapshot.add(c);
            }
        }
        synchronized (CACHE_LOCK) {
            memoryCache = snapshot;
        }
        try {
            JSONArray arr = new JSONArray();
            for (Channel ch : snapshot) {
                JSONObject o = new JSONObject();
                o.put("name", ch.name);
                o.put("url", ch.url);
                o.put("group", ch.group);
                o.put("logo", ch.logo);
                if (!ch.userAgent.isEmpty()) o.put("ua", ch.userAgent);
                if (!ch.referrer.isEmpty()) o.put("ref", ch.referrer);
                if (ch.verifiedLive >= 0) o.put("ver", ch.verifiedLive);
                arr.put(o);
            }
            File f = new File(appCtx.getFilesDir(), CACHE_FILE);
            try (FileWriter fw = new FileWriter(f, false)) {
                fw.write(arr.toString());
            }
        } catch (Throwable ignored) {}
    }

    // Verified working Hindi & Bhojpuri live TV channels with official PNG channel logos
    private static final String STARTER_INDIA_M3U = "#EXTM3U\n"
            + "#EXTINF:-1 tvg-logo=\"https://tvpnlogopus.samsungcloud.tv/platform/image/sourcelogo/vc/00/02/34/IN3800001ZH_20260325T012257SQUARE.png\" group-title=\"News\",Aaj Tak HD (1080p)\n"
            + "https://feeds.intoday.in/aajtak/api/aajtakhd/master.m3u8\n"
            + "#EXTINF:-1 tvg-logo=\"https://tvpnlogopus.samsungcloud.tv/platform/image/sourcelogo/vc/00/02/34/IN3800001ZH_20260325T012257SQUARE.png\" group-title=\"News\",Aaj Tak (720p)\n"
            + "https://d1rc86nwwc9fag.cloudfront.net/vglive-sk-791258/master.m3u8\n"
            + "#EXTINF:-1 group-title=\"News\",9 Plus News (1080p)\n"
            + "https://stream.ottlive.co.in/9plusnews/index.m3u8\n"
            + "#EXTINF:-1 group-title=\"News\",Aaj Ki Khabar (1080p)\n"
            + "https://stream.ottlive.co.in/aajkikhabar/index.m3u8\n"
            + "#EXTINF:-1 tvg-logo=\"https://dtil.tmsimg.com/assets/s77447_ld_h15_aa.png?lock=720x540\" group-title=\"Music\",9XM (1080p)\n"
            + "https://wiselp.wiseplayout.com/9XM/master.m3u8\n"
            + "#EXTINF:-1 tvg-logo=\"https://i.imgur.com/qubgOi5.png\" group-title=\"Music\",9X Jalwa (1080p)\n"
            + "https://wiselp.wiseplayout.com/9X_Jalwa/master.m3u8\n"
            + "#EXTINF:-1 tvg-logo=\"https://dtil.tmsimg.com/assets/s142504_ld_h15_aa.png?lock=720x540\" group-title=\"Music\",9X Tashan (1080p)\n"
            + "https://amg01281-9xmediapvtltd-9xtashan-samsungin-xz1sd.amagi.tv/playlist/amg01281-9xmediapvtltd-9xtashan-samsungin/playlist.m3u8\n"
            + "#EXTINF:-1 group-title=\"Music\",7X Music (1080p)\n"
            + "https://7xshreeshyam.akamaized.net/7XPunjabi/index.m3u8\n"
            + "#EXTINF:-1 tvg-logo=\"https://dtil.tmsimg.com/assets/GNLZZGG002YJ850.png?lock=720x540\" group-title=\"Entertainment\",Big Magic (576p)\n"
            + "http://103.175.73.12:8080/live/13/13_0.m3u8\n"
            + "#EXTINF:-1 group-title=\"Entertainment\",Bollywood Masala (1080p)\n"
            + "https://lamhas.net/bollywoodmasala/index.m3u8\n"
            + "#EXTINF:-1 tvg-logo=\"https://i.imgur.com/sh0yFSf.png\" group-title=\"Entertainment\",Anjan TV Bhojpuri (720p)\n"
            + "https://anjan.vstream.online/anjanorg/ngrp:anjan_hdall/playlist.m3u8\n"
            + "#EXTINF:-1 tvg-logo=\"https://i.imgur.com/NwOQUDp.png\" group-title=\"Movies\",B4U Bhojpuri (1080p)\n"
            + "https://cdnb4u.wiseplayout.com/B4U_Bhojpuri/master.m3u8\n"
            + "#EXTINF:-1 tvg-logo=\"https://i.imgur.com/F2cBwki.png\" group-title=\"Movies\",B4U Bhojpuri Plus (1080p)\n"
            + "https://cc-t2mudtkmuz4wb.akamaized.net/v1/master/3722c60a815c199d9c0ef36c5b73da68a62b09d1/cc-t2mudtkmuz4wb/B4U_Bhojpuri/master.m3u8\n"
            + "#EXTINF:-1 tvg-logo=\"https://dtil.tmsimg.com/assets/GNLZZGG00260YG8.png?lock=720x540\" group-title=\"Movies\",Anmol Cinema (576p)\n"
            + "http://103.175.73.12:8080/live/271/271_0.m3u8\n"
            + "#EXTINF:-1 tvg-logo=\"https://dtil.tmsimg.com/assets/GNLZZGG00260Y9L.png?lock=720x540\" group-title=\"Movies\",Anmol Cinema 2 (576p)\n"
            + "http://103.175.73.12:8080/live/257/257_0.m3u8\n"
            + "#EXTINF:-1 group-title=\"Movies\",All Time Movies (576p)\n"
            + "https://fta.ektv.in/live/54/54_0.m3u8\n"
            + "#EXTINF:-1 tvg-logo=\"https://xstreamcp-assets-msp.streamready.in/assets/LIVETV/LIVECHANNEL/LIVETV_LIVETVCHANNEL_DD_SPORTS_HD/images/LOGO_HD/LOGO_HD_image.png\" group-title=\"Sports\",DD Sports HD (1080p)\n"
            + "https://cdn.pishow.tv/ott/live/1161/master.m3u8\n"
            + "#EXTINF:-1 tvg-logo=\"https://xstreamcp-assets-msp.streamready.in/assets/LIVETV/LIVECHANNEL/LIVETV_LIVETVCHANNEL_DD_SPORTS_HD/images/LOGO_HD/LOGO_HD_image.png\" group-title=\"Sports\",DD Sports (1080p)\n"
            + "https://d3qs3d2rkhfqrt.cloudfront.net/out/v1/b17adfe543354fdd8d189b110617cddd/index.m3u8\n"
            + "#EXTINF:-1 tvg-logo=\"https://dtil.tmsimg.com/assets/s143809_ld_h15_ab.png?lock=720x540\" group-title=\"Sports\",Star Sports Khel (1080p)\n"
            + "http://103.175.73.12:8080/live/151/151_0.m3u8\n"
            + "#EXTINF:-1 group-title=\"Sports\",Kabaddi 24x7 (720p)\n"
            + "https://samitaorigin.tangotv.in/KABADDI24X7/SAMITAORIGIN/index.m3u8\n"
            + "#EXTINF:-1 group-title=\"Kids\",The Jungle Book (1080p)\n"
            + "https://cc-4bhi5osabejc9.akamaized.net/v1/master/3722c60a815c199d9c0ef36c5b73da68a62b09d1/cc-4bhi5osabejc9/junglebook.m3u8\n"
            + "#EXTINF:-1 tvg-logo=\"https://i.ibb.co/TDPsPVkT/Greengoldtv.png\" group-title=\"Kids\",Green Gold TV (1080p)\n"
            + "https://cc-szrmqvu8zkg16.akamaized.net/v1/master/3722c60a815c199d9c0ef36c5b73da68a62b09d1/cc-szrmqvu8zkg16/greengold/stream/grngld/playlist.m3u8\n"
            + "#EXTINF:-1 group-title=\"Kids\",Epic Kids Digital (1080p)\n"
            + "https://cc-t8lqe1o99pszu.akamaized.net/v1/master/3722c60a815c199d9c0ef36c5b73da68a62b09d1/cc-t8lqe1o99pszu/playlist.m3u8\n"
            + "#EXTINF:-1 tvg-logo=\"https://dtil.tmsimg.com/assets/s158133_ld_h9_ab.png?lock=720x540\" group-title=\"Religious\",Aastha HD (720p)\n"
            + "https://aasthaott.akamaized.net/110923/smil:aasthatv.smil/index.m3u8\n"
            + "#EXTINF:-1 tvg-logo=\"https://dtil.tmsimg.com/assets/s142514_ld_h15_aa.png?lock=720x540\" group-title=\"Religious\",Aastha Bhajan (720p)\n"
            + "https://d2lk5u59tns74c.cloudfront.net/out/v1/218f9e64bdce42369500e93cff50572f/index.m3u8\n";
}
