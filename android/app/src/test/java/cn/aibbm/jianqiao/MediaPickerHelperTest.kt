package cn.aibbm.jianqiao

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Modifier
import java.nio.file.Files
import java.util.Calendar
import java.util.TimeZone

class MediaPickerHelperTest {

    @Test
    fun extractPickedUris_singleDataUriAndEmptyInputs() {
        val empty = MediaPickerHelper.extractPickedUris(null, null)
        assertTrue(empty.uris.isEmpty())
        assertEquals(0, empty.totalSelectedCount)
        assertFalse(empty.truncated)

        val blanks = MediaPickerHelper.extractPickedUris("   ", listOf(null, "", "  "))
        assertTrue(blanks.uris.isEmpty())
        assertEquals(0, blanks.totalSelectedCount)
        assertFalse(blanks.truncated)

        val single = MediaPickerHelper.extractPickedUris("content://media/external/images/media/101", null)
        assertEquals(listOf("content://media/external/images/media/101"), single.uris)
        assertEquals(1, single.totalSelectedCount)
        assertFalse(single.truncated)
    }

    @Test
    fun extractPickedUris_clipUrisAndMergeDedupPreserveSelectionOrder() {
        val clips = listOf(
            "content://media/1",
            "content://media/2",
            "content://media/1",
            null,
            "  ",
            "content://media/3"
        )
        val merged = MediaPickerHelper.extractPickedUris("content://media/2", clips)
        assertEquals(
            listOf("content://media/1", "content://media/2", "content://media/3"),
            merged.uris
        )
        assertEquals(3, merged.totalSelectedCount)
        assertFalse(merged.truncated)

        val mergedWithDistinctData = MediaPickerHelper.extractPickedUris("content://media/4", clips)
        assertEquals(
            listOf("content://media/1", "content://media/2", "content://media/3", "content://media/4"),
            mergedWithDistinctData.uris
        )
        assertEquals(4, mergedWithDistinctData.totalSelectedCount)
        assertFalse(mergedWithDistinctData.truncated)
    }

    @Test
    fun extractPickedUris_truncatesAtMaxNineAndFlagsTruncated() {
        val twelve = (1..12).map { "content://media/img/$it" }
        val res = MediaPickerHelper.extractPickedUris(null, twelve)
        assertEquals(ChatComposerState.MAX_MULTI_PICK_COUNT, res.uris.size)
        assertEquals(9, res.uris.size)
        assertEquals(12, res.totalSelectedCount)
        assertTrue(res.truncated)
        assertEquals("content://media/img/1", res.uris.first())
        assertEquals("content://media/img/9", res.uris.last())

        val exactNine = (1..9).map { "content://media/img/$it" }
        val exactRes = MediaPickerHelper.extractPickedUris(null, exactNine)
        assertEquals(9, exactRes.uris.size)
        assertEquals(9, exactRes.totalSelectedCount)
        assertFalse(exactRes.truncated)
    }

    @Test
    fun photoPickerPolicyAndLimitClamping() {
        assertFalse(MediaPickerHelper.shouldUseAndroidPhotoPicker(26))
        assertFalse(MediaPickerHelper.shouldUseAndroidPhotoPicker(32))
        assertTrue(MediaPickerHelper.shouldUseAndroidPhotoPicker(33))
        assertTrue(MediaPickerHelper.shouldUseAndroidPhotoPicker(34))

        assertEquals(9, MediaPickerHelper.computePhotoPickerMaxLimit(9, 100))
        assertEquals(5, MediaPickerHelper.computePhotoPickerMaxLimit(9, 5))
        assertEquals(9, MediaPickerHelper.computePhotoPickerMaxLimit(9, 0))
        assertEquals(1, MediaPickerHelper.computePhotoPickerMaxLimit(0, 10))
    }

    @Test
    fun cameraFileNameFormattingAndSafetyValidation() {
        val cal = Calendar.getInstance(TimeZone.getDefault()).apply {
            set(2026, Calendar.DECEMBER, 7, 11, 38, 42)
            set(Calendar.MILLISECOND, 0)
        }
        val displayName = MediaPickerHelper.formatCameraDisplayName(cal.timeInMillis)
        assertEquals("IMG_20261207_113842.jpg", displayName)
        assertTrue(MediaPickerHelper.isValidSafeFileName(displayName))

        val tempName = MediaPickerHelper.generateCameraTempFileName(cal.timeInMillis, "a1b2")
        assertEquals("IMG_20261207_113842_a1b2.jpg", tempName)
        assertTrue(MediaPickerHelper.isValidSafeFileName(tempName))

        val autoTemp = MediaPickerHelper.generateCameraTempFileName(cal.timeInMillis)
        assertTrue(autoTemp.startsWith("IMG_20261207_113842_"))
        assertTrue(autoTemp.endsWith(".jpg"))
        assertTrue(MediaPickerHelper.isValidSafeFileName(autoTemp))

        // Path traversal & invalid names rejected
        assertFalse(MediaPickerHelper.isValidSafeFileName(null))
        assertFalse(MediaPickerHelper.isValidSafeFileName(""))
        assertFalse(MediaPickerHelper.isValidSafeFileName("   "))
        assertFalse(MediaPickerHelper.isValidSafeFileName("."))
        assertFalse(MediaPickerHelper.isValidSafeFileName(".."))
        assertFalse(MediaPickerHelper.isValidSafeFileName("../secret.jpg"))
        assertFalse(MediaPickerHelper.isValidSafeFileName("a/b.jpg"))
        assertFalse(MediaPickerHelper.isValidSafeFileName("a\\b.jpg"))
        assertFalse(MediaPickerHelper.isValidSafeFileName("foo..bar.jpg"))
        assertFalse(MediaPickerHelper.isValidSafeFileName("bad\u0000name.jpg"))
    }

    @Test
    fun providerRoutingDistinguishesDownloadsReadOnlyAndCameraWritable() {
        val dl = MediaPickerHelper.parseProviderRoute(listOf("report.pdf"))
        assertNotNull(dl)
        assertEquals(MediaPickerHelper.ProviderRouteKind.DOWNLOADS, dl!!.kind)
        assertEquals("report.pdf", dl.fileName)
        assertFalse(dl.writable)

        val cam = MediaPickerHelper.parseProviderRoute(listOf("camera", "IMG_20261207_113842_abcd.jpg"))
        assertNotNull(cam)
        assertEquals(MediaPickerHelper.ProviderRouteKind.CAMERA, cam!!.kind)
        assertEquals("IMG_20261207_113842_abcd.jpg", cam.fileName)
        assertTrue(cam.writable)

        // Invalid routes rejected
        assertNull(MediaPickerHelper.parseProviderRoute(null))
        assertNull(MediaPickerHelper.parseProviderRoute(emptyList()))
        assertNull(MediaPickerHelper.parseProviderRoute(listOf("../evil.pdf")))
        assertNull(MediaPickerHelper.parseProviderRoute(listOf("other", "photo.jpg")))
        assertNull(MediaPickerHelper.parseProviderRoute(listOf("camera", "../escape.jpg")))
        assertNull(MediaPickerHelper.parseProviderRoute(listOf("camera", "sub", "photo.jpg")))
        assertNull(MediaPickerHelper.parseProviderRoute(listOf("camera", "a\\b.jpg")))

        // Write mode detection
        assertFalse(MediaPickerHelper.isWriteMode(null))
        assertFalse(MediaPickerHelper.isWriteMode(""))
        assertFalse(MediaPickerHelper.isWriteMode("r"))
        assertTrue(MediaPickerHelper.isWriteMode("w"))
        assertTrue(MediaPickerHelper.isWriteMode("wt"))
        assertTrue(MediaPickerHelper.isWriteMode("rw"))
        assertTrue(MediaPickerHelper.isWriteMode("rwt"))
        assertTrue(MediaPickerHelper.isWriteMode("wa"))
    }

    @Test
    fun resolveSafeChildFileAndStaleCleanup() {
        val root = Files.createTempDirectory("jq_camera_test").toFile()
        try {
            val existing = File(root, "existing.jpg")
            existing.writeBytes(byteArrayOf(1, 2, 3))

            val resolvedExisting = MediaPickerHelper.resolveSafeChildFile(root, "existing.jpg", true)
            assertNotNull(resolvedExisting)
            assertEquals(existing.canonicalPath, resolvedExisting!!.canonicalPath)

            // Non-existing allowed when requireExistingFile = false (camera write), rejected when true (downloads read)
            assertNull(MediaPickerHelper.resolveSafeChildFile(root, "new_capture.jpg", true))
            val resolvedNew = MediaPickerHelper.resolveSafeChildFile(root, "new_capture.jpg", false)
            assertNotNull(resolvedNew)
            assertEquals("new_capture.jpg", resolvedNew!!.name)

            // Path traversal blocked
            assertNull(MediaPickerHelper.resolveSafeChildFile(root, "../outside.jpg", false))
            assertNull(MediaPickerHelper.resolveSafeChildFile(root, "sub/file.jpg", false))

            // Stale cleanup: delete files >= 24h old, keep fresh ones
            val nowMs = 1_800_000_000_000L
            val staleFile = File(root, "stale.jpg")
            staleFile.writeBytes(byteArrayOf(9))
            staleFile.setLastModified(nowMs - 25L * 60L * 60L * 1000L)

            val freshFile = File(root, "fresh.jpg")
            freshFile.writeBytes(byteArrayOf(8))
            freshFile.setLastModified(nowMs - 2L * 60L * 60L * 1000L)

            existing.setLastModified(nowMs - 1L * 60L * 60L * 1000L)

            val deleted = MediaPickerHelper.cleanupStaleCameraCaptures(root, nowMs)
            assertEquals(1, deleted)
            assertFalse(staleFile.exists())
            assertTrue(freshFile.exists())
            assertTrue(existing.exists())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun exifOrientationMappingCoversAllRotationsAndFlips() {
        val normal = MediaPickerHelper.resolveExifTransform(MediaPickerHelper.EXIF_ORIENTATION_NORMAL)
        assertEquals(0, normal.rotationDegrees)
        assertFalse(normal.flipHorizontal)
        assertFalse(normal.flipVertical)
        assertFalse(normal.needsTransform)

        val undefined = MediaPickerHelper.resolveExifTransform(0)
        assertFalse(undefined.needsTransform)

        val r90 = MediaPickerHelper.resolveExifTransform(MediaPickerHelper.EXIF_ORIENTATION_ROTATE_90)
        assertEquals(90, r90.rotationDegrees)
        assertFalse(r90.flipHorizontal)
        assertFalse(r90.flipVertical)
        assertTrue(r90.needsTransform)

        val r180 = MediaPickerHelper.resolveExifTransform(MediaPickerHelper.EXIF_ORIENTATION_ROTATE_180)
        assertEquals(180, r180.rotationDegrees)
        assertTrue(r180.needsTransform)

        val r270 = MediaPickerHelper.resolveExifTransform(MediaPickerHelper.EXIF_ORIENTATION_ROTATE_270)
        assertEquals(270, r270.rotationDegrees)
        assertTrue(r270.needsTransform)

        val flipH = MediaPickerHelper.resolveExifTransform(MediaPickerHelper.EXIF_ORIENTATION_FLIP_HORIZONTAL)
        assertEquals(0, flipH.rotationDegrees)
        assertTrue(flipH.flipHorizontal)
        assertFalse(flipH.flipVertical)
        assertTrue(flipH.needsTransform)

        val flipV = MediaPickerHelper.resolveExifTransform(MediaPickerHelper.EXIF_ORIENTATION_FLIP_VERTICAL)
        assertEquals(0, flipV.rotationDegrees)
        assertFalse(flipV.flipHorizontal)
        assertTrue(flipV.flipVertical)
        assertTrue(flipV.needsTransform)

        val transpose = MediaPickerHelper.resolveExifTransform(MediaPickerHelper.EXIF_ORIENTATION_TRANSPOSE)
        assertEquals(90, transpose.rotationDegrees)
        assertTrue(transpose.flipHorizontal)
        assertTrue(transpose.needsTransform)

        val transverse = MediaPickerHelper.resolveExifTransform(MediaPickerHelper.EXIF_ORIENTATION_TRANSVERSE)
        assertEquals(270, transverse.rotationDegrees)
        assertTrue(transverse.flipHorizontal)
        assertTrue(transverse.needsTransform)
    }

    @Test
    fun decodeSampleSizeAndNoticeFormatting() {
        assertEquals(1, MediaPickerHelper.computeDecodeSampleSize(1920, 1080, 4096))
        assertEquals(1, MediaPickerHelper.computeDecodeSampleSize(4096, 3072, 4096))
        assertEquals(2, MediaPickerHelper.computeDecodeSampleSize(8192, 6144, 4096))
        assertEquals(4, MediaPickerHelper.computeDecodeSampleSize(12000, 9000, 4096))

        assertEquals(
            "单次最多选择 9 张图片，已自动选取前 9 张",
            MediaPickerHelper.formatMultiPickLimitNotice(9)
        )
        assertEquals(
            "已跳过 2 张无法读取的图片",
            MediaPickerHelper.formatBatchSkipNotice(2, 3)
        )
        assertEquals(
            "无法读取所选图片，请重新选择",
            MediaPickerHelper.formatBatchSkipNotice(2, 0)
        )
    }

    @Test
    fun activityRequestCodes_mainActivityAndAppUpdaterHaveZeroCollisions() {
        val namedCodes = listOf(
            "MainActivity.REQ_PICK_FILE" to MainActivity.REQ_PICK_FILE,
            "MainActivity.REQ_NOTIF_PERMISSION" to MainActivity.REQ_NOTIF_PERMISSION,
            "AppUpdater.REQ_UNKNOWN_APP_SOURCES" to AppUpdater.REQ_UNKNOWN_APP_SOURCES,
            "MainActivity.REQ_CAMERA_CAPTURE" to MainActivity.REQ_CAMERA_CAPTURE,
            "MainActivity.REQ_CAMERA_PERMISSION" to MainActivity.REQ_CAMERA_PERMISSION,
            "MainActivity.REQ_PICK_IMAGE_MULTI" to MainActivity.REQ_PICK_IMAGE_MULTI
        )
        assertEquals(1006, MainActivity.REQ_PICK_IMAGE_MULTI)
        assertNotEquals(
            "REQ_PICK_IMAGE_MULTI must not collide with AppUpdater.REQ_UNKNOWN_APP_SOURCES",
            AppUpdater.REQ_UNKNOWN_APP_SOURCES,
            MainActivity.REQ_PICK_IMAGE_MULTI
        )
        assertEquals(
            "Expected all named MainActivity & AppUpdater REQ_* codes to be pairwise distinct: $namedCodes",
            namedCodes.size,
            namedCodes.map { it.second }.toSet().size
        )

        // Reflection guard: ensure any future REQ_* static int constants added to MainActivity or AppUpdater also stay unique
        val reflected = mutableListOf<Pair<String, Int>>()
        for (clazz in listOf(MainActivity::class.java, AppUpdater::class.java)) {
            for (field in clazz.declaredFields) {
                val mods = field.modifiers
                if (Modifier.isStatic(mods) && field.type == Int::class.javaPrimitiveType && field.name.startsWith("REQ_")) {
                    field.isAccessible = true
                    reflected.add("${clazz.simpleName}.${field.name}" to field.getInt(null))
                }
            }
        }
        assertTrue("Expected at least 6 REQ_* constants across MainActivity & AppUpdater, got $reflected", reflected.size >= 6)
        assertEquals(
            "Duplicate REQ_* request code detected across MainActivity & AppUpdater: $reflected",
            reflected.size,
            reflected.map { it.second }.toSet().size
        )
    }
}
