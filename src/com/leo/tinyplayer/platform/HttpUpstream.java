package com.leo.tinyplayer.platform;

import android.util.Log;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

// Minimal HTTP/1.1 GET client for the proxy's upstream leg.
//
// Why not HttpURLConnection: this device advertises a global IPv6 address with no
// working IPv6 route, so a dual-stack host stalls ~12s on the AAAA attempt before
// falling back to IPv4 — past the player's 10s socket timeout. Android ignores
// java.net.preferIPv4Stack. So we resolve the host ourselves, connect the TCP
// socket straight to its IPv4 address, and layer Conscrypt TLS with the REAL
// hostname (valid SNI + certificate), skipping the dead IPv6 path entirely.
final class HttpUpstream {

    static final class Response {
        int code;
        String contentType;
        String location;
        long contentLength = -1;
        String contentRange;
        boolean chunked;
        InputStream body;
    }

    private static final int MAX_REDIRECTS = 6;

    private HttpUpstream() {
    }

    // Opens `url` (following redirects) and returns response headers with a live
    // body stream, or null if nothing could be reached.
    static Response open(String url, String range) {
        String current = url;
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            Response r = once(current, range);
            if (r == null) return null;
            if (r.code >= 300 && r.code < 400 && r.location != null) {
                current = resolve(current, r.location);
                closeQuietly(r.body);
                continue;
            }
            return r;
        }
        return null;
    }

    private static Response once(String url, String range) {
        Socket socket = null;
        try {
            URL u = new URL(url);
            boolean tls = "https".equalsIgnoreCase(u.getProtocol());
            int port = u.getPort() > 0 ? u.getPort() : (tls ? 443 : 80);
            String host = u.getHost();

            socket = new Socket();
            InetAddress target = ipv4(host);
            socket.connect(new InetSocketAddress(target != null ? target : InetAddress.getByName(host), port), 6000);
            socket.setSoTimeout(8000);

            Socket io = socket;
            if (tls) {
                SSLSocketFactory f = (SSLSocketFactory) SSLSocketFactory.getDefault();
                SSLSocket ssl = (SSLSocket) f.createSocket(socket, host, port, true);
                ssl.setSoTimeout(8000);
                ssl.startHandshake();
                io = ssl;
            }

            String path = u.getFile().length() == 0 ? "/" : u.getFile();
            StringBuilder req = new StringBuilder();
            req.append("GET ").append(path).append(" HTTP/1.1\r\n");
            req.append("Host: ").append(u.getPort() > 0 ? host + ":" + u.getPort() : host).append("\r\n");
            req.append("User-Agent: Mozilla/5.0 TinyPlayer\r\n");
            req.append("Accept: */*\r\n");
            req.append("Accept-Encoding: identity\r\n");
            req.append("Connection: close\r\n");
            if (range != null) req.append("Range: ").append(range).append("\r\n");
            req.append("\r\n");

            OutputStream out = io.getOutputStream();
            out.write(req.toString().getBytes("UTF-8"));
            out.flush();

            InputStream in = new BufferedInputStream(io.getInputStream(), 16384);
            String status = readLine(in);
            if (status == null) return null;
            Response r = new Response();
            r.code = parseCode(status);

            Map<String, String> headers = new LinkedHashMap<String, String>();
            String line;
            while ((line = readLine(in)) != null && line.length() > 0) {
                int c = line.indexOf(':');
                if (c > 0) headers.put(line.substring(0, c).trim().toLowerCase(Locale.US),
                        line.substring(c + 1).trim());
            }
            r.contentType = headers.get("content-type");
            r.location = headers.get("location");
            r.contentRange = headers.get("content-range");
            String te = headers.get("transfer-encoding");
            r.chunked = te != null && te.toLowerCase(Locale.US).contains("chunked");
            String cl = headers.get("content-length");
            if (cl != null) {
                try {
                    r.contentLength = Long.parseLong(cl);
                } catch (NumberFormatException e) {
                }
            }
            r.body = r.chunked ? new ChunkedStream(in) : in;
            return r;
        } catch (Exception e) {
            Log.e("TP", "upstream open failed: " + e.getMessage() + " -> " + url);
            closeQuietly(socket);
            return null;
        }
    }

    private static InetAddress ipv4(String host) {
        try {
            for (InetAddress a : InetAddress.getAllByName(host)) {
                if (a instanceof Inet4Address) return a;
            }
        } catch (Exception e) {
        }
        return null;
    }

    private static String resolve(String base, String ref) {
        try {
            return new URL(new URL(base), ref).toString();
        } catch (Exception e) {
            return ref;
        }
    }

    private static int parseCode(String status) {
        String[] p = status.split(" ");
        if (p.length >= 2) {
            try {
                return Integer.parseInt(p[1]);
            } catch (NumberFormatException e) {
            }
        }
        return 0;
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

    private static void closeQuietly(java.io.Closeable c) {
        if (c == null) return;
        try {
            c.close();
        } catch (Exception e) {
        }
    }

    // Decodes HTTP/1.1 chunked transfer encoding back into a plain byte stream.
    private static final class ChunkedStream extends InputStream {
        private final InputStream in;
        private long remaining;
        private boolean done;

        ChunkedStream(InputStream in) {
            this.in = in;
        }

        @Override
        public int read() throws IOException {
            byte[] one = new byte[1];
            int n = read(one, 0, 1);
            return n < 0 ? -1 : (one[0] & 0xFF);
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            if (done) return -1;
            if (remaining == 0) {
                String sizeLine = readLine(in);
                if (sizeLine == null) {
                    done = true;
                    return -1;
                }
                int semi = sizeLine.indexOf(';');
                if (semi >= 0) sizeLine = sizeLine.substring(0, semi);
                sizeLine = sizeLine.trim();
                if (sizeLine.length() == 0) return read(b, off, len);
                try {
                    remaining = Long.parseLong(sizeLine, 16);
                } catch (NumberFormatException e) {
                    done = true;
                    return -1;
                }
                if (remaining == 0) {
                    done = true; // trailing headers ignored
                    return -1;
                }
            }
            int want = (int) Math.min(len, remaining);
            int n = in.read(b, off, want);
            if (n < 0) {
                done = true;
                return -1;
            }
            remaining -= n;
            if (remaining == 0) readLine(in); // consume CRLF after chunk
            return n;
        }
    }
}
