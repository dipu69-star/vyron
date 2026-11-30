package io.github.dipu69_star.vyron;

import android.Manifest;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Intent;
import android.content.IntentSender;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.media.MediaScannerConnection;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.io.OutputStream;
import java.text.DateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * VYRON 2.0 library: one activity, five bottom-nav tabs.
 *
 *   Home      — Continue Watching / Recently Added / Most Played /
 *               Favorites / All Videos sections, with search.
 *   Folders   — videos grouped by their containing folder.
 *   Playlists — built-in Favorites + user playlists in SQLite.
 *   Network   — saved FTP/WebDAV servers (2.4, browsed in
 *               ServerBrowseActivity), plus play a direct http(s)
 *               URL, with stream history.
 *   Settings  — theme, default speed, seek duration, auto-play next,
 *               resume mode, clear history, backup export/import
 *               (2.4), about. Every row works and persists
 *               (AppSettings / VyronDb).
 *
 * A mini player bar above the bottom nav mirrors the background
 * PlaybackService (2.4) while it is active.
 */
public class MainActivity extends Activity {

    private static final int REQ_PERMISSION = 42;

    private static final int TAB_HOME = 0;
    private static final int TAB_FOLDERS = 1;
    private static final int TAB_PLAYLISTS = 2;
    private static final int TAB_NETWORK = 3;
    private static final int TAB_SETTINGS = 4;
    private static final int TAB_MUSIC = 5;

    private static final long FAVORITES_ID = -1;

    private static final String SEC_CONTINUE = "Continue Watching";
    private static final String SEC_RECENT = "Recently Added";
    private static final String SEC_MOST = "Most Played";
    private static final String SEC_FAVORITES = "Favorites";
    private static final String SEC_SHORTS = "Shorts";
    private static final String SEC_ALL = "All Videos";

    // File-operation consent / folder-picker request codes (2.1)
    private static final int REQ_FILE_CONSENT = 1001;
    private static final int REQ_TREE_COPY = 1002;
    private static final int OP_NONE = 0;
    private static final int OP_DELETE_ONE = 1;
    private static final int OP_DELETE_QUEUE = 2;
    private static final int OP_RENAME = 3;
    private static final int RES_OK = 0;
    private static final int RES_FAIL = 1;
    private static final int RES_PENDING = 2;

    private VyronDb db;

    private final List<VideoItem> allVideos = new ArrayList<>();
    private final Map<String, VideoItem> byKey = new HashMap<>();
    private Map<String, VyronDb.State> states = new HashMap<>();
    private boolean libraryLoaded = false;
    private String searchQuery = "";

    // Chrome
    private View appBar;
    private TextView appTitle;
    private AnimatorSet titleBreath;
    private EditText searchBox;
    private View bottomNav;
    private LinearLayout permissionPanel;
    private final TextView[] navLabels = new TextView[6];
    private final View[] tabViews = new View[6];
    private int currentTab = TAB_HOME;

    /** Silent update check runs once per process, not on every recreate. */
    private static boolean updateCheckRan;

    // Home
    private ListView homeList;
    private TextView homeEmpty;
    private SectionAdapter homeAdapter;
    private GridView homeGrid;
    private GridAdapter homeGridAdapter;

    // Library view options (2.1): one shared setting, two control rows
    private View viewControls;
    private TextView btnSort, btnOrder, btnView;
    private TextView btnSortF, btnOrderF, btnViewF;

    // Multi-select (2.1)
    private View selectionBar;
    private TextView selCount;
    private Button btnSelMore;
    private boolean selecting = false;
    private final Set<String> selectedKeys = new HashSet<>();

    // File operations (2.1)
    private int pendingOp = OP_NONE;
    private VideoItem pendingVideo;
    private String pendingNewName;
    private final ArrayDeque<VideoItem> deleteQueue = new ArrayDeque<>();
    private int deleteDoneCount = 0;
    private int deleteFailCount = 0;
    private VideoItem copySource;
    private ProgressDialog copyDialog;

    // Folders
    private ListView folderList;
    private FolderAdapter folderAdapter;
    private View folderBrowse;
    private View folderDetail;
    private TextView folderNameView;
    private ListView folderVideosList;
    private VideoAdapter folderVideosAdapter;
    private GridView folderGrid;
    private GridAdapter folderGridAdapter;
    private String openFolderPath = null;
    /** Open smart collection (3.1): "recent" / "large", or null when
     *  a real folder (or nothing) is open in the detail view. */
    private String openCollection = null;

    // SMB shares (3.1)
    private ListView smbList;
    private SmbAdapter smbAdapter;

    // Music tab (3.1)
    private static final int REQ_AUDIO_PERMISSION = 43;
    private final List<AudioItem> allAudio = new ArrayList<>();
    private ListView musicList;
    private MusicAdapter musicAdapter;
    private TextView musicEmpty;
    private String musicQuery = "";

    // Playlists
    private View playlistListWrap;
    private ListView playlistList;
    private PlaylistAdapter playlistAdapter;
    private View playlistDetail;
    private TextView playlistNameView;
    private ListView playlistVideosList;
    private VideoAdapter playlistVideosAdapter;
    private TextView playlistEmpty;
    private Button addVideosBtn;
    private long openPlaylistId = Long.MIN_VALUE;
    private String openPlaylistName = "";

    // Playlist picker
    private View pickerWrap;
    private ListView pickerList;
    private PickerAdapter pickerAdapter;
    private final Set<String> pickerExisting = new HashSet<>();
    private final Set<String> pickerSelected = new HashSet<>();

    // Network
    private EditText urlInput;
    private ListView urlHistoryList;
    private UrlAdapter urlAdapter;
    private TextView urlEmpty;

    // Saved servers (2.4)
    private ListView serverList;
    private ServerAdapter serverAdapter;
    private TextView serverEmpty;
    private static final int REQ_EXPORT_DOC = 1003;
    private static final int REQ_IMPORT_DOC = 1004;

    // Mini player (2.4): mirrors the background PlaybackService
    private View miniPlayer;
    private TextView miniTitle;
    private Button miniToggle;
    private final PlaybackService.Listener miniListener =
            this::updateMiniPlayer;

    // Settings value labels
    private TextView valTheme, valAccent, valSpeed, valSeek, valAutoplay, valResume;
    private TextView valApplock, valTabs;
    private TextView valSeason, valBgplay;

    // Season effects overlay (2.6) + app-bar search toggle state.
    private SeasonOverlay seasonOverlay;
    private boolean searchShown = true;
    private Drawable navPill;

    private static final int[] NAV_ICONS = {
            R.drawable.ic_nav_home, R.drawable.ic_folder,
            R.drawable.ic_nav_playlists, R.drawable.ic_nav_network,
            R.drawable.ic_nav_settings, R.drawable.ic_audio_track};

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Theme must be chosen before the layout inflates.
        setTheme(AppSettings.isLightTheme(this)
                ? R.style.AppThemeLight : R.style.AppTheme);
        super.onCreate(savedInstanceState);
        // Accent overlay (2.1) must land before setContentView inflates.
        getTheme().applyStyle(AppSettings.accentStyleRes(this), true);
        setContentView(R.layout.activity_main);

        db = new VyronDb(this);

        appBar = findViewById(R.id.app_bar);
        appTitle = findViewById(R.id.app_title);
        searchBox = findViewById(R.id.search_box);
        bottomNav = findViewById(R.id.bottom_nav);
        permissionPanel = findViewById(R.id.permission_panel);

        tabViews[TAB_HOME] = findViewById(R.id.tab_home);
        tabViews[TAB_FOLDERS] = findViewById(R.id.tab_folders);
        tabViews[TAB_PLAYLISTS] = findViewById(R.id.tab_playlists);
        tabViews[TAB_NETWORK] = findViewById(R.id.tab_network);
        tabViews[TAB_SETTINGS] = findViewById(R.id.tab_settings);
        tabViews[TAB_MUSIC] = findViewById(R.id.tab_music);

        navLabels[TAB_HOME] = findViewById(R.id.nav_home);
        navLabels[TAB_FOLDERS] = findViewById(R.id.nav_folders);
        navLabels[TAB_PLAYLISTS] = findViewById(R.id.nav_playlists);
        navLabels[TAB_NETWORK] = findViewById(R.id.nav_network);
        navLabels[TAB_SETTINGS] = findViewById(R.id.nav_settings);
        navLabels[TAB_MUSIC] = findViewById(R.id.nav_music);
        for (int i = 0; i < navLabels.length; i++) {
            final int tab = i;
            navLabels[i].setOnClickListener(v -> showTab(tab));
            navLabels[i].setCompoundDrawablePadding(
                    Math.round(3 * getResources().getDisplayMetrics().density));
        }

        // App bar round actions (2.6): search toggles the library
        // search field; the gear jumps straight to Settings.
        findViewById(R.id.btn_bar_settings).setOnClickListener(
                v -> showTab(TAB_SETTINGS));
        findViewById(R.id.btn_bar_search).setOnClickListener(v -> {
            searchShown = !searchShown;
            if (currentTab == TAB_HOME) {
                searchBox.setVisibility(searchShown
                        ? View.VISIBLE : View.GONE);
            }
        });

        // Season effects overlay (2.6): mode from settings; the
        // animation itself runs only while resumed (see onResume).
        seasonOverlay = findViewById(R.id.season_overlay);
        seasonOverlay.setMode(AppSettings.seasonEffective(this));

        setupHome();
        setupFolders();
        setupPlaylists();
        setupNetwork();
        setupServers();
        setupSmb();
        setupMusic();
        setupSettings();
        setupViewControls();
        setupSelectionBar();
        setupMiniPlayer();
        setupPopup();
        applyTabVisibility();

        findViewById(R.id.grant_button).setOnClickListener(v -> requestVideoPermission());

        if (hasVideoPermission()) {
            showLibrary();
            loadVideos();
            loadAudio();
        } else {
            showPermissionPanel();
            requestVideoPermission();
        }

        // Silent update check, once per app start: only an available
        // update is surfaced; up-to-date and failures stay invisible.
        if (!updateCheckRan) {
            updateCheckRan = true;
            UpdateChecker.checkAsync(this, result -> {
                if (result.status == UpdateChecker.Status.UPDATE_AVAILABLE
                        && !isFinishing() && !isDestroyed()) {
                    showUpdateDialog(result);
                }
            });
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (seasonOverlay != null) seasonOverlay.start();
        startTitleBreathing();
        applyTabVisibility();
        updateMiniPlayer();
        maybeStartPopup();
        if (libraryLoaded && hasVideoPermission()) {
            refreshStates();
            rebuildHome();
            folderVideosAdapter.setStates(states);
            folderGridAdapter.setStates(states);
            playlistVideosAdapter.setStates(states);
            refreshPlaylistList();
            if (openPlaylistId != Long.MIN_VALUE
                    && playlistDetail.getVisibility() == View.VISIBLE) {
                refreshPlaylistDetail();
            }
            refreshSettingsValues();
        }
    }

    @Override
    protected void onPause() {
        stopTitleBreathing();
        if (seasonOverlay != null) seasonOverlay.stop();
        super.onPause();
    }

    /**
     * Title breathing pulse (2.8): the "VYRON" app-bar title fades
     * and grows in one combined breath — alpha 1.0 → 0.30 and scale
     * 1.0 → 1.08 together, 1.6 s each way, smooth in/out, forever.
     * (2.7's fade-only version — alpha to 0.55 over 2.4 s — was
     * wired correctly but too subtle to notice; the deeper fade
     * plus the gentle growth makes the pulse unmistakable without
     * turning it into a blink.) One AnimatorSet on one TextView,
     * created once and reused; it runs only while the activity is
     * resumed, so it costs nothing in the background, and stopping
     * it restores full alpha and unit scale so the title never
     * sits dimmed or enlarged. The pivot is the title's
     * left-centre, so the left-aligned text grows from its own
     * left edge without drifting sideways.
     */
    private void startTitleBreathing() {
        if (appTitle == null) return;
        appTitle.setPivotX(0f);
        if (appTitle.getHeight() > 0) {
            appTitle.setPivotY(appTitle.getHeight() / 2f);
        } else {
            // Not laid out yet on the very first resume: set the
            // pivot as soon as the view has been measured.
            appTitle.post(() ->
                    appTitle.setPivotY(appTitle.getHeight() / 2f));
        }
        if (titleBreath == null) {
            AccelerateDecelerateInterpolator ease =
                    new AccelerateDecelerateInterpolator();
            ObjectAnimator fade = ObjectAnimator.ofFloat(
                    appTitle, View.ALPHA, 1f, 0.30f);
            ObjectAnimator growX = ObjectAnimator.ofFloat(
                    appTitle, View.SCALE_X, 1f, 1.08f);
            ObjectAnimator growY = ObjectAnimator.ofFloat(
                    appTitle, View.SCALE_Y, 1f, 1.08f);
            ObjectAnimator[] parts = {fade, growX, growY};
            for (ObjectAnimator part : parts) {
                part.setDuration(1600);
                part.setRepeatCount(ValueAnimator.INFINITE);
                part.setRepeatMode(ValueAnimator.REVERSE);
                part.setInterpolator(ease);
            }
            titleBreath = new AnimatorSet();
            titleBreath.playTogether(parts);
        }
        if (!titleBreath.isStarted()) titleBreath.start();
    }

    private void stopTitleBreathing() {
        if (titleBreath != null && titleBreath.isStarted()) {
            titleBreath.cancel();
        }
        if (appTitle != null) {
            appTitle.setAlpha(1f);
            appTitle.setScaleX(1f);
            appTitle.setScaleY(1f);
        }
    }

    @Override
    protected void onDestroy() {
        stopTitleBreathing();
        PlaybackService.removeListener(miniListener);
        releasePopupPlayer(false);
        PopupSession.clear();
        if (db != null) db.close();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (selecting) {
            exitSelection();
            return;
        }
        if (pickerWrap.getVisibility() == View.VISIBLE) {
            closePicker();
            return;
        }
        if (playlistDetail.getVisibility() == View.VISIBLE) {
            closePlaylistDetail();
            return;
        }
        if (folderDetail.getVisibility() == View.VISIBLE) {
            closeFolderDetail();
            return;
        }
        super.onBackPressed();
    }

    // ------------------------------------------------------------------
    // Theme helpers
    // ------------------------------------------------------------------

    private int themeColor(int attr) {
        TypedValue tv = new TypedValue();
        if (getTheme().resolveAttribute(attr, tv, true)) {
            return tv.data;
        }
        return Color.MAGENTA;
    }

    private void styleList(ListView list) {
        // Rows are glass cards with their own margins (2.6), so the
        // old hairline divider between them is gone.
        list.setDivider(null);
        list.setDividerHeight(0);
    }

    /** The selected tab's glass pill: accent-tinted fill + stroke. */
    private Drawable accentPill() {
        if (navPill == null) {
            int accent = themeColor(R.attr.vyronAccent);
            float d = getResources().getDisplayMetrics().density;
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.RECTANGLE);
            g.setCornerRadius(20 * d);
            g.setColor(Color.argb(54, Color.red(accent),
                    Color.green(accent), Color.blue(accent)));
            g.setStroke(Math.max(1, Math.round(1 * d)),
                    Color.argb(120, Color.red(accent),
                            Color.green(accent), Color.blue(accent)));
            navPill = g;
        }
        return navPill;
    }

    // ------------------------------------------------------------------
    // Tabs
    // ------------------------------------------------------------------

    private void showTab(int tab) {
        // A tab hidden in Settings (2.5) can never be shown; fall
        // back to Home instead of a blank screen.
        if (!tabVisible(tab)) tab = TAB_HOME;
        currentTab = tab;
        for (int i = 0; i < tabViews.length; i++) {
            tabViews[i].setVisibility(i == tab ? View.VISIBLE : View.GONE);
            boolean selected = i == tab;
            int color = selected
                    ? themeColor(R.attr.vyronAccent)
                    : themeColor(R.attr.vyronTextSecondary);
            navLabels[i].setTextColor(color);
            navLabels[i].setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
            // Floating glass nav (2.6): the active tab sits in an
            // accent pill with its icon above the label.
            navLabels[i].setBackground(selected ? accentPill() : null);
            Drawable icon = getDrawable(NAV_ICONS[i]);
            if (icon != null) {
                icon = icon.mutate();
                icon.setTint(color);
                navLabels[i].setCompoundDrawablesWithIntrinsicBounds(
                        null, icon, null, null);
            }
        }
        // Search and the view options belong to Home only.
        searchBox.setVisibility(tab == TAB_HOME && searchShown
                ? View.VISIBLE : View.GONE);
        if (viewControls != null) {
            viewControls.setVisibility(tab == TAB_HOME ? View.VISIBLE : View.GONE);
        }
        if (tab == TAB_PLAYLISTS) refreshPlaylistList();
        if (tab == TAB_NETWORK) {
            refreshUrlHistory();
            refreshServers();
            refreshSmb();
        }
        if (tab == TAB_SETTINGS) refreshSettingsValues();
        if (tab == TAB_MUSIC) {
            if (!hasAudioPermission()) {
                requestPermissions(new String[]{audioPermission()},
                        REQ_AUDIO_PERMISSION);
            }
            refreshMusicList();
        }
    }

    private String audioPermission() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                ? Manifest.permission.READ_MEDIA_AUDIO
                : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    private boolean hasAudioPermission() {
        return checkSelfPermission(audioPermission())
                == PackageManager.PERMISSION_GRANTED;
    }

    // ------------------------------------------------------------------
    // Tab visibility (2.5): Folders / Playlists / Network can be
    // hidden from the bottom nav; Home and Settings always stay.
    // ------------------------------------------------------------------

    private boolean tabVisible(int tab) {
        switch (tab) {
            case TAB_FOLDERS: return AppSettings.showFoldersTab(this);
            case TAB_PLAYLISTS: return AppSettings.showPlaylistsTab(this);
            case TAB_NETWORK: return AppSettings.showNetworkTab(this);
            case TAB_MUSIC: return AppSettings.showMusicTab(this);
            default: return true;
        }
    }

    /** Applies the persisted tab-visibility choices to the bottom
     *  nav, moving to Home if the open tab just got hidden. */
    private void applyTabVisibility() {
        for (int i = 0; i < navLabels.length; i++) {
            navLabels[i].setVisibility(tabVisible(i)
                    ? View.VISIBLE : View.GONE);
        }
        if (!tabVisible(currentTab)) showTab(TAB_HOME);
    }

    // ------------------------------------------------------------------
    // Permission flow (unchanged from 1.x)
    // ------------------------------------------------------------------

    private String videoPermission() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                ? Manifest.permission.READ_MEDIA_VIDEO
                : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    private boolean hasVideoPermission() {
        return checkSelfPermission(videoPermission()) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestVideoPermission() {
        requestPermissions(new String[]{videoPermission()}, REQ_PERMISSION);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_PERMISSION) {
            if (grantResults.length > 0
                    && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                showLibrary();
                loadVideos();
                loadAudio();
            } else {
                showPermissionPanel();
            }
        }
        if (requestCode == REQ_AUDIO_PERMISSION
                && grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            loadAudio();
        }
    }

    private void showLibrary() {
        permissionPanel.setVisibility(View.GONE);
        appBar.setVisibility(View.VISIBLE);
        bottomNav.setVisibility(View.VISIBLE);
        showTab(currentTab);
    }

    private void showPermissionPanel() {
        appBar.setVisibility(View.GONE);
        bottomNav.setVisibility(View.GONE);
        for (View tab : tabViews) tab.setVisibility(View.GONE);
        permissionPanel.setVisibility(View.VISIBLE);
    }

    // ------------------------------------------------------------------
    // Library loading + legacy position migration
    // ------------------------------------------------------------------

    private void loadVideos() {
        new Thread(() -> {
            final List<VideoItem> videos = queryVideos();
            runOnUiThread(() -> {
                allVideos.clear();
                allVideos.addAll(videos);
                byKey.clear();
                for (VideoItem v : videos) byKey.put(v.key(), v);
                libraryLoaded = true;
                migrateLegacyPositions();
                refreshStates();
                rebuildHome();
                rebuildFolders();
                refreshPlaylistList();
                // After a file operation the open detail views must show
                // the fresh library, not the pre-change one.
                if (folderDetail.getVisibility() == View.VISIBLE) {
                    if (openCollection != null) {
                        applyFolderVideos(); // collections recompute live
                    } else if (openFolderPath != null) {
                        if (folderMap.containsKey(openFolderPath)) {
                            applyFolderVideos();
                        } else {
                            closeFolderDetail();
                        }
                    }
                }
                if (openPlaylistId != Long.MIN_VALUE
                        && playlistDetail.getVisibility() == View.VISIBLE) {
                    refreshPlaylistDetail();
                }
            });
        }).start();
    }

    private void refreshStates() {
        states = db.getAllStates();
        homeAdapter.setStates(states);
    }

    /**
     * One-time move of the pre-2.0 SharedPreferences resume positions
     * (keyed by MediaStore id) into play_state (keyed by file path).
     */
    private void migrateLegacyPositions() {
        if (AppSettings.positionsMigrated(this)) return;
        SharedPreferences legacy =
                getSharedPreferences(VyronDb.LEGACY_PREFS, MODE_PRIVATE);
        for (VideoItem v : allVideos) {
            long pos = legacy.getLong(String.valueOf(v.id), 0);
            if (pos > 0) {
                db.savePosition(v.key(), pos, v.durationMs);
            }
        }
        AppSettings.setPositionsMigrated(this);
    }

    private List<VideoItem> queryVideos() {
        List<VideoItem> out = new ArrayList<>();
        Uri collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
        String[] projection = {
                MediaStore.Video.Media._ID,
                MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.DURATION,
                MediaStore.Video.Media.SIZE,
                MediaStore.Video.Media.WIDTH,
                MediaStore.Video.Media.HEIGHT,
                MediaStore.Video.Media.DATA,
                MediaStore.Video.Media.DATE_ADDED
        };
        String sort = MediaStore.Video.Media.DATE_ADDED + " DESC";
        try (Cursor cursor = getContentResolver().query(collection, projection, null, null, sort)) {
            if (cursor == null) return out;
            int idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID);
            int nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME);
            int durCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION);
            int sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE);
            int wCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.WIDTH);
            int hCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.HEIGHT);
            int dataCol = cursor.getColumnIndex(MediaStore.Video.Media.DATA);
            int addedCol = cursor.getColumnIndex(MediaStore.Video.Media.DATE_ADDED);
            while (cursor.moveToNext()) {
                long id = cursor.getLong(idCol);
                String name = cursor.getString(nameCol);
                long dur = cursor.isNull(durCol) ? 0 : cursor.getLong(durCol);
                long size = cursor.isNull(sizeCol) ? 0 : cursor.getLong(sizeCol);
                int w = cursor.isNull(wCol) ? 0 : cursor.getInt(wCol);
                int h = cursor.isNull(hCol) ? 0 : cursor.getInt(hCol);
                String path = dataCol >= 0 && !cursor.isNull(dataCol)
                        ? cursor.getString(dataCol) : null;
                long added = addedCol >= 0 && !cursor.isNull(addedCol)
                        ? cursor.getLong(addedCol) : 0;
                Uri uri = ContentUris.withAppendedId(collection, id);
                out.add(new VideoItem(id, name == null ? "Video" : name,
                        dur, size, w, h, uri, path, added));
            }
        } catch (Exception e) {
            // Permission revoked mid-flight or provider hiccup: return what we have.
        }
        return out;
    }

    // ------------------------------------------------------------------
    // HOME tab
    // ------------------------------------------------------------------

    private void setupHome() {
        homeList = findViewById(R.id.home_list);
        homeEmpty = findViewById(R.id.home_empty);
        homeAdapter = new SectionAdapter(this);
        homeList.setAdapter(homeAdapter);
        styleList(homeList);

        homeGrid = findViewById(R.id.home_grid);
        homeGridAdapter = new GridAdapter(this);
        homeGrid.setAdapter(homeGridAdapter);

        searchBox.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                searchQuery = s.toString().trim();
                rebuildHome();
            }
            @Override public void afterTextChanged(Editable s) { }
        });

        homeList.setOnItemClickListener((parent, view, position, id) -> {
            VideoItem v = homeAdapter.videoAt(position);
            if (v == null) return;
            if (selecting) {
                toggleSelected(v);
                return;
            }
            String section = homeAdapter.sectionAt(position);
            List<VideoItem> queue = homeAdapter.sectionVideos(section);
            if (SEC_SHORTS.equals(section)) {
                playShorts(queue, queue.indexOf(v));
            } else {
                playQueue(queue, queue.indexOf(v));
            }
        });
        homeList.setOnItemLongClickListener((parent, view, position, id) -> {
            VideoItem v = homeAdapter.videoAt(position);
            if (v == null) return false;
            if (selecting) return true;
            String section = homeAdapter.sectionAt(position);
            if (SEC_ALL.equals(section)) {
                // All Videos rows: long-press starts multi-select (2.1).
                enterSelection(v);
            } else {
                List<VideoItem> queue = homeAdapter.sectionVideos(section);
                showVideoMenu(v, queue, null, null);
            }
            return true;
        });

        homeGrid.setOnItemClickListener((parent, view, position, id) -> {
            VideoItem v = homeGridAdapter.getItem(position);
            if (selecting) {
                toggleSelected(v);
                return;
            }
            List<VideoItem> queue = homeGridAdapter.videos();
            playQueue(queue, queue.indexOf(v));
        });
        homeGrid.setOnItemLongClickListener((parent, view, position, id) -> {
            if (!selecting) {
                enterSelection(homeGridAdapter.getItem(position));
            }
            return true;
        });
    }

    /** Library videos after the current search filter (library order). */
    private List<VideoItem> searchFiltered() {
        if (searchQuery.isEmpty()) return new ArrayList<>(allVideos);
        String q = searchQuery.toLowerCase(Locale.US);
        List<VideoItem> out = new ArrayList<>();
        for (VideoItem v : allVideos) {
            if (v.title != null && v.title.toLowerCase(Locale.US).contains(q)) {
                out.add(v);
            }
        }
        return out;
    }

    /** A copy of {@code src} ordered by the persisted sort setting (2.1). */
    private List<VideoItem> sortedCopy(List<VideoItem> src) {
        List<VideoItem> out = new ArrayList<>(src);
        Comparator<VideoItem> cmp;
        switch (AppSettings.sortField(this)) {
            case AppSettings.SORT_NAME:
                cmp = Comparator.comparing(
                        (VideoItem v) -> v.title == null ? "" : v.title.toLowerCase(Locale.US));
                break;
            case AppSettings.SORT_SIZE:
                cmp = Comparator.comparingLong((VideoItem v) -> v.sizeBytes);
                break;
            case AppSettings.SORT_DURATION:
                cmp = Comparator.comparingLong((VideoItem v) -> v.durationMs);
                break;
            case AppSettings.SORT_DATE:
            default:
                cmp = Comparator.comparingLong((VideoItem v) -> v.dateAddedSec);
                break;
        }
        cmp = cmp.thenComparing(
                (VideoItem v) -> v.title == null ? "" : v.title.toLowerCase(Locale.US));
        if (!AppSettings.sortAscending(this)) cmp = cmp.reversed();
        out.sort(cmp);
        return out;
    }

    private void rebuildHome() {
        if (!libraryLoaded) return;
        // The grid always shows All Videos (search-filtered, sorted).
        List<VideoItem> allSorted = sortedCopy(searchFiltered());
        homeGridAdapter.setVideos(allSorted);
        homeGridAdapter.setStates(states);
        homeGridAdapter.setSelection(selecting, selectedKeys);
        updateHomeViewVisibility();

        List<String> headers = new ArrayList<>();
        Map<String, List<VideoItem>> byHeader = new LinkedHashMap<>();

        if (selecting || !searchQuery.isEmpty()) {
            // Selection mode (and search) collapse Home to All Videos.
            headers.add(SEC_ALL);
            byHeader.put(SEC_ALL, allSorted);
            homeEmpty.setText("No videos match your search.");
            homeEmpty.setVisibility(allSorted.isEmpty() ? View.VISIBLE : View.GONE);
        } else {
            // Continue Watching: started (>5%) but not finished, newest first.
            List<VideoItem> cont = new ArrayList<>();
            for (VideoItem v : allVideos) {
                VyronDb.State st = states.get(v.key());
                if (st == null || st.completed) continue;
                long dur = st.duration > 0 ? st.duration : v.durationMs;
                if (dur > 0 && st.position > dur / 20 && st.position < dur - 5000) {
                    cont.add(v);
                }
            }
            cont.sort((a, b) -> Long.compare(
                    states.get(b.key()).lastPlayed, states.get(a.key()).lastPlayed));

            // Recently Added: library order is DATE_ADDED DESC already.
            List<VideoItem> recent = new ArrayList<>(
                    allVideos.subList(0, Math.min(10, allVideos.size())));

            // Most Played.
            List<VideoItem> most = new ArrayList<>();
            for (VideoItem v : allVideos) {
                VyronDb.State st = states.get(v.key());
                if (st != null && st.playCount > 0) most.add(v);
            }
            most.sort((a, b) -> {
                VyronDb.State sa = states.get(a.key());
                VyronDb.State sb = states.get(b.key());
                int byCount = Long.compare(sb.playCount, sa.playCount);
                return byCount != 0 ? byCount
                        : Long.compare(sb.lastPlayed, sa.lastPlayed);
            });
            if (most.size() > 10) most = new ArrayList<>(most.subList(0, 10));

            // Favorites.
            List<VideoItem> favs = new ArrayList<>();
            for (VideoItem v : allVideos) {
                VyronDb.State st = states.get(v.key());
                if (st != null && st.favorite) favs.add(v);
            }

            // Shorts (2.1): vertical videos only. The section is skipped
            // entirely when the library has none (SectionAdapter drops
            // empty sections), so no placeholder ever appears.
            List<VideoItem> shorts = new ArrayList<>();
            for (VideoItem v : allVideos) {
                if (v.isVertical()) shorts.add(v);
            }

            headers.add(SEC_CONTINUE);
            byHeader.put(SEC_CONTINUE, cont);
            headers.add(SEC_RECENT);
            byHeader.put(SEC_RECENT, recent);
            headers.add(SEC_MOST);
            byHeader.put(SEC_MOST, most);
            headers.add(SEC_FAVORITES);
            byHeader.put(SEC_FAVORITES, favs);
            headers.add(SEC_SHORTS);
            byHeader.put(SEC_SHORTS, shorts);
            headers.add(SEC_ALL);
            byHeader.put(SEC_ALL, sortedCopy(allVideos));

            homeEmpty.setText(R.string.no_videos);
            homeEmpty.setVisibility(allVideos.isEmpty() ? View.VISIBLE : View.GONE);
        }
        homeAdapter.setSections(headers, byHeader);
        homeAdapter.setStates(states);
        homeAdapter.setSelection(selecting, selectedKeys);
    }

    /** Home shows either the sectioned list or the All Videos grid. */
    private void updateHomeViewVisibility() {
        boolean grid = AppSettings.isGridView(this);
        homeList.setVisibility(grid ? View.GONE : View.VISIBLE);
        homeGrid.setVisibility(grid ? View.VISIBLE : View.GONE);
    }

    /** Launches the Shorts player with the given queue. */
    private void playShorts(List<VideoItem> queue, int index) {
        if (queue == null || queue.isEmpty() || index < 0) return;
        if (PlaybackService.isActive()) PlaybackService.stop(this);
        ArrayList<String> keys = new ArrayList<>();
        ArrayList<String> uris = new ArrayList<>();
        ArrayList<String> titles = new ArrayList<>();
        long[] ids = new long[queue.size()];
        for (int i = 0; i < queue.size(); i++) {
            VideoItem v = queue.get(i);
            keys.add(v.key());
            uris.add(v.uri.toString());
            titles.add(v.title);
            ids[i] = v.id;
        }
        Intent intent = new Intent(this, ShortsActivity.class);
        intent.putStringArrayListExtra(PlayerActivity.EXTRA_PATHS, keys);
        intent.putStringArrayListExtra(PlayerActivity.EXTRA_URIS, uris);
        intent.putStringArrayListExtra(PlayerActivity.EXTRA_TITLES, titles);
        intent.putExtra(PlayerActivity.EXTRA_IDS, ids);
        intent.putExtra(PlayerActivity.EXTRA_INDEX, index);
        startActivity(intent);
    }

    // ------------------------------------------------------------------
    // Library view options (2.1): sort / direction / grid-list controls.
    // One persisted setting drives the Home row and the folder row alike.
    // ------------------------------------------------------------------

    private void setupViewControls() {
        viewControls = findViewById(R.id.view_controls);
        btnSort = findViewById(R.id.btn_sort);
        btnOrder = findViewById(R.id.btn_order);
        btnView = findViewById(R.id.btn_view);
        btnSortF = findViewById(R.id.btn_sort_f);
        btnOrderF = findViewById(R.id.btn_order_f);
        btnViewF = findViewById(R.id.btn_view_f);

        View.OnClickListener sortClick = v -> showSortDialog();
        View.OnClickListener orderClick = v -> {
            AppSettings.setSortAscending(this, !AppSettings.sortAscending(this));
            refreshLibraryViews();
        };
        View.OnClickListener viewClick = v -> {
            if (selecting) exitSelection();
            AppSettings.setGridView(this, !AppSettings.isGridView(this));
            refreshLibraryViews();
        };
        btnSort.setOnClickListener(sortClick);
        btnSortF.setOnClickListener(sortClick);
        btnOrder.setOnClickListener(orderClick);
        btnOrderF.setOnClickListener(orderClick);
        btnView.setOnClickListener(viewClick);
        btnViewF.setOnClickListener(viewClick);
        updateViewControlLabels();
    }

    private void updateViewControlLabels() {
        if (btnSort == null) return;
        String sortText = "Sort: " + AppSettings.SORT_LABELS[AppSettings.sortField(this)];
        String orderText = AppSettings.sortAscending(this) ? "↑ Asc" : "↓ Desc";
        String viewText = AppSettings.isGridView(this) ? "List view" : "Grid view";
        btnSort.setText(sortText);
        btnSortF.setText(sortText);
        btnOrder.setText(orderText);
        btnOrderF.setText(orderText);
        btnView.setText(viewText);
        btnViewF.setText(viewText);
    }

    private void showSortDialog() {
        new AlertDialog.Builder(this)
                .setTitle("Sort by")
                .setSingleChoiceItems(AppSettings.SORT_LABELS,
                        AppSettings.sortField(this), (dialog, which) -> {
                            AppSettings.setSortField(this, which);
                            dialog.dismiss();
                            refreshLibraryViews();
                        })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Re-applies sort/view settings to Home and the open folder. */
    private void refreshLibraryViews() {
        updateViewControlLabels();
        rebuildHome();
        if (openFolderPath != null && folderDetail.getVisibility() == View.VISIBLE) {
            applyFolderVideos();
            updateFolderViewVisibility();
        }
    }

    // ------------------------------------------------------------------
    // Multi-select (2.1)
    // ------------------------------------------------------------------

    private void setupSelectionBar() {
        selectionBar = findViewById(R.id.selection_bar);
        selCount = findViewById(R.id.sel_count);
        btnSelMore = findViewById(R.id.btn_sel_more);
        btnSelMore.setOnClickListener(v -> {
            if (selectedKeys.size() != 1) return;
            VideoItem item = byKey.get(selectedKeys.iterator().next());
            if (item != null) {
                showVideoMenu(item, selectionSurfaceVideos(), null, null);
            }
        });
        findViewById(R.id.btn_sel_all).setOnClickListener(v -> {
            if (selecting) selectAllInSurface();
        });
        findViewById(R.id.btn_sel_playlist).setOnClickListener(v -> {
            if (!selectedKeys.isEmpty()) showAddSelectionToPlaylistDialog();
        });
        findViewById(R.id.btn_sel_delete).setOnClickListener(v -> {
            if (selectedKeys.isEmpty()) return;
            final List<VideoItem> videos = new ArrayList<>();
            for (String key : selectedKeys) {
                VideoItem item = byKey.get(key);
                if (item != null) videos.add(item);
            }
            new AlertDialog.Builder(this)
                    .setTitle("Delete " + videos.size()
                            + (videos.size() == 1 ? " video?" : " videos?"))
                    .setMessage("The files will be permanently deleted "
                            + "from this device.")
                    .setPositiveButton("Delete", (d, w) -> startDeleteQueue(videos))
                    .setNegativeButton("Cancel", null)
                    .show();
        });
        findViewById(R.id.btn_sel_cancel).setOnClickListener(v -> exitSelection());
    }

    private void enterSelection(VideoItem first) {
        selecting = true;
        selectedKeys.clear();
        if (first != null) selectedKeys.add(first.key());
        selectionBar.setVisibility(View.VISIBLE);
        updateSelectionBar();
        rebuildHome(); // collapses the list to All Videos while selecting
        pushSelectionToFolderAdapters();
    }

    private void exitSelection() {
        if (!selecting) return;
        selecting = false;
        selectedKeys.clear();
        selectionBar.setVisibility(View.GONE);
        rebuildHome();
        pushSelectionToFolderAdapters();
    }

    private void toggleSelected(VideoItem v) {
        String key = v.key();
        if (selectedKeys.contains(key)) {
            selectedKeys.remove(key);
        } else {
            selectedKeys.add(key);
        }
        homeAdapter.setSelection(true, selectedKeys);
        homeGridAdapter.setSelection(true, selectedKeys);
        pushSelectionToFolderAdapters();
        updateSelectionBar();
    }

    /** Selection state is shared by Home and the folder/collection
     *  detail views (3.1) — every video adapter renders the same set. */
    private void pushSelectionToFolderAdapters() {
        if (folderVideosAdapter != null) {
            folderVideosAdapter.setSelection(selecting, selectedKeys);
        }
        if (folderGridAdapter != null) {
            folderGridAdapter.setSelection(selecting, selectedKeys);
        }
    }

    /** The video list of the surface the user is looking at — the
     *  scope for Select-all and the single-selection menu's queue. */
    private List<VideoItem> selectionSurfaceVideos() {
        if (folderDetail != null
                && folderDetail.getVisibility() == View.VISIBLE) {
            return folderVideosAdapter.videos();
        }
        if (AppSettings.isGridView(this)) return homeGridAdapter.videos();
        return searchFiltered();
    }

    private void selectAllInSurface() {
        for (VideoItem v : selectionSurfaceVideos()) {
            selectedKeys.add(v.key());
        }
        homeAdapter.setSelection(true, selectedKeys);
        homeGridAdapter.setSelection(true, selectedKeys);
        pushSelectionToFolderAdapters();
        updateSelectionBar();
    }

    private void updateSelectionBar() {
        selCount.setText(selectedKeys.size() + " selected");
        boolean single = selectedKeys.size() == 1;
        btnSelMore.setEnabled(single);
        btnSelMore.setAlpha(single ? 1f : 0.4f);
    }

    private void showAddSelectionToPlaylistDialog() {
        final List<VideoItem> videos = new ArrayList<>();
        for (String key : selectedKeys) {
            VideoItem item = byKey.get(key);
            if (item != null) videos.add(item);
        }
        if (videos.isEmpty()) return;
        final List<VyronDb.Playlist> playlists = db.getPlaylists();
        List<String> labels = new ArrayList<>();
        for (VyronDb.Playlist p : playlists) labels.add(p.name);
        labels.add("+ New playlist");
        new AlertDialog.Builder(this)
                .setTitle("Add " + videos.size() + " videos to…")
                .setItems(labels.toArray(new String[0]), (dialog, which) -> {
                    if (which == playlists.size()) {
                        final EditText input = new EditText(this);
                        input.setHint("Playlist name");
                        input.setSingleLine(true);
                        new AlertDialog.Builder(this)
                                .setTitle("New playlist")
                                .setView(input)
                                .setPositiveButton("Create & add", (d, w) -> {
                                    String name = input.getText().toString().trim();
                                    if (name.isEmpty()) {
                                        Toast.makeText(this, "Name cannot be empty",
                                                Toast.LENGTH_SHORT).show();
                                        return;
                                    }
                                    long id = db.createPlaylist(name);
                                    addAllToPlaylist(id, videos);
                                    finishSelectionAdd(name);
                                })
                                .setNegativeButton("Cancel", null)
                                .show();
                    } else {
                        VyronDb.Playlist p = playlists.get(which);
                        addAllToPlaylist(p.id, videos);
                        finishSelectionAdd(p.name);
                    }
                })
                .show();
    }

    private int addAllToPlaylist(long playlistId, List<VideoItem> videos) {
        int added = 0;
        for (VideoItem v : videos) {
            if (!db.isInPlaylist(playlistId, v.key())) {
                db.addToPlaylist(playlistId, v.key());
                added++;
            }
        }
        return added;
    }

    private void finishSelectionAdd(String playlistName) {
        Toast.makeText(this, "Added to " + playlistName, Toast.LENGTH_SHORT).show();
        refreshPlaylistList();
        exitSelection();
    }

    // ------------------------------------------------------------------
    // File operations (2.1): rename / delete / copy, the scoped-storage
    // way. On Android 10+ a SecurityException from MediaStore carries a
    // user-consent intent (RecoverableSecurityException); we launch it
    // and retry the operation once the user approves. On older versions
    // the same calls either work or fail cleanly with a toast.
    // ------------------------------------------------------------------

    /** Reloads the whole library after a file changed on disk. */
    private void afterFileChange() {
        loadVideos();
        loadAudio();
    }

    private void confirmDelete(final VideoItem v) {
        new AlertDialog.Builder(this)
                .setTitle("Delete video?")
                .setMessage("\"" + v.title + "\" will be permanently "
                        + "deleted from this device.")
                .setPositiveButton("Delete", (d, w) -> startDeleteOne(v))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void startDeleteOne(VideoItem v) {
        int res = attemptDelete(v);
        if (res == RES_OK) {
            completeDeleteSingle(v);
        } else if (res == RES_FAIL) {
            Toast.makeText(this, "Couldn't delete this video",
                    Toast.LENGTH_SHORT).show();
        } else {
            pendingOp = OP_DELETE_ONE;
            pendingVideo = v;
        }
    }

    private void completeDeleteSingle(VideoItem v) {
        db.deletePath(v.key());
        Toast.makeText(this, "Deleted", Toast.LENGTH_SHORT).show();
        afterFileChange();
        if (selecting) exitSelection();
    }

    private void startDeleteQueue(List<VideoItem> videos) {
        deleteQueue.clear();
        deleteQueue.addAll(videos);
        deleteDoneCount = 0;
        deleteFailCount = 0;
        processDeleteQueue();
    }

    private void processDeleteQueue() {
        VideoItem v = deleteQueue.peek();
        if (v == null) {
            String msg = "Deleted " + deleteDoneCount
                    + (deleteDoneCount == 1 ? " video" : " videos");
            if (deleteFailCount > 0) {
                msg += " — " + deleteFailCount + " couldn't be deleted";
            }
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
            afterFileChange();
            exitSelection();
            return;
        }
        int res = attemptDelete(v);
        if (res == RES_OK) {
            deleteQueue.poll();
            deleteDoneCount++;
            db.deletePath(v.key());
            processDeleteQueue();
        } else if (res == RES_FAIL) {
            deleteQueue.poll();
            deleteFailCount++;
            processDeleteQueue();
        } else {
            pendingOp = OP_DELETE_QUEUE;
        }
    }

    /**
     * One delete attempt. RES_PENDING means the system consent dialog has
     * been launched; the caller records {@code pendingOp} and the retry
     * happens from onActivityResult.
     */
    private int attemptDelete(VideoItem v) {
        try {
            int rows = getContentResolver().delete(v.uri, null, null);
            return rows > 0 ? RES_OK : RES_FAIL;
        } catch (SecurityException e) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                IntentSender sender = ScopedOps.consentSender(e);
                if (sender != null) {
                    try {
                        startIntentSenderForResult(sender, REQ_FILE_CONSENT,
                                null, 0, 0, 0);
                        return RES_PENDING;
                    } catch (IntentSender.SendIntentException ignored) {
                        // Fall through to failure.
                    }
                }
            }
            return RES_FAIL;
        }
    }

    private void showRenameDialog(final VideoItem v) {
        String title = v.title != null ? v.title : "";
        int dot = title.lastIndexOf('.');
        final String ext = dot > 0 ? title.substring(dot + 1) : "";
        String base = dot > 0 ? title.substring(0, dot) : title;
        final EditText input = new EditText(this);
        input.setText(base);
        input.setSingleLine(true);
        input.setSelection(input.getText().length());
        new AlertDialog.Builder(this)
                .setTitle("Rename video")
                .setView(input)
                .setPositiveButton("Rename", (d, w) -> {
                    String name = input.getText().toString().trim().replace("/", "");
                    if (name.isEmpty()) {
                        Toast.makeText(this, "Name cannot be empty",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (!ext.isEmpty() && !name.toLowerCase(Locale.US)
                            .endsWith("." + ext.toLowerCase(Locale.US))) {
                        name = name + "." + ext; // keep the original extension
                    }
                    startRename(v, name);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void startRename(VideoItem v, String newName) {
        int res = attemptRename(v, newName);
        if (res == RES_OK) {
            completeRename(v, newName);
        } else if (res == RES_FAIL) {
            Toast.makeText(this, "Couldn't rename this video",
                    Toast.LENGTH_SHORT).show();
        } else {
            pendingOp = OP_RENAME;
            pendingVideo = v;
            pendingNewName = newName;
        }
    }

    private void completeRename(VideoItem v, String newName) {
        String folder = v.folderPath();
        String newPath = folder.isEmpty() ? newName : folder + "/" + newName;
        db.renamePath(v.key(), newPath);
        Toast.makeText(this, "Renamed", Toast.LENGTH_SHORT).show();
        afterFileChange();
        if (selecting) exitSelection();
    }

    private int attemptRename(VideoItem v, String newName) {
        ContentValues values = new ContentValues();
        values.put(MediaStore.Video.Media.DISPLAY_NAME, newName);
        try {
            int rows = getContentResolver().update(v.uri, values, null, null);
            return rows > 0 ? RES_OK : RES_FAIL;
        } catch (SecurityException e) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                IntentSender sender = ScopedOps.consentSender(e);
                if (sender != null) {
                    try {
                        startIntentSenderForResult(sender, REQ_FILE_CONSENT,
                                null, 0, 0, 0);
                        return RES_PENDING;
                    } catch (IntentSender.SendIntentException ignored) {
                        // Fall through to failure.
                    }
                }
            }
            return RES_FAIL;
        }
    }

    /** "Copy to folder…": SAF tree picker, then a byte copy into it. */
    private void startCopy(VideoItem v) {
        copySource = v;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQ_TREE_COPY);
        } catch (Exception e) {
            copySource = null;
            Toast.makeText(this, "No folder picker is available",
                    Toast.LENGTH_SHORT).show();
        }
    }

    private void handleTreePicked(Intent data, final VideoItem v) {
        final Uri treeUri = data.getData();
        if (treeUri == null) return;
        int flags = data.getFlags()
                & (Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        try {
            getContentResolver().takePersistableUriPermission(treeUri, flags);
        } catch (Exception ignored) {
            // The grant lasts for this session even if persisting fails.
        }
        copyDialog = new ProgressDialog(this);
        copyDialog.setMessage("Copying " + v.title + "…");
        copyDialog.setCancelable(false);
        copyDialog.show();
        new Thread(() -> {
            String copiedPath;
            try {
                copiedPath = copyIntoTree(treeUri, v);
            } catch (Exception e) {
                copiedPath = null;
            }
            final String result = copiedPath;
            runOnUiThread(() -> {
                if (copyDialog != null) {
                    copyDialog.dismiss();
                    copyDialog = null;
                }
                if (result == null) {
                    Toast.makeText(this, "Copy failed", Toast.LENGTH_SHORT).show();
                    return;
                }
                Toast.makeText(this, "Copied to the chosen folder",
                        Toast.LENGTH_SHORT).show();
                if (!result.isEmpty()) {
                    // Register the copy so it joins the library right away.
                    MediaScannerConnection.scanFile(this,
                            new String[]{result}, null,
                            (path, uri) -> runOnUiThread(this::afterFileChange));
                }
            });
        }).start();
    }

    /**
     * Copies the video's bytes into the picked tree. Returns the copy's
     * file path when it can be derived (primary storage), "" when the
     * copy succeeded but the path is not derivable (the system media
     * scanner picks the file up on its own), or null on failure.
     */
    private String copyIntoTree(Uri treeUri, VideoItem v) throws Exception {
        ContentResolver cr = getContentResolver();
        String treeId = DocumentsContract.getTreeDocumentId(treeUri);
        Uri parentDoc = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeId);
        String mime = cr.getType(v.uri);
        if (mime == null) mime = "video/*";
        Uri doc = DocumentsContract.createDocument(cr, parentDoc, mime, v.title);
        if (doc == null) return null;
        try (InputStream in = cr.openInputStream(v.uri);
             OutputStream out = cr.openOutputStream(doc)) {
            if (in == null || out == null) return null;
            byte[] buf = new byte[128 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            out.flush();
        }
        // The provider may have de-duplicated the name ("video (1).mp4").
        String actualName = v.title;
        try (Cursor c = cr.query(doc,
                new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst() && c.getString(0) != null) {
                actualName = c.getString(0);
            }
        }
        if (treeId != null && treeId.startsWith("primary:")) {
            String rel = treeId.substring("primary:".length());
            String base = Environment.getExternalStorageDirectory().getAbsolutePath();
            return (rel.isEmpty() ? base : base + "/" + rel) + "/" + actualName;
        }
        return "";
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_FILE_CONSENT) {
            if (resultCode == RESULT_OK) {
                switch (pendingOp) {
                    case OP_DELETE_ONE: {
                        VideoItem v = pendingVideo;
                        pendingOp = OP_NONE;
                        pendingVideo = null;
                        if (v != null) {
                            if (attemptDelete(v) == RES_OK) {
                                completeDeleteSingle(v);
                            } else {
                                Toast.makeText(this, "Couldn't delete this video",
                                        Toast.LENGTH_SHORT).show();
                            }
                        }
                        break;
                    }
                    case OP_DELETE_QUEUE:
                        pendingOp = OP_NONE;
                        processDeleteQueue();
                        break;
                    case OP_RENAME: {
                        VideoItem v = pendingVideo;
                        String name = pendingNewName;
                        pendingOp = OP_NONE;
                        pendingVideo = null;
                        pendingNewName = null;
                        if (v != null && name != null) {
                            if (attemptRename(v, name) == RES_OK) {
                                completeRename(v, name);
                            } else {
                                Toast.makeText(this, "Couldn't rename this video",
                                        Toast.LENGTH_SHORT).show();
                            }
                        }
                        break;
                    }
                    default:
                        pendingOp = OP_NONE;
                        break;
                }
            } else {
                if (pendingOp == OP_DELETE_QUEUE) {
                    deleteQueue.clear();
                    exitSelection();
                }
                pendingOp = OP_NONE;
                pendingVideo = null;
                pendingNewName = null;
                Toast.makeText(this, "Operation cancelled",
                        Toast.LENGTH_SHORT).show();
            }
        } else if (requestCode == REQ_TREE_COPY) {
            VideoItem v = copySource;
            copySource = null;
            if (resultCode == RESULT_OK && data != null && v != null) {
                handleTreePicked(data, v);
            }
        } else if (requestCode == REQ_EXPORT_DOC) {
            if (resultCode == RESULT_OK && data != null
                    && data.getData() != null) {
                try {
                    BackupJson.exportTo(this, db, data.getData());
                    Toast.makeText(this, "Backup saved",
                            Toast.LENGTH_SHORT).show();
                } catch (Exception e) {
                    Toast.makeText(this, "Export failed: " + e.getMessage(),
                            Toast.LENGTH_LONG).show();
                }
            }
        } else if (requestCode == REQ_IMPORT_DOC) {
            if (resultCode == RESULT_OK && data != null
                    && data.getData() != null) {
                try {
                    String summary =
                            BackupJson.importFrom(this, db, data.getData());
                    Toast.makeText(this, summary, Toast.LENGTH_LONG).show();
                    refreshPlaylistList();
                    refreshServers();
                    // Theme/accent/sort may have changed: rebuild fully.
                    recreate();
                } catch (Exception e) {
                    Toast.makeText(this, "Import failed: " + e.getMessage(),
                            Toast.LENGTH_LONG).show();
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // FOLDERS tab
    // ------------------------------------------------------------------

    private final Map<String, List<VideoItem>> folderMap = new LinkedHashMap<>();
    private final List<String> folderPaths = new ArrayList<>();

    private void setupFolders() {
        folderBrowse = findViewById(R.id.folder_browse);
        folderList = findViewById(R.id.folder_list);
        folderAdapter = new FolderAdapter();
        folderList.setAdapter(folderAdapter);
        styleList(folderList);

        folderDetail = findViewById(R.id.folder_detail);
        folderNameView = findViewById(R.id.folder_name);
        folderVideosList = findViewById(R.id.folder_videos);
        folderVideosAdapter = new VideoAdapter(this);
        folderVideosList.setAdapter(folderVideosAdapter);
        styleList(folderVideosList);

        folderGrid = findViewById(R.id.folder_grid);
        folderGridAdapter = new GridAdapter(this);
        folderGrid.setAdapter(folderGridAdapter);

        folderList.setOnItemClickListener((parent, view, position, id) ->
                openFolder(folderPaths.get(position)));
        findViewById(R.id.folder_back).setOnClickListener(v -> closeFolderDetail());

        // Smart collections (3.1) feed the same detail view.
        findViewById(R.id.collection_recent).setOnClickListener(
                v -> openCollection("recent"));
        findViewById(R.id.collection_large).setOnClickListener(
                v -> openCollection("large"));
        findViewById(R.id.collection_dup).setOnClickListener(v ->
                startActivity(new Intent(this, DuplicatesActivity.class)));

        // Folder detail shares Home's multi-select (3.1 audit fix):
        // long-press enters selection, taps toggle while selecting.
        folderVideosList.setOnItemClickListener((parent, view, position, id) -> {
            VideoItem v = folderVideosAdapter.getItem(position);
            if (selecting) {
                toggleSelected(v);
                return;
            }
            List<VideoItem> queue = folderVideosAdapter.videos();
            playQueue(queue, queue.indexOf(v));
        });
        folderVideosList.setOnItemLongClickListener((parent, view, position, id) -> {
            if (!selecting) {
                enterSelection(folderVideosAdapter.getItem(position));
            }
            return true;
        });
        folderGrid.setOnItemClickListener((parent, view, position, id) -> {
            VideoItem v = folderGridAdapter.getItem(position);
            if (selecting) {
                toggleSelected(v);
                return;
            }
            List<VideoItem> queue = folderGridAdapter.videos();
            playQueue(queue, queue.indexOf(v));
        });
        folderGrid.setOnItemLongClickListener((parent, view, position, id) -> {
            if (!selecting) {
                enterSelection(folderGridAdapter.getItem(position));
            }
            return true;
        });
    }

    private void rebuildFolders() {
        folderMap.clear();
        for (VideoItem v : allVideos) {
            String folder = v.folderPath();
            List<VideoItem> list = folderMap.get(folder);
            if (list == null) {
                list = new ArrayList<>();
                folderMap.put(folder, list);
            }
            list.add(v);
        }
        folderPaths.clear();
        folderPaths.addAll(folderMap.keySet());
        folderPaths.sort(Comparator.comparing(
                (String p) -> folderDisplayName(p).toLowerCase(Locale.US)));
        folderAdapter.notifyDataSetChanged();
        refreshCollectionCounts();
    }

    private static String folderDisplayName(String folderPath) {
        if (folderPath == null || folderPath.isEmpty()) return "Unknown folder";
        int slash = folderPath.lastIndexOf('/');
        return slash >= 0 ? folderPath.substring(slash + 1) : folderPath;
    }

    private void openFolder(String folderPath) {
        openFolderPath = folderPath;
        openCollection = null;
        folderNameView.setText(folderDisplayName(folderPath));
        applyFolderVideos();
        updateFolderViewVisibility();
        folderBrowse.setVisibility(View.GONE);
        folderDetail.setVisibility(View.VISIBLE);
    }

    /** Opens a smart collection in the same detail view (3.1). */
    private void openCollection(String kind) {
        openCollection = kind;
        openFolderPath = null;
        folderNameView.setText("recent".equals(kind)
                ? "Recently added" : "Large files");
        applyFolderVideos();
        updateFolderViewVisibility();
        folderBrowse.setVisibility(View.GONE);
        folderDetail.setVisibility(View.VISIBLE);
    }

    /**
     * Computes a smart collection from the scanned library (3.1):
     * "recent" = newest by MediaStore DATE_ADDED, capped at 50;
     * "large" = over 500 MB, biggest first. Collections keep their
     * defining order (the shared sort setting does not apply).
     */
    private List<VideoItem> computeCollection(String kind) {
        List<VideoItem> out = new ArrayList<>();
        if ("recent".equals(kind)) {
            out.addAll(allVideos);
            out.sort((a, b) -> Long.compare(b.dateAddedSec, a.dateAddedSec));
            if (out.size() > 50) out = new ArrayList<>(out.subList(0, 50));
        } else if ("large".equals(kind)) {
            for (VideoItem v : allVideos) {
                if (v.sizeBytes > 500L * 1024 * 1024) out.add(v);
            }
            out.sort((a, b) -> Long.compare(b.sizeBytes, a.sizeBytes));
        }
        return out;
    }

    /** Counts under the Smart collections rows (3.1). */
    private void refreshCollectionCounts() {
        TextView recent = findViewById(R.id.collection_recent_count);
        if (recent == null) return;
        recent.setText(Math.min(50, allVideos.size()) + " videos");
        int large = 0;
        long reclaimable = 0;
        for (VideoItem v : allVideos) {
            if (v.sizeBytes > 500L * 1024 * 1024) large++;
        }
        ((TextView) findViewById(R.id.collection_large_count))
                .setText(large + " videos");
        List<List<VideoItem>> groups = DuplicatesActivity.findGroups(allVideos);
        for (List<VideoItem> g : groups) {
            for (int i = 1; i < g.size(); i++) reclaimable += g.get(i).sizeBytes;
        }
        ((TextView) findViewById(R.id.collection_dup_count)).setText(
                groups.size() + " groups • "
                        + VideoItem.formatSize(reclaimable) + " reclaimable");
    }

    /** Feeds the open folder's videos (sorted per the shared setting)
     *  into both the list and the grid adapter. */
    private void applyFolderVideos() {
        List<VideoItem> videos;
        if (openCollection != null) {
            videos = computeCollection(openCollection);
        } else {
            List<VideoItem> raw = folderMap.get(openFolderPath);
            videos = sortedCopy(raw != null ? raw : new ArrayList<>());
        }
        folderVideosAdapter.setVideos(videos);
        folderVideosAdapter.setStates(states);
        folderGridAdapter.setVideos(videos);
        folderGridAdapter.setStates(states);
    }

    private void updateFolderViewVisibility() {
        boolean grid = AppSettings.isGridView(this);
        folderVideosList.setVisibility(grid ? View.GONE : View.VISIBLE);
        folderGrid.setVisibility(grid ? View.VISIBLE : View.GONE);
    }

    private void closeFolderDetail() {
        openFolderPath = null;
        openCollection = null;
        folderDetail.setVisibility(View.GONE);
        folderBrowse.setVisibility(View.VISIBLE);
    }

    private class FolderAdapter extends BaseAdapter {
        @Override public int getCount() { return folderPaths.size(); }
        @Override public Object getItem(int position) { return folderPaths.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            if (convertView == null) {
                convertView = getLayoutInflater().inflate(R.layout.item_folder, parent, false);
            }
            String folderPath = folderPaths.get(position);
            List<VideoItem> videos = folderMap.get(folderPath);
            long totalSize = 0;
            if (videos != null) {
                for (VideoItem v : videos) totalSize += v.sizeBytes;
            }
            TextView name = convertView.findViewById(R.id.folder_name);
            TextView meta = convertView.findViewById(R.id.folder_meta);
            TextView chipCount = convertView.findViewById(R.id.folder_chip_count);
            TextView chipSize = convertView.findViewById(R.id.folder_chip_size);
            name.setText(folderDisplayName(folderPath));
            int count = videos != null ? videos.size() : 0;
            // The line under the name is the parent path (2.6); the
            // count and size moved into the row's chips.
            String display = folderDisplayName(folderPath);
            String parentPath = folderPath.length() > display.length()
                    ? folderPath.substring(0,
                            folderPath.length() - display.length())
                    : "";
            if (parentPath.endsWith("/")) {
                parentPath = parentPath.substring(0, parentPath.length() - 1);
            }
            meta.setText(parentPath.isEmpty() ? "/" : parentPath);
            chipCount.setText(count + (count == 1 ? " video" : " videos"));
            chipSize.setText(VideoItem.formatSize(totalSize));
            return convertView;
        }
    }

    // ------------------------------------------------------------------
    // PLAYLISTS tab
    // ------------------------------------------------------------------

    private void setupPlaylists() {
        playlistListWrap = findViewById(R.id.playlist_list_wrap);
        playlistList = findViewById(R.id.playlist_list);
        playlistAdapter = new PlaylistAdapter();
        playlistList.setAdapter(playlistAdapter);
        styleList(playlistList);

        playlistDetail = findViewById(R.id.playlist_detail);
        playlistNameView = findViewById(R.id.playlist_name);
        playlistVideosList = findViewById(R.id.playlist_videos);
        playlistVideosAdapter = new VideoAdapter(this);
        playlistVideosList.setAdapter(playlistVideosAdapter);
        styleList(playlistVideosList);
        playlistEmpty = findViewById(R.id.playlist_empty);
        addVideosBtn = findViewById(R.id.btn_add_videos);

        pickerWrap = findViewById(R.id.picker_wrap);
        pickerList = findViewById(R.id.picker_list);
        pickerAdapter = new PickerAdapter();
        pickerList.setAdapter(pickerAdapter);
        styleList(pickerList);

        findViewById(R.id.btn_new_playlist).setOnClickListener(v -> showCreatePlaylistDialog());
        playlistList.setOnItemClickListener((parent, view, position, id) -> {
            if (position == 0) {
                openPlaylistDetail(FAVORITES_ID, "Favorites");
            } else {
                VyronDb.Playlist p = db.getPlaylists().get(position - 1);
                openPlaylistDetail(p.id, p.name);
            }
        });
        playlistList.setOnItemLongClickListener((parent, view, position, id) -> {
            if (position == 0) return false; // Favorites is built in.
            VyronDb.Playlist p = db.getPlaylists().get(position - 1);
            showPlaylistOptions(p);
            return true;
        });

        findViewById(R.id.playlist_back).setOnClickListener(v -> closePlaylistDetail());
        findViewById(R.id.btn_play_all).setOnClickListener(v -> {
            List<VideoItem> queue = playlistVideosAdapter.videos();
            if (queue.isEmpty()) {
                Toast.makeText(this, "This playlist is empty", Toast.LENGTH_SHORT).show();
            } else {
                playQueue(queue, 0);
            }
        });
        addVideosBtn.setOnClickListener(v -> openPicker());

        playlistVideosList.setOnItemClickListener((parent, view, position, id) -> {
            VideoItem v = playlistVideosAdapter.getItem(position);
            List<VideoItem> queue = playlistVideosAdapter.videos();
            playQueue(queue, queue.indexOf(v));
        });
        playlistVideosList.setOnItemLongClickListener((parent, view, position, id) -> {
            VideoItem v = playlistVideosAdapter.getItem(position);
            if (openPlaylistId == FAVORITES_ID) {
                showVideoMenu(v, playlistVideosAdapter.videos(),
                        "Remove from favorites", () -> {
                            db.setFavorite(v.key(), false);
                            afterDataChange();
                        });
            } else {
                final long pid = openPlaylistId;
                showVideoMenu(v, playlistVideosAdapter.videos(),
                        "Remove from playlist", () -> {
                            db.removeFromPlaylist(pid, v.key());
                            afterDataChange();
                        });
            }
            return true;
        });

        findViewById(R.id.picker_back).setOnClickListener(v -> closePicker());
        findViewById(R.id.btn_picker_add).setOnClickListener(v -> {
            int added = 0;
            for (String key : pickerSelected) {
                if (!db.isInPlaylist(openPlaylistId, key)) {
                    db.addToPlaylist(openPlaylistId, key);
                    added++;
                }
            }
            Toast.makeText(this, added == 0 ? "Nothing new to add"
                    : "Added " + added + (added == 1 ? " video" : " videos"),
                    Toast.LENGTH_SHORT).show();
            closePicker();
            afterDataChange();
        });
        pickerList.setOnItemClickListener((parent, view, position, id) -> {
            VideoItem v = allVideos.get(position);
            String key = v.key();
            if (pickerExisting.contains(key)) return; // already a member
            if (pickerSelected.contains(key)) {
                pickerSelected.remove(key);
            } else {
                pickerSelected.add(key);
            }
            pickerAdapter.notifyDataSetChanged();
        });
    }

    private void refreshPlaylistList() {
        if (playlistAdapter != null) playlistAdapter.notifyDataSetChanged();
    }

    private int favoritesCount() {
        int n = 0;
        for (VideoItem v : allVideos) {
            VyronDb.State st = states.get(v.key());
            if (st != null && st.favorite) n++;
        }
        return n;
    }

    private class PlaylistAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return 1 + db.getPlaylists().size(); // + built-in Favorites
        }

        @Override public Object getItem(int position) { return position; }
        @Override public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            if (convertView == null) {
                convertView = getLayoutInflater().inflate(R.layout.item_playlist, parent, false);
            }
            TextView name = convertView.findViewById(R.id.playlist_name);
            TextView meta = convertView.findViewById(R.id.playlist_meta);
            if (position == 0) {
                name.setText("★ Favorites");
                int n = favoritesCount();
                meta.setText(n + (n == 1 ? " video" : " videos"));
            } else {
                VyronDb.Playlist p = db.getPlaylists().get(position - 1);
                name.setText(p.name);
                meta.setText(p.count + (p.count == 1 ? " video" : " videos"));
            }
            return convertView;
        }
    }

    private void showCreatePlaylistDialog() {
        final EditText input = new EditText(this);
        input.setHint("Playlist name");
        input.setSingleLine(true);
        new AlertDialog.Builder(this)
                .setTitle("New playlist")
                .setView(input)
                .setPositiveButton("Create", (dialog, which) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) {
                        Toast.makeText(this, "Name cannot be empty", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    db.createPlaylist(name);
                    refreshPlaylistList();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showPlaylistOptions(final VyronDb.Playlist playlist) {
        new AlertDialog.Builder(this)
                .setTitle(playlist.name)
                .setItems(new String[]{"Rename", "Delete"}, (dialog, which) -> {
                    if (which == 0) {
                        showRenamePlaylistDialog(playlist);
                    } else {
                        new AlertDialog.Builder(this)
                                .setTitle("Delete playlist?")
                                .setMessage("\"" + playlist.name + "\" and its list of "
                                        + "videos will be removed. The video files "
                                        + "themselves are not deleted.")
                                .setPositiveButton("Delete", (d, w) -> {
                                    db.deletePlaylist(playlist.id);
                                    refreshPlaylistList();
                                })
                                .setNegativeButton("Cancel", null)
                                .show();
                    }
                })
                .show();
    }

    private void showRenamePlaylistDialog(final VyronDb.Playlist playlist) {
        final EditText input = new EditText(this);
        input.setText(playlist.name);
        input.setSingleLine(true);
        input.setSelection(input.getText().length());
        new AlertDialog.Builder(this)
                .setTitle("Rename playlist")
                .setView(input)
                .setPositiveButton("Rename", (dialog, which) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) {
                        Toast.makeText(this, "Name cannot be empty", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    db.renamePlaylist(playlist.id, name);
                    refreshPlaylistList();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void openPlaylistDetail(long playlistId, String name) {
        openPlaylistId = playlistId;
        openPlaylistName = name;
        playlistNameView.setText(name);
        addVideosBtn.setVisibility(playlistId == FAVORITES_ID ? View.GONE : View.VISIBLE);
        refreshPlaylistDetail();
        playlistListWrap.setVisibility(View.GONE);
        playlistDetail.setVisibility(View.VISIBLE);
    }

    private void refreshPlaylistDetail() {
        if (openPlaylistId == Long.MIN_VALUE) return;
        List<VideoItem> videos = new ArrayList<>();
        if (openPlaylistId == FAVORITES_ID) {
            for (VideoItem v : allVideos) {
                VyronDb.State st = states.get(v.key());
                if (st != null && st.favorite) videos.add(v);
            }
        } else {
            Set<String> valid = new HashSet<>(byKey.keySet());
            db.prunePlaylist(openPlaylistId, valid);
            for (String path : db.getPlaylistPaths(openPlaylistId)) {
                VideoItem v = byKey.get(path);
                if (v != null) videos.add(v);
            }
        }
        playlistVideosAdapter.setVideos(videos);
        playlistVideosAdapter.setStates(states);
        playlistEmpty.setVisibility(videos.isEmpty() ? View.VISIBLE : View.GONE);
        playlistVideosList.setVisibility(videos.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void closePlaylistDetail() {
        openPlaylistId = Long.MIN_VALUE;
        playlistDetail.setVisibility(View.GONE);
        playlistListWrap.setVisibility(View.VISIBLE);
        refreshPlaylistList();
    }

    private void openPicker() {
        if (openPlaylistId == Long.MIN_VALUE || openPlaylistId == FAVORITES_ID) return;
        pickerExisting.clear();
        pickerExisting.addAll(db.getPlaylistPaths(openPlaylistId));
        pickerSelected.clear();
        pickerAdapter.notifyDataSetChanged();
        playlistDetail.setVisibility(View.GONE);
        pickerWrap.setVisibility(View.VISIBLE);
    }

    private void closePicker() {
        pickerWrap.setVisibility(View.GONE);
        if (openPlaylistId != Long.MIN_VALUE) {
            playlistDetail.setVisibility(View.VISIBLE);
            refreshPlaylistDetail();
        } else {
            playlistListWrap.setVisibility(View.VISIBLE);
        }
    }

    private class PickerAdapter extends BaseAdapter {
        @Override public int getCount() { return allVideos.size(); }
        @Override public Object getItem(int position) { return allVideos.get(position); }
        @Override public long getItemId(int position) { return allVideos.get(position).id; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            if (convertView == null) {
                convertView = getLayoutInflater().inflate(R.layout.item_picker, parent, false);
            }
            VideoItem v = allVideos.get(position);
            CheckBox check = convertView.findViewById(R.id.picker_check);
            TextView title = convertView.findViewById(R.id.picker_title);
            TextView meta = convertView.findViewById(R.id.picker_meta);
            boolean existing = pickerExisting.contains(v.key());
            check.setChecked(existing || pickerSelected.contains(v.key()));
            check.setEnabled(!existing);
            title.setText(v.title);
            String m = VideoItem.formatDuration(v.durationMs)
                    + "  •  " + VideoItem.formatSize(v.sizeBytes);
            if (existing) m += "  •  Already in playlist";
            meta.setText(m);
            convertView.setAlpha(existing ? 0.55f : 1f);
            return convertView;
        }
    }

    // ------------------------------------------------------------------
    // NETWORK tab
    // ------------------------------------------------------------------

    private void setupNetwork() {
        urlInput = findViewById(R.id.url_input);
        urlHistoryList = findViewById(R.id.url_history);
        urlEmpty = findViewById(R.id.url_empty);
        urlAdapter = new UrlAdapter();
        urlHistoryList.setAdapter(urlAdapter);
        styleList(urlHistoryList);

        findViewById(R.id.btn_url_play).setOnClickListener(v -> {
            String url = urlInput.getText().toString().trim();
            playUrl(url);
        });
        findViewById(R.id.btn_share_wifi).setOnClickListener(v ->
                startActivity(new Intent(this, ShareActivity.class)));
        urlHistoryList.setOnItemClickListener((parent, view, position, id) -> {
            VyronDb.UrlEntry entry = db.getUrlHistory().get(position);
            playUrl(entry.url);
        });
        urlHistoryList.setOnItemLongClickListener((parent, view, position, id) -> {
            VyronDb.UrlEntry entry = db.getUrlHistory().get(position);
            new AlertDialog.Builder(this)
                    .setTitle("Remove from history?")
                    .setMessage(entry.url)
                    .setPositiveButton("Remove", (d, w) -> {
                        db.deleteUrlHistory(entry.url);
                        refreshUrlHistory();
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
            return true;
        });
    }

    private void playUrl(String url) {
        if (url == null || url.isEmpty()) {
            Toast.makeText(this, "Enter a video URL first", Toast.LENGTH_SHORT).show();
            return;
        }
        String lower = url.toLowerCase(Locale.US);
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            Toast.makeText(this, "URL must start with http:// or https://",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        db.addUrlHistory(url);
        refreshUrlHistory();
        ArrayList<String> keys = new ArrayList<>(Collections.singletonList(url));
        ArrayList<String> uris = new ArrayList<>(Collections.singletonList(url));
        ArrayList<String> titles = new ArrayList<>(Collections.singletonList(url));
        long[] ids = {-1};
        launchPlayer(keys, uris, titles, ids, 0);
    }

    private void refreshUrlHistory() {
        if (urlAdapter == null) return;
        urlAdapter.notifyDataSetChanged();
        boolean empty = db.getUrlHistory().isEmpty();
        urlEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
        urlHistoryList.setVisibility(empty ? View.GONE : View.VISIBLE);
    }

    private class UrlAdapter extends BaseAdapter {
        @Override public int getCount() { return db.getUrlHistory().size(); }
        @Override public Object getItem(int position) { return db.getUrlHistory().get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            if (convertView == null) {
                convertView = getLayoutInflater().inflate(R.layout.item_url, parent, false);
            }
            VyronDb.UrlEntry entry = db.getUrlHistory().get(position);
            TextView urlText = convertView.findViewById(R.id.url_text);
            TextView dateText = convertView.findViewById(R.id.url_date);
            urlText.setText(entry.url);
            dateText.setText("Last played "
                    + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                    .format(new Date(entry.lastPlayed)));
            return convertView;
        }
    }

    // ------------------------------------------------------------------
    // Saved servers (2.4): FTP / WebDAV, browsed by ServerBrowseActivity
    // ------------------------------------------------------------------

    private void setupServers() {
        serverList = findViewById(R.id.server_list);
        serverEmpty = findViewById(R.id.server_empty);
        serverAdapter = new ServerAdapter();
        serverList.setAdapter(serverAdapter);
        styleList(serverList);

        findViewById(R.id.btn_add_server).setOnClickListener(
                v -> showServerDialog(null));
        serverList.setOnItemClickListener((parent, view, position, id) -> {
            VyronDb.Server s = db.getServers().get(position);
            Intent intent = new Intent(this, ServerBrowseActivity.class);
            intent.putExtra(ServerBrowseActivity.EXTRA_SERVER_ID, s.id);
            startActivity(intent);
        });
        serverList.setOnItemLongClickListener((parent, view, position, id) -> {
            final VyronDb.Server s = db.getServers().get(position);
            new AlertDialog.Builder(this)
                    .setTitle(s.name)
                    .setItems(new String[]{"Open", "Edit", "Delete"},
                            (dialog, which) -> {
                                if (which == 0) {
                                    Intent intent = new Intent(this,
                                            ServerBrowseActivity.class);
                                    intent.putExtra(ServerBrowseActivity
                                            .EXTRA_SERVER_ID, s.id);
                                    startActivity(intent);
                                } else if (which == 1) {
                                    showServerDialog(s);
                                } else {
                                    new AlertDialog.Builder(this)
                                            .setTitle("Delete server?")
                                            .setMessage(s.name)
                                            .setPositiveButton("Delete",
                                                    (d, w) -> {
                                                        db.deleteServer(s.id);
                                                        refreshServers();
                                                    })
                                            .setNegativeButton("Cancel", null)
                                            .show();
                                }
                            })
                    .show();
            return true;
        });
        refreshServers();
    }

    private void refreshServers() {
        if (serverAdapter == null) return;
        serverAdapter.notifyDataSetChanged();
        boolean empty = db.getServers().isEmpty();
        serverEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
        serverList.setVisibility(empty ? View.GONE : View.VISIBLE);
        if (!empty) capServerListHeight();
    }

    /** Keeps the (non-scrolling) Network tab compact: at most ~3 rows. */
    private void capServerListHeight() {
        int count = Math.min(serverAdapter.getCount(), 3);
        if (count == 0) return;
        View child = serverAdapter.getView(0, null, serverList);
        child.measure(View.MeasureSpec.makeMeasureSpec(
                        serverList.getWidth(), View.MeasureSpec.AT_MOST),
                View.MeasureSpec.UNSPECIFIED);
        int row = child.getMeasuredHeight();
        ViewGroup.LayoutParams lp = serverList.getLayoutParams();
        int target = row * count + (count - 1);
        if (lp.height != target) {
            lp.height = target;
            serverList.setLayoutParams(lp);
        }
    }

    private class ServerAdapter extends BaseAdapter {
        @Override public int getCount() { return db.getServers().size(); }
        @Override public Object getItem(int position) {
            return db.getServers().get(position);
        }
        @Override public long getItemId(int position) {
            return db.getServers().get(position).id;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            if (convertView == null) {
                convertView = getLayoutInflater()
                        .inflate(R.layout.item_server, parent, false);
            }
            VyronDb.Server s = db.getServers().get(position);
            TextView name = convertView.findViewById(R.id.server_name);
            TextView meta = convertView.findViewById(R.id.server_meta);
            name.setText(s.name);
            String typeLabel;
            if (VyronDb.SERVER_WEBDAV.equals(s.type)) {
                typeLabel = s.secure != 0 ? "WebDAV (HTTPS)" : "WebDAV (HTTP)";
            } else if (VyronDb.SERVER_JELLYFIN.equals(s.type)) {
                typeLabel = s.secure != 0 ? "Jellyfin (HTTPS)" : "Jellyfin";
            } else {
                typeLabel = "FTP";
            }
            meta.setText(typeLabel + " • " + s.host + ":"
                    + s.effectivePort() + " • " + s.basePath);
            return convertView;
        }
    }

    // ------------------------------------------------------------------
    // SMB shares (3.1). The bundled LibVLC carries an SMB client
    // (verified in libvlc.so: smb2 + libdsm access modules), so shares
    // are browsed by SmbActivity and played through the VLC engine.
    // Locations live in prefs (AppSettings.SmbLocation).
    // ------------------------------------------------------------------

    private void setupSmb() {
        smbList = findViewById(R.id.smb_list);
        smbAdapter = new SmbAdapter();
        smbList.setAdapter(smbAdapter);
        styleList(smbList);
        findViewById(R.id.btn_add_smb).setOnClickListener(
                v -> showSmbDialog(null, -1));
        smbList.setOnItemClickListener((parent, view, position, id) -> {
            Intent intent = new Intent(this, SmbActivity.class);
            intent.putExtra(SmbActivity.EXTRA_INDEX, position);
            startActivity(intent);
        });
        smbList.setOnItemLongClickListener((parent, view, position, id) -> {
            showSmbActions(position);
            return true;
        });
        refreshSmb();
    }

    private void refreshSmb() {
        if (smbAdapter == null) return;
        smbAdapter.notifyDataSetChanged();
        boolean empty = AppSettings.smbLocations(this).isEmpty();
        findViewById(R.id.smb_empty).setVisibility(
                empty ? View.VISIBLE : View.GONE);
        smbList.setVisibility(empty ? View.GONE : View.VISIBLE);
    }

    private void showSmbActions(final int index) {
        final List<AppSettings.SmbLocation> locations =
                AppSettings.smbLocations(this);
        if (index < 0 || index >= locations.size()) return;
        new AlertDialog.Builder(this)
                .setTitle(locations.get(index).displayName())
                .setItems(new String[]{"Edit", "Delete"}, (dialog, which) -> {
                    if (which == 0) {
                        showSmbDialog(locations.get(index), index);
                    } else {
                        locations.remove(index);
                        AppSettings.setSmbLocations(this, locations);
                        refreshSmb();
                    }
                })
                .show();
    }

    private void showSmbDialog(final AppSettings.SmbLocation existing,
                               final int editIndex) {
        final boolean editing = existing != null;
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        form.setPadding(pad, pad / 2, pad, 0);
        final EditText hostIn = serverField(form, "Host (e.g. 192.168.1.10)",
                editing ? existing.host : null, false);
        final EditText pathIn = serverField(form, "Share / path (e.g. Videos)",
                editing ? existing.path : null, false);
        final EditText userIn = serverField(form, "Username (optional)",
                editing ? existing.username : null, false);
        final EditText passIn = serverField(form, "Password (optional)",
                editing ? existing.password : null, false);
        passIn.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        final EditText domainIn = serverField(form, "Domain (optional)",
                editing ? existing.domain : null, false);
        new AlertDialog.Builder(this)
                .setTitle(editing ? "Edit SMB share" : "Add SMB share")
                .setView(form)
                .setPositiveButton("Save", (dialog, which) -> {
                    String host = hostIn.getText().toString().trim();
                    if (host.isEmpty()) {
                        Toast.makeText(this, "Host cannot be empty",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    AppSettings.SmbLocation loc = new AppSettings.SmbLocation();
                    loc.host = host;
                    loc.path = pathIn.getText().toString().trim();
                    loc.username = userIn.getText().toString().trim();
                    loc.password = passIn.getText().toString();
                    loc.domain = domainIn.getText().toString().trim();
                    List<AppSettings.SmbLocation> locations =
                            AppSettings.smbLocations(this);
                    if (editing) {
                        locations.set(editIndex, loc);
                    } else {
                        locations.add(loc);
                    }
                    AppSettings.setSmbLocations(this, locations);
                    refreshSmb();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private class SmbAdapter extends BaseAdapter {
        @Override public int getCount() {
            return AppSettings.smbLocations(MainActivity.this).size();
        }
        @Override public Object getItem(int position) {
            return AppSettings.smbLocations(MainActivity.this).get(position);
        }
        @Override public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            if (convertView == null) {
                convertView = getLayoutInflater()
                        .inflate(R.layout.item_server, parent, false);
            }
            AppSettings.SmbLocation loc =
                    AppSettings.smbLocations(MainActivity.this).get(position);
            TextView name = convertView.findViewById(R.id.server_name);
            TextView meta = convertView.findViewById(R.id.server_meta);
            name.setText(loc.displayName());
            meta.setText("SMB • " + loc.rootUrl()
                    + (loc.username != null && !loc.username.isEmpty()
                            ? " • " + loc.username : ""));
            return convertView;
        }
    }

    // ------------------------------------------------------------------
    // MUSIC tab (3.1): MediaStore.Audio scanned WITHOUT any MIME
    // filter, so every indexed audio file appears (MP3, FLAC, APE,
    // WAV, M4A, …). Playback goes through PlayerActivity's generic
    // queue extras; the player shows its vinyl Music UI for
    // audio-only items. Long-press opens the same file operations
    // as videos (rename / share / info / delete via the shared
    // VideoItem-typed flows).
    // ------------------------------------------------------------------

    private void setupMusic() {
        musicList = findViewById(R.id.music_list);
        musicEmpty = findViewById(R.id.music_empty);
        musicAdapter = new MusicAdapter();
        musicList.setAdapter(musicAdapter);
        styleList(musicList);
        EditText musicSearch = findViewById(R.id.music_search);
        musicSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                musicQuery = s.toString().trim();
                refreshMusicList();
            }
            @Override public void afterTextChanged(Editable s) { }
        });
        musicList.setOnItemClickListener((parent, view, position, id) ->
                playAudioQueue(musicAdapter.itemAt(position)));
        musicList.setOnItemLongClickListener((parent, view, position, id) -> {
            showAudioMenu(musicAdapter.itemAt(position));
            return true;
        });
    }

    private void loadAudio() {
        if (!hasAudioPermission()) {
            refreshMusicList();
            return;
        }
        new Thread(() -> {
            final List<AudioItem> items = queryAudio();
            runOnUiThread(() -> {
                allAudio.clear();
                allAudio.addAll(items);
                refreshMusicList();
            });
        }).start();
    }

    /** Unfiltered MediaStore.Audio scan (no MIME selection). */
    private List<AudioItem> queryAudio() {
        List<AudioItem> out = new ArrayList<>();
        Uri collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        String[] projection = {
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.SIZE,
                MediaStore.Audio.Media.DATA,
                MediaStore.Audio.Media.DATE_ADDED
        };
        try (Cursor cursor = getContentResolver().query(collection, projection,
                null, null, MediaStore.Audio.Media.DATE_ADDED + " DESC")) {
            if (cursor == null) return out;
            int idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID);
            int titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE);
            int artistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST);
            int durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION);
            int sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE);
            int dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA);
            int addedCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED);
            while (cursor.moveToNext()) {
                long id = cursor.getLong(idCol);
                String title = cursor.getString(titleCol);
                String artist = artistCol >= 0 ? cursor.getString(artistCol) : null;
                long dur = cursor.isNull(durCol) ? 0 : cursor.getLong(durCol);
                long size = cursor.isNull(sizeCol) ? 0 : cursor.getLong(sizeCol);
                String path = dataCol >= 0 && !cursor.isNull(dataCol)
                        ? cursor.getString(dataCol) : null;
                long added = addedCol >= 0 && !cursor.isNull(addedCol)
                        ? cursor.getLong(addedCol) : 0;
                if (title == null || title.isEmpty()) {
                    title = path != null
                            ? path.substring(path.lastIndexOf('/') + 1) : "Audio";
                }
                Uri uri = ContentUris.withAppendedId(collection, id);
                out.add(new AudioItem(id, title, artist, dur, size, uri, path, added));
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private List<AudioItem> musicFiltered() {
        if (musicQuery.isEmpty()) return new ArrayList<>(allAudio);
        String q = musicQuery.toLowerCase(Locale.US);
        List<AudioItem> out = new ArrayList<>();
        for (AudioItem a : allAudio) {
            if ((a.title != null && a.title.toLowerCase(Locale.US).contains(q))
                    || (a.artist != null
                            && a.artist.toLowerCase(Locale.US).contains(q))) {
                out.add(a);
            }
        }
        return out;
    }

    private void refreshMusicList() {
        if (musicAdapter == null) return;
        musicAdapter.notifyDataSetChanged();
        boolean empty = musicAdapter.getCount() == 0;
        musicEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
        musicEmpty.setText(!hasAudioPermission()
                ? "Music needs audio permission — it will be requested "
                        + "when you open this tab."
                : musicQuery.isEmpty()
                        ? "No music found on this device."
                        : "No music matches your search.");
        musicList.setVisibility(empty ? View.GONE : View.VISIBLE);
    }

    private void playAudioQueue(AudioItem start) {
        List<AudioItem> items = musicFiltered();
        int index = Math.max(0, items.indexOf(start));
        ArrayList<String> paths = new ArrayList<>();
        ArrayList<String> uris = new ArrayList<>();
        ArrayList<String> titles = new ArrayList<>();
        long[] ids = new long[items.size()];
        for (int i = 0; i < items.size(); i++) {
            AudioItem a = items.get(i);
            paths.add(a.path != null ? a.path : a.uri.toString());
            uris.add(a.uri.toString());
            titles.add(a.title);
            ids[i] = a.id;
        }
        Intent intent = new Intent(this, PlayerActivity.class);
        intent.putStringArrayListExtra(PlayerActivity.EXTRA_PATHS, paths);
        intent.putStringArrayListExtra(PlayerActivity.EXTRA_URIS, uris);
        intent.putStringArrayListExtra(PlayerActivity.EXTRA_TITLES, titles);
        intent.putExtra(PlayerActivity.EXTRA_IDS, ids);
        intent.putExtra(PlayerActivity.EXTRA_INDEX, index);
        startActivity(intent);
    }

    /** File operations for a song — the same flows as for videos. */
    private void showAudioMenu(final AudioItem a) {
        final VideoItem v = new VideoItem(a.id, a.title, a.durationMs,
                a.sizeBytes, 0, 0, a.uri, a.path, a.dateAddedSec);
        final boolean hasFile = a.path != null && !a.path.isEmpty();
        List<String> labels = new ArrayList<>();
        labels.add("Play");
        if (hasFile) labels.add("Rename…");
        labels.add("Share");
        labels.add("File info");
        if (hasFile) labels.add("Delete");
        new AlertDialog.Builder(this)
                .setTitle(a.title)
                .setItems(labels.toArray(new String[0]), (dialog, which) -> {
                    String choice = labels.get(which);
                    switch (choice) {
                        case "Play":
                            playAudioQueue(a);
                            break;
                        case "Rename…":
                            showRenameDialog(v);
                            break;
                        case "Share":
                            shareVideo(v);
                            break;
                        case "File info":
                            showFileInfo(v);
                            break;
                        case "Delete":
                            confirmDelete(v);
                            break;
                        default:
                            break;
                    }
                })
                .show();
    }

    private class MusicAdapter extends BaseAdapter {
        @Override public int getCount() { return musicFiltered().size(); }
        @Override public Object getItem(int position) { return itemAt(position); }
        @Override public long getItemId(int position) { return itemAt(position).id; }

        AudioItem itemAt(int position) {
            return musicFiltered().get(position);
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            if (convertView == null) {
                convertView = getLayoutInflater()
                        .inflate(R.layout.item_video, parent, false);
            }
            AudioItem a = itemAt(position);
            ImageView thumb = convertView.findViewById(R.id.thumb);
            TextView title = convertView.findViewById(R.id.title);
            TextView meta = convertView.findViewById(R.id.meta);
            TextView favStar = convertView.findViewById(R.id.fav_star);
            TextView newBadge = convertView.findViewById(R.id.new_badge);
            android.widget.ProgressBar progress =
                    convertView.findViewById(R.id.row_progress);
            CheckBox check = convertView.findViewById(R.id.row_check);
            thumb.setImageResource(R.drawable.ic_audio_track);
            thumb.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            title.setText(a.title);
            StringBuilder sb = new StringBuilder();
            if (a.artist != null && !a.artist.isEmpty()
                    && !"<unknown>".equals(a.artist)) {
                sb.append(a.artist).append("  •  ");
            }
            sb.append(VideoItem.formatDuration(a.durationMs));
            sb.append("  •  ").append(VideoItem.formatSize(a.sizeBytes));
            meta.setText(sb.toString());
            favStar.setVisibility(View.GONE);
            newBadge.setVisibility(View.GONE);
            progress.setVisibility(View.GONE);
            check.setVisibility(View.GONE);
            return convertView;
        }
    }

    /** Add / edit server form. Every field maps to the servers table. */
    private void showServerDialog(final VyronDb.Server existing) {
        final boolean editing = existing != null;
        final VyronDb.Server s = editing ? existing : new VyronDb.Server();

        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        form.setPadding(pad, pad / 2, pad, 0);

        final EditText nameIn = serverField(form, "Name", s.name, false);
        final Spinner typeIn = new Spinner(this);
        ArrayAdapter<String> typeAdapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item,
                new String[]{"FTP", "WebDAV", "Jellyfin"});
        typeIn.setAdapter(typeAdapter);
        typeIn.setSelection(VyronDb.SERVER_WEBDAV.equals(s.type) ? 1
                : VyronDb.SERVER_JELLYFIN.equals(s.type) ? 2 : 0);
        form.addView(typeIn);
        final EditText hostIn = serverField(form, "Host (e.g. 192.168.1.5)",
                s.host, false);
        final EditText portIn = serverField(form,
                "Port (blank = default)", s.port > 0
                        ? String.valueOf(s.port) : "", true);
        final EditText baseIn = serverField(form,
                "Base path (Jellyfin: URL prefix, usually /)",
                s.basePath, false);
        final EditText userIn = serverField(form,
                "Username (blank = anonymous; required for Jellyfin)",
                s.username, false);
        final EditText passIn = serverField(form, "Password",
                s.password, false);
        passIn.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        final CheckBox httpsIn = new CheckBox(this);
        httpsIn.setText("Use HTTPS (WebDAV / Jellyfin)");
        httpsIn.setChecked(s.secure != 0);
        form.addView(httpsIn);

        new AlertDialog.Builder(this)
                .setTitle(editing ? "Edit server" : "Add server")
                .setView(form)
                .setPositiveButton("Save", (dialog, which) -> {
                    String name = nameIn.getText().toString().trim();
                    String host = hostIn.getText().toString().trim();
                    if (name.isEmpty() || host.isEmpty()) {
                        Toast.makeText(this, "Name and host are required",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    int typePos = typeIn.getSelectedItemPosition();
                    String newType = typePos == 1 ? VyronDb.SERVER_WEBDAV
                            : typePos == 2 ? VyronDb.SERVER_JELLYFIN
                            : VyronDb.SERVER_FTP;
                    String newUser = userIn.getText().toString().trim();
                    if (VyronDb.SERVER_JELLYFIN.equals(newType)
                            && newUser.isEmpty()) {
                        Toast.makeText(this,
                                "Jellyfin needs a username to sign in",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    // A Jellyfin sign-in cache is only valid for the
                    // exact connection it was minted on.
                    boolean connectionChanged = !newType.equals(s.type)
                            || !host.equals(s.host)
                            || !newUser.equals(s.username)
                            || !passIn.getText().toString().equals(s.password)
                            || (httpsIn.isChecked() ? 1 : 0) != s.secure;
                    s.name = name;
                    s.type = newType;
                    s.host = host;
                    String portText = portIn.getText().toString().trim();
                    try {
                        s.port = portText.isEmpty()
                                ? 0 : Integer.parseInt(portText);
                    } catch (NumberFormatException e) {
                        s.port = 0;
                    }
                    s.basePath = ServerSource.normalizeBase(
                            baseIn.getText().toString());
                    s.username = newUser;
                    s.password = passIn.getText().toString();
                    s.secure = httpsIn.isChecked() ? 1 : 0;
                    if (VyronDb.SERVER_JELLYFIN.equals(newType)
                            && connectionChanged) {
                        s.token = "";
                        s.remoteUserId = "";
                    }
                    db.saveServer(s);
                    refreshServers();
                    Toast.makeText(this, "Server saved",
                            Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private EditText serverField(LinearLayout form, String hint,
                                 String value, boolean numeric) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setSingleLine(true);
        if (value != null) e.setText(value);
        if (numeric) {
            e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        }
        form.addView(e);
        return e;
    }

    // ------------------------------------------------------------------
    // Mini player (2.4): mirrors the background PlaybackService
    // ------------------------------------------------------------------

    private void setupMiniPlayer() {
        miniPlayer = findViewById(R.id.mini_player);
        miniTitle = findViewById(R.id.mini_title);
        miniToggle = findViewById(R.id.mini_toggle);
        PlaybackService.addListener(miniListener);
        findViewById(R.id.mini_prev).setOnClickListener(
                v -> PlaybackService.previous(this));
        miniToggle.setOnClickListener(v -> PlaybackService.toggle(this));
        findViewById(R.id.mini_next).setOnClickListener(
                v -> PlaybackService.next(this));
        findViewById(R.id.mini_close).setOnClickListener(
                v -> PlaybackService.stop(this));
        miniPlayer.setOnClickListener(v -> reclaimBackgroundPlayback());
        updateMiniPlayer();
    }

    // ------------------------------------------------------------------
    // Floating popup player (3.1): the session PlayerActivity handed
    // off via PopupSession. A single MediaPlayer bound to the popup
    // SurfaceView; expanding reverses the trip through the normal
    // player extras, closing saves the position like the player does.
    // ------------------------------------------------------------------

    private View popupWindow;
    private SurfaceView popupSurface;
    private TextView popupTitle;
    private Button btnPopupPlay;
    private MediaPlayer popupPlayer;
    private float popupDownRawX;
    private float popupDownRawY;
    private float popupStartTransX;
    private float popupStartTransY;
    private boolean popupDragMoved;

    private void setupPopup() {
        popupWindow = findViewById(R.id.popup_window);
        popupSurface = findViewById(R.id.popup_surface);
        popupTitle = findViewById(R.id.popup_title);
        btnPopupPlay = findViewById(R.id.btn_popup_play);
        btnPopupPlay.setOnClickListener(v -> {
            if (popupPlayer == null) return;
            try {
                if (popupPlayer.isPlaying()) {
                    popupPlayer.pause();
                    btnPopupPlay.setText("▶");
                } else {
                    popupPlayer.start();
                    btnPopupPlay.setText("⏸");
                }
            } catch (Exception ignored) {
            }
        });
        findViewById(R.id.btn_popup_close).setOnClickListener(
                v -> closePopup());
        findViewById(R.id.btn_popup_expand).setOnClickListener(
                v -> expandPopup());
        // Drag by the video area; a clean tap there expands.
        popupWindow.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    popupDownRawX = e.getRawX();
                    popupDownRawY = e.getRawY();
                    popupStartTransX = popupWindow.getTranslationX();
                    popupStartTransY = popupWindow.getTranslationY();
                    popupDragMoved = false;
                    return false;
                case MotionEvent.ACTION_MOVE: {
                    float dx = e.getRawX() - popupDownRawX;
                    float dy = e.getRawY() - popupDownRawY;
                    if (Math.abs(dx) > 12 || Math.abs(dy) > 12) {
                        popupDragMoved = true;
                    }
                    if (popupDragMoved) {
                        popupWindow.setTranslationX(popupStartTransX + dx);
                        popupWindow.setTranslationY(popupStartTransY + dy);
                        return true;
                    }
                    return false;
                }
                case MotionEvent.ACTION_UP:
                    // Buttons consume their own touches, so an
                    // unconsumed tap here is the video/title area.
                    if (!popupDragMoved) {
                        expandPopup();
                        return true;
                    }
                    return true;
                default:
                    return false;
            }
        });
        popupSurface.getHolder().addCallback(new SurfaceHolder.Callback() {
            @Override
            public void surfaceCreated(SurfaceHolder holder) {
                startPopupPlayer(holder);
            }

            @Override
            public void surfaceChanged(SurfaceHolder holder, int format,
                                       int width, int height) {
            }

            @Override
            public void surfaceDestroyed(SurfaceHolder holder) {
                // Keep the session (position + play state) so the
                // popup resumes when the surface comes back.
                releasePopupPlayer(true);
            }
        });
    }

    private void maybeStartPopup() {
        if (popupWindow == null || !PopupSession.active
                || popupPlayer != null) {
            return;
        }
        popupWindow.setVisibility(View.VISIBLE);
        popupTitle.setText(PopupSession.titles.get(PopupSession.index));
        btnPopupPlay.setText(PopupSession.playing ? "⏸" : "▶");
        // If the surface already exists, surfaceCreated fires when
        // the callback was added in setupPopup only for future
        // creations; kick the player directly when possible.
        if (popupSurface.getHolder().getSurface() != null
                && popupSurface.getHolder().getSurface().isValid()) {
            startPopupPlayer(popupSurface.getHolder());
        }
    }

    private void startPopupPlayer(SurfaceHolder holder) {
        if (popupPlayer != null || !PopupSession.active
                || popupWindow.getVisibility() != View.VISIBLE) {
            return;
        }
        try {
            popupPlayer = new MediaPlayer();
            popupPlayer.setDataSource(this,
                    Uri.parse(PopupSession.uris.get(PopupSession.index)));
            popupPlayer.setDisplay(holder);
            popupPlayer.setOnPreparedListener(mp -> {
                try {
                    if (PopupSession.positionMs > 0) {
                        mp.seekTo((int) PopupSession.positionMs);
                    }
                    if (PopupSession.speed != 1.0f) {
                        mp.setPlaybackParams(new android.media.PlaybackParams()
                                .setSpeed(PopupSession.speed));
                    }
                } catch (Exception ignored) {
                }
                if (PopupSession.playing) {
                    mp.start();
                }
                btnPopupPlay.setText(mp.isPlaying() ? "⏸" : "▶");
            });
            popupPlayer.setOnCompletionListener(
                    mp -> btnPopupPlay.setText("▶"));
            popupPlayer.setOnErrorListener((mp, what, extra) -> {
                Toast.makeText(this, "Popup couldn't play this file",
                        Toast.LENGTH_SHORT).show();
                closePopup();
                return true;
            });
            popupPlayer.prepareAsync();
        } catch (Exception e) {
            releasePopupPlayer(false);
        }
    }

    /** Releases the popup player; keepSession snapshots position and
     *  play state back into PopupSession for a later restart. */
    private void releasePopupPlayer(boolean keepSession) {
        if (popupPlayer == null) return;
        try {
            if (keepSession && PopupSession.active) {
                PopupSession.positionMs = popupPlayer.getCurrentPosition();
                PopupSession.playing = popupPlayer.isPlaying();
            }
        } catch (Exception ignored) {
        }
        try {
            popupPlayer.release();
        } catch (Exception ignored) {
        }
        popupPlayer = null;
    }

    /** ✕: stop playback, save the position like the player, dismiss. */
    private void closePopup() {
        if (popupPlayer != null && PopupSession.active) {
            try {
                int pos = popupPlayer.getCurrentPosition();
                int dur = popupPlayer.getDuration();
                String path = PopupSession.paths.get(PopupSession.index);
                if (pos > 5000 && dur > 0 && pos < dur - 5000
                        && path != null && !path.contains("://")) {
                    db.savePosition(path, pos, dur);
                }
            } catch (Exception ignored) {
            }
        }
        releasePopupPlayer(false);
        PopupSession.clear();
        if (popupWindow != null) popupWindow.setVisibility(View.GONE);
    }

    /** Expand: hand the session back to the full player. */
    private void expandPopup() {
        if (!PopupSession.active) return;
        releasePopupPlayer(true);
        Intent intent = new Intent(this, PlayerActivity.class);
        intent.putStringArrayListExtra(PlayerActivity.EXTRA_PATHS,
                PopupSession.paths);
        intent.putStringArrayListExtra(PlayerActivity.EXTRA_URIS,
                PopupSession.uris);
        intent.putStringArrayListExtra(PlayerActivity.EXTRA_TITLES,
                PopupSession.titles);
        intent.putExtra(PlayerActivity.EXTRA_IDS, PopupSession.ids);
        intent.putExtra(PlayerActivity.EXTRA_INDEX, PopupSession.index);
        intent.putExtra(PlayerActivity.EXTRA_START_POS,
                PopupSession.positionMs);
        popupWindow.setVisibility(View.GONE);
        PopupSession.clear();
        startActivity(intent);
    }

    private void updateMiniPlayer() {
        if (miniPlayer == null) return;
        PlaybackService.Session s = PlaybackService.session();
        if (!PlaybackService.isActive() || s == null) {
            miniPlayer.setVisibility(View.GONE);
            return;
        }
        miniPlayer.setVisibility(View.VISIBLE);
        miniTitle.setText(s.title());
        miniToggle.setText(PlaybackService.isPlaying() ? "Pause" : "Play");
    }

    /**
     * Tapping the mini player reopens the full player on the same
     * queue item at the service's position; the service stops first,
     * so the audio never doubles.
     */
    private void reclaimBackgroundPlayback() {
        PlaybackService.Session s = PlaybackService.session();
        if (s == null) return;
        int position = PlaybackService.currentPosition();
        int index = s.index;
        ArrayList<String> keys = new ArrayList<>(s.keys);
        ArrayList<String> uris = new ArrayList<>(s.uris);
        ArrayList<String> titles = new ArrayList<>(s.titles);
        long[] ids = new long[s.ids.size()];
        for (int i = 0; i < ids.length; i++) ids[i] = s.ids.get(i);
        PlaybackService.stop(this);
        Intent intent = new Intent(this, PlayerActivity.class);
        intent.putStringArrayListExtra(PlayerActivity.EXTRA_PATHS, keys);
        intent.putStringArrayListExtra(PlayerActivity.EXTRA_URIS, uris);
        intent.putStringArrayListExtra(PlayerActivity.EXTRA_TITLES, titles);
        intent.putExtra(PlayerActivity.EXTRA_IDS, ids);
        intent.putExtra(PlayerActivity.EXTRA_INDEX, index);
        intent.putExtra(PlayerActivity.EXTRA_START_POS, (long) position);
        intent.putExtra(PlayerActivity.EXTRA_URI, uris.get(index));
        intent.putExtra(PlayerActivity.EXTRA_TITLE, titles.get(index));
        intent.putExtra(PlayerActivity.EXTRA_ID, ids[index]);
        startActivity(intent);
    }

    // ------------------------------------------------------------------
    // SETTINGS tab
    // ------------------------------------------------------------------

    private void setupSettings() {
        valTheme = findViewById(R.id.val_theme);
        valAccent = findViewById(R.id.val_accent);
        valSpeed = findViewById(R.id.val_speed);
        valSeek = findViewById(R.id.val_seek);
        valAutoplay = findViewById(R.id.val_autoplay);
        valResume = findViewById(R.id.val_resume);
        valApplock = findViewById(R.id.val_applock);
        valTabs = findViewById(R.id.val_tabs);
        valSeason = findViewById(R.id.val_season);
        valBgplay = findViewById(R.id.val_bgplay);

        findViewById(R.id.row_season).setOnClickListener(v -> {
            String current = AppSettings.seasonChoice(this);
            int checked = 0;
            for (int i = 0; i < AppSettings.SEASON_KEYS.length; i++) {
                if (AppSettings.SEASON_KEYS[i].equals(current)) checked = i;
            }
            new AlertDialog.Builder(this)
                    .setTitle("Season effects")
                    .setSingleChoiceItems(AppSettings.SEASON_LABELS, checked,
                            (dialog, which) -> {
                                AppSettings.setSeasonChoice(this,
                                        AppSettings.SEASON_KEYS[which]);
                                dialog.dismiss();
                                applySeasonEffects();
                                refreshSettingsValues();
                            })
                    .setNegativeButton("Cancel", null)
                    .show();
        });

        findViewById(R.id.row_bgplay).setOnClickListener(v -> {
            AppSettings.setBackgroundPlay(this,
                    !AppSettings.backgroundPlay(this));
            refreshSettingsValues();
        });

        findViewById(R.id.row_theme).setOnClickListener(v -> {
            boolean light = AppSettings.isLightTheme(this);
            new AlertDialog.Builder(this)
                    .setTitle("Theme")
                    .setSingleChoiceItems(new String[]{"Dark", "Light"}, light ? 1 : 0,
                            (dialog, which) -> {
                                AppSettings.setLightTheme(this, which == 1);
                                dialog.dismiss();
                                recreate();
                            })
                    .setNegativeButton("Cancel", null)
                    .show();
        });

        findViewById(R.id.row_accent).setOnClickListener(v -> {
            final String[] keys = {AppSettings.ACCENT_PURPLE,
                    AppSettings.ACCENT_BLUE, AppSettings.ACCENT_CYAN};
            final String[] labels = {"Purple", "Blue", "Cyan"};
            int checked = 2; // Cyan
            for (int i = 0; i < keys.length; i++) {
                if (keys[i].equals(AppSettings.accent(this))) checked = i;
            }
            new AlertDialog.Builder(this)
                    .setTitle("Accent color")
                    .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                        AppSettings.setAccent(this, keys[which]);
                        dialog.dismiss();
                        recreate();
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        });

        findViewById(R.id.row_speed).setOnClickListener(v -> {
            float current = AppSettings.defaultSpeed(this);
            String[] labels = new String[AppSettings.SETTING_SPEEDS.length];
            int checked = 2; // 1.0x
            for (int i = 0; i < labels.length; i++) {
                labels[i] = formatSpeed(AppSettings.SETTING_SPEEDS[i]) + "×";
                if (AppSettings.SETTING_SPEEDS[i] == current) checked = i;
            }
            new AlertDialog.Builder(this)
                    .setTitle("Default playback speed")
                    .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                        AppSettings.setDefaultSpeed(this, AppSettings.SETTING_SPEEDS[which]);
                        dialog.dismiss();
                        refreshSettingsValues();
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        });

        findViewById(R.id.row_seek).setOnClickListener(v -> {
            int current = AppSettings.seekSeconds(this);
            String[] labels = new String[AppSettings.SETTING_SEEKS.length];
            int checked = 1; // 10s
            for (int i = 0; i < labels.length; i++) {
                labels[i] = AppSettings.SETTING_SEEKS[i] + " seconds";
                if (AppSettings.SETTING_SEEKS[i] == current) checked = i;
            }
            new AlertDialog.Builder(this)
                    .setTitle("Seek duration")
                    .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                        AppSettings.setSeekSeconds(this, AppSettings.SETTING_SEEKS[which]);
                        dialog.dismiss();
                        refreshSettingsValues();
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        });

        findViewById(R.id.row_autoplay).setOnClickListener(v -> {
            boolean next = !AppSettings.autoPlayNext(this);
            AppSettings.setAutoPlayNext(this, next);
            refreshSettingsValues();
        });

        findViewById(R.id.row_resume).setOnClickListener(v -> {
            boolean resume = AppSettings.resumeEnabled(this);
            new AlertDialog.Builder(this)
                    .setTitle("Resume mode")
                    .setSingleChoiceItems(
                            new String[]{"Resume where I left off", "Always from start"},
                            resume ? 0 : 1,
                            (dialog, which) -> {
                                AppSettings.setResumeEnabled(this, which == 0);
                                dialog.dismiss();
                                refreshSettingsValues();
                            })
                    .setNegativeButton("Cancel", null)
                    .show();
        });

        findViewById(R.id.row_share).setOnClickListener(v ->
                startActivity(new Intent(this, ShareActivity.class)));

        findViewById(R.id.row_applock).setOnClickListener(v ->
                showAppLockDialog());

        findViewById(R.id.row_tabs).setOnClickListener(v -> {
            final String[] labels = {"Folders", "Playlists", "Network", "Music"};
            final boolean[] checked = {
                    AppSettings.showFoldersTab(this),
                    AppSettings.showPlaylistsTab(this),
                    AppSettings.showNetworkTab(this),
                    AppSettings.showMusicTab(this)};
            new AlertDialog.Builder(this)
                    .setTitle("Visible tabs")
                    .setMultiChoiceItems(labels, checked,
                            (dialog, which, isChecked) ->
                                    checked[which] = isChecked)
                    .setPositiveButton("Apply", (dialog, which) -> {
                        AppSettings.setShowFoldersTab(this, checked[0]);
                        AppSettings.setShowPlaylistsTab(this, checked[1]);
                        AppSettings.setShowNetworkTab(this, checked[2]);
                        AppSettings.setShowMusicTab(this, checked[3]);
                        applyTabVisibility();
                        refreshSettingsValues();
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        });

        findViewById(R.id.row_clear).setOnClickListener(v ->
                new AlertDialog.Builder(this)
                        .setTitle("Clear playback history?")
                        .setMessage("Saved positions, play counts and Continue "
                                + "Watching will be cleared. Favorites are kept.")
                        .setPositiveButton("Clear", (d, w) -> {
                            db.clearHistory();
                            afterDataChange();
                            Toast.makeText(this, "Playback history cleared",
                                    Toast.LENGTH_SHORT).show();
                        })
                        .setNegativeButton("Cancel", null)
                        .show());

        findViewById(R.id.row_export).setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("application/json");
            intent.putExtra(Intent.EXTRA_TITLE, "vyron-backup.json");
            try {
                startActivityForResult(intent, REQ_EXPORT_DOC);
            } catch (Exception e) {
                Toast.makeText(this, "No file manager available",
                        Toast.LENGTH_SHORT).show();
            }
        });

        findViewById(R.id.row_import).setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("application/json");
            try {
                startActivityForResult(intent, REQ_IMPORT_DOC);
            } catch (Exception e) {
                Toast.makeText(this, "No file manager available",
                        Toast.LENGTH_SHORT).show();
            }
        });

        findViewById(R.id.row_about).setOnClickListener(v -> {
            String version = "?";
            try {
                version = getPackageManager()
                        .getPackageInfo(getPackageName(), 0).versionName;
            } catch (Exception ignored) {
            }
            new AlertDialog.Builder(this)
                    .setTitle("About")
                    .setMessage("VYRON\nVersion " + version + "\n"
                            + "Package: io.github.dipu69_star.vyron\n\n"
                            + "A native Android video player. Your videos and "
                            + "playback data never leave your device.")
                    .setPositiveButton("OK", null)
                    .show();
        });

        findViewById(R.id.row_update).setOnClickListener(v ->
                UpdateChecker.checkAsync(this, result -> {
                    if (isFinishing() || isDestroyed()) return;
                    switch (result.status) {
                        case UPDATE_AVAILABLE:
                            showUpdateDialog(result);
                            break;
                        case UP_TO_DATE:
                            Toast.makeText(this, "You're on the latest version",
                                    Toast.LENGTH_SHORT).show();
                            break;
                        default:
                            Toast.makeText(this, "Update check failed — "
                                            + "check your connection and try again",
                                    Toast.LENGTH_LONG).show();
                            break;
                    }
                }));

        refreshSettingsValues();
    }

    /** Dialog shown when GitHub has a newer VYRON release than this build. */
    private void showUpdateDialog(UpdateChecker.Result result) {
        String message = "VYRON " + result.latestVersion + " is available.";
        if (result.notes != null && !result.notes.isEmpty()) {
            message += "\n\n" + result.notes;
        }
        new AlertDialog.Builder(this)
                .setTitle("Update available")
                .setMessage(message)
                .setPositiveButton("Download", (d, w) -> {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW,
                                Uri.parse(result.downloadUrl)));
                    } catch (Exception e) {
                        Toast.makeText(this, "Could not open the download link",
                                Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Later", null)
                .show();
    }

    /** Applies the season-effects choice to the overlay at once. */
    private void applySeasonEffects() {
        if (seasonOverlay == null) return;
        seasonOverlay.setMode(AppSettings.seasonEffective(this));
        seasonOverlay.start();
    }

    private void refreshSettingsValues() {
        if (valTheme == null) return;
        valTheme.setText(AppSettings.isLightTheme(this) ? "Light" : "Dark");
        if (valSeason != null) {
            String choice = AppSettings.seasonChoice(this);
            if (AppSettings.SEASON_AUTO.equals(choice)) {
                boolean winter = AppSettings.SEASON_WINTER.equals(
                        AppSettings.seasonEffective(this));
                valSeason.setText(winter
                        ? "Auto — Winter (snow) right now"
                        : "Auto — Summer (embers) right now");
            } else if (AppSettings.SEASON_WINTER.equals(choice)) {
                valSeason.setText("Winter — falling snow");
            } else if (AppSettings.SEASON_SUMMER.equals(choice)) {
                valSeason.setText("Summer — rising embers");
            } else {
                valSeason.setText("Off");
            }
        }
        if (valBgplay != null) {
            valBgplay.setText(AppSettings.backgroundPlay(this)
                    ? "On — leaving the player keeps the audio playing"
                    : "Off — leaving the player pauses");
        }
        if (valAccent != null) valAccent.setText(AppSettings.accentLabel(this));
        valSpeed.setText(formatSpeed(AppSettings.defaultSpeed(this)) + "×");
        valSeek.setText(AppSettings.seekSeconds(this)
                + " seconds — for double-tap and the skip buttons");
        valAutoplay.setText(AppSettings.autoPlayNext(this) ? "On" : "Off");
        valResume.setText(AppSettings.resumeEnabled(this)
                ? "Resume where I left off" : "Always from start");
        if (valApplock != null) {
            if (!AppSettings.hasPin(this)) {
                valApplock.setText("Off — no PIN set");
            } else if (AppSettings.lockEnabled(this)) {
                valApplock.setText("On — PIN set, locks on start");
            } else {
                valApplock.setText("PIN set — lock on start is off");
            }
        }
        if (valTabs != null) {
            List<String> shown = new ArrayList<>();
            if (AppSettings.showFoldersTab(this)) shown.add("Folders");
            if (AppSettings.showPlaylistsTab(this)) shown.add("Playlists");
            if (AppSettings.showNetworkTab(this)) shown.add("Network");
            if (AppSettings.showMusicTab(this)) shown.add("Music");
            if (shown.size() == 3) {
                valTabs.setText("All tabs shown");
            } else if (shown.isEmpty()) {
                valTabs.setText("Only Home and Settings");
            } else {
                StringBuilder sb = new StringBuilder("Shown: ");
                for (int i = 0; i < shown.size(); i++) {
                    if (i > 0) sb.append(", ");
                    sb.append(shown.get(i));
                }
                valTabs.setText(sb.toString());
            }
        }
    }

    // ------------------------------------------------------------------
    // App lock (2.5): set / change / remove PIN, lock-on-start toggle
    // ------------------------------------------------------------------

    private void showAppLockDialog() {
        if (!AppSettings.hasPin(this)) {
            showSetPinDialog();
            return;
        }
        boolean on = AppSettings.lockEnabled(this);
        new AlertDialog.Builder(this)
                .setTitle("App lock")
                .setItems(new String[]{
                        on ? "Turn off lock on start"
                                : "Turn on lock on start",
                        "Change PIN", "Remove PIN"}, (dialog, which) -> {
                    if (which == 0) {
                        AppSettings.setLockEnabled(this, !on);
                        refreshSettingsValues();
                        Toast.makeText(this, !on
                                        ? "App lock is on"
                                        : "Lock on start is off",
                                Toast.LENGTH_SHORT).show();
                    } else if (which == 1) {
                        showChangePinDialog();
                    } else {
                        showRemovePinDialog();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private EditText pinField(LinearLayout form, String hint) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER
                | android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        form.addView(e);
        return e;
    }

    private LinearLayout pinForm() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        form.setPadding(pad, pad / 2, pad, 0);
        return form;
    }

    private void showSetPinDialog() {
        LinearLayout form = pinForm();
        final EditText pinIn = pinField(form, "New PIN (4–6 digits)");
        final EditText confirmIn = pinField(form, "Enter it again");
        new AlertDialog.Builder(this)
                .setTitle("Set app-lock PIN")
                .setView(form)
                .setPositiveButton("Set PIN", (dialog, which) -> {
                    String pin = pinIn.getText().toString();
                    if (!PinLock.isValidPin(pin)) {
                        Toast.makeText(this, "PIN must be 4–6 digits",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (!pin.equals(confirmIn.getText().toString())) {
                        Toast.makeText(this, "PINs do not match",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    AppSettings.setPin(this, pin);
                    refreshSettingsValues();
                    Toast.makeText(this, "App lock is on",
                            Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showChangePinDialog() {
        LinearLayout form = pinForm();
        final EditText currentIn = pinField(form, "Current PIN");
        final EditText pinIn = pinField(form, "New PIN (4–6 digits)");
        final EditText confirmIn = pinField(form, "Enter the new PIN again");
        new AlertDialog.Builder(this)
                .setTitle("Change PIN")
                .setView(form)
                .setPositiveButton("Change", (dialog, which) -> {
                    if (!AppSettings.checkPin(this,
                            currentIn.getText().toString())) {
                        Toast.makeText(this, "Current PIN is wrong",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String pin = pinIn.getText().toString();
                    if (!PinLock.isValidPin(pin)) {
                        Toast.makeText(this, "PIN must be 4–6 digits",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (!pin.equals(confirmIn.getText().toString())) {
                        Toast.makeText(this, "PINs do not match",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    boolean wasEnabled = AppSettings.lockEnabled(this);
                    AppSettings.setPin(this, pin);
                    AppSettings.setLockEnabled(this, wasEnabled);
                    refreshSettingsValues();
                    Toast.makeText(this, "PIN changed",
                            Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showRemovePinDialog() {
        LinearLayout form = pinForm();
        final EditText currentIn = pinField(form, "Current PIN");
        new AlertDialog.Builder(this)
                .setTitle("Remove PIN and turn the lock off?")
                .setView(form)
                .setPositiveButton("Remove", (dialog, which) -> {
                    if (!AppSettings.checkPin(this,
                            currentIn.getText().toString())) {
                        Toast.makeText(this, "Current PIN is wrong",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    AppSettings.clearPin(this);
                    refreshSettingsValues();
                    Toast.makeText(this, "App lock removed",
                            Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static String formatSpeed(float s) {
        if (s == Math.floor(s)) return String.valueOf((int) s) + ".0";
        return String.valueOf(s);
    }

    // ------------------------------------------------------------------
    // Shared video actions
    // ------------------------------------------------------------------

    /** Refreshes everything that depends on play_state after a change. */
    private void afterDataChange() {
        refreshStates();
        rebuildHome();
        folderVideosAdapter.setStates(states);
        folderGridAdapter.setStates(states);
        if (openPlaylistId != Long.MIN_VALUE
                && playlistDetail.getVisibility() == View.VISIBLE) {
            refreshPlaylistDetail();
        } else {
            playlistVideosAdapter.setStates(states);
        }
        refreshPlaylistList();
    }

    /**
     * Long-press menu for a video row: Play, Add to playlist…, Favorite,
     * an optional caller-specific action (e.g. Remove from playlist),
     * Share and File info — every entry functional.
     */
    private void showVideoMenu(final VideoItem v, final List<VideoItem> queue,
                               final String extraLabel, final Runnable extraAction) {
        final boolean isFav = db.isFavorite(v.key());
        VyronDb.State menuState = db.getState(v.key());
        final boolean isWatched = menuState != null && menuState.completed;
        final boolean hasFile = v.path != null && !v.path.isEmpty();
        List<String> labels = new ArrayList<>();
        List<Integer> codes = new ArrayList<>();
        labels.add("Play"); codes.add(0);
        labels.add("Add to playlist…"); codes.add(1);
        labels.add(isFav ? "Remove from favorites" : "Add to favorites"); codes.add(2);
        if (extraLabel != null) { labels.add(extraLabel); codes.add(3); }
        labels.add(isWatched ? "Mark as unwatched" : "Mark as watched"); codes.add(6);
        if (hasFile) { labels.add("Rename…"); codes.add(7); }
        if (hasFile) { labels.add("Copy to folder…"); codes.add(8); }
        labels.add("Share"); codes.add(4);
        labels.add("File info"); codes.add(5);
        if (hasFile) { labels.add("Delete"); codes.add(9); }

        new AlertDialog.Builder(this)
                .setTitle(v.title)
                .setItems(labels.toArray(new String[0]), (dialog, which) -> {
                    switch (codes.get(which)) {
                        case 0:
                            playQueue(queue, queue.indexOf(v));
                            break;
                        case 1:
                            showAddToPlaylistDialog(v);
                            break;
                        case 2:
                            db.setFavorite(v.key(), !isFav);
                            afterDataChange();
                            Toast.makeText(this, !isFav ? "Added to favorites"
                                    : "Removed from favorites", Toast.LENGTH_SHORT).show();
                            break;
                        case 3:
                            if (extraAction != null) extraAction.run();
                            break;
                        case 4:
                            shareVideo(v);
                            break;
                        case 5:
                            showFileInfo(v);
                            break;
                        case 6:
                            if (isWatched) {
                                db.markUnwatched(v.key());
                                Toast.makeText(this, "Marked as unwatched",
                                        Toast.LENGTH_SHORT).show();
                            } else {
                                db.markWatched(v.key());
                                Toast.makeText(this, "Marked as watched",
                                        Toast.LENGTH_SHORT).show();
                            }
                            afterDataChange();
                            break;
                        case 7:
                            showRenameDialog(v);
                            break;
                        case 8:
                            startCopy(v);
                            break;
                        case 9:
                            confirmDelete(v);
                            break;
                        default:
                            break;
                    }
                })
                .show();
    }

    private void showAddToPlaylistDialog(final VideoItem v) {
        final List<VyronDb.Playlist> playlists = db.getPlaylists();
        List<String> labels = new ArrayList<>();
        for (VyronDb.Playlist p : playlists) labels.add(p.name);
        labels.add("+ New playlist");
        new AlertDialog.Builder(this)
                .setTitle("Add to playlist")
                .setItems(labels.toArray(new String[0]), (dialog, which) -> {
                    if (which == playlists.size()) {
                        final EditText input = new EditText(this);
                        input.setHint("Playlist name");
                        input.setSingleLine(true);
                        new AlertDialog.Builder(this)
                                .setTitle("New playlist")
                                .setView(input)
                                .setPositiveButton("Create & add", (d, w) -> {
                                    String name = input.getText().toString().trim();
                                    if (name.isEmpty()) {
                                        Toast.makeText(this, "Name cannot be empty",
                                                Toast.LENGTH_SHORT).show();
                                        return;
                                    }
                                    long id = db.createPlaylist(name);
                                    db.addToPlaylist(id, v.key());
                                    refreshPlaylistList();
                                    Toast.makeText(this, "Added to " + name,
                                            Toast.LENGTH_SHORT).show();
                                })
                                .setNegativeButton("Cancel", null)
                                .show();
                    } else {
                        VyronDb.Playlist p = playlists.get(which);
                        if (db.isInPlaylist(p.id, v.key())) {
                            Toast.makeText(this, "Already in " + p.name,
                                    Toast.LENGTH_SHORT).show();
                        } else {
                            db.addToPlaylist(p.id, v.key());
                            Toast.makeText(this, "Added to " + p.name,
                                    Toast.LENGTH_SHORT).show();
                        }
                        refreshPlaylistList();
                    }
                })
                .show();
    }

    private void shareVideo(VideoItem v) {
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType("video/*");
        share.putExtra(Intent.EXTRA_STREAM, v.uri);
        share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(share, "Share video"));
    }

    private void showFileInfo(VideoItem v) {
        StringBuilder sb = new StringBuilder();
        sb.append("Name: ").append(v.title).append('\n');
        sb.append("Path: ").append(v.path != null ? v.path : v.uri.toString()).append('\n');
        sb.append("Folder: ").append(v.folderName()).append('\n');
        sb.append("Size: ").append(VideoItem.formatSize(v.sizeBytes)).append('\n');
        sb.append("Duration: ").append(VideoItem.formatDuration(v.durationMs)).append('\n');
        if (v.width > 0 && v.height > 0) {
            sb.append("Resolution: ").append(v.width).append("×").append(v.height);
        }
        new AlertDialog.Builder(this)
                .setTitle("File info")
                .setMessage(sb.toString())
                .setPositiveButton("OK", null)
                .show();
    }

    // ------------------------------------------------------------------
    // Player launching
    // ------------------------------------------------------------------

    private void playQueue(List<VideoItem> queue, int index) {
        if (queue == null || queue.isEmpty() || index < 0) return;
        ArrayList<String> keys = new ArrayList<>();
        ArrayList<String> uris = new ArrayList<>();
        ArrayList<String> titles = new ArrayList<>();
        long[] ids = new long[queue.size()];
        for (int i = 0; i < queue.size(); i++) {
            VideoItem v = queue.get(i);
            keys.add(v.key());
            uris.add(v.uri.toString());
            titles.add(v.title);
            ids[i] = v.id;
        }
        launchPlayer(keys, uris, titles, ids, index);
    }

    private void launchPlayer(ArrayList<String> keys, ArrayList<String> uris,
                              ArrayList<String> titles, long[] ids, int index) {
        // Foreground playback takes over: never two audios at once (2.4).
        if (PlaybackService.isActive()) PlaybackService.stop(this);
        Intent i = new Intent(this, PlayerActivity.class);
        i.putStringArrayListExtra(PlayerActivity.EXTRA_PATHS, keys);
        i.putStringArrayListExtra(PlayerActivity.EXTRA_URIS, uris);
        i.putStringArrayListExtra(PlayerActivity.EXTRA_TITLES, titles);
        i.putExtra(PlayerActivity.EXTRA_IDS, ids);
        i.putExtra(PlayerActivity.EXTRA_INDEX, index);
        // Legacy single-item extras, kept for compatibility.
        i.putExtra(PlayerActivity.EXTRA_URI, uris.get(index));
        i.putExtra(PlayerActivity.EXTRA_TITLE, titles.get(index));
        i.putExtra(PlayerActivity.EXTRA_ID, ids[index]);
        startActivity(i);
    }
}
