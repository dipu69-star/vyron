package io.github.dipu69_star.vyron;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PictureInPictureParams;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Rational;
import android.view.Gravity;
import android.view.MotionEvent;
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

import java.util.ArrayList;
import java.util.List;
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
            }
            handler.postDelayed(this, TICK_MS);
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
        findViewById(R.id.btn_subs).setOnClickListener(v -> showTrackPicker(false));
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
            // pre-2.0 SharedPreferences store as a fallback).
            long saved = savedPositionMs();
            if (saved > 5000 && dur > 0 && saved < dur - 5000) {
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
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                downY = event.getY();
                gestureMode = GESTURE_NONE;
                gestureActive = false;
                pendingSeekTarget = -1;
                if (audioManager != null) {
                    startVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
                }
                startBrightness = currentBrightness();
                startPosition = prepared ? videoView.getCurrentPosition() : 0;
                handler.removeCallbacks(hideIndicatorsRunnable);
                if (!locked && prepared) {
                    handler.removeCallbacks(longPressRunnable);
                    handler.postDelayed(longPressRunnable, LONG_PRESS_MS);
                }
                return true;

            case MotionEvent.ACTION_MOVE: {
                if (locked) return true;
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
                    handleTap(v, event.getX());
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
        Toast.makeText(this, "Aspect: " + ASPECT_NAMES[aspectMode],
                Toast.LENGTH_SHORT).show();
        scheduleHide();
    }

    private void applyAspect() {
        FrameLayout.LayoutParams lp =
                (FrameLayout.LayoutParams) videoView.getLayoutParams();
        lp.gravity = Gravity.CENTER;
        int cw = videoContainer.getWidth();
        int ch = videoContainer.getHeight();
        if (aspectMode == ASPECT_STRETCH) {
            videoView.setStretch(true);
            lp.width = FrameLayout.LayoutParams.MATCH_PARENT;
            lp.height = FrameLayout.LayoutParams.MATCH_PARENT;
        } else if (aspectMode == ASPECT_CROP && videoWidth > 0 && videoHeight > 0
                && cw > 0 && ch > 0) {
            videoView.setStretch(false);
            float scale = Math.max((float) cw / videoWidth, (float) ch / videoHeight);
            lp.width = Math.round(videoWidth * scale);
            lp.height = Math.round(videoHeight * scale);
        } else {
            // FIT (also the fallback until the video size is known).
            videoView.setStretch(false);
            lp.width = FrameLayout.LayoutParams.MATCH_PARENT;
            lp.height = FrameLayout.LayoutParams.MATCH_PARENT;
            if (aspectMode == ASPECT_CROP && (cw <= 0 || ch <= 0)) {
                videoContainer.post(this::applyAspect);
            }
        }
        videoView.setLayoutParams(lp);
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
                            currentSpeed = SPEEDS[which];
                            applySpeed();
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
        currentSpeed = SPEEDS[next];
        applySpeed();
        scheduleHide();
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
