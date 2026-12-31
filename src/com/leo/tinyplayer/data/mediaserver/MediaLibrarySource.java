package com.leo.tinyplayer.data.mediaserver;

import com.leo.tinyplayer.data.port.ContentSource;
import com.leo.tinyplayer.data.port.HttpClient;
import com.leo.tinyplayer.domain.model.BrowseKind;
import com.leo.tinyplayer.domain.model.Episode;
import com.leo.tinyplayer.domain.model.Item;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// ContentSource adapter for a personal/self-hosted media library. It reads a
// small JSON manifest you host yourself, so the app plays only YOUR content —
// no scraping, no third-party catalog.
//
// Manifest URL:  <base>/tinyplayer/library.json
//   {
//     "items": [
//       { "id":"movie-1", "title":"My Film", "year":"2020", "overview":"…",
//         "poster":"https://…/cover.jpg", "url":"https://…/film.mp4" },
//       { "id":"show-1", "title":"My Show", "series":true,
//         "episodes":[ { "title":"Pilot","season":1,"number":1,
//                        "url":"https://…/s01e01.m3u8" } ] }
//     ]
//   }
public final class MediaLibrarySource implements ContentSource {

    private final HttpClient http;
    private final String base;

    public MediaLibrarySource(HttpClient http, String base) {
        this.http = http;
        String b = base == null ? "" : base.trim();
        while (b.endsWith("/")) b = b.substring(0, b.length() - 1);
        this.base = b;
    }

    @Override
    public String key() {
        return "library";
    }

    @Override
    public List<Item> browse(BrowseKind kind, int page) throws Exception {
        return load();
    }

    @Override
    public List<Item> search(String query, int page) throws Exception {
        String q = query.toLowerCase();
        List<Item> all = load();
        List<Item> out = new ArrayList<Item>();
        for (Item it : all) {
            if (it.title.toLowerCase().contains(q)) out.add(it);
        }
        return out;
    }

    @Override
    public List<Episode> episodes(Item item) throws Exception {
        Map<String, JSONObject> raw = rawItems();
        JSONObject o = raw.get(item.id);
        if (o == null) return Collections.emptyList();
        JSONArray eps = o.optJSONArray("episodes");
        if (eps == null) return Collections.emptyList();
        List<Episode> out = new ArrayList<Episode>();
        for (int i = 0; i < eps.length(); i++) {
            JSONObject e = eps.optJSONObject(i);
            if (e == null) continue;
            out.add(new Episode(e.optString("title", ""),
                    e.optInt("season", 0), e.optInt("number", i + 1),
                    e.optString("url", "")));
        }
        return out;
    }

    @Override
    public String streamUrl(Item item, Episode episode) throws Exception {
        if (episode != null && episode.file.length() > 0) return episode.file;
        Map<String, JSONObject> raw = rawItems();
        JSONObject o = raw.get(item.id);
        String url = o == null ? "" : o.optString("url", "");
        if (url.length() == 0) throw new Exception("no stream url");
        return url;
    }

    // --- manifest ---------------------------------------------------------

    private List<Item> load() throws Exception {
        List<Item> out = new ArrayList<Item>();
        for (Map.Entry<String, JSONObject> e : rawItems().entrySet()) {
            out.add(toItem(e.getKey(), e.getValue()));
        }
        return out;
    }

    private Map<String, JSONObject> rawItems() throws Exception {
        String url = base + "/tinyplayer/library.json";
        JSONArray arr = new JSONObject(http.get(url, null)).optJSONArray("items");
        Map<String, JSONObject> out = new LinkedHashMap<String, JSONObject>();
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            String id = o.optString("id", "item-" + i);
            out.put(id, o);
        }
        return out;
    }

    private Item toItem(String id, JSONObject o) {
        Item it = new Item();
        it.sourceKey = key();
        it.id = id;
        it.title = o.optString("title", id);
        it.year = o.optString("year", "");
        it.overview = o.optString("overview", "");
        it.rating = o.optString("rating", "");
        it.quality = o.optString("quality", "");
        String poster = o.optString("poster", "");
        it.poster = poster.length() > 0 ? poster : null;
        it.series = o.optBoolean("series", o.optJSONArray("episodes") != null);
        return it;
    }
}
