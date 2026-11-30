package io.github.dipu69_star.vyron;

import android.app.Activity;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.media.PlaybackParams;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.VideoView;

/** Full-screen player with a custom auto-hiding control overlay and resume support. */
public class PlayerActivity extends Activity {

    public static final String EXTRA_ID = "video_id";
    public static final String EXTRA_URI = "video_uri";
    public static final String EXTRA_TITLE = "video_title";

    private static final float[] SPEEDS = {0.5f, 1.0f, 1.25f, 1.5f, 2.0f};
    private static final long HIDE_DELAY_MS = 3000;
    private static final long TICK_MS = 500;

    private VideoView videoView;
    private android.media.MediaPlayer mediaPlayer;
    private LinearLayout overlay;
    private ImageButton playPauseBtn;
    private TextView speedBtn;
    private SeekBar seekBar;
    private TextView timeCurrent;
    private TextView timeTotal;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private long videoId;
    private int speedIndex = 1; // 1.0x
    private boolean prepared = false;
    private boolean completed = false;
    private boolean scrubbing = false;
    private boolean landscape = true;

    private final Runnable hideRunnable = () -> {
        if (videoView != null && videoView.isPlaying()) {
            overlay.setVisibility(View.GONE);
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

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_player);

        videoId = getIntent().getLongExtra(EXTRA_ID, -1);
        String uriStr = getIntent().getStringExtra(EXTRA_URI);
        String title = getIntent().getStringExtra(EXTRA_TITLE);

        videoView = findViewById(R.id.video_view);
        overlay = findViewById(R.id.controls_overlay);
        playPauseBtn = findViewById(R.id.btn_play_pause);
        speedBtn = findViewById(R.id.btn_speed);
        seekBar = findViewById(R.id.seek_bar);
        timeCurrent = findViewById(R.id.time_current);
        timeTotal = findViewById(R.id.time_total);
        TextView titleView = findViewById(R.id.player_title);
        titleView.setText(title == null ? "" : title);

        hideSystemUi();

        findViewById(R.id.btn_back).setOnClickListener(v -> finish());
        playPauseBtn.setOnClickListener(v -> togglePlayPause());
        findViewById(R.id.btn_rew).setOnClickListener(v -> seekBy(-10_000));
        findViewById(R.id.btn_ff).setOnClickListener(v -> seekBy(10_000));
        speedBtn.setOnClickListener(v -> cycleSpeed());
        findViewById(R.id.btn_rotate).setOnClickListener(v -> toggleOrientation());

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

        videoView.setOnTouchListener((v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_UP) {
                toggleOverlay();
                v.performClick();
            }
            return true;
        });
        overlay.setOnTouchListener((v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_UP) {
                // Taps on empty overlay space hide it again; control taps are consumed by the buttons.
                scheduleHide();
            }
            return false;
        });

        if (uriStr == null) {
            finish();
            return;
        }
        videoView.setVideoURI(Uri.parse(uriStr));
        videoView.setOnPreparedListener(mp -> {
            mediaPlayer = mp;
            prepared = true;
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
            overlay.setVisibility(View.VISIBLE);
            handler.removeCallbacks(hideRunnable);
        });
        videoView.setOnErrorListener((mp, what, extra) -> {
            overlay.setVisibility(View.VISIBLE);
            return false;
        });

        handler.post(tickRunnable);
        handler.postDelayed(saveRunnable, 5000);
        scheduleHide();
    }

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
        playPauseBtn.setImageResource(playing
                ? android.R.drawable.ic_media_pause
                : android.R.drawable.ic_media_play);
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

    private void toggleOrientation() {
        landscape = !landscape;
        setRequestedOrientation(landscape
                ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        scheduleHide();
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
    protected void onPause() {
        super.onPause();
        savePosition();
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
        super.onDestroy();
    }
}
