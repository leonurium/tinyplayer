package com.leo.tinyplayer.data.lk21;

import com.leo.tinyplayer.domain.model.Item;

// Value object shared by the LK21 parsers: the fields the catalog shows.
final class Row {

    String type = "movie";   // movie | series
    String slug = "";
    String title = "";
    String year = "";
    String rating = "";
    String quality = "";
    String poster = "";

    Item item(String sourceKey) {
        Item it = new Item();
        it.sourceKey = sourceKey;
        it.id = slug;
        it.title = title;
        it.year = year;
        it.rating = rating;
        it.quality = quality;
        it.poster = poster.length() == 0 ? null : poster;
        it.series = "series".equals(type);
        return it;
    }
}
