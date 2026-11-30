package io.github.dipu69_star.vyron;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parser for external subtitle files (2.3): SubRip (.srt), WebVTT (.vtt)
 * and ASS/SSA (.ass/.ssa). Pure Java (no Android imports) so the parsing
 * rules stay simple and testable.
 *
 * Cue text keeps basic inline styling markers — &lt;i&gt;, &lt;b&gt; and
 * &lt;u&gt; tags are preserved (lower-cased) for the player to render as
 * spans; every other tag is stripped. ASS dialogue is rendered as plain
 * text: override blocks ({...}) are removed and \N becomes a newline,
 * with no styling, positioning or karaoke timing.
 *
 * Decoding: UTF-16 BOMs are honoured, then strict UTF-8 is tried (the
 * usual encoding for Bangla and most other scripts), falling back to
 * ISO-8859-1 when the bytes are not valid UTF-8.
 */
public final class Subtitles {

    public static final class Cue {
        public final long startMs;
        public final long endMs;
        public final String text;

        public Cue(long startMs, long endMs, String text) {
            this.startMs = startMs;
            this.endMs = endMs;
            this.text = text;
        }
    }

    private Subtitles() { }

    // ------------------------------------------------------------------
    // Decoding
    // ------------------------------------------------------------------

    public static String decode(byte[] bytes) {
        if (bytes == null || bytes.length == 0) return "";
        // UTF-16 BOMs.
        if (bytes.length >= 2) {
            int b0 = bytes[0] & 0xFF;
            int b1 = bytes[1] & 0xFF;
            if (b0 == 0xFF && b1 == 0xFE) {
                return new String(bytes, 2, bytes.length - 2,
                        StandardCharsets.UTF_16LE);
            }
            if (b0 == 0xFE && b1 == 0xFF) {
                return new String(bytes, 2, bytes.length - 2,
                        StandardCharsets.UTF_16BE);
            }
        }
        // Strict UTF-8 first.
        try {
            CharsetDecoder dec = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT);
            CharBuffer out = dec.decode(ByteBuffer.wrap(bytes));
            String s = out.toString();
            if (s.startsWith("\uFEFF")) s = s.substring(1);
            return s;
        } catch (CharacterCodingException e) {
            // Not UTF-8: ISO-8859-1 maps every byte, so it never fails.
            return new String(bytes, StandardCharsets.ISO_8859_1);
        }
    }

    /** decode() with an optional forced charset (see parse). */
    private static String decodeWith(byte[] bytes, String charsetName) {
        if (bytes == null || bytes.length == 0) return "";
        if (charsetName == null || "auto".equals(charsetName)) {
            return decode(bytes);
        }
        try {
            java.nio.charset.Charset cs =
                    java.nio.charset.Charset.forName(charsetName);
            int offset = 0;
            // A BOM, when present, still wins over the forced choice
            // for UTF-16: the two BOM bytes are not content.
            if (bytes.length >= 2) {
                int b0 = bytes[0] & 0xFF;
                int b1 = bytes[1] & 0xFF;
                if ((b0 == 0xFF && b1 == 0xFE) || (b0 == 0xFE && b1 == 0xFF)) {
                    return decode(bytes);
                }
                if (cs == StandardCharsets.UTF_8
                        && b0 == 0xEF && b1 == 0xBB
                        && bytes.length >= 3 && (bytes[2] & 0xFF) == 0xBF) {
                    offset = 3;
                }
            }
            return new String(bytes, offset, bytes.length - offset, cs);
        } catch (Exception e) {
            return decode(bytes);
        }
    }

    // ------------------------------------------------------------------
    // Entry point
    // ------------------------------------------------------------------

    public static List<Cue> parse(byte[] bytes) {
        return parse(bytes, null);
    }

    /**
     * As {@link #parse(byte[])}, with an explicit charset for the
     * file's bytes (the Settings "Subtitle text encoding" choice).
     * A null or "auto" charset keeps the auto-detection in
     * {@link #decode(byte[])}; a named charset is used as-is, with
     * a UTF-16 BOM still honoured when present. Unknown charsets
     * fall back to auto-detection rather than failing the load.
     */
    public static List<Cue> parse(byte[] bytes, String charsetName) {
        String text = decodeWith(bytes, charsetName);
        if (text == null || text.isEmpty()) return new ArrayList<>();
        List<Cue> cues = looksLikeAss(text) ? parseAss(text) : parseCueBlocks(text);
        Collections.sort(cues, new Comparator<Cue>() {
            @Override
            public int compare(Cue a, Cue b) {
                return Long.compare(a.startMs, b.startMs);
            }
        });
        return cues;
    }

    private static boolean looksLikeAss(String text) {
        return text.contains("[Events]") && text.contains("Dialogue:");
    }

    /** Index of the cue visible at time t, or -1 (binary search). */
    public static int indexAt(List<Cue> cues, long t) {
        int lo = 0;
        int hi = cues.size() - 1;
        int ans = -1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (cues.get(mid).startMs <= t) {
                ans = mid;
                lo = mid + 1;
            } else {
                hi = mid - 1;
            }
        }
        if (ans >= 0 && t < cues.get(ans).endMs) return ans;
        return -1;
    }

    // ------------------------------------------------------------------
    // SRT / WebVTT (block format)
    // ------------------------------------------------------------------

    /** "00:00:01,000 --> 00:00:04,000" or "01:02.500 --> 01:05.000 ...". */
    private static final Pattern TS_LINE = Pattern.compile(
            "(\\d{1,2}:\\d{2}:\\d{2}[.,]\\d{1,3}|\\d{1,2}:\\d{2}[.,]\\d{1,3})"
                    + "\\s*-->\\s*"
                    + "(\\d{1,2}:\\d{2}:\\d{2}[.,]\\d{1,3}|\\d{1,2}:\\d{2}[.,]\\d{1,3})");

    private static List<Cue> parseCueBlocks(String text) {
        List<Cue> cues = new ArrayList<>();
        String norm = text.replace("\r\n", "\n").replace('\r', '\n');
        // Blocks are separated by blank lines. This one loop covers SRT
        // (index line, timing line, text) and VTT (optional identifier,
        // timing line, text); header/NOTE/STYLE blocks have no timing
        // line and are skipped naturally.
        for (String block : norm.split("\n[ \t]*\n")) {
            String[] lines = block.split("\n");
            int tsIdx = -1;
            long start = -1;
            long end = -1;
            for (int i = 0; i < lines.length; i++) {
                Matcher m = TS_LINE.matcher(lines[i]);
                if (m.find()) {
                    tsIdx = i;
                    start = parseTimestamp(m.group(1));
                    end = parseTimestamp(m.group(2));
                    break;
                }
            }
            if (tsIdx < 0 || end < 0) continue;
            StringBuilder sb = new StringBuilder();
            for (int i = tsIdx + 1; i < lines.length; i++) {
                if (sb.length() > 0) sb.append('\n');
                sb.append(lines[i]);
            }
            String cleaned = cleanText(sb.toString());
            if (!cleaned.isEmpty()) {
                cues.add(new Cue(start, Math.max(end, start), cleaned));
            }
        }
        return cues;
    }

    /** "HH:MM:SS,mmm" / "HH:MM:SS.mmm" / "MM:SS.mmm" → milliseconds. */
    private static long parseTimestamp(String ts) {
        try {
            String[] parts = ts.trim().split(":");
            long h = 0;
            long m;
            String secPart;
            if (parts.length == 3) {
                h = Long.parseLong(parts[0]);
                m = Long.parseLong(parts[1]);
                secPart = parts[2];
            } else if (parts.length == 2) {
                m = Long.parseLong(parts[0]);
                secPart = parts[1];
            } else {
                return -1;
            }
            int dot = -1;
            for (int i = 0; i < secPart.length(); i++) {
                char c = secPart.charAt(i);
                if (c == ',' || c == '.') {
                    dot = i;
                    break;
                }
            }
            long s = Long.parseLong(dot >= 0 ? secPart.substring(0, dot) : secPart);
            long ms = 0;
            if (dot >= 0) {
                String frac = secPart.substring(dot + 1);
                if (frac.length() > 3) frac = frac.substring(0, 3);
                while (frac.length() < 3) frac = frac + "0";
                ms = Long.parseLong(frac);
            }
            return ((h * 60 + m) * 60 + s) * 1000 + ms;
        } catch (Exception e) {
            return -1;
        }
    }

    // ------------------------------------------------------------------
    // ASS / SSA
    // ------------------------------------------------------------------

    private static List<Cue> parseAss(String text) {
        List<Cue> cues = new ArrayList<>();
        String norm = text.replace("\r\n", "\n").replace('\r', '\n');
        String[] format = null;
        boolean inEvents = false;
        for (String rawLine : norm.split("\n")) {
            String line = rawLine.trim();
            if (line.startsWith("[")) {
                inEvents = "[Events]".equalsIgnoreCase(line);
                continue;
            }
            if (!inEvents) continue;
            if (line.regionMatches(true, 0, "Format:", 0, 7)) {
                String[] f = line.substring(7).split(",");
                format = new String[f.length];
                for (int i = 0; i < f.length; i++) {
                    format[i] = f[i].trim().toLowerCase();
                }
                continue;
            }
            if (!line.regionMatches(true, 0, "Dialogue:", 0, 9)) continue;
            String[] fields = format != null ? format
                    : new String[]{"layer", "start", "end", "style", "name",
                            "marginl", "marginr", "marginv", "effect", "text"};
            String body = line.substring(9).trim();
            // Split into at most fields.length parts so the Text field
            // keeps any commas it contains.
            String[] values = body.split(",", fields.length);
            if (values.length < fields.length) continue;
            int iStart = indexOf(fields, "start");
            int iEnd = indexOf(fields, "end");
            int iText = indexOf(fields, "text");
            if (iStart < 0 || iEnd < 0 || iText < 0) continue;
            long start = parseAssTime(values[iStart]);
            long end = parseAssTime(values[iEnd]);
            if (start < 0 || end < 0) continue;
            String t = values[iText]
                    .replace("\\N", "\n").replace("\\n", "\n")
                    .replace("\\h", " ")
                    .replaceAll("\\{[^}]*\\}", "");
            String cleaned = cleanText(t);
            if (!cleaned.isEmpty()) {
                cues.add(new Cue(start, Math.max(end, start), cleaned));
            }
        }
        return cues;
    }

    private static int indexOf(String[] arr, String value) {
        for (int i = 0; i < arr.length; i++) {
            if (arr[i].equals(value)) return i;
        }
        return -1;
    }

    /** ASS timestamps are "H:MM:SS.cc" (centiseconds). */
    private static long parseAssTime(String ts) {
        try {
            String[] parts = ts.trim().split(":");
            if (parts.length != 3) return -1;
            long h = Long.parseLong(parts[0]);
            long m = Long.parseLong(parts[1]);
            String secPart = parts[2];
            int dot = secPart.indexOf('.');
            long s = Long.parseLong(dot >= 0 ? secPart.substring(0, dot) : secPart);
            long cs = 0;
            if (dot >= 0) {
                String frac = secPart.substring(dot + 1);
                if (frac.length() > 2) frac = frac.substring(0, 2);
                while (frac.length() < 2) frac = frac + "0";
                cs = Long.parseLong(frac);
            }
            return ((h * 60 + m) * 60 + s) * 1000 + cs * 10;
        } catch (Exception e) {
            return -1;
        }
    }

    // ------------------------------------------------------------------
    // Text cleanup (shared)
    // ------------------------------------------------------------------

    private static final Pattern TAG_I_OPEN =
            Pattern.compile("<i(\\s[^>]*)?>", Pattern.CASE_INSENSITIVE);
    private static final Pattern TAG_I_CLOSE =
            Pattern.compile("</i\\s*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern TAG_B_OPEN =
            Pattern.compile("<b(\\s[^>]*)?>", Pattern.CASE_INSENSITIVE);
    private static final Pattern TAG_B_CLOSE =
            Pattern.compile("</b\\s*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern TAG_U_OPEN =
            Pattern.compile("<u(\\s[^>]*)?>", Pattern.CASE_INSENSITIVE);
    private static final Pattern TAG_U_CLOSE =
            Pattern.compile("</u\\s*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern TAG_ANY = Pattern.compile("<[^>]*>");

    /**
     * Strips markup while preserving &lt;i&gt;/&lt;b&gt;/&lt;u&gt; markers
     * (normalised to lower case) for the renderer, and unescapes the
     * common HTML entities. Line structure is preserved.
     */
    static String cleanText(String raw) {
        if (raw == null) return "";
        String[] lines = raw.split("\n", -1);
        StringBuilder out = new StringBuilder();
        for (String line : lines) {
            String s = line;
            // Park the styling tags we keep behind sentinels so the
            // general tag strip below cannot eat them, then restore.
            s = TAG_I_OPEN.matcher(s).replaceAll("\u0001");
            s = TAG_I_CLOSE.matcher(s).replaceAll("\u0002");
            s = TAG_B_OPEN.matcher(s).replaceAll("\u0003");
            s = TAG_B_CLOSE.matcher(s).replaceAll("\u0004");
            s = TAG_U_OPEN.matcher(s).replaceAll("\u0005");
            s = TAG_U_CLOSE.matcher(s).replaceAll("\u0006");
            s = TAG_ANY.matcher(s).replaceAll("");
            s = s.replace("\u0001", "<i>").replace("\u0002", "</i>")
                    .replace("\u0003", "<b>").replace("\u0004", "</b>")
                    .replace("\u0005", "<u>").replace("\u0006", "</u>");
            s = s.replace("&lt;", "<")
                    .replace("&gt;", ">")
                    .replace("&quot;", "\"")
                    .replace("&#39;", "'")
                    .replace("&apos;", "'")
                    .replace("&nbsp;", " ")
                    .replace("&amp;", "&");
            s = s.trim();
            if (out.length() > 0) out.append('\n');
            out.append(s);
        }
        return out.toString().trim();
    }
}
