package io.github.dipu69_star.vyron;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * VYRON's on-device database ("vyron.db").
 *
 * Tables:
 *   play_state(path PK, position, duration, play_count, last_played,
 *              favorite, completed) — one row per video ever played/starred.
 *              Since DB v2 it also carries the per-video player memory:
 *              audio_track, sub_track, sub_uri, aspect (see State).
 *   playlists(id PK, name, created)
 *   playlist_items(playlist_id, path, sort_order)
 *   url_history(url PK, last_played) — Network tab stream history.
 *
 * The key for a local video is its file path (MediaStore DATA); for a
 * streamed URL it is the URL itself. Everything stays on the device.
 */
public class VyronDb extends SQLiteOpenHelper {

    /** Name of the pre-2.0 SharedPreferences file that held resume positions,
     *  keyed by MediaStore id. Kept for the one-time migration / fallback. */
    public static final String LEGACY_PREFS = "positions";

    private static final String DB_NAME = "vyron.db";
    private static final int DB_VERSION = 2;

    public static class State {
        public long position = 0;
        public long duration = 0;
        public long playCount = 0;
        public long lastPlayed = 0;
        public boolean favorite = false;
        public boolean completed = false;
        /** Remembered embedded audio track (MediaPlayer TrackInfo index);
         *  -1 = never chosen, keep the player's default. */
        public int audioTrack = -1;
        /** Remembered subtitle choice: -2 = never chosen (sidecar
         *  auto-load may apply), -1 = subtitles off (or an external file,
         *  see subUri), >= 0 = embedded timed-text TrackInfo index. */
        public int subTrack = -2;
        /** Remembered external subtitle source (content:// URI from the
         *  file picker, or an absolute file path); null = none. When set,
         *  it wins over subTrack. */
        public String subUri = null;
        /** Remembered aspect mode (0 Fit, 1 Stretch, 2 Crop); -1 = unset. */
        public int aspect = -1;
    }

    public static class Playlist {
        public final long id;
        public final String name;
        public final int count;

        Playlist(long id, String name, int count) {
            this.id = id;
            this.name = name;
            this.count = count;
        }
    }

    public static class UrlEntry {
        public final String url;
        public final long lastPlayed;

        UrlEntry(String url, long lastPlayed) {
            this.url = url;
            this.lastPlayed = lastPlayed;
        }
    }

    public VyronDb(Context context) {
        super(context, DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE play_state("
                + "path TEXT PRIMARY KEY,"
                + "position INTEGER NOT NULL DEFAULT 0,"
                + "duration INTEGER NOT NULL DEFAULT 0,"
                + "play_count INTEGER NOT NULL DEFAULT 0,"
                + "last_played INTEGER NOT NULL DEFAULT 0,"
                + "favorite INTEGER NOT NULL DEFAULT 0,"
                + "completed INTEGER NOT NULL DEFAULT 0,"
                + "audio_track INTEGER NOT NULL DEFAULT -1,"
                + "sub_track INTEGER NOT NULL DEFAULT -2,"
                + "sub_uri TEXT,"
                + "aspect INTEGER NOT NULL DEFAULT -1)");
        db.execSQL("CREATE TABLE playlists("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "name TEXT NOT NULL,"
                + "created INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE TABLE playlist_items("
                + "playlist_id INTEGER NOT NULL,"
                + "path TEXT NOT NULL,"
                + "sort_order INTEGER NOT NULL DEFAULT 0,"
                + "PRIMARY KEY(playlist_id, path))");
        db.execSQL("CREATE TABLE url_history("
                + "url TEXT PRIMARY KEY,"
                + "last_played INTEGER NOT NULL DEFAULT 0)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            // 2.3: per-video player memory columns on play_state. The
            // defaults match the "never chosen" sentinels on State, so
            // existing rows keep behaving exactly as before.
            db.execSQL("ALTER TABLE play_state"
                    + " ADD COLUMN audio_track INTEGER NOT NULL DEFAULT -1");
            db.execSQL("ALTER TABLE play_state"
                    + " ADD COLUMN sub_track INTEGER NOT NULL DEFAULT -2");
            db.execSQL("ALTER TABLE play_state ADD COLUMN sub_uri TEXT");
            db.execSQL("ALTER TABLE play_state"
                    + " ADD COLUMN aspect INTEGER NOT NULL DEFAULT -1");
        }
    }

    // ------------------------------------------------------------------
    // play_state
    // ------------------------------------------------------------------

    private State readState(Cursor c) {
        State s = new State();
        s.position = c.getLong(0);
        s.duration = c.getLong(1);
        s.playCount = c.getLong(2);
        s.lastPlayed = c.getLong(3);
        s.favorite = c.getInt(4) != 0;
        s.completed = c.getInt(5) != 0;
        s.audioTrack = c.getInt(6);
        s.subTrack = c.getInt(7);
        s.subUri = c.isNull(8) ? null : c.getString(8);
        s.aspect = c.getInt(9);
        return s;
    }

    private static final String STATE_COLS =
            "position,duration,play_count,last_played,favorite,completed,"
                    + "audio_track,sub_track,sub_uri,aspect";

    /** Returns the state for a path, or null if the video was never touched. */
    public State getState(String path) {
        if (path == null) return null;
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.query("play_state", STATE_COLS.split(","),
                "path=?", new String[]{path}, null, null, null)) {
            if (c.moveToFirst()) return readState(c);
            return null;
        }
    }

    /** All states, keyed by path — used to decorate library rows in bulk. */
    public Map<String, State> getAllStates() {
        Map<String, State> out = new LinkedHashMap<>();
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.query("play_state",
                ("path," + STATE_COLS).split(","), null, null, null, null, null)) {
            while (c.moveToNext()) {
                String path = c.getString(0);
                State s = new State();
                s.position = c.getLong(1);
                s.duration = c.getLong(2);
                s.playCount = c.getLong(3);
                s.lastPlayed = c.getLong(4);
                s.favorite = c.getInt(5) != 0;
                s.completed = c.getInt(6) != 0;
                s.audioTrack = c.getInt(7);
                s.subTrack = c.getInt(8);
                s.subUri = c.isNull(9) ? null : c.getString(9);
                s.aspect = c.getInt(10);
                out.put(path, s);
            }
        }
        return out;
    }

    private void ensureRow(SQLiteDatabase db, String path) {
        ContentValues v = new ContentValues();
        v.put("path", path);
        db.insertWithOnConflict("play_state", null, v,
                SQLiteDatabase.CONFLICT_IGNORE);
    }

    /** Records that a video was opened: play count +1, last played = now. */
    public void markOpened(String path) {
        if (path == null) return;
        SQLiteDatabase db = getWritableDatabase();
        ensureRow(db, path);
        db.execSQL("UPDATE play_state SET play_count = play_count + 1,"
                + " last_played = ?, completed = 0 WHERE path = ?",
                new Object[]{System.currentTimeMillis(), path});
    }

    public void savePosition(String path, long position, long duration) {
        if (path == null) return;
        SQLiteDatabase db = getWritableDatabase();
        ensureRow(db, path);
        ContentValues v = new ContentValues();
        v.put("position", position);
        if (duration > 0) v.put("duration", duration);
        db.update("play_state", v, "path=?", new String[]{path});
    }

    public void setCompleted(String path, boolean completed) {
        if (path == null) return;
        SQLiteDatabase db = getWritableDatabase();
        ensureRow(db, path);
        ContentValues v = new ContentValues();
        v.put("completed", completed ? 1 : 0);
        if (completed) v.put("position", 0L);
        db.update("play_state", v, "path=?", new String[]{path});
    }

    public void setFavorite(String path, boolean favorite) {
        if (path == null) return;
        SQLiteDatabase db = getWritableDatabase();
        ensureRow(db, path);
        ContentValues v = new ContentValues();
        v.put("favorite", favorite ? 1 : 0);
        db.update("play_state", v, "path=?", new String[]{path});
    }

    public boolean isFavorite(String path) {
        State s = getState(path);
        return s != null && s.favorite;
    }

    // ------------------------------------------------------------------
    // Per-video player memory (2.3): audio track, subtitle choice and
    // aspect mode, restored by the player when the video is reopened.
    // Like favorites, this memory survives "Clear playback history".
    // ------------------------------------------------------------------

    public void setAudioTrack(String path, int trackIndex) {
        if (path == null) return;
        SQLiteDatabase db = getWritableDatabase();
        ensureRow(db, path);
        ContentValues v = new ContentValues();
        v.put("audio_track", trackIndex);
        db.update("play_state", v, "path=?", new String[]{path});
    }

    /** subUri != null means an external subtitle file is the choice. */
    public void setSubMemory(String path, int subTrack, String subUri) {
        if (path == null) return;
        SQLiteDatabase db = getWritableDatabase();
        ensureRow(db, path);
        ContentValues v = new ContentValues();
        v.put("sub_track", subTrack);
        if (subUri == null) {
            v.putNull("sub_uri");
        } else {
            v.put("sub_uri", subUri);
        }
        db.update("play_state", v, "path=?", new String[]{path});
    }

    public void setAspectMemory(String path, int aspect) {
        if (path == null) return;
        SQLiteDatabase db = getWritableDatabase();
        ensureRow(db, path);
        ContentValues v = new ContentValues();
        v.put("aspect", aspect);
        db.update("play_state", v, "path=?", new String[]{path});
    }

    /**
     * Marks a video as watched (2.1): completed, no resume position, and a
     * play count of at least 1 so it counts as played everywhere.
     */
    public void markWatched(String path) {
        if (path == null) return;
        SQLiteDatabase db = getWritableDatabase();
        ensureRow(db, path);
        db.execSQL("UPDATE play_state SET completed = 1, position = 0,"
                + " play_count = MAX(play_count, 1),"
                + " last_played = ? WHERE path = ?",
                new Object[]{System.currentTimeMillis(), path});
    }

    /** Marks a video as unwatched (2.1): clears progress, keeps favorite. */
    public void markUnwatched(String path) {
        if (path == null) return;
        SQLiteDatabase db = getWritableDatabase();
        ensureRow(db, path);
        db.execSQL("UPDATE play_state SET completed = 0, position = 0,"
                + " play_count = 0, last_played = 0 WHERE path = ?",
                new Object[]{path});
    }

    /** Removes every database trace of a file that was deleted (2.1). */
    public void deletePath(String path) {
        if (path == null) return;
        SQLiteDatabase db = getWritableDatabase();
        db.delete("play_state", "path=?", new String[]{path});
        db.delete("playlist_items", "path=?", new String[]{path});
    }

    /**
     * Moves a file's database rows to its new path after a rename (2.1).
     * If rows already exist at the new path they win; the old ones go.
     */
    public void renamePath(String oldPath, String newPath) {
        if (oldPath == null || newPath == null || oldPath.equals(newPath)) return;
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            // play_state: primary key is the path itself.
            try {
                db.execSQL("UPDATE play_state SET path = ? WHERE path = ?",
                        new Object[]{newPath, oldPath});
            } catch (android.database.sqlite.SQLiteConstraintException e) {
                db.delete("play_state", "path=?", new String[]{oldPath});
            }
            // playlist_items: primary key is (playlist_id, path) — move the
            // rows that do not collide, drop the ones that do.
            db.execSQL("UPDATE OR IGNORE playlist_items SET path = ? WHERE path = ?",
                    new Object[]{newPath, oldPath});
            db.execSQL("DELETE FROM playlist_items WHERE path = ?"
                            + " AND EXISTS (SELECT 1 FROM playlist_items other"
                            + " WHERE other.playlist_id = playlist_items.playlist_id"
                            + " AND other.path = ?)",
                    new Object[]{oldPath, newPath});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    /**
     * Settings → "Clear playback history": zeroes positions, play counts and
     * completion flags, but keeps favorites (and their rows) intact.
     */
    public void clearHistory() {
        SQLiteDatabase db = getWritableDatabase();
        db.execSQL("UPDATE play_state SET position = 0, play_count = 0,"
                + " last_played = 0, completed = 0");
        db.execSQL("DELETE FROM play_state WHERE favorite = 0"
                + " AND position = 0 AND play_count = 0 AND last_played = 0");
    }

    // ------------------------------------------------------------------
    // playlists
    // ------------------------------------------------------------------

    public long createPlaylist(String name) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues v = new ContentValues();
        v.put("name", name);
        v.put("created", System.currentTimeMillis());
        return db.insert("playlists", null, v);
    }

    public void renamePlaylist(long id, String name) {
        ContentValues v = new ContentValues();
        v.put("name", name);
        getWritableDatabase().update("playlists", v, "id=?",
                new String[]{String.valueOf(id)});
    }

    public void deletePlaylist(long id) {
        SQLiteDatabase db = getWritableDatabase();
        db.delete("playlist_items", "playlist_id=?",
                new String[]{String.valueOf(id)});
        db.delete("playlists", "id=?", new String[]{String.valueOf(id)});
    }

    /** All user playlists, oldest first, each with its item count. */
    public List<Playlist> getPlaylists() {
        List<Playlist> out = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT p.id, p.name, COUNT(i.path) FROM playlists p"
                        + " LEFT JOIN playlist_items i ON i.playlist_id = p.id"
                        + " GROUP BY p.id, p.name ORDER BY p.created ASC", null)) {
            while (c.moveToNext()) {
                out.add(new Playlist(c.getLong(0), c.getString(1), c.getInt(2)));
            }
        }
        return out;
    }

    /** Ordered member paths of a playlist. */
    public List<String> getPlaylistPaths(long playlistId) {
        List<String> out = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.query("playlist_items", new String[]{"path"},
                "playlist_id=?", new String[]{String.valueOf(playlistId)},
                null, null, "sort_order ASC")) {
            while (c.moveToNext()) out.add(c.getString(0));
        }
        return out;
    }

    public boolean isInPlaylist(long playlistId, String path) {
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.query("playlist_items", new String[]{"path"},
                "playlist_id=? AND path=?",
                new String[]{String.valueOf(playlistId), path},
                null, null, null)) {
            return c.moveToFirst();
        }
    }

    /** Adds a path at the end of a playlist; duplicates are ignored. */
    public void addToPlaylist(long playlistId, String path) {
        if (path == null || isInPlaylist(playlistId, path)) return;
        SQLiteDatabase db = getWritableDatabase();
        int next = 0;
        try (Cursor c = db.rawQuery(
                "SELECT COALESCE(MAX(sort_order), -1) + 1 FROM playlist_items"
                        + " WHERE playlist_id = ?",
                new String[]{String.valueOf(playlistId)})) {
            if (c.moveToFirst()) next = c.getInt(0);
        }
        ContentValues v = new ContentValues();
        v.put("playlist_id", playlistId);
        v.put("path", path);
        v.put("sort_order", next);
        db.insertWithOnConflict("playlist_items", null, v,
                SQLiteDatabase.CONFLICT_IGNORE);
    }

    public void removeFromPlaylist(long playlistId, String path) {
        getWritableDatabase().delete("playlist_items", "playlist_id=? AND path=?",
                new String[]{String.valueOf(playlistId), path});
    }

    /** Drops playlist entries whose files no longer exist in the library. */
    public void prunePlaylist(long playlistId, java.util.Set<String> validPaths) {
        SQLiteDatabase db = getWritableDatabase();
        for (String p : getPlaylistPaths(playlistId)) {
            if (!validPaths.contains(p)) {
                db.delete("playlist_items", "playlist_id=? AND path=?",
                        new String[]{String.valueOf(playlistId), p});
            }
        }
    }

    // ------------------------------------------------------------------
    // url_history (Network tab)
    // ------------------------------------------------------------------

    public void addUrlHistory(String url) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues v = new ContentValues();
        v.put("url", url);
        v.put("last_played", System.currentTimeMillis());
        db.insertWithOnConflict("url_history", null, v,
                SQLiteDatabase.CONFLICT_REPLACE);
    }

    /** Stream history, most recently played first. */
    public List<UrlEntry> getUrlHistory() {
        List<UrlEntry> out = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.query("url_history", new String[]{"url", "last_played"},
                null, null, null, null, "last_played DESC")) {
            while (c.moveToNext()) {
                out.add(new UrlEntry(c.getString(0), c.getLong(1)));
            }
        }
        return out;
    }

    public void deleteUrlHistory(String url) {
        getWritableDatabase().delete("url_history", "url=?", new String[]{url});
    }
}
