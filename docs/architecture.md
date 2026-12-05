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
Internet Archive as the content system.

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
| `ContentRepository` | `Ia` | Archive search → `List<Item>`; resolve item → MP4 URL |
| `StreamProxy` | `LocalProxy` | Expose `http://127.0.0.1:PORT/s?u=…`; fetch HTTPS and pipe cleartext |
| `TlsProvider` | `Tls` | Install Conscrypt as default SSL factory |
| `HttpClient` | `Http` | GET text/JSON over HTTPS |
| `PosterLoader` | `PosterCache` | Async, byte-bounded poster loading |
| `PlaybackEngine` | MediaPlayer wiring in `PlayerActivity` | Surface + prepare + play/pause |

## 4. Map: as-built classes → Clean Architecture

| Current class | Layer | Clean role |
|---|---|---|
| `Item` | Entity | `Title` |
| `Ia` | Adapter | `ContentRepository` (Archive) + JSON mapper |
| `LocalProxy` | Adapter | `StreamProxy` (HTTPS→cleartext loopback) |
| `Http` | Adapter | `HttpClient` |
| `Tls` | Adapter/Driver bridge | `TlsProvider` (Conscrypt install) |
| `PosterCache` | Adapter | `PosterLoader` |
| `MainActivity` (+`ItemAdapter`) | Presentation + composition root | catalog UI + presenter |
| `PlayerActivity` | Presentation + media driver | playback UI + `MediaPlayerEngine` |
| Conscrypt `.so` / `org.conscrypt` | Frameworks & Drivers | TLS implementation |
| Internet Archive | Frameworks & Drivers (external) | content system |

## 5. Target package layout (behavior-preserving)

```
com.leo.tinyplayer
├── domain
│   ├── model/      Item, StreamSource
│   └── usecase/    BrowseFilms, SearchFilms, ResolveAndPlay
├── data
│   ├── port/       ContentRepository, StreamProxy, HttpClient, PosterLoader, TlsProvider
│   ├── archive/    IaContentRepository, ArchiveJsonMapper
│   ├── net/        HttpUrlClient, ConscryptTls
│   └── image/      LruPosterLoader
├── presentation
│   ├── catalog/    CatalogActivity, CatalogPresenter, TitleAdapter
│   └── player/     PlayerActivity, PlayerPresenter
└── platform/       LocalStreamProxy (ServerSocket)
```

Use cases run synchronously; Activities execute them on a worker `Thread` and post to a `Handler`.

## 6. Data flows

### 6.1 Browse / search (standalone)
```
CatalogActivity → BrowseFilms/SearchFilms
  → ContentRepository (Ia) → HttpClient.get(https archive advancedsearch)   [Conscrypt TLS]
  ← JSON → mapper → List<Item>
  → TitleAdapter → PosterLoader (https services/img, Conscrypt)
```

### 6.2 Resolve & play (standalone)
```
onSelect(item) → ResolveAndPlay
  → ContentRepository.resolve(id) → HttpClient.get(https /metadata/id)      [Conscrypt]
  ← direct MP4 URL (https)
  → StreamProxy.urlFor(https)   == http://127.0.0.1:PORT/s?u=<enc>
  → PlayerActivity → MediaPlayer.setDataSource(localHttpUrl)
        └─ MediaPlayer → LocalProxy (loopback) → HTTPS fetch (Conscrypt) → bytes
        └─ RK VPU hardware decode → SurfaceView
```

### 6.3 Local proxy internals
```
MediaPlayer --GET http://127.0.0.1:PORT/s?u=<https>--> LocalProxy
  parse request line + Range header
  open HTTPS via Conscrypt, follow up to 6 redirects manually
  write HTTP/1.1 status + Content-Type/Length/Content-Range + Connection: close
  stream body (64 KB buffer) to the player socket
```

## 7. Dependency-rule compliance & trade-offs

- **Kept:** rules isolated in entities/use cases; I/O behind ports; presentation depends on
  domain, not the reverse.
- **Collapsed for size:** no interface-per-port files, no DI; activities are composition root +
  presenter; adapters are static/simple classes.
- Consequence: swapping the source means editing `Ia`/`MainActivity`. The target layout (§5)
  restores full substitutability without behavior change.

## 8. Cross-cutting

- **Threading:** UI main; network/resolve on spawned `Thread`; results via `Handler`; posters on a
  2-thread pool; proxy on per-connection threads.
- **Configuration:** none required (no key, no server URL).
- **Error handling:** catalog errors → status text; resolve errors → "No stream"; playback errors
  via `MediaPlayer.OnErrorListener`.
- **Caching:** posters in a byte-bounded `LruCache` (~maxMemory/16), downsampled.
- **Security:** CA-validated HTTPS via Conscrypt; loopback-only proxy; player Activity non-exported.

## 9. Key decisions (ADRs)

- **ADR-1 Native playback, not WebView** — WebView 55 can't run modern players; native decode is efficient.
- **ADR-2 Bundle Conscrypt** — restores modern TLS on an OS whose stack is dead.
- **ADR-3 In-app loopback proxy** — bridges MediaPlayer's lack of TLS without any LAN helper; keeps the proven cleartext→VPU path.
- **ADR-4 Internet Archive source** — item-based, keyless, lawful, direct MP4; isolated behind `ContentRepository`.
- **ADR-5 No AndroidX / no Gradle** — minimal artifact; direct SDK toolchain; one native `.so` ABI.

## 10. Evolution path

1. Extract port interfaces and move use-case bodies into `domain/usecase`.
2. Add a season/episode use case and subtitle tracks.
3. Optional: small seek/scrubber and resume.
4. Alternative `ContentRepository` implementations (e.g., a personal media server) behind the same port.
