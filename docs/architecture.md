# TinyPlayer — Architecture (Clean Architecture, standalone)

TinyPlayer is structured with **Clean Architecture** principles: concentric layers, an inward
**Dependency Rule**, and **ports & adapters** isolating business rules from frameworks and I/O.
To meet an extreme size budget it has **no DI framework and no AndroidX**; the as-built code is a
deliberately **flattened** realization of these layers (activities act as composition root + presenter).

## 1. Architectural drivers

1. **Device TLS is dead** (ffmpeg 2.0, Android 7 libcore): the app must bundle its own TLS.
2. **MediaPlayer can't do TLS**: a transport adaptation is needed before playback.
3. **No usable WebView** (Chromium 55): playback must be native (`MediaPlayer` + RK VPU).
4. **~1 GB RAM, 80 MB heap limit**: minimal object graph, no heavy frameworks.
5. **Tiny artifact**, **standalone** (no LAN helper).

These produce: bundled **Conscrypt** TLS + an **in-app loopback proxy** + native playback, with
LK21 as the default content system and Internet Archive as automatic fallback.

## 2. Layers (outermost → innermost)

```
+--------------------------------------------------------------+
|  Frameworks & Drivers                                         |
|    Android (Activity, SurfaceView, MediaPlayer, ServerSocket) |
|    Conscrypt/BoringSSL (TLS), HttpURLConnection, org.json     |
|    Internet Archive  (external system over HTTPS)             |
+----------------------------^---------------------------------+
                             | implements ports
+----------------------------+---------------------------------+
|  Interface Adapters                                           |
|    TitleAdapter + catalog UI (presentation)                   |
|    PlayerActivity (playback UI binding, MediaPlayer engine)   |
|    Ia  (implements ContentRepository: catalog + MP4 resolve)  |
|    LocalProxy (implements StreamProxy: HTTPS->cleartext)      |
|    Http (implements HttpClient)                               |
|    Tls (implements TlsProvider)                               |
|    PosterCache (implements PosterLoader)                      |
+----------------------------^---------------------------------+
                             |
+----------------------------+---------------------------------+
|  Application Business Rules (Use Cases)                       |
|    BrowseFilms, SearchFilms, ResolveAndPlay                   |
+----------------------------^---------------------------------+
                             |
+----------------------------+---------------------------------+
|  Enterprise Business Rules (Entities)                         |
|    Item (Title), StreamSource                                 |
+--------------------------------------------------------------+
```

**Dependency Rule:** dependencies point inward; entities know nothing of use cases, use cases
nothing of adapters, adapters nothing of Activities. The **in-app proxy is an interface adapter**
(a port→transport adapter), *not* an external gateway.

## 3. Ports & adapters

| Port (inner) | Adapter (outer) | Responsibility |
|---|---|---|
| `ContentSource` | `Lk21ContentSource`, `FallbackContentSource`, `ArchiveContentSource`, `SamplesContentSource`, `MediaLibrarySource` | browse/search → `List<Item>`; episodes; resolve to upstream URL |
| `StreamProxy` | `LocalStreamProxy` | Expose loopback `http://127.0.0.1:PORT/…?u=…`; fetch HTTPS (incl. HLS) and pipe cleartext |
| `TlsProvider` | `ConscryptTls` | Install Conscrypt as default SSL factory |
| `HttpClient` | `HttpUrlClient` | GET text/JSON over HTTPS |
| `PosterLoader` | `LruPosterLoader` | Async, byte-bounded poster loading |
| `History` | `PrefsHistory` | Persist the last-played title for "Continue" |
| `PlaybackEngine` | `MediaPlayer` wiring in `PlayerActivity` | Surface + prepare + play/pause |

## 4. Map: as-built classes → Clean Architecture

| Current class | Layer | Clean role |
|---|---|---|
| `Item`, `Episode`, `Playback`, `LastPlayed` | Entity | domain models |
| `Lk21ContentSource` | Adapter | `ContentSource` (LK21 default; C/JNI scanner) |
| `FallbackContentSource` | Adapter | `ContentSource` composite (LK21 → Archive) |
| `ArchiveContentSource` | Adapter | `ContentSource` (Internet Archive) |
| `MediaLibrarySource` | Adapter | `ContentSource` (your own library) |
| `LocalStreamProxy` + `PlaylistRewriter` | Adapter | `StreamProxy` (HTTPS→cleartext, HLS-aware) |
| `HttpUrlClient` | Adapter | `HttpClient` |
| `ConscryptTls` | Adapter/Driver bridge | `TlsProvider` |
| `LruPosterLoader` | Adapter | `PosterLoader` |
| `PrefsHistory` | Adapter | `History` |
| `MainActivity` | Presentation | catalog UI (browse tabs, search, paging, continue) |
| `EpisodeActivity` | Presentation | episode picker |
| `SourceActivity` | Presentation | content-source settings |
| `PlayerActivity` | Presentation + media driver | playback UI + `MediaPlayerEngine` |
| `PlaybackLauncher` | Presentation helper | resolve → launch player |
| `App` | Composition root | builds ports→adapters once |

## 5. As-built package layout

The layout below is what the code now implements — real port interfaces, a single
composition root (`App`), and pluggable content sources.

```
com.leo.tinyplayer
├── App.java                     composition root (builds the graph once)
├── MainActivity.java            catalog UI (presentation)
├── EpisodeActivity.java         episode picker (presentation)
├── SourceActivity.java          content-source settings (presentation)
├── PlayerActivity.java          native playback (presentation + media driver)
├── PlaybackLauncher.java        resolve→play glue shared by the two catalog UIs
├── domain
│   ├── model/                   Item, Episode, Playback, BrowseKind, LastPlayed
│   └── usecase/                 BrowseTitles, ListEpisodes, ResolvePlayback
├── data
│   ├── port/                    ContentSource, StreamProxy, HttpClient,
│   │                            PosterLoader, History, TlsProvider
│   ├── lk21/                    Lk21ContentSource + parsers over jni/lk21_*.c
│   ├── fallback/                FallbackContentSource (LK21 → Internet Archive)
│   ├── archive/                 ArchiveContentSource  (Internet Archive)
│   ├── samples/                 SamplesContentSource  (free CC test clips)
│   ├── mediaserver/             MediaLibrarySource    (your own JSON library)
│   ├── net/                     HttpUrlClient, ConscryptTls
│   ├── image/                   LruPosterLoader
│   └── store/                   PrefsHistory
└── platform/                    LocalStreamProxy, HttpUpstream, PlaylistRewriter
```

Use cases run synchronously; activities execute them on a worker `Thread` and post
to a `Handler`. The dependency rule holds: `domain` imports only `domain`; `data`
adapter classes import `domain` + their own port; only `App` names concrete adapters.

## 6. Data flows

### 6.1 Browse / search (standalone)
```
MainActivity → BrowseTitles.browse/search
  → FallbackContentSource → Lk21ContentSource → HttpClient.get(https …) [Conscrypt TLS]
        └─ on error / empty rows → ArchiveContentSource
  ← List<Item> (each carries its real sourceKey)
  → ItemAdapter → PosterLoader (https …, Conscrypt)
```
Resolve/episode/continue dispatch by `item.sourceKey` via `App.sourceFor(item)`, so fallback
rows stay playable from the correct adapter.

### 6.2 Resolve & play (standalone)
```
onSelect(item) → ResolvePlayback.resolve
  → ContentSource.streamUrl(item, episode) → upstream https URL
  → StreamProxy.localUrl(https)  == http://127.0.0.1:PORT/s?u=<enc>   (or /hls/…, /seg/…)
  → PlayerActivity → MediaPlayer.setDataSource(localHttpUrl)
        └─ MediaPlayer → LocalStreamProxy (loopback) → HTTPS fetch (Conscrypt) → bytes
        └─ RK VPU hardware decode → SurfaceView
```

### 6.3 Series / episodes
```
Item.series → ListEpisodes.list
  → ContentSource.episodes(item)   (Archive: group video files by stem, parse SxxExx)
  ← List<Episode>  → EpisodeActivity picker → play(item, episode)
```
A multi-file title opens the picker; a single-video title plays directly.

### 6.4 Local proxy internals (incl. HLS)
```
MediaPlayer --GET http://127.0.0.1:PORT/{s|hls/…|seg/…}?u=<https>--> LocalStreamProxy
  parse request line + Range header
  open HTTPS via Conscrypt, follow up to 6 redirects manually
  if the response is an m3u8 playlist (by .m3u8 suffix or mpegurl type):
      PlaylistRewriter rewrites EVERY child URI (segments, nested playlists,
      EXT-X-KEY/MAP URIs) back to this proxy, preserving .ts/.m3u8 extensions
      so MediaPlayer keeps treating it as HLS.
  else: write HTTP/1.1 status + Content-Type/Length/Content-Range + Connection: close
        stream body (64 KB buffer) to the player socket
```

## 7. Dependency-rule compliance & trade-offs

- **Kept:** rules isolated in entities/use cases; I/O behind real port interfaces; presentation
  depends on domain, not the reverse; a single `App` composition root wires adapters.
- **Lightweight by design:** still no DI framework, no AndroidX, no Gradle, no coroutines/Rx.
  Ports are plain Java interfaces; use cases are plain classes; one native `.so` ABI.
- Consequence of going tiny: adapters are concrete classes instantiated in `App`, not a registry.
  New sources are added by implementing `ContentSource` and selecting it in `App`/`SourceActivity`.

## 8. Cross-cutting

- **Threading:** UI main; network/resolve on spawned `Thread`; results via `Handler`; posters on a
  2-thread pool; proxy on per-connection threads.
- **Configuration:** none required for Internet Archive; an optional personal-library base URL enables `MediaLibrarySource`.
- **Error handling:** catalog errors → status text; resolve errors → "No stream"; playback errors
  via `MediaPlayer.OnErrorListener`.
- **Caching:** posters in a byte-bounded `LruCache` (capped at 6 MB), downsampled; LK21 detail
  pages in a 6-entry LRU so repeated episode/stream lookups stay cheap and memory bounded.
- **Security:** CA-validated HTTPS via Conscrypt; loopback-only proxy; player Activity non-exported.

## 9. Key decisions (ADRs)

- **ADR-1 Native playback, not WebView** — WebView 55 can't run modern players; native decode is efficient.
- **ADR-2 Bundle Conscrypt** — restores modern TLS on an OS whose stack is dead.
- **ADR-3 In-app loopback proxy** — bridges MediaPlayer's lack of TLS without any LAN helper; keeps the proven cleartext→VPU path.
- **ADR-4 Pluggable sources with failover** — LK21 default, Internet Archive fallback composite, personal media library, and free test samples all behind `ContentSource`; dispatch by item source keeps each row playable.
- **ADR-5 No AndroidX / no Gradle** — minimal artifact; direct SDK toolchain; one native `.so` ABI.
- **ADR-6 HLS via the proxy** — playlists are rewritten to loopback so HLS works on a TLS-dead device; the player still sees a genuine `.m3u8` path.
- **ADR-7 Dedicated upstream client (`HttpUpstream`)** — this device advertises a global IPv6 address with no working route, so `HttpURLConnection` to a dual-stack host stalls ~12 s on the AAAA attempt, past the player's 10 s socket timeout. Android ignores `java.net.preferIPv4Stack`, and rewriting the URL to an IPv4 literal breaks TLS SNI. So the proxy resolves the host itself, connects TCP to the IPv4 address, and layers Conscrypt TLS with the real hostname — fast connect, valid SNI. Verified: Big Buck Bunny (MP4 + HLS) and Sex Madness all play hardware-decoded on the C80.

## 10. Evolution path

1. ✅ Extract port interfaces; use-case bodies live in `domain/usecase`.
2. ✅ Season/episode use case + picker (`ListEpisodes`, `EpisodeActivity`).
3. ✅ Resume-from-last (`History`/`PrefsHistory`, "Continue last played").
4. ✅ Alternative `ContentSource`: personal media library behind the same port.
5. ✅ LK21 default source with Internet Archive fallback composite.
6. Next: seek/scrubber UI, subtitle tracks, and a Jellyfin adapter (same port).
