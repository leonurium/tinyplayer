# TinyPlayer — Detailed Design (standalone)

Companion to `PRD.md` and `architecture.md`. Concrete modules, contracts, algorithms,
threading, memory, build/packaging, and verification for the **standalone** app.

---

## 1. Overview

A single self-contained Android app (`com.leo.tinyplayer`, ~0.8 MB) with four moving parts:

1. **TLS** — Conscrypt (bundled BoringSSL) makes HTTPS work on Android 7.
2. **Catalog/Resolve** — LK21 default (search/browse/episodes/HLS resolve) with Internet
   Archive fallback (`FallbackContentSource`) on errors or empty catalogs.
3. **LocalProxy** — in-app `127.0.0.1` HTTP server bridging HTTPS→cleartext for `MediaPlayer`,
   including HLS playlist rewriting and obfuscated-segment routing.
4. **Player** — native `MediaPlayer` + `SurfaceView` (RK VPU hardware decode).

```
MainActivity ── HTTPS (Conscrypt) ──► lk21.de / dramamu / videonode
     │                                    └─ fallback → archive.org
     └─ LocalProxy (127.0.0.1) ── HTTPS (Conscrypt) ──► lk21 HLS / archive MP4
            ▲ http cleartext
     PlayerActivity → MediaPlayer (RK VPU)
```

---

## 2. Domain model

### 2.1 `Item` (Title)
| Field | Type | Meaning |
|---|---|---|
| `sourceId` | `String` | Internet Archive identifier |
| `title` | `String` | item title |
| `year` | `String` | 4-char year (or empty) |
| `overview` | `String` | plain-text description (HTML stripped, ≤400 chars) |
| `poster` | `String` | absolute `https://archive.org/services/img/{id}` |
| `tv` | `boolean` | classic-TV collection vs feature films |

### 2.2 `StreamSource`
Resolved to a single absolute **HTTPS MP4 URL** by `Ia.resolve()`.

---

## 3. External contracts (Internet Archive)

### 3.1 Search
`GET https://archive.org/advancedsearch.php?q=<enc>&fl[]=identifier&fl[]=title&fl[]=year&fl[]=description&fl[]=downloads&sort[]=downloads+desc&rows=24&page=1&output=json`
- `feature_films` for films, `classic_tv` for TV; search wraps the query with `AND mediatype:movies`.
- Response: `response.docs[]` (identifier, title, year, description, downloads).

### 3.2 Metadata
`GET https://archive.org/metadata/{id}` → `{ files:[ {name, format, size, ...} ], ... }`.

### 3.3 Download
`https://archive.org/download/{id}/{filename}` — 3xx-redirects to a `dnXXXX.us.archive.org` node.

### 3.4 Thumbnail
`https://archive.org/services/img/{id}` (redirects to a thumbnail; followed by Conscrypt client).

---

## 4. Component design

### 4.1 `Tls`
```
Provider p = Conscrypt.newProvider();
SSLContext ctx = SSLContext.getInstance("TLS", p);
ctx.init(null,null,null);
HttpsURLConnection.setDefaultSSLSocketFactory(ctx.getSocketFactory());
```
Called once at `MainActivity.onCreate` before any network. Logs `Conscrypt TLS ready` (native lib
logs `Registering org/conscrypt/NativeCrypto's 288 native methods`). On failure, logs and falls
back to the system stack (likely non-functional here).

### 4.2 `Http`
`get(url, key)` via `HttpURLConnection`: connect 8 s, read 12 s, `Accept: application/json`,
optional `X-Api-Key`; reads UTF-8; throws on non-2xx. Uses the Conscrypt default factory for HTTPS.

### 4.3 `Ia` — Internet Archive adapter
- `popular(tv)` → collection query; `search(q)` → `(q) AND mediatype:movies`.
- `query(q)` builds the advancedsearch URL, parses `response.docs[]` into `Item`s, sets
  `poster = services/img/{id}`, `year` from `year`/`date`, `overview` from `description`
  (array or string; tags stripped; ≤400 chars).
- `resolve(id)` → GET `/metadata/{id}`, choose an `.mp4` file preferring the **512Kb** derivative
  (score bonus) then smallest size; return `https://archive.org/download/{id}/{file}` (URL-encoded).
- `enc(s)` = `URLEncoder` then `+`→`%20`.

### 4.4 `LocalProxy` — loopback HTTPS→cleartext
- `start()` binds `ServerSocket(0)` on `127.0.0.1`; spawns daemon accept loop; each connection
  handled on its own thread.
- `urlFor(target)` = `http://127.0.0.1:{port}/s?u={enc(target)}`.
- `handle()`: read request line + headers (capture `Range`), decode `u`.
- `pipe()`:
  - Open `HttpURLConnection` to the target; **manual redirect loop** (≤6) so https→http and
    absolute/relative `Location` both work.
  - Write `HTTP/1.1 <code>`, `Content-Type`, `Content-Length` (if known), `Content-Range`,
    `Accept-Ranges: bytes`, `Connection: close`.
  - Stream the body (64 KB buffer); support `HEAD`.
- Errors → simple 4xx/502 responses; socket always closed.

### 4.5 `PosterCache`
- Byte-bounded `LruCache` (~`maxMemory/16` KB; `sizeOf` = `byteCount/1024`).
- 2-thread fetch pool; main-thread post; `setTag(url)` guard against recycled rows.
- Fetches the **absolute** poster URL (HTTPS via Conscrypt); `inSampleSize` so width/2 ≥ 120.
- Grey placeholder `#1A1A1A`.

### 4.6 `MainActivity`
- `onCreate`: `Tls.init()`, `LocalProxy.start()`, `PosterCache`; build UI (search + Go + TV,
  status text, `ListView`); `load(false)` → Feature Films.
- `load(tv)` / `doSearch()`: worker `Thread` → `Ia.popular`/`Ia.search` → `Handler` → render.
- `open(item)`: worker thread → `Ia.resolve(sourceId)` → `LocalProxy.urlFor(https)` →
  `play(title, localUrl)`.
- `ItemAdapter`: recycled rows (54×81 poster, title, "Film/TV • year", 2-line overview); focusable.
- D-pad: first row focused after render.

### 4.7 `PlayerActivity`
- Immersive fullscreen, `FLAG_KEEP_SCREEN_ON`; `FrameLayout` = `SurfaceView` + centered status +
  bottom bar (play/pause + title).
- On `surfaceCreated`: `MediaPlayer` → `setAudioStreamType(STREAM_MUSIC)` → `setDataSource(httpUrl)`
  → `setDisplay(holder)` → `prepareAsync()`; auto-start on prepared.
- `OnVideoSizeChangedListener` → aspect fit (letterbox/pillarbox).
- `OnErrorListener` → status; `OnCompletionListener` → "Finished"; Back exits; `onDestroy` releases.

---

## 5. Threading model

| Work | Thread |
|---|---|
| UI, adapter, status | main |
| Search / resolve | spawned `Thread` per action → `Handler.post` |
| Poster fetch/decode | 2-thread pool → `Handler.post` |
| Proxy connections | one thread per socket (daemon) |
| Media decode | platform (mediaserver + RK VPU) |

No coroutines/Rx/OkHttp — keeps the APK and object graph small.

---

## 6. Memory & performance

- **No WebView** (removes a huge memory class and the LMK crash risk).
- **`largeHeap=true`** — raises ceiling to `heapsize` (384 MB), useful headroom for MediaPlayer/UI.
- **Byte-bounded poster LRU** (capped at 6 MB) + downsampled decode → bounded bitmap memory.
- **Bounded LK21 detail-page LRU** (6 entries) → no unbounded HTML retention while browsing.
- **Native decode** → RK VPU does the work; CPU stays low.
- **Small derivative preference** (512 Kb MP4) → lower bitrate/parse load on the Cortex-A7.
- **Cold start** measured ~0.6 s to first frame of the list.

---

## 7. Build & packaging

No Gradle. Toolchain: build-tools 34, platform android-25, JDK 17.

1. `aapt2 compile --dir res` → `res.zip`
2. `aapt2 link ... --java gen` → `app-res.apk` + `R.java`
3. `javac --release 8 -classpath android.jar:libs/classes.jar`
4. `d8 --release --min-api 25 --lib android.jar libs/classes.jar @classes` → `classes.dex`
5. package: `app-res.apk` + `classes.dex` + `lib/armeabi-v7a/libconscrypt_jni.so`; `zipalign -p 4`
6. `apksigner sign` (debug keystore created on demand)

Artifact: **build/tinyplayer.apk ≈ 823 KB** — `classes.dex` (~415 KB, incl. Conscrypt classes),
`lib/armeabi-v7a/libconscrypt_jni.so` (~1.28 MB, stored), `minSdk=25 targetSdk=25`,
`native-code: armeabi-v7a`, `extractNativeLibs=true`.

`libs/` holds the extracted Conscrypt `classes.jar` and `jni/armeabi-v7a/libconscrypt_jni.so`
(from `conscrypt-android-2.5.2.aar`).

---

## 8. Deployment & operation

```
./build.sh
./deploy.sh 192.168.0.111:5555
```
No configuration. App shows Feature Films on first launch. Fully standalone.

---

## 9. Error handling & edge cases

| Case | Behavior |
|---|---|
| Conscrypt init fails | logs; still runs but HTTPS likely fails → status error |
| Archive unreachable | status `Error: …` |
| No MP4 in item | "No stream: no mp4 in item" |
| Proxy can't reach upstream | player shows playback error; proxy returns 502 |
| Large/slow MP4 | starts later; Range passthrough enables seek |
| Poster null/fail | grey placeholder; no crash |
| Recycled row | tag check prevents wrong poster |

---

## 10. Security

- HTTPS with CA validation via Conscrypt (BoringSSL).
- Proxy bound to **127.0.0.1 only**; not reachable off-device.
- Player Activity `exported=false`; `allowBackup=false`; no external storage writes.
- No secrets/keys (Internet Archive is keyless).

---

## 11. Verification evidence

- `Conscrypt TLS ready` + `288 native methods` at startup.
- Catalog: `Feature Films • 24` with posters, **LAN gateway stopped** (standalone).
- Playback: `setDataSource(http://127.0.0.1:53788/s?u=…sex_madness_512kb.mp4)`,
  `h264 decoded 320x240`, `FIRST_FRAME`, hardware decode, letterboxed, title bar "Sex Madness".

## 12. Known limitations / future work

- Internet Archive fallback is a separate catalog (public-domain/classic), not a same-title mirror.
- TV playback browses the classic-TV collection (no per-episode picker yet).
- No subtitles UI, seek scrubber, or resume.
- %-sized APK includes one native ABI; other ABIs intentionally omitted.
