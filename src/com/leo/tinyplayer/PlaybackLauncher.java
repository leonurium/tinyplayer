package com.leo.tinyplayer;

import android.app.Activity;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

import com.leo.tinyplayer.domain.model.Episode;
import com.leo.tinyplayer.domain.model.Item;
import com.leo.tinyplayer.domain.model.LastPlayed;
import com.leo.tinyplayer.domain.model.Playback;

// Presentation helper: resolves a title (or episode) off the UI thread and
// launches the player with the resulting loopback URL.
final class PlaybackLauncher {

    interface Callback {
        void onResolving(String message);

        void onError(String message);
    }

    private final Activity activity;
    private final App app;
    private final Handler ui = new Handler(Looper.getMainLooper());

    PlaybackLauncher(Activity activity) {
        this.activity = activity;
        this.app = (App) activity.getApplication();
    }

    void play(final Item item, final Episode episode, final Callback cb) {
        if (cb != null) cb.onResolving("Resolving \u201C" + item.title + "\u201D\u2026");
        new Thread(new Runnable() {
            public void run() {
                try {
                    final Playback pb = app.resolvePlayback().resolve(app.sourceFor(item), item, episode);
                    app.history().save(historyOf(item, episode));
                    ui.post(new Runnable() {
                        public void run() {
                            Intent i = new Intent(activity, PlayerActivity.class);
                            i.putExtra("url", pb.url);
                            i.putExtra("title", pb.title);
                            activity.startActivity(i);
                        }
                    });
                } catch (final Exception e) {
                    ui.post(new Runnable() {
                        public void run() {
                            if (cb != null) cb.onError("No stream: " + message(e));
                        }
                    });
                }
            }
        }).start();
    }

    static Intent episodesIntent(Activity from, Item item) {
        Intent i = new Intent(from, EpisodeActivity.class);
        i.putExtra("sourceKey", item.sourceKey);
        i.putExtra("id", item.id);
        i.putExtra("title", item.title);
        i.putExtra("poster", item.poster);
        return i;
    }

    static Item itemFrom(Intent intent) {
        Item it = new Item();
        it.sourceKey = intent.getStringExtra("sourceKey");
        it.id = intent.getStringExtra("id");
        it.title = intent.getStringExtra("title");
        it.poster = intent.getStringExtra("poster");
        it.series = true;
        return it;
    }

    private LastPlayed historyOf(Item item, Episode ep) {
        LastPlayed l = new LastPlayed();
        l.sourceKey = item.sourceKey;
        l.itemId = item.id;
        l.title = item.title;
        l.episodeFile = ep == null ? null : ep.file;
        l.episodeTitle = ep == null ? null : ep.label();
        return l;
    }

    static String message(Exception e) {
        String m = e.getMessage();
        return m == null ? e.getClass().getSimpleName() : m;
    }
}
