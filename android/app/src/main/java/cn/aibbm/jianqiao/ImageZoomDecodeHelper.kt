package cn.aibbm.jianqiao

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object ImageZoomDecodeHelper {
    const val DEFAULT_MAX_DECODE_DIM: Int = 4096
    const val FALLBACK_MAX_DECODE_DIM: Int = 2048
    const val LOW_MEM_MAX_DECODE_DIM: Int = 1600
    const val DEFAULT_MAX_DECODE_PIXELS: Long = 16L * 1024L * 1024L // 16MP (~64MB ARGB_8888 max)
    const val MIN_SCALE: Float = 1.0f
    const val MIN_MAX_SCALE: Float = 8.0f
    const val HARD_MAX_SCALE: Float = 12.0f
    const val DOUBLE_TAP_ZOOM: Float = 3.0f
    const val MAX_REGION_TILE_DIM: Int = 2048

    // Mirrors android.media.ExifInterface orientation constants for pure-JVM testability
    const val EXIF_NORMAL: Int = 1
    const val EXIF_FLIP_HORIZONTAL: Int = 2
    const val EXIF_ROTATE_180: Int = 3
    const val EXIF_FLIP_VERTICAL: Int = 4
    const val EXIF_TRANSPOSE: Int = 5
    const val EXIF_ROTATE_90: Int = 6
    const val EXIF_TRANSVERSE: Int = 7
    const val EXIF_ROTATE_270: Int = 8

    data class PixelRect(
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int
    ) {
        val width: Int get() = right - left
        val height: Int get() = bottom - top
        val isValid: Boolean get() = right > left && bottom > top
    }

    data class RegionRequest(
        val rawSourceRect: PixelRect,
        val displayedOriginRect: PixelRect,
        val baseBitmapLeft: Float,
        val baseBitmapTop: Float,
        val baseBitmapRight: Float,
        val baseBitmapBottom: Float,
        val sampleSize: Int
    )

    @JvmStatic
    fun isQuarterTurnOrientation(exifOrientation: Int): Boolean {
        return exifOrientation == EXIF_ROTATE_90 ||
            exifOrientation == EXIF_ROTATE_270 ||
            exifOrientation == EXIF_TRANSPOSE ||
            exifOrientation == EXIF_TRANSVERSE
    }

    @JvmStatic
    fun displayedWidth(rawWidth: Int, rawHeight: Int, exifOrientation: Int): Int {
        return if (isQuarterTurnOrientation(exifOrientation)) rawHeight else rawWidth
    }

    @JvmStatic
    fun displayedHeight(rawWidth: Int, rawHeight: Int, exifOrientation: Int): Int {
        return if (isQuarterTurnOrientation(exifOrientation)) rawWidth else rawHeight
    }

    @JvmStatic
    fun computeSafeSampleSize(
        width: Int,
        height: Int,
        maxDim: Int = DEFAULT_MAX_DECODE_DIM,
        maxPixels: Long = DEFAULT_MAX_DECODE_PIXELS
    ): Int {
        if (width <= 0 || height <= 0 || maxDim <= 0) return 1
        var sample = 1
        val longest = max(width, height)
        while (longest / sample > maxDim) {
            sample *= 2
        }
        if (maxPixels > 0L) {
            while (((width.toLong() / sample) * (height.toLong() / sample)) > maxPixels) {
                sample *= 2
            }
        }
        return sample
    }

    @JvmStatic
    fun computeDynamicMaxScale(
        displayedOrigWidth: Int,
        displayedOrigHeight: Int,
        viewWidth: Int,
        viewHeight: Int
    ): Float {
        if (displayedOrigWidth <= 0 || displayedOrigHeight <= 0 || viewWidth <= 0 || viewHeight <= 0) {
            return MIN_MAX_SCALE
        }
        val fitScale = min(
            viewWidth.toFloat() / displayedOrigWidth.toFloat(),
            viewHeight.toFloat() / displayedOrigHeight.toFloat()
        )
        if (fitScale <= 0f) return MIN_MAX_SCALE
        // Allow zooming to at least 2.5x native pixel ratio on large charts/long images, clamped to [8x, 12x]
        val nativeDetailZoom = (1.0f / fitScale) * 2.5f
        return max(MIN_MAX_SCALE, min(HARD_MAX_SCALE, nativeDetailZoom))
    }

    /**
     * Maps a rectangle in the EXIF-oriented (displayed) image space [0..dispW] x [0..dispH]
     * back into the raw unrotated encoded file space [0..rawW] x [0..rawH] expected by BitmapRegionDecoder.
     */
    @JvmStatic
    fun mapDisplayedRectToRawSourceRect(
        dispRect: PixelRect,
        rawWidth: Int,
        rawHeight: Int,
        exifOrientation: Int
    ): PixelRect {
        if (rawWidth <= 0 || rawHeight <= 0 || !dispRect.isValid) {
            return PixelRect(0, 0, 0, 0)
        }
        val dispW = displayedWidth(rawWidth, rawHeight, exifOrientation)
        val dispH = displayedHeight(rawWidth, rawHeight, exifOrientation)
        val l = dispRect.left.coerceIn(0, dispW)
        val t = dispRect.top.coerceIn(0, dispH)
        val r = dispRect.right.coerceIn(l, dispW)
        val b = dispRect.bottom.coerceIn(t, dispH)

        val rawRect = when (exifOrientation) {
            EXIF_FLIP_HORIZONTAL -> PixelRect(rawWidth - r, t, rawWidth - l, b)
            EXIF_ROTATE_180 -> PixelRect(rawWidth - r, rawHeight - b, rawWidth - l, rawHeight - t)
            EXIF_FLIP_VERTICAL -> PixelRect(l, rawHeight - b, r, rawHeight - t)
            EXIF_TRANSPOSE -> PixelRect(t, l, b, r)
            EXIF_ROTATE_90 -> PixelRect(t, rawHeight - r, b, rawHeight - l)
            EXIF_TRANSVERSE -> PixelRect(rawWidth - b, rawHeight - r, rawWidth - t, rawHeight - l)
            EXIF_ROTATE_270 -> PixelRect(rawWidth - b, l, rawWidth - t, r)
            else -> PixelRect(l, t, r, b)
        }
        val cl = rawRect.left.coerceIn(0, rawWidth)
        val ct = rawRect.top.coerceIn(0, rawHeight)
        val cr = rawRect.right.coerceIn(cl, rawWidth)
        val cb = rawRect.bottom.coerceIn(ct, rawHeight)
        return PixelRect(cl, ct, cr, cb)
    }

    /**
     * Computes whether a crisp BitmapRegionDecoder tile should be decoded for the current zoomed viewport,
     * and returns the exact raw-file crop rect + optimal sampleSize + base-bitmap placement rect.
     *
     * Returns null when the base bitmap already covers the viewport at full original clarity
     * (e.g. base bitmap was decoded at 1:1 native resolution without downsampling).
     */
    @JvmStatic
    fun computeViewportRegionRequest(
        viewWidth: Int,
        viewHeight: Int,
        baseBitmapWidth: Int,
        baseBitmapHeight: Int,
        matrixScaleX: Float,
        matrixScaleY: Float,
        matrixTransX: Float,
        matrixTransY: Float,
        rawWidth: Int,
        rawHeight: Int,
        exifOrientation: Int,
        currentZoom: Float
    ): RegionRequest? {
        if (viewWidth <= 0 || viewHeight <= 0 || baseBitmapWidth <= 0 || baseBitmapHeight <= 0) return null
        if (rawWidth <= 0 || rawHeight <= 0 || matrixScaleX <= 0f || matrixScaleY <= 0f) return null

        val dispW = displayedWidth(rawWidth, rawHeight, exifOrientation)
        val dispH = displayedHeight(rawWidth, rawHeight, exifOrientation)
        if (dispW <= 0 || dispH <= 0) return null

        // If base bitmap is already full native resolution, region decoding adds zero extra detail
        val baseDownsampled = baseBitmapWidth < dispW || baseBitmapHeight < dispH
        if (!baseDownsampled) return null

        // Require either zoomed in or base bitmap visibly stretched past its native pixels
        if (currentZoom <= 1.05f && matrixScaleX <= 1.05f) return null

        // Compute visible rectangle in base bitmap coordinate space
        val rawBaseL = (-matrixTransX) / matrixScaleX
        val rawBaseT = (-matrixTransY) / matrixScaleY
        val rawBaseR = (viewWidth - matrixTransX) / matrixScaleX
        val rawBaseB = (viewHeight - matrixTransY) / matrixScaleY

        // Add small 6% overscan margin so micro-pans stay crisp
        val visW = max(1f, rawBaseR - rawBaseL)
        val visH = max(1f, rawBaseB - rawBaseT)
        val padX = visW * 0.06f
        val padY = visH * 0.06f

        val baseL = (rawBaseL - padX).coerceIn(0f, baseBitmapWidth.toFloat())
        val baseT = (rawBaseT - padY).coerceIn(0f, baseBitmapHeight.toFloat())
        val baseR = (rawBaseR + padX).coerceIn(baseL, baseBitmapWidth.toFloat())
        val baseB = (rawBaseB + padY).coerceIn(baseT, baseBitmapHeight.toFloat())
        if (baseR - baseL < 2f || baseB - baseT < 2f) return null

        val ratioX = dispW.toFloat() / baseBitmapWidth.toFloat()
        val ratioY = dispH.toFloat() / baseBitmapHeight.toFloat()

        val dispL = floor(baseL * ratioX).toInt().coerceIn(0, dispW)
        val dispT = floor(baseT * ratioY).toInt().coerceIn(0, dispH)
        val dispR = ceil(baseR * ratioX).toInt().coerceIn(dispL, dispW)
        val dispB = ceil(baseB * ratioY).toInt().coerceIn(dispT, dispH)
        val dispRect = PixelRect(dispL, dispT, dispR, dispB)
        if (!dispRect.isValid) return null

        val rawSourceRect = mapDisplayedRectToRawSourceRect(dispRect, rawWidth, rawHeight, exifOrientation)
        if (!rawSourceRect.isValid) return null

        // Compute optimal region sampleSize: stay at least 1:1 with on-screen pixels (never blurrier than screen),
        // while still respecting the 4096px / 16MP memory safety cap.
        val screenCropW = max(1, ((dispRect.width / ratioX) * matrixScaleX).roundToInt())
        val screenCropH = max(1, ((dispRect.height / ratioY) * matrixScaleY).roundToInt())
        val pixelsPerScreenPx = max(
            rawSourceRect.width.toFloat() / screenCropW.toFloat(),
            rawSourceRect.height.toFloat() / screenCropH.toFloat()
        )
        var screenSample = 1
        while ((screenSample * 2).toFloat() <= pixelsPerScreenPx) {
            screenSample *= 2
        }
        val memSafeSample = computeSafeSampleSize(
            rawSourceRect.width,
            rawSourceRect.height,
            DEFAULT_MAX_DECODE_DIM,
            DEFAULT_MAX_DECODE_PIXELS
        )
        val sampleSize = max(screenSample, memSafeSample)

        // Map snapped integer dispRect back to exact base-bitmap coordinates for pixel-accurate overlay alignment
        val alignedBaseL = dispRect.left / ratioX
        val alignedBaseT = dispRect.top / ratioY
        val alignedBaseR = dispRect.right / ratioX
        val alignedBaseB = dispRect.bottom / ratioY

        return RegionRequest(
            rawSourceRect = rawSourceRect,
            displayedOriginRect = dispRect,
            baseBitmapLeft = alignedBaseL,
            baseBitmapTop = alignedBaseT,
            baseBitmapRight = alignedBaseR,
            baseBitmapBottom = alignedBaseB,
            sampleSize = sampleSize
        )
    }
}
