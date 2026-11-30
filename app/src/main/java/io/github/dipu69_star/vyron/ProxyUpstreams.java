package io.github.dipu69_star.vyron;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;

/**
 * {@link StreamProxy.Upstream} implementations for FTP and WebDAV
 * files, 2.4. Pure Java, like the proxy itself. Every stream opens a
 * fresh upstream connection, so concurrent proxy requests (MediaPlayer
 * opens several) never share FTP control state.
 */
public final class ProxyUpstreams {

    private ProxyUpstreams() { }

    public static StreamProxy.Upstream forFtp(final String host,
                                              final int port,
                                              final String username,
                                              final String password,
                                              final String path,
                                              final String fileName) {
        return new StreamProxy.Upstream() {
            private long cachedLength = Long.MIN_VALUE;

            @Override
            public synchronized long length() throws IOException {
                if (cachedLength != Long.MIN_VALUE) return cachedLength;
                FtpClient client = new FtpClient();
                try {
                    client.connect(host, port, username, password);
                    cachedLength = client.size(path);
                } finally {
                    client.disconnect();
                }
                return cachedLength;
            }

            @Override
            public InputStream openAt(long offset) throws IOException {
                FtpClient client = new FtpClient();
                try {
                    client.connect(host, port, username, password);
                    // The returned stream owns (and closes) the client.
                    return client.openStream(path, offset);
                } catch (IOException e) {
                    client.disconnect();
                    throw e;
                }
            }

            @Override
            public String contentType() {
                return NetFiles.mimeFor(fileName);
            }
        };
    }

    public static StreamProxy.Upstream forWebDav(final WebDavClient client,
                                                 final String path,
                                                 final String fileName) {
        return new StreamProxy.Upstream() {
            private long cachedLength = Long.MIN_VALUE;
            private volatile String responseType;

            @Override
            public synchronized long length() throws IOException {
                if (cachedLength != Long.MIN_VALUE) return cachedLength;
                HttpURLConnection conn = client.openGet(path, 0);
                try {
                    int code = conn.getResponseCode();
                    if (code != 200 && code != 206) {
                        throw new IOException("WebDAV GET failed (HTTP "
                                + code + ")");
                    }
                    cachedLength = conn.getContentLengthLong();
                    String range = conn.getHeaderField("Content-Range");
                    long fromRange = totalFromContentRange(range);
                    if (fromRange >= 0) cachedLength = fromRange;
                } finally {
                    conn.disconnect();
                }
                return cachedLength;
            }

            @Override
            public InputStream openAt(final long offset) throws IOException {
                HttpURLConnection conn = client.openGet(path, offset);
                int code = conn.getResponseCode();
                if (code != 200 && code != 206) {
                    conn.disconnect();
                    throw new IOException("WebDAV GET failed (HTTP "
                            + code + ")");
                }
                long total = totalFromContentRange(
                        conn.getHeaderField("Content-Range"));
                if (total >= 0) {
                    synchronized (this) {
                        cachedLength = total;
                    }
                }
                String type = conn.getContentType();
                if (type != null) responseType = type;
                InputStream raw = conn.getInputStream();
                if (code == 200 && offset > 0) {
                    // The server ignored the Range header: skip manually.
                    skipFully(raw, offset);
                }
                final HttpURLConnection owned = conn;
                return new FilterInputStream(raw) {
                    @Override
                    public void close() throws IOException {
                        try {
                            super.close();
                        } finally {
                            owned.disconnect();
                        }
                    }
                };
            }

            @Override
            public String contentType() {
                String t = responseType;
                return t != null ? t : NetFiles.mimeFor(fileName);
            }
        };
    }

    /** Total size from a "bytes a-b/TOTAL" Content-Range, or -1. */
    static long totalFromContentRange(String header) {
        if (header == null) return -1;
        int slash = header.lastIndexOf('/');
        if (slash < 0) return -1;
        try {
            return Long.parseLong(header.substring(slash + 1).trim());
        } catch (NumberFormatException e) {
            return -1; // "*"
        }
    }

    private static void skipFully(InputStream in, long bytes)
            throws IOException {
        long left = bytes;
        while (left > 0) {
            long skipped = in.skip(left);
            if (skipped <= 0) {
                if (in.read() < 0) {
                    throw new IOException("Stream shorter than range offset");
                }
                skipped = 1;
            }
            left -= skipped;
        }
    }
}
