package com.leo.tinyplayer.domain.usecase;

import com.leo.tinyplayer.data.port.ContentSource;
import com.leo.tinyplayer.domain.model.Episode;
import com.leo.tinyplayer.domain.model.Item;

import java.util.List;

// Use case: list the episodes of a multi-file title.
public final class ListEpisodes {
    public List<Episode> list(ContentSource source, Item item) throws Exception {
        return source.episodes(item);
    }
}
