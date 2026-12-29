package com.leo.tinyplayer.data.port;

// Port: install a modern TLS stack before any HTTPS call.
public interface TlsProvider {
    void ensure();
}
