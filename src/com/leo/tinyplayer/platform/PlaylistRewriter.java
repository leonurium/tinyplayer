package com.leo.tinyplayer.platform;

import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// Rewrites an HLS playlist so every referenced URI (media segments, nested
// playlists, EXT-X-KEY/MAP URIs) points back at the local proxy instead of the
// original https host. Pure string transform — no I/O, easy to reason about.
final class PlaylistRewriter {

    interface Mapper {
        String map(String absoluteUrl);
    }

    private static final Pattern URI_ATTR = Pattern.compile("URI=\"([^\"]+)\"");

    private PlaylistRewriter() {
    }

    static String rewrite(String text, String baseUrl, Mapper mapper) {
        StringBuilder out = new StringBuilder(text.length() + 256);
        String[] lines = text.split("\r?\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            String trimmed = line.trim();
            if (trimmed.length() == 0 || trimmed.startsWith("#EXTM3U")) {
                out.append(line);
            } else if (trimmed.startsWith("#")) {
                out.append(rewriteAttributes(line, baseUrl, mapper));
            } else {
                out.append(mapper.map(resolve(baseUrl, trimmed)));
            }
            if (i < lines.length - 1) out.append('\n');
        }
        String result = out.toString();
        if (!result.endsWith("\n")) result += "\n";
        return result;
    }

    private static String rewriteAttributes(String line, String baseUrl, Mapper mapper) {
        if (line.indexOf("URI=\"") < 0) return line;
        Matcher m = URI_ATTR.matcher(line);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String abs = resolve(baseUrl, m.group(1));
            m.appendReplacement(sb, Matcher.quoteReplacement("URI=\"" + mapper.map(abs) + "\""));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static String resolve(String base, String ref) {
        try {
            return new URL(new URL(base), ref).toString();
        } catch (Exception e) {
            return ref;
        }
    }
}
