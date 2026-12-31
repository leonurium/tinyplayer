package com.leo.tinyplayer.data.lk21;

import com.leo.tinyplayer.data.port.ContentSource;
import com.leo.tinyplayer.data.port.HttpClient;
import com.leo.tinyplayer.domain.model.BrowseKind;
import com.leo.tinyplayer.domain.model.Episode;
import com.leo.tinyplayer.domain.model.Item;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// ContentSource adapter for lk21.de — the Zoltraak57/lk21-cli mechanism,
// ported to Java over the bundled C scanner (Lk21Html). Flow mirrors the CLI:
//   search  -> search.php JSON (data-search_url discovered from /search)
//   browse  -> server-rendered list pages
//   detail  -> HTML page; #season-data JSON for series, #main-player for the
//              stream
//   resolve -> POST videonode.de/api.php -> embed -> GET /verify/<slug> -> m3u8
public final class Lk21ContentSource implements ContentSource {

    // materialise(url) is a seam for the offline parser self-check
    // (tools/Lk21Check.java); production leaves it null and every call goes
    // through HttpClient.
    public interface Materialise {
        String text(String url);
    }

    private static final String SITE = "https://lk21.de";
    private static final String SERIES_SITE = "https://dramamu.lk21.de";
    private static final String SEARCH_FALLBACK = "https://gudangvape.com";
    private static final String SEARCH_REFERER = "https://tv13.lk21official.cc/";
    private static final String UA =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
    private static final int PAGE_CACHE = 6;

    private final HttpClient http;
    private final Materialise materialise;
    // Bounded LRU: item.id -> fetched detail page + its origin. Keeps repeated
    // episode/stream lookups cheap without retaining every page in RAM.
    private final Map<String, Detail> pages =
            new LinkedHashMap<String, Detail>(PAGE_CACHE, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Detail> eldest) {
                    return size() > PAGE_CACHE;
                }
            };
    private String searchBase;

    public Lk21ContentSource(HttpClient http) {
        this(http, null);
    }

    Lk21ContentSource(HttpClient http, Materialise materialise) {
        this.http = http;
        this.materialise = materialise;
    }

    @Override
    public String key() {
        return "lk21";
    }

    @Override
    public List<Item> browse(BrowseKind kind, int page) throws Exception {
        String base;
        boolean series = false;
        switch (kind) {
            case LATEST:
                base = SITE + "/latest";
                break;
            case RATED:
                base = SITE + "/rating";
                break;
            case TV:
                base = SERIES_SITE + "/latest";
                series = true;
                break;
            case POPULAR:
            default:
                base = SITE + "/populer";
                break;
        }
        String url = page > 1 ? base + "/page/" + page : base;
        List<Row> rows = Lk21Parser.list(fetch(url, SITE + "/", "text/html"), series);
        return items(rows);
    }

    @Override
    public List<Item> search(String query, int page) throws Exception {
        String q = query == null ? "" : query.replace("\"", " ").trim();
        if (q.length() == 0) return Collections.emptyList();
        String url = searchBase() + "/search.php?s=" + enc(q) + "&page=" + Math.max(1, page);
        List<Row> rows = Lk21Parser.search(fetch(url, SEARCH_REFERER, "application/json"));
        return items(rows);
    }

    @Override
    public List<Episode> episodes(Item item) throws Exception {
        List<Lk21Parser.EpisodeRow> rows = Lk21Parser.episodes(detail(item).body);
        List<Episode> out = new ArrayList<Episode>(rows.size());
        for (Lk21Parser.EpisodeRow r : rows) out.add(r.episode());
        return out;
    }

    @Override
    public void details(Item item) throws Exception {
        if (item == null) return;
        String body = detail(item).body;
        if (item.overview == null || item.overview.length() == 0) {
            item.overview = Lk21Parser.synopsis(body);
        }
        if (item.rating == null || item.rating.length() == 0) {
            item.rating = Lk21Parser.detailRating(body);
        }
        if (item.quality == null || item.quality.length() == 0) {
            item.quality = Lk21Parser.qualityOf(body);
        }
    }

    @Override
    public String streamUrl(Item item, Episode episode) throws Exception {
        Detail d = detail(item);
        String page = d.body;
        if (episode != null && episode.file != null && episode.file.length() > 0) {
            page = fetch(d.origin + "/" + episode.file, d.origin + "/", "text/html");
        }
        String iframe = Lk21Parser.playerIframe(page);
        String play = iframe.length() == 0 ? "" : resolve(iframe);
        if (play.length() == 0) throw new Exception("could not resolve a playable stream");
        return play;
    }

    // --- source internals ---------------------------------------------------

    private List<Item> items(List<Row> rows) {
        List<Item> out = new ArrayList<Item>(rows.size());
        for (Row r : rows) out.add(r.item(key()));
        return out;
    }

    // <site>/search advertises the search API host as data-search_url=…
    private String searchBase() throws Exception {
        if (searchBase != null) return searchBase;
        String base = SEARCH_FALLBACK;
        try {
            String page = fetch(SITE + "/search", SITE + "/", "text/html");
            String found = Lk21Html.between(page, "data-search_url='", "'");
            if (found.length() > 0) base = trimSlash(found);
        } catch (Exception ignore) {
            // known-good fallback host
        }
        searchBase = base;
        return base;
    }

    // One cached fetch per item page: detail(), episodes() and streamUrl() all
    // share it. Series slugs redirect to the series site, which serves the same
    // season-data block, so follow that redirect once here.
    private Detail detail(Item item) throws Exception {
        Detail cached;
        synchronized (pages) {
            cached = pages.get(item.id);
        }
        if (cached != null) return cached;

        String body = fetch(SITE + "/" + item.id, SITE + "/", "text/html");
        String origin = SITE;
        if (body.indexOf("Mengalihkan ke nontondrama") >= 0) {
            origin = SERIES_SITE;
            body = fetch(SERIES_SITE + "/" + item.id, SERIES_SITE + "/", "text/html");
        }
        Detail d = new Detail(origin, body);
        synchronized (pages) {
            pages.put(item.id, d);
        }
        return d;
    }

    // videonode.de/iframe3/<host>/<id> -> POST api.php -> embed -> GET verify.
    private String resolve(String iframe) {
        try {
            String host = Lk21Parser.playerHost(iframe);
            String id = Lk21Parser.playerId(iframe);
            if (host.length() == 0 || id.length() == 0) return "";
            String origin = Lk21Parser.originOf(iframe);
            String api = post(origin + "/api.php", "host=" + enc(host) + "&id=" + enc(id), iframe);
            String embed = unescape(Lk21Html.jsonStr(api, "embedUrl"));
            if (embed.length() == 0) return "";
            String verify = Lk21Parser.verifyUrl(embed);
            if (verify.length() == 0) return "";
            String body = fetch(verify, embed, "application/json");
            return unescape(Lk21Html.jsonStr(body, "fileUrl"));
        } catch (Exception e) {
            return "";
        }
    }

    private String fetch(String url, String referer, String accept) throws Exception {
        if (materialise != null) return materialise.text(url);
        return http.get(url, headers(referer, accept));
    }

    private String post(String url, String body, String referer) throws Exception {
        if (materialise != null) return materialise.text("POST " + url);
        return http.post(url, body, headers(referer, "application/json"));
    }

    private static Map<String, String> headers(String referer, String accept) {
        Map<String, String> h = new LinkedHashMap<String, String>();
        h.put("User-Agent", UA);
        h.put("Referer", referer);
        h.put("Accept", accept);
        return h;
    }

    private static String unescape(String s) {
        return s == null ? "" : s.replace("\\/", "/");
    }

    private static String trimSlash(String s) {
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }

    private static String enc(String s) throws Exception {
        return URLEncoder.encode(s, "UTF-8").replace("+", "%20");
    }

    private static final class Detail {
        final String origin;
        final String body;

        Detail(String origin, String body) {
            this.origin = origin;
            this.body = body;
        }
    }
}
