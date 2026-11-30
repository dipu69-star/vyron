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
}
