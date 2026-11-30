package io.github.dipu69_star.vyron;

import android.Manifest;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.ClipboardManager;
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
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.GridView;
import android.widget.ImageButton;
import android.widget.PopupMenu;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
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
 * VYRON library: one activity, bottom-nav tabs.
 *
 *   Home      — (vc21, REX-style) a browser of library GROUPS:
 *               physical folders plus detected series (see
 *               SeriesParser), with a slim Continue Watching strip
 *               on top and a floating resume button. Tapping a
 *               group opens the shared group-detail view. Search
 *               and multi-select reuse the sectioned video list,
 *               collapsed to a single All Videos section.
 *   Playlists — built-in Favorites + user playlists in SQLite,
 *               plus the Auto collections group (Recently added,
 *               Large files, Duplicates, Shorts) whose entries the
 *               old Folders/Home tabs used to carry.
 *   Network   — saved FTP/WebDAV servers (2.4, browsed in
 *               ServerBrowseActivity), plus play a direct http(s)
 *               URL, with stream history.
 *   Music     — the device's audio library (3.1).
 *   Settings  — category pages (3.4, SettingsPages). Every row
 *               works and persists (AppSettings / VyronDb).
 *
 * A mini player bar above the bottom nav mirrors the background
 * PlaybackService (2.4) while it is active.
 */
public class MainActivity extends Activity {

    private static final int REQ_PERMISSION = 42;

    // Tab indices (vc21): the Folders tab was removed — its
    // content is the Home tab now — so the constants were
    // renumbered to a dense 0..4 and the nav/tab arrays shrank to
    // match. Every access goes through these constants (there are
    // no persisted tab indices and no deep links into tabs), so
    // nothing outside this file can observe the change.
    private static final int TAB_HOME = 0;
    private static final int TAB_PLAYLISTS = 1;
    private static final int TAB_NETWORK = 2;
    private static final int TAB_MUSIC = 3;
    private static final int TAB_SETTINGS = 4;

    private static final long FAVORITES_ID = -1;

    // The one section the Home video list still renders (vc21):
    // search results and multi-select, as a single All Videos
    // section. The old Home sections (Continue Watching, Recently
    // Added, Most Played, Favorites, Shorts) live on as the strip,
    // the Playlists tab and the Auto collections.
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
    private final TextView[] navLabels = new TextView[5];
    private final View[] tabViews = new View[5];
    private int currentTab = TAB_HOME;

    /** Silent update check runs once per process, not on every recreate. */
    private static boolean updateCheckRan;

    // Home (vc21): the group browser, the search/selection video
    // list, the Continue Watching strip and the resume FAB.
    private ListView homeList;
    private TextView homeEmpty;
    private SectionAdapter homeAdapter;
    private View homeBrowse;
    private View continueWrap;
    private LinearLayout continueStrip;
    private ListView homeGroupsList;
    private GridView homeGroupsGrid;
    private GroupAdapter groupListAdapter;
    private GroupAdapter groupGridAdapter;
    private ImageButton resumeFab;
    private ImageButton btnBarLayout;

    // Group-detail header (vc24): the Layout icon's menu carries
    // the detail's view toggle and its own sort setting; the
    // detail search filters the open group's videos live.
    private ImageButton btnDetailLayout;
    private View detailSearchRow;
    private EditText detailSearchBox;
    private String detailQuery = "";
    /** The open group's full, unfiltered video list — the detail
     *  search filters a view of this, never the original. */
    private final List<VideoItem> detailVideos = new ArrayList<>();

    // Multi-select (2.1)
    private View selectionBar;
    private TextView selCount;
    // Floating selection action bar (vc22 redesign): the pill at
    // the bottom of the screen that carries Copy / Rename /
    // Playlist / Favourite / Delete while selecting.
    private View selectionActionBar;
    private ImageButton btnSelRename;
    private ImageButton btnSelFav;
    private boolean selecting = false;
    private final Set<String> selectedKeys = new HashSet<>();

    // File operations (2.1)
    private int pendingOp = OP_NONE;
    private VideoItem pendingVideo;
    private String pendingNewName;
    private final ArrayDeque<VideoItem> deleteQueue = new ArrayDeque<>();
    private int deleteDoneCount = 0;
    private int deleteFailCount = 0;
    private final List<VideoItem> copySources = new ArrayList<>();
    private ProgressDialog copyDialog;

    // Group detail (folders / series / collections share the view)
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
    /** Open series group key ("series:<title>", vc21), or null. */
    private String openSeriesKey = null;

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

    // Network (vc23: servers and SMB shares share one unified
    // Local Network list; the storage behind it is unchanged —
    // servers in SQLite, SMB locations in prefs.)
    private EditText urlInput;
    private ImageButton btnUrlAction;
    private ListView urlHistoryList;
    private UrlAdapter urlAdapter;
    private TextView urlEmpty;
    private ListView connectionList;
    private ConnectionAdapter connectionAdapter;
    private View connectionEmpty;
    private static final int REQ_EXPORT_DOC = 1003;
    private static final int REQ_IMPORT_DOC = 1004;
    static final int REQ_PICK_FONT = 1005;

    // Mini player (2.4): mirrors the background PlaybackService
    private View miniPlayer;
    private TextView miniTitle;
    private Button miniToggle;
    private final PlaybackService.Listener miniListener =
            this::updateMiniPlayer;

    // Category-page settings UI (3.4); see SettingsPages.
    private SettingsPages settingsPages;

    // Season effects overlay (2.6) + app-bar search toggle state.
    private SeasonOverlay seasonOverlay;
    private boolean searchShown = true;
    private Drawable navPill;

    private static final int[] NAV_ICONS = {
            R.drawable.ic_nav_home, R.drawable.ic_nav_playlists,
            R.drawable.ic_nav_network, R.drawable.ic_audio_track,
            R.drawable.ic_nav_settings};

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Theme must be chosen before the layout inflates. (3.4:
        // isLightTheme resolves the System default mode too, and
        // the high-contrast overlay turns dark surfaces pure black.)
        boolean light = AppSettings.isLightTheme(this);
        setTheme(light ? R.style.AppThemeLight : R.style.AppTheme);
        super.onCreate(savedInstanceState);
        if (!light && AppSettings.highContrastDark(this)) {
            getTheme().applyStyle(R.style.HighContrastDark, true);
        }
        // Accent overlay (2.1) must land before setContentView
        // inflates. (3.4: it now resolves dynamic colour and the
        // seasonal tint as well — see AppSettings.accentStyleRes.)
        getTheme().applyStyle(AppSettings.accentStyleRes(this), true);
        setContentView(R.layout.activity_main);

        db = new VyronDb(this);

        appBar = findViewById(R.id.app_bar);
        appTitle = findViewById(R.id.app_title);
        searchBox = findViewById(R.id.search_box);
        bottomNav = findViewById(R.id.bottom_nav);
        permissionPanel = findViewById(R.id.permission_panel);

        tabViews[TAB_HOME] = findViewById(R.id.tab_home);
        tabViews[TAB_PLAYLISTS] = findViewById(R.id.tab_playlists);
        tabViews[TAB_NETWORK] = findViewById(R.id.tab_network);
        tabViews[TAB_SETTINGS] = findViewById(R.id.tab_settings);
        tabViews[TAB_MUSIC] = findViewById(R.id.tab_music);

        navLabels[TAB_HOME] = findViewById(R.id.nav_home);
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
        // search field; the gear jumps straight to Settings. The
        // layout icon (vc21) flips Home's group cards between list
        // and grid; it lives on Home only (see updateHomeChrome).
        findViewById(R.id.btn_bar_settings).setOnClickListener(
                v -> showTab(TAB_SETTINGS));
        findViewById(R.id.btn_bar_search).setOnClickListener(v -> {
            searchShown = !searchShown;
            updateHomeChrome();
        });
        btnBarLayout = findViewById(R.id.btn_bar_layout);
        btnBarLayout.setOnClickListener(v -> {
            AppSettings.setHomeGroupsGrid(this,
                    !AppSettings.homeGroupsGrid(this));
            applyHomeLayoutMode();
        });

        // Season effects overlay (2.6): mode from settings; the
        // animation itself runs only while resumed (see onResume).
        seasonOverlay = findViewById(R.id.season_overlay);
        seasonOverlay.setMode(AppSettings.seasonEffective(this));

        setupHome();
        setupFolders();
        setupPlaylists();
        setupNetwork();
        setupConnections();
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
        if (settingsPages != null && settingsPages.isPageOpen()
                && tabViews[TAB_SETTINGS].getVisibility() == View.VISIBLE) {
            settingsPages.closeToIndex();
            return;
        }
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

    /**
     * Whether the group detail (folder / series / collection) is
     * the view actually on screen. The detail lives inside the
     * Home tab, so it only counts while Home is the showing tab —
     * switching away (e.g. the app-bar gear) leaves the detail
     * flagged VISIBLE inside the hidden Home view, and the nav
     * must still serve the tab the user is looking at.
     */
    private boolean groupDetailOnScreen() {
        return folderDetail != null
                && folderDetail.getVisibility() == View.VISIBLE
                && currentTab == TAB_HOME;
    }

    /**
     * vc24: the bottom navigation belongs to the tab roots. It
     * hides while the group detail is open (the detail gets the
     * full screen height), while selecting (the floating action
     * bar owns the bottom edge), and until the video permission
     * is granted. Every path that opens or closes one of those
     * states — card tap, back press, tab switch, selection
     * enter/exit, the file-op refresh that can close a detail —
     * funnels through here, so the nav can never end up stuck
     * hidden at a tab root or stuck shown over a detail. The nav
     * sits in the layout flow above the mini player, so hiding it
     * also drops the mini player to the bottom edge and grows the
     * tab area; no list padding is ever covered.
     */
    private void updateBottomNavVisibility() {
        if (bottomNav == null) return;
        boolean show = hasVideoPermission()
                && !selecting
                && !groupDetailOnScreen();
        bottomNav.setVisibility(show ? View.VISIBLE : View.GONE);
    }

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
        // The Network tab carries its own header (vc23), so the
        // shared app bar steps aside while it is showing; every
        // other tab keeps the app bar exactly as before.
        if (appBar != null) {
            appBar.setVisibility(tab == TAB_NETWORK
                    ? View.GONE : View.VISIBLE);
        }
        // The search field and the layout toggle belong to Home
        // only (and not to the group detail inside it).
        updateHomeChrome();
        if (tab == TAB_PLAYLISTS) refreshPlaylistList();
        if (tab == TAB_NETWORK) {
            refreshUrlHistory();
            refreshConnections();
        }
        if (tab == TAB_SETTINGS) refreshSettingsValues();
        if (tab == TAB_MUSIC) {
            if (!hasAudioPermission()) {
                requestPermissions(new String[]{audioPermission()},
                        REQ_AUDIO_PERMISSION);
            }
            refreshMusicList();
        }
        // vc24: a tab switch can enter or leave an open group
        // detail (the detail stays open inside Home), so the nav
        // is re-evaluated for the tab now on screen.
        updateBottomNavVisibility();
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
    // Tab visibility (2.5): Playlists / Network / Music can be
    // hidden from the bottom nav; Home and Settings always stay.
    // (The Folders toggle left with the Folders tab in vc21; its
    // pref survives in AppSettings for backup compatibility.)
    // ------------------------------------------------------------------

    private boolean tabVisible(int tab) {
        switch (tab) {
            case TAB_PLAYLISTS: return AppSettings.showPlaylistsTab(this);
            case TAB_NETWORK: return AppSettings.showNetworkTab(this);
            case TAB_MUSIC: return AppSettings.showMusicTab(this);
            default: return true;
        }
    }

    /**
     * App-bar chrome that belongs to the Home browse view: the
     * search field (when toggled on) and the group layout toggle.
     * Both leave while another tab is showing or while a group
     * detail is open inside Home.
     */
    private void updateHomeChrome() {
        if (searchBox == null) return;
        boolean detailOpen = folderDetail != null
                && folderDetail.getVisibility() == View.VISIBLE;
        boolean onHome = currentTab == TAB_HOME;
        searchBox.setVisibility(onHome && searchShown && !detailOpen
                ? View.VISIBLE : View.GONE);
        if (btnBarLayout != null) {
            btnBarLayout.setVisibility(onHome && !detailOpen
                    ? View.VISIBLE : View.GONE);
        }
    }

    /** Applies the persisted Home group layout (list / grid). */
    private void applyHomeLayoutMode() {
        if (homeGroupsList == null) return;
        boolean grid = AppSettings.homeGroupsGrid(this);
        homeGroupsList.setVisibility(grid ? View.GONE : View.VISIBLE);
        homeGroupsGrid.setVisibility(grid ? View.VISIBLE : View.GONE);
        updateLayoutButton();
    }

    private void updateLayoutButton() {
        if (btnBarLayout == null) return;
        boolean grid = AppSettings.homeGroupsGrid(this);
        btnBarLayout.setImageResource(grid
                ? R.drawable.ic_view_list : R.drawable.ic_view_grid);
        btnBarLayout.setContentDescription(grid
                ? "Show groups as a list" : "Show groups as a grid");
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
                rebuildFolders(); // folder map + Home groups first…
                rebuildHome();    // …so Home renders the fresh groups
                refreshPlaylistList();
                // After a file operation the open detail views must show
                // the fresh library, not the pre-change one.
                if (folderDetail.getVisibility() == View.VISIBLE) {
                    if (openCollection != null) {
                        applyFolderVideos(); // collections recompute live
                    } else if (openSeriesKey != null) {
                        if (groupsByKey.containsKey(openSeriesKey)) {
                            applyFolderVideos();
                        } else {
                            closeFolderDetail();
                        }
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
            // Folder exclusions (3.4, Settings → Media library →
            // Manage folders): a video whose parent folder is on
            // the exclusion list never enters the library, so every
            // tab, folder and collection honours it at once.
            java.util.Set<String> excluded = AppSettings.excludedFolders(this);
            if (!excluded.isEmpty()) {
                out.removeIf(v -> {
                    if (v.path == null) return false;
                    String parent = new java.io.File(v.path).getParent();
                    return parent != null && excluded.contains(parent);
                });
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

        // Group browser (vc21): the same groups in a list and in a
        // 2-column grid; the app-bar layout icon switches between
        // them (AppSettings.homeGroupsGrid).
        homeBrowse = findViewById(R.id.home_browse);
        continueWrap = findViewById(R.id.continue_wrap);
        continueStrip = findViewById(R.id.continue_strip);
        homeGroupsList = findViewById(R.id.home_groups_list);
        groupListAdapter = new GroupAdapter(false);
        homeGroupsList.setAdapter(groupListAdapter);
        styleList(homeGroupsList);
        homeGroupsGrid = findViewById(R.id.home_groups_grid);
        groupGridAdapter = new GroupAdapter(true);
        homeGroupsGrid.setAdapter(groupGridAdapter);

        AdapterView.OnItemClickListener groupClick =
                (parent, view, position, id) ->
                        openGroup(homeGroups.get(position));
        homeGroupsList.setOnItemClickListener(groupClick);
        homeGroupsGrid.setOnItemClickListener(groupClick);
        applyHomeLayoutMode();

        // Resume FAB (vc21): replays the most recently played
        // video; the player restores its saved position itself.
        resumeFab = findViewById(R.id.btn_resume_fab);
        resumeFab.setOnClickListener(v -> {
            VideoItem last = lastPlayedVideo();
            if (last != null) {
                List<VideoItem> one = new ArrayList<>();
                one.add(last);
                playQueue(one, 0);
            }
        });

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
            List<VideoItem> queue =
                    homeAdapter.sectionVideos(SEC_ALL);
            playQueue(queue, queue.indexOf(v));
        });
        homeList.setOnItemLongClickListener((parent, view, position, id) -> {
            VideoItem v = homeAdapter.videoAt(position);
            if (v == null) return false;
            if (selecting) return true;
            // Search/selection rows are all All Videos: long-press
            // starts multi-select (2.1).
            enterSelection(v);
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
        return sortedCopy(src, AppSettings.sortField(this),
                AppSettings.sortAscending(this));
    }

    /** A copy of {@code src} ordered by the folder view's own sort
     *  setting (3.4: Name ascending by default, so a series folder
     *  opens lined up episode by episode). */
    private List<VideoItem> sortedCopyFolder(List<VideoItem> src) {
        return sortedCopy(src, AppSettings.folderSortField(this),
                AppSettings.folderSortAscending(this));
    }

    private List<VideoItem> sortedCopy(List<VideoItem> src,
                                       int field, boolean ascending) {
        List<VideoItem> out = new ArrayList<>(src);
        Comparator<VideoItem> cmp;
        switch (field) {
            case AppSettings.SORT_NAME:
                // Natural order (3.4): embedded numbers compare by
                // value, so E2 sorts before E10.
                cmp = (a, b) -> NaturalSort.compare(a.title, b.title);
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
                (VideoItem a, VideoItem b) -> NaturalSort.compare(a.title, b.title));
        if (!ascending) cmp = cmp.reversed();
        out.sort(cmp);
        return out;
    }

    private void rebuildHome() {
        if (!libraryLoaded) return;
        // Search and multi-select reuse the sectioned video list,
        // collapsed to a single All Videos section (search still
        // covers every video in the library).
        List<VideoItem> allSorted = sortedCopy(searchFiltered());
        List<String> headers = new ArrayList<>();
        headers.add(SEC_ALL);
        Map<String, List<VideoItem>> byHeader = new LinkedHashMap<>();
        byHeader.put(SEC_ALL, allSorted);
        homeAdapter.setSections(headers, byHeader);
        homeAdapter.setStates(states);
        homeAdapter.setSelection(selecting, selectedKeys);

        rebuildContinueStrip(computeContinueWatching());
        if (groupListAdapter != null) groupListAdapter.notifyDataSetChanged();
        if (groupGridAdapter != null) groupGridAdapter.notifyDataSetChanged();
        updateHomeModeVisibility();
    }

    /**
     * Which Home surface is on screen: the group browser, the
     * search/selection video list, or neither (a group detail is
     * open). Also drives the resume FAB and the empty-state text.
     */
    private void updateHomeModeVisibility() {
        if (homeBrowse == null) return; // setupHome has not run yet
        boolean detailOpen = folderDetail != null
                && folderDetail.getVisibility() == View.VISIBLE;
        boolean searching = selecting || !searchQuery.isEmpty();
        homeList.setVisibility(!detailOpen && searching
                ? View.VISIBLE : View.GONE);
        homeBrowse.setVisibility(!detailOpen && !searching
                ? View.VISIBLE : View.GONE);

        // vc24: the resume FAB also lives inside the group
        // detail (the reference shows it there too). It hides
        // while searching or selecting (both fold into
        // `searching`) and while the detail search row is open;
        // the watch-history and resumable-video rules are
        // unchanged.
        boolean detailSearchOpen = detailSearchRow != null
                && detailSearchRow.getVisibility() == View.VISIBLE;
        boolean fabShow = !searching && !detailSearchOpen
                && AppSettings.watchHistory(this)
                && lastPlayedVideo() != null;
        resumeFab.setVisibility(fabShow ? View.VISIBLE : View.GONE);

        if (detailOpen) {
            homeEmpty.setVisibility(View.GONE);
        } else if (searching) {
            homeEmpty.setText("No videos match your search.");
            homeEmpty.setVisibility(searchFiltered().isEmpty()
                    ? View.VISIBLE : View.GONE);
        } else {
            homeEmpty.setText(R.string.no_videos);
            homeEmpty.setVisibility(homeGroups.isEmpty()
                    ? View.VISIBLE : View.GONE);
        }
        updateHomeChrome();
    }

    /** In-progress videos, most recently played first (the old
     *  Home section's rule, unchanged). Empty when Watch history
     *  is off in Settings → Media library. */
    private List<VideoItem> computeContinueWatching() {
        List<VideoItem> cont = new ArrayList<>();
        if (!AppSettings.watchHistory(this)) return cont;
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
        return cont;
    }

    /** Rebuilds the slim Continue Watching strip (browse mode). */
    private void rebuildContinueStrip(final List<VideoItem> cont) {
        if (continueStrip == null) return;
        continueStrip.removeAllViews();
        continueWrap.setVisibility(cont.isEmpty()
                ? View.GONE : View.VISIBLE);
        for (int i = 0; i < cont.size(); i++) {
            final VideoItem v = cont.get(i);
            final int index = i;
            View card = getLayoutInflater().inflate(
                    R.layout.item_continue, continueStrip, false);
            ImageView thumb = card.findViewById(R.id.cont_thumb);
            TextView title = card.findViewById(R.id.cont_title);
            TextView meta = card.findViewById(R.id.cont_meta);
            ProgressBar progress = card.findViewById(R.id.cont_progress);
            Thumbs.bind(thumb, v);
            title.setText(v.title);
            VyronDb.State st = states.get(v.key());
            long dur = st != null && st.duration > 0
                    ? st.duration : v.durationMs;
            long pos = st != null ? st.position : 0;
            if (dur > 0) {
                progress.setProgress((int) (pos * 1000 / dur));
                meta.setText(VideoItem.formatDuration(
                        Math.max(0, dur - pos)) + " left");
            } else {
                progress.setProgress(0);
                meta.setText("");
            }
            card.setOnClickListener(x -> playQueue(cont, index));
            card.setOnLongClickListener(x -> {
                showVideoMenu(v, cont, null, null);
                return true;
            });
            continueStrip.addView(card);
        }
    }

    /** The video the Home resume button re-opens: the most
     *  recently played one that is still in the library.
     *  vc22 fix: this used to try only the single newest state's
     *  key — if that file had been deleted or moved (or was a
     *  network stream, which never joins byKey), the button
     *  vanished even though an older local video had been played.
     *  Now the states are walked newest → oldest and the first
     *  one still in the library wins. */
    private VideoItem lastPlayedVideo() {
        List<Map.Entry<String, VyronDb.State>> played = new ArrayList<>();
        for (Map.Entry<String, VyronDb.State> e : states.entrySet()) {
            if (e.getValue() != null && e.getValue().lastPlayed > 0) {
                played.add(e);
            }
        }
        played.sort((a, b) -> Long.compare(
                b.getValue().lastPlayed, a.getValue().lastPlayed));
        for (Map.Entry<String, VyronDb.State> e : played) {
            VideoItem v = byKey.get(e.getKey());
            if (v != null) return v;
        }
        return null;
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
    // Group-detail view options (2.1): sort / direction / grid-list
    // controls. The detail has its own sort setting (3.4): Name
    // ascending by default, so a series group opens lined up
    // episode by episode. (The old Home row of these controls left
    // with the flat Home in vc21; Home's search results keep the
    // persisted Home sort, and Home's group cards have the app-bar
    // layout toggle instead.)
    // ------------------------------------------------------------------

    /**
     * Group-detail header wiring (vc24): the Search icon expands
     * the in-group search field, the Layout icon opens the menu
     * holding the view toggle + the detail's sort options (the
     * old Sort / Order / View button row), and the gear leaves
     * the detail for the Settings tab.
     */
    private void setupViewControls() {
        btnDetailLayout = findViewById(R.id.btn_detail_layout);
        btnDetailLayout.setOnClickListener(
                v -> showDetailLayoutMenu(btnDetailLayout));
        findViewById(R.id.btn_detail_settings).setOnClickListener(v -> {
            closeFolderDetail();
            showTab(TAB_SETTINGS);
        });
        detailSearchRow = findViewById(R.id.detail_search_row);
        detailSearchBox = findViewById(R.id.detail_search_box);
        findViewById(R.id.btn_detail_search).setOnClickListener(
                v -> setDetailSearchOpen(true));
        findViewById(R.id.btn_detail_search_close).setOnClickListener(
                v -> setDetailSearchOpen(false));
        detailSearchBox.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                detailQuery = s.toString().trim();
                applyDetailFilter();
            }
            @Override public void afterTextChanged(Editable s) { }
        });
    }

    /**
     * The Layout icon's menu (vc24): three checkable groups — the
     * List/Grid view toggle, the detail's sort field and the
     * sort direction. Every capability of the old button row
     * survives here, writing the same settings keys; the view
     * toggle still exits selection first, as the old View button
     * did.
     */
    private void showDetailLayoutMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(1, 1, 0, "List").setCheckable(true);
        menu.getMenu().add(1, 2, 1, "Grid").setCheckable(true);
        menu.getMenu().setGroupCheckable(1, true, true);
        menu.getMenu().findItem(AppSettings.isGridView(this) ? 2 : 1)
                .setChecked(true);
        for (int i = 0; i < AppSettings.SORT_LABELS.length; i++) {
            menu.getMenu().add(2, 100 + i, 2 + i,
                    "Sort: " + AppSettings.SORT_LABELS[i])
                    .setCheckable(true);
        }
        menu.getMenu().setGroupCheckable(2, true, true);
        menu.getMenu().findItem(100 + AppSettings.folderSortField(this))
                .setChecked(true);
        menu.getMenu().add(3, 200, 10, "Ascending").setCheckable(true);
        menu.getMenu().add(3, 201, 11, "Descending").setCheckable(true);
        menu.getMenu().setGroupCheckable(3, true, true);
        menu.getMenu().findItem(AppSettings.folderSortAscending(this)
                ? 200 : 201).setChecked(true);
        menu.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == 1 || id == 2) {
                if (selecting) exitSelection();
                AppSettings.setGridView(this, id == 2);
                refreshDetailView();
                return true;
            }
            if (id >= 100 && id < 100 + AppSettings.SORT_LABELS.length) {
                AppSettings.setFolderSortField(this, id - 100);
                refreshDetailView();
                return true;
            }
            if (id == 200 || id == 201) {
                AppSettings.setFolderSortAscending(this, id == 200);
                refreshDetailView();
                return true;
            }
            return false;
        });
        menu.show();
    }

    /** Re-applies sort/view to the open group detail — whichever
     *  group kind is open (folder, series or collection). */
    private void refreshDetailView() {
        if (folderDetail != null
                && folderDetail.getVisibility() == View.VISIBLE) {
            applyFolderVideos();
            updateFolderViewVisibility();
        }
    }

    /** Opens or closes the detail search (vc24). Closing clears
     *  the query, which restores the group's full list. */
    private void setDetailSearchOpen(boolean open) {
        if (detailSearchRow == null) return;
        detailSearchRow.setVisibility(open ? View.VISIBLE : View.GONE);
        InputMethodManager imm = (InputMethodManager)
                getSystemService(INPUT_METHOD_SERVICE);
        if (open) {
            detailSearchBox.requestFocus();
            if (imm != null) {
                imm.showSoftInput(detailSearchBox,
                        InputMethodManager.SHOW_IMPLICIT);
            }
        } else {
            if (detailSearchBox.getText().length() > 0) {
                // The watcher clears detailQuery and re-filters.
                detailSearchBox.setText("");
            } else {
                detailQuery = "";
                applyDetailFilter();
            }
            if (imm != null) {
                imm.hideSoftInputFromWindow(
                        detailSearchBox.getWindowToken(), 0);
            }
        }
        updateHomeModeVisibility();
    }

    /** Collapses the detail search without touching the list:
     *  used when a detail opens or closes, so no query or open
     *  search row ever leaks into the next group. */
    private void resetDetailSearch() {
        detailQuery = "";
        if (detailSearchBox != null
                && detailSearchBox.getText().length() > 0) {
            detailSearchBox.setText("");
        }
        if (detailSearchRow != null) {
            detailSearchRow.setVisibility(View.GONE);
        }
    }

    /** Pushes the open group's videos into both detail adapters,
     *  filtered by the detail search query when one is active.
     *  The full list (detailVideos) is never mutated. */
    private void applyDetailFilter() {
        if (folderVideosAdapter == null) return;
        List<VideoItem> show;
        if (detailQuery.isEmpty()) {
            show = detailVideos;
        } else {
            String q = detailQuery.toLowerCase(Locale.US);
            show = new ArrayList<>();
            for (VideoItem v : detailVideos) {
                if (v.title != null
                        && v.title.toLowerCase(Locale.US).contains(q)) {
                    show.add(v);
                }
            }
        }
        folderVideosAdapter.setVideos(show);
        folderVideosAdapter.setStates(states);
        folderGridAdapter.setVideos(show);
        folderGridAdapter.setStates(states);
    }

    private void showSortDialog(boolean folder) {
        new AlertDialog.Builder(this)
                .setTitle("Sort by")
                .setSingleChoiceItems(AppSettings.SORT_LABELS,
                        folder ? AppSettings.folderSortField(this)
                                : AppSettings.sortField(this),
                        (dialog, which) -> {
                            if (folder) {
                                AppSettings.setFolderSortField(this, which);
                            } else {
                                AppSettings.setSortField(this, which);
                            }
                            dialog.dismiss();
                            refreshLibraryViews();
                        })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Re-applies sort/view settings to Home and the open folder. */
    private void refreshLibraryViews() {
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
        selectionActionBar = findViewById(R.id.sel_action_bar);
        // Top bar (vc22): ✕ exits, the count reads "X / N Selected",
        // and ⋮ holds Select all plus the single-item menu (the old
        // MORE button's job) — no grey slab buttons anywhere.
        findViewById(R.id.btn_sel_cancel).setOnClickListener(v -> exitSelection());
        findViewById(R.id.btn_sel_overflow).setOnClickListener(
                v -> showSelectionOverflow(v));
        // Floating bottom action bar (vc22), mirroring the
        // reference: Copy · Rename · Add to playlist · Favourite ·
        // Delete. (No Move button: the app has no move operation —
        // Copy is the real one.)
        findViewById(R.id.btn_sel_copy).setOnClickListener(v -> {
            if (!selectedKeys.isEmpty()) startCopySelection();
        });
        btnSelRename = findViewById(R.id.btn_sel_rename);
        btnSelRename.setOnClickListener(v -> {
            if (selectedKeys.size() != 1) return;
            VideoItem item = byKey.get(selectedKeys.iterator().next());
            if (item != null) showRenameDialog(item);
        });
        findViewById(R.id.btn_sel_playlist).setOnClickListener(v -> {
            if (!selectedKeys.isEmpty()) showAddSelectionToPlaylistDialog();
        });
        btnSelFav = findViewById(R.id.btn_sel_fav);
        btnSelFav.setOnClickListener(v -> toggleSelectionFavorite());
        findViewById(R.id.btn_sel_delete).setOnClickListener(
                v -> confirmDeleteSelection());
    }

    /** The ⋮ overflow of the selection top bar: Select all, plus
     *  the full single-video menu (the old MORE) when exactly one
     *  item is selected — that menu is where Play, Share, File
     *  info and Mark watched live for a selection of one. */
    private void showSelectionOverflow(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(0, 1, 0, "Select all");
        android.view.MenuItem itemOptions =
                menu.getMenu().add(0, 2, 1, "Item options…");
        itemOptions.setEnabled(selectedKeys.size() == 1);
        menu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) {
                if (selecting) selectAllInSurface();
                return true;
            }
            if (item.getItemId() == 2) {
                if (selectedKeys.size() != 1) return false;
                VideoItem v = byKey.get(selectedKeys.iterator().next());
                if (v != null) {
                    showVideoMenu(v, selectionSurfaceVideos(), null, null);
                }
                return true;
            }
            return false;
        });
        menu.show();
    }

    /** The selected videos that are still in the library. */
    private List<VideoItem> selectedVideos() {
        List<VideoItem> videos = new ArrayList<>();
        for (String key : selectedKeys) {
            VideoItem item = byKey.get(key);
            if (item != null) videos.add(item);
        }
        return videos;
    }

    private void confirmDeleteSelection() {
        if (selectedKeys.isEmpty()) return;
        final List<VideoItem> videos = selectedVideos();
        new AlertDialog.Builder(this)
                .setTitle("Delete " + videos.size()
                        + (videos.size() == 1 ? " video?" : " videos?"))
                .setMessage("The files will be permanently deleted "
                        + "from this device.")
                .setPositiveButton("Delete", (d, w) -> startDeleteQueue(videos))
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Batch favourite toggle for the action bar: if every
     *  selected video is already a favourite, un-favourite them
     *  all; otherwise favourite them all. */
    private void toggleSelectionFavorite() {
        List<VideoItem> videos = selectedVideos();
        if (videos.isEmpty()) return;
        boolean allFav = true;
        for (VideoItem v : videos) {
            if (!db.isFavorite(v.key())) {
                allFav = false;
                break;
            }
        }
        for (VideoItem v : videos) db.setFavorite(v.key(), !allFav);
        Toast.makeText(this, !allFav ? "Added to favorites"
                        : "Removed from favorites",
                Toast.LENGTH_SHORT).show();
        afterDataChange();
        updateSelectionBar();
    }

    private void enterSelection(VideoItem first) {
        selecting = true;
        selectedKeys.clear();
        if (first != null) selectedKeys.add(first.key());
        selectionBar.setVisibility(View.VISIBLE);
        // vc22: the floating action bar replaces the bottom
        // navigation while selecting, so the two never collide;
        // the mini player steps aside too (updateMiniPlayer
        // honours `selecting`).
        if (selectionActionBar != null) {
            selectionActionBar.setVisibility(View.VISIBLE);
        }
        // vc24: `selecting` is already set, so the shared rule
        // hides the nav (as it did directly before).
        updateBottomNavVisibility();
        updateMiniPlayer();
        updateSelectionBar();
        rebuildHome(); // collapses the list to All Videos while selecting
        pushSelectionToFolderAdapters();
    }

    private void exitSelection() {
        if (!selecting) return;
        selecting = false;
        selectedKeys.clear();
        selectionBar.setVisibility(View.GONE);
        if (selectionActionBar != null) {
            selectionActionBar.setVisibility(View.GONE);
        }
        // vc24: the shared rule restores the nav at a tab root —
        // but NOT when selection was inside the group detail,
        // where the detail is still open and keeps the full
        // height (the old code wrongly brought the nav back).
        updateBottomNavVisibility();
        updateMiniPlayer();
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
        return searchFiltered();
    }

    private void selectAllInSurface() {
        for (VideoItem v : selectionSurfaceVideos()) {
            selectedKeys.add(v.key());
        }
        homeAdapter.setSelection(true, selectedKeys);
        pushSelectionToFolderAdapters();
        updateSelectionBar();
    }

    private void updateSelectionBar() {
        // Reference format: "1 / 9 Selected" — picked out of the
        // surface currently on screen.
        selCount.setText(selectedKeys.size() + " / "
                + selectionSurfaceVideos().size() + " Selected");
        // Rename works on one file: visibly disabled otherwise.
        boolean single = selectedKeys.size() == 1;
        if (btnSelRename != null) {
            btnSelRename.setEnabled(single);
            btnSelRename.setAlpha(single ? 1f : 0.35f);
        }
        // The favourite button lights up with the accent when
        // every selected video is already a favourite (tapping
        // then removes them all).
        if (btnSelFav != null) {
            boolean allFav = !selectedKeys.isEmpty();
            for (String key : selectedKeys) {
                if (!db.isFavorite(key)) {
                    allFav = false;
                    break;
                }
            }
            btnSelFav.setImageTintList(
                    android.content.res.ColorStateList.valueOf(allFav
                            ? AppSettings.accentColorValue(this)
                            : themeColor(R.attr.vyronTextPrimary)));
        }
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
        copySources.clear();
        copySources.add(v);
        launchCopyTreePicker();
    }

    /** Copy for the selection action bar (vc22): every selected
     *  local file, copied one after another into the picked
     *  folder. Same has-a-file rule as the single-video menu —
     *  network streams have nothing to copy. */
    private void startCopySelection() {
        copySources.clear();
        for (VideoItem v : selectedVideos()) {
            if (v.path != null && !v.path.isEmpty()) copySources.add(v);
        }
        if (copySources.isEmpty()) {
            Toast.makeText(this, "Nothing here can be copied",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        launchCopyTreePicker();
    }

    private void launchCopyTreePicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQ_TREE_COPY);
        } catch (Exception e) {
            copySources.clear();
            Toast.makeText(this, "No folder picker is available",
                    Toast.LENGTH_SHORT).show();
        }
    }

    private void handleTreePicked(Intent data,
                                  final List<VideoItem> sources) {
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
        copyDialog.setMessage(sources.size() == 1
                ? "Copying " + sources.get(0).title + "…"
                : "Copying " + sources.size() + " videos…");
        copyDialog.setCancelable(false);
        copyDialog.show();
        new Thread(() -> {
            int ok = 0;
            final List<String> copiedPaths = new ArrayList<>();
            for (VideoItem v : sources) {
                try {
                    String p = copyIntoTree(treeUri, v);
                    if (p != null) {
                        ok++;
                        if (!p.isEmpty()) copiedPaths.add(p);
                    }
                } catch (Exception ignored) {
                    // Counted as a failure below.
                }
            }
            final int okCount = ok;
            runOnUiThread(() -> {
                if (copyDialog != null) {
                    copyDialog.dismiss();
                    copyDialog = null;
                }
                if (okCount == 0) {
                    Toast.makeText(this, "Copy failed",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                // Name collisions: the documents provider renames
                // instead of overwriting ("video (1).mp4") — see
                // copyIntoTree — so every copy lands as its own file.
                Toast.makeText(this, sources.size() == 1
                                ? "Copied to the chosen folder"
                                : "Copied " + okCount + " of " + sources.size()
                                        + " videos to the chosen folder",
                        Toast.LENGTH_LONG).show();
                if (selecting) exitSelection();
                if (!copiedPaths.isEmpty()) {
                    // Register the copies so they join the library right away.
                    MediaScannerConnection.scanFile(this,
                            copiedPaths.toArray(new String[0]), null,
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
            List<VideoItem> sources = new ArrayList<>(copySources);
            copySources.clear();
            if (resultCode == RESULT_OK && data != null && !sources.isEmpty()) {
                handleTreePicked(data, sources);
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
        } else if (requestCode == REQ_PICK_FONT) {
            if (resultCode == RESULT_OK && data != null
                    && data.getData() != null) {
                Uri fontUri = data.getData();
                try {
                    getContentResolver().takePersistableUriPermission(fontUri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (Exception ignored) {
                    // The font is copied into private storage during
                    // import, so a non-persistable grant is fine.
                }
                Toast.makeText(this, "Importing font\u2026",
                        Toast.LENGTH_SHORT).show();
                FontImport.importAsync(this, fontUri, (name, error) -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (error != null) {
                        Toast.makeText(this, "Font not imported: " + error,
                                Toast.LENGTH_LONG).show();
                    } else {
                        Toast.makeText(this, "Subtitle font: " + name,
                                Toast.LENGTH_SHORT).show();
                    }
                    refreshSettingsValues();
                });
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
    // Library groups (was the FOLDERS tab; vc21: the groups are
    // Home's content, and the detail view lives inside Home too)
    // ------------------------------------------------------------------

    private final Map<String, List<VideoItem>> folderMap = new LinkedHashMap<>();
    private final List<HomeGroup> homeGroups = new ArrayList<>();
    private final Map<String, HomeGroup> groupsByKey = new HashMap<>();

    /** One Home card: a detected series or a physical folder. */
    private static class HomeGroup {
        String key;          // "series:<title key>" or "folder:<path>"
        String name;         // series title or folder name
        String pathLine;     // physical folder path shown on the card
        String folderPath;   // folder groups only
        boolean series;
        List<VideoItem> videos = new ArrayList<>();
        long totalSize;
    }

    private void setupFolders() {
        folderDetail = findViewById(R.id.folder_detail);
        folderNameView = findViewById(R.id.folder_name);
        folderVideosList = findViewById(R.id.folder_videos);
        folderVideosAdapter = new VideoAdapter(this);
        folderVideosList.setAdapter(folderVideosAdapter);
        styleList(folderVideosList);

        folderGrid = findViewById(R.id.folder_grid);
        folderGridAdapter = new GridAdapter(this);
        folderGrid.setAdapter(folderGridAdapter);

        findViewById(R.id.folder_back).setOnClickListener(v -> closeFolderDetail());

        // Auto collections (3.1; moved to the Playlists tab in
        // vc21) feed the same detail view on Home.
        findViewById(R.id.collection_recent).setOnClickListener(
                v -> openCollection("recent"));
        findViewById(R.id.collection_large).setOnClickListener(
                v -> openCollection("large"));
        findViewById(R.id.collection_dup).setOnClickListener(v ->
                startActivity(new Intent(this, DuplicatesActivity.class)));
        // The Shorts feed's entry point (vc21): it used to be a
        // Home section; the feed itself is unchanged.
        findViewById(R.id.collection_shorts).setOnClickListener(v -> {
            List<VideoItem> shorts = new ArrayList<>();
            for (VideoItem item : allVideos) {
                if (item.isVertical()) shorts.add(item);
            }
            if (shorts.isEmpty()) {
                Toast.makeText(this, "No vertical videos found",
                        Toast.LENGTH_SHORT).show();
            } else {
                playShorts(shorts, 0);
            }
        });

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
        rebuildGroups();
        refreshCollectionCounts();
    }

    /**
     * Builds Home's group cards (vc21). Series detection runs over
     * the whole library first (SeriesParser): titles shared by two
     * or more files become ONE series card spanning folders and
     * seasons, and those files are claimed by it. Every unclaimed
     * video stays in its physical folder's card; a folder whose
     * videos are all claimed shows no card. Cards are ordered by
     * display name in natural order ("Season 2" before "Season
     * 10"), key tie-break for determinism. Folder exclusions were
     * already applied in queryVideos, so excluded files never
     * reach grouping.
     */
    private void rebuildGroups() {
        homeGroups.clear();
        groupsByKey.clear();

        Map<String, List<VideoItem>> bySeries = new LinkedHashMap<>();
        Map<String, String> seriesTitles = new HashMap<>();
        Map<String, String> seriesFolders = new HashMap<>();
        for (VideoItem v : allVideos) {
            SeriesParser.Ep ep = SeriesParser.parse(v.title);
            if (ep == null) continue;
            String key = SeriesParser.keyOf(ep.title);
            List<VideoItem> list = bySeries.get(key);
            if (list == null) {
                list = new ArrayList<>();
                bySeries.put(key, list);
                seriesTitles.put(key, ep.title);
                seriesFolders.put(key, v.folderPath());
            }
            list.add(v);
        }
        Set<String> claimed = new HashSet<>();
        for (Map.Entry<String, List<VideoItem>> e : bySeries.entrySet()) {
            if (e.getValue().size() < 2) continue; // lone episode: no card
            HomeGroup g = new HomeGroup();
            g.key = "series:" + e.getKey();
            g.series = true;
            g.name = seriesTitles.get(e.getKey());
            g.pathLine = seriesFolders.get(e.getKey());
            g.videos = e.getValue();
            homeGroups.add(g);
            groupsByKey.put(g.key, g);
            for (VideoItem v : e.getValue()) claimed.add(v.key());
        }

        for (Map.Entry<String, List<VideoItem>> e : folderMap.entrySet()) {
            List<VideoItem> rest = new ArrayList<>();
            for (VideoItem v : e.getValue()) {
                if (!claimed.contains(v.key())) rest.add(v);
            }
            if (rest.isEmpty()) continue;
            HomeGroup g = new HomeGroup();
            g.key = "folder:" + e.getKey();
            g.series = false;
            g.name = folderDisplayName(e.getKey());
            g.pathLine = e.getKey();
            g.folderPath = e.getKey();
            g.videos = rest;
            homeGroups.add(g);
            groupsByKey.put(g.key, g);
        }

        homeGroups.sort((a, b) -> {
            int c = NaturalSort.compare(a.name, b.name);
            return c != 0 ? c : a.key.compareTo(b.key);
        });
        for (HomeGroup g : homeGroups) {
            long total = 0;
            for (VideoItem v : g.videos) total += v.sizeBytes;
            g.totalSize = total;
        }
        if (groupListAdapter != null) groupListAdapter.notifyDataSetChanged();
        if (groupGridAdapter != null) groupGridAdapter.notifyDataSetChanged();
    }

    private static String folderDisplayName(String folderPath) {
        if (folderPath == null || folderPath.isEmpty()) return "Unknown folder";
        int slash = folderPath.lastIndexOf('/');
        return slash >= 0 ? folderPath.substring(slash + 1) : folderPath;
    }

    /** Tapping a Home group card opens its detail (vc21). */
    private void openGroup(HomeGroup g) {
        if (g.series) {
            openSeries(g);
        } else {
            openFolder(g.folderPath);
        }
    }

    private void openFolder(String folderPath) {
        openFolderPath = folderPath;
        openCollection = null;
        openSeriesKey = null;
        folderNameView.setText(folderDisplayName(folderPath));
        applyFolderVideos();
        updateFolderViewVisibility();
        showGroupDetail();
    }

    /** Opens a series group in the detail view (vc21): exactly the
     *  group's videos, in the detail's sort order (natural name
     *  ascending by default, so episodes line up E01, E02, … and
     *  season 1 before season 2). */
    private void openSeries(HomeGroup g) {
        openSeriesKey = g.key;
        openFolderPath = null;
        openCollection = null;
        folderNameView.setText(g.name);
        applyFolderVideos();
        updateFolderViewVisibility();
        showGroupDetail();
    }

    /** Opens a smart collection in the same detail view (3.1).
     *  The entries live on the Playlists tab since vc21, so this
     *  first brings Home forward. */
    private void openCollection(String kind) {
        openCollection = kind;
        openFolderPath = null;
        openSeriesKey = null;
        folderNameView.setText("recent".equals(kind)
                ? "Recently added" : "Large files");
        applyFolderVideos();
        updateFolderViewVisibility();
        showTab(TAB_HOME);
        showGroupDetail();
    }

    /** Shows the group detail inside Home and puts every other
     *  Home surface (browser, search list, FAB, empty text) away. */
    private void showGroupDetail() {
        resetDetailSearch();
        folderDetail.setVisibility(View.VISIBLE);
        updateHomeModeVisibility();
        // vc24: the detail takes the full height — nav hides.
        updateBottomNavVisibility();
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
        int shorts = 0;
        for (VideoItem v : allVideos) {
            if (v.isVertical()) shorts++;
        }
        TextView shortsView = findViewById(R.id.collection_shorts_count);
        if (shortsView != null) {
            shortsView.setText(shorts
                    + (shorts == 1 ? " vertical video" : " vertical videos"));
        }
    }

    /** Feeds the open group's videos (sorted per the detail
     *  view's own sort setting) into both the list and the grid
     *  adapter. Smart collections keep their defining order. A
     *  folder detail shows its group card's videos — the folder's
     *  files minus any a series group claimed — so the detail
     *  always matches the card's count. */
    private void applyFolderVideos() {
        List<VideoItem> videos;
        if (openCollection != null) {
            videos = computeCollection(openCollection);
        } else if (openSeriesKey != null) {
            HomeGroup g = groupsByKey.get(openSeriesKey);
            videos = sortedCopyFolder(g != null ? g.videos
                    : new ArrayList<>());
        } else {
            HomeGroup g = groupsByKey.get("folder:" + openFolderPath);
            List<VideoItem> raw = g != null ? g.videos
                    : folderMap.get(openFolderPath);
            videos = sortedCopyFolder(raw != null ? raw : new ArrayList<>());
        }
        // vc24: the adapters are fed through the detail filter,
        // so an active in-group search survives a re-sort or a
        // library refresh; detailVideos keeps the full list.
        detailVideos.clear();
        detailVideos.addAll(videos);
        applyDetailFilter();
    }

    private void updateFolderViewVisibility() {
        boolean grid = AppSettings.isGridView(this);
        folderVideosList.setVisibility(grid ? View.GONE : View.VISIBLE);
        folderGrid.setVisibility(grid ? View.VISIBLE : View.GONE);
        // The Layout icon shows the mode a tap on the menu's
        // other entry would give — the app-bar toggle's
        // convention (vc24).
        if (btnDetailLayout != null) {
            btnDetailLayout.setImageResource(grid
                    ? R.drawable.ic_view_list : R.drawable.ic_view_grid);
        }
    }

    private void closeFolderDetail() {
        openFolderPath = null;
        openCollection = null;
        openSeriesKey = null;
        resetDetailSearch();
        folderDetail.setVisibility(View.GONE);
        updateHomeModeVisibility();
        // vc24: back at the Home root — the nav returns.
        updateBottomNavVisibility();
    }

    /**
     * Home group cards (vc21): one adapter class, two instances —
     * list rows (item_folder) and grid cards (item_folder_grid)
     * over the same homeGroups data.
     */
    private class GroupAdapter extends BaseAdapter {
        private final boolean grid;

        GroupAdapter(boolean grid) {
            this.grid = grid;
        }

        @Override public int getCount() { return homeGroups.size(); }
        @Override public Object getItem(int position) { return homeGroups.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            if (convertView == null) {
                convertView = getLayoutInflater().inflate(grid
                        ? R.layout.item_folder_grid
                        : R.layout.item_folder, parent, false);
            }
            HomeGroup g = homeGroups.get(position);
            TextView name = convertView.findViewById(R.id.folder_name);
            TextView meta = convertView.findViewById(R.id.folder_meta);
            TextView badge = convertView.findViewById(R.id.folder_badge);
            TextView chipCount = convertView.findViewById(R.id.folder_chip_count);
            TextView chipSize = convertView.findViewById(R.id.folder_chip_size);
            TextView chipSeries = convertView.findViewById(R.id.folder_chip_series);
            name.setText(g.name);
            // The line under the name is the full source path: the
            // folder itself, or (for a series) the folder its
            // files live in.
            meta.setText(g.pathLine == null || g.pathLine.isEmpty()
                    ? "/" : g.pathLine);
            int count = g.videos.size();
            badge.setText(String.valueOf(count));
            chipCount.setText(count + (count == 1 ? " Item" : " Items"));
            chipSize.setText(VideoItem.formatSize(g.totalSize));
            chipSeries.setVisibility(g.series ? View.VISIBLE : View.GONE);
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

        // This tab's own header gear (vc23) jumps to Settings,
        // like the app-bar gear on the other tabs.
        findViewById(R.id.net_btn_settings).setOnClickListener(
                v -> showTab(TAB_SETTINGS));
        // The floating "+ Add connection" pill (vc23) chooses
        // between the two existing add flows.
        findViewById(R.id.btn_add_connection).setOnClickListener(
                v -> showAddConnectionChooser());

        // Stream Link (vc23): the side button pastes the
        // clipboard while the field is empty and becomes Play
        // once there is text; the keyboard's Go action plays too.
        // (The old full-width PLAY slab button is gone.)
        btnUrlAction = findViewById(R.id.btn_url_action);
        btnUrlAction.setOnClickListener(v -> {
            String url = urlInput.getText().toString().trim();
            if (url.isEmpty()) {
                pasteUrlFromClipboard();
            } else {
                playUrl(url);
            }
        });
        urlInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(
                    CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(
                    CharSequence s, int a, int b, int c) {
                updateUrlActionButton();
            }
            @Override public void afterTextChanged(Editable s) { }
        });
        urlInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_GO
                    || actionId == EditorInfo.IME_ACTION_DONE) {
                playUrl(urlInput.getText().toString().trim());
                return true;
            }
            return false;
        });
        updateUrlActionButton();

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

    /** The stream field's side button (vc23): a clipboard while
     *  the field is empty, an accent Play once it holds text. */
    private void updateUrlActionButton() {
        if (btnUrlAction == null || urlInput == null) return;
        boolean hasText = !urlInput.getText().toString().trim().isEmpty();
        btnUrlAction.setImageResource(hasText
                ? R.drawable.ic_play : R.drawable.ic_paste);
        btnUrlAction.setColorFilter(themeColor(hasText
                ? R.attr.vyronAccent : R.attr.vyronTextPrimary));
        btnUrlAction.setContentDescription(hasText ? "Play" : "Paste URL");
    }

    private void pasteUrlFromClipboard() {
        ClipboardManager cm = (ClipboardManager)
                getSystemService(CLIPBOARD_SERVICE);
        CharSequence text = null;
        if (cm != null && cm.hasPrimaryClip()
                && cm.getPrimaryClip() != null
                && cm.getPrimaryClip().getItemCount() > 0) {
            text = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
        }
        if (text == null || text.toString().trim().isEmpty()) {
            Toast.makeText(this, "Clipboard is empty",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        urlInput.setText(text.toString().trim());
        urlInput.setSelection(urlInput.getText().length());
    }

    /** The "+ Add connection" chooser (vc23): the same two add
     *  dialogs the old per-section add buttons opened. */
    private void showAddConnectionChooser() {
        new AlertDialog.Builder(this)
                .setTitle("Add connection")
                .setItems(new String[]{
                        "Server (FTP / WebDAV / Jellyfin)", "SMB share"},
                        (dialog, which) -> {
                            if (which == 0) {
                                showServerDialog(null);
                            } else {
                                showSmbDialog(null, -1);
                            }
                        })
                .show();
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
        if (AppSettings.netWatchHistory(this)) {
            db.addUrlHistory(url);
        }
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
    // Local Network (vc23): ONE unified list for the saved
    // servers (2.4: FTP / WebDAV / Jellyfin, browsed by
    // ServerBrowseActivity) and the SMB shares (3.1, browsed by
    // SmbActivity). Servers come first, then shares; the row's
    // meta line names the type. The split is presentational
    // only — servers still live in SQLite and SMB locations
    // (with their credentials) in prefs, exactly as before.
    // ------------------------------------------------------------------

    private void setupConnections() {
        connectionList = findViewById(R.id.connection_list);
        connectionEmpty = findViewById(R.id.connection_empty);
        connectionAdapter = new ConnectionAdapter();
        connectionList.setAdapter(connectionAdapter);
        styleList(connectionList);
        connectionList.setOnItemClickListener(
                (parent, view, position, id) -> {
                    if (isSmbPosition(position)) {
                        Intent intent = new Intent(this, SmbActivity.class);
                        intent.putExtra(SmbActivity.EXTRA_INDEX,
                                smbIndexAt(position));
                        startActivity(intent);
                    } else {
                        VyronDb.Server s = db.getServers().get(position);
                        Intent intent = new Intent(this,
                                ServerBrowseActivity.class);
                        intent.putExtra(ServerBrowseActivity
                                .EXTRA_SERVER_ID, s.id);
                        startActivity(intent);
                    }
                });
        connectionList.setOnItemLongClickListener(
                (parent, view, position, id) -> {
                    if (isSmbPosition(position)) {
                        showSmbActions(smbIndexAt(position));
                    } else {
                        showServerActions(db.getServers().get(position));
                    }
                    return true;
                });
        refreshConnections();
    }

    /** Unified-list addressing: servers occupy [0, serverCount),
     *  SMB shares follow; an SMB row's own index is what
     *  SmbActivity and the SMB dialogs have always used. */
    private boolean isSmbPosition(int position) {
        return position >= db.getServers().size();
    }

    private int smbIndexAt(int position) {
        return position - db.getServers().size();
    }

    /** The server long-press menu, unchanged from the old
     *  per-section list: Open / Edit / Delete (with confirm). */
    private void showServerActions(final VyronDb.Server s) {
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
    }

    private void refreshConnections() {
        if (connectionAdapter == null) return;
        connectionAdapter.notifyDataSetChanged();
        boolean empty = connectionAdapter.getCount() == 0;
        connectionEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
        connectionList.setVisibility(empty ? View.GONE : View.VISIBLE);
        if (!empty) capConnectionListHeight();
    }

    /** Server saves/deletes refresh through here, as before. */
    private void refreshServers() {
        refreshConnections();
    }

    /** Keeps the (non-scrolling) Network tab compact: the
     *  unified list shows at most ~3 rows and scrolls inside
     *  its window beyond that, like the old server list did. */
    private void capConnectionListHeight() {
        int count = Math.min(connectionAdapter.getCount(), 3);
        if (count == 0) return;
        View child = connectionAdapter.getView(0, null, connectionList);
        int width = connectionList.getWidth();
        if (width <= 0) {
            width = getResources().getDisplayMetrics().widthPixels;
        }
        child.measure(View.MeasureSpec.makeMeasureSpec(
                        width, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.UNSPECIFIED);
        int row = child.getMeasuredHeight();
        // Rows carry 5dp top + 5dp bottom margins, which the
        // measured height does not include.
        int gap = Math.round(10
                * getResources().getDisplayMetrics().density);
        ViewGroup.LayoutParams lp = connectionList.getLayoutParams();
        int target = (row + gap) * count;
        if (lp.height != target) {
            lp.height = target;
            connectionList.setLayoutParams(lp);
        }
    }

    private class ConnectionAdapter extends BaseAdapter {
        @Override public int getCount() {
            return db.getServers().size()
                    + AppSettings.smbLocations(MainActivity.this).size();
        }
        @Override public Object getItem(int position) {
            return isSmbPosition(position)
                    ? (Object) AppSettings.smbLocations(MainActivity.this)
                            .get(smbIndexAt(position))
                    : db.getServers().get(position);
        }
        @Override public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            if (convertView == null) {
                convertView = getLayoutInflater()
                        .inflate(R.layout.item_connection, parent, false);
            }
            ImageView icon = convertView.findViewById(R.id.conn_icon);
            TextView name = convertView.findViewById(R.id.conn_name);
            TextView meta = convertView.findViewById(R.id.conn_meta);
            if (isSmbPosition(position)) {
                AppSettings.SmbLocation loc = AppSettings
                        .smbLocations(MainActivity.this)
                        .get(smbIndexAt(position));
                icon.setImageResource(R.drawable.ic_folder);
                name.setText(loc.displayName());
                meta.setText("SMB • " + loc.rootUrl()
                        + (loc.username != null && !loc.username.isEmpty()
                                ? " • " + loc.username : ""));
            } else {
                VyronDb.Server s = db.getServers().get(position);
                icon.setImageResource(R.drawable.ic_nav_network);
                name.setText(s.name);
                String typeLabel;
                if (VyronDb.SERVER_WEBDAV.equals(s.type)) {
                    typeLabel = s.secure != 0
                            ? "WebDAV (HTTPS)" : "WebDAV (HTTP)";
                } else if (VyronDb.SERVER_JELLYFIN.equals(s.type)) {
                    typeLabel = s.secure != 0
                            ? "Jellyfin (HTTPS)" : "Jellyfin";
                } else {
                    typeLabel = "FTP";
                }
                meta.setText(typeLabel + " • " + s.host + ":"
                        + s.effectivePort() + " • " + s.basePath);
            }
            return convertView;
        }
    }

    // ------------------------------------------------------------------
    // SMB shares (3.1). The bundled LibVLC carries an SMB client
    // (verified in libvlc.so: smb2 + libdsm access modules), so shares
    // are browsed by SmbActivity and played through the VLC engine.
    // Locations live in prefs (AppSettings.SmbLocation).
    // ------------------------------------------------------------------

    /** SMB rows live in the unified connection list (vc23);
     *  this stays as the refresh entry point the SMB dialogs
     *  already call. */
    private void refreshSmb() {
        refreshConnections();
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
            TextView selBadge = convertView.findViewById(R.id.sel_badge);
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
            selBadge.setVisibility(View.GONE);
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
        // vc22: while selecting, the floating action bar owns the
        // bottom edge — the mini player stays out of its way.
        if (!PlaybackService.isActive() || s == null || selecting) {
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
        // 3.4: the Settings tab is a category index + full pages,
        // built by SettingsPages; this activity only provides the
        // services that need an Activity (intents, recreate, db).
        settingsPages = new SettingsPages(this, new SettingsPages.Host() {
            @Override public void onThemeOrLookChanged() {
                recreate();
            }
            @Override public void onSeasonChanged() {
                applySeasonEffects();
            }
            @Override public void onLibrarySettingsChanged() {
                loadVideos();
            }
            @Override public void onLibraryMarksChanged() {
                refreshStates();
                rebuildHome();
                folderVideosAdapter.setStates(states);
                folderGridAdapter.setStates(states);
            }
            @Override public void onTabsVisibilityChanged() {
                applyTabVisibility();
            }
            @Override public void startExport() {
                startExportDoc();
            }
            @Override public void startImport() {
                startImportDoc();
            }
            @Override public void showAppLock() {
                showAppLockDialog();
            }
            @Override public void checkForUpdates() {
                checkForUpdatesNow();
            }
            @Override public void openWifiShare() {
                startActivity(new Intent(MainActivity.this,
                        ShareActivity.class));
            }
            @Override public void confirmClearHistory() {
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle("Clear playback history?")
                        .setMessage("Saved positions, play counts and Continue "
                                + "Watching will be cleared. Favorites are kept.")
                        .setPositiveButton("Clear", (d, w) -> {
                            db.clearHistory();
                            afterDataChange();
                            Toast.makeText(MainActivity.this,
                                    "Playback history cleared",
                                    Toast.LENGTH_SHORT).show();
                        })
                        .setNegativeButton("Cancel", null)
                        .show();
            }
            @Override public void pickSubtitleFont() {
                pickSubtitleFontFile();
            }
            @Override public String appVersionName() {
                try {
                    return getPackageManager()
                            .getPackageInfo(getPackageName(), 0).versionName;
                } catch (Exception e) {
                    return "?";
                }
            }
        }, findViewById(R.id.settings_index), findViewById(R.id.settings_page),
                findViewById(R.id.settings_page_title),
                findViewById(R.id.settings_page_body));
        findViewById(R.id.settings_back).setOnClickListener(
                v -> settingsPages.closeToIndex());
        settingsPages.buildIndex();
    }

    /** Settings → General: manual update check with full feedback. */
    void checkForUpdatesNow() {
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
                    Toast.makeText(this, "Update check failed \u2014 "
                                    + "check your connection and try again",
                            Toast.LENGTH_LONG).show();
                    break;
            }
        });
    }

    /** Settings → General: export the backup JSON to a picked file. */
    void startExportDoc() {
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
    }

    /** Settings → General: import a backup JSON from a picked file. */
    void startImportDoc() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        try {
            startActivityForResult(intent, REQ_IMPORT_DOC);
        } catch (Exception e) {
            Toast.makeText(this, "No file manager available",
                    Toast.LENGTH_SHORT).show();
        }
    }

    /** Settings → Subtitle: pick a font file (result handled below). */
    void pickSubtitleFontFile() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        // Font MIME types are unreliable across devices; the filter
        // stays permissive and FontImport validates the file itself.
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "font/ttf", "font/otf", "application/x-font-ttf",
                "application/x-font-opentype", "font/sfnt"});
        try {
            startActivityForResult(intent, REQ_PICK_FONT);
        } catch (Exception e) {
            Toast.makeText(this, "No file picker available",
                    Toast.LENGTH_SHORT).show();
        }
    }

    /** Dialog shown when GitHub has a newer VYRON release than this build. */
    private void showUpdateDialog(UpdateChecker.Result result) {
        String message = "YREX Player " + result.latestVersion + " is available.";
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
        if (settingsPages != null) settingsPages.refresh();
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
