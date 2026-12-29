# TinyPlayer — a standalone, ~0.8 MB movie app for the Rockchip RK3128 projector

Runs **fully on the device** over its own Wi-Fi — **no LAN helper, no Mac, no companion
server**. It browses **LK21** by default (with transparent fallback to the **Internet Archive**
if LK21 fails), and plays titles with the device's hardware decoder.

Target: DLP "C80 Pro" projector — Android 7.1.2 (API 25), RK3128 quad Cortex-A7 (32-bit),
~1 GB RAM, 1280×720. Built to be tiny (`~0.8 MB`) and light.

## The one hard problem, and the fix

This device's own TLS is dead: the Rockchip FFPlayer (**ffmpeg 2.0, 2017**) cannot negotiate
modern HTTPS, and Android 7's libcore (`HttpsURLConnection`) hangs on modern TLS. Without a fix
the app can't reach `lk21.de` or `archive.org`.

**Fix — bring TLS into the app:**
1. **Bundle Conscrypt** (`conscrypt-android` 2.5.2, BoringSSL, ships `armeabi-v7a`
   `libconscrypt_jni.so`). Installed as the default `SSLSocketFactory`, it gives TLS 1.2/1.3 on
   this OS. → catalog + metadata + posters work directly over HTTPS.
2. **In-app loopback proxy** (`LocalProxy`): `MediaPlayer`/FFPlayer still can't do TLS, so it
   plays `http://127.0.0.1:PORT/s?u=<https-url>`; the proxy fetches the HTTPS stream via
   Conscrypt and pipes it back as cleartext. Keeps the **RK VPU** hardware-decode path.

```
Standalone app on the projector
┌───────────────────────────────────────────────┐
│ LK21 catalog/search ─── HTTPS (Conscrypt) ────► lk21.de
│   └─ on error/empty → Internet Archive ───────► archive.org
│ Poster images ────────── HTTPS (Conscrypt) ──► poster hosts
│                                                  │
│ MediaPlayer ◄─ http://127.0.0.1:PORT/…?u=… ◄─ LocalProxy
│  (RK VPU)                                    └─ HTTPS (Conscrypt) ─► stream
└───────────────────────────────────────────────┘
No LAN. Self-contained.
```

## Sources: LK21 (default) + Internet Archive fallback

**LK21** is the default source:
- Browse/search: server-rendered list cards + `search.php` JSON.
- Detail: movie page `#main-player` iframe, or `#season-data` JSON for series episodes.
- Resolve: `videonode.de/api.php` → embed page → `/verify/<slug>` → HLS (`.m3u8`).
  LK21 serves MPEG-TS segments under obfuscated extensions (`.pict`); the loopback proxy
  routes those as `.ts` with `video/mp2t` so `MediaPlayer` handles them normally.

**Internet Archive** is the automatic fallback behind `FallbackContentSource`: if LK21 errors
or returns no catalog rows, browse/search transparently use the Archive adapter, and items
from the fallback keep their own `sourceKey` for episode listing and playback.

Internet Archive is an item-based public-domain library (search → `/metadata/{id}` → smallest
MP4 derivative, preferring `512Kb`). It's keyless and always available as a safe fallback.

## Build / install

```
tools/install-sdk.sh          # once: JDK17 + platform-25 + build-tools 34
./build.sh                    # -> build/tinyplayer.apk (~0.8 MB)
./deploy.sh 192.168.0.111:5555
```

First run shows **LK21 Popular** automatically — no configuration, no server URL.

## Files

- `src/com/leo/tinyplayer/App.java` — composition root (wires ports→adapters once)
- `src/com/leo/tinyplayer/MainActivity.java` — catalog UI: Popular/Latest/Rated/TV tabs, search, paging, Continue
- `src/com/leo/tinyplayer/EpisodeActivity.java` — episode picker for series
- `src/com/leo/tinyplayer/SourceActivity.java` — pick LK21 (default), Internet Archive, Samples, or your own library
- `src/com/leo/tinyplayer/PlayerActivity.java` — native `MediaPlayer` + SurfaceView, aspect fit
- `src/com/leo/tinyplayer/PlaybackLauncher.java` — resolve→play glue shared by catalog/episode UIs
- `src/com/leo/tinyplayer/domain/` — `model/` (Item, Episode, Playback…) + `usecase/` (BrowseTitles, ListEpisodes, ResolvePlayback)
- `src/com/leo/tinyplayer/data/port/` — `ContentSource`, `StreamProxy`, `HttpClient`, `PosterLoader`, `History`, `TlsProvider`
- `src/com/leo/tinyplayer/data/lk21/` — `Lk21ContentSource` + parsers over the JNI scanner (`jni/lk21_*.c`)
- `src/com/leo/tinyplayer/data/fallback/` — `FallbackContentSource` (LK21 → Internet Archive)
- `src/com/leo/tinyplayer/data/archive/` — `ArchiveContentSource` (Internet Archive, series-aware)
- `src/com/leo/tinyplayer/data/mediaserver/` — `MediaLibrarySource` (your own JSON library)
- `src/com/leo/tinyplayer/data/net/` — `HttpUrlClient`, `ConscryptTls`; `image/` — `LruPosterLoader`; `store/` — `PrefsHistory`
- `src/com/leo/tinyplayer/platform/` — `LocalStreamProxy` (HTTPS→cleartext loopback, HLS-aware) + `HttpUpstream` + `PlaylistRewriter`
- `libs/` — Conscrypt `classes.jar` + `armeabi-v7a/libconscrypt_jni.so`
- `build.sh`, `deploy.sh`, `tools/install-sdk.sh`
- `docs/` — PRD, architecture (Clean Architecture), design

## Content sources

- **LK21** (default): movies + series, with transparent Internet Archive fallback on errors or
  empty catalogs. Sources remain switchable from the Source screen.
- **Internet Archive** (explicit or fallback): public-domain / classic film and TV; multi-file
  items open an episode picker. Keyless, zero-config.
- **Samples** (free test clips): Big Buck Bunny (MP4 + HLS), Sintel, and a CC0 flower clip. Use
  this to verify playback and HLS on any network without depending on a catalog's availability.
- **My media library** (optional): point *Source → My media library* at a base URL you host. The
  app reads `<base>/tinyplayer/library.json` and plays only your own files (MP4 or HLS), e.g. a
  NAS, Jellyfin export, or a plain static directory.

### Library manifest shape

```json
{ "items": [
  { "id":"movie-1", "title":"My Film", "year":"2020", "overview":"…",
    "poster":"https://nas/cover.jpg", "url":"https://nas/film.mp4" },
  { "id":"show-1", "title":"My Show", "series":true,
    "episodes":[{"title":"Pilot","season":1,"number":1,"url":"https://nas/s01e01.m3u8"}] } ] }
```

HLS (`.m3u8`) works on this device because the loopback proxy rewrites every playlist URI back to
`127.0.0.1`, so `MediaPlayer` never has to do TLS itself.

## Verified

- Offline parser/fallback check: `bash tools/run-lk21-check.sh` (27 checks).
- Live LK21 search/detail/episodes/TV browse: `bash tools/run-lk21-live.sh`.
- Host proxy end-to-end: resolved LK21 movie & episode playlists rewritten to loopback,
  MPEG-TS segments fetched with Range (`206`, `video/mp2t`, sync byte `0x47`); Archive fallback
  resolves and streams its `512kb` MP4 (`206`, `video/mp4`).
- Device baseline: Conscrypt loaded (`288 native methods`), catalog + posters over HTTPS with
  no LAN helper, native hardware-decoded playback (`FIRST_FRAME`, letterboxed).
- Memory: LK21 detail cache is a 6-page LRU; poster bitmap cache is capped at 6 MB; no WebView.
