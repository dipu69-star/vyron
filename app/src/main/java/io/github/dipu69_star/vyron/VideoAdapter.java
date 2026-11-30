package io.github.dipu69_star.vyron;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * List adapter for video rows (thumbnail, title, meta line, watched-progress
 * bar, favorite star). Used by the folder view, playlist view and anywhere a
 * plain video list is needed. Progress/favorite state comes from VyronDb via
 * {@link #setStates(Map)}.
 */
public class VideoAdapter extends BaseAdapter {

    private final LayoutInflater inflater;
    private final List<VideoItem> all = new ArrayList<>();
    private final List<VideoItem> shown = new ArrayList<>();
    private Map<String, VyronDb.State> states = new HashMap<>();
    private String query = "";

    public VideoAdapter(Context context) {
        this.inflater = LayoutInflater.from(context);
    }

    public void setVideos(List<VideoItem> videos) {
        all.clear();
        all.addAll(videos);
        applyFilter();
    }

    /** The unfiltered list backing this adapter. */
    public List<VideoItem> videos() {
        return all;
    }

    public void setStates(Map<String, VyronDb.State> newStates) {
        states = newStates != null ? newStates : new HashMap<>();
        notifyDataSetChanged();
    }

    public void filter(String q) {
        query = q == null ? "" : q.trim().toLowerCase(Locale.US);
        applyFilter();
    }

    private void applyFilter() {
        shown.clear();
        if (query.isEmpty()) {
            shown.addAll(all);
        } else {
            for (VideoItem v : all) {
                if (v.title != null && v.title.toLowerCase(Locale.US).contains(query)) {
                    shown.add(v);
                }
            }
        }
        notifyDataSetChanged();
    }

    @Override
    public int getCount() {
        return shown.size();
    }

    @Override
    public VideoItem getItem(int position) {
        return shown.get(position);
    }

    @Override
    public long getItemId(int position) {
        return shown.get(position).id;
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
        ProgressBar progress;
        TextView newBadge;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        Holder h;
        if (convertView == null) {
            convertView = inflater.inflate(R.layout.item_video, parent, false);
            h = new Holder();
            h.thumb = convertView.findViewById(R.id.thumb);
            h.title = convertView.findViewById(R.id.title);
            h.meta = convertView.findViewById(R.id.meta);
            h.favStar = convertView.findViewById(R.id.fav_star);
            h.progress = convertView.findViewById(R.id.row_progress);
            h.newBadge = convertView.findViewById(R.id.new_badge);
            convertView.setTag(h);
        } else {
            h = (Holder) convertView.getTag();
        }

        final VideoItem v = getItem(position);
        h.title.setText(v.title);

        // One meta line: duration • size • resolution.
        StringBuilder meta = new StringBuilder();
        meta.append(VideoItem.formatDuration(v.durationMs));
        meta.append("  •  ").append(VideoItem.formatSize(v.sizeBytes));
        if (v.width > 0 && v.height > 0) {
            meta.append("  •  ").append(v.width).append("×").append(v.height);
        }
        h.meta.setText(meta.toString());

        VyronDb.State st = states.get(v.key());
        h.favStar.setVisibility(st != null && st.favorite ? View.VISIBLE : View.GONE);
        h.newBadge.setVisibility(GridAdapter.isNew(st) ? View.VISIBLE : View.GONE);

        // Watched-progress bar from the database state.
        long pos = st != null ? st.position : 0;
        long dur = st != null && st.duration > 0 ? st.duration : v.durationMs;
        if (st != null && !st.completed && pos > 5000 && dur > 0 && pos < dur - 5000) {
            h.progress.setVisibility(View.VISIBLE);
            h.progress.setProgress((int) (pos * 1000 / dur));
        } else {
            h.progress.setVisibility(View.GONE);
        }

        Thumbs.bind(h.thumb, v);
        return convertView;
    }
}
