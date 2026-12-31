package com.leo.tinyplayer.domain.model;

// The ways a catalog can be browsed. Adapters map these onto their own queries.
public enum BrowseKind {
    POPULAR,
    LATEST,
    RATED,
    TV,
    SEARCH
}
