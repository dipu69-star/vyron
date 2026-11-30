package io.github.dipu69_star.vyron;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;

/**
 * App-lock PIN hashing (2.5). Pure Java so it can be unit-tested
 * off-device. The PIN itself is never stored: only a random salt
 * and an iterated SHA-256 hash of salt + PIN live in
 * SharedPreferences (see AppSettings).
 */
public final class PinLock {

    private static final int ITERATIONS = 4096;
    private static final int SALT_BYTES = 16;

    private PinLock() { }

    /** A fresh random salt, hex-encoded. */
    public static String newSalt() {
        byte[] salt = new byte[SALT_BYTES];
        new SecureRandom().nextBytes(salt);
        return toHex(salt);
    }

    /** Iterated SHA-256 of the salt and PIN, hex-encoded. */
    public static String hash(String pin, String saltHex) {
        byte[] salt = fromHex(saltHex);
        MessageDigest md = sha256();
        md.update(salt);
        byte[] digest = md.digest(pin.getBytes(StandardCharsets.UTF_8));
        for (int i = 1; i < ITERATIONS; i++) {
            md.reset();
            md.update(salt);
            digest = md.digest(digest);
        }
        return toHex(digest);
    }

    /** Constant-time comparison of a candidate PIN against the
     *  stored salt + hash. */
    public static boolean verify(String pin, String saltHex,
                                 String expectedHashHex) {
        if (pin == null || saltHex == null || expectedHashHex == null) {
            return false;
        }
        String actual = hash(pin, saltHex);
        return MessageDigest.isEqual(
                actual.getBytes(StandardCharsets.UTF_8),
                expectedHashHex.getBytes(StandardCharsets.UTF_8));
    }

    /** App-lock PINs are 4–6 digits. */
    public static boolean isValidPin(String pin) {
        if (pin == null || pin.length() < 4 || pin.length() > 6) return false;
        for (int i = 0; i < pin.length(); i++) {
            if (!Character.isDigit(pin.charAt(i))) return false;
        }
        return true;
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 is guaranteed on every Java/Android runtime.
            throw new IllegalStateException(e);
        }
    }

    static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    static byte[] fromHex(String hex) {
        if (hex == null || hex.length() % 2 != 0) return new byte[0];
        byte[] out = new byte[hex.length() / 2];
        for (int i = 0; i < out.length; i++) {
            int hi = Character.digit(hex.charAt(i * 2), 16);
            int lo = Character.digit(hex.charAt(i * 2 + 1), 16);
            if (hi < 0 || lo < 0) return new byte[0];
            out[i] = (byte) ((hi << 4) | lo);
        }
        return out;
    }
}
