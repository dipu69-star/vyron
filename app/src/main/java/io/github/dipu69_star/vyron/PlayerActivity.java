package io.github.dipu69_star.vyron;

import android.animation.Animator;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.PictureInPictureParams;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.media.TimedText;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.view.ViewGroup;
import android.widget.Button;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.text.style.UnderlineSpan;
import android.util.Rational;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.SurfaceView;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Full-screen player with an MX Player-style interface:
 * auto-rotate that follows the video's shape (with lock-landscape /
 * lock-portrait overrides), auto-hiding control overlay, touch gestures
 * (left-half vertical swipe = brightness, right-half vertical swipe =
 * volume, horizontal swipe = seek), screen lock, aspect-ratio modes,
 * audio/subtitle track pickers, a sleep timer and PiP.
 *
 * 2.0 additions: a play QUEUE (paths/uris/titles extras) with Previous /
 * Next, repeat (off/one/all) and shuffle, A-B loop, double-tap seek using
 * the Settings seek duration, long-press 2x speed boost, speed range
 * 0.25x–4x, a Favorite toggle, and playback state (position, play count,
 * completion) persisted in VyronDb instead of SharedPreferences.
 *
 * 2.3 additions: external subtitle files (SRT/VTT rendered with basic
 * styling, ASS/SSA as plain text) loaded from the subtitle menu or
 * auto-loaded as sidecar files, subtitle size/colour/background/delay
 * settings, per-video memory of the audio track, subtitle choice and
 * aspect mode, pinch zoom (1x–3x) with pan, and frame stepping.
 *
 * 2.9 additions: round glass circles on every player button and a
 * glass pill behind the title; an in-player settings bottom sheet
 * (Controls / Gestures / Interaction / Aesthetics) whose every
 * switch gates real behaviour — see AppSettings PS_* keys; a
 * circular double-tap seek overlay; subtitle swipe-seek and subtitle
 * dragging; precise seeking; auto-PiP; and a Media info panel with
 * real extractor data. Deliberately absent (mpv-only, impossible on
 * framework MediaPlayer): video filters, mpv OSD/statistics pages
 * and decoder switching — nothing in the UI pretends they exist.
 *
 * 3.0 additions (look and layout only — the playback engine and
 * every 2.9 behaviour are untouched): a premium glassmorphism
 * redesign of the player interface. Compact top toolbar (48dp touch
 * targets wearing ~40dp glass discs, filename in a glass pill with
 * fading-edge truncation, tapping the pill opens Media info, exactly
 * four circles on the right: audio / subtitles / PiP / menu); a
 * centre cluster (previous · rewind · LARGE play · forward · next)
 * whose play button carries an accent-coloured glowing ring with a
 * soft pulsing halo; a slim bottom row (small lock disc, aspect,
 * speed pill — background play, repeat and rotate on the right);
 * a 2dp seek track with a glowing accent thumb; controls that fade
 * in/out instead of flipping; and a Glass intensity setting
 * (Soft / Medium / Strong) that scales the glass fill/stroke
 * alphas. Real backdrop blur is used only where framework APIs
 * honestly allow it: the settings sheet's Dialog window gets
 * blur-behind on Android 12+. The floating controls sit over a
 * SurfaceView, which framework views cannot blur — there the
 * premium look is layered translucent glass, by design.
 *
 * 3.1 additions: a second playback engine. The bundled LibVLC
 * engine (see VlcEngine) plays the files the phone's framework
 * decoder cannot — MKV, 10-bit H.264/HEVC, AV1, AC3/DTS audio, ASS
 * subtitles. A pre-flight codec check (MediaExtractor +
 * MediaCodecList, H.264 High 10 special-cased) starts clearly
 * undecodable files directly in VLC mode; a framework playback
 * error switches engines mid-flight at the current position. The
 * raw system "Can't play this video." dialog can never appear —
 * every error is consumed, and only a file both engines reject
 * reaches the glass fallback dialog. See UnsupportedPlayback.
 * All transport, gestures, lifecycle and persistence go through
 * the eng*() indirection so the two engines share one player UI.
 */
public class PlayerActivity extends Activity {

    public static final String EXTRA_ID = "video_id";
    public static final String EXTRA_URI = "video_uri";
    public static final String EXTRA_TITLE = "video_title";
    public static final String EXTRA_PATHS = "video_paths";
    public static final String EXTRA_URIS = "video_uris";
    public static final String EXTRA_TITLES = "video_titles";
    public static final String EXTRA_IDS = "video_ids";
    public static final String EXTRA_INDEX = "video_index";
    /** One-shot start position (ms) that overrides the saved resume
     *  position — used when reclaiming playback from the background
     *  service (2.4). -1/absent = use the saved position. */
    public static final String EXTRA_START_POS = "video_start_pos";
    /** Extra LibVLC media options (String[]) for the VLC engine —
     *  used by SMB playback (credentials + network caching) (3.1). */
    public static final String EXTRA_VLC_OPTIONS = "vlc_options";

    private static final float[] SPEEDS =
            {0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 3.0f, 4.0f};
    // (3.4: the fixed 3 s hide delay became the Controller timeout
    // setting — see controllerTimeoutMs().)
    private static final long TICK_MS = 250;
    private static final long DOUBLE_TAP_MS = 300;
    private static final long LONG_PRESS_MS = 500;

    private static final int REPEAT_OFF = 0;
    private static final int REPEAT_ONE = 1;
    private static final int REPEAT_ALL = 2;
    private static final String[] REPEAT_NAMES = {"Off", "One", "All"};

    private static final int ASPECT_FIT = 0;
    private static final int ASPECT_STRETCH = 1;
    private static final int ASPECT_CROP = 2;
    private static final String[] ASPECT_NAMES = {"Fit", "Stretch", "Crop"};

    private static final int GESTURE_NONE = 0;
    private static final int GESTURE_BRIGHTNESS = 1;
    private static final int GESTURE_VOLUME = 2;
    private static final int GESTURE_SEEK = 3;
    private static final int GESTURE_SUBSEEK = 4;
    private static final int GESTURE_SPEED = 5;

    private static final int ORIENT_AUTO = 0;
    private static final int ORIENT_LANDSCAPE = 1;
    private static final int ORIENT_PORTRAIT = 2;
    private static final String[] ORIENT_NAMES = {"Auto", "Landscape", "Portrait"};

    private AspectVideoView videoView;
    private FrameLayout videoContainer;
    private MediaPlayer mediaPlayer;
    private LinearLayout overlay;
    private ImageButton playPauseBtn;
    private ImageButton playCenterBtn;
    // vc24: the speed control is the gauge icon in the bottom
    // pill now (was the "1.0" text); the rate lives in its
    // content description.
    private ImageButton speedBtn;
    /** The A-B loop pill (vc24): loop icon + "AB" text. */
    private TextView abPill;
    /** Glides the seek bar between ticks (vc24 smoothness). */
    private ValueAnimator progressAnim;
    private SeekBar seekBar;
    private TextView timeCurrent;
    private TextView timeTotal;

    // Player panel (2.9)
    private ImageButton prevBtn;
    private ImageButton nextBtn;
    private ImageButton backgroundBtn;
    private LinearLayout seekRow;
    private SeekFxView seekFx;
    /** Chrome hidden while Minimal UI is on (3.1 clean pass). */
    private final List<View> minimalHiddenViews = new ArrayList<>();

    // Flat redesign (3.4): the title is a plain TextView now (no
    // pill); the centre cluster is plain glyphs on the video and
    // has no glow halo — centreGlow stays declared but is never
    // assigned, so startGlow/stopGlow no-op.
    private View centreGlow;
    private ImageButton repeatBtn;
    private TextView decoderBtn;
    private ImageButton shuffleBtn;
    /** Set once the preferred-language pass ran for this VLC item. */
    private boolean vlcLangApplied;
    /** Pulse animating the centre glow; runs only while visible. */
    private AnimatorSet glowPulse;
    /** Generation counter guarding the controls fade end-action. */
    private int overlayFadeGen = 0;
    private static final long CONTROLS_FADE_MS = 180;
    /** True while a gesture seek temporarily revealed the controls. */
    private boolean tempSeekReveal = false;
    /** Where the pending single tap landed (for the 2.9 tap modes). */
    private float pendingTapX = 0f;
    private float pendingTapY = 0f;
    /** True when the current touch started in the top/bottom edge band. */
    private boolean downInEdgeBand = false;

    // Gesture indicator views
    private LinearLayout gesturePill;
    private ImageView gestureIcon;
    private TextView gesturePercent;
    private FrameLayout gestureBar;
    private View gestureLevel;
    private TextView seekIndicator;
    private ImageButton unlockBtn;
    private TextView playerTitle;
    private TextView dtIndicator;
    private TextView boostBadge;

    // Subtitles (2.3)
    private TextView subtitleText;
    private List<Subtitles.Cue> extCues;      // external file cues, or null
    private String extSubSource;              // where extCues came from
    private boolean embeddedSubActive;        // an embedded track is chosen
    private int lastCueIndex = -1;
    private int subLoadSeq = 0;               // invalidates stale async loads
    private int playSeq = 0;                  // pre-flight checks (3.1)
    private AlertDialog unsupportedDialog;    // codec fallback dialog (3.1)

    // VLC engine (3.1): the bundled LibVLC player for files the
    // framework decoder cannot handle. Created lazily on first use;
    // vlcMode says which engine currently owns playback.
    private SurfaceView vlcSurface;
    private VlcEngine vlc;
    private boolean vlcMode = false;
    /** True while VLC audio keeps playing with the vout detached. */
    private boolean vlcDetachedBg = false;
    /** External subtitle fed to VLC: its real file path, and the
     *  original source string (content URI / path) it came from. */
    private String vlcExtSubPath;
    private String vlcExtSubSource;
    /** Extra LibVLC media options from the intent (SMB playback). */
    private String[] vlcOptions;
    /** Set when the Hardware decoding setting changed mid-VLC-item:
     *  the LibVLC instance is recreated at the next engine teardown. */
    private boolean vlcRecreatePending = false;

    // Seekbar thumbnail preview (3.1)
    private View scrubPreview;
    private ImageView scrubThumb;
    private TextView scrubTime;
    private MediaMetadataRetriever scrubRetriever;
    private String scrubRetrieverFor;
    private final Object scrubLock = new Object();
    private boolean scrubPreviewOk = true;
    private boolean scrubFetching = false;
    private int scrubFetchGen = 0;
    private int lastScrubFetchMs = -100000;
    private int pendingAudioTrack = -1;       // per-video memory to restore
    private int pendingSubTrack = -2;
    private String pendingSubUri;

    // Pinch zoom + pan (2.3)
    private ScaleGestureDetector scaleDetector;
    private float zoomScale = 1f;
    private float panX = 0f;
    private float panY = 0f;
    private boolean pinching = false;
    private boolean suppressTapUntilUp = false;
    private float panLastX = 0f;
    private float panLastY = 0f;
    private boolean panMoved = false;

    // Frame step (2.3): cached frame duration of the current video
    private int cachedFrameMs = 0;

    private static final int REQ_PICK_SUBTITLE = 7301;
    private static final int REQ_PICK_FONT = 7303;

    private AudioManager audioManager;
    private int maxVolume = 0;
    private float touchSlop = 24f;

    private final Handler handler = new Handler(Looper.getMainLooper());

    // Queue state (2.0)
    private VyronDb db;
    private ArrayList<String> qPaths = new ArrayList<>();
    private ArrayList<String> qUris = new ArrayList<>();
    private ArrayList<String> qTitles = new ArrayList<>();
    private ArrayList<Long> qIds = new ArrayList<>();
    private int qIndex = 0;
    private String currentPath;
    private long currentMediaId = -1;
    private float currentSpeed = 1.0f;
    /** Reclaim position from the background service (2.4); -1 = none. */
    private long startPosOverride = -1;
    /** True while playback lives in the background service (2.6). */
    private boolean bgHandedOff = false;
    /** True while a file picker we launched is in front (2.6). */
    private boolean internalNav = false;
    private int seekSecondsSetting = 10;
    private int repeatMode = REPEAT_OFF;
    private boolean shuffle = false;
    private final ArrayList<Integer> playHistory = new ArrayList<>();
    private final Random random = new Random();
    private int abA = -1;
    private int abB = -1;
    private boolean favCurrent = false;
    private boolean boosting = false;
    private long lastTapTimeMs = 0;
    private Runnable singleTapRunnable;

    // Factory default is Crop (fill the screen, centre-crop the
    // overflow): a video the user never explicitly set an aspect
    // for must not open pillarboxed (3.4). restorePerVideoMemory
    // re-derives this on every load; only an aspect the user
    // actually picked (stored via cycleAspect) overrides it.
    private int aspectMode = ASPECT_CROP;
    private int videoWidth = 0;
    private int videoHeight = 0;
    private boolean prepared = false;
    private boolean completed = false;
    private boolean scrubbing = false;
    private int orientationMode = ORIENT_AUTO;
    private boolean locked = false;
    private int sleepMinutes = 0;

    // Gesture state
    private int gestureMode = GESTURE_NONE;
    private boolean gestureActive = false;
    private float downX = 0f;
    private float downY = 0f;
    private int startVolume = 0;
    // Volume on the 0–200 scale (3.3): volumePct is the player's
    // current effective percent (-1 until initVolumePct runs);
    // startVolumePct is its value when a volume swipe begins.
    private int volumePct = -1;
    private int startVolumePct = 100;
    private float startBrightness = 0.5f;
    private int startPosition = 0;
    private float startSpeed = 1.0f;
    private boolean gestureSpeedDirty = false;

    // Subtitle-view gestures (3.1, item K)
    private ScaleGestureDetector subPinchDetector;
    private boolean subPinching = false;
    private float subPinchFactor = 1f;
    private float subDownX = 0f;
    private float subDownY = 0f;
    private float subLastY = 0f;
    private boolean subMoved = false;
    private int pendingSeekTarget = -1;

    private final Runnable hideRunnable = () -> {
        if (engPlaying() && !locked) {
            fadeOutControls();
        }
    };

    // ------------------------------------------------------------------
    // Controls fade + centre glow (3.0): the overlay fades in and
    // out over ~180ms instead of flipping visibility, and the centre
    // play button's accent halo pulses only while the controls are
    // on screen. One shared pair of helpers — every show/hide call
    // site goes through them, so the timing is consistent and no
    // animator is allocated per call (the fade uses the view's own
    // ViewPropertyAnimator; the pulse is built once and reused).
    // ------------------------------------------------------------------

    private void fadeInControls() {
        if (overlay == null) return;
        ++overlayFadeGen;
        overlay.animate().cancel();
        if (overlay.getVisibility() != View.VISIBLE) {
            overlay.setAlpha(0f);
            overlay.setVisibility(View.VISIBLE);
        }
        overlay.animate().alpha(1f).setDuration(CONTROLS_FADE_MS).start();
        startGlow();
    }

    private void fadeOutControls() {
        if (overlay == null) return;
        stopGlow();
        if (overlay.getVisibility() != View.VISIBLE) return;
        final int gen = ++overlayFadeGen;
        overlay.animate().cancel();
        overlay.animate().alpha(0f).setDuration(CONTROLS_FADE_MS)
                .withEndAction(() -> {
                    // A fade-in that started meanwhile bumps the
                    // generation and makes this stale action a no-op.
                    if (gen == overlayFadeGen && overlay != null) {
                        overlay.setVisibility(View.GONE);
                        overlay.setAlpha(1f);
                    }
                }).start();
    }

    /** Instant hide for PiP transitions, where a fade would lag. */
    private void hideControlsNow() {
        if (overlay == null) return;
        ++overlayFadeGen;
        overlay.animate().cancel();
        stopGlow();
        overlay.setAlpha(1f);
        overlay.setVisibility(View.GONE);
    }

    private void startGlow() {
        if (centreGlow == null) return;
        centreGlow.setVisibility(View.VISIBLE);
        if (glowPulse == null) {
            ObjectAnimator alpha = ObjectAnimator.ofFloat(
                    centreGlow, View.ALPHA, 0.55f, 1f);
            ObjectAnimator scaleX = ObjectAnimator.ofFloat(
                    centreGlow, View.SCALE_X, 0.96f, 1.05f);
            ObjectAnimator scaleY = ObjectAnimator.ofFloat(
                    centreGlow, View.SCALE_Y, 0.96f, 1.05f);
            for (ObjectAnimator a : new ObjectAnimator[]{alpha, scaleX, scaleY}) {
                a.setRepeatCount(ObjectAnimator.INFINITE);
                a.setRepeatMode(ObjectAnimator.REVERSE);
            }
            AnimatorSet set = new AnimatorSet();
            set.playTogether(alpha, scaleX, scaleY);
            set.setDuration(1500);
            set.setInterpolator(new AccelerateDecelerateInterpolator());
            glowPulse = set;
        }
        if (!glowPulse.isStarted()) glowPulse.start();
    }

    private void stopGlow() {
        if (glowPulse != null) glowPulse.cancel();
        if (centreGlow != null) {
            centreGlow.setAlpha(1f);
            centreGlow.setScaleX(1f);
            centreGlow.setScaleY(1f);
            centreGlow.setVisibility(View.GONE);
        }
    }

    private final Runnable hideIndicatorsRunnable = () -> {
        gesturePill.setVisibility(View.GONE);
        seekIndicator.setVisibility(View.GONE);
    };

    private final Runnable hideUnlockRunnable = () -> {
        if (locked) {
            unlockBtn.setVisibility(View.GONE);
        }
    };

    private final Runnable tickRunnable = new Runnable() {
        @Override
        public void run() {
            if (prepared && !scrubbing) {
                int pos = engPosition();
                int dur = engDuration();
                // A-B loop: jump back to A when B is reached.
                if (abA >= 0 && abB > abA && pos >= abB) {
                    engSeekPlain(abA);
                    pos = abA;
                }
                if (dur > 0) {
                    seekBar.setMax(dur);
                    // Smooth progress (vc24): glide the bar to
                    // the new position over one tick instead of
                    // stepping; a jump (seek, A-B loop) lands
                    // instantly.
                    int cur = seekBar.getProgress();
                    if (engPlaying() && Math.abs(pos - cur) <= 1500
                            && pos != cur) {
                        if (progressAnim != null) progressAnim.cancel();
                        progressAnim = ValueAnimator.ofInt(cur, pos);
                        progressAnim.setDuration(280);
                        progressAnim.setInterpolator(
                                new android.view.animation.LinearInterpolator());
                        progressAnim.addUpdateListener(a ->
                                seekBar.setProgress((int) a.getAnimatedValue()));
                        progressAnim.start();
                    } else {
                        if (progressAnim != null) progressAnim.cancel();
                        seekBar.setProgress(pos);
                    }
                    timeCurrent.setText(VideoItem.formatDuration(pos));
                    timeTotal.setText(VideoItem.formatDuration(dur));
                }
                updateSubtitle(pos);
                updateLyricHighlight(pos);
            }
            // A finer tick while external subtitles are showing keeps
            // cue changes close to their timestamps.
            handler.postDelayed(this, extCues != null ? 250 : TICK_MS);
        }
    };

    /** Long-press on the video: temporary 2x speed boost while held. */
    private final Runnable longPressRunnable = () -> {
        if (!prepared || locked || gestureActive || boosting) return;
        boosting = true;
        boostBadge.setVisibility(View.VISIBLE);
        applySpeed();
    };

    private final Runnable hideDtRunnable = () -> {
        if (dtIndicator != null) dtIndicator.setVisibility(View.GONE);
    };

    private final Runnable saveRunnable = new Runnable() {
        @Override
        public void run() {
            savePosition();
            handler.postDelayed(this, 5000);
        }
    };

    /** Sleep timer expiry: pause playback and leave the player. */
    private final Runnable sleepRunnable = () -> {
        if (engPlaying()) {
            engPause();
            savePosition();
        }
        finish();
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Accent overlay (2.1): tints the seek-bar progress via
        // ?attr/vyronAccent in the seek drawable. Before inflation.
        getTheme().applyStyle(AppSettings.accentStyleRes(this), true);
        // Keep-screen-on is managed by updateScreenOnFlag() (2.9):
        // always on while playing; while paused only when the
        // "Keep screen on when paused" switch is on.
        setContentView(R.layout.activity_player);

        db = new VyronDb(this);
        buildQueue();
        if (qPaths.isEmpty()) {
            finish();
            return;
        }
        currentSpeed = AppSettings.defaultSpeed(this);
        seekSecondsSetting = AppSettings.seekSeconds(this);
        // Player start orientation (3.4): the Settings choice is the
        // default; the rotate button overrides it for the session.
        orientationMode = AppSettings.screenOrientation(this);

        audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (audioManager != null) {
            maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        }
        initVolumePct();
        touchSlop = 12f * getResources().getDisplayMetrics().density;

        videoContainer = findViewById(R.id.video_container);
        videoView = findViewById(R.id.video_view);
        vlcSurface = findViewById(R.id.vlc_surface);
        overlay = findViewById(R.id.controls_overlay);
        // 3.0: the one play/pause button lives in the centre
        // cluster; both fields point at it (the old bottom
        // transport row is gone).
        playCenterBtn = findViewById(R.id.btn_play_center);
        playPauseBtn = playCenterBtn;
        speedBtn = findViewById(R.id.btn_speed);
        seekBar = findViewById(R.id.seek_bar);
        timeCurrent = findViewById(R.id.time_current);
        timeTotal = findViewById(R.id.time_total);
        gesturePill = findViewById(R.id.gesture_pill);
        gestureIcon = findViewById(R.id.gesture_icon);
        gesturePercent = findViewById(R.id.gesture_percent);
        gestureBar = findViewById(R.id.gesture_bar);
        gestureLevel = findViewById(R.id.gesture_level);
        seekIndicator = findViewById(R.id.seek_indicator);
        scrubPreview = findViewById(R.id.scrub_preview);
        scrubThumb = findViewById(R.id.scrub_thumb);
        scrubTime = findViewById(R.id.scrub_time);
        musicPanel = findViewById(R.id.music_panel);
        vinylView = findViewById(R.id.vinyl_view);
        musicTitle = findViewById(R.id.music_title);
        musicArtist = findViewById(R.id.music_artist);
        lyricsPanel = findViewById(R.id.lyrics_panel);
        lyricsScroll = findViewById(R.id.lyrics_scroll);
        lyricsLines = findViewById(R.id.lyrics_lines);
        findViewById(R.id.btn_lyrics).setOnClickListener(
                v -> toggleLyricsPanel());
        findViewById(R.id.btn_lyrics_close).setOnClickListener(
                v -> hideLyricsPanel());
        unlockBtn = findViewById(R.id.btn_unlock);
        playerTitle = findViewById(R.id.player_title);
        dtIndicator = findViewById(R.id.dt_indicator);
        boostBadge = findViewById(R.id.boost_badge);
        subtitleText = findViewById(R.id.subtitle_text);
        setupSubtitleTouch();
        applySubtitleStyle();
        setupSubtitleDrag();
        prevBtn = findViewById(R.id.btn_prev);
        nextBtn = findViewById(R.id.btn_next);
        backgroundBtn = findViewById(R.id.btn_background);
        seekRow = findViewById(R.id.seek_row);
        seekFx = findViewById(R.id.seek_fx);
        decoderBtn = findViewById(R.id.btn_decoder);
        // vc24: the shuffle/repeat buttons left the layout (both
        // live in the ⋮ menu now); shuffleBtn/repeatBtn stay null
        // and their state updaters already null-guard. The A-B
        // loop got its own pill beside the bottom action pill.
        abPill = findViewById(R.id.btn_ab);

        scaleDetector = new ScaleGestureDetector(this,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScaleBegin(ScaleGestureDetector d) {
                        if (locked) return false;
                        // "Pinch to zoom" switch (2.9).
                        if (!AppSettings.playerBool(PlayerActivity.this,
                                AppSettings.PS_GEST_PINCH)) return false;
                        pinching = true;
                        // A pinch cancels every one-finger gesture in flight.
                        handler.removeCallbacks(longPressRunnable);
                        if (boosting) endBoost();
                        gestureActive = false;
                        gestureMode = GESTURE_NONE;
                        pendingSeekTarget = -1;
                        gesturePill.setVisibility(View.GONE);
                        seekIndicator.setVisibility(View.GONE);
                        if (singleTapRunnable != null) {
                            handler.removeCallbacks(singleTapRunnable);
                            singleTapRunnable = null;
                        }
                        return true;
                    }

                    @Override
                    public boolean onScale(ScaleGestureDetector d) {
                        float f = d.getScaleFactor();
                        if (f <= 0f || Float.isNaN(f)) return true;
                        zoomScale = Math.max(1f, Math.min(3f, zoomScale * f));
                        if (zoomScale <= 1.001f) {
                            zoomScale = 1f;
                            panX = 0f;
                            panY = 0f;
                        }
                        applyAspect();
                        return true;
                    }

                    @Override
                    public void onScaleEnd(ScaleGestureDetector d) {
                        pinching = false;
                        // The remaining finger's lift must not read as a tap.
                        suppressTapUntilUp = true;
                    }
                });

        hideSystemUi();

        findViewById(R.id.btn_back).setOnClickListener(v -> finish());
        playPauseBtn.setOnClickListener(v -> togglePlayPause());
        playCenterBtn.setOnClickListener(v -> togglePlayPause());
        findViewById(R.id.btn_prev).setOnClickListener(v -> playPrevious());
        findViewById(R.id.btn_next).setOnClickListener(v -> playNext());
        // Speed (vc24): the gauge icon in the bottom pill opens
        // the same speed picker the old "1.0" text did.
        speedBtn.setOnClickListener(v -> showSpeedDialog());
        findViewById(R.id.btn_rotate).setOnClickListener(v -> cycleOrientation());
        findViewById(R.id.btn_lock).setOnClickListener(v -> lockControls());
        findViewById(R.id.btn_aspect).setOnClickListener(v -> cycleAspect());
        findViewById(R.id.btn_audio).setOnClickListener(v -> showTrackPicker(true));
        findViewById(R.id.btn_subs).setOnClickListener(v -> showSubtitleMenu());
        // Same handoff as the overflow menu's background-play item (2.7).
        backgroundBtn.setOnClickListener(v -> playInBackground());
        ImageButton moreBtn = findViewById(R.id.btn_more);
        moreBtn.setOnClickListener(v -> showOverflow(moreBtn));
        unlockBtn.setOnClickListener(v -> unlockControls());
        // Filename (3.4): tapping it opens Media info — the same
        // panel as the sheet row and the hamburger item.
        playerTitle.setOnClickListener(v -> showMediaInfo());
        // Decoder badge (3.4): tap opens the engine menu.
        decoderBtn.setOnClickListener(v -> showDecoderMenu(decoderBtn));
        // vc24: PiP is a button in the bottom-right pill (the ⋮
        // menu item calls the same enterPip()).
        findViewById(R.id.btn_pip).setOnClickListener(v -> enterPip());
        // vc24: the A-B loop pill runs the same cycle as the ⋮
        // menu's A-B item.
        abPill.setOnClickListener(v -> handleAbLoop());
        updateAbPill();
        // Minimal UI (3.4 wiring, vc24 layout): hides the top
        // pills' inner controls, the back button and the bottom
        // pills; filename, ⋮, centre transport and the seek row
        // stay. Everything hidden remains reachable from the ⋮
        // menu.
        minimalHiddenViews.add(findViewById(R.id.btn_back));
        minimalHiddenViews.add(decoderBtn);
        minimalHiddenViews.add(findViewById(R.id.btn_audio));
        minimalHiddenViews.add(findViewById(R.id.btn_subs));
        minimalHiddenViews.add(findViewById(R.id.btn_lock));
        minimalHiddenViews.add(findViewById(R.id.btn_aspect));
        minimalHiddenViews.add(backgroundBtn);
        minimalHiddenViews.add(abPill);
        minimalHiddenViews.add(findViewById(R.id.btn_pip));
        minimalHiddenViews.add(findViewById(R.id.btn_rotate));
        applyPlayerPanelSettings();
        applyMinimalUi();
        updateDecoderBadge();

        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (fromUser) {
                    timeCurrent.setText(VideoItem.formatDuration(progress));
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar sb) {
                scrubbing = true;
                if (progressAnim != null) progressAnim.cancel();
                handler.removeCallbacks(hideRunnable);
            }

            @Override
            public void onStopTrackingTouch(SeekBar sb) {
                scrubbing = false;
                if (prepared) {
                    seekToPos(sb.getProgress());
                }
                scheduleHide();
            }
        });

        videoView.setOnTouchListener(this::onVideoTouch);
        // The VLC surface receives the same gestures in VLC mode.
        vlcSurface.setOnTouchListener(this::onVideoTouch);

        videoView.setOnPreparedListener(mp -> {
            mediaPlayer = mp;
            prepared = true;
            // Embedded timed-text tracks render through the same subtitle
            // line as external files (VideoView draws nothing itself).
            mp.setOnTimedTextListener((player, text) -> onEmbeddedTimedText(text));
            restoreTrackMemory(mp);
            applyFrameworkSubtitles();
            applyPreferredLanguagesFramework(mp);
            mp.setOnVideoSizeChangedListener((m, w, h) -> {
                if (w > 0 && h > 0) {
                    videoWidth = w;
                    videoHeight = h;
                    applyOrientation();
                    applyAspect();
                }
            });
            applyOrientation();
            int dur = videoView.getDuration();
            if (dur > 0) {
                seekBar.setMax(dur);
                timeTotal.setText(VideoItem.formatDuration(dur));
            }
            // Resume where the user left off (database first, then the
            // pre-2.0 SharedPreferences store as a fallback). A reclaim
            // from the background service (2.4) overrides both, once.
            long saved;
            boolean fromService = startPosOverride >= 0;
            if (fromService) {
                saved = startPosOverride;
                startPosOverride = -1;
            } else {
                saved = savedPositionMs();
            }
            if (dur > 0 && saved > (fromService ? 0 : 5000)
                    && saved < dur - (fromService ? 1000 : 5000)) {
                videoView.seekTo((int) saved);
            }
            applySpeed();
            requestAudioFocus();
            videoView.start();
            setupFxEqualizer(mp);
            setupLoudnessEnhancer(mp);
            updateMusicUi();
            updatePlayPauseIcon();
            updateScreenOnFlag();
            scheduleHide();
        });
        videoView.setOnCompletionListener(mp -> onPlaybackCompleted());
        videoView.setOnErrorListener((mp, what, extra) -> {
            // Consume the error (3.1): returning false lets VideoView
            // surface the raw system "Can't play this video." dialog.
            // Switch to the VLC engine instead.
            onPlaybackError();
            return true;
        });

        // Remember brightness (3.4): restore the stored level.
        if (AppSettings.rememberBrightness(this)) {
            float b = AppSettings.brightnessValue(this);
            if (b >= 0f) setBrightness(b);
        }
        // Pause on disconnect (3.4): Android broadcasts when the
        // audio output device goes away (unplug / Bluetooth drop).
        try {
            registerReceiver(noisyReceiver, new android.content.IntentFilter(
                    AudioManager.ACTION_AUDIO_BECOMING_NOISY));
        } catch (Exception ignored) {
        }

        handler.post(tickRunnable);
        handler.postDelayed(saveRunnable, 5000);
        loadItem(qIndex);
        scheduleHide();
    }

    /** Headset-disconnect pause (3.4); see Settings → Audio. */
    private final android.content.BroadcastReceiver noisyReceiver =
            new android.content.BroadcastReceiver() {
                @Override
                public void onReceive(android.content.Context context,
                                      android.content.Intent intent) {
                    if (!AppSettings.pauseOnDisconnect(PlayerActivity.this)) {
                        return;
                    }
                    if (prepared && engPlaying()) {
                        engPause();
                        updatePlayPauseIcon();
                        updateScreenOnFlag();
                    }
                }
            };

    // ------------------------------------------------------------------
    // Queue handling (2.0)
    // ------------------------------------------------------------------

    /** Builds the play queue from the intent (or a legacy single video). */
    private void buildQueue() {
        ArrayList<String> paths = getIntent().getStringArrayListExtra(EXTRA_PATHS);
        ArrayList<String> uris = getIntent().getStringArrayListExtra(EXTRA_URIS);
        ArrayList<String> titles = getIntent().getStringArrayListExtra(EXTRA_TITLES);
        long[] ids = getIntent().getLongArrayExtra(EXTRA_IDS);
        if (paths != null && uris != null && titles != null && !paths.isEmpty()
                && paths.size() == uris.size() && paths.size() == titles.size()) {
            qPaths = paths;
            qUris = uris;
            qTitles = titles;
        } else {
            String uri = getIntent().getStringExtra(EXTRA_URI);
            String title = getIntent().getStringExtra(EXTRA_TITLE);
            if (uri != null) {
                qPaths.add(uri);
                qUris.add(uri);
                qTitles.add(title != null ? title : uri);
            }
            ids = new long[]{getIntent().getLongExtra(EXTRA_ID, -1)};
        }
        for (int i = 0; i < qPaths.size(); i++) {
            qIds.add(ids != null && i < ids.length ? ids[i] : -1L);
        }
        qIndex = getIntent().getIntExtra(EXTRA_INDEX, 0);
        if (qIndex < 0 || qIndex >= qPaths.size()) qIndex = 0;
        startPosOverride = getIntent().getLongExtra(EXTRA_START_POS, -1);
        vlcOptions = getIntent().getStringArrayExtra(EXTRA_VLC_OPTIONS);
    }

    /** Loads queue item {@code index} and starts it. */
    private void loadItem(int index) {
        if (index < 0 || index >= qPaths.size()) return;
        qIndex = index;
        currentPath = qPaths.get(index);
        currentMediaId = qIds.get(index);
        playerTitle.setText(qTitles.get(index));
        releaseScrubRetriever();
        // Music mode state (3.1): audio extensions are known at once;
        // anything else is decided by the metadata probe.
        currentIsAudio = isAudioName(qPaths.get(index));
        lyricData = null;
        lyricsFound = false;
        lyricsTimed = false;
        currentLyricIndex = -1;
        hideLyricsPanel();
        if (vinylView != null) vinylView.setArt(null);
        if (musicTitle != null) musicTitle.setText(qTitles.get(index));
        if (musicArtist != null) musicArtist.setText("");
        fetchMusicMetadata(index);
        updateMusicUi();
        prepared = false;
        completed = false;
        videoWidth = 0;
        videoHeight = 0;
        abA = -1;
        abB = -1;
        updateAbPill();
        if (progressAnim != null) progressAnim.cancel();
        updatePrevNextVisibility();
        seekBar.setProgress(0);
        timeCurrent.setText("0:00");
        timeTotal.setText("0:00");
        // Watch history (3.4): off, plays are not recorded (resume
        // positions still save — they are not history).
        if (AppSettings.watchHistory(this)) {
            db.markOpened(currentPath);
        }
        favCurrent = db.isFavorite(currentPath);
        teardownVlc();
        restorePerVideoMemory();
        preflightAndPlay(index);
        if (!locked) {
            fadeInControls();
        }
        scheduleHide();
    }

    /**
     * Pre-flight codec check (3.1): reads the video track's format on a
     * background thread (extractor calls can block on slow storage).
     * A file the phone's decoders clearly cannot handle starts
     * directly in the VLC engine; anything else goes to the framework
     * VideoView, whose error listener switches engines if the attempt
     * fails anyway. The sequence counter invalidates results that
     * arrive after the user has already moved to another item.
     */
    private void preflightAndPlay(final int index) {
        final String uriStr = qUris.get(index);
        final String path = qPaths.get(index);
        // SMB streams (3.1) belong to the VLC engine outright: the
        // framework has no SMB access at all.
        if (uriStr != null && uriStr.startsWith("smb://")) {
            ++playSeq;
            startVlcPlayback(index, -1);
            return;
        }
        // Container routing (3.1): AVI / FLV / ASF / WMV / APE have no
        // framework demuxer even when their codec is supported — go
        // straight to VLC instead of failing first.
        final String nameHint = path != null ? path : uriStr;
        if (UnsupportedPlayback.isVlcOnlyContainer(nameHint)) {
            ++playSeq;
            startVlcPlayback(index, -1);
            return;
        }
        final int seq = ++playSeq;
        new Thread(() -> {
            int verdict = UnsupportedPlayback
                    .checkSupport(this, uriStr, path);
            // Matroska with an inconclusive codec check also starts in
            // VLC: framework MKV demuxing is too hit-or-miss to trust.
            final boolean useVlc = verdict
                    == UnsupportedPlayback.VERDICT_UNSUPPORTED
                    || (verdict == UnsupportedPlayback.VERDICT_INCONCLUSIVE
                            && UnsupportedPlayback.isMatroska(nameHint));
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()
                        || seq != playSeq || index != qIndex) {
                    return;
                }
                if (useVlc) {
                    startVlcPlayback(index, -1);
                } else {
                    videoView.setVideoURI(Uri.parse(uriStr));
                }
            });
        }, "vyron-preflight").start();
    }

    /**
     * Framework playback failed (3.1): switch to the VLC engine at the
     * current position instead of dead-ending. The system's dialog
     * never appears — the error listener consumed the error.
     */
    private void onPlaybackError() {
        if (vlcMode) {
            // The VLC engine reports its own errors; a framework error
            // arriving now is stale. Guard anyway.
            showFinalDialog();
            return;
        }
        int pos = 0;
        try {
            pos = videoView.getCurrentPosition();
        } catch (Exception ignored) {
        }
        if (pos <= 0) pos = seekBar.getProgress();
        switchToVlcEngine(pos);
    }

    /** Restarts the current item in the VLC engine at {@code pos}. */
    private void switchToVlcEngine(int pos) {
        Toast.makeText(this, "Switching player engine…",
                Toast.LENGTH_SHORT).show();
        try {
            videoView.stopPlayback();
        } catch (Exception ignored) {
        }
        mediaPlayer = null;
        prepared = false;
        startVlcPlayback(qIndex, pos);
    }

    /**
     * Hardware decoding changed (3.1): the LibVLC instance is recreated
     * on next VLC-mode use — immediately when idle, or at the next
     * engine teardown while a VLC item is playing.
     */
    private void invalidateVlcEngine() {
        vlcRecreatePending = true;
        if (vlc != null && !vlcMode) {
            vlc.release();
            vlc = null;
            vlcRecreatePending = false;
        }
    }

    /** Both engines failed: the glass dead-end dialog, then leave. */
    private void showFinalDialog() {
        if (isFinishing() || isDestroyed()) return;
        if (unsupportedDialog != null && unsupportedDialog.isShowing()) {
            return;
        }
        if (vlc != null) vlc.stop();
        if (qIndex < 0 || qIndex >= qUris.size()) {
            finish();
            return;
        }
        unsupportedDialog = UnsupportedPlayback.showFinalDialog(this,
                Uri.parse(qUris.get(qIndex)),
                () -> {
                    unsupportedDialog = null;
                    finish();
                });
        unsupportedDialog.setOnDismissListener(d -> {
            if (unsupportedDialog == d) unsupportedDialog = null;
        });
    }

    // ------------------------------------------------------------------
    // VLC engine (3.1)
    // ------------------------------------------------------------------

    /**
     * Starts queue item {@code index} in the VLC engine.
     * {@code fromPosMs} >= 0 is an explicit start position (engine
     * switch); -1 resolves the normal resume position. The external
     * subtitle to honour — one already live this session, else the
     * remembered file, else a sidecar — is resolved to a real file
     * path off the UI thread (content URIs are copied to cache).
     */
    private void startVlcPlayback(final int index, final int fromPosMs) {
        final int seq = ++playSeq;
        final String uriStr = qUris.get(index);
        final String subSource = extSubSource != null ? extSubSource
                : vlcExtSubSource != null ? vlcExtSubSource
                : pendingSubUri != null ? pendingSubUri
                : (pendingSubTrack == -2 ? sidecarSource() : null);
        new Thread(() -> {
            final String subPath = resolveSubPath(subSource);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()
                        || seq != playSeq || index != qIndex) {
                    return;
                }
                long start = fromPosMs >= 0
                        ? fromPosMs : resolveStartMs();
                enterVlcMode(uriStr, subPath, subSource, start);
            });
        }, "vyron-vlc-start").start();
    }

    /**
     * The start position the framework path would have used: a reclaim
     * from the background service wins once, else the saved resume
     * position (with the framework's "well into the file" threshold).
     */
    private long resolveStartMs() {
        if (startPosOverride >= 0) {
            long v = startPosOverride;
            startPosOverride = -1;
            return v;
        }
        long saved = savedPositionMs();
        return saved > 5000 ? saved : 0;
    }

    /** Hands playback of the current item to the VLC engine. */
    private void enterVlcMode(String uriStr, String subPath,
                              String subSource, long startMs) {
        try {
            videoView.stopPlayback();
        } catch (Exception ignored) {
        }
        mediaPlayer = null;
        if (vlc == null) {
            vlc = new VlcEngine(this, vlcSurface, vlcListener);
        }
        vlcMode = true;
        vlcLangApplied = false;
        vlcDetachedBg = false;
        prepared = false;
        completed = false;
        // The 2.3 text-overlay subtitle renderer stays off in VLC
        // mode: LibVLC draws subtitles (ASS styling included) into
        // its own video output.
        clearExternalSubtitles();
        embeddedSubActive = false;
        vlcExtSubPath = subPath;
        vlcExtSubSource = subPath != null ? subSource : null;
        videoView.setVisibility(View.GONE);
        vlcSurface.setVisibility(View.VISIBLE);
        applyAspect();
        applyVlcSubtitleStyle();
        applyVlcFilters();
        vlc.play(uriStr, subPath, vlcOptions, startMs);
        // The per-app delays live on the VLC player (3.1): subtitle
        // delay mirrors the framework renderer's setting; the audio
        // delay exists only here (no framework API).
        vlc.setSpuDelay(AppSettings.subDelayMs(this) * 1000L);
        vlc.setAudioDelay(AppSettings.audioDelayMs(this) * 1000L);
        // The framework EQ was bound to the old MediaPlayer session;
        // VLC uses its own equalizer with the same stored settings.
        releaseFxEqualizer();
        releaseLoudnessEnhancer();
        applyEqToVlc();
        vlc.setVolumePercent(currentVolumePct());
        applySpeed();
        updateMusicUi();
        updatePlayPauseIcon();
        updateScreenOnFlag();
        scheduleHide();
    }

    /** Pushes the shared subtitle size/colour into the VLC engine. */
    private void applyVlcSubtitleStyle() {
        if (vlc == null) return;
        int[] relSizes = {16, 32, 48, 64};
        vlc.setSubtitleStyle(relSizes[AppSettings.subSize(this)],
                AppSettings.subColorValue(this));
        // Bold / background / embedded styles (3.4), mirroring the
        // framework renderer's switches: the background opacity
        // follows the same background style choice (None = 0,
        // Translucent = 160, Solid = 230), gated by its master
        // switch. These are freetype options: they style plain
        // subtitles; styled ASS keeps its own look via libass
        // unless Embedded styles is off (plain renderer).
        int bgOpacity = 0;
        if (AppSettings.subBgOn(this)) {
            int bg = AppSettings.subBg(this);
            bgOpacity = bg == 2 ? 230 : bg == 1 ? 160 : 0;
        }
        vlc.setSubtitleLook(AppSettings.subBold(this), bgOpacity,
                AppSettings.embeddedStyles(this));
    }

    /**
     * Freetype size/colour are media options, so a mid-playback change
     * reloads the current VLC media at the same position (3.1).
     */
    private void reloadVlcForSubStyle() {
        if (!vlcMode || vlc == null) return;
        applyVlcSubtitleStyle();
        vlc.play(qUris.get(qIndex), vlcExtSubPath, vlcOptions,
                engPosition());
        vlc.setSpuDelay(AppSettings.subDelayMs(this) * 1000L);
        vlc.setAudioDelay(AppSettings.audioDelayMs(this) * 1000L);
    }

    /** Pushes the shared video-filter values into the VLC engine. */
    private void applyVlcFilters() {
        if (vlc == null) return;
        vlc.setVideoFilters(
                AppSettings.filterBrightnessPct(this) / 100f,
                AppSettings.filterContrastPct(this) / 100f,
                AppSettings.filterSaturationPct(this) / 100f);
    }

    /**
     * The adjust filter is selected through media options, so a
     * mid-playback change reloads the current VLC media at the same
     * position (3.2) — the same mechanism as the subtitle style
     * reload above.
     */
    private void reloadVlcForFilters() {
        if (!vlcMode || vlc == null) return;
        applyVlcFilters();
        vlc.play(qUris.get(qIndex), vlcExtSubPath, vlcOptions,
                engPosition());
        vlc.setSpuDelay(AppSettings.subDelayMs(this) * 1000L);
        vlc.setAudioDelay(AppSettings.audioDelayMs(this) * 1000L);
    }

    /**
     * Applies a committed filter change (3.2): while VLC playback is
     * running the media reloads at the current position so the new
     * picture is visible at once; paused or idle, the values are
     * pushed into the engine and take effect on the next VLC media.
     */
    private void applyFiltersLive() {
        if (!vlcMode || vlc == null) return;
        if (vlc.isPlaying()) {
            reloadVlcForFilters();
        } else {
            applyVlcFilters();
        }
    }

    /** Stops VLC playback and returns the stage to the framework view. */
    private void teardownVlc() {
        if (vlc != null) vlc.stop();
        vlcMode = false;
        updateDecoderBadge();
        vlcDetachedBg = false;
        vlcExtSubPath = null;
        vlcExtSubSource = null;
        if (vlcSurface != null) vlcSurface.setVisibility(View.GONE);
        if (videoView != null) videoView.setVisibility(View.VISIBLE);
        // A Hardware-decoding change made during VLC playback takes
        // effect now: drop the instance so the next VLC item builds a
        // fresh LibVLC with the new options.
        if (vlcRecreatePending && vlc != null) {
            vlc.release();
            vlc = null;
            vlcRecreatePending = false;
        }
    }

    /** Callbacks from the VLC engine (already on the main thread). */
    private final VlcEngine.Listener vlcListener = new VlcEngine.Listener() {
        @Override
        public void onPlaying() {
            if (!vlcMode) return;
            prepared = true;
            requestAudioFocus();
            applyPreferredLanguagesVlc();
            updateDecoderBadge();
            applySpeed();
            updatePlayPauseIcon();
            updateScreenOnFlag();
            scheduleHide();
        }

        @Override
        public void onPaused() {
            updatePlayPauseIcon();
            updateScreenOnFlag();
        }

        @Override
        public void onEndReached() {
            if (vlcMode) onPlaybackCompleted();
        }

        @Override
        public void onError() {
            if (vlcMode) showFinalDialog();
        }

        @Override
        public void onLengthChanged(long lengthMs) {
            if (!vlcMode || lengthMs <= 0) return;
            seekBar.setMax((int) lengthMs);
            timeTotal.setText(VideoItem.formatDuration((int) lengthMs));
        }

        @Override
        public void onVideoSizeChanged(int width, int height) {
            if (!vlcMode) return;
            videoWidth = width;
            videoHeight = height;
            applyOrientation();
            applyAspect();
        }
    };

    /**
     * Resolves a subtitle source (content:// URI, file:// URI or
     * absolute path) to a real file LibVLC can open as :sub-file.
     * Content URIs are copied into the cache dir. BLOCKING — call
     * from a background thread. Null when unresolvable.
     */
    private String resolveSubPath(String source) {
        if (source == null) return null;
        try {
            if (source.startsWith("content://")) {
                String ext = ".srt";
                String lower = source.toLowerCase(java.util.Locale.US);
                for (String e : new String[]{".srt", ".vtt", ".ass", ".ssa"}) {
                    if (lower.contains(e)) {
                        ext = e;
                        break;
                    }
                }
                File out = new File(getCacheDir(),
                        "vlc-sub-" + Integer.toHexString(source.hashCode()) + ext);
                if (!out.isFile() || out.length() == 0) {
                    InputStream in = getContentResolver()
                            .openInputStream(Uri.parse(source));
                    if (in == null) return null;
                    try {
                        byte[] bytes = readAllBytes(in);
                        java.io.FileOutputStream fos =
                                new java.io.FileOutputStream(out);
                        try {
                            fos.write(bytes);
                        } finally {
                            fos.close();
                        }
                    } finally {
                        in.close();
                    }
                }
                return out.getAbsolutePath();
            }
            if (source.startsWith("file://")) {
                String p = Uri.parse(source).getPath();
                return p != null && new File(p).isFile() ? p : null;
            }
            if (source.startsWith("http")) return null;
            return new File(source).isFile() ? source : null;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Attaches a subtitle file the user just picked while in VLC
     * mode: resolved to a real path, then added as a live SPU slave.
     * The choice is written to the same per-video memory the
     * framework path uses.
     */
    private void applyVlcExternalSubtitle(final String source) {
        final String forPath = currentPath;
        new Thread(() -> {
            final String path = resolveSubPath(source);
            runOnUiThread(() -> {
                if (!vlcMode || vlc == null || isFinishing()
                        || currentPath == null
                        || !currentPath.equals(forPath)) {
                    return;
                }
                if (path != null && vlc.addSubtitle(path)) {
                    vlcExtSubPath = path;
                    vlcExtSubSource = source;
                    if (memOn()) db.setSubMemory(currentPath, -1, source);
                    Toast.makeText(PlayerActivity.this, "Subtitle loaded",
                            Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(PlayerActivity.this,
                            "Could not read subtitle file",
                            Toast.LENGTH_SHORT).show();
                }
            });
        }, "vyron-vlc-sub").start();
    }

    // ------------------------------------------------------------------
    // Engine indirection (3.1): transport calls go through these so
    // the framework VideoView and the VLC engine share the controls,
    // gestures, lifecycle and persistence code above and below.
    // ------------------------------------------------------------------

    private boolean engPlaying() {
        if (vlcMode) return vlc != null && vlc.isPlaying();
        return videoView != null && videoView.isPlaying();
    }

    private int engPosition() {
        if (vlcMode) return vlc != null ? (int) vlc.getTime() : 0;
        if (videoView == null || !prepared) return 0;
        try {
            return videoView.getCurrentPosition();
        } catch (Exception e) {
            return 0;
        }
    }

    private int engDuration() {
        if (vlcMode) return vlc != null ? (int) vlc.getLength() : 0;
        if (videoView == null || !prepared) return 0;
        try {
            return videoView.getDuration();
        } catch (Exception e) {
            return 0;
        }
    }

    private void engStart() {
        if (vlcMode) {
            if (vlc != null) vlc.resume();
        } else if (videoView != null) {
            videoView.start();
        }
    }

    private void engPause() {
        if (vlcMode) {
            if (vlc != null) vlc.pause();
        } else if (videoView != null) {
            videoView.pause();
        }
    }

    /** Plain seek for internal flows (resume, A-B loop, restarts). */
    private void engSeekPlain(int ms) {
        if (vlcMode) {
            if (vlc != null) vlc.setTime(ms);
        } else if (videoView != null) {
            videoView.seekTo(ms);
        }
    }

    /** Switches to another queue item, remembering where we came from. */
    private void goTo(int index) {
        if (index == qIndex) {
            db.setCompleted(currentPath, false);
            engSeekPlain(0);
            if (!engPlaying()) engStart();
            return;
        }
        savePosition();
        if (shuffle) playHistory.add(qIndex);
        loadItem(index);
    }

    private void playNext() {
        int n = qPaths.size();
        if (n <= 1) {
            Toast.makeText(this, "No next video", Toast.LENGTH_SHORT).show();
            return;
        }
        int next;
        if (shuffle) {
            next = randomOtherIndex();
        } else if (qIndex + 1 < n) {
            next = qIndex + 1;
        } else if (repeatMode == REPEAT_ALL) {
            next = 0;
        } else {
            Toast.makeText(this, "No next video", Toast.LENGTH_SHORT).show();
            return;
        }
        goTo(next);
        scheduleHide();
    }

    private void playPrevious() {
        // Well into the video, Previous restarts it (MX Player behaviour).
        if (prepared && engPosition() > 3000) {
            engSeekPlain(0);
            scheduleHide();
            return;
        }
        if (shuffle && !playHistory.isEmpty()) {
            int prev = playHistory.remove(playHistory.size() - 1);
            savePosition();
            loadItem(prev);
            scheduleHide();
            return;
        }
        int prev = -1;
        if (qIndex > 0) {
            prev = qIndex - 1;
        } else if (repeatMode == REPEAT_ALL && qPaths.size() > 1) {
            prev = qPaths.size() - 1;
        }
        if (prev < 0) {
            engSeekPlain(0);
        } else {
            goTo(prev);
        }
        scheduleHide();
    }

    private int randomOtherIndex() {
        int n = qPaths.size();
        if (n <= 1) return qIndex;
        int next;
        do {
            next = random.nextInt(n);
        } while (next == qIndex);
        return next;
    }

    /** What completion does: repeat-one, repeat-all, auto-play-next, stop. */
    private void onPlaybackCompleted() {
        if (repeatMode == REPEAT_ONE) {
            completed = false;
            engSeekPlain(0);
            engStart();
            updatePlayPauseIcon();
            return;
        }
        db.setCompleted(currentPath, true);
        int next = autoNextIndex();
        if (next >= 0) {
            goTo(next);
            return;
        }
        completed = true;
        updatePlayPauseIcon();
        updateScreenOnFlag();
        if (locked) {
            showUnlockBriefly();
        } else {
            fadeInControls();
            handler.removeCallbacks(hideRunnable);
        }
    }

    /** Index to auto-advance to on completion, or -1 to stop. */
    private int autoNextIndex() {
        int n = qPaths.size();
        if (n == 0) return -1;
        if (repeatMode == REPEAT_ALL) {
            if (n == 1) return 0;
            return shuffle ? randomOtherIndex() : (qIndex + 1) % n;
        }
        if (!AppSettings.autoPlayNext(this)) return -1;
        if (shuffle) return n > 1 ? randomOtherIndex() : -1;
        return qIndex + 1 < n ? qIndex + 1 : -1;
    }

    /** Saved resume position for the current item, honouring Settings. */
    private long savedPositionMs() {
        // "Save position on quit" (2.9) wins inside the player: off
        // means positions are neither written nor read here.
        if (!AppSettings.playerBool(this, AppSettings.PS_SAVE_POSITION)) {
            return 0;
        }
        if (!AppSettings.resumeEnabled(this)) return 0;
        VyronDb.State st = db.getState(currentPath);
        if (st != null) {
            if (st.completed) return 0;
            if (st.position > 0) return st.position;
        }
        if (currentMediaId >= 0) {
            return getPrefs().getLong(String.valueOf(currentMediaId), 0);
        }
        return 0;
    }

    private int seekMs() {
        return seekSecondsSetting * 1000;
    }

    // ------------------------------------------------------------------
    // Touch gestures
    // ------------------------------------------------------------------

    private boolean onVideoTouch(View v, MotionEvent event) {
        // Pinch zoom gets first claim on every event (2.3).
        scaleDetector.onTouchEvent(event);
        if (pinching || scaleDetector.isInProgress()) {
            return true;
        }
        if (suppressTapUntilUp) {
            if (event.getActionMasked() == MotionEvent.ACTION_UP
                    || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                suppressTapUntilUp = false;
            }
            return true;
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                downY = event.getY();
                panLastX = downX;
                panLastY = downY;
                panMoved = false;
                gestureMode = GESTURE_NONE;
                gestureActive = false;
                pendingSeekTarget = -1;
                // Subtitle swipe-seek (2.9) only claims swipes that
                // START in the top or bottom edge band.
                float vh = Math.max(1f, v.getHeight());
                downInEdgeBand = downY < vh * 0.15f || downY > vh * 0.85f;
                if (audioManager != null) {
                    startVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
                }
                // Volume boost coherence (3.3): if the hardware keys
                // lowered the stream while a >100% boost was active,
                // the boost is over — re-derive the percent from the
                // stream so this swipe starts from what the user
                // actually hears, not from the stale boosted value.
                if (volumePct > 100 && audioManager != null
                        && maxVolume > 0
                        && audioManager.getStreamVolume(
                                AudioManager.STREAM_MUSIC) < maxVolume) {
                    applyVolumePct(Math.round(audioManager.getStreamVolume(
                            AudioManager.STREAM_MUSIC) * 100f / maxVolume),
                            true, false);
                }
                startVolumePct = currentVolumePct();
                startBrightness = currentBrightness();
                startPosition = prepared ? engPosition() : 0;
                startSpeed = currentSpeed;
                handler.removeCallbacks(hideIndicatorsRunnable);
                if (!locked && prepared && zoomScale <= 1f
                        && AppSettings.gestLongPress(PlayerActivity.this)) {
                    handler.removeCallbacks(longPressRunnable);
                    handler.postDelayed(longPressRunnable, LONG_PRESS_MS);
                }
                return true;

            case MotionEvent.ACTION_MOVE: {
                if (locked) return true;
                if (zoomScale > 1f) {
                    // Pan gesture off (3.4): the drag does nothing.
                    if (!AppSettings.gestPan(PlayerActivity.this)) {
                        return true;
                    }
                    // Zoomed (2.3): one finger pans the video, MX-style;
                    // brightness / volume / seek swipes stay disabled
                    // until the zoom is reset.
                    float incX = event.getX() - panLastX;
                    float incY = event.getY() - panLastY;
                    panLastX = event.getX();
                    panLastY = event.getY();
                    if (Math.abs(event.getX() - downX) > touchSlop
                            || Math.abs(event.getY() - downY) > touchSlop) {
                        panMoved = true;
                    }
                    if (panMoved) {
                        panX += incX;
                        panY += incY;
                        applyAspect();
                    }
                    return true;
                }
                float dx = event.getX() - downX;
                float dy = event.getY() - downY;
                if (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop) {
                    // A swipe is starting: no long-press boost for this touch.
                    handler.removeCallbacks(longPressRunnable);
                }
                if (boosting) return true; // hold still to keep the 2x boost
                if (!gestureActive) {
                    if (Math.abs(dx) < touchSlop && Math.abs(dy) < touchSlop) {
                        return true;
                    }
                    // Every swipe mode is gated by its 2.9 switch.
                    boolean preventTapSeek = AppSettings.playerBool(this,
                            AppSettings.PS_GEST_PREVENT_TAP_SEEK);
                    if (Math.abs(dy) > Math.abs(dx)) {
                        // Vertical swipes split in thirds (3.1):
                        // left = brightness, middle = playback speed,
                        // right = volume.
                        float third = v.getWidth() / 3f;
                        int zone = downX < third ? 0
                                : downX < 2 * third ? 1 : 2;
                        if (zone == 1) {
                            if (!prepared) return true;
                            gestureMode = GESTURE_SPEED;
                        } else {
                            boolean left = zone == 0;
                            boolean allowed = left
                                    ? AppSettings.playerBool(this,
                                            AppSettings.PS_GEST_BRIGHTNESS)
                                    : AppSettings.playerBool(this,
                                            AppSettings.PS_GEST_VOLUME);
                            if (!allowed) return true;
                            gestureMode = left ? GESTURE_BRIGHTNESS
                                    : GESTURE_VOLUME;
                        }
                    } else if (!preventTapSeek && prepared
                            && AppSettings.playerBool(this,
                                    AppSettings.PS_GEST_SUB_SWIPE)
                            && extCues != null && !extCues.isEmpty()
                            && downInEdgeBand) {
                        gestureMode = GESTURE_SUBSEEK;
                    } else if (!preventTapSeek && AppSettings.playerBool(this,
                            AppSettings.PS_GEST_SEEK)) {
                        gestureMode = GESTURE_SEEK;
                    } else {
                        return true; // swipe seeking is switched off
                    }
                    gestureActive = true;
                    handler.removeCallbacks(hideRunnable);
                }
                float height = Math.max(1f, v.getHeight());
                if (gestureMode == GESTURE_BRIGHTNESS) {
                    // Sensitivity (3.4): the setting scales the swipe
                    // distance per unit; 0.5 (default) is the pre-3.4
                    // feel, so the factor is sens x 2.
                    float next = clamp01(startBrightness + (-dy / height)
                            * (AppSettings.brightnessSens(this) * 2f));
                    setBrightness(next);
                    showPill(true, next);
                } else if (gestureMode == GESTURE_VOLUME) {
                    // 0–200% (3.3): a full-height swipe sweeps the
                    // whole scale; applyVolumePct maps it onto the
                    // stream (0–100%) plus the engine boost (>100%).
                    int next = Math.round(startVolumePct
                            + (-dy / height) * 200f
                            * (AppSettings.volumeSens(this) * 2f));
                    // Volume boost off (3.4) caps the gesture at 100%.
                    int cap = AppSettings.volumeBoost(this) ? 200 : 100;
                    next = Math.max(0, Math.min(cap, next));
                    if (next != volumePct) {
                        applyVolumePct(next, true, true);
                    }
                    showVolumePill(next);
                } else if (gestureMode == GESTURE_SPEED && prepared) {
                    // Middle-third vertical swipe (3.1): a full-height
                    // swipe sweeps 1.5x of rate, clamped to 0.5–2.0x in
                    // 0.05 steps, applied live through the same path
                    // as the speed pill.
                    float next = startSpeed + (-dy / height) * 1.5f;
                    next = Math.max(0.5f, Math.min(2.0f, next));
                    next = Math.round(next / 0.05f) * 0.05f;
                    if (next != currentSpeed) {
                        currentSpeed = next;
                        applySpeed();
                        gestureSpeedDirty = true;
                        showSpeedIndicator(next);
                    }
                } else if (gestureMode == GESTURE_SEEK && prepared) {
                    int dur = engDuration();
                    if (dur > 0) {
                        int delta = (int) (dx / Math.max(1f, v.getWidth())
                                * dur * (AppSettings.seekSens(this) * 2f));
                        int target = Math.max(0, Math.min(dur, startPosition + delta));
                        pendingSeekTarget = target;
                        showSeekIndicator(target, target - startPosition);
                        maybeRevealSeekbar();
                    }
                } else if (gestureMode == GESTURE_SUBSEEK && prepared) {
                    if (Math.abs(dx) >= touchSlop) {
                        int target = subtitleSeekTarget(dx > 0);
                        // Always refresh: a direction with no cue
                        // clears any target an earlier move set.
                        pendingSeekTarget = target;
                        if (target >= 0) {
                            showSubtitleSeekIndicator(target);
                            maybeRevealSeekbar();
                        }
                    }
                }
                return true;
            }

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                handler.removeCallbacks(longPressRunnable);
                if (boosting) {
                    endBoost();
                    return true;
                }
                if (gestureActive && gestureMode == GESTURE_SPEED
                        && gestureSpeedDirty) {
                    // Persist the gesture-set speed like the pill does.
                    if (currentPath != null) {
                        db.setSpeed(currentPath, currentSpeed);
                    }
                    gestureSpeedDirty = false;
                }
                boolean wasGesture = gestureActive;
                if (gestureActive && (gestureMode == GESTURE_SEEK
                        || gestureMode == GESTURE_SUBSEEK)
                        && prepared && pendingSeekTarget >= 0) {
                    seekToPos(pendingSeekTarget);
                } else if (gestureActive && gestureMode == GESTURE_SUBSEEK
                        && prepared) {
                    // A subtitle swipe with no cue in that direction.
                    Toast.makeText(this, "No more subtitle lines",
                            Toast.LENGTH_SHORT).show();
                }
                gestureActive = false;
                gestureMode = GESTURE_NONE;
                pendingSeekTarget = -1;
                if (wasGesture) {
                    handler.postDelayed(hideIndicatorsRunnable, 600);
                    if (tempSeekReveal) {
                        // The controls were only up for the seek:
                        // drop them again shortly after it lands.
                        tempSeekReveal = false;
                        handler.postDelayed(() -> {
                            if (!locked && prepared && engPlaying()) {
                                fadeOutControls();
                            }
                        }, 500);
                    } else if (!locked) {
                        scheduleHide();
                    }
                } else if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                    // A zoom pan that ends under the finger is not a tap.
                    if (!(zoomScale > 1f && panMoved)) {
                        handleTap(v, event.getX(), event.getY());
                    }
                }
                return true;
            }

            default:
                return true;
        }
    }

    /**
     * Tap handling with double-tap detection: a single tap toggles the
     * controls (deferred by the double-tap window); a double tap on the
     * left/right third seeks by the Settings seek duration, and a double
     * tap in the centre toggles play/pause.
     *
     * 2.9 adds the reference player's tap modes. With "Single tap for
     * left/right gesture" on, a side tap seeks by itself and a second
     * tap does NOT seek again (the pending single action is flushed
     * once, immediately) — single tap replaces double tap there. The
     * same applies to the centre with "Single tap for center gesture":
     * the centre tap plays/pauses, and showing/hiding the controls
     * moves to a tap near the top edge.
     */
    private void handleTap(View v, float x, float y) {
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastTapTimeMs < DOUBLE_TAP_MS) {
            boolean zoneSingle = zoneUsesSingleTap(v, x);
            Runnable pending = singleTapRunnable;
            if (singleTapRunnable != null) {
                handler.removeCallbacks(singleTapRunnable);
                singleTapRunnable = null;
            }
            lastTapTimeMs = 0;
            if (zoneSingle && pending != null) {
                pending.run(); // the one single-tap action, right now
            } else {
                doDoubleTap(v, x, y);
            }
            v.performClick();
            return;
        }
        lastTapTimeMs = now;
        pendingTapX = x;
        pendingTapY = y;
        singleTapRunnable = () -> {
            singleTapRunnable = null;
            runSingleTapAction(v);
        };
        handler.postDelayed(singleTapRunnable, DOUBLE_TAP_MS);
        v.performClick();
    }

    /** True when taps in this x-zone are in a 2.9 single-tap mode. */
    private boolean zoneUsesSingleTap(View v, float x) {
        float w = Math.max(1f, v.getWidth());
        if (x < w / 3f || x > 2f * w / 3f) {
            return AppSettings.playerBool(this, AppSettings.PS_GEST_SINGLE_SIDES);
        }
        return AppSettings.playerBool(this, AppSettings.PS_GEST_SINGLE_CENTER);
    }

    /** What a lone tap does, once the double-tap window has passed. */
    private void runSingleTapAction(View v) {
        if (locked) {
            showUnlockBriefly();
            return;
        }
        float w = Math.max(1f, v.getWidth());
        float h = Math.max(1f, v.getHeight());
        boolean singleCenter = AppSettings.playerBool(this,
                AppSettings.PS_GEST_SINGLE_CENTER);
        // With the centre in single-tap mode, the controls move to a
        // tap near the top edge.
        if (singleCenter && pendingTapY < h * 0.15f) {
            toggleOverlay();
            return;
        }
        boolean side = pendingTapX < w / 3f || pendingTapX > 2f * w / 3f;
        if (side && AppSettings.playerBool(this,
                AppSettings.PS_GEST_SINGLE_SIDES)
                && !AppSettings.playerBool(this,
                        AppSettings.PS_GEST_PREVENT_TAP_SEEK)
                && prepared) {
            sideSeek(v, pendingTapX, pendingTapY);
            scheduleHide();
            return;
        }
        if (!side && singleCenter && prepared) {
            togglePlayPause();
            return;
        }
        toggleOverlay();
    }

    private void doDoubleTap(View v, float x, float y) {
        if (locked) {
            showUnlockBriefly();
            return;
        }
        if (!prepared) return;
        if (zoomScale > 1f) {
            // Double-tap while zoomed resets the zoom (2.3), MX-style.
            resetZoom();
            Toast.makeText(this, "Zoom reset", Toast.LENGTH_SHORT).show();
            scheduleHide();
            return;
        }
        // Double-tap action (3.4): the Settings choice decides what
        // a double tap means. Seek keeps the classic layout (sides
        // seek, centre toggles play/pause).
        int dtAction = AppSettings.doubleTapAction(this);
        if (dtAction == AppSettings.DT_DISABLED) {
            scheduleHide();
            return;
        }
        if (dtAction == AppSettings.DT_PLAY_PAUSE) {
            togglePlayPause();
            scheduleHide();
            return;
        }
        float w = Math.max(1f, v.getWidth());
        if (x < w / 3f || x > 2f * w / 3f) {
            if (AppSettings.playerBool(this,
                    AppSettings.PS_GEST_PREVENT_TAP_SEEK)) {
                scheduleHide();
                return; // tap seeking is switched off entirely
            }
            sideSeek(v, x, y);
        } else {
            togglePlayPause();
        }
        scheduleHide();
    }

    /**
     * Seeks by the Settings seek duration toward the tapped side
     * (honouring "Reverse left/right double-tap") and shows the
     * feedback: the circular overlay (2.9) when enabled, otherwise
     * the classic centre pill.
     */
    private void sideSeek(View v, float x, float y) {
        if (!prepared) return;
        float w = Math.max(1f, v.getWidth());
        boolean rightSide = x > 2f * w / 3f;
        boolean forward = rightSide ^ AppSettings.playerBool(this,
                AppSettings.PS_GEST_REVERSE_TAP);
        int pos = engPosition();
        int dur = engDuration();
        int target = forward
                ? (dur > 0 ? Math.min(dur, pos + seekMs()) : pos + seekMs())
                : Math.max(0, pos - seekMs());
        seekToPos(target);
        String delta = (forward ? "+" : "−") + seekSecondsSetting + "s";
        if (AppSettings.playerBool(this, AppSettings.PS_CIRCULAR_DT)) {
            String time = AppSettings.playerBool(this,
                    AppSettings.PS_SHOW_SEEK_TIME)
                    ? VideoItem.formatDuration(target) : null;
            seekFx.showFx(x, y, delta, time,
                    AppSettings.playerBool(this, AppSettings.PS_DT_RIPPLE),
                    AppSettings.playerBool(this, AppSettings.PS_BOUNCY));
        } else {
            showDtIndicator(delta, target);
        }
    }

    private void showDtIndicator(String deltaLabel, int targetMs) {
        // "Show seek time" (2.9): off = the pill shows only ±seconds.
        if (AppSettings.playerBool(this, AppSettings.PS_SHOW_SEEK_TIME)) {
            dtIndicator.setText(deltaLabel + "  •  "
                    + VideoItem.formatDuration(targetMs));
        } else {
            dtIndicator.setText(deltaLabel);
        }
        popIn(dtIndicator);
        dtIndicator.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideDtRunnable);
        handler.postDelayed(hideDtRunnable, 700);
    }

    /**
     * Bouncy pop-in for the indicator pills (2.9 aesthetic). Only
     * fires on the hidden→visible transition, so a pill that updates
     * continuously during a swipe does not keep re-popping.
     */
    private void popIn(View view) {
        if (view.getVisibility() == View.VISIBLE) return;
        if (!AppSettings.playerBool(this, AppSettings.PS_BOUNCY)) {
            // Also repairs a scale left mid-pop by an earlier bounce.
            view.setScaleX(1f);
            view.setScaleY(1f);
            return;
        }
        view.setScaleX(0.7f);
        view.setScaleY(0.7f);
        view.animate().scaleX(1f).scaleY(1f).setDuration(260)
                .setInterpolator(new OvershootInterpolator(2f)).start();
    }

    /**
     * Target of a subtitle swipe (2.9): the start of the next cue
     * (forward) or the previous cue (back), translated back into
     * playback time by the subtitle delay. -1 when there is no cue
     * in that direction. extCues is sorted by start time.
     */
    private int subtitleSeekTarget(boolean forward) {
        if (extCues == null || extCues.isEmpty() || !prepared) return -1;
        int delay = AppSettings.subDelayMs(this);
        long t = (long) startPosition - delay; // position on the cue timeline
        int dur = engDuration();
        long cueStart;
        if (forward) {
            cueStart = -1;
            for (Subtitles.Cue cue : extCues) {
                if (cue.startMs > t + 200) {
                    cueStart = cue.startMs;
                    break;
                }
            }
        } else {
            cueStart = -1;
            for (Subtitles.Cue cue : extCues) {
                if (cue.startMs < t - 200) {
                    cueStart = cue.startMs;
                } else {
                    break;
                }
            }
        }
        if (cueStart < 0) return -1;
        long target = cueStart + delay;
        if (target < 0) target = 0;
        if (dur > 0 && target > dur) target = dur;
        return (int) target;
    }

    private void showSubtitleSeekIndicator(int targetMs) {
        handler.removeCallbacks(hideIndicatorsRunnable);
        seekIndicator.setText("CC  " + VideoItem.formatDuration(targetMs));
        popIn(seekIndicator);
        seekIndicator.setVisibility(View.VISIBLE);
    }

    /**
     * "Show seekbar when seeking" (2.9): a gesture seek temporarily
     * reveals the controls (the seek-bar row is part of them) while
     * seeking; they drop again when the gesture ends.
     */
    private void maybeRevealSeekbar() {
        if (locked) return;
        if (!AppSettings.playerBool(this,
                AppSettings.PS_SHOW_SEEKBAR_SEEKING)) return;
        if (overlay.getVisibility() != View.VISIBLE) {
            fadeInControls();
            handler.removeCallbacks(hideRunnable);
            tempSeekReveal = true;
        }
    }

    private void endBoost() {
        if (!boosting) return;
        boosting = false;
        boostBadge.setVisibility(View.GONE);
        applySpeed();
    }

    private float currentBrightness() {
        float b = getWindow().getAttributes().screenBrightness;
        if (b < 0f) {
            try {
                int sys = Settings.System.getInt(getContentResolver(),
                        Settings.System.SCREEN_BRIGHTNESS);
                b = sys / 255f;
            } catch (Exception e) {
                b = 0.5f;
            }
        }
        return clamp01(b);
    }

    private void setBrightness(float fraction) {
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = clamp01(fraction);
        getWindow().setAttributes(lp);
        if (AppSettings.rememberBrightness(this)) {
            AppSettings.setBrightnessValue(this, clamp01(fraction));
        }
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    /** Shows the MX-style pill on the same side of the screen as the swipe. */
    private void showPill(boolean brightness, float fraction) {
        handler.removeCallbacks(hideIndicatorsRunnable);
        gestureIcon.setImageResource(brightness ? R.drawable.ic_brightness : R.drawable.ic_volume);
        gesturePercent.setText(String.valueOf(Math.round(fraction * 100f)));
        FrameLayout.LayoutParams lp =
                (FrameLayout.LayoutParams) gesturePill.getLayoutParams();
        lp.gravity = Gravity.CENTER_VERTICAL | (brightness ? Gravity.START : Gravity.END);
        gesturePill.setLayoutParams(lp);
        popIn(gesturePill);
        gesturePill.setVisibility(View.VISIBLE);
        int barHeight = gestureBar.getHeight();
        if (barHeight <= 0) {
            gestureBar.post(() -> updatePillLevel(fraction));
        } else {
            updatePillLevel(fraction);
        }
    }

    /** Volume pill on the 0–200 scale (3.3): text is the percent. */
    private void showVolumePill(int pct) {
        handler.removeCallbacks(hideIndicatorsRunnable);
        gestureIcon.setImageResource(R.drawable.ic_volume);
        gesturePercent.setText(pct + "%");
        FrameLayout.LayoutParams lp =
                (FrameLayout.LayoutParams) gesturePill.getLayoutParams();
        lp.gravity = Gravity.CENTER_VERTICAL | Gravity.END;
        gesturePill.setLayoutParams(lp);
        popIn(gesturePill);
        gesturePill.setVisibility(View.VISIBLE);
        float fraction = pct / 200f;
        if (gestureBar.getHeight() <= 0) {
            gestureBar.post(() -> updatePillLevel(fraction));
        } else {
            updatePillLevel(fraction);
        }
    }

    private void updatePillLevel(float fraction) {
        int barHeight = gestureBar.getHeight();
        if (barHeight <= 0) return;
        android.view.ViewGroup.LayoutParams lp = gestureLevel.getLayoutParams();
        lp.height = Math.round(fraction * barHeight);
        gestureLevel.setLayoutParams(lp);
    }

    // ---------------------------------------------------------------
    // Subtitle-view gestures (3.1, item K) — framework renderer only:
    // in VLC mode the subtitle view stays hidden (LibVLC renders
    // into its own output), so these never engage there. The view
    // intercepts touches ONLY while a subtitle line is on screen;
    // otherwise the event falls through to the video gesture layer.
    //   vertical drag  → subtitle position (the shared offset pref)
    //   horizontal swipe → subtitle delay ∓/± 0.5s (the shared pref)
    //   two-finger pinch → subtitle text size (the shared size pref)
    // ---------------------------------------------------------------

    private void setupSubtitleTouch() {
        subPinchDetector = new ScaleGestureDetector(this,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScaleBegin(ScaleGestureDetector d) {
                        subPinching = true;
                        subPinchFactor = 1f;
                        return true;
                    }

                    @Override
                    public boolean onScale(ScaleGestureDetector d) {
                        subPinchFactor *= d.getScaleFactor();
                        int idx = AppSettings.subSize(PlayerActivity.this);
                        if (subPinchFactor > 1.25f
                                && idx < AppSettings.SUB_SIZE_SP.length - 1) {
                            AppSettings.setSubSize(PlayerActivity.this, idx + 1);
                            applySubtitleStyle();
                            subPinchFactor = 1f;
                        } else if (subPinchFactor < 0.8f && idx > 0) {
                            AppSettings.setSubSize(PlayerActivity.this, idx - 1);
                            applySubtitleStyle();
                            subPinchFactor = 1f;
                        }
                        return true;
                    }

                    @Override
                    public void onScaleEnd(ScaleGestureDetector d) {
                        subPinching = false;
                    }
                });
        subtitleText.setOnTouchListener((v, e) -> {
            if (vlcMode || locked
                    || subtitleText.getVisibility() != View.VISIBLE
                    || subtitleText.getText().length() == 0) {
                return false; // no subtitle on screen: pass through
            }
            subPinchDetector.onTouchEvent(e);
            if (subPinching || e.getPointerCount() > 1) {
                if (e.getActionMasked() == MotionEvent.ACTION_UP
                        || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                    subPinching = false;
                }
                return true;
            }
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    subDownX = e.getX();
                    subDownY = e.getY();
                    subLastY = e.getY();
                    subMoved = false;
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float dx = e.getX() - subDownX;
                    float dy = e.getY() - subDownY;
                    if (!subMoved
                            && Math.max(Math.abs(dx), Math.abs(dy)) > touchSlop) {
                        subMoved = true;
                    }
                    if (subMoved && Math.abs(dy) > Math.abs(dx)) {
                        // Vertical drag: move the line (up = up).
                        int h = videoContainer != null
                                ? videoContainer.getHeight() : 0;
                        if (h > 0) {
                            float inc = -(e.getY() - subLastY) / h * 100f;
                            float pct = AppSettings.subOffsetPct(this) + inc;
                            pct = Math.max(-30f, Math.min(70f, pct));
                            AppSettings.setSubOffsetPct(this, pct);
                            applySubtitleOffset();
                        }
                    }
                    subLastY = e.getY();
                    return true;
                }
                case MotionEvent.ACTION_UP: {
                    float dx = e.getX() - subDownX;
                    float dy = e.getY() - subDownY;
                    if (!subMoved) {
                        // A plain tap keeps its normal meaning (toggle
                        // controls / double-tap zones): forward it to
                        // the video layer with converted coordinates.
                        int[] subLoc = new int[2];
                        int[] contLoc = new int[2];
                        subtitleText.getLocationOnScreen(subLoc);
                        videoContainer.getLocationOnScreen(contLoc);
                        handleTap(videoContainer,
                                e.getX() + subLoc[0] - contLoc[0],
                                e.getY() + subLoc[1] - contLoc[1]);
                    } else if (Math.abs(dx) > Math.abs(dy)
                            && Math.abs(dx) > 48 * getResources()
                                    .getDisplayMetrics().density) {
                        // Horizontal swipe: delay −0.5s (left) / +0.5s.
                        int delta = dx > 0 ? 500 : -500;
                        int ms = AppSettings.subDelayMs(this) + delta;
                        ms = Math.max(-AppSettings.SUB_DELAY_MAX_MS,
                                Math.min(AppSettings.SUB_DELAY_MAX_MS, ms));
                        AppSettings.setSubDelayMs(this, ms);
                        lastCueIndex = -1; // re-render with new timing
                        showSubDelayIndicator(ms);
                    }
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    return true;
                default:
                    return true;
            }
        });
    }

    /** Pill for the middle-third speed gesture (3.1). */
    private void showSpeedIndicator(float speed) {
        handler.removeCallbacks(hideIndicatorsRunnable);
        seekIndicator.setText("Speed " + trimSpeed(speed) + "×");
        popIn(seekIndicator);
        seekIndicator.setVisibility(View.VISIBLE);
    }

    /** Pill for the subtitle-swipe delay change (3.1). */
    private void showSubDelayIndicator(int delayMs) {
        handler.removeCallbacks(hideIndicatorsRunnable);
        seekIndicator.setText("Subtitle delay " + formatDelay(delayMs));
        popIn(seekIndicator);
        seekIndicator.setVisibility(View.VISIBLE);
        handler.postDelayed(hideIndicatorsRunnable, 900);
    }

    private void showSeekIndicator(int targetMs, int deltaMs) {
        handler.removeCallbacks(hideIndicatorsRunnable);
        String sign = deltaMs >= 0 ? "+" : "−";
        String delta = sign + VideoItem.formatDuration(Math.abs(deltaMs));
        // "Show seek time" (2.9): off = the pill shows only ±delta.
        if (AppSettings.playerBool(this, AppSettings.PS_SHOW_SEEK_TIME)) {
            seekIndicator.setText(VideoItem.formatDuration(targetMs)
                    + "  (" + delta + ")");
        } else {
            seekIndicator.setText(delta);
        }
        popIn(seekIndicator);
        seekIndicator.setVisibility(View.VISIBLE);
    }

    // ------------------------------------------------------------------
    // Lock
    // ------------------------------------------------------------------

    private void lockControls() {
        locked = true;
        handler.removeCallbacks(hideRunnable);
        fadeOutControls();
        showUnlockBriefly();
        scheduleHide();
    }

    private void unlockControls() {
        locked = false;
        unlockBtn.setVisibility(View.GONE);
        handler.removeCallbacks(hideUnlockRunnable);
        fadeInControls();
        scheduleHide();
    }

    private void showUnlockBriefly() {
        unlockBtn.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideUnlockRunnable);
        handler.postDelayed(hideUnlockRunnable, controllerTimeoutMs());
    }

    // ------------------------------------------------------------------
    // Aspect ratio
    // ------------------------------------------------------------------

    private void cycleAspect() {
        aspectMode = (aspectMode + 1) % ASPECT_NAMES.length;
        applyAspect();
        // Per-video memory (2.3): this video reopens in this aspect mode.
        if (memOn()) db.setAspectMemory(currentPath, aspectMode);
        Toast.makeText(this, "Aspect: " + ASPECT_NAMES[aspectMode],
                Toast.LENGTH_SHORT).show();
        scheduleHide();
    }

    /**
     * Sizes the video view for the current aspect mode, then applies the
     * pinch-zoom factor (2.3) and the pan offset. With zoom at 1x and no
     * pan this is exactly the pre-2.3 behaviour: Fit letterboxes inside
     * the container, Stretch fills it, Crop covers it.
     */
    private void applyAspect() {
        if (videoView == null || videoContainer == null) return;
        int cw = videoContainer.getWidth();
        int ch = videoContainer.getHeight();
        if (cw <= 0 || ch <= 0) {
            // Container not measured yet: fill it, re-apply once laid out.
            videoView.setStretch(aspectMode == ASPECT_STRETCH);
            sizeSurface(videoView, FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT, 0, 0);
            sizeSurface(vlcSurface, FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT, 0, 0);
            videoContainer.post(this::applyAspect);
            return;
        }
        videoView.setStretch(aspectMode == ASPECT_STRETCH);
        int dw;
        int dh;
        if (aspectMode != ASPECT_STRETCH && videoWidth > 0 && videoHeight > 0) {
            float s = aspectMode == ASPECT_CROP
                    ? Math.max((float) cw / videoWidth, (float) ch / videoHeight)
                    : Math.min((float) cw / videoWidth, (float) ch / videoHeight);
            dw = Math.round(videoWidth * s * zoomScale);
            dh = Math.round(videoHeight * s * zoomScale);
        } else {
            dw = Math.round(cw * zoomScale);
            dh = Math.round(ch * zoomScale);
        }
        // Pan may not push the video further than its own overflow.
        int maxPanX = Math.max(0, (dw - cw) / 2);
        int maxPanY = Math.max(0, (dh - ch) / 2);
        panX = Math.max(-maxPanX, Math.min(maxPanX, panX));
        panY = Math.max(-maxPanY, Math.min(maxPanY, panY));
        // Both engines' surfaces get the same box; only one is visible.
        sizeSurface(videoView, dw, dh, Math.round(panX), Math.round(panY));
        sizeSurface(vlcSurface, dw, dh, Math.round(panX), Math.round(panY));
        if (vlc != null) {
            vlc.setAspect(aspectMode, videoWidth, videoHeight);
        }
    }

    /** Applies one computed aspect box to a video surface view. */
    private void sizeSurface(View view, int width, int height,
                             int marginX, int marginY) {
        if (view == null) return;
        FrameLayout.LayoutParams lp =
                (FrameLayout.LayoutParams) view.getLayoutParams();
        lp.gravity = Gravity.CENTER;
        lp.rightMargin = 0;
        lp.bottomMargin = 0;
        lp.width = width;
        lp.height = height;
        lp.leftMargin = marginX;
        lp.topMargin = marginY;
        view.setLayoutParams(lp);
    }

    /** Back to 1x with no pan (new video, or double-tap while zoomed). */
    private void resetZoom() {
        zoomScale = 1f;
        panX = 0f;
        panY = 0f;
        applyAspect();
    }

    // ------------------------------------------------------------------
    // Picture in picture
    // ------------------------------------------------------------------

    private void enterPip() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            Toast.makeText(this, "Picture-in-picture needs Android 8 or newer",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            PictureInPictureParams.Builder builder = new PictureInPictureParams.Builder();
            if (videoWidth > 0 && videoHeight > 0) {
                try {
                    builder.setAspectRatio(new Rational(videoWidth, videoHeight));
                } catch (IllegalArgumentException ignored) {
                    // Extreme aspect ratios are rejected; PiP still works without one.
                }
            }
            hideControlsNow();
            enterPictureInPictureMode(builder.build());
        } catch (Exception e) {
            Toast.makeText(this, "Picture-in-picture is not available",
                    Toast.LENGTH_SHORT).show();
        }
        scheduleHide();
    }

    @Override
    public void onPictureInPictureModeChanged(boolean isInPictureInPictureMode,
                                              Configuration newConfig) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig);
        if (isInPictureInPictureMode) {
            hideControlsNow();
            gesturePill.setVisibility(View.GONE);
            seekIndicator.setVisibility(View.GONE);
            dtIndicator.setVisibility(View.GONE);
            boostBadge.setVisibility(View.GONE);
            subtitleText.setVisibility(View.GONE);
            hideScrubPreview();
        }
    }

    // ------------------------------------------------------------------
    // Audio / subtitle track pickers
    // ------------------------------------------------------------------

    private void showTrackPicker(boolean audio) {
        if (vlcMode) {
            if (audio) {
                showVlcAudioPicker();
            } else {
                showVlcSubtitleMenu();
            }
            return;
        }
        if (mediaPlayer == null) {
            Toast.makeText(this,
                    audio ? "No other audio tracks" : "No subtitle tracks",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        int type = audio
                ? MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO
                : MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_TIMEDTEXT;
        MediaPlayer.TrackInfo[] infos;
        try {
            infos = mediaPlayer.getTrackInfo();
        } catch (Exception e) {
            infos = null;
        }
        List<Integer> indices = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        if (infos != null) {
            int n = 0;
            for (int i = 0; i < infos.length; i++) {
                if (infos[i].getTrackType() == type) {
                    n++;
                    indices.add(i);
                    String lang = infos[i].getLanguage();
                    String label = (audio ? "Audio " : "Subtitle ") + n;
                    if (lang != null && !lang.isEmpty() && !"und".equals(lang)) {
                        label += " — " + lang;
                    }
                    labels.add(label);
                }
            }
        }
        if (audio && indices.size() < 2) {
            Toast.makeText(this, "No other audio tracks", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!audio && indices.isEmpty()) {
            Toast.makeText(this, "No subtitle tracks", Toast.LENGTH_SHORT).show();
            return;
        }

        int selected = -1;
        try {
            selected = mediaPlayer.getSelectedTrack(type);
        } catch (Exception ignored) {
        }

        if (audio) {
            int checked = indices.indexOf(selected);
            new AlertDialog.Builder(this)
                    .setTitle("Audio track")
                    .setSingleChoiceItems(labels.toArray(new String[0]), checked,
                            (dialog, which) -> {
                                try {
                                    mediaPlayer.selectTrack(indices.get(which));
                                } catch (Exception ignored) {
                                }
                                // Per-video memory (2.3).
                                if (memOn()) db.setAudioTrack(currentPath, indices.get(which));
                                dialog.dismiss();
                            })
                    .setNegativeButton("Cancel", null)
                    .show();
        } else {
            // Subtitles get an extra "Off" entry at position 0.
            List<String> subLabels = new ArrayList<>();
            subLabels.add("Off");
            subLabels.addAll(labels);
            int checked = indices.indexOf(selected) + 1; // 0 == Off / nothing selected
            final int currentSelected = selected;
            new AlertDialog.Builder(this)
                    .setTitle("Subtitles")
                    .setSingleChoiceItems(subLabels.toArray(new String[0]), checked,
                            (dialog, which) -> {
                                try {
                                    if (which == 0) {
                                        if (currentSelected >= 0) {
                                            mediaPlayer.deselectTrack(currentSelected);
                                        }
                                    } else {
                                        mediaPlayer.selectTrack(indices.get(which - 1));
                                    }
                                } catch (Exception ignored) {
                                }
                                dialog.dismiss();
                            })
                    .setNegativeButton("Cancel", null)
                    .show();
        }
        scheduleHide();
    }

    // ------------------------------------------------------------------
    // Subtitles (2.3): embedded tracks, external files, settings
    // ------------------------------------------------------------------

    /** Fills in the TrackInfo indices + labels of one track type. */
    private void collectTracks(int type, List<Integer> outIndices,
                               List<String> outLabels) {
        outIndices.clear();
        outLabels.clear();
        if (mediaPlayer == null) return;
        MediaPlayer.TrackInfo[] infos;
        try {
            infos = mediaPlayer.getTrackInfo();
        } catch (Exception e) {
            return;
        }
        if (infos == null) return;
        int n = 0;
        for (int i = 0; i < infos.length; i++) {
            if (infos[i].getTrackType() == type) {
                n++;
                outIndices.add(i);
                String lang = infos[i].getLanguage();
                String label = (type == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO
                        ? "Audio " : "Subtitle ") + n;
                if (lang != null && !lang.isEmpty() && !"und".equals(lang)) {
                    label += " — " + lang;
                }
                outLabels.add(label);
            }
        }
    }

    /** Audio picker fed by the VLC engine's live track list (3.1). */
    private void showVlcAudioPicker() {
        if (vlc == null) {
            Toast.makeText(this, "No other audio tracks",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        org.videolan.libvlc.MediaPlayer.TrackDescription[] tracks =
                vlc.getAudioTracks();
        if (tracks == null || tracks.length < 2) {
            Toast.makeText(this, "No other audio tracks",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[tracks.length];
        int current = vlc.getAudioTrack();
        int checked = -1;
        for (int i = 0; i < tracks.length; i++) {
            labels[i] = tracks[i].name != null && !tracks[i].name.isEmpty()
                    ? tracks[i].name : "Audio " + (i + 1);
            if (tracks[i].id == current) checked = i;
        }
        final org.videolan.libvlc.MediaPlayer.TrackDescription[] ft = tracks;
        new AlertDialog.Builder(this)
                .setTitle("Audio track")
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    // Session-only: VLC track ids mean nothing to the
                    // framework engine's per-video memory.
                    vlc.setAudioTrack(ft[which].id);
                    dialog.dismiss();
                })
                .setNegativeButton("Cancel", null)
                .show();
        scheduleHide();
    }

    /**
     * Subtitle menu in VLC mode (3.1): LibVLC renders the subtitles
     * itself (ASS styling included), so the entries drive its SPU
     * track list — queried live, so tracks that appear after playback
     * starts are included. The 2.3 external-file flow is here too;
     * the text-overlay renderer and its settings stay framework-only.
     */
    private void showVlcSubtitleMenu() {
        List<String> labels = new ArrayList<>();
        List<Integer> actions = new ArrayList<>();
        List<Integer> actionIds = new ArrayList<>();

        org.videolan.libvlc.MediaPlayer.TrackDescription[] spu =
                vlc != null ? vlc.getSpuTracks() : null;
        int currentSpu = vlc != null ? vlc.getSpuTrack() : -1;
        boolean anyActive = currentSpu >= 0 || vlcExtSubPath != null;
        labels.add("Off" + (!anyActive ? " ✓" : ""));
        actions.add(0);
        actionIds.add(-1);

        if (spu != null) {
            for (int i = 0; i < spu.length; i++) {
                String name = spu[i].name != null && !spu[i].name.isEmpty()
                        ? spu[i].name : "Subtitle " + (i + 1);
                labels.add(name + (spu[i].id == currentSpu ? " ✓" : ""));
                actions.add(1);
                actionIds.add(spu[i].id);
            }
        }
        if ((spu == null || spu.length == 0) && vlcExtSubPath == null) {
            // Never a dead list: say plainly there is nothing embedded.
            labels.add("No subtitles in this file");
            actions.add(-1);
            actionIds.add(-1);
        }
        if (vlcExtSubPath != null) {
            labels.add("External subtitle file — remove");
            actions.add(4);
            actionIds.add(-1);
        }
        labels.add("Load subtitle file…");
        actions.add(2);
        actionIds.add(-1);
        labels.add("Subtitle settings…");
        actions.add(5);
        actionIds.add(-1);

        new AlertDialog.Builder(this)
                .setTitle("Subtitles")
                .setItems(labels.toArray(new String[0]), (dialog, which) -> {
                    int action = actions.get(which);
                    if (action == 0) {
                        vlc.setSpuTrack(-1);
                        vlcExtSubPath = null;
                        vlcExtSubSource = null;
                        if (memOn()) db.setSubMemory(currentPath, -1, null);
                    } else if (action == 1) {
                        // Any listed track (embedded, or the external
                        // file's slave track) — session state only:
                        // VLC track ids mean nothing to the framework
                        // engine's per-video memory.
                        vlc.setSpuTrack(actionIds.get(which));
                    } else if (action == 2) {
                        pickSubtitleFile();
                    } else if (action == 4) {
                        // Removing the file means restarting the media
                        // without :sub-file, at the same position.
                        vlcExtSubPath = null;
                        vlcExtSubSource = null;
                        if (memOn()) db.setSubMemory(currentPath, -1, null);
                        vlc.play(qUris.get(qIndex), null, vlcOptions,
                                engPosition());
                        Toast.makeText(PlayerActivity.this,
                                "External subtitle removed",
                                Toast.LENGTH_SHORT).show();
                    } else if (action == 5) {
                        showVlcSubtitleSettings();
                    }
                    scheduleHide();
                })
                .setNegativeButton("Cancel", null)
                .show();
        scheduleHide();
    }

    /**
     * Subtitle settings in VLC mode (3.1): the same per-app size /
     * colour / delay values as the framework renderer. Delay applies
     * live via setSpuDelay; size and colour are freetype media
     * options, so changing them reloads the media in place. Position
     * is not offered here — LibVLC's renderer positions subtitles
     * itself (ASS tracks keep their authored positions); the
     * position setting applies to the framework renderer only.
     */
    private void showVlcSubtitleSettings() {
        String[] rows = {
                "Text size: " + AppSettings.SUB_SIZE_LABELS[AppSettings.subSize(this)],
                "Text color: " + AppSettings.SUB_COLOR_LABELS[AppSettings.subColor(this)],
                "Delay: " + formatDelay(AppSettings.subDelayMs(this))
        };
        new AlertDialog.Builder(this)
                .setTitle("Subtitle settings")
                .setItems(rows, (dialog, which) -> {
                    if (which == 0) {
                        pickSubSetting("Text size", AppSettings.SUB_SIZE_LABELS,
                                AppSettings.subSize(this), v -> {
                                    AppSettings.setSubSize(PlayerActivity.this, v);
                                    reloadVlcForSubStyle();
                                });
                    } else if (which == 1) {
                        pickSubSetting("Text color", AppSettings.SUB_COLOR_LABELS,
                                AppSettings.subColor(this), v -> {
                                    AppSettings.setSubColor(PlayerActivity.this, v);
                                    reloadVlcForSubStyle();
                                });
                    } else {
                        showSubDelayDialog();
                    }
                })
                .setNegativeButton("Back", null)
                .show();
        scheduleHide();
    }

    /** The subtitle button's menu: Off, embedded tracks, external file. */
    private void showSubtitleMenu() {
        if (vlcMode) {
            showVlcSubtitleMenu();
            return;
        }
        List<String> labels = new ArrayList<>();
        List<Integer> actions = new ArrayList<>();
        List<Integer> actionTracks = new ArrayList<>();

        boolean anyActive = extCues != null || embeddedSubActive;
        labels.add("Off" + (!anyActive ? " ✓" : ""));
        actions.add(0);
        actionTracks.add(-1);

        List<Integer> embIdx = new ArrayList<>();
        List<String> embLabels = new ArrayList<>();
        collectTracks(MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_TIMEDTEXT,
                embIdx, embLabels);
        int selected = -1;
        if (mediaPlayer != null) {
            try {
                selected = mediaPlayer.getSelectedTrack(
                        MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_TIMEDTEXT);
            } catch (Exception ignored) {
            }
        }
        for (int i = 0; i < embIdx.size(); i++) {
            boolean active = extCues == null && embeddedSubActive
                    && selected == embIdx.get(i);
            labels.add(embLabels.get(i) + (active ? " ✓" : ""));
            actions.add(1);
            actionTracks.add(embIdx.get(i));
        }

        if (extCues != null) {
            labels.add("External subtitle file ✓ — remove");
            actions.add(4);
            actionTracks.add(-1);
        }
        labels.add("Load subtitle file…");
        actions.add(2);
        actionTracks.add(-1);
        labels.add("Subtitle settings…");
        actions.add(3);
        actionTracks.add(-1);

        new AlertDialog.Builder(this)
                .setTitle("Subtitles")
                .setItems(labels.toArray(new String[0]), (dialog, which) -> {
                    int action = actions.get(which);
                    if (action == 0) {
                        subtitleOff();
                    } else if (action == 1) {
                        selectEmbeddedSubtitle(actionTracks.get(which));
                    } else if (action == 2) {
                        pickSubtitleFile();
                    } else if (action == 3) {
                        showSubtitleSettings();
                    } else if (action == 4) {
                        clearExternalSubtitles();
                        if (memOn()) db.setSubMemory(currentPath, -1, null);
                        Toast.makeText(PlayerActivity.this,
                                "External subtitle removed",
                                Toast.LENGTH_SHORT).show();
                    }
                    scheduleHide();
                })
                .setNegativeButton("Cancel", null)
                .show();
        scheduleHide();
    }

    private void subtitleOff() {
        clearExternalSubtitles();
        deselectEmbeddedSubtitle();
        embeddedSubActive = false;
        if (subtitleText != null) subtitleText.setVisibility(View.GONE);
        if (memOn()) db.setSubMemory(currentPath, -1, null);
    }

    private void selectEmbeddedSubtitle(int trackIndex) {
        if (mediaPlayer == null) return;
        clearExternalSubtitles();
        try {
            mediaPlayer.selectTrack(trackIndex);
            embeddedSubActive = true;
        } catch (Exception ignored) {
        }
        if (memOn()) db.setSubMemory(currentPath, trackIndex, null);
    }

    private void deselectEmbeddedSubtitle() {
        if (mediaPlayer == null) return;
        try {
            int sel = mediaPlayer.getSelectedTrack(
                    MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_TIMEDTEXT);
            if (sel >= 0) mediaPlayer.deselectTrack(sel);
        } catch (Exception ignored) {
        }
    }

    private void clearExternalSubtitles() {
        extCues = null;
        extSubSource = null;
        lastCueIndex = -1;
        if (subtitleText != null) subtitleText.setVisibility(View.GONE);
    }

    /** Embedded timed text arrives here and shares the subtitle line. */
    private void onEmbeddedTimedText(TimedText text) {
        if (subtitleText == null || extCues != null || !embeddedSubActive) {
            return;
        }
        String t = text == null ? null : text.getText();
        if (t == null || t.trim().isEmpty()) {
            subtitleText.setVisibility(View.GONE);
        } else {
            subtitleText.setText(t.trim());
            subtitleText.setVisibility(View.VISIBLE);
        }
    }

    // -- External subtitle files --

    private void pickSubtitleFile() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "text/plain", "text/vtt", "application/x-subrip", "text/x-ssa"});
        try {
            internalNav = true;
            startActivityForResult(intent, REQ_PICK_SUBTITLE);
        } catch (Exception e) {
            Toast.makeText(this, "No file picker available",
                    Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode,
                                    Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null
                || data.getData() == null) {
            return;
        }
        if (requestCode == REQ_PICK_FONT) {
            Uri fontUri = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(fontUri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) {
                // The font is copied into private storage during import,
                // so a non-persistable grant is not a problem.
            }
            importFont(fontUri);
            scheduleHide();
            return;
        }
        if (requestCode != REQ_PICK_SUBTITLE) {
            return;
        }
        Uri uri = data.getData();
        try {
            // Keep read access across restarts so the per-video memory
            // of this subtitle keeps working.
            getContentResolver().takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Exception ignored) {
            // A non-persistable grant still lets us read it this session.
        }
        if (vlcMode) {
            // VLC renders subtitles itself: hand it the file instead
            // of feeding the text-overlay renderer.
            applyVlcExternalSubtitle(uri.toString());
        } else {
            loadExternalSubtitle(uri.toString(), true, false);
        }
        scheduleHide();
    }

    /**
     * Reads and parses a subtitle file off the UI thread, then makes it
     * the active subtitle. {@code source} is a content:// URI or an
     * absolute file path. When {@code remember} is set, the choice is
     * stored as this video's subtitle memory; {@code silent} suppresses
     * the failure toast (auto-loads from memory / sidecar files).
     */
    private void loadExternalSubtitle(final String source,
                                      final boolean remember,
                                      final boolean silent) {
        final String forPath = currentPath;
        final int seq = ++subLoadSeq;
        new Thread(() -> {
            byte[] bytes = null;
            try {
                InputStream in;
                if (source.startsWith("content://")
                        || source.startsWith("file://")) {
                    in = getContentResolver().openInputStream(Uri.parse(source));
                } else {
                    in = new FileInputStream(new File(source));
                }
                if (in != null) {
                    try {
                        bytes = readAllBytes(in);
                    } finally {
                        in.close();
                    }
                }
            } catch (Exception ignored) {
            }
            final List<Subtitles.Cue> cues =
                    bytes == null ? null : Subtitles.parse(bytes,
                            AppSettings.subEncoding(PlayerActivity.this));
            handler.post(() -> {
                if (seq != subLoadSeq || isFinishing() || vlcMode
                        || currentPath == null
                        || !currentPath.equals(forPath)) {
                    return; // a newer video (or load) superseded this one,
                    // or the VLC engine owns subtitles for this item
                }
                if (cues == null || cues.isEmpty()) {
                    if (!silent) {
                        Toast.makeText(PlayerActivity.this,
                                "Could not read subtitle file",
                                Toast.LENGTH_SHORT).show();
                    } else if (remember) {
                        // A remembered subtitle that vanished: forget it
                        // quietly instead of failing on every open.
                        if (memOn()) db.setSubMemory(currentPath, -2, null);
                    }
                    return;
                }
                // An external file wins over any embedded track.
                deselectEmbeddedSubtitle();
                embeddedSubActive = false;
                extCues = cues;
                extSubSource = source;
                lastCueIndex = -1;
                if (remember) {
                    if (memOn()) db.setSubMemory(currentPath, -1, source);
                }
                if (!silent) {
                    Toast.makeText(PlayerActivity.this,
                            "Subtitle loaded (" + cues.size() + " lines)",
                            Toast.LENGTH_SHORT).show();
                }
            });
        }, "vyron-subs").start();
    }

    private static byte[] readAllBytes(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[32 * 1024];
        int n;
        int total = 0;
        while ((n = in.read(buf)) != -1) {
            total += n;
            if (total > 8 * 1024 * 1024) {
                throw new Exception("subtitle file too large");
            }
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    /**
     * Auto-load: a subtitle file with the video's own base name sitting
     * in the same folder (.srt first, then .vtt, .ass, .ssa). Only for
     * local files, and only when the user never chose a subtitle for
     * this video — the choice is not written to the database, it is
     * simply re-derived on every open.
     */
    private void trySidecarSubtitles() {
        File sf = findSidecarSubtitle();
        if (sf != null) {
            loadExternalSubtitle(sf.getAbsolutePath(), false, true);
        }
    }

    /** The sidecar subtitle file for the current video, or null. */
    private File findSidecarSubtitle() {
        if (currentPath == null || currentPath.startsWith("http")
                || currentPath.startsWith("content:")) {
            return null;
        }
        File video = new File(currentPath);
        if (!video.isFile() || video.getParentFile() == null) return null;
        String name = video.getName();
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String[] exts = {".srt", ".vtt", ".ass", ".ssa"};
        for (String ext : exts) {
            File sf = new File(video.getParentFile(), base + ext);
            if (sf.isFile() && sf.canRead()) {
                return sf;
            }
        }
        return null;
    }

    /** Sidecar subtitle as a source string for the VLC path, or null. */
    private String sidecarSource() {
        File sf = findSidecarSubtitle();
        return sf != null ? sf.getAbsolutePath() : null;
    }

    // -- Per-video memory --

    /**
     * Reads this video's remembered aspect / tracks / subtitle from the
     * database and sets up everything that does not need a prepared
     * player yet. Called from loadItem, before setVideoURI.
     */
    private void restorePerVideoMemory() {
        subLoadSeq++; // invalidate any load still running for the last video
        clearExternalSubtitles();
        embeddedSubActive = false;
        pendingAudioTrack = -1;
        pendingSubTrack = -2;
        pendingSubUri = null;
        VyronDb.State st = db.getState(currentPath);
        // Aspect default (3.4): Crop — the video fills the screen.
        // The database stores -1 for aspect until the user actually
        // taps the Aspect button (cycleAspect is the only writer),
        // so a stored value is always an explicit choice and wins;
        // anything else — no state row, unset aspect, or Remember
        // selections off — starts at the Crop default. (Before this,
        // the fallback was Fit, so every already-played video whose
        // aspect was never explicitly chosen opened pillarboxed;
        // those all carry -1 and now open in Crop too.)
        aspectMode = ASPECT_CROP;
        if (st != null) {
            // Remember selections (3.4) is the master switch for the
            // per-file track/aspect memory: off, every video starts
            // with the engine's own defaults.
            if (AppSettings.rememberSelections(this)) {
                pendingAudioTrack = st.audioTrack;
                pendingSubTrack = st.subTrack;
                pendingSubUri = st.subUri;
                if (st.aspect >= 0 && st.aspect < ASPECT_NAMES.length) {
                    aspectMode = st.aspect;
                }
            }
            // Per-video speed memory (2.4): this video's own speed wins;
            // unset falls back to the global default.
            currentSpeed = st.speed > 0
                    ? st.speed : AppSettings.defaultSpeed(this);
        } else {
            currentSpeed = AppSettings.defaultSpeed(this);
        }
        resetZoom();
        cachedFrameMs = 0;
        applyAspect();
        // The remembered external file / sidecar is applied by
        // whichever engine starts the item (3.1): the framework path
        // loads it into the text renderer (applyFrameworkSubtitles,
        // from onPrepared); the VLC path passes the file to LibVLC.
    }

    /** Remember-selections master switch (3.4), for write sites. */
    private boolean memOn() {
        return AppSettings.rememberSelections(this);
    }

    /**
     * Framework-mode subtitle memory (called once the MediaPlayer is
     * prepared): the remembered external file wins; with no memory at
     * all, a sidecar file next to the video auto-loads.
     */
    private void applyFrameworkSubtitles() {
        if (vlcMode) return;
        if (pendingSubUri != null) {
            loadExternalSubtitle(pendingSubUri, true, true);
        } else if (pendingSubTrack == -2) {
            trySidecarSubtitles();
        }
    }

    /** Applies the remembered embedded tracks once the player is ready. */
    private void restoreTrackMemory(MediaPlayer mp) {
        if (pendingSubUri == null && pendingSubTrack >= 0) {
            try {
                mp.selectTrack(pendingSubTrack);
                embeddedSubActive = true;
            } catch (Exception ignored) {
            }
        }
        if (pendingAudioTrack >= 0) {
            // Hardened (3.3): the remembered value is an index into
            // getTrackInfo(), and indices are only meaningful for the
            // file/session they were saved from — a remuxed file or a
            // restored backup can shift them. Apply the memory only
            // when the index still names an AUDIO track in THIS
            // session's list; anything else keeps the player's own
            // default audio track instead of selecting blind.
            try {
                MediaPlayer.TrackInfo[] infos = mp.getTrackInfo();
                if (infos != null && pendingAudioTrack < infos.length
                        && infos[pendingAudioTrack].getTrackType()
                                == MediaPlayer.TrackInfo
                                        .MEDIA_TRACK_TYPE_AUDIO) {
                    mp.selectTrack(pendingAudioTrack);
                }
            } catch (Exception ignored) {
            }
        }
    }

    // -- Rendering --

    /** Shows the external cue covering the given playback position. */
    private void updateSubtitle(int pos) {
        if (extCues == null || subtitleText == null) return;
        long t = (long) pos - AppSettings.subDelayMs(this);
        int idx = Subtitles.indexAt(extCues, t);
        if (idx == lastCueIndex) return;
        lastCueIndex = idx;
        if (idx < 0) {
            subtitleText.setVisibility(View.GONE);
        } else {
            subtitleText.setText(renderCueText(extCues.get(idx).text));
            subtitleText.setVisibility(View.VISIBLE);
        }
    }

    /** Renders the parser's preserved <i>/<b>/<u> markers as spans. */
    private CharSequence renderCueText(String raw) {
        if (raw == null) return "";
        if (!AppSettings.embeddedStyles(this)) {
            // Embedded styles off (3.4): the markers the parser kept
            // are dropped, so the cue shows as plain text.
            return raw.replaceAll("<[^>]+>", "");
        }
        if (!raw.contains("<")) return raw;
        SpannableStringBuilder out = new SpannableStringBuilder();
        int italicStart = -1;
        int boldStart = -1;
        int underStart = -1;
        int i = 0;
        while (i < raw.length()) {
            if (raw.startsWith("<i>", i)) {
                if (italicStart < 0) italicStart = out.length();
                i += 3;
            } else if (raw.startsWith("</i>", i)) {
                if (italicStart >= 0) {
                    out.setSpan(new StyleSpan(Typeface.ITALIC), italicStart,
                            out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    italicStart = -1;
                }
                i += 4;
            } else if (raw.startsWith("<b>", i)) {
                if (boldStart < 0) boldStart = out.length();
                i += 3;
            } else if (raw.startsWith("</b>", i)) {
                if (boldStart >= 0) {
                    out.setSpan(new StyleSpan(Typeface.BOLD), boldStart,
                            out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    boldStart = -1;
                }
                i += 4;
            } else if (raw.startsWith("<u>", i)) {
                if (underStart < 0) underStart = out.length();
                i += 3;
            } else if (raw.startsWith("</u>", i)) {
                if (underStart >= 0) {
                    out.setSpan(new UnderlineSpan(), underStart,
                            out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    underStart = -1;
                }
                i += 4;
            } else {
                out.append(raw.charAt(i));
                i++;
            }
        }
        if (italicStart >= 0) {
            out.setSpan(new StyleSpan(Typeface.ITALIC), italicStart,
                    out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (boldStart >= 0) {
            out.setSpan(new StyleSpan(Typeface.BOLD), boldStart,
                    out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (underStart >= 0) {
            out.setSpan(new UnderlineSpan(), underStart,
                    out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return out;
    }

    private void applySubtitleStyle() {
        if (subtitleText == null) return;
        // One typeface for both rendering paths: external files and
        // embedded timed text both land on this TextView. Bold
        // (3.4) composes with the imported font: the style flag
        // rides on whichever typeface is in force.
        Typeface base = AppSettings.subTypeface(this);
        subtitleText.setTypeface(base, AppSettings.subBold(this)
                ? Typeface.BOLD : Typeface.NORMAL);
        subtitleText.setTextSize(AppSettings.subSizeSp(this));
        subtitleText.setTextColor(AppSettings.subColorValue(this));
        // Subtitle background (3.4) is the master switch over the
        // background style choice (None / Translucent / Solid).
        subtitleText.setBackgroundColor(AppSettings.subBgOn(this)
                ? AppSettings.subBgValue(this) : 0x00000000);
        float d = getResources().getDisplayMetrics().density;
        int padH = Math.round(10 * d);
        int padV = Math.round(4 * d);
        subtitleText.setPadding(padH, padV, padH, padV);
        subtitleText.setShadowLayer(3f, 0f, 1.5f, 0xCC000000);
        applySubtitleOffset();
    }

    /**
     * Positions the subtitle line: the layout's base bottom margin
     * plus the dragged offset (2.9), stored as a percent of the
     * player height in AppSettings. Positive moves the line up.
     */
    private void applySubtitleOffset() {
        if (subtitleText == null) return;
        FrameLayout.LayoutParams lp =
                (FrameLayout.LayoutParams) subtitleText.getLayoutParams();
        float d = getResources().getDisplayMetrics().density;
        // 3.4: the bottom block is the time row + seek bar + the
        // six-icon row; 128dp clears it with a small gap.
        int base = Math.round(128f * d);
        int h = videoContainer != null ? videoContainer.getHeight() : 0;
        if (h <= 0) {
            // Not laid out yet: keep the base margin; onCreate's
            // style apply runs again via the container post below.
            lp.bottomMargin = base;
            subtitleText.setLayoutParams(lp);
            if (videoContainer != null) {
                videoContainer.post(this::applySubtitleOffset);
            }
            return;
        }
        int shift = Math.round(
                AppSettings.subOffsetPct(this) / 100f * h);
        int margin = base + shift;
        int max = Math.round(h * 0.8f);
        if (margin < Math.round(8f * d)) margin = Math.round(8f * d);
        if (margin > max) margin = max;
        if (lp.bottomMargin != margin) {
            lp.bottomMargin = margin;
            subtitleText.setLayoutParams(lp);
        }
    }

    /**
     * "Drag subtitle to reposition" (2.9): with the switch on and a
     * subtitle actually showing, dragging the subtitle line up or
     * down rewrites the stored offset the renderer uses. The listener
     * only claims touches while a subtitle is visible, so the video
     * tap gestures underneath are untouched the rest of the time.
     */
    private void setupSubtitleDrag() {
        final float[] dragStartY = new float[1];
        final float[] dragStartPct = new float[1];
        final boolean[] dragging = new boolean[1];
        subtitleText.setOnTouchListener((v, event) -> {
            if (!AppSettings.playerBool(this, AppSettings.PS_GEST_SUB_DRAG)
                    || subtitleText.getVisibility() != View.VISIBLE
                    || locked) {
                return false;
            }
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    dragStartY[0] = event.getRawY();
                    dragStartPct[0] = AppSettings.subOffsetPct(this);
                    dragging[0] = false;
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float dy = event.getRawY() - dragStartY[0];
                    if (Math.abs(dy) > touchSlop) dragging[0] = true;
                    if (dragging[0]) {
                        int h = videoContainer != null
                                ? videoContainer.getHeight() : 0;
                        if (h > 0) {
                            // Dragging up (dy negative) raises the line.
                            AppSettings.setSubOffsetPct(this,
                                    dragStartPct[0] - dy * 100f / h);
                            applySubtitleOffset();
                        }
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    return true;
                default:
                    return false;
            }
        });
    }

    // -- Subtitle settings --

    private interface IntChoice {
        void pick(int value);
    }

    private void pickSubSetting(String title, String[] labels, int checked,
                                IntChoice choice) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    choice.pick(which);
                    dialog.dismiss();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Bottom / Top / Custom, from the stored vertical offset. */
    private String subPositionLabel() {
        float pct = AppSettings.subOffsetPct(this);
        if (pct <= 1f) return "Bottom";
        if (pct >= 55f) return "Top";
        return "Custom";
    }

    private void showSubtitleSettings() {
        String fontName = AppSettings.subFontName(this);
        String[] rows = {
                "Text size: " + AppSettings.SUB_SIZE_LABELS[AppSettings.subSize(this)],
                "Text color: " + AppSettings.SUB_COLOR_LABELS[AppSettings.subColor(this)],
                "Background: " + AppSettings.SUB_BG_LABELS[AppSettings.subBg(this)],
                "Delay: " + formatDelay(AppSettings.subDelayMs(this)),
                "Position: " + subPositionLabel(),
                "Font: " + (fontName == null ? "Default" : fontName)
        };
        new AlertDialog.Builder(this)
                .setTitle("Subtitle settings")
                .setItems(rows, (dialog, which) -> {
                    if (which == 0) {
                        pickSubSetting("Text size", AppSettings.SUB_SIZE_LABELS,
                                AppSettings.subSize(this), v -> {
                                    AppSettings.setSubSize(PlayerActivity.this, v);
                                    applySubtitleStyle();
                                });
                    } else if (which == 1) {
                        pickSubSetting("Text color", AppSettings.SUB_COLOR_LABELS,
                                AppSettings.subColor(this), v -> {
                                    AppSettings.setSubColor(PlayerActivity.this, v);
                                    applySubtitleStyle();
                                });
                    } else if (which == 2) {
                        pickSubSetting("Background", AppSettings.SUB_BG_LABELS,
                                AppSettings.subBg(this), v -> {
                                    AppSettings.setSubBg(PlayerActivity.this, v);
                                    applySubtitleStyle();
                                });
                    } else if (which == 3) {
                        showSubDelayDialog();
                    } else if (which == 4) {
                        // Position rides the existing drag offset:
                        // Bottom is the default line, Top parks it
                        // near the top of the video.
                        pickSubSetting("Position",
                                new String[]{"Bottom", "Top"},
                                "Top".equals(subPositionLabel()) ? 1 : 0,
                                v -> {
                                    AppSettings.setSubOffsetPct(
                                            PlayerActivity.this,
                                            v == 1 ? 65f : 0f);
                                    applySubtitleStyle();
                                });
                    } else {
                        showFontDialog();
                    }
                })
                .setNegativeButton("Back", null)
                .show();
        scheduleHide();
    }

    private void showSubDelayDialog() {
        int step = 500;
        int count = (2 * AppSettings.SUB_DELAY_MAX_MS) / step + 1;
        String[] labels = new String[count];
        for (int i = 0; i < count; i++) {
            labels[i] = formatDelay(i * step - AppSettings.SUB_DELAY_MAX_MS);
        }
        int checked = (AppSettings.subDelayMs(this)
                + AppSettings.SUB_DELAY_MAX_MS) / step;
        new AlertDialog.Builder(this)
                .setTitle("Subtitle delay")
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    AppSettings.setSubDelayMs(PlayerActivity.this,
                            which * step - AppSettings.SUB_DELAY_MAX_MS);
                    lastCueIndex = -1; // re-render with the new timing
                    if (vlcMode && vlc != null) {
                        // Same value, VLC's own delay API (3.1).
                        vlc.setSpuDelay(AppSettings.subDelayMs(
                                PlayerActivity.this) * 1000L);
                    }
                    dialog.dismiss();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /**
     * Audio delay picker (3.1, VLC mode only — the framework
     * MediaPlayer exposes no audio-delay API): −2s…+2s in 0.1s
     * steps, applied live via LibVLC's setAudioDelay, persisted
     * per-app. "0.0s" is the reset.
     */
    private void showAudioDelayDialog() {
        int step = 100;
        int count = (2 * AppSettings.AUDIO_DELAY_MAX_MS) / step + 1;
        String[] labels = new String[count];
        for (int i = 0; i < count; i++) {
            labels[i] = formatDelay(i * step - AppSettings.AUDIO_DELAY_MAX_MS);
        }
        int checked = (AppSettings.audioDelayMs(this)
                + AppSettings.AUDIO_DELAY_MAX_MS) / step;
        new AlertDialog.Builder(this)
                .setTitle("Audio delay")
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    int ms = which * step - AppSettings.AUDIO_DELAY_MAX_MS;
                    AppSettings.setAudioDelayMs(PlayerActivity.this, ms);
                    if (vlc != null) vlc.setAudioDelay(ms * 1000L);
                    dialog.dismiss();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** "+0.5s" / "-1.0s" / "0.0s" — positive means subtitles come later. */
    private static String formatDelay(int ms) {
        if (ms == 0) return "0.0s";
        return String.format(Locale.US, "%+.1fs", ms / 1000.0f);
    }

    /** Sheet-row summary for the video filters: "Default" or "B · C · S". */
    private String filtersSummary() {
        if (AppSettings.filtersAtDefault(this)) return "Default";
        return AppSettings.filterBrightnessPct(this) + "% · "
                + AppSettings.filterContrastPct(this) + "% · "
                + AppSettings.filterSaturationPct(this) + "%";
    }

    /**
     * Video filters dialog (3.2, VLC mode only): brightness /
     * contrast / saturation sliders for the LibVLC adjust filter,
     * shown as percents of the neutral value (100%). Values persist
     * per-app as they are dragged; a released slider applies at once
     * — by reloading the running media at the current position, the
     * same mechanism as the subtitle style change. Reset returns
     * all three to 100%, which takes the filter out of the chain.
     */
    private void showVideoFiltersDialog() {
        final String[] names = {"Brightness", "Contrast", "Saturation"};
        final int[] maxPct = {AppSettings.FILTER_BRIGHTNESS_MAX_PCT,
                AppSettings.FILTER_CONTRAST_MAX_PCT,
                AppSettings.FILTER_SATURATION_MAX_PCT};
        final int[] values = {AppSettings.filterBrightnessPct(this),
                AppSettings.filterContrastPct(this),
                AppSettings.filterSaturationPct(this)};

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (18 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad / 2, pad, 0);

        final List<SeekBar> sliders = new ArrayList<>();
        final List<TextView> valueLabels = new ArrayList<>();
        for (int i = 0; i < names.length; i++) {
            final int which = i;
            TextView label = new TextView(this);
            label.setText(names[i]);
            label.setTextSize(12);
            root.addView(label);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            SeekBar slider = new SeekBar(this);
            slider.setMax(maxPct[i]);
            slider.setProgress(values[i]);
            row.addView(slider, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            TextView value = new TextView(this);
            value.setText(values[i] + "%");
            value.setMinWidth((int) (56 * getResources()
                    .getDisplayMetrics().density));
            value.setGravity(Gravity.END);
            row.addView(value);
            root.addView(row);
            sliders.add(slider);
            valueLabels.add(value);
            slider.setOnSeekBarChangeListener(
                    new SeekBar.OnSeekBarChangeListener() {
                        @Override
                        public void onProgressChanged(SeekBar sb, int p,
                                                      boolean fromUser) {
                            if (!fromUser) return;
                            setFilterPct(which, p);
                            valueLabels.get(which).setText(p + "%");
                        }

                        @Override
                        public void onStartTrackingTouch(SeekBar sb) {
                        }

                        @Override
                        public void onStopTrackingTouch(SeekBar sb) {
                            applyFiltersLive();
                        }
                    });
        }

        final Button resetBtn = new Button(this);
        resetBtn.setText("Reset to default (100%)");
        root.addView(resetBtn);
        resetBtn.setOnClickListener(v -> {
            AppSettings.resetFilters(PlayerActivity.this);
            for (int i = 0; i < sliders.size(); i++) {
                sliders.get(i).setProgress(AppSettings.FILTER_DEFAULT_PCT);
                valueLabels.get(i).setText(
                        AppSettings.FILTER_DEFAULT_PCT + "%");
            }
            applyFiltersLive();
        });

        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Video filters (VLC engine)")
                .setView(root)
                .setNegativeButton("Close", null)
                .create();
        // Refresh the sheet row's summary once the dialog closes.
        dialog.setOnDismissListener(d -> {
            if (sheetDialog != null && sheetDialog.isShowing()) {
                buildSheetRows();
            }
        });
        dialog.show();
        scheduleHide();
    }

    /** Persists one filter slider value (index 0/1/2 = B/C/S). */
    private void setFilterPct(int which, int pct) {
        switch (which) {
            case 0:
                AppSettings.setFilterBrightnessPct(this, pct);
                break;
            case 1:
                AppSettings.setFilterContrastPct(this, pct);
                break;
            default:
                AppSettings.setFilterSaturationPct(this, pct);
                break;
        }
    }

    // -- Subtitle font (2.6) --

    private void showFontDialog() {
        boolean custom = AppSettings.subFontName(this) != null;
        String[] rows = custom
                ? new String[]{"Import font…", "Use default font"}
                : new String[]{"Import font…"};
        new AlertDialog.Builder(this)
                .setTitle("Subtitle font")
                .setItems(rows, (dialog, which) -> {
                    if (which == 0) {
                        pickFontFile();
                    } else {
                        AppSettings.clearSubFont(PlayerActivity.this);
                        applySubtitleStyle();
                        Toast.makeText(PlayerActivity.this,
                                "Subtitle font: Default",
                                Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Back", null)
                .show();
        scheduleHide();
    }

    private void pickFontFile() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        // Font MIME types are unreliable across devices and file
        // managers, so the filter stays permissive; the picked file is
        // validated by extension and by its font magic bytes instead.
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "font/ttf", "font/otf", "application/x-font-ttf",
                "application/x-font-opentype", "font/sfnt"});
        try {
            internalNav = true;
            startActivityForResult(intent, REQ_PICK_FONT);
        } catch (Exception e) {
            Toast.makeText(this, "No file picker available",
                    Toast.LENGTH_SHORT).show();
        }
    }


    /**
     * Imports the picked font (the copy + validation lives in
     * {@link FontImport} since 3.4, shared with Settings).
     */
    private void importFont(final Uri uri) {
        Toast.makeText(this, "Importing font\u2026", Toast.LENGTH_SHORT).show();
        FontImport.importAsync(this, uri, (name, error) -> {
            if (isFinishing() || isDestroyed()) return;
            if (error != null) {
                Toast.makeText(PlayerActivity.this,
                        "Font not imported: " + error,
                        Toast.LENGTH_LONG).show();
            } else {
                applySubtitleStyle();
                Toast.makeText(PlayerActivity.this,
                        "Subtitle font: " + name,
                        Toast.LENGTH_SHORT).show();
            }
            scheduleHide();
        });
    }

    // ------------------------------------------------------------------
    // Frame step (2.3)
    // ------------------------------------------------------------------

    /** Steps one frame while paused (seeking to the frame boundary). */
    private void frameStep(int direction) {
        if (!prepared) return;
        if (engPlaying()) {
            engPause();
            updatePlayPauseIcon();
        }
        int target = engPosition() + direction * frameStepMs();
        int dur = engDuration();
        if (target < 0) target = 0;
        if (dur > 0 && target > dur) target = dur;
        engSeekPlain(target);
        showDtIndicator(direction > 0 ? "+1 frame" : "−1 frame", target);
        scheduleHide();
    }

    /**
     * Frame duration of the current video from its capture frame rate
     * (MediaMetadataRetriever), defaulting to 1/30s. Cached per video.
     * Note the step itself is a MediaPlayer seek, so it lands on the
     * closest position the decoder can reach.
     */
    private int frameStepMs() {
        if (cachedFrameMs > 0) return cachedFrameMs;
        int ms = 33;
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            boolean hasSource = false;
            String uriStr = qIndex < qUris.size() ? qUris.get(qIndex) : null;
            if (uriStr != null && uriStr.startsWith("content://")) {
                retriever.setDataSource(this, Uri.parse(uriStr));
                hasSource = true;
            } else if (currentPath != null
                    && currentPath.startsWith("content://")) {
                retriever.setDataSource(this, Uri.parse(currentPath));
                hasSource = true;
            } else if (currentPath != null && !currentPath.startsWith("http")) {
                retriever.setDataSource(currentPath);
                hasSource = true;
            }
            if (hasSource) {
                String fps = retriever.extractMetadata(
                        MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE);
                if (fps != null) {
                    float f = Float.parseFloat(fps.trim());
                    if (f >= 1f && f <= 240f) {
                        ms = Math.max(4, Math.round(1000f / f));
                    }
                }
            }
        } catch (Exception ignored) {
            // Unreadable metadata: keep the 1/30s default.
        } finally {
            try {
                retriever.release();
            } catch (Exception ignored) {
            }
        }
        cachedFrameMs = ms;
        return ms;
    }

    // ------------------------------------------------------------------
    // Player panel (2.9): applying the sheet's switches
    // ------------------------------------------------------------------

    /**
     * True when the controls follow the Light app theme: the
     * "Player always dark mode" switch is off AND the app theme is
     * Light. (With a Dark app theme the player looks the same
     * either way.)
     */
    private boolean playerLightControls() {
        return !AppSettings.playerBool(this, AppSettings.PS_ALWAYS_DARK)
                && AppSettings.isLightTheme(this);
    }

    private int accentColorValue() {
        // 3.4: one precedence everywhere — dynamic colour, then
        // the seasonal tint, then the manual accent.
        return AppSettings.accentColorValue(this);
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    /**
     * Applies every player-panel switch that has a visible effect:
     * button visibility, glass seek-bar, white progress, icon skin
     * (dark/light glass circles) and control tinting. Called on
     * create and after every sheet toggle.
     */
    /**
     * Minimal player UI (3.4 wiring): ON hides the top-right icon
     * group (decoder badge, queue, audio, subtitles), the back
     * button and the whole bottom icon row — leaving the filename,
     * the hamburger menu, the centre transport, the time/speed row
     * and the seek bar. Every hidden control remains reachable
     * from the hamburger menu. OFF restores the panel-settings
     * visibility exactly.
     */
    private void applyMinimalUi() {
        boolean min = AppSettings.minimalUi(this);
        if (min) {
            for (View v : minimalHiddenViews) {
                if (v != null) v.setVisibility(View.GONE);
            }
            return;
        }
        for (View v : minimalHiddenViews) {
            if (v != null) v.setVisibility(View.VISIBLE);
        }
        // Prev/next and background-play answer to their own panel
        // settings as well — re-assert them.
        updatePrevNextVisibility();
        if (backgroundBtn != null) {
            backgroundBtn.setVisibility(AppSettings.playerBool(this,
                    AppSettings.PS_SHOW_BACKGROUND)
                    ? View.VISIBLE : View.GONE);
        }
    }

    private void applyPlayerPanelSettings() {
        if (prevBtn == null || seekBar == null) return;
        boolean light = playerLightControls();

        updatePrevNextVisibility();
        backgroundBtn.setVisibility(AppSettings.playerBool(this,
                AppSettings.PS_SHOW_BACKGROUND) ? View.VISIBLE : View.GONE);
        applyMinimalUi();

        // Flat layout (vc20, 100% the reference): no control on
        // the video wears a background — no scrim bands, no
        // centre pill, no accent tint; everything floats directly
        // over the video and the text carries a drop shadow for
        // legibility (XML shadow attributes). Glass survives only
        // where the panel settings ask for it (the settings sheet
        // and the glass-seekbar option below).

        if (AppSettings.playerBool(this, AppSettings.PS_GLASS_SEEKBAR)) {
            seekRow.setBackgroundResource(light
                    ? R.drawable.seekbar_glass_bg_light
                    : R.drawable.seekbar_glass_bg);
            applyGlass(seekRow, light);
            seekRow.setPadding(dp(10), dp(4), dp(10), dp(4));
        } else {
            seekRow.setBackground(null);
            seekRow.setPadding(0, 0, 0, 0);
        }
        seekBar.setProgressDrawable(getDrawable(AppSettings.playerBool(this,
                AppSettings.PS_WHITE_PROGRESS)
                ? R.drawable.seek_progress_white : R.drawable.seek_progress));
        styleSeekThumb();

        // The unlock button (shown while controls are locked) keeps
        // its glass disc — it is a lone floating affordance, not
        // part of the flat control rows.
        unlockBtn.setBackgroundResource(light
                ? R.drawable.player_btn_glass_light : R.drawable.circle_bg);
        applyGlass(unlockBtn, light);

        // Icon tint: accent when controls match the theme, dark ink
        // on the light skin, plain white otherwise. (Repeat and
        // shuffle tint themselves — their colour encodes state.)
        int tint;
        if (AppSettings.playerBool(this, AppSettings.PS_MATCH_THEME)) {
            tint = accentColorValue();
        } else if (light) {
            tint = 0xFF14282C;
        } else {
            tint = 0xFFFFFFFF;
        }
        ColorStateList tintList = ColorStateList.valueOf(tint);
        int[] tintIds = {R.id.btn_back, R.id.btn_audio,
                R.id.btn_subs, R.id.btn_more, R.id.btn_lock,
                R.id.btn_aspect, R.id.btn_rotate,
                R.id.btn_background, R.id.btn_prev, R.id.btn_next,
                R.id.btn_play_center, R.id.btn_pip,
                R.id.btn_unlock};
        for (int id : tintIds) {
            View b = findViewById(id);
            if (b instanceof ImageButton) {
                ((ImageButton) b).setImageTintList(tintList);
            }
        }
        unlockBtn.setImageTintList(tintList);
        // The centre play/pause button takes the shared tint like
        // every other glyph (vc20): plain white on the dark skin —
        // the vc19 pill's signature accent tint is gone.

        int ink = light ? 0xFF14282C : 0xFFFFFFFF;
        playerTitle.setTextColor(ink);
        timeCurrent.setTextColor(ink);
        timeTotal.setTextColor(light ? 0xB314282C : 0xB3FFFFFF);
        speedBtn.setImageTintList(ColorStateList.valueOf(
                AppSettings.playerBool(this, AppSettings.PS_MATCH_THEME)
                        ? tint : ink));
        if (decoderBtn != null) decoderBtn.setTextColor(ink);
        updateRepeatButton();
        updateShuffleButton();
        int indBg = light ? R.drawable.seek_indicator_bg_light
                : R.drawable.seek_indicator_bg;
        seekIndicator.setBackgroundResource(indBg);
        seekIndicator.setTextColor(ink);
        dtIndicator.setBackgroundResource(indBg);
        dtIndicator.setTextColor(ink);
        boostBadge.setBackgroundResource(indBg);
        boostBadge.setTextColor(ink);
        updateScreenOnFlag();
    }

    // ------------------------------------------------------------------
    // Glass recipe (3.0): one translucent fill + one hairline
    // stroke for every floating control. The Glass intensity
    // setting (Aesthetics tab) picks the alpha pair; Medium is
    // exactly the 2.9 look. Backgrounds are mutated before
    // recolouring — the XML drawables are shared resources, and
    // other screens (Shorts uses circle_bg too) keep the stock
    // colours.
    // ------------------------------------------------------------------

    private static int glassFillColor(boolean light, int intensity) {
        // Lightened one notch at every level in the 3.1 clean pass:
        // the chrome should read as a whisper over the video.
        int[] dark = {0x26000000, 0x42000000, 0x66000000};
        int[] lightT = {0x33FFFFFF, 0x52FFFFFF, 0x73FFFFFF};
        return (light ? lightT : dark)[intensity];
    }

    private static int glassStrokeColor(boolean light, int intensity) {
        int[] dark = {0x1FFFFFFF, 0x33FFFFFF, 0x4DFFFFFF};
        int[] lightT = {0x1A000000, 0x29000000, 0x3D000000};
        return (light ? lightT : dark)[intensity];
    }

    private void applyGlass(View v, boolean light) {
        if (v == null) return;
        Drawable d = v.getBackground();
        if (d == null) return;
        d = d.mutate();
        GradientDrawable g = unwrapGradient(d);
        if (g != null) {
            int inten = AppSettings.glassIntensity(this);
            g.setColor(glassFillColor(light, inten));
            g.setStroke(dp(1), glassStrokeColor(light, inten));
        }
        v.setBackground(d);
    }

    private static GradientDrawable unwrapGradient(Drawable d) {
        if (d instanceof GradientDrawable) return (GradientDrawable) d;
        if (d instanceof InsetDrawable) {
            Drawable inner = ((InsetDrawable) d).getDrawable();
            if (inner instanceof GradientDrawable) {
                return (GradientDrawable) inner;
            }
        }
        return null;
    }

    /**
     * Seek thumb: since vc24 the layout pins the periwinkle pill
     * thumb (seek_thumb_pill, a plain shape), so there is
     * nothing to recolour — the legacy accent halo/core layers
     * are no longer used and this simply re-asserts the thumb
     * drawable.
     */
    private void styleSeekThumb() {
        if (seekBar == null) return;
        Drawable t = seekBar.getThumb();
        if (t == null) return;
        t = t.mutate();
        if (t instanceof LayerDrawable) {
            LayerDrawable ld = (LayerDrawable) t;
            int acc = accentColorValue();
            Drawable halo = ld.findDrawableByLayerId(R.id.thumb_halo);
            if (halo instanceof GradientDrawable) {
                ((GradientDrawable) halo).setColor(Color.argb(0x59,
                        Color.red(acc), Color.green(acc), Color.blue(acc)));
            }
            Drawable core = ld.findDrawableByLayerId(R.id.thumb_core);
            if (core instanceof GradientDrawable) {
                ((GradientDrawable) core).setColor(acc);
            }
        }
        seekBar.setThumb(t);
    }

    /**
     * Repeat (3.0): one cycle action shared by the surfaced
     * bottom-row button and the overflow menu item. The button's
     * icon and tint always reflect the state — dim glyph when off,
     * full glyph for Repeat All, the "1" glyph for Repeat One.
     */
    private void cycleRepeat() {
        repeatMode = (repeatMode + 1) % REPEAT_NAMES.length;
        updateRepeatButton();
        updatePrevNextVisibility();
        Toast.makeText(this, "Repeat: " + REPEAT_NAMES[repeatMode],
                Toast.LENGTH_SHORT).show();
        scheduleHide();
    }

    // ------------------------------------------------------------------
    // Centre prev/next availability (vc24)
    // ------------------------------------------------------------------

    /** Mirrors playNext(): a next item exists when the queue has
     *  more than one entry and shuffle can jump, the queue
     *  continues, or Repeat All wraps to the first item. */
    private boolean hasNextItem() {
        int n = qPaths.size();
        return n > 1 && (shuffle || qIndex + 1 < n
                || repeatMode == REPEAT_ALL);
    }

    /** Mirrors playPrevious()'s queue moves (its restart-current
     *  behaviour aside): a previous item exists via shuffle
     *  history, an earlier queue entry, or a Repeat All wrap. */
    private boolean hasPrevItem() {
        int n = qPaths.size();
        return n > 1 && ((shuffle && !playHistory.isEmpty())
                || qIndex > 0 || repeatMode == REPEAT_ALL);
    }

    /**
     * vc24: previous/next flank the centre play square only when
     * the queue actually has that item — a single video shows
     * just the square, as in the reference frame. The panel
     * setting (Show previous/next buttons) still wins when off.
     */
    private void updatePrevNextVisibility() {
        if (prevBtn == null || nextBtn == null) return;
        boolean show = AppSettings.playerBool(this,
                AppSettings.PS_SHOW_PREV_NEXT);
        prevBtn.setVisibility(show && hasPrevItem()
                ? View.VISIBLE : View.GONE);
        nextBtn.setVisibility(show && hasNextItem()
                ? View.VISIBLE : View.GONE);
    }

    /** The A-B pill's state colours (vc24): periwinkle while a
     *  loop is set, soft white while only A is armed, dim when
     *  off. */
    private void updateAbPill() {
        if (abPill == null) return;
        int c = abB >= 0 ? 0xFFA9BCE8
                : abA >= 0 ? 0xFFFFFFFF : 0xB3FFFFFF;
        abPill.setTextColor(c);
        Drawable d = abPill.getCompoundDrawablesRelative()[0];
        if (d != null) d.setTint(c);
        abPill.setContentDescription(abB >= 0 ? "A-B loop on"
                : abA >= 0 ? "A-B loop: A set" : "A-B loop off");
    }

    private void updateRepeatButton() {
        if (repeatBtn == null) return;
        repeatBtn.setImageResource(repeatMode == REPEAT_ONE
                ? R.drawable.ic_repeat_one : R.drawable.ic_repeat);
        boolean light = playerLightControls();
        int tint;
        if (repeatMode == REPEAT_OFF) {
            tint = light ? 0x8A14282C : 0x8AFFFFFF;
        } else if (AppSettings.playerBool(this, AppSettings.PS_MATCH_THEME)) {
            tint = accentColorValue();
        } else {
            tint = light ? 0xFF14282C : 0xFFFFFFFF;
        }
        repeatBtn.setImageTintList(ColorStateList.valueOf(tint));
        repeatBtn.setContentDescription(
                "Repeat: " + REPEAT_NAMES[repeatMode]);
    }

    // ------------------------------------------------------------------
    // Flat-layout controls (3.4): decoder badge + engine menu,
    // queue, zoom presets, shuffle
    // ------------------------------------------------------------------

    /**
     * The badge shows the decode path actually in use: the
     * framework engine is always hardware; VLC is hardware unless
     * the running LibVLC instance was built for software decoding
     * (VlcEngine remembers the mode it was created with, so the
     * badge never claims a mode the engine is not in).
     */
    private void updateDecoderBadge() {
        if (decoderBtn == null) return;
        boolean sw = vlcMode && vlc != null
                && vlc.hwDecodeMode() == AppSettings.HW_OFF;
        decoderBtn.setText(sw ? "SW" : "HW");
        decoderBtn.setContentDescription(sw
                ? "Software decoding (VLC engine). Tap to change engine"
                : "Hardware decoding. Tap to change engine");
    }

    /** The badge's menu: the three real decode paths, switched live. */
    private void showDecoderMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(0, 1, 0, "Framework engine");
        menu.getMenu().add(0, 2, 0, "VLC \u2014 hardware decoding");
        menu.getMenu().add(0, 3, 0, "VLC \u2014 software decoding");
        menu.setOnMenuItemClickListener(item -> {
            int pos = engPosition();
            switch (item.getItemId()) {
                case 1:
                    if (vlcMode) {
                        switchToFrameworkEngine(pos);
                    } else {
                        Toast.makeText(this,
                                "Already using the framework engine",
                                Toast.LENGTH_SHORT).show();
                    }
                    break;
                case 2:
                    AppSettings.setHwDecode(this, AppSettings.HW_ON);
                    switchToVlcDecoding(pos);
                    break;
                case 3:
                    AppSettings.setHwDecode(this, AppSettings.HW_OFF);
                    switchToVlcDecoding(pos);
                    break;
                default:
                    break;
            }
            scheduleHide();
            return true;
        });
        menu.show();
        scheduleHide();
    }

    /**
     * (Re)starts the current item in VLC with the Hardware decoding
     * setting as just chosen. The decode mode is a LibVLC-instance
     * property, so a running VLC engine is rebuilt; from the
     * framework engine this is the normal engine switch.
     */
    private void switchToVlcDecoding(int pos) {
        if (vlcMode) {
            vlcRecreatePending = true;
            teardownVlc(); // releases the instance because of the flag
            startVlcPlayback(qIndex, pos);
        } else {
            switchToVlcEngine(pos);
        }
        updateDecoderBadge();
    }

    /**
     * Hands the current item back to the framework engine at the
     * same position. The preflight check is deliberately skipped —
     * the user explicitly chose this engine; if the file truly
     * cannot play there, the error listener switches back to VLC
     * exactly as it does for a first framework attempt.
     */
    private void switchToFrameworkEngine(int pos) {
        teardownVlc();
        startPosOverride = pos;
        prepared = false;
        videoView.setVideoURI(Uri.parse(qUris.get(qIndex)));
        updateDecoderBadge();
        scheduleHide();
    }

    /** Queue button: the play queue, current item marked; tap jumps. */
    private void showQueueDialog() {
        if (qTitles.isEmpty()) return;
        String[] labels = new String[qTitles.size()];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = (i == qIndex ? "\u25B6 " : "") + qTitles.get(i);
        }
        new AlertDialog.Builder(this)
                .setTitle("Play queue")
                .setItems(labels, (dialog, which) -> {
                    if (which != qIndex) goTo(which);
                })
                .setNegativeButton("Close", null)
                .show();
        scheduleHide();
    }

    private static final float[] ZOOM_PRESETS = {1f, 1.25f, 1.5f, 2f};

    /** Zoom button: cycles the preset zoom levels, centred. */
    private void cycleZoom() {
        float next = ZOOM_PRESETS[0];
        for (float p : ZOOM_PRESETS) {
            if (p > zoomScale + 0.01f) {
                next = p;
                break;
            }
        }
        if (next <= 1f) {
            resetZoom();
        } else {
            zoomScale = next;
            panX = 0f;
            panY = 0f;
            applyAspect();
        }
        Toast.makeText(this, "Zoom " + Math.round(next * 100) + "%",
                Toast.LENGTH_SHORT).show();
        scheduleHide();
    }

    /** Shuffle toggle: the same queue shuffle as the menu item. */
    private void toggleShuffle() {
        shuffle = !shuffle;
        if (!shuffle) playHistory.clear();
        updateShuffleButton();
        updatePrevNextVisibility();
        Toast.makeText(this, shuffle ? "Shuffle on" : "Shuffle off",
                Toast.LENGTH_SHORT).show();
        scheduleHide();
    }

    /** Shuffle state in the button's tint, mirroring Repeat. */
    private void updateShuffleButton() {
        if (shuffleBtn == null) return;
        boolean light = playerLightControls();
        int tint;
        if (shuffle) {
            tint = AppSettings.playerBool(this, AppSettings.PS_MATCH_THEME)
                    ? accentColorValue()
                    : light ? 0xFF14282C : 0xFFFFFFFF;
        } else {
            tint = light ? 0x8A14282C : 0x8AFFFFFF;
        }
        shuffleBtn.setImageTintList(ColorStateList.valueOf(tint));
        shuffleBtn.setContentDescription(
                shuffle ? "Shuffle on" : "Shuffle off");
    }

    // ------------------------------------------------------------------
    // Preferred track languages (3.4)
    // ------------------------------------------------------------------

    /**
     * Framework pass, run once per item from onPrepared: when a
     * preferred language is set and no per-video memory chose a
     * track, the first track whose language matches is selected.
     * Track languages here are ISO codes from the file itself.
     */
    private void applyPreferredLanguagesFramework(MediaPlayer mp) {
        String wantAudio = AppSettings.prefAudioLang(this);
        if (wantAudio != null && !wantAudio.isEmpty()
                && pendingAudioTrack < 0) {
            try {
                MediaPlayer.TrackInfo[] infos = mp.getTrackInfo();
                if (infos != null) {
                    for (int i = 0; i < infos.length; i++) {
                        if (infos[i].getTrackType()
                                == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO
                                && AppSettings.langMatches(
                                        infos[i].getLanguage(), wantAudio)) {
                            mp.selectTrack(i);
                            break;
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }
        String wantSub = AppSettings.prefSubLang(this);
        if (wantSub != null && !wantSub.isEmpty()
                && pendingSubUri == null && pendingSubTrack == -2
                && sidecarSource() == null) {
            // No remembered track, no external file and no sidecar:
            // the embedded timed-text tracks are the only candidates.
            try {
                MediaPlayer.TrackInfo[] infos = mp.getTrackInfo();
                if (infos != null) {
                    for (int i = 0; i < infos.length; i++) {
                        if (infos[i].getTrackType()
                                == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_TIMEDTEXT
                                && AppSettings.langMatches(
                                        infos[i].getLanguage(), wantSub)) {
                            mp.selectTrack(i);
                            embeddedSubActive = true;
                            break;
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }
    }

    /**
     * VLC pass, run from the engine's onPlaying: same rule as the
     * framework pass. VLC exposes only track display names (which
     * usually carry the language, e.g. "Hindi"), so matching is by
     * name/code through AppSettings.langMatches.
     */
    private void applyPreferredLanguagesVlc() {
        if (vlc == null || vlcLangApplied) return;
        vlcLangApplied = true;
        String wantAudio = AppSettings.prefAudioLang(this);
        if (wantAudio != null && !wantAudio.isEmpty()) {
            org.videolan.libvlc.MediaPlayer.TrackDescription[] tracks =
                    vlc.getAudioTracks();
            if (tracks != null) {
                for (org.videolan.libvlc.MediaPlayer.TrackDescription t
                        : tracks) {
                    if (t.id >= 0 && AppSettings.langMatches(
                            t.name, wantAudio)) {
                        vlc.setAudioTrack(t.id);
                        break;
                    }
                }
            }
        }
        String wantSub = AppSettings.prefSubLang(this);
        if (wantSub != null && !wantSub.isEmpty()
                && vlcExtSubPath == null) {
            org.videolan.libvlc.MediaPlayer.TrackDescription[] spu =
                    vlc.getSpuTracks();
            if (spu != null) {
                for (org.videolan.libvlc.MediaPlayer.TrackDescription t
                        : spu) {
                    if (t.id >= 0 && AppSettings.langMatches(
                            t.name, wantSub)) {
                        vlc.setSpuTrack(t.id);
                        break;
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // Player settings sheet (2.9)
    // ------------------------------------------------------------------

    private static final int SHEET_TAB_CONTROLS = 0;
    private static final int SHEET_TAB_GESTURES = 1;
    private static final int SHEET_TAB_INTERACTION = 2;
    private static final int SHEET_TAB_AESTHETICS = 3;
    private static final String[] SHEET_TAB_NAMES =
            {"Controls", "Gestures", "Interaction", "Aesthetics"};
    private static final int[] SHEET_TAB_ICONS = {
            R.drawable.ic_tab_controls, R.drawable.ic_tab_gestures,
            R.drawable.ic_tab_interaction, R.drawable.ic_tab_aesthetics};

    private Dialog sheetDialog;
    private LinearLayout sheetRows;
    private int sheetTab = SHEET_TAB_CONTROLS;
    private boolean sheetLight;
    private int sheetInk;
    private int sheetSub;
    private final TextView[] sheetTabLabels = new TextView[4];
    private final ImageView[] sheetTabIcons = new ImageView[4];
    private final View[] sheetTabUnderlines = new View[4];

    /**
     * The sheet joins the glass system (3.0): its fill is nearly
     * opaque by design (text must stay readable), and the Glass
     * intensity setting scales its fill/stroke alphas around that
     * base — Soft is the most translucent, Strong fully opaque.
     */
    private void styleSheetGlass(View root) {
        Drawable d = root.getBackground();
        if (d == null) return;
        d = d.mutate();
        if (d instanceof GradientDrawable) {
            GradientDrawable g = (GradientDrawable) d;
            int inten = AppSettings.glassIntensity(this);
            int fillA = (sheetLight
                    ? new int[]{0xE0, 0xFA, 0xFF}
                    : new int[]{0xD9, 0xF2, 0xFF})[inten];
            int strokeA = (sheetLight
                    ? new int[]{0x1A, 0x26, 0x40}
                    : new int[]{0x26, 0x38, 0x59})[inten];
            int fillRgb = sheetLight ? 0xFFFFFF : 0x1C2B30;
            int strokeRgb = sheetLight ? 0x000000 : 0xFFFFFF;
            g.setColor(Color.argb(fillA, Color.red(fillRgb),
                    Color.green(fillRgb), Color.blue(fillRgb)));
            g.setStroke(dp(1), Color.argb(strokeA, Color.red(strokeRgb),
                    Color.green(strokeRgb), Color.blue(strokeRgb)));
        }
        root.setBackground(d);
    }

    private void showPlayerSettingsSheet() {
        handler.removeCallbacks(hideRunnable);
        sheetLight = playerLightControls();
        sheetInk = sheetLight ? 0xFF14282C : 0xFFFFFFFF;
        sheetSub = sheetLight ? 0xFF5C7478 : 0xFF9FB8BA;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundResource(sheetLight
                ? R.drawable.player_sheet_bg_light : R.drawable.player_sheet_bg);
        styleSheetGlass(root);
        root.setPadding(dp(20), dp(10), dp(20), dp(14));

        // Drag handle (dragging it down dismisses the sheet).
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setGravity(Gravity.CENTER_HORIZONTAL);
        View handle = new View(this);
        android.graphics.drawable.GradientDrawable handleBg =
                new android.graphics.drawable.GradientDrawable();
        handleBg.setCornerRadius(dp(2));
        handleBg.setColor(sheetLight ? 0x40000000 : 0x4DFFFFFF);
        handle.setBackground(handleBg);
        LinearLayout.LayoutParams handleLp = new LinearLayout.LayoutParams(dp(40), dp(4));
        handleLp.bottomMargin = dp(10);
        header.addView(handle, handleLp);
        TextView title = new TextView(this);
        title.setText("Player settings");
        title.setTextColor(sheetInk);
        title.setTextSize(17);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        header.addView(title, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        root.addView(header);
        attachSheetDrag(header, root);

        // Tab bar: icon + label, selected tab underlined (reference).
        LinearLayout tabBar = new LinearLayout(this);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams tabBarLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        tabBarLp.topMargin = dp(12);
        tabBarLp.bottomMargin = dp(4);
        root.addView(tabBar, tabBarLp);
        for (int i = 0; i < SHEET_TAB_NAMES.length; i++) {
            final int tab = i;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER_HORIZONTAL);
            item.setPadding(0, dp(6), 0, 0);
            item.setClickable(true);
            ImageView icon = new ImageView(this);
            icon.setImageResource(SHEET_TAB_ICONS[i]);
            item.addView(icon, new LinearLayout.LayoutParams(dp(22), dp(22)));
            TextView label = new TextView(this);
            label.setText(SHEET_TAB_NAMES[i]);
            label.setTextSize(12);
            LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            labelLp.topMargin = dp(3);
            item.addView(label, labelLp);
            View underline = new View(this);
            LinearLayout.LayoutParams underLp = new LinearLayout.LayoutParams(dp(30), dp(2));
            underLp.topMargin = dp(6);
            item.addView(underline, underLp);
            sheetTabIcons[i] = icon;
            sheetTabLabels[i] = label;
            sheetTabUnderlines[i] = underline;
            item.setOnClickListener(v -> selectSheetTab(tab));
            tabBar.addView(item, new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }

        ScrollView scroll = new ScrollView(this);
        int maxH = Math.round(getResources().getDisplayMetrics().heightPixels * 0.52f);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, maxH);
        sheetRows = new LinearLayout(this);
        sheetRows.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(sheetRows);
        root.addView(scroll, scrollLp);

        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(root);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(
                    Color.TRANSPARENT));
            // Real backdrop blur (3.0): on Android 12+ the sheet's
            // window blurs the video behind it. This is the one
            // place framework APIs can honestly blur — the floating
            // controls sit over a SurfaceView inside our own window,
            // where no backdrop blur exists. Devices with
            // cross-window blur disabled simply keep the fake glass.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                w.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
                WindowManager.LayoutParams lp = w.getAttributes();
                lp.setBlurBehindRadius(dp(24));
                w.setAttributes(lp);
            }
        }
        sheetDialog = dialog;
        selectSheetTab(sheetTab);
        dialog.setOnDismissListener(d -> {
            if (sheetDialog == dialog) sheetDialog = null;
            if (!isFinishing()) scheduleHide();
        });
        dialog.show();
    }

    /** Dragging the sheet's header downward dismisses it. */
    private void attachSheetDrag(View header, final View sheetRoot) {
        final float[] startY = new float[1];
        final float[] dy = new float[1];
        header.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    startY[0] = event.getRawY();
                    dy[0] = 0f;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    dy[0] = Math.max(0f, event.getRawY() - startY[0]);
                    sheetRoot.setTranslationY(dy[0]);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (dy[0] > dp(64) && sheetDialog != null) {
                        sheetDialog.dismiss();
                    } else {
                        sheetRoot.animate().translationY(0f)
                                .setDuration(150).start();
                    }
                    return true;
                default:
                    return false;
            }
        });
    }

    private void selectSheetTab(int tab) {
        sheetTab = tab;
        for (int i = 0; i < SHEET_TAB_NAMES.length; i++) {
            boolean selected = i == tab;
            sheetTabLabels[i].setTextColor(selected ? sheetInk : sheetSub);
            sheetTabLabels[i].setTypeface(selected
                    ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            sheetTabIcons[i].setImageTintList(ColorStateList.valueOf(
                    selected ? sheetInk : sheetSub));
            sheetTabUnderlines[i].setBackgroundColor(selected
                    ? accentColorValue() : Color.TRANSPARENT);
        }
        buildSheetRows();
    }

    private void buildSheetRows() {
        if (sheetRows == null) return;
        sheetRows.removeAllViews();
        switch (sheetTab) {
            case SHEET_TAB_CONTROLS: buildControlsRows(); break;
            case SHEET_TAB_GESTURES: buildGesturesRows(); break;
            case SHEET_TAB_INTERACTION: buildInteractionRows(); break;
            default: buildAestheticsRows(); break;
        }
    }

    // -- Row builders --

    private void addToggleRow(String title, String subtitle,
                              java.util.function.Supplier<Boolean> getter,
                              java.util.function.Consumer<Boolean> setter,
                              boolean enabled) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(10), 0, dp(10));
        if (!enabled) row.setAlpha(0.45f);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(sheetInk);
        t.setTextSize(15);
        texts.addView(t);
        if (subtitle != null) {
            TextView s = new TextView(this);
            s.setText(subtitle);
            s.setTextColor(sheetSub);
            s.setTextSize(12.5f);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            sLp.topMargin = dp(2);
            texts.addView(s, sLp);
        }
        row.addView(texts, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(makeToggle(getter.get(), enabled, on -> {
            setter.accept(on);
            if (sheetTab == SHEET_TAB_INTERACTION) {
                // The ripple row's enabled state follows "circular".
                buildSheetRows();
            }
        }));
        sheetRows.addView(row);
        addSheetDivider();
    }

    /** A sheet row wired straight to one AppSettings PS_* switch. */
    private void addPsRow(String title, String subtitle, final String key) {
        addToggleRow(title, subtitle,
                () -> AppSettings.playerBool(this, key),
                on -> {
                    AppSettings.setPlayerBool(this, key, on);
                    applyPlayerPanelSettings();
                }, true);
    }

    /**
     * A sheet row with a segmented choice (3.0, used by the Glass
     * intensity setting): one pill per option, the current choice
     * filled with the accent colour.
     */
    private void addChoiceRow(String title, String subtitle,
                              String[] options, int current,
                              java.util.function.IntConsumer onPick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, dp(10), 0, dp(10));
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(sheetInk);
        t.setTextSize(15);
        row.addView(t);
        if (subtitle != null) {
            TextView s = new TextView(this);
            s.setText(subtitle);
            s.setTextColor(sheetSub);
            s.setTextSize(12.5f);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            sLp.topMargin = dp(2);
            row.addView(s, sLp);
        }
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams chipsLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        chipsLp.topMargin = dp(10);
        row.addView(chips, chipsLp);
        for (int i = 0; i < options.length; i++) {
            final int idx = i;
            boolean selected = i == current;
            TextView chip = new TextView(this);
            chip.setText(options[i]);
            chip.setGravity(Gravity.CENTER);
            chip.setTextSize(13);
            chip.setPadding(0, dp(8), 0, dp(8));
            android.graphics.drawable.GradientDrawable bg =
                    new android.graphics.drawable.GradientDrawable();
            bg.setCornerRadius(dp(16));
            if (selected) {
                bg.setColor(accentColorValue());
                chip.setTextColor(0xFFFFFFFF);
                chip.setTypeface(Typeface.DEFAULT_BOLD);
            } else {
                bg.setColor(Color.TRANSPARENT);
                bg.setStroke(dp(1), sheetSub);
                chip.setTextColor(sheetSub);
            }
            chip.setBackground(bg);
            chip.setClickable(true);
            chip.setOnClickListener(v -> onPick.accept(idx));
            LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) chipLp.setMarginStart(dp(8));
            chips.addView(chip, chipLp);
        }
        sheetRows.addView(row);
        addSheetDivider();
    }

    private void addActionRow(int iconRes, String title, String value,
                              final Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(12), 0, dp(12));
        row.setClickable(true);
        ImageView icon = new ImageView(this);
        icon.setImageResource(iconRes);
        icon.setImageTintList(ColorStateList.valueOf(sheetInk));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(22), dp(22));
        iconLp.setMarginEnd(dp(12));
        row.addView(icon, iconLp);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(sheetInk);
        t.setTextSize(15);
        row.addView(t, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        if (value != null && !value.isEmpty()) {
            TextView v = new TextView(this);
            v.setText(value);
            v.setTextColor(sheetSub);
            v.setTextSize(13);
            row.addView(v);
        }
        row.setOnClickListener(view -> {
            if (sheetDialog != null) sheetDialog.dismiss();
            action.run();
        });
        sheetRows.addView(row);
        addSheetDivider();
    }

    private void addSheetDivider() {
        View div = new View(this);
        div.setBackgroundColor(sheetLight ? 0x1A000000 : 0x1AFFFFFF);
        sheetRows.addView(div, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 1));
    }

    /**
     * The reference-style pill toggle: white pill with a dark ✓ knob
     * when on, outlined pill with a grey ✕ knob when off (colours
     * invert on the light sheet skin).
     */
    private View makeToggle(boolean on, boolean enabled,
                            java.util.function.Consumer<Boolean> onFlip) {
        FrameLayout pill = new FrameLayout(this);
        pill.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(28)));
        final TextView knob = new TextView(this);
        knob.setGravity(Gravity.CENTER);
        knob.setTextSize(11);
        knob.setTypeface(Typeface.DEFAULT_BOLD);
        FrameLayout.LayoutParams knobLp = new FrameLayout.LayoutParams(dp(22), dp(22));
        knobLp.leftMargin = dp(3);
        knobLp.rightMargin = dp(3);
        knobLp.topMargin = dp(3);
        pill.addView(knob, knobLp);
        final boolean[] state = {on};
        styleToggle(pill, knob, on);
        if (enabled) {
            pill.setClickable(true);
            pill.setOnClickListener(v -> {
                state[0] = !state[0];
                styleToggle(pill, knob, state[0]);
                onFlip.accept(state[0]);
            });
        }
        return pill;
    }

    private void styleToggle(FrameLayout pill, TextView knob, boolean on) {
        android.graphics.drawable.GradientDrawable track =
                new android.graphics.drawable.GradientDrawable();
        track.setCornerRadius(dp(14));
        android.graphics.drawable.GradientDrawable knobBg =
                new android.graphics.drawable.GradientDrawable();
        knobBg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        FrameLayout.LayoutParams lp =
                (FrameLayout.LayoutParams) knob.getLayoutParams();
        if (on) {
            track.setColor(sheetLight ? 0xFF14282C : 0xFFFFFFFF);
            knobBg.setColor(sheetLight ? 0xFFFFFFFF : 0xFF1C2B30);
            knob.setText("✓");
            knob.setTextColor(sheetLight ? 0xFF14282C : 0xFFFFFFFF);
            lp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        } else {
            track.setColor(sheetLight ? 0x14000000 : 0x26FFFFFF);
            track.setStroke(1, sheetLight ? 0x40000000 : 0x59FFFFFF);
            knobBg.setColor(0xFF8A9BA0);
            knob.setText("✕");
            knob.setTextColor(0xFFFFFFFF);
            lp.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
        }
        pill.setBackground(track);
        knob.setBackground(knobBg);
        knob.setLayoutParams(lp);
    }

    // -- Tab contents --

    private void buildControlsRows() {
        addPsRow("Show previous/next buttons",
                "Show the queue previous and next buttons in the player",
                AppSettings.PS_SHOW_PREV_NEXT);
        addPsRow("Show background-play button",
                "Show the background-play button in the player's bottom row",
                AppSettings.PS_SHOW_BACKGROUND);
        addActionRow(R.drawable.ic_sleep, "Sleep timer",
                sleepMinutes > 0 ? sleepMinutes + " min" : "Off",
                this::showSleepDialog);
        addActionRow(R.drawable.ic_info, "Media info", "",
                this::showMediaInfo);
        addToggleRow("Minimal player UI",
                "Only the filename, menu, rewind/play/forward, seek bar, "
                        + "lock and speed stay on screen — everything "
                        + "else moves to the ⋮ menu",
                () -> AppSettings.minimalUi(this),
                on -> {
                    AppSettings.setMinimalUi(this, on);
                    applyMinimalUi();
                },
                true);
        // VLC engine settings (3.1): hardware decoding shapes the
        // next LibVLC instance; the audio delay exists only in VLC
        // mode (no framework API), so its row does too.
        addChoiceRow("Hardware decoding",
                "VLC engine only — Auto: system default · On: prefer the "
                        + "hardware decoder · Off: prefer software decoding",
                AppSettings.HW_LABELS,
                AppSettings.hwDecode(this),
                idx -> {
                    AppSettings.setHwDecode(this, idx);
                    invalidateVlcEngine();
                    buildSheetRows();
                });
        if (vlcMode) {
            addActionRow(R.drawable.ic_audio_track, "Audio delay",
                    formatDelay(AppSettings.audioDelayMs(this)),
                    this::showAudioDelayDialog);
            // Video filters (3.2): the LibVLC adjust filter, driven
            // through media options. VLC mode only, like the audio
            // delay — the framework engine has no equivalent.
            addActionRow(R.drawable.ic_brightness, "Video filters",
                    filtersSummary(),
                    this::showVideoFiltersDialog);
        }
    }

    private void buildGesturesRows() {
        addPsRow("Brightness gestures",
                "Swipe up or down on the left half to change brightness",
                AppSettings.PS_GEST_BRIGHTNESS);
        addPsRow("Volume gestures",
                "Swipe up or down on the right half to change volume",
                AppSettings.PS_GEST_VOLUME);
        addPsRow("Horizontal swipe to seek",
                "Swipe sideways anywhere to scrub through the video",
                AppSettings.PS_GEST_SEEK);
        addPsRow("Pinch to zoom",
                "Pinch to zoom the video up to 3×, then drag to pan",
                AppSettings.PS_GEST_PINCH);
        addPsRow("Reverse left/right double-tap",
                "Swap which side seeks forward and which seeks back",
                AppSettings.PS_GEST_REVERSE_TAP);
        addPsRow("Single tap for left/right gesture",
                "Tap once on the left or right side to seek, instead of double-tapping",
                AppSettings.PS_GEST_SINGLE_SIDES);
        addPsRow("Single tap for center gesture",
                "Single tap in the middle plays or pauses; tap near the top edge to show or hide the controls",
                AppSettings.PS_GEST_SINGLE_CENTER);
        addPsRow("Prevent seeking on accidental taps",
                "Only the seek bar can seek; tap and swipe seeking is off",
                AppSettings.PS_GEST_PREVENT_TAP_SEEK);
        addPsRow("Swipe to subtitle seek",
                "With an external subtitle file, swipe sideways along the top or bottom edge to jump between subtitle lines",
                AppSettings.PS_GEST_SUB_SWIPE);
        addPsRow("Drag subtitle to reposition",
                "Drag the subtitle text up or down to move it",
                AppSettings.PS_GEST_SUB_DRAG);
    }

    private void buildInteractionRows() {
        addToggleRow("Autoplay next video",
                "Automatically play the next video when the current one ends (same setting as the Settings tab)",
                () -> AppSettings.autoPlayNext(this),
                on -> AppSettings.setAutoPlayNext(this, on), true);
        addPsRow("Save position on quit",
                "Remember where you left off. Off: positions are not saved and videos start from the beginning",
                AppSettings.PS_SAVE_POSITION);
        addPsRow("Show seekbar when seeking",
                "Temporarily show the controls while gesture seeking",
                AppSettings.PS_SHOW_SEEKBAR_SEEKING);
        addPsRow("Show seek time",
                "Seek indicators show the target time as well as the jump size",
                AppSettings.PS_SHOW_SEEK_TIME);
        addPsRow("Show circular double tap seek",
                "Draw a circular seek overlay at the tap point",
                AppSettings.PS_CIRCULAR_DT);
        boolean circular = AppSettings.playerBool(this, AppSettings.PS_CIRCULAR_DT);
        addToggleRow("Show ripple when double tap seeking",
                "Animate the circle expanding; off shows a still ring",
                () -> AppSettings.playerBool(this, AppSettings.PS_DT_RIPPLE),
                on -> AppSettings.setPlayerBool(this,
                        AppSettings.PS_DT_RIPPLE, on),
                circular);
        addPsRow("Use precise seeking",
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                        ? "Seek to the closest frame instead of the previous keyframe"
                        : "Needs Android 8 or newer; this device uses standard seeking",
                AppSettings.PS_PRECISE_SEEK);
        addPsRow("Keep screen on when paused",
                "Prevent the screen timeout while a video is paused",
                AppSettings.PS_KEEP_SCREEN_PAUSED);
        addPsRow("Auto Picture-in-Picture",
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                        ? "Automatically enter PiP when leaving the player while a video is playing"
                        : "Needs Android 8 or newer",
                AppSettings.PS_AUTO_PIP);
    }

    private void buildAestheticsRows() {
        addPsRow("Glass seekbar background",
                "Put the seek bar inside a glass pill",
                AppSettings.PS_GLASS_SEEKBAR);
        addPsRow("White video progress bar",
                "Make the seek bar progress white instead of the accent colour",
                AppSettings.PS_WHITE_PROGRESS);
        addPsRow("Bouncy animations",
                "Seek and gesture indicators pop in with a bounce",
                AppSettings.PS_BOUNCY);
        addPsRow("Match player controls to theme",
                "Colour the player buttons with the chosen accent colour",
                AppSettings.PS_MATCH_THEME);
        addToggleRow("Player always dark mode",
                "Off: the controls follow the app's Light theme",
                () -> AppSettings.playerBool(this, AppSettings.PS_ALWAYS_DARK),
                on -> {
                    AppSettings.setPlayerBool(this,
                            AppSettings.PS_ALWAYS_DARK, on);
                    applyPlayerPanelSettings();
                    // Re-skin the open sheet to match.
                    if (sheetDialog != null) {
                        sheetDialog.dismiss();
                        showPlayerSettingsSheet();
                    }
                }, true);
        addChoiceRow("Glass intensity",
                "How strong the glass look of the player controls and this sheet is",
                AppSettings.GLASS_LABELS,
                AppSettings.glassIntensity(this),
                idx -> {
                    AppSettings.setGlassIntensity(this, idx);
                    applyPlayerPanelSettings();
                    // The sheet's own background follows the same
                    // setting: re-skin it like the dark-mode row.
                    if (sheetDialog != null) {
                        sheetDialog.dismiss();
                        showPlayerSettingsSheet();
                    }
                });
    }

    // ------------------------------------------------------------------
    // Media info (2.9): real data from MediaExtractor / retriever
    // ------------------------------------------------------------------

    private void showMediaInfo() {
        final String uriStr = qIndex < qUris.size() ? qUris.get(qIndex) : currentPath;
        final String path = currentPath;
        final String title = qIndex < qTitles.size() ? qTitles.get(qIndex) : "";
        final int vw = videoWidth;
        final int vh = videoHeight;
        final int durMs = prepared ? engDuration() : 0;
        new Thread(() -> {
            StringBuilder sb = new StringBuilder();
            String name = title;
            if (name == null || name.isEmpty()) {
                name = path != null ? path : "";
                int slash = name.lastIndexOf('/');
                if (slash >= 0 && slash + 1 < name.length()) {
                    name = name.substring(slash + 1);
                }
            }
            sb.append("File: ").append(name);

            long duration = durMs;
            long bitrate = -1;
            long size = -1;
            String fpsText = null;
            MediaMetadataRetriever retriever = new MediaMetadataRetriever();
            try {
                boolean hasSource = setRetrieverSource(retriever, uriStr, path);
                if (hasSource) {
                    String d = retriever.extractMetadata(
                            MediaMetadataRetriever.METADATA_KEY_DURATION);
                    if (d != null && duration <= 0) {
                        duration = Long.parseLong(d.trim());
                    }
                    String b = retriever.extractMetadata(
                            MediaMetadataRetriever.METADATA_KEY_BITRATE);
                    if (b != null) bitrate = Long.parseLong(b.trim());
                    String f = retriever.extractMetadata(
                            MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE);
                    if (f != null) fpsText = f.trim();
                }
            } catch (Exception ignored) {
                // Partial info is fine; what we have still shows.
            } finally {
                try {
                    retriever.release();
                } catch (Exception ignored) {
                }
            }

            String videoCodec = null;
            String audioCodec = null;
            MediaExtractor extractor = new MediaExtractor();
            try {
                boolean hasSource = setExtractorSource(extractor, uriStr, path);
                if (hasSource) {
                    for (int i = 0; i < extractor.getTrackCount(); i++) {
                        MediaFormat fmt = extractor.getTrackFormat(i);
                        String mime = fmt.containsKey(MediaFormat.KEY_MIME)
                                ? fmt.getString(MediaFormat.KEY_MIME) : null;
                        if (mime == null) continue;
                        if (mime.startsWith("video/") && videoCodec == null) {
                            videoCodec = friendlyCodec(mime);
                            if (fmt.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                                fpsText = String.valueOf(
                                        fmt.getInteger(MediaFormat.KEY_FRAME_RATE));
                            }
                        } else if (mime.startsWith("audio/") && audioCodec == null) {
                            audioCodec = friendlyCodec(mime);
                        }
                    }
                }
            } catch (Exception ignored) {
                // Streams that refuse extraction just omit codec lines.
            } finally {
                try {
                    extractor.release();
                } catch (Exception ignored) {
                }
            }

            if (path != null && !path.startsWith("http")
                    && !path.startsWith("content://")) {
                File f = new File(path);
                if (f.isFile()) size = f.length();
            } else if (uriStr != null && uriStr.startsWith("content://")) {
                Cursor c = null;
                try {
                    c = getContentResolver().query(Uri.parse(uriStr),
                            new String[]{OpenableColumns.SIZE}, null, null, null);
                    if (c != null && c.moveToFirst()) size = c.getLong(0);
                } catch (Exception ignored) {
                } finally {
                    if (c != null) c.close();
                }
            }

            if (vw > 0 && vh > 0) {
                sb.append("\nResolution: ").append(vw).append(" × ").append(vh);
            }
            if (duration > 0) {
                sb.append("\nDuration: ")
                        .append(VideoItem.formatDuration((int) duration));
            }
            if (size >= 0) {
                sb.append("\nSize: ").append(formatBytes(size));
            }
            if (videoCodec != null) {
                sb.append("\nVideo codec: ").append(videoCodec);
            }
            if (audioCodec != null) {
                sb.append("\nAudio codec: ").append(audioCodec);
            }
            if (fpsText != null) {
                sb.append("\nFrame rate: ").append(fpsText).append(" fps");
            }
            if (bitrate > 0) {
                sb.append("\nBitrate: ").append(formatBitrate(bitrate));
            }
            final String message = sb.toString();
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                new AlertDialog.Builder(PlayerActivity.this)
                        .setTitle("Media info")
                        .setMessage(message)
                        .setPositiveButton("OK", null)
                        .show();
                scheduleHide();
            });
        }, "vyron-media-info").start();
        scheduleHide();
    }

    private boolean setRetrieverSource(MediaMetadataRetriever r,
                                       String uriStr, String path) {
        try {
            if (uriStr != null && uriStr.startsWith("content://")) {
                r.setDataSource(this, Uri.parse(uriStr));
                return true;
            }
            if (path != null && path.startsWith("content://")) {
                r.setDataSource(this, Uri.parse(path));
                return true;
            }
            if (path != null) {
                r.setDataSource(path);
                return true;
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    private boolean setExtractorSource(MediaExtractor ex,
                                       String uriStr, String path) {
        try {
            if (uriStr != null && uriStr.startsWith("content://")) {
                ex.setDataSource(this, Uri.parse(uriStr), null);
                return true;
            }
            if (path != null && path.startsWith("content://")) {
                ex.setDataSource(this, Uri.parse(path), null);
                return true;
            }
            if (path != null) {
                ex.setDataSource(path);
                return true;
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    /** Short friendly codec names for the common MIME types. */
    private static String friendlyCodec(String mime) {
        switch (mime) {
            case "video/avc": return "H.264 (AVC)";
            case "video/hevc": return "H.265 (HEVC)";
            case "video/av01": return "AV1";
            case "video/x-vnd.on2.vp9": return "VP9";
            case "video/x-vnd.on2.vp8": return "VP8";
            case "video/mp4v-es": return "MPEG-4";
            case "video/3gpp": return "H.263";
            case "audio/mp4a-latm": return "AAC";
            case "audio/mpeg": return "MP3";
            case "audio/opus": return "Opus";
            case "audio/ac3": return "AC-3";
            case "audio/eac3": return "E-AC-3";
            case "audio/flac": return "FLAC";
            case "audio/x-ms-wma": return "WMA";
            case "audio/vorbis": return "Vorbis";
            case "audio/alac": return "ALAC";
            default: return mime;
        }
    }

    private static String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        String[] units = {"KB", "MB", "GB"};
        double v = bytes;
        int u = -1;
        while (v >= 1024 && u < units.length - 1) {
            v /= 1024;
            u++;
        }
        return String.format(Locale.US, "%.1f %s", v, units[u]);
    }

    private static String formatBitrate(long bitsPerSec) {
        if (bitsPerSec >= 1_000_000) {
            return String.format(Locale.US, "%.1f Mbps", bitsPerSec / 1_000_000.0);
        }
        return Math.max(1, bitsPerSec / 1000) + " kbps";
    }

    // ------------------------------------------------------------------
    // Overflow menu / speed dialog
    // ------------------------------------------------------------------

    private void showOverflow(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(0, 1, 0, "Playback speed (" + trimSpeed(currentSpeed) + "×)");
        menu.getMenu().add(0, 2, 0, "Aspect ratio (" + ASPECT_NAMES[aspectMode] + ")");
        menu.getMenu().add(0, 3, 0, "Orientation (" + ORIENT_NAMES[orientationMode] + ")");
        menu.getMenu().add(0, 4, 0, sleepMinutes > 0
                ? "Sleep timer (" + sleepMinutes + " min)" : "Sleep timer");
        menu.getMenu().add(0, 5, 0, "Repeat (" + REPEAT_NAMES[repeatMode] + ")");
        menu.getMenu().add(0, 6, 0, "Shuffle (" + (shuffle ? "On" : "Off") + ")");
        menu.getMenu().add(0, 7, 0, abLoopLabel());
        menu.getMenu().add(0, 8, 0, favCurrent ? "Remove from favorites" : "Add to favorites");
        menu.getMenu().add(0, 9, 0, "Frame step forward");
        menu.getMenu().add(0, 10, 0, "Frame step back");
        // Menu homes for the top-bar buttons (3.1 clean pass): with
        // Minimal UI on, these are the ONLY way to reach them.
        menu.getMenu().add(0, 18, 0, "Audio track…");
        menu.getMenu().add(0, 19, 0, "Subtitles…");
        // vc24: the play queue's button left the top pill — its
        // home is this menu now.
        menu.getMenu().add(0, 21, 0, "Play queue");
        menu.getMenu().add(0, 20, 0, "Picture-in-picture");
        if (zoomScale > 1f) {
            menu.getMenu().add(0, 11, 0,
                    "Zoom (" + Math.round(zoomScale * 100f) + "%) — reset");
        }
        // vc24: the zoom button left the bottom row — cycling
        // the zoom steps lives here (reset stays item 11).
        menu.getMenu().add(0, 22, 0, "Zoom");
        menu.getMenu().add(0, 12, 0, "Play in background (audio only)");
        menu.getMenu().add(0, 13, 0, "Player settings…");
        menu.getMenu().add(0, 14, 0, "Media info");
        if (!vlcMode) {
            // Manual engine override (3.1): makes the VLC-only
            // controls reachable for any file.
            menu.getMenu().add(0, 15, 0, "Play with VLC engine");
        }
        menu.getMenu().add(0, 16, 0, "Equalizer");
        // Popup (3.1): framework playback hands the session to the
        // floating popup over the library; VLC playback uses the
        // system picture-in-picture window instead (the vout cannot
        // be re-parented into another activity's surface).
        menu.getMenu().add(0, 17, 0, vlcMode
                ? "Picture-in-picture" : "Popup player");
        // vc24: the vc20 right-edge chevron left the frame (it
        // cluttered the clean look) — hiding the controls is
        // this menu item now, same fadeOutControls() fade.
        menu.getMenu().add(0, 23, 0, "Hide controls");
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1:
                    showSpeedDialog();
                    return true;
                case 2:
                    cycleAspect();
                    return true;
                case 3:
                    cycleOrientation();
                    return true;
                case 4:
                    showSleepDialog();
                    return true;
                case 5:
                    cycleRepeat();
                    return true;
                case 6:
                    toggleShuffle();
                    return true;
                case 7:
                    handleAbLoop();
                    return true;
                case 8:
                    favCurrent = !favCurrent;
                    db.setFavorite(currentPath, favCurrent);
                    Toast.makeText(this, favCurrent ? "Added to favorites"
                            : "Removed from favorites", Toast.LENGTH_SHORT).show();
                    scheduleHide();
                    return true;
                case 9:
                    frameStep(1);
                    return true;
                case 10:
                    frameStep(-1);
                    return true;
                case 11:
                    resetZoom();
                    Toast.makeText(this, "Zoom reset", Toast.LENGTH_SHORT).show();
                    scheduleHide();
                    return true;
                case 12:
                    playInBackground();
                    return true;
                case 13:
                    showPlayerSettingsSheet();
                    return true;
                case 14:
                    showMediaInfo();
                    return true;
                case 15:
                    switchToVlcEngine(engPosition());
                    return true;
                case 16:
                    showEqualizerDialog();
                    return true;
                case 17:
                    if (vlcMode) {
                        enterPip();
                    } else {
                        startPopupHandoff();
                    }
                    return true;
                case 18:
                    showTrackPicker(true);
                    return true;
                case 19:
                    showSubtitleMenu();
                    return true;
                case 20:
                    enterPip();
                    return true;
                case 21:
                    showQueueDialog();
                    return true;
                case 22:
                    cycleZoom();
                    return true;
                case 23:
                    fadeOutControls();
                    return true;
                default:
                    return false;
            }
        });
        menu.show();
        scheduleHide();
    }

    private String abLoopLabel() {
        if (abA < 0) return "A-B loop: set A";
        if (abB < 0) return "A-B loop: set B";
        return "A-B loop: clear";
    }

    private static final int REQ_NOTIF_PERMISSION = 7302;

    /**
     * Hands playback to the background service (2.4): the position is
     * captured, this player pauses and finishes, and the service keeps
     * the audio going with notification controls. Background playback
     * is audio-only; reopening the video (mini player / notification)
     * reclaims it here at the same position.
     */
    private void playInBackground() {
        if (!prepared || currentPath == null) return;
        if (vlcMode) {
            // VLC mode (3.1): the background service is framework-based
            // and may not be able to play this file at all — instead the
            // vout detaches and the VLC engine keeps the audio going in
            // this activity; returning to VYRON re-attaches the video.
            startVlcBackground();
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(android.Manifest.permission
                        .POST_NOTIFICATIONS)
                        != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            // Asked once, but the handoff proceeds either way: without
            // it Android just hides the notification; the in-app mini
            // player still controls playback.
            requestPermissions(new String[]{android.Manifest.permission
                    .POST_NOTIFICATIONS}, REQ_NOTIF_PERMISSION);
        }
        if (!handOffToBackground()) return;
        videoView.pause();
        Toast.makeText(this, "Playing in background — controls are in "
                        + "the mini player and the notification",
                Toast.LENGTH_LONG).show();
        finish();
    }

    /** VLC-mode background play (3.1): detach the vout, keep audio. */
    private void startVlcBackground() {
        if (vlc == null) return;
        savePosition();
        vlc.detachViews();
        vlcDetachedBg = true;
        Toast.makeText(this, "Playing in background — reopen YREX Player to watch",
                Toast.LENGTH_LONG).show();
        moveTaskToBack(true);
    }

    /**
     * The shared handoff (2.6): captures the position and starts the
     * background service on the current queue. The caller pauses the
     * VideoView, so the audio never doubles.
     */
    private boolean handOffToBackground() {
        if (bgHandedOff || !prepared || currentPath == null) return false;
        int pos = engPosition();
        savePosition();
        PlaybackService.start(this, qPaths, qUris, qTitles, qIds,
                qIndex, pos, currentSpeed);
        // The service requests its own focus for the same audio;
        // holding ours as well would fight it (3.3).
        abandonAudioFocus();
        bgHandedOff = true;
        return true;
    }

    /**
     * Automatic handoff (2.6): with Settings → Background play ON,
     * leaving the player (Home, app switch, screen off) while a
     * video is playing continues it in the background service.
     * Skipped for picture-in-picture, for our own file pickers, and
     * when the activity is finishing (Back) — those pause as before.
     */
    /** Set while handing playback to the floating popup (3.1). */
    private boolean popupHandoff = false;

    /**
     * Popup hand-off (3.1): deposit the session in PopupSession and
     * finish back to the library, where MainActivity floats the same
     * item in its popup window at this position. The background
     * service hand-off must not fire for this exit.
     */
    private void startPopupHandoff() {
        if (!prepared || currentPath == null) {
            Toast.makeText(this, "Nothing is playing yet",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        savePosition();
        long[] ids = new long[qIds.size()];
        for (int i = 0; i < qIds.size(); i++) ids[i] = qIds.get(i);
        PopupSession.set(new ArrayList<>(qPaths), new ArrayList<>(qUris),
                new ArrayList<>(qTitles), ids, qIndex, engPosition(),
                currentSpeed, engPlaying());
        popupHandoff = true;
        finish();
    }

    private void tryAutoHandoff() {
        // The background service is framework-based (3.1): in VLC mode
        // it could not play the file, so auto-handoff does not apply.
        if (vlcMode) return;
        if (popupHandoff) return;
        if (bgHandedOff || internalNav || isFinishing()) return;
        if (!AppSettings.backgroundPlay(this)) return;
        if (!prepared || currentPath == null || videoView == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
                && isInPictureInPictureMode()) return;
        if (!videoView.isPlaying()) return;
        if (handOffToBackground()) {
            Toast.makeText(this, "Playing in background",
                    Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (popupHandoff) return;
        // "Auto Picture-in-Picture" (2.9): leaving while playing
        // shrinks to PiP instead of handing off to background audio.
        if (!bgHandedOff && prepared && engPlaying()
                && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && AppSettings.playerBool(this, AppSettings.PS_AUTO_PIP)) {
            enterPip();
            return;
        }
        // The earliest reliable "user is leaving" signal: the app is
        // still in the foreground here, so starting the foreground
        // service is always allowed.
        tryAutoHandoff();
    }

    @Override
    protected void onResume() {
        super.onResume();
        internalNav = false;
        // VLC background play (3.1): returning re-attaches the vout.
        if (vlcDetachedBg) {
            vlcDetachedBg = false;
            if (vlc != null) vlc.attachViews();
        }
        // Centre glow (3.0): resume the pulse if the controls are up.
        if (overlay != null && overlay.getVisibility() == View.VISIBLE
                && !locked) {
            startGlow();
        }
        if (!bgHandedOff) return;
        bgHandedOff = false;
        if (!PlaybackService.isActive()) {
            // The user closed background play from the notification
            // while we were away: stay paused where we are.
            return;
        }
        // Reclaim: take the service's position, stop it, and resume
        // here — the same flow as the mini-player tap.
        PlaybackService.Session s = PlaybackService.session();
        int pos = PlaybackService.currentPosition();
        int svcIndex = s != null ? s.index : qIndex;
        PlaybackService.stop(this);
        if (svcIndex != qIndex && svcIndex >= 0
                && svcIndex < qPaths.size()) {
            startPosOverride = pos;
            loadItem(svcIndex);
        } else {
            final int seekPos = pos;
            handler.post(() -> {
                if (videoView != null && prepared) {
                    if (seekPos > 0) videoView.seekTo(seekPos);
                    requestAudioFocus();
                    videoView.start();
                    updatePlayPauseIcon();
                }
            });
        }
    }

    /** Cycles the A-B loop state: set A → set B → clear. */
    private void handleAbLoop() {
        if (!prepared) return;
        int pos = engPosition();
        if (abA < 0) {
            abA = pos;
            Toast.makeText(this, "A-B loop: A set at " + VideoItem.formatDuration(abA),
                    Toast.LENGTH_SHORT).show();
        } else if (abB < 0) {
            if (pos <= abA) {
                Toast.makeText(this, "B must be after A", Toast.LENGTH_SHORT).show();
                return;
            }
            abB = pos;
            Toast.makeText(this, "A-B loop on: " + VideoItem.formatDuration(abA)
                    + " → " + VideoItem.formatDuration(abB), Toast.LENGTH_SHORT).show();
        } else {
            abA = -1;
            abB = -1;
            Toast.makeText(this, "A-B loop off", Toast.LENGTH_SHORT).show();
        }
        updateAbPill();
        scheduleHide();
    }

    private void showSleepDialog() {
        final int[] options = {0, 10, 20, 30, 60};
        String[] labels = {"Off", "10 minutes", "20 minutes", "30 minutes", "60 minutes"};
        int checked = 0;
        for (int i = 0; i < options.length; i++) {
            if (options[i] == sleepMinutes) checked = i;
        }
        new AlertDialog.Builder(this)
                .setTitle("Sleep timer")
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    setSleepTimer(options[which]);
                    dialog.dismiss();
                })
                .setNegativeButton("Cancel", null)
                .show();
        scheduleHide();
    }

    private void setSleepTimer(int minutes) {
        sleepMinutes = minutes;
        handler.removeCallbacks(sleepRunnable);
        if (minutes > 0) {
            handler.postDelayed(sleepRunnable, minutes * 60_000L);
            Toast.makeText(this, "Sleep timer: " + minutes + " min",
                    Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, "Sleep timer off", Toast.LENGTH_SHORT).show();
        }
        scheduleHide();
    }

    /**
     * Sets the speed from a picker (3.4: the speed button opens
     * showSpeedDialog): applies it live and remembers it for this
     * video, like the speed gesture does on release.
     */
    private void changeSpeed(float s) {
        currentSpeed = s;
        applySpeed();
        if (currentPath != null) {
            db.setSpeed(currentPath, currentSpeed);
        }
        scheduleHide();
    }

    private void showSpeedDialog() {
        String[] labels = new String[SPEEDS.length];
        for (int i = 0; i < SPEEDS.length; i++) {
            labels[i] = trimSpeed(SPEEDS[i]) + "×";
        }
        new AlertDialog.Builder(this)
                .setTitle("Playback speed")
                .setSingleChoiceItems(labels, speedIndexOf(currentSpeed),
                        (dialog, which) -> {
                            changeSpeed(SPEEDS[which]);
                            dialog.dismiss();
                        })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static int speedIndexOf(float speed) {
        int best = 0;
        for (int i = 0; i < SPEEDS.length; i++) {
            if (SPEEDS[i] == speed) return i;
            if (SPEEDS[i] < speed) best = i;
        }
        return best;
    }

    // ------------------------------------------------------------------
    // Persistence (VyronDb; SharedPreferences only as a legacy fallback)
    // ------------------------------------------------------------------

    private SharedPreferences getPrefs() {
        return getSharedPreferences(VyronDb.LEGACY_PREFS, MODE_PRIVATE);
    }

    private void savePosition() {
        if (!prepared || completed || currentPath == null) return;
        // "Save position on quit" (2.9): off = never write positions.
        if (!AppSettings.playerBool(this, AppSettings.PS_SAVE_POSITION)) return;
        int pos = engPosition();
        int dur = engDuration();
        if (pos > 0 && dur > 0 && pos < dur - 5000) {
            db.savePosition(currentPath, pos, dur);
        }
    }

    /**
     * User-facing seek (2.9): honours the "Use precise seeking"
     * switch — on Android 8+ the underlying MediaPlayer seeks with
     * SEEK_CLOSEST_SYNC (nearest frame) instead of the default
     * previous-sync-frame seek. Internal seeks (resume, A-B loop,
     * restarts) deliberately keep the plain VideoView seek.
     */
    // ---------------------------------------------------------------
    // Music mode (3.1): audio-only items swap the black video stage
    // for a rotating vinyl disc with album art, title/artist from
    // metadata, sidecar lyrics, and an equalizer (both engines).
    // ---------------------------------------------------------------

    private static final java.util.Set<String> AUDIO_EXTS =
            new java.util.HashSet<>(java.util.Arrays.asList(
                    "mp3", "flac", "ape", "m4a", "wav", "ogg", "opus",
                    "aac", "wma", "mka", "amr", "aif", "aiff"));

    private View musicPanel;
    private VinylView vinylView;
    private TextView musicTitle;
    private TextView musicArtist;
    private View lyricsPanel;
    private android.widget.ScrollView lyricsScroll;
    private LinearLayout lyricsLines;
    private boolean currentIsAudio = false;
    private ObjectAnimator vinylAnimator;
    private android.media.audiofx.Equalizer fxEqualizer;
    private android.media.audiofx.LoudnessEnhancer fxLoudness;

    private static class LyricLine {
        final long timeMs; // -1 = untimed (static text)
        final String text;

        LyricLine(long timeMs, String text) {
            this.timeMs = timeMs;
            this.text = text;
        }
    }

    private List<LyricLine> lyricData;
    private boolean lyricsFound = false;
    private boolean lyricsTimed = false;
    private int currentLyricIndex = -1;
    private final List<TextView> lyricViews = new ArrayList<>();

    private boolean isAudioName(String name) {
        return AUDIO_EXTS.contains(UnsupportedPlayback.extensionOf(name));
    }

    /** Swaps the stage between the video surfaces and the vinyl UI. */
    private void updateMusicUi() {
        if (musicPanel == null) return;
        if (currentIsAudio) {
            musicPanel.setVisibility(View.VISIBLE);
            videoView.setVisibility(View.GONE);
            vlcSurface.setVisibility(View.GONE);
        } else {
            musicPanel.setVisibility(View.GONE);
            hideLyricsPanel();
            if (vlcMode) {
                vlcSurface.setVisibility(View.VISIBLE);
            } else {
                videoView.setVisibility(View.VISIBLE);
            }
        }
        syncVinylRotation();
    }

    private void syncVinylRotation() {
        if (vinylView == null) return;
        if (currentIsAudio && engPlaying()) {
            if (vinylAnimator == null) {
                vinylAnimator = ObjectAnimator.ofFloat(
                        vinylView, "rotation", 0f, 360f);
                vinylAnimator.setDuration(12000);
                vinylAnimator.setRepeatCount(
                        android.animation.ValueAnimator.INFINITE);
                vinylAnimator.setInterpolator(
                        new android.view.animation.LinearInterpolator());
                vinylAnimator.start();
            } else if (vinylAnimator.isPaused()) {
                vinylAnimator.resume();
            }
        } else if (vinylAnimator != null && vinylAnimator.isRunning()) {
            vinylAnimator.pause();
        }
    }

    /**
     * Per-item metadata pass (background): title/artist/album art for
     * the vinyl UI, whether the file has a video track at all (the
     * music-mode trigger for non-audio extensions), and the sidecar
     * lyrics file.
     */
    private void fetchMusicMetadata(final int index) {
        final String uriStr = qUris.get(index);
        final String path = qPaths.get(index);
        final String nameHint = path != null ? path : uriStr;
        new Thread(() -> {
            String mTitle = null;
            String mArtist = null;
            Bitmap art = null;
            MediaMetadataRetriever r = new MediaMetadataRetriever();
            try {
                if (setRetrieverSource(r, uriStr, path)) {
                    mTitle = r.extractMetadata(
                            MediaMetadataRetriever.METADATA_KEY_TITLE);
                    mArtist = r.extractMetadata(
                            MediaMetadataRetriever.METADATA_KEY_ARTIST);
                    byte[] pic = null;
                    try {
                        pic = r.getEmbeddedPicture();
                    } catch (Exception ignored) {
                    }
                    if (pic != null) {
                        art = BitmapFactory.decodeByteArray(pic, 0, pic.length);
                    }
                }
            } catch (Exception ignored) {
            } finally {
                try {
                    r.release();
                } catch (Exception ignored) {
                }
            }
            boolean hasVideo = isAudioName(nameHint)
                    ? false : extractorHasVideo(uriStr, path);
            final List<LyricLine> lyrics = loadSidecarLyrics(path);
            final String fTitle = mTitle;
            final String fArtist = mArtist;
            final Bitmap fArt = art;
            final boolean fHasVideo = hasVideo;
            handler.post(() -> {
                if (index != qIndex || isFinishing() || isDestroyed()) {
                    if (fArt != null) fArt.recycle();
                    return;
                }
                if (!isAudioName(nameHint)) {
                    currentIsAudio = !fHasVideo;
                }
                if (fTitle != null && !fTitle.trim().isEmpty()) {
                    musicTitle.setText(fTitle.trim());
                } else {
                    musicTitle.setText(qTitles.get(index));
                }
                musicArtist.setText(fArtist != null ? fArtist.trim() : "");
                vinylView.setArt(fArt);
                lyricData = lyrics;
                lyricsFound = lyrics != null;
                lyricsTimed = lyrics != null && !lyrics.isEmpty()
                        && lyrics.get(0).timeMs >= 0;
                currentLyricIndex = -1;
                buildLyricsViews();
                updateMusicUi();
            });
        }, "vyron-music-meta").start();
    }

    /** True when the extractor finds a video track; true (assume
     *  video) whenever the file cannot be probed. */
    private boolean extractorHasVideo(String uriStr, String path) {
        MediaExtractor ex = new MediaExtractor();
        try {
            boolean hasSource = false;
            try {
                if (uriStr != null && uriStr.startsWith("content://")) {
                    ex.setDataSource(this, Uri.parse(uriStr), null);
                    hasSource = true;
                } else if (path != null && path.startsWith("content://")) {
                    ex.setDataSource(this, Uri.parse(path), null);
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
            if (!hasSource) return true;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat fmt = ex.getTrackFormat(i);
                String m = fmt.containsKey(MediaFormat.KEY_MIME)
                        ? fmt.getString(MediaFormat.KEY_MIME) : null;
                if (m != null && m.startsWith("video/")) return true;
            }
            return false;
        } catch (Exception e) {
            return true;
        } finally {
            try {
                ex.release();
            } catch (Exception ignored) {
            }
        }
    }

    // ---------------------------------------------------------------
    // Lyrics: a .lrc (or .txt) file with the audio file's base name
    // in the same folder. Timed lines highlight + auto-scroll with
    // playback; untimed text shows statically. No file → the panel
    // says so honestly.
    // ---------------------------------------------------------------

    private List<LyricLine> loadSidecarLyrics(String mediaPath) {
        if (mediaPath == null || mediaPath.startsWith("content://")
                || mediaPath.contains("://")) {
            return null;
        }
        java.io.File media = new java.io.File(mediaPath);
        java.io.File dir = media.getParentFile();
        if (dir == null) return null;
        String base = media.getName();
        int dot = base.lastIndexOf('.');
        if (dot > 0) base = base.substring(0, dot);
        java.io.File lrc = null;
        java.io.File[] files = dir.listFiles();
        if (files != null) {
            for (java.io.File f : files) {
                String n = f.getName();
                if (n.equalsIgnoreCase(base + ".lrc")) {
                    lrc = f;
                    break;
                }
                if (n.equalsIgnoreCase(base + ".txt") && lrc == null) {
                    lrc = f;
                }
            }
        }
        if (lrc == null || !lrc.isFile()) return null;
        String text;
        try {
            java.io.FileInputStream in = new java.io.FileInputStream(lrc);
            java.io.ByteArrayOutputStream out =
                    new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            int total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > 512 * 1024) break;
                out.write(buf, 0, n);
            }
            in.close();
            text = new String(out.toByteArray(), "UTF-8");
        } catch (Exception e) {
            return null;
        }
        List<LyricLine> timed = new ArrayList<>();
        List<LyricLine> plain = new ArrayList<>();
        java.util.regex.Pattern tag = java.util.regex.Pattern.compile(
                "\\[(\\d{1,2}):(\\d{2})(?:\\.(\\d{1,3}))?\\]");
        for (String rawLine : text.split("\\r?\\n")) {
            String line = rawLine.trim();
            if (line.isEmpty()) continue;
            java.util.regex.Matcher m = tag.matcher(line);
            List<Long> times = new ArrayList<>();
            int lastEnd = 0;
            while (m.find()) {
                long t = Long.parseLong(m.group(1)) * 60000
                        + Long.parseLong(m.group(2)) * 1000;
                if (m.group(3) != null) {
                    String frac = m.group(3);
                    long f = Long.parseLong(frac);
                    t += frac.length() == 1 ? f * 100
                            : frac.length() == 2 ? f * 10 : f;
                }
                times.add(t);
                lastEnd = m.end();
            }
            String lyricText = times.isEmpty() ? line
                    : line.substring(lastEnd).trim();
            if (!times.isEmpty()) {
                for (long t : times) timed.add(new LyricLine(t, lyricText));
            } else if (!line.startsWith("[") || !line.contains("]")) {
                // Skip LRC metadata tags like [ti:...], [ar:...].
                plain.add(new LyricLine(-1, line));
            } else if (line.indexOf(']') < line.length() - 1
                    && !line.startsWith("[ti:") && !line.startsWith("[ar:")
                    && !line.startsWith("[al:") && !line.startsWith("[by:")) {
                plain.add(new LyricLine(-1,
                        line.substring(line.indexOf(']') + 1).trim()));
            }
        }
        if (!timed.isEmpty()) {
            timed.sort((a, b) -> Long.compare(a.timeMs, b.timeMs));
            return timed;
        }
        return plain.isEmpty() ? null : plain;
    }

    private void buildLyricsViews() {
        if (lyricsLines == null) return;
        lyricsLines.removeAllViews();
        lyricViews.clear();
        if (!lyricsFound || lyricData == null) {
            TextView tv = new TextView(this);
            tv.setText("No lyrics file found.\n\nPlace a .lrc file with "
                    + "the same name as the song in the same folder, "
                    + "and it will show here — highlighted and scrolling "
                    + "with the music when it has timestamps.");
            tv.setTextColor(0xFFB8B0CC);
            tv.setTextSize(15);
            lyricsLines.addView(tv);
            return;
        }
        for (LyricLine line : lyricData) {
            TextView tv = new TextView(this);
            tv.setText(line.text);
            tv.setTextColor(0xFFB8B0CC);
            tv.setTextSize(15);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(0, 6, 0, 6);
            lyricsLines.addView(tv);
            lyricViews.add(tv);
        }
    }

    private void toggleLyricsPanel() {
        if (lyricsPanel.getVisibility() == View.VISIBLE) {
            hideLyricsPanel();
        } else {
            lyricsPanel.setVisibility(View.VISIBLE);
            currentLyricIndex = -1;
            updateLyricHighlight(engPosition());
            fadeInControls();
            scheduleHide();
        }
    }

    private void hideLyricsPanel() {
        if (lyricsPanel != null) lyricsPanel.setVisibility(View.GONE);
    }

    /** Highlights the current timed line and scrolls it into view. */
    private void updateLyricHighlight(int posMs) {
        if (!lyricsTimed || lyricData == null
                || lyricsPanel.getVisibility() != View.VISIBLE) {
            return;
        }
        int idx = -1;
        for (int i = 0; i < lyricData.size(); i++) {
            if (lyricData.get(i).timeMs <= posMs) {
                idx = i;
            } else {
                break;
            }
        }
        if (idx == currentLyricIndex || idx < 0
                || idx >= lyricViews.size()) {
            return;
        }
        if (currentLyricIndex >= 0
                && currentLyricIndex < lyricViews.size()) {
            TextView old = lyricViews.get(currentLyricIndex);
            old.setTextColor(0xFFB8B0CC);
            old.setTextSize(15);
            old.setTypeface(null, Typeface.NORMAL);
        }
        currentLyricIndex = idx;
        TextView cur = lyricViews.get(idx);
        cur.setTextColor(0xFFFFFFFF);
        cur.setTextSize(17);
        cur.setTypeface(null, Typeface.BOLD);
        lyricsScroll.smoothScrollTo(0, Math.max(0, cur.getTop() - 240));
    }

    // ---------------------------------------------------------------
    // Audio focus (3.3): until now the player never requested audio
    // focus at all — the background service did, the player did not.
    // A player that holds no focus has no say when the system routes
    // audio around other apps, and nothing coordinates it with the
    // rest of the device. The player now requests AUDIOFOCUS_GAIN
    // (media/movie attributes, the same shape as the service) when
    // playback starts, pauses on loss, auto-resumes after a
    // transient loss it interrupted, and abandons focus on destroy
    // and on the background-service handoff (the service requests
    // its own). CAN_DUCK is ignored, like in the service: ducking
    // is the transient holder's job, not ours.
    // ---------------------------------------------------------------

    private AudioFocusRequest focusRequest;
    private boolean focusHeld;
    private boolean focusPaused;

    private final AudioManager.OnAudioFocusChangeListener focusListener =
            focusChange -> {
                if (focusChange == AudioManager.AUDIOFOCUS_LOSS) {
                    focusPaused = false;
                    if (engPlaying()) {
                        engPause();
                        updatePlayPauseIcon();
                        updateScreenOnFlag();
                    }
                } else if (focusChange
                        == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                    if (engPlaying()) {
                        focusPaused = true;
                        engPause();
                        updatePlayPauseIcon();
                        updateScreenOnFlag();
                    }
                } else if (focusChange == AudioManager.AUDIOFOCUS_GAIN) {
                    if (focusPaused) {
                        focusPaused = false;
                        if (prepared && !engPlaying()) {
                            engStart();
                            updatePlayPauseIcon();
                            updateScreenOnFlag();
                        }
                    }
                }
            };

    private void requestAudioFocus() {
        // Require audio focus (3.4): off means VYRON never asks, so
        // it also never pauses for other apps' audio.
        if (!AppSettings.requireAudioFocus(this)) return;
        if (audioManager == null || focusHeld) return;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (focusRequest == null) {
                    focusRequest = new AudioFocusRequest.Builder(
                            AudioManager.AUDIOFOCUS_GAIN)
                            .setAudioAttributes(new AudioAttributes.Builder()
                                    .setUsage(AudioAttributes.USAGE_MEDIA)
                                    .setContentType(
                                            AudioAttributes.CONTENT_TYPE_MOVIE)
                                    .build())
                            .setOnAudioFocusChangeListener(focusListener)
                            .build();
                }
                focusHeld = audioManager.requestAudioFocus(focusRequest)
                        == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
            } else {
                focusHeld = audioManager.requestAudioFocus(focusListener,
                        AudioManager.STREAM_MUSIC,
                        AudioManager.AUDIOFOCUS_GAIN)
                        == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
            }
        } catch (Exception ignored) {
        }
    }

    private void abandonAudioFocus() {
        if (audioManager == null || !focusHeld) return;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    && focusRequest != null) {
                audioManager.abandonAudioFocusRequest(focusRequest);
            } else {
                audioManager.abandonAudioFocus(focusListener);
            }
        } catch (Exception ignored) {
        }
        focusHeld = false;
        focusPaused = false;
    }

    // ---------------------------------------------------------------
    // Volume 0–200% (3.3): one percent for both engines. The system
    // media stream carries 0–100%; above 100% the stream stays at
    // max and the active engine adds gain — the framework through a
    // LoudnessEnhancer on the player's audio session ((pct-100)%
    // of +600 mB, so 200% ≈ +6 dB ≈ ×2 amplitude), VLC through
    // setVolume up to 125 plus its equalizer preamp for the rest
    // (see VlcEngine.setVolumePercent). The percent persists per-app
    // (AppSettings.volumePct); before 3.3 volume was never persisted,
    // so a first run derives it from the live stream volume.
    // Hardware volume keys are not intercepted: they keep driving
    // the system stream (the 0–100 part), as before.
    // ---------------------------------------------------------------

    /** The current effective volume percent (0–200). */
    private int currentVolumePct() {
        if (volumePct >= 0) return volumePct;
        if (audioManager != null && maxVolume > 0) {
            return Math.round(audioManager.getStreamVolume(
                    AudioManager.STREAM_MUSIC) * 100f / maxVolume);
        }
        return 100;
    }

    /** Resolves the starting percent (stored wins) and applies it. */
    private void initVolumePct() {
        int stored = AppSettings.volumePct(this);
        volumePct = stored >= 0 ? stored : currentVolumePct();
        applyVolumePct(volumePct, false, false);
    }

    /**
     * Applies a 0–200 volume percent to the stream and to whichever
     * engine hooks are live right now; the engine-specific parts are
     * re-applied by their own start paths (onPrepared for the
     * framework enhancer, enterVlcMode for VLC) when not yet live.
     */
    private void applyVolumePct(int pct, boolean persist, boolean fromGesture) {
        pct = Math.max(0, Math.min(AppSettings.VOLUME_MAX_PCT, pct));
        // Volume boost off (3.4): the whole model caps at 100%.
        if (!AppSettings.volumeBoost(this)) {
            pct = Math.min(pct, 100);
        }
        volumePct = pct;
        if (persist) AppSettings.setVolumePct(this, pct);
        if (audioManager != null && maxVolume > 0) {
            int stream = Math.round(
                    maxVolume * Math.min(pct, 100) / 100f);
            if (audioManager.getStreamVolume(
                    AudioManager.STREAM_MUSIC) != stream) {
                // System volume panel (3.4): only gesture-driven
                // changes may pop Android's own volume UI.
                int flags = fromGesture
                        && AppSettings.systemVolumePanel(this)
                        ? AudioManager.FLAG_SHOW_UI : 0;
                audioManager.setStreamVolume(
                        AudioManager.STREAM_MUSIC, stream, flags);
            }
        }
        applyFrameworkBoost();
        if (vlcMode && vlc != null) vlc.setVolumePercent(pct);
    }

    /** Creates the framework boost effect on the player's session. */
    private void setupLoudnessEnhancer(MediaPlayer mp) {
        releaseLoudnessEnhancer();
        try {
            fxLoudness = new android.media.audiofx.LoudnessEnhancer(
                    mp.getAudioSessionId());
            applyFrameworkBoost();
        } catch (Exception e) {
            fxLoudness = null;
        }
    }

    private void releaseLoudnessEnhancer() {
        if (fxLoudness != null) {
            try {
                fxLoudness.release();
            } catch (Exception ignored) {
            }
            fxLoudness = null;
        }
    }

    /** Pushes the >100% part of the percent into the enhancer. */
    private void applyFrameworkBoost() {
        if (fxLoudness == null) return;
        try {
            if (volumePct > 100) {
                // (pct-100)/100 × 600 mB: 200% → +600 mB ≈ ×2.
                fxLoudness.setTargetGain((volumePct - 100) * 6);
                fxLoudness.setEnabled(true);
            } else {
                fxLoudness.setEnabled(false);
            }
        } catch (Exception ignored) {
        }
    }

    // ---------------------------------------------------------------
    // Equalizer (3.1): one panel, two backends — the framework
    // audiofx Equalizer on the MediaPlayer's audio session, and
    // LibVLC's own Equalizer in VLC mode. Settings persist per-app.
    // ---------------------------------------------------------------

    private void setupFxEqualizer(MediaPlayer mp) {
        releaseFxEqualizer();
        try {
            fxEqualizer = new android.media.audiofx.Equalizer(
                    0, mp.getAudioSessionId());
            applyEqToFramework();
        } catch (Exception e) {
            fxEqualizer = null;
        }
    }

    private void releaseFxEqualizer() {
        if (fxEqualizer != null) {
            try {
                fxEqualizer.release();
            } catch (Exception ignored) {
            }
            fxEqualizer = null;
        }
    }

    private void applyEqToFramework() {
        if (fxEqualizer == null) return;
        try {
            boolean on = AppSettings.eqEnabled(this);
            fxEqualizer.setEnabled(on);
            if (on) {
                float[] bands = AppSettings.eqBandsDb(this);
                short[] range = fxEqualizer.getBandLevelRange();
                int n = Math.min(fxEqualizer.getNumberOfBands(), bands.length);
                for (int i = 0; i < n; i++) {
                    short mb = (short) Math.max(range[0], Math.min(range[1],
                            Math.round(bands[i] * 100)));
                    fxEqualizer.setBandLevel((short) i, mb);
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void applyEqToVlc() {
        if (vlc != null) {
            vlc.applyEqualizer(AppSettings.eqBandsDb(this),
                    AppSettings.eqEnabled(this));
        }
    }

    private void showEqualizerDialog() {
        final boolean vlcEq = vlcMode;
        final int bandCount;
        final float minDb;
        final float maxDb;
        if (vlcEq) {
            bandCount = VlcEngine.eqBandCount();
            minDb = -20f;
            maxDb = 20f;
        } else if (fxEqualizer != null) {
            try {
                bandCount = fxEqualizer.getNumberOfBands();
                short[] range = fxEqualizer.getBandLevelRange();
                minDb = range[0] / 100f;
                maxDb = range[1] / 100f;
            } catch (Exception e) {
                Toast.makeText(this, "Equalizer unavailable",
                        Toast.LENGTH_SHORT).show();
                return;
            }
        } else {
            Toast.makeText(this, "Equalizer unavailable for this playback",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        if (bandCount <= 0) {
            Toast.makeText(this, "Equalizer unavailable",
                    Toast.LENGTH_SHORT).show();
            return;
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (18 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad / 2, pad, 0);

        final android.widget.CheckBox enableBox = new android.widget.CheckBox(this);
        enableBox.setText("Enable equalizer");
        enableBox.setChecked(AppSettings.eqEnabled(this));
        root.addView(enableBox);

        final Button presetBtn = new Button(this);
        int preset = AppSettings.eqPreset(this);
        String presetName = "Custom";
        if (preset >= 0) {
            String n = vlcEq ? VlcEngine.eqPresetName(preset)
                    : (fxEqualizer != null ? safeFxPresetName(preset) : null);
            if (n != null) presetName = n;
        }
        presetBtn.setText("Preset: " + presetName);
        root.addView(presetBtn);

        final float[] bands = AppSettings.eqBandsDb(this);
        final List<SeekBar> sliders = new ArrayList<>();
        final List<TextView> valueLabels = new ArrayList<>();
        for (int i = 0; i < bandCount; i++) {
            final int band = i;
            TextView label = new TextView(this);
            float freq = vlcEq ? VlcEngine.eqBandFrequency(i)
                    : safeFxCenterFreq(i);
            label.setText(formatEqFreq(freq));
            label.setTextSize(12);
            root.addView(label);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            SeekBar slider = new SeekBar(this);
            slider.setMax(Math.round((maxDb - minDb) * 10));
            float db = Math.max(minDb, Math.min(maxDb,
                    band < bands.length ? bands[band] : 0f));
            slider.setProgress(Math.round((db - minDb) * 10));
            row.addView(slider, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            TextView value = new TextView(this);
            value.setText(formatDb(db));
            value.setMinWidth((int) (56 * getResources()
                    .getDisplayMetrics().density));
            value.setGravity(Gravity.END);
            row.addView(value);
            root.addView(row);
            sliders.add(slider);
            valueLabels.add(value);
            slider.setOnSeekBarChangeListener(
                    new SeekBar.OnSeekBarChangeListener() {
                        @Override
                        public void onProgressChanged(SeekBar sb, int p,
                                                      boolean fromUser) {
                            if (!fromUser) return;
                            float newDb = minDb + p / 10f;
                            float[] cur = AppSettings.eqBandsDb(
                                    PlayerActivity.this);
                            if (band < cur.length) cur[band] = newDb;
                            AppSettings.setEqBandsDb(PlayerActivity.this, cur);
                            AppSettings.setEqPreset(PlayerActivity.this, -1);
                            AppSettings.setEqEnabled(PlayerActivity.this, true);
                            enableBox.setChecked(true);
                            valueLabels.get(band).setText(formatDb(newDb));
                            if (vlcEq) {
                                applyEqToVlc();
                            } else {
                                applyEqToFramework();
                            }
                        }

                        @Override
                        public void onStartTrackingTouch(SeekBar sb) {
                        }

                        @Override
                        public void onStopTrackingTouch(SeekBar sb) {
                        }
                    });
        }

        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Equalizer" + (vlcEq ? " (VLC engine)" : ""))
                .setView(root)
                .setNegativeButton("Close", null)
                .create();
        enableBox.setOnCheckedChangeListener((button, checked) -> {
            AppSettings.setEqEnabled(this, checked);
            if (vlcEq) {
                applyEqToVlc();
            } else {
                applyEqToFramework();
            }
        });
        presetBtn.setOnClickListener(v -> {
            int count = vlcEq ? VlcEngine.eqPresetCount()
                    : safeFxPresetCount();
            if (count <= 0) {
                Toast.makeText(this, "No presets available",
                        Toast.LENGTH_SHORT).show();
                return;
            }
            String[] names = new String[count];
            for (int i = 0; i < count; i++) {
                names[i] = vlcEq ? VlcEngine.eqPresetName(i)
                        : safeFxPresetName(i);
            }
            new AlertDialog.Builder(this)
                    .setTitle("Equalizer preset")
                    .setItems(names, (d, which) -> {
                        applyEqPreset(which, vlcEq);
                        dialog.dismiss();
                        showEqualizerDialog(); // rebuild with new values
                    })
                    .show();
        });
        dialog.show();
        scheduleHide();
    }

    private void applyEqPreset(int which, boolean vlcEq) {
        AppSettings.setEqPreset(this, which);
        AppSettings.setEqEnabled(this, true);
        if (vlcEq) {
            float[] presetBands = VlcEngine.eqPresetBands(which);
            if (presetBands != null) {
                float[] cur = AppSettings.eqBandsDb(this);
                for (int i = 0; i < Math.min(cur.length, presetBands.length); i++) {
                    cur[i] = presetBands[i];
                }
                AppSettings.setEqBandsDb(this, cur);
            }
            applyEqToVlc();
        } else if (fxEqualizer != null) {
            try {
                fxEqualizer.usePreset((short) which);
                float[] cur = AppSettings.eqBandsDb(this);
                int n = Math.min(cur.length, fxEqualizer.getNumberOfBands());
                for (int i = 0; i < n; i++) {
                    cur[i] = fxEqualizer.getBandLevel((short) i) / 100f;
                }
                AppSettings.setEqBandsDb(this, cur);
                fxEqualizer.setEnabled(true);
            } catch (Exception ignored) {
            }
        }
    }

    private String safeFxPresetName(int index) {
        try {
            return fxEqualizer != null ? fxEqualizer.getPresetName((short) index)
                    : null;
        } catch (Exception e) {
            return null;
        }
    }

    private int safeFxPresetCount() {
        try {
            return fxEqualizer != null ? fxEqualizer.getNumberOfPresets() : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    private float safeFxCenterFreq(int band) {
        try {
            return fxEqualizer != null
                    ? fxEqualizer.getCenterFreq((short) band) / 1000f : 0f;
        } catch (Exception e) {
            return 0f;
        }
    }

    private static String formatEqFreq(float hz) {
        if (hz <= 0) return "Band";
        if (hz >= 1000) {
            return String.format(java.util.Locale.US, "%.1f kHz", hz / 1000f);
        }
        return String.format(java.util.Locale.US, "%d Hz", Math.round(hz));
    }

    private static String formatDb(float db) {
        return String.format(java.util.Locale.US, "%+.1f dB", db);
    }

    // ---------------------------------------------------------------
    // Seekbar thumbnail preview (3.1). Frames come from a
    // MediaMetadataRetriever on a background thread, throttled to one
    // fetch per >500ms of scrub movement; stale results are dropped
    // by generation. If extraction fails for a file, the bubble just
    // never appears for that item — no error, no placeholder.
    // ---------------------------------------------------------------

    private void updateScrubPreview(int progressMs) {
        if (scrubPreview == null || !scrubPreviewOk) return;
        scrubTime.setText(VideoItem.formatDuration(progressMs));
        // Slide the bubble along with the thumb.
        scrubPreview.post(() -> {
            if (scrubPreview == null || seekBar == null) return;
            View root = (View) scrubPreview.getParent();
            if (root == null) return;
            int[] sbLoc = new int[2];
            int[] rootLoc = new int[2];
            seekBar.getLocationOnScreen(sbLoc);
            root.getLocationOnScreen(rootLoc);
            int padL = seekBar.getPaddingLeft();
            int padR = seekBar.getPaddingRight();
            int trackW = Math.max(1, seekBar.getWidth() - padL - padR);
            int max = Math.max(1, seekBar.getMax());
            float frac = Math.min(1f, Math.max(0f, progressMs / (float) max));
            int thumbX = sbLoc[0] - rootLoc[0] + padL
                    + Math.round(frac * trackW);
            int bubbleW = scrubPreview.getWidth();
            int x = thumbX - bubbleW / 2;
            x = Math.max(0, Math.min(x, Math.max(0, root.getWidth() - bubbleW)));
            scrubPreview.setX(x);
        });
        if (Math.abs(progressMs - lastScrubFetchMs) > 500) {
            requestScrubFrame(progressMs);
        }
    }

    private void requestScrubFrame(final int progressMs) {
        if (scrubFetching || !scrubPreviewOk) return;
        if (qIndex < 0 || qIndex >= qUris.size()) return;
        scrubFetching = true;
        lastScrubFetchMs = progressMs;
        final int gen = ++scrubFetchGen;
        final String uriStr = qUris.get(qIndex);
        final String path = currentPath;
        new Thread(() -> {
            Bitmap result = null;
            synchronized (scrubLock) {
                try {
                    if (scrubRetriever == null
                            || !uriStr.equals(scrubRetrieverFor)) {
                        if (scrubRetriever != null) {
                            try {
                                scrubRetriever.release();
                            } catch (Exception ignored) {
                            }
                            scrubRetriever = null;
                        }
                        MediaMetadataRetriever r =
                                new MediaMetadataRetriever();
                        if (setRetrieverSource(r, uriStr, path)) {
                            scrubRetriever = r;
                            scrubRetrieverFor = uriStr;
                        } else {
                            try {
                                r.release();
                            } catch (Exception ignored) {
                            }
                        }
                    }
                    if (scrubRetriever != null) {
                        Bitmap raw = scrubRetriever.getFrameAtTime(
                                progressMs * 1000L,
                                MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                        if (raw != null && raw.getWidth() > 0) {
                            int w = 240;
                            int h = Math.max(1, Math.round(
                                    raw.getHeight() * (w / (float) raw.getWidth())));
                            result = Bitmap.createScaledBitmap(raw, w, h, true);
                            if (result != raw) raw.recycle();
                        }
                    }
                } catch (Exception e) {
                    result = null;
                }
            }
            final Bitmap bmp = result;
            handler.post(() -> {
                scrubFetching = false;
                if (gen != scrubFetchGen) {
                    if (bmp != null) bmp.recycle();
                    return;
                }
                if (bmp == null) {
                    // Extraction failed for this file: no bubble.
                    scrubPreviewOk = false;
                    if (scrubPreview != null) {
                        scrubPreview.setVisibility(View.GONE);
                    }
                    return;
                }
                if (!scrubbing) {
                    bmp.recycle();
                    return;
                }
                scrubThumb.setImageBitmap(bmp);
                scrubPreview.setVisibility(View.VISIBLE);
            });
        }, "vyron-scrub").start();
    }

    private void hideScrubPreview() {
        scrubFetchGen++; // invalidate any in-flight fetch
        if (scrubPreview != null) scrubPreview.setVisibility(View.GONE);
    }

    /** Releases the scrub retriever and resets per-item state. */
    private void releaseScrubRetriever() {
        scrubFetchGen++;
        scrubPreviewOk = true;
        lastScrubFetchMs = -100000;
        synchronized (scrubLock) {
            if (scrubRetriever != null) {
                try {
                    scrubRetriever.release();
                } catch (Exception ignored) {
                }
                scrubRetriever = null;
            }
            scrubRetrieverFor = null;
        }
        if (scrubPreview != null) scrubPreview.setVisibility(View.GONE);
    }

    private void seekToPos(int targetMs) {
        if (progressAnim != null) progressAnim.cancel();
        if (vlcMode) {
            if (vlc != null) vlc.setTime(targetMs);
            return;
        }
        if (videoView == null) return;
        if (mediaPlayer != null && prepared
                && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && AppSettings.playerBool(this, AppSettings.PS_PRECISE_SEEK)) {
            try {
                mediaPlayer.seekTo(targetMs, MediaPlayer.SEEK_CLOSEST_SYNC);
                return;
            } catch (Exception ignored) {
                // Fall through to the plain seek.
            }
        }
        videoView.seekTo(targetMs);
    }

    /**
     * Keep-screen-on management (2.9): the screen always stays on
     * while a video is playing; while paused it stays on only when
     * the "Keep screen on when paused" switch is on (off = the
     * system timeout applies, as in the reference player).
     */
    private void updateScreenOnFlag() {
        boolean keep = engPlaying()
                || (prepared && AppSettings.playerBool(this,
                        AppSettings.PS_KEEP_SCREEN_PAUSED));
        if (keep) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    private void togglePlayPause() {
        if (!prepared) return;
        if (engPlaying()) {
            engPause();
            savePosition();
            fadeInControls();
            handler.removeCallbacks(hideRunnable);
        } else {
            if (completed) {
                completed = false;
                db.setCompleted(currentPath, false);
                engSeekPlain(0);
            }
            requestAudioFocus();
            engStart();
            scheduleHide();
        }
        updatePlayPauseIcon();
        updateScreenOnFlag();
    }

    private void updatePlayPauseIcon() {
        boolean playing = engPlaying();
        int icon = playing
                ? android.R.drawable.ic_media_pause
                : android.R.drawable.ic_media_play;
        playPauseBtn.setImageResource(icon);
        playCenterBtn.setImageResource(icon);
        syncVinylRotation();
    }

    private void seekBy(int deltaMs) {
        if (!prepared) return;
        int target = engPosition() + deltaMs;
        int dur = engDuration();
        if (target < 0) target = 0;
        if (dur > 0 && target > dur) target = dur;
        seekToPos(target);
        scheduleHide();
    }

    private void applySpeed() {
        // While long-press boosting, the effective speed is 2x; the button
        // keeps showing the user's chosen base speed.
        float s = boosting ? 2.0f : currentSpeed;
        // Gauge icon (vc24): the chosen rate is the button's
        // content description ("Speed 1.0×").
        speedBtn.setContentDescription(
                "Speed " + trimSpeed(currentSpeed) + "×");
        if (vlcMode) {
            if (vlc != null) vlc.setRate(s);
            return;
        }
        try {
            if (mediaPlayer != null) {
                mediaPlayer.setPlaybackParams(new PlaybackParams().setSpeed(s));
            }
        } catch (Exception ignored) {
            // Some devices refuse speed changes for certain codecs; keep playing at 1x.
        }
    }

    private static String trimSpeed(float s) {
        if (s == Math.floor(s)) return String.valueOf((int) s) + ".0";
        return String.valueOf(s);
    }

    /** Cycles Auto → Lock landscape → Lock portrait → Auto. */
    private void cycleOrientation() {
        orientationMode = (orientationMode + 1) % ORIENT_NAMES.length;
        applyOrientation();
        Toast.makeText(this, "Orientation: " + ORIENT_NAMES[orientationMode],
                Toast.LENGTH_SHORT).show();
        scheduleHide();
    }

    /**
     * In Auto mode the player follows the video's own shape, MX-style: a
     * landscape video rotates the player to (sensor) landscape, a portrait
     * video keeps it in (sensor) portrait. The sensor variants let the user
     * flip the phone 180° within the same axis. Lock modes pin the axis
     * regardless of the video.
     */
    private void applyOrientation() {
        switch (orientationMode) {
            case ORIENT_LANDSCAPE:
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                break;
            case ORIENT_PORTRAIT:
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT);
                break;
            default: // ORIENT_AUTO
                if (videoWidth > 0 && videoHeight > 0) {
                    setRequestedOrientation(videoWidth >= videoHeight
                            ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                            : ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT);
                } else {
                    setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
                }
                break;
        }
    }

    private void toggleOverlay() {
        if (overlay.getVisibility() == View.VISIBLE) {
            fadeOutControls();
            handler.removeCallbacks(hideRunnable);
        } else {
            fadeInControls();
            scheduleHide();
        }
    }

    /** Controls auto-hide delay: the Controller timeout setting. */
    private long controllerTimeoutMs() {
        return AppSettings.controllerTimeoutSec(this) * 1000L;
    }

    private void scheduleHide() {
        handler.removeCallbacks(hideRunnable);
        handler.postDelayed(hideRunnable, controllerTimeoutMs());
    }

    private void hideSystemUi() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemUi();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        videoContainer.post(this::applyAspect);
        // The subtitle offset is a percent of the player height.
        videoContainer.post(this::applySubtitleOffset);
    }

    @Override
    protected void onPause() {
        super.onPause();
        // Belt-and-braces with onUserLeaveHint: whichever fires
        // first performs the auto-handoff (2.6); the pause below
        // then silences this VideoView so the audio never doubles.
        tryAutoHandoff();
        stopGlow();
        endBoost();
        savePosition();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode()) {
            // Entering picture-in-picture: keep playing.
            return;
        }
        if (vlcMode) {
            // VLC background play keeps the audio going by design.
            if (!vlcDetachedBg && vlc != null && vlc.isPlaying()) {
                vlc.pause();
            }
        } else if (videoView != null && videoView.isPlaying()) {
            videoView.pause();
        }
        updatePlayPauseIcon();
        updateScreenOnFlag();
    }

    @Override
    protected void onDestroy() {
        try {
            unregisterReceiver(noisyReceiver);
        } catch (Exception ignored) {
        }
        savePosition();
        stopGlow();
        if (overlay != null) overlay.animate().cancel();
        handler.removeCallbacks(tickRunnable);
        handler.removeCallbacks(saveRunnable);
        handler.removeCallbacks(hideRunnable);
        handler.removeCallbacks(hideIndicatorsRunnable);
        handler.removeCallbacks(hideUnlockRunnable);
        handler.removeCallbacks(sleepRunnable);
        handler.removeCallbacks(longPressRunnable);
        handler.removeCallbacks(hideDtRunnable);
        if (singleTapRunnable != null) {
            handler.removeCallbacks(singleTapRunnable);
        }
        if (vlc != null) {
            vlc.release();
            vlc = null;
        }
        releaseScrubRetriever();
        abandonAudioFocus();
        releaseFxEqualizer();
        releaseLoudnessEnhancer();
        if (vinylAnimator != null) {
            vinylAnimator.cancel();
            vinylAnimator = null;
        }
        if (db != null) db.close();
        super.onDestroy();
    }
}
