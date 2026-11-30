package io.github.dipu69_star.vyron;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;

/**
 * Shorts mode (2.1): full-screen vertical playback of the library's
 * portrait videos. Swipe up = next, swipe down = previous (the stage
 * slides), tap = play/pause, playback starts automatically. The rail
 * offers Favorite (persisted in play_state), Share, file Info and a
 * playback-speed cycler. Positions, play counts and completion are
 * recorded in the same VyronDb play_state the main player uses.
 *
 * Launched with the same queue extras as {@link PlayerActivity}.
 */
public class ShortsActivity extends Activity {

    private static final float[] SPEEDS =
            {0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 3.0f, 4.0f};
    private static final long TICK_MS = 250;

    private AspectVideoView videoView;
    private FrameLayout stage;
    private TextView titleView;
    private TextView favBtn;
    private TextView speedBtn;
    private ImageView pauseIcon;
    private ProgressBar progress;

    private VyronDb db;
    private MediaPlayer mediaPlayer;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private ArrayList<String> qPaths = new ArrayList<>();
    private ArrayList<String> qUris = new ArrayList<>();
    private ArrayList<String> qTitles = new ArrayList<>();
    private int qIndex = 0;
    private String currentPath;
    private float currentSpeed = 1.0f;
    private boolean prepared = false;
    private boolean completed = false;
    private boolean favCurrent = false;
    private int accentColor = Color.WHITE;
    private boolean animating = false;

    // Touch state
    private float downX = 0f;
    private float downY = 0f;
    private long downTimeMs = 0;

    private final Runnable tickRunnable = new Runnable() {
        @Override
        public void run() {
            if (prepared && videoView != null) {
                int dur = videoView.getDuration();
                if (dur > 0) {
                    progress.setProgress(
                            videoView.getCurrentPosition() * 1000 / dur);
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
        // Accent overlay (Settings → Accent color) before inflation.
        getTheme().applyStyle(AppSettings.accentStyleRes(this), true);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_shorts);

        TypedValue tv = new TypedValue();
        if (getTheme().resolveAttribute(R.attr.vyronAccent, tv, true)) {
            accentColor = tv.data;
        }

        db = new VyronDb(this);
        buildQueue();
        if (qPaths.isEmpty()) {
            finish();
            return;
        }
        currentSpeed = AppSettings.defaultSpeed(this);

        stage = findViewById(R.id.shorts_stage);
        videoView = findViewById(R.id.shorts_video);
        titleView = findViewById(R.id.shorts_title);
        favBtn = findViewById(R.id.btn_short_fav);
        speedBtn = findViewById(R.id.btn_short_speed);
        pauseIcon = findViewById(R.id.shorts_pause_icon);
        progress = findViewById(R.id.shorts_progress);

        hideSystemUi();

        favBtn.setOnClickListener(v -> {
            favCurrent = !favCurrent;
            db.setFavorite(currentPath, favCurrent);
            updateFavButton();
            Toast.makeText(this, favCurrent ? "Added to favorites"
                    : "Removed from favorites", Toast.LENGTH_SHORT).show();
        });
        findViewById(R.id.btn_short_share).setOnClickListener(v -> shareCurrent());
        findViewById(R.id.btn_short_info).setOnClickListener(v -> showInfo());
        speedBtn.setOnClickListener(v -> cycleSpeed());
        speedBtn.setText(trimSpeed(currentSpeed) + "×");

        videoView.setOnTouchListener(this::onVideoTouch);
        videoView.setOnPreparedListener(mp -> {
            mediaPlayer = mp;
            prepared = true;
            // Resume like the main player: unfinished positions continue.
            VyronDb.State st = db.getState(currentPath);
            int dur = videoView.getDuration();
            if (st != null && !st.completed && st.position > 5000
                    && dur > 0 && st.position < dur - 5000) {
                videoView.seekTo((int) st.position);
            }
            applySpeed();
            videoView.start();
            pauseIcon.setVisibility(View.GONE);
        });
        videoView.setOnCompletionListener(mp -> {
            // Shorts loop: record the completed watch, then play again.
            db.setCompleted(currentPath, true);
            videoView.seekTo(0);
            videoView.start();
        });
        videoView.setOnErrorListener((mp, what, extra) -> {
            // Consume the error (3.1) so the system never shows its raw
            // "Can't play this video." dialog; toast + skip instead.
            onPlaybackError();
            return true;
        });

        handler.post(tickRunnable);
        handler.postDelayed(saveRunnable, 5000);
        loadItem(qIndex, 0);
    }

    /**
     * Playback failed (3.1): the error is consumed so the system never
     * shows its raw dialog; Shorts stays framework-only, so the file is
     * explained with a toast and playback skips to the next short —
     * or leaves gracefully when there is none.
     */
    private void onPlaybackError() {
        if (isFinishing() || isDestroyed()) return;
        try {
            videoView.stopPlayback();
        } catch (Exception ignored) {
        }
        Toast.makeText(this, UnsupportedPlayback.TITLE + " — "
                        + UnsupportedPlayback.EXPLANATION,
                Toast.LENGTH_LONG).show();
        if (qIndex + 1 < qPaths.size()) {
            loadItem(qIndex + 1, +1);
        } else {
            finish();
        }
    }

    // ------------------------------------------------------------------
    // Queue
    // ------------------------------------------------------------------

    private void buildQueue() {
        ArrayList<String> paths = getIntent().getStringArrayListExtra(PlayerActivity.EXTRA_PATHS);
        ArrayList<String> uris = getIntent().getStringArrayListExtra(PlayerActivity.EXTRA_URIS);
        ArrayList<String> titles = getIntent().getStringArrayListExtra(PlayerActivity.EXTRA_TITLES);
        if (paths != null && uris != null && titles != null && !paths.isEmpty()
                && paths.size() == uris.size() && paths.size() == titles.size()) {
            qPaths = paths;
            qUris = uris;
            qTitles = titles;
        }
        qIndex = getIntent().getIntExtra(PlayerActivity.EXTRA_INDEX, 0);
        if (qIndex < 0 || qIndex >= qPaths.size()) qIndex = 0;
    }

    /**
     * Loads queue item {@code index}. {@code direction} animates the stage:
     * +1 slides up (next), -1 slides down (previous), 0 no animation.
     */
    private void loadItem(int index, int direction) {
        if (index < 0 || index >= qPaths.size()) return;
        qIndex = index;
        currentPath = qPaths.get(index);
        titleView.setText(qTitles.get(index));
        prepared = false;
        completed = false;
        progress.setProgress(0);
        // Watch history (3.4): off, plays are not recorded.
        if (AppSettings.watchHistory(this)) {
            db.markOpened(currentPath);
        }
        favCurrent = db.isFavorite(currentPath);
        updateFavButton();

        if (direction == 0 || stage.getHeight() <= 0) {
            videoView.setVideoURI(Uri.parse(qUris.get(index)));
            return;
        }
        final int h = stage.getHeight();
        final int target = index;
        animating = true;
        stage.animate()
                .translationY(direction > 0 ? -h : h)
                .setDuration(160)
                .withEndAction(() -> {
                    videoView.setVideoURI(Uri.parse(qUris.get(target)));
                    stage.setTranslationY(direction > 0 ? h : -h);
                    stage.animate()
                            .translationY(0)
                            .setDuration(160)
                            .withEndAction(() -> animating = false)
                            .start();
                })
                .start();
    }

    private void goNext() {
        if (qIndex + 1 < qPaths.size()) {
            savePosition();
            loadItem(qIndex + 1, +1);
        }
    }

    private void goPrevious() {
        if (qIndex > 0) {
            savePosition();
            loadItem(qIndex - 1, -1);
        }
    }

    // ------------------------------------------------------------------
    // Touch: vertical swipe switches, tap toggles play/pause
    // ------------------------------------------------------------------

    private boolean onVideoTouch(View v, MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                downY = event.getY();
                downTimeMs = android.os.SystemClock.uptimeMillis();
                return true;
            case MotionEvent.ACTION_UP: {
                if (animating) return true;
                float dx = event.getX() - downX;
                float dy = event.getY() - downY;
                float slop = 48f * getResources().getDisplayMetrics().density;
                long dt = android.os.SystemClock.uptimeMillis() - downTimeMs;
                if (Math.abs(dy) > slop && Math.abs(dy) > Math.abs(dx) * 1.5f) {
                    if (dy < 0) {
                        goNext();
                    } else {
                        goPrevious();
                    }
                } else if (Math.abs(dx) < slop && Math.abs(dy) < slop && dt < 400) {
                    togglePlayPause();
                    v.performClick();
                }
                return true;
            }
            default:
                return true;
        }
    }

    private void togglePlayPause() {
        if (!prepared) return;
        if (videoView.isPlaying()) {
            videoView.pause();
            savePosition();
            pauseIcon.setVisibility(View.VISIBLE);
        } else {
            videoView.start();
            pauseIcon.setVisibility(View.GONE);
        }
    }

    // ------------------------------------------------------------------
    // Rail actions
    // ------------------------------------------------------------------

    private void updateFavButton() {
        favBtn.setTextColor(favCurrent ? accentColor : Color.WHITE);
    }

    private void shareCurrent() {
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType("video/*");
        share.putExtra(Intent.EXTRA_STREAM, Uri.parse(qUris.get(qIndex)));
        share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(share, "Share video"));
    }

    private void showInfo() {
        // The queue carries library keys (paths) for local shorts; look the
        // metadata up fresh from MediaStore via the path.
        String path = currentPath;
        String name = qTitles.get(qIndex);
        StringBuilder sb = new StringBuilder();
        sb.append("Name: ").append(name).append('\n');
        android.database.Cursor c = null;
        try {
            c = getContentResolver().query(
                    android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    new String[]{android.provider.MediaStore.Video.Media.SIZE,
                            android.provider.MediaStore.Video.Media.DURATION,
                            android.provider.MediaStore.Video.Media.WIDTH,
                            android.provider.MediaStore.Video.Media.HEIGHT},
                    android.provider.MediaStore.Video.Media.DATA + "=?",
                    new String[]{path}, null);
            if (c != null && c.moveToFirst()) {
                long size = c.getLong(0);
                long dur = c.getLong(1);
                int w = c.getInt(2);
                int h = c.getInt(3);
                sb.append("Size: ").append(VideoItem.formatSize(size)).append('\n');
                sb.append("Duration: ").append(VideoItem.formatDuration(dur)).append('\n');
                if (w > 0 && h > 0) {
                    sb.append("Resolution: ").append(w).append("×").append(h).append('\n');
                }
            }
        } catch (Exception ignored) {
            // Fall through with just the name.
        } finally {
            if (c != null) c.close();
        }
        sb.append("Path: ").append(path);
        new AlertDialog.Builder(this)
                .setTitle("Video info")
                .setMessage(sb.toString())
                .setPositiveButton("OK", null)
                .show();
    }

    private void cycleSpeed() {
        int next = 0;
        for (int i = 0; i < SPEEDS.length; i++) {
            if (SPEEDS[i] == currentSpeed) {
                next = (i + 1) % SPEEDS.length;
                break;
            }
            if (SPEEDS[i] < currentSpeed) next = i + 1;
        }
        currentSpeed = SPEEDS[next % SPEEDS.length];
        speedBtn.setText(trimSpeed(currentSpeed) + "×");
        applySpeed();
    }

    private void applySpeed() {
        try {
            if (mediaPlayer != null) {
                mediaPlayer.setPlaybackParams(new PlaybackParams().setSpeed(currentSpeed));
            }
        } catch (Exception ignored) {
            // Some devices refuse speed changes for certain codecs.
        }
    }

    private static String trimSpeed(float s) {
        if (s == Math.floor(s)) return String.valueOf((int) s) + ".0";
        return String.valueOf(s);
    }

    // ------------------------------------------------------------------
    // Persistence + lifecycle
    // ------------------------------------------------------------------

    private void savePosition() {
        if (!prepared || completed || videoView == null || currentPath == null) return;
        int pos = videoView.getCurrentPosition();
        int dur = videoView.getDuration();
        if (pos > 0 && dur > 0 && pos < dur - 5000) {
            db.savePosition(currentPath, pos, dur);
        }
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
            pauseIcon.setVisibility(View.VISIBLE);
        }
    }

    @Override
    protected void onDestroy() {
        savePosition();
        handler.removeCallbacks(tickRunnable);
        handler.removeCallbacks(saveRunnable);
        if (db != null) db.close();
        super.onDestroy();
    }
}
