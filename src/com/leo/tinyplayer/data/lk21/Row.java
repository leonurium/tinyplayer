package com.leo.tinyplayer.data.lk21;

// Value object shared by the LK21 parsers: the handful of fields the app
// actually shows (poster, year, quality, rating, overview, type) plus the
// domain Item/Episode that carries them onwards.
final class Row {

    String type = "movie";   // movie | series
    String slug = "";
    String title = "";
    String year = "";
    String poster = "";
    String overview = "";
    String quality = "";
    double rating;
    String season = "";
    String episode = "";
    String stream = "";      // episode locator (series slug) or movie URL

    String display() {
        StringBuilder d = new StringBuilder(title);
        if (year.length() > 0 && title.indexOf("(" + year + ")") < 0) d.append(" (").append(year).append(')');
        if ("series".equals(type)) {
            if (season.length() > 0 || episode.length() > 0) {
                d.append(" [Series");
                if (season.length() > 0) d.append(' ').append(season);
                if (episode.length() > 0) d.append(' ').append(episode);
                d.append(']');
            }
        }
        if (quality.length() > 0) d.append(" [").append(quality).append(']');
        if (rating > 0) d.append(" [").append(rating).append(']');
        return d.toString();
    }

    com.leo.tinyplayer.domain.model.Item item(String sourceKey) {
        com.leo.tinyplayer.domain.model.Item it = new com.leo.tinyplayer.domain.model.Item();
        it.sourceKey = sourceKey;
        it.id = slug;
        it.title = title;
        it.year = year;
        it.overview = overview;
        it.poster = poster.length() == 0 ? null : poster;
        it.series = "series".equals(type);
        return it;
    }
}
