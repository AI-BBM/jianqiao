package cn.aibbm.jianqiao

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale

/**
 * Unified helper for Android system attachment sharing (ACTION_SEND, WeChat/Android 10+/MIUI compatible)
 * and exporting videos/images to system Gallery (MediaStore) or public Downloads.
 *
 * Pure policy & metadata functions are JVM-testable without Robolectric.
 */
object AttachmentShareHelper {

    private const val GALLERY_SUBFOLDER = "舰桥"
    private val CACHE_PREFIX_REGEX = Regex("^cache_[0-9a-fA-F]{12}_(.+)$")

    enum class GalleryMediaKind(
        val relativeDir: String,
        val displayDirLabel: String,
        val fallbackMime: String
    ) {
        VIDEO("Movies/$GALLERY_SUBFOLDER", "Movies/$GALLERY_SUBFOLDER", "video/mp4"),
        IMAGE("Pictures/$GALLERY_SUBFOLDER", "Pictures/$GALLERY_SUBFOLDER", "image/jpeg"),
        NONE("", "", "*/*")
    }

    data class ShareSpec(
        val action: String,
        val mimeType: String,
        val displayName: String,
        val providerFileName: String,
        val chooserTitle: String,
        val requiresNewTaskFlag: Boolean,
        val grantReadPermission: Boolean,
        val includeClipData: Boolean
    )

    data class GallerySavePlan(
        val mediaKind: GalleryMediaKind,
        val displayName: String,
        val mimeType: String,
        val relativePath: String
    )

    data class MoreMenuSpec(
        val showSaveToGallery: Boolean,
        val showSaveToDownloads: Boolean,
        val showOpenWithOtherApp: Boolean
    )

    data class ExportResult(
        val success: Boolean,
        val message: String
    )

    private val EXT_TO_MIME: Map<String, String> = mapOf(
        // Video
        "mp4" to "video/mp4",
        "m4v" to "video/x-m4v",
        "mov" to "video/quicktime",
        "webm" to "video/webm",
        "mkv" to "video/x-matroska",
        "3gp" to "video/3gpp",
        "3gpp" to "video/3gpp",
        "ts" to "video/mp2t",
        "avi" to "video/x-msvideo",
        // Image
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "png" to "image/png",
        "gif" to "image/gif",
        "webp" to "image/webp",
        "bmp" to "image/bmp",
        "heic" to "image/heic",
        "heif" to "image/heif",
        // Documents & text
        "pdf" to "application/pdf",
        "doc" to "application/msword",
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "xls" to "application/vnd.ms-excel",
        "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "ppt" to "application/vnd.ms-powerpoint",
        "pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "txt" to "text/plain",
        "md" to "text/plain",
        "markdown" to "text/plain",
        "log" to "text/plain",
        "csv" to "text/plain",
        "json" to "text/plain",
        "yaml" to "text/plain",
        "yml" to "text/plain",
        // Audio
        "mp3" to "audio/mpeg",
        "wav" to "audio/wav",
        "m4a" to "audio/mp4",
        "aac" to "audio/aac",
        "ogg" to "audio/ogg",
        // Archives & packages
        "zip" to "application/zip",
        "rar" to "application/vnd.rar",
        "7z" to "application/x-7z-compressed",
        "apk" to "application/vnd.android.package-archive"
    )

    private val MIME_TO_EXT: Map<String, String> = mapOf(
        "video/mp4" to "mp4",
        "video/x-m4v" to "m4v",
        "video/quicktime" to "mov",
        "video/webm" to "webm",
        "video/x-matroska" to "mkv",
        "video/3gpp" to "3gp",
        "video/mp2t" to "ts",
        "video/x-msvideo" to "avi",
        "image/jpeg" to "jpg",
        "image/jpg" to "jpg",
        "image/png" to "png",
        "image/gif" to "gif",
        "image/webp" to "webp",
        "image/bmp" to "bmp",
        "image/heic" to "heic",
        "image/heif" to "heif",
        "application/pdf" to "pdf",
        "application/msword" to "doc",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to "docx",
        "application/vnd.ms-excel" to "xls",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" to "xlsx",
        "application/vnd.ms-powerpoint" to "ppt",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation" to "pptx",
        "text/plain" to "txt",
        "text/markdown" to "md",
        "audio/mpeg" to "mp3",
        "audio/wav" to "wav",
        "audio/mp4" to "m4a",
        "application/zip" to "zip",
        "application/vnd.android.package-archive" to "apk"
    )

    @JvmStatic
    fun normalizeRawMime(rawMime: String?): String {
        if (rawMime.isNullOrBlank()) return ""
        val semi = rawMime.indexOf(';')
        val base = (if (semi >= 0) rawMime.substring(0, semi) else rawMime).trim().lowercase(Locale.ROOT)
        if (base.isEmpty() || base == "*/*" || base == "application/octet-stream") {
            return ""
        }
        return base
    }

    @JvmStatic
    fun resolveShareMimeType(fileName: String?, rawMime: String?): String {
        val ext = DocFormat.extractExtension(fileName)
        if (ext.isNotEmpty()) {
            val mapped = EXT_TO_MIME[ext]
            if (mapped != null) return mapped
        }
        val normalized = normalizeRawMime(rawMime)
        if (normalized.isNotEmpty()) return normalized
        return "*/*"
    }

    @JvmStatic
    fun defaultExtensionForMime(mime: String?): String {
        val normalized = normalizeRawMime(mime)
        if (normalized.isEmpty()) return ""
        MIME_TO_EXT[normalized]?.let { return it }
        return when {
            normalized.startsWith("video/") -> "mp4"
            normalized.startsWith("image/") -> "jpg"
            normalized.startsWith("audio/") -> "mp3"
            normalized.startsWith("text/") -> "txt"
            else -> ""
        }
    }

    @JvmStatic
    fun stripCachePrefix(fileName: String?): String {
        val trimmed = fileName?.trim().orEmpty()
        if (trimmed.isEmpty()) return ""
        val match = CACHE_PREFIX_REGEX.matchEntire(trimmed)
        return if (match != null) match.groupValues[1] else trimmed
    }

    @JvmStatic
    fun ensureDisplayNameWithExtension(rawName: String?, mime: String?): String {
        val stripped = stripCachePrefix(rawName)
        val safe = DocFormat.sanitizeFileName(stripped.ifBlank { "attachment" })
        val existingExt = DocFormat.extractExtension(safe)
        if (existingExt.isNotEmpty()) {
            return safe
        }
        val inferredExt = defaultExtensionForMime(mime)
        if (inferredExt.isEmpty()) {
            return safe
        }
        return "$safe.$inferredExt"
    }

    @JvmStatic
    fun resolveProviderDisplayName(storedFileName: String?, fallbackMime: String? = null): String {
        val raw = storedFileName?.trim().orEmpty()
        if (raw.isEmpty()) {
            return ensureDisplayNameWithExtension("attachment", fallbackMime)
        }
        val stripped = stripCachePrefix(raw)
        val effectiveMime = resolveShareMimeType(stripped, fallbackMime)
        return ensureDisplayNameWithExtension(stripped, effectiveMime)
    }

    @JvmStatic
    fun classifyGalleryMedia(fileName: String?, rawMime: String?): GalleryMediaKind {
        val resolvedMime = resolveShareMimeType(fileName, rawMime)
        return when (DocFormat.detect(fileName, resolvedMime)) {
            DocFormat.KIND_VIDEO -> GalleryMediaKind.VIDEO
            DocFormat.KIND_IMAGE -> GalleryMediaKind.IMAGE
            else -> GalleryMediaKind.NONE
        }
    }

    @JvmStatic
    fun resolveMoreMenuSpec(fileName: String?, rawMime: String?): MoreMenuSpec {
        val kind = classifyGalleryMedia(fileName, rawMime)
        return MoreMenuSpec(
            showSaveToGallery = kind != GalleryMediaKind.NONE,
            showSaveToDownloads = true,
            showOpenWithOtherApp = true
        )
    }

    @JvmStatic
    fun buildGallerySavePlan(fileName: String?, rawMime: String?): GallerySavePlan? {
        val kind = classifyGalleryMedia(fileName, rawMime)
        if (kind == GalleryMediaKind.NONE) return null
        val resolvedMime = resolveShareMimeType(fileName, rawMime).let {
            if (it == "*/*" || it.endsWith("/*")) kind.fallbackMime else it
        }
        val displayName = ensureDisplayNameWithExtension(fileName, resolvedMime)
        return GallerySavePlan(
            mediaKind = kind,
            displayName = displayName,
            mimeType = resolvedMime,
            relativePath = kind.relativeDir
        )
    }

    @JvmStatic
    fun buildShareSpec(
        displayName: String?,
        providerFileName: String,
        rawMime: String?,
        isActivityContext: Boolean
    ): ShareSpec {
        val candidateName = if (!displayName.isNullOrBlank()) displayName else providerFileName
        val resolvedMime = resolveShareMimeType(candidateName, rawMime)
        val safeDisplayName = ensureDisplayNameWithExtension(candidateName, resolvedMime)
        return ShareSpec(
            action = Intent.ACTION_SEND,
            mimeType = resolvedMime,
            displayName = safeDisplayName,
            providerFileName = providerFileName,
            chooserTitle = "分享：$safeDisplayName",
            requiresNewTaskFlag = !isActivityContext,
            grantReadPermission = true,
            includeClipData = true
        )
    }

    @JvmStatic
    fun needsShareCopy(
        isInsideDownloadsRoot: Boolean,
        storedFileName: String?,
        resolvedMime: String?
    ): Boolean {
        if (!isInsideDownloadsRoot) return true
        val existingExt = DocFormat.extractExtension(storedFileName)
        if (existingExt.isNotEmpty()) return false
        return defaultExtensionForMime(resolvedMime).isNotEmpty()
    }

    @JvmStatic
    fun buildShareIntent(spec: ShareSpec, contentUri: Uri): Intent {
        val shareIntent = Intent(spec.action)
        shareIntent.type = spec.mimeType
        shareIntent.putExtra(Intent.EXTRA_STREAM, contentUri)
        shareIntent.putExtra(Intent.EXTRA_SUBJECT, spec.displayName)
        if (spec.includeClipData) {
            shareIntent.clipData = ClipData.newRawUri(spec.displayName, contentUri)
        }
        if (spec.grantReadPermission) {
            shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        if (spec.requiresNewTaskFlag) {
            shareIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return shareIntent
    }

    @JvmStatic
    fun buildShareChooserIntent(spec: ShareSpec, contentUri: Uri): Intent {
        val shareIntent = buildShareIntent(spec, contentUri)
        val chooser = Intent.createChooser(shareIntent, spec.chooserTitle)
        if (spec.includeClipData) {
            chooser.clipData = ClipData.newRawUri(spec.displayName, contentUri)
        }
        if (spec.grantReadPermission) {
            chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        if (spec.requiresNewTaskFlag) {
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return chooser
    }

    @JvmStatic
    fun isFileInsideDownloadsRoot(ctx: Context, file: File): Boolean {
        return try {
            val rootCanon = AttachmentContentProvider.downloadsRoot(ctx).canonicalPath + File.separator
            val fileCanon = file.canonicalPath
            fileCanon.startsWith(rootCanon) && file.isFile
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Ensures the file is readable via AttachmentContentProvider and carries a proper file extension
     * so target apps such as WeChat can recognize video/image/document types accurately.
     * Performs zero-copy when the cached file already satisfies both conditions.
     */
    @JvmStatic
    fun prepareShareableFile(
        ctx: Context,
        srcFile: File,
        displayName: String?,
        rawMime: String?
    ): File? {
        if (!srcFile.isFile) return null
        val resolvedMime = resolveShareMimeType(
            if (!displayName.isNullOrBlank()) displayName else srcFile.name,
            rawMime
        )
        val inside = isFileInsideDownloadsRoot(ctx, srcFile)
        if (!needsShareCopy(inside, srcFile.name, resolvedMime)) {
            return srcFile
        }
        return try {
            val root = AttachmentContentProvider.downloadsRoot(ctx)
            val safeNameWithExt = ensureDisplayNameWithExtension(
                if (!displayName.isNullOrBlank()) displayName else srcFile.name,
                resolvedMime
            )
            val cacheKey = "${srcFile.absolutePath}|${srcFile.length()}|${srcFile.lastModified()}"
            val targetName = DocFormat.cacheFileName(cacheKey, safeNameWithExt)
            val targetFile = File(root, targetName)
            if (targetFile.isFile && targetFile.length() == srcFile.length()) {
                return targetFile
            }
            val partFile = File(root, "$targetName.part")
            FileInputStream(srcFile).use { input ->
                FileOutputStream(partFile).use { output ->
                    val buf = ByteArray(16384)
                    var n: Int
                    while (input.read(buf).also { n = it } > 0) {
                        output.write(buf, 0, n)
                    }
                    output.flush()
                }
            }
            if (targetFile.exists()) {
                targetFile.delete()
            }
            if (!partFile.renameTo(targetFile)) {
                partFile.delete()
                return null
            }
            targetFile
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Launches Android system share chooser for an already prepared file inside downloadsRoot.
     * Must be called on the main thread when starting from an Activity context.
     */
    @JvmStatic
    fun launchPreparedShare(
        ctx: Context,
        preparedFile: File,
        displayName: String?,
        rawMime: String?
    ): ExportResult {
        if (!preparedFile.isFile) {
            return ExportResult(false, "文件尚未就绪，无法分享")
        }
        val spec = buildShareSpec(
            displayName = displayName,
            providerFileName = preparedFile.name,
            rawMime = rawMime,
            isActivityContext = ctx is Activity
        )
        val contentUri = AttachmentContentProvider.uriForFile(spec.providerFileName)
        val chooser = buildShareChooserIntent(spec, contentUri)
        return try {
            ctx.startActivity(chooser)
            ExportResult(true, "")
        } catch (_: ActivityNotFoundException) {
            ExportResult(false, "未找到可接收此文件的分享应用")
        } catch (e: Exception) {
            ExportResult(false, "调起系统分享失败：${e.message ?: "未知异常"}")
        }
    }

    /**
     * Saves a video or image attachment to the Android system gallery via MediaStore.
     * Must be invoked on a background thread.
     */
    @JvmStatic
    fun saveToSystemGallery(
        ctx: Context,
        srcFile: File,
        displayName: String?,
        rawMime: String?
    ): ExportResult {
        if (!srcFile.isFile) {
            return ExportResult(false, "文件尚未就绪，无法保存到相册")
        }
        val plan = buildGallerySavePlan(
            if (!displayName.isNullOrBlank()) displayName else srcFile.name,
            rawMime
        ) ?: return ExportResult(false, "仅支持将视频或图片保存到相册")

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return ExportResult(
                false,
                "当前系统版本（Android 8/9）暂不支持直接写入系统相册，请点击「分享」直接转发"
            )
        }

        val resolver = ctx.contentResolver
        val (collectionUri, values) = when (plan.mediaKind) {
            GalleryMediaKind.VIDEO -> {
                val cv = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, plan.displayName)
                    put(MediaStore.Video.Media.MIME_TYPE, plan.mimeType)
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/$GALLERY_SUBFOLDER")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI to cv
            }
            GalleryMediaKind.IMAGE -> {
                val cv = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, plan.displayName)
                    put(MediaStore.Images.Media.MIME_TYPE, plan.mimeType)
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$GALLERY_SUBFOLDER")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI to cv
            }
            GalleryMediaKind.NONE -> {
                return ExportResult(false, "仅支持将视频或图片保存到相册")
            }
        }

        var insertedUri: Uri? = null
        return try {
            insertedUri = resolver.insert(collectionUri, values)
            if (insertedUri == null) {
                return ExportResult(false, "保存到系统相册失败：无法创建媒体记录")
            }
            FileInputStream(srcFile).use { input ->
                val output = resolver.openOutputStream(insertedUri)
                    ?: throw IllegalStateException("无法打开相册写入流")
                output.use { out ->
                    val buf = ByteArray(16384)
                    var n: Int
                    while (input.read(buf).also { n = it } > 0) {
                        out.write(buf, 0, n)
                    }
                    out.flush()
                }
            }
            val done = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            resolver.update(insertedUri, done, null, null)
            ExportResult(true, "已保存到系统相册（${plan.mediaKind.displayDirLabel}）")
        } catch (e: Exception) {
            if (insertedUri != null) {
                try {
                    resolver.delete(insertedUri, null, null)
                } catch (_: Exception) {}
            }
            ExportResult(false, "保存到系统相册失败：${e.message ?: "写入异常"}")
        }
    }

    /**
     * Saves any attachment to public Download/舰桥 via MediaStore.Downloads (API 29+).
     * Must be invoked on a background thread.
     */
    @JvmStatic
    fun saveToPublicDownloads(
        ctx: Context,
        srcFile: File,
        displayName: String?,
        rawMime: String?
    ): ExportResult {
        if (!srcFile.isFile) {
            return ExportResult(false, "文件尚未就绪，无法保存到下载")
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return ExportResult(
                false,
                "当前系统版本（Android 8/9）暂不支持直接导出到系统下载，请点击「分享」或「其他应用打开」"
            )
        }
        val resolvedMime = resolveShareMimeType(
            if (!displayName.isNullOrBlank()) displayName else srcFile.name,
            rawMime
        )
        val safeName = ensureDisplayNameWithExtension(
            if (!displayName.isNullOrBlank()) displayName else srcFile.name,
            resolvedMime
        )
        val ok = FileDownloader.exportCachedToPublicDownloads(ctx, srcFile, safeName, resolvedMime)
        return if (ok) {
            ExportResult(true, "已保存到系统下载（Download/$GALLERY_SUBFOLDER）")
        } else {
            ExportResult(false, "保存到系统下载失败，请稍后重试")
        }
    }
}
