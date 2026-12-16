package com.leo.tinyplayer.domain.model;

// The ways a catalog can be browsed. Adapters map these onto their own queries.
public enum BrowseKind {
    POPULAR("Popular"),
    LATEST("Latest"),
    RATED("Top rated"),
    TV("Classic TV"),
    SEARCH("Search");

    public final String label;

    BrowseKind(String label) {
        this.label = label;
    }
}
