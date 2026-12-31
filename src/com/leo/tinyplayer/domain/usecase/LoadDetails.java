package com.leo.tinyplayer.domain.usecase;

import com.leo.tinyplayer.data.port.ContentSource;
import com.leo.tinyplayer.domain.model.Item;

// Use case: enrich an item with description/rating the catalog list omits.
// Runs synchronously; the caller executes it off the UI thread.
public final class LoadDetails {
    public void load(ContentSource source, Item item) throws Exception {
        source.details(item);
    }
}
