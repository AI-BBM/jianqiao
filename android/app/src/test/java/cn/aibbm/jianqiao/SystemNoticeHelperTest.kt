package cn.aibbm.jianqiao

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemNoticeHelperTest {

    @Test
    fun chatMessageIsSystemNoticeHandlesBothSenderRoleAndMsgType() {
        val byRole = Models.parseMessageJson(
            JSONObject("""{"id":1,"sender_role":"system","sender_name":"系统通知","content":"新 PR"}"""),
            "room1"
        )
        assertTrue(byRole.isSystemNotice())

        val byMsgType = Models.parseMessageJson(
            JSONObject("""{"id":2,"sender_role":"ai","msg_type":"system","sender_name":"系统通知","content":"Issue 更新"}"""),
            "room1"
        )
        assertTrue(byMsgType.isSystemNotice())
        assertEquals("system", byMsgType.msgType)

        val byBoth = Models.parseMessageJson(
            JSONObject("""{"id":3,"sender_role":"SYSTEM","msg_type":"SYSTEM","sender_name":"系统通知","content":"发布完成"}"""),
            "room1"
        )
        assertTrue(byBoth.isSystemNotice())

        val normalAi = Models.parseMessageJson(
            JSONObject("""{"id":4,"sender_role":"ai","msg_type":"text","sender_name":"项目助手","content":"你好"}"""),
            "room1"
        )
        assertFalse(normalAi.isSystemNotice())

        val normalStaff = Models.parseMessageJson(
            JSONObject("""{"id":5,"sender_role":"staff","sender_name":"小旭","content":"好的"}"""),
            "room1"
        )
        assertFalse(normalStaff.isSystemNotice())

        val normalUser = Models.parseMessageJson(
            JSONObject("""{"id":6,"sender_role":"user","sender_name":"张三","content":"收到"}"""),
            "room1"
        )
        assertFalse(normalUser.isSystemNotice())
    }

    @Test
    fun threeLineCollapseThresholdAndToggleStateWorkAccurately() {
        // Short notices (<= 3 lines) should NOT trigger collapse heuristic
        assertFalse(SystemNoticeHelper.needsCollapseByTextHeuristic("PR [#53](https://github.com/AI-BBM/jianqiao/pull/53) 已合并"))
        assertFalse(SystemNoticeHelper.needsCollapseByTextHeuristic("第一行摘要\n第二行状态\n第三行说明"))

        // Long notices (> 3 lines or very long text) MUST trigger collapse heuristic
        assertTrue(SystemNoticeHelper.needsCollapseByTextHeuristic("第1行\n第2行\n第3行\n第4行详细说明"))
        assertTrue(
            SystemNoticeHelper.needsCollapseByTextHeuristic(
                "这是一条非常长的系统通知正文，用来测试在安卓窄屏居中灰色小字胶囊下超过三行折行时是否能够正确预判折叠展开按钮的展示与交互逻辑，确保用户点击后能够完整阅读全部内容并支持一键再次收起。"
            )
        )

        // Exact post-layout decision
        assertFalse(SystemNoticeHelper.shouldShowToggle(isExpanded = false, measuredLineCount = 1, ellipsisCountOnLastVisibleLine = 0))
        assertFalse(SystemNoticeHelper.shouldShowToggle(isExpanded = false, measuredLineCount = 3, ellipsisCountOnLastVisibleLine = 0))
        assertTrue(SystemNoticeHelper.shouldShowToggle(isExpanded = false, measuredLineCount = 3, ellipsisCountOnLastVisibleLine = 2))
        assertTrue(SystemNoticeHelper.shouldShowToggle(isExpanded = false, measuredLineCount = 5, ellipsisCountOnLastVisibleLine = 0))
        assertTrue(SystemNoticeHelper.shouldShowToggle(isExpanded = true, measuredLineCount = 2, ellipsisCountOnLastVisibleLine = 0))

        // Expand/collapse set state transitions
        val expanded = mutableSetOf<String>()
        val key = SystemNoticeHelper.noticeKey(Models.ChatMessage().apply { id = 42L }, 0)
        assertEquals("id:42", key)
        assertTrue(SystemNoticeHelper.toggleExpanded(expanded, key))
        assertTrue(expanded.contains(key))
        assertFalse(SystemNoticeHelper.toggleExpanded(expanded, key))
        assertFalse(expanded.contains(key))
    }

    @Test
    fun mentionCandidatesExcludeSystemNoticesAndSystemSenderName() {
        val m1 = Models.ChatMessage().apply { senderRole = "system"; senderName = "系统通知" }
        val m2 = Models.ChatMessage().apply { senderRole = "ai"; msgType = "system"; senderName = "仓库机器人" }
        val m3 = Models.ChatMessage().apply { senderRole = "user"; senderName = "系统通知" }
        val m4 = Models.ChatMessage().apply { senderRole = "user"; senderName = "李四" }

        val candidates = ChatMentionHelper.buildMentionCandidates("项目助手", listOf(m1, m2, m3, m4))
        assertEquals(listOf("项目助手", "小旭", "李四"), candidates.map { it.name })
    }

    @Test
    fun roomListPreviewFormatsSystemNoticeWithoutDuplicateSenderPrefix() {
        val r1 = Models.RoomInfo().apply {
            lastSenderRole = "system"
            lastSenderName = "系统通知"
            lastPreview = "系统通知: ✏️ [#52](https://github.com/AI-BBM/jianqiao/issues/52) **已更新**"
        }
        assertEquals("系统通知: ✏️ #52 已更新", r1.displayPreview())

        val r2 = Models.RoomInfo().apply {
            lastSenderRole = "system"
            lastSenderName = "系统通知"
            lastPreview = "[#53](https://github.com/AI-BBM/jianqiao/pull/53) 已合入 `main`"
        }
        assertEquals("系统通知: #53 已合入 main", r2.displayPreview())

        assertEquals("PR #53 已合并", SystemNoticeHelper.extractSingleLineSummary("**PR** [#53](https://github.com/AI-BBM/jianqiao/pull/53) 已合并"))
    }
}
