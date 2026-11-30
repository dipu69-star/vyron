package io.github.dipu69_star.vyron;

import android.content.Context;

/**
 * App-lock state machine (2.5). Process-level statics, driven by
 * {@link VyronApp}'s activity lifecycle callbacks:
 *
 *   - Cold start with the lock on: locked until the PIN (or
 *     biometrics) succeeds once.
 *   - After unlocking, the app stays unlocked while it is in the
 *     foreground.
 *   - Going to the background starts a grace timer; coming back
 *     within {@link #GRACE_MS} stays unlocked, coming back later
 *     re-locks.
 *
 * Only UI entry is gated. Services (background playback, web
 * share) are not activities and are never touched by the lock.
 */
public final class AppLock {

    /** How long the app may sit in the background before re-locking. */
    static final long GRACE_MS = 30_000L;

    private static boolean unlocked;
    private static long backgroundedAt;
    private static boolean lockShowing;

    private AppLock() { }

    public static synchronized boolean shouldLock(Context context) {
        if (!AppSettings.lockEnabled(context)) return false;
        if (lockShowing) return false;
        if (!unlocked) return true;
        return backgroundedAt > 0
                && System.currentTimeMillis() - backgroundedAt > GRACE_MS;
    }

    /** An activity came to the foreground: the grace timer resets. */
    public static synchronized void noteForeground() {
        backgroundedAt = 0;
    }

    /** All activities went away: start the grace timer. */
    public static synchronized void noteBackground() {
        if (backgroundedAt == 0) {
            backgroundedAt = System.currentTimeMillis();
        }
    }

    /** The user proved the PIN / biometrics on the lock screen. */
    public static synchronized void markUnlocked() {
        unlocked = true;
        backgroundedAt = 0;
        lockShowing = false;
    }

    public static synchronized void setLockShowing(boolean showing) {
        lockShowing = showing;
    }

    public static synchronized boolean isLockShowing() {
        return lockShowing;
    }
}
