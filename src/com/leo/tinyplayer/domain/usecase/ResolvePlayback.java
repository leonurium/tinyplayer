package com.leo.tinyplayer.domain.usecase;

import com.leo.tinyplayer.data.port.ContentSource;
import com.leo.tinyplayer.data.port.StreamProxy;
import com.leo.tinyplayer.domain.model.Episode;
import com.leo.tinyplayer.domain.model.Item;
import com.leo.tinyplayer.domain.model.Playback;

// Use case: resolve a title (or episode) to something the native player can
// open — an upstream URL bridged through the loopback proxy.
public final class ResolvePlayback {
    private final StreamProxy proxy;

    public ResolvePlayback(StreamProxy proxy) {
        this.proxy = proxy;
    }

    public Playback resolve(ContentSource source, Item item, Episode episode) throws Exception {
        String upstream = source.streamUrl(item, episode);
        if (upstream == null || upstream.length() == 0) throw new Exception("no stream");
        String local = proxy.localUrl(upstream);
        if (local == null) throw new Exception("proxy unavailable");
        String title = episode == null ? item.title : item.title + "  \u00B7  " + episode.label();
        return new Playback(title, local);
    }
}
