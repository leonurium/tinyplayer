package com.leo.tinyplayer.data.archive;

import com.leo.tinyplayer.data.port.ContentSource;
import com.leo.tinyplayer.data.port.HttpClient;
import com.leo.tinyplayer.domain.model.BrowseKind;
import com.leo.tinyplayer.domain.model.Episode;
import com.leo.tinyplayer.domain.model.Item;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// ContentSource adapter for the Internet Archive film library: item-based,
// keyless, lawful public-domain / classic content. Multi-file items are exposed
// as episodes; single-video items play as a film.
public final class ArchiveContentSource implements ContentSource {

    private static final String SEARCH = "https://archive.org/advancedsearch.php";
    private static final String META = "https://archive.org/metadata/";
    private static final String DL = "https://archive.org/download/";
    private static final String IMG = "https://archive.org/services/img/";
    private static final int ROWS = 24;

    private final HttpClient http;

    public ArchiveContentSource(HttpClient http) {
        this.http = http;
    }

    @Override
    public String key() {
        return "archive";
    }

    @Override
    public List<Item> browse(BrowseKind kind, int page) throws Exception {
        switch (kind) {
            case TV:
                return query("collection:classic_tv AND mediatype:movies", "downloads desc", page, true);
            case LATEST:
                return query("collection:feature_films AND mediatype:movies", "addeddate desc", page, false);
            case RATED:
                return query("collection:feature_films AND mediatype:movies", "avg_rating desc", page, false);
            case POPULAR:
            default:
                return query("collection:feature_films AND mediatype:movies", "downloads desc", page, false);
        }
    }

    @Override
    public List<Item> search(String query, int page) throws Exception {
        String esc = query.replace("\"", " ").trim();
        return query("(" + esc + ") AND mediatype:movies", "downloads desc", page, false);
    }

    private List<Item> query(String q, String sort, int page, boolean tv) throws Exception {
        String url = SEARCH + "?q=" + enc(q)
                + "&fl[]=identifier&fl[]=title&fl[]=year&fl[]=date&fl[]=description&fl[]=downloads"
                + "&fl[]=avg_rating"
                + "&sort[]=" + enc(sort)
                + "&rows=" + ROWS + "&page=" + Math.max(1, page) + "&output=json";
        String body = http.get(url, null);
        List<Item> out = new ArrayList<Item>();
        JSONObject resp = new JSONObject(body).optJSONObject("response");
        JSONArray docs = resp == null ? null : resp.optJSONArray("docs");
        if (docs == null) return out;
        for (int i = 0; i < docs.length(); i++) {
            JSONObject o = docs.optJSONObject(i);
            if (o == null) continue;
            String id = o.optString("identifier", "");
            if (id.length() == 0) continue;
            Item it = new Item();
            it.sourceKey = key();
            it.id = id;
            it.title = o.optString("title", id);
            it.year = yearOf(o);
            it.overview = descOf(o);
            double avg = o.optDouble("avg_rating", 0);
            if (avg > 0 && !Double.isNaN(avg)) {
                // Archive rates 0–5; show everything on the same 0–10 scale.
                double ten = Math.round(Math.min(avg, 5.0) * 2.0 * 10.0) / 10.0;
                it.rating = String.valueOf(ten);
            }
            it.poster = IMG + enc(id);
            it.series = tv;
            out.add(it);
        }
        return out;
    }

    @Override
    public List<Episode> episodes(Item item) throws Exception {
        List<VideoFile> files = videoFiles(item.id);
        List<String> stems = new ArrayList<String>();
        for (VideoFile v : files) if (!stems.contains(v.stem)) stems.add(v.stem);
        // Drop the show name shared by every stem so rows show only the episode.
        String prefix = EpisodeNaming.commonPrefix(stems);

        Map<String, Episode> byKey = new LinkedHashMap<String, Episode>();
        int ordinal = 0;
        for (VideoFile v : files) {
            String rest = v.stem.startsWith(prefix) ? v.stem.substring(prefix.length()) : v.stem;
            EpisodeNaming.Parsed p = EpisodeNaming.parse(rest);
            ordinal++;
            int season = p.season;
            int number = p.number > 0 ? p.number : ordinal;
            // Same S/E (e.g. a ".ia" derivative twin) collapses to one row.
            String key = season > 0 ? "S" + season + "E" + number : rest.trim();
            if (byKey.containsKey(key)) continue;
            String title = p.title.length() == 0 ? "Episode " + number : p.title;
            byKey.put(key, new Episode(title, season, number, v.name));
        }
        if (byKey.size() <= 1) return Collections.emptyList();

        List<Episode> out = new ArrayList<Episode>(byKey.values());
        Collections.sort(out, new Comparator<Episode>() {
            @Override
            public int compare(Episode a, Episode b) {
                if (a.season != b.season) return a.season - b.season;
                return a.number - b.number;
            }
        });
        return out;
    }

    @Override
    public String streamUrl(Item item, Episode episode) throws Exception {
        if (episode != null && episode.file != null && episode.file.length() > 0) {
            return DL + enc(item.id) + "/" + enc(episode.file);
        }
        List<VideoFile> files = videoFiles(item.id);
        if (files.isEmpty()) throw new Exception("no video in item");
        // Prefer the low-bitrate 512Kb derivative, then the smallest file —
        // gentlest on the RK3128.
        VideoFile best = files.get(0);
        return DL + enc(item.id) + "/" + enc(best.name);
    }

    // --- metadata ---------------------------------------------------------

    // Sorted best-first: 512Kb bonus, then smallest size.
    private List<VideoFile> videoFiles(String id) throws Exception {
        String meta = http.get(META + enc(id), null);
        JSONArray files = new JSONObject(meta).optJSONArray("files");
        List<VideoFile> out = new ArrayList<VideoFile>();
        if (files == null) return out;
        for (int i = 0; i < files.length(); i++) {
            JSONObject f = files.optJSONObject(i);
            if (f == null) continue;
            String name = f.optString("name", "");
            String lower = name.toLowerCase();
            if (!(lower.endsWith(".mp4") || lower.endsWith(".m4v"))) continue;
            JSONObject o = f;
            long size = 0;
            try {
                size = Long.parseLong(o.optString("size", "0"));
            } catch (Exception e) {
            }
            boolean small = lower.contains("512");
            out.add(new VideoFile(name, stem(lower), size, small));
        }
        Collections.sort(out, new Comparator<VideoFile>() {
            @Override
            public int compare(VideoFile a, VideoFile b) {
                if (a.small != b.small) return a.small ? -1 : 1;
                return Long.compare(a.size, b.size);
            }
        });
        return out;
    }

    // Strips directory + extension + derivative suffix: "ep01_512kb" -> "ep01".
    private static String stem(String name) {
        return EpisodeNaming.stem(name);
    }

    private static String yearOf(JSONObject o) {
        String y = o.optString("year", "");
        if (y.length() >= 4) return y.substring(0, 4);
        String d = o.optString("date", "");
        if (d.length() >= 4) return d.substring(0, 4);
        return "";
    }

    private static String descOf(JSONObject o) {
        Object d = o.opt("description");
        String s;
        if (d instanceof JSONArray) {
            JSONArray a = (JSONArray) d;
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < a.length() && sb.length() < 400; i++) sb.append(a.optString(i)).append(' ');
            s = sb.toString();
        } else {
            s = d == null ? "" : d.toString();
        }
        s = s.replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ").trim();
        return s.length() > 400 ? s.substring(0, 400) + "\u2026" : s;
    }

    private static String enc(String s) throws Exception {
        return URLEncoder.encode(s, "UTF-8").replace("+", "%20");
    }

    private static final class VideoFile {
        final String name;
        final String stem;
        final long size;
        final boolean small;

        VideoFile(String name, String stem, long size, boolean small) {
            this.name = name;
            this.stem = stem;
            this.size = size;
            this.small = small;
        }
    }
}
