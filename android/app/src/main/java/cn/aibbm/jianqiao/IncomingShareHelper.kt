package cn.aibbm.jianqiao

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * Helper for receiving external system shares & "Open with other app" file intents
 * (WeChat, Gallery, File Manager, WPS -> Jianqiao target room).
 *
 * Pure parsing, filename sanitization, room filtering, and summary formatting are JVM-testable.
 */
object IncomingShareHelper {

    const val MAX_SHARE_FILES = 9
    private const val STAGING_DIR_NAME = "incoming_share"
    private const val DEFAULT_STALE_MAX_AGE_MS = 24L * 60L * 60L * 1000L

    data class RawShareRequest(
        val action: String,
        val mimeType: String,
        val uriStrings: List<String>,
        val sharedText: String,
        val truncatedByLimit: Boolean = false
    ) {
        fun isEmpty(): Boolean = uriStrings.isEmpty() && sharedText.isEmpty()
    }

    data class StagedShareFile(
        val file: File,
        val displayName: String,
        val mimeType: String,
        val sizeBytes: Long
    )

    data class StagedSharePayload(
        val files: List<StagedShareFile>,
        val sharedText: String,
        val skippedCount: Int = 0,
        val truncatedByLimit: Boolean = false
    ) {
        fun isEmpty(): Boolean = files.isEmpty() && sharedText.isEmpty()
        fun totalSendItemCount(): Int = files.size + (if (sharedText.isNotEmpty()) 1 else 0)
    }

    data class ShareSummary(
        val title: String,
        val subtitle: String,
        val confirmTargetDescription: String
    )

    @JvmStatic
    fun isFileViewScheme(uriString: String?): Boolean {
        val clean = uriString?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return clean.startsWith("content://") || clean.startsWith("file://")
    }

    @JvmStatic
    fun parseRawShareSpec(
        action: String?,
        mimeType: String?,
        dataUri: String?,
        streamUris: List<String?>?,
        clipUris: List<String?>?,
        extraText: String?,
        extraSubject: String?
    ): RawShareRequest? {
        val act = action?.trim().orEmpty()
        if (act.isEmpty()) return null

        val cleanMime = mimeType?.trim().orEmpty()
        val deduped = LinkedHashSet<String>()

        when (act) {
            Intent.ACTION_VIEW -> {
                val d = dataUri?.trim().orEmpty()
                if (!isFileViewScheme(d)) {
                    return null
                }
                deduped.add(d)
                return RawShareRequest(
                    action = act,
                    mimeType = cleanMime,
                    uriStrings = ArrayList(deduped),
                    sharedText = "",
                    truncatedByLimit = false
                )
            }
            Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE -> {
                if (streamUris != null) {
                    for (u in streamUris) {
                        val s = u?.trim().orEmpty()
                        if (s.isNotEmpty()) deduped.add(s)
                    }
                }
                if (clipUris != null) {
                    for (u in clipUris) {
                        val s = u?.trim().orEmpty()
                        if (s.isNotEmpty()) deduped.add(s)
                    }
                }

                val textBody = extraText?.trim().orEmpty()
                val subject = extraSubject?.trim().orEmpty()
                val effectiveText = when {
                    textBody.isNotEmpty() -> textBody
                    deduped.isEmpty() && subject.isNotEmpty() -> subject
                    else -> ""
                }

                if (deduped.isEmpty() && effectiveText.isEmpty()) {
                    return null
                }

                val allUris = ArrayList(deduped)
                val truncated = allUris.size > MAX_SHARE_FILES
                val bounded = if (truncated) allUris.subList(0, MAX_SHARE_FILES).toList() else allUris

                return RawShareRequest(
                    action = act,
                    mimeType = cleanMime,
                    uriStrings = bounded,
                    sharedText = effectiveText,
                    truncatedByLimit = truncated
                )
            }
            else -> return null
        }
    }

    @JvmStatic
    @JvmOverloads
    fun resolveIncomingFileName(
        displayName: String?,
        uriLastSegment: String?,
        mimeType: String?,
        fallbackIndex: Int = 1
    ): String {
        val rawCandidate = when {
            !displayName.isNullOrBlank() -> displayName.trim()
            !uriLastSegment.isNullOrBlank() -> uriLastSegment.trim()
            else -> "shared_${if (fallbackIndex > 0) fallbackIndex else 1}"
        }
        val safeBase = DocFormat.sanitizeFileName(rawCandidate)
        val effectiveBase = if (safeBase.isEmpty() || safeBase == "file") {
            "shared_${if (fallbackIndex > 0) fallbackIndex else 1}"
        } else {
            safeBase
        }
        val resolvedMime = AttachmentShareHelper.resolveShareMimeType(effectiveBase, mimeType)
        return AttachmentShareHelper.ensureDisplayNameWithExtension(effectiveBase, resolvedMime)
    }

    @JvmStatic
    fun filterTargetRooms(
        rooms: List<Models.RoomInfo?>?,
        pinnedOrder: List<String>?,
        rawQuery: String?
    ): List<Models.RoomInfo> {
        return RoomListSortHelper.filterAndSortRooms(rooms, pinnedOrder, rawQuery)
    }

    @JvmStatic
    fun formatShareSummary(files: List<StagedShareFile>?, sharedText: String?): ShareSummary {
        val list = files.orEmpty()
        val text = sharedText?.trim().orEmpty()

        if (list.size == 1 && text.isEmpty()) {
            val f = list[0]
            val sizeLabel = Models.formatFileSize(f.sizeBytes)
            val ext = DocFormat.extractExtension(f.displayName).uppercase(Locale.ROOT)
            val typeTag = if (ext.isNotEmpty()) "$ext 文件" else "文件"
            val sub = if (sizeLabel.isNotEmpty()) "$sizeLabel · $typeTag" else typeTag
            val desc = if (sizeLabel.isNotEmpty()) "「${f.displayName} ($sizeLabel)」" else "「${f.displayName}」"
            return ShareSummary(
                title = f.displayName,
                subtitle = sub,
                confirmTargetDescription = desc
            )
        }

        if (list.isNotEmpty()) {
            var totalBytes = 0L
            for (f in list) {
                totalBytes += f.sizeBytes.coerceAtLeast(0L)
            }
            val sizeLabel = Models.formatFileSize(totalBytes)
            val previewNames = list.take(2).joinToString("、") { it.displayName }
            val extraSuffix = if (list.size > 2) " 等 ${list.size} 个文件" else ""
            val textNote = if (text.isNotEmpty()) " + 附带文字" else ""
            val title = if (list.size == 1) "${list[0].displayName} + 文字" else "共 ${list.size} 个文件$textNote"
            val sub = buildString {
                if (sizeLabel.isNotEmpty()) {
                    append(sizeLabel).append(" · ")
                }
                append(previewNames).append(extraSuffix)
            }
            val desc = buildString {
                if (list.size == 1) {
                    append("「").append(list[0].displayName).append("」及附带文字")
                } else {
                    append("共 ").append(list.size).append(" 个文件")
                    if (sizeLabel.isNotEmpty()) append("（总计 ").append(sizeLabel).append("）")
                    if (text.isNotEmpty()) append("及附带文字")
                }
            }
            return ShareSummary(
                title = title,
                subtitle = sub,
                confirmTargetDescription = desc
            )
        }

        val snippet = text.replace('\r', ' ').replace('\n', ' ').trim()
        val shortSnippet = if (snippet.length > 60) "${snippet.substring(0, 60)}…" else snippet
        val confirmSnippet = if (snippet.length > 36) "${snippet.substring(0, 36)}…" else snippet
        return ShareSummary(
            title = "共享文本",
            subtitle = shortSnippet,
            confirmTargetDescription = "文本「$confirmSnippet」"
        )
    }

    @JvmStatic
    fun buildConfirmMessage(summary: ShareSummary, roomName: String?): String {
        val target = roomName?.trim().orEmpty().ifEmpty { "该聊天室" }
        return "确认发送${summary.confirmTargetDescription}到「$target」？"
    }

    @Suppress("DEPRECATION")
    @JvmStatic
    fun extractFromIntent(intent: Intent?): RawShareRequest? {
        if (intent == null) return null
        val action = intent.action ?: return null
        val streamUris = ArrayList<String?>()

        if (Intent.ACTION_SEND == action) {
            val single: Uri? = if (Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            if (single != null) {
                streamUris.add(single.toString())
            }
        } else if (Intent.ACTION_SEND_MULTIPLE == action) {
            val list: ArrayList<Uri>? = if (Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
            }
            if (list != null) {
                for (u in list) {
                    streamUris.add(u.toString())
                }
            }
        }

        val clipUris = ArrayList<String?>()
        val clip = intent.clipData
        if (clip != null) {
            for (i in 0 until clip.itemCount) {
                val u = clip.getItemAt(i)?.uri
                if (u != null) {
                    clipUris.add(u.toString())
                }
            }
        }

        val extraText = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
        val extraSubject = intent.getStringExtra(Intent.EXTRA_SUBJECT)
        val dataStr = intent.dataString

        return parseRawShareSpec(
            action = action,
            mimeType = intent.type,
            dataUri = dataStr,
            streamUris = streamUris,
            clipUris = clipUris,
            extraText = extraText,
            extraSubject = extraSubject
        )
    }

    @JvmStatic
    fun clearConsumedShareIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action ?: return
        val isShareAction = Intent.ACTION_SEND == action
            || Intent.ACTION_SEND_MULTIPLE == action
            || (Intent.ACTION_VIEW == action && isFileViewScheme(intent.dataString))
        if (!isShareAction) return
        intent.action = Intent.ACTION_MAIN
        intent.data = null
        intent.clipData = null
        intent.removeExtra(Intent.EXTRA_STREAM)
        intent.removeExtra(Intent.EXTRA_TEXT)
        intent.removeExtra(Intent.EXTRA_SUBJECT)
    }

    /**
     * Immediately copies incoming content:// URIs into private cacheDir/incoming_share/
     * on a background thread before external provider temporary URI grants expire.
     */
    @JvmStatic
    fun stageIncomingShare(ctx: Context, raw: RawShareRequest?): StagedSharePayload? {
        if (raw == null || raw.isEmpty()) return null
        val appCtx = ctx.applicationContext
        val stagingDir = File(appCtx.cacheDir, STAGING_DIR_NAME)
        if (!stagingDir.exists()) {
            stagingDir.mkdirs()
        }
        cleanupStaleCache(appCtx, DEFAULT_STALE_MAX_AGE_MS)

        val stagedFiles = ArrayList<StagedShareFile>()
        var skipped = 0
        val resolver = appCtx.contentResolver
        val batchTs = System.currentTimeMillis()

        for (i in raw.uriStrings.indices) {
            val uriStr = raw.uriStrings[i]
            val uri = try {
                Uri.parse(uriStr)
            } catch (_: Exception) {
                skipped++
                continue
            }

            var queriedName: String? = null
            try {
                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                    ?.use { c ->
                        if (c.moveToFirst()) {
                            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if (idx >= 0) {
                                val v = c.getString(idx)
                                if (!v.isNullOrBlank()) queriedName = v.trim()
                            }
                        }
                    }
            } catch (_: Exception) {}

            val resolvedType = try {
                resolver.getType(uri)
            } catch (_: Exception) {
                null
            } ?: raw.mimeType

            val displayName = resolveIncomingFileName(
                displayName = queriedName,
                uriLastSegment = uri.lastPathSegment,
                mimeType = resolvedType,
                fallbackIndex = i + 1
            )
            val finalMime = AttachmentShareHelper.resolveShareMimeType(displayName, resolvedType).let {
                if (it == "*/*") "application/octet-stream" else it
            }

            val outFile = File(stagingDir, "share_${batchTs}_${i}_${DocFormat.sanitizeFileName(displayName)}")
            var copiedBytes = 0L
            try {
                resolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(outFile).use { output ->
                        val buf = ByteArray(16384)
                        var n: Int
                        while (input.read(buf).also { n = it } > 0) {
                            output.write(buf, 0, n)
                            copiedBytes += n
                        }
                        output.flush()
                    }
                } ?: run {
                    skipped++
                    return@run
                }
                if (copiedBytes > 0L && outFile.isFile) {
                    stagedFiles.add(
                        StagedShareFile(
                            file = outFile,
                            displayName = displayName,
                            mimeType = finalMime,
                            sizeBytes = copiedBytes
                        )
                    )
                } else {
                    if (outFile.exists()) outFile.delete()
                    skipped++
                }
            } catch (_: Throwable) {
                if (outFile.exists()) outFile.delete()
                skipped++
            }
        }

        val payload = StagedSharePayload(
            files = stagedFiles,
            sharedText = raw.sharedText,
            skippedCount = skipped,
            truncatedByLimit = raw.truncatedByLimit
        )
        return if (payload.isEmpty()) null else payload
    }

    @JvmStatic
    fun cleanupStagedPayload(payload: StagedSharePayload?) {
        if (payload == null) return
        for (sf in payload.files) {
            try {
                if (sf.file.exists()) sf.file.delete()
            } catch (_: Exception) {}
        }
    }

    @JvmStatic
    @JvmOverloads
    fun cleanupStaleCache(ctx: Context, maxAgeMs: Long = DEFAULT_STALE_MAX_AGE_MS) {
        try {
            val dir = File(ctx.applicationContext.cacheDir, STAGING_DIR_NAME)
            if (!dir.isDirectory) return
            val cutoff = System.currentTimeMillis() - maxAgeMs.coerceAtLeast(0L)
            dir.listFiles()?.forEach { f ->
                if (f != null && f.isFile && f.lastModified() < cutoff) {
                    f.delete()
                }
            }
        } catch (_: Exception) {}
    }
}
