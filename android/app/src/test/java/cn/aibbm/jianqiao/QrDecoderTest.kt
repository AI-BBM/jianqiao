package cn.aibbm.jianqiao

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

class QrDecoderTest {

    private val samplePayload = "jianqiao://qr-login?id=qr_20261206_desktop_a1b2c3d4e5f67890"

    private fun renderQrGrayscale(
        payload: String,
        frameW: Int,
        frameH: Int,
        qrSize: Int,
        offsetX: Int = (frameW - qrSize) / 2,
        offsetY: Int = (frameH - qrSize) / 2,
        inverted: Boolean = false
    ): ByteArray {
        val hints = mapOf(
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 2
        )
        val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, qrSize, qrSize, hints)
        val bg = if (inverted) 24 else 238
        val fg = if (inverted) 238 else 20
        val out = ByteArray(frameW * frameH) { bg.toByte() }
        for (y in 0 until qrSize) {
            val dy = offsetY + y
            if (dy !in 0 until frameH) continue
            for (x in 0 until qrSize) {
                val dx = offsetX + x
                if (dx !in 0 until frameW) continue
                out[dy * frameW + dx] = (if (matrix.get(x, y)) fg else bg).toByte()
            }
        }
        return out
    }

    private fun grayscaleToArgb(gray: ByteArray): IntArray {
        return IntArray(gray.size) { i ->
            val v = gray[i].toInt() and 0xFF
            (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
    }

    private fun rotate90Cw(src: ByteArray, w: Int, h: Int): ByteArray {
        val dst = ByteArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                dst[x * h + (h - 1 - y)] = src[y * w + x]
            }
        }
        return dst
    }

    @Test
    fun decodeGrayscale_and_decodeArgb_decodeHighDensityLoginQrCleanly() {
        val frameW = 1280
        val frameH = 720
        val gray = renderQrGrayscale(samplePayload, frameW, frameH, 360)

        val fromGray = QrDecoder.decodeGrayscale(gray, frameW, frameH)
        assertEquals(samplePayload, fromGray)
        assertEquals("qr_20261206_desktop_a1b2c3d4e5f67890", QrLoginContract.parseQrLoginId(fromGray))

        val fromArgb = QrDecoder.decodeArgb(grayscaleToArgb(gray), frameW, frameH)
        assertEquals(samplePayload, fromArgb)
        assertEquals("qr_20261206_desktop_a1b2c3d4e5f67890", QrLoginContract.parseQrLoginId(fromArgb))
    }

    @Test
    fun decodeGrayscale_handlesMonitorMoireUnevenLightingAndSlightTilt() {
        val frameW = 1280
        val frameH = 720
        val clean = renderQrGrayscale(samplePayload, frameW, frameH, 420)
        val degraded = ByteArray(frameW * frameH)

        // Apply slight rotation (~4 deg), uneven brightness gradient, and high-frequency LCD moire grid
        val angleRad = Math.toRadians(4.0)
        val cosA = cos(angleRad)
        val sinA = sin(angleRad)
        val cx = frameW / 2.0
        val cy = frameH / 2.0

        for (y in 0 until frameH) {
            for (x in 0 until frameW) {
                val dx = x - cx
                val dy = y - cy
                val sx = (dx * cosA + dy * sinA + cx).roundToInt()
                val sy = (-dx * sinA + dy * cosA + cy).roundToInt()
                val base = if (sx in 0 until frameW && sy in 0 until frameH) {
                    clean[sy * frameW + sx].toInt() and 0xFF
                } else {
                    210
                }
                // Uneven screen vignette / glare gradient
                val gradient = ((x.toDouble() / frameW) * 44.0 - 22.0).roundToInt()
                // High-frequency 2px monitor subpixel moire ripple
                val moire = if (((x + y) and 1) == 0) 14 else -14
                val v = (base + gradient + moire).coerceIn(0, 255)
                degraded[y * frameW + x] = v.toByte()
            }
        }

        val decoded = QrDecoder.decodeGrayscale(degraded, frameW, frameH)
        assertNotNull("Expected ZXing decoder to survive tilt + glare + moire", decoded)
        assertEquals(samplePayload, decoded)
    }

    @Test
    fun decodeGrayscale_handlesRotatedAndOffCenterAndInvertedQr() {
        val w = 800
        val h = 600
        val offCenter = renderQrGrayscale(samplePayload, w, h, 260, offsetX = 60, offsetY = 40)
        val rotated = rotate90Cw(offCenter, w, h)
        assertEquals(samplePayload, QrDecoder.decodeGrayscale(rotated, h, w))

        val inverted = renderQrGrayscale(samplePayload, w, h, 300, inverted = true)
        assertEquals(samplePayload, QrDecoder.decodeGrayscale(inverted, w, h))
    }

    @Test
    fun decodeGrayscaleAndArgb_failGracefullyOnBlankOrInvalidInput() {
        assertNull(QrDecoder.decodeGrayscale(null, 100, 100))
        assertNull(QrDecoder.decodeGrayscale(ByteArray(10), 100, 100))
        assertNull(QrDecoder.decodeGrayscale(ByteArray(200 * 200) { 128.toByte() }, 200, 200))
        assertNull(QrDecoder.decodeArgb(null, 100, 100))
        assertNull(QrDecoder.decodeArgb(IntArray(10), 100, 100))
    }
}
