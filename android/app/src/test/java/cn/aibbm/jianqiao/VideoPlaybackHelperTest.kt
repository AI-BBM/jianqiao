package cn.aibbm.jianqiao

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class VideoPlaybackHelperTest {

    @Test
    fun formatDurationMs_handlesNegativeZeroMinutesAndHours() {
        assertEquals("00:00", VideoPlaybackHelper.formatDurationMs(-5000L))
        assertEquals("00:00", VideoPlaybackHelper.formatDurationMs(0L))
        assertEquals("00:09", VideoPlaybackHelper.formatDurationMs(9500L))
        assertEquals("01:35", VideoPlaybackHelper.formatDurationMs(95_000L))
        assertEquals("59:59", VideoPlaybackHelper.formatDurationMs(3_599_000L))
        assertEquals("1:02:08", VideoPlaybackHelper.formatDurationMs(3_728_000L))
    }

    @Test
    fun formatProgressText_clampsPositionWithinDuration() {
        assertEquals("00:12 / 01:35", VideoPlaybackHelper.formatProgressText(12_000L, 95_000L))
        assertEquals("01:35 / 01:35", VideoPlaybackHelper.formatProgressText(120_000L, 95_000L))
        assertEquals("00:00 / 01:35", VideoPlaybackHelper.formatProgressText(-100L, 95_000L))
        assertEquals("00:00 / 00:00", VideoPlaybackHelper.formatProgressText(0L, 0L))
    }

    @Test
    fun computeFittedVideoSize_preservesAspectRatioAndHandlesFallbacks() {
        // 16:9 landscape video inside portrait 1080x1920 container -> 1080x608
        val fit1 = VideoPlaybackHelper.computeFittedVideoSize(1920, 1080, 1080, 1920)
        assertEquals(1080, fit1.width)
        assertEquals(608, fit1.height)
        assertTrue(abs((fit1.width.toDouble() / fit1.height) - (16.0 / 9.0)) < 0.01)

        // 9:16 portrait video inside landscape 1920x1080 container -> 608x1080
        val fit2 = VideoPlaybackHelper.computeFittedVideoSize(1080, 1920, 1920, 1080)
        assertEquals(608, fit2.width)
        assertEquals(1080, fit2.height)

        // Square video inside 1000x600 container -> 600x600
        val fit3 = VideoPlaybackHelper.computeFittedVideoSize(720, 720, 1000, 600)
        assertEquals(600, fit3.width)
        assertEquals(600, fit3.height)

        // Invalid video dimensions fall back safely to container bounds
        val fallback = VideoPlaybackHelper.computeFittedVideoSize(0, -1, 1080, 1920)
        assertEquals(1080, fallback.width)
        assertEquals(1920, fallback.height)

        // Zero container returns 0x0 without division by zero
        val zero = VideoPlaybackHelper.computeFittedVideoSize(1920, 1080, 0, 1080)
        assertEquals(0, zero.width)
        assertEquals(0, zero.height)
    }

    @Test
    fun seekConversionAndClamping_roundTripsCleanlyAtBoundaries() {
        assertEquals(0L, VideoPlaybackHelper.clampPositionMs(-10L, 60_000L))
        assertEquals(60_000L, VideoPlaybackHelper.clampPositionMs(99_999L, 60_000L))
        assertEquals(250, VideoPlaybackHelper.positionToSeekProgress(15_000L, 60_000L, 1000))
        assertEquals(1000, VideoPlaybackHelper.positionToSeekProgress(90_000L, 60_000L, 1000))
        assertEquals(0, VideoPlaybackHelper.positionToSeekProgress(10_000L, 0L, 1000))

        assertEquals(30_000L, VideoPlaybackHelper.seekProgressToPositionMs(500, 60_000L, 1000))
        assertEquals(0L, VideoPlaybackHelper.seekProgressToPositionMs(-50, 60_000L, 1000))
        assertEquals(60_000L, VideoPlaybackHelper.seekProgressToPositionMs(1500, 60_000L, 1000))
        assertEquals(0L, VideoPlaybackHelper.seekProgressToPositionMs(500, 0L, 1000))
    }

    @Test
    fun playButtonLabelsAndFriendlyErrorMessage() {
        assertEquals("暂停", VideoPlaybackHelper.resolvePlayButtonLabel(isPlaying = true, isCompleted = false))
        assertEquals("重播", VideoPlaybackHelper.resolvePlayButtonLabel(isPlaying = false, isCompleted = true))
        assertEquals("播放", VideoPlaybackHelper.resolvePlayButtonLabel(isPlaying = false, isCompleted = false))

        val errMsg = VideoPlaybackHelper.formatPlaybackErrorMessage(1, -1010)
        assertTrue(errMsg.contains("编码格式"))
        assertTrue(errMsg.contains("其他应用打开"))

        val genericErr = VideoPlaybackHelper.formatPlaybackErrorMessage(1, 0)
        assertTrue(genericErr.contains("其他应用打开"))
    }

    @Test
    fun docFormatDetect_recognizesAllVideoFormatsWithoutBreakingExistingKinds() {
        val videoExts = listOf("mp4", "m4v", "mov", "webm", "mkv", "3gp", "3gpp", "ts", "avi")
        for (ext in videoExts) {
            assertEquals(
                "Expected KIND_VIDEO for .$ext",
                DocFormat.KIND_VIDEO,
                DocFormat.detect("single_demo_clip.$ext", "application/octet-stream")
            )
            assertEquals(
                "Expected KIND_VIDEO for uppercase .$ext",
                DocFormat.KIND_VIDEO,
                DocFormat.detect("CLIP.${ext.uppercase()}?dl=1", "")
            )
        }

        // Video MIME fallback when filename lacks extension
        assertEquals(DocFormat.KIND_VIDEO, DocFormat.detect("attachment_9921", "video/mp4"))
        assertEquals(DocFormat.KIND_VIDEO, DocFormat.detect("stream", "video/quicktime; codecs=avc1"))

        // Non-regression on existing kinds
        assertEquals(DocFormat.KIND_PDF, DocFormat.detect("spec.pdf", ""))
        assertEquals(DocFormat.KIND_DOCX, DocFormat.detect("report.docx", ""))
        assertEquals(DocFormat.KIND_IMAGE, DocFormat.detect("photo.webp", ""))
        assertEquals(DocFormat.KIND_TEXT, DocFormat.detect("README.md", ""))
        assertEquals(DocFormat.KIND_UNSUPPORTED, DocFormat.detect("archive.zip", "application/zip"))
    }
}
