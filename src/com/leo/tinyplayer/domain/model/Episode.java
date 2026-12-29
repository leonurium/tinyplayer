package com.leo.tinyplayer.domain.model;

// Entity: one playable episode of a series. For a plain film there are no episodes.
public final class Episode {
    public final String title;
    public final int season;
    public final int number;
    public final String file; // source-specific locator (file name or absolute URL)

    public Episode(String title, int season, int number, String file) {
        this.title = title == null ? "" : title;
        this.season = season;
        this.number = number;
        this.file = file;
    }

    public String label() {
        if (season > 0 && number > 0) {
            return "S" + two(season) + "E" + two(number) + "  " + title;
        }
        return title.length() > 0 ? title : "Episode";
    }

    // A label-only episode (e.g. restored from history) without a season/number.
    public static Episode ofTitle(String label, String file) {
        return new Episode(label, 0, 0, file);
    }

    private static String two(int n) {
        return n < 10 ? "0" + n : String.valueOf(n);
    }
}
