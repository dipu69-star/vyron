package io.github.dipu69_star.vyron;

import android.net.Uri;

/** One audio row from MediaStore.Audio (3.1 Music tab). */
public class AudioItem {
    public final long id;
    public final String title;
    public final String artist;
    public final long durationMs;
    public final long sizeBytes;
    public final Uri uri;
    /** Absolute file path (MediaStore DATA); may be null. */
    public final String path;
    /** MediaStore DATE_ADDED, in seconds since epoch. */
    public final long dateAddedSec;

    public AudioItem(long id, String title, String artist, long durationMs,
                     long sizeBytes, Uri uri, String path, long dateAddedSec) {
        this.id = id;
        this.title = title;
        this.artist = artist;
        this.durationMs = durationMs;
        this.sizeBytes = sizeBytes;
        this.uri = uri;
        this.path = path;
        this.dateAddedSec = dateAddedSec;
    }

    /** Stable key, same rule as VideoItem (path when known). */
    public String key() {
        return (path != null && !path.isEmpty()) ? path : uri.toString();
    }
}
