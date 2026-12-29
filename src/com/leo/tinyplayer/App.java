package com.leo.tinyplayer;

import android.app.Application;
import android.content.SharedPreferences;

import com.leo.tinyplayer.data.archive.ArchiveContentSource;
import com.leo.tinyplayer.data.image.LruPosterLoader;
import com.leo.tinyplayer.data.lk21.Lk21ContentSource;
import com.leo.tinyplayer.data.mediaserver.MediaLibrarySource;
import com.leo.tinyplayer.data.net.ConscryptTls;
import com.leo.tinyplayer.data.net.HttpUrlClient;
import com.leo.tinyplayer.data.port.ContentSource;
import com.leo.tinyplayer.data.samples.SamplesContentSource;
import com.leo.tinyplayer.data.port.History;
import com.leo.tinyplayer.data.port.HttpClient;
import com.leo.tinyplayer.data.port.PosterLoader;
import com.leo.tinyplayer.data.store.PrefsHistory;
import com.leo.tinyplayer.domain.usecase.BrowseTitles;
import com.leo.tinyplayer.domain.usecase.ListEpisodes;
import com.leo.tinyplayer.domain.usecase.ResolvePlayback;
import com.leo.tinyplayer.platform.LocalStreamProxy;

// Composition root. Builds the object graph once — one place that knows the
// concrete adapters, leaving activities/use cases depending only on ports.
public final class App extends Application {

    private static final String PREF = "tinyplayer";
    private static final String KEY_SOURCE = "source";
    private static final String KEY_LIBRARY_BASE = "library.base";

    private HttpClient http;
    private PosterLoader posters;
    private History history;
    private ContentSource archive;
    private ContentSource samples;
    private ContentSource lk21;
    private SharedPreferences prefs;

    private final BrowseTitles browseTitles = new BrowseTitles();
    private final ListEpisodes listEpisodes = new ListEpisodes();
    private ResolvePlayback resolvePlayback;

    @Override
    public void onCreate() {
        super.onCreate();
        new ConscryptTls().ensure();
        LocalStreamProxy.start();

        prefs = getSharedPreferences(PREF, MODE_PRIVATE);
        http = new HttpUrlClient();
        posters = new LruPosterLoader();
        history = new PrefsHistory(this);
        archive = new ArchiveContentSource(http);
        samples = new SamplesContentSource(http);
        lk21 = new Lk21ContentSource(http);
        resolvePlayback = new ResolvePlayback(LocalStreamProxy.get());
    }

    public HttpClient http() {
        return http;
    }

    public PosterLoader posters() {
        return posters;
    }

    public History history() {
        return history;
    }

    public BrowseTitles browseTitles() {
        return browseTitles;
    }

    public ListEpisodes listEpisodes() {
        return listEpisodes;
    }

    public ResolvePlayback resolvePlayback() {
        return resolvePlayback;
    }

    // --- source selection -------------------------------------------------

    public String libraryBase() {
        return prefs.getString(KEY_LIBRARY_BASE, "");
    }

    public void setLibraryBase(String base) {
        prefs.edit().putString(KEY_LIBRARY_BASE, base == null ? "" : base.trim()).apply();
    }

    // "archive" (default), "library", or "samples".
    public String sourceKey() {
        String k = prefs.getString(KEY_SOURCE, "archive");
        if ("library".equals(k) && libraryBase().length() == 0) return "archive";
        return k;
    }

    public void setSourceKey(String key) {
        prefs.edit().putString(KEY_SOURCE, key).apply();
    }

    public ContentSource source() {
        String key = sourceKey();
        if ("library".equals(key)) return new MediaLibrarySource(http, libraryBase());
        if ("samples".equals(key)) return samples;
        if ("lk21".equals(key)) return lk21;
        return archive;
    }
}
