package io.github.dipu69_star.vyron;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Browses one saved FTP / WebDAV server (2.4): folder navigation with
 * a back stack, video files playable through the loopback proxy (the
 * browsed folder's videos become the player's queue), other files
 * shown greyed. Loading happens off the UI thread; failures surface
 * as a message with tap-to-retry instead of a silent empty list.
 *
 * Since 2.5 it also browses Jellyfin servers: the root lists the
 * library views, a view opens as one flat, searchable list of its
 * playable items (Series entries stay folders and drill into their
 * episodes), and playback uses Jellyfin's direct stream URLs — no
 * proxy, Jellyfin serves Range requests itself. Jellyfin "paths"
 * in the back stack are pseudo-paths: "" (views), "view:&lt;id&gt;",
 * "series:&lt;id&gt;"; playable entries carry the bare item id.
 */
public class ServerBrowseActivity extends Activity {

    public static final String EXTRA_SERVER_ID = "server_id";

    private VyronDb db;
    private VyronDb.Server server;
    private String rootPath;
    private String currentPath;
    private final ArrayDeque<String> backStack = new ArrayDeque<>();
    private final ArrayDeque<String> labelStack = new ArrayDeque<>();
    private String currentLabel = "";
    private final List<NetEntry> entries = new ArrayList<>();
    /** Unfiltered rows (Jellyfin search); same content as entries
     *  whenever no filter text is present. */
    private final List<NetEntry> unfiltered = new ArrayList<>();
    private boolean loading;

    private JellyfinClient jellyfin;
    private EditText searchView;

    private TextView titleView;
    private TextView pathView;
    private Button backBtn;
    private ListView listView;
    private ProgressBar progress;
    private TextView emptyView;
    private EntryAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(AppSettings.isLightTheme(this)
                ? R.style.AppThemeLight : R.style.AppTheme);
        super.onCreate(savedInstanceState);
        // High-contrast dark overlay (3.4 fix): see LockActivity.
        if (!AppSettings.isLightTheme(this)
                && AppSettings.highContrastDark(this)) {
            getTheme().applyStyle(R.style.HighContrastDark, true);
        }
        getTheme().applyStyle(AppSettings.accentStyleRes(this), true);
        setContentView(R.layout.activity_server_browse);

        db = new VyronDb(this);
        long serverId = getIntent().getLongExtra(EXTRA_SERVER_ID, -1);
        server = db.getServer(serverId);
        if (server == null) {
            Toast.makeText(this, "Server not found", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        boolean isJellyfin = VyronDb.SERVER_JELLYFIN.equals(server.type);
        if (isJellyfin) {
            jellyfin = ServerSource.jellyfin(server,
                    AppSettings.deviceId(this));
            rootPath = "";
            currentLabel = "Libraries";
        } else {
            rootPath = ServerSource.normalizeBase(server.basePath);
        }
        currentPath = rootPath;

        titleView = findViewById(R.id.browse_title);
        pathView = findViewById(R.id.browse_path);
        backBtn = findViewById(R.id.browse_back);
        listView = findViewById(R.id.browse_list);
        progress = findViewById(R.id.browse_progress);
        emptyView = findViewById(R.id.browse_empty);
        searchView = findViewById(R.id.browse_search);
        titleView.setText(server.name);
        if (isJellyfin) {
            searchView.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(
                        CharSequence s, int a, int b, int c) { }
                @Override public void onTextChanged(
                        CharSequence s, int a, int b, int c) {
                    applyFilter();
                }
                @Override public void afterTextChanged(
                        android.text.Editable s) { }
            });
        }

        // Rows are glass cards with their own margins (2.6): no divider.
        listView.setDivider(null);
        listView.setDividerHeight(0);

        adapter = new EntryAdapter();
        listView.setAdapter(adapter);
        listView.setOnItemClickListener((parent, view, position, id) -> {
            NetEntry e = entries.get(position);
            if (e.directory) {
                backStack.push(currentPath);
                if (jellyfin != null) {
                    labelStack.push(currentLabel);
                    currentLabel = e.name;
                }
                load(e.path);
            } else if (playable(e)) {
                playFrom(e);
            } else {
                Toast.makeText(this, "Not a playable video file",
                        Toast.LENGTH_SHORT).show();
            }
        });
        listView.setOnItemLongClickListener((parent, view, position, id) -> {
            NetEntry e = entries.get(position);
            String meta;
            if (jellyfin != null) {
                meta = e.directory ? "Library / folder" : "Jellyfin video";
            } else {
                meta = e.directory ? "Folder"
                        : (e.size >= 0
                                ? VideoItem.formatSize(e.size)
                                : "Size unknown");
            }
            new AlertDialog.Builder(this)
                    .setTitle(e.name)
                    .setMessage((jellyfin != null ? "Item: " : "Path: ")
                            + e.path + "\n" + meta)
                    .setPositiveButton("OK", null)
                    .show();
            return true;
        });
        backBtn.setOnClickListener(v -> goBack());
        emptyView.setOnClickListener(v -> {
            if (!loading) load(currentPath);
        });

        load(currentPath);
    }

    @Override
    protected void onDestroy() {
        if (db != null) db.close();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (!backStack.isEmpty()) {
            goBack();
            return;
        }
        super.onBackPressed();
    }

    private void goBack() {
        if (backStack.isEmpty()) {
            finish();
            return;
        }
        if (jellyfin != null && !labelStack.isEmpty()) {
            currentLabel = labelStack.pop();
        }
        load(backStack.pop());
    }

    /** Playable rows: extension-checked files on FTP/WebDAV; every
     *  non-folder row on Jellyfin (the API only returns playable
     *  item types). */
    private boolean playable(NetEntry e) {
        return jellyfin != null ? !e.directory : e.isVideoFile();
    }

    /** Reapplies the Jellyfin search filter to the displayed rows. */
    private void applyFilter() {
        if (jellyfin == null || searchView == null) return;
        String q = searchView.getText().toString().trim()
                .toLowerCase(java.util.Locale.US);
        entries.clear();
        if (q.isEmpty()) {
            entries.addAll(unfiltered);
        } else {
            for (NetEntry e : unfiltered) {
                if (e.name.toLowerCase(java.util.Locale.US).contains(q)) {
                    entries.add(e);
                }
            }
        }
        adapter.notifyDataSetChanged();
        boolean none = entries.isEmpty();
        emptyView.setText(unfiltered.isEmpty()
                ? "Nothing here." : "No matches for your search.");
        emptyView.setVisibility(none ? View.VISIBLE : View.GONE);
        listView.setVisibility(none ? View.GONE : View.VISIBLE);
    }

    // ------------------------------------------------------------------

    private void load(final String path) {
        currentPath = path;
        pathView.setText(jellyfin != null ? currentLabel : path);
        backBtn.setText(backStack.isEmpty() ? "‹ Servers" : "‹ Up");
        // The search box belongs to Jellyfin item lists (not the
        // views root, not FTP/WebDAV folders).
        if (searchView != null) {
            boolean searchable = jellyfin != null && !path.isEmpty();
            searchView.setVisibility(searchable ? View.VISIBLE : View.GONE);
            if (!searchable) searchView.setText("");
        }
        loading = true;
        progress.setVisibility(View.VISIBLE);
        emptyView.setVisibility(View.GONE);
        listView.setVisibility(View.GONE);
        new Thread(() -> {
            List<NetEntry> result = null;
            String error = null;
            try {
                result = fetch(path);
            } catch (Exception e) {
                error = e.getMessage();
            }
            final List<NetEntry> done = result;
            final String failure = error;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                loading = false;
                progress.setVisibility(View.GONE);
                if (done == null) {
                    entries.clear();
                    unfiltered.clear();
                    adapter.notifyDataSetChanged();
                    emptyView.setText("Could not open this folder."
                            + (failure != null ? "\n" + failure : "")
                            + "\n\nTap to retry.");
                    emptyView.setVisibility(View.VISIBLE);
                    return;
                }
                unfiltered.clear();
                unfiltered.addAll(done);
                entries.clear();
                entries.addAll(done);
                adapter.notifyDataSetChanged();
                if (entries.isEmpty()) {
                    emptyView.setText(jellyfin != null
                            ? "Nothing here." : "This folder is empty.");
                    emptyView.setVisibility(View.VISIBLE);
                } else {
                    listView.setVisibility(View.VISIBLE);
                }
            });
        }, "vyron-browse").start();
    }

    /** One directory listing, on a background thread. */
    private List<NetEntry> fetch(String path) throws IOException {
        List<NetEntry> result;
        if (jellyfin != null) {
            result = fetchJellyfin(path);
        } else if (VyronDb.SERVER_WEBDAV.equals(server.type)) {
            result = ServerSource.webDav(server).list(path);
        } else {
            FtpClient ftp = new FtpClient();
            try {
                ftp.connect(server.host, server.effectivePort(),
                        server.username, server.password);
                result = ftp.list(path);
            } finally {
                ftp.disconnect();
            }
        }
        // Folders first, then files, each in natural name order
        // (3.4): embedded numbers compare by value, so episode
        // files line up E2 before E10 here too.
        Collections.sort(result, (a, b) -> {
            if (a.directory != b.directory) return a.directory ? -1 : 1;
            return NaturalSort.compare(a.name, b.name);
        });
        return result;
    }

    /**
     * One Jellyfin listing: the views root, or the flattened items
     * of a view / series. Also persists a refreshed sign-in token
     * when authentication renewed it.
     */
    private List<NetEntry> fetchJellyfin(String path) throws IOException {
        List<JellyfinClient.Item> items;
        if (path.isEmpty()) {
            items = jellyfin.views();
        } else if (path.startsWith("view:")) {
            items = jellyfin.items(path.substring("view:".length()), true);
        } else if (path.startsWith("series:")) {
            items = jellyfin.items(path.substring("series:".length()), true);
        } else {
            items = jellyfin.items(path, true);
        }
        // Cache a renewed token so the next open skips re-auth.
        String token = jellyfin.accessToken();
        String userId = jellyfin.userId();
        if (token != null && userId != null
                && (!token.equals(server.token)
                        || !userId.equals(server.remoteUserId))) {
            server.token = token;
            server.remoteUserId = userId;
            db.saveServerToken(server.id, token, userId);
        }
        List<NetEntry> result = new ArrayList<>();
        for (JellyfinClient.Item item : items) {
            String entryPath;
            if (item.folder) {
                entryPath = path.isEmpty()
                        ? "view:" + item.id : "series:" + item.id;
            } else {
                entryPath = item.id;
            }
            result.add(new NetEntry(item.title, entryPath, item.folder, -1));
        }
        return result;
    }

    /**
     * Plays a video file: the folder's video files become the queue,
     * each registered with the loopback proxy, and the player opens
     * on the tapped one.
     */
    private void playFrom(NetEntry tapped) {
        ArrayList<String> keys = new ArrayList<>();
        ArrayList<String> uris = new ArrayList<>();
        ArrayList<String> titles = new ArrayList<>();
        ArrayList<Long> idList = new ArrayList<>();
        int index = -1;
        try {
            for (NetEntry e : entries) {
                if (!playable(e)) continue;
                if (e.path.equals(tapped.path)) index = keys.size();
                if (jellyfin != null) {
                    // Direct stream URL: Jellyfin serves Range itself.
                    keys.add(ServerSource.jellyfinPlayKey(server, e.path));
                    uris.add(jellyfin.streamUrl(e.path));
                } else {
                    keys.add(ServerSource.playKey(server, e.path));
                    uris.add(StreamProxy.get().register(
                            ServerSource.upstream(server, e.path, e.name)));
                }
                titles.add(e.name);
                idList.add(-1L);
            }
        } catch (IOException e) {
            Toast.makeText(this, "Could not start playback: "
                    + e.getMessage(), Toast.LENGTH_LONG).show();
            return;
        }
        if (index < 0) return;
        // Foreground playback takes over from any background session.
        if (PlaybackService.isActive()) PlaybackService.stop(this);
        long[] ids = new long[idList.size()];
        for (int i = 0; i < ids.length; i++) ids[i] = idList.get(i);
        Intent intent = new Intent(this, PlayerActivity.class);
        intent.putStringArrayListExtra(PlayerActivity.EXTRA_PATHS, keys);
        intent.putStringArrayListExtra(PlayerActivity.EXTRA_URIS, uris);
        intent.putStringArrayListExtra(PlayerActivity.EXTRA_TITLES, titles);
        intent.putExtra(PlayerActivity.EXTRA_IDS, ids);
        intent.putExtra(PlayerActivity.EXTRA_INDEX, index);
        intent.putExtra(PlayerActivity.EXTRA_URI, uris.get(index));
        intent.putExtra(PlayerActivity.EXTRA_TITLE, titles.get(index));
        intent.putExtra(PlayerActivity.EXTRA_ID, -1L);
        startActivity(intent);
    }

    // ------------------------------------------------------------------

    private class EntryAdapter extends BaseAdapter {
        @Override public int getCount() { return entries.size(); }
        @Override public Object getItem(int position) { return entries.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            if (convertView == null) {
                convertView = getLayoutInflater()
                        .inflate(R.layout.item_net_entry, parent, false);
            }
            NetEntry e = entries.get(position);
            TextView name = convertView.findViewById(R.id.entry_name);
            TextView meta = convertView.findViewById(R.id.entry_meta);
            name.setText(e.directory ? e.name + " /" : e.name);
            if (e.directory) {
                meta.setText(jellyfin != null ? "Library / folder" : "Folder");
            } else if (jellyfin != null) {
                meta.setText("Jellyfin video");
            } else if (e.size >= 0) {
                meta.setText(VideoItem.formatSize(e.size)
                        + (e.isVideoFile() ? "" : " — not a video"));
            } else {
                meta.setText(e.isVideoFile() ? "Video" : "Not a video");
            }
            // Non-video files are greyed out; everything else is normal.
            float alpha = e.directory || playable(e) ? 1f : 0.45f;
            name.setAlpha(alpha);
            meta.setAlpha(alpha);
            return convertView;
        }
    }
}
