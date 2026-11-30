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

    private static final String KEY_THEME = "theme";               // "system" | "dark" | "light"
    private static final String KEY_HIGH_CONTRAST = "high_contrast_dark"; // boolean (3.4)
    private static final String KEY_DYNAMIC_COLOR = "dynamic_color";      // boolean (3.4)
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
    public static final String[] ACCENT_KEYS =
            {ACCENT_PURPLE, ACCENT_BLUE, ACCENT_CYAN};
    public static final String[] ACCENT_LABELS =
            {"Purple", "Blue", "Cyan"};

    /** Speed choices offered in Settings (player itself supports 0.25x–4x). */
    public static final float[] SETTING_SPEEDS = {0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f};
    /** Seek-duration choices offered in Settings, in seconds. */
    public static final int[] SETTING_SEEKS = {5, 10, 15, 30};

    private AppSettings() { }

    public static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ------------------------------------------------------------------
    // Theme mode (3.4): System default / Light / Dark. Stored values
    // from before 3.4 are "light"/"dark" and stay valid; "system"
    // resolves through the device's night mode. The default for a
    // fresh install remains Dark, as it has always been.
    // ------------------------------------------------------------------

    public static final String THEME_SYSTEM = "system";
    public static final String THEME_LIGHT = "light";
    public static final String THEME_DARK = "dark";
    public static final String[] THEME_KEYS =
            {THEME_SYSTEM, THEME_LIGHT, THEME_DARK};
    public static final String[] THEME_LABELS =
            {"System default", "Light", "Dark"};

    public static String themeMode(Context c) {
        String v = prefs(c).getString(KEY_THEME, THEME_DARK);
        for (String k : THEME_KEYS) {
            if (k.equals(v)) return k;
        }
        return THEME_DARK;
    }

    public static void setThemeMode(Context c, String mode) {
        prefs(c).edit().putString(KEY_THEME, mode).apply();
    }

    /** The theme actually in force (System resolved via night mode). */
    public static boolean isLightTheme(Context c) {
        String mode = themeMode(c);
        if (THEME_LIGHT.equals(mode)) return true;
        if (THEME_DARK.equals(mode)) return false;
        int ui = c.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        return ui != android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    public static void setLightTheme(Context c, boolean light) {
        setThemeMode(c, light ? THEME_LIGHT : THEME_DARK);
    }

    /** Pure-black dark theme (3.4): only affects the dark theme. */
    public static boolean highContrastDark(Context c) {
        return prefs(c).getBoolean(KEY_HIGH_CONTRAST, false);
    }

    public static void setHighContrastDark(Context c, boolean on) {
        prefs(c).edit().putBoolean(KEY_HIGH_CONTRAST, on).apply();
    }

    /** Wallpaper-derived accent (3.4), Android 12+ only. */
    public static boolean dynamicColor(Context c) {
        return prefs(c).getBoolean(KEY_DYNAMIC_COLOR, false);
    }

    public static void setDynamicColor(Context c, boolean on) {
        prefs(c).edit().putBoolean(KEY_DYNAMIC_COLOR, on).apply();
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
    // Folder view sort (3.4): the folder detail has its own sort
    // setting, separate from the Home one above, and its factory
    // default is Name ascending — a series folder opens already
    // lined up episode by episode (the name order itself is the
    // numeric-aware natural order, see NaturalSort). The folder's
    // Sort/Order controls write these keys; Home keeps the shared
    // ones. Smart collections ignore both: they keep their
    // defining order.
    // ------------------------------------------------------------------

    private static final String KEY_FOLDER_SORT_FIELD = "folder_sort_field"; // int
    private static final String KEY_FOLDER_SORT_ASC = "folder_sort_ascending"; // boolean

    public static int folderSortField(Context c) {
        int f = prefs(c).getInt(KEY_FOLDER_SORT_FIELD, SORT_NAME);
        return f >= SORT_NAME && f <= SORT_DURATION ? f : SORT_NAME;
    }

    public static void setFolderSortField(Context c, int field) {
        prefs(c).edit().putInt(KEY_FOLDER_SORT_FIELD, field).apply();
    }

    /** Default is ascending (episode 1 first). */
    public static boolean folderSortAscending(Context c) {
        return prefs(c).getBoolean(KEY_FOLDER_SORT_ASC, true);
    }

    public static void setFolderSortAscending(Context c, boolean asc) {
        prefs(c).edit().putBoolean(KEY_FOLDER_SORT_ASC, asc).apply();
    }

    // ------------------------------------------------------------------
    // Accent color (2.1)
    // ------------------------------------------------------------------

    public static String accent(Context c) {
        // Factory default is Purple (3.0): the violet is VYRON's
        // brand look. Only the untouched default changed — a colour
        // the user actually picked is stored and always wins.
        String a = prefs(c).getString(KEY_ACCENT, ACCENT_PURPLE);
        if (ACCENT_BLUE.equals(a) || ACCENT_CYAN.equals(a)) return a;
        return ACCENT_PURPLE;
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

    /**
     * Overlay style re-tinting ?attr/vyronAccent for the accent in
     * force (3.4). Precedence: Dynamic color (Android 12+, when the
     * user turned it on) wins; below that, an active seasonal mode's
     * tint overrides the manual accent; otherwise the manual accent
     * the user picked rules.
     */
    public static int accentStyleRes(Context c) {
        if (dynamicColor(c)
                && android.os.Build.VERSION.SDK_INT
                        >= android.os.Build.VERSION_CODES.S) {
            return isLightTheme(c) ? R.style.DynamicAccentLight
                    : R.style.DynamicAccentDark;
        }
        String season = seasonEffective(c);
        if (!SEASON_OFF.equals(season)) {
            switch (season) {
                case SEASON_WINTER: return R.style.SeasonAccentWinter;
                case SEASON_SUMMER: return R.style.SeasonAccentSummer;
                case SEASON_MONSOON: return R.style.SeasonAccentMonsoon;
                case SEASON_AUTUMN: return R.style.SeasonAccentAutumn;
                case SEASON_SPRING: return R.style.SeasonAccentSpring;
                default: break;
            }
        }
        switch (accent(c)) {
            case ACCENT_PURPLE: return R.style.AccentPurple;
            case ACCENT_BLUE: return R.style.AccentBlue;
            default: return R.style.AccentCyan;
        }
    }

    /** The accent colour in force as a raw ARGB int (same precedence). */
    public static int accentColorValue(Context c) {
        if (dynamicColor(c)
                && android.os.Build.VERSION.SDK_INT
                        >= android.os.Build.VERSION_CODES.S) {
            return c.getColor(isLightTheme(c)
                    ? android.R.color.system_accent1_600
                    : android.R.color.system_accent1_300);
        }
        String season = seasonEffective(c);
        if (!SEASON_OFF.equals(season)) {
            return seasonAccentColor(season);
        }
        switch (accent(c)) {
            case ACCENT_PURPLE: return c.getColor(R.color.accent_purple);
            case ACCENT_BLUE: return c.getColor(R.color.accent_blue);
            default: return c.getColor(R.color.accent_cyan);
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
    //
    // vc21 note: the Folders tab no longer exists (its content is
    // the Home tab now), so KEY_TAB_FOLDERS / showFoldersTab are
    // kept only so old backups still import cleanly; nothing reads
    // them to build the navigation any more.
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

    private static final String KEY_TAB_MUSIC = "tab_music";

    public static boolean showMusicTab(Context c) {
        return prefs(c).getBoolean(KEY_TAB_MUSIC, true);
    }

    public static void setShowMusicTab(Context c, boolean show) {
        prefs(c).edit().putBoolean(KEY_TAB_MUSIC, show).apply();
    }

    // ------------------------------------------------------------------
    // Home group layout (3.4 vc21): Home is a list of library
    // groups (folders + detected series). The app-bar layout icon
    // flips the group cards between a list and a 2-column grid;
    // the choice persists here. (Unrelated to KEY_VIEW_GRID, which
    // still drives the video lists inside a group / folder detail.)
    // ------------------------------------------------------------------

    private static final String KEY_HOME_GROUPS_GRID = "home_groups_grid";

    public static boolean homeGroupsGrid(Context c) {
        return prefs(c).getBoolean(KEY_HOME_GROUPS_GRID, false);
    }

    public static void setHomeGroupsGrid(Context c, boolean grid) {
        prefs(c).edit().putBoolean(KEY_HOME_GROUPS_GRID, grid).apply();
    }

    // ------------------------------------------------------------------
    // Minimal player UI (3.1): when ON, the player chrome shrinks to
    // the filename pill + ⋮ menu, rewind/play/forward, and the seek
    // bar with lock + speed. Everything else stays in the ⋮ menu.
    // ------------------------------------------------------------------

    public static boolean minimalUi(Context c) {
        return prefs(c).getBoolean("minimal_ui", false);
    }

    public static void setMinimalUi(Context c, boolean on) {
        prefs(c).edit().putBoolean("minimal_ui", on).apply();
    }

    // ------------------------------------------------------------------
    // Equalizer (3.1): one per-app setting shared by both engines.
    // Band gains are stored as dB×10 in a comma list (up to 10 bands);
    // each engine clamps to its own band count and range. Preset -1
    // means "custom" (the stored band values rule).
    // ------------------------------------------------------------------

    public static final int EQ_MAX_BANDS = 10;

    public static boolean eqEnabled(Context c) {
        return prefs(c).getBoolean("eq_enabled", false);
    }

    public static void setEqEnabled(Context c, boolean on) {
        prefs(c).edit().putBoolean("eq_enabled", on).apply();
    }

    public static int eqPreset(Context c) {
        return prefs(c).getInt("eq_preset", -1);
    }

    public static void setEqPreset(Context c, int preset) {
        prefs(c).edit().putInt("eq_preset", preset).apply();
    }

    /** All stored band gains in dB (length EQ_MAX_BANDS, 0-filled). */
    public static float[] eqBandsDb(Context c) {
        float[] out = new float[EQ_MAX_BANDS];
        String raw = prefs(c).getString("eq_bands", "");
        if (raw != null && !raw.isEmpty()) {
            String[] parts = raw.split(",");
            for (int i = 0; i < Math.min(parts.length, EQ_MAX_BANDS); i++) {
                try {
                    out[i] = Integer.parseInt(parts[i].trim()) / 10f;
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return out;
    }

    public static void setEqBandsDb(Context c, float[] bandsDb) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < EQ_MAX_BANDS; i++) {
            if (i > 0) sb.append(',');
            float db = bandsDb != null && i < bandsDb.length ? bandsDb[i] : 0f;
            sb.append(Math.round(db * 10));
        }
        prefs(c).edit().putString("eq_bands", sb.toString()).apply();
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
    // Seasonal mode (2.6 as "Season effects", expanded in 3.4): a
    // decorative particle overlay on the library screens
    // (MainActivity only, never over video) plus a seasonal accent
    // tint applied app-wide. Each season has its own particles and
    // tint: Winter = falling snow / icy blue, Summer = rising
    // embers / warm amber, Monsoon = rain streaks / teal grey-blue,
    // Autumn = falling leaves / rust orange, Spring = drifting
    // petals / fresh green. The tint overrides the manual accent
    // while a season is in force (see accentStyleRes); with the
    // mode Off, the manual accent rules again.
    //
    // "auto" follows the Bangladesh six-season calendar, mapped to
    // month boundaries (mid-month splits kept as day-of-month
    // checks): Summer mid-Apr–mid-Jun, Monsoon mid-Jun–mid-Aug,
    // Autumn mid-Aug–mid-Dec (Late Autumn folds into Autumn),
    // Winter mid-Dec–mid-Feb, Spring mid-Feb–mid-Apr.
    //
    // Migration: the stored values from 2.6 ("auto"/"winter"/
    // "summer"/"off") are unchanged keys and carry over as-is.
    // ------------------------------------------------------------------

    private static final String KEY_SEASON = "season_effect";

    public static final String SEASON_AUTO = "auto";
    public static final String SEASON_WINTER = "winter";
    public static final String SEASON_SUMMER = "summer";
    public static final String SEASON_MONSOON = "monsoon";
    public static final String SEASON_AUTUMN = "autumn";
    public static final String SEASON_SPRING = "spring";
    public static final String SEASON_OFF = "off";

    public static final String[] SEASON_KEYS =
            {SEASON_AUTO, SEASON_SUMMER, SEASON_MONSOON, SEASON_AUTUMN,
                    SEASON_WINTER, SEASON_SPRING, SEASON_OFF};
    // Display labels (vc22): theme-style names. The stored KEYS
    // above are unchanged, so existing selections, the Auto
    // calendar and backups are untouched — only what the user
    // reads has been renamed.
    public static final String[] SEASON_LABELS =
            {"Auto", "Sunset Glow", "Rainy Mist", "Amber Leaves",
                    "Snow Night", "Cherry Petal", "Off"};

    /** Display name of one concrete season key (never "auto"/"off"). */
    public static String seasonName(String key) {
        switch (key) {
            case SEASON_WINTER: return "Snow Night";
            case SEASON_SUMMER: return "Sunset Glow";
            case SEASON_MONSOON: return "Rainy Mist";
            case SEASON_AUTUMN: return "Amber Leaves";
            case SEASON_SPRING: return "Cherry Petal";
            default: return "";
        }
    }

    /** Short description of a season's particles + tint, for summaries. */
    public static String seasonEffectLabel(String key) {
        switch (key) {
            case SEASON_WINTER: return "snow · icy blue accent";
            case SEASON_SUMMER: return "embers · amber accent";
            case SEASON_MONSOON: return "rain · teal accent";
            case SEASON_AUTUMN: return "leaves · rust accent";
            case SEASON_SPRING: return "petals · green accent";
            default: return "";
        }
    }

    /** The seasonal accent colour for a concrete season key. */
    public static int seasonAccentColor(String key) {
        switch (key) {
            case SEASON_WINTER: return 0xFF5FB8D9;
            case SEASON_SUMMER: return 0xFFF0A832;
            case SEASON_MONSOON: return 0xFF4E9CA6;
            case SEASON_AUTUMN: return 0xFFD96C33;
            case SEASON_SPRING: return 0xFF69B86B;
            default: return 0xFF1DB9A3;
        }
    }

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

    /**
     * The season in force right now: the manual choice, or — for
     * Auto — the Bangladesh six-season calendar (see the section
     * comment for the mapping; season changes land on the 15th of
     * the boundary months, the usual "mid-month" reading).
     */
    public static String seasonEffective(Context c) {
        String choice = seasonChoice(c);
        if (!SEASON_AUTO.equals(choice)) {
            return choice;
        }
        Calendar now = Calendar.getInstance();
        int month = now.get(Calendar.MONTH); // 0-based
        int day = now.get(Calendar.DAY_OF_MONTH);
        switch (month) {
            case Calendar.JANUARY:
                return SEASON_WINTER;
            case Calendar.FEBRUARY:
                return day < 15 ? SEASON_WINTER : SEASON_SPRING;
            case Calendar.MARCH:
                return SEASON_SPRING;
            case Calendar.APRIL:
                return day < 15 ? SEASON_SPRING : SEASON_SUMMER;
            case Calendar.MAY:
                return SEASON_SUMMER;
            case Calendar.JUNE:
                return day < 15 ? SEASON_SUMMER : SEASON_MONSOON;
            case Calendar.JULY:
                return SEASON_MONSOON;
            case Calendar.AUGUST:
                return day < 15 ? SEASON_MONSOON : SEASON_AUTUMN;
            case Calendar.SEPTEMBER:
            case Calendar.OCTOBER:
            case Calendar.NOVEMBER:
                return SEASON_AUTUMN;
            case Calendar.DECEMBER:
                return day < 15 ? SEASON_AUTUMN : SEASON_WINTER;
            default:
                return SEASON_WINTER;
        }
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
    // Player panel (2.9): the in-player settings sheet's switches —
    // Controls / Gestures / Interaction / Aesthetics. Every switch is
    // read by PlayerActivity at the exact place the behaviour happens;
    // there are no decorative toggles. PS_DEFAULTS is the single
    // source of truth for the defaults, and BackupJson exports /
    // imports exactly this key set under the same names.
    //
    // Two reference rows are deliberately NOT here: "Hide player OSD
    // text" (mpv shows its own OSD text; VYRON has none) and any
    // decoder switch (MediaPlayer exposes no decoder choice).
    // ------------------------------------------------------------------

    public static final String PS_SHOW_PREV_NEXT = "ps_show_prev_next";
    public static final String PS_SHOW_BACKGROUND = "ps_show_background_btn";
    public static final String PS_GEST_BRIGHTNESS = "ps_gest_brightness";
    public static final String PS_GEST_VOLUME = "ps_gest_volume";
    public static final String PS_GEST_SEEK = "ps_gest_seek";
    public static final String PS_GEST_PINCH = "ps_gest_pinch";
    public static final String PS_GEST_REVERSE_TAP = "ps_gest_reverse_tap";
    public static final String PS_GEST_SINGLE_SIDES = "ps_gest_single_tap_sides";
    public static final String PS_GEST_SINGLE_CENTER = "ps_gest_single_tap_center";
    public static final String PS_GEST_PREVENT_TAP_SEEK = "ps_gest_prevent_tap_seek";
    public static final String PS_GEST_SUB_SWIPE = "ps_gest_sub_swipe";
    public static final String PS_GEST_SUB_DRAG = "ps_gest_sub_drag";
    public static final String PS_SAVE_POSITION = "ps_save_position";
    public static final String PS_SHOW_SEEKBAR_SEEKING = "ps_show_seekbar_seeking";
    public static final String PS_SHOW_SEEK_TIME = "ps_show_seek_time";
    public static final String PS_CIRCULAR_DT = "ps_circular_dt";
    public static final String PS_DT_RIPPLE = "ps_dt_ripple";
    public static final String PS_PRECISE_SEEK = "ps_precise_seek";
    public static final String PS_KEEP_SCREEN_PAUSED = "ps_keep_screen_paused";
    public static final String PS_AUTO_PIP = "ps_auto_pip";
    public static final String PS_GLASS_SEEKBAR = "ps_glass_seekbar";
    public static final String PS_WHITE_PROGRESS = "ps_white_progress";
    public static final String PS_BOUNCY = "ps_bouncy";
    public static final String PS_MATCH_THEME = "ps_match_theme";
    public static final String PS_ALWAYS_DARK = "ps_always_dark";

    /** Panel defaults, in sheet order within each tab. */
    public static final java.util.Map<String, Boolean> PS_DEFAULTS =
            new java.util.LinkedHashMap<>();
    static {
        PS_DEFAULTS.put(PS_SHOW_PREV_NEXT, true);
        PS_DEFAULTS.put(PS_SHOW_BACKGROUND, true);
        PS_DEFAULTS.put(PS_GEST_BRIGHTNESS, true);
        PS_DEFAULTS.put(PS_GEST_VOLUME, true);
        PS_DEFAULTS.put(PS_GEST_SEEK, true);
        PS_DEFAULTS.put(PS_GEST_PINCH, true);
        PS_DEFAULTS.put(PS_GEST_REVERSE_TAP, false);
        PS_DEFAULTS.put(PS_GEST_SINGLE_SIDES, false);
        PS_DEFAULTS.put(PS_GEST_SINGLE_CENTER, false);
        PS_DEFAULTS.put(PS_GEST_PREVENT_TAP_SEEK, false);
        PS_DEFAULTS.put(PS_GEST_SUB_SWIPE, true);
        PS_DEFAULTS.put(PS_GEST_SUB_DRAG, true);
        PS_DEFAULTS.put(PS_SAVE_POSITION, true);
        PS_DEFAULTS.put(PS_SHOW_SEEKBAR_SEEKING, false);
        PS_DEFAULTS.put(PS_SHOW_SEEK_TIME, true);
        PS_DEFAULTS.put(PS_CIRCULAR_DT, true);
        PS_DEFAULTS.put(PS_DT_RIPPLE, true);
        PS_DEFAULTS.put(PS_PRECISE_SEEK, false);
        PS_DEFAULTS.put(PS_KEEP_SCREEN_PAUSED, false);
        PS_DEFAULTS.put(PS_AUTO_PIP, false);
        PS_DEFAULTS.put(PS_GLASS_SEEKBAR, false);
        PS_DEFAULTS.put(PS_WHITE_PROGRESS, false);
        PS_DEFAULTS.put(PS_BOUNCY, false);
        PS_DEFAULTS.put(PS_MATCH_THEME, false);
        PS_DEFAULTS.put(PS_ALWAYS_DARK, true);
    }

    /** Reads one player-panel switch (any PS_* key). */
    public static boolean playerBool(Context c, String key) {
        Boolean def = PS_DEFAULTS.get(key);
        return prefs(c).getBoolean(key, def != null && def);
    }

    public static void setPlayerBool(Context c, String key, boolean on) {
        prefs(c).edit().putBoolean(key, on).apply();
    }

    // ------------------------------------------------------------------
    // Glass intensity (3.0): how strong the glassmorphism of the
    // player's floating controls looks — the fill opacity and the
    // hairline-stroke alpha of every glass circle / pill / sheet in
    // the player scale together. An int, not a PS_* boolean, so it
    // lives outside PS_DEFAULTS; BackupJson carries it inside the
    // "player" object under this same key name. This is the honest
    // form of "adjustable blur": framework views cannot blur the
    // video surface behind them (the settings sheet's Dialog window
    // does get a real blur-behind on Android 12+).
    // ------------------------------------------------------------------

    public static final String KEY_GLASS_INTENSITY = "ps_glass_intensity";

    public static final int GLASS_SOFT = 0;
    public static final int GLASS_MEDIUM = 1;
    public static final int GLASS_STRONG = 2;
    public static final String[] GLASS_LABELS = {"Soft", "Medium", "Strong"};

    /** The chosen glass intensity; Medium reproduces the 2.9 look. */
    public static int glassIntensity(Context c) {
        int v = prefs(c).getInt(KEY_GLASS_INTENSITY, GLASS_MEDIUM);
        return v >= GLASS_SOFT && v <= GLASS_STRONG ? v : GLASS_MEDIUM;
    }

    public static void setGlassIntensity(Context c, int v) {
        int clamped = Math.max(GLASS_SOFT, Math.min(GLASS_STRONG, v));
        prefs(c).edit().putInt(KEY_GLASS_INTENSITY, clamped).apply();
    }

    // ------------------------------------------------------------------
    // Subtitle vertical offset (2.9): written by dragging the
    // subtitle line in the player ("Drag subtitle to reposition").
    // Percent of the player height added to the subtitle's bottom
    // margin — positive moves the line up. Session-independent: the
    // renderer (PlayerActivity) reads it on every style apply.
    // ------------------------------------------------------------------

    private static final String KEY_SUB_OFFSET_PCT = "sub_offset_pct"; // float

    public static final float SUB_OFFSET_MIN = -30f;
    public static final float SUB_OFFSET_MAX = 70f;

    public static float subOffsetPct(Context c) {
        float v = prefs(c).getFloat(KEY_SUB_OFFSET_PCT, 0f);
        return Math.max(SUB_OFFSET_MIN, Math.min(SUB_OFFSET_MAX, v));
    }

    public static void setSubOffsetPct(Context c, float pct) {
        float v = Math.max(SUB_OFFSET_MIN, Math.min(SUB_OFFSET_MAX, pct));
        prefs(c).edit().putFloat(KEY_SUB_OFFSET_PCT, v).apply();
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

    // ------------------------------------------------------------------
    // VLC engine (3.1): hardware-decoding preference for LibVLC
    // instance creation, and the per-app audio delay applied to the
    // VLC engine (the framework MediaPlayer has no delay API).
    // ------------------------------------------------------------------

    private static final String KEY_HW_DECODE = "hw_decode";     // int
    private static final String KEY_AUDIO_DELAY = "audio_delay_ms"; // int ms

    public static final int HW_AUTO = 0;
    public static final int HW_ON = 1;
    public static final int HW_OFF = 2;
    public static final String[] HW_LABELS = {"Auto", "On", "Off"};

    public static final int AUDIO_DELAY_MAX_MS = 2000;

    public static int hwDecode(Context c) {
        int v = prefs(c).getInt(KEY_HW_DECODE, HW_AUTO);
        return v >= HW_AUTO && v <= HW_OFF ? v : HW_AUTO;
    }

    public static void setHwDecode(Context c, int mode) {
        prefs(c).edit().putInt(KEY_HW_DECODE, mode).apply();
    }

    /** Positive delay makes the audio play later than the video. */
    public static int audioDelayMs(Context c) {
        int v = prefs(c).getInt(KEY_AUDIO_DELAY, 0);
        return Math.max(-AUDIO_DELAY_MAX_MS,
                Math.min(AUDIO_DELAY_MAX_MS, v));
    }

    public static void setAudioDelayMs(Context c, int ms) {
        int v = Math.max(-AUDIO_DELAY_MAX_MS,
                Math.min(AUDIO_DELAY_MAX_MS, ms));
        prefs(c).edit().putInt(KEY_AUDIO_DELAY, v).apply();
    }

    // ------------------------------------------------------------------
    // Volume percent (3.3): the player's volume on a 0–200 scale —
    // 0–100% is the system media stream, 100–200% is an engine-side
    // boost (LoudnessEnhancer / LibVLC volume + EQ preamp). Before
    // 3.3 volume was never persisted (playback simply started at the
    // system stream volume), so there is no old scale to migrate:
    // any stored value is already on the 0–200 scale and is only
    // clamped on read. -1 means "never set" — the player then
    // derives the percent from the current stream volume.
    // ------------------------------------------------------------------

    private static final String KEY_VOLUME_PCT = "volume_pct"; // int %

    public static final int VOLUME_MAX_PCT = 200;

    /** Stored volume percent (0–200), or -1 when never set. */
    public static int volumePct(Context c) {
        int v = prefs(c).getInt(KEY_VOLUME_PCT, -1);
        if (v < 0) return -1;
        return Math.min(VOLUME_MAX_PCT, v);
    }

    public static void setVolumePct(Context c, int pct) {
        int v = Math.max(0, Math.min(VOLUME_MAX_PCT, pct));
        prefs(c).edit().putInt(KEY_VOLUME_PCT, v).apply();
    }

    // ------------------------------------------------------------------
    // Video filters (3.2, VLC mode only): the LibVLC "adjust" video
    // filter's brightness / contrast / saturation, stored as integer
    // percents of the filter's neutral value (100% = untouched,
    // native 1.0). LibVLC's Java API exposes no video-adjust calls,
    // but the adjust module is compiled into the bundled engine and
    // is driven through media options instead (see VlcEngine). The
    // framework engine has no equivalent, so nothing outside VLC
    // mode reads these.
    // ------------------------------------------------------------------

    private static final String KEY_FILTER_BRIGHTNESS = "filter_brightness_pct"; // int %
    private static final String KEY_FILTER_CONTRAST = "filter_contrast_pct";     // int %
    private static final String KEY_FILTER_SATURATION = "filter_saturation_pct"; // int %

    public static final int FILTER_DEFAULT_PCT = 100;
    public static final int FILTER_BRIGHTNESS_MAX_PCT = 200;  // native 0.0–2.0
    public static final int FILTER_CONTRAST_MAX_PCT = 200;    // native 0.0–2.0
    public static final int FILTER_SATURATION_MAX_PCT = 300;  // native 0.0–3.0

    private static int filterPct(Context c, String key, int maxPct) {
        int v = prefs(c).getInt(key, FILTER_DEFAULT_PCT);
        return Math.max(0, Math.min(maxPct, v));
    }

    private static void setFilterPct(Context c, String key, int pct,
                                     int maxPct) {
        int v = Math.max(0, Math.min(maxPct, pct));
        prefs(c).edit().putInt(key, v).apply();
    }

    public static int filterBrightnessPct(Context c) {
        return filterPct(c, KEY_FILTER_BRIGHTNESS,
                FILTER_BRIGHTNESS_MAX_PCT);
    }

    public static void setFilterBrightnessPct(Context c, int pct) {
        setFilterPct(c, KEY_FILTER_BRIGHTNESS, pct,
                FILTER_BRIGHTNESS_MAX_PCT);
    }

    public static int filterContrastPct(Context c) {
        return filterPct(c, KEY_FILTER_CONTRAST, FILTER_CONTRAST_MAX_PCT);
    }

    public static void setFilterContrastPct(Context c, int pct) {
        setFilterPct(c, KEY_FILTER_CONTRAST, pct,
                FILTER_CONTRAST_MAX_PCT);
    }

    public static int filterSaturationPct(Context c) {
        return filterPct(c, KEY_FILTER_SATURATION,
                FILTER_SATURATION_MAX_PCT);
    }

    public static void setFilterSaturationPct(Context c, int pct) {
        setFilterPct(c, KEY_FILTER_SATURATION, pct,
                FILTER_SATURATION_MAX_PCT);
    }

    /** True when all three filters sit at their neutral 100%. */
    public static boolean filtersAtDefault(Context c) {
        return filterBrightnessPct(c) == FILTER_DEFAULT_PCT
                && filterContrastPct(c) == FILTER_DEFAULT_PCT
                && filterSaturationPct(c) == FILTER_DEFAULT_PCT;
    }

    /** Resets all three filters to their neutral 100%. */
    public static void resetFilters(Context c) {
        prefs(c).edit()
                .putInt(KEY_FILTER_BRIGHTNESS, FILTER_DEFAULT_PCT)
                .putInt(KEY_FILTER_CONTRAST, FILTER_DEFAULT_PCT)
                .putInt(KEY_FILTER_SATURATION, FILTER_DEFAULT_PCT)
                .apply();
    }

    // ------------------------------------------------------------------
    // SMB locations (3.1): saved Windows/Samba shares, browsed and
    // played through the VLC engine (the framework has no SMB stack).
    // Stored as a JSON array in prefs; the password stays in the
    // app's private preferences, like the other server credentials.
    // ------------------------------------------------------------------

    private static final String KEY_SMB_LOCATIONS = "smb_locations"; // JSON

    /** One saved SMB location. {@code path} is "share" or "share/dir". */
    public static final class SmbLocation {
        public String host = "";
        public String path = "";
        public String username = "";
        public String password = "";
        public String domain = "";

        /** smb:// URL of the share root (no credentials embedded). */
        public String rootUrl() {
            StringBuilder sb = new StringBuilder("smb://");
            sb.append(host.trim());
            String p = path == null ? "" : path.trim();
            if (!p.isEmpty()) {
                if (!p.startsWith("/")) sb.append('/');
                sb.append(p);
            }
            return sb.toString();
        }

        public String displayName() {
            String p = path == null ? "" : path.trim();
            return p.isEmpty() ? host : host + "/" + p;
        }
    }

    public static java.util.List<SmbLocation> smbLocations(Context c) {
        java.util.List<SmbLocation> out = new java.util.ArrayList<>();
        String json = prefs(c).getString(KEY_SMB_LOCATIONS, null);
        if (json == null || json.isEmpty()) return out;
        try {
            org.json.JSONArray arr = new org.json.JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                org.json.JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                SmbLocation loc = new SmbLocation();
                loc.host = o.optString("host", "");
                loc.path = o.optString("path", "");
                loc.username = o.optString("user", "");
                loc.password = o.optString("pwd", "");
                loc.domain = o.optString("domain", "");
                if (!loc.host.isEmpty()) out.add(loc);
            }
        } catch (Exception ignored) {
            // Corrupt storage reads as "no locations" rather than a crash.
        }
        return out;
    }

    public static void setSmbLocations(Context c,
                                       java.util.List<SmbLocation> locs) {
        try {
            org.json.JSONArray arr = new org.json.JSONArray();
            for (SmbLocation loc : locs) {
                org.json.JSONObject o = new org.json.JSONObject();
                o.put("host", loc.host);
                o.put("path", loc.path);
                o.put("user", loc.username);
                o.put("pwd", loc.password);
                o.put("domain", loc.domain);
                arr.put(o);
            }
            prefs(c).edit().putString(KEY_SMB_LOCATIONS, arr.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    // ==================================================================
    // 3.4: the category-page Settings. Every key below is written by
    // the Settings pages (SettingsPages) and read at the exact place
    // the behaviour happens. Defaults preserve the behaviour users
    // already have wherever the behaviour already existed.
    // ==================================================================

    // ---- Media library ----

    /** Highlight the most recently played video in the lists. */
    public static boolean markLastPlayed(Context c) {
        return prefs(c).getBoolean("mark_last_played", true);
    }

    public static void setMarkLastPlayed(Context c, boolean on) {
        prefs(c).edit().putBoolean("mark_last_played", on).apply();
    }

    /** Days a video counts as newly added (NEW badge); 0 = off. */
    public static int newDays(Context c) {
        int v = prefs(c).getInt("new_days", 7);
        return Math.max(0, Math.min(30, v));
    }

    public static void setNewDays(Context c, int days) {
        int v = Math.max(0, Math.min(30, days));
        prefs(c).edit().putInt("new_days", v).apply();
    }

    /** Folder paths (parent directories) hidden from the library scan. */
    public static java.util.Set<String> excludedFolders(Context c) {
        java.util.Set<String> s = prefs(c).getStringSet("excluded_folders", null);
        return s == null ? new java.util.HashSet<>()
                : new java.util.HashSet<>(s);
    }

    public static void setExcludedFolders(Context c,
                                          java.util.Set<String> folders) {
        prefs(c).edit().putStringSet("excluded_folders",
                new java.util.HashSet<>(folders)).apply();
    }

    /** Record plays into the watch history (Continue Watching etc.). */
    public static boolean watchHistory(Context c) {
        return prefs(c).getBoolean("watch_history", true);
    }

    public static void setWatchHistory(Context c, boolean on) {
        prefs(c).edit().putBoolean("watch_history", on).apply();
    }

    /** Record network streams into the Network tab's history list. */
    public static boolean netWatchHistory(Context c) {
        return prefs(c).getBoolean("net_watch_history", true);
    }

    public static void setNetWatchHistory(Context c, boolean on) {
        prefs(c).edit().putBoolean("net_watch_history", on).apply();
    }

    public static final int THUMB_BEGINNING = 0;
    public static final int THUMB_MIDDLE = 1;
    public static final String[] THUMB_LABELS =
            {"Beginning (10%)", "Middle (50%)"};
    public static final float[] THUMB_FRACTIONS = {0.10f, 0.50f};

    /**
     * Where VYRON takes the frame when it has to generate a video
     * thumbnail itself (the system has none — see Thumbs). System
     * thumbnails are unaffected: Android picks those frames.
     */
    public static int thumbPosition(Context c) {
        int v = prefs(c).getInt("thumb_position", THUMB_MIDDLE);
        return v == THUMB_BEGINNING ? THUMB_BEGINNING : THUMB_MIDDLE;
    }

    public static void setThumbPosition(Context c, int pos) {
        prefs(c).edit().putInt("thumb_position", pos).apply();
    }

    // ---- Player ----

    /** Seconds the player controls stay up before auto-hiding. */
    public static int controllerTimeoutSec(Context c) {
        int v = prefs(c).getInt("controller_timeout_sec", 3);
        return Math.max(1, Math.min(10, v));
    }

    public static void setControllerTimeoutSec(Context c, int sec) {
        int v = Math.max(1, Math.min(10, sec));
        prefs(c).edit().putInt("controller_timeout_sec", v).apply();
    }

    /** Keep the player's brightness between playback sessions. */
    public static boolean rememberBrightness(Context c) {
        return prefs(c).getBoolean("remember_brightness", false);
    }

    public static void setRememberBrightness(Context c, boolean on) {
        prefs(c).edit().putBoolean("remember_brightness", on).apply();
    }

    /** Stored player brightness (0–1 window fraction); -1 = none. */
    public static float brightnessValue(Context c) {
        return prefs(c).getFloat("brightness_value", -1f);
    }

    public static void setBrightnessValue(Context c, float v) {
        prefs(c).edit().putFloat("brightness_value",
                Math.max(0f, Math.min(1f, v))).apply();
    }

    /**
     * Master switch for the per-file memory of audio track, subtitle
     * track/file and aspect mode. Speed memory is separate (it pairs
     * with the Default speed setting).
     */
    public static boolean rememberSelections(Context c) {
        return prefs(c).getBoolean("remember_selections", true);
    }

    public static void setRememberSelections(Context c, boolean on) {
        prefs(c).edit().putBoolean("remember_selections", on).apply();
    }

    public static final String[] ORIENTATION_LABELS =
            {"Auto", "Landscape", "Portrait"};

    /** Player start orientation: 0 Auto, 1 Landscape, 2 Portrait. */
    public static int screenOrientation(Context c) {
        int v = prefs(c).getInt("screen_orientation", 0);
        return v >= 0 && v <= 2 ? v : 0;
    }

    public static void setScreenOrientation(Context c, int mode) {
        prefs(c).edit().putInt("screen_orientation",
                Math.max(0, Math.min(2, mode))).apply();
    }

    // ---- Gestures ----

    /** Swipe sensitivity for one gesture family, 0.25–1.5 (0.5 = the
     *  pre-3.4 feel: the player multiplies by 2, so 0.5 → ×1). */
    private static float gestSens(Context c, String key) {
        float v = prefs(c).getFloat(key, 0.5f);
        return Math.max(0.25f, Math.min(1.5f, v));
    }

    private static void setGestSens(Context c, String key, float v) {
        float clamped = Math.max(0.25f, Math.min(1.5f, v));
        prefs(c).edit().putFloat(key, clamped).apply();
    }

    public static float seekSens(Context c) {
        return gestSens(c, "gest_sens_seek");
    }

    public static void setSeekSens(Context c, float v) {
        setGestSens(c, "gest_sens_seek", v);
    }

    public static float brightnessSens(Context c) {
        return gestSens(c, "gest_sens_brightness");
    }

    public static void setBrightnessSens(Context c, float v) {
        setGestSens(c, "gest_sens_brightness", v);
    }

    public static float volumeSens(Context c) {
        return gestSens(c, "gest_sens_volume");
    }

    public static void setVolumeSens(Context c, float v) {
        setGestSens(c, "gest_sens_volume", v);
    }

    /** One-finger drag pans the video while it is zoomed in. */
    public static boolean gestPan(Context c) {
        return prefs(c).getBoolean("gest_pan", true);
    }

    public static void setGestPan(Context c, boolean on) {
        prefs(c).edit().putBoolean("gest_pan", on).apply();
    }

    /** Press-and-hold on the video boosts playback to 2×. */
    public static boolean gestLongPress(Context c) {
        return prefs(c).getBoolean("gest_longpress", true);
    }

    public static void setGestLongPress(Context c, boolean on) {
        prefs(c).edit().putBoolean("gest_longpress", on).apply();
    }

    public static final int DT_SEEK = 0;
    public static final int DT_PLAY_PAUSE = 1;
    public static final int DT_DISABLED = 2;
    public static final String[] DT_LABELS =
            {"Seek by the seek increment", "Play / Pause", "Disabled"};

    /** What a double tap on the video sides does. */
    public static int doubleTapAction(Context c) {
        int v = prefs(c).getInt("dt_action", DT_SEEK);
        return v >= DT_SEEK && v <= DT_DISABLED ? v : DT_SEEK;
    }

    public static void setDoubleTapAction(Context c, int action) {
        prefs(c).edit().putInt("dt_action",
                Math.max(DT_SEEK, Math.min(DT_DISABLED, action))).apply();
    }

    // ---- Audio ----

    /** Ask the system for audio focus during playback (3.3 behaviour). */
    public static boolean requireAudioFocus(Context c) {
        return prefs(c).getBoolean("require_audio_focus", true);
    }

    public static void setRequireAudioFocus(Context c, boolean on) {
        prefs(c).edit().putBoolean("require_audio_focus", on).apply();
    }

    /** Pause when the headset is unplugged / Bluetooth disconnects. */
    public static boolean pauseOnDisconnect(Context c) {
        return prefs(c).getBoolean("pause_on_disconnect", true);
    }

    public static void setPauseOnDisconnect(Context c, boolean on) {
        prefs(c).edit().putBoolean("pause_on_disconnect", on).apply();
    }

    /** Show the system volume panel while the volume gesture runs. */
    public static boolean systemVolumePanel(Context c) {
        return prefs(c).getBoolean("system_volume_panel", false);
    }

    public static void setSystemVolumePanel(Context c, boolean on) {
        prefs(c).edit().putBoolean("system_volume_panel", on).apply();
    }

    /** Allow the volume gesture to go past 100% (the 3.3 boost). */
    public static boolean volumeBoost(Context c) {
        return prefs(c).getBoolean("volume_boost", true);
    }

    public static void setVolumeBoost(Context c, boolean on) {
        prefs(c).edit().putBoolean("volume_boost", on).apply();
    }

    // ---- Preferred languages (audio + subtitle tracks) ----

    /** Language codes offered in the pickers; "" means Auto. */
    public static final String[] LANG_CODES = {
            "", "en", "hi", "bn", "ar", "es", "fr", "de", "ru", "ja",
            "ko", "zh", "ur", "ta", "te", "ml", "mr", "pa", "id",
            "tr", "it", "pt"};
    public static final String[] LANG_LABELS = {
            "Auto", "English", "Hindi", "Bengali", "Arabic", "Spanish",
            "French", "German", "Russian", "Japanese", "Korean",
            "Chinese", "Urdu", "Tamil", "Telugu", "Malayalam",
            "Marathi", "Punjabi", "Indonesian", "Turkish", "Italian",
            "Portuguese"};
    /** ISO 639-2 codes matching LANG_CODES (same index), for track
     *  languages reported in the bibliographic/terminology forms. */
    private static final String[] LANG_CODES_2 = {
            "", "eng", "hin", "ben", "ara", "spa", "fra", "deu", "rus",
            "jpn", "kor", "zho", "urd", "tam", "tel", "mal", "mar",
            "pan", "ind", "tur", "ita", "por"};

    /** Label for a stored language code ("" → "Auto"). */
    public static String langLabel(String code) {
        for (int i = 0; i < LANG_CODES.length; i++) {
            if (LANG_CODES[i].equals(code)) return LANG_LABELS[i];
        }
        return "Auto";
    }

    /**
     * True when a track's language tag or display name belongs to
     * the wanted language code. Tags come in ISO 639-1, 639-2 and
     * free-text forms ("hin", "Hindi", "hi"), so all three are
     * tried; the free-text form only matches whole words to avoid
     * false hits inside unrelated names.
     */
    public static boolean langMatches(String trackLangOrName,
                                      String wantCode) {
        if (wantCode == null || wantCode.isEmpty()
                || trackLangOrName == null) {
            return false;
        }
        int idx = -1;
        for (int i = 0; i < LANG_CODES.length; i++) {
            if (LANG_CODES[i].equals(wantCode)) { idx = i; break; }
        }
        if (idx < 0) return false;
        String t = trackLangOrName.trim().toLowerCase(java.util.Locale.US);
        if (t.equals(wantCode) || t.equals(LANG_CODES_2[idx])) return true;
        String name = LANG_LABELS[idx].toLowerCase(java.util.Locale.US);
        for (String token : t.split("[^a-z]+")) {
            if (token.equals(name) || token.equals(wantCode)
                    || token.equals(LANG_CODES_2[idx])) {
                return true;
            }
        }
        return false;
    }

    /** Preferred audio track language; "" = Auto (engine default). */
    public static String prefAudioLang(Context c) {
        return prefs(c).getString("pref_audio_lang", "");
    }

    public static void setPrefAudioLang(Context c, String code) {
        prefs(c).edit().putString("pref_audio_lang",
                code == null ? "" : code).apply();
    }

    /** Preferred subtitle track language; "" = Auto. */
    public static String prefSubLang(Context c) {
        return prefs(c).getString("pref_sub_lang", "");
    }

    public static void setPrefSubLang(Context c, String code) {
        prefs(c).edit().putString("pref_sub_lang",
                code == null ? "" : code).apply();
    }

    // ---- Subtitle page ----

    public static final String[] SUB_ENCODING_KEYS =
            {"auto", "UTF-8", "UTF-16", "windows-1256", "ISO-8859-1"};
    public static final String[] SUB_ENCODING_LABELS =
            {"Auto detect", "UTF-8", "UTF-16", "Windows-1256 (Arabic)",
                    "ISO-8859-1 (Western)"};

    /**
     * Charset used when VYRON itself reads an external subtitle
     * file (framework playback). The VLC engine always detects the
     * encoding itself, so this never reaches it.
     */
    public static String subEncoding(Context c) {
        String v = prefs(c).getString("sub_encoding", "auto");
        for (String k : SUB_ENCODING_KEYS) {
            if (k.equals(v)) return k;
        }
        return "auto";
    }

    public static void setSubEncoding(Context c, String key) {
        prefs(c).edit().putString("sub_encoding", key).apply();
    }

    /** Render the subtitle line (and plain VLC subtitles) bold. */
    public static boolean subBold(Context c) {
        return prefs(c).getBoolean("sub_bold", false);
    }

    public static void setSubBold(Context c, boolean on) {
        prefs(c).edit().putBoolean("sub_bold", on).apply();
    }

    /** Master switch for the background box behind subtitle text. */
    public static boolean subBgOn(Context c) {
        return prefs(c).getBoolean("sub_bg_on", true);
    }

    public static void setSubBgOn(Context c, boolean on) {
        prefs(c).edit().putBoolean("sub_bg_on", on).apply();
    }

    /**
     * Honour embedded subtitle styling (ASS/SRT formatting). Off
     * shows subtitles as plain text: the framework renderer drops
     * its formatting spans, and VLC switches to its plain text
     * renderer instead of libass.
     */
    public static boolean embeddedStyles(Context c) {
        return prefs(c).getBoolean("embedded_styles", true);
    }

    public static void setEmbeddedStyles(Context c, boolean on) {
        prefs(c).edit().putBoolean("embedded_styles", on).apply();
    }

    // ---- General ----

    /**
     * Reset settings: wipes the whole settings store back to
     * defaults. Playback data, playlists and servers live in the
     * database and are NOT touched. The imported subtitle font file
     * is removed too (its name lives here, so it would dangle).
     */
    public static void resetAllSettings(Context c) {
        // vc22 audit fix: a plain clear() also wiped two things the
        // Reset confirm dialog does not promise to touch — the
        // saved SMB shares (user data, passwords included) and the
        // App-lock PIN + its on/off state (a credential, not a
        // page setting). Snapshot and restore them across the wipe.
        SharedPreferences p = prefs(c);
        String smb = p.getString(KEY_SMB_LOCATIONS, null);
        String pinSalt = p.getString(KEY_PIN_SALT, null);
        String pinHash = p.getString(KEY_PIN_HASH, null);
        boolean lockOn = p.getBoolean(KEY_LOCK_ENABLED, false);
        boolean hadLock = p.contains(KEY_LOCK_ENABLED);
        p.edit().clear().apply();
        SharedPreferences.Editor e = prefs(c).edit();
        if (smb != null) e.putString(KEY_SMB_LOCATIONS, smb);
        if (pinSalt != null) e.putString(KEY_PIN_SALT, pinSalt);
        if (pinHash != null) e.putString(KEY_PIN_HASH, pinHash);
        if (hadLock) e.putBoolean(KEY_LOCK_ENABLED, lockOn);
        e.apply();
        try {
            File f = subFontFile(c);
            if (f.exists()) f.delete();
        } catch (Exception ignored) {
        }
        cachedSubTypeface = null;
    }
}
