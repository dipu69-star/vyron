package io.github.dipu69_star.vyron;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Settings as category pages (3.4), replacing the old single
 * scrolling list. The Settings tab shows an index; tapping a
 * category swaps in a full page (back arrow + title, built here)
 * with plain, flat rows — the mpvEx-style layout the user asked
 * for, kept deliberately simple.
 *
 * Every row writes a real AppSettings value that is read at the
 * place the behaviour happens; rows that cannot be honoured by
 * VYRON's two engines are not shown at all (there is deliberately
 * no "Tunneled playback" row, and no "Delete thumbnail cache" row
 * because VYRON keeps no on-disk thumbnail cache — its generated
 * frames live in an in-memory LruCache, see Thumbs).
 *
 * This class owns only the UI; everything needing an Activity
 * (recreate, document pickers, the PIN dialogs, the database) goes
 * through {@link Host}, implemented by MainActivity.
 */
public class SettingsPages {

    /** Services the host activity provides to the settings UI. */
    public interface Host {
        /** Theme/accent/season tint changed: rebuild the activity. */
        void onThemeOrLookChanged();
        /** Seasonal mode changed: re-apply the particle overlay now. */
        void onSeasonChanged();
        /** Folder exclusions changed: rescan the library. */
        void onLibrarySettingsChanged();
        /** Badge/history display prefs changed: rebind the lists. */
        void onLibraryMarksChanged();
        /** Tab visibility changed: rebuild the bottom nav. */
        void onTabsVisibilityChanged();
        void startExport();
        void startImport();
        void showAppLock();
        void checkForUpdates();
        void openWifiShare();
        void confirmClearHistory();
        void pickSubtitleFont();
        String appVersionName();
    }

    public static final int CAT_APPEARANCE = 0;
    public static final int CAT_LIBRARY = 1;
    public static final int CAT_PLAYER = 2;
    public static final int CAT_GESTURES = 3;
    public static final int CAT_AUDIO = 4;
    public static final int CAT_SUBTITLE = 5;
    public static final int CAT_GENERAL = 6;
    public static final int CAT_ABOUT = 7;

    private static final String[] CAT_TITLES = {
            "Appearance", "Media library", "Player", "Gestures",
            "Audio", "Subtitle", "General", "About"};
    private static final int[] CAT_ICONS = {
            R.drawable.ic_s_theme, R.drawable.ic_folder,
            R.drawable.ic_tab_controls, R.drawable.ic_tab_gestures,
            R.drawable.ic_audio_track, R.drawable.ic_subtitle,
            R.drawable.ic_nav_settings, R.drawable.ic_s_about};

    private final Activity activity;
    private final Host host;
    private final LinearLayout indexView;
    private final View pageView;
    private final TextView pageTitle;
    private final LinearLayout pageBody;
    private final LayoutInflater inflater;

    private int currentPage = -1;

    public SettingsPages(Activity activity, Host host,
                         LinearLayout indexView, View pageView,
                         TextView pageTitle, LinearLayout pageBody) {
        this.activity = activity;
        this.host = host;
        this.indexView = indexView;
        this.pageView = pageView;
        this.pageTitle = pageTitle;
        this.pageBody = pageBody;
        this.inflater = LayoutInflater.from(activity);
    }

    // ------------------------------------------------------------------
    // Navigation
    // ------------------------------------------------------------------

    public boolean isPageOpen() {
        return currentPage >= 0;
    }

    public void open(int category) {
        currentPage = category;
        indexView.setVisibility(View.GONE);
        pageView.setVisibility(View.VISIBLE);
        pageTitle.setText(CAT_TITLES[category]);
        buildPage();
    }

    public void closeToIndex() {
        currentPage = -1;
        pageView.setVisibility(View.GONE);
        indexView.setVisibility(View.VISIBLE);
        buildIndex();
    }

    /** Rebuilds whatever is on screen (after a value changed). */
    public void refresh() {
        if (currentPage >= 0) {
            buildPage();
        } else {
            buildIndex();
        }
    }

    // ------------------------------------------------------------------
    // Index
    // ------------------------------------------------------------------

    public void buildIndex() {
        indexView.removeAllViews();
        LinearLayout card = card();
        indexView.addView(card);
        for (int i = 0; i < CAT_TITLES.length; i++) {
            final int cat = i;
            if (i > 0) card.addView(divider());
            View row = row(CAT_ICONS[i], CAT_TITLES[i],
                    indexSummary(i), null, null, true,
                    () -> open(cat));
            card.addView(row);
        }
    }

    private String indexSummary(int cat) {
        switch (cat) {
            case CAT_APPEARANCE: {
                String theme = AppSettings.THEME_LABELS[indexOf(
                        AppSettings.THEME_KEYS,
                        AppSettings.themeMode(activity))];
                String season = AppSettings.seasonEffective(activity);
                if (!AppSettings.SEASON_OFF.equals(season)) {
                    return theme + " · " + AppSettings.seasonName(season)
                            + " season tint";
                }
                return theme + " · " + AppSettings.accentLabel(activity)
                        + " accent";
            }
            case CAT_LIBRARY: {
                int hidden = AppSettings.excludedFolders(activity).size();
                return hidden == 0 ? "All folders shown"
                        : hidden + (hidden == 1 ? " folder" : " folders")
                                + " hidden";
            }
            case CAT_PLAYER:
                return "Speed " + formatSpeed(
                        AppSettings.defaultSpeed(activity)) + "× · "
                        + (AppSettings.resumeEnabled(activity)
                                ? "Resume on" : "Resume off");
            case CAT_GESTURES:
                return "Seek increment "
                        + AppSettings.seekSeconds(activity) + "s";
            case CAT_AUDIO:
                return "Preferred: " + AppSettings.langLabel(
                        AppSettings.prefAudioLang(activity));
            case CAT_SUBTITLE:
                return "Preferred: " + AppSettings.langLabel(
                        AppSettings.prefSubLang(activity)) + " · Size "
                        + AppSettings.SUB_SIZE_LABELS[
                                AppSettings.subSize(activity)];
            case CAT_GENERAL:
                return "Backup, app lock, updates";
            case CAT_ABOUT:
            default:
                return "Version " + host.appVersionName();
        }
    }

    // ------------------------------------------------------------------
    // Page dispatch
    // ------------------------------------------------------------------

    private void buildPage() {
        pageBody.removeAllViews();
        switch (currentPage) {
            case CAT_APPEARANCE: buildAppearance(); break;
            case CAT_LIBRARY: buildLibrary(); break;
            case CAT_PLAYER: buildPlayer(); break;
            case CAT_GESTURES: buildGestures(); break;
            case CAT_AUDIO: buildAudio(); break;
            case CAT_SUBTITLE: buildSubtitle(); break;
            case CAT_GENERAL: buildGeneral(); break;
            case CAT_ABOUT: buildAbout(); break;
            default: break;
        }
    }

    // ------------------------------------------------------------------
    // Appearance
    // ------------------------------------------------------------------

    private void buildAppearance() {
        LinearLayout card = card();
        pageBody.addView(card);

        card.addView(row(R.drawable.ic_s_theme, "Theme",
                "Library and settings screens; the player stays dark",
                AppSettings.THEME_LABELS[indexOf(AppSettings.THEME_KEYS,
                        AppSettings.themeMode(activity))], null, false,
                () -> choiceDialog("Theme", AppSettings.THEME_LABELS,
                        indexOf(AppSettings.THEME_KEYS,
                                AppSettings.themeMode(activity)),
                        which -> {
                            AppSettings.setThemeMode(activity,
                                    AppSettings.THEME_KEYS[which]);
                            host.onThemeOrLookChanged();
                        })));
        card.addView(divider());
        card.addView(switchRow(R.drawable.ic_tab_aesthetics,
                "High contrast dark theme",
                "Pure black backgrounds in the dark theme",
                AppSettings.highContrastDark(activity), on -> {
                    AppSettings.setHighContrastDark(activity, on);
                    host.onThemeOrLookChanged();
                }));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            card.addView(divider());
            card.addView(switchRow(R.drawable.ic_s_accent,
                    "Dynamic color theme",
                    "Accent colour from your wallpaper",
                    AppSettings.dynamicColor(activity), on -> {
                        AppSettings.setDynamicColor(activity, on);
                        host.onThemeOrLookChanged();
                    }));
        }

        pageBody.addView(header("Accent"));
        LinearLayout accentCard = card();
        pageBody.addView(accentCard);
        String accentSummary = "Colour used across the app";
        if (AppSettings.dynamicColor(activity)
                && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            accentSummary = "Dynamic color is on — it wins over this";
        } else if (!AppSettings.SEASON_OFF.equals(
                AppSettings.seasonEffective(activity))) {
            accentSummary = "A seasonal tint is active — it wins over this";
        }
        accentCard.addView(row(R.drawable.ic_s_accent, "Accent colour",
                accentSummary,
                AppSettings.accentLabel(activity), null, false,
                () -> choiceDialog("Accent colour",
                        AppSettings.ACCENT_LABELS,
                        indexOf(AppSettings.ACCENT_KEYS,
                                AppSettings.accent(activity)),
                        which -> {
                            AppSettings.setAccent(activity,
                                    AppSettings.ACCENT_KEYS[which]);
                            host.onThemeOrLookChanged();
                        })));
        accentCard.addView(divider());
        String seasonChoice = AppSettings.seasonChoice(activity);
        String seasonSummary;
        if (AppSettings.SEASON_AUTO.equals(seasonChoice)) {
            String eff = AppSettings.seasonEffective(activity);
            seasonSummary = "Now: " + AppSettings.seasonName(eff) + " — "
                    + AppSettings.seasonEffectLabel(eff);
        } else if (AppSettings.SEASON_OFF.equals(seasonChoice)) {
            seasonSummary = "No seasonal effect";
        } else {
            seasonSummary = AppSettings.seasonEffectLabel(seasonChoice);
        }
        accentCard.addView(row(R.drawable.ic_s_season, "Seasonal mode",
                seasonSummary,
                AppSettings.SEASON_LABELS[indexOf(AppSettings.SEASON_KEYS,
                        seasonChoice)], null, false,
                () -> choiceDialog("Seasonal mode",
                        AppSettings.SEASON_LABELS,
                        indexOf(AppSettings.SEASON_KEYS,
                                AppSettings.seasonChoice(activity)),
                        which -> {
                            AppSettings.setSeasonChoice(activity,
                                    AppSettings.SEASON_KEYS[which]);
                            host.onSeasonChanged();
                            // The seasonal tint is a theme overlay:
                            // recreate so it lands app-wide.
                            host.onThemeOrLookChanged();
                        })));

        pageBody.addView(header("Interface"));
        LinearLayout uiCard = card();
        pageBody.addView(uiCard);
        uiCard.addView(row(R.drawable.ic_tab_aesthetics, "Glass intensity",
                "Strength of the glass look in the player and sheets",
                AppSettings.GLASS_LABELS[
                        AppSettings.glassIntensity(activity)], null, false,
                () -> choiceDialog("Glass intensity",
                        AppSettings.GLASS_LABELS,
                        AppSettings.glassIntensity(activity),
                        which -> {
                            AppSettings.setGlassIntensity(activity, which);
                            refresh();
                        })));
        uiCard.addView(divider());
        uiCard.addView(row(R.drawable.ic_s_tabs, "Home tabs",
                tabsSummary(), null, null, false, this::showTabsDialog));
    }

    private String tabsSummary() {
        List<String> shown = new ArrayList<>();
        if (AppSettings.showFoldersTab(activity)) shown.add("Folders");
        if (AppSettings.showPlaylistsTab(activity)) shown.add("Playlists");
        if (AppSettings.showNetworkTab(activity)) shown.add("Network");
        if (AppSettings.showMusicTab(activity)) shown.add("Music");
        if (shown.size() == 4) return "All tabs shown";
        if (shown.isEmpty()) return "Only Home and Settings";
        StringBuilder sb = new StringBuilder("Shown: ");
        for (int i = 0; i < shown.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(shown.get(i));
        }
        return sb.toString();
    }

    private void showTabsDialog() {
        final boolean[] checked = {
                AppSettings.showFoldersTab(activity),
                AppSettings.showPlaylistsTab(activity),
                AppSettings.showNetworkTab(activity),
                AppSettings.showMusicTab(activity)};
        new AlertDialog.Builder(activity)
                .setTitle("Home tabs")
                .setMultiChoiceItems(
                        new String[]{"Folders", "Playlists", "Network", "Music"},
                        checked,
                        (dialog, which, isChecked) ->
                                checked[which] = isChecked)
                .setPositiveButton("Done", (dialog, which) -> {
                    AppSettings.setShowFoldersTab(activity, checked[0]);
                    AppSettings.setShowPlaylistsTab(activity, checked[1]);
                    AppSettings.setShowNetworkTab(activity, checked[2]);
                    AppSettings.setShowMusicTab(activity, checked[3]);
                    host.onTabsVisibilityChanged();
                    refresh();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ------------------------------------------------------------------
    // Media library
    // ------------------------------------------------------------------

    private void buildLibrary() {
        LinearLayout card = card();
        pageBody.addView(card);
        card.addView(switchRow(R.drawable.ic_s_resume,
                "Mark last played media",
                "Shows a LAST PLAYED badge on the video you played most recently",
                AppSettings.markLastPlayed(activity), on -> {
                    AppSettings.setMarkLastPlayed(activity, on);
                    host.onLibraryMarksChanged();
                    refresh();
                }));
        card.addView(divider());
        int days = AppSettings.newDays(activity);
        card.addView(row(R.drawable.ic_videocam, "Mark newly added as new",
                "Videos added within this many days get a NEW badge",
                days == 0 ? "Off" : days + (days == 1 ? " day" : " days"),
                null, false,
                () -> sliderDialog("Mark newly added as new",
                        0, 30, 1, AppSettings.newDays(activity),
                        v -> v == 0 ? "Off"
                                : v + (v == 1 ? " day" : " days"),
                        v -> {
                            AppSettings.setNewDays(activity, v);
                            host.onLibraryMarksChanged();
                            refresh();
                        })));
        card.addView(divider());
        int hidden = AppSettings.excludedFolders(activity).size();
        card.addView(row(R.drawable.ic_folder, "Manage folders",
                "Choose which folders appear in the library",
                hidden == 0 ? "All shown" : hidden + " hidden",
                null, false, this::showManageFolders));

        pageBody.addView(header("History"));
        LinearLayout hist = card();
        pageBody.addView(hist);
        hist.addView(switchRow(R.drawable.ic_tab_interaction,
                "Watch history",
                "Records plays for Continue Watching and Most Played",
                AppSettings.watchHistory(activity), on -> {
                    AppSettings.setWatchHistory(activity, on);
                    host.onLibraryMarksChanged();
                    refresh();
                }));
        hist.addView(divider());
        hist.addView(switchRow(R.drawable.ic_nav_network,
                "Network watch history",
                "Keeps a history of streamed URLs in the Network tab",
                AppSettings.netWatchHistory(activity), on -> {
                    AppSettings.setNetWatchHistory(activity, on);
                    refresh();
                }));

        pageBody.addView(header("Thumbnails"));
        LinearLayout thumbs = card();
        pageBody.addView(thumbs);
        thumbs.addView(row(R.drawable.ic_tab_aesthetics,
                "Thumbnail generation",
                "Frame VYRON grabs itself when a video has no thumbnail",
                AppSettings.THUMB_LABELS[
                        AppSettings.thumbPosition(activity)], null, false,
                () -> choiceDialog("Thumbnail generation",
                        AppSettings.THUMB_LABELS,
                        AppSettings.thumbPosition(activity),
                        which -> {
                            AppSettings.setThumbPosition(activity, which);
                            refresh();
                        })));
    }

    /**
     * Folder picker: every folder MediaStore knows (including the
     * excluded ones, which by definition are not in the library),
     * checked = shown in the library. Runs the query off-thread.
     */
    private void showManageFolders() {
        Toast.makeText(activity, "Loading folders…",
                Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            final Map<String, Integer> counts = new HashMap<>();
            try (Cursor c = activity.getContentResolver().query(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    new String[]{MediaStore.Video.Media.DATA},
                    null, null, null)) {
                if (c != null) {
                    int col = c.getColumnIndex(MediaStore.Video.Media.DATA);
                    while (c.moveToNext()) {
                        if (col < 0 || c.isNull(col)) continue;
                        String parent = new File(c.getString(col)).getParent();
                        if (parent == null) continue;
                        Integer n = counts.get(parent);
                        counts.put(parent, n == null ? 1 : n + 1);
                    }
                }
            } catch (Exception ignored) {
            }
            activity.runOnUiThread(() -> {
                if (activity.isFinishing()) return;
                showFolderDialog(counts);
            });
        }, "vyron-folders").start();
    }

    private void showFolderDialog(Map<String, Integer> counts) {
        final List<String> paths = new ArrayList<>(counts.keySet());
        paths.sort((a, b) -> a.compareToIgnoreCase(b));
        if (paths.isEmpty()) {
            Toast.makeText(activity, "No video folders found",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        final Set<String> excludedBefore =
                AppSettings.excludedFolders(activity);
        String[] labels = new String[paths.size()];
        final boolean[] shown = new boolean[paths.size()];
        for (int i = 0; i < paths.size(); i++) {
            String p = paths.get(i);
            String name = new File(p).getName();
            labels[i] = (name == null || name.isEmpty() ? p : name)
                    + "  (" + counts.get(p) + ")";
            shown[i] = !excludedBefore.contains(p);
        }
        new AlertDialog.Builder(activity)
                .setTitle("Folders shown in the library")
                .setMultiChoiceItems(labels, shown,
                        (dialog, which, isChecked) ->
                                shown[which] = isChecked)
                .setPositiveButton("Done", (dialog, which) -> {
                    Set<String> excluded = new HashSet<>();
                    // Keep exclusions for folders not in this list
                    // (e.g. emptied since), drop the rest as chosen.
                    for (String p : excludedBefore) {
                        if (!paths.contains(p)) excluded.add(p);
                    }
                    for (int i = 0; i < paths.size(); i++) {
                        if (!shown[i]) excluded.add(paths.get(i));
                    }
                    AppSettings.setExcludedFolders(activity, excluded);
                    host.onLibrarySettingsChanged();
                    refresh();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ------------------------------------------------------------------
    // Player
    // ------------------------------------------------------------------

    private void buildPlayer() {
        LinearLayout card = card();
        pageBody.addView(card);
        card.addView(row(R.drawable.ic_sleep, "Controller timeout",
                "How long the player controls stay on screen",
                AppSettings.controllerTimeoutSec(activity) + " sec",
                null, false,
                () -> sliderDialog("Controller timeout",
                        1, 10, 1, AppSettings.controllerTimeoutSec(activity),
                        v -> v + " sec",
                        v -> {
                            AppSettings.setControllerTimeoutSec(activity, v);
                            refresh();
                        })));
        card.addView(divider());
        card.addView(row(R.drawable.ic_s_resume, "Resume",
                "Where a video you have watched before starts",
                AppSettings.resumeEnabled(activity)
                        ? "Resume always" : "Never resume", null, false,
                () -> choiceDialog("Resume",
                        new String[]{"Resume always", "Never resume"},
                        AppSettings.resumeEnabled(activity) ? 0 : 1,
                        which -> {
                            AppSettings.setResumeEnabled(activity, which == 0);
                            refresh();
                        })));
        card.addView(divider());
        card.addView(row(R.drawable.ic_s_speed, "Default playback speed",
                "Starting speed for videos without their own saved speed",
                formatSpeed(AppSettings.defaultSpeed(activity)) + "×",
                null, false,
                () -> sliderDialog("Default playback speed",
                        50, 200, 25,
                        Math.round(AppSettings.defaultSpeed(activity) * 100),
                        v -> formatSpeed(v / 100f) + "×",
                        v -> {
                            AppSettings.setDefaultSpeed(activity, v / 100f);
                            refresh();
                        })));
        card.addView(divider());
        card.addView(switchRow(R.drawable.ic_s_autoplay, "Autoplay next",
                "Play the next video in the queue automatically",
                AppSettings.autoPlayNext(activity), on -> {
                    AppSettings.setAutoPlayNext(activity, on);
                    refresh();
                }));
        card.addView(divider());
        card.addView(switchRow(R.drawable.ic_tab_controls,
                "Remember selections",
                "Audio track, subtitle and aspect remembered per video",
                AppSettings.rememberSelections(activity), on -> {
                    AppSettings.setRememberSelections(activity, on);
                    refresh();
                }));

        pageBody.addView(header("Screen"));
        LinearLayout screen = card();
        pageBody.addView(screen);
        screen.addView(row(R.drawable.ic_rotate, "Screen orientation",
                "How the player starts; the rotate button can override it",
                AppSettings.ORIENTATION_LABELS[
                        AppSettings.screenOrientation(activity)],
                null, false,
                () -> choiceDialog("Screen orientation",
                        AppSettings.ORIENTATION_LABELS,
                        AppSettings.screenOrientation(activity),
                        which -> {
                            AppSettings.setScreenOrientation(activity, which);
                            refresh();
                        })));
        screen.addView(divider());
        screen.addView(switchRow(R.drawable.ic_pip,
                "Picture-in-Picture",
                "Shrink to a floating window when you press Home",
                AppSettings.playerBool(activity, AppSettings.PS_AUTO_PIP),
                on -> {
                    AppSettings.setPlayerBool(activity,
                            AppSettings.PS_AUTO_PIP, on);
                    refresh();
                }));
        screen.addView(divider());
        screen.addView(switchRow(R.drawable.ic_s_bgplay, "Background play",
                "Keep the audio playing when you leave the player",
                AppSettings.backgroundPlay(activity), on -> {
                    AppSettings.setBackgroundPlay(activity, on);
                    refresh();
                }));
        screen.addView(divider());
        screen.addView(switchRow(R.drawable.ic_brightness,
                "Remember brightness level",
                "Restore your brightness the next time you open a video",
                AppSettings.rememberBrightness(activity), on -> {
                    AppSettings.setRememberBrightness(activity, on);
                    refresh();
                }));
        screen.addView(divider());
        screen.addView(switchRow(R.drawable.ic_tab_aesthetics,
                "Minimal player UI",
                "Hides the player's top icons and bottom row",
                AppSettings.minimalUi(activity), on -> {
                    AppSettings.setMinimalUi(activity, on);
                    refresh();
                }));
        screen.addView(divider());
        screen.addView(row(R.drawable.ic_tab_controls, "Hardware decoding",
                "Used by the VLC engine; the framework engine always uses hardware",
                AppSettings.HW_LABELS[
                        AppSettings.hwDecode(activity)], null, false,
                () -> choiceDialog("Hardware decoding",
                        AppSettings.HW_LABELS,
                        AppSettings.hwDecode(activity),
                        which -> {
                            AppSettings.setHwDecode(activity, which);
                            refresh();
                        })));
    }

    // ------------------------------------------------------------------
    // Gestures
    // ------------------------------------------------------------------

    private void buildGestures() {
        LinearLayout card = card();
        pageBody.addView(card);
        card.addView(switchRow(R.drawable.ic_s_seek, "Seek gesture",
                "Swipe sideways on the video to seek",
                AppSettings.playerBool(activity, AppSettings.PS_GEST_SEEK),
                on -> {
                    AppSettings.setPlayerBool(activity,
                            AppSettings.PS_GEST_SEEK, on);
                    refresh();
                }));
        card.addView(divider());
        card.addView(row(R.drawable.ic_s_seek, "Seek sensitivity",
                "How far a swipe seeks (0.50 = the classic feel)",
                String.format(Locale.US, "%.2f",
                        AppSettings.seekSens(activity)), null, false,
                () -> sliderDialog("Seek sensitivity",
                        25, 150, 25,
                        Math.round(AppSettings.seekSens(activity) * 100),
                        v -> String.format(Locale.US, "%.2f", v / 100f),
                        v -> {
                            AppSettings.setSeekSens(activity, v / 100f);
                            refresh();
                        })));
        card.addView(divider());
        card.addView(switchRow(R.drawable.ic_brightness,
                "Brightness gesture",
                "Swipe up or down on the left side",
                AppSettings.playerBool(activity,
                        AppSettings.PS_GEST_BRIGHTNESS),
                on -> {
                    AppSettings.setPlayerBool(activity,
                            AppSettings.PS_GEST_BRIGHTNESS, on);
                    refresh();
                }));
        card.addView(divider());
        card.addView(row(R.drawable.ic_brightness, "Brightness sensitivity",
                "How fast brightness changes while swiping",
                String.format(Locale.US, "%.2f",
                        AppSettings.brightnessSens(activity)), null, false,
                () -> sliderDialog("Brightness sensitivity",
                        25, 150, 25,
                        Math.round(AppSettings.brightnessSens(activity) * 100),
                        v -> String.format(Locale.US, "%.2f", v / 100f),
                        v -> {
                            AppSettings.setBrightnessSens(activity, v / 100f);
                            refresh();
                        })));
        card.addView(divider());
        card.addView(switchRow(R.drawable.ic_volume, "Volume gesture",
                "Swipe up or down on the right side",
                AppSettings.playerBool(activity, AppSettings.PS_GEST_VOLUME),
                on -> {
                    AppSettings.setPlayerBool(activity,
                            AppSettings.PS_GEST_VOLUME, on);
                    refresh();
                }));
        card.addView(divider());
        card.addView(row(R.drawable.ic_volume, "Volume sensitivity",
                "How fast volume changes while swiping",
                String.format(Locale.US, "%.2f",
                        AppSettings.volumeSens(activity)), null, false,
                () -> sliderDialog("Volume sensitivity",
                        25, 150, 25,
                        Math.round(AppSettings.volumeSens(activity) * 100),
                        v -> String.format(Locale.US, "%.2f", v / 100f),
                        v -> {
                            AppSettings.setVolumeSens(activity, v / 100f);
                            refresh();
                        })));

        pageBody.addView(header("More gestures"));
        LinearLayout more = card();
        pageBody.addView(more);
        more.addView(switchRow(R.drawable.ic_zoom, "Zoom gesture",
                "Pinch to zoom into the video",
                AppSettings.playerBool(activity, AppSettings.PS_GEST_PINCH),
                on -> {
                    AppSettings.setPlayerBool(activity,
                            AppSettings.PS_GEST_PINCH, on);
                    refresh();
                }));
        more.addView(divider());
        more.addView(switchRow(R.drawable.ic_tab_gestures, "Pan gesture",
                "Drag to move around while zoomed in",
                AppSettings.gestPan(activity), on -> {
                    AppSettings.setGestPan(activity, on);
                    refresh();
                }));
        more.addView(divider());
        more.addView(row(R.drawable.ic_tab_interaction,
                "Double-tap gesture",
                "What double-tapping the video does",
                AppSettings.DT_LABELS[AppSettings.doubleTapAction(activity)],
                null, false,
                () -> choiceDialog("Double-tap gesture",
                        AppSettings.DT_LABELS,
                        AppSettings.doubleTapAction(activity),
                        which -> {
                            AppSettings.setDoubleTapAction(activity, which);
                            refresh();
                        })));
        more.addView(divider());
        more.addView(switchRow(R.drawable.ic_tab_gestures,
                "Long-press gesture",
                "Hold the video to play at 2× while holding",
                AppSettings.gestLongPress(activity), on -> {
                    AppSettings.setGestLongPress(activity, on);
                    refresh();
                }));
        more.addView(divider());
        more.addView(row(R.drawable.ic_s_seek, "Seek increment",
                "Step used by double-tap seek",
                AppSettings.seekSeconds(activity) + " sec", null, false,
                () -> sliderDialog("Seek increment",
                        5, 60, 5, AppSettings.seekSeconds(activity),
                        v -> v + " sec",
                        v -> {
                            AppSettings.setSeekSeconds(activity, v);
                            refresh();
                        })));
    }

    // ------------------------------------------------------------------
    // Audio
    // ------------------------------------------------------------------

    private void buildAudio() {
        LinearLayout card = card();
        pageBody.addView(card);
        card.addView(row(R.drawable.ic_audio_track,
                "Preferred audio language",
                "Picks the matching audio track when a video starts",
                AppSettings.langLabel(AppSettings.prefAudioLang(activity)),
                null, false,
                () -> choiceDialog("Preferred audio language",
                        AppSettings.LANG_LABELS,
                        indexOf(AppSettings.LANG_CODES,
                                AppSettings.prefAudioLang(activity)),
                        which -> {
                            AppSettings.setPrefAudioLang(activity,
                                    AppSettings.LANG_CODES[which]);
                            refresh();
                        })));

        pageBody.addView(header("Playback"));
        LinearLayout play = card();
        pageBody.addView(play);
        play.addView(switchRow(R.drawable.ic_volume, "Require audio focus",
                "Pause or duck when another app plays audio",
                AppSettings.requireAudioFocus(activity), on -> {
                    AppSettings.setRequireAudioFocus(activity, on);
                    refresh();
                }));
        play.addView(divider());
        play.addView(switchRow(R.drawable.ic_background_play,
                "Pause on disconnect",
                "Pause when headphones are unplugged or Bluetooth drops",
                AppSettings.pauseOnDisconnect(activity), on -> {
                    AppSettings.setPauseOnDisconnect(activity, on);
                    refresh();
                }));
        play.addView(divider());
        play.addView(switchRow(R.drawable.ic_volume, "System volume panel",
                "Also show Android's volume bar during the volume gesture",
                AppSettings.systemVolumePanel(activity), on -> {
                    AppSettings.setSystemVolumePanel(activity, on);
                    refresh();
                }));
        play.addView(divider());
        play.addView(switchRow(R.drawable.ic_volume, "Volume boost",
                "Let the volume gesture go past 100%, up to 200%",
                AppSettings.volumeBoost(activity), on -> {
                    AppSettings.setVolumeBoost(activity, on);
                    refresh();
                }));
    }

    // ------------------------------------------------------------------
    // Subtitle
    // ------------------------------------------------------------------

    private void buildSubtitle() {
        LinearLayout card = card();
        pageBody.addView(card);
        card.addView(row(R.drawable.ic_subtitle,
                "Preferred subtitle language",
                "Picks the matching subtitle track when a video starts",
                AppSettings.langLabel(AppSettings.prefSubLang(activity)),
                null, false,
                () -> choiceDialog("Preferred subtitle language",
                        AppSettings.LANG_LABELS,
                        indexOf(AppSettings.LANG_CODES,
                                AppSettings.prefSubLang(activity)),
                        which -> {
                            AppSettings.setPrefSubLang(activity,
                                    AppSettings.LANG_CODES[which]);
                            refresh();
                        })));
        card.addView(divider());
        card.addView(row(R.drawable.ic_info, "Subtitle text encoding",
                "For subtitle files VYRON reads itself; the VLC engine "
                        + "detects encoding on its own",
                AppSettings.SUB_ENCODING_LABELS[indexOf(
                        AppSettings.SUB_ENCODING_KEYS,
                        AppSettings.subEncoding(activity))], null, false,
                () -> choiceDialog("Subtitle text encoding",
                        AppSettings.SUB_ENCODING_LABELS,
                        indexOf(AppSettings.SUB_ENCODING_KEYS,
                                AppSettings.subEncoding(activity)),
                        which -> {
                            AppSettings.setSubEncoding(activity,
                                    AppSettings.SUB_ENCODING_KEYS[which]);
                            refresh();
                        })));
        card.addView(divider());
        card.addView(row(R.drawable.ic_subtitle, "System caption style",
                "Opens Android's captioning preferences",
                null, null, false,
                () -> {
                    try {
                        activity.startActivity(new Intent(
                                Settings.ACTION_CAPTIONING_SETTINGS));
                    } catch (Exception e) {
                        Toast.makeText(activity,
                                "Captioning settings are not available "
                                        + "on this device",
                                Toast.LENGTH_SHORT).show();
                    }
                }));

        pageBody.addView(header("Appearance"));
        LinearLayout look = card();
        pageBody.addView(look);
        String fontName = AppSettings.subFontName(activity);
        look.addView(row(R.drawable.ic_subtitle, "Subtitle font",
                "Typeface for the subtitle line",
                fontName == null ? "Default" : fontName, null, false,
                this::showFontDialog));
        look.addView(divider());
        look.addView(switchRow(R.drawable.ic_subtitle, "Bold subtitle text",
                "Bold subtitles; styled ASS files keep their own look "
                        + "in VLC mode",
                AppSettings.subBold(activity), on -> {
                    AppSettings.setSubBold(activity, on);
                    refresh();
                }));
        look.addView(divider());
        look.addView(row(R.drawable.ic_subtitle, "Subtitle text size",
                "Size of the subtitle line",
                AppSettings.SUB_SIZE_LABELS[
                        AppSettings.subSize(activity)], null, false,
                () -> sliderDialog("Subtitle text size",
                        0, AppSettings.SUB_SIZE_LABELS.length - 1, 1,
                        AppSettings.subSize(activity),
                        v -> AppSettings.SUB_SIZE_LABELS[v],
                        v -> {
                            AppSettings.setSubSize(activity, v);
                            refresh();
                        })));
        look.addView(divider());
        look.addView(switchRow(R.drawable.ic_subtitle, "Subtitle background",
                "A box behind the subtitle text",
                AppSettings.subBgOn(activity), on -> {
                    AppSettings.setSubBgOn(activity, on);
                    refresh();
                }));
        look.addView(divider());
        look.addView(switchRow(R.drawable.ic_subtitle, "Embedded styles",
                "Off shows styled subtitles (ASS/SRT formatting) as plain text",
                AppSettings.embeddedStyles(activity), on -> {
                    AppSettings.setEmbeddedStyles(activity, on);
                    refresh();
                }));
        look.addView(divider());
        look.addView(row(R.drawable.ic_tab_controls,
                "Reset subtitle position",
                "Puts the subtitle line back at its default height",
                null, null, false,
                () -> {
                    AppSettings.setSubOffsetPct(activity, 0);
                    Toast.makeText(activity, "Subtitle position reset",
                            Toast.LENGTH_SHORT).show();
                }));
    }

    private void showFontDialog() {
        String current = AppSettings.subFontName(activity);
        List<String> labels = new ArrayList<>();
        labels.add("Default");
        if (current != null) labels.add(current);
        labels.add("Import a font file…");
        if (current != null) labels.add("Remove imported font");
        new AlertDialog.Builder(activity)
                .setTitle("Subtitle font")
                .setItems(labels.toArray(new String[0]), (dialog, which) -> {
                    String picked = labels.get(which);
                    if ("Default".equals(picked)) {
                        AppSettings.clearSubFont(activity);
                        refresh();
                    } else if ("Import a font file…".equals(picked)) {
                        host.pickSubtitleFont();
                    } else if ("Remove imported font".equals(picked)) {
                        AppSettings.clearSubFont(activity);
                        refresh();
                    }
                    // Picking the current font's own name: no change.
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ------------------------------------------------------------------
    // General
    // ------------------------------------------------------------------

    private void buildGeneral() {
        LinearLayout card = card();
        pageBody.addView(card);
        String lockSummary;
        if (!AppSettings.hasPin(activity)) {
            lockSummary = "Off — no PIN set";
        } else if (AppSettings.lockEnabled(activity)) {
            lockSummary = "On — PIN set, locks on start";
        } else {
            lockSummary = "PIN set — lock on start is off";
        }
        card.addView(row(R.drawable.ic_lock, "App lock",
                "PIN and fingerprint lock for the app",
                lockSummary, null, false, host::showAppLock));
        card.addView(divider());
        card.addView(row(R.drawable.ic_s_share, "Share over Wi-Fi",
                "Send videos to other devices on your network",
                null, null, false, host::openWifiShare));
        card.addView(divider());
        card.addView(row(R.drawable.ic_s_update, "Check for updates",
                "Installed version " + host.appVersionName(),
                null, null, false, host::checkForUpdates));

        pageBody.addView(header("Backup"));
        LinearLayout backup = card();
        pageBody.addView(backup);
        backup.addView(row(R.drawable.ic_s_export, "Export settings",
                "Save settings, playlists, progress and servers to a file",
                null, null, false, host::startExport));
        backup.addView(divider());
        backup.addView(row(R.drawable.ic_s_import, "Import settings",
                "Restore from a backup file",
                null, null, false, host::startImport));
        backup.addView(divider());
        backup.addView(row(R.drawable.ic_s_clear, "Clear playback history",
                "Removes saved positions, play counts and Continue Watching",
                null, null, false, host::confirmClearHistory));
        backup.addView(divider());
        backup.addView(row(R.drawable.ic_rotate, "Reset settings",
                "Restore every setting on these pages to its default",
                null, null, false,
                () -> new AlertDialog.Builder(activity)
                        .setTitle("Reset all settings?")
                        .setMessage("Every setting returns to its default. "
                                + "Your videos, playlists and playback "
                                + "progress are not touched.")
                        .setPositiveButton("Reset", (d, w) -> {
                            AppSettings.resetAllSettings(activity);
                            Toast.makeText(activity, "Settings reset",
                                    Toast.LENGTH_SHORT).show();
                            host.onThemeOrLookChanged();
                        })
                        .setNegativeButton("Cancel", null)
                        .show()));
    }

    // ------------------------------------------------------------------
    // About
    // ------------------------------------------------------------------

    private void buildAbout() {
        LinearLayout card = card();
        pageBody.addView(card);
        card.addView(infoRow(R.drawable.ic_s_about, "App", "VYRON"));
        card.addView(divider());
        card.addView(infoRow(R.drawable.ic_info, "Version",
                host.appVersionName()));
        card.addView(divider());
        card.addView(infoRow(R.drawable.ic_info, "Package",
                "io.github.dipu69_star.vyron"));
        card.addView(divider());
        card.addView(infoRow(R.drawable.ic_tab_controls, "Playback engines",
                "Android MediaPlayer · LibVLC 3.6.4 (VLC)"));
        card.addView(divider());
        card.addView(row(R.drawable.ic_nav_network, "Source code",
                "github.com/dipu69-star/vyron",
                null, null, false,
                () -> {
                    try {
                        activity.startActivity(new Intent(Intent.ACTION_VIEW,
                                Uri.parse("https://github.com/dipu69-star/vyron")));
                    } catch (Exception e) {
                        Toast.makeText(activity, "No browser available",
                                Toast.LENGTH_SHORT).show();
                    }
                }));
    }

    // ------------------------------------------------------------------
    // Row/card builders (visuals mirror the SettingsRow styles)
    // ------------------------------------------------------------------

    private interface BoolChange {
        void onChange(boolean on);
    }

    private interface IntPick {
        void onPick(int value);
    }

    private interface IntFormat {
        String format(int value);
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(activity);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(16), dp(6), dp(16), dp(6));
        card.setLayoutParams(lp);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.glass_card);
        card.setPadding(0, dp(6), 0, dp(6));
        return card;
    }

    private TextView header(String text) {
        TextView h = new TextView(activity);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(28), dp(24), dp(16), dp(2));
        h.setLayoutParams(lp);
        h.setText(text);
        h.setTextSize(13);
        h.setTextColor(themeColor(R.attr.vyronTextSecondary));
        h.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        h.setLetterSpacing(0.08f);
        return h;
    }

    private View divider() {
        View d = new View(activity);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
        lp.setMargins(dp(70), 0, dp(16), 0);
        d.setLayoutParams(lp);
        d.setBackgroundColor(themeColor(R.attr.vyronDivider));
        return d;
    }

    /**
     * One settings row: icon tile + title/summary + optional value
     * text on the right (+ optional chevron for the index).
     */
    private View row(int icon, String title, String summary,
                     String value, View right, boolean chevron,
                     Runnable click) {
        LinearLayout r = (LinearLayout) inflater.inflate(
                R.layout.view_settings_row, pageBody, false);
        ImageView iv = r.findViewById(R.id.srow_icon);
        iv.setImageResource(icon);
        TextView t = r.findViewById(R.id.srow_title);
        t.setText(title);
        TextView s = r.findViewById(R.id.srow_summary);
        if (summary == null || summary.isEmpty()) {
            s.setVisibility(View.GONE);
        } else {
            s.setText(summary);
        }
        TextView v = r.findViewById(R.id.srow_value);
        if (value == null) {
            v.setVisibility(View.GONE);
        } else {
            v.setText(value);
        }
        if (right != null) {
            FrameLayout holder = r.findViewById(R.id.srow_right);
            holder.addView(right);
        }
        TextView ch = r.findViewById(R.id.srow_chevron);
        ch.setVisibility(chevron ? View.VISIBLE : View.GONE);
        if (click != null) {
            r.setOnClickListener(x -> click.run());
        }
        return r;
    }

    /** A row whose right side is a switch; tapping the row flips it too. */
    private View switchRow(int icon, String title, String summary,
                           boolean initial, BoolChange change) {
        Switch sw = new Switch(activity);
        sw.setChecked(initial);
        sw.setOnCheckedChangeListener((b, checked) -> change.onChange(checked));
        return row(icon, title, summary, null, sw, false,
                () -> sw.setChecked(!sw.isChecked()));
    }

    /** A non-clickable information row (About page). */
    private View infoRow(int icon, String title, String value) {
        return row(icon, title, null, value, null, false, null);
    }

    // ------------------------------------------------------------------
    // Dialogs
    // ------------------------------------------------------------------

    private void choiceDialog(String title, String[] labels, int checked,
                              IntPick pick) {
        new AlertDialog.Builder(activity)
                .setTitle(title)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    dialog.dismiss();
                    pick.onPick(which);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /**
     * Slider dialog over an int range. The value applies on OK, so
     * dragging never half-applies a setting.
     */
    private void sliderDialog(String title, int min, int max, int step,
                              int initial, IntFormat format, IntPick apply) {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        box.setPadding(pad, dp(8), pad, 0);
        final TextView valueView = new TextView(activity);
        valueView.setText(format.format(initial));
        valueView.setTextSize(16);
        valueView.setTextColor(themeColor(R.attr.vyronTextPrimary));
        box.addView(valueView);
        SeekBar bar = new SeekBar(activity);
        bar.setMax((max - min) / step);
        bar.setProgress((initial - min) / step);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress,
                                          boolean fromUser) {
                valueView.setText(format.format(min + progress * step));
            }
            @Override public void onStartTrackingTouch(SeekBar sb) { }
            @Override public void onStopTrackingTouch(SeekBar sb) { }
        });
        box.addView(bar);
        new AlertDialog.Builder(activity)
                .setTitle(title)
                .setView(box)
                .setPositiveButton("OK", (dialog, which) ->
                        apply.onPick(min + bar.getProgress() * step))
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ------------------------------------------------------------------
    // Small helpers
    // ------------------------------------------------------------------

    private int dp(int v) {
        return Math.round(v * activity.getResources()
                .getDisplayMetrics().density);
    }

    private int themeColor(int attr) {
        TypedValue tv = new TypedValue();
        return activity.getTheme().resolveAttribute(attr, tv, true)
                ? tv.data : 0xFF888888;
    }

    private static int indexOf(String[] keys, String value) {
        for (int i = 0; i < keys.length; i++) {
            if (keys[i].equals(value)) return i;
        }
        return 0;
    }

    private static String formatSpeed(float s) {
        if (s == Math.floor(s)) return String.valueOf((int) s) + ".0";
        return String.valueOf(s);
    }
}
