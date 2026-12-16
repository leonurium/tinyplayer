package com.leo.tinyplayer.domain.model;

// Result of resolving a title for playback: a title plus a device-playable URL
// (always a loopback http URL produced by the stream proxy).
public final class Playback {
    public final String title;
    public final String url;

    public Playback(String title, String url) {
        this.title = title;
        this.url = url;
    }
}
