package com.leo.tinyplayer.data.port;

// Port: expose an upstream (https) URL to the native player as a device-playable
// loopback http URL. Implemented by the in-app stream proxy.
public interface StreamProxy {
    String localUrl(String upstream);

    int port();
}
