package io.github.dipu69_star.vyron;

import android.content.Context;
import android.graphics.Color;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Grid counterpart of {@link VideoAdapter} (2.1): big thumbnails with a
 * duration badge, NEW badge for never-played videos, favorite star and
 * multi-select checkboxes. Used by the Home "All Videos" grid and the
 * folder grid; both share the persisted view/sort settings.
 */
public class GridAdapter extends BaseAdapter {

    private final LayoutInflater inflater;
    private final Context appContext;
    private final int accentColor;
    private final List<VideoItem> videos = new ArrayList<>();
    private Map<String, VyronDb.State> states = new HashMap<>();
    private String lastPlayedKey;
    private boolean selecting = false;
    private Set<String> selected = new HashSet<>();

    public GridAdapter(Context context) {
        this.inflater = LayoutInflater.from(context);
        this.appContext = context.getApplicationContext();
        TypedValue tv = new TypedValue();
        this.accentColor = context.getTheme().resolveAttribute(R.attr.vyronAccent, tv, true)
                ? tv.data : Color.MAGENTA;
    }

    public void setVideos(List<VideoItem> newVideos) {
        videos.clear();
        if (newVideos != null) videos.addAll(newVideos);
        notifyDataSetChanged();
    }

    /** The list backing this adapter, in display order (the play queue). */
    public List<VideoItem> videos() {
        return videos;
    }

    public void setStates(Map<String, VyronDb.State> newStates) {
        states = newStates != null ? newStates : new HashMap<>();
        lastPlayedKey = lastPlayedKeyOf(states);
        notifyDataSetChanged();
    }

    /** Key of the most recently played video in the map, or null. */
    static String lastPlayedKeyOf(Map<String, VyronDb.State> states) {
        String best = null;
        long bestTs = 0;
        for (Map.Entry<String, VyronDb.State> e : states.entrySet()) {
            VyronDb.State s = e.getValue();
            if (s != null && s.lastPlayed > bestTs) {
                bestTs = s.lastPlayed;
                best = e.getKey();
            }
        }
        return best;
    }

    /**
     * "Newly added" test (3.4): the video entered the library
     * within the last {@code days} days. Before 3.4 the NEW badge
     * meant "never played"; the Settings slider now drives it.
     */
    static boolean isNewlyAdded(VideoItem v, int days) {
        if (v == null || days <= 0 || v.dateAddedSec <= 0) return false;
        long nowSec = System.currentTimeMillis() / 1000L;
        return nowSec - v.dateAddedSec <= days * 86400L;
    }

    public void setSelection(boolean selecting, Set<String> selectedKeys) {
        this.selecting = selecting;
        this.selected = selectedKeys != null ? selectedKeys : new HashSet<>();
        notifyDataSetChanged();
    }

    @Override
    public int getCount() {
        return videos.size();
    }

    @Override
    public VideoItem getItem(int position) {
        return videos.get(position);
    }

    @Override
    public long getItemId(int position) {
        return videos.get(position).id;
    }

    @Override
    public boolean hasStableIds() {
        return true;
    }

    private static class Holder {
        ImageView thumb;
        TextView title;
        TextView meta;
        TextView favStar;
        TextView newBadge;
        TextView lastPlayedBadge;
        TextView durationBadge;
        TextView badge;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        Holder h;
        if (convertView == null) {
            convertView = inflater.inflate(R.layout.item_video_grid, parent, false);
            h = new Holder();
            h.thumb = convertView.findViewById(R.id.thumb);
            h.title = convertView.findViewById(R.id.title);
            h.meta = convertView.findViewById(R.id.meta);
            h.favStar = convertView.findViewById(R.id.fav_star);
            h.newBadge = convertView.findViewById(R.id.new_badge);
            h.lastPlayedBadge = convertView.findViewById(R.id.last_played_badge);
            h.durationBadge = convertView.findViewById(R.id.duration_badge);
            h.badge = convertView.findViewById(R.id.sel_badge);
            convertView.setTag(h);
        } else {
            h = (Holder) convertView.getTag();
        }

        final VideoItem v = getItem(position);
        h.title.setText(v.title);
        h.durationBadge.setText(VideoItem.formatDuration(v.durationMs));

        StringBuilder meta = new StringBuilder();
        meta.append(VideoItem.formatSize(v.sizeBytes));
        if (v.width > 0 && v.height > 0) {
            meta.append("  •  ").append(v.width).append("×").append(v.height);
        }
        h.meta.setText(meta.toString());

        VyronDb.State st = states.get(v.key());
        h.favStar.setVisibility(st != null && st.favorite ? View.VISIBLE : View.GONE);
        h.newBadge.setVisibility(isNewlyAdded(v,
                AppSettings.newDays(appContext)) ? View.VISIBLE : View.GONE);
        h.lastPlayedBadge.setVisibility(AppSettings.markLastPlayed(appContext)
                && v.key().equals(lastPlayedKey) ? View.VISIBLE : View.GONE);

        boolean isSelected = selecting && selected.contains(v.key());
        h.badge.setVisibility(isSelected ? View.VISIBLE : View.GONE);
        if (isSelected) {
            VideoAdapter.styleSelBadge(h.badge, accentColor,
                    appContext.getResources().getDisplayMetrics().density);
        }
        VideoAdapter.moveNewBadge(h.newBadge, selecting);
        convertView.setBackgroundColor(isSelected
                ? Color.argb(46, Color.red(accentColor),
                        Color.green(accentColor), Color.blue(accentColor))
                : Color.TRANSPARENT);

        Thumbs.bind(h.thumb, v);
        return convertView;
    }
}
