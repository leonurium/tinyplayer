./build.sh >/dev/null || exit 1
JH="${JAVA_HOME:-/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home}"
OUT=build/check
rm -rf "$OUT"; mkdir -p "$OUT"
"$JH/bin/javac" -cp build/classes -d "$OUT" tools/Lk21Check.java || exit 1
"$JH/bin/java" -Djava.library.path=build/native -cp "$OUT:build/classes" \
    com.leo.tinyplayer.data.lk21.Lk21Check tools/lk21-fixtures
