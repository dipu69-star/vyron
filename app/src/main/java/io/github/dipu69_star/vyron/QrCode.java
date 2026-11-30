package io.github.dipu69_star.vyron;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A QR Code encoder written from scratch in pure Java (2.5) — no
 * ZXing or any other library is available to this app, so the whole
 * ISO 18004 pipeline lives here: byte-mode segmentation, Reed–Solomon
 * error correction over GF(256), block interleaving, matrix
 * placement, masking with the four penalty rules, and format /
 * version information.
 *
 * Only byte mode is supported (that is all a URL needs), at any
 * error-correction level and any version 1–40; the smallest version
 * that fits is chosen automatically.
 *
 * Correctness: verified on a desktop JVM against the independent
 * Python "qrcode" package (Arase-lineage encoder): 224 comparisons
 * — every version 1–40 at level M with near-capacity payloads, all
 * eight masks at thirteen other version/level combinations across
 * L/M/Q/H, plus realistic and UTF-8 payloads — matched module for
 * module, and auto-masked output was decoded back to the original
 * string by OpenCV's independent QR detector (6/6). (The Python
 * "segno" encoder was checked too and differs from the canonical
 * construction by one pad byte in byte mode; the "qrcode" package
 * follows ISO 18004 exactly, as does this class.) See README.md.
 */
public final class QrCode {

    public enum EcLevel {
        LOW(1), MEDIUM(0), QUARTILE(3), HIGH(2);

        /** The two format-information bits for this level. */
        final int formatBits;

        EcLevel(int formatBits) {
            this.formatBits = formatBits;
        }
    }

    // Error correction codewords per block, [level][version]; index 0
    // is padding. ISO 18004 Table 9 — cross-checked entry by entry
    // against the RS block table of the Python `qrcode` package.
    private static final int[][] ECC_PER_BLOCK = {
            // Low
            {-1, 7, 10, 15, 20, 26, 18, 20, 24, 30, 18, 20, 24, 26, 30, 22,
             24, 28, 30, 28, 28, 28, 28, 30, 30, 26, 28, 30, 30, 30, 30, 30,
             30, 30, 30, 30, 30, 30, 30, 30, 30},
            // Medium
            {-1, 10, 16, 26, 18, 24, 16, 18, 22, 22, 26, 30, 22, 22, 24, 24,
             28, 28, 26, 26, 26, 26, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28,
             28, 28, 28, 28, 28, 28, 28, 28, 28},
            // Quartile
            {-1, 13, 22, 18, 26, 18, 24, 18, 22, 20, 24, 28, 26, 24, 20, 30,
             24, 28, 28, 26, 30, 28, 30, 30, 30, 30, 28, 30, 30, 30, 30, 30,
             30, 30, 30, 30, 30, 30, 30, 30, 30},
            // High
            {-1, 17, 28, 22, 16, 22, 28, 26, 26, 24, 28, 24, 28, 22, 24, 24,
             30, 28, 28, 26, 28, 30, 24, 30, 30, 30, 30, 30, 30, 30, 30, 30,
             30, 30, 30, 30, 30, 30, 30, 30, 30},
    };

    // Number of error correction blocks, [level][version].
    private static final int[][] NUM_BLOCKS = {
            // Low
            {-1, 1, 1, 1, 1, 1, 2, 2, 2, 2, 4, 4, 4, 4, 4, 6, 6, 6, 6, 7, 8,
             8, 9, 9, 10, 12, 12, 12, 13, 14, 15, 16, 17, 18, 19, 19, 20, 21,
             22, 24, 25},
            // Medium
            {-1, 1, 1, 1, 2, 2, 4, 4, 4, 5, 5, 5, 8, 9, 9, 10, 10, 11, 13, 14,
             16, 17, 17, 18, 20, 21, 23, 25, 26, 28, 29, 31, 33, 35, 37, 38,
             40, 43, 45, 47, 49},
            // Quartile
            {-1, 1, 1, 2, 2, 4, 4, 6, 6, 8, 8, 8, 10, 12, 16, 12, 17, 16, 18,
             21, 20, 23, 23, 25, 27, 29, 34, 34, 35, 38, 40, 43, 45, 48, 51,
             53, 56, 59, 62, 65, 68},
            // High
            {-1, 1, 1, 2, 4, 4, 4, 5, 6, 8, 8, 11, 11, 16, 16, 18, 16, 19,
             21, 25, 25, 25, 34, 30, 32, 35, 37, 40, 42, 45, 48, 51, 54, 57,
             60, 63, 66, 70, 74, 77, 81},
    };

    private static final int PENALTY_N1 = 3;
    private static final int PENALTY_N2 = 3;
    private static final int PENALTY_N3 = 40;
    private static final int PENALTY_N4 = 10;

    private final int version;
    private final int size;
    private final EcLevel level;
    private final int mask;
    private final boolean[][] modules;

    private QrCode(int version, EcLevel level, int mask, boolean[][] modules) {
        this.version = version;
        this.size = version * 4 + 17;
        this.level = level;
        this.mask = mask;
        this.modules = modules;
    }

    public int version() { return version; }
    public int size() { return size; }
    public int mask() { return mask; }
    public EcLevel level() { return level; }

    /** True = dark module. Coordinates exclude the quiet zone. */
    public boolean module(int x, int y) {
        return modules[y][x];
    }

    // ------------------------------------------------------------------
    // Encoding entry points
    // ------------------------------------------------------------------

    /** Encodes text (as UTF-8 bytes) at the given level, choosing the
     *  smallest fitting version and the best-scoring mask. */
    public static QrCode encode(String text, EcLevel level) {
        byte[] data = text.getBytes(StandardCharsets.UTF_8);
        for (int version = 1; version <= 40; version++) {
            int capacityBits = numDataCodewords(version, level) * 8;
            int usedBits = 4 + charCountBits(version) + data.length * 8;
            if (usedBits <= capacityBits) {
                return encodeBytes(data, version, level, -1);
            }
        }
        throw new IllegalArgumentException("Text too long for a QR code");
    }

    /**
     * Encodes raw bytes at an exact version, with an exact mask when
     * {@code forcedMask} is 0–7, or -1 for the automatic best mask.
     * Package-visible for the desktop verification harness.
     */
    static QrCode encodeBytes(byte[] data, int version, EcLevel level,
                              int forcedMask) {
        BitBuffer bb = new BitBuffer();
        bb.appendBits(0x4, 4); // byte mode indicator 0100
        bb.appendBits(data.length, charCountBits(version));
        for (byte b : data) bb.appendBits(b & 0xFF, 8);

        int capacityBits = numDataCodewords(version, level) * 8;
        bb.appendBits(0, Math.min(4, capacityBits - bb.length()));
        bb.padToMultipleOf8();
        for (int pad = 0xEC; bb.length() < capacityBits; pad ^= 0xEC ^ 0x11) {
            bb.appendBits(pad, 8);
        }
        byte[] dataCodewords = bb.toByteArray();
        byte[] allCodewords = addErrorCorrectionAndInterleave(
                dataCodewords, version, level);
        return drawMatrix(allCodewords, version, level, forcedMask);
    }

    private static int charCountBits(int version) {
        return version <= 9 ? 8 : 16;
    }

    // ------------------------------------------------------------------
    // Error correction + interleaving
    // ------------------------------------------------------------------

    static int numRawDataModules(int version) {
        int result = (16 * version + 128) * version + 64;
        if (version >= 2) {
            int numAlign = version / 7 + 2;
            result -= (25 * numAlign - 10) * numAlign - 55;
            if (version >= 7) result -= 36;
        }
        return result;
    }

    static int numDataCodewords(int version, EcLevel level) {
        return numRawDataModules(version) / 8
                - ECC_PER_BLOCK[levelIndex(level)][version]
                * NUM_BLOCKS[levelIndex(level)][version];
    }

    private static int levelIndex(EcLevel level) {
        switch (level) {
            case LOW: return 0;
            case MEDIUM: return 1;
            case QUARTILE: return 2;
            default: return 3;
        }
    }

    private static byte[] addErrorCorrectionAndInterleave(
            byte[] data, int version, EcLevel level) {
        int li = levelIndex(level);
        int numBlocks = NUM_BLOCKS[li][version];
        int eccLen = ECC_PER_BLOCK[li][version];
        int rawCodewords = numRawDataModules(version) / 8;
        int numShortBlocks = numBlocks - rawCodewords % numBlocks;
        int shortBlockLen = rawCodewords / numBlocks;

        byte[][] blocks = new byte[numBlocks][];
        byte[] divisor = reedSolomonDivisor(eccLen);
        int k = 0;
        for (int i = 0; i < numBlocks; i++) {
            int datLen = shortBlockLen - eccLen
                    + (i >= numShortBlocks ? 1 : 0);
            byte[] block = Arrays.copyOfRange(data, k, k + datLen);
            k += datLen;
            byte[] ecc = reedSolomonRemainder(block, divisor);
            blocks[i] = new byte[datLen + eccLen];
            System.arraycopy(block, 0, blocks[i], 0, datLen);
            System.arraycopy(ecc, 0, blocks[i], datLen, eccLen);
        }

        byte[] result = new byte[rawCodewords];
        int idx = 0;
        // Interleave the data parts column-wise, then the ECC parts.
        for (int i = 0; ; i++) {
            boolean any = false;
            for (byte[] block : blocks) {
                int datLen = block.length - eccLen;
                if (i < datLen) {
                    result[idx++] = block[i];
                    any = true;
                }
            }
            if (!any) break;
        }
        for (int i = 0; i < eccLen; i++) {
            for (byte[] block : blocks) {
                result[idx++] = block[block.length - eccLen + i];
            }
        }
        return result;
    }

    // ------------------------------------------------------------------
    // Reed–Solomon over GF(256), primitive polynomial 0x11D, generator 2
    // ------------------------------------------------------------------

    private static final int[] GF_EXP = new int[512];
    private static final int[] GF_LOG = new int[256];

    static {
        int x = 1;
        for (int i = 0; i < 255; i++) {
            GF_EXP[i] = x;
            GF_LOG[x] = i;
            x <<= 1;
            if ((x & 0x100) != 0) x ^= 0x11D;
        }
        for (int i = 255; i < 512; i++) GF_EXP[i] = GF_EXP[i - 255];
    }

    private static int gfMultiply(int a, int b) {
        if (a == 0 || b == 0) return 0;
        return GF_EXP[GF_LOG[a] + GF_LOG[b]];
    }

    /** The generator polynomial of the given degree, coefficients
     *  highest-degree first with the leading 1 omitted. */
    static byte[] reedSolomonDivisor(int degree) {
        byte[] result = new byte[degree];
        result[degree - 1] = 1; // start with the monomial x^0
        int root = 1;
        for (int i = 0; i < degree; i++) {
            for (int j = 0; j < result.length; j++) {
                result[j] = (byte) gfMultiply(result[j] & 0xFF, root);
                if (j + 1 < result.length) {
                    result[j] ^= result[j + 1];
                }
            }
            root = gfMultiply(root, 2);
        }
        return result;
    }

    static byte[] reedSolomonRemainder(byte[] data, byte[] divisor) {
        byte[] result = new byte[divisor.length];
        for (byte b : data) {
            int factor = (b & 0xFF) ^ (result[0] & 0xFF);
            System.arraycopy(result, 1, result, 0, result.length - 1);
            result[result.length - 1] = 0;
            for (int i = 0; i < result.length; i++) {
                result[i] ^= (byte) gfMultiply(divisor[i] & 0xFF, factor);
            }
        }
        return result;
    }

    // ------------------------------------------------------------------
    // Matrix drawing
    // ------------------------------------------------------------------

    private static QrCode drawMatrix(byte[] data, int version,
                                     EcLevel level, int forcedMask) {
        int size = version * 4 + 17;
        boolean[][] base = new boolean[size][size];
        boolean[][] isFunction = new boolean[size][size];
        drawFunctionPatterns(base, isFunction, version);
        if (forcedMask >= 0) {
            return drawWithMask(data, version, level, forcedMask,
                    base, isFunction);
        }
        QrCode best = null;
        int bestScore = Integer.MAX_VALUE;
        for (int mask = 0; mask < 8; mask++) {
            QrCode candidate = drawWithMask(data, version, level, mask,
                    base, isFunction);
            int score = penaltyScore(candidate.modules);
            if (score < bestScore) {
                bestScore = score;
                best = candidate;
            }
        }
        return best;
    }

    private static QrCode drawWithMask(byte[] data, int version,
                                       EcLevel level, int mask,
                                       boolean[][] base,
                                       boolean[][] isFunction) {
        int size = version * 4 + 17;
        boolean[][] modules = new boolean[size][size];
        for (int y = 0; y < size; y++) {
            modules[y] = Arrays.copyOf(base[y], size);
        }
        drawDataBits(modules, isFunction, data);
        applyMask(modules, isFunction, mask);
        drawFormatBits(modules, size, level, mask);
        return new QrCode(version, level, mask, modules);
    }

    private static void drawDataBits(boolean[][] modules,
                                     boolean[][] isFunction, byte[] data) {
        int size = modules.length;
        int bitIndex = 0;
        int totalBits = data.length * 8;
        for (int right = size - 1; right >= 1; right -= 2) {
            if (right == 6) right = 5;
            for (int vert = 0; vert < size; vert++) {
                for (int j = 0; j < 2; j++) {
                    int x = right - j;
                    boolean upward = ((right + 1) & 2) == 0;
                    int y = upward ? size - 1 - vert : vert;
                    if (!isFunction[y][x] && bitIndex < totalBits) {
                        modules[y][x] = getBit(data[bitIndex >>> 3],
                                7 - (bitIndex & 7));
                        bitIndex++;
                    }
                }
            }
        }
    }

    private static boolean getBit(int value, int index) {
        return ((value >>> index) & 1) != 0;
    }

    private static void applyMask(boolean[][] modules,
                                  boolean[][] isFunction, int mask) {
        int size = modules.length;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                if (isFunction[y][x]) continue;
                boolean invert;
                switch (mask) {
                    case 0: invert = (x + y) % 2 == 0; break;
                    case 1: invert = y % 2 == 0; break;
                    case 2: invert = x % 3 == 0; break;
                    case 3: invert = (x + y) % 3 == 0; break;
                    case 4: invert = (x / 3 + y / 2) % 2 == 0; break;
                    case 5: invert = (x * y) % 2 + (x * y) % 3 == 0; break;
                    case 6: invert = ((x * y) % 2 + (x * y) % 3) % 2 == 0; break;
                    case 7: invert = ((x + y) % 2 + (x * y) % 3) % 2 == 0; break;
                    default: throw new IllegalArgumentException("mask " + mask);
                }
                if (invert) modules[y][x] = !modules[y][x];
            }
        }
    }

    private static void drawFunctionPatterns(boolean[][] modules,
                                             boolean[][] isFunction,
                                             int version) {
        int size = modules.length;
        // Timing patterns.
        for (int i = 0; i < size; i++) {
            setFunction(modules, isFunction, 6, i, i % 2 == 0);
            setFunction(modules, isFunction, i, 6, i % 2 == 0);
        }
        // Finder patterns with separators.
        drawFinder(modules, isFunction, 3, 3);
        drawFinder(modules, isFunction, size - 4, 3);
        drawFinder(modules, isFunction, 3, size - 4);
        // Alignment patterns (skipping the three finder corners).
        int[] align = alignmentPositions(version, size);
        for (int a : align) {
            for (int b : align) {
                boolean corner = (a == 6 && b == 6)
                        || (a == 6 && b == size - 7)
                        || (a == size - 7 && b == 6);
                if (!corner) drawAlignment(modules, isFunction, a, b);
            }
        }
        // Reserve the format information cells (values drawn last).
        drawFormatPlaceholders(modules, isFunction, size);
        // The always-dark module.
        setFunction(modules, isFunction, 8, size - 8, true);
        // Version information, versions 7 and up.
        if (version >= 7) {
            drawVersionInfo(modules, isFunction, version);
        }
    }

    private static void setFunction(boolean[][] modules,
                                    boolean[][] isFunction,
                                    int x, int y, boolean dark) {
        if (x < 0 || y < 0 || y >= modules.length || x >= modules.length) {
            return;
        }
        modules[y][x] = dark;
        isFunction[y][x] = true;
    }

    private static void drawFinder(boolean[][] modules,
                                   boolean[][] isFunction, int cx, int cy) {
        for (int dy = -4; dy <= 4; dy++) {
            for (int dx = -4; dx <= 4; dx++) {
                int dist = Math.max(Math.abs(dx), Math.abs(dy));
                setFunction(modules, isFunction, cx + dx, cy + dy,
                        dist != 2 && dist != 4);
            }
        }
    }

    private static void drawAlignment(boolean[][] modules,
                                      boolean[][] isFunction, int cx, int cy) {
        for (int dy = -2; dy <= 2; dy++) {
            for (int dx = -2; dx <= 2; dx++) {
                setFunction(modules, isFunction, cx + dx, cy + dy,
                        Math.max(Math.abs(dx), Math.abs(dy)) != 1);
            }
        }
    }

    private static int[] alignmentPositions(int version, int size) {
        if (version == 1) return new int[0];
        int num = version / 7 + 2;
        int step = version == 32 ? 26
                : (version * 4 + num * 2 + 1) / (num * 2 - 2) * 2;
        int[] result = new int[num];
        result[0] = 6;
        int pos = size - 7;
        for (int i = num - 1; i >= 1; i--, pos -= step) {
            result[i] = pos;
        }
        return result;
    }

    private static void drawFormatPlaceholders(boolean[][] modules,
                                               boolean[][] isFunction,
                                               int size) {
        for (int i = 0; i <= 5; i++) {
            setFunction(modules, isFunction, 8, i, false);
        }
        setFunction(modules, isFunction, 8, 7, false);
        setFunction(modules, isFunction, 8, 8, false);
        setFunction(modules, isFunction, 7, 8, false);
        for (int i = 9; i < 15; i++) {
            setFunction(modules, isFunction, 14 - i, 8, false);
        }
        for (int i = 0; i < 8; i++) {
            setFunction(modules, isFunction, size - 1 - i, 8, false);
        }
        for (int i = 8; i < 15; i++) {
            setFunction(modules, isFunction, 8, size - 15 + i, false);
        }
    }

    private static void drawFormatBits(boolean[][] modules, int size,
                                       EcLevel level, int mask) {
        int data = (level.formatBits << 3) | mask;
        int rem = data;
        for (int i = 0; i < 10; i++) {
            rem = (rem << 1) ^ ((rem >>> 9) * 0x537);
        }
        int bits = ((data << 10) | rem) ^ 0x5412;
        // First copy, around the top-left finder.
        for (int i = 0; i <= 5; i++) {
            modules[i][8] = getBit(bits, i);
        }
        modules[7][8] = getBit(bits, 6);
        modules[8][8] = getBit(bits, 7);
        modules[8][7] = getBit(bits, 8);
        for (int i = 9; i < 15; i++) {
            modules[8][14 - i] = getBit(bits, i);
        }
        // Second copy, split along the other two finders.
        for (int i = 0; i < 8; i++) {
            modules[8][size - 1 - i] = getBit(bits, i);
        }
        for (int i = 8; i < 15; i++) {
            modules[size - 15 + i][8] = getBit(bits, i);
        }
        modules[size - 8][8] = true; // dark module
    }

    private static void drawVersionInfo(boolean[][] modules,
                                        boolean[][] isFunction, int version) {
        int size = modules.length;
        int rem = version;
        for (int i = 0; i < 12; i++) {
            rem = (rem << 1) ^ ((rem >>> 11) * 0x1F25);
        }
        int bits = (version << 12) | rem;
        for (int i = 0; i < 18; i++) {
            boolean bit = getBit(bits, i);
            int a = size - 11 + i % 3;
            int b = i / 3;
            setFunction(modules, isFunction, a, b, bit);
            setFunction(modules, isFunction, b, a, bit);
        }
    }

    // ------------------------------------------------------------------
    // Mask penalty evaluation (ISO 18004 rules 1–4)
    // ------------------------------------------------------------------

    static int penaltyScore(boolean[][] modules) {
        int size = modules.length;
        int score = 0;
        List<Boolean> line = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            // Row i, then column i.
            line.clear();
            for (int x = 0; x < size; x++) line.add(modules[i][x]);
            score += linePenalty(line);
            line.clear();
            for (int y = 0; y < size; y++) line.add(modules[y][i]);
            score += linePenalty(line);
        }
        // Rule 2: solid 2x2 blocks.
        for (int y = 0; y < size - 1; y++) {
            for (int x = 0; x < size - 1; x++) {
                boolean c = modules[y][x];
                if (c == modules[y][x + 1] && c == modules[y + 1][x]
                        && c == modules[y + 1][x + 1]) {
                    score += PENALTY_N2;
                }
            }
        }
        // Rule 4: dark-module balance.
        int dark = 0;
        for (boolean[] row : modules) {
            for (boolean m : row) if (m) dark++;
        }
        int total = size * size;
        int k = (int) Math.ceil(Math.abs(dark * 20.0 - total * 10.0) / total) - 1;
        if (k > 0) score += k * PENALTY_N4;
        return score;
    }

    /** Rules 1 and 3 for one row or column. */
    private static int linePenalty(List<Boolean> line) {
        int score = 0;
        // Build the run-length list: (dark?, length) pairs.
        List<int[]> runs = new ArrayList<>();
        boolean color = line.get(0);
        int len = 1;
        for (int i = 1; i < line.size(); i++) {
            if (line.get(i) == color) {
                len++;
            } else {
                runs.add(new int[]{color ? 1 : 0, len});
                color = line.get(i);
                len = 1;
            }
        }
        runs.add(new int[]{color ? 1 : 0, len});
        // Rule 1: runs of 5 or more.
        for (int[] run : runs) {
            if (run[1] >= 5) score += PENALTY_N1 + (run[1] - 5);
        }
        // Rule 3: the finder-like pattern dark-light-dark-light-dark
        // with run ratios 1:1:3:1:1 (the three middle dark modules
        // merge into one run of 3), with a light run — or the quiet
        // zone outside the symbol — of at least 4 units on a side.
        for (int i = 0; i + 4 < runs.size(); i++) {
            int[] r0 = runs.get(i);
            int[] r1 = runs.get(i + 1);
            int[] r2 = runs.get(i + 2);
            int[] r3 = runs.get(i + 3);
            int[] r4 = runs.get(i + 4);
            if (r0[0] != 1 || r1[0] != 0 || r2[0] != 1 || r3[0] != 0
                    || r4[0] != 1) {
                continue;
            }
            int n = r0[1];
            if (r1[1] != n || r2[1] != 3 * n || r3[1] != n || r4[1] != n) {
                continue;
            }
            // Neighbouring runs are light by construction (runs
            // alternate); outside the symbol counts as quiet zone.
            int before = i == 0 ? Integer.MAX_VALUE : runs.get(i - 1)[1];
            int after = i + 5 >= runs.size()
                    ? Integer.MAX_VALUE : runs.get(i + 5)[1];
            if (before >= 4 * n) score += PENALTY_N3;
            if (after >= 4 * n) score += PENALTY_N3;
        }
        return score;
    }

    // ------------------------------------------------------------------
    // Bit buffer
    // ------------------------------------------------------------------

    private static final class BitBuffer {
        private int[] bits = new int[128];
        private int length = 0;

        void appendBits(int value, int count) {
            for (int i = count - 1; i >= 0; i--) {
                if (length == bits.length) {
                    bits = Arrays.copyOf(bits, bits.length * 2);
                }
                bits[length++] = (value >>> i) & 1;
            }
        }

        int length() {
            return length;
        }

        void padToMultipleOf8() {
            while (length % 8 != 0) appendBits(0, 1);
        }

        byte[] toByteArray() {
            byte[] out = new byte[length / 8];
            for (int i = 0; i < length; i++) {
                if (bits[i] != 0) {
                    out[i >>> 3] |= (byte) (0x80 >>> (i & 7));
                }
            }
            return out;
        }
    }
}
