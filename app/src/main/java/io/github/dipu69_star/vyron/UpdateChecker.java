package io.github.dipu69_star.vyron;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Checks GitHub for a newer VYRON release (the latest release of
 * dipu69-star/vyron) and compares its tag with the installed versionName.
 * The network call runs on a background thread; the callback is delivered
 * on the main thread. Any error (no network, timeout, bad JSON) is
 * reported as {@link Status#FAILED} so callers can stay silent or toast.
 */
public final class UpdateChecker {

    private static final String API_URL =
            "https://api.github.com/repos/dipu69-star/vyron/releases/latest";
    private static final int TIMEOUT_MS = 8000;
    private static final int NOTES_LIMIT = 400;

    public enum Status { UPDATE_AVAILABLE, UP_TO_DATE, FAILED }

    public static final class Result {
        public final Status status;
        /** Latest release version without a leading "v" ("" when FAILED). */
        public final String latestVersion;
        /** Short excerpt of the release notes ("" when none). */
        public final String notes;
        /** Direct APK download URL, or the release page as a fallback. */
        public final String downloadUrl;

        Result(Status status, String latestVersion, String notes, String downloadUrl) {
            this.status = status;
            this.latestVersion = latestVersion;
            this.notes = notes;
            this.downloadUrl = downloadUrl;
        }
    }

    public interface Callback {
        void onResult(Result result);
    }

    private UpdateChecker() {
    }

    /** Runs the check off the UI thread; callback fires on the main thread. */
    public static void checkAsync(final Context context, final Callback callback) {
        final String installed;
        try {
            installed = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            deliver(callback, failed());
            return;
        }
        new Thread(() -> {
            Result result;
            try {
                result = checkBlocking(installed);
            } catch (Exception e) {
                result = failed();
            }
            deliver(callback, result);
        }, "vyron-update-check").start();
    }

    private static void deliver(final Callback callback, final Result result) {
        new Handler(Looper.getMainLooper()).post(() -> callback.onResult(result));
    }

    private static Result failed() {
        return new Result(Status.FAILED, "", "", "");
    }

    private static Result checkBlocking(String installedVersion) throws Exception {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(API_URL).openConnection();
            conn.setRequestMethod("GET");
            conn.setRequestProperty("User-Agent", "VYRON-Android");
            conn.setRequestProperty("Accept", "application/vnd.github+json");
            conn.setConnectTimeout(TIMEOUT_MS);
            conn.setReadTimeout(TIMEOUT_MS);
            if (conn.getResponseCode() != HttpURLConnection.HTTP_OK) {
                return failed();
            }
            String body = readFully(conn.getInputStream());
            JSONObject json = new JSONObject(body);

            String tag = json.optString("tag_name", "");
            String latest = tag.startsWith("v") || tag.startsWith("V")
                    ? tag.substring(1) : tag;
            if (latest.isEmpty()) return failed();

            String downloadUrl = json.optString("html_url", "");
            JSONArray assets = json.optJSONArray("assets");
            if (assets != null) {
                for (int i = 0; i < assets.length(); i++) {
                    JSONObject asset = assets.optJSONObject(i);
                    if (asset != null && "Vyron.apk".equals(asset.optString("name"))) {
                        downloadUrl = asset.optString("browser_download_url", downloadUrl);
                        break;
                    }
                }
            }

            String notes = excerpt(json.optString("body", ""));
            boolean newer = compareVersions(latest, installedVersion) > 0;
            return new Result(newer ? Status.UPDATE_AVAILABLE : Status.UP_TO_DATE,
                    latest, notes, downloadUrl);
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String readFully(InputStream in) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(in, StandardCharsets.UTF_8))) {
            char[] buf = new char[4096];
            int n;
            while ((n = reader.read(buf)) != -1) {
                sb.append(buf, 0, n);
            }
        }
        return sb.toString();
    }

    /** Trims the release notes to a short single excerpt for the dialog. */
    private static String excerpt(String body) {
        if (body == null) return "";
        String text = body.trim();
        if (text.length() <= NOTES_LIMIT) return text;
        int cut = text.lastIndexOf(' ', NOTES_LIMIT);
        if (cut < NOTES_LIMIT / 2) cut = NOTES_LIMIT;
        return text.substring(0, cut).trim() + "…";
    }

    /**
     * Compares dotted-numeric versions ("2.10" > "2.9"). Missing trailing
     * parts count as 0; non-numeric parts count as 0.
     */
    static int compareVersions(String a, String b) {
        String[] pa = a.split("\\.");
        String[] pb = b.split("\\.");
        int n = Math.max(pa.length, pb.length);
        for (int i = 0; i < n; i++) {
            int x = i < pa.length ? parsePart(pa[i]) : 0;
            int y = i < pb.length ? parsePart(pb[i]) : 0;
            if (x != y) return x < y ? -1 : 1;
        }
        return 0;
    }

    private static int parsePart(String part) {
        int value = 0;
        boolean any = false;
        for (int i = 0; i < part.length(); i++) {
            char c = part.charAt(i);
            if (c < '0' || c > '9') break;
            value = value * 10 + (c - '0');
            any = true;
        }
        return any ? value : 0;
    }
}
