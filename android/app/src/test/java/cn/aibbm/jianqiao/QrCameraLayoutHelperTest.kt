package cn.aibbm.jianqiao

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class QrCameraLayoutHelperTest {

    @Test
    fun computeCenterCropLayout_preservesStrictAspectRatioAcrossAllScreenAndCameraCombos() {
        val screens = listOf(
            1080 to 1920, // 16:9
            1080 to 2160, // 18:9
            1080 to 2400, // 20:9
            1080 to 2520  // 21:9
        )
        val cameraSizes = listOf(
            1280 to 960,  // 4:3
            1280 to 720,  // 16:9
            1920 to 1080, // 16:9
            1440 to 1080  // 4:3
        )

        for ((cw, ch) in screens) {
            for ((pw, ph) in cameraSizes) {
                val layout = QrCameraLayoutHelper.computeCenterCropLayout(pw, ph, cw, ch, 90)

                // Natural portrait frame dimensions after 90-deg rotation
                val natW = ph.toDouble()
                val natH = pw.toDouble()

                val effectiveScaleX = (cw.toDouble() / natW) * layout.scaleX.toDouble()
                val effectiveScaleY = (ch.toDouble() / natH) * layout.scaleY.toDouble()

                assertTrue(
                    "Aspect distortion detected for screen ${cw}x$ch camera ${pw}x$ph: sx=$effectiveScaleX sy=$effectiveScaleY",
                    abs(effectiveScaleX - effectiveScaleY) < 1e-4
                )
                assertTrue("Rendered width must cover container without black bars", layout.viewWidth >= cw)
                assertTrue("Rendered height must cover container without black bars", layout.viewHeight >= ch)
                assertTrue(
                    "At least one edge must fit container exactly (CenterCrop)",
                    abs(layout.viewWidth - cw) <= 1 || abs(layout.viewHeight - ch) <= 1
                )
                assertTrue(layout.scaleX >= 0.9999f)
                assertTrue(layout.scaleY >= 0.9999f)
                assertTrue(layout.translateX <= 0.5f)
                assertTrue(layout.translateY <= 0.5f)
            }
        }
    }

    @Test
    fun chooseBestPreviewSize_prefersHighResAspectMatched16By9Over4By3OnTallScreens() {
        val candidates = listOf(
            QrCameraLayoutHelper.PreviewSize(640, 480),
            QrCameraLayoutHelper.PreviewSize(1280, 960),
            QrCameraLayoutHelper.PreviewSize(1280, 720),
            QrCameraLayoutHelper.PreviewSize(1920, 1080),
            QrCameraLayoutHelper.PreviewSize(3840, 2160)
        )

        val chosen = QrCameraLayoutHelper.chooseBestPreviewSize(candidates, 1080, 2400, 90)
        assertNotNull(chosen)
        assertTrue(
            "Expected 16:9 HD preview size (1920x1080 or 1280x720), got $chosen",
            (chosen!!.width == 1920 && chosen.height == 1080) ||
                (chosen.width == 1280 && chosen.height == 720)
        )
    }

    @Test
    fun chooseBestPreviewSize_handlesFallbackWhenOnlySmallOrLargeSizesExist() {
        val smallOnly = listOf(
            QrCameraLayoutHelper.PreviewSize(320, 240),
            QrCameraLayoutHelper.PreviewSize(640, 480)
        )
        val chosenSmall = QrCameraLayoutHelper.chooseBestPreviewSize(smallOnly, 1080, 2400, 90)
        assertEquals(QrCameraLayoutHelper.PreviewSize(640, 480), chosenSmall)

        assertEquals(
            null,
            QrCameraLayoutHelper.chooseBestPreviewSize(emptyList(), 1080, 2400, 90)
        )
    }

    @Test
    fun computeCenterScanCrop_returnsCenteredInBoundsSquareWithMargin() {
        val crop = QrCameraLayoutHelper.computeCenterScanCrop(1920, 1080, 0.78f)
        assertTrue(crop.left >= 0)
        assertTrue(crop.top >= 0)
        assertTrue(crop.width > 0 && crop.left + crop.width <= 1920)
        assertTrue(crop.height > 0 && crop.top + crop.height <= 1080)
        // Roughly centered in both axes
        val centerX = crop.left + crop.width / 2.0
        val centerY = crop.top + crop.height / 2.0
        assertTrue(abs(centerX - 960.0) <= 2.0)
        assertTrue(abs(centerY - 540.0) <= 2.0)
    }
}
