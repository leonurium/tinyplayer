package com.leo.tinyplayer.data.lk21;

// Thin Java face for the bundled C scanner (jni/lk21_json.c). Every method
// returns plain Strings: the C side is the JNI glue in lk21_jni.c, registered
// from JNI_OnLoad. Keeps the APK small — no regex/parse machinery in Java.
final class Lk21Html {

    static {
        System.loadLibrary("tinyplayer_lk21");
    }

    private Lk21Html() {
    }

    // Value of the first "key":"..." — "" when absent.
    static native String jsonStr(String src, String key);

    // First "key":<number> — 0 when absent.
    static native double jsonNum(String src, String key);

    // HTML entity decode.
    static native String decode(String src);

    // Value of attribute name="..." inside the markup's first matching tag.
    static native String attr(String markup, String name);

    // Strip tags and collapse whitespace.
    static native String strip(String html);

    // Outer markup of the first <tag ...>...</tag> containing needle ("" = any).
    static native String element(String html, String tag, String needle);

    // First <tag ...> opening-tag markup — for void elements such as <img>.
    static native String elementOpen(String html, String tag);

    // Every <article ...>...</article> block.
    static native String[] articles(String html);

    static int num(String src, String key) {
        return (int) jsonNum(src, key);
    }

    static int indexOf(String src, String needle) {
        return src == null ? -1 : src.indexOf(needle);
    }

    static String slice(String src, int from, int to) {
        if (src == null || from < 0 || to <= from || to > src.length()) return "";
        return src.substring(from, to);
    }

    static String between(String src, String open, String close) {
        if (src == null) return "";
        int a = src.indexOf(open);
        if (a < 0) return "";
        a += open.length();
        int b = src.indexOf(close, a);
        return b < 0 ? "" : src.substring(a, b);
    }

    static String stripDecoded(String markup) {
        return decode(strip(markup));
    }
}
