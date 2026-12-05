package com.leo.tinyplayer;

import android.util.Log;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.Locale;

// On-device loopback proxy: the native MediaPlayer/FFPlayer cannot do TLS, so it
// plays http://127.0.0.1:PORT/s?u=<https-url> and this proxy fetches the HTTPS
// stream (via Conscrypt) and pipes the bytes back as cleartext. Standalone: no LAN.
public class LocalProxy {

    private static LocalProxy instance;
    private ServerSocket server;
    private int port;

    public static synchronized LocalProxy start() {
        if (instance != null) return instance;
        try {
            final LocalProxy p = new LocalProxy();
            p.server = new ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"));
            p.port = p.server.getLocalPort();
            p.loop();
            instance = p;
            Log.e("TP", "LocalProxy on 127.0.0.1:" + p.port);
        } catch (Exception e) {
            Log.e("TP", "proxy start failed", e);
        }
        return instance;
    }

    public static LocalProxy get() {
        return instance;
    }

    public int port() {
        return port;
    }

    public String urlFor(String target) {
        try {
            return "http://127.0.0.1:" + port + "/s?u=" + URLEncoder.encode(target, "UTF-8");
        } catch (Exception e) {
            return null;
        }
    }

    private void loop() {
        Thread t = new Thread(new Runnable() {
            public void run() {
                while (true) {
                    try {
                        final Socket s = server.accept();
                        new Thread(new Runnable() {
                            public void run() { handle(s); }
                        }).start();
                    } catch (Exception e) {
                        break;
                    }
                }
            }
        });
        t.setDaemon(true);
        t.start();
    }

    private void handle(Socket s) {
        try {
            s.setSoTimeout(30000);
            InputStream in = s.getInputStream();
            String reqLine = readLine(in);
            if (reqLine == null) { s.close(); return; }
            String[] parts = reqLine.split(" ");
            String method = parts.length > 0 ? parts[0] : "GET";
            String path = parts.length > 1 ? parts[1] : "/";
            String range = null;
            String line;
            int hc = 0;
            while ((line = readLine(in)) != null && line.length() > 0 && hc++ < 64) {
                int c = line.indexOf(':');
                if (c > 0 && "range".equals(line.substring(0, c).trim().toLowerCase(Locale.US))) {
                    range = line.substring(c + 1).trim();
                }
            }
            String target = null;
            int qi = path.indexOf("u=");
            if (qi >= 0) target = URLDecoder.decode(path.substring(qi + 2), "UTF-8");
            if (target == null) { writeSimple(s, 400, "bad request"); return; }
            pipe(s, method, target, range);
        } catch (Exception e) {
            try { s.close(); } catch (Exception x) { }
        }
    }

    private void pipe(Socket s, String method, String target, String range) {
        HttpURLConnection c = null;
        OutputStream out = null;
        try {
            out = s.getOutputStream();
            URL u = new URL(target);
            int code = 0;
            for (int hop = 0; hop < 6; hop++) {
                c = (HttpURLConnection) u.openConnection();
                c.setConnectTimeout(15000);
                c.setReadTimeout(30000);
                c.setInstanceFollowRedirects(false);
                c.setRequestProperty("User-Agent", "Mozilla/5.0 TinyPlayer");
                if (range != null) c.setRequestProperty("Range", range);
                code = c.getResponseCode();
                if (code >= 300 && code < 400) {
                    String loc = c.getHeaderField("Location");
                    c.disconnect();
                    c = null;
                    if (loc == null) { writeSimple(s, 502, "bad redirect"); return; }
                    u = new URL(u, loc);
                    continue;
                }
                break;
            }
            if (c == null) { writeSimple(s, 502, "no upstream"); return; }

            long len = c.getContentLengthLong();
            String ctype = c.getContentType();
            String cr = c.getHeaderField("Content-Range");
            StringBuilder h = new StringBuilder();
            h.append("HTTP/1.1 ").append(code).append(' ')
                    .append(code == 206 ? "Partial Content" : "OK").append("\r\n");
            h.append("Content-Type: ").append(ctype == null ? "application/octet-stream" : ctype).append("\r\n");
            if (len >= 0) h.append("Content-Length: ").append(len).append("\r\n");
            if (cr != null) h.append("Content-Range: ").append(cr).append("\r\n");
            h.append("Accept-Ranges: bytes\r\n");
            h.append("Connection: close\r\n\r\n");
            out.write(h.toString().getBytes("UTF-8"));
            if (!"HEAD".equals(method)) {
                InputStream is = c.getInputStream();
                byte[] buf = new byte[65536];
                int n;
                while ((n = is.read(buf)) > 0) out.write(buf, 0, n);
                is.close();
            }
            out.flush();
        } catch (Exception e) {
            try { writeSimple(s, 502, "upstream error"); } catch (Exception x) { }
        } finally {
            if (c != null) c.disconnect();
            try { s.close(); } catch (Exception e) { }
        }
    }

    private static String readLine(InputStream in) throws IOException {
        StringBuilder sb = new StringBuilder();
        int ch;
        while ((ch = in.read()) != -1) {
            if (ch == '\n') break;
            if (ch != '\r') sb.append((char) ch);
            if (sb.length() > 8192) break;
        }
        if (ch == -1 && sb.length() == 0) return null;
        return sb.toString();
    }

    private static void writeSimple(Socket s, int code, String msg) throws IOException {
        String resp = "HTTP/1.1 " + code + " X\r\nContent-Type: text/plain\r\nContent-Length: "
                + msg.length() + "\r\nConnection: close\r\n\r\n" + msg;
        s.getOutputStream().write(resp.getBytes("UTF-8"));
        s.getOutputStream().flush();
        s.close();
    }
}
