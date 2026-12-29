package com.leo.tinyplayer.data.store;

import android.content.Context;
import android.content.SharedPreferences;

import com.leo.tinyplayer.data.port.History;
import com.leo.tinyplayer.domain.model.LastPlayed;

// History adapter: a single last-played record in SharedPreferences.
public final class PrefsHistory implements History {

    private static final String PREF = "tinyplayer";
    private final SharedPreferences prefs;

    public PrefsHistory(Context ctx) {
        this.prefs = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    @Override
    public LastPlayed load() {
        String id = prefs.getString("last.item", null);
        if (id == null) return null;
        LastPlayed l = new LastPlayed();
        l.sourceKey = prefs.getString("last.source", "");
        l.itemId = id;
        l.title = prefs.getString("last.title", "");
        l.episodeFile = prefs.getString("last.ep", null);
        l.episodeTitle = prefs.getString("last.epTitle", null);
        return l;
    }

    @Override
    public void save(LastPlayed l) {
        if (l == null) return;
        prefs.edit()
                .putString("last.source", l.sourceKey)
                .putString("last.item", l.itemId)
                .putString("last.title", l.title)
                .putString("last.ep", l.episodeFile)
                .putString("last.epTitle", l.episodeTitle)
                .apply();
    }
}
