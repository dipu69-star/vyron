package io.github.dipu69_star.vyron;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;

import java.io.File;
import java.util.Calendar;

/**
 * App-wide settings, stored in SharedPreferences ("vyron_settings").
 * Every value here is written by a working Settings-tab control and read
 * by the library screens or the player.
 */
public final class AppSettings {

    private static final String PREFS = "vyron_settings";

    private static final String KEY_THEME = "theme";               // "dark" | "light"
    private static final String KEY_DEFAULT_SPEED = "default_speed"; // float
    private static final String KEY_SEEK_SECONDS = "seek_seconds";   // int
    private static final String KEY_AUTOPLAY = "autoplay_next";      // boolean
    private static final String KEY_RESUME_MODE = "resume_mode";     // "resume" | "start"
    private static final String KEY_MIGRATED = "migrated_positions"; // boolean
    private static final String KEY_VIEW_GRID = "view_grid";         // boolean (2.1)
    private static final String KEY_SORT_FIELD = "sort_field";       // int (2.1)
    private static final String KEY_SORT_ASC = "sort_ascending";     // boolean (2.1)
    private static final String KEY_ACCENT = "accent";               // purple|blue|cyan (2.1)

    /** Sort fields for the library view options (2.1). */
    public static final int SORT_NAME = 0;
    public static final int SORT_DATE = 1;
    public static final int SORT_SIZE = 2;
    public static final int SORT_DURATION = 3;
    public static final String[] SORT_LABELS = {"Name", "Date added", "Size", "Duration"};

    /** Accent choices (Settings → Accent color, 2.1). */
    public static final String ACCENT_PURPLE = "purple";
    public static final String ACCENT_BLUE = "blue";
    public static final String ACCENT_CYAN = "cyan";

    /** Speed choices offered in Settings (player itself supports 0.25x–4x). */
    public static final float[] SETTING_SPEEDS = {0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f};
    /** Seek-duration choices offered in Settings, in seconds. */
    public static final int[] SETTING_SEEKS = {5, 10, 15, 30};

    private AppSettings() { }

    public static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean isLightTheme(Context c) {
        return "light".equals(prefs(c).getString(KEY_THEME, "dark"));
    }

    public static void setLightTheme(Context c, boolean light) {
        prefs(c).edit().putString(KEY_THEME, light ? "light" : "dark").apply();
    }

    public static float defaultSpeed(Context c) {
        return prefs(c).getFloat(KEY_DEFAULT_SPEED, 1.0f);
    }

    public static void setDefaultSpeed(Context c, float speed) {
        prefs(c).edit().putFloat(KEY_DEFAULT_SPEED, speed).apply();
    }

    public static int seekSeconds(Context c) {
        return prefs(c).getInt(KEY_SEEK_SECONDS, 10);
    }

    public static void setSeekSeconds(Context c, int seconds) {
        prefs(c).edit().putInt(KEY_SEEK_SECONDS, seconds).apply();
    }

    public static boolean autoPlayNext(Context c) {
        return prefs(c).getBoolean(KEY_AUTOPLAY, true);
    }

    public static void setAutoPlayNext(Context c, boolean on) {
        prefs(c).edit().putBoolean(KEY_AUTOPLAY, on).apply();
    }

    public static boolean resumeEnabled(Context c) {
        return !"start".equals(prefs(c).getString(KEY_RESUME_MODE, "resume"));
    }

    public static void setResumeEnabled(Context c, boolean resume) {
        prefs(c).edit().putString(KEY_RESUME_MODE, resume ? "resume" : "start").apply();
    }

    public static boolean positionsMigrated(Context c) {
        return prefs(c).getBoolean(KEY_MIGRATED, false);
    }

    public static void setPositionsMigrated(Context c) {
        prefs(c).edit().putBoolean(KEY_MIGRATED, true).apply();
    }

    // ------------------------------------------------------------------
    // Library view options (2.1): grid/list + sorting, shared by the
    // Home "All Videos" view and the folder video lists.
    // ------------------------------------------------------------------

    public static boolean isGridView(Context c) {
        return prefs(c).getBoolean(KEY_VIEW_GRID, false);
    }

    public static void setGridView(Context c, boolean grid) {
        prefs(c).edit().putBoolean(KEY_VIEW_GRID, grid).apply();
    }

    public static int sortField(Context c) {
        int f = prefs(c).getInt(KEY_SORT_FIELD, SORT_DATE);
        return f >= SORT_NAME && f <= SORT_DURATION ? f : SORT_DATE;
    }

    public static void setSortField(Context c, int field) {
        prefs(c).edit().putInt(KEY_SORT_FIELD, field).apply();
    }

    /** Default is descending (newest first for the default Date sort). */
    public static boolean sortAscending(Context c) {
        return prefs(c).getBoolean(KEY_SORT_ASC, false);
    }

    public static void setSortAscending(Context c, boolean asc) {
        prefs(c).edit().putBoolean(KEY_SORT_ASC, asc).apply();
    }

    // ------------------------------------------------------------------
    // Accent color (2.1)
    // ------------------------------------------------------------------

    public static String accent(Context c) {
        String a = prefs(c).getString(KEY_ACCENT, ACCENT_CYAN);
        if (ACCENT_PURPLE.equals(a) || ACCENT_BLUE.equals(a)) return a;
        return ACCENT_CYAN;
    }

    public static void setAccent(Context c, String accent) {
        prefs(c).edit().putString(KEY_ACCENT, accent).apply();
    }

    public static String accentLabel(Context c) {
        switch (accent(c)) {
            case ACCENT_PURPLE: return "Purple";
            case ACCENT_BLUE: return "Blue";
            default: return "Cyan";
        }
    }

    /** Overlay style re-tinting ?attr/vyronAccent for the chosen accent. */
    public static int accentStyleRes(Context c) {
        switch (accent(c)) {
            case ACCENT_PURPLE: return R.style.AccentPurple;
            case ACCENT_BLUE: return R.style.AccentBlue;
            default: return R.style.AccentCyan;
        }
    }

    // ------------------------------------------------------------------
    // Subtitle appearance (2.3): size / colour / background / delay for
    // the player's subtitle line. Set from the player's subtitle menu,
    // applied immediately, persisted here.
    // ------------------------------------------------------------------

    private static final String KEY_SUB_SIZE = "sub_size";     // index
    private static final String KEY_SUB_COLOR = "sub_color";   // index
    private static final String KEY_SUB_BG = "sub_bg";         // index
    private static final String KEY_SUB_DELAY = "sub_delay_ms";// int ms

    public static final String[] SUB_SIZE_LABELS =
            {"Small", "Medium", "Large", "Extra large"};
    public static final float[] SUB_SIZE_SP = {14f, 17f, 21f, 26f};
    public static final String[] SUB_COLOR_LABELS = {"White", "Yellow", "Cyan"};
    public static final int[] SUB_COLOR_VALUES = {0xFFFFFFFF, 0xFFFFEB3B, 0xFF4DD0E1};
    public static final String[] SUB_BG_LABELS =
            {"None", "Translucent black", "Solid black"};
    public static final int[] SUB_BG_VALUES = {0x00000000, 0x80000000, 0xFF000000};

    /** Largest subtitle delay step range, in either direction. */
    public static final int SUB_DELAY_MAX_MS = 5000;

    private static int clampedIndex(Context c, String key, int def, int count) {
        int v = prefs(c).getInt(key, def);
        return v >= 0 && v < count ? v : def;
    }

    public static int subSize(Context c) {
        return clampedIndex(c, KEY_SUB_SIZE, 1, SUB_SIZE_LABELS.length);
    }

    public static void setSubSize(Context c, int index) {
        prefs(c).edit().putInt(KEY_SUB_SIZE, index).apply();
    }

    public static float subSizeSp(Context c) {
        return SUB_SIZE_SP[subSize(c)];
    }

    public static int subColor(Context c) {
        return clampedIndex(c, KEY_SUB_COLOR, 0, SUB_COLOR_LABELS.length);
    }

    public static void setSubColor(Context c, int index) {
        prefs(c).edit().putInt(KEY_SUB_COLOR, index).apply();
    }

    public static int subColorValue(Context c) {
        return SUB_COLOR_VALUES[subColor(c)];
    }

    public static int subBg(Context c) {
        return clampedIndex(c, KEY_SUB_BG, 1, SUB_BG_LABELS.length);
    }

    public static void setSubBg(Context c, int index) {
        prefs(c).edit().putInt(KEY_SUB_BG, index).apply();
    }

    public static int subBgValue(Context c) {
        return SUB_BG_VALUES[subBg(c)];
    }

    /** Positive delay shows subtitles later than their timestamps. */
    public static int subDelayMs(Context c) {
        int v = prefs(c).getInt(KEY_SUB_DELAY, 0);
        return Math.max(-SUB_DELAY_MAX_MS, Math.min(SUB_DELAY_MAX_MS, v));
    }

    public static void setSubDelayMs(Context c, int ms) {
        int v = Math.max(-SUB_DELAY_MAX_MS, Math.min(SUB_DELAY_MAX_MS, ms));
        prefs(c).edit().putInt(KEY_SUB_DELAY, v).apply();
    }

    // ------------------------------------------------------------------
    // Subtitle font (2.6): an imported .ttf/.otf is copied into the
    // app's private files dir (so it survives the original file being
    // moved or deleted) and only its display name is kept here. The
    // player applies it to the same subtitle TextView that renders
    // both external files and embedded timed-text tracks.
    // ------------------------------------------------------------------

    private static final String KEY_SUB_FONT_NAME = "sub_font_name"; // String

    /** Where the imported subtitle font lives inside private storage. */
    public static File subFontFile(Context c) {
        return new File(c.getFilesDir(), "subtitle-font.ttf");
    }

    /** Display name of the imported font, or null for the default font. */
    public static String subFontName(Context c) {
        String n = prefs(c).getString(KEY_SUB_FONT_NAME, null);
        return n == null || n.isEmpty() ? null : n;
    }

    public static void setSubFontName(Context c, String name) {
        cachedSubTypeface = null;
        if (name == null || name.isEmpty()) {
            prefs(c).edit().remove(KEY_SUB_FONT_NAME).apply();
        } else {
            prefs(c).edit().putString(KEY_SUB_FONT_NAME, name).apply();
        }
    }

    /** Removes the imported font (file + name) and returns to default. */
    public static void clearSubFont(Context c) {
        try {
            File f = subFontFile(c);
            if (f.exists()) f.delete();
        } catch (Exception ignored) {
            // Clearing the name below is what actually switches back.
        }
        setSubFontName(c, null);
    }

    private static Typeface cachedSubTypeface;
    private static long cachedSubFontStamp = -1;

    /**
     * The typeface for the subtitle line: the imported font when one is
     * set and its file still loads, otherwise {@link Typeface#DEFAULT}.
     * A missing or corrupt file falls back quietly — this runs on the
     * player's hot path and must never throw or toast.
     */
    public static Typeface subTypeface(Context c) {
        if (subFontName(c) == null) return Typeface.DEFAULT;
        File f = subFontFile(c);
        if (!f.isFile() || f.length() == 0) return Typeface.DEFAULT;
        long stamp = f.lastModified() ^ (f.length() << 1);
        if (cachedSubTypeface != null && stamp == cachedSubFontStamp) {
            return cachedSubTypeface;
        }
        try {
            Typeface tf = Typeface.createFromFile(f);
            if (tf == null) return Typeface.DEFAULT;
            cachedSubTypeface = tf;
            cachedSubFontStamp = stamp;
            return tf;
        } catch (Throwable t) {
            return Typeface.DEFAULT;
        }
    }

    // ------------------------------------------------------------------
    // Tab visibility (2.5): which optional tabs the bottom nav shows.
    // Home and Settings are always visible.
    // ------------------------------------------------------------------

    private static final String KEY_TAB_FOLDERS = "tab_folders";
    private static final String KEY_TAB_PLAYLISTS = "tab_playlists";
    private static final String KEY_TAB_NETWORK = "tab_network";

    public static boolean showFoldersTab(Context c) {
        return prefs(c).getBoolean(KEY_TAB_FOLDERS, true);
    }

    public static void setShowFoldersTab(Context c, boolean show) {
        prefs(c).edit().putBoolean(KEY_TAB_FOLDERS, show).apply();
    }

    public static boolean showPlaylistsTab(Context c) {
        return prefs(c).getBoolean(KEY_TAB_PLAYLISTS, true);
    }

    public static void setShowPlaylistsTab(Context c, boolean show) {
        prefs(c).edit().putBoolean(KEY_TAB_PLAYLISTS, show).apply();
    }

    public static boolean showNetworkTab(Context c) {
        return prefs(c).getBoolean(KEY_TAB_NETWORK, true);
    }

    public static void setShowNetworkTab(Context c, boolean show) {
        prefs(c).edit().putBoolean(KEY_TAB_NETWORK, show).apply();
    }

    // ------------------------------------------------------------------
    // Background play (2.6): when ON (the default), leaving the
    // player while a video is playing hands playback over to the
    // background service automatically; when OFF, leaving simply
    // pauses, as before 2.6. The player's ⋮ menu item hands off
    // manually regardless of this toggle.
    // ------------------------------------------------------------------

    private static final String KEY_BACKGROUND_PLAY = "background_play";

    public static boolean backgroundPlay(Context c) {
        return prefs(c).getBoolean(KEY_BACKGROUND_PLAY, true);
    }

    public static void setBackgroundPlay(Context c, boolean on) {
        prefs(c).edit().putBoolean(KEY_BACKGROUND_PLAY, on).apply();
    }

    // ------------------------------------------------------------------
    // Season effects (2.6): a decorative particle overlay on the
    // library screens (MainActivity only, never over video).
    // "auto" follows the calendar with a Bangladesh mapping:
    // winter from November to February, summer the rest of the year.
    // ------------------------------------------------------------------

    private static final String KEY_SEASON = "season_effect";

    public static final String SEASON_AUTO = "auto";
    public static final String SEASON_WINTER = "winter";
    public static final String SEASON_SUMMER = "summer";
    public static final String SEASON_OFF = "off";

    public static final String[] SEASON_KEYS =
            {SEASON_AUTO, SEASON_WINTER, SEASON_SUMMER, SEASON_OFF};
    public static final String[] SEASON_LABELS =
            {"Auto", "Winter", "Summer", "Off"};

    /** What the user picked: one of the SEASON_* keys. */
    public static String seasonChoice(Context c) {
        String v = prefs(c).getString(KEY_SEASON, SEASON_AUTO);
        for (String k : SEASON_KEYS) {
            if (k.equals(v)) return k;
        }
        return SEASON_AUTO;
    }

    public static void setSeasonChoice(Context c, String key) {
        prefs(c).edit().putString(KEY_SEASON, key).apply();
    }

    public static String seasonLabel(Context c) {
        String choice = seasonChoice(c);
        for (int i = 0; i < SEASON_KEYS.length; i++) {
            if (SEASON_KEYS[i].equals(choice)) return SEASON_LABELS[i];
        }
        return SEASON_LABELS[0];
    }

    /** The effect in force right now: SEASON_WINTER, SEASON_SUMMER or SEASON_OFF. */
    public static String seasonEffective(Context c) {
        String choice = seasonChoice(c);
        if (SEASON_WINTER.equals(choice) || SEASON_SUMMER.equals(choice)
                || SEASON_OFF.equals(choice)) {
            return choice;
        }
        int month = Calendar.getInstance().get(Calendar.MONTH); // 0-based
        boolean winter = month == Calendar.NOVEMBER
                || month == Calendar.DECEMBER
                || month == Calendar.JANUARY
                || month == Calendar.FEBRUARY;
        return winter ? SEASON_WINTER : SEASON_SUMMER;
    }

    // ------------------------------------------------------------------
    // App lock (2.5): a salted PIN hash (see PinLock) plus the
    // "lock on start" switch. The PIN itself is never stored.
    // ------------------------------------------------------------------

    private static final String KEY_PIN_SALT = "applock_salt";
    private static final String KEY_PIN_HASH = "applock_hash";
    private static final String KEY_LOCK_ENABLED = "applock_enabled";

    public static boolean hasPin(Context c) {
        return prefs(c).getString(KEY_PIN_HASH, null) != null;
    }

    public static String pinSalt(Context c) {
        return prefs(c).getString(KEY_PIN_SALT, null);
    }

    public static String pinHash(Context c) {
        return prefs(c).getString(KEY_PIN_HASH, null);
    }

    /** Stores a new PIN (hashed) and turns the lock on. */
    public static void setPin(Context c, String pin) {
        String salt = PinLock.newSalt();
        prefs(c).edit()
                .putString(KEY_PIN_SALT, salt)
                .putString(KEY_PIN_HASH, PinLock.hash(pin, salt))
                .putBoolean(KEY_LOCK_ENABLED, true)
                .apply();
    }

    /** Removes the PIN and turns the lock off. */
    public static void clearPin(Context c) {
        prefs(c).edit()
                .remove(KEY_PIN_SALT)
                .remove(KEY_PIN_HASH)
                .putBoolean(KEY_LOCK_ENABLED, false)
                .apply();
    }

    public static boolean lockEnabled(Context c) {
        return hasPin(c) && prefs(c).getBoolean(KEY_LOCK_ENABLED, false);
    }

    public static void setLockEnabled(Context c, boolean on) {
        prefs(c).edit().putBoolean(KEY_LOCK_ENABLED, on).apply();
    }

    /** True when the PIN {@code pin} matches the stored hash. */
    public static boolean checkPin(Context c, String pin) {
        return PinLock.verify(pin, pinSalt(c), pinHash(c));
    }

    // ------------------------------------------------------------------
    // Stable per-install device id (2.5), sent to Jellyfin as its
    // DeviceId so the server sees one consistent device.
    // ------------------------------------------------------------------

    private static final String KEY_DEVICE_ID = "device_id";

    public static String deviceId(Context c) {
        String id = prefs(c).getString(KEY_DEVICE_ID, null);
        if (id == null) {
            id = java.util.UUID.randomUUID().toString();
            prefs(c).edit().putString(KEY_DEVICE_ID, id).apply();
        }
        return id;
    }
}
