package io.github.dipu69_star.vyron;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Local web share (2.5): a foreground service running the
 * {@link ShareServer} HTTP core on the phone's LAN address, so
 * another device on the same Wi-Fi can browse and play the phone's
 * videos in a web browser.
 *
 * Started and stopped ONLY by the explicit toggle in
 * ShareActivity. While it runs, anyone on the same Wi-Fi can open
 * the page — there is no password; the UI says so plainly. The
 * listener binds all interfaces (that is the point of the feature)
 * on a fixed port with an ephemeral fallback; it dies with the
 * service.
 */
public class ShareService extends Service {

    /** Preferred port; an ephemeral port is used when it is taken. */
    public static final int PREFERRED_PORT = 8642;

    private static final String CHANNEL_ID = "vyron_share";
    private static final int NOTIFICATION_ID = 4202;
    private static final String ACTION_START =
            "io.github.dipu69_star.vyron.SHARE_START";
    private static final String ACTION_STOP =
            "io.github.dipu69_star.vyron.SHARE_STOP";

    public interface Listener {
        void onShareStateChanged();
    }

    private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();
    private static ShareService instance;
    private static int boundPort = -1;

    private ServerSocket listener;
    private ShareServer server;
    private MediaCatalog catalog;
    private volatile boolean running;

    // ------------------------------------------------------------------
    // Static API used by ShareActivity
    // ------------------------------------------------------------------

    public static void addListener(Listener l) {
        if (!LISTENERS.contains(l)) LISTENERS.add(l);
    }

    public static void removeListener(Listener l) {
        LISTENERS.remove(l);
    }

    private static void notifyListeners() {
        for (Listener l : LISTENERS) l.onShareStateChanged();
    }

    public static boolean isRunning() {
        return instance != null && instance.running;
    }

    public static int port() {
        return boundPort;
    }

    /** The share URL on the LAN, or null when not running / no LAN. */
    public static String shareUrl() {
        if (!isRunning() || boundPort < 0) return null;
        String ip = lanIpAddress();
        if (ip == null) return null;
        return "http://" + ip + ":" + boundPort + "/";
    }

    public static void start(Context context) {
        Intent intent = new Intent(context, ShareService.class);
        intent.setAction(ACTION_START);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent);
        } else {
            context.startService(intent);
        }
    }

    public static void stop(Context context) {
        context.stopService(new Intent(context, ShareService.class));
        notifyListeners();
    }

    /** First non-loopback IPv4 address (the phone's Wi-Fi address). */
    public static String lanIpAddress() {
        try {
            Enumeration<NetworkInterface> ifs =
                    NetworkInterface.getNetworkInterfaces();
            for (NetworkInterface nif : Collections.list(ifs)) {
                if (!nif.isUp() || nif.isLoopback()) continue;
                Enumeration<InetAddress> addrs = nif.getInetAddresses();
                for (InetAddress addr : Collections.list(addrs)) {
                    if (addr instanceof Inet4Address
                            && !addr.isLoopbackAddress()) {
                        return addr.getHostAddress();
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    // ------------------------------------------------------------------
    // Lifecycle
    // ------------------------------------------------------------------

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        createChannel();
        catalog = new MediaCatalog();
        server = new ShareServer(catalog);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : null;
        if (ACTION_STOP.equals(action)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        // Foreground promotion first: startForegroundService requires
        // it promptly, before any real work happens.
        startForeground(NOTIFICATION_ID, buildNotification());
        if (!running) {
            try {
                startServer();
            } catch (IOException e) {
                stopSelf();
                return START_NOT_STICKY;
            }
            // Repost the notification now that the URL is known.
            NotificationManager nm =
                    (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NOTIFICATION_ID, buildNotification());
        }
        notifyListeners();
        return START_NOT_STICKY;
    }

    private void startServer() throws IOException {
        ServerSocket socket;
        try {
            socket = new ServerSocket(PREFERRED_PORT);
        } catch (IOException busy) {
            socket = new ServerSocket(0);
        }
        listener = socket;
        boundPort = socket.getLocalPort();
        running = true;
        Thread t = new Thread(this::acceptLoop, "vyron-share-accept");
        t.setDaemon(true);
        t.start();
    }

    private void acceptLoop() {
        while (running && listener != null && !listener.isClosed()) {
            try {
                final Socket client = listener.accept();
                Thread t = new Thread(() -> handle(client), "vyron-share-io");
                t.setDaemon(true);
                t.start();
            } catch (IOException e) {
                return; // listener closed
            }
        }
    }

    private void handle(Socket client) {
        try {
            client.setSoTimeout(60000);
            server.serve(client.getInputStream(), client.getOutputStream());
        } catch (IOException ignored) {
            // Viewer went away mid-stream: nothing to do.
        } finally {
            try {
                client.close();
            } catch (IOException ignored) {
            }
        }
    }

    @Override
    public void onDestroy() {
        running = false;
        boundPort = -1;
        if (listener != null) {
            try {
                listener.close();
            } catch (IOException ignored) {
            }
            listener = null;
        }
        instance = null;
        super.onDestroy();
        notifyListeners();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    // ------------------------------------------------------------------
    // Notification
    // ------------------------------------------------------------------

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null && nm.getNotificationChannel(CHANNEL_ID) == null) {
                NotificationChannel channel = new NotificationChannel(
                        CHANNEL_ID, "Video sharing",
                        NotificationManager.IMPORTANCE_LOW);
                channel.setDescription(
                        "Shown while videos are shared over Wi-Fi");
                channel.setShowBadge(false);
                nm.createNotificationChannel(channel);
            }
        }
    }

    private Notification buildNotification() {
        String url = shareUrl();
        Intent openApp = new Intent(this, ShareActivity.class);
        openApp.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        Intent stopIntent = new Intent(this, ShareService.class);
        stopIntent.setAction(ACTION_STOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        b.setSmallIcon(android.R.drawable.ic_menu_share)
                .setContentTitle("YREX Player is sharing videos over Wi-Fi")
                .setContentText(url != null ? url
                        : "Anyone on this Wi-Fi can watch")
                .setContentIntent(PendingIntent.getActivity(
                        this, 0, openApp, flags))
                .setOngoing(true)
                .setShowWhen(false)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel,
                        "Stop sharing", PendingIntent.getService(
                                this, 1, stopIntent, flags));
        return b.build();
    }

    // ------------------------------------------------------------------
    // MediaStore-backed catalog
    // ------------------------------------------------------------------

    private class MediaCatalog implements ShareServer.Catalog {
        private List<ShareServer.Entry> cached = new ArrayList<>();
        private final Map<Long, String> paths = new HashMap<>();
        private long cachedAt;

        private synchronized void refreshIfStale() {
            long now = System.currentTimeMillis();
            if (now - cachedAt < 5000 && !cached.isEmpty()) return;
            List<ShareServer.Entry> fresh = new ArrayList<>();
            Map<Long, String> freshPaths = new HashMap<>();
            Uri collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
            String[] projection = {
                    MediaStore.Video.Media._ID,
                    MediaStore.Video.Media.DISPLAY_NAME,
                    MediaStore.Video.Media.DURATION,
                    MediaStore.Video.Media.SIZE,
                    MediaStore.Video.Media.DATA,
            };
            try (Cursor cursor = getContentResolver().query(collection,
                    projection, null, null,
                    MediaStore.Video.Media.DATE_ADDED + " DESC")) {
                if (cursor != null) {
                    int idCol = cursor.getColumnIndexOrThrow(
                            MediaStore.Video.Media._ID);
                    int nameCol = cursor.getColumnIndexOrThrow(
                            MediaStore.Video.Media.DISPLAY_NAME);
                    int durCol = cursor.getColumnIndexOrThrow(
                            MediaStore.Video.Media.DURATION);
                    int sizeCol = cursor.getColumnIndexOrThrow(
                            MediaStore.Video.Media.SIZE);
                    int dataCol = cursor.getColumnIndex(
                            MediaStore.Video.Media.DATA);
                    while (cursor.moveToNext()) {
                        long id = cursor.getLong(idCol);
                        String name = cursor.getString(nameCol);
                        long dur = cursor.isNull(durCol)
                                ? 0 : cursor.getLong(durCol);
                        long size = cursor.isNull(sizeCol)
                                ? 0 : cursor.getLong(sizeCol);
                        String path = dataCol >= 0
                                && !cursor.isNull(dataCol)
                                ? cursor.getString(dataCol) : null;
                        fresh.add(new ShareServer.Entry(id,
                                name == null ? "Video" : name, size, dur));
                        if (path != null) freshPaths.put(id, path);
                    }
                }
            } catch (Exception e) {
                // Permission missing or provider hiccup: serve the
                // last good list rather than failing the request.
                return;
            }
            cached = fresh;
            paths.clear();
            paths.putAll(freshPaths);
            cachedAt = now;
        }

        @Override
        public List<ShareServer.Entry> entries() {
            refreshIfStale();
            return new ArrayList<>(cached);
        }

        @Override
        public long length(long id) {
            refreshIfStale();
            for (ShareServer.Entry e : cached) {
                if (e.id == id) {
                    if (e.sizeBytes > 0) return e.sizeBytes;
                    String path = paths.get(id);
                    if (path != null) {
                        long len = new File(path).length();
                        if (len > 0) return len;
                    }
                    return -1;
                }
            }
            return -1;
        }

        @Override
        public InputStream openAt(long id, long offset) throws IOException {
            refreshIfStale();
            String path = paths.get(id);
            if (path != null) {
                File file = new File(path);
                if (file.isFile()) {
                    FileInputStream fis = new FileInputStream(file);
                    if (offset > 0) {
                        fis.getChannel().position(offset);
                    }
                    return fis;
                }
            }
            // Fallback: stream through the content URI (skip-based).
            Uri uri = ContentUris.withAppendedId(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id);
            InputStream in = getContentResolver().openInputStream(uri);
            if (in == null) return null;
            long remaining = offset;
            while (remaining > 0) {
                long skipped = in.skip(remaining);
                if (skipped <= 0) {
                    if (in.read() < 0) break;
                    skipped = 1;
                }
                remaining -= skipped;
            }
            return in;
        }

        @Override
        public String contentType(long id) {
            refreshIfStale();
            String path = paths.get(id);
            return NetFiles.mimeFor(path != null ? path : "");
        }
    }
}
