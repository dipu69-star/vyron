package io.github.dipu69_star.vyron;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import org.videolan.libvlc.LibVLC;
import org.videolan.libvlc.Media;
import org.videolan.libvlc.interfaces.IMedia;
import org.videolan.libvlc.util.Extensions;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * SMB share browser (3.1). Lists a share's folders and video files by
 * parsing an smb:// directory with LibVLC (its smb2/libdsm access
 * modules — verified present in the bundled libvlc.so) and reading
 * the media's subitems. Files play in PlayerActivity through the VLC
 * engine, with the share's credentials passed as media options.
 * A direct-path field covers shares whose listing fails: any smb://
 * file URL can be played straight away.
 */
public class SmbActivity extends Activity {

    public static final String EXTRA_INDEX = "smb_index";

    private static final long LIST_TIMEOUT_MS = 15000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private AppSettings.SmbLocation location;
    private LibVLC libVlc;

    private TextView titleView;
    private TextView statusView;
    private ListView listView;
    private EditText directInput;
    private SmbListAdapter adapter;

    private final List<Entry> entries = new ArrayList<>();
    private final Deque<String> urlStack = new ArrayDeque<>();
    private String currentUrl;
    private Media parsingMedia;
    private int parseGen = 0;
    private boolean listing = false;

    private static class Entry {
        final String name;
        final String url;
        final boolean directory;

        Entry(String name, String url, boolean directory) {
            this.name = name;
            this.url = url;
            this.directory = directory;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Theme pattern (vc22 audit fix): same gap as the
        // duplicates screen — Light theme, high contrast and the
        // accent/dynamic/seasonal tint now land here too.
        boolean light = AppSettings.isLightTheme(this);
        setTheme(light ? R.style.AppThemeLight : R.style.AppTheme);
        super.onCreate(savedInstanceState);
        if (!light && AppSettings.highContrastDark(this)) {
            getTheme().applyStyle(R.style.HighContrastDark, true);
        }
        getTheme().applyStyle(AppSettings.accentStyleRes(this), true);
        int index = getIntent().getIntExtra(EXTRA_INDEX, -1);
        List<AppSettings.SmbLocation> locations = AppSettings.smbLocations(this);
        if (index < 0 || index >= locations.size()) {
            Toast.makeText(this, "Share not found", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        location = locations.get(index);
        libVlc = VlcEngine.newLibVlc(this);

        float density = getResources().getDisplayMetrics().density;
        int pad = (int) (16 * density);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        TypedValue bg = new TypedValue();
        if (getTheme().resolveAttribute(R.attr.vyronBg, bg, true)) {
            root.setBackgroundColor(bg.data);
        }

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(android.view.Gravity.CENTER_VERTICAL);
        header.setPadding(pad / 2, (int) (6 * density), pad, (int) (6 * density));
        Button back = new Button(this);
        back.setText("‹ Back");
        back.setOnClickListener(v -> goBack());
        header.addView(back);
        titleView = new TextView(this);
        titleView.setTextSize(17);
        titleView.setTypeface(null, android.graphics.Typeface.BOLD);
        TypedValue fg = new TypedValue();
        if (getTheme().resolveAttribute(R.attr.vyronTextPrimary, fg, true)) {
            titleView.setTextColor(fg.data);
        }
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        titleParams.setMarginStart((int) (10 * density));
        header.addView(titleView, titleParams);
        root.addView(header);

        statusView = new TextView(this);
        statusView.setPadding(pad, 0, pad, (int) (8 * density));
        statusView.setTextSize(13);
        root.addView(statusView);

        listView = new ListView(this);
        adapter = new SmbListAdapter();
        listView.setAdapter(adapter);
        root.addView(listView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        listView.setOnItemClickListener((parent, view, position, id) -> {
            Entry e = entries.get(position);
            if (e.directory) {
                urlStack.push(currentUrl);
                listDirectory(e.url);
            } else {
                playFile(e.url, e.name);
            }
        });

        TextView directLabel = new TextView(this);
        directLabel.setText("Or play a file path directly:");
        directLabel.setPadding(pad, (int) (10 * density), pad, 0);
        directLabel.setTextSize(13);
        root.addView(directLabel);
        LinearLayout directRow = new LinearLayout(this);
        directRow.setOrientation(LinearLayout.HORIZONTAL);
        directRow.setPadding(pad, (int) (4 * density), pad, (int) (10 * density));
        directInput = new EditText(this);
        directInput.setHint("smb://host/share/movie.mkv");
        directInput.setSingleLine(true);
        directRow.addView(directInput, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button playBtn = new Button(this);
        playBtn.setText("Play");
        playBtn.setOnClickListener(v -> {
            String url = directInput.getText().toString().trim();
            if (url.isEmpty()) return;
            if (!url.startsWith("smb://")) {
                url = location.rootUrl()
                        + (url.startsWith("/") ? "" : "/") + url;
            }
            playFile(url, displayName(url));
        });
        directRow.addView(playBtn);
        root.addView(directRow);

        setContentView(root);
        listDirectory(location.rootUrl());
    }

    @Override
    public void onBackPressed() {
        if (!urlStack.isEmpty()) {
            goBack();
        } else {
            super.onBackPressed();
        }
    }

    private void goBack() {
        if (!urlStack.isEmpty()) {
            listDirectory(urlStack.pop());
        } else {
            finish();
        }
    }

    /** Media options carrying the share's credentials (non-empty only). */
    private String[] credentialOptions() {
        List<String> opts = new ArrayList<>();
        opts.add(":network-caching=1000");
        if (location.username != null && !location.username.isEmpty()) {
            opts.add(":smb-user=" + location.username);
        }
        if (location.password != null && !location.password.isEmpty()) {
            opts.add(":smb-pwd=" + location.password);
        }
        if (location.domain != null && !location.domain.isEmpty()) {
            opts.add(":smb-domain=" + location.domain);
        }
        return opts.toArray(new String[0]);
    }

    private void listDirectory(final String url) {
        currentUrl = url;
        titleView.setText(displayName(url.isEmpty() ? location.rootUrl() : url));
        statusView.setText("Loading…");
        entries.clear();
        adapter.notifyDataSetChanged();
        listing = true;
        final int gen = ++parseGen;
        cancelParsing();

        final Media media = new Media(libVlc, Uri.parse(url));
        for (String opt : credentialOptions()) media.addOption(opt);
        parsingMedia = media;
        media.setEventListener(event -> {
            if (event.type == IMedia.Event.ParsedChanged) {
                handler.post(() -> onParsed(gen, media));
            }
        });
        media.parseAsync(IMedia.Parse.ParseNetwork);
        handler.postDelayed(() -> {
            if (listing && gen == parseGen) {
                listing = false;
                statusView.setText("Couldn't list this share — check the "
                        + "address and credentials, or play a file path "
                        + "directly below.");
            }
        }, LIST_TIMEOUT_MS);
    }

    private void onParsed(int gen, Media media) {
        if (gen != parseGen) return;
        listing = false;
        List<Entry> dirs = new ArrayList<>();
        List<Entry> files = new ArrayList<>();
        try {
            org.videolan.libvlc.interfaces.IMediaList list = media.subItems();
            if (list != null) {
                for (int i = 0; i < list.getCount(); i++) {
                    IMedia item = list.getMediaAt(i);
                    if (item == null || item.getUri() == null) continue;
                    String itemUrl = item.getUri().toString();
                    String name = displayName(itemUrl);
                    if (item.getType() == IMedia.Type.Directory) {
                        dirs.add(new Entry(name, itemUrl, true));
                    } else if (isVideoFile(name)) {
                        files.add(new Entry(name, itemUrl, false));
                    }
                }
            }
        } catch (Exception ignored) {
        }
        entries.clear();
        entries.addAll(dirs);
        entries.addAll(files);
        adapter.notifyDataSetChanged();
        statusView.setText(entries.isEmpty()
                ? "No folders or video files here — or the share couldn't "
                        + "be listed. You can play a file path directly below."
                : entries.size() + " items");
    }

    private void cancelParsing() {
        if (parsingMedia != null) {
            try {
                parsingMedia.release();
            } catch (Exception ignored) {
            }
            parsingMedia = null;
        }
    }

    private static boolean isVideoFile(String name) {
        int dot = name.lastIndexOf('.');
        if (dot < 0) return false;
        String ext = name.substring(dot).toLowerCase(java.util.Locale.US);
        if (Extensions.VIDEO.contains(ext)) return true;
        // Extensions sets have shipped both ".mkv" and "mkv" spellings.
        return Extensions.VIDEO.contains(ext.substring(1));
    }

    /** Last URL path segment, URL-decoded, for display. */
    private static String displayName(String url) {
        String trimmed = url;
        while (trimmed.endsWith("/")) trimmed = trimmed.substring(0, trimmed.length() - 1);
        int slash = trimmed.lastIndexOf('/');
        String name = slash >= 0 ? trimmed.substring(slash + 1) : trimmed;
        try {
            return URLDecoder.decode(name, "UTF-8");
        } catch (UnsupportedEncodingException | IllegalArgumentException e) {
            return name;
        }
    }

    private void playFile(String url, String name) {
        ArrayList<String> paths = new ArrayList<>();
        paths.add(url);
        ArrayList<String> uris = new ArrayList<>();
        uris.add(url);
        ArrayList<String> titles = new ArrayList<>();
        titles.add(name);
        Intent intent = new Intent(this, PlayerActivity.class);
        intent.putStringArrayListExtra(PlayerActivity.EXTRA_PATHS, paths);
        intent.putStringArrayListExtra(PlayerActivity.EXTRA_URIS, uris);
        intent.putStringArrayListExtra(PlayerActivity.EXTRA_TITLES, titles);
        intent.putExtra(PlayerActivity.EXTRA_IDS, new long[]{-1});
        intent.putExtra(PlayerActivity.EXTRA_INDEX, 0);
        intent.putExtra(PlayerActivity.EXTRA_VLC_OPTIONS, credentialOptions());
        startActivity(intent);
    }

    @Override
    protected void onDestroy() {
        parseGen++;
        cancelParsing();
        if (libVlc != null) {
            try {
                libVlc.release();
            } catch (Exception ignored) {
            }
            libVlc = null;
        }
        super.onDestroy();
    }

    private class SmbListAdapter extends BaseAdapter {
        @Override public int getCount() { return entries.size(); }
        @Override public Object getItem(int position) { return entries.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            if (convertView == null) {
                convertView = getLayoutInflater()
                        .inflate(R.layout.item_server, parent, false);
            }
            Entry e = entries.get(position);
            TextView name = convertView.findViewById(R.id.server_name);
            TextView meta = convertView.findViewById(R.id.server_meta);
            name.setText(e.name);
            meta.setText(e.directory ? "Folder" : "Video • tap to play");
            return convertView;
        }
    }
}
