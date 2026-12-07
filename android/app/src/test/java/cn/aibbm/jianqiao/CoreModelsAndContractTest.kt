package cn.aibbm.jianqiao

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class CoreModelsAndContractTest {

    @Test
    fun roomPreviewDedupAndStripsMarkdown() {
        val r1 = Models.RoomInfo().apply {
            lastSenderName = "项目助手"
            lastPreview = "项目助手: ### 三、路线图 **已完成** `main`"
        }
        assertEquals("项目助手: 三、路线图 已完成 main", r1.displayPreview())

        val r2 = Models.RoomInfo().apply {
            lastSenderName = "小旭"
            lastPreview = "**请查看** [文档](https://chat.aibbm.cn)"
        }
        assertEquals("小旭: 请查看 文档", r2.displayPreview())

        val empty = Models.RoomInfo().apply {
            lastSenderName = ""
            lastPreview = ""
            lastMessageAt = "2026-12-04 10:00:00"
        }
        assertEquals("暂无消息", empty.displayPreview())
        assertFalse("empty room should not display message", empty.hasMessagesForPreview())
    }

    @Test
    fun smartTimestampAndThreeTabAggregation() {
        val cal = Calendar.getInstance(TimeZone.getDefault()).apply {
            set(2026, Calendar.DECEMBER, 4, 20, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMs = cal.timeInMillis
        assertEquals("20:11", Models.formatRoomTime("2026-12-04 20:11:05", nowMs))
        assertEquals("昨天", Models.formatRoomTime("2026-12-03 18:00:00", nowMs))
        assertEquals("12-01", Models.formatRoomTime("2026-12-01 09:00:00", nowMs))

        val r1 = Models.RoomInfo().apply {
            token = "t1"; name = "舰桥"; hasIsFrequentField = true; isFrequent = true; unreadCount = 2
        }
        val r2 = Models.RoomInfo().apply {
            token = "t2"; name = "山人炒货"; hasIsFrequentField = true; isFrequent = false; unreadCount = 105
        }
        val sum = Models.summarizeRoomTabs(listOf(r1, r2), emptySet())
        assertEquals(2, sum.allCount)
        assertEquals(1, sum.frequentCount)
        assertEquals(1, sum.infrequentCount)
        assertEquals(107, sum.allUnread)
        assertEquals("99+", Models.formatUnreadBadge(sum.infrequentUnread))
    }

    @Test
    fun smsAuthAndQrContractRemainCompatible() {
        assertTrue(Models.isValidChinaMobile("13800138000"))
        assertFalse(Models.isValidChinaMobile("12800138000"))

        val adminLogin = Models.parseSmsLoginResult(
            200,
            """{"ok":true,"role":"admin","session_token":"adm_tok","staff_name":"小旭","phone_masked":"150****2747"}"""
        )
        assertTrue(adminLogin.ok)
        assertTrue(adminLogin.isAdminRole())
        assertTrue(adminLogin.authState.isAdmin)

        val qrId = QrLoginContract.parseQrLoginId("jianqiao://qr-login?id=abc123456789")
        assertEquals("abc123456789", qrId)
        assertEquals("", QrLoginContract.parseQrLoginId("https://example.com/?id=abc123456789"))

        assertEquals(DocFormat.KIND_TEXT, DocFormat.detect("README.md", ""))
        assertTrue(DocFormat.isMarkdownFile("README.md", ""))
        assertTrue(DocFormat.isMarkdownFile("notes.MARKDOWN", ""))
        assertTrue(DocFormat.isMarkdownFile("doc.txt", "text/markdown; charset=utf-8"))
        assertFalse(DocFormat.isMarkdownFile("report.txt", "text/plain"))
    }

    @Test
    fun chatComposerStateContractRemainsCompatible() {
        assertEquals(ChatComposerState.ACTION_PLUS, ChatComposerState.resolveActionButton(""))
        assertEquals(ChatComposerState.ACTION_PLUS, ChatComposerState.resolveActionButton("   "))
        assertEquals(ChatComposerState.ACTION_SEND, ChatComposerState.resolveActionButton("hello"))
        assertEquals(ChatComposerState.ACTION_SEND, ChatComposerState.resolveActionButton("", true))
        assertEquals(ChatComposerState.ACTION_SEND, ChatComposerState.resolveActionButton("   ", true))
        assertEquals(ChatComposerState.ACTION_PLUS, ChatComposerState.resolveActionButton("", false))

        assertEquals(1, ChatComposerState.PICK_IMAGE)
        assertEquals(2, ChatComposerState.PICK_VIDEO)
        assertEquals(3, ChatComposerState.PICK_FILE)
        assertEquals(4, ChatComposerState.PICK_CAMERA)
        assertEquals(9, ChatComposerState.MAX_MULTI_PICK_COUNT)

        assertEquals("image/*", ChatComposerState.mimeTypeForPickKind(ChatComposerState.PICK_IMAGE))
        assertEquals("image/jpeg", ChatComposerState.mimeTypeForPickKind(ChatComposerState.PICK_CAMERA))
        assertEquals("video/*", ChatComposerState.mimeTypeForPickKind(ChatComposerState.PICK_VIDEO))
        assertEquals("*/*", ChatComposerState.mimeTypeForPickKind(ChatComposerState.PICK_FILE))

        assertTrue(ChatComposerState.allowsMultipleSelection(ChatComposerState.PICK_IMAGE))
        assertFalse(ChatComposerState.allowsMultipleSelection(ChatComposerState.PICK_CAMERA))
        assertFalse(ChatComposerState.allowsMultipleSelection(ChatComposerState.PICK_VIDEO))
        assertFalse(ChatComposerState.allowsMultipleSelection(ChatComposerState.PICK_FILE))

        assertEquals("从相册选择", ChatComposerState.chooserTitleForPickKind(ChatComposerState.PICK_IMAGE))
        assertEquals("拍摄照片", ChatComposerState.chooserTitleForPickKind(ChatComposerState.PICK_CAMERA))
        assertEquals("选择视频", ChatComposerState.chooserTitleForPickKind(ChatComposerState.PICK_VIDEO))
        assertEquals("选择文件", ChatComposerState.chooserTitleForPickKind(ChatComposerState.PICK_FILE))

        assertTrue(ChatComposerState.panelVisibleAfterToggle(false, false))
        assertFalse(ChatComposerState.panelVisibleAfterToggle(false, true))
        assertTrue(ChatComposerState.shouldConsumeBackPress(true))
    }
}
