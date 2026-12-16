package com.leo.tinyplayer.data.port;

import com.leo.tinyplayer.domain.model.LastPlayed;

// Port: remember the most recently played title for "Continue".
public interface History {
    LastPlayed load();

    void save(LastPlayed last);
}
