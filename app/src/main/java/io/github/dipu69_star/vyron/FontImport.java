package io.github.dipu69_star.vyron;

import android.content.Context;
import android.database.Cursor;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;

/**
 * Subtitle-font import (2.6 in PlayerActivity; shared since 3.4 so
 * Settings → Subtitle can import too). Copies the picked font into
 * private storage, validates it (extension, magic bytes, and an
 * actual Typeface load), and only then makes it the active font.
 * Any failure keeps the previous font untouched.
 */
public final class FontImport {

    /** Called on the main thread: exactly one argument is non-null. */
    public interface Callback {
        void onResult(String fontName, String error);
    }

    private FontImport() { }

    /** Runs the import on a background thread. */
    public static void importAsync(final Context context, final Uri uri,
                                   final Callback callback) {
        final Context app = context.getApplicationContext();
        new Thread(() -> {
            String error = null;
            String displayName = displayName(app, uri);
            File tmp = new File(app.getFilesDir(), "subtitle-font.tmp");
            try {
                if (displayName != null) {
                    String lower = displayName.toLowerCase(Locale.US);
                    if (!lower.endsWith(".ttf") && !lower.endsWith(".otf")
                            && !lower.endsWith(".ttc")) {
                        throw new Exception("not a .ttf or .otf font file");
                    }
                }
                long total = 0;
                try (InputStream in = app.getContentResolver()
                        .openInputStream(uri);
                     OutputStream out = new FileOutputStream(tmp)) {
                    if (in == null) throw new Exception("could not open file");
                    byte[] buf = new byte[64 * 1024];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        total += n;
                        if (total > 64L * 1024 * 1024) {
                            throw new Exception("font file too large");
                        }
                        out.write(buf, 0, n);
                    }
                }
                if (total == 0) throw new Exception("empty file");
                if (!hasFontMagic(tmp)) {
                    throw new Exception("not a valid font file");
                }
                // The real test: the platform must load it as a typeface.
                Typeface probe;
                try {
                    probe = Typeface.createFromFile(tmp);
                } catch (Throwable t) {
                    probe = null;
                }
                if (probe == null) {
                    throw new Exception("Android could not load this font");
                }
                File dest = AppSettings.subFontFile(app);
                if (dest.exists() && !dest.delete()) {
                    throw new Exception("could not replace previous font");
                }
                if (!tmp.renameTo(dest)) {
                    throw new Exception("could not store the font");
                }
                if (displayName == null || displayName.isEmpty()) {
                    displayName = "Imported font";
                }
                AppSettings.setSubFontName(app, displayName);
            } catch (Exception e) {
                error = e.getMessage() != null
                        ? e.getMessage() : "import failed";
                try {
                    if (tmp.exists()) tmp.delete();
                } catch (Exception ignored) { }
            }
            final String failure = error;
            final String name = displayName;
            new Handler(Looper.getMainLooper()).post(
                    () -> callback.onResult(failure == null ? name : null,
                            failure));
        }, "vyron-font-import").start();
    }

    /** Display name of a picked document, or null when unavailable. */
    public static String displayName(Context context, Uri uri) {
        Cursor c = null;
        try {
            c = context.getContentResolver().query(uri,
                    new String[]{OpenableColumns.DISPLAY_NAME},
                    null, null, null);
            if (c != null && c.moveToFirst()) {
                String n = c.getString(0);
                if (n != null && !n.trim().isEmpty()) return n.trim();
            }
        } catch (Exception ignored) {
            // Fall through to the path-based name below.
        } finally {
            if (c != null) c.close();
        }
        String seg = uri.getLastPathSegment();
        if (seg != null) {
            int slash = seg.lastIndexOf('/');
            if (slash >= 0 && slash + 1 < seg.length()) {
                seg = seg.substring(slash + 1);
            }
            if (!seg.isEmpty()) return seg;
        }
        return null;
    }

    /** True when the first bytes are a known sfnt font signature. */
    public static boolean hasFontMagic(File f) {
        try (InputStream in = new FileInputStream(f)) {
            byte[] h = new byte[4];
            if (in.read(h) != 4) return false;
            if (h[0] == 0x00 && h[1] == 0x01 && h[2] == 0x00 && h[3] == 0x00) {
                return true; // TrueType
            }
            String tag = new String(h, "ASCII");
            return tag.equals("OTTO")   // OpenType/CFF
                    || tag.equals("true")  // legacy TrueType
                    || tag.equals("typ1")  // Type 1 in sfnt wrapper
                    || tag.equals("ttcf"); // font collection
        } catch (Exception e) {
            return false;
        }
    }
}
