package com.leo.tinyplayer.data.lk21;

import com.leo.tinyplayer.domain.model.Episode;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

// Pure parsers over LK21 markup/JSON. All string scanning happens in the
// bundled C scanner (Lk21Html); these methods only assemble domain values.
// Every parser tolerates missing fields — a broken card/row is skipped, never
// allowed to abort the whole list.
final class Lk21Parser {

    private Lk21Parser() {
    }

    // --- search JSON: {"totalPages":N,"data":[{...}]} -----------------------

    static List<Row> search(String json) {
        List<Row> out = new ArrayList<Row>();
        if (json == null || json.length() == 0) return out;
        // Records are flat objects inside "data"; split on the object boundary
        // the endpoint uses ("},{") so each record parses on its own.
        String data = Lk21Html.between(json, "\"data\":[", "]");
        if (data.length() == 0) return out;
        String[] recs = data.split("\\},\\s*\\{");
        for (String rec : recs) {
            String slug = Lk21Html.jsonStr(rec, "slug");
            if (slug.length() == 0) continue;
            Row r = new Row();
            r.slug = slug;
            String type = Lk21Html.jsonStr(rec, "type");
            if (type.length() > 0) r.type = type;
            r.title = Lk21Html.jsonStr(rec, "title");
            if (r.title.length() == 0) r.title = slug;
            int year = Lk21Html.num(rec, "year");
            r.year = year > 0 ? String.valueOf(year) : "";
            r.poster = Lk21Html.jsonStr(rec, "poster");
            if (r.poster.length() > 0) {
                r.poster = "https://poster.assetsy.de/wp-content/uploads/" + r.poster;
            }
            double rating = Lk21Html.jsonNum(rec, "rating");
            if (rating > 0) r.rating = oneDecimal(rating);
            String quality = Lk21Html.jsonStr(rec, "quality").trim();
            if (quality.length() > 0) r.quality = quality.toUpperCase(java.util.Locale.US);
            out.add(r);
        }
        return out;
    }

    // --- browse list HTML: <article>…</article> cards, 24 per page ----------

    static List<Row> list(String html, boolean seriesSite) {
        List<Row> out = new ArrayList<Row>();
        if (html == null) return out;
        String[] cards = Lk21Html.articles(html);
        for (String card : cards) {
            String href = Lk21Html.attr(card, "href");
            if (href.length() == 0) continue;
            String slug = href.startsWith("/") ? href.substring(1) : href;
            int cut = slug.indexOf('?');
            if (cut >= 0) slug = slug.substring(0, cut);
            if (slug.length() == 0) continue;

            Row r = new Row();
            r.slug = slug;
            if (seriesSite || card.indexOf("class=\"episode") >= 0) r.type = "series";
            r.title = Lk21Html.stripDecoded(Lk21Html.element(card, "h3", "poster-title"));
            if (r.title.length() == 0) {
                r.title = Lk21Html.stripDecoded(Lk21Html.attr(Lk21Html.elementOpen(card, "img"), "alt"));
            }
            r.year = digitsOnly(Lk21Html.stripDecoded(Lk21Html.element(card, "span", "datePublished")));
            String rating = Lk21Html.stripDecoded(Lk21Html.element(card, "span", "ratingValue"));
            if (rating.length() > 0) r.rating = rating;
            r.quality = qualityOf(card);
            String img = Lk21Html.elementOpen(card, "img");
            r.poster = Lk21Html.attr(img, "src");
            out.add(r);
        }
        return out;
    }

    // --- detail page: synopsis + rating --------------------------------------

    // Synopsis text from the detail page's <div class="synopsis …"> block.
    static String synopsis(String html) {
        if (html == null) return "";
        String block = Lk21Html.element(html, "div", "class=\"synopsis");
        if (block.length() == 0) block = Lk21Html.element(html, "div", "synopsis");
        if (block.length() == 0) return "";
        // element() may return the wrapping meta-info div; trim to the
        // synopsis block itself so prefixes like "Terbaru: …" drop out.
        int c = block.indexOf("class=\"synopsis");
        if (c > 0) {
            int open = block.lastIndexOf("<div", c);
            if (open >= 0) block = block.substring(open);
        }
        String s = Lk21Html.stripDecoded(block).trim();
        return s.length() > 600 ? s.substring(0, 600) + "\u2026" : s;
    }

    // "<span class=\"label label-HD\">HD</span>" on cards/detail pages.
    static String qualityOf(String html) {
        if (html == null) return "";
        String label = Lk21Html.stripDecoded(Lk21Html.element(html, "span", "label-")).trim();
        return label.length() <= 6 ? label.toUpperCase(java.util.Locale.US) : "";
    }

    // "<span class=\"rating-number\">8.2</span>" on the detail page.
    static String detailRating(String html) {
        if (html == null) return "";
        return Lk21Html.stripDecoded(Lk21Html.element(html, "span", "rating-number")).trim();
    }

    private static String oneDecimal(double v) {
        return String.valueOf(Math.round(v * 10.0) / 10.0);
    }

    private static String digitsOnly(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') b.append(c);
        }
        return b.length() >= 4 ? b.substring(0, 4) : b.toString();
    }

    // --- episode picker page: #season-data JSON + player ---------------------

    // One <Episode> per season/episode, ordered S then E. Empty when the page
    // has no season block (a plain film).
    static List<EpisodeRow> episodes(String html) {
        List<EpisodeRow> out = new ArrayList<EpisodeRow>();
        if (html == null) return out;
        String block = Lk21Html.element(html, "script", "\"season-data\"");
        if (block.length() == 0) return out;
        int a = block.indexOf('>');
        int b = block.lastIndexOf("</script>");
        if (a < 0 || b <= a) return out;
        String json = block.substring(a + 1, b);
        // Records are separated by "},{"; each carries s, episode_no, slug, title.
        String[] recs = json.split("\\}\\s*,\\s*\\{");
        for (String rec : recs) {
            String slug = Lk21Html.jsonStr(rec, "slug");
            if (slug.length() == 0) continue;
            int s = Lk21Html.num(rec, "s");
            int n = Lk21Html.num(rec, "episode_no");
            if (n <= 0) n = out.size() + 1;
            String title = Lk21Html.jsonStr(rec, "title");
            out.add(new EpisodeRow(s, n, slug, title));
        }
        out.sort(new Comparator<EpisodeRow>() {
            public int compare(EpisodeRow x, EpisodeRow y) {
                if (x.season != y.season) return x.season - y.season;
                return x.number - y.number;
            }
        });
        return out;
    }

    static final class EpisodeRow {
        final int season;
        final int number;
        final String slug;
        final String title;

        EpisodeRow(int season, int number, String slug, String title) {
            this.season = season;
            this.number = number;
            this.slug = slug;
            this.title = title == null ? "" : title;
        }

        Episode episode() {
            return new Episode(title, season, number, slug);
        }
    }

    // --- player plumbing -----------------------------------------------------

    // https://videonode.de/iframe3/<host>/<id> from a player-holder page.
    static String playerIframe(String html) {
        if (html == null) return "";
        String iframe = Lk21Html.element(html, "iframe", "main-player");
        String src = Lk21Html.attr(iframe, "src");
        if (src.length() > 0) return Lk21Html.decode(src);
        int at = html.indexOf("https://videonode.de/iframe3/");
        if (at < 0) return "";
        int e = at;
        while (e < html.length()) {
            char c = html.charAt(e);
            if (c == '"' || c == '\'' || c == '<' || c == '>' || c == ' ') break;
            e++;
        }
        return html.substring(at, e);
    }

    static String playerHost(String iframe) {
        return betweenPath(iframe, "/iframe3/", "/");
    }

    static String playerId(String iframe) {
        String rest = afterPath(iframe, "/iframe3/");
        int slash = rest.indexOf('/');
        if (slash < 0) return "";
        rest = rest.substring(slash + 1);
        int q = rest.indexOf('?');
        return q >= 0 ? rest.substring(0, q) : rest;
    }

    static String originOf(String url) {
        if (url == null) return "";
        int p = url.indexOf("://");
        if (p < 0) return "";
        int s = url.indexOf('/', p + 3);
        return s < 0 ? url : url.substring(0, s);
    }

    static String verifyUrl(String embedUrl) {
        if (embedUrl == null || embedUrl.length() == 0) return "";
        String origin = originOf(embedUrl);
        String slug = embedUrl;
        int q = slug.indexOf('?');
        if (q >= 0) slug = slug.substring(0, q);
        int slash = slug.lastIndexOf('/');
        if (slash >= 0) slug = slug.substring(slash + 1);
        if (origin.length() == 0 || slug.length() == 0) return "";
        return origin + "/verify/" + slug;
    }

    private static String betweenPath(String s, String open, String close) {
        if (s == null) return "";
        int a = s.indexOf(open);
        if (a < 0) return "";
        a += open.length();
        int b = s.indexOf(close, a);
        return b < 0 ? "" : s.substring(a, b);
    }

    private static String afterPath(String s, String open) {
        if (s == null) return "";
        int a = s.indexOf(open);
        return a < 0 ? "" : s.substring(a + open.length());
    }
}
