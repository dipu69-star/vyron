package io.github.dipu69_star.vyron;

import android.content.Context;
import android.graphics.Color;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Home-tab list: section headers ("Continue Watching", "Recently Added", …)
 * interleaved with video rows. Items are either a String (header) or a
 * VideoItem. Click/long-press handling in MainActivity maps positions back
 * through {@link #videoAt(int)} and {@link #sectionVideos(String)}.
 */
public class SectionAdapter extends BaseAdapter {

    private static final int TYPE_HEADER = 0;
    private static final int TYPE_VIDEO = 1;

    private final LayoutInflater inflater;
    private final Context appContext;
    private final int accentColor;
    private final List<Object> items = new ArrayList<>();
    /** Header title -> videos under it, in display order (the play queue). */
    private final Map<String, List<VideoItem>> sections = new HashMap<>();
    private Map<String, VyronDb.State> states = new HashMap<>();
    private String lastPlayedKey;
    private boolean selecting = false;
    private Set<String> selected = new HashSet<>();

    public SectionAdapter(Context context) {
        this.inflater = LayoutInflater.from(context);
        this.appContext = context.getApplicationContext();
        TypedValue tv = new TypedValue();
        this.accentColor = context.getTheme().resolveAttribute(R.attr.vyronAccent, tv, true)
                ? tv.data : Color.MAGENTA;
    }

    /** Multi-select rendering (2.1): checkboxes + selection highlight. */
    public void setSelection(boolean selecting, Set<String> selectedKeys) {
        this.selecting = selecting;
        this.selected = selectedKeys != null ? selectedKeys : new HashSet<>();
        notifyDataSetChanged();
    }

    /** Rebuilds the whole list. Sections with no videos are skipped by callers. */
    public void setSections(List<String> headers, Map<String, List<VideoItem>> byHeader) {
        items.clear();
        sections.clear();
        sections.putAll(byHeader);
        for (String header : headers) {
            List<VideoItem> videos = byHeader.get(header);
            if (videos == null || videos.isEmpty()) continue;
            items.add(header);
            items.addAll(videos);
        }
        notifyDataSetChanged();
    }

    public void setStates(Map<String, VyronDb.State> newStates) {
        states = newStates != null ? newStates : new HashMap<>();
        lastPlayedKey = GridAdapter.lastPlayedKeyOf(states);
        notifyDataSetChanged();
    }

    public boolean isHeader(int position) {
        return items.get(position) instanceof String;
    }

    /** The video at a list position, or null for header rows. */
    public VideoItem videoAt(int position) {
        Object o = items.get(position);
        return o instanceof VideoItem ? (VideoItem) o : null;
    }

    /** The header of the section containing a position. */
    public String sectionAt(int position) {
        for (int i = position; i >= 0; i--) {
            if (items.get(i) instanceof String) return (String) items.get(i);
        }
        return null;
    }

    /** Ordered videos of a section (the queue used when one is tapped). */
    public List<VideoItem> sectionVideos(String header) {
        List<VideoItem> v = sections.get(header);
        return v != null ? v : new ArrayList<>();
    }

    @Override
    public int getCount() {
        return items.size();
    }

    @Override
    public Object getItem(int position) {
        return items.get(position);
    }

    @Override
    public long getItemId(int position) {
        Object o = items.get(position);
        return o instanceof VideoItem ? ((VideoItem) o).id : -position - 1L;
    }

    @Override
    public int getViewTypeCount() {
        return 2;
    }

    @Override
    public int getItemViewType(int position) {
        return items.get(position) instanceof String ? TYPE_HEADER : TYPE_VIDEO;
    }

    @Override
    public boolean isEnabled(int position) {
        return !isHeader(position);
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        Object item = items.get(position);
        if (item instanceof String) {
            TextView tv;
            if (convertView instanceof TextView) {
                tv = (TextView) convertView;
            } else {
                tv = (TextView) inflater.inflate(R.layout.item_section, parent, false);
            }
            tv.setText((String) item);
            return tv;
        }

        VideoItem v = (VideoItem) item;
        Holder h;
        if (convertView == null || !(convertView.getTag() instanceof Holder)) {
            convertView = inflater.inflate(R.layout.item_video, parent, false);
            h = new Holder();
            h.thumb = convertView.findViewById(R.id.thumb);
            h.title = convertView.findViewById(R.id.title);
            h.meta = convertView.findViewById(R.id.meta);
            h.favStar = convertView.findViewById(R.id.fav_star);
            h.progress = convertView.findViewById(R.id.row_progress);
            h.newBadge = convertView.findViewById(R.id.new_badge);
            h.lastPlayedBadge = convertView.findViewById(R.id.last_played_badge);
            h.badge = convertView.findViewById(R.id.sel_badge);
            convertView.setTag(h);
        } else {
            h = (Holder) convertView.getTag();
        }

        h.title.setText(v.title);
        StringBuilder meta = new StringBuilder();
        meta.append(VideoItem.formatDuration(v.durationMs));
        meta.append("  •  ").append(VideoItem.formatSize(v.sizeBytes));
        if (v.width > 0 && v.height > 0) {
            meta.append("  •  ").append(v.width).append("×").append(v.height);
        }
        h.meta.setText(meta.toString());

        VyronDb.State st = states.get(v.key());
        h.favStar.setVisibility(st != null && st.favorite ? View.VISIBLE : View.GONE);
        h.newBadge.setVisibility(GridAdapter.isNewlyAdded(v,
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
        // Selection tints the row; unselecting must restore the
        // row's glass card background (2.6), not wipe it to nothing.
        if (isSelected) {
            if (convertView.getTag(R.id.row_orig_bg) == null) {
                convertView.setTag(R.id.row_orig_bg,
                        convertView.getBackground());
            }
            convertView.setBackgroundColor(Color.argb(46,
                    Color.red(accentColor), Color.green(accentColor),
                    Color.blue(accentColor)));
        } else if (convertView.getTag(R.id.row_orig_bg) != null) {
            convertView.setBackground(
                    (android.graphics.drawable.Drawable)
                            convertView.getTag(R.id.row_orig_bg));
        }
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

    private static class Holder {
        ImageView thumb;
        TextView title;
        TextView meta;
        TextView favStar;
        ProgressBar progress;
        TextView newBadge;
        TextView lastPlayedBadge;
        TextView badge;
    }
}
