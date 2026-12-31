package com.leo.tinyplayer.data.fallback;

import com.leo.tinyplayer.data.port.ContentSource;
import com.leo.tinyplayer.domain.model.BrowseKind;
import com.leo.tinyplayer.domain.model.Episode;
import com.leo.tinyplayer.domain.model.Item;

import java.util.List;

// ContentSource composite: serves primary (LK21) and transparently falls back
// to another adapter when the primary errors or yields no catalog rows.
// Episodes/streams dispatch by each item's own sourceKey so fallback rows keep
// working even though the UI holds a single ContentSource.
public final class FallbackContentSource implements ContentSource {

    private final ContentSource primary;
    private final ContentSource fallback;

    public FallbackContentSource(ContentSource primary, ContentSource fallback) {
        this.primary = primary;
        this.fallback = fallback;
    }

    @Override
    public String key() {
        return primary.key();
    }

    @Override
    public List<Item> browse(BrowseKind kind, int page) throws Exception {
        try {
            List<Item> rows = primary.browse(kind, page);
            if (rows != null && !rows.isEmpty()) return rows;
        } catch (Exception ignore) {
        }
        return fallback.browse(kind, page);
    }

    @Override
    public List<Item> search(String query, int page) throws Exception {
        try {
            List<Item> rows = primary.search(query, page);
            if (rows != null && !rows.isEmpty()) return rows;
        } catch (Exception ignore) {
        }
        return fallback.search(query, page);
    }

    @Override
    public void details(Item item) throws Exception {
        if (item == null) return;
        ownerOf(item).details(item);
    }

    @Override
    public List<Episode> episodes(Item item) throws Exception {
        return ownerOf(item).episodes(item);
    }

    @Override
    public String streamUrl(Item item, Episode episode) throws Exception {
        return ownerOf(item).streamUrl(item, episode);
    }

    private ContentSource ownerOf(Item item) {
        if (item != null && fallback.key().equals(item.sourceKey)) return fallback;
        return primary;
    }
}
