package io.github.dipu69_star.vyron;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.SurfaceView;

import org.videolan.libvlc.LibVLC;
import org.videolan.libvlc.Media;
import org.videolan.libvlc.MediaPlayer;
import org.videolan.libvlc.interfaces.IMedia;
import org.videolan.libvlc.interfaces.IVLCVout;

import java.io.File;

/**
 * The LibVLC playback engine (3.1) — VYRON's second engine, for the
 * files the phone's framework decoder cannot play: MKV containers,
 * 10-bit H.264 (Hi10P) anime encodes, HEVC/VP9/AV1 variants, AC3/DTS
 * audio, ASS subtitles. It wraps one LibVLC instance + one
 * MediaPlayer rendering into a plain SurfaceView, and exposes the
 * small transport/track surface PlayerActivity needs so both engines
 * share the same controls, gestures and lifecycle code.
 *
 * Created lazily on first VLC-mode use and kept for the activity's
 * lifetime (recreated per activity, released in onDestroy). All
 * listener callbacks are re-posted to the main thread: LibVLC
 * delivers its events on its own event thread.
 */
final class VlcEngine {

    interface Listener {
        void onPlaying();

        void onPaused();

        void onEndReached();

        void onError();

        void onLengthChanged(long lengthMs);

        void onVideoSizeChanged(int width, int height);
    }

    // Aspect modes, mirroring PlayerActivity's ASPECT_* constants.
    static final int ASPECT_FIT = 0;
    static final int ASPECT_STRETCH = 1;
    static final int ASPECT_CROP = 2;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final LibVLC libVlc;
    private final MediaPlayer player;
    private final IVLCVout vout;
    private final IVLCVout.OnNewVideoLayoutListener layoutListener;
    private Listener listener;
    private long pendingSeekMs = -1;
    private boolean released = false;
    // Subtitle style for the freetype renderer, applied as media
    // options on every play(): relative font size + 0xRRGGBB colour.
    private int subRelFontSize = 32;
    private int subColorRgb = 0xFFFFFF;
    /** Hardware-decoding mode this engine instance was built with. */
    private int hwModeUsed = AppSettings.HW_AUTO;

    /** The decode mode in force for this instance (3.4 badge). */
    int hwDecodeMode() {
        return hwModeUsed;
    }

    // More freetype style (3.4), all confirmed present in the
    // bundled libvlc's option table: freetype-bold ("Force bold")
    // and freetype-background-opacity (0–255). The background
    // colour is pinned to black when a background is drawn.
    private boolean subBold = false;
    private int subBgOpacity = 0;
    // Embedded styles (3.4): when off, subtitles render through
    // VLC's plain freetype text renderer instead of libass, so ASS
    // files show as plain text. "text-renderer" is a real libvlc
    // config key; as a media option it selects the renderer for
    // this item only.
    private boolean embeddedStyles = true;
    // Video filter values for the "adjust" filter, applied as media
    // options on every play() (3.2). Native filter units; 1.0 is
    // neutral for all three. LibVLC's Java API has no video-adjust
    // calls, but the adjust module is compiled into the bundled
    // libvlc and honours these media options.
    private float filterBrightness = 1f;
    private float filterContrast = 1f;
    private float filterSaturation = 1f;

    /**
     * Creates a LibVLC instance honouring the Hardware decoding
     * setting: Auto leaves libvlc's defaults alone, On prefers the
     * MediaCodec hardware decoders, Off prefers the software avcodec
     * decoder (MediaCodec is only reached for codecs avcodec lacks).
     */
    static LibVLC newLibVlc(Context context) {
        java.util.ArrayList<String> options = new java.util.ArrayList<>();
        int hw = AppSettings.hwDecode(context);
        if (hw == AppSettings.HW_ON) {
            options.add("--codec=mediacodec_ndk,mediacodec_jni,any");
        } else if (hw == AppSettings.HW_OFF) {
            options.add("--codec=avcodec,any");
        }
        return options.isEmpty()
                ? new LibVLC(context)
                : new LibVLC(context, options);
    }

    VlcEngine(Context context, SurfaceView surface, Listener listener) {
        this.listener = listener;
        // The decode mode this instance is built with (3.4): the
        // player's HW/SW badge reads it, so the badge always
        // reflects the engine actually running.
        hwModeUsed = AppSettings.hwDecode(context);
        libVlc = newLibVlc(context);
        player = new MediaPlayer(libVlc);
        vout = player.getVLCVout();
        vout.setVideoView(surface);
        layoutListener = (vv, width, height, visibleWidth, visibleHeight,
                          sarNum, sarDen) -> {
            if (visibleWidth > 0 && visibleHeight > 0) {
                final int w = visibleWidth;
                final int h = visibleHeight;
                post(() -> {
                    Listener l = this.listener;
                    if (l != null) l.onVideoSizeChanged(w, h);
                });
            }
        };
        vout.attachViews(layoutListener);
        player.setEventListener(event -> {
            switch (event.type) {
                case MediaPlayer.Event.Playing:
                    applyPendingSeek();
                    post(() -> {
                        Listener l = this.listener;
                        if (l != null) l.onPlaying();
                    });
                    break;
                case MediaPlayer.Event.Paused:
                    post(() -> {
                        Listener l = this.listener;
                        if (l != null) l.onPaused();
                    });
                    break;
                case MediaPlayer.Event.EndReached:
                    post(() -> {
                        Listener l = this.listener;
                        if (l != null) l.onEndReached();
                    });
                    break;
                case MediaPlayer.Event.EncounteredError:
                    post(() -> {
                        Listener l = this.listener;
                        if (l != null) l.onError();
                    });
                    break;
                case MediaPlayer.Event.LengthChanged: {
                    final long len = event.getLengthChanged();
                    applyPendingSeek();
                    post(() -> {
                        Listener l = this.listener;
                        if (l != null) l.onLengthChanged(len);
                    });
                    break;
                }
                default:
                    break;
            }
        });
    }

    private void post(Runnable r) {
        if (!released) main.post(r);
    }

    private void applyPendingSeek() {
        if (pendingSeekMs > 0 && !released) {
            long target = pendingSeekMs;
            pendingSeekMs = -1;
            try {
                player.setTime(target);
            } catch (Exception ignored) {
            }
        }
    }

    // ------------------------------------------------------------------
    // Transport
    // ------------------------------------------------------------------

    /**
     * Starts a new item. {@code uriStr} is a content:// or http(s) URI
     * (a bare filesystem path also works). {@code subFilePath}, when
     * non-null, is an absolute path handed to LibVLC as the external
     * subtitle file. {@code startMs} is applied once playback opens.
     */
    void play(String uriStr, String subFilePath, long startMs) {
        play(uriStr, subFilePath, null, startMs);
    }

    /**
     * As {@link #play(String, String, long)} plus extra media options
     * (e.g. SMB credentials / network caching for smb:// playback).
     * The freetype subtitle style is always applied.
     */
    void play(String uriStr, String subFilePath, String[] extraOptions,
              long startMs) {
        if (released) return;
        pendingSeekMs = startMs;
        Media media;
        if (uriStr.startsWith("/")) {
            media = new Media(libVlc, uriStr);
        } else {
            media = new Media(libVlc, Uri.parse(uriStr));
        }
        if (subFilePath != null) {
            media.addOption(":sub-file=" + subFilePath);
        }
        media.addOption(":freetype-rel-fontsize=" + subRelFontSize);
        media.addOption(":freetype-color="
                + String.format(java.util.Locale.US, "0x%06X", subColorRgb));
        if (subBold) {
            media.addOption(":freetype-bold=1");
        }
        if (subBgOpacity > 0) {
            media.addOption(":freetype-background-color=0x000000");
            media.addOption(":freetype-background-opacity=" + subBgOpacity);
        }
        if (!embeddedStyles) {
            media.addOption(":text-renderer=freetype");
        }
        // Video filters (3.2): the adjust filter joins the chain
        // only when at least one value leaves its neutral 1.0 — an
        // all-default picture keeps the plain chain, exactly as if
        // the feature did not exist. Float.toString always uses a
        // dot decimal separator, as libvlc's option parser expects.
        if (filterBrightness != 1f || filterContrast != 1f
                || filterSaturation != 1f) {
            media.addOption(":video-filter=adjust");
            if (filterBrightness != 1f) {
                media.addOption(":brightness=" + filterBrightness);
            }
            if (filterContrast != 1f) {
                media.addOption(":contrast=" + filterContrast);
            }
            if (filterSaturation != 1f) {
                media.addOption(":saturation=" + filterSaturation);
            }
        }
        if (extraOptions != null) {
            for (String opt : extraOptions) {
                if (opt != null && !opt.isEmpty()) media.addOption(opt);
            }
        }
        player.setMedia(media);
        media.release();
        player.play();
    }

    /** Subtitle style used by the freetype renderer on the next play. */
    void setSubtitleStyle(int relFontSize, int colorRgb) {
        subRelFontSize = relFontSize;
        subColorRgb = colorRgb & 0xFFFFFF;
    }

    /**
     * Bold + background + embedded-styles switches for the subtitle
     * renderer (3.4), applied as media options on the next play.
     * {@code bgOpacity} is 0–255 (0 = no background box).
     */
    void setSubtitleLook(boolean bold, int bgOpacity,
                         boolean embeddedStylesOn) {
        subBold = bold;
        subBgOpacity = Math.max(0, Math.min(255, bgOpacity));
        embeddedStyles = embeddedStylesOn;
    }

    /**
     * Video filter values (native adjust-filter units, 1.0 =
     * neutral) used on the next play.
     */
    void setVideoFilters(float brightness, float contrast,
                         float saturation) {
        filterBrightness = brightness;
        filterContrast = contrast;
        filterSaturation = saturation;
    }

    /** Subtitle delay in microseconds (positive = subs come later). */
    void setSpuDelay(long micros) {
        if (released) return;
        try {
            player.setSpuDelay(micros);
        } catch (Exception ignored) {
        }
    }

    /** Audio delay in microseconds (positive = audio comes later). */
    void setAudioDelay(long micros) {
        if (released) return;
        try {
            player.setAudioDelay(micros);
        } catch (Exception ignored) {
        }
    }

    // ---------------------------------------------------------------
    // Equalizer (3.1): org.videolan.libvlc.MediaPlayer.Equalizer is
    // in the jar (create/createFromPreset/getBandCount/setAmp), and
    // MediaPlayer.setEqualizer applies it live. Gains are dB.
    // ---------------------------------------------------------------

    static int eqBandCount() {
        try {
            return MediaPlayer.Equalizer.getBandCount();
        } catch (Exception e) {
            return 0;
        }
    }

    static int eqPresetCount() {
        try {
            return MediaPlayer.Equalizer.getPresetCount();
        } catch (Exception e) {
            return 0;
        }
    }

    static String eqPresetName(int index) {
        try {
            return MediaPlayer.Equalizer.getPresetName(index);
        } catch (Exception e) {
            return null;
        }
    }

    /** Band gains (dB) of a preset, or null when unavailable. */
    static float[] eqPresetBands(int index) {
        try {
            MediaPlayer.Equalizer eq = MediaPlayer.Equalizer.createFromPreset(index);
            if (eq == null) return null;
            int n = MediaPlayer.Equalizer.getBandCount();
            float[] out = new float[n];
            for (int i = 0; i < n; i++) out[i] = eq.getAmp(i);
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    static float eqBandFrequency(int band) {
        try {
            return MediaPlayer.Equalizer.getBandFrequency(band);
        } catch (Exception e) {
            return 0f;
        }
    }

    // The equalizer state is kept here instead of being rebuilt
    // blind on every call because the 200% volume boost (3.3) shares
    // the same Equalizer object through its preamp: the bands belong
    // to the EQ settings, the preamp belongs to the boost, and a
    // change to one must never clobber the other. rebuildEqualizer()
    // is the single place that composes the two.
    private float[] eqAmpsDb;
    private boolean eqOn;
    private float boostPreampDb = 0f;

    /** Applies the given per-band gains (dB), or clears the EQ. */
    void applyEqualizer(float[] ampsDb, boolean enabled) {
        eqAmpsDb = ampsDb != null ? ampsDb.clone() : null;
        eqOn = enabled && ampsDb != null;
        rebuildEqualizer();
    }

    /**
     * Volume on the player's 0–200 scale (3.3). The 0–100 region is
     * the system stream's job (the caller drives AudioManager, and
     * this engine's own volume sits at its neutral 100 there). Above
     * 100 the engine adds gain: setVolume covers 100–125 (its useful
     * cap), and the equalizer preamp covers the rest, so the total
     * amplitude factor tracks pct/100 — at 200%: setVolume 125
     * (×1.25) × preamp +4.08 dB (×1.6) = ×2.0. The EQ dialog exposes
     * no preamp control, so the boost owns the preamp outright; a
     * user's band gains are applied on top, unchanged.
     */
    void setVolumePercent(int pct) {
        if (released) return;
        pct = Math.max(0, Math.min(200, pct));
        try {
            player.setVolume(pct > 100 ? Math.min(pct, 125) : 100);
        } catch (Exception ignored) {
        }
        float pre = 0f;
        if (pct > 125) {
            pre = (float) (20.0 * Math.log10((pct / 100.0) / 1.25));
        }
        if (pre != boostPreampDb) {
            boostPreampDb = pre;
            rebuildEqualizer();
        }
    }

    /** Composes EQ bands + boost preamp into the live Equalizer. */
    private void rebuildEqualizer() {
        if (released) return;
        try {
            if (!eqOn && boostPreampDb == 0f) {
                player.setEqualizer(null);
                return;
            }
            MediaPlayer.Equalizer eq = MediaPlayer.Equalizer.create();
            if (eq == null) return;
            eq.setPreAmp(Math.max(-20f, Math.min(20f, boostPreampDb)));
            if (eqOn && eqAmpsDb != null) {
                int n = Math.min(eqAmpsDb.length,
                        MediaPlayer.Equalizer.getBandCount());
                for (int i = 0; i < n; i++) {
                    eq.setAmp(i, Math.max(-20f,
                            Math.min(20f, eqAmpsDb[i])));
                }
            }
            player.setEqualizer(eq);
        } catch (Exception ignored) {
        }
    }

    void resume() {
        if (!released) player.play();
    }

    void pause() {
        if (!released) player.pause();
    }

    boolean isPlaying() {
        return !released && player.isPlaying();
    }

    long getTime() {
        if (released) return 0;
        try {
            return Math.max(0, player.getTime());
        } catch (Exception e) {
            return 0;
        }
    }

    long getLength() {
        if (released) return 0;
        try {
            return Math.max(0, player.getLength());
        } catch (Exception e) {
            return 0;
        }
    }

    void setTime(long ms) {
        if (released) return;
        try {
            player.setTime(Math.max(0, ms));
        } catch (Exception ignored) {
        }
    }

    void setRate(float rate) {
        if (released) return;
        try {
            player.setRate(rate);
        } catch (Exception ignored) {
        }
    }

    void stop() {
        if (released) return;
        pendingSeekMs = -1;
        try {
            player.stop();
        } catch (Exception ignored) {
        }
    }

    /** Detaches the video output (background audio keeps playing). */
    void detachViews() {
        if (released) return;
        try {
            vout.detachViews();
        } catch (Exception ignored) {
        }
    }

    /** Re-attaches the video output after a background detach. */
    void attachViews() {
        if (released) return;
        try {
            vout.attachViews(layoutListener);
        } catch (Exception ignored) {
        }
    }

    void release() {
        if (released) return;
        released = true;
        listener = null;
        try {
            player.stop();
        } catch (Exception ignored) {
        }
        try {
            vout.detachViews();
        } catch (Exception ignored) {
        }
        try {
            player.release();
        } catch (Exception ignored) {
        }
        try {
            libVlc.release();
        } catch (Exception ignored) {
        }
    }

    // ------------------------------------------------------------------
    // Video geometry: the SurfaceView itself is sized by the same
    // layout math as the framework view (fit / crop boxes, zoom, pan);
    // here we only tell LibVLC how to map the picture into that box —
    // its own aspect ratio for Fit/Crop, none (fill) for Stretch.
    // ------------------------------------------------------------------

    void setAspect(int mode, int videoWidth, int videoHeight) {
        if (released) return;
        try {
            if (mode == ASPECT_STRETCH) {
                player.setAspectRatio(null);
            } else if (videoWidth > 0 && videoHeight > 0) {
                player.setAspectRatio(videoWidth + ":" + videoHeight);
            }
            player.setScale(0f);
        } catch (Exception ignored) {
        }
    }

    // ------------------------------------------------------------------
    // Tracks + external subtitles. Track ids are LibVLC's own; -1 for
    // subtitles means "off". Lists are queried live, so tracks that
    // only appear once playback starts (ES events) are included the
    // next time a picker opens.
    // ------------------------------------------------------------------

    MediaPlayer.TrackDescription[] getAudioTracks() {
        if (released) return null;
        try {
            return player.getAudioTracks();
        } catch (Exception e) {
            return null;
        }
    }

    int getAudioTrack() {
        if (released) return -1;
        try {
            return player.getAudioTrack();
        } catch (Exception e) {
            return -1;
        }
    }

    void setAudioTrack(int id) {
        if (released) return;
        try {
            player.setAudioTrack(id);
        } catch (Exception ignored) {
        }
    }

    MediaPlayer.TrackDescription[] getSpuTracks() {
        if (released) return null;
        try {
            return player.getSpuTracks();
        } catch (Exception e) {
            return null;
        }
    }

    int getSpuTrack() {
        if (released) return -1;
        try {
            return player.getSpuTrack();
        } catch (Exception e) {
            return -1;
        }
    }

    void setSpuTrack(int id) {
        if (released) return;
        try {
            player.setSpuTrack(id);
        } catch (Exception ignored) {
        }
    }

    /**
     * Attaches an external subtitle file to the running playback as a
     * selectable (and selected) SPU track. Returns false when LibVLC
     * refused the slave.
     */
    boolean addSubtitle(String absolutePath) {
        if (released) return false;
        try {
            return player.addSlave(IMedia.Slave.Type.Subtitle,
                    Uri.fromFile(new File(absolutePath)).toString(), true);
        } catch (Exception e) {
            return false;
        }
    }
}
