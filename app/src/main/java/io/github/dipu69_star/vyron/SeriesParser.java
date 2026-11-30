package io.github.dipu69_star.vyron;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Series detection for the Home library groups (3.4 vc21).
 *
 * The user downloads an anime series episode by episode into one
 * physical folder and wants the whole series presented as ONE card
 * on Home, not scattered through the folder's card. This parser
 * extracts a (series title, season, episode) triple from a file
 * name, conservatively: when no confident episode marker is found
 * it returns null and the file simply stays in its folder group.
 *
 * Rules:
 *  - Bracketed release-group tags ([AnimeDubHindi]) are stripped
 *    first, wherever they appear.
 *  - The primary marker is SxxExx ("Blue Box S02E01"); the
 *    fallback markers are "EP 12" / "E12" style, requiring a
 *    separator before the marker so ordinary words ending in E
 *    never match.
 *  - The series title is the text before the marker, with common
 *    quality / codec / source tokens removed (720p, x264, WEB-DL,
 *    NF, Multi Audio, ESub, …), separators normalised to spaces
 *    and a trailing "(year)" dropped.
 *  - The title must be non-empty and contain a letter; the marker
 *    numbers must be sane (season 0–99, episode 1–999).
 *
 * Pure Java (no Android imports) so the rules can be unit-tested
 * on a desktop JVM.
 */
public final class SeriesParser {

    /** One parsed episode: cleaned display title + numbers. */
    public static final class Ep {
        public final String title;
        public final int season;
        public final int episode;

        Ep(String title, int season, int episode) {
            this.title = title;
            this.season = season;
            this.episode = episode;
        }
    }

    // "Title S02E01" — the title part is everything before the
    // marker (separators between title/S and S/E are allowed).
    private static final Pattern SXXEYY = Pattern.compile(
            "^(.*?)\\s*[\\s._\\-]*S(\\d{1,2})[\\s._\\-]*E(\\d{1,3})(?!\\d)",
            Pattern.CASE_INSENSITIVE);

    // "Title EP 01" / "Title E01" / "Title - Ep. 3" — a separator
    // before the marker is mandatory (conservative), and the
    // marker must not be glued to a preceding letter or digit.
    private static final Pattern EP_MARK = Pattern.compile(
            "^(.*?)[\\s._\\-]+(?:EP|E)[\\s._\\-]*(\\d{1,3})(?!\\d)",
            Pattern.CASE_INSENSITIVE);

    // Release / quality tokens stripped from the title candidate.
    // Matched as whole words or hyphen/space phrases, case-insens.
    private static final Pattern JUNK = Pattern.compile(
            "(?i)\\b(?:multi[\\s._\\-]*audio|480p|720p|1080p|2160p|4320p"
                    + "|4k|8k|x264|x265|h[\\s._\\-]?264|h[\\s._\\-]?265|hevc|avc"
                    + "|web[\\s._\\-]?dl|webrip|bluray|bdrip|brrip|hdtv|hdrip"
                    + "|dvdrip|nf|amzn|esubs?|subs?|subbed|dub|dubbed)\\b");

    private static final Pattern BRACKETS =
            Pattern.compile("\\[[^\\]]*\\]");
    private static final Pattern TRAILING_YEAR =
            Pattern.compile("\\s*\\(\\d{4}\\)\\s*$");
    private static final Pattern MULTI_SPACE =
            Pattern.compile("\\s+");

    private SeriesParser() { }

    /**
     * Parses a file name (with or without extension) into an
     * episode triple, or returns null when the name carries no
     * confident episode marker / no usable series title.
     */
    public static Ep parse(String fileName) {
        if (fileName == null) return null;
        String name = fileName;
        // Drop the extension (last dot segment, when short).
        int dot = name.lastIndexOf('.');
        if (dot > 0 && name.length() - dot <= 6) {
            name = name.substring(0, dot);
        }
        // Release-group tags: [AnimeDubHindi] etc.
        name = BRACKETS.matcher(name).replaceAll(" ");
        name = name.trim();
        if (name.isEmpty()) return null;

        Matcher m = SXXEYY.matcher(name);
        if (m.find()) {
            String title = cleanTitle(m.group(1));
            int season = parseInt(m.group(2), -1);
            int episode = parseInt(m.group(3), -1);
            if (title != null && season >= 0 && episode >= 1) {
                return new Ep(title, season, episode);
            }
            return null; // an SxxExx marker with no title is not a series
        }
        m = EP_MARK.matcher(name);
        if (m.find()) {
            String title = cleanTitle(m.group(1));
            int episode = parseInt(m.group(2), -1);
            if (title != null && episode >= 1) {
                return new Ep(title, 0, episode);
            }
        }
        return null;
    }

    /** Grouping key for a parsed title (case/space-insensitive). */
    public static String keyOf(String title) {
        return title.toLowerCase(Locale.US).trim()
                .replaceAll("\\s+", " ");
    }

    /**
     * Cleans a raw title candidate: strips junk tokens, turns
     * separator characters into spaces, drops a trailing (year),
     * collapses whitespace. Returns null when nothing letter-like
     * remains.
     */
    private static String cleanTitle(String raw) {
        if (raw == null) return null;
        String t = JUNK.matcher(raw).replaceAll(" ");
        t = t.replace('_', ' ');
        // A dot is a word separator in scene-style names
        // ("some.show" -> "some show") but part of the title in
        // "Kaiju No. 8": only a dot glued to word characters on
        // both sides becomes a space.
        StringBuilder sb = new StringBuilder(t.length());
        for (int i = 0; i < t.length(); i++) {
            char ch = t.charAt(i);
            if (ch == '.' && i > 0 && i + 1 < t.length()
                    && Character.isLetterOrDigit(t.charAt(i - 1))
                    && Character.isLetterOrDigit(t.charAt(i + 1))) {
                sb.append(' ');
            } else {
                sb.append(ch);
            }
        }
        t = sb.toString();
        t = TRAILING_YEAR.matcher(t).replaceAll("");
        t = MULTI_SPACE.matcher(t).replaceAll(" ").trim();
        // Trailing separators left by the marker cut ("Title -").
        while (!t.isEmpty()
                && "-–—:·|.".indexOf(t.charAt(t.length() - 1)) >= 0) {
            t = t.substring(0, t.length() - 1).trim();
        }
        if (t.isEmpty()) return null;
        boolean hasLetter = false;
        for (int i = 0; i < t.length(); i++) {
            if (Character.isLetter(t.charAt(i))) {
                hasLetter = true;
                break;
            }
        }
        return hasLetter ? t : null;
    }

    private static int parseInt(String s, int fallback) {
        try {
            return Integer.parseInt(s);
        } catch (Exception e) {
            return fallback;
        }
    }
}
