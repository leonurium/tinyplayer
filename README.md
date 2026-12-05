# TinyPlayer — a standalone, ~0.8 MB movie app for the Rockchip RK3128 projector

Runs **fully on the device** over its own Wi-Fi — **no LAN helper, no Mac, no companion
server**. It browses the **Internet Archive** film library, and plays titles with the device's
hardware decoder.

Target: DLP "C80 Pro" projector — Android 7.1.2 (API 25), RK3128 quad Cortex-A7 (32-bit),
~1 GB RAM, 1280×720. Built to be tiny (`~0.8 MB`) and light.

## The one hard problem, and the fix

This device's own TLS is dead: the Rockchip FFPlayer (**ffmpeg 2.0, 2017**) cannot negotiate
modern HTTPS, and Android 7's libcore (`HttpsURLConnection`) hangs on modern TLS. Without a fix
the app can't reach `archive.org`.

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
│ Archive catalog/search ── HTTPS (Conscrypt) ──► archive.org
│ Poster images ────────── HTTPS (Conscrypt) ──► archive.org
│                                                  │
│ MediaPlayer ◄─ http://127.0.0.1:PORT/s?u=… ◄─ LocalProxy
│  (RK VPU)                                    └─ HTTPS (Conscrypt) ─► stream
└───────────────────────────────────────────────┘
No LAN. Self-contained.
```

## Source: Internet Archive

Internet Archive is an **item-based library** (string identifiers + files), not a streaming API:
- Search: `advancedsearch.php` → identifiers, titles, years, descriptions.
- Metadata: `/metadata/{id}` → list of files.
- Play: pick the smallest / `512Kb` MP4 derivative (gentlest on the Cortex-A7) from
  `https://archive.org/download/{id}/{file}`.

It's free, keyless, and legal — but its catalog is **public-domain / classic film** (Chaplin,
film noir, silent era, classic TV), not new releases.

## Build / install

```
tools/install-sdk.sh          # once: JDK17 + platform-25 + build-tools 34
./build.sh                    # -> build/tinyplayer.apk (~0.8 MB)
./deploy.sh 192.168.0.111:5555
```

First run shows "Feature Films" automatically — no configuration, no server URL.

## Files

- `src/com/leo/tinyplayer/MainActivity.java` — Archive catalog, search, TV, d-pad list
- `src/com/leo/tinyplayer/PlayerActivity.java` — native `MediaPlayer` + SurfaceView, aspect fit
- `src/com/leo/tinyplayer/Ia.java` — Internet Archive catalog + MP4 resolution
- `src/com/leo/tinyplayer/LocalProxy.java` — on-device HTTPS→cleartext loopback proxy
- `src/com/leo/tinyplayer/Tls.java` — Conscrypt TLS bootstrap
- `src/com/leo/tinyplayer/Http.java`, `Item.java`, `PosterCache.java`
- `libs/` — Conscrypt `classes.jar` + `armeabi-v7a/libconscrypt_jni.so`
- `build.sh`, `deploy.sh`, `tools/install-sdk.sh`
- `docs/` — PRD, architecture (Clean Architecture), design

## Verified on the device

- Conscrypt loaded (`288 native methods`, "Conscrypt TLS ready").
- Archive catalog + posters loaded over HTTPS **with the LAN gateway stopped**.
- "Sex Madness" played: `127.0.0.1` proxy → MP4 → `H264_DEBUG decoded 320x240`, `FIRST_FRAME`,
  hardware decode, letterboxed.
