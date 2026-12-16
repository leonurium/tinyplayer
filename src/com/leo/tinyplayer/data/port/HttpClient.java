package com.leo.tinyplayer.data.port;

import java.util.Map;

// Port: plain HTTP GET. TLS is supplied by whichever TlsProvider is installed.
public interface HttpClient {
    String get(String url, Map<String, String> headers) throws Exception;
}
