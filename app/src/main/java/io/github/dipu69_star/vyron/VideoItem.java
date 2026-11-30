package io.github.dipu69_star.vyron;

import android.net.Uri;

/** One video row from MediaStore. */
public class VideoItem {
    public final long id;
    public final String title;
    public final long durationMs;
    public final long sizeBytes;
    public final int width;
    public final int height;
    public final Uri uri;
    /** Absolute file path (MediaStore DATA); may be null on exotic providers. */
    public final String path;
    /** MediaStore DATE_ADDED, in seconds since epoch. */
    public final long dateAddedSec;

    public VideoItem(long id, String title, long durationMs, long sizeBytes,
                     int width, int height, Uri uri, String path, long dateAddedSec) {
        this.id = id;
        this.title = title;
        this.durationMs = durationMs;
        this.sizeBytes = sizeBytes;
        this.width = width;
        this.height = height;
        this.uri = uri;
        this.path = path;
        this.dateAddedSec = dateAddedSec;
    }

    /** True for portrait videos (taller than wide) — the Shorts feed. */
    public boolean isVertical() {
        return width > 0 && height > width;
    }

    /** Stable key used in the database (play_state / playlist_items). */
    public String key() {
        return (path != null && !path.isEmpty()) ? path : uri.toString();
    }

    /** Parent folder path, or "" when the file path is unknown. */
    public String folderPath() {
        if (path == null) return "";
        int slash = path.lastIndexOf('/');
        return slash > 0 ? path.substring(0, slash) : "";
    }

    /** Display name of the containing folder. */
    public String folderName() {
        String folder = folderPath();
        if (folder.isEmpty()) return "Unknown folder";
        int slash = folder.lastIndexOf('/');
        return slash >= 0 ? folder.substring(slash + 1) : folder;
    }

    /** "1:02:03" or "2:34" */
    public static String formatDuration(long ms) {
        if (ms < 0) ms = 0;
        long totalSec = ms / 1000;
        long h = totalSec / 3600;
        long m = (totalSec % 3600) / 60;
        long s = totalSec % 60;
        if (h > 0) {
            return h + ":" + pad(m) + ":" + pad(s);
        }
        return m + ":" + pad(s);
    }

    private static String pad(long v) {
        return v < 10 ? "0" + v : String.valueOf(v);
    }

    /** "12.4 MB" / "1.2 GB" */
    public static String formatSize(long bytes) {
        if (bytes <= 0) return "0 B";
        String[] units = {"B", "KB", "MB", "GB", "TB"};
        int i = 0;
        double v = bytes;
        while (v >= 1024 && i < units.length - 1) {
            v /= 1024;
            i++;
        }
        if (i == 0) return bytes + " B";
        return String.format(java.util.Locale.US, "%.1f %s", v, units[i]);
    }
}
