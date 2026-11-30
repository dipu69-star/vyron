package io.github.dipu69_star.vyron;

/**
 * Bridges a saved {@link VyronDb.Server} to the network clients and
 * the playback proxy (2.4): builds WebDAV clients, proxy upstreams
 * for a remote file, and the play_state key a remote file is
 * remembered under (credentials are never part of the key).
 */
public final class ServerSource {

    private ServerSource() { }

    public static WebDavClient webDav(VyronDb.Server server) {
        return new WebDavClient(server.scheme(), server.host,
                server.effectivePort(), server.username, server.password);
    }

    /** A proxy upstream streaming one remote file from this server. */
    public static StreamProxy.Upstream upstream(VyronDb.Server server,
                                                String path,
                                                String fileName) {
        if (VyronDb.SERVER_WEBDAV.equals(server.type)) {
            return ProxyUpstreams.forWebDav(webDav(server), path, fileName);
        }
        return ProxyUpstreams.forFtp(server.host, server.effectivePort(),
                server.username, server.password, path, fileName);
    }

    /**
     * The database key for a remote file: "ftp://host:port/path" for
     * FTP, the full http(s) URL for WebDAV. No credentials either way.
     */
    public static String playKey(VyronDb.Server server, String path) {
        if (VyronDb.SERVER_WEBDAV.equals(server.type)) {
            return webDav(server).urlForPath(path);
        }
        return "ftp://" + server.host + ":" + server.effectivePort() + path;
    }

    // ------------------------------------------------------------------
    // Jellyfin (2.5)
    // ------------------------------------------------------------------

    /**
     * The Jellyfin base URL for a server row: scheme://host:port plus
     * the optional path prefix from the Base path field ("/" = none).
     */
    public static String jellyfinBaseUrl(VyronDb.Server server) {
        StringBuilder sb = new StringBuilder();
        sb.append(server.scheme()).append("://").append(server.host);
        int port = server.effectivePort();
        boolean defaultPort = ("http".equals(server.scheme()) && port == 80)
                || ("https".equals(server.scheme()) && port == 443);
        if (port > 0 && !defaultPort) sb.append(':').append(port);
        String base = normalizeBase(server.basePath);
        if (!"/".equals(base)) sb.append(base);
        return sb.toString();
    }

    /** A Jellyfin client for a server row, seeded with the cached
     *  sign-in (token + user id) when there is one. */
    public static JellyfinClient jellyfin(VyronDb.Server server,
                                          String deviceId) {
        return new JellyfinClient(jellyfinBaseUrl(server),
                server.username, server.password, deviceId,
                server.token, server.remoteUserId);
    }

    /**
     * The database key for a Jellyfin item: stable per server + item,
     * and (unlike the stream URL) free of the access token.
     */
    public static String jellyfinPlayKey(VyronDb.Server server,
                                         String itemId) {
        return "jellyfin://" + server.id + "/" + itemId;
    }

    /** Normalizes a stored base path: leading slash, no trailing slash
     *  (except the root itself). */
    public static String normalizeBase(String basePath) {
        String p = basePath == null ? "" : basePath.trim();
        if (p.isEmpty()) return "/";
        if (!p.startsWith("/")) p = "/" + p;
        while (p.length() > 1 && p.endsWith("/")) {
            p = p.substring(0, p.length() - 1);
        }
        return p;
    }
}
