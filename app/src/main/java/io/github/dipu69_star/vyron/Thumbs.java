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
