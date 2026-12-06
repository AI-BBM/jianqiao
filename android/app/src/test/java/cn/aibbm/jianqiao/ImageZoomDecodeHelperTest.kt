package cn.aibbm.jianqiao

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageZoomDecodeHelperTest {

    @Test
    fun computeSafeSampleSize_preservesFullResolutionUpTo4096AndDownsamplesLarger() {
        // 4K chart stays full native resolution (inSampleSize = 1)
        assertEquals(1, ImageZoomDecodeHelper.computeSafeSampleSize(3840, 2160))
        assertEquals(1, ImageZoomDecodeHelper.computeSafeSampleSize(4096, 4096))
        // 6000x4000 downsamples to inSampleSize = 2 (3000x2000 <= 4096)
        assertEquals(2, ImageZoomDecodeHelper.computeSafeSampleSize(6000, 4000))
        // Very tall 2000x12000 screenshot downsamples by 4 (500x3000 <= 4096)
        assertEquals(4, ImageZoomDecodeHelper.computeSafeSampleSize(2000, 12000))
        // Fallback 2048 cap works cleanly
        assertEquals(2, ImageZoomDecodeHelper.computeSafeSampleSize(3840, 2160, ImageZoomDecodeHelper.FALLBACK_MAX_DECODE_DIM))
    }

    @Test
    fun computeDynamicMaxScale_clampsBetween8xAnd12x() {
        val smallImgZoom = ImageZoomDecodeHelper.computeDynamicMaxScale(800, 600, 1080, 2200)
        assertEquals(8.0f, smallImgZoom, 0.01f)

        val chart4kZoom = ImageZoomDecodeHelper.computeDynamicMaxScale(4000, 3000, 1080, 2200)
        assertTrue(chart4kZoom >= 8.0f && chart4kZoom <= 12.0f)

        val ultraWideZoom = ImageZoomDecodeHelper.computeDynamicMaxScale(12000, 8000, 1080, 2200)
        assertEquals(12.0f, ultraWideZoom, 0.01f)
    }

    @Test
    fun mapDisplayedRectToRawSourceRect_handlesAllExifOrientationsAndClampsBounds() {
        val rawW = 100
        val rawH = 50

        // NORMAL: identity with clamping
        assertEquals(
            ImageZoomDecodeHelper.PixelRect(10, 5, 100, 50),
            ImageZoomDecodeHelper.mapDisplayedRectToRawSourceRect(
                ImageZoomDecodeHelper.PixelRect(10, 5, 150, 90), rawW, rawH, ImageZoomDecodeHelper.EXIF_NORMAL
            )
        )

        // ROTATE_180: top-left [0,0,20,10] -> raw bottom-right [80,40,100,50]
        assertEquals(
            ImageZoomDecodeHelper.PixelRect(80, 40, 100, 50),
            ImageZoomDecodeHelper.mapDisplayedRectToRawSourceRect(
                ImageZoomDecodeHelper.PixelRect(0, 0, 20, 10), rawW, rawH, ImageZoomDecodeHelper.EXIF_ROTATE_180
            )
        )

        // ROTATE_90 (dispW=50, dispH=100): displayed top-left [0,0,10,20] -> raw [0,40,20,50]
        assertEquals(50, ImageZoomDecodeHelper.displayedWidth(rawW, rawH, ImageZoomDecodeHelper.EXIF_ROTATE_90))
        assertEquals(100, ImageZoomDecodeHelper.displayedHeight(rawW, rawH, ImageZoomDecodeHelper.EXIF_ROTATE_90))
        assertEquals(
            ImageZoomDecodeHelper.PixelRect(0, 40, 20, 50),
            ImageZoomDecodeHelper.mapDisplayedRectToRawSourceRect(
                ImageZoomDecodeHelper.PixelRect(0, 0, 10, 20), rawW, rawH, ImageZoomDecodeHelper.EXIF_ROTATE_90
            )
        )

        // ROTATE_270 (dispW=50, dispH=100): displayed top-left [0,0,10,20] -> raw [80,0,100,10]
        assertEquals(
            ImageZoomDecodeHelper.PixelRect(80, 0, 100, 10),
            ImageZoomDecodeHelper.mapDisplayedRectToRawSourceRect(
                ImageZoomDecodeHelper.PixelRect(0, 0, 10, 20), rawW, rawH, ImageZoomDecodeHelper.EXIF_ROTATE_270
            )
        )

        // FLIP_HORIZONTAL: [0,0,20,10] -> [80,0,100,10]
        assertEquals(
            ImageZoomDecodeHelper.PixelRect(80, 0, 100, 10),
            ImageZoomDecodeHelper.mapDisplayedRectToRawSourceRect(
                ImageZoomDecodeHelper.PixelRect(0, 0, 20, 10), rawW, rawH, ImageZoomDecodeHelper.EXIF_FLIP_HORIZONTAL
            )
        )
    }

    @Test
    fun computeViewportRegionRequest_skipsNativeBaseAndComputesCrispCropWhenDownsampled() {
        // Native base (already 2000x1500) -> no redundant region decode needed
        val nativeSkip = ImageZoomDecodeHelper.computeViewportRegionRequest(
            viewWidth = 1080,
            viewHeight = 1920,
            baseBitmapWidth = 2000,
            baseBitmapHeight = 1500,
            matrixScaleX = 2.0f,
            matrixScaleY = 2.0f,
            matrixTransX = -500f,
            matrixTransY = -400f,
            rawWidth = 2000,
            rawHeight = 1500,
            exifOrientation = ImageZoomDecodeHelper.EXIF_NORMAL,
            currentZoom = 3.5f
        )
        assertNull(nativeSkip)

        // Downsampled 6000x4000 -> base 3000x2000, zoomed 4x -> requests crisp 1:1 region tile
        val req = ImageZoomDecodeHelper.computeViewportRegionRequest(
            viewWidth = 1080,
            viewHeight = 1920,
            baseBitmapWidth = 3000,
            baseBitmapHeight = 2000,
            matrixScaleX = 1.44f,
            matrixScaleY = 1.44f,
            matrixTransX = -1000f,
            matrixTransY = -500f,
            rawWidth = 6000,
            rawHeight = 4000,
            exifOrientation = ImageZoomDecodeHelper.EXIF_NORMAL,
            currentZoom = 4.0f
        )
        assertNotNull(req)
        assertTrue(req!!.rawSourceRect.isValid)
        assertEquals(1, req.sampleSize)
        assertTrue(req.rawSourceRect.left >= 0 && req.rawSourceRect.right <= 6000)
        assertTrue(req.rawSourceRect.top >= 0 && req.rawSourceRect.bottom <= 4000)
    }
}
