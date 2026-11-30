package io.github.dipu69_star.vyron;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parser for FTP LIST output lines, 2.4. Pure Java (no Android imports).
 *
 * Handles the two shapes real servers send:
 *   Unix:  -rw-r--r-- 1 user group 1234567 Feb  3 10:24 My Video.mp4
 *          drwxr-xr-x 2 user group    4096 Jan 15  2024 Movies
 *          lrwxrwxrwx 1 user group      11 Mar  4  2023 link -> /target
 *   DOS:   12-31-24  01:00PM <DIR>          Folder Name
 *          01-15-24  10:24AM            1234567 file.mp4
 *
 * File names may contain spaces in both formats. Lines that match
 * neither shape (totals, blanks, exotic formats) return null.
 */
public final class FtpListParser {

    private FtpListParser() { }

    // perms, size, month, day, year-or-time, name
    private static final Pattern UNIX = Pattern.compile(
            "^([dl-])[rwxstST-]{9}[@+.]?\\s+\\d+\\s+\\S+\\s+\\S+\\s+(\\d+)"
                    + "\\s+[A-Za-z]{3}\\s+\\d{1,2}\\s+(?:\\d{4}|\\d{1,2}:\\d{2})"
                    + "\\s+(.+)$");

    // date, time, <DIR>|size, name
    private static final Pattern DOS = Pattern.compile(
            "^\\d{2,4}-\\d{2}-\\d{2,4}\\s+\\d{1,2}:\\d{2}\\s*[AP]M"
                    + "\\s+(<DIR>|\\d+)\\s+(.+)$",
            Pattern.CASE_INSENSITIVE);

    /**
     * Parses one LIST line into an entry under {@code dirPath}, or null
     * when the line is not a file entry (or is "." / "..").
     */
    public static NetEntry parse(String line, String dirPath) {
        if (line == null) return null;
        String s = line.trim();
        if (s.isEmpty() || s.startsWith("total ")) return null;

        Matcher m = UNIX.matcher(s);
        if (m.matches()) {
            boolean dir = "d".equals(m.group(1));
            long size = parseLong(m.group(2), -1);
            String name = m.group(3).trim();
            if ("l".equals(m.group(1))) {
                // Symlink: "name -> target" -- keep the link's own name.
                int arrow = name.indexOf(" -> ");
                if (arrow >= 0) name = name.substring(0, arrow);
                // A symlink's type is unknowable from LIST; treat it as a
                // file so video links stay playable.
                dir = false;
            }
            return entry(name, dir, size, dirPath);
        }

        m = DOS.matcher(s);
        if (m.matches()) {
            boolean dir = "<DIR>".equalsIgnoreCase(m.group(1));
            long size = dir ? -1 : parseLong(m.group(1), -1);
            return entry(m.group(2).trim(), dir, size, dirPath);
        }

        return null;
    }

    private static NetEntry entry(String name, boolean dir, long size,
                                  String dirPath) {
        if (name == null || name.isEmpty()
                || ".".equals(name) || "..".equals(name)) {
            return null;
        }
        return new NetEntry(name, NetFiles.joinPath(dirPath, name), dir, size);
    }

    private static long parseLong(String s, long fallback) {
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
