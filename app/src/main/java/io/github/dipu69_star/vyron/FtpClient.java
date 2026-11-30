package io.github.dipu69_star.vyron;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A minimal FTP client in pure Java (2.4): USER/PASS login, binary
 * mode, passive transfers, LIST browsing, SIZE and RETR with REST
 * resume. One instance = one control connection; data connections are
 * opened per transfer and closed with it.
 *
 * No Android imports, so it can be exercised on a desktop JVM against
 * a test server. Not thread-safe: use one client per thread/transfer.
 */
public final class FtpClient {

    private static final int CONNECT_TIMEOUT_MS = 15000;
    private static final int CONTROL_TIMEOUT_MS = 30000;
    private static final int DATA_TIMEOUT_MS = 120000;

    private static final Pattern PASV_REPLY =
            Pattern.compile("\\((\\d+),(\\d+),(\\d+),(\\d+),(\\d+),(\\d+)\\)");

    private Socket control;
    private BufferedReader in;
    private BufferedWriter out;

    private static Socket openSocket(String host, int port, int timeoutMs)
            throws IOException {
        return NetSockets.open(host, port, timeoutMs);
    }

    /** Opens the control connection and logs in. Anonymous when the
     *  username is empty. Throws IOException on any refusal. */
    public void connect(String host, int port, String username,
                        String password) throws IOException {
        control = openSocket(host, port, CONNECT_TIMEOUT_MS);
        control.setSoTimeout(CONTROL_TIMEOUT_MS);
        in = new BufferedReader(new InputStreamReader(
                control.getInputStream(), StandardCharsets.UTF_8));
        out = new BufferedWriter(new OutputStreamWriter(
                control.getOutputStream(), StandardCharsets.UTF_8));
        expect(readReplyCode(), 220); // greeting
        // UTF-8 file names where the server supports them; ignored if not.
        try {
            command("OPTS UTF8 ON"); // command() consumes the reply
        } catch (IOException ignored) {
        }
        String user = username == null || username.isEmpty()
                ? "anonymous" : username;
        int code = command("USER " + user);
        if (code == 331) {
            expect(command("PASS "
                    + (password == null ? "" : password)), 230, 202);
        } else if (code != 230 && code != 202) {
            throw new IOException("FTP login refused (code " + code + ")");
        }
        expect(command("TYPE I"), 200);
    }

    public boolean isConnected() {
        return control != null && control.isConnected() && !control.isClosed();
    }

    /** Directory listing of {@code path} ("" or "/" lists the root). */
    public List<NetEntry> list(String path) throws IOException {
        String dir = (path == null || path.isEmpty()) ? "/" : path;
        Socket data = openPassive();
        int code = command(dir.equals("/") ? "LIST" : "LIST " + dir);
        if (code != 150 && code != 125) {
            closeQuietly(data);
            throw new IOException("FTP LIST refused (code " + code + ")");
        }
        List<NetEntry> entries = new ArrayList<>();
        try (BufferedReader din = new BufferedReader(new InputStreamReader(
                data.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = din.readLine()) != null) {
                NetEntry e = FtpListParser.parse(line, dir);
                if (e != null) entries.add(e);
            }
        } finally {
            closeQuietly(data);
        }
        expect(readReplyCode(), 226, 250);
        return entries;
    }

    /** File size via the SIZE command, or -1 when the server won't say. */
    public long size(String path) {
        try {
            int code = command("SIZE " + path);
            if (code == 213) {
                String text = lastReplyText;
                int sp = text.indexOf(' ');
                if (sp >= 0) {
                    return Long.parseLong(text.substring(sp + 1).trim());
                }
            }
        } catch (Exception ignored) {
        }
        return -1;
    }

    /**
     * Opens a RETR stream for {@code path} starting at byte {@code offset}
     * (REST is only sent when offset &gt; 0). The returned stream owns the
     * data socket AND this control connection: closing the stream finishes
     * the transfer and closes the client. Do not reuse the client after.
     */
    public InputStream openStream(final String path, final long offset)
            throws IOException {
        Socket data = openPassive();
        if (offset > 0) {
            int rc = command("REST " + offset);
            if (rc != 350) {
                closeQuietly(data);
                throw new IOException("FTP REST refused (code " + rc + ")");
            }
        }
        int code = command("RETR " + path);
        if (code != 150 && code != 125) {
            closeQuietly(data);
            throw new IOException("FTP RETR refused (code " + code + ")");
        }
        final InputStream raw = data.getInputStream();
        final Socket dataSocket = data;
        return new InputStream() {
            private boolean closed;

            @Override
            public int read() throws IOException {
                return raw.read();
            }

            @Override
            public int read(byte[] b, int off, int len) throws IOException {
                return raw.read(b, off, len);
            }

            @Override
            public long skip(long n) throws IOException {
                return raw.skip(n);
            }

            @Override
            public int available() throws IOException {
                return raw.available();
            }

            @Override
            public void close() throws IOException {
                if (closed) return;
                closed = true;
                try {
                    raw.close();
                } finally {
                    closeQuietly(dataSocket);
                    // Drain the transfer-complete reply, then hang up.
                    try {
                        readReplyCode();
                    } catch (Exception ignored) {
                    }
                    disconnect();
                }
            }
        };
    }

    /** Sends QUIT and closes the control connection. Safe to call twice. */
    public void disconnect() {
        if (control == null) return;
        try {
            command("QUIT");
        } catch (Exception ignored) {
        }
        closeQuietly(control);
        control = null;
    }

    // ------------------------------------------------------------------

    private Socket openPassive() throws IOException {
        int code = command("PASV");
        if (code != 227) {
            throw new IOException("FTP PASV refused (code " + code + ")");
        }
        Matcher m = PASV_REPLY.matcher(lastReplyText);
        if (!m.find()) {
            throw new IOException("Unparseable PASV reply: " + lastReplyText);
        }
        String host = m.group(1) + "." + m.group(2) + "."
                + m.group(3) + "." + m.group(4);
        int port = Integer.parseInt(m.group(5)) * 256
                + Integer.parseInt(m.group(6));
        Socket data = openSocket(host, port, CONNECT_TIMEOUT_MS);
        data.setSoTimeout(DATA_TIMEOUT_MS);
        return data;
    }

    private String lastReplyText = "";

    /** Sends a command and returns the reply code; keeps the raw text. */
    private int command(String cmd) throws IOException {
        out.write(cmd);
        out.write("\r\n");
        out.flush();
        return readReplyCode();
    }

    /** Reads a (possibly multi-line) reply; returns its 3-digit code. */
    private int readReplyCode() throws IOException {
        String line = in.readLine();
        if (line == null) {
            throw new IOException("FTP server closed the connection");
        }
        lastReplyText = line;
        if (line.length() < 3) {
            throw new IOException("Bad FTP reply: " + line);
        }
        int code;
        try {
            code = Integer.parseInt(line.substring(0, 3));
        } catch (NumberFormatException e) {
            throw new IOException("Bad FTP reply: " + line);
        }
        if (line.length() > 3 && line.charAt(3) == '-') {
            // Multi-line reply: consume until "NNN " for the same code.
            String prefix = line.substring(0, 3) + " ";
            String next;
            while ((next = in.readLine()) != null) {
                lastReplyText = next;
                if (next.startsWith(prefix)) break;
            }
        }
        return code;
    }

    private int expect(int code, int... wanted) throws IOException {
        for (int w : wanted) {
            if (code == w) return code;
        }
        throw new IOException("Unexpected FTP reply " + code
                + ": " + lastReplyText);
    }

    private static void closeQuietly(Socket s) {
        if (s != null) {
            try {
                s.close();
            } catch (IOException ignored) {
            }
        }
    }
}
