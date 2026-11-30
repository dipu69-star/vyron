package io.github.dipu69_star.vyron;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.os.Build;
import android.provider.MediaStore;
import android.util.LruCache;
import android.util.Size;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** List adapter for the video library, with async thumbnails and search filtering. */
public class VideoAdapter extends BaseAdapter {

    public static final String PREFS_POSITIONS = "positions";

    private final Context context;
    private final LayoutInflater inflater;
    private final List<VideoItem> all = new ArrayList<>();
    private final List<VideoItem> shown = new ArrayList<>();
    private final LruCache<Long, Bitmap> thumbCache = new LruCache<>(96);
    private final ExecutorService thumbPool = Executors.newFixedThreadPool(3);
    private String query = "";

    public VideoAdapter(Context context) {
        this.context = context;
        this.inflater = LayoutInflater.from(context);
    }

    public void setVideos(List<VideoItem> videos) {
        all.clear();
        all.addAll(videos);
        applyFilter();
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
        TextView durationBadge;
        TextView title;
        TextView meta;
        ProgressBar progress;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        Holder h;
        if (convertView == null) {
            convertView = inflater.inflate(R.layout.item_video, parent, false);
            h = new Holder();
            h.thumb = convertView.findViewById(R.id.thumb);
            h.durationBadge = convertView.findViewById(R.id.duration_badge);
            h.title = convertView.findViewById(R.id.title);
            h.meta = convertView.findViewById(R.id.meta);
            h.progress = convertView.findViewById(R.id.row_progress);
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

        // Watched-progress bar from saved positions.
        SharedPreferences prefs = context.getSharedPreferences(PREFS_POSITIONS, Context.MODE_PRIVATE);
        long pos = prefs.getLong(String.valueOf(v.id), 0);
        if (pos > 5000 && v.durationMs > 0 && pos < v.durationMs - 5000) {
            h.progress.setVisibility(View.VISIBLE);
            h.progress.setProgress((int) (pos * 1000 / v.durationMs));
        } else {
            h.progress.setVisibility(View.GONE);
        }

        // Thumbnail, loaded off the UI thread.
        h.thumb.setTag(v.id);
        Bitmap cached = thumbCache.get(v.id);
        if (cached != null) {
            h.thumb.setImageBitmap(cached);
        } else {
            h.thumb.setImageBitmap(null);
            final ImageView target = h.thumb;
            thumbPool.execute(() -> {
                Bitmap bmp = loadThumb(v);
                if (bmp != null) {
                    thumbCache.put(v.id, bmp);
                    target.post(() -> {
                        Object tag = target.getTag();
                        if (tag instanceof Long && (Long) tag == v.id) {
                            target.setImageBitmap(bmp);
                        }
                    });
                }
            });
        }
        return convertView;
    }

    private Bitmap loadThumb(VideoItem v) {
        try {
            ContentResolver cr = context.getContentResolver();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                return cr.loadThumbnail(v.uri, new Size(320, 180), null);
            }
            @SuppressWarnings("deprecation")
            Bitmap bmp = MediaStore.Video.Thumbnails.getThumbnail(
                    cr, v.id, MediaStore.Video.Thumbnails.MINI_KIND, null);
            return bmp;
        } catch (Exception e) {
            return null;
        }
    }
}
