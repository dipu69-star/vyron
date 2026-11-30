package io.github.dipu69_star.vyron;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.Build;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Toast;

/**
 * Codec pre-flight + the last-resort dialog for unplayable files (3.1).
 *
 * VYRON 3.1 carries two playback engines: the framework
 * MediaPlayer/VideoView (default) and a bundled LibVLC engine for the
 * files the phone's built-in decoder cannot handle — MKV containers
 * and 10-bit H.264 anime encodes are the classic cases. The raw system
 * "Can't play this video." dialog can never appear: every playback
 * path consumes its errors, the player switches engines automatically,
 * and only a file that BOTH engines reject lands in a dialog — the
 * glass {@link #showFinalDialog} (the player theme routes AlertDialogs
 * through the glass dialog theme), which explains and offers to hand
 * the file to another player.
 *
 * {@link #isClearlyUnsupported} is the pre-flight half: it reads the
 * video track's format with a MediaExtractor and asks MediaCodecList
 * whether any hardware/software decoder claims the MIME type, with a
 * special case for H.264 High 10 profile (the 10-bit encode almost no
 * phone decoder accepts, whatever the MIME check says). It only ever
 * answers "unsupported" when it is sure; any doubt returns false and
 * the framework engine tries first, with the error listener switching
 * to VLC as the safety net. The framework-only paths (Shorts, the
 * background service) still use {@link #TITLE} / {@link #EXPLANATION}
 * for their toast.
 */
final class UnsupportedPlayback {

    static final String TITLE = "Can't play this video";
    static final String EXPLANATION =
            "This file uses a video format your phone's built-in decoder "
                    + "doesn't support. This is common with MKV / 10-bit "
                    + "anime releases.";
    static final String NO_PLAYER_TOAST =
            "No other player found — installing VLC or MX Player enables "
                    + "playback of this file";
    /** Message when both the framework and the VLC engine failed. */
    static final String FINAL_MESSAGE =
            "This file couldn't be played by either player engine. "
                    + "It may be damaged or use an unusual format.";

    private UnsupportedPlayback() {
    }

    /**
     * Shows the fallback dialog. "Open in another player" fires an
     * ACTION_VIEW chooser for {@code uri}; "Close" (or cancelling the
     * dialog) runs {@code onClose}, which is expected to leave the
     * player gracefully.
     */
    static AlertDialog showDialog(final Activity activity, final Uri uri,
                                  final Runnable onClose) {
        return showDialog(activity, uri, EXPLANATION, onClose);
    }

    /**
     * The dead-end dialog for a file both engines failed to play.
     * Same glass presentation and hand-off offer as {@link #showDialog}.
     */
    static AlertDialog showFinalDialog(final Activity activity,
                                       final Uri uri,
                                       final Runnable onClose) {
        return showDialog(activity, uri, FINAL_MESSAGE, onClose);
    }

    private static AlertDialog showDialog(final Activity activity,
                                          final Uri uri,
                                          final String message,
                                          final Runnable onClose) {
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(TITLE)
                .setMessage(message)
                .setPositiveButton("Open in another player",
                        (d, which) -> openInAnotherPlayer(activity, uri))
                .setNegativeButton("Close", (d, which) -> {
                    if (onClose != null) onClose.run();
                })
                .setOnCancelListener(d -> {
                    if (onClose != null) onClose.run();
                })
                .create();
        dialog.show();
        // Same honest backdrop blur the 3.0 settings sheet uses.
        Window w = dialog.getWindow();
        if (w != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            w.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.setBlurBehindRadius(Math.round(24
                    * activity.getResources().getDisplayMetrics().density));
            w.setAttributes(lp);
        }
        return dialog;
    }

    private static void openInAnotherPlayer(Activity activity, Uri uri) {
        if (uri == null) {
            Toast.makeText(activity, NO_PLAYER_TOAST,
                    Toast.LENGTH_LONG).show();
            return;
        }
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, "video/*");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(Intent.createChooser(intent, "Open with"));
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(activity, NO_PLAYER_TOAST,
                    Toast.LENGTH_LONG).show();
        }
    }

    // Pre-flight verdicts (3.1).
    static final int VERDICT_SUPPORTED = 0;
    static final int VERDICT_UNSUPPORTED = 1;
    static final int VERDICT_INCONCLUSIVE = 2;

    /** True only when the video track is clearly undecodable here. */
    static boolean isClearlyUnsupported(Context context, String uriStr,
                                        String path) {
        return checkSupport(context, uriStr, path) == VERDICT_UNSUPPORTED;
    }

    /** Lowercase extension (no dot) of a path or URI, or "". */
    static String extensionOf(String name) {
        if (name == null) return "";
        String s = name;
        int q = s.indexOf('?');
        if (q >= 0) s = s.substring(0, q);
        int slash = s.lastIndexOf('/');
        if (slash >= 0) s = s.substring(slash + 1);
        int dot = s.lastIndexOf('.');
        if (dot < 0 || dot == s.length() - 1) return "";
        return s.substring(dot + 1).toLowerCase(java.util.Locale.US);
    }

    /**
     * Containers the Android framework demuxer generally cannot open
     * at all (3.1 format routing): even when the codec itself is
     * supported (H.264 in an AVI), playback would fail at the demuxer
     * and only then fall back — so these start in the VLC engine
     * directly. APE is audio-only and likewise has no framework
     * demuxer.
     */
    static boolean isVlcOnlyContainer(String name) {
        switch (extensionOf(name)) {
            case "avi":
            case "flv":
            case "asf":
            case "wmv":
            case "ape":
                return true;
            default:
                return false;
        }
    }

    /** Matroska containers: framework demuxing is hit-or-miss. */
    static boolean isMatroska(String name) {
        String ext = extensionOf(name);
        return "mkv".equals(ext) || "mka".equals(ext);
    }

    /**
     * Pre-flight codec check. BLOCKING (extractor I/O) — call from a
     * background thread. INCONCLUSIVE covers everything the check
     * cannot determine (unreadable source, no video track found,
     * extractor failure).
     */
    static int checkSupport(Context context, String uriStr, String path) {
        MediaExtractor ex = new MediaExtractor();
        try {
            boolean hasSource = false;
            try {
                if (uriStr != null && uriStr.startsWith("content://")) {
                    ex.setDataSource(context, Uri.parse(uriStr), null);
                    hasSource = true;
                } else if (path != null && path.startsWith("content://")) {
                    ex.setDataSource(context, Uri.parse(path), null);
                    hasSource = true;
                } else if (path != null) {
                    ex.setDataSource(path);
                    hasSource = true;
                } else if (uriStr != null) {
                    ex.setDataSource(uriStr);
                    hasSource = true;
                }
            } catch (Exception ignored) {
            }
            if (!hasSource) return VERDICT_INCONCLUSIVE;

            String mime = null;
            int profile = -1;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat fmt = ex.getTrackFormat(i);
                String m = fmt.containsKey(MediaFormat.KEY_MIME)
                        ? fmt.getString(MediaFormat.KEY_MIME) : null;
                if (m != null && m.startsWith("video/")) {
                    mime = m;
                    if (fmt.containsKey(MediaFormat.KEY_PROFILE)) {
                        profile = fmt.getInteger(MediaFormat.KEY_PROFILE);
                    }
                    break;
                }
            }
            if (mime == null) return VERDICT_INCONCLUSIVE;
            // 10-bit H.264: phones essentially never ship a decoder for
            // the High 10 profile, even though "video/avc" itself is
            // universally supported.
            if ("video/avc".equals(mime) && profile
                    == MediaCodecInfo.CodecProfileLevel.AVCProfileHigh10) {
                return VERDICT_UNSUPPORTED;
            }
            return decoderSupports(mime)
                    ? VERDICT_SUPPORTED : VERDICT_UNSUPPORTED;
        } catch (Exception e) {
            return VERDICT_INCONCLUSIVE;
        } finally {
            try {
                ex.release();
            } catch (Exception ignored) {
            }
        }
    }

    /** True when some non-encoder codec on this device claims the MIME. */
    private static boolean decoderSupports(String mime) {
        try {
            MediaCodecList list =
                    new MediaCodecList(MediaCodecList.REGULAR_CODECS);
            for (MediaCodecInfo info : list.getCodecInfos()) {
                if (info.isEncoder()) continue;
                for (String type : info.getSupportedTypes()) {
                    if (type.equalsIgnoreCase(mime)) return true;
                }
            }
        } catch (Exception ignored) {
            // If the query itself fails, do not block playback.
            return true;
        }
        return false;
    }
}
