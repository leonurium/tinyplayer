#!/bin/bash
set -e
cd "$(dirname "$0")"

export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home}"
export PATH="$JAVA_HOME/bin:$PATH"

SDK="$HOME/andtools/sdk"
BT="$SDK/build-tools/34.0.0"
PLAT="$SDK/platforms/android-25/android.jar"
OUT="build"
APK="$OUT/tinyplayer.apk"

if [ ! -x "$BT/aapt2" ]; then echo "missing $BT/aapt2 — run tools/install-sdk.sh"; exit 1; fi
if [ ! -f "$PLAT" ]; then echo "missing $PLAT"; exit 1; fi
if [ ! -x "$JAVA_HOME/bin/javac" ]; then echo "missing JDK at $JAVA_HOME"; exit 1; fi
if [ ! -f libs/classes.jar ] || [ ! -f libs/jni/armeabi-v7a/libconscrypt_jni.so ]; then
    echo "missing conscrypt libs (libs/classes.jar, libs/jni/armeabi-v7a/libconscrypt_jni.so)"; exit 1
fi

echo "[0/7] native lk21 scanner"
CC="${CC:-clang}"
mkdir -p "$OUT/native" "$OUT/native/armeabi-v7a"
# armv7 hard-float is what the Cortex-A7 RK3128 loads; -Os keeps it a few KB.
NDK="$SDK/ndk/25.1.8937393"
NDKCC="$NDK/toolchains/llvm/prebuilt/darwin-x86_64/bin/armv7a-linux-androideabi26-clang"
if [ -x "$NDKCC" ]; then
    "$NDKCC" -fPIC -shared -Os -fvisibility=hidden -Wl,--gc-sections -Wl,-s \
        -Wl,-soname,libtinyplayer_lk21.so -o "$OUT/native/armeabi-v7a/libtinyplayer_lk21.so" \
        jni/lk21_json.c jni/lk21_jni.c -I jni || { echo "ndk build failed"; exit 1; }
    echo "  armeabi-v7a: $(wc -c < "$OUT/native/armeabi-v7a/libtinyplayer_lk21.so") bytes"
fi
# Host copy with the JVM's library suffix, so tools/Lk21Check.java can load
# the exact same scanner on the build machine.
"$CC" -fPIC -shared -Os -o "$OUT/native/libtinyplayer_lk21.jnilib" \
    jni/lk21_json.c jni/lk21_jni.c -I jni -I "$JAVA_HOME/include" \
    -I "$JAVA_HOME/include/darwin" || { echo "native build failed"; exit 1; }

rm -rf "$OUT/gen" "$OUT/classes" "$OUT/dex" "$OUT/res.zip" "$OUT/unsigned.apk" "$OUT/aligned.apk" "$OUT/apklib" "$APK"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex" "$OUT/apklib/lib/armeabi-v7a"
[ -f "$OUT/native/armeabi-v7a/libtinyplayer_lk21.so" ] && \
    cp "$OUT/native/armeabi-v7a/libtinyplayer_lk21.so" "$OUT/apklib/lib/armeabi-v7a/"
cp libs/jni/armeabi-v7a/libconscrypt_jni.so "$OUT/apklib/lib/armeabi-v7a/"

echo "[1/7] aapt2 compile"
"$BT/aapt2" compile --dir res -o "$OUT/res.zip"

echo "[2/7] aapt2 link"
"$BT/aapt2" link -o "$OUT/app-res.apk" -I "$PLAT" \
    --manifest AndroidManifest.xml --java "$OUT/gen" "$OUT/res.zip"

echo "[3/7] javac"
find src "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
"$JAVA_HOME/bin/javac" --release 8 -classpath "$PLAT:libs/classes.jar" -d "$OUT/classes" @"$OUT/sources.txt"

echo "[4/7] d8"
find "$OUT/classes" -name '*.class' > "$OUT/classes.txt"
"$BT/d8" --release --min-api 25 --lib "$PLAT" --output "$OUT/dex" \
    libs/classes.jar @"$OUT/classes.txt"

echo "[5/7] package"
cp "$OUT/app-res.apk" "$OUT/unsigned.apk"
(cd "$OUT" && zip -q -j unsigned.apk dex/classes.dex)
(cd "$OUT/apklib" && zip -q -r ../unsigned.apk lib)
"$BT/zipalign" -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

echo "[6/7] sign"
if [ ! -f "$OUT/debug.keystore" ]; then
    "$JAVA_HOME/bin/keytool" -genkeypair -keystore "$OUT/debug.keystore" -alias k \
        -storepass android -keypass android -dname "CN=tinyplayer" \
        -keyalg RSA -keysize 2048 -validity 10000
fi
"$BT/apksigner" sign --ks "$OUT/debug.keystore" --ks-pass pass:android \
    --key-pass pass:android --out "$APK" "$OUT/aligned.apk"

echo "built: $APK ($(wc -c < "$APK") bytes)"
