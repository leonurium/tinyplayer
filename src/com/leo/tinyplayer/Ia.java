package com.leo.tinyplayer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

// Internet Archive adapter: item-based catalog + direct MP4 resolution.
// All calls are HTTPS; TLS is provided by Conscrypt (see Tls).
public class Ia {
    static final String SEARCH = "https://archive.org/advancedsearch.php";
    static final String META = "https://archive.org/metadata/";
    static final String DL = "https://archive.org/download/";
    static final String IMG = "https://archive.org/services/img/";

    static List<Item> popular(boolean tv) throws Exception {
        return query(tv ? "collection:classic_tv AND mediatype:movies"
                        : "collection:feature_films AND mediatype:movies");
    }

    static List<Item> search(String q) throws Exception {
        String esc = q.replace("\"", " ").trim();
        return query("(" + esc + ") AND mediatype:movies");
    }

    static List<Item> query(String q) throws Exception {
        String url = SEARCH + "?q=" + enc(q)
                + "&fl[]=identifier&fl[]=title&fl[]=year&fl[]=description&fl[]=downloads"
                + "&sort[]=downloads+desc&rows=24&page=1&output=json";
        String body = Http.get(url, null);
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
            it.sourceId = id;
            it.title = o.optString("title", id);
            it.year = yearOf(o);
            it.overview = descOf(o);
            it.poster = IMG + enc(id);
            it.tv = q.indexOf("classic_tv") >= 0;
            out.add(it);
        }
        return out;
    }

    // Resolve an identifier to a direct HTTPS MP4 URL (prefers the low-bitrate
    // 512Kb derivative, then the smallest MP4 — gentlest on the RK3128).
    static String resolve(String identifier) throws Exception {
        String meta = Http.get(META + enc(identifier), null);
        JSONArray files = new JSONObject(meta).optJSONArray("files");
        if (files == null) throw new Exception("no files");
        String best = null;
        long bestScore = Long.MAX_VALUE;
        for (int i = 0; i < files.length(); i++) {
            JSONObject f = files.optJSONObject(i);
            if (f == null) continue;
            String name = f.optString("name", "");
            String fmt = f.optString("format", "").toLowerCase();
            if (!name.toLowerCase().endsWith(".mp4")) continue;
            long size = 0;
            try { size = Long.parseLong(f.optString("size", "0")); } catch (Exception e) { }
            long score = size;
            if (fmt.contains("512") || name.toLowerCase().contains("512")) score -= (1L << 40);
            if (score < bestScore) { bestScore = score; best = name; }
        }
        if (best == null) throw new Exception("no mp4 in item");
        return DL + enc(identifier) + "/" + enc(best);
    }

    static String yearOf(JSONObject o) {
        String y = o.optString("year", "");
        if (y.length() >= 4) return y.substring(0, 4);
        String d = o.optString("date", "");
        if (d.length() >= 4) return d.substring(0, 4);
        return "";
    }

    static String descOf(JSONObject o) {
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

    static String enc(String s) throws Exception {
        return URLEncoder.encode(s, "UTF-8").replace("+", "%20");
    }
}
