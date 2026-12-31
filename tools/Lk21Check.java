package com.leo.tinyplayer.data.lk21;

import com.leo.tinyplayer.data.fallback.FallbackContentSource;
import com.leo.tinyplayer.data.port.ContentSource;
import com.leo.tinyplayer.domain.model.BrowseKind;
import com.leo.tinyplayer.domain.model.Episode;
import com.leo.tinyplayer.domain.model.Item;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// Offline self-check of the LK21 adapter: drives Lk21ContentSource against
// saved markup with a fake HttpClient, exercising the Java parsers AND the
// bundled C scanner through the real JNI entry points. Run with:
//   tools/run-lk21-check.sh
public final class Lk21Check {

    private static int checks;
    private static int failed;

    private static void eq(String name, Object expected, Object actual) {
        checks++;
        if (expected == null ? actual == null : expected.equals(actual)) return;
        failed++;
        System.out.println("FAIL " + name + "\n  expected: " + expected + "\n  actual:   " + actual);
    }

    private static void ok(String name, boolean cond) {
        checks++;
        if (cond) return;
        failed++;
        System.out.println("FAIL " + name);
    }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : "tools/lk21-fixtures";
        final Map<String, String> pages = new HashMap<String, String>();
        for (String[] f : new String[][]{
                {"list.latest", "list_latest.html"},
                {"search.avengers", "search_avengers.json"},
                {"search.series", "search_series.json"},
                {"detail.batman", "movie_detail_batman.html"},
                {"detail.series", "series_family_register.html"},
                {"episode.s1e2", "episode_detail_s1e2.html"},
                {"api.p2p", "videonode_api.json"},
                {"verify", "verify.json"},
        }) {
            String path = dir + "/" + f[1];
            if (!Files.exists(Paths.get(path))) continue;
            pages.put(f[0], new String(Files.readAllBytes(Paths.get(path)), StandardCharsets.UTF_8));
        }
        ok("fixtures loaded", pages.size() >= 6);

        final String embed = "https://playcdn.de/abc123?cb=3";
        Lk21ContentSource.Materialise m = new Lk21ContentSource.Materialise() {
            public String text(String url) {
                if (url.startsWith("POST https://videonode.de/api.php")) return pages.get("api.p2p");
                if (url.contains("/verify/")) return pages.get("verify");
                if (url.contains("/iframe3/")) return pages.get("episode.s1e2");
                if (url.contains("episode-2-2026")) return pages.get("episode.s1e2");
                if (url.contains("family-register-2026")) return pages.get("detail.series");
                if (url.contains("batman-knightfall")) return pages.get("detail.batman");
                if (url.contains("/latest")) return pages.get("list.latest");
                if (url.contains("search.php")) {
                    return url.contains("family") || url.contains("queen")
                            ? pages.get("search.series") : pages.get("search.avengers");
                }
                if (url.contains("/search")) return "<html data-search_url='https://gudangvape.com/'></html>";
                return "";
            }
        };
        Lk21ContentSource src = new Lk21ContentSource(null, m);

        // --- search (JSON) ---------------------------------------------------
        List<Item> av = src.search("avengers endgame", 1);
        eq("search avengers count", 1, av.size());
        if (!av.isEmpty()) {
            Item i = av.get(0);
            eq("search key", "lk21", i.sourceKey);
            eq("search slug", "avengers-endgame-2019", i.id);
            eq("search title", "Avengers: Endgame (2019)", i.title);
            eq("search year", "2019", i.year);
            eq("search rating", "8.2", i.rating);
            eq("search quality", "HD", i.quality);
            eq("search movie not series", false, i.series);
        }
        List<Item> se = src.search("queen of tears", 1);
        eq("search series count", 1, se.size());
        if (!se.isEmpty()) {
            Item i = se.get(0);
            eq("series flag", true, i.series);
            eq("series slug", "queen-of-tears-2024", i.id);
        }

        // --- browse (HTML cards) ---------------------------------------------
        List<Item> latest = src.browse(BrowseKind.LATEST, 1);
        ok("browse latest has items", latest.size() >= 20);
        if (!latest.isEmpty()) {
            Item i = latest.get(0);
            eq("browse first slug", "fatherland-2026", i.id);
            eq("browse first title", "Fatherland", i.title);
            eq("browse first year", "2026", i.year);
            eq("browse first rating", "7.3", i.rating);
            eq("browse first quality", "HD", i.quality);
            eq("browse first poster",
                    "https://poster.assetsy.de/wp-content/uploads/2026/12/film-fatherland-2026-lk21.jpg",
                    i.poster);
            eq("browse first not series", false, i.series);
        }

        // --- detail (title/rating/synopsis) ----------------------------------
        Item batman = new Item();
        batman.sourceKey = "lk21";
        batman.id = "batman-knightfall-part-1-knightfall-2026";
        batman.title = "Batman: Knightfall - Part 1: Knightfall (2026)";
        src.details(batman);
        eq("detail rating", "8.2", batman.rating);
        eq("detail quality", "HD", batman.quality);
        ok("detail synopsis mentions Arkham", batman.overview.contains("Arkham Asylum"));

        // --- episode picker (season-data JSON) --------------------------------
        Item fam = new Item();
        fam.sourceKey = "lk21";
        fam.id = "family-register-2026";
        fam.title = "Family Register (2026)";
        fam.series = true;
        src.details(fam);
        eq("series detail rating", "8.2", fam.rating);
        ok("series detail synopsis", fam.overview.contains("Family Register"));
        ok("series synopsis drops list prefix", !fam.overview.startsWith("Terbaru"));
        List<Episode> eps = src.episodes(fam);
        ok("episodes parsed", eps.size() == 103);
        if (eps.size() >= 2) {
            eq("ep1 season", 1, eps.get(0).season);
            eq("ep1 number", 1, eps.get(0).number);
            eq("ep1 slug", "family-register-season-1-episode-1-2026", eps.get(0).file);
            eq("ep2 number", 2, eps.get(1).number);
            eq("ep2 title", "Family Register - Season 1 Episode 2 (2026)", eps.get(1).title);
        }

        // --- stream resolution ------------------------------------------------
        String movie = src.streamUrl(batman, null);
        ok("movie stream is m3u8", movie.endsWith(".m3u8?x=1"));
        String ep = src.streamUrl(fam, eps.isEmpty() ? null : eps.get(1));
        ok("episode stream is m3u8", ep.contains(".m3u8"));

        // --- fallback composite ------------------------------------------------
        Item fbItem = new Item();
        fbItem.sourceKey = "archive";
        fbItem.id = "fallback-film";
        fbItem.title = "Fallback Film";
        final ContentSource fallback = new StubSource("archive",
                Collections.singletonList(fbItem), "https://fallback.example/film.mp4");
        FallbackContentSource composite = new FallbackContentSource(
                new StubSource("lk21", null, null), fallback);
        eq("fallback browse", 1, composite.browse(BrowseKind.POPULAR, 1).size());
        eq("fallback search", 1, composite.search("film", 1).size());
        eq("fallback stream dispatch", "https://fallback.example/film.mp4",
                composite.streamUrl(fbItem, null));

        System.out.println(checks + " checks, " + failed + " failures");
        if (failed > 0) System.exit(1);
    }

    // Primary throws / yields nothing; fallback serves a catalog row.
    private static final class StubSource implements ContentSource {
        private final String key;
        private final List<Item> rows;
        private final String stream;

        StubSource(String key, List<Item> rows, String stream) {
            this.key = key;
            this.rows = rows;
            this.stream = stream;
        }

        public String key() { return key; }

        public List<Item> browse(BrowseKind kind, int page) throws Exception {
            if (rows == null) throw new Exception("primary down");
            return rows;
        }

        public List<Item> search(String query, int page) throws Exception {
            if (rows == null) throw new Exception("primary down");
            return rows;
        }

        public List<Episode> episodes(Item item) { return Collections.emptyList(); }

        public String streamUrl(Item item, Episode episode) throws Exception {
            if (stream == null) throw new Exception("no stream");
            return stream;
        }
    }
}
