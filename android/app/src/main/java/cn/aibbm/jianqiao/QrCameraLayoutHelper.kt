package cn.aibbm.jianqiao

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure Kotlin helper for QR camera preview resolution selection,
 * distortion-free CenterCrop transform matrix computation, and center scan crop geometry.
 * Zero android.* dependencies for deterministic JVM unit tests.
 */
object QrCameraLayoutHelper {

    data class PreviewSize(
        val width: Int,
        val height: Int
    )

    data class CenterCropLayout(
        val viewWidth: Int,
        val viewHeight: Int,
        val scaleX: Float,
        val scaleY: Float,
        val translateX: Float,
        val translateY: Float
    )

    data class CropRect(
        val left: Int,
        val top: Int,
        val width: Int,
        val height: Int
    )

    private const val PREFERRED_MIN_LONG = 960
    private const val PREFERRED_MAX_LONG = 1920
    private const val PREFERRED_MIN_SHORT = 540
    private const val IDEAL_LONG_EDGE = 1600.0

    @JvmStatic
    @JvmOverloads
    fun chooseBestPreviewSize(
        candidates: List<PreviewSize>?,
        containerW: Int,
        containerH: Int,
        displayOrientationDeg: Int = 90
    ): PreviewSize? {
        if (candidates.isNullOrEmpty()) return null
        val valid = candidates.filter { it.width > 0 && it.height > 0 }
        if (valid.isEmpty()) return null

        val safeContainerW = if (containerW > 0) containerW else 1080
        val safeContainerH = if (containerH > 0) containerH else 1920
        val targetRatio = safeContainerW.toDouble() / safeContainerH.toDouble()
        val rotated = ((displayOrientationDeg % 180) + 180) % 180 == 90

        val hdPool = valid.filter { s ->
            val longEdge = max(s.width, s.height)
            val shortEdge = min(s.width, s.height)
            longEdge in PREFERRED_MIN_LONG..PREFERRED_MAX_LONG && shortEdge >= PREFERRED_MIN_SHORT
        }
        val pool = if (hdPool.isNotEmpty()) hdPool else valid

        var best: PreviewSize? = null
        var bestScore = Double.POSITIVE_INFINITY
        for (s in pool) {
            val natW = if (rotated) s.height.toDouble() else s.width.toDouble()
            val natH = if (rotated) s.width.toDouble() else s.height.toDouble()
            val natRatio = natW / natH
            val ratioDiff = abs(natRatio - targetRatio)

            val longEdge = max(s.width, s.height).toDouble()
            // Strongly prioritize matching screen aspect ratio to minimize crop & maximize FOV,
            // while preferring sharp HD frames around 1280..1920 on the long edge.
            val resDiff = abs(longEdge - IDEAL_LONG_EDGE) / IDEAL_LONG_EDGE
            val tooLowPenalty = if (longEdge < 960.0) (960.0 - longEdge) / 200.0 else 0.0
            val tooHighPenalty = if (longEdge > 1920.0) (longEdge - 1920.0) / 400.0 else 0.0
            val score = ratioDiff * 120.0 + resDiff * 4.0 + tooLowPenalty * 25.0 + tooHighPenalty * 10.0

            if (score < bestScore) {
                bestScore = score
                best = s
            }
        }
        return best ?: valid.first()
    }

    /**
     * Computes TextureView CenterCrop transform parameters that eliminate stretching on any
     * screen aspect ratio (16:9 / 18:9 / 20:9 / 21:9) and any camera aspect ratio (4:3 / 16:9).
     *
     * Because TextureView natively stretches the rotated preview buffer (natW x natH) to
     * fill (containerW x containerH), applying scaleX = scaledW / containerW and
     * scaleY = scaledH / containerH yields identical effective X/Y pixel scales (= uniformScale).
     */
    @JvmStatic
    @JvmOverloads
    fun computeCenterCropLayout(
        previewW: Int,
        previewH: Int,
        containerW: Int,
        containerH: Int,
        displayOrientationDeg: Int = 90
    ): CenterCropLayout {
        if (previewW <= 0 || previewH <= 0 || containerW <= 0 || containerH <= 0) {
            return CenterCropLayout(
                viewWidth = max(0, containerW),
                viewHeight = max(0, containerH),
                scaleX = 1f,
                scaleY = 1f,
                translateX = 0f,
                translateY = 0f
            )
        }
        val rotated = ((displayOrientationDeg % 180) + 180) % 180 == 90
        val natW = (if (rotated) previewH else previewW).toDouble()
        val natH = (if (rotated) previewW else previewH).toDouble()
        val cw = containerW.toDouble()
        val ch = containerH.toDouble()

        val uniformScale = max(cw / natW, ch / natH)
        val scaledW = natW * uniformScale
        val scaledH = natH * uniformScale

        val scaleX = (scaledW / cw).toFloat()
        val scaleY = (scaledH / ch).toFloat()
        val translateX = ((cw - scaledW) / 2.0).toFloat()
        val translateY = ((ch - scaledH) / 2.0).toFloat()

        return CenterCropLayout(
            viewWidth = scaledW.roundToInt(),
            viewHeight = scaledH.roundToInt(),
            scaleX = scaleX,
            scaleY = scaleY,
            translateX = translateX,
            translateY = translateY
        )
    }

    /**
     * Computes a centered square-biased scan crop in raw camera frame coordinates with generous
     * margin so finder patterns near the viewfinder border are never clipped.
     */
    @JvmStatic
    @JvmOverloads
    fun computeCenterScanCrop(
        frameW: Int,
        frameH: Int,
        coverageRatio: Float = 0.78f
    ): CropRect {
        if (frameW <= 0 || frameH <= 0) {
            return CropRect(0, 0, 0, 0)
        }
        val ratio = coverageRatio.coerceIn(0.4f, 1.0f)
        val shortEdge = min(frameW, frameH)
        val box = max(1, (shortEdge * ratio).roundToInt())
        val cropW = min(frameW, max(box, (box * 1.15f).roundToInt()))
        val cropH = min(frameH, max(box, (box * 1.15f).roundToInt()))
        val left = max(0, (frameW - cropW) / 2)
        val top = max(0, (frameH - cropH) / 2)
        return CropRect(
            left = left,
            top = top,
            width = min(cropW, frameW - left),
            height = min(cropH, frameH - top)
        )
    }
}
