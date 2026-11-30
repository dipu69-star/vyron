package io.github.dipu69_star.vyron;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PictureInPictureParams;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.media.AudioManager;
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
import android.graphics.Typeface;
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
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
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

    private static final float[] SPEEDS =
            {0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 3.0f, 4.0f};
    private static final long HIDE_DELAY_MS = 3000;
    private static final long TICK_MS = 500;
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
    private TextView speedBtn;
    private SeekBar seekBar;
    private TextView timeCurrent;
    private TextView timeTotal;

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

    private int aspectMode = ASPECT_FIT;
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
    private float startBrightness = 0.5f;
    private int startPosition = 0;
    private int pendingSeekTarget = -1;

    private final Runnable hideRunnable = () -> {
        if (videoView != null && videoView.isPlaying() && !locked) {
            overlay.setVisibility(View.GONE);
        }
    };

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
            if (prepared && !scrubbing && videoView != null) {
                int pos = videoView.getCurrentPosition();
                int dur = videoView.getDuration();
                // A-B loop: jump back to A when B is reached.
                if (abA >= 0 && abB > abA && pos >= abB) {
                    videoView.seekTo(abA);
                    pos = abA;
                }
                if (dur > 0) {
                    seekBar.setMax(dur);
                    seekBar.setProgress(pos);
                    timeCurrent.setText(VideoItem.formatDuration(pos));
                    timeTotal.setText(VideoItem.formatDuration(dur));
                }
                updateSubtitle(pos);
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
        if (videoView != null && videoView.isPlaying()) {
            videoView.pause();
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
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_player);

        db = new VyronDb(this);
        buildQueue();
        if (qPaths.isEmpty()) {
            finish();
            return;
        }
        currentSpeed = AppSettings.defaultSpeed(this);
        seekSecondsSetting = AppSettings.seekSeconds(this);

        audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (audioManager != null) {
            maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        }
        touchSlop = 12f * getResources().getDisplayMetrics().density;

        videoContainer = findViewById(R.id.video_container);
        videoView = findViewById(R.id.video_view);
        overlay = findViewById(R.id.controls_overlay);
        playPauseBtn = findViewById(R.id.btn_play_pause);
        playCenterBtn = findViewById(R.id.btn_play_center);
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
        unlockBtn = findViewById(R.id.btn_unlock);
        playerTitle = findViewById(R.id.player_title);
        dtIndicator = findViewById(R.id.dt_indicator);
        boostBadge = findViewById(R.id.boost_badge);
        subtitleText = findViewById(R.id.subtitle_text);
        applySubtitleStyle();

        scaleDetector = new ScaleGestureDetector(this,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScaleBegin(ScaleGestureDetector d) {
                        if (locked) return false;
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
        findViewById(R.id.btn_rew).setOnClickListener(v -> seekBy(-seekMs()));
        findViewById(R.id.btn_ff).setOnClickListener(v -> seekBy(seekMs()));
        findViewById(R.id.btn_prev).setOnClickListener(v -> playPrevious());
        findViewById(R.id.btn_next).setOnClickListener(v -> playNext());
        speedBtn.setOnClickListener(v -> cycleSpeed());
        findViewById(R.id.btn_rotate).setOnClickListener(v -> cycleOrientation());
        findViewById(R.id.btn_lock).setOnClickListener(v -> lockControls());
        findViewById(R.id.btn_aspect).setOnClickListener(v -> cycleAspect());
        findViewById(R.id.btn_pip).setOnClickListener(v -> enterPip());
        findViewById(R.id.btn_audio).setOnClickListener(v -> showTrackPicker(true));
        findViewById(R.id.btn_subs).setOnClickListener(v -> showSubtitleMenu());
        // Same handoff as the overflow menu's background-play item (2.7).
        findViewById(R.id.btn_background).setOnClickListener(v -> playInBackground());
        ImageButton moreBtn = findViewById(R.id.btn_more);
        moreBtn.setOnClickListener(v -> showOverflow(moreBtn));
        unlockBtn.setOnClickListener(v -> unlockControls());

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
                handler.removeCallbacks(hideRunnable);
            }

            @Override
            public void onStopTrackingTouch(SeekBar sb) {
                scrubbing = false;
                if (prepared) {
                    videoView.seekTo(sb.getProgress());
                }
                scheduleHide();
            }
        });

        videoView.setOnTouchListener(this::onVideoTouch);

        videoView.setOnPreparedListener(mp -> {
            mediaPlayer = mp;
            prepared = true;
            // Embedded timed-text tracks render through the same subtitle
            // line as external files (VideoView draws nothing itself).
            mp.setOnTimedTextListener((player, text) -> onEmbeddedTimedText(text));
            restoreTrackMemory(mp);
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
            videoView.start();
            updatePlayPauseIcon();
            scheduleHide();
        });
        videoView.setOnCompletionListener(mp -> onPlaybackCompleted());
        videoView.setOnErrorListener((mp, what, extra) -> {
            if (!locked) {
                overlay.setVisibility(View.VISIBLE);
            }
            return false;
        });

        handler.post(tickRunnable);
        handler.postDelayed(saveRunnable, 5000);
        loadItem(qIndex);
        scheduleHide();
    }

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
    }

    /** Loads queue item {@code index} and starts it. */
    private void loadItem(int index) {
        if (index < 0 || index >= qPaths.size()) return;
        qIndex = index;
        currentPath = qPaths.get(index);
        currentMediaId = qIds.get(index);
        playerTitle.setText(qTitles.get(index));
        prepared = false;
        completed = false;
        videoWidth = 0;
        videoHeight = 0;
        abA = -1;
        abB = -1;
        seekBar.setProgress(0);
        timeCurrent.setText("0:00");
        timeTotal.setText("0:00");
        db.markOpened(currentPath);
        favCurrent = db.isFavorite(currentPath);
        restorePerVideoMemory();
        videoView.setVideoURI(Uri.parse(qUris.get(index)));
        if (!locked) {
            overlay.setVisibility(View.VISIBLE);
        }
        scheduleHide();
    }

    /** Switches to another queue item, remembering where we came from. */
    private void goTo(int index) {
        if (index == qIndex) {
            db.setCompleted(currentPath, false);
            videoView.seekTo(0);
            if (!videoView.isPlaying()) videoView.start();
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
        if (prepared && videoView.getCurrentPosition() > 3000) {
            videoView.seekTo(0);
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
            videoView.seekTo(0);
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
            videoView.seekTo(0);
            videoView.start();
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
        if (locked) {
            showUnlockBriefly();
        } else {
            overlay.setVisibility(View.VISIBLE);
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
                if (audioManager != null) {
                    startVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
                }
                startBrightness = currentBrightness();
                startPosition = prepared ? videoView.getCurrentPosition() : 0;
                handler.removeCallbacks(hideIndicatorsRunnable);
                if (!locked && prepared && zoomScale <= 1f) {
                    handler.removeCallbacks(longPressRunnable);
                    handler.postDelayed(longPressRunnable, LONG_PRESS_MS);
                }
                return true;

            case MotionEvent.ACTION_MOVE: {
                if (locked) return true;
                if (zoomScale > 1f) {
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
                    if (Math.abs(dy) > Math.abs(dx)) {
                        gestureMode = downX < v.getWidth() / 2f
                                ? GESTURE_BRIGHTNESS : GESTURE_VOLUME;
                    } else {
                        gestureMode = GESTURE_SEEK;
                    }
                    gestureActive = true;
                    handler.removeCallbacks(hideRunnable);
                }
                float height = Math.max(1f, v.getHeight());
                if (gestureMode == GESTURE_BRIGHTNESS) {
                    float next = clamp01(startBrightness + (-dy / height));
                    setBrightness(next);
                    showPill(true, next);
                } else if (gestureMode == GESTURE_VOLUME) {
                    if (audioManager != null && maxVolume > 0) {
                        int next = Math.round(startVolume + (-dy / height) * maxVolume);
                        next = Math.max(0, Math.min(maxVolume, next));
                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0);
                        showPill(false, (float) next / maxVolume);
                    }
                } else if (gestureMode == GESTURE_SEEK && prepared) {
                    int dur = videoView.getDuration();
                    if (dur > 0) {
                        int delta = (int) (dx / Math.max(1f, v.getWidth()) * dur);
                        int target = Math.max(0, Math.min(dur, startPosition + delta));
                        pendingSeekTarget = target;
                        showSeekIndicator(target, target - startPosition);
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
                boolean wasGesture = gestureActive;
                if (gestureActive && gestureMode == GESTURE_SEEK
                        && prepared && pendingSeekTarget >= 0) {
                    videoView.seekTo(pendingSeekTarget);
                }
                gestureActive = false;
                gestureMode = GESTURE_NONE;
                pendingSeekTarget = -1;
                if (wasGesture) {
                    handler.postDelayed(hideIndicatorsRunnable, 600);
                    if (!locked) scheduleHide();
                } else if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                    // A zoom pan that ends under the finger is not a tap.
                    if (!(zoomScale > 1f && panMoved)) {
                        handleTap(v, event.getX());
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
     */
    private void handleTap(View v, float x) {
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastTapTimeMs < DOUBLE_TAP_MS) {
            if (singleTapRunnable != null) {
                handler.removeCallbacks(singleTapRunnable);
                singleTapRunnable = null;
            }
            lastTapTimeMs = 0;
            doDoubleTap(v, x);
            v.performClick();
            return;
        }
        lastTapTimeMs = now;
        singleTapRunnable = () -> {
            if (locked) {
                showUnlockBriefly();
            } else {
                toggleOverlay();
            }
        };
        handler.postDelayed(singleTapRunnable, DOUBLE_TAP_MS);
        v.performClick();
    }

    private void doDoubleTap(View v, float x) {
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
        float w = Math.max(1f, v.getWidth());
        int pos = videoView.getCurrentPosition();
        int dur = videoView.getDuration();
        if (x < w / 3f) {
            int target = Math.max(0, pos - seekMs());
            videoView.seekTo(target);
            showDtIndicator("-" + seekSecondsSetting + "s", target);
        } else if (x > 2f * w / 3f) {
            int target = dur > 0 ? Math.min(dur, pos + seekMs()) : pos + seekMs();
            videoView.seekTo(target);
            showDtIndicator("+" + seekSecondsSetting + "s", target);
        } else {
            togglePlayPause();
        }
        scheduleHide();
    }

    private void showDtIndicator(String deltaLabel, int targetMs) {
        dtIndicator.setText(deltaLabel + "  •  " + VideoItem.formatDuration(targetMs));
        dtIndicator.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideDtRunnable);
        handler.postDelayed(hideDtRunnable, 700);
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
        gesturePill.setVisibility(View.VISIBLE);
        int barHeight = gestureBar.getHeight();
        if (barHeight <= 0) {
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

    private void showSeekIndicator(int targetMs, int deltaMs) {
        handler.removeCallbacks(hideIndicatorsRunnable);
        String sign = deltaMs >= 0 ? "+" : "−";
        seekIndicator.setText(VideoItem.formatDuration(targetMs)
                + "  (" + sign + VideoItem.formatDuration(Math.abs(deltaMs)) + ")");
        seekIndicator.setVisibility(View.VISIBLE);
    }

    // ------------------------------------------------------------------
    // Lock
    // ------------------------------------------------------------------

    private void lockControls() {
        locked = true;
        handler.removeCallbacks(hideRunnable);
        overlay.setVisibility(View.GONE);
        showUnlockBriefly();
        scheduleHide();
    }

    private void unlockControls() {
        locked = false;
        unlockBtn.setVisibility(View.GONE);
        handler.removeCallbacks(hideUnlockRunnable);
        overlay.setVisibility(View.VISIBLE);
        scheduleHide();
    }

    private void showUnlockBriefly() {
        unlockBtn.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideUnlockRunnable);
        handler.postDelayed(hideUnlockRunnable, HIDE_DELAY_MS);
    }

    // ------------------------------------------------------------------
    // Aspect ratio
    // ------------------------------------------------------------------

    private void cycleAspect() {
        aspectMode = (aspectMode + 1) % ASPECT_NAMES.length;
        applyAspect();
        // Per-video memory (2.3): this video reopens in this aspect mode.
        db.setAspectMemory(currentPath, aspectMode);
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
        FrameLayout.LayoutParams lp =
                (FrameLayout.LayoutParams) videoView.getLayoutParams();
        lp.gravity = Gravity.CENTER;
        lp.rightMargin = 0;
        lp.bottomMargin = 0;
        int cw = videoContainer.getWidth();
        int ch = videoContainer.getHeight();
        if (cw <= 0 || ch <= 0) {
            // Container not measured yet: fill it, re-apply once laid out.
            videoView.setStretch(aspectMode == ASPECT_STRETCH);
            lp.width = FrameLayout.LayoutParams.MATCH_PARENT;
            lp.height = FrameLayout.LayoutParams.MATCH_PARENT;
            lp.leftMargin = 0;
            lp.topMargin = 0;
            videoView.setLayoutParams(lp);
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
        lp.width = dw;
        lp.height = dh;
        lp.leftMargin = Math.round(panX);
        lp.topMargin = Math.round(panY);
        videoView.setLayoutParams(lp);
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
            overlay.setVisibility(View.GONE);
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
            overlay.setVisibility(View.GONE);
            gesturePill.setVisibility(View.GONE);
            seekIndicator.setVisibility(View.GONE);
            dtIndicator.setVisibility(View.GONE);
            boostBadge.setVisibility(View.GONE);
            subtitleText.setVisibility(View.GONE);
        }
    }

    // ------------------------------------------------------------------
    // Audio / subtitle track pickers
    // ------------------------------------------------------------------

    private void showTrackPicker(boolean audio) {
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
                                db.setAudioTrack(currentPath, indices.get(which));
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

    /** The subtitle button's menu: Off, embedded tracks, external file. */
    private void showSubtitleMenu() {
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
                        db.setSubMemory(currentPath, -1, null);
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
        db.setSubMemory(currentPath, -1, null);
    }

    private void selectEmbeddedSubtitle(int trackIndex) {
        if (mediaPlayer == null) return;
        clearExternalSubtitles();
        try {
            mediaPlayer.selectTrack(trackIndex);
            embeddedSubActive = true;
        } catch (Exception ignored) {
        }
        db.setSubMemory(currentPath, trackIndex, null);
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
        loadExternalSubtitle(uri.toString(), true, false);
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
                    bytes == null ? null : Subtitles.parse(bytes);
            handler.post(() -> {
                if (seq != subLoadSeq || isFinishing() || currentPath == null
                        || !currentPath.equals(forPath)) {
                    return; // a newer video (or load) superseded this one
                }
                if (cues == null || cues.isEmpty()) {
                    if (!silent) {
                        Toast.makeText(PlayerActivity.this,
                                "Could not read subtitle file",
                                Toast.LENGTH_SHORT).show();
                    } else if (remember) {
                        // A remembered subtitle that vanished: forget it
                        // quietly instead of failing on every open.
                        db.setSubMemory(currentPath, -2, null);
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
                    db.setSubMemory(currentPath, -1, source);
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
        if (currentPath == null || currentPath.startsWith("http")
                || currentPath.startsWith("content:")) {
            return;
        }
        File video = new File(currentPath);
        if (!video.isFile() || video.getParentFile() == null) return;
        String name = video.getName();
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String[] exts = {".srt", ".vtt", ".ass", ".ssa"};
        for (String ext : exts) {
            File sf = new File(video.getParentFile(), base + ext);
            if (sf.isFile() && sf.canRead()) {
                loadExternalSubtitle(sf.getAbsolutePath(), false, true);
                return;
            }
        }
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
        if (st != null) {
            pendingAudioTrack = st.audioTrack;
            pendingSubTrack = st.subTrack;
            pendingSubUri = st.subUri;
            aspectMode = st.aspect >= 0 && st.aspect < ASPECT_NAMES.length
                    ? st.aspect : ASPECT_FIT;
            // Per-video speed memory (2.4): this video's own speed wins;
            // unset falls back to the global default.
            currentSpeed = st.speed > 0
                    ? st.speed : AppSettings.defaultSpeed(this);
        } else {
            aspectMode = ASPECT_FIT;
            currentSpeed = AppSettings.defaultSpeed(this);
        }
        resetZoom();
        cachedFrameMs = 0;
        applyAspect();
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
            try {
                mp.selectTrack(pendingAudioTrack);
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
        // embedded timed text both land on this TextView.
        subtitleText.setTypeface(AppSettings.subTypeface(this));
        subtitleText.setTextSize(AppSettings.subSizeSp(this));
        subtitleText.setTextColor(AppSettings.subColorValue(this));
        subtitleText.setBackgroundColor(AppSettings.subBgValue(this));
        float d = getResources().getDisplayMetrics().density;
        int padH = Math.round(10 * d);
        int padV = Math.round(4 * d);
        subtitleText.setPadding(padH, padV, padH, padV);
        subtitleText.setShadowLayer(3f, 0f, 1.5f, 0xCC000000);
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

    private void showSubtitleSettings() {
        String fontName = AppSettings.subFontName(this);
        String[] rows = {
                "Text size: " + AppSettings.SUB_SIZE_LABELS[AppSettings.subSize(this)],
                "Text color: " + AppSettings.SUB_COLOR_LABELS[AppSettings.subColor(this)],
                "Background: " + AppSettings.SUB_BG_LABELS[AppSettings.subBg(this)],
                "Delay: " + formatDelay(AppSettings.subDelayMs(this)),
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

    /** Display name of a picked document, or null when unavailable. */
    private String fontDisplayName(Uri uri) {
        Cursor c = null;
        try {
            c = getContentResolver().query(uri,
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
    private static boolean hasFontMagic(File f) {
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

    /**
     * Imports the picked font on a background thread: copies it into
     * private storage, validates it (extension, magic bytes, and an
     * actual Typeface load), and only then makes it the active font.
     * Any failure keeps the previous font untouched.
     */
    private void importFont(final Uri uri) {
        Toast.makeText(this, "Importing font…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            String error = null;
            String displayName = fontDisplayName(uri);
            File tmp = new File(getFilesDir(), "subtitle-font.tmp");
            try {
                if (displayName != null) {
                    String lower = displayName.toLowerCase(Locale.US);
                    if (!lower.endsWith(".ttf") && !lower.endsWith(".otf")
                            && !lower.endsWith(".ttc")) {
                        throw new Exception("not a .ttf or .otf font file");
                    }
                }
                long total = 0;
                try (InputStream in = getContentResolver()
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
                File dest = AppSettings.subFontFile(PlayerActivity.this);
                if (dest.exists() && !dest.delete()) {
                    throw new Exception("could not replace previous font");
                }
                if (!tmp.renameTo(dest)) {
                    throw new Exception("could not store the font");
                }
                if (displayName == null || displayName.isEmpty()) {
                    displayName = "Imported font";
                }
            } catch (Exception e) {
                error = e.getMessage() != null
                        ? e.getMessage() : "import failed";
                try {
                    if (tmp.exists()) tmp.delete();
                } catch (Exception ignored) { }
            }
            final String failure = error;
            final String name = displayName;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (failure != null) {
                    Toast.makeText(PlayerActivity.this,
                            "Font not imported: " + failure,
                            Toast.LENGTH_LONG).show();
                } else {
                    AppSettings.setSubFontName(PlayerActivity.this, name);
                    applySubtitleStyle();
                    Toast.makeText(PlayerActivity.this,
                            "Subtitle font: " + name,
                            Toast.LENGTH_SHORT).show();
                }
                scheduleHide();
            });
        }, "vyron-font-import").start();
    }

    // ------------------------------------------------------------------
    // Frame step (2.3)
    // ------------------------------------------------------------------

    /** Steps one frame while paused (seeking to the frame boundary). */
    private void frameStep(int direction) {
        if (!prepared) return;
        if (videoView.isPlaying()) {
            videoView.pause();
            updatePlayPauseIcon();
        }
        int target = videoView.getCurrentPosition() + direction * frameStepMs();
        int dur = videoView.getDuration();
        if (target < 0) target = 0;
        if (dur > 0 && target > dur) target = dur;
        videoView.seekTo(target);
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
        if (zoomScale > 1f) {
            menu.getMenu().add(0, 11, 0,
                    "Zoom (" + Math.round(zoomScale * 100f) + "%) — reset");
        }
        menu.getMenu().add(0, 12, 0, "Play in background (audio only)");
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
                    repeatMode = (repeatMode + 1) % REPEAT_NAMES.length;
                    Toast.makeText(this, "Repeat: " + REPEAT_NAMES[repeatMode],
                            Toast.LENGTH_SHORT).show();
                    scheduleHide();
                    return true;
                case 6:
                    shuffle = !shuffle;
                    if (!shuffle) playHistory.clear();
                    Toast.makeText(this, "Shuffle " + (shuffle ? "on" : "off"),
                            Toast.LENGTH_SHORT).show();
                    scheduleHide();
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

    /**
     * The shared handoff (2.6): captures the position and starts the
     * background service on the current queue. The caller pauses the
     * VideoView, so the audio never doubles.
     */
    private boolean handOffToBackground() {
        if (bgHandedOff || !prepared || currentPath == null) return false;
        int pos = videoView.getCurrentPosition();
        savePosition();
        PlaybackService.start(this, qPaths, qUris, qTitles, qIds,
                qIndex, pos, currentSpeed);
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
    private void tryAutoHandoff() {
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
        // The earliest reliable "user is leaving" signal: the app is
        // still in the foreground here, so starting the foreground
        // service is always allowed.
        tryAutoHandoff();
    }

    @Override
    protected void onResume() {
        super.onResume();
        internalNav = false;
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
                    videoView.start();
                    updatePlayPauseIcon();
                }
            });
        }
    }

    /** Cycles the A-B loop state: set A → set B → clear. */
    private void handleAbLoop() {
        if (!prepared) return;
        int pos = videoView.getCurrentPosition();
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
        if (!prepared || completed || videoView == null || currentPath == null) return;
        int pos = videoView.getCurrentPosition();
        int dur = videoView.getDuration();
        if (pos > 0 && dur > 0 && pos < dur - 5000) {
            db.savePosition(currentPath, pos, dur);
        }
    }

    private void togglePlayPause() {
        if (!prepared) return;
        if (videoView.isPlaying()) {
            videoView.pause();
            savePosition();
            overlay.setVisibility(View.VISIBLE);
            handler.removeCallbacks(hideRunnable);
        } else {
            if (completed) {
                completed = false;
                db.setCompleted(currentPath, false);
                videoView.seekTo(0);
            }
            videoView.start();
            scheduleHide();
        }
        updatePlayPauseIcon();
    }

    private void updatePlayPauseIcon() {
        boolean playing = videoView != null && videoView.isPlaying();
        int icon = playing
                ? android.R.drawable.ic_media_pause
                : android.R.drawable.ic_media_play;
        playPauseBtn.setImageResource(icon);
        playCenterBtn.setImageResource(icon);
    }

    private void seekBy(int deltaMs) {
        if (!prepared) return;
        int target = videoView.getCurrentPosition() + deltaMs;
        int dur = videoView.getDuration();
        if (target < 0) target = 0;
        if (dur > 0 && target > dur) target = dur;
        videoView.seekTo(target);
        scheduleHide();
    }

    private void cycleSpeed() {
        int next = (speedIndexOf(currentSpeed) + 1) % SPEEDS.length;
        changeSpeed(SPEEDS[next]);
        scheduleHide();
    }

    /** Sets the user's chosen speed and remembers it for this video (2.4). */
    private void changeSpeed(float speed) {
        currentSpeed = speed;
        applySpeed();
        if (currentPath != null) {
            db.setSpeed(currentPath, speed);
        }
    }

    private void applySpeed() {
        // While long-press boosting, the effective speed is 2x; the button
        // keeps showing the user's chosen base speed.
        float s = boosting ? 2.0f : currentSpeed;
        speedBtn.setText(trimSpeed(currentSpeed) + "×");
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
            overlay.setVisibility(View.GONE);
            handler.removeCallbacks(hideRunnable);
        } else {
            overlay.setVisibility(View.VISIBLE);
            scheduleHide();
        }
    }

    private void scheduleHide() {
        handler.removeCallbacks(hideRunnable);
        handler.postDelayed(hideRunnable, HIDE_DELAY_MS);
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
    }

    @Override
    protected void onPause() {
        super.onPause();
        // Belt-and-braces with onUserLeaveHint: whichever fires
        // first performs the auto-handoff (2.6); the pause below
        // then silences this VideoView so the audio never doubles.
        tryAutoHandoff();
        endBoost();
        savePosition();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode()) {
            // Entering picture-in-picture: keep playing.
            return;
        }
        if (videoView != null && videoView.isPlaying()) {
            videoView.pause();
        }
        updatePlayPauseIcon();
    }

    @Override
    protected void onDestroy() {
        savePosition();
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
        if (db != null) db.close();
        super.onDestroy();
    }
}
