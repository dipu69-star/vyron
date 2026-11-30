package io.github.dipu69_star.vyron;

import java.util.ArrayList;

/**
 * Hand-off slot for the floating popup player (3.1). PlayerActivity
 * deposits the queue + position here and finishes; MainActivity
 * picks it up in onResume and plays the same item in its popup
 * window. Expanding the popup reverses the trip through the normal
 * PlayerActivity extras (EXTRA_START_POS reclaims the position), so
 * there is never more than one live playback session.
 */
public class PopupSession {

    public static ArrayList<String> paths;
    public static ArrayList<String> uris;
    public static ArrayList<String> titles;
    public static long[] ids;
    public static int index;
    public static long positionMs;
    public static float speed = 1.0f;
    public static boolean playing;
    public static boolean active;

    public static void set(ArrayList<String> paths, ArrayList<String> uris,
                           ArrayList<String> titles, long[] ids, int index,
                           long positionMs, float speed, boolean playing) {
        PopupSession.paths = paths;
        PopupSession.uris = uris;
        PopupSession.titles = titles;
        PopupSession.ids = ids;
        PopupSession.index = index;
        PopupSession.positionMs = positionMs;
        PopupSession.speed = speed;
        PopupSession.playing = playing;
        PopupSession.active = true;
    }

    public static void clear() {
        active = false;
        paths = null;
        uris = null;
        titles = null;
        ids = null;
        index = 0;
        positionMs = 0;
        playing = false;
    }
}
