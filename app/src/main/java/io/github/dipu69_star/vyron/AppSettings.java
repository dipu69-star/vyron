package io.github.dipu69_star.vyron;

import android.content.Context;
import android.content.SharedPreferences;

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
