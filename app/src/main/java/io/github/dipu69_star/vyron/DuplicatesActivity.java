package io.github.dipu69_star.vyron;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentUris;
import android.content.IntentSender;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

/**
 * Duplicate finder (3.1). Groups videos that are very likely copies
 * of each other using only MediaStore metadata (no content hashing):
 * same file size with durations within one second, or same display
 * name with the same size. Copies can be multi-selected (long-press,
 * the same pattern as the library) and deleted through the same
 * MediaStore delete flow as the main library, including the
 * scoped-storage consent retry.
 */
public class DuplicatesActivity extends Activity {

    private static final int REQ_CONSENT = 2001;
    private static final int RES_OK = 0;
    private static final int RES_FAIL = 1;
    private static final int RES_PENDING = 2;

    private TextView summaryView;
    private LinearLayout selectionBar;
    private TextView selCount;
    private ListView listView;
    private DupAdapter adapter;
    private VyronDb db;

    private List<List<VideoItem>> groups = new ArrayList<>();
    private final List<Object> rows = new ArrayList<>(); // String header | VideoItem

    private boolean selecting = false;
    private final Set<String> selectedKeys = new HashSet<>();

    private final Queue<VideoItem> deleteQueue = new ArrayDeque<>();
    private int deleteDone = 0;
    private int deleteFailed = 0;
    private boolean deletePending = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Theme pattern (vc22 audit fix): this screen used to skip
        // it entirely, so Light theme, high contrast and the
        // accent/dynamic/seasonal tint never reached it.
        boolean light = AppSettings.isLightTheme(this);
        setTheme(light ? R.style.AppThemeLight : R.style.AppTheme);
        super.onCreate(savedInstanceState);
        if (!light && AppSettings.highContrastDark(this)) {
            getTheme().applyStyle(R.style.HighContrastDark, true);
        }
        getTheme().applyStyle(AppSettings.accentStyleRes(this), true);
        db = new VyronDb(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        TypedValue bg = new TypedValue();
        if (getTheme().resolveAttribute(R.attr.vyronBg, bg, true)) {
            root.setBackgroundColor(bg.data);
        }
        float density = getResources().getDisplayMetrics().density;
        int pad = (int) (16 * density);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(android.view.Gravity.CENTER_VERTICAL);
        header.setPadding(pad / 2, (int) (6 * density), pad, (int) (6 * density));
        Button back = new Button(this);
        back.setText("‹ Library");
        back.setOnClickListener(v -> finish());
        header.addView(back);
        TextView title = new TextView(this);
        title.setText("Duplicates");
        title.setTextSize(18);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        TypedValue fg = new TypedValue();
        if (getTheme().resolveAttribute(R.attr.vyronTextPrimary, fg, true)) {
            title.setTextColor(fg.data);
        }
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        titleParams.setMarginStart((int) (10 * density));
        header.addView(title, titleParams);
        root.addView(header);

        summaryView = new TextView(this);
        summaryView.setPadding(pad, 0, pad, (int) (8 * density));
        summaryView.setTextSize(13);
        root.addView(summaryView);

        selectionBar = new LinearLayout(this);
        selectionBar.setOrientation(LinearLayout.HORIZONTAL);
        selectionBar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        selectionBar.setPadding(pad / 2, (int) (4 * density), pad / 2,
                (int) (4 * density));
        selectionBar.setVisibility(View.GONE);
        TypedValue barBg = new TypedValue();
        if (getTheme().resolveAttribute(R.attr.vyronSurface, barBg, true)) {
            selectionBar.setBackgroundColor(barBg.data);
        }
        selCount = new TextView(this);
        selCount.setTextSize(15);
        selCount.setTypeface(null, android.graphics.Typeface.BOLD);
        if (getTheme().resolveAttribute(R.attr.vyronTextPrimary, fg, true)) {
            selCount.setTextColor(fg.data);
        }
        selectionBar.addView(selCount, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        // vc22: the bar matches the library's redesigned selection
        // chrome — icon buttons, no grey slabs. Delete keeps its
        // confirm dialog; ✕ exits selection.
        android.widget.ImageButton deleteBtn = new android.widget.ImageButton(this);
        deleteBtn.setImageResource(R.drawable.ic_delete);
        deleteBtn.setBackgroundResource(R.drawable.sel_delete_bg);
        deleteBtn.setImageTintList(
                android.content.res.ColorStateList.valueOf(0xFFE5534B));
        deleteBtn.setContentDescription("Delete selected");
        int btnPad = (int) (11 * density);
        deleteBtn.setPadding(btnPad, btnPad, btnPad, btnPad);
        deleteBtn.setOnClickListener(v -> confirmDeleteSelection());
        int btnSize = (int) (46 * density);
        selectionBar.addView(deleteBtn, new LinearLayout.LayoutParams(
                btnSize, btnSize));
        android.widget.ImageButton cancelBtn = new android.widget.ImageButton(this);
        cancelBtn.setImageResource(R.drawable.ic_close);
        cancelBtn.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        if (getTheme().resolveAttribute(R.attr.vyronTextPrimary, fg, true)) {
            cancelBtn.setImageTintList(
                    android.content.res.ColorStateList.valueOf(fg.data));
        }
        cancelBtn.setContentDescription("Exit selection");
        cancelBtn.setPadding(btnPad, btnPad, btnPad, btnPad);
        cancelBtn.setOnClickListener(v -> exitSelection());
        LinearLayout.LayoutParams cancelParams = new LinearLayout.LayoutParams(
                btnSize, btnSize);
        cancelParams.setMarginStart((int) (4 * density));
        selectionBar.addView(cancelBtn, cancelParams);
        root.addView(selectionBar);

        listView = new ListView(this);
        adapter = new DupAdapter();
        listView.setAdapter(adapter);
        root.addView(listView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        listView.setOnItemClickListener((parent, view, position, id) -> {
            Object row = rows.get(position);
            if (row instanceof VideoItem && selecting) {
                toggleSelected((VideoItem) row);
            }
        });
        listView.setOnItemLongClickListener((parent, view, position, id) -> {
            Object row = rows.get(position);
            if (row instanceof VideoItem && !selecting) {
                selecting = true;
                selectedKeys.add(((VideoItem) row).key());
                refreshSelectionUi();
            }
            return true;
        });

        setContentView(root);
        rescan();
    }

    // ------------------------------------------------------------------
    // Grouping
    // ------------------------------------------------------------------

    /**
     * The duplicate rules, shared with the library's Duplicates row
     * count: (same size AND duration within 1s) OR (same name AND
     * same size). Groups of fewer than two are dropped.
     */
    static List<List<VideoItem>> findGroups(List<VideoItem> videos) {
        Map<String, List<VideoItem>> merged = new LinkedHashMap<>();

        // Rule 1: same size, durations within a second (sweep by size,
        // then duration, chaining neighbours).
        List<VideoItem> bySize = new ArrayList<>(videos);
        bySize.sort(Comparator.comparingLong((VideoItem v) -> v.sizeBytes)
                .thenComparingLong(v -> v.durationMs));
        List<VideoItem> run = new ArrayList<>();
        for (VideoItem v : bySize) {
            if (!run.isEmpty()) {
                VideoItem prev = run.get(run.size() - 1);
                if (v.sizeBytes != prev.sizeBytes || v.sizeBytes == 0
                        || Math.abs(v.durationMs - prev.durationMs) > 1000) {
                    addGroup(merged, run);
                    run = new ArrayList<>();
                }
            }
            run.add(v);
        }
        addGroup(merged, run);

        // Rule 2: same display name and same size.
        Map<String, List<VideoItem>> byName = new HashMap<>();
        for (VideoItem v : videos) {
            if (v.sizeBytes == 0 || v.title == null) continue;
            String key = v.title + "\n" + v.sizeBytes;
            List<VideoItem> list = byName.get(key);
            if (list == null) {
                list = new ArrayList<>();
                byName.put(key, list);
            }
            list.add(v);
        }
        for (List<VideoItem> list : byName.values()) addGroup(merged, list);

        List<List<VideoItem>> out = new ArrayList<>(merged.values());
        // Biggest reclaimable first.
        out.sort((a, b) -> Long.compare(reclaimable(b), reclaimable(a)));
        return out;
    }

    private static void addGroup(Map<String, List<VideoItem>> merged,
                                 List<VideoItem> run) {
        if (run.size() < 2) return;
        List<String> keys = new ArrayList<>();
        for (VideoItem v : run) keys.add(v.key());
        keys.sort(null);
        merged.put(String.join("\n", keys), new ArrayList<>(run));
    }

    private static long reclaimable(List<VideoItem> group) {
        long sum = 0;
        for (int i = 1; i < group.size(); i++) sum += group.get(i).sizeBytes;
        return sum;
    }

    // ------------------------------------------------------------------
    // Scanning + rows
    // ------------------------------------------------------------------

    private void rescan() {
        new Thread(() -> {
            final List<VideoItem> videos = queryVideos();
            runOnUiThread(() -> {
                groups = findGroups(videos);
                rebuildRows();
            });
        }).start();
    }

    private void rebuildRows() {
        rows.clear();
        long reclaimableTotal = 0;
        for (List<VideoItem> group : groups) {
            long reclaimable = reclaimable(group);
            reclaimableTotal += reclaimable;
            rows.add(group.size() + " copies • "
                    + VideoItem.formatSize(reclaimable) + " reclaimable");
            rows.addAll(group);
        }
        adapter.notifyDataSetChanged();
        summaryView.setText(groups.isEmpty()
                ? "No duplicate videos found."
                : groups.size() + " groups • "
                        + VideoItem.formatSize(reclaimableTotal)
                        + " could be freed");
    }

    /** Same MediaStore projection as the main library scan. */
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
        try (Cursor cursor = getContentResolver().query(collection, projection,
                null, null, MediaStore.Video.Media.DATE_ADDED + " DESC")) {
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
        } catch (Exception ignored) {
        }
        return out;
    }

    // ------------------------------------------------------------------
    // Selection + delete (same flow as the main library)
    // ------------------------------------------------------------------

    private void toggleSelected(VideoItem v) {
        if (!selectedKeys.remove(v.key())) selectedKeys.add(v.key());
        refreshSelectionUi();
    }

    private void exitSelection() {
        selecting = false;
        selectedKeys.clear();
        refreshSelectionUi();
    }

    private void refreshSelectionUi() {
        selectionBar.setVisibility(selecting ? View.VISIBLE : View.GONE);
        selCount.setText(selectedKeys.size() + " selected");
        adapter.notifyDataSetChanged();
    }

    private void confirmDeleteSelection() {
        if (selectedKeys.isEmpty()) return;
        final List<VideoItem> videos = new ArrayList<>();
        for (List<VideoItem> group : groups) {
            for (VideoItem v : group) {
                if (selectedKeys.contains(v.key())) videos.add(v);
            }
        }
        if (videos.isEmpty()) return;
        new AlertDialog.Builder(this)
                .setTitle("Delete " + videos.size()
                        + (videos.size() == 1 ? " video?" : " videos?"))
                .setMessage("The files will be permanently deleted "
                        + "from this device.")
                .setPositiveButton("Delete", (d, w) -> {
                    deleteQueue.clear();
                    deleteQueue.addAll(videos);
                    deleteDone = 0;
                    deleteFailed = 0;
                    processDeleteQueue();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void processDeleteQueue() {
        VideoItem v = deleteQueue.peek();
        if (v == null) {
            String msg = "Deleted " + deleteDone
                    + (deleteDone == 1 ? " video" : " videos");
            if (deleteFailed > 0) {
                msg += " — " + deleteFailed + " couldn't be deleted";
            }
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
            exitSelection();
            rescan();
            return;
        }
        int res = attemptDelete(v);
        if (res == RES_OK) {
            deleteQueue.poll();
            deleteDone++;
            db.deletePath(v.key());
            processDeleteQueue();
        } else if (res == RES_FAIL) {
            deleteQueue.poll();
            deleteFailed++;
            processDeleteQueue();
        } else {
            deletePending = true; // retried from onActivityResult
        }
    }

    private int attemptDelete(VideoItem v) {
        try {
            int rows = getContentResolver().delete(v.uri, null, null);
            return rows > 0 ? RES_OK : RES_FAIL;
        } catch (SecurityException e) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                IntentSender sender = ScopedOps.consentSender(e);
                if (sender != null) {
                    try {
                        startIntentSenderForResult(sender, REQ_CONSENT,
                                null, 0, 0, 0);
                        return RES_PENDING;
                    } catch (IntentSender.SendIntentException ignored) {
                    }
                }
            }
            return RES_FAIL;
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode,
                                    android.content.Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_CONSENT && deletePending) {
            deletePending = false;
            if (resultCode == RESULT_OK) {
                processDeleteQueue(); // retry the head item
            } else {
                // Consent refused: count the head as failed, move on.
                if (deleteQueue.poll() != null) deleteFailed++;
                processDeleteQueue();
            }
        }
    }

    // ------------------------------------------------------------------
    // Rows
    // ------------------------------------------------------------------

    private class DupAdapter extends BaseAdapter {
        @Override public int getCount() { return rows.size(); }
        @Override public Object getItem(int position) { return rows.get(position); }
        @Override public long getItemId(int position) { return position; }
        @Override public int getViewTypeCount() { return 2; }
        @Override public int getItemViewType(int position) {
            return rows.get(position) instanceof String ? 0 : 1;
        }
        @Override public boolean isEnabled(int position) {
            return rows.get(position) instanceof VideoItem;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            Object row = rows.get(position);
            if (row instanceof String) {
                TextView header = convertView instanceof TextView
                        ? (TextView) convertView : new TextView(DuplicatesActivity.this);
                header.setText((String) row);
                header.setTextSize(13);
                header.setTypeface(null, android.graphics.Typeface.BOLD);
                float density = getResources().getDisplayMetrics().density;
                header.setPadding((int) (16 * density), (int) (12 * density),
                        (int) (16 * density), (int) (4 * density));
                TypedValue fg = new TypedValue();
                if (getTheme().resolveAttribute(R.attr.vyronTextSecondary, fg, true)) {
                    header.setTextColor(fg.data);
                }
                return header;
            }
            VideoItem v = (VideoItem) row;
            if (convertView == null || convertView instanceof TextView) {
                convertView = getLayoutInflater()
                        .inflate(R.layout.item_video, parent, false);
            }
            ImageView thumb = convertView.findViewById(R.id.thumb);
            TextView title = convertView.findViewById(R.id.title);
            TextView meta = convertView.findViewById(R.id.meta);
            TextView badge = convertView.findViewById(R.id.sel_badge);
            TextView newBadge = convertView.findViewById(R.id.new_badge);
            title.setText(v.title);
            StringBuilder sb = new StringBuilder();
            sb.append(VideoItem.formatDuration(v.durationMs));
            sb.append("  •  ").append(VideoItem.formatSize(v.sizeBytes));
            if (v.width > 0 && v.height > 0) {
                sb.append("  •  ").append(v.width).append("×").append(v.height);
            }
            if (v.path != null) sb.append("\n").append(v.path);
            meta.setText(sb.toString());
            boolean isSelected = selecting && selectedKeys.contains(v.key());
            // vc22: same affordance as the library rows — round
            // check badge on the thumbnail + a soft accent wash,
            // and the glass card background restored on unselect.
            badge.setVisibility(isSelected ? View.VISIBLE : View.GONE);
            int accent = AppSettings.accentColorValue(DuplicatesActivity.this);
            if (isSelected) {
                VideoAdapter.styleSelBadge(badge, accent,
                        getResources().getDisplayMetrics().density);
                convertView.setBackgroundColor(android.graphics.Color.argb(
                        46, android.graphics.Color.red(accent),
                        android.graphics.Color.green(accent),
                        android.graphics.Color.blue(accent)));
            } else {
                convertView.setBackgroundResource(R.drawable.glass_card_sm);
            }
            if (newBadge != null) {
                VideoAdapter.moveNewBadge(newBadge, selecting);
            }
            Thumbs.bind(thumb, v);
            return convertView;
        }
    }
}
