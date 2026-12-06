package cn.aibbm.jianqiao;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.LuminanceSource;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.ReaderException;
import com.google.zxing.Result;
import com.google.zxing.common.GlobalHistogramBinarizer;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * Production QR code decoder powered by ZXing Core (pure Java, zero native .so / GMS).
 *
 * Multi-stage pipeline engineered for fast, reliable scanning of computer monitors & album photos:
 *  1. Center viewfinder crop + HybridBinarizer (fast path, glare/uneven lighting tolerant)
 *  2. Full frame + HybridBinarizer
 *  3. 2x box-filter downsampling + HybridBinarizer & GlobalHistogramBinarizer (anti-moire for LCD/OLED screens)
 *  4. Full frame + GlobalHistogramBinarizer
 *  5. 90-degree clockwise rotation fallback (downsampled / full)
 */
public final class QrDecoder {
    private static final Map<DecodeHintType, Object> HINTS;

    static {
        Map<DecodeHintType, Object> hints = new EnumMap<>(DecodeHintType.class);
        hints.put(DecodeHintType.POSSIBLE_FORMATS, Collections.singletonList(BarcodeFormat.QR_CODE));
        hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        hints.put(DecodeHintType.CHARACTER_SET, "UTF-8");
        hints.put(DecodeHintType.ALSO_INVERTED, Boolean.TRUE);
        HINTS = Collections.unmodifiableMap(hints);
    }

    private QrDecoder() {}

    public static String decodeGrayscale(byte[] yData, int width, int height) {
        if (yData == null || width < 21 || height < 21 || yData.length < width * height) {
            return null;
        }
        QRCodeReader reader = new QRCodeReader();

        // Stage 1: Fast center crop + HybridBinarizer
        QrCameraLayoutHelper.CropRect crop = QrCameraLayoutHelper.computeCenterScanCrop(width, height, 0.78f);
        if (crop.getWidth() >= 21 && crop.getHeight() >= 21
                && (crop.getWidth() < width || crop.getHeight() < height)) {
            PlanarYUVLuminanceSource centerSrc = new PlanarYUVLuminanceSource(
                    yData, width, height,
                    crop.getLeft(), crop.getTop(), crop.getWidth(), crop.getHeight(),
                    false
            );
            String res = tryDecodeHybridOnly(reader, centerSrc);
            if (res != null) return res;
        }

        // Stage 2: Full frame + HybridBinarizer
        PlanarYUVLuminanceSource fullSrc = new PlanarYUVLuminanceSource(
                yData, width, height, 0, 0, width, height, false
        );
        String fullHybrid = tryDecodeHybridOnly(reader, fullSrc);
        if (fullHybrid != null) return fullHybrid;

        // Stage 3: 2x box-averaged downsampling (eliminates LCD/OLED monitor moire & pixel grid)
        byte[] halfY = null;
        int hw = width / 2;
        int hh = height / 2;
        if (hw >= 42 && hh >= 42) {
            halfY = downsample2xBox(yData, width, height);
            PlanarYUVLuminanceSource halfSrc = new PlanarYUVLuminanceSource(
                    halfY, hw, hh, 0, 0, hw, hh, false
            );
            String halfRes = tryDecodeBothBinarizers(reader, halfSrc);
            if (halfRes != null) return halfRes;

            // Optional 4x downsample for very high-res photos (e.g. 1600px+ screen photos)
            int qw = hw / 2;
            int qh = hh / 2;
            if (qw >= 84 && qh >= 84 && Math.max(width, height) >= 1200) {
                byte[] quarterY = downsample2xBox(halfY, hw, hh);
                PlanarYUVLuminanceSource quarterSrc = new PlanarYUVLuminanceSource(
                        quarterY, qw, qh, 0, 0, qw, qh, false
                );
                String quarterRes = tryDecodeBothBinarizers(reader, quarterSrc);
                if (quarterRes != null) return quarterRes;
            }
        }

        // Stage 4: Full frame + GlobalHistogramBinarizer
        String fullGlobal = tryDecodeGlobalOnly(reader, fullSrc);
        if (fullGlobal != null) return fullGlobal;

        // Stage 5: 90-degree clockwise rotation fallback (prefer 2x downsampled for speed, else full)
        byte[] rotInput = halfY != null ? halfY : yData;
        int rotInW = halfY != null ? hw : width;
        int rotInH = halfY != null ? hh : height;
        byte[] rotated = rotate90Clockwise(rotInput, rotInW, rotInH);
        PlanarYUVLuminanceSource rotSrc = new PlanarYUVLuminanceSource(
                rotated, rotInH, rotInW, 0, 0, rotInH, rotInW, false
        );
        String rotRes = tryDecodeBothBinarizers(reader, rotSrc);
        if (rotRes != null) return rotRes;

        if (halfY != null && width * height <= 1280 * 960) {
            byte[] fullRot = rotate90Clockwise(yData, width, height);
            PlanarYUVLuminanceSource fullRotSrc = new PlanarYUVLuminanceSource(
                    fullRot, height, width, 0, 0, height, width, false
            );
            String fullRotRes = tryDecodeBothBinarizers(reader, fullRotSrc);
            if (fullRotRes != null) return fullRotRes;
        }

        // Stage 6: Inverted luminance fallback (for dark-mode / light-on-dark QR codes)
        LuminanceSource invSrc = (halfY != null
                ? new PlanarYUVLuminanceSource(halfY, hw, hh, 0, 0, hw, hh, false)
                : fullSrc).invert();
        String invRes = tryDecodeBothBinarizers(reader, invSrc);
        if (invRes != null) return invRes;

        if (halfY != null) {
            return tryDecodeHybridOnly(reader, fullSrc.invert());
        }
        return null;
    }

    public static String decodeArgb(int[] argb, int width, int height) {
        if (argb == null || width < 21 || height < 21 || argb.length < width * height) {
            return null;
        }
        QRCodeReader reader = new QRCodeReader();
        RGBLuminanceSource rgbSrc = new RGBLuminanceSource(width, height, argb);
        String direct = tryDecodeBothBinarizers(reader, rgbSrc);
        if (direct != null) {
            return direct;
        }

        // Convert ARGB to luminance and run full center-crop / anti-moire / rotation pipeline
        byte[] gray = argbToGrayscale(argb, width, height);
        return decodeGrayscale(gray, width, height);
    }

    private static String tryDecodeBothBinarizers(QRCodeReader reader, LuminanceSource source) {
        String hybrid = tryDecodeHybridOnly(reader, source);
        if (hybrid != null) return hybrid;
        return tryDecodeGlobalOnly(reader, source);
    }

    private static String tryDecodeHybridOnly(QRCodeReader reader, LuminanceSource source) {
        try {
            Result result = reader.decode(new BinaryBitmap(new HybridBinarizer(source)), HINTS);
            return extractCleanText(result);
        } catch (ReaderException ignored) {
            return null;
        } finally {
            reader.reset();
        }
    }

    private static String tryDecodeGlobalOnly(QRCodeReader reader, LuminanceSource source) {
        try {
            Result result = reader.decode(new BinaryBitmap(new GlobalHistogramBinarizer(source)), HINTS);
            return extractCleanText(result);
        } catch (ReaderException ignored) {
            return null;
        } finally {
            reader.reset();
        }
    }

    private static String extractCleanText(Result result) {
        if (result == null) return null;
        String text = result.getText();
        if (text == null) return null;
        String trimmed = text.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static byte[] downsample2xBox(byte[] src, int w, int h) {
        int dw = w / 2;
        int dh = h / 2;
        byte[] dst = new byte[dw * dh];
        for (int y = 0; y < dh; y++) {
            int row0 = (y * 2) * w;
            int row1 = row0 + w;
            int dstRow = y * dw;
            for (int x = 0; x < dw; x++) {
                int sx = x * 2;
                int sum = (src[row0 + sx] & 0xFF)
                        + (src[row0 + sx + 1] & 0xFF)
                        + (src[row1 + sx] & 0xFF)
                        + (src[row1 + sx + 1] & 0xFF);
                dst[dstRow + x] = (byte) ((sum + 2) >>> 2);
            }
        }
        return dst;
    }

    private static byte[] rotate90Clockwise(byte[] src, int w, int h) {
        byte[] dst = new byte[w * h];
        for (int y = 0; y < h; y++) {
            int srcRow = y * w;
            int dstCol = h - 1 - y;
            for (int x = 0; x < w; x++) {
                dst[x * h + dstCol] = src[srcRow + x];
            }
        }
        return dst;
    }

    private static byte[] argbToGrayscale(int[] argb, int width, int height) {
        int len = width * height;
        byte[] gray = new byte[len];
        for (int i = 0; i < len; i++) {
            int px = argb[i];
            int r = (px >>> 16) & 0xFF;
            int g = (px >>> 8) & 0xFF;
            int b = px & 0xFF;
            gray[i] = (byte) ((77 * r + 150 * g + 29 * b) >>> 8);
        }
        return gray;
    }
}
