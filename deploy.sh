#!/bin/bash
set -e
cd "$(dirname "$0")"
APK=build/tinyplayer.apk
SERIAL="${1:-192.168.0.111:5555}"
[ -f "$APK" ] || { echo "build first"; exit 1; }
adb -s "$SERIAL" install -r "$APK"
adb -s "$SERIAL" shell monkey -p com.leo.tinyplayer -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1 || true
echo "installed + launched on $SERIAL"
