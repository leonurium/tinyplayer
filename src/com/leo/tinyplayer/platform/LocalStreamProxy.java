package com.leo.tinyplayer.platform;

import android.util.Log;

import com.leo.tinyplayer.data.port.StreamProxy;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.Locale;

// In-app loopback proxy implementing StreamProxy. The native MediaPlayer/FFPlayer
// cannot do TLS, so it opens http://127.0.0.1:PORT/s?u=<https-url> and this proxy
// fetches the HTTPS stream (via Conscrypt) and pipes the bytes back as cleartext.
//
// HLS: m3u8 playlists are rewritten so every child URI points back at this proxy
// (path-aware; masters and media playlists both live under /h?u=…). This lets the
// device play https HLS with no LAN helper and no external player.
public final class LocalStreamProxy implements StreamProxy {

    private static LocalStreamProxy instance;

    private final ServerSocket server;
    private final int port;

    private LocalStreamProxy(ServerSocket s) {
        this.server = s;
        this.port = s.getLocalPort();
    }

    public static synchronized LocalStreamProxy start() {
        if (instance != null) return instance;
        try {
            ServerSocket s = new ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"));
            instance = new LocalStreamProxy(s);
            instance.loop();
            Log.e("TP", "LocalStreamProxy on 127.0.0.1:" + instance.port);
        } catch (Exception e) {
            Log.e("TP", "proxy start failed", e);
        }
        return instance;
    }

    public static LocalStreamProxy get() {
        return instance;
    }

    @Override
    public int port() {
        return port;
    }

    @Override
    public String localUrl(String upstream) {
        // Keep a real extension on the path: Android's MediaPlayer sniffs HLS by
        // a .m3u8 path suffix, so that must survive the loopback hop.
        String lower = upstream.split("\\?")[0].toLowerCase(Locale.US);
        String route;
        if (lower.endsWith(".m3u8") || lower.endsWith(".m3u")) route = "/hls/playlist.m3u8";
        else if (lower.endsWith(".ts")) route = "/seg/segment.ts";
        else if (lower.endsWith(".m4s")) route = "/seg/segment.m4s";
        else route = "/s";
        return localUrlFor(route, upstream);
    }

    private String localUrlFor(String route, String upstream) {
        try {
            return "http://127.0.0.1:" + port + route + "?u=" + URLEncoder.encode(upstream, "UTF-8");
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
                        Thread h = new Thread(new Runnable() {
                            public void run() {
                                handle(s);
                            }
                        });
                        h.setDaemon(true);
                        h.start();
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
            if (reqLine == null) {
                s.close();
                return;
            }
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
            String target = targetOf(path);
            if (target == null) {
                writeSimple(s, 400, "bad request");
                return;
            }
            pipe(s, method, path, target, range);
        } catch (Exception e) {
            try {
                s.close();
            } catch (Exception x) {
            }
        }
    }

    private void pipe(Socket s, String method, String path, String target, String range) {
        HttpUpstream.Response r = null;
        try {
            OutputStream out = s.getOutputStream();
            r = HttpUpstream.open(target, range);
            if (r == null) {
                writeSimple(s, 502, "no upstream");
                return;
            }

            String ctype = r.contentType;
            boolean head = "HEAD".equals(method);
            boolean playlist = isPlaylist(target, ctype);
            if (!playlist && r.contentLength < 0 && r.chunked && "text".equals(prefixOf(ctype))) {
                playlist = true;
            }

            if (playlist) {
                byte[] body = readAll(r.body);
                String text = new String(body, "UTF-8");
                if (text.indexOf("#EXTM3U") < 0) {
                    // Not actually an HLS playlist; pass the bytes through untouched.
                    writeHeaders(out, r.code == 0 ? 200 : r.code,
                            ctype == null ? "application/octet-stream" : ctype, body.length, null);
                    if (!head) out.write(body);
                    out.flush();
                    return;
                }
                byte[] rewritten = PlaylistRewriter.rewrite(text, target, this::localPlaylistChildUrl)
                        .getBytes("UTF-8");
                writeHeaders(out, 200, "application/vnd.apple.mpegurl", rewritten.length, null);
                if (!head) out.write(rewritten);
                out.flush();
                return;
            }

            writeHeaders(out, r.code, segmentType(path, ctype), r.contentLength, r.contentRange);
            if (!head) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = r.body.read(buf)) > 0) out.write(buf, 0, n);
            }
            out.flush();
        } catch (Exception e) {
            Log.e("TP", "pipe error: " + e.getMessage());
            try {
                writeSimple(s, 502, "upstream error");
            } catch (Exception x) {
            }
        } finally {
            if (r != null && r.body != null) {
                try {
                    r.body.close();
                } catch (Exception e) {
                }
            }
            try {
                s.close();
            } catch (Exception e) {
            }
        }
    }

    private static String prefixOf(String ctype) {
        if (ctype == null) return "";
        int slash = ctype.indexOf('/');
        return slash > 0 ? ctype.substring(0, slash).toLowerCase(Locale.US) : "";
    }

    // Path form: /s?u=… or /h?u=… — both map to the decoded upstream URL.
    private static String targetOf(String path) {
        int qi = path.indexOf("u=");
        if (qi < 0) return null;
        try {
            return URLDecoder.decode(path.substring(qi + 2), "UTF-8");
        } catch (Exception e) {
            return null;
        }
    }

    // Rewritten child URIs (playlists or segments) keep their extension so
    // MediaPlayer resolves them correctly through the loopback hop. Streams with
    // obfuscated segment extensions (LK21 serves MPEG-TS as .pict) are routed
    // under .ts so the player's HLS path treats them as TS segments.
    private String localPlaylistChildUrl(String absolute) {
        String lower = absolute.split("\\?")[0].toLowerCase(Locale.US);
        if (!(lower.endsWith(".m3u8") || lower.endsWith(".m3u")
                || lower.endsWith(".ts") || lower.endsWith(".m4s"))) {
            String local = localUrlFor("/seg/segment.ts", absolute);
            if (local != null) return local;
        }
        String local = localUrl(absolute);
        return local == null ? absolute : local;
    }

    private static String segmentType(String path, String ctype) {
        String route = path.split("\\?")[0];
        if ("/seg/segment.ts".equals(route)) return "video/mp2t";
        if ("/seg/segment.m4s".equals(route)) return "video/iso.segment";
        return ctype == null ? "application/octet-stream" : ctype;
    }

    private static boolean isPlaylist(String url, String ctype) {
        String u = url.split("\\?")[0].toLowerCase(Locale.US);
        if (u.endsWith(".m3u8") || u.endsWith(".m3u")) return true;
        if (ctype != null && ctype.toLowerCase(Locale.US).contains("mpegurl")) return true;
        return false;
    }

    private static void writeHeaders(OutputStream out, int code, String ctype, long len, String cr)
            throws IOException {
        StringBuilder h = new StringBuilder();
        h.append("HTTP/1.1 ").append(code).append(' ')
                .append(code == 206 ? "Partial Content" : "OK").append("\r\n");
        h.append("Content-Type: ").append(ctype).append("\r\n");
        if (len >= 0) h.append("Content-Length: ").append(len).append("\r\n");
        if (cr != null) h.append("Content-Range: ").append(cr).append("\r\n");
        h.append("Accept-Ranges: bytes\r\n");
        h.append("Connection: close\r\n\r\n");
        out.write(h.toString().getBytes("UTF-8"));
    }

    private static byte[] readAll(InputStream is) throws IOException {
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
        return bos.toByteArray();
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
