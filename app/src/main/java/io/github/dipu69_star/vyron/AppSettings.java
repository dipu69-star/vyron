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
}
