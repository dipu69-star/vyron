package io.github.dipu69_star.vyron;

import java.util.Comparator;

/**
 * Numeric-aware ("natural") string ordering for file and video
 * names: embedded runs of digits compare by their numeric value,
 * everything else compares case-insensitively, so episode files
 * line up as E01, E02, … E09, E10 instead of the plain
 * lexicographic E01, E10, E02 … (3.4).
 *
 * The comparison is a total order: digit runs of equal numeric
 * value but different zero-padding ("E01" vs "E1") fall through to
 * the remaining text, and if the whole natural walk ties, a plain
 * case-sensitive compare breaks the tie deterministically. Truly
 * identical strings compare equal, so the stable list sort keeps
 * their previous relative order.
 */
public final class NaturalSort {

    private NaturalSort() { }

    public static final Comparator<String> COMPARATOR =
            NaturalSort::compare;

    /** Natural comparison of two names; null reads as "". */
    public static int compare(String a, String b) {
        if (a == null) a = "";
        if (b == null) b = "";
        int i = 0;
        int j = 0;
        int la = a.length();
        int lb = b.length();
        while (i < la && j < lb) {
            char ca = a.charAt(i);
            char cb = b.charAt(j);
            if (isDigit(ca) && isDigit(cb)) {
                int i2 = i;
                while (i2 < la && isDigit(a.charAt(i2))) i2++;
                int j2 = j;
                while (j2 < lb && isDigit(b.charAt(j2))) j2++;
                int c = compareDigitRuns(a, i, i2, b, j, j2);
                if (c != 0) return c;
                i = i2;
                j = j2;
            } else {
                int c = Character.toLowerCase(ca)
                        - Character.toLowerCase(cb);
                if (c != 0) return c;
                i++;
                j++;
            }
        }
        int rem = (la - i) - (lb - j);
        if (rem != 0) return rem;
        // Naturally equal but not identical (case or zero-padding
        // differed): deterministic tiebreak so every screen orders
        // the pair the same way.
        return a.compareTo(b);
    }

    /**
     * Compares two digit runs by numeric value without overflow:
     * strip leading zeros, then the longer run is the larger
     * number, then lexicographic on the stripped digits.
     */
    private static int compareDigitRuns(String a, int a0, int a1,
                                        String b, int b0, int b1) {
        while (a0 < a1 && a.charAt(a0) == '0') a0++;
        while (b0 < b1 && b.charAt(b0) == '0') b0++;
        int na = a1 - a0;
        int nb = b1 - b0;
        if (na != nb) return na - nb;
        for (int k = 0; k < na; k++) {
            int c = a.charAt(a0 + k) - b.charAt(b0 + k);
            if (c != 0) return c;
        }
        return 0;
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }
}
