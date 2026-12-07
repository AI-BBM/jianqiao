package cn.aibbm.jianqiao

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.provider.MediaStore
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Pure JVM-testable helper for multi-pick gallery URI extraction, system Photo Picker policy,
 * safe AttachmentContentProvider routing, camera capture temp naming & cleanup, and EXIF orientation normalization.
 */
object MediaPickerHelper {

    const val CAMERA_ROUTE_PREFIX = "camera"
    const val DEFAULT_STALE_CAMERA_MAX_AGE_MS = 24L * 60L * 60L * 1000L
    const val MAX_EXIF_ROTATE_EDGE_PX = 4096

    // Mirror android.media.ExifInterface constants for JVM unit testing without framework stubs
    const val EXIF_ORIENTATION_NORMAL = 1
    const val EXIF_ORIENTATION_FLIP_HORIZONTAL = 2
    const val EXIF_ORIENTATION_ROTATE_180 = 3
    const val EXIF_ORIENTATION_FLIP_VERTICAL = 4
    const val EXIF_ORIENTATION_TRANSPOSE = 5
    const val EXIF_ORIENTATION_ROTATE_90 = 6
    const val EXIF_ORIENTATION_TRANSVERSE = 7
    const val EXIF_ORIENTATION_ROTATE_270 = 8

    enum class ProviderRouteKind {
        DOWNLOADS,
        CAMERA
    }

    data class ProviderRoute(
        val kind: ProviderRouteKind,
        val fileName: String,
        val writable: Boolean
    )

    data class PickedUriResult(
        val uris: List<String>,
        val totalSelectedCount: Int,
        val truncated: Boolean
    )

    data class PickedAndroidUriResult(
        val uris: List<Uri>,
        val totalSelectedCount: Int,
        val truncated: Boolean
    )

    data class ExifTransform(
        val rotationDegrees: Int,
        val flipHorizontal: Boolean,
        val flipVertical: Boolean
    ) {
        val needsTransform: Boolean
            get() = rotationDegrees != 0 || flipHorizontal || flipVertical
    }

    @JvmStatic
    @JvmOverloads
    fun extractPickedUris(
        dataUri: String?,
        clipUris: List<String?>?,
        maxCount: Int = ChatComposerState.MAX_MULTI_PICK_COUNT
    ): PickedUriResult {
        val effectiveMax = maxCount.coerceAtLeast(1)
        val ordered = LinkedHashSet<String>()
        if (clipUris != null) {
            for (raw in clipUris) {
                val trimmed = raw?.trim().orEmpty()
                if (trimmed.isNotEmpty()) {
                    ordered.add(trimmed)
                }
            }
        }
        val fallback = dataUri?.trim().orEmpty()
        if (fallback.isNotEmpty()) {
            ordered.add(fallback)
        }
        val all = ArrayList(ordered)
        val truncated = all.size > effectiveMax
        val bounded = if (truncated) all.subList(0, effectiveMax).toList() else all
        return PickedUriResult(
            uris = bounded,
            totalSelectedCount = all.size,
            truncated = truncated
        )
    }

    @JvmStatic
    @JvmOverloads
    fun extractUrisFromResultIntent(
        data: Intent?,
        maxCount: Int = ChatComposerState.MAX_MULTI_PICK_COUNT
    ): PickedAndroidUriResult {
        if (data == null) {
            return PickedAndroidUriResult(emptyList(), 0, false)
        }
        val effectiveMax = maxCount.coerceAtLeast(1)
        val ordered = LinkedHashMap<String, Uri>()

        val clip: ClipData? = data.clipData
        if (clip != null) {
            for (i in 0 until clip.itemCount) {
                val itemUri = clip.getItemAt(i)?.uri ?: continue
                val key = itemUri.toString().trim()
                if (key.isNotEmpty() && !ordered.containsKey(key)) {
                    ordered[key] = itemUri
                }
            }
        }
        val singleUri = data.data
        if (singleUri != null) {
            val key = singleUri.toString().trim()
            if (key.isNotEmpty() && !ordered.containsKey(key)) {
                ordered[key] = singleUri
            }
        }

        val all = ArrayList(ordered.values)
        val truncated = all.size > effectiveMax
        val bounded = if (truncated) all.subList(0, effectiveMax).toList() else all
        return PickedAndroidUriResult(
            uris = bounded,
            totalSelectedCount = all.size,
            truncated = truncated
        )
    }

    @JvmStatic
    fun shouldUseAndroidPhotoPicker(sdkInt: Int): Boolean {
        return sdkInt >= 33
    }

    @JvmStatic
    fun computePhotoPickerMaxLimit(desiredMax: Int, platformMaxLimit: Int): Int {
        val safeDesired = desiredMax.coerceAtLeast(1)
        if (platformMaxLimit <= 0) {
            return safeDesired
        }
        return minOf(safeDesired, platformMaxLimit).coerceAtLeast(1)
    }

    @JvmStatic
    fun buildPhotoPickerIntent(platformMaxLimit: Int): Intent {
        val maxLimit = computePhotoPickerMaxLimit(ChatComposerState.MAX_MULTI_PICK_COUNT, platformMaxLimit)
        return Intent(MediaStore.ACTION_PICK_IMAGES).apply {
            type = "image/*"
            putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, maxLimit)
        }
    }

    @JvmStatic
    fun buildLegacyGalleryMultiPickIntent(): Intent {
        return Intent(Intent.ACTION_GET_CONTENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
    }

    @JvmStatic
    fun isValidSafeFileName(name: String?): Boolean {
        if (name == null) return false
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed == "." || trimmed == "..") return false
        if (trimmed.contains("..") || trimmed.contains("/") || trimmed.contains("\\") || trimmed.contains('\u0000')) {
            return false
        }
        return true
    }

    @JvmStatic
    fun formatCameraDisplayName(nowMs: Long = System.currentTimeMillis()): String {
        val fmt = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
        return "IMG_${fmt.format(Date(nowMs))}.jpg"
    }

    @JvmStatic
    @JvmOverloads
    fun generateCameraTempFileName(
        nowMs: Long = System.currentTimeMillis(),
        uniqueSuffix: String = UUID.randomUUID().toString().replace("-", "").substring(0, 8)
    ): String {
        val fmt = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
        val cleanSuffix = uniqueSuffix.replace(Regex("[^a-zA-Z0-9_-]"), "")
        return if (cleanSuffix.isEmpty()) {
            "IMG_${fmt.format(Date(nowMs))}.jpg"
        } else {
            "IMG_${fmt.format(Date(nowMs))}_${cleanSuffix}.jpg"
        }
    }

    @JvmStatic
    fun parseProviderRoute(pathSegments: List<String>?): ProviderRoute? {
        if (pathSegments == null || pathSegments.isEmpty()) return null
        return when (pathSegments.size) {
            1 -> {
                val seg = pathSegments[0]
                if (!isValidSafeFileName(seg)) null
                else ProviderRoute(ProviderRouteKind.DOWNLOADS, seg, writable = false)
            }
            2 -> {
                val prefix = pathSegments[0]
                val seg = pathSegments[1]
                if (prefix != CAMERA_ROUTE_PREFIX || !isValidSafeFileName(seg)) null
                else ProviderRoute(ProviderRouteKind.CAMERA, seg, writable = true)
            }
            else -> null
        }
    }

    @JvmStatic
    fun isWriteMode(mode: String?): Boolean {
        if (mode.isNullOrBlank()) return false
        val lower = mode.lowercase(Locale.ROOT)
        return lower.contains('w') || lower.contains('t') || lower.contains('a')
    }

    @JvmStatic
    fun resolveSafeChildFile(rootDir: File?, fileName: String?, requireExistingFile: Boolean): File? {
        if (rootDir == null || !isValidSafeFileName(fileName)) return null
        val target = File(rootDir, fileName!!)
        return try {
            val rootCanon = rootDir.canonicalPath + File.separator
            val targetCanon = target.canonicalPath
            if (!targetCanon.startsWith(rootCanon)) {
                null
            } else if (requireExistingFile && !target.isFile) {
                null
            } else {
                target
            }
        } catch (_: IOException) {
            null
        }
    }

    @JvmStatic
    @JvmOverloads
    fun cleanupStaleCameraCaptures(
        dir: File?,
        nowMs: Long = System.currentTimeMillis(),
        maxAgeMs: Long = DEFAULT_STALE_CAMERA_MAX_AGE_MS
    ): Int {
        if (dir == null || !dir.isDirectory) return 0
        val files = dir.listFiles() ?: return 0
        var deleted = 0
        for (f in files) {
            if (f != null && f.isFile) {
                val age = nowMs - f.lastModified()
                if (age >= maxAgeMs) {
                    if (f.delete()) {
                        deleted++
                    }
                }
            }
        }
        return deleted
    }

    @JvmStatic
    fun resolveExifTransform(exifOrientation: Int): ExifTransform {
        return when (exifOrientation) {
            EXIF_ORIENTATION_FLIP_HORIZONTAL -> ExifTransform(0, flipHorizontal = true, flipVertical = false)
            EXIF_ORIENTATION_ROTATE_180 -> ExifTransform(180, flipHorizontal = false, flipVertical = false)
            EXIF_ORIENTATION_FLIP_VERTICAL -> ExifTransform(0, flipHorizontal = false, flipVertical = true)
            EXIF_ORIENTATION_TRANSPOSE -> ExifTransform(90, flipHorizontal = true, flipVertical = false)
            EXIF_ORIENTATION_ROTATE_90 -> ExifTransform(90, flipHorizontal = false, flipVertical = false)
            EXIF_ORIENTATION_TRANSVERSE -> ExifTransform(270, flipHorizontal = true, flipVertical = false)
            EXIF_ORIENTATION_ROTATE_270 -> ExifTransform(270, flipHorizontal = false, flipVertical = false)
            else -> ExifTransform(0, flipHorizontal = false, flipVertical = false)
        }
    }

    @JvmStatic
    @JvmOverloads
    fun computeDecodeSampleSize(
        width: Int,
        height: Int,
        maxEdgePx: Int = MAX_EXIF_ROTATE_EDGE_PX
    ): Int {
        val safeMax = maxEdgePx.coerceAtLeast(256)
        val longest = maxOf(width, height)
        if (longest <= safeMax) return 1
        var sample = 1
        while (longest / sample > safeMax) {
            sample *= 2
        }
        return sample
    }

    @JvmStatic
    fun formatMultiPickLimitNotice(maxCount: Int): String {
        val n = maxCount.coerceAtLeast(1)
        return "单次最多选择 $n 张图片，已自动选取前 $n 张"
    }

    @JvmStatic
    fun formatBatchSkipNotice(skippedCount: Int, succeededCount: Int): String {
        if (succeededCount <= 0) {
            return "无法读取所选图片，请重新选择"
        }
        return "已跳过 $skippedCount 张无法读取的图片"
    }

    /**
     * Reads EXIF orientation from a captured camera JPEG file, normalizes pixel orientation if needed,
     * and writes the final JPEG directly into the LocalCacheDb outbox directory.
     */
    @JvmStatic
    @Throws(IOException::class)
    fun stageCameraCaptureWithExifFix(
        ctx: Context,
        captureFile: File,
        localId: String,
        displayName: String
    ): File {
        if (!captureFile.isFile || captureFile.length() <= 0L) {
            throw IOException("拍摄照片文件无效")
        }

        val orientation = try {
            ExifInterface(captureFile.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                EXIF_ORIENTATION_NORMAL
            )
        } catch (_: Throwable) {
            EXIF_ORIENTATION_NORMAL
        }

        val transform = resolveExifTransform(orientation)
        if (!transform.needsTransform) {
            FileInputStream(captureFile).use { fis ->
                return LocalCacheDb.stageOutboxAttachment(ctx, localId, displayName, fis)
            }
        }

        var decoded: Bitmap? = null
        var rotated: Bitmap? = null
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(captureFile.absolutePath, bounds)
            val sampleSize = computeDecodeSampleSize(bounds.outWidth, bounds.outHeight, MAX_EXIF_ROTATE_EDGE_PX)

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            decoded = BitmapFactory.decodeFile(captureFile.absolutePath, decodeOpts)
            if (decoded != null) {
                val matrix = Matrix()
                if (transform.rotationDegrees != 0) {
                    matrix.postRotate(transform.rotationDegrees.toFloat())
                }
                if (transform.flipHorizontal || transform.flipVertical) {
                    matrix.postScale(
                        if (transform.flipHorizontal) -1f else 1f,
                        if (transform.flipVertical) -1f else 1f
                    )
                }
                rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
                val outTarget = LocalCacheDb.stageOutboxAttachment(
                    ctx,
                    localId,
                    displayName,
                    ByteArrayInputStream(ByteArray(0))
                )
                FileOutputStream(outTarget).use { fos ->
                    if (!rotated.compress(Bitmap.CompressFormat.JPEG, 92, fos)) {
                        throw IOException("保存照片失败")
                    }
                    fos.flush()
                }
                return outTarget
            }
        } catch (_: Throwable) {
            // Fall back to raw captured JPEG bytes if bitmap decode/rotate hits OOM or codec issue
        } finally {
            if (rotated != null && rotated !== decoded && !rotated.isRecycled) {
                rotated.recycle()
            }
            if (decoded != null && !decoded.isRecycled) {
                decoded.recycle()
            }
        }

        FileInputStream(captureFile).use { fis ->
            return LocalCacheDb.stageOutboxAttachment(ctx, localId, displayName, fis)
        }
    }

    @JvmStatic
    @Throws(IOException::class)
    fun stageBitmapToOutbox(
        ctx: Context,
        bitmap: Bitmap,
        localId: String,
        displayName: String
    ): File {
        val baos = ByteArrayOutputStream()
        if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 92, baos)) {
            throw IOException("保存拍摄图片失败")
        }
        ByteArrayInputStream(baos.toByteArray()).use { bais ->
            return LocalCacheDb.stageOutboxAttachment(ctx, localId, displayName, bais)
        }
    }
}
