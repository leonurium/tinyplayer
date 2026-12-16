package com.leo.tinyplayer.data.port;

import com.leo.tinyplayer.domain.model.BrowseKind;
import com.leo.tinyplayer.domain.model.Episode;
import com.leo.tinyplayer.domain.model.Item;

import java.util.List;

// Port: a lawful content provider. Each implementation maps one external
// library (Internet Archive, a personal media server, …) onto the domain.
public interface ContentSource {
    String key();

    String label();

    List<Item> browse(BrowseKind kind, int page) throws Exception;

    List<Item> search(String query, int page) throws Exception;

    // Multi-file titles (e.g. classic TV) yield episodes; single-video titles
    // return an empty list and are played as a film.
    List<Episode> episodes(Item item) throws Exception;

    // Upstream (https) URL for the item, or a specific episode when non-null.
    String streamUrl(Item item, Episode episode) throws Exception;
}
