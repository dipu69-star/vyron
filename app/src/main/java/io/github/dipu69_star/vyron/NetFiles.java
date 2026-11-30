package io.github.dipu69_star.vyron;

import java.util.Locale;

/**
 * Small shared helpers for remote (FTP / WebDAV) file handling, 2.4.
 * Pure Java (no Android imports).
 */
public final class NetFiles {

    private NetFiles() { }

    /** Extensions VYRON treats as playable video files on remote servers. */
    private static final String[] VIDEO_EXTENSIONS = {
            "mp4", "mkv", "avi", "mov", "webm", "3gp", "ts", "m4v",
    };

    public static boolean isVideo(String name) {
        if (name == null) return false;
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) return false;
        String ext = name.substring(dot + 1).toLowerCase(Locale.US);
        for (String e : VIDEO_EXTENSIONS) {
            if (e.equals(ext)) return true;
        }
        return false;
    }

    /** A MIME type guess for the local proxy's Content-Type header. */
    public static String mimeFor(String name) {
        if (name == null) return "application/octet-stream";
        int dot = name.lastIndexOf('.');
        if (dot < 0) return "application/octet-stream";
        switch (name.substring(dot + 1).toLowerCase(Locale.US)) {
            case "mp4":
            case "m4v":
                return "video/mp4";
            case "mkv":
                return "video/x-matroska";
            case "avi":
                return "video/x-msvideo";
            case "mov":
                return "video/quicktime";
            case "webm":
                return "video/webm";
            case "3gp":
                return "video/3gpp";
            case "ts":
                return "video/mp2t";
            default:
                return "application/octet-stream";
        }
    }

    /** Joins a remote directory path and a child name with one slash. */
    public static String joinPath(String dir, String name) {
        if (dir == null || dir.isEmpty() || "/".equals(dir)) return "/" + name;
        return dir.endsWith("/") ? dir + name : dir + "/" + name;
    }

    /** Parent of an absolute remote path; "/" stays "/". */
    public static String parentPath(String path) {
        if (path == null || path.length() <= 1) return "/";
        String p = path.endsWith("/")
                ? path.substring(0, path.length() - 1) : path;
        int slash = p.lastIndexOf('/');
        return slash <= 0 ? "/" : p.substring(0, slash);
    }

    /** Last segment of a remote path ("" for "/"). */
    public static String baseName(String path) {
        if (path == null) return "";
        String p = path.endsWith("/") && path.length() > 1
                ? path.substring(0, path.length() - 1) : path;
        int slash = p.lastIndexOf('/');
        return slash >= 0 ? p.substring(slash + 1) : p;
    }
}
