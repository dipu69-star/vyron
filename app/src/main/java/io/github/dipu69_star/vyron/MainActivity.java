package io.github.dipu69_star.vyron;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentUris;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.DateFormat;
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
 *   Network   — play a direct http(s) URL, with stream history.
 *   Settings  — theme, default speed, seek duration, auto-play next,
 *               resume mode, clear history, about. Every row works and
 *               persists (AppSettings / VyronDb).
 */
public class MainActivity extends Activity {

    private static final int REQ_PERMISSION = 42;

    private static final int TAB_HOME = 0;
    private static final int TAB_FOLDERS = 1;
    private static final int TAB_PLAYLISTS = 2;
    private static final int TAB_NETWORK = 3;
    private static final int TAB_SETTINGS = 4;

    private static final long FAVORITES_ID = -1;

    private static final String SEC_CONTINUE = "Continue Watching";
    private static final String SEC_RECENT = "Recently Added";
    private static final String SEC_MOST = "Most Played";
    private static final String SEC_FAVORITES = "Favorites";
    private static final String SEC_ALL = "All Videos";

    private VyronDb db;

    private final List<VideoItem> allVideos = new ArrayList<>();
    private final Map<String, VideoItem> byKey = new HashMap<>();
    private Map<String, VyronDb.State> states = new HashMap<>();
    private boolean libraryLoaded = false;
    private String searchQuery = "";

    // Chrome
    private View appBar;
    private EditText searchBox;
    private View bottomNav;
    private LinearLayout permissionPanel;
    private final TextView[] navLabels = new TextView[5];
    private final View[] tabViews = new View[5];
    private int currentTab = TAB_HOME;

    // Home
    private ListView homeList;
    private TextView homeEmpty;
    private SectionAdapter homeAdapter;

    // Folders
    private ListView folderList;
    private FolderAdapter folderAdapter;
    private View folderDetail;
    private TextView folderNameView;
    private ListView folderVideosList;
    private VideoAdapter folderVideosAdapter;
    private String openFolderPath = null;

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

    // Settings value labels
    private TextView valTheme, valSpeed, valSeek, valAutoplay, valResume;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Theme must be chosen before the layout inflates.
        setTheme(AppSettings.isLightTheme(this)
                ? R.style.AppThemeLight : R.style.AppTheme);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        db = new VyronDb(this);

        appBar = findViewById(R.id.app_bar);
        searchBox = findViewById(R.id.search_box);
        bottomNav = findViewById(R.id.bottom_nav);
        permissionPanel = findViewById(R.id.permission_panel);

        tabViews[TAB_HOME] = findViewById(R.id.tab_home);
        tabViews[TAB_FOLDERS] = findViewById(R.id.tab_folders);
        tabViews[TAB_PLAYLISTS] = findViewById(R.id.tab_playlists);
        tabViews[TAB_NETWORK] = findViewById(R.id.tab_network);
        tabViews[TAB_SETTINGS] = findViewById(R.id.tab_settings);

        navLabels[TAB_HOME] = findViewById(R.id.nav_home);
        navLabels[TAB_FOLDERS] = findViewById(R.id.nav_folders);
        navLabels[TAB_PLAYLISTS] = findViewById(R.id.nav_playlists);
        navLabels[TAB_NETWORK] = findViewById(R.id.nav_network);
        navLabels[TAB_SETTINGS] = findViewById(R.id.nav_settings);
        for (int i = 0; i < navLabels.length; i++) {
            final int tab = i;
            navLabels[i].setOnClickListener(v -> showTab(tab));
        }

        setupHome();
        setupFolders();
        setupPlaylists();
        setupNetwork();
        setupSettings();

        findViewById(R.id.grant_button).setOnClickListener(v -> requestVideoPermission());

        if (hasVideoPermission()) {
            showLibrary();
            loadVideos();
        } else {
            showPermissionPanel();
            requestVideoPermission();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (libraryLoaded && hasVideoPermission()) {
            refreshStates();
            rebuildHome();
            folderVideosAdapter.setStates(states);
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
    protected void onDestroy() {
        if (db != null) db.close();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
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
        list.setDivider(new ColorDrawable(themeColor(R.attr.vyronDivider)));
        list.setDividerHeight(1);
    }

    // ------------------------------------------------------------------
    // Tabs
    // ------------------------------------------------------------------

    private void showTab(int tab) {
        currentTab = tab;
        for (int i = 0; i < tabViews.length; i++) {
            tabViews[i].setVisibility(i == tab ? View.VISIBLE : View.GONE);
            boolean selected = i == tab;
            navLabels[i].setTextColor(selected
                    ? getColor(R.color.accent_teal)
                    : themeColor(R.attr.vyronTextSecondary));
            navLabels[i].setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
        }
        // Search belongs to Home only.
        searchBox.setVisibility(tab == TAB_HOME ? View.VISIBLE : View.GONE);
        if (tab == TAB_PLAYLISTS) refreshPlaylistList();
        if (tab == TAB_NETWORK) refreshUrlHistory();
        if (tab == TAB_SETTINGS) refreshSettingsValues();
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
            } else {
                showPermissionPanel();
            }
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
            List<VideoItem> queue = homeAdapter.sectionVideos(homeAdapter.sectionAt(position));
            playQueue(queue, queue.indexOf(v));
        });
        homeList.setOnItemLongClickListener((parent, view, position, id) -> {
            VideoItem v = homeAdapter.videoAt(position);
            if (v == null) return false;
            List<VideoItem> queue = homeAdapter.sectionVideos(homeAdapter.sectionAt(position));
            showVideoMenu(v, queue, null, null);
            return true;
        });
    }

    private void rebuildHome() {
        if (!libraryLoaded) return;
        List<String> headers = new ArrayList<>();
        Map<String, List<VideoItem>> byHeader = new LinkedHashMap<>();

        if (!searchQuery.isEmpty()) {
            String q = searchQuery.toLowerCase(Locale.US);
            List<VideoItem> filtered = new ArrayList<>();
            for (VideoItem v : allVideos) {
                if (v.title != null && v.title.toLowerCase(Locale.US).contains(q)) {
                    filtered.add(v);
                }
            }
            headers.add(SEC_ALL);
            byHeader.put(SEC_ALL, filtered);
            homeEmpty.setText("No videos match your search.");
            homeEmpty.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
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

            headers.add(SEC_CONTINUE);
            byHeader.put(SEC_CONTINUE, cont);
            headers.add(SEC_RECENT);
            byHeader.put(SEC_RECENT, recent);
            headers.add(SEC_MOST);
            byHeader.put(SEC_MOST, most);
            headers.add(SEC_FAVORITES);
            byHeader.put(SEC_FAVORITES, favs);
            headers.add(SEC_ALL);
            byHeader.put(SEC_ALL, new ArrayList<>(allVideos));

            homeEmpty.setText(R.string.no_videos);
            homeEmpty.setVisibility(allVideos.isEmpty() ? View.VISIBLE : View.GONE);
        }
        homeAdapter.setSections(headers, byHeader);
        homeAdapter.setStates(states);
    }

    // ------------------------------------------------------------------
    // FOLDERS tab
    // ------------------------------------------------------------------

    private final Map<String, List<VideoItem>> folderMap = new LinkedHashMap<>();
    private final List<String> folderPaths = new ArrayList<>();

    private void setupFolders() {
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

        folderList.setOnItemClickListener((parent, view, position, id) ->
                openFolder(folderPaths.get(position)));
        findViewById(R.id.folder_back).setOnClickListener(v -> closeFolderDetail());

        folderVideosList.setOnItemClickListener((parent, view, position, id) -> {
            VideoItem v = folderVideosAdapter.getItem(position);
            List<VideoItem> queue = folderVideosAdapter.videos();
            playQueue(queue, queue.indexOf(v));
        });
        folderVideosList.setOnItemLongClickListener((parent, view, position, id) -> {
            VideoItem v = folderVideosAdapter.getItem(position);
            showVideoMenu(v, folderVideosAdapter.videos(), null, null);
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
    }

    private static String folderDisplayName(String folderPath) {
        if (folderPath == null || folderPath.isEmpty()) return "Unknown folder";
        int slash = folderPath.lastIndexOf('/');
        return slash >= 0 ? folderPath.substring(slash + 1) : folderPath;
    }

    private void openFolder(String folderPath) {
        openFolderPath = folderPath;
        folderNameView.setText(folderDisplayName(folderPath));
        List<VideoItem> videos = folderMap.get(folderPath);
        folderVideosAdapter.setVideos(videos != null ? videos : new ArrayList<>());
        folderVideosAdapter.setStates(states);
        folderList.setVisibility(View.GONE);
        folderDetail.setVisibility(View.VISIBLE);
    }

    private void closeFolderDetail() {
        openFolderPath = null;
        folderDetail.setVisibility(View.GONE);
        folderList.setVisibility(View.VISIBLE);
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
            name.setText(folderDisplayName(folderPath));
            int count = videos != null ? videos.size() : 0;
            meta.setText(count + (count == 1 ? " video  •  " : " videos  •  ")
                    + VideoItem.formatSize(totalSize));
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
    // SETTINGS tab
    // ------------------------------------------------------------------

    private void setupSettings() {
        valTheme = findViewById(R.id.val_theme);
        valSpeed = findViewById(R.id.val_speed);
        valSeek = findViewById(R.id.val_seek);
        valAutoplay = findViewById(R.id.val_autoplay);
        valResume = findViewById(R.id.val_resume);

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

        findViewById(R.id.row_about).setOnClickListener(v ->
                new AlertDialog.Builder(this)
                        .setTitle("About")
                        .setMessage("VYRON\nVersion 2.0\n"
                                + "Package: io.github.dipu69_star.vyron\n\n"
                                + "A native Android video player. Your videos and "
                                + "playback data never leave your device.")
                        .setPositiveButton("OK", null)
                        .show());

        refreshSettingsValues();
    }

    private void refreshSettingsValues() {
        if (valTheme == null) return;
        valTheme.setText(AppSettings.isLightTheme(this) ? "Light" : "Dark");
        valSpeed.setText(formatSpeed(AppSettings.defaultSpeed(this)) + "×");
        valSeek.setText(AppSettings.seekSeconds(this)
                + " seconds — for double-tap and the skip buttons");
        valAutoplay.setText(AppSettings.autoPlayNext(this) ? "On" : "Off");
        valResume.setText(AppSettings.resumeEnabled(this)
                ? "Resume where I left off" : "Always from start");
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
        List<String> labels = new ArrayList<>();
        List<Integer> codes = new ArrayList<>();
        labels.add("Play"); codes.add(0);
        labels.add("Add to playlist…"); codes.add(1);
        labels.add(isFav ? "Remove from favorites" : "Add to favorites"); codes.add(2);
        if (extraLabel != null) { labels.add(extraLabel); codes.add(3); }
        labels.add("Share"); codes.add(4);
        labels.add("File info"); codes.add(5);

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
