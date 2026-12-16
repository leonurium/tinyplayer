package com.leo.tinyplayer.domain.usecase;

import com.leo.tinyplayer.data.port.ContentSource;
import com.leo.tinyplayer.domain.model.BrowseKind;
import com.leo.tinyplayer.domain.model.Item;

import java.util.List;

// Use case: browse or search a content source. Runs synchronously; the
// caller executes it off the UI thread.
public final class BrowseTitles {
    public List<Item> browse(ContentSource source, BrowseKind kind, int page) throws Exception {
        return source.browse(kind, page);
    }

    public List<Item> search(ContentSource source, String query, int page) throws Exception {
        return source.search(query, page);
    }
}
