package io.github.dipu69_star.vyron;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Background playback (2.4): a foreground service that keeps the
 * current video's AUDIO playing after the player closes, with a
 * media notification (previous / play-pause / next / close) and an
 * in-app mini player in MainActivity.
 *
 * Honest scope: in the background this is audio-only. The video
 * surface returns when the player reopens (mini player tap), which
 * reclaims playback at the same position and stops this service.
 * Picture-in-picture (already in the player) remains the way to keep
 * video visible in a small window.
 *
 * The queue lives in a static session because the service and the
 * activities share one process; UI components observe it through
 * {@link Listener} instead of broadcasts.
 */
public class PlaybackService extends Service {

    private static final String CHANNEL_ID = "vyron_playback";
    private static final int NOTIFICATION_ID = 4201;

    private static final String ACTION_START = "io.github.dipu69_star.vyron.BG_START";
    private static final String ACTION_TOGGLE = "io.github.dipu69_star.vyron.BG_TOGGLE";
    private static final String ACTION_NEXT = "io.github.dipu69_star.vyron.BG_NEXT";
    private static final String ACTION_PREV = "io.github.dipu69_star.vyron.BG_PREV";
    private static final String ACTION_STOP = "io.github.dipu69_star.vyron.BG_STOP";
    private static final String EXTRA_POSITION = "bg_position";

    /** The queue handed over by the player (or null when inactive). */
    public static class Session {
        public final ArrayList<String> keys;
        public final ArrayList<String> uris;
        public final ArrayList<String> titles;
        public final ArrayList<Long> ids;
        public int index;
        public final float speed;

        Session(ArrayList<String> keys, ArrayList<String> uris,
                ArrayList<String> titles, ArrayList<Long> ids,
                int index, float speed) {
            this.keys = keys;
            this.uris = uris;
            this.titles = titles;
            this.ids = ids;
            this.index = index;
            this.speed = speed;
        }

        public String key() {
            return keys.get(index);
        }

        public String title() {
            return titles.get(index);
        }
    }

    public interface Listener {
        void onPlaybackSessionChanged();
    }

    private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();
    private static Session session;
    private static PlaybackService instance;
    /** Last background-play failure, for the UI to surface (2.6). */
    private static String lastError;

    private MediaPlayer player;
    private VyronDb db;
    private AudioManager audioManager;
    private AudioFocusRequest focusRequest;
    private boolean focusHeld;
    private boolean prepared;
    private boolean wantPlay = true;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final Runnable saveTick = new Runnable() {
        @Override
        public void run() {
            savePosition();
            handler.postDelayed(this, 5000);
        }
    };

    private final AudioManager.OnAudioFocusChangeListener focusListener =
            focusChange -> {
                // Simple and predictable: any focus loss pauses; the
                // user resumes from the notification / mini player.
                if (focusChange == AudioManager.AUDIOFOCUS_LOSS
                        || focusChange
                                == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                    pausePlayback();
                }
            };

    // ------------------------------------------------------------------
    // Static API used by the player and MainActivity
    // ------------------------------------------------------------------

    public static void addListener(Listener l) {
        if (!LISTENERS.contains(l)) LISTENERS.add(l);
    }

    public static void removeListener(Listener l) {
        LISTENERS.remove(l);
    }

    private static void notifyListeners() {
        for (Listener l : LISTENERS) l.onPlaybackSessionChanged();
    }

    public static boolean isActive() {
        return instance != null && session != null;
    }

    public static Session session() {
        return session;
    }

    public static boolean isPlaying() {
        return instance != null && instance.player != null
                && instance.prepared && instance.player.isPlaying();
    }

    /** Current position in ms, or 0 when nothing is loaded. */
    public static int currentPosition() {
        if (instance == null || instance.player == null
                || !instance.prepared) {
            return 0;
        }
        try {
            return instance.player.getCurrentPosition();
        } catch (Exception e) {
            return 0;
        }
    }

    /** The last background-play failure message, or null (2.6). */
    public static String lastError() {
        return lastError;
    }

    /** Starts (or replaces) background playback of a queue. */
    public static void start(Context context, ArrayList<String> keys,
                             ArrayList<String> uris, ArrayList<String> titles,
                             ArrayList<Long> ids, int index,
                             int positionMs, float speed) {
        lastError = null;
        session = new Session(keys, uris, titles, ids, index, speed);
        Intent intent = new Intent(context, PlaybackService.class);
        intent.setAction(ACTION_START);
        intent.putExtra(EXTRA_POSITION, positionMs);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent);
        } else {
            context.startService(intent);
        }
        notifyListeners();
    }

    /** Sends a control action (notification buttons / mini player). */
    public static void control(Context context, String action) {
        // Only a live service can take controls; startService() for a
        // dead one would throw from the background on modern Android.
        if (instance == null) return;
        Intent intent = new Intent(context, PlaybackService.class);
        intent.setAction(action);
        context.startService(intent);
    }

    public static void toggle(Context context) {
        control(context, ACTION_TOGGLE);
    }

    public static void next(Context context) {
        control(context, ACTION_NEXT);
    }

    public static void previous(Context context) {
        control(context, ACTION_PREV);
    }

    /** Stops the service entirely (mini-player close, reclaim, or a
     *  new foreground playback taking over). */
    public static void stop(Context context) {
        context.stopService(new Intent(context, PlaybackService.class));
        session = null;
        notifyListeners();
    }

    // ------------------------------------------------------------------
    // Service lifecycle
    // ------------------------------------------------------------------

    /** Headset-disconnect pause (vc22 audit fix): PlayerActivity's
     *  noisy receiver dies with the activity, so without this the
     *  "Pause on disconnect" setting did nothing at all during
     *  background playback. */
    private final android.content.BroadcastReceiver noisyReceiver =
            new android.content.BroadcastReceiver() {
                @Override
                public void onReceive(android.content.Context context,
                                      android.content.Intent intent) {
                    if (!AppSettings.pauseOnDisconnect(
                            PlaybackService.this)) {
                        return;
                    }
                    if (isPlaying()) pausePlayback();
                }
            };

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        db = new VyronDb(this);
        audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
        try {
            registerReceiver(noisyReceiver,
                    new android.content.IntentFilter(
                            AudioManager.ACTION_AUDIO_BECOMING_NOISY));
        } catch (Exception ignored) {
        }
        createChannel();
        player = new MediaPlayer();
        player.setWakeMode(getApplicationContext(),
                PowerManager.PARTIAL_WAKE_LOCK);
        player.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                .build());
        player.setOnPreparedListener(mp -> {
            prepared = true;
            lastError = null;
            int pos = pendingPosition;
            pendingPosition = 0;
            if (pos > 0) mp.seekTo(pos);
            try {
                mp.setPlaybackParams(
                        new PlaybackParams().setSpeed(sessionSpeed()));
            } catch (Exception ignored) {
            }
            if (wantPlay) {
                try {
                    mp.start();
                } catch (Exception e) {
                    failPlayback("could not start playback");
                    return;
                }
            }
            updateNotification();
            notifyListeners();
        });
        player.setOnCompletionListener(mp -> onTrackCompleted());
        player.setOnErrorListener((mp, what, extra) -> {
            // A stream that fails in the background: say so out loud
            // (2.6) instead of dying silently, then stop. The toast
            // carries the friendly 3.1 explanation — a service cannot
            // show the players' fallback dialog.
            failPlayback("playback error " + what + "/" + extra,
                    UnsupportedPlayback.TITLE + " — "
                            + UnsupportedPlayback.EXPLANATION);
            return true;
        });
    }

    private int pendingPosition;

    private float sessionSpeed() {
        return session != null ? session.speed
                : AppSettings.defaultSpeed(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : null;
        if (session == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        // Foreground promotion must happen promptly after
        // startForegroundService, before any async prepare.
        promoteForeground();
        if (ACTION_START.equals(action)) {
            wantPlay = true;
            requestFocus();
            load(session.index,
                    intent.getIntExtra(EXTRA_POSITION, 0));
            handler.removeCallbacks(saveTick);
            handler.postDelayed(saveTick, 5000);
        } else if (ACTION_TOGGLE.equals(action)) {
            if (isPlaying()) {
                pausePlayback();
            } else {
                resumePlayback();
            }
        } else if (ACTION_NEXT.equals(action)) {
            step(1);
        } else if (ACTION_PREV.equals(action)) {
            step(-1);
        } else if (ACTION_STOP.equals(action)) {
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(saveTick);
        savePosition();
        try {
            unregisterReceiver(noisyReceiver);
        } catch (Exception ignored) {
        }
        abandonFocus();
        if (player != null) {
            try {
                player.stop();
            } catch (Exception ignored) {
            }
            player.release();
            player = null;
        }
        if (db != null) db.close();
        instance = null;
        session = null;
        super.onDestroy();
        notifyListeners();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    // ------------------------------------------------------------------
    // Playback control
    // ------------------------------------------------------------------

    /**
     * Promotes to the foreground with the media-playback type
     * declared in the manifest (2.6): on API 29+ the type is passed
     * explicitly so targetSdk 34+ rules are satisfied even if the
     * manifest value is ever dropped, with a plain call as fallback.
     */
    private void promoteForeground() {
        Notification n = buildNotification();
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, n,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(NOTIFICATION_ID, n);
            }
        } catch (Exception e) {
            try {
                startForeground(NOTIFICATION_ID, n);
            } catch (Exception ignored) {
                // Nothing more can be done; playback continues and
                // updateNotification() still posts the controls.
            }
        }
    }

    /**
     * Background playback failed (2.6): record why, tell the user
     * with a toast instead of vanishing silently, then stop.
     */
    private void failPlayback(String reason) {
        failPlayback(reason, null);
    }

    private void failPlayback(String reason, String toastText) {
        String title = session != null ? session.title() : null;
        lastError = reason;
        final String message = toastText != null ? toastText
                : "Background play stopped"
                + (title != null ? " — " + title : "")
                + " (" + reason + ")";
        handler.post(() -> {
            try {
                Toast.makeText(getApplicationContext(), message,
                        Toast.LENGTH_LONG).show();
            } catch (Exception ignored) {
            }
        });
        stopSelf();
    }

    private void load(int index, int positionMs) {
        if (session == null || index < 0 || index >= session.keys.size()) {
            stopSelf();
            return;
        }
        savePosition();
        session.index = index;
        prepared = false;
        pendingPosition = positionMs;
        String uriStr = session.uris.get(index);
        try {
            player.reset();
            setDataSource(uriStr);
            // Watch history (3.4): off, plays are not recorded.
            if (AppSettings.watchHistory(this)) {
                db.markOpened(session.key());
            }
            player.prepareAsync();
        } catch (Exception e) {
            failPlayback("could not open " + session.title());
            return;
        }
        updateNotification();
        notifyListeners();
    }

    /**
     * Opens a queue URI (2.6). Local library items are MediaStore
     * content:// URIs: the (Context, Uri) overload resolves them
     * through the ContentResolver with this app's own read grant —
     * the plain String overload can fail on them from a Service
     * context, which silently killed background play before 2.6.
     * Falls back to the String overload (file paths, proxy and
     * stream URLs) when the Uri route throws.
     */
    private void setDataSource(String uriStr) throws Exception {
        Uri uri = Uri.parse(uriStr);
        String scheme = uri.getScheme();
        if (scheme == null || "content".equals(scheme)
                || "file".equals(scheme) || "android.resource".equals(scheme)) {
            try {
                player.setDataSource(getApplicationContext(), uri);
                return;
            } catch (Exception e) {
                // Fall through to the String overload below.
            }
        }
        player.setDataSource(uriStr);
    }

    private void step(int delta) {
        if (session == null) return;
        int next = session.index + delta;
        if (next < 0 || next >= session.keys.size()) return;
        wantPlay = true;
        requestFocus();
        load(next, 0);
    }

    private void onTrackCompleted() {
        if (session == null) return;
        db.setCompleted(session.key(), true);
        if (AppSettings.autoPlayNext(this)
                && session.index + 1 < session.keys.size()) {
            load(session.index + 1, 0);
        } else {
            stopSelf();
        }
    }

    private void pausePlayback() {
        if (player != null && prepared && player.isPlaying()) {
            player.pause();
        }
        savePosition();
        updateNotification();
        notifyListeners();
    }

    private void resumePlayback() {
        if (player == null || !prepared) return;
        requestFocus();
        player.start();
        updateNotification();
        notifyListeners();
    }

    private void savePosition() {
        if (session == null || player == null || !prepared) return;
        try {
            int pos = player.getCurrentPosition();
            int dur = player.getDuration();
            if (pos > 0 && dur > 0 && pos < dur - 5000) {
                db.savePosition(session.key(), pos, dur);
            }
        } catch (Exception ignored) {
        }
    }

    private void requestFocus() {
        if (audioManager == null || focusHeld) return;
        // "Require audio focus" (vc22 audit fix): the foreground
        // player honoured this setting but the service grabbed
        // focus unconditionally, so background playback still
        // paused for other apps' audio with the setting off.
        if (!AppSettings.requireAudioFocus(this)) return;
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
    }

    private void abandonFocus() {
        if (audioManager == null || !focusHeld) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && focusRequest != null) {
            audioManager.abandonAudioFocusRequest(focusRequest);
        } else {
            audioManager.abandonAudioFocus(focusListener);
        }
        focusHeld = false;
    }

    // ------------------------------------------------------------------
    // Notification
    // ------------------------------------------------------------------

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null && nm.getNotificationChannel(CHANNEL_ID) == null) {
                NotificationChannel channel = new NotificationChannel(
                        CHANNEL_ID, "Background playback",
                        NotificationManager.IMPORTANCE_LOW);
                channel.setDescription(
                        "Controls for audio playing in the background");
                channel.setShowBadge(false);
                nm.createNotificationChannel(channel);
            }
        }
    }

    private PendingIntent actionIntent(String action) {
        Intent intent = new Intent(this, PlaybackService.class);
        intent.setAction(action);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return PendingIntent.getService(this, action.hashCode(),
                intent, flags);
    }

    private Notification buildNotification() {
        String title = session != null ? session.title() : "YREX Player";
        boolean playing = isPlaying();
        Intent openApp = new Intent(this, MainActivity.class);
        openApp.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        PendingIntent content = PendingIntent.getActivity(
                this, 0, openApp, flags);

        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        b.setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle(title)
                .setContentText("YREX Player — background audio")
                .setContentIntent(content)
                .setOngoing(playing)
                .setShowWhen(false)
                .addAction(android.R.drawable.ic_media_previous,
                        "Previous", actionIntent(ACTION_PREV))
                .addAction(playing ? android.R.drawable.ic_media_pause
                                : android.R.drawable.ic_media_play,
                        playing ? "Pause" : "Play",
                        actionIntent(ACTION_TOGGLE))
                .addAction(android.R.drawable.ic_media_next,
                        "Next", actionIntent(ACTION_NEXT))
                .addAction(android.R.drawable.ic_menu_close_clear_cancel,
                        "Close", actionIntent(ACTION_STOP));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            b.setStyle(new Notification.MediaStyle()
                    .setShowActionsInCompactView(0, 1, 2));
            b.setVisibility(Notification.VISIBILITY_PUBLIC);
        }
        return b.build();
    }

    private void updateNotification() {
        NotificationManager nm =
                (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) {
            nm.notify(NOTIFICATION_ID, buildNotification());
        }
    }
}
