package io.github.dipu69_star.vyron;

import android.app.RecoverableSecurityException;
import android.content.IntentSender;

/**
 * Scoped-storage consent plumbing (2.1). This class is the ONLY place
 * that references {@link RecoverableSecurityException} (an API 29+
 * class), and it is only invoked on Android 10+, so older devices never
 * resolve the class.
 *
 * On Android 10+, updating or deleting a MediaStore item the app does
 * not own throws a RecoverableSecurityException carrying a consent
 * intent; once the user approves it, the same operation succeeds.
 */
final class ScopedOps {

    private ScopedOps() { }

    /** The consent IntentSender carried by {@code e}, or null if the
     *  exception is a plain, non-recoverable SecurityException. */
    static IntentSender consentSender(SecurityException e) {
        if (e instanceof RecoverableSecurityException) {
            return ((RecoverableSecurityException) e)
                    .getUserAction().getActionIntent().getIntentSender();
        }
        return null;
    }
}
