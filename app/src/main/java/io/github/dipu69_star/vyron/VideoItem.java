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

    public VideoItem(long id, String title, long durationMs, long sizeBytes,
                     int width, int height, Uri uri) {
        this.id = id;
        this.title = title;
        this.durationMs = durationMs;
        this.sizeBytes = sizeBytes;
        this.width = width;
        this.height = height;
        this.uri = uri;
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
