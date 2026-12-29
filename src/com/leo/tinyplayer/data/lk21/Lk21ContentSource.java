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

    private final HttpClient http;
    private final String server;
    private final Materialise materialise;
    // item.id -> page whose <h1>/season-data/player the parser reads.
    private final Map<String, String> pages = new LinkedHashMap<String, String>();
    // item.id -> origin that page lives on (lk21.de or dramamu.lk21.de).
    private final Map<String, String> origins = new LinkedHashMap<String, String>();
    private String searchBase;

    public Lk21ContentSource(HttpClient http) {
        this(http, "p2p");
    }

    public Lk21ContentSource(HttpClient http, String server) {
        this(http, server, null);
    }

    public Lk21ContentSource(HttpClient http, String server, Materialise materialise) {
        this.http = http;
        this.server = server == null || server.length() == 0 ? "p2p" : server;
        this.materialise = materialise;
    }

    // Package-visible test seam: called by the offline parser check.
    static String detailTitle(String html) {
        return Lk21Html.stripDecoded(Lk21Html.element(html, "h1", ""));
    }

    @Override
    public String key() {
        return "lk21";
    }

    @Override
    public String label() {
        return "LK21";
    }

    @Override
    public List<Item> browse(BrowseKind kind, int page) throws Exception {
        String base;
        switch (kind) {
            case LATEST:
                base = SITE + "/latest";
                break;
            case RATED:
                base = SITE + "/rating";
                break;
            case TV:
                base = SERIES_SITE + "/latest";
                break;
            case POPULAR:
            default:
                base = SITE + "/populer";
                break;
        }
        String url = page > 1 ? base + "/page/" + page : base;
        List<Row> rows = Lk21Parser.list(fetch(url, SITE + "/", "text/html"));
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
        List<Lk21Parser.EpisodeRow> rows = Lk21Parser.episodes(detail(item));
        List<Episode> out = new ArrayList<Episode>(rows.size());
        for (Lk21Parser.EpisodeRow r : rows) out.add(r.episode());
        return out;
    }

    @Override
    public String streamUrl(Item item, Episode episode) throws Exception {
        String page = detail(item);
        if (episode != null && episode.file != null && episode.file.length() > 0) {
            String origin = originOf(item);
            page = fetch(origin + "/" + episode.file, origin + "/", "text/html");
        }
        String iframe = Lk21Parser.playerIframe(page, server);
        String play = iframe.length() == 0 ? "" : resolve(iframe);
        if (play.length() == 0 && !"p2p".equals(server)) {
            String fallback = Lk21Parser.playerIframe(page, "p2p");
            play = fallback.length() == 0 ? "" : resolve(fallback);
        }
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
            String found = between(page, "data-search_url='", "'");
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
    private String detail(Item item) throws Exception {
        String cached = pages.get(item.id);
        if (cached != null) return cached;
        String body = fetch(SITE + "/" + item.id, SITE + "/", "text/html");
        String origin = SITE;
        if (body.indexOf("Mengalihkan ke nontondrama") >= 0) {
            origin = SERIES_SITE;
            body = fetch(SERIES_SITE + "/" + item.id, SERIES_SITE + "/", "text/html");
        }
        pages.put(item.id, body);
        origins.put(item.id, origin);
        return body;
    }

    private String originOf(Item item) {
        String o = origins.get(item.id);
        return o == null ? SERIES_SITE : o;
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

    private static String between(String s, String open, String close) {
        int a = s.indexOf(open);
        if (a < 0) return "";
        a += open.length();
        int b = s.indexOf(close, a);
        return b < 0 ? "" : s.substring(a, b);
    }

    private static String trimSlash(String s) {
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }

    private static String enc(String s) throws Exception {
        return URLEncoder.encode(s, "UTF-8").replace("+", "%20");
    }
}
