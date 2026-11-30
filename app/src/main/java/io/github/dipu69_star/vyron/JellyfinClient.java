package io.github.dipu69_star.vyron;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * A minimal Jellyfin client (2.5), pure Java on top of
 * HttpURLConnection and the framework's org.json — the same
 * "Android-light" style as the WebDAV client, so the response
 * parsing can be unit-tested on a desktop JVM against sample API
 * responses.
 *
 * Flow: POST /Users/AuthenticateByName with the standard
 * X-Emby-Authorization header yields an access token and the user
 * id; both are kept by the caller (in the servers table) and sent
 * as X-Emby-Token on later calls. A 401 triggers one automatic
 * re-authentication and retry.
 *
 * Playback uses Jellyfin's direct stream endpoint
 * (/Videos/{id}/stream?static=true&amp;api_key=...): Jellyfin
 * honours Range requests itself, so no local proxy is needed and
 * MediaPlayer can open the URL as-is.
 */
public final class JellyfinClient {

    private static final int CONNECT_TIMEOUT_MS = 15000;
    private static final int READ_TIMEOUT_MS = 30000;
    private static final String CLIENT_NAME = "YREX Player";
    private static final String CLIENT_VERSION = "2.5";

    /** One library view or media item, flattened for the browser UI. */
    public static final class Item {
        public final String id;
        /** Display title (series/season/episode or year folded in). */
        public final String title;
        /** Raw Jellyfin Type: CollectionFolder, Series, Movie, … */
        public final String type;
        public final boolean folder;

        Item(String id, String title, String type, boolean folder) {
            this.id = id;
            this.title = title;
            this.type = type;
            this.folder = folder;
        }
    }

    /** Thrown for HTTP 401 so callers can re-authenticate. */
    public static class AuthException extends IOException {
        AuthException(String message) {
            super(message);
        }
    }

    private final String baseUrl;
    private final String username;
    private final String password;
    private final String deviceId;
    private String accessToken;
    private String userId;

    /**
     * @param baseUrl scheme + host + port (+ optional path prefix),
     *                no trailing slash
     */
    public JellyfinClient(String baseUrl, String username, String password,
                          String deviceId, String accessToken,
                          String userId) {
        this.baseUrl = baseUrl;
        this.username = username == null ? "" : username;
        this.password = password == null ? "" : password;
        this.deviceId = deviceId == null ? "vyron" : deviceId;
        this.accessToken = accessToken;
        this.userId = userId;
    }

    public String accessToken() { return accessToken; }
    public String userId() { return userId; }
    public boolean authenticated() {
        return accessToken != null && !accessToken.isEmpty()
                && userId != null && !userId.isEmpty();
    }

    // ------------------------------------------------------------------
    // Authentication
    // ------------------------------------------------------------------

    /** Logs in and stores the fresh token + user id on this client. */
    public void authenticate() throws IOException {
        JSONObject body = new JSONObject();
        try {
            body.put("Username", username);
            body.put("Pw", password);
        } catch (JSONException e) {
            throw new IOException(e);
        }
        String json = request("POST", "/Users/AuthenticateByName",
                body.toString(), false);
        try {
            String[] parsed = parseAuth(new JSONObject(json));
            accessToken = parsed[0];
            userId = parsed[1];
        } catch (JSONException e) {
            throw new IOException("Unexpected Jellyfin sign-in response", e);
        }
        if (!authenticated()) {
            throw new AuthException("Jellyfin sign-in returned no token");
        }
    }

    /** {accessToken, userId} out of an AuthenticateByName response. */
    static String[] parseAuth(JSONObject root) {
        String token = root.optString("AccessToken", "");
        JSONObject user = root.optJSONObject("User");
        String id = user != null ? user.optString("Id", "") : "";
        return new String[]{token, id};
    }

    // ------------------------------------------------------------------
    // Browsing
    // ------------------------------------------------------------------

    /** The user's library views (Movies, Shows, …), as folders. */
    public List<Item> views() throws IOException {
        ensureAuthenticated();
        String json = apiGet("/Users/" + userId + "/Views");
        try {
            return parseItems(new JSONObject(json), true);
        } catch (JSONException e) {
            throw new IOException("Unexpected Jellyfin views response", e);
        }
    }

    /**
     * Items under a parent (a view, a series, …). With
     * {@code recursive} the server flattens everything below the
     * parent; Series entries are reported as folders so the UI can
     * offer drilling into them as well.
     */
    public List<Item> items(String parentId, boolean recursive)
            throws IOException {
        ensureAuthenticated();
        StringBuilder path = new StringBuilder();
        path.append("/Users/").append(userId).append("/Items?")
                .append("ParentId=").append(enc(parentId))
                .append("&Recursive=").append(recursive)
                .append("&IncludeItemTypes=")
                .append(enc("Movie,Episode,Video,Series"))
                .append("&SortBy=").append(enc("SortName"));
        String json = apiGet(path.toString());
        try {
            return parseItems(new JSONObject(json), false);
        } catch (JSONException e) {
            throw new IOException("Unexpected Jellyfin items response", e);
        }
    }

    /**
     * Flattens an Items / Views response ({Items: [...]}) into
     * browser entries. In a views response every entry is a folder;
     * in an items response Series and other collection types are
     * folders and Movie/Episode/Video entries are playable.
     */
    static List<Item> parseItems(JSONObject root, boolean viewsResponse) {
        List<Item> out = new ArrayList<>();
        JSONArray items = root.optJSONArray("Items");
        if (items == null) return out;
        for (int i = 0; i < items.length(); i++) {
            JSONObject o = items.optJSONObject(i);
            if (o == null) continue;
            String id = o.optString("Id", "");
            if (id.isEmpty()) continue;
            String type = o.optString("Type", "");
            boolean folder = viewsResponse
                    || "Series".equals(type)
                    || "CollectionFolder".equals(type)
                    || "Folder".equals(type)
                    || "Season".equals(type)
                    || "BoxSet".equals(type)
                    || o.optBoolean("IsFolder", false);
            out.add(new Item(id, displayTitle(o), type, folder));
        }
        return out;
    }

    /**
     * The row title for an item: "Series · S01:E05 — Episode name"
     * for episodes, "Name (Year)" for movies with a year, else the
     * plain name.
     */
    static String displayTitle(JSONObject o) {
        String name = o.optString("Name", "Untitled");
        String series = o.optString("SeriesName", "");
        if (!series.isEmpty()) {
            StringBuilder sb = new StringBuilder(series);
            int season = o.optInt("ParentIndexNumber", -1);
            int episode = o.optInt("IndexNumber", -1);
            if (season >= 0 && episode >= 0) {
                sb.append(String.format(java.util.Locale.US,
                        " S%02d:E%02d", season, episode));
            }
            sb.append(" — ").append(name);
            return sb.toString();
        }
        int year = o.optInt("ProductionYear", 0);
        if (year > 0 && "Movie".equals(o.optString("Type", ""))) {
            return name + " (" + year + ")";
        }
        return name;
    }

    // ------------------------------------------------------------------
    // Playback
    // ------------------------------------------------------------------

    /** Direct stream URL for an item; Jellyfin serves Range itself. */
    public String streamUrl(String itemId) {
        return baseUrl + "/Videos/" + itemId
                + "/stream?static=true&api_key=" + accessToken;
    }

    // ------------------------------------------------------------------
    // HTTP plumbing
    // ------------------------------------------------------------------

    private void ensureAuthenticated() throws IOException {
        if (!authenticated()) authenticate();
    }

    /** GET with the token; one 401 → re-authenticate → retry. */
    private String apiGet(String path) throws IOException {
        try {
            return request("GET", path, null, true);
        } catch (AuthException e) {
            authenticate();
            return request("GET", path, null, true);
        }
    }

    private String request(String method, String path, String jsonBody,
                           boolean withToken) throws IOException {
        HttpURLConnection conn = (HttpURLConnection)
                new URL(baseUrl + path).openConnection();
        try {
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestMethod(method);
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("X-Emby-Authorization",
                    "MediaBrowser Client=\"" + CLIENT_NAME + "\", "
                            + "Device=\"Android\", "
                            + "DeviceId=\"" + deviceId + "\", "
                            + "Version=\"" + CLIENT_VERSION + "\"");
            if (withToken && accessToken != null && !accessToken.isEmpty()) {
                conn.setRequestProperty("X-Emby-Token", accessToken);
            }
            if (jsonBody != null) {
                byte[] bytes = jsonBody.getBytes(StandardCharsets.UTF_8);
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setRequestProperty("Content-Length",
                        String.valueOf(bytes.length));
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(bytes);
                }
            }
            int code = conn.getResponseCode();
            InputStream in = code >= 200 && code < 300
                    ? conn.getInputStream() : conn.getErrorStream();
            String text = readAll(in);
            if (code == 401) {
                throw new AuthException(
                        "Jellyfin rejected the sign-in (401)");
            }
            if (code < 200 || code >= 300) {
                throw new IOException("Jellyfin server answered HTTP "
                        + code + (text.isEmpty() ? ""
                                : ": " + abbreviate(text)));
            }
            return text;
        } finally {
            conn.disconnect();
        }
    }

    private static String readAll(InputStream in) throws IOException {
        if (in == null) return "";
        try (InputStream src = in) {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int n;
            while ((n = src.read(chunk)) >= 0) buf.write(chunk, 0, n);
            return buf.toString(StandardCharsets.UTF_8.name());
        }
    }

    private static String abbreviate(String s) {
        String flat = s.replaceAll("\\s+", " ").trim();
        return flat.length() <= 120 ? flat : flat.substring(0, 120) + "…";
    }

    private static String enc(String value) throws IOException {
        return URLEncoder.encode(value, StandardCharsets.UTF_8.name());
    }
}
