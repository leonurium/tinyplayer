# TinyPlayer — Product Requirements Document (PRD)

Status: Implemented (v2, standalone) · Owner: Leo · Target: DLP "C80 Pro" projector

---

## 1. Summary

TinyPlayer is a self-contained Android movie browser and player for a severely constrained
projector. It browses the **Internet Archive** film library and plays titles with the device's
**hardware decoder**. It requires **no LAN helper** — it brings its own modern TLS (Conscrypt)
and bridges to `MediaPlayer` through an **in-app loopback proxy**. Artifact: **~0.8 MB**.

## 2. Problem statement

The projector is Android 7.1.2 (API 25), Rockchip RK3128 (quad Cortex-A7, 32-bit), ~1 GB RAM,
debloated (Play/GMS/WebView disabled). Two device limits block naive designs:

- **No modern TLS.** Rockchip FFPlayer (ffmpeg 2.0, 2017) fails `Unable to negotiate TLS/SSL`;
  Android 7 libcore hangs on modern HTTPS. So out-of-the-box the device can only do cleartext.
- **No usable browser.** System WebView is Chromium 55 (2016) and can't parse modern JS; and
  streaming-site web players are ad-gated and memory-heavy (LMK-killed here).

v1 tried a LAN gateway. v2 makes the app **standalone**: bundle a modern TLS stack and run the
"gateway" **inside the app** on loopback.

## 3. Goals

- **G1** Fully standalone on the device's own Wi-Fi (no LAN/Mac dependency).
- **G2** Reach modern HTTPS on Android 7 (bundle TLS).
- **G3** Play with the RK VPU (native `MediaPlayer`), not a browser engine.
- **G4** Browse/search a lawful catalog with posters (Internet Archive).
- **G5** Stay tiny and light (target a few MB max).

## 4. Non-goals

- No piracy streaming aggregators (they need a modern-JS ad-gated browser; out of scope).
- No bundled content; source is Internet Archive (public-domain/classic film).
- No downloads/offline, accounts, recommendations, cast, or subtitles UI in v2.

## 5. Target environment (measured)

| Property | Value |
|---|---|
| SoC | Rockchip RK3128, 4× Cortex-A7 ~1.2 GHz |
| ABI | `armeabi-v7a` only (32-bit) |
| OS | Android 7.1.2 (API 25) |
| RAM / heap | ~1 GB total; ~150 MB free; `heapgrowthlimit` 80 MB, `heapsize` 384 MB |
| Storage | `/data` ~2.8–3.1 GB free |
| Display / input | 1280×720, density 160; D-pad remote |
| WebView | Chromium 55.0.2883.91 (unusable for modern JS) |
| Media stack | Rockchip FFPlayer over ffmpeg 2.0 (no modern TLS) |

## 6. Functional requirements

- **FR-1 Catalog**: On launch, show "Feature Films" from Internet Archive.
- **FR-2 TV**: A button loads classic TV (`collection:classic_tv`).
- **FR-3 Search**: Text + Go searches the Archive (movies); results show title/type/year/overview/poster.
- **FR-4 Poster**: Each item shows a thumbnail from `archive.org/services/img/{id}`.
- **FR-5 Play**: Selecting a title resolves a direct MP4 and plays it natively.
- **FR-6 Player**: Fullscreen, hardware-decoded; play/pause; title; Back exits.
- **FR-7 Aspect**: Letterbox/pillarbox preserving aspect.
- **FR-8 Zero config**: No API key, no server URL; works first run.

## 7. Non-functional requirements

- **NFR-1 Standalone**: No external server required at runtime.
- **NFR-2 TLS**: Modern HTTPS via bundled Conscrypt on API 25.
- **NFR-3 Size**: APK ≤ ~5 MB (actual ~0.8 MB).
- **NFR-4 Memory**: No WebView; byte-bounded poster LRU; native decode.
- **NFR-5 Compatibility**: `minSdk=25`, `armeabi-v7a`, no AndroidX.
- **NFR-6 Transport**: Device→internet is HTTPS (Conscrypt); device→player is loopback HTTP.
- **NFR-7 Robustness**: Network/parse/play errors surfaced; no crash on bad items.

## 8. User stories & acceptance

- **US-1** *Open the app and see films with posters, no setup.* AC: "Feature Films • N" with thumbnails.
- **US-2** *Search.* AC: results update from the Archive.
- **US-3** *Play.* AC: hardware decode (`FIRST_FRAME`), letterboxed, play/pause.
- **US-4** *Standalone.* AC: works with no LAN helper running.

## 9. Success metrics

- APK size (target < 5 MB; actual ~0.8 MB).
- Catalog + posters load over HTTPS on the device; playback uses hardware decode.
- No LAN dependency (verified with gateway off).

## 10. Constraints & assumptions

- Device has Wi-Fi internet access.
- Internet Archive is reachable; items expose an MP4 derivative.
- Bundling native `.so` (Conscrypt) is acceptable (storage permits).

## 11. Out of scope (v2)

Aggregator players, subtitles, episode picker beyond a collection browse, seek scrubber UI,
offline caching, multi-source failover.

## 12. Risks & mitigations

| Risk | Mitigation |
|---|---|
| Device TLS is dead | Bundle Conscrypt; test TLS locally on device |
| MediaPlayer can't TLS | In-app loopback proxy converts HTTPS→cleartext |
| Large MP4 / slow start | Prefer 512Kb/smallest derivative; Range passthrough |
| APK growth from `.so` | One ABI only (armeabi-v7a), ~0.8 MB total |
| Source churn | Source isolated in `Ia.java`; swap provider adapter only |

## 13. Dependencies

- **Internet Archive** APIs (search, metadata, download, thumbnails) — free, no key.
- **Conscrypt 2.5.2** (`conscrypt-android`, BoringSSL).
- Android SDK build-tools 34 + platform android-25 + JDK 17.

## 14. Verification evidence

- Conscrypt: `288 native methods` registered, "Conscrypt TLS ready".
- Standalone catalog: "Feature Films • 24" with posters, gateway stopped.
- Playback: `127.0.0.1:PORT/s?u=…sex_madness_512kb.mp4` → `H264_DEBUG decoded 320x240`,
  `FIRST_FRAME`, hardware decode, letterboxed.
