package io.github.dipu69_star.vyron;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

/**
 * A minimal WebDAV client in pure Java (2.4): PROPFIND directory
 * browsing (Depth: 1) with Basic auth, and ranged GETs for playback.
 *
 * PROPFIND is spoken over a raw socket on purpose: HttpURLConnection
 * implementations are allowed to reject non-standard methods, and
 * several do reject PROPFIND. Playback GETs are ordinary HTTP and do
 * use HttpURLConnection. No Android imports anywhere (java.util.Base64
 * needs API 26, so the Basic header is encoded by hand).
 */
public final class WebDavClient {

    private static final int CONNECT_TIMEOUT_MS = 15000;
    private static final int LIST_TIMEOUT_MS = 30000;
    private static final int STREAM_TIMEOUT_MS = 120000;

    private static final String PROPFIND_BODY =
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>"
                    + "<propfind xmlns=\"DAV:\"><prop>"
                    + "<resourcetype/><getcontentlength/>"
                    + "</prop></propfind>";

    private final String scheme;
    private final String host;
    private final int port;
    private final String username;
    private final String password;

    public WebDavClient(String scheme, String host, int port,
                        String username, String password) {
        this.scheme = scheme == null ? "http" : scheme;
        this.host = host;
        this.port = port;
        this.username = username;
        this.password = password;
    }

    /** Full URL for an absolute remote path (percent-encoded). */
    public String urlForPath(String path) {
        StringBuilder sb = new StringBuilder();
        sb.append(scheme).append("://").append(host);
        boolean defaultPort = ("http".equals(scheme) && port == 80)
                || ("https".equals(scheme) && port == 443);
        if (port > 0 && !defaultPort) sb.append(':').append(port);
        sb.append(encodePath(path));
        return sb.toString();
    }

    /** Lists the children of the collection at {@code path}. */
    public List<NetEntry> list(String path) throws IOException {
        return list(path, true);
    }

    private List<NetEntry> list(String path, boolean allowRedirect)
            throws IOException {
        byte[] body = PROPFIND_BODY.getBytes(StandardCharsets.UTF_8);
        StringBuilder req = new StringBuilder();
        req.append("PROPFIND ").append(encodePath(path)).append(" HTTP/1.1\r\n");
        req.append("Host: ").append(hostHeader()).append("\r\n");
        req.append("Depth: 1\r\n");
        req.append("Content-Type: application/xml; charset=utf-8\r\n");
        req.append("Content-Length: ").append(body.length).append("\r\n");
        String auth = basicAuth(username, password);
        if (auth != null) {
            req.append("Authorization: ").append(auth).append("\r\n");
        }
        req.append("Connection: close\r\n\r\n");

        Socket socket = NetSockets.open(host, port, CONNECT_TIMEOUT_MS);
        if ("https".equals(scheme)) {
            // Layer TLS over the plain socket for HTTPS servers.
            socket = ((javax.net.ssl.SSLSocketFactory)
                    javax.net.ssl.SSLSocketFactory.getDefault())
                    .createSocket(socket, host, port, true);
        }
        try {
            socket.setSoTimeout(LIST_TIMEOUT_MS);
            OutputStream out = socket.getOutputStream();
            out.write(req.toString().getBytes(StandardCharsets.ISO_8859_1));
            out.write(body);
            out.flush();

            BufferedInputStream in =
                    new BufferedInputStream(socket.getInputStream());
            String statusLine = readLine(in);
            if (statusLine == null) {
                throw new IOException("WebDAV server sent no response");
            }
            int code = parseStatusCode(statusLine);
            String location = null;
            long contentLength = -1;
            boolean chunked = false;
            String line;
            while ((line = readLine(in)) != null && !line.isEmpty()) {
                int colon = line.indexOf(':');
                if (colon <= 0) continue;
                String name = line.substring(0, colon).trim()
                        .toLowerCase(Locale.US);
                String value = line.substring(colon + 1).trim();
                switch (name) {
                    case "location":
                        location = value;
                        break;
                    case "content-length":
                        try {
                            contentLength = Long.parseLong(value);
                        } catch (NumberFormatException ignored) {
                        }
                        break;
                    case "transfer-encoding":
                        chunked = value.toLowerCase(Locale.US)
                                .contains("chunked");
                        break;
                    default:
                        break;
                }
            }

            if ((code == 301 || code == 302 || code == 307 || code == 308)
                    && location != null && allowRedirect) {
                // Collections often redirect to the trailing-slash URL.
                String target = pathOfUrl(location);
                if (target != null && !target.equals(path)) {
                    return list(target, false);
                }
            }
            if (code != 207) {
                throw new IOException("WebDAV PROPFIND failed (HTTP "
                        + code + ")");
            }
            byte[] xml = chunked ? readChunked(in)
                    : readFixed(in, contentLength);
            try {
                return WebDavParser.parse(
                        new java.io.ByteArrayInputStream(xml), path);
            } catch (IOException e) {
                throw e;
            } catch (Exception e) {
                throw new IOException("Bad WebDAV listing: " + e.getMessage());
            }
        } finally {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
    }

    /**
     * Opens a GET for {@code path}, honouring {@code offset} with a
     * Range header. The caller owns the returned connection: read its
     * response code and stream, then disconnect.
     */
    public HttpURLConnection openGet(String path, long offset)
            throws IOException {
        HttpURLConnection conn = (HttpURLConnection)
                new URL(urlForPath(path)).openConnection();
        conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
        conn.setReadTimeout(STREAM_TIMEOUT_MS);
        conn.setRequestMethod("GET");
        conn.setInstanceFollowRedirects(false);
        String auth = basicAuth(username, password);
        if (auth != null) {
            conn.setRequestProperty("Authorization", auth);
        }
        if (offset > 0) {
            conn.setRequestProperty("Range", "bytes=" + offset + "-");
        }
        return conn;
    }

    // ------------------------------------------------------------------
    // Tiny HTTP/1.1 response reading (for PROPFIND)
    // ------------------------------------------------------------------

    private String hostHeader() {
        boolean defaultPort = ("http".equals(scheme) && port == 80)
                || ("https".equals(scheme) && port == 443);
        return port > 0 && !defaultPort ? host + ":" + port : host;
    }

    /** Extracts the path from an absolute URL or returns it unchanged. */
    private static String pathOfUrl(String url) {
        String u = url.trim();
        int scheme = u.indexOf("://");
        if (scheme >= 0) {
            int slash = u.indexOf('/', scheme + 3);
            return slash >= 0
                    ? WebDavParser.percentDecode(u.substring(slash)) : "/";
        }
        return u.startsWith("/") ? WebDavParser.percentDecode(u) : null;
    }

    private static int parseStatusCode(String statusLine) throws IOException {
        // "HTTP/1.1 207 Multi-Status"
        String[] parts = statusLine.split(" ");
        if (parts.length >= 2) {
            try {
                return Integer.parseInt(parts[1]);
            } catch (NumberFormatException ignored) {
            }
        }
        throw new IOException("Bad WebDAV status line: " + statusLine);
    }

    /** Reads one CRLF/LF-terminated line; null at clean EOF. */
    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream(128);
        int c;
        boolean any = false;
        while ((c = in.read()) >= 0) {
            any = true;
            if (c == '\n') break;
            if (c != '\r') buf.write(c);
        }
        if (!any && buf.size() == 0) return null;
        return new String(buf.toByteArray(), StandardCharsets.ISO_8859_1);
    }

    private static byte[] readFixed(InputStream in, long length)
            throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        long left = length;
        while (left != 0) {
            int want = left > 0
                    ? (int) Math.min(buf.length, left) : buf.length;
            int n = in.read(buf, 0, want);
            if (n < 0) break;
            out.write(buf, 0, n);
            if (left > 0) left -= n;
        }
        return out.toByteArray();
    }

    private static byte[] readChunked(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        while (true) {
            String sizeLine = readLine(in);
            if (sizeLine == null) break;
            int semi = sizeLine.indexOf(';');
            if (semi >= 0) sizeLine = sizeLine.substring(0, semi);
            long size;
            try {
                size = Long.parseLong(sizeLine.trim(), 16);
            } catch (NumberFormatException e) {
                throw new IOException("Bad chunk size: " + sizeLine);
            }
            if (size == 0) {
                // Trailer part: consume until the blank line.
                String trailer;
                while ((trailer = readLine(in)) != null
                        && !trailer.isEmpty()) {
                    // skip trailers
                }
                break;
            }
            byte[] data = readFixed(in, size);
            out.write(data, 0, data.length);
            readLine(in); // trailing CRLF after the chunk
        }
        return out.toByteArray();
    }

    // ------------------------------------------------------------------
    // Encoding helpers
    // ------------------------------------------------------------------

    /** "Basic ..." header value, or null when no username is set. */
    public static String basicAuth(String username, String password) {
        if (username == null || username.isEmpty()) return null;
        String raw = username + ":" + (password == null ? "" : password);
        return "Basic " + base64(raw.getBytes(StandardCharsets.UTF_8));
    }

    /** Percent-encodes a URL path, segment by segment (UTF-8). */
    public static String encodePath(String path) {
        if (path == null || path.isEmpty()) return "/";
        StringBuilder sb = new StringBuilder(path.length() + 16);
        for (int i = 0; i < path.length(); i++) {
            char c = path.charAt(i);
            if (c == '/' || isUnreserved(c)) {
                sb.append(c);
            } else {
                byte[] bytes;
                if (Character.isHighSurrogate(c) && i + 1 < path.length()
                        && Character.isLowSurrogate(path.charAt(i + 1))) {
                    bytes = new String(new char[]{c, path.charAt(i + 1)})
                            .getBytes(StandardCharsets.UTF_8);
                    i++;
                } else {
                    bytes = String.valueOf(c)
                            .getBytes(StandardCharsets.UTF_8);
                }
                for (byte b : bytes) {
                    sb.append('%');
                    sb.append(Character.toUpperCase(
                            Character.forDigit((b >> 4) & 0xF, 16)));
                    sb.append(Character.toUpperCase(
                            Character.forDigit(b & 0xF, 16)));
                }
            }
        }
        return sb.toString();
    }

    private static boolean isUnreserved(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                || (c >= '0' && c <= '9')
                || "-._~!$&'()*+,;=:@".indexOf(c) >= 0;
    }

    private static final char[] B64 =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
                    .toCharArray();

    /** RFC 4648 Base64 (java.util.Base64 is API 26+; VYRON supports 24). */
    static String base64(byte[] data) {
        StringBuilder sb = new StringBuilder((data.length + 2) / 3 * 4);
        for (int i = 0; i < data.length; i += 3) {
            int b0 = data[i] & 0xFF;
            int b1 = i + 1 < data.length ? data[i + 1] & 0xFF : 0;
            int b2 = i + 2 < data.length ? data[i + 2] & 0xFF : 0;
            sb.append(B64[b0 >> 2]);
            sb.append(B64[((b0 & 0x3) << 4) | (b1 >> 4)]);
            sb.append(i + 1 < data.length
                    ? B64[((b1 & 0xF) << 2) | (b2 >> 6)] : '=');
            sb.append(i + 2 < data.length ? B64[b2 & 0x3F] : '=');
        }
        return sb.toString();
    }
}
