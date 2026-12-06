package cn.aibbm.jianqiao

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AttachmentShareHelperTest {

    @Test
    fun resolveShareMimeType_returnsExactMimeForVideoImageDocsAndFallbacks() {
        // Video extensions must never fall back to */* or application/octet-stream
        assertEquals("video/mp4", AttachmentShareHelper.resolveShareMimeType("demo.mp4", "*/*"))
        assertEquals("video/mp4", AttachmentShareHelper.resolveShareMimeType("DEMO.MP4?dl=1", "application/octet-stream"))
        assertEquals("video/quicktime", AttachmentShareHelper.resolveShareMimeType("clip.mov", ""))
        assertEquals("video/x-m4v", AttachmentShareHelper.resolveShareMimeType("clip.m4v", null))
        assertEquals("video/webm", AttachmentShareHelper.resolveShareMimeType("clip.webm", "application/octet-stream"))
        assertEquals("video/x-matroska", AttachmentShareHelper.resolveShareMimeType("clip.mkv", ""))
        assertEquals("video/3gpp", AttachmentShareHelper.resolveShareMimeType("clip.3gp", ""))
        assertEquals("video/x-msvideo", AttachmentShareHelper.resolveShareMimeType("clip.avi", ""))

        // Images
        assertEquals("image/jpeg", AttachmentShareHelper.resolveShareMimeType("photo.jpg", ""))
        assertEquals("image/jpeg", AttachmentShareHelper.resolveShareMimeType("photo.JPEG", "*/*"))
        assertEquals("image/png", AttachmentShareHelper.resolveShareMimeType("screen.png", "application/octet-stream"))
        assertEquals("image/gif", AttachmentShareHelper.resolveShareMimeType("anim.gif", ""))
        assertEquals("image/webp", AttachmentShareHelper.resolveShareMimeType("pic.webp", ""))
        assertEquals("image/heic", AttachmentShareHelper.resolveShareMimeType("ios.heic", ""))

        // Documents & archives
        assertEquals("application/pdf", AttachmentShareHelper.resolveShareMimeType("spec.pdf", ""))
        assertEquals(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            AttachmentShareHelper.resolveShareMimeType("report.docx", "")
        )
        assertEquals("text/plain", AttachmentShareHelper.resolveShareMimeType("notes.md", ""))
        assertEquals("application/vnd.android.package-archive", AttachmentShareHelper.resolveShareMimeType("app.apk", ""))

        // MIME normalization when filename has no extension
        assertEquals("video/mp4", AttachmentShareHelper.resolveShareMimeType("attachment_123", "video/mp4; codecs=avc1"))
        assertEquals("image/png", AttachmentShareHelper.resolveShareMimeType("img_001", " IMAGE/PNG ; charset=utf-8 "))

        // Generic / unknown fallback
        assertEquals("*/*", AttachmentShareHelper.resolveShareMimeType("unknown_blob", "application/octet-stream"))
        assertEquals("*/*", AttachmentShareHelper.resolveShareMimeType("unknown_blob", null))
    }

    @Test
    fun classifyGalleryMediaAndMoreMenuSpec_distinguishesVideoImageAndOtherFiles() {
        assertEquals(
            AttachmentShareHelper.GalleryMediaKind.VIDEO,
            AttachmentShareHelper.classifyGalleryMedia("meeting.mp4", "*/*")
        )
        assertEquals(
            AttachmentShareHelper.GalleryMediaKind.VIDEO,
            AttachmentShareHelper.classifyGalleryMedia("stream_raw", "video/quicktime")
        )
        assertEquals(
            AttachmentShareHelper.GalleryMediaKind.IMAGE,
            AttachmentShareHelper.classifyGalleryMedia("poster.png", "application/octet-stream")
        )
        assertEquals(
            AttachmentShareHelper.GalleryMediaKind.IMAGE,
            AttachmentShareHelper.classifyGalleryMedia("raw_photo", "image/jpeg")
        )
        assertEquals(
            AttachmentShareHelper.GalleryMediaKind.NONE,
            AttachmentShareHelper.classifyGalleryMedia("manual.pdf", "application/pdf")
        )
        assertEquals(
            AttachmentShareHelper.GalleryMediaKind.NONE,
            AttachmentShareHelper.classifyGalleryMedia("notes.docx", "")
        )

        val videoMenu = AttachmentShareHelper.resolveMoreMenuSpec("meeting.mp4", "video/mp4")
        assertTrue(videoMenu.showSaveToGallery)
        assertTrue(videoMenu.showSaveToDownloads)
        assertTrue(videoMenu.showOpenWithOtherApp)

        val imageMenu = AttachmentShareHelper.resolveMoreMenuSpec("photo.webp", "image/webp")
        assertTrue(imageMenu.showSaveToGallery)
        assertTrue(imageMenu.showSaveToDownloads)
        assertTrue(imageMenu.showOpenWithOtherApp)

        val pdfMenu = AttachmentShareHelper.resolveMoreMenuSpec("manual.pdf", "application/pdf")
        assertFalse(pdfMenu.showSaveToGallery)
        assertTrue(pdfMenu.showSaveToDownloads)
        assertTrue(pdfMenu.showOpenWithOtherApp)
    }

    @Test
    fun buildGallerySavePlan_setsMoviesAndPicturesRelativePathAndEnsuresExtension() {
        val videoPlan = AttachmentShareHelper.buildGallerySavePlan("cache_a1b2c3d4e5f6_现场演示", "video/mp4")
        assertNotNull(videoPlan)
        assertEquals(AttachmentShareHelper.GalleryMediaKind.VIDEO, videoPlan!!.mediaKind)
        assertEquals("Movies/舰桥", videoPlan.relativePath)
        assertEquals("video/mp4", videoPlan.mimeType)
        assertEquals("现场演示.mp4", videoPlan.displayName)

        val imagePlan = AttachmentShareHelper.buildGallerySavePlan("screenshot.png", "application/octet-stream")
        assertNotNull(imagePlan)
        assertEquals(AttachmentShareHelper.GalleryMediaKind.IMAGE, imagePlan!!.mediaKind)
        assertEquals("Pictures/舰桥", imagePlan.relativePath)
        assertEquals("image/png", imagePlan.mimeType)
        assertEquals("screenshot.png", imagePlan.displayName)

        val pdfPlan = AttachmentShareHelper.buildGallerySavePlan("contract.pdf", "application/pdf")
        assertNull(pdfPlan)
    }

    @Test
    fun buildGallerySavePlan_normalizesWildcardMimeToConcreteMediaStoreMime() {
        val wildcardVideo = AttachmentShareHelper.buildGallerySavePlan("raw_clip", "video/*")
        assertNotNull(wildcardVideo)
        assertEquals("video/mp4", wildcardVideo!!.mimeType)
        assertEquals("raw_clip.mp4", wildcardVideo.displayName)
        assertEquals("Movies/舰桥", wildcardVideo.relativePath)

        val wildcardImage = AttachmentShareHelper.buildGallerySavePlan("raw_img", "image/*")
        assertNotNull(wildcardImage)
        assertEquals("image/jpeg", wildcardImage!!.mimeType)
        assertEquals("raw_img.jpg", wildcardImage.displayName)
        assertEquals("Pictures/舰桥", wildcardImage.relativePath)

        val multiDotVideo = AttachmentShareHelper.buildGallerySavePlan("2026.12.06.现场录像.mp4", "video/*")
        assertNotNull(multiDotVideo)
        assertEquals("video/mp4", multiDotVideo!!.mimeType)
        assertEquals("2026.12.06.现场录像.mp4", multiDotVideo.displayName)
    }

    @Test
    fun buildShareSpec_configuresActionSendMimeClipDataPermissionsAndContextFlags() {
        val actSpec = AttachmentShareHelper.buildShareSpec(
            displayName = "产品演示.mp4",
            providerFileName = "cache_0123456789ab_产品演示.mp4",
            rawMime = "*/*",
            isActivityContext = true
        )
        assertEquals(Intent.ACTION_SEND, actSpec.action)
        assertEquals("video/mp4", actSpec.mimeType)
        assertEquals("产品演示.mp4", actSpec.displayName)
        assertEquals("cache_0123456789ab_产品演示.mp4", actSpec.providerFileName)
        assertTrue(actSpec.chooserTitle.contains("产品演示.mp4"))
        assertTrue(actSpec.grantReadPermission)
        assertTrue(actSpec.includeClipData)
        assertFalse("Activity context should not force FLAG_ACTIVITY_NEW_TASK", actSpec.requiresNewTaskFlag)

        val appCtxSpec = AttachmentShareHelper.buildShareSpec(
            displayName = "report.pdf",
            providerFileName = "cache_abcdef123456_report.pdf",
            rawMime = "application/pdf",
            isActivityContext = false
        )
        assertEquals(Intent.ACTION_SEND, appCtxSpec.action)
        assertEquals("application/pdf", appCtxSpec.mimeType)
        assertTrue("Non-Activity context must request FLAG_ACTIVITY_NEW_TASK", appCtxSpec.requiresNewTaskFlag)
    }

    @Test
    fun fileNameAndProviderDisplayName_preservesExtensionsAndStripsCachePrefix() {
        assertEquals(
            "会议录像.mp4",
            AttachmentShareHelper.resolveProviderDisplayName("cache_a1b2c3d4e5f6_会议录像.mp4", null)
        )
        assertEquals(
            "attachment.mp4",
            AttachmentShareHelper.resolveProviderDisplayName("cache_0123456789ab_attachment", "video/mp4")
        )
        assertEquals(
            "jianqiao-v2.4.10.apk",
            AttachmentShareHelper.resolveProviderDisplayName("jianqiao-v2.4.10.apk", null)
        )

        // Sanitizes unsafe characters while keeping extension intact
        val sanitized = AttachmentShareHelper.ensureDisplayNameWithExtension("../dir/demo:1*.mp4", "video/mp4")
        assertFalse(sanitized.contains("/"))
        assertFalse(sanitized.contains(".."))
        assertFalse(sanitized.contains(":"))
        assertTrue(sanitized.endsWith(".mp4"))

        // Does not duplicate existing uppercase extension
        val existingUpper = AttachmentShareHelper.ensureDisplayNameWithExtension("VIDEO_01.MP4", "video/mp4")
        assertEquals("VIDEO_01.MP4", existingUpper)
    }

    @Test
    fun needsShareCopy_avoidsUnnecessaryCopyWhenAlreadyInDownloadsRootWithExtension() {
        assertFalse(
            AttachmentShareHelper.needsShareCopy(
                isInsideDownloadsRoot = true,
                storedFileName = "cache_a1b2c3d4e5f6_demo.mp4",
                resolvedMime = "video/mp4"
            )
        )
        assertTrue(
            AttachmentShareHelper.needsShareCopy(
                isInsideDownloadsRoot = false,
                storedFileName = "demo.mp4",
                resolvedMime = "video/mp4"
            )
        )
        assertTrue(
            AttachmentShareHelper.needsShareCopy(
                isInsideDownloadsRoot = true,
                storedFileName = "cache_a1b2c3d4e5f6_rawclip",
                resolvedMime = "video/mp4"
            )
        )
        assertFalse(
            AttachmentShareHelper.needsShareCopy(
                isInsideDownloadsRoot = true,
                storedFileName = "cache_a1b2c3d4e5f6_rawblob",
                resolvedMime = "*/*"
            )
        )
    }
}
