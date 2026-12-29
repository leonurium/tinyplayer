package com.leo.tinyplayer.domain.model;

// Snapshot of the most recent title, used by "Continue".
public final class LastPlayed {
    public String sourceKey = "";
    public String itemId = "";
    public String title = "";
    public String episodeFile;   // null for a film
    public String episodeTitle;  // null for a film
}
