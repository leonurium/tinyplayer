package com.leo.tinyplayer.data.port;

import java.util.Map;

// Port: plain HTTP GET/POST. TLS is supplied by whichever TlsProvider is
// installed (Conscrypt on the device).
public interface HttpClient {
    String get(String url, Map<String, String> headers) throws Exception;

    // application/x-www-form-urlencoded body; adapters without POST support
    // may throw UnsupportedOperationException.
    String post(String url, String body, Map<String, String> headers) throws Exception;
}
