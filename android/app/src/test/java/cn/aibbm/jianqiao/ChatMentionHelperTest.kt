package cn.aibbm.jianqiao

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatMentionHelperTest {

    private fun msg(name: String, role: String = "user", content: String = "hi"): Models.ChatMessage {
        return Models.ChatMessage().apply {
            senderName = name
            senderRole = role
            this.content = content
        }
    }

    @Test
    fun buildMentionCandidatesMatchesWebOrderAndDeduplicates() {
        val messages = listOf(
            msg("张三", "user"),
            msg("系统通知", "system"),
            msg("小旭", "staff"),
            msg("李四", "user"),
            msg("项目助手", "ai"),
            msg("张三", "user"),
            msg("   ", "user")
        )

        val candidates = ChatMentionHelper.buildMentionCandidates(null, messages)
        assertEquals(listOf("项目助手", "小旭", "张三", "李四"), candidates.map { it.name })
        assertEquals(ChatMentionHelper.MentionRole.AI, candidates[0].role)
        assertEquals(ChatMentionHelper.MentionRole.OFFICIAL, candidates[1].role)
        assertEquals(ChatMentionHelper.MentionRole.MEMBER, candidates[2].role)
        assertEquals(ChatMentionHelper.MentionRole.MEMBER, candidates[3].role)

        // Custom room bot_name pinned first
        val custom = ChatMentionHelper.buildMentionCandidates("售前顾问", listOf(msg("王五", "user")))
        assertEquals(listOf("售前顾问", "小旭", "王五"), custom.map { it.name })
        assertEquals(ChatMentionHelper.MentionRole.AI, custom[0].role)
    }

    @Test
    fun findActiveMentionQuerySupportsAsciiFullWidthAndRejectsEmails() {
        // Start of line
        val q1 = ChatMentionHelper.findActiveMentionQuery("@", 1)
        assertNotNull(q1)
        assertEquals(0, q1!!.mentionStart)
        assertEquals("", q1.query)

        // Full-width Chinese IME '＠'
        val q2 = ChatMentionHelper.findActiveMentionQuery("你好 ＠小", 5)
        assertNotNull(q2)
        assertEquals(3, q2!!.mentionStart)
        assertEquals("小", q2.query)

        // Mid-sentence after Chinese punctuation
        val q3 = ChatMentionHelper.findActiveMentionQuery("请确认，@项目", 7)
        assertNotNull(q3)
        assertEquals(4, q3!!.mentionStart)
        assertEquals("项目", q3.query)

        // Email addresses must NEVER trigger mention picker
        assertNull(ChatMentionHelper.findActiveMentionQuery("user@example", 12))
        assertNull(ChatMentionHelper.findActiveMentionQuery("send to a@b.com", 11))
        assertNull(ChatMentionHelper.findActiveMentionQuery("test_1@qq", 9))

        // URL path must NOT trigger mention picker
        assertNull(ChatMentionHelper.findActiveMentionQuery("https://example.com/@abc", 24))

        // Whitespace terminates mention query
        assertNull(ChatMentionHelper.findActiveMentionQuery("@小旭 你好", 6))

        // Over 24 chars rejected
        val tooLong = "@" + "a".repeat(25)
        assertNull(ChatMentionHelper.findActiveMentionQuery(tooLong, tooLong.length))
        val exact24 = "@" + "a".repeat(24)
        assertNotNull(ChatMentionHelper.findActiveMentionQuery(exact24, exact24.length))
    }

    @Test
    fun filterCandidatesAndApplySelectionProduceExpectedTextAndCursor() {
        val pool = ChatMentionHelper.buildMentionCandidates(
            "项目助手",
            listOf(msg("Alice", "user"), msg("小王", "user"))
        )
        assertEquals(4, ChatMentionHelper.filterCandidates(pool, "").size)
        assertEquals(listOf("小旭", "小王"), ChatMentionHelper.filterCandidates(pool, "小").map { it.name })
        assertEquals(listOf("Alice"), ChatMentionHelper.filterCandidates(pool, "ali").map { it.name })

        // Replacing full-width ＠query with standard ASCII @<name> + space
        val rep = ChatMentionHelper.applyMentionSelection("请 ＠小 看看", 2, 4, "小旭")
        assertEquals("请 @小旭  看看", rep.text)
        assertEquals(6, rep.cursorPos)

        val repEnd = ChatMentionHelper.applyMentionSelection("@项", 0, 2, "项目助手")
        assertEquals("@项目助手 ", repEnd.text)
        assertEquals(6, repEnd.cursorPos)
    }

    @Test
    fun findMentionRangesHighlightsMentionsAndSkipsCodeUrlsAndEmails() {
        val known = listOf("项目助手", "小旭", "张三")
        val self = listOf("小旭")

        val text = "请 @项目助手 和 @小旭 看下 https://example.com/@ignored 以及 user@example.com，另外 `@小旭` 还有\n```kotlin\n@Override\nfun test() {}\n```\n最后 @张三"
        val exclusions = ChatMentionHelper.computeRawExclusions(text)
        val ranges = ChatMentionHelper.findMentionRanges(text, known, self, exclusions)

        assertEquals(listOf("项目助手", "小旭", "张三"), ranges.map { it.name })
        assertEquals(listOf(false, true, false), ranges.map { it.isSelf })
        assertEquals("@项目助手", text.substring(ranges[0].start, ranges[0].end))
        assertEquals("@小旭", text.substring(ranges[1].start, ranges[1].end))
        assertEquals("@张三", text.substring(ranges[2].start, ranges[2].end))
    }

    @Test
    fun mentionsCurrentUserDetectsDirectMentionsAndRoomPreviewStrings() {
        val self = listOf("小旭")
        assertTrue(ChatMentionHelper.mentionsCurrentUser("@小旭 请看下这个问题", self))
        assertTrue(ChatMentionHelper.mentionsCurrentUser("项目助手: @小旭 已处理完成", self))
        assertFalse(ChatMentionHelper.mentionsCurrentUser("请联系 support@小旭.cn", self))
        assertFalse(ChatMentionHelper.mentionsCurrentUser("代码里写了 `@小旭` 不算提及", self))
        assertFalse(ChatMentionHelper.mentionsCurrentUser("@项目助手 帮我查一下", self))
        assertFalse(ChatMentionHelper.mentionsCurrentUser("@小旭 看看", emptyList()))
    }

    @Test
    fun roomJsonParsesBotNameAndAuthStateResolvesSelfMentionNames() {
        val room1 = Models.parseRoomJson(JSONObject("""{"token":"r1","name":"测试群","bot_name":"舰桥助手"}"""))
        assertEquals("舰桥助手", room1.botName)
        assertEquals("舰桥助手", room1.effectiveBotName())

        val room2 = Models.parseRoomJson(JSONObject("""{"token":"r2","name":"默认群"}"""))
        assertEquals("", room2.botName)
        assertEquals("项目助手", room2.effectiveBotName())

        val admin = Models.AuthState().apply {
            isAdmin = true
            staffName = "小旭"
        }
        assertEquals(listOf("小旭"), admin.selfMentionNames())

        val user = Models.AuthState().apply {
            isAdmin = false
            nickname = "张总"
        }
        assertEquals(listOf("张总"), user.selfMentionNames())
    }

    @Test
    fun avatarHelperReturnsDeterministicLabelsAndDistinctRoleTones() {
        val ai = ChatAvatarHelper.resolve("项目助手", "ai")
        assertEquals(ChatAvatarHelper.RoleKind.AI, ai.roleKind)
        assertEquals("AI", ai.label)
        assertEquals(ChatAvatarHelper.COLOR_AI_ACCENT, ai.colorArgb)

        val official = ChatAvatarHelper.resolve("小旭", "staff")
        assertEquals(ChatAvatarHelper.RoleKind.OFFICIAL, official.roleKind)
        assertEquals("小旭", official.label)
        assertEquals(ChatAvatarHelper.COLOR_OFFICIAL_ACCENT, official.colorArgb)

        val m1 = ChatAvatarHelper.resolve("张三丰", "user")
        val m2 = ChatAvatarHelper.resolve("张三丰", "user")
        assertEquals(ChatAvatarHelper.RoleKind.MEMBER, m1.roleKind)
        assertEquals("张三", m1.label)
        assertEquals(m1.colorArgb, m2.colorArgb)
        assertNotEquals(ChatAvatarHelper.COLOR_AI_ACCENT, m1.colorArgb)
        assertNotEquals(ChatAvatarHelper.COLOR_OFFICIAL_ACCENT, m1.colorArgb)
    }
}
