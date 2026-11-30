package io.github.dipu69_star.vyron;

import android.content.Context;
import android.graphics.Color;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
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
    private final int accentColor;
    private final List<VideoItem> videos = new ArrayList<>();
    private Map<String, VyronDb.State> states = new HashMap<>();
    private boolean selecting = false;
    private Set<String> selected = new HashSet<>();

    public GridAdapter(Context context) {
        this.inflater = LayoutInflater.from(context);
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
        notifyDataSetChanged();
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

    /** A video counts as NEW until it has been played at least once. */
    static boolean isNew(VyronDb.State st) {
        return st == null || (st.playCount == 0 && st.position == 0 && !st.completed);
    }

    private static class Holder {
        ImageView thumb;
        TextView title;
        TextView meta;
        TextView favStar;
        TextView newBadge;
        TextView durationBadge;
        CheckBox check;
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
            h.durationBadge = convertView.findViewById(R.id.duration_badge);
            h.check = convertView.findViewById(R.id.row_check);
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
        h.newBadge.setVisibility(isNew(st) ? View.VISIBLE : View.GONE);

        boolean isSelected = selecting && selected.contains(v.key());
        h.check.setVisibility(selecting ? View.VISIBLE : View.GONE);
        h.check.setChecked(isSelected);
        convertView.setBackgroundColor(isSelected
                ? Color.argb(46, Color.red(accentColor),
                        Color.green(accentColor), Color.blue(accentColor))
                : Color.TRANSPARENT);

        Thumbs.bind(h.thumb, v);
        return convertView;
    }
}
