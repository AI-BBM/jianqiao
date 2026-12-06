package cn.aibbm.jianqiao;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Self-contained pure-Java ISO/IEC 18004 QR Code decoder (Versions 1-10, EC levels L/M/Q/H,
 * all 8 mask patterns, GF(256) Reed-Solomon error correction, adaptive local + Otsu binarization,
 * rotation-invariant 3-finder + alignment perspective sampling). Zero external dependencies.
 */
public final class QrDecoder {
    private static final int MAX_VERSION = 10;

    // Format info BCH(15,5) valid 15-bit codewords (XORed with 0x5412), indexed by 5-bit data (0..31)
    private static final int[] FORMAT_DECODE_LOOKUP = new int[32];

    // GF(256) tables (primitive polynomial x^8 + x^4 + x^3 + x^2 + 1 = 0x11D)
    private static final int[] GF_EXP = new int[512];
    private static final int[] GF_LOG = new int[256];

    // Alignment pattern center coordinates for Versions 1..10
    private static final int[][] ALIGNMENT_CENTERS = {
            {},
            {},                 // V1
            {6, 18},            // V2
            {6, 22},            // V3
            {6, 26},            // V4
            {6, 30},            // V5
            {6, 34},            // V6
            {6, 22, 38},        // V7
            {6, 24, 42},        // V8
            {6, 26, 46},        // V9
            {6, 28, 50}         // V10
    };

    // EC block specs for Versions 1..10 x EC level (index 0=M, 1=L, 2=H, 3=Q -> matches format bits!)
    // Format bits: 00->M, 01->L, 10->H, 11->Q
    // Each entry: { totalCodewords, ecPerBlock, g1Blocks, g1Data, g2Blocks, g2Data }
    private static final int[][][] EC_SPECS = {
            null, // 0 unused
            { // V1 (26 total)
                    {26, 10, 1, 16, 0, 0}, // M
                    {26, 7,  1, 19, 0, 0}, // L
                    {26, 17, 1, 9,  0, 0}, // H
                    {26, 13, 1, 13, 0, 0}, // Q
            },
            { // V2 (44 total)
                    {44, 16, 1, 28, 0, 0}, // M
                    {44, 10, 1, 34, 0, 0}, // L
                    {44, 28, 1, 16, 0, 0}, // H
                    {44, 22, 1, 22, 0, 0}, // Q
            },
            { // V3 (70 total)
                    {70, 26, 1, 44, 0, 0}, // M
                    {70, 15, 1, 55, 0, 0}, // L
                    {70, 22, 2, 13, 0, 0}, // H
                    {70, 18, 2, 17, 0, 0}, // Q
            },
            { // V4 (100 total)
                    {100, 18, 2, 32, 0, 0}, // M
                    {100, 20, 1, 80, 0, 0}, // L
                    {100, 16, 4, 9,  0, 0}, // H
                    {100, 26, 2, 24, 0, 0}, // Q
            },
            { // V5 (134 total)
                    {134, 24, 2, 43, 0, 0}, // M
                    {134, 26, 1, 108, 0, 0}, // L
                    {134, 22, 2, 11, 2, 12}, // H
                    {134, 18, 2, 15, 2, 16}, // Q
            },
            { // V6 (172 total)
                    {172, 16, 4, 27, 0, 0}, // M
                    {172, 18, 2, 68, 0, 0}, // L
                    {172, 28, 4, 15, 0, 0}, // H
                    {172, 24, 4, 19, 0, 0}, // Q
            },
            { // V7 (196 total)
                    {196, 18, 4, 31, 0, 0}, // M
                    {196, 20, 2, 78, 0, 0}, // L
                    {196, 26, 4, 13, 1, 14}, // H
                    {196, 18, 2, 14, 4, 15}, // Q
            },
            { // V8 (242 total)
                    {242, 22, 2, 38, 2, 39}, // M
                    {242, 24, 2, 97, 0, 0}, // L
                    {242, 26, 4, 14, 2, 15}, // H
                    {242, 22, 4, 18, 2, 19}, // Q
            },
            { // V9 (292 total)
                    {292, 22, 3, 36, 2, 37}, // M
                    {292, 30, 2, 116, 0, 0}, // L
                    {292, 24, 4, 12, 4, 13}, // H
                    {292, 20, 4, 16, 4, 17}, // Q
            },
            { // V10 (346 total)
                    {346, 26, 4, 43, 1, 44}, // M
                    {346, 18, 2, 68, 2, 69}, // L
                    {346, 28, 6, 15, 2, 16}, // H
                    {346, 24, 6, 19, 2, 20}, // Q
            }
    };

    private static final String ALPHANUMERIC_CHARS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:";

    static {
        // Initialize GF(256)
        int x = 1;
        for (int i = 0; i < 255; i++) {
            GF_EXP[i] = x;
            GF_LOG[x] = i;
            x <<= 1;
            if ((x & 0x100) != 0) {
                x ^= 0x11D;
            }
        }
        for (int i = 255; i < 512; i++) {
            GF_EXP[i] = GF_EXP[i - 255];
        }

        // Precompute BCH(15,5) format codewords masked by 0x5412
        for (int data = 0; data < 32; data++) {
            int rem = data << 10;
            for (int bit = 14; bit >= 10; bit--) {
                if (((rem >>> bit) & 1) != 0) {
                    rem ^= (0x537 << (bit - 10));
                }
            }
            FORMAT_DECODE_LOOKUP[data] = ((data << 10) | rem) ^ 0x5412;
        }
    }

    private QrDecoder() {}

    public static String decodeArgb(int[] pixels, int width, int height) {
        if (pixels == null || width <= 0 || height <= 0 || pixels.length < width * height) {
            return null;
        }
        byte[] luma = new byte[width * height];
        for (int i = 0; i < width * height; i++) {
            int p = pixels[i];
            int r = (p >>> 16) & 0xFF;
            int g = (p >>> 8) & 0xFF;
            int b = p & 0xFF;
            luma[i] = (byte) ((77 * r + 150 * g + 29 * b) >>> 8);
        }
        return decodeGrayscale(luma, width, height);
    }

    public static String decodeGrayscale(byte[] luma, int width, int height) {
        if (luma == null || width < 21 || height < 21 || luma.length < width * height) {
            return null;
        }
        // Try adaptive local threshold first (great for camera lighting)
        boolean[] bits = binarizeAdaptive(luma, width, height);
        String res = decodeBinary(bits, width, height);
        if (res != null) return res;

        // Fallback to global Otsu threshold (great for clean PNGs / screenshots)
        bits = binarizeOtsu(luma, width, height);
        return decodeBinary(bits, width, height);
    }

    private static boolean[] binarizeAdaptive(byte[] luma, int w, int h) {
        int blockSize = 8;
        int bw = (w + blockSize - 1) / blockSize;
        int bh = (h + blockSize - 1) / blockSize;
        int[] blockAvg = new int[bw * bh];

        for (int by = 0; by < bh; by++) {
            int y0 = by * blockSize;
            int y1 = Math.min(h, y0 + blockSize);
            for (int bx = 0; bx < bw; bx++) {
                int x0 = bx * blockSize;
                int x1 = Math.min(w, x0 + blockSize);
                int sum = 0;
                int min = 255;
                int max = 0;
                int count = 0;
                for (int y = y0; y < y1; y++) {
                    int row = y * w;
                    for (int x = x0; x < x1; x++) {
                        int v = luma[row + x] & 0xFF;
                        sum += v;
                        if (v < min) min = v;
                        if (v > max) max = v;
                        count++;
                    }
                }
                int avg = count > 0 ? (sum / count) : 128;
                if (max - min <= 24) {
                    avg = min / 2;
                    if (by > 0 && bx > 0) {
                        int neighbor = (blockAvg[(by - 1) * bw + bx] + 2 * blockAvg[by * bw + (bx - 1)] + blockAvg[(by - 1) * bw + (bx - 1)]) / 4;
                        if (min < neighbor) {
                            avg = neighbor;
                        }
                    }
                }
                blockAvg[by * bw + bx] = avg;
            }
        }

        boolean[] out = new boolean[w * h];
        for (int by = 0; by < bh; by++) {
            int y0 = by * blockSize;
            int y1 = Math.min(h, y0 + blockSize);
            int cy = Math.max(2, Math.min(bh - 3, by));
            for (int bx = 0; bx < bw; bx++) {
                int x0 = bx * blockSize;
                int x1 = Math.min(w, x0 + blockSize);
                int cx = Math.max(2, Math.min(bw - 3, bx));
                int sum = 0;
                int cnt = 0;
                for (int dy = -2; dy <= 2; dy++) {
                    int ny = cy + dy;
                    if (ny < 0 || ny >= bh) continue;
                    int rOff = ny * bw;
                    for (int dx = -2; dx <= 2; dx++) {
                        int nx = cx + dx;
                        if (nx < 0 || nx >= bw) continue;
                        sum += blockAvg[rOff + nx];
                        cnt++;
                    }
                }
                int thresh = cnt > 0 ? (sum / cnt) : 128;
                for (int y = y0; y < y1; y++) {
                    int row = y * w;
                    for (int x = x0; x < x1; x++) {
                        out[row + x] = (luma[row + x] & 0xFF) <= thresh;
                    }
                }
            }
        }
        return out;
    }

    private static boolean[] binarizeOtsu(byte[] luma, int w, int h) {
        int[] hist = new int[256];
        int total = w * h;
        for (int i = 0; i < total; i++) {
            hist[luma[i] & 0xFF]++;
        }
        double sum = 0;
        for (int t = 0; t < 256; t++) sum += t * (double) hist[t];
        double sumB = 0;
        int wB = 0;
        double maxVar = -1;
        int threshold = 128;
        for (int t = 0; t < 256; t++) {
            wB += hist[t];
            if (wB == 0) continue;
            int wF = total - wB;
            if (wF == 0) break;
            sumB += t * (double) hist[t];
            double mB = sumB / wB;
            double mF = (sum - sumB) / wF;
            double diff = mB - mF;
            double var = (double) wB * (double) wF * diff * diff;
            if (var > maxVar) {
                maxVar = var;
                threshold = t;
            }
        }
        boolean[] out = new boolean[total];
        for (int i = 0; i < total; i++) {
            out[i] = (luma[i] & 0xFF) <= threshold;
        }
        return out;
    }

    private static final class FinderCenter {
        float x;
        float y;
        float moduleSize;
        int count;

        FinderCenter(float x, float y, float moduleSize) {
            this.x = x;
            this.y = y;
            this.moduleSize = moduleSize;
            this.count = 1;
        }

        boolean matches(float nx, float ny, float nMod) {
            if (Math.abs(ny - y) <= nMod * 1.5f && Math.abs(nx - x) <= nMod * 1.5f) {
                float diff = Math.abs(nMod - moduleSize);
                return diff <= 1.5f || diff <= moduleSize;
            }
            return false;
        }

        void combine(float nx, float ny, float nMod) {
            int newCount = count + 1;
            x = (count * x + nx) / newCount;
            y = (count * y + ny) / newCount;
            moduleSize = (count * moduleSize + nMod) / newCount;
            count = newCount;
        }
    }

    private static String decodeBinary(boolean[] bits, int w, int h) {
        List<FinderCenter> centers = findFinderPatterns(bits, w, h);
        if (centers.size() < 3) return null;

        // Sort by hit count descending and keep top candidates
        centers.sort((a, b) -> Integer.compare(b.count, a.count));
        int limit = Math.min(centers.size(), 6);

        // Try combinations of 3 finder centers
        for (int i = 0; i < limit; i++) {
            for (int j = i + 1; j < limit; j++) {
                for (int k = j + 1; k < limit; k++) {
                    String decoded = tryDecodeFromThreeFinders(bits, w, h, centers.get(i), centers.get(j), centers.get(k));
                    if (decoded != null) return decoded;
                }
            }
        }
        return null;
    }

    private static List<FinderCenter> findFinderPatterns(boolean[] bits, int w, int h) {
        List<FinderCenter> centers = new ArrayList<>();
        int rowStep = Math.max(1, h / 180);
        int[] state = new int[5];

        for (int y = 0; y < h; y += rowStep) {
            Arrays.fill(state, 0);
            int curState = 0;
            int rowOff = y * w;
            for (int x = 0; x < w; x++) {
                if (bits[rowOff + x]) {
                    if ((curState & 1) == 1) curState++;
                    state[curState]++;
                } else {
                    if ((curState & 1) == 0) {
                        if (curState == 4) {
                            if (checkRatio(state)) {
                                handlePossibleCenter(bits, w, h, state, y, x, centers);
                                Arrays.fill(state, 0);
                                curState = 0;
                            } else {
                                state[0] = state[2];
                                state[1] = state[3];
                                state[2] = state[4];
                                state[3] = 1;
                                state[4] = 0;
                                curState = 3;
                            }
                        } else {
                            curState++;
                            state[curState]++;
                        }
                    } else {
                        state[curState]++;
                    }
                }
            }
            if (curState == 4 && checkRatio(state)) {
                handlePossibleCenter(bits, w, h, state, y, w, centers);
            }
        }
        return centers;
    }

    private static boolean checkRatio(int[] s) {
        int total = s[0] + s[1] + s[2] + s[3] + s[4];
        if (total < 7) return false;
        float mod = total / 7.0f;
        float maxVar = mod * 0.65f;
        return Math.abs(mod - s[0]) < maxVar
                && Math.abs(mod - s[1]) < maxVar
                && Math.abs(3.0f * mod - s[2]) < 3.0f * maxVar
                && Math.abs(mod - s[3]) < maxVar
                && Math.abs(mod - s[4]) < maxVar;
    }

    private static void handlePossibleCenter(boolean[] bits, int w, int h, int[] state, int y, int xEnd, List<FinderCenter> centers) {
        int total = state[0] + state[1] + state[2] + state[3] + state[4];
        float centerX = xEnd - state[4] - state[3] - state[2] / 2.0f;
        int ix = Math.round(centerX);
        if (ix < 0 || ix >= w) return;

        float centerY = crossCheckVertical(bits, w, h, y, ix, state[2], total);
        if (Float.isNaN(centerY)) return;
        int iy = Math.round(centerY);
        if (iy < 0 || iy >= h) return;

        float refinedX = crossCheckHorizontal(bits, w, h, ix, iy, state[2], total);
        if (Float.isNaN(refinedX)) return;

        float mod = total / 7.0f;
        for (FinderCenter c : centers) {
            if (c.matches(refinedX, centerY, mod)) {
                c.combine(refinedX, centerY, mod);
                return;
            }
        }
        centers.add(new FinderCenter(refinedX, centerY, mod));
    }

    private static float crossCheckVertical(boolean[] bits, int w, int h, int startY, int centerX, int maxCount, int origTotal) {
        int[] s = new int[5];
        int i = startY;
        while (i >= 0 && bits[i * w + centerX]) { s[2]++; i--; }
        if (i < 0) return Float.NaN;
        while (i >= 0 && !bits[i * w + centerX] && s[1] <= maxCount) { s[1]++; i--; }
        if (i < 0 || s[1] > maxCount) return Float.NaN;
        while (i >= 0 && bits[i * w + centerX] && s[0] <= maxCount) { s[0]++; i--; }
        if (s[0] > maxCount) return Float.NaN;

        i = startY + 1;
        while (i < h && bits[i * w + centerX]) { s[2]++; i++; }
        if (i == h) return Float.NaN;
        while (i < h && !bits[i * w + centerX] && s[3] < maxCount) { s[3]++; i++; }
        if (i == h || s[3] >= maxCount) return Float.NaN;
        while (i < h && bits[i * w + centerX] && s[4] < maxCount) { s[4]++; i++; }
        if (s[4] >= maxCount) return Float.NaN;

        int total = s[0] + s[1] + s[2] + s[3] + s[4];
        if (5 * Math.abs(total - origTotal) >= 2 * origTotal) return Float.NaN;
        return checkRatio(s) ? (i - s[4] - s[3] - s[2] / 2.0f) : Float.NaN;
    }

    private static float crossCheckHorizontal(boolean[] bits, int w, int h, int startX, int centerY, int maxCount, int origTotal) {
        int[] s = new int[5];
        int row = centerY * w;
        int i = startX;
        while (i >= 0 && bits[row + i]) { s[2]++; i--; }
        if (i < 0) return Float.NaN;
        while (i >= 0 && !bits[row + i] && s[1] <= maxCount) { s[1]++; i--; }
        if (i < 0 || s[1] > maxCount) return Float.NaN;
        while (i >= 0 && bits[row + i] && s[0] <= maxCount) { s[0]++; i--; }
        if (s[0] > maxCount) return Float.NaN;

        i = startX + 1;
        while (i < w && bits[row + i]) { s[2]++; i++; }
        if (i == w) return Float.NaN;
        while (i < w && !bits[row + i] && s[3] < maxCount) { s[3]++; i++; }
        if (i == w || s[3] >= maxCount) return Float.NaN;
        while (i < w && bits[row + i] && s[4] < maxCount) { s[4]++; i++; }
        if (s[4] >= maxCount) return Float.NaN;

        int total = s[0] + s[1] + s[2] + s[3] + s[4];
        if (5 * Math.abs(total - origTotal) >= 2 * origTotal) return Float.NaN;
        return checkRatio(s) ? (i - s[4] - s[3] - s[2] / 2.0f) : Float.NaN;
    }

    private static String tryDecodeFromThreeFinders(boolean[] bits, int w, int h, FinderCenter a, FinderCenter b, FinderCenter c) {
        float dAB = dist(a, b);
        float dBC = dist(b, c);
        float dAC = dist(a, c);
        FinderCenter topLeft;
        FinderCenter p1;
        FinderCenter p2;
        if (dBC >= dAB && dBC >= dAC) {
            topLeft = a; p1 = b; p2 = c;
        } else if (dAC >= dAB && dAC >= dBC) {
            topLeft = b; p1 = a; p2 = c;
        } else {
            topLeft = c; p1 = a; p2 = b;
        }

        // Cross product (p1 - topLeft) x (p2 - topLeft): positive means p1 is topRight, p2 is bottomLeft in screen coords (y down)
        float cross = (p1.x - topLeft.x) * (p2.y - topLeft.y) - (p1.y - topLeft.y) * (p2.x - topLeft.x);
        FinderCenter topRight;
        FinderCenter bottomLeft;
        if (cross > 0) {
            topRight = p1;
            bottomLeft = p2;
        } else {
            topRight = p2;
            bottomLeft = p1;
        }

        float modSize = (topLeft.moduleSize + topRight.moduleSize + bottomLeft.moduleSize) / 3.0f;
        if (modSize < 1.0f) return null;

        float dTop = dist(topLeft, topRight);
        float dLeft = dist(topLeft, bottomLeft);
        if (Math.min(dTop, dLeft) <= 0 || Math.max(dTop, dLeft) / Math.min(dTop, dLeft) > 1.35f) {
            return null;
        }

        int estDim = Math.round(((dTop + dLeft) / (2.0f * modSize)) + 7.0f);
        int rem = estDim & 3;
        if (rem == 0) estDim++;
        else if (rem == 2) estDim--;
        else if (rem == 3) estDim -= 2;

        // Try estimated dimension and +/- 4 neighbor versions
        int[] candidateDims = {estDim, estDim - 4, estDim + 4};
        for (int dim : candidateDims) {
            int version = (dim - 17) / 4;
            if (version < 1 || version > MAX_VERSION) continue;

            float estBRX = topRight.x - topLeft.x + bottomLeft.x;
            float estBRY = topRight.y - topLeft.y + bottomLeft.y;
            float dstBR = dim - 3.5f;

            // Refine bottom-right alignment pattern when version >= 2
            if (version >= 2) {
                float alignTarget = dim - 6.5f;
                float ratio = (alignTarget - 3.5f) / (dim - 7.0f);
                float estAlignX = topLeft.x + (topRight.x - topLeft.x) * ratio + (bottomLeft.x - topLeft.x) * ratio;
                float estAlignY = topLeft.y + (topRight.y - topLeft.y) * ratio + (bottomLeft.y - topLeft.y) * ratio;
                float[] foundAlign = findAlignmentPattern(bits, w, h, estAlignX, estAlignY, modSize);
                if (foundAlign != null) {
                    boolean[][] matrix = sampleGrid(bits, w, h, dim,
                            3.5f, 3.5f, dim - 3.5f, 3.5f, alignTarget, alignTarget, 3.5f, dim - 3.5f,
                            topLeft.x, topLeft.y, topRight.x, topRight.y, foundAlign[0], foundAlign[1], bottomLeft.x, bottomLeft.y);
                    String res = decodeBitMatrix(matrix, version);
                    if (res != null) return res;
                }
            }

            // Fallback affine/parallelogram sampling using 3 finders
            boolean[][] matrix = sampleGrid(bits, w, h, dim,
                    3.5f, 3.5f, dim - 3.5f, 3.5f, dstBR, dstBR, 3.5f, dim - 3.5f,
                    topLeft.x, topLeft.y, topRight.x, topRight.y, estBRX, estBRY, bottomLeft.x, bottomLeft.y);
            String res = decodeBitMatrix(matrix, version);
            if (res != null) return res;
        }
        return null;
    }

    private static float[] findAlignmentPattern(boolean[] bits, int w, int h, float estX, float estY, float mod) {
        int radius = Math.max(6, Math.round(mod * 5.0f));
        int minX = Math.max(0, Math.round(estX) - radius);
        int maxX = Math.min(w - 1, Math.round(estX) + radius);
        int minY = Math.max(0, Math.round(estY) - radius);
        int maxY = Math.min(h - 1, Math.round(estY) + radius);
        int[] s = new int[3];
        for (int y = minY; y <= maxY; y++) {
            Arrays.fill(s, 0);
            int cur = 0;
            int row = y * w;
            for (int x = minX; x <= maxX; x++) {
                if (bits[row + x]) {
                    if (cur == 1) cur = 2;
                    s[cur]++;
                } else {
                    if (cur == 0) {
                        if (s[0] > 0) cur = 1;
                    } else if (cur == 2) {
                        if (checkAlignRatio(s, mod)) {
                            float cx = x - s[2] - s[1] / 2.0f;
                            float cy = crossCheckAlignVertical(bits, w, h, y, Math.round(cx), mod);
                            if (!Float.isNaN(cy)) {
                                return new float[]{cx, cy};
                            }
                        }
                        s[0] = s[2];
                        s[1] = 1;
                        s[2] = 0;
                        cur = 1;
                        continue;
                    }
                    if (cur == 1) s[1]++;
                }
            }
        }
        return null;
    }

    private static boolean checkAlignRatio(int[] s, float mod) {
        float maxVar = mod * 0.7f;
        return s[0] > 0 && s[1] > 0 && s[2] > 0
                && Math.abs(mod - s[0]) < maxVar
                && Math.abs(mod - s[1]) < maxVar
                && Math.abs(mod - s[2]) < maxVar;
    }

    private static float crossCheckAlignVertical(boolean[] bits, int w, int h, int startY, int cx, float mod) {
        if (cx < 0 || cx >= w) return Float.NaN;
        int maxRun = Math.max(2, Math.round(mod * 2.5f));
        int[] s = new int[3];
        int i = startY;
        while (i >= 0 && bits[i * w + cx] && s[1] <= maxRun) { s[1]++; i--; }
        if (i < 0 || s[1] > maxRun) return Float.NaN;
        while (i >= 0 && !bits[i * w + cx] && s[0] <= maxRun) { s[0]++; i--; }
        if (s[0] > maxRun) return Float.NaN;
        i = startY + 1;
        while (i < h && bits[i * w + cx] && s[1] <= maxRun) { s[1]++; i++; }
        if (i >= h || s[1] > maxRun) return Float.NaN;
        while (i < h && !bits[i * w + cx] && s[2] <= maxRun) { s[2]++; i++; }
        if (s[2] > maxRun) return Float.NaN;
        return checkAlignRatio(s, mod) ? (i - s[2] - s[1] / 2.0f) : Float.NaN;
    }

    private static boolean[][] sampleGrid(
            boolean[] bits, int w, int h, int dim,
            float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3,
            float u0, float v0, float u1, float v1, float u2, float v2, float u3, float v3
    ) {
        double[] t = computePerspectiveTransform(x0, y0, x1, y1, x2, y2, x3, y3, u0, v0, u1, v1, u2, v2, u3, v3);
        boolean[][] grid = new boolean[dim][dim];
        for (int y = 0; y < dim; y++) {
            double gy = y + 0.5;
            for (int x = 0; x < dim; x++) {
                double gx = x + 0.5;
                double denom = t[2] * gx + t[5] * gy + t[8];
                if (Math.abs(denom) < 1e-9) continue;
                int ix = (int) Math.floor((t[0] * gx + t[3] * gy + t[6]) / denom);
                int iy = (int) Math.floor((t[1] * gx + t[4] * gy + t[7]) / denom);
                if (ix >= 0 && ix < w && iy >= 0 && iy < h) {
                    grid[y][x] = bits[iy * w + ix];
                }
            }
        }
        return grid;
    }

    private static double[] squareToQuad(double x0, double y0, double x1, double y1, double x2, double y2, double x3, double y3) {
        double dx3 = x0 - x1 + x2 - x3;
        double dy3 = y0 - y1 + y2 - y3;
        if (Math.abs(dx3) < 1e-9 && Math.abs(dy3) < 1e-9) {
            return new double[]{
                    x1 - x0, y1 - y0, 0,
                    x2 - x1, y2 - y1, 0,
                    x0, y0, 1
            };
        }
        double dx1 = x1 - x2;
        double dx2 = x3 - x2;
        double dy1 = y1 - y2;
        double dy2 = y3 - y2;
        double denom = dx1 * dy2 - dx2 * dy1;
        double a13 = (dx3 * dy2 - dx2 * dy3) / denom;
        double a23 = (dx1 * dy3 - dx3 * dy1) / denom;
        return new double[]{
                x1 - x0 + a13 * x1, y1 - y0 + a13 * y1, a13,
                x3 - x0 + a23 * x3, y3 - y0 + a23 * y3, a23,
                x0, y0, 1
        };
    }

    private static double[] adjoint(double[] m) {
        return new double[]{
                m[4] * m[8] - m[5] * m[7], m[2] * m[7] - m[1] * m[8], m[1] * m[5] - m[2] * m[4],
                m[5] * m[6] - m[3] * m[8], m[0] * m[8] - m[2] * m[6], m[2] * m[3] - m[0] * m[5],
                m[3] * m[7] - m[4] * m[6], m[1] * m[6] - m[0] * m[7], m[0] * m[4] - m[1] * m[3]
        };
    }

    private static double[] mul3x3(double[] a, double[] b) {
        // Column-major 3x3: col0=(0,1,2), col1=(3,4,5), col2=(6,7,8)
        double[] c = new double[9];
        for (int col = 0; col < 3; col++) {
            for (int row = 0; row < 3; row++) {
                c[col * 3 + row] = a[0 * 3 + row] * b[col * 3 + 0]
                        + a[1 * 3 + row] * b[col * 3 + 1]
                        + a[2 * 3 + row] * b[col * 3 + 2];
            }
        }
        return c;
    }

    private static double[] computePerspectiveTransform(
            double x0, double y0, double x1, double y1, double x2, double y2, double x3, double y3,
            double u0, double v0, double u1, double v1, double u2, double v2, double u3, double v3
    ) {
        double[] qToS = adjoint(squareToQuad(x0, y0, x1, y1, x2, y2, x3, y3));
        double[] sToQ = squareToQuad(u0, v0, u1, v1, u2, v2, u3, v3);
        return mul3x3(sToQ, qToS);
    }

    private static String decodeBitMatrix(boolean[][] grid, int version) {
        int dim = grid.length;
        int formatData = readFormatInfo(grid, dim);
        if (formatData < 0) return null;

        int ecLevelBits = (formatData >>> 3) & 3;
        int maskPattern = formatData & 7;

        boolean[][] funcMask = buildFunctionMask(version, dim);
        int[] spec = EC_SPECS[version][ecLevelBits];
        int totalCodewords = spec[0];
        int ecPerBlock = spec[1];
        int g1Blocks = spec[2];
        int g1Data = spec[3];
        int g2Blocks = spec[4];
        int g2Data = spec[5];

        byte[] rawCodewords = readCodewords(grid, funcMask, dim, maskPattern, totalCodewords);
        if (rawCodewords == null) return null;

        // De-interleave blocks
        int totalBlocks = g1Blocks + g2Blocks;
        int[][] blocks = new int[totalBlocks][];
        int[] dataLens = new int[totalBlocks];
        for (int i = 0; i < g1Blocks; i++) {
            dataLens[i] = g1Data;
            blocks[i] = new int[g1Data + ecPerBlock];
        }
        for (int i = 0; i < g2Blocks; i++) {
            dataLens[g1Blocks + i] = g2Data;
            blocks[g1Blocks + i] = new int[g2Data + ecPerBlock];
        }

        int maxDataLen = Math.max(g1Data, g2Data);
        int offset = 0;
        for (int i = 0; i < maxDataLen; i++) {
            for (int b = 0; b < totalBlocks; b++) {
                if (i < dataLens[b]) {
                    blocks[b][i] = rawCodewords[offset++] & 0xFF;
                }
            }
        }
        for (int i = 0; i < ecPerBlock; i++) {
            for (int b = 0; b < totalBlocks; b++) {
                blocks[b][dataLens[b] + i] = rawCodewords[offset++] & 0xFF;
            }
        }

        // Reed-Solomon error correction per block
        int totalDataBytes = g1Blocks * g1Data + g2Blocks * g2Data;
        byte[] dataBytes = new byte[totalDataBytes];
        int outPos = 0;
        for (int b = 0; b < totalBlocks; b++) {
            if (!rsCorrect(blocks[b], ecPerBlock)) {
                return null;
            }
            for (int i = 0; i < dataLens[b]; i++) {
                dataBytes[outPos++] = (byte) blocks[b][i];
            }
        }

        return decodePayloadBytes(dataBytes, version);
    }

    private static int readFormatInfo(boolean[][] grid, int dim) {
        // Primary copy around top-left finder: MSB (bit 14) at (row=8, col=0) -> LSB (bit 0) at (row=0, col=8)
        int f1 = 0;
        for (int c = 0; c <= 5; c++) f1 = (f1 << 1) | (grid[8][c] ? 1 : 0);
        f1 = (f1 << 1) | (grid[8][7] ? 1 : 0);
        f1 = (f1 << 1) | (grid[8][8] ? 1 : 0);
        f1 = (f1 << 1) | (grid[7][8] ? 1 : 0);
        for (int r = 5; r >= 0; r--) f1 = (f1 << 1) | (grid[r][8] ? 1 : 0);

        // Secondary copy: MSB (bit 14) at (row=dim-1, col=8) up to (dim-7, 8), then (8, dim-8) right to (8, dim-1)
        int f2 = 0;
        for (int r = dim - 1; r >= dim - 7; r--) f2 = (f2 << 1) | (grid[r][8] ? 1 : 0);
        for (int c = dim - 8; c < dim; c++) f2 = (f2 << 1) | (grid[8][c] ? 1 : 0);

        int bestData = -1;
        int bestDist = 4;
        for (int data = 0; data < 32; data++) {
            int target = FORMAT_DECODE_LOOKUP[data];
            int d1 = Integer.bitCount(f1 ^ target);
            if (d1 < bestDist) {
                bestDist = d1;
                bestData = data;
            }
            int d2 = Integer.bitCount(f2 ^ target);
            if (d2 < bestDist) {
                bestDist = d2;
                bestData = data;
            }
        }
        return bestData;
    }

    private static boolean[][] buildFunctionMask(int version, int dim) {
        boolean[][] m = new boolean[dim][dim];
        // Top-left, top-right, bottom-left finder + separators + format info
        fillRect(m, 0, 0, 9, 9);
        fillRect(m, dim - 8, 0, 8, 9);
        fillRect(m, 0, dim - 8, 9, 8);
        // Timing patterns
        for (int i = 0; i < dim; i++) {
            m[6][i] = true;
            m[i][6] = true;
        }
        // Alignment patterns (V2+)
        int[] centers = ALIGNMENT_CENTERS[version];
        for (int cy : centers) {
            for (int cx : centers) {
                if ((cx == 6 && cy == 6) || (cx == 6 && cy == dim - 7) || (cx == dim - 7 && cy == 6)) {
                    continue;
                }
                fillRect(m, cx - 2, cy - 2, 5, 5);
            }
        }
        // Version info blocks (V7+)
        if (version >= 7) {
            fillRect(m, dim - 11, 0, 3, 6);
            fillRect(m, 0, dim - 11, 6, 3);
        }
        return m;
    }

    private static void fillRect(boolean[][] m, int x0, int y0, int w, int h) {
        for (int y = y0; y < y0 + h; y++) {
            for (int x = x0; x < x0 + w; x++) {
                m[y][x] = true;
            }
        }
    }

    private static boolean isMasked(int mask, int row, int col) {
        switch (mask) {
            case 0: return ((row + col) & 1) == 0;
            case 1: return (row & 1) == 0;
            case 2: return (col % 3) == 0;
            case 3: return ((row + col) % 3) == 0;
            case 4: return (((row / 2) + (col / 3)) & 1) == 0;
            case 5: return ((row * col) & 1) + ((row * col) % 3) == 0;
            case 6: return ((((row * col) & 1) + ((row * col) % 3)) & 1) == 0;
            case 7: return ((((row + col) & 1) + ((row * col) % 3)) & 1) == 0;
            default: return false;
        }
    }

    private static byte[] readCodewords(boolean[][] grid, boolean[][] funcMask, int dim, int mask, int totalCodewords) {
        byte[] out = new byte[totalCodewords];
        int byteIdx = 0;
        int curByte = 0;
        int bitsRead = 0;
        boolean upward = true;

        for (int col = dim - 1; col > 0; col -= 2) {
            if (col == 6) col--;
            for (int count = 0; count < dim; count++) {
                int row = upward ? (dim - 1 - count) : count;
                for (int cOff = 0; cOff < 2; cOff++) {
                    int c = col - cOff;
                    if (!funcMask[row][c]) {
                        boolean bit = grid[row][c] ^ isMasked(mask, row, c);
                        curByte = (curByte << 1) | (bit ? 1 : 0);
                        bitsRead++;
                        if (bitsRead == 8) {
                            if (byteIdx < totalCodewords) {
                                out[byteIdx++] = (byte) curByte;
                            }
                            curByte = 0;
                            bitsRead = 0;
                        }
                    }
                }
            }
            upward = !upward;
        }
        return byteIdx == totalCodewords ? out : null;
    }

    // ==================== GF(256) Reed-Solomon Decoder ====================

    private static int gfMul(int a, int b) {
        if (a == 0 || b == 0) return 0;
        return GF_EXP[GF_LOG[a] + GF_LOG[b]];
    }

    private static int gfInv(int a) {
        if (a == 0) throw new ArithmeticException("gfInv(0)");
        return GF_EXP[255 - GF_LOG[a]];
    }

    private static int polyEval(int[] poly, int x) {
        int res = 0;
        for (int c : poly) {
            res = gfMul(res, x) ^ c;
        }
        return res;
    }

    private static boolean rsCorrect(int[] received, int ecLen) {
        int n = received.length;
        int[] synd = new int[ecLen];
        boolean hasError = false;
        for (int i = 0; i < ecLen; i++) {
            int eval = polyEval(received, GF_EXP[i]);
            synd[i] = eval;
            if (eval != 0) hasError = true;
        }
        if (!hasError) return true;

        // Berlekamp-Massey for error locator polynomial sigma (lowest-degree first)
        int[] sigma = new int[ecLen + 1];
        int[] prevSigma = new int[ecLen + 1];
        sigma[0] = 1;
        prevSigma[0] = 1;
        int L = 0;
        int m = 1;
        int b = 1;

        for (int r = 0; r < ecLen; r++) {
            int d = synd[r];
            for (int i = 1; i <= L; i++) {
                d ^= gfMul(sigma[i], synd[r - i]);
            }
            if (d == 0) {
                m++;
            } else {
                int[] temp = sigma.clone();
                int coef = gfMul(d, gfInv(b));
                for (int i = 0; i + m <= ecLen; i++) {
                    sigma[i + m] ^= gfMul(coef, prevSigma[i]);
                }
                if (2 * L <= r) {
                    L = r + 1 - L;
                    prevSigma = temp;
                    b = d;
                    m = 1;
                } else {
                    m++;
                }
            }
        }

        if (L == 0 || L * 2 > ecLen) return false;

        // Error evaluator polynomial omega(x) = (S(x) * sigma(x)) mod x^ecLen
        int[] omega = new int[L];
        for (int i = 0; i < L; i++) {
            int val = 0;
            for (int j = 0; j <= i; j++) {
                val ^= gfMul(sigma[j], synd[i - j]);
            }
            omega[i] = val;
        }

        // Chien search for roots X_k^-1 of sigma(x)
        int[] errPos = new int[L];
        int[] errLocInv = new int[L];
        int found = 0;
        for (int i = 0; i < n; i++) {
            int xInv = GF_EXP[(255 - i) % 255]; // candidate root for exponent i from right
            int eval = 0;
            int xPow = 1;
            for (int j = 0; j <= L; j++) {
                eval ^= gfMul(sigma[j], xPow);
                xPow = gfMul(xPow, xInv);
            }
            if (eval == 0) {
                if (found >= L) return false;
                errPos[found] = n - 1 - i;
                errLocInv[found] = xInv;
                found++;
            }
        }
        if (found != L) return false;

        // Forney algorithm for error magnitudes
        for (int k = 0; k < L; k++) {
            int xiInv = errLocInv[k];
            int num = 0;
            int xPow = 1;
            for (int j = 0; j < L; j++) {
                num ^= gfMul(omega[j], xPow);
                xPow = gfMul(xPow, xiInv);
            }
            int den = 0;
            int xPowOdd = 1;
            for (int j = 1; j <= L; j += 2) {
                den ^= gfMul(sigma[j], xPowOdd);
                xPowOdd = gfMul(xPowOdd, gfMul(xiInv, xiInv));
            }
            if (den == 0) return false;
            int xi = gfInv(xiInv);
            int mag = gfMul(gfMul(num, xi), gfInv(den));
            received[errPos[k]] ^= mag;
        }

        // Verify all syndromes are now zero
        for (int i = 0; i < ecLen; i++) {
            if (polyEval(received, GF_EXP[i]) != 0) return false;
        }
        return true;
    }

    // ==================== QR Payload Bitstream Decoder ====================

    private static final class BitReader {
        private final byte[] data;
        private int bitPos = 0;

        BitReader(byte[] data) {
            this.data = data;
        }

        int available() {
            return data.length * 8 - bitPos;
        }

        int readBits(int count) {
            if (count <= 0 || count > available()) return -1;
            int out = 0;
            for (int i = 0; i < count; i++) {
                int bIdx = bitPos >>> 3;
                int shift = 7 - (bitPos & 7);
                out = (out << 1) | ((data[bIdx] >>> shift) & 1);
                bitPos++;
            }
            return out;
        }
    }

    private static String decodePayloadBytes(byte[] data, int version) {
        BitReader br = new BitReader(data);
        StringBuilder sb = new StringBuilder();
        while (br.available() >= 4) {
            int mode = br.readBits(4);
            if (mode == 0) {
                break; // Terminator
            } else if (mode == 7) {
                // ECI mode: read assignment number and continue
                int first = br.readBits(8);
                if (first < 0) return null;
                if ((first & 0x80) != 0) {
                    if ((first & 0x40) == 0) {
                        if (br.readBits(8) < 0) return null;
                    } else {
                        if (br.readBits(16) < 0) return null;
                    }
                }
            } else if (mode == 4) {
                // Byte mode
                int countBits = version <= 9 ? 8 : 16;
                int count = br.readBits(countBits);
                if (count < 0 || br.available() < count * 8) return null;
                byte[] bytes = new byte[count];
                for (int i = 0; i < count; i++) {
                    bytes[i] = (byte) br.readBits(8);
                }
                sb.append(new String(bytes, StandardCharsets.UTF_8));
            } else if (mode == 2) {
                // Alphanumeric mode
                int countBits = version <= 9 ? 9 : 11;
                int count = br.readBits(countBits);
                if (count < 0) return null;
                while (count >= 2) {
                    int v = br.readBits(11);
                    if (v < 0 || v >= 45 * 45) return null;
                    sb.append(ALPHANUMERIC_CHARS.charAt(v / 45));
                    sb.append(ALPHANUMERIC_CHARS.charAt(v % 45));
                    count -= 2;
                }
                if (count == 1) {
                    int v = br.readBits(6);
                    if (v < 0 || v >= 45) return null;
                    sb.append(ALPHANUMERIC_CHARS.charAt(v));
                }
            } else if (mode == 1) {
                // Numeric mode
                int countBits = version <= 9 ? 10 : 12;
                int count = br.readBits(countBits);
                if (count < 0) return null;
                while (count >= 3) {
                    int v = br.readBits(10);
                    if (v < 0 || v >= 1000) return null;
                    sb.append((char) ('0' + (v / 100)));
                    sb.append((char) ('0' + ((v / 10) % 10)));
                    sb.append((char) ('0' + (v % 10)));
                    count -= 3;
                }
                if (count == 2) {
                    int v = br.readBits(7);
                    if (v < 0 || v >= 100) return null;
                    sb.append((char) ('0' + (v / 10)));
                    sb.append((char) ('0' + (v % 10)));
                } else if (count == 1) {
                    int v = br.readBits(4);
                    if (v < 0 || v >= 10) return null;
                    sb.append((char) ('0' + v));
                }
            } else {
                return null;
            }
        }
        return sb.length() > 0 ? sb.toString() : null;
    }

    private static float dist(FinderCenter a, FinderCenter b) {
        float dx = a.x - b.x;
        float dy = a.y - b.y;
        return (float) Math.hypot(dx, dy);
    }
}
