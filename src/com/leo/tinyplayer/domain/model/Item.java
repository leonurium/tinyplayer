package com.leo.tinyplayer.domain.model;

// Entity: a catalog entry (a film or a series) from any content source.
public final class Item {
    public String sourceKey = "";
    public String id = "";
    public String title = "";
    public String year = "";
    public String overview = "";
    public String poster;   // absolute URL or null
    public boolean series;  // collection says TV/series
}
