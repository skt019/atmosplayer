package com.buddyapps.atmosplayer;

import android.util.JsonReader;
import android.util.JsonToken;

import java.io.BufferedInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Streaming iptv-org API catalog builder inspired by ssuvamm/prism-tv (CatalogBuilder.kt).
 * Fetches feeds, channels, logos, and streams in parallel using android.util.JsonReader so
 * memory stays minimal while always syncing the latest Hindi ("hin") & Bhojpuri ("bho")
 * + Indian live channels and their highest-quality PNG channel logos.
 */
public final class PrismCatalogSync {

    public static final String API_BASE = "https://iptv-org.github.io/api";

    private PrismCatalogSync() {}

    private static final class RawChannel {
        String id;
        String name;
        String country;
        List<String> categories = new ArrayList<>();
        boolean nsfw;
    }

    private static final class RawFeed {
        String channel;
        String id;
        boolean isMain;
        List<String> languages = new ArrayList<>();
    }

    private static final class ScoredLogo {
        String url;
        int score;
    }

    private static final class RawStream {
        String channel;
        String feed;
        String title;
        String url;
        String quality;
        String userAgent;
        String referrer;
        boolean geoBlocked;
    }

    public static final class CatalogResult {
        public final List<IptvStore.Channel> channels;
        public final Map<String, String> logoByNormalizedName;

        CatalogResult(List<IptvStore.Channel> c, Map<String, String> l) {
            this.channels = c;
            this.logoByNormalizedName = l;
        }
    }

    public static CatalogResult fetchHindiBhojpuriCatalogSync() throws Exception {
        ExecutorService exec = Executors.newFixedThreadPool(4);
        try {
            Future<Map<String, RawFeed>> feedsFut = exec.submit(new Callable<Map<String, RawFeed>>() {
                @Override public Map<String, RawFeed> call() throws Exception { return parseFeeds(); }
            });
            Future<Map<String, RawChannel>> chFut = exec.submit(new Callable<Map<String, RawChannel>>() {
                @Override public Map<String, RawChannel> call() throws Exception { return parseChannels(); }
            });
            Future<Map<String, ScoredLogo>> logoFut = exec.submit(new Callable<Map<String, ScoredLogo>>() {
                @Override public Map<String, ScoredLogo> call() throws Exception { return parseLogos(); }
            });
            Future<List<RawStream>> streamFut = exec.submit(new Callable<List<RawStream>>() {
                @Override public List<RawStream> call() throws Exception { return parseStreams(); }
            });

            Map<String, RawFeed> feeds = feedsFut.get();
            Map<String, RawChannel> channels = chFut.get();
            Map<String, ScoredLogo> logos = logoFut.get();
            List<RawStream> streams = streamFut.get();

            // Pre-index all Hindi / Bhojpuri / Indian channel IDs + feed keys
            Set<String> hinBhoChannels = new HashSet<>();
            for (RawFeed f : feeds.values()) {
                for (String lang : f.languages) {
                    if ("hin".equalsIgnoreCase(lang) || "bho".equalsIgnoreCase(lang)) {
                        hinBhoChannels.add(f.channel);
                        break;
                    }
                }
            }

            Map<String, String> logoByName = new HashMap<>();
            for (Map.Entry<String, RawChannel> e : channels.entrySet()) {
                RawChannel rc = e.getValue();
                ScoredLogo sl = logos.get(rc.id);
                if (sl != null && sl.url != null && !sl.url.isEmpty() && rc.name != null) {
                    logoByName.put(normName(rc.name), sl.url);
                }
            }

            List<IptvStore.Channel> result = new ArrayList<>();
            Set<String> seenUrls = new LinkedHashSet<>();

            for (RawStream st : streams) {
                if (st.url == null || st.url.isEmpty() || st.geoBlocked) continue;
                if (!seenUrls.add(st.url)) continue;

                RawChannel rc = st.channel != null ? channels.get(st.channel) : null;
                if (rc != null && rc.nsfw) continue;

                RawFeed rf = null;
                if (st.channel != null) {
                    rf = st.feed != null ? feeds.get(st.channel + "@" + st.feed) : null;
                    if (rf == null) rf = feeds.get(st.channel + "@");
                }

                boolean isHinBhoFeed = false;
                boolean isBho = false;
                if (rf != null) {
                    for (String lg : rf.languages) {
                        if ("hin".equalsIgnoreCase(lg)) isHinBhoFeed = true;
                        if ("bho".equalsIgnoreCase(lg)) { isHinBhoFeed = true; isBho = true; }
                    }
                }
                if (!isHinBhoFeed && st.channel != null && hinBhoChannels.contains(st.channel)) {
                    isHinBhoFeed = true;
                }
                boolean isIndiaSportsOrMain = rc != null && "IN".equalsIgnoreCase(rc.country)
                        && (rc.categories.contains("sports") || rc.categories.contains("news")
                        || rc.categories.contains("music") || rc.categories.contains("movies")
                        || rc.categories.contains("religious") || rc.categories.contains("kids"));

                if (!isHinBhoFeed && !isIndiaSportsOrMain) continue;

                IptvStore.Channel ch = new IptvStore.Channel();
                String baseName = (rc != null && rc.name != null && !rc.name.isEmpty())
                        ? rc.name : (st.title != null ? st.title : "Live Channel");
                if (st.quality != null && !st.quality.isEmpty() && !baseName.contains(st.quality)) {
                    ch.name = baseName + " (" + st.quality + ")";
                } else {
                    ch.name = baseName;
                }
                if (isBho && !ch.name.toLowerCase(Locale.US).contains("bhojpuri")) {
                    ch.name = ch.name + " [Bhojpuri]";
                }
                ch.url = st.url;
                ch.group = mapCategory(rc != null ? rc.categories : null, baseName);
                ScoredLogo sl = null;
                if (st.channel != null && st.feed != null) sl = logos.get(st.channel + "@" + st.feed);
                if (sl == null && st.channel != null) sl = logos.get(st.channel);
                ch.logo = sl != null && sl.url != null ? sl.url : "";
                ch.userAgent = st.userAgent != null ? st.userAgent : "";
                ch.referrer = st.referrer != null ? st.referrer : "";
                ch.verifiedLive = -1;
                result.add(ch);
            }
            return new CatalogResult(result, logoByName);
        } finally {
            exec.shutdownNow();
        }
    }

    public static String normName(String s) {
        if (s == null) return "";
        String cleaned = s.replaceAll("\\([^)]*\\)", "").replaceAll("\\[[^\\]]*\\]", "")
                .replaceAll("[^a-zA-Z0-9]", "").toLowerCase(Locale.US);
        return cleaned;
    }

    private static String mapCategory(List<String> cats, String name) {
        String lowName = name != null ? name.toLowerCase(Locale.US) : "";
        if (lowName.contains("sports") || lowName.contains("khel") || lowName.contains("kabaddi")) return "Sports";
        if (cats != null && !cats.isEmpty()) {
            String c = cats.get(0).toLowerCase(Locale.US);
            if (c.contains("sport")) return "Sports";
            if (c.contains("news")) return "News";
            if (c.contains("music")) return "Music";
            if (c.contains("movie") || c.contains("cinema")) return "Movies";
            if (c.contains("kid") || c.contains("anim")) return "Kids";
            if (c.contains("relig")) return "Religious";
            if (c.contains("entertain")) return "Entertainment";
            if (c.contains("comedy")) return "Comedy";
            if (c.contains("doc")) return "Documentary";
            if (c.contains("busin")) return "Business";
            if (c.contains("edu")) return "Education";
            if (c.length() > 1) {
                return Character.toUpperCase(c.charAt(0)) + c.substring(1);
            }
        }
        if (lowName.contains("news") || lowName.contains("tak")) return "News";
        if (lowName.contains("music") || lowName.contains("9x")) return "Music";
        if (lowName.contains("cinema") || lowName.contains("movie")) return "Movies";
        if (lowName.contains("aastha") || lowName.contains("sanskar")) return "Religious";
        return "Entertainment";
    }

    private static JsonReader openJsonReader(String endpoint) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(API_BASE + "/" + endpoint + ".json").openConnection();
        conn.setConnectTimeout(14_000);
        conn.setReadTimeout(22_000);
        conn.setRequestProperty("User-Agent", IptvStore.DEFAULT_STREAM_UA);
        conn.setRequestProperty("Accept", "application/json");
        int code = conn.getResponseCode();
        if (code < 200 || code >= 300) {
            conn.disconnect();
            throw new IllegalStateException("iptv-org API HTTP " + code);
        }
        InputStream in = new BufferedInputStream(conn.getInputStream(), 64 * 1024);
        return new JsonReader(new InputStreamReader(in, StandardCharsets.UTF_8));
    }

    private static Map<String, RawFeed> parseFeeds() throws Exception {
        Map<String, RawFeed> out = new HashMap<>(8192);
        try (JsonReader r = openJsonReader("feeds")) {
            r.beginArray();
            while (r.hasNext()) {
                r.beginObject();
                RawFeed f = new RawFeed();
                while (r.hasNext()) {
                    String k = r.nextName();
                    if ("channel".equals(k)) f.channel = readStr(r);
                    else if ("id".equals(k)) f.id = readStr(r);
                    else if ("is_main".equals(k)) f.isMain = readBool(r);
                    else if ("languages".equals(k)) f.languages = readStrList(r);
                    else r.skipValue();
                }
                r.endObject();
                if (f.channel != null && f.id != null) {
                    boolean keep = false;
                    for (String lg : f.languages) {
                        if ("hin".equalsIgnoreCase(lg) || "bho".equalsIgnoreCase(lg)) { keep = true; break; }
                    }
                    if (keep) {
                        out.put(f.channel + "@" + f.id, f);
                        if (f.isMain) out.put(f.channel + "@", f);
                    }
                }
            }
            r.endArray();
        }
        return out;
    }

    private static Map<String, RawChannel> parseChannels() throws Exception {
        Map<String, RawChannel> out = new HashMap<>(4096);
        try (JsonReader r = openJsonReader("channels")) {
            r.beginArray();
            while (r.hasNext()) {
                r.beginObject();
                RawChannel c = new RawChannel();
                while (r.hasNext()) {
                    String k = r.nextName();
                    if ("id".equals(k)) c.id = readStr(r);
                    else if ("name".equals(k)) c.name = readStr(r);
                    else if ("country".equals(k)) c.country = readStr(r);
                    else if ("categories".equals(k)) c.categories = readStrList(r);
                    else if ("is_nsfw".equals(k)) c.nsfw = readBool(r);
                    else r.skipValue();
                }
                r.endObject();
                if (c.id != null) out.put(c.id, c);
            }
            r.endArray();
        }
        return out;
    }

    private static Map<String, ScoredLogo> parseLogos() throws Exception {
        Map<String, ScoredLogo> out = new HashMap<>(8192);
        try (JsonReader r = openJsonReader("logos")) {
            r.beginArray();
            while (r.hasNext()) {
                r.beginObject();
                String cid = null, feed = null, format = null, url = null;
                boolean inUse = false;
                int width = 0;
                while (r.hasNext()) {
                    String k = r.nextName();
                    if ("channel".equals(k)) cid = readStr(r);
                    else if ("feed".equals(k)) feed = readStr(r);
                    else if ("in_use".equals(k)) inUse = readBool(r);
                    else if ("width".equals(k)) width = readInt(r);
                    else if ("format".equals(k)) format = readStr(r);
                    else if ("url".equals(k)) url = readStr(r);
                    else r.skipValue();
                }
                r.endObject();
                if (cid != null && url != null && !url.isEmpty()) {
                    // Prefer raster PNG/JPG over SVG (Android BitmapFactory decodes PNG/WEBP/JPG natively)
                    boolean isSvg = format != null && "SVG".equalsIgnoreCase(format);
                    if (isSvg || url.toLowerCase(Locale.US).endsWith(".svg")) continue;
                    int score = (inUse ? 100 : 0) + 10 + (width >= 64 && width <= 1024 ? 5 : 0);
                    String key = (feed == null || feed.isEmpty()) ? cid : (cid + "@" + feed);
                    ScoredLogo cur = out.get(key);
                    if (cur == null || score > cur.score) {
                        ScoredLogo nl = new ScoredLogo();
                        nl.url = url;
                        nl.score = score;
                        out.put(key, nl);
                    }
                }
            }
            r.endArray();
        }
        return out;
    }

    private static List<RawStream> parseStreams() throws Exception {
        List<RawStream> out = new ArrayList<>(16_384);
        try (JsonReader r = openJsonReader("streams")) {
            r.beginArray();
            while (r.hasNext()) {
                r.beginObject();
                RawStream s = new RawStream();
                while (r.hasNext()) {
                    String k = r.nextName();
                    if ("channel".equals(k)) s.channel = readStr(r);
                    else if ("feed".equals(k)) s.feed = readStr(r);
                    else if ("title".equals(k)) s.title = readStr(r);
                    else if ("url".equals(k)) s.url = readStr(r);
                    else if ("quality".equals(k)) s.quality = readStr(r);
                    else if ("user_agent".equals(k)) s.userAgent = readStr(r);
                    else if ("referrer".equals(k)) s.referrer = readStr(r);
                    else if ("labels".equals(k)) {
                        for (String lb : readStrList(r)) {
                            if ("Geo-blocked".equalsIgnoreCase(lb)) s.geoBlocked = true;
                        }
                    } else r.skipValue();
                }
                r.endObject();
                if (s.url != null && !s.url.isEmpty()) out.add(s);
            }
            r.endArray();
        }
        return out;
    }

    private static String readStr(JsonReader r) throws Exception {
        if (r.peek() == JsonToken.NULL) { r.nextNull(); return null; }
        return r.nextString();
    }

    private static boolean readBool(JsonReader r) throws Exception {
        if (r.peek() == JsonToken.NULL) { r.nextNull(); return false; }
        if (r.peek() == JsonToken.BOOLEAN) return r.nextBoolean();
        r.skipValue();
        return false;
    }

    private static int readInt(JsonReader r) throws Exception {
        if (r.peek() == JsonToken.NULL) { r.nextNull(); return 0; }
        if (r.peek() == JsonToken.NUMBER) return r.nextInt();
        r.skipValue();
        return 0;
    }

    private static List<String> readStrList(JsonReader r) throws Exception {
        List<String> list = new ArrayList<>();
        if (r.peek() == JsonToken.NULL) { r.nextNull(); return list; }
        r.beginArray();
        while (r.hasNext()) {
            String s = readStr(r);
            if (s != null) list.add(s);
        }
        r.endArray();
        return list;
    }
}
