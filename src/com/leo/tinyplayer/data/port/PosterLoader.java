package com.leo.tinyplayer.data.port;

import android.widget.ImageView;

// Port: async, byte-bounded poster loading into a recycled view.
public interface PosterLoader {
    void load(String url, ImageView view);
}
