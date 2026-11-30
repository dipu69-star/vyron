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
 *              Since DB v3 it also remembers the per-video speed.
 *   playlists(id PK, name, created)
 *   playlist_items(playlist_id, path, sort_order)
 *   url_history(url PK, last_played) — Network tab stream history.
 *   servers(id PK, name, type, host, port, base_path, username,
 *              password, secure, created) — saved FTP / WebDAV servers
 *              (2.4). Passwords live only in this table: they are never
 *              written to backups/exports.
 *              Since DB v4 the table also carries token and
 *              remote_user_id: the Jellyfin access token and user id
 *              cached at sign-in (2.5), so browsing does not have to
 *              re-authenticate on every open. The token is a credential
 *              too — it is never written to backups/exports either.
 *
 * The key for a local video is its file path (MediaStore DATA); for a
 * streamed URL it is the URL itself. Everything stays on the device.
 */
public class VyronDb extends SQLiteOpenHelper {

    /** Name of the pre-2.0 SharedPreferences file that held resume positions,
     *  keyed by MediaStore id. Kept for the one-time migration / fallback. */
    public static final String LEGACY_PREFS = "positions";

    private static final String DB_NAME = "vyron.db";
    private static final int DB_VERSION = 4;

    /** Server type values stored in servers.type. */
    public static final String SERVER_FTP = "ftp";
    public static final String SERVER_WEBDAV = "webdav";
    public static final String SERVER_JELLYFIN = "jellyfin";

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
        /** Remembered playback speed for this video (2.4); -1 = unset,
         *  fall back to the global default speed. */
        public float speed = -1f;
    }

    /** One saved network server (2.4): FTP or WebDAV; Jellyfin since 2.5. */
    public static class Server {
        public long id = -1;
        public String name = "";
        public String type = SERVER_FTP;
        public String host = "";
        public int port = 21;
        public String basePath = "/";
        public String username = "";
        public String password = "";
        /** WebDAV / Jellyfin only: 1 = HTTPS, 0 = HTTP. Ignored for FTP. */
        public int secure = 0;
        /** Jellyfin only (DB v4): the cached access token from the
         *  last successful sign-in; "" when never signed in. */
        public String token = "";
        /** Jellyfin only (DB v4): the signed-in user's id. */
        public String remoteUserId = "";

        /** "https" for a secure WebDAV/Jellyfin server, else "http". */
        public String scheme() {
            return (SERVER_WEBDAV.equals(type)
                    || SERVER_JELLYFIN.equals(type)) && secure != 0
                    ? "https" : "http";
        }

        /** Default port for the server's type/scheme. */
        public int effectivePort() {
            if (port > 0) return port;
            if (SERVER_WEBDAV.equals(type)) return secure != 0 ? 443 : 80;
            if (SERVER_JELLYFIN.equals(type)) return secure != 0 ? 8920 : 8096;
            return 21;
        }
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
                + "aspect INTEGER NOT NULL DEFAULT -1,"
                + "speed REAL NOT NULL DEFAULT -1)");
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
        createServersTable(db);
        addServerTokenColumns(db);
    }

    private static void createServersTable(SQLiteDatabase db) {
        // The v3 shape: the v4 columns are added by addServerTokenColumns
        // so the upgrade path (which creates this table when coming
        // from DB v1/v2, then applies the v4 step) cannot collide.
        db.execSQL("CREATE TABLE servers("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "name TEXT NOT NULL,"
                + "type TEXT NOT NULL DEFAULT 'ftp',"
                + "host TEXT NOT NULL,"
                + "port INTEGER NOT NULL DEFAULT 0,"
                + "base_path TEXT NOT NULL DEFAULT '/',"
                + "username TEXT NOT NULL DEFAULT '',"
                + "password TEXT NOT NULL DEFAULT '',"
                + "secure INTEGER NOT NULL DEFAULT 0,"
                + "created INTEGER NOT NULL DEFAULT 0)");
    }

    /** DB v4 (2.5): the Jellyfin sign-in cache columns. */
    private static void addServerTokenColumns(SQLiteDatabase db) {
        db.execSQL("ALTER TABLE servers"
                + " ADD COLUMN token TEXT NOT NULL DEFAULT ''");
        db.execSQL("ALTER TABLE servers"
                + " ADD COLUMN remote_user_id TEXT NOT NULL DEFAULT ''");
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
        if (oldVersion < 3) {
            // 2.4: per-video speed memory + the saved-servers table.
            db.execSQL("ALTER TABLE play_state"
                    + " ADD COLUMN speed REAL NOT NULL DEFAULT -1");
            createServersTable(db);
        }
        if (oldVersion < 4) {
            // 2.5: Jellyfin sign-in cache on the servers table.
            addServerTokenColumns(db);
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
        s.speed = c.getFloat(10);
        return s;
    }

    private static final String STATE_COLS =
            "position,duration,play_count,last_played,favorite,completed,"
                    + "audio_track,sub_track,sub_uri,aspect,speed";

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
                s.speed = c.getFloat(11);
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

    /** Per-video speed memory (2.4): saved when the user changes the
     *  speed in the player; restored on reopen. Like the other player
     *  memory, it survives "Clear playback history". */
    public void setSpeed(String path, float speed) {
        if (path == null) return;
        SQLiteDatabase db = getWritableDatabase();
        ensureRow(db, path);
        ContentValues v = new ContentValues();
        v.put("speed", speed);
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

    // ------------------------------------------------------------------
    // servers (2.4): saved FTP / WebDAV servers for the Network tab
    // ------------------------------------------------------------------

    private static final String SERVER_COLS =
            "id,name,type,host,port,base_path,username,password,secure,"
                    + "token,remote_user_id";

    private Server readServer(Cursor c) {
        Server s = new Server();
        s.id = c.getLong(0);
        s.name = c.getString(1);
        s.type = c.getString(2);
        s.host = c.getString(3);
        s.port = c.getInt(4);
        s.basePath = c.getString(5);
        s.username = c.getString(6);
        s.password = c.getString(7);
        s.secure = c.getInt(8);
        s.token = c.getString(9);
        s.remoteUserId = c.getString(10);
        return s;
    }

    /** All saved servers, oldest first. */
    public List<Server> getServers() {
        List<Server> out = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.query("servers", SERVER_COLS.split(","),
                null, null, null, null, "created ASC, id ASC")) {
            while (c.moveToNext()) out.add(readServer(c));
        }
        return out;
    }

    public Server getServer(long id) {
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.query("servers", SERVER_COLS.split(","),
                "id=?", new String[]{String.valueOf(id)},
                null, null, null)) {
            return c.moveToFirst() ? readServer(c) : null;
        }
    }

    /** Inserts (id &lt; 0) or updates a server; returns its id. */
    public long saveServer(Server s) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues v = new ContentValues();
        v.put("name", s.name == null ? "" : s.name);
        v.put("type", s.type == null ? SERVER_FTP : s.type);
        v.put("host", s.host == null ? "" : s.host);
        v.put("port", s.port);
        v.put("base_path", s.basePath == null || s.basePath.isEmpty()
                ? "/" : s.basePath);
        v.put("username", s.username == null ? "" : s.username);
        v.put("password", s.password == null ? "" : s.password);
        v.put("secure", s.secure);
        v.put("token", s.token == null ? "" : s.token);
        v.put("remote_user_id", s.remoteUserId == null
                ? "" : s.remoteUserId);
        if (s.id >= 0) {
            db.update("servers", v, "id=?",
                    new String[]{String.valueOf(s.id)});
            return s.id;
        }
        v.put("created", System.currentTimeMillis());
        return db.insert("servers", null, v);
    }

    public void deleteServer(long id) {
        getWritableDatabase().delete("servers", "id=?",
                new String[]{String.valueOf(id)});
    }

    /** Caches a Jellyfin sign-in (2.5) without touching other fields. */
    public void saveServerToken(long id, String token, String userId) {
        ContentValues v = new ContentValues();
        v.put("token", token == null ? "" : token);
        v.put("remote_user_id", userId == null ? "" : userId);
        getWritableDatabase().update("servers", v, "id=?",
                new String[]{String.valueOf(id)});
    }
}
