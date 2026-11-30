package io.github.dipu69_star.vyron;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Settings backup (2.4): exports app settings, playlists and saved
 * servers to one JSON file through the system file picker, and
 * imports such a file back.
 *
 * Server PASSWORDS are deliberately never exported — a backup file
 * is meant to be shareable/storable, so imported servers come back
 * with an empty password that the user re-enters in the edit dialog.
 * The Settings rows say this before the user exports.
 *
 * Import is additive and predictable: a playlist whose name already
 * exists is skipped, as is a server with the same name, type and
 * host. The returned summary reports exactly what happened.
 */
public final class BackupJson {

    private BackupJson() { }

    private static final int FORMAT_VERSION = 1;
    /** Sanity cap so a hostile/corrupt file cannot flood the database. */
    private static final int MAX_PLAYLIST_ITEMS = 10000;

    // ------------------------------------------------------------------
    // Export
    // ------------------------------------------------------------------

    public static void exportTo(Context context, VyronDb db, Uri uri)
            throws IOException, JSONException {
        JSONObject root = new JSONObject();
        root.put("app", "vyron");
        root.put("kind", "backup");
        root.put("version", FORMAT_VERSION);
        root.put("exportedAt", System.currentTimeMillis());

        SharedPreferences p = AppSettings.prefs(context);
        JSONObject settings = new JSONObject();
        settings.put("theme", p.getString("theme", "dark"));
        settings.put("accent", AppSettings.accent(context));
        settings.put("defaultSpeed", AppSettings.defaultSpeed(context));
        settings.put("seekSeconds", AppSettings.seekSeconds(context));
        settings.put("autoPlayNext", AppSettings.autoPlayNext(context));
        settings.put("resume", AppSettings.resumeEnabled(context));
        settings.put("viewGrid", AppSettings.isGridView(context));
        settings.put("homeGroupsGrid", AppSettings.homeGroupsGrid(context));
        settings.put("sortField", AppSettings.sortField(context));
        settings.put("sortAscending", AppSettings.sortAscending(context));
        settings.put("folderSortField", AppSettings.folderSortField(context));
        settings.put("folderSortAscending", AppSettings.folderSortAscending(context));
        settings.put("subSize", AppSettings.subSize(context));
        settings.put("subColor", AppSettings.subColor(context));
        settings.put("subBg", AppSettings.subBg(context));
        settings.put("subDelayMs", AppSettings.subDelayMs(context));
        settings.put("tabFolders", AppSettings.showFoldersTab(context));
        settings.put("tabPlaylists", AppSettings.showPlaylistsTab(context));
        settings.put("tabNetwork", AppSettings.showNetworkTab(context));
        settings.put("backgroundPlay", AppSettings.backgroundPlay(context));
        settings.put("season", AppSettings.seasonChoice(context));
        // Player panel (2.9): every sheet switch, under its pref name,
        // plus the dragged subtitle offset.
        JSONObject player = new JSONObject();
        for (java.util.Map.Entry<String, Boolean> e
                : AppSettings.PS_DEFAULTS.entrySet()) {
            player.put(e.getKey(), AppSettings.playerBool(context, e.getKey()));
        }
        // Glass intensity (3.0) is an int, so it rides along
        // explicitly under its pref name.
        player.put(AppSettings.KEY_GLASS_INTENSITY,
                AppSettings.glassIntensity(context));
        settings.put("player", player);
        settings.put("subOffsetPct", AppSettings.subOffsetPct(context));
        // Category-page settings (3.4), under one sub-object so older
        // builds importing this backup simply ignore them.
        JSONObject v34 = new JSONObject();
        v34.put("highContrast", AppSettings.highContrastDark(context));
        v34.put("dynamicColor", AppSettings.dynamicColor(context));
        v34.put("markLastPlayed", AppSettings.markLastPlayed(context));
        v34.put("newDays", AppSettings.newDays(context));
        v34.put("watchHistory", AppSettings.watchHistory(context));
        v34.put("netWatchHistory", AppSettings.netWatchHistory(context));
        v34.put("thumbPosition", AppSettings.thumbPosition(context));
        v34.put("controllerTimeoutSec",
                AppSettings.controllerTimeoutSec(context));
        v34.put("rememberBrightness", AppSettings.rememberBrightness(context));
        v34.put("rememberSelections", AppSettings.rememberSelections(context));
        v34.put("screenOrientation", AppSettings.screenOrientation(context));
        v34.put("seekSens", AppSettings.seekSens(context));
        v34.put("brightnessSens", AppSettings.brightnessSens(context));
        v34.put("volumeSens", AppSettings.volumeSens(context));
        v34.put("gestPan", AppSettings.gestPan(context));
        v34.put("gestLongPress", AppSettings.gestLongPress(context));
        v34.put("doubleTapAction", AppSettings.doubleTapAction(context));
        v34.put("requireAudioFocus", AppSettings.requireAudioFocus(context));
        v34.put("pauseOnDisconnect", AppSettings.pauseOnDisconnect(context));
        v34.put("systemVolumePanel", AppSettings.systemVolumePanel(context));
        v34.put("volumeBoost", AppSettings.volumeBoost(context));
        v34.put("prefAudioLang", AppSettings.prefAudioLang(context));
        v34.put("prefSubLang", AppSettings.prefSubLang(context));
        v34.put("subEncoding", AppSettings.subEncoding(context));
        v34.put("subBold", AppSettings.subBold(context));
        v34.put("subBgOn", AppSettings.subBgOn(context));
        v34.put("embeddedStyles", AppSettings.embeddedStyles(context));
        v34.put("hwDecode", AppSettings.hwDecode(context));
        v34.put("minimalUi", AppSettings.minimalUi(context));
        JSONArray excluded = new JSONArray();
        for (String f : AppSettings.excludedFolders(context)) {
            excluded.put(f);
        }
        v34.put("excludedFolders", excluded);
        settings.put("v34", v34);
        // Deliberately NOT included: the subtitle font name (the font
        // file itself lives in private storage and is not portable),
        // the app-lock PIN, and server passwords / Jellyfin tokens.
        root.put("settings", settings);

        JSONArray playlists = new JSONArray();
        for (VyronDb.Playlist pl : db.getPlaylists()) {
            JSONObject item = new JSONObject();
            item.put("name", pl.name);
            JSONArray paths = new JSONArray();
            for (String path : db.getPlaylistPaths(pl.id)) {
                paths.put(path);
            }
            item.put("items", paths);
            playlists.put(item);
        }
        root.put("playlists", playlists);

        JSONArray servers = new JSONArray();
        for (VyronDb.Server s : db.getServers()) {
            JSONObject item = new JSONObject();
            item.put("name", s.name);
            item.put("type", s.type);
            item.put("host", s.host);
            item.put("port", s.port);
            item.put("basePath", s.basePath);
            item.put("username", s.username);
            item.put("secure", s.secure);
            // NOTE: no "password" key — by design, see class javadoc.
            servers.put(item);
        }
        root.put("servers", servers);

        ContentResolver cr = context.getContentResolver();
        try (OutputStream os = cr.openOutputStream(uri, "wt")) {
            if (os == null) throw new IOException("Could not open the file");
            os.write(root.toString(2).getBytes(StandardCharsets.UTF_8));
        }
    }

    // ------------------------------------------------------------------
    // Import
    // ------------------------------------------------------------------

    /**
     * Imports a backup file and returns a human-readable summary.
     * Throws on an unreadable or non-VYRON file; the caller toasts it.
     */
    public static String importFrom(Context context, VyronDb db, Uri uri)
            throws IOException, JSONException {
        String text;
        ContentResolver cr = context.getContentResolver();
        try (InputStream is = cr.openInputStream(uri)) {
            if (is == null) throw new IOException("Could not open the file");
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[16384];
            int n;
            while ((n = is.read(chunk)) >= 0) buf.write(chunk, 0, n);
            text = new String(buf.toByteArray(), StandardCharsets.UTF_8);
        }
        JSONObject root = new JSONObject(text);
        if (!"vyron".equals(root.optString("app"))) {
            throw new JSONException("Not a YREX Player backup file");
        }

        JSONObject settings = root.optJSONObject("settings");
        if (settings != null) applySettings(context, settings);

        int playlistsAdded = 0;
        int playlistsSkipped = 0;
        JSONArray playlists = root.optJSONArray("playlists");
        if (playlists != null) {
            Set<String> existing = new HashSet<>();
            for (VyronDb.Playlist pl : db.getPlaylists()) {
                existing.add(pl.name);
            }
            for (int i = 0; i < playlists.length(); i++) {
                JSONObject item = playlists.optJSONObject(i);
                if (item == null) continue;
                String name = item.optString("name").trim();
                if (name.isEmpty() || existing.contains(name)) {
                    playlistsSkipped++;
                    continue;
                }
                long id = db.createPlaylist(name);
                existing.add(name);
                JSONArray paths = item.optJSONArray("items");
                if (paths != null) {
                    int limit = Math.min(paths.length(), MAX_PLAYLIST_ITEMS);
                    for (int j = 0; j < limit; j++) {
                        String path = paths.optString(j);
                        if (!path.isEmpty()) db.addToPlaylist(id, path);
                    }
                }
                playlistsAdded++;
            }
        }

        int serversAdded = 0;
        int serversSkipped = 0;
        JSONArray servers = root.optJSONArray("servers");
        if (servers != null) {
            List<VyronDb.Server> existing = db.getServers();
            for (int i = 0; i < servers.length(); i++) {
                JSONObject item = servers.optJSONObject(i);
                if (item == null) continue;
                VyronDb.Server s = new VyronDb.Server();
                s.name = item.optString("name").trim();
                String importedType = item.optString("type");
                s.type = VyronDb.SERVER_WEBDAV.equals(importedType)
                        ? VyronDb.SERVER_WEBDAV
                        : VyronDb.SERVER_JELLYFIN.equals(importedType)
                                ? VyronDb.SERVER_JELLYFIN
                                : VyronDb.SERVER_FTP;
                s.host = item.optString("host").trim();
                s.port = item.optInt("port", 0);
                s.basePath = item.optString("basePath", "/");
                s.username = item.optString("username", "");
                s.secure = item.optInt("secure", 0);
                s.password = ""; // never in the file; re-entered by the user
                if (s.name.isEmpty() || s.host.isEmpty()
                        || serverExists(existing, s)) {
                    serversSkipped++;
                    continue;
                }
                db.saveServer(s);
                existing.add(s);
                serversAdded++;
            }
        }

        StringBuilder summary = new StringBuilder("Import complete.");
        if (playlists != null) {
            summary.append(" Playlists: ").append(playlistsAdded)
                    .append(" added, ").append(playlistsSkipped)
                    .append(" skipped.");
        }
        if (servers != null) {
            summary.append(" Servers: ").append(serversAdded)
                    .append(" added, ").append(serversSkipped)
                    .append(" skipped.");
            if (serversAdded > 0) {
                summary.append(" Server passwords are not part of a "
                        + "backup — edit each imported server to enter "
                        + "its password.");
            }
        }
        return summary.toString();
    }

    private static boolean serverExists(List<VyronDb.Server> existing,
                                        VyronDb.Server candidate) {
        for (VyronDb.Server s : existing) {
            if (s.name.equals(candidate.name)
                    && s.type.equals(candidate.type)
                    && s.host.equals(candidate.host)) {
                return true;
            }
        }
        return false;
    }

    private static void applySettings(Context context, JSONObject s) {
        if (s.has("theme")) {
            // 3.4: the stored value may be "system" as well as the
            // classic "light"/"dark"; accept all three verbatim.
            String t = s.optString("theme");
            boolean known = false;
            for (String k : AppSettings.THEME_KEYS) {
                if (k.equals(t)) known = true;
            }
            if (known) {
                AppSettings.setThemeMode(context, t);
            } else {
                AppSettings.setLightTheme(context, "light".equals(t));
            }
        }
        if (s.has("accent")) {
            String a = s.optString("accent");
            if (AppSettings.ACCENT_PURPLE.equals(a)
                    || AppSettings.ACCENT_BLUE.equals(a)
                    || AppSettings.ACCENT_CYAN.equals(a)) {
                AppSettings.setAccent(context, a);
            }
        }
        if (s.has("defaultSpeed")) {
            double v = s.optDouble("defaultSpeed", 1.0);
            if (v >= 0.25 && v <= 4.0) {
                AppSettings.setDefaultSpeed(context, (float) v);
            }
        }
        if (s.has("seekSeconds")) {
            int v = s.optInt("seekSeconds", 10);
            for (int allowed : AppSettings.SETTING_SEEKS) {
                if (allowed == v) AppSettings.setSeekSeconds(context, v);
            }
        }
        if (s.has("autoPlayNext")) {
            AppSettings.setAutoPlayNext(context, s.optBoolean("autoPlayNext"));
        }
        if (s.has("resume")) {
            AppSettings.setResumeEnabled(context, s.optBoolean("resume"));
        }
        if (s.has("viewGrid")) {
            AppSettings.setGridView(context, s.optBoolean("viewGrid"));
        }
        if (s.has("homeGroupsGrid")) {
            AppSettings.setHomeGroupsGrid(context, s.optBoolean("homeGroupsGrid"));
        }
        if (s.has("sortField")) {
            int v = s.optInt("sortField", AppSettings.SORT_DATE);
            if (v >= AppSettings.SORT_NAME && v <= AppSettings.SORT_DURATION) {
                AppSettings.setSortField(context, v);
            }
        }
        if (s.has("sortAscending")) {
            AppSettings.setSortAscending(context, s.optBoolean("sortAscending"));
        }
        if (s.has("folderSortField")) {
            int v = s.optInt("folderSortField", AppSettings.SORT_NAME);
            if (v >= AppSettings.SORT_NAME && v <= AppSettings.SORT_DURATION) {
                AppSettings.setFolderSortField(context, v);
            }
        }
        if (s.has("folderSortAscending")) {
            AppSettings.setFolderSortAscending(context,
                    s.optBoolean("folderSortAscending", true));
        }
        if (s.has("subSize")) {
            AppSettings.setSubSize(context, clampIndex(
                    s.optInt("subSize", 1), AppSettings.SUB_SIZE_LABELS.length));
        }
        if (s.has("subColor")) {
            AppSettings.setSubColor(context, clampIndex(
                    s.optInt("subColor", 0), AppSettings.SUB_COLOR_LABELS.length));
        }
        if (s.has("subBg")) {
            AppSettings.setSubBg(context, clampIndex(
                    s.optInt("subBg", 1), AppSettings.SUB_BG_LABELS.length));
        }
        if (s.has("subDelayMs")) {
            AppSettings.setSubDelayMs(context, s.optInt("subDelayMs", 0));
        }
        if (s.has("tabFolders")) {
            AppSettings.setShowFoldersTab(context, s.optBoolean("tabFolders"));
        }
        if (s.has("tabPlaylists")) {
            AppSettings.setShowPlaylistsTab(context,
                    s.optBoolean("tabPlaylists"));
        }
        if (s.has("tabNetwork")) {
            AppSettings.setShowNetworkTab(context, s.optBoolean("tabNetwork"));
        }
        if (s.has("backgroundPlay")) {
            AppSettings.setBackgroundPlay(context,
                    s.optBoolean("backgroundPlay"));
        }
        if (s.has("season")) {
            String v = s.optString("season");
            for (String k : AppSettings.SEASON_KEYS) {
                if (k.equals(v)) AppSettings.setSeasonChoice(context, v);
            }
        }
        // Player panel (2.9): only keys we know about are applied;
        // backups from before 2.9 simply have no "player" object.
        JSONObject player = s.optJSONObject("player");
        if (player != null) {
            for (String key : AppSettings.PS_DEFAULTS.keySet()) {
                if (player.has(key)) {
                    AppSettings.setPlayerBool(context, key,
                            player.optBoolean(key));
                }
            }
            // Glass intensity (3.0); absent in older backups, which
            // simply keep the current/default value.
            if (player.has(AppSettings.KEY_GLASS_INTENSITY)) {
                AppSettings.setGlassIntensity(context,
                        player.optInt(AppSettings.KEY_GLASS_INTENSITY,
                                AppSettings.GLASS_MEDIUM));
            }
        }
        if (s.has("subOffsetPct")) {
            AppSettings.setSubOffsetPct(context,
                    (float) s.optDouble("subOffsetPct", 0));
        }
        // Category-page settings (3.4); absent in older backups,
        // which simply keep the current/default values.
        JSONObject v34 = s.optJSONObject("v34");
        if (v34 != null) {
            if (v34.has("highContrast")) {
                AppSettings.setHighContrastDark(context,
                        v34.optBoolean("highContrast"));
            }
            if (v34.has("dynamicColor")) {
                AppSettings.setDynamicColor(context,
                        v34.optBoolean("dynamicColor"));
            }
            if (v34.has("markLastPlayed")) {
                AppSettings.setMarkLastPlayed(context,
                        v34.optBoolean("markLastPlayed"));
            }
            if (v34.has("newDays")) {
                AppSettings.setNewDays(context, v34.optInt("newDays", 7));
            }
            if (v34.has("watchHistory")) {
                AppSettings.setWatchHistory(context,
                        v34.optBoolean("watchHistory"));
            }
            if (v34.has("netWatchHistory")) {
                AppSettings.setNetWatchHistory(context,
                        v34.optBoolean("netWatchHistory"));
            }
            if (v34.has("thumbPosition")) {
                AppSettings.setThumbPosition(context,
                        v34.optInt("thumbPosition", 1));
            }
            if (v34.has("controllerTimeoutSec")) {
                AppSettings.setControllerTimeoutSec(context,
                        v34.optInt("controllerTimeoutSec", 3));
            }
            if (v34.has("rememberBrightness")) {
                AppSettings.setRememberBrightness(context,
                        v34.optBoolean("rememberBrightness"));
            }
            if (v34.has("rememberSelections")) {
                AppSettings.setRememberSelections(context,
                        v34.optBoolean("rememberSelections"));
            }
            if (v34.has("screenOrientation")) {
                AppSettings.setScreenOrientation(context,
                        v34.optInt("screenOrientation", 0));
            }
            if (v34.has("seekSens")) {
                AppSettings.setSeekSens(context,
                        (float) v34.optDouble("seekSens", 0.5));
            }
            if (v34.has("brightnessSens")) {
                AppSettings.setBrightnessSens(context,
                        (float) v34.optDouble("brightnessSens", 0.5));
            }
            if (v34.has("volumeSens")) {
                AppSettings.setVolumeSens(context,
                        (float) v34.optDouble("volumeSens", 0.5));
            }
            if (v34.has("gestPan")) {
                AppSettings.setGestPan(context, v34.optBoolean("gestPan"));
            }
            if (v34.has("gestLongPress")) {
                AppSettings.setGestLongPress(context,
                        v34.optBoolean("gestLongPress"));
            }
            if (v34.has("doubleTapAction")) {
                AppSettings.setDoubleTapAction(context,
                        v34.optInt("doubleTapAction", 0));
            }
            if (v34.has("requireAudioFocus")) {
                AppSettings.setRequireAudioFocus(context,
                        v34.optBoolean("requireAudioFocus"));
            }
            if (v34.has("pauseOnDisconnect")) {
                AppSettings.setPauseOnDisconnect(context,
                        v34.optBoolean("pauseOnDisconnect"));
            }
            if (v34.has("systemVolumePanel")) {
                AppSettings.setSystemVolumePanel(context,
                        v34.optBoolean("systemVolumePanel"));
            }
            if (v34.has("volumeBoost")) {
                AppSettings.setVolumeBoost(context,
                        v34.optBoolean("volumeBoost"));
            }
            if (v34.has("prefAudioLang")) {
                AppSettings.setPrefAudioLang(context,
                        v34.optString("prefAudioLang", ""));
            }
            if (v34.has("prefSubLang")) {
                AppSettings.setPrefSubLang(context,
                        v34.optString("prefSubLang", ""));
            }
            if (v34.has("subEncoding")) {
                String enc = v34.optString("subEncoding", "auto");
                for (String k : AppSettings.SUB_ENCODING_KEYS) {
                    if (k.equals(enc)) {
                        AppSettings.setSubEncoding(context, enc);
                    }
                }
            }
            if (v34.has("subBold")) {
                AppSettings.setSubBold(context, v34.optBoolean("subBold"));
            }
            if (v34.has("subBgOn")) {
                AppSettings.setSubBgOn(context, v34.optBoolean("subBgOn"));
            }
            if (v34.has("embeddedStyles")) {
                AppSettings.setEmbeddedStyles(context,
                        v34.optBoolean("embeddedStyles"));
            }
            if (v34.has("hwDecode")) {
                AppSettings.setHwDecode(context, v34.optInt("hwDecode", 0));
            }
            if (v34.has("minimalUi")) {
                AppSettings.setMinimalUi(context,
                        v34.optBoolean("minimalUi"));
            }
            if (v34.has("excludedFolders")) {
                JSONArray arr = v34.optJSONArray("excludedFolders");
                if (arr != null) {
                    java.util.Set<String> set = new java.util.HashSet<>();
                    for (int i = 0; i < arr.length(); i++) {
                        String f = arr.optString(i, "");
                        if (!f.isEmpty()) set.add(f);
                    }
                    AppSettings.setExcludedFolders(context, set);
                }
            }
        }
    }

    private static int clampIndex(int v, int count) {
        return Math.max(0, Math.min(count - 1, v));
    }
}
