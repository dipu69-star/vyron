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

/**
 * Full-screen player with an MX Player-style interface:
 * auto-rotate that follows the video's shape (with lock-landscape /
 * lock-portrait overrides), auto-hiding control overlay, touch gestures
 * (left-half vertical swipe = brightness, right-half vertical swipe =
 * volume, horizontal swipe = seek), screen lock, aspect-ratio modes,
 * audio/subtitle track pickers, a sleep timer and PiP.
 */
public class PlayerActivity extends Activity {

    public static final String EXTRA_ID = "video_id";
    public static final String EXTRA_URI = "video_uri";
    public static final String EXTRA_TITLE = "video_title";

    private static final float[] SPEEDS = {0.5f, 1.0f, 1.25f, 1.5f, 2.0f};
    private static final long HIDE_DELAY_MS = 3000;
    private static final long TICK_MS = 500;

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

    private AudioManager audioManager;
    private int maxVolume = 0;
    private float touchSlop = 24f;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private long videoId;
    private int speedIndex = 1; // 1.0x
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
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_player);

        videoId = getIntent().getLongExtra(EXTRA_ID, -1);
        String uriStr = getIntent().getStringExtra(EXTRA_URI);
        String title = getIntent().getStringExtra(EXTRA_TITLE);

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
        TextView titleView = findViewById(R.id.player_title);
        titleView.setText(title == null ? "" : title);

        hideSystemUi();

        findViewById(R.id.btn_back).setOnClickListener(v -> finish());
        playPauseBtn.setOnClickListener(v -> togglePlayPause());
        playCenterBtn.setOnClickListener(v -> togglePlayPause());
        findViewById(R.id.btn_rew).setOnClickListener(v -> seekBy(-10_000));
        findViewById(R.id.btn_ff).setOnClickListener(v -> seekBy(10_000));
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

        if (uriStr == null) {
            finish();
            return;
        }
        videoView.setVideoURI(Uri.parse(uriStr));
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
            // Resume where the user left off.
            long saved = getPrefs().getLong(key(), 0);
            if (saved > 5000 && dur > 0 && saved < dur - 5000) {
                videoView.seekTo((int) saved);
            }
            applySpeed();
            videoView.start();
            updatePlayPauseIcon();
            scheduleHide();
        });
        videoView.setOnCompletionListener(mp -> {
            completed = true;
            clearPosition();
            updatePlayPauseIcon();
            if (locked) {
                showUnlockBriefly();
            } else {
                overlay.setVisibility(View.VISIBLE);
                handler.removeCallbacks(hideRunnable);
            }
        });
        videoView.setOnErrorListener((mp, what, extra) -> {
            if (!locked) {
                overlay.setVisibility(View.VISIBLE);
            }
            return false;
        });

        handler.post(tickRunnable);
        handler.postDelayed(saveRunnable, 5000);
        scheduleHide();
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
                return true;

            case MotionEvent.ACTION_MOVE: {
                if (locked) return true;
                float dx = event.getX() - downX;
                float dy = event.getY() - downY;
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
                    if (locked) {
                        showUnlockBriefly();
                    } else {
                        toggleOverlay();
                    }
                    v.performClick();
                }
                return true;
            }

            default:
                return true;
        }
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
        menu.getMenu().add(0, 1, 0, "Playback speed (" + trimSpeed(SPEEDS[speedIndex]) + "×)");
        menu.getMenu().add(0, 2, 0, "Aspect ratio (" + ASPECT_NAMES[aspectMode] + ")");
        menu.getMenu().add(0, 3, 0, "Orientation (" + ORIENT_NAMES[orientationMode] + ")");
        menu.getMenu().add(0, 4, 0, sleepMinutes > 0
                ? "Sleep timer (" + sleepMinutes + " min)" : "Sleep timer");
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
                default:
                    return false;
            }
        });
        menu.show();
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
                .setSingleChoiceItems(labels, speedIndex, (dialog, which) -> {
                    speedIndex = which;
                    applySpeed();
                    dialog.dismiss();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ------------------------------------------------------------------
    // Existing v1.0 behaviour
    // ------------------------------------------------------------------

    private SharedPreferences getPrefs() {
        return getSharedPreferences(VideoAdapter.PREFS_POSITIONS, MODE_PRIVATE);
    }

    private String key() {
        return String.valueOf(videoId);
    }

    private void savePosition() {
        if (!prepared || completed || videoView == null) return;
        int pos = videoView.getCurrentPosition();
        int dur = videoView.getDuration();
        if (pos > 0 && dur > 0 && pos < dur - 5000) {
            getPrefs().edit().putLong(key(), pos).apply();
        }
    }

    private void clearPosition() {
        getPrefs().edit().remove(key()).apply();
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
        speedIndex = (speedIndex + 1) % SPEEDS.length;
        applySpeed();
        scheduleHide();
    }

    private void applySpeed() {
        float s = SPEEDS[speedIndex];
        speedBtn.setText(trimSpeed(s) + "×");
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
        super.onDestroy();
    }
}
