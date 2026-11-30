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
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * List adapter for video rows (thumbnail, title, meta line, watched-progress
 * bar, favorite star). Used by the folder view, playlist view and anywhere a
 * plain video list is needed. Progress/favorite state comes from VyronDb via
 * {@link #setStates(Map)}.
 */
public class VideoAdapter extends BaseAdapter {

    private final LayoutInflater inflater;
    private final Context appContext;
    private final int accentColor;
    private final List<VideoItem> all = new ArrayList<>();
    private final List<VideoItem> shown = new ArrayList<>();
    private Map<String, VyronDb.State> states = new HashMap<>();
    private String lastPlayedKey;
    private String query = "";
    private boolean selecting = false;
    private Set<String> selected = new HashSet<>();

    public VideoAdapter(Context context) {
        this.inflater = LayoutInflater.from(context);
        this.appContext = context.getApplicationContext();
        TypedValue tv = new TypedValue();
        this.accentColor = context.getTheme().resolveAttribute(R.attr.vyronAccent, tv, true)
                ? tv.data : Color.MAGENTA;
    }

    /** Paints the vc22 selection badge: a round disc in the live
     *  accent with a thin white rim (the XML drawable is only the
     *  default; the live accent follows theme / season / dynamic
     *  colour, so it is applied here on bind). */
    static void styleSelBadge(TextView badge, int accentColor, float density) {
        android.graphics.drawable.GradientDrawable bg =
                new android.graphics.drawable.GradientDrawable();
        bg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        bg.setColor(accentColor);
        bg.setStroke(Math.max(1, Math.round(1.5f * density)), Color.WHITE);
        badge.setBackground(bg);
    }

    /** While selecting, the NEW badge moves to the thumbnail's
     *  top-right corner so the selection badge owns the top-left
     *  (vc22); it returns when selection ends. */
    static void moveNewBadge(TextView newBadge, boolean selecting) {
        android.widget.FrameLayout.LayoutParams lp =
                (android.widget.FrameLayout.LayoutParams)
                        newBadge.getLayoutParams();
        int want = selecting
                ? (android.view.Gravity.TOP | android.view.Gravity.END)
                : (android.view.Gravity.TOP | android.view.Gravity.START);
        if (lp.gravity != want) {
            lp.gravity = want;
            newBadge.setLayoutParams(lp);
        }
    }

    /** Multi-select rendering (3.1): accent wash per row; vc22:
     *  the round check badge on the thumbnail replaces the old
     *  right-edge checkbox. */
    public void setSelection(boolean selecting, Set<String> selectedKeys) {
        this.selecting = selecting;
        this.selected = selectedKeys != null ? selectedKeys : new HashSet<>();
        notifyDataSetChanged();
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
        lastPlayedKey = GridAdapter.lastPlayedKeyOf(states);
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
        TextView lastPlayedBadge;
        TextView badge;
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
            h.lastPlayedBadge = convertView.findViewById(R.id.last_played_badge);
            h.badge = convertView.findViewById(R.id.sel_badge);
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
        h.newBadge.setVisibility(GridAdapter.isNewlyAdded(v,
                AppSettings.newDays(appContext)) ? View.VISIBLE : View.GONE);
        h.lastPlayedBadge.setVisibility(AppSettings.markLastPlayed(appContext)
                && v.key().equals(lastPlayedKey) ? View.VISIBLE : View.GONE);

        // Watched-progress bar from the database state.
        long pos = st != null ? st.position : 0;
        long dur = st != null && st.duration > 0 ? st.duration : v.durationMs;
        if (st != null && !st.completed && pos > 5000 && dur > 0 && pos < dur - 5000) {
            h.progress.setVisibility(View.VISIBLE);
            h.progress.setProgress((int) (pos * 1000 / dur));
        } else {
            h.progress.setVisibility(View.GONE);
        }

        // Multi-select state (3.1; vc22 badge). The row's glass card
        // background is restored when the row is not selected.
        boolean isSelected = selecting && selected.contains(v.key());
        h.badge.setVisibility(isSelected ? View.VISIBLE : View.GONE);
        if (isSelected) {
            styleSelBadge(h.badge, accentColor,
                    appContext.getResources().getDisplayMetrics().density);
        }
        moveNewBadge(h.newBadge, selecting);
        if (isSelected) {
            convertView.setBackgroundColor(Color.argb(46,
                    Color.red(accentColor), Color.green(accentColor),
                    Color.blue(accentColor)));
        } else {
            convertView.setBackgroundResource(R.drawable.glass_card_sm);
        }

        Thumbs.bind(h.thumb, v);
        return convertView;
    }
}
