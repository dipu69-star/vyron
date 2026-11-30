package io.github.dipu69_star.vyron;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.os.Build;
import android.provider.MediaStore;
import android.util.LruCache;
import android.util.Size;
import android.widget.ImageView;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Shared async thumbnail loading for every library-style list in the app. */
public final class Thumbs {

    private static final LruCache<Long, Bitmap> CACHE = new LruCache<>(96);
    private static final ExecutorService POOL = Executors.newFixedThreadPool(3);

    private Thumbs() { }

    /** Binds a video's thumbnail to the view, loading off the UI thread. */
    public static void bind(final ImageView view, final VideoItem v) {
        view.setTag(v.id);
        Bitmap cached = CACHE.get(v.id);
        if (cached != null) {
            view.setImageBitmap(cached);
            return;
        }
        view.setImageBitmap(null);
        final Context app = view.getContext().getApplicationContext();
        POOL.execute(() -> {
            Bitmap bmp = load(app, v);
            if (bmp != null) {
                CACHE.put(v.id, bmp);
                view.post(() -> {
                    Object tag = view.getTag();
                    if (tag instanceof Long && (Long) tag == v.id) {
                        view.setImageBitmap(bmp);
                    }
                });
            }
        });
    }

    private static Bitmap load(Context context, VideoItem v) {
        try {
            ContentResolver cr = context.getContentResolver();
            Bitmap bmp;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                bmp = cr.loadThumbnail(v.uri, new Size(320, 180), null);
            } else {
                @SuppressWarnings("deprecation")
                Bitmap legacy = MediaStore.Video.Thumbnails.getThumbnail(
                        cr, v.id, MediaStore.Video.Thumbnails.MINI_KIND, null);
                bmp = legacy;
            }
            if (bmp != null) return bmp;
        } catch (Exception ignored) {
            // fall through to the self-generated frame below
        }
        // No system thumbnail: grab a frame ourselves, at the
        // position the user picked in Settings → Media library
        // ("Thumbnail generation"). The frame is cached in the same
        // in-memory LruCache by bind(); nothing is written to disk,
        // which is also why Settings has no "delete thumbnail
        // cache" row — there is no on-disk thumbnail cache.
        if (v.path == null || v.path.isEmpty() || v.durationMs <= 0) {
            return null;
        }
        android.media.MediaMetadataRetriever mmr =
                new android.media.MediaMetadataRetriever();
        try {
            mmr.setDataSource(v.path);
            float frac = AppSettings.THUMB_FRACTIONS[
                    AppSettings.thumbPosition(context)];
            long atUs = (long) (v.durationMs * frac) * 1000L;
            Bitmap frame = mmr.getFrameAtTime(atUs,
                    android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            if (frame == null) return null;
            int w = 320;
            int h = Math.max(1, Math.round(
                    frame.getHeight() * (w / (float) frame.getWidth())));
            Bitmap scaled = Bitmap.createScaledBitmap(frame, w, h, true);
            if (scaled != frame) frame.recycle();
            return scaled;
        } catch (Exception e) {
            return null;
        } finally {
            try {
                mmr.release();
            } catch (Exception ignored) {
            }
        }
    }
}
