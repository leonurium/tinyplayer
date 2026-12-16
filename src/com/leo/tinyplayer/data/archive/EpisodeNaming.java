package com.leo.tinyplayer.data.archive;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// Pure helpers that turn Archive video filenames into clean episode labels.
// Handles the naming styles actually seen in public-domain collections:
//   "Get Smart S01E01 (Mr. Big).ia.mp4"   -> S1E1  "Mr. Big"
//   "s01e01_EntertheLoneRanger"           -> E1    "Enterthe Lone Ranger"
//   "Green Acres - 001 - Oliver Buys…"    -> E1    "Oliver Buys A Farm"
//   "Ken.Burns.The.Civil.War.1of9.The…"   -> E1    "The Cause"
//   "Shogun 1"                            -> E1
final class EpisodeNaming {

    private static final Pattern EXT =
            Pattern.compile("\\.(mp4|m4v|mkv|avi|mov|ia|ogv|webm|mpg|mpeg)$",
                    Pattern.CASE_INSENSITIVE);
    private static final Pattern DERIVATIVE = Pattern.compile("[ _-]\\d+kb$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern WORD = Pattern.compile("[A-Za-z0-9]+");

    private static final Pattern SE = Pattern.compile(
            "[Ss](\\d{1,2})\\s*[._-]?\\s*[Ee](\\d{1,3})");
    private static final Pattern NX = Pattern.compile("\\b(\\d{1,2})x(\\d{1,3})\\b");
    private static final Pattern OF = Pattern.compile(
            "\\b(\\d{1,3})\\s*of\\s*(\\d{1,3})\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern EP = Pattern.compile(
            "\\b(?:episode|ep)[\\s._-]*(\\d{1,3})", Pattern.CASE_INSENSITIVE);
    private static final Pattern LEAD_NUM = Pattern.compile("^(\\d{1,3})\\s*[-.)]\\s*");
    private static final Pattern DASH = Pattern.compile("\\s-\\s*(\\d{1,3})\\s*-\\s*");
    private static final Pattern TRAIL = Pattern.compile("\\s+(\\d{1,3})$");

    static final class Parsed {
        final int season;
        final int number;
        final String title;

        Parsed(int season, int number, String title) {
            this.season = season;
            this.number = number;
            this.title = title;
        }
    }

    private EpisodeNaming() {
    }

    // Filename -> stable grouping key + display stem (all extensions/derivatives gone).
    static String stem(String name) {
        String s = name;
        int slash = Math.max(s.lastIndexOf('/'), s.lastIndexOf('\\'));
        if (slash >= 0) s = s.substring(slash + 1);
        while (EXT.matcher(s).find()) s = EXT.matcher(s).replaceFirst("");
        s = DERIVATIVE.matcher(s).replaceFirst("");
        return s.trim();
    }

    // Longest leading run of whole words shared by every stem (e.g. "Green Acres").
    // Stripping it removes the repeated show name so rows show only the episode.
    static String commonPrefix(List<String> stems) {
        if (stems.isEmpty()) return "";
        List<int[]> first = words(stems.get(0));
        if (first.isEmpty()) return "";
        int common = first.size();
        String[] tokens = wordsOf(stems.get(0));
        for (int i = 1; i < stems.size(); i++) {
            String[] other = wordsOf(stems.get(i));
            int n = Math.min(common, other.length);
            int k = 0;
            while (k < n && tokens[k].equalsIgnoreCase(other[k])) k++;
            common = Math.min(common, k);
            if (common == 0) return "";
        }
        if (common == 0) return "";
        int[] last = first.get(common - 1);
        return stems.get(0).substring(0, last[1]);
    }

    static Parsed parse(String rest) {
        if (rest == null) rest = "";
        int season = 0;
        int number = 0;
        String remainder = rest;

        Matcher m;
        if ((m = SE.matcher(rest)).find()) {
            season = num(m.group(1));
            number = num(m.group(2));
            remainder = cut(rest, m.start(), m.end());
        } else if ((m = NX.matcher(rest)).find()) {
            season = num(m.group(1));
            number = num(m.group(2));
            remainder = cut(rest, m.start(), m.end());
        } else if ((m = OF.matcher(rest)).find()) {
            number = num(m.group(1));
            remainder = cut(rest, m.start(), m.end());
        } else if ((m = EP.matcher(rest)).find()) {
            number = num(m.group(1));
            remainder = cut(rest, m.start(), m.end());
        } else if ((m = LEAD_NUM.matcher(rest)).find()) {
            number = num(m.group(1));
            remainder = cut(rest, m.start(), m.end());
        } else if ((m = DASH.matcher(rest)).find()) {
            number = num(m.group(1));
            remainder = cut(rest, m.start(), m.end());
        } else if ((m = TRAIL.matcher(rest)).find()) {
            number = num(m.group(1));
            remainder = cut(rest, m.start(), m.end());
        }

        return new Parsed(season, number, humanize(remainder));
    }

    private static String cut(String s, int start, int end) {
        return s.substring(0, start) + " " + s.substring(end);
    }

    // "TheLoneRangerFightsOn" -> "The Lone Ranger Fights On"; "(Mr. Big)" -> "Mr. Big".
    static String humanize(String raw) {
        String s = raw.replace('_', ' ').replace('.', ' ').replace('-', ' ');
        s = s.replaceAll("(?<=[a-z0-9])(?=[A-Z])", " ");
        s = s.replaceAll("\\s+", " ").trim();
        // Drop a dangling "(…" left when the filename truncated a bracket group,
        // or a dangling ")" when the opener was truncated.
        while (count(s, '(') > count(s, ')')) {
            int i = s.lastIndexOf('(');
            if (i < 0) break;
            s = s.substring(0, i).trim();
        }
        while (count(s, ')') > count(s, '(')) {
            int i = s.lastIndexOf(')');
            if (i < 0) break;
            s = s.substring(0, i) + s.substring(i + 1);
        }
        s = s.trim();
        // Strip a matched outer bracket pair: "(Mr. Big)" -> "Mr. Big".
        while (s.length() >= 2
                && ((s.charAt(0) == '(' && s.charAt(s.length() - 1) == ')')
                || (s.charAt(0) == '[' && s.charAt(s.length() - 1) == ']'))) {
            s = s.substring(1, s.length() - 1).trim();
        }
        s = s.replaceAll("^[\\s:,.()\\[\\]\\-]+", "").replaceAll("[\\s:,.()\\[\\]\\-]+$", "").trim();
        if (s.length() > 80) s = s.substring(0, 80).trim() + "\u2026";
        return titleCase(s);
    }

    // "mr big" -> "Mr Big"; leaves already-mixed case ("Mr. Big") intact.
    private static String titleCase(String s) {
        boolean lower = s.equals(s.toLowerCase(Locale.US));
        if (!lower) return s;
        StringBuilder out = new StringBuilder(s.length());
        boolean start = true;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isLetter(c)) {
                out.append(start ? Character.toUpperCase(c) : c);
                start = false;
            } else {
                out.append(c);
                start = c == ' ';
            }
        }
        return out.toString();
    }

    private static int count(String s, char c) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) == c) n++;
        return n;
    }

    private static String[] wordsOf(String s) {
        Matcher w = WORD.matcher(s);
        java.util.ArrayList<String> out = new java.util.ArrayList<String>();
        while (w.find()) out.add(w.group());
        return out.toArray(new String[0]);
    }

    private static List<int[]> words(String s) {
        Matcher w = WORD.matcher(s);
        java.util.ArrayList<int[]> out = new java.util.ArrayList<int[]>();
        while (w.find()) out.add(new int[]{w.start(), w.end()});
        return out;
    }

    private static int num(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
