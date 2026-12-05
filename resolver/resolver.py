#!/usr/bin/env python3
"""
TinyPlayer LAN gateway.

The projector's TLS stack (Rockchip FFPlayer + Android 7 libcore) cannot
negotiate modern HTTPS, so the device talks ONLY cleartext HTTP to this helper.
This helper runs where HTTPS works (your Mac/Pi) and fronts everything:

  GET /t?path=<tmdb api path>&page=1[&query=...]   -> TMDB JSON (key kept here)
  GET /i?p=/poster.jpg                              -> TMDB poster bytes
  GET /resolve?tmdb=<id>&type=<movie|tv>&season=&episode=
                                                    -> {"sources":[{"url":...}]}
  GET /proxy?u=<urlencoded upstream url>            -> HTTPS->HTTP passthrough
                                                       (m3u8 playlists rewritten)

Run:  TMDB_KEY=<your v3 key> python3 resolver.py 8700
Edit resolve_source() to plug in a real stream provider (e.g. a self-hosted
consumet). This file hardcodes no content provider.
"""

import json
import os
import re
import sys
import urllib.parse
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

PORT = int(sys.argv[1]) if len(sys.argv) > 1 else 8700
TMDB_KEY = os.environ.get("TMDB_KEY", "")
UA = "Mozilla/5.0 (Linux; Android 7.1.2) TinyPlayer/1.0"


def resolve_source(tmdb, typ, season, episode):
    """Return upstream stream URLs for the requested title.

    Demo: an HTTPS mp4 that this gateway converts to cleartext. Replace with
    your provider, e.g. a self-hosted consumet:
        import requests
        r = requests.get(f"http://localhost:3000/movies/flixhq/watch?...").json()
        return [s["url"] for s in r["sources"]]
    """
    return ["https://interactive-examples.mdn.mozilla.net/media/cc0-videos/flower.mp4"]


def fetch(url, extra_headers=None):
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    if extra_headers:
        for k, v in extra_headers.items():
            req.add_header(k, v)
    resp = urllib.request.urlopen(req, timeout=30)
    return resp, resp.read()


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *args):
        sys.stderr.write("%s - %s\n" % (self.address_string(), fmt % args))

    def _send(self, code, ctype, body, extra=None):
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Access-Control-Allow-Origin", "*")
        if extra:
            for k, v in extra.items():
                self.send_header(k, v)
        self.end_headers()
        try:
            self.wfile.write(body)
        except Exception:
            pass

    def do_GET(self):
        parsed = urllib.parse.urlparse(self.path)
        qs = urllib.parse.parse_qs(parsed.query)
        try:
            if parsed.path == "/t":
                self.handle_tmdb(qs)
            elif parsed.path == "/i":
                self.handle_img(qs)
            elif parsed.path == "/resolve":
                self.handle_resolve(qs)
            elif parsed.path == "/proxy":
                self.handle_proxy(qs)
            elif parsed.path == "/":
                self._send(200, "text/plain", b"tinyplayer gateway ok\n")
            else:
                self._send(404, "text/plain", b"not found\n")
        except Exception as e:
            self._send(502, "text/plain", ("error: %s\n" % e).encode())

    def handle_tmdb(self, qs):
        path = qs.get("path", ["movie/popular"])[0]
        page = qs.get("page", ["1"])[0]
        query = qs.get("query", [""])[0]
        url = "https://api.themoviedb.org/3/%s?api_key=%s&language=en-US&page=%s" % (
            path, urllib.parse.quote(TMDB_KEY), page)
        if query:
            url += "&query=" + urllib.parse.quote(query)
        resp, data = fetch(url)
        self._send(200, "application/json", data)

    def handle_img(self, qs):
        p = qs.get("p", [""])[0]
        if not p.startswith("/"):
            p = "/" + p
        resp, data = fetch("https://image.tmdb.org/t/p/w92" + p)
        self._send(200, resp.headers.get("Content-Type", "image/jpeg"), data)

    def handle_resolve(self, qs):
        tmdb = qs.get("tmdb", [""])[0]
        typ = qs.get("type", ["movie"])[0]
        season = qs.get("season", ["1"])[0]
        episode = qs.get("episode", ["1"])[0]
        host = self.headers.get("Host", "127.0.0.1:%d" % PORT)
        urls = resolve_source(tmdb, typ, season, episode)
        sources = []
        for u in urls:
            link = "http://%s/proxy?u=%s" % (host, urllib.parse.quote(u, safe=""))
            sources.append({"url": link, "quality": "auto"})
        self._send(200, "application/json",
                   json.dumps({"sources": sources, "subtitles": []}).encode())

    def handle_proxy(self, qs):
        u = qs.get("u", [""])[0]
        if not u:
            self._send(400, "text/plain", b"missing u\n")
            return
        headers = {}
        if self.headers.get("Range"):
            headers["Range"] = self.headers["Range"]
        try:
            resp, data = fetch(u, headers)
        except urllib.error.HTTPError as e:
            body = e.read() if hasattr(e, "read") else b""
            self._send(e.code, "text/plain", body or b"upstream error\n")
            return
        ctype = resp.headers.get("Content-Type", "") or ""
        playlist = u.split("?")[0].endswith(".m3u8") or "mpegurl" in ctype.lower() or data[:7] == b"#EXTM3U"
        if playlist:
            out = self.rewrite(data.decode("utf-8", "replace"), u).encode("utf-8")
            self._send(200, "application/vnd.apple.mpegurl", out)
        else:
            extra = {}
            if resp.status == 206:
                cr = resp.headers.get("Content-Range")
                if cr:
                    extra["Content-Range"] = cr
            self._send(resp.status if resp.status in (200, 206) else 200,
                       ctype or "application/octet-stream", data, extra)

    def rewrite(self, text, base):
        host = self.headers.get("Host", "127.0.0.1:%d" % PORT)

        def wrap(abs_url):
            return "http://%s/proxy?u=%s" % (host, urllib.parse.quote(abs_url, safe=""))

        out = []
        for line in text.splitlines():
            s = line.strip()
            if not s:
                out.append(line)
                continue
            if s.startswith("#"):
                def sub(m):
                    return 'URI="%s"' % wrap(urllib.parse.urljoin(base, m.group(1)))
                out.append(re.sub(r'URI="([^"]+)"', sub, line))
            else:
                out.append(wrap(urllib.parse.urljoin(base, s)))
        return "\n".join(out) + "\n"


def main():
    if not TMDB_KEY:
        sys.stderr.write("WARNING: TMDB_KEY not set; /t will fail\n")
    srv = ThreadingHTTPServer(("0.0.0.0", PORT), Handler)
    sys.stderr.write("tinyplayer gateway on 0.0.0.0:%d\n" % PORT)
    srv.serve_forever()


if __name__ == "__main__":
    main()
