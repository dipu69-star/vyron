package io.github.dipu69_star.vyron;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

/**
 * The local web-share HTTP core (2.5): serves a page listing the
 * phone's videos and streams each video with full Range support,
 * so another device on the same Wi-Fi can play them in a browser.
 *
 * Pure Java (no Android imports), split from its socket the same
 * way {@link StreamProxy} is, so the request handling can be
 * driven directly by desktop tests with in-memory streams. The
 * Android side (ShareService) supplies a {@link Catalog} backed by
 * MediaStore and owns the ServerSocket.
 *
 * Security model, stated plainly in the UI as well: while sharing
 * is on, ANY device on the same Wi-Fi can open the page and play
 * the listed videos. There is no password. Sharing stops when the
 * user toggles it off or the app process dies.
 */
public final class ShareServer {

    /** One video offered for sharing. */
    public static final class Entry {
        public final long id;
        public final String title;
        public final long sizeBytes;
        public final long durationMs;

        public Entry(long id, String title, long sizeBytes, long durationMs) {
            this.id = id;
            this.title = title;
            this.sizeBytes = sizeBytes;
            this.durationMs = durationMs;
        }
    }

    /** Where the server gets its videos from. */
    public interface Catalog {
        /** The current list of shareable videos. */
        List<Entry> entries();

        /** Total size in bytes of a video, or -1 when unknown. */
        long length(long id);

        /** A stream of the video's bytes starting at {@code offset},
         *  or null when the id is unknown. */
        InputStream openAt(long id, long offset) throws IOException;

        /** MIME type for a video, or null for octet-stream. */
        String contentType(long id);
    }

    private final Catalog catalog;

    public ShareServer(Catalog catalog) {
        this.catalog = catalog;
    }

    /**
     * Handles exactly one HTTP request from {@code socketIn} and
     * writes the response to {@code out}, then returns (the caller
     * closes the connection; every response says Connection: close).
     */
    public void serve(InputStream socketIn, OutputStream out)
            throws IOException {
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
        int query = path.indexOf('?');
        if (query >= 0) path = path.substring(0, query);

        boolean head = "HEAD".equals(method);
        if (!head && !"GET".equals(method)) {
            writeStatus(out, 405, "Method Not Allowed", null, 0, null);
            return;
        }
        if ("/".equals(path) || "/index.html".equals(path)) {
            byte[] page = listingPage().getBytes(StandardCharsets.UTF_8);
            writeStatus(out, 200, "OK", "text/html; charset=utf-8",
                    page.length, null);
            if (!head) out.write(page);
            out.flush();
            return;
        }
        if (path.startsWith("/video/")) {
            long id;
            try {
                id = Long.parseLong(path.substring("/video/".length()));
            } catch (NumberFormatException e) {
                writeStatus(out, 404, "Not Found", null, 0, null);
                return;
            }
            serveVideo(id, rangeHeader, head, out);
            return;
        }
        writeStatus(out, 404, "Not Found", null, 0, null);
    }

    private void serveVideo(long id, String rangeHeader, boolean head,
                            OutputStream out) throws IOException {
        long total = catalog.length(id);
        if (total < 0) {
            // Unknown id (length is the existence check).
            writeStatus(out, 404, "Not Found", null, 0, null);
            return;
        }
        long[] range = StreamProxy.parseRange(rangeHeader, total);
        long start = 0;
        long end = total > 0 ? total - 1 : -1;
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
        long contentLength = end >= start && end >= 0 ? end - start + 1 : -1;

        String type = catalog.contentType(id);
        StringBuilder head1 = new StringBuilder();
        head1.append(partial ? "HTTP/1.1 206 Partial Content\r\n"
                : "HTTP/1.1 200 OK\r\n");
        head1.append("Content-Type: ").append(type != null
                ? type : "application/octet-stream").append("\r\n");
        head1.append("Accept-Ranges: bytes\r\n");
        if (contentLength >= 0) {
            head1.append("Content-Length: ").append(contentLength)
                    .append("\r\n");
        }
        if (partial) {
            head1.append("Content-Range: bytes ").append(start).append('-')
                    .append(end >= 0 ? end : (total > 0 ? total - 1 : start))
                    .append('/').append(total > 0
                            ? String.valueOf(total) : "*")
                    .append("\r\n");
        }
        head1.append("Connection: close\r\n\r\n");
        out.write(head1.toString().getBytes(StandardCharsets.ISO_8859_1));
        out.flush();
        if (head) return;

        InputStream data = catalog.openAt(id, start);
        if (data == null) return; // id vanished between check and open
        try {
            copy(data, out, contentLength);
            out.flush();
        } finally {
            try {
                data.close();
            } catch (IOException ignored) {
            }
        }
    }

    /** The index page: every video as a tappable row. */
    String listingPage() {
        List<Entry> entries = catalog.entries();
        StringBuilder sb = new StringBuilder();
        sb.append("<!DOCTYPE html>\n<html lang=\"en\"><head>"
                + "<meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width,"
                + " initial-scale=1\">"
                + "<title>YREX Player — shared videos</title>"
                + "<style>"
                + "body{font-family:sans-serif;background:#14141c;"
                + "color:#eee;margin:0;padding:16px}"
                + "h1{font-size:20px;margin:4px 0 2px}"
                + "p.sub{color:#9aa;margin:0 0 16px;font-size:13px}"
                + "a.video{display:block;color:#eee;text-decoration:none;"
                + "background:#1e1e2a;border-radius:10px;"
                + "padding:12px 14px;margin:0 0 10px}"
                + "a.video .t{font-size:15px;word-break:break-all}"
                + "a.video .m{color:#9aa;font-size:12px;margin-top:3px}"
                + ".empty{color:#9aa}"
                + "</style></head><body>");
        sb.append("<h1>YREX Player — shared videos</h1>");
        sb.append("<p class=\"sub\">").append(entries.size())
                .append(entries.size() == 1 ? " video" : " videos")
                .append(" on this phone. Tap one to play it here.</p>");
        if (entries.isEmpty()) {
            sb.append("<p class=\"empty\">No videos found on the phone.</p>");
        }
        for (Entry e : entries) {
            sb.append("<a class=\"video\" href=\"/video/").append(e.id)
                    .append("\"><div class=\"t\">").append(escape(e.title))
                    .append("</div><div class=\"m\">")
                    .append(formatSize(e.sizeBytes));
            if (e.durationMs > 0) {
                sb.append(" • ").append(formatDuration(e.durationMs));
            }
            sb.append("</div></a>");
        }
        sb.append("</body></html>");
        return sb.toString();
    }

    private static String escape(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&': sb.append("&amp;"); break;
                case '<': sb.append("&lt;"); break;
                case '>': sb.append("&gt;"); break;
                case '"': sb.append("&quot;"); break;
                case '\'': sb.append("&#39;"); break;
                default: sb.append(c);
            }
        }
        return sb.toString();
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

    // Local copies of VideoItem's formatting, so this class stays
    // free of Android types and testable on a desktop JVM.

    static String formatDuration(long ms) {
        if (ms < 0) ms = 0;
        long totalSec = ms / 1000;
        long h = totalSec / 3600;
        long m = (totalSec % 3600) / 60;
        long s = totalSec % 60;
        if (h > 0) return h + ":" + pad(m) + ":" + pad(s);
        return m + ":" + pad(s);
    }

    private static String pad(long v) {
        return v < 10 ? "0" + v : String.valueOf(v);
    }

    static String formatSize(long bytes) {
        if (bytes <= 0) return "0 B";
        String[] units = {"B", "KB", "MB", "GB", "TB"};
        int i = 0;
        double v = bytes;
        while (v >= 1024 && i < units.length - 1) {
            v /= 1024;
            i++;
        }
        if (i == 0) return bytes + " B";
        return String.format(Locale.US, "%.1f %s", v, units[i]);
    }
}
