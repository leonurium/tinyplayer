package com.leo.tinyplayer.data.samples;

import com.leo.tinyplayer.data.port.ContentSource;
import com.leo.tinyplayer.data.port.HttpClient;
import com.leo.tinyplayer.domain.model.BrowseKind;
import com.leo.tinyplayer.domain.model.Episode;
import com.leo.tinyplayer.domain.model.Item;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

// ContentSource adapter for a small set of free / public-domain test clips.
// Purpose: verify the whole playback path (proxy, HLS rewrite, hardware decode)
// on any network, without depending on a third-party catalog's availability.
// All clips are freely licensed (CC0 / CC-BY) sample media.
public final class SamplesContentSource implements ContentSource {

    private static final class Sample {
        final String id;
        final String title;
        final String year;
        final String overview;
        final String url;

        Sample(String id, String title, String year, String overview, String url) {
            this.id = id;
            this.title = title;
            this.year = year;
            this.overview = overview;
            this.url = url;
        }
    }

    // MP4 samples + HLS samples so the playlist rewrite path is exercised too.
    // URLs verified reachable; all freely licensed test media.
    private static final Sample[] SAMPLES = {
            new Sample("bbb-mp4",
                    "Big Buck Bunny (MP4)",
                    "2008",
                    "Blender open movie, progressive MP4. Verifies HTTP range streaming.",
                    "https://media.w3.org/2010/05/bunny/trailer.mp4"),
            new Sample("flower",
                    "Flower (CC0)",
                    "2016",
                    "Short CC0 clip from MDN. Smallest possible playback check.",
                    "https://interactive-examples.mdn.mozilla.net/media/cc0-videos/flower.mp4"),
            new Sample("sintel",
                    "Sintel (MP4)",
                    "2010",
                    "Blender open movie, progressive MP4.",
                    "https://media.w3.org/2010/05/sintel/trailer.mp4"),
            new Sample("hls-mux",
                    "Big Buck Bunny (HLS)",
                    "2008",
                    "HLS stream (mux test server). Verifies playlist rewriting through the loopback proxy.",
                    "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8"),
            new Sample("hls-apple",
                    "BipBop (HLS)",
                    "2010",
                    "Apple HLS reference stream. Verifies master-playlist rewriting.",
                    "https://devstreaming-cdn.apple.com/videos/streaming/examples/img_bipbop_adv_example_fmp4/master.m3u8"),
    };

    private final HttpClient http;

    public SamplesContentSource(HttpClient http) {
        this.http = http;
    }

    @Override
    public String key() {
        return "samples";
    }

    @Override
    public String label() {
        return "Samples (free test clips)";
    }

    @Override
    public List<Item> browse(BrowseKind kind, int page) {
        List<Item> out = new ArrayList<Item>();
        for (Sample s : SAMPLES) out.add(toItem(s));
        return out;
    }

    @Override
    public List<Item> search(String query, int page) {
        String q = query.toLowerCase();
        List<Item> out = new ArrayList<Item>();
        for (Sample s : SAMPLES) {
            if (s.title.toLowerCase().contains(q)) out.add(toItem(s));
        }
        return out;
    }

    @Override
    public List<Episode> episodes(Item item) {
        return Collections.emptyList();
    }

    @Override
    public String streamUrl(Item item, Episode episode) throws Exception {
        for (Sample s : SAMPLES) {
            if (s.id.equals(item.id)) return s.url;
        }
        throw new Exception("unknown sample");
    }

    private Item toItem(Sample s) {
        Item it = new Item();
        it.sourceKey = key();
        it.id = s.id;
        it.title = s.title;
        it.year = s.year;
        it.overview = s.overview;
        it.poster = null;
        it.series = false;
        return it;
    }
}
