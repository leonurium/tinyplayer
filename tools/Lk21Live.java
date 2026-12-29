package com.leo.tinyplayer.data.lk21;

import com.leo.tinyplayer.data.net.HttpUrlClient;
import com.leo.tinyplayer.data.port.HttpClient;
import com.leo.tinyplayer.domain.model.BrowseKind;
import com.leo.tinyplayer.domain.model.Episode;
import com.leo.tinyplayer.domain.model.Item;

import java.util.List;
import java.util.Map;

// Live end-to-end proof over the real network (no fixtures): search -> detail
// -> stream for a film and a series episode. Run: tools/run-lk21-live.sh
public final class Lk21Live {
    public static void main(String[] args) throws Exception {
        HttpClient http = new HttpUrlClient();
        Lk21ContentSource src = new Lk21ContentSource(http);

        List<Item> res = src.search("avengers endgame", 1);
        System.out.println("search hits: " + res.size());
        if (res.isEmpty()) throw new Exception("search returned nothing");
        Item movie = res.get(0);
        System.out.println("movie: " + movie.id + " | " + movie.title + " | " + movie.year);
        String m = src.streamUrl(movie, null);
        System.out.println("movie stream: " + m);
        if (!m.contains(".m3u8")) throw new Exception("movie stream not HLS");

        List<Item> tv = src.search("family register", 1);
        System.out.println("series hits: " + tv.size());
        if (tv.isEmpty()) throw new Exception("series search returned nothing");
        Item show = tv.get(0);
        List<Episode> eps = src.episodes(show);
        System.out.println("episodes: " + eps.size() + " first=" + (eps.isEmpty() ? "-" : eps.get(0).label()));
        if (eps.isEmpty()) throw new Exception("no episodes");
        String ep = src.streamUrl(show, eps.get(0));
        System.out.println("episode stream: " + ep);
        if (!ep.contains(".m3u8")) throw new Exception("episode stream not HLS");

        List<Item> latest = src.browse(BrowseKind.POPULAR, 1);
        System.out.println("popular rows: " + latest.size()
                + " first=" + (latest.isEmpty() ? "-" : latest.get(0).title));
        if (latest.isEmpty()) throw new Exception("browse returned nothing");

        List<Item> tvTab = src.browse(BrowseKind.TV, 1);
        System.out.println("tv rows: " + tvTab.size()
                + " first=" + (tvTab.isEmpty() ? "-" : tvTab.get(0).title));
        if (tvTab.isEmpty() || !tvTab.get(0).series) throw new Exception("TV browse not marked series");
        Item tvShow = tvTab.get(0);
        List<Episode> tvEps = src.episodes(tvShow);
        System.out.println("tv first episodes: " + tvEps.size()
                + " first=" + (tvEps.isEmpty() ? "-" : tvEps.get(0).label()));
        if (tvEps.isEmpty()) throw new Exception("TV browse item had no episodes");
        String tvStream = src.streamUrl(tvShow, tvEps.get(0));
        System.out.println("tv first stream: " + tvStream);
        if (!tvStream.contains(".m3u8")) throw new Exception("TV episode stream not HLS");
        System.out.println("LIVE OK");
    }
}
