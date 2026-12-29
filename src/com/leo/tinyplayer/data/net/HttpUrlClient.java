package com.leo.tinyplayer.data.net;

import com.leo.tinyplayer.data.port.HttpClient;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Map;

// HttpClient adapter over HttpURLConnection. Uses whatever default SSLSocketFactory
// the TlsProvider installed (Conscrypt on this device).
public final class HttpUrlClient implements HttpClient {

    @Override
    public String get(String url, Map<String, String> headers) throws Exception {
        return request("GET", url, null, headers);
    }

    @Override
    public String post(String url, String body, Map<String, String> headers) throws Exception {
        return request("POST", url, body == null ? "" : body, headers);
    }

    private String request(String method, String url, String body, Map<String, String> headers)
            throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setInstanceFollowRedirects(true);
            c.setConnectTimeout(8000);
            c.setReadTimeout(12000);
            c.setRequestMethod(method);
            if (headers == null || !headers.containsKey("Accept")) {
                c.setRequestProperty("Accept", "application/json");
            }
            if (headers != null) {
                for (Map.Entry<String, String> e : headers.entrySet()) {
                    c.setRequestProperty(e.getKey(), e.getValue());
                }
            }
            if ("POST".equals(method)) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
                OutputStream os = c.getOutputStream();
                os.write(body.getBytes("UTF-8"));
                os.close();
            }
            int code = c.getResponseCode();
            if (code / 100 != 2) throw new Exception("HTTP " + code);
            BufferedReader r = new BufferedReader(
                    new InputStreamReader(c.getInputStream(), "UTF-8"));
            StringBuilder sb = new StringBuilder();
            char[] buf = new char[4096];
            int n;
            while ((n = r.read(buf)) > 0) sb.append(buf, 0, n);
            r.close();
            return sb.toString();
        } finally {
            c.disconnect();
        }
    }
}
