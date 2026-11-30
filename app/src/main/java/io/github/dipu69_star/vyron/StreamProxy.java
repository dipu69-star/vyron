package io.github.dipu69_star.vyron;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Loopback HTTP proxy for network playback, 2.4. Pure Java (no Android
 * imports), so its Range behaviour can be tested on a desktop JVM.
 *
 * MediaPlayer cannot open ftp:// URLs and cannot attach credentials
 * to http(s) ones, so remote files are registered here as
 * {@link Upstream}s and played through http://127.0.0.1:&lt;port&gt;/s/&lt;token&gt;
 * URLs. Each GET (with or without a Range header) opens a fresh
 * upstream stream at the requested offset -- FTP via REST+RETR, WebDAV
 * via a ranged GET -- and answers with a proper 200/206/416.
 *
 * The listener binds to 127.0.0.1 only and URLs carry a random token;
 * nothing here is reachable from the network.
 */
public final class StreamProxy {

    /** One registered remote file. Implementations cache the length. */
    public interface Upstream {
        /** Total size in bytes, or -1 when the server won't say. */
        long length() throws IOException;

        /** A stream of the file's bytes starting at {@code offset}. */
        InputStream openAt(long offset) throws IOException;

        /** MIME type for the response, or null to use octet-stream. */
        String contentType();
    }

    private static final StreamProxy INSTANCE = new StreamProxy();

    public static StreamProxy get() {
        return INSTANCE;
    }

    private final Map<String, Upstream> sources = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();
    private ServerSocket listener;
    private int port = -1;

    private StreamProxy() { }

    /**
     * Registers an upstream and returns its playable loopback URL.
     * Starts the listener on first use. Registrations live for the
     * process lifetime (a handful of map entries per browse session).
     */
    public synchronized String register(Upstream upstream) throws IOException {
        ensureStarted();
        byte[] raw = new byte[12];
        random.nextBytes(raw);
        StringBuilder token = new StringBuilder(24);
        for (byte b : raw) {
            token.append(Character.forDigit((b >> 4) & 0xF, 16));
            token.append(Character.forDigit(b & 0xF, 16));
        }
        sources.put(token.toString(), upstream);
        return "http://127.0.0.1:" + port + "/s/" + token;
    }

    /** The port the listener is bound to, or -1 before the first register. */
    public synchronized int port() {
        return port;
    }

    private void ensureStarted() throws IOException {
        if (listener != null) return;
        listener = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        port = listener.getLocalPort();
        Thread t = new Thread(this::acceptLoop, "vyron-proxy-accept");
        t.setDaemon(true);
        t.start();
    }

    private void acceptLoop() {
        while (listener != null && !listener.isClosed()) {
            try {
                final Socket client = listener.accept();
                Thread t = new Thread(() -> handle(client), "vyron-proxy-io");
                t.setDaemon(true);
                t.start();
            } catch (IOException e) {
                return; // listener closed
            }
        }
    }

    private void handle(Socket client) {
        try {
            client.setSoTimeout(30000);
            serve(client.getInputStream(), client.getOutputStream());
        } catch (IOException ignored) {
            // Client went away mid-stream, or the upstream dropped:
            // nothing useful left to do on this connection.
        } finally {
            try {
                client.close();
            } catch (IOException ignored) {
            }
        }
    }

    /**
     * The request-handling core, split from the socket so it can be
     * driven directly by desktop tests with in-memory streams.
     * Handles exactly one request, then returns.
     */
    void serve(InputStream socketIn, OutputStream out) throws IOException {
            BufferedReader reader = new BufferedReader(new InputStreamReader(
                    socketIn, StandardCharsets.ISO_8859_1));
            String requestLine = reader.readLine();
            if (requestLine == null) return;
            String rangeHeader = null;
            String line;
            while ((line = reader.readLine()) != null && !line.isEmpty()) {
                int colon = line.indexOf(':');
                if (colon > 0 && "range".equalsIgnoreCase(
                        line.substring(0, colon).trim())) {
                    rangeHeader = line.substring(colon + 1).trim();
                }
            }
            String[] parts = requestLine.split(" ");
            if (parts.length < 2) return;
            String method = parts[0];
            String path = parts[1];

            Upstream upstream = null;
            if (path.startsWith("/s/")) {
                upstream = sources.get(path.substring(3));
            }
            if (upstream == null) {
                writeStatus(out, 404, "Not Found", null, 0, null);
                return;
            }
            if ("HEAD".equals(method)) {
                long total = safeLength(upstream);
                writeStatus(out, 200, "OK", upstream.contentType(),
                        Math.max(total, 0), null);
                return;
            }
            if (!"GET".equals(method)) {
                writeStatus(out, 405, "Method Not Allowed", null, 0, null);
                return;
            }

            long total = safeLength(upstream);
            long[] range = parseRange(rangeHeader, total);
            long start = 0;
            long end = total > 0 ? total - 1 : -1; // -1 = to EOF
            boolean partial = false;
            if (range != null) {
                start = range[0];
                end = range[1];
                partial = true;
                if (total > 0 && start >= total) {
                    writeStatus(out, 416, "Range Not Satisfiable", null, 0,
                            "bytes */" + total);
                    return;
                }
            }
            long contentLength = end >= start && end >= 0
                    ? end - start + 1 : -1;

            InputStream data = upstream.openAt(start);
            try {
                StringBuilder head = new StringBuilder();
                head.append(partial ? "HTTP/1.1 206 Partial Content\r\n"
                        : "HTTP/1.1 200 OK\r\n");
                String type = upstream.contentType();
                head.append("Content-Type: ").append(type != null
                        ? type : "application/octet-stream").append("\r\n");
                head.append("Accept-Ranges: bytes\r\n");
                if (contentLength >= 0) {
                    head.append("Content-Length: ")
                            .append(contentLength).append("\r\n");
                }
                if (partial) {
                    head.append("Content-Range: bytes ").append(start)
                            .append('-')
                            .append(end >= 0 ? end
                                    : (total > 0 ? total - 1 : start))
                            .append('/').append(total > 0
                                    ? String.valueOf(total) : "*")
                            .append("\r\n");
                }
                head.append("Connection: close\r\n\r\n");
                out.write(head.toString()
                        .getBytes(StandardCharsets.ISO_8859_1));
                out.flush();
                copy(data, out, contentLength);
                out.flush();
            } finally {
                try {
                    data.close();
                } catch (IOException ignored) {
                }
            }
    }

    private static long safeLength(Upstream upstream) {
        try {
            return upstream.length();
        } catch (IOException e) {
            return -1;
        }
    }

    private static void copy(InputStream in, OutputStream out, long limit)
            throws IOException {
        byte[] buf = new byte[64 * 1024];
        long remaining = limit;
        while (remaining != 0) {
            int want = remaining > 0
                    ? (int) Math.min(buf.length, remaining) : buf.length;
            int n = in.read(buf, 0, want);
            if (n < 0) break;
            out.write(buf, 0, n);
            if (remaining > 0) remaining -= n;
        }
    }

    private static void writeStatus(OutputStream out, int code, String text,
                                    String contentType, long contentLength,
                                    String contentRange) throws IOException {
        StringBuilder head = new StringBuilder();
        head.append("HTTP/1.1 ").append(code).append(' ').append(text)
                .append("\r\n");
        if (contentType != null) {
            head.append("Content-Type: ").append(contentType).append("\r\n");
        }
        head.append("Content-Length: ").append(contentLength).append("\r\n");
        head.append("Accept-Ranges: bytes\r\n");
        if (contentRange != null) {
            head.append("Content-Range: ").append(contentRange).append("\r\n");
        }
        head.append("Connection: close\r\n\r\n");
        out.write(head.toString().getBytes(StandardCharsets.ISO_8859_1));
        out.flush();
    }

    /**
     * Parses a single-range "Range: bytes=..." header against the known
     * total length (-1 = unknown). Returns {start, endInclusive} where
     * endInclusive -1 means "to EOF", or null when the header is absent
     * or unusable (caller then serves the whole file). When total is
     * known and start lies beyond it, returns {start, start-1} so the
     * caller can answer 416.
     */
    static long[] parseRange(String header, long total) {
        if (header == null) return null;
        String h = header.trim();
        if (!h.regionMatches(true, 0, "bytes=", 0, 6)) return null;
        String spec = h.substring(6).trim();
        int comma = spec.indexOf(',');
        if (comma >= 0) spec = spec.substring(0, comma).trim(); // first range only
        int dash = spec.indexOf('-');
        if (dash < 0) return null;
        String first = spec.substring(0, dash).trim();
        String last = spec.substring(dash + 1).trim();
        try {
            if (first.isEmpty()) {
                // Suffix range: the last N bytes. Needs a known total.
                if (total <= 0) return null;
                long suffix = Long.parseLong(last);
                if (suffix <= 0) return null;
                long start = Math.max(0, total - suffix);
                return new long[]{start, total - 1};
            }
            long start = Long.parseLong(first);
            if (start < 0) return null;
            long end;
            if (last.isEmpty()) {
                end = total > 0 ? total - 1 : -1;
            } else {
                end = Long.parseLong(last);
                if (total > 0 && end >= total) end = total - 1;
            }
            if (end >= 0 && end < start && total > 0 && start < total) {
                return null; // contradictory range: ignore it
            }
            return new long[]{start, end};
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
