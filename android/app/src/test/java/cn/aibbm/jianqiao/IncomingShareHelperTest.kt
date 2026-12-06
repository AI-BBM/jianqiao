package cn.aibbm.jianqiao

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class IncomingShareHelperTest {

    @Test
    fun parseRawShareSpec_parsesSingleSendMultipleSendContentViewAndTextAndDedupesUris() {
        // 1. Single file ACTION_SEND with duplicate URI in EXTRA_STREAM and ClipData
        val single = IncomingShareHelper.parseRawShareSpec(
            action = Intent.ACTION_SEND,
            mimeType = "application/pdf",
            dataUri = null,
            streamUris = listOf("content://com.tencent.mm.external.fileprovider/external/spec.pdf"),
            clipUris = listOf("content://com.tencent.mm.external.fileprovider/external/spec.pdf"),
            extraText = null,
            extraSubject = null
        )
        assertNotNull(single)
        assertEquals(1, single!!.uriStrings.size)
        assertEquals("content://com.tencent.mm.external.fileprovider/external/spec.pdf", single.uriStrings[0])
        assertEquals("", single.sharedText)

        // 2. Multiple files ACTION_SEND_MULTIPLE with deduplication & limit enforcement
        val many = (1..12).map { "content://media/external/images/$it" } + listOf("content://media/external/images/1")
        val multi = IncomingShareHelper.parseRawShareSpec(
            action = Intent.ACTION_SEND_MULTIPLE,
            mimeType = "image/*",
            dataUri = null,
            streamUris = many,
            clipUris = listOf("content://media/external/images/2"),
            extraText = null,
            extraSubject = null
        )
        assertNotNull(multi)
        assertEquals(IncomingShareHelper.MAX_SHARE_FILES, multi!!.uriStrings.size)
        assertTrue(multi.truncatedByLimit)

        // 3. WeChat "Open with other app" -> ACTION_VIEW with content:// URI
        val contentView = IncomingShareHelper.parseRawShareSpec(
            action = Intent.ACTION_VIEW,
            mimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            dataUri = "content://com.tencent.mm.external.fileprovider/attachment/需求文档.docx",
            streamUris = null,
            clipUris = null,
            extraText = null,
            extraSubject = null
        )
        assertNotNull(contentView)
        assertEquals(1, contentView!!.uriStrings.size)
        assertEquals(
            "content://com.tencent.mm.external.fileprovider/attachment/需求文档.docx",
            contentView.uriStrings[0]
        )

        // 4. Plain text share ACTION_SEND text/plain
        val textOnly = IncomingShareHelper.parseRawShareSpec(
            action = Intent.ACTION_SEND,
            mimeType = "text/plain",
            dataUri = null,
            streamUris = null,
            clipUris = null,
            extraText = "客户确认报价单，请安排发货",
            extraSubject = null
        )
        assertNotNull(textOnly)
        assertTrue(textOnly!!.uriStrings.isEmpty())
        assertEquals("客户确认报价单，请安排发货", textOnly.sharedText)
    }

    @Test
    fun parseRawShareSpec_rejectsHttpsDeepLinksAndMainLauncherIntents() {
        val httpsRoomLink = IncomingShareHelper.parseRawShareSpec(
            action = Intent.ACTION_VIEW,
            mimeType = null,
            dataUri = "https://chat.aibbm.cn/r/abc12345",
            streamUris = null,
            clipUris = null,
            extraText = null,
            extraSubject = null
        )
        assertNull("HTTPS room deep link must never be treated as incoming file share", httpsRoomLink)

        val httpsAppLink = IncomingShareHelper.parseRawShareSpec(
            action = Intent.ACTION_VIEW,
            mimeType = "text/html",
            dataUri = "https://chat.aibbm.cn/app",
            streamUris = null,
            clipUris = null,
            extraText = null,
            extraSubject = null
        )
        assertNull(httpsAppLink)

        val launcher = IncomingShareHelper.parseRawShareSpec(
            action = Intent.ACTION_MAIN,
            mimeType = null,
            dataUri = null,
            streamUris = null,
            clipUris = null,
            extraText = null,
            extraSubject = null
        )
        assertNull(launcher)

        assertTrue(IncomingShareHelper.isFileViewScheme("content://com.tencent.mm/file/1"))
        assertTrue(IncomingShareHelper.isFileViewScheme("file:///storage/emulated/0/a.pdf"))
        assertFalse(IncomingShareHelper.isFileViewScheme("https://chat.aibbm.cn/r/xyz"))
        assertFalse(IncomingShareHelper.isFileViewScheme("http://example.com/a.pdf"))
        assertFalse(IncomingShareHelper.isFileViewScheme("jianqiao://qr-login?id=12345678"))
    }

    @Test
    fun resolveIncomingFileName_sanitizesAndAppendsMissingExtensionFromMime() {
        assertEquals(
            "需求规格.docx",
            IncomingShareHelper.resolveIncomingFileName(
                displayName = "需求规格.docx",
                uriLastSegment = "12345",
                mimeType = "application/octet-stream",
                fallbackIndex = 1
            )
        )

        // Missing extension on WeChat exported media -> infer from MIME
        assertEquals(
            "mmexport170000.jpg",
            IncomingShareHelper.resolveIncomingFileName(
                displayName = "mmexport170000",
                uriLastSegment = null,
                mimeType = "image/jpeg",
                fallbackIndex = 1
            )
        )
        assertEquals(
            "clip_01.mp4",
            IncomingShareHelper.resolveIncomingFileName(
                displayName = null,
                uriLastSegment = "clip_01",
                mimeType = "video/mp4",
                fallbackIndex = 1
            )
        )

        // Unsafe path traversal characters stripped while preserving extension
        val cleaned = IncomingShareHelper.resolveIncomingFileName(
            displayName = "../../evil/设计图:v1*.pdf",
            uriLastSegment = null,
            mimeType = "application/pdf",
            fallbackIndex = 1
        )
        assertFalse(cleaned.contains("/"))
        assertFalse(cleaned.contains(".."))
        assertFalse(cleaned.contains(":"))
        assertTrue(cleaned.endsWith(".pdf"))

        // Completely blank name falls back safely with extension
        assertEquals(
            "shared_2.png",
            IncomingShareHelper.resolveIncomingFileName(
                displayName = "",
                uriLastSegment = "",
                mimeType = "image/png",
                fallbackIndex = 2
            )
        )
    }

    @Test
    fun filterTargetRooms_and_formatShareSummary_handleSearchPinOrderAndConfirmCopy() {
        val r1 = Models.RoomInfo().apply {
            token = "tok_1"; name = "山人炒货项目群"; lastMessageAt = "2026-12-06 08:00:00"
        }
        val r2 = Models.RoomInfo().apply {
            token = "tok_2"; name = "智慧校园客户群"; lastMessageAt = "2026-12-06 09:00:00"
        }
        val r3 = Models.RoomInfo().apply {
            token = "tok_3"; name = "已归档旧群"; archived = true; lastMessageAt = "2026-12-06 10:00:00"
        }

        val sortedAll = IncomingShareHelper.filterTargetRooms(listOf(r1, r2, r3), listOf("tok_1"), "")
        assertEquals(listOf("tok_1", "tok_2"), sortedAll.map { it.token })

        val filtered = IncomingShareHelper.filterTargetRooms(listOf(r1, r2, r3), listOf("tok_1"), "校园")
        assertEquals(listOf("tok_2"), filtered.map { it.token })

        val singleFile = IncomingShareHelper.StagedShareFile(
            file = File("dummy.dwg"),
            displayName = "设计图.dwg",
            mimeType = "application/octet-stream",
            sizeBytes = 3 * 1024 * 1024L
        )
        val singleSum = IncomingShareHelper.formatShareSummary(listOf(singleFile), "")
        assertEquals("设计图.dwg", singleSum.title)
        assertTrue(singleSum.subtitle.contains("3.0 MB"))
        val confirmMsg = IncomingShareHelper.buildConfirmMessage(singleSum, "山人炒货项目群")
        assertTrue(confirmMsg.contains("设计图.dwg"))
        assertTrue(confirmMsg.contains("山人炒货项目群"))

        val f2 = IncomingShareHelper.StagedShareFile(
            file = File("p2.jpg"),
            displayName = "现场照片.jpg",
            mimeType = "image/jpeg",
            sizeBytes = 512 * 1024L
        )
        val multiSum = IncomingShareHelper.formatShareSummary(listOf(singleFile, f2), "")
        assertEquals("共 2 个文件", multiSum.title)
        assertTrue(multiSum.subtitle.contains("设计图.dwg"))
        assertTrue(IncomingShareHelper.buildConfirmMessage(multiSum, "智慧校园客户群").contains("共 2 个文件"))

        val textSum = IncomingShareHelper.formatShareSummary(emptyList(), "请查收最新合同报价")
        assertEquals("共享文本", textSum.title)
        assertTrue(textSum.subtitle.contains("请查收最新合同报价"))
        assertTrue(IncomingShareHelper.buildConfirmMessage(textSum, "山人炒货项目群").contains("请查收最新合同报价"))
    }
}
