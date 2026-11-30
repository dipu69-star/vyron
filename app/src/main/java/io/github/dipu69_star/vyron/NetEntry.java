package io.github.dipu69_star.vyron;

/**
 * One entry in a remote directory listing (FTP or WebDAV), 2.4.
 * Pure Java (no Android imports) so listings can be built and tested
 * off-device. {@code path} is the full remote path of the entry: an
 * absolute FTP path ("/Movies/a.mp4") or an absolute URL path for
 * WebDAV ("/dav/Movies/a.mp4"), already percent-decoded.
 */
public final class NetEntry {

    public final String name;
    public final String path;
    public final boolean directory;
    /** Size in bytes, or -1 when the server did not report one. */
    public final long size;

    public NetEntry(String name, String path, boolean directory, long size) {
        this.name = name;
        this.path = path;
        this.directory = directory;
        this.size = size;
    }

    /** True when this entry is a file VYRON can play. */
    public boolean isVideoFile() {
        return !directory && NetFiles.isVideo(name);
    }

    @Override
    public String toString() {
        return (directory ? "dir  " : "file ") + path + " (" + size + ")";
    }
}
