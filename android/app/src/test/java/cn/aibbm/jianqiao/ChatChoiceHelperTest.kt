package cn.aibbm.jianqiao

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatChoiceHelperTest {

    @Test
    fun parseChoiceJson_supportsDefaultsAliasesAndIgnoresCustomInput() {
        val raw = """
            {
              "title": "选择优先落地方案",
              "mode": "single",
              "allow_custom": true,
              "allowCustom": true,
              "options": [
                { "id": "A", "label": "方案一：极速上线版", "desc": "先上网页与桌面端" },
                { "id": "B", "label": "方案二：三端同步版", "description": "三端齐发" }
              ]
            }
        """.trimIndent()

        val spec = ChatChoiceHelper.parseChoiceJson(raw)
        assertNotNull(spec)
        assertEquals("选择优先落地方案", spec!!.title)
        assertEquals("选择优先落地方案", spec.rawTitle)
        assertEquals(ChatChoiceHelper.MODE_SINGLE, spec.mode)
        assertFalse(spec.isMultiple())
        assertTrue(spec.allowNone)
        assertEquals(ChatChoiceHelper.DEFAULT_NONE_LABEL, spec.noneLabel)
        assertEquals(2, spec.options.size)
        assertEquals("A", spec.options[0].id)
        assertEquals("方案一：极速上线版", spec.options[0].label)
        assertEquals("先上网页与桌面端", spec.options[0].desc)
        assertEquals("三端齐发", spec.options[1].desc)
    }

    @Test
    fun parseChoiceJson_supportsStringOptionsMultiAliasAllowNoneFalseAndMaxCap() {
        val raw = """
            {
              "question": "需要支持哪些功能",
              "mode": "multi",
              "allow_none": false,
              "options": ["夜间模式", { "text": "快捷键截图" }, "   ", { "title": "桌面通知" }]
            }
        """.trimIndent()

        val spec = ChatChoiceHelper.parseChoiceJson(raw)!!
        assertEquals("需要支持哪些功能", spec.title)
        assertTrue(spec.isMultiple())
        assertFalse(spec.allowNone)
        assertEquals(listOf("A", "B", "C"), spec.options.map { it.id })
        assertEquals(listOf("夜间模式", "快捷键截图", "桌面通知"), spec.options.map { it.label })

        val manyItems = (1..28).joinToString(",") { "\"选项$it\"" }
        val capped = ChatChoiceHelper.parseChoiceJson("""{"options":[$manyItems]}""")!!
        assertEquals(ChatChoiceHelper.DEFAULT_CHOICE_TITLE, capped.title)
        assertEquals("", capped.rawTitle)
        assertEquals(ChatChoiceHelper.MAX_CHOICE_OPTIONS, capped.options.size)
        assertEquals("A", capped.options.first().id)
        assertEquals("T", capped.options.last().id)
        assertEquals("27", ChatChoiceHelper.indexToOptionId(26))
    }

    @Test
    fun parseChoiceJson_rejectsInvalidJsonAndEmptyOptions() {
        assertNull(ChatChoiceHelper.parseChoiceJson("{ broken"))
        assertNull(ChatChoiceHelper.parseChoiceJson("[]"))
        assertNull(ChatChoiceHelper.parseChoiceJson("""{"title":"空题","options":[]}"""))
        assertNull(ChatChoiceHelper.parseChoiceJson("""{"title":"空白","options":["  ",{"label":""}]}"""))
    }

    @Test
    fun parseMessageSegments_splitsMixedMarkdownMultiBlocksAndDegradesInvalid() {
        val content = """
            老板，请确认两项：

            ```choice
            {"title":"第一题","options":["甲","乙"]}
            ```

            中间补充说明

            ```JIANQIAO-CHOICE
            {"title":"第二题","mode":"multiple","options":["一","二","三"]}
            ```

            ```choice
            { invalid json }
            ```

            结尾文字
        """.trimIndent()

        val segs = ChatChoiceHelper.parseMessageSegments(content)
        val choiceSegs = segs.filterIsInstance<ChatChoiceHelper.MessageSegment.ChoiceSegment>()
        assertEquals(2, choiceSegs.size)
        assertEquals(0, choiceSegs[0].blockIndex)
        assertEquals("第一题", choiceSegs[0].choice.title)
        assertEquals(1, choiceSegs[1].blockIndex)
        assertEquals("第二题", choiceSegs[1].choice.title)

        assertTrue(segs[0] is ChatChoiceHelper.MessageSegment.MarkdownSegment)
        assertEquals("老板，请确认两项：", (segs[0] as ChatChoiceHelper.MessageSegment.MarkdownSegment).content)

        val tailMd = segs.last() as ChatChoiceHelper.MessageSegment.MarkdownSegment
        assertTrue(tailMd.content.contains("{ invalid json }"))
        assertTrue(tailMd.content.contains("结尾文字"))
    }

    @Test
    fun selectionStateMachine_enforcesSingleAndMultiMutualExclusion() {
        // Single mode
        var single = ChatChoiceHelper.createEmptySelection()
        assertFalse(ChatChoiceHelper.hasActiveSelection(single))

        single = ChatChoiceHelper.toggleOption(single, "A", ChatChoiceHelper.MODE_SINGLE)
        assertEquals(listOf("A"), single.selectedIds)
        assertFalse(single.selectedNone)
        assertTrue(ChatChoiceHelper.hasActiveSelection(single))

        single = ChatChoiceHelper.toggleOption(single, "B", ChatChoiceHelper.MODE_SINGLE)
        assertEquals(listOf("B"), single.selectedIds)

        single = ChatChoiceHelper.toggleNone(single, ChatChoiceHelper.MODE_SINGLE)
        assertTrue(single.selectedIds.isEmpty())
        assertTrue(single.selectedNone)

        // Clicking selected "none" again clears selection
        single = ChatChoiceHelper.toggleNone(single, ChatChoiceHelper.MODE_SINGLE)
        assertFalse(ChatChoiceHelper.hasActiveSelection(single))

        // Clicking same single option twice clears selection
        single = ChatChoiceHelper.toggleOption(single, "A", ChatChoiceHelper.MODE_SINGLE)
        single = ChatChoiceHelper.toggleOption(single, "A", ChatChoiceHelper.MODE_SINGLE)
        assertFalse(ChatChoiceHelper.hasActiveSelection(single))

        // Multiple mode
        var multi = ChatChoiceHelper.createEmptySelection()
        multi = ChatChoiceHelper.toggleOption(multi, "A", ChatChoiceHelper.MODE_MULTIPLE)
        multi = ChatChoiceHelper.toggleOption(multi, "C", ChatChoiceHelper.MODE_MULTIPLE)
        assertEquals(listOf("A", "C"), multi.selectedIds)
        assertFalse(multi.selectedNone)

        // Selecting none clears all regular options
        multi = ChatChoiceHelper.toggleNone(multi, ChatChoiceHelper.MODE_MULTIPLE)
        assertTrue(multi.selectedIds.isEmpty())
        assertTrue(multi.selectedNone)

        // Selecting regular option clears none
        multi = ChatChoiceHelper.toggleOption(multi, "B", ChatChoiceHelper.MODE_MULTIPLE)
        assertEquals(listOf("B"), multi.selectedIds)
        assertFalse(multi.selectedNone)

        // Unchecking last regular option empties selection
        multi = ChatChoiceHelper.toggleOption(multi, "B", ChatChoiceHelper.MODE_MULTIPLE)
        assertFalse(ChatChoiceHelper.hasActiveSelection(multi))
    }

    @Test
    fun formatReplyTextAndDraftBanner_matchWebProtocolExactly() {
        val singleSpec = ChatChoiceHelper.parseChoiceJson(
            """{"title":"选择部署节奏","mode":"single","options":[{"id":"A","label":"先上网页版"},{"id":"B","label":"三端齐发"}]}"""
        )!!
        val multiSpec = ChatChoiceHelper.parseChoiceJson(
            """{"title":"需要支持的端","mode":"multiple","none_label":"暂不需要","options":[{"id":"A","label":"Web 网页端"},{"id":"B","label":"Windows 桌面端"},{"id":"C","label":"Android 端"}]}"""
        )!!

        assertEquals(
            "> [选择题] 选择部署节奏\n\n已选择：A. 先上网页版",
            ChatChoiceHelper.formatReplyText(singleSpec, ChatChoiceHelper.ChoiceSelection(listOf("A"), false))
        )
        assertEquals(
            "> [选择题] 选择部署节奏\n\n已选择：以上都不选\n补充说明：希望改成弹窗",
            ChatChoiceHelper.formatReplyText(singleSpec, ChatChoiceHelper.ChoiceSelection(emptyList(), true), "希望改成弹窗")
        )
        assertEquals(
            "> [选择题] 需要支持的端\n\n已选择（多选）：\n- A. Web 网页端\n- C. Android 端",
            ChatChoiceHelper.formatReplyText(multiSpec, ChatChoiceHelper.ChoiceSelection(listOf("C", "A"), false))
        )
        assertEquals(
            "> [选择题] 需要支持的端\n\n已选择（多选）：\n- A. Web 网页端\n- C. Android 端\n补充说明：优先网页版",
            ChatChoiceHelper.formatReplyText(multiSpec, ChatChoiceHelper.ChoiceSelection(listOf("C", "A"), false), "优先网页版")
        )

        val singleDraft = ChatChoiceHelper.ActiveChoiceDraft(
            "tok", 10L, 0, singleSpec, ChatChoiceHelper.ChoiceSelection(listOf("A"), false)
        )
        assertEquals("已选 [选择题] 选择部署节奏：A. 先上网页版", ChatChoiceHelper.formatDraftBanner(singleDraft))

        val multiDraft = ChatChoiceHelper.ActiveChoiceDraft(
            "tok", 11L, 0, multiSpec, ChatChoiceHelper.ChoiceSelection(listOf("C", "A"), false)
        )
        assertEquals("已选 [选择题] 需要支持的端：A、C（已选 2 项）", ChatChoiceHelper.formatDraftBanner(multiDraft))

        val noneDraft = ChatChoiceHelper.ActiveChoiceDraft(
            "tok", 12L, 0, multiSpec, ChatChoiceHelper.ChoiceSelection(emptyList(), true)
        )
        assertEquals("已选 [选择题] 需要支持的端：暂不需要", ChatChoiceHelper.formatDraftBanner(noneDraft))
    }

    @Test
    fun inferAnswerFromMessages_restoresLatestAfterReselectionAndSupplementaryNotes() {
        val spec = ChatChoiceHelper.parseChoiceJson(
            """{"title":"选择部署节奏","mode":"single","options":[{"id":"A","label":"先上网页版"},{"id":"B","label":"三端齐发"}]}"""
        )!!
        val m0 = Models.ChatMessage().apply { id = 100L; content = "```choice\n...\n```" }
        val m1 = Models.ChatMessage().apply {
            id = 101L
            replyToId = 100L
            content = "> [选择题] 选择部署节奏\n\n已选择：A. 先上网页版"
        }
        val m2 = Models.ChatMessage().apply {
            id = 102L
            replyToId = 100L
            content = "> [选择题] 选择部署节奏\n\n已选择：B. 三端齐发\n补充说明：尽快上线"
        }

        val inferred = ChatChoiceHelper.inferAnswerFromMessages(listOf(m0, m1, m2), 100L, spec, 1)
        assertNotNull(inferred)
        assertEquals(listOf("B"), inferred!!.selectedIds)
        assertFalse(inferred.selectedNone)
        assertEquals(102L, inferred.replyMsgId)

        // Fallback matching by title header when server omits reply_to_id
        val m3 = Models.ChatMessage().apply {
            id = 105L
            replyToId = 0L
            content = "> [选择题] 选择部署节奏\n\n已选择：以上都不选\n补充说明：下周再议"
        }
        val inferredFallback = ChatChoiceHelper.inferAnswerFromMessages(listOf(m0, m1, m3), 100L, spec, 1)
        assertNotNull(inferredFallback)
        assertTrue(inferredFallback!!.selectedNone)
        assertTrue(inferredFallback.selectedIds.isEmpty())
        assertEquals(105L, inferredFallback.replyMsgId)
    }

    @Test
    fun jsonStorePersistence_roundTripsAndPrunesOldestRecords() {
        val spec = ChatChoiceHelper.parseChoiceJson(
            """{"title":"测试题","mode":"multiple","options":["甲","乙","丙"]}"""
        )!!
        var storeJson = "{}"
        val k1 = ChatChoiceHelper.buildStorageKey("roomA", 1L, 0)
        val k2 = ChatChoiceHelper.buildStorageKey("roomA", 2L, 0)
        val k3 = ChatChoiceHelper.buildStorageKey("roomA", 3L, 0)

        storeJson = ChatChoiceHelper.upsertRecordInJson(
            storeJson, k1, ChatChoiceHelper.ChoiceSelection(listOf("A", "C"), false), 1000L, maxRecords = 2
        )
        storeJson = ChatChoiceHelper.upsertRecordInJson(
            storeJson, k2, ChatChoiceHelper.ChoiceSelection(emptyList(), true), 2000L, maxRecords = 2
        )
        storeJson = ChatChoiceHelper.upsertRecordInJson(
            storeJson, k3, ChatChoiceHelper.ChoiceSelection(listOf("B"), false), 3000L, maxRecords = 2
        )

        // Oldest key (k1) pruned when maxRecords = 2
        assertNull(ChatChoiceHelper.loadRecordFromJson(storeJson, k1, spec))
        val r2 = ChatChoiceHelper.loadRecordFromJson(storeJson, k2, spec)
        assertNotNull(r2)
        assertTrue(r2!!.selectedNone)

        val r3 = ChatChoiceHelper.loadRecordFromJson(storeJson, k3, spec)
        assertNotNull(r3)
        assertEquals(listOf("B"), r3!!.selectedIds)
    }

    @Test
    fun quotePrefixAndPreviewSanitizeChoiceBlocksWithoutLeakingJson() {
        val msg = Models.ChatMessage().apply {
            senderName = "项目助手"
            content = "请确认：\n```choice\n{\"title\":\"确认发布方式\",\"mode\":\"single\",\"options\":[\"灰度\",\"全量\"]}\n```"
        }
        val quote = msg.buildQuotePrefix()
        assertEquals("> 项目助手: 请确认： [选择题] 确认发布方式", quote)
        assertFalse(quote.contains("{"))
        assertFalse(quote.contains("options"))
    }

    @Test
    fun multiCardDraft_accumulatesIndependentlyMergesReplyAndInfersAccurately() {
        val card0 = ChatChoiceHelper.parseChoiceJson(
            """{"title":"选择部署节奏","mode":"single","options":[{"id":"A","label":"先上网页版"},{"id":"B","label":"三端齐发"}]}"""
        )!!
        val card1 = ChatChoiceHelper.parseChoiceJson(
            """{"title":"需要支持的端","mode":"multiple","none_label":"暂不需要","options":[{"id":"A","label":"Web 网页端"},{"id":"B","label":"Windows 桌面端"},{"id":"C","label":"Android 端"}]}"""
        )!!
        val card2 = ChatChoiceHelper.parseChoiceJson(
            """{"title":"是否需要消息推送","mode":"single","options":[{"id":"A","label":"需要"},{"id":"B","label":"不需要"}]}"""
        )!!

        var draft: ChatChoiceHelper.ActiveChoiceDraft? = null
        draft = ChatChoiceHelper.updateChoiceDraft(
            draft, "r1", 500L, 1, card1, ChatChoiceHelper.ChoiceSelection(listOf("C", "A"), false), 3
        )
        draft = ChatChoiceHelper.updateChoiceDraft(
            draft, "r1", 500L, 0, card0, ChatChoiceHelper.ChoiceSelection(listOf("A"), false), 3
        )
        assertEquals("已选 2/3 题：1. A · 2. A、C", ChatChoiceHelper.formatDraftBanner(draft))

        draft = ChatChoiceHelper.updateChoiceDraft(
            draft, "r1", 500L, 2, card2, ChatChoiceHelper.ChoiceSelection(emptyList(), true), 3
        )
        assertEquals("已选 3 题：1. A · 2. A、C · 3. 以上都不选", ChatChoiceHelper.formatDraftBanner(draft))
        assertEquals(listOf("A"), ChatChoiceHelper.getDraftSelection(draft, 500L, 0)!!.selectedIds)
        assertEquals(listOf("C", "A"), ChatChoiceHelper.getDraftSelection(draft, 500L, 1)!!.selectedIds)
        assertTrue(ChatChoiceHelper.getDraftSelection(draft, 500L, 2)!!.selectedNone)

        // Merged reply text matches Web #221 format verbatim
        val merged = ChatChoiceHelper.formatMultiReplyText(draft, "优先排期")
        val expectedMerged = listOf(
            "> [选择题] 选择部署节奏",
            "已选择：A. 先上网页版",
            "",
            "> [选择题] 需要支持的端",
            "已选择（多选）：",
            "- A. Web 网页端",
            "- C. Android 端",
            "",
            "> [选择题] 是否需要消息推送",
            "已选择：以上都不选",
            "",
            "补充说明：优先排期"
        ).joinToString("\n")
        assertEquals(expectedMerged, merged)

        // Inferring every card from merged reply restores distinct answers
        val mSource = Models.ChatMessage().apply { id = 500L; content = "multi-card" }
        val mMerged = Models.ChatMessage().apply { id = 501L; replyToId = 500L; content = merged }
        val msgs = listOf(mSource, mMerged)

        assertEquals(listOf("A"), ChatChoiceHelper.inferAnswerFromMessages(msgs, 500L, card0, 3, 0)!!.selectedIds)
        assertEquals(listOf("A", "C"), ChatChoiceHelper.inferAnswerFromMessages(msgs, 500L, card1, 3, 1)!!.selectedIds)
        assertTrue(ChatChoiceHelper.inferAnswerFromMessages(msgs, 500L, card2, 3, 2)!!.selectedNone)

        // Single-card reselect on card 1 only updates card 1 without affecting card 0 or card 2
        val mReselect = Models.ChatMessage().apply {
            id = 502L
            replyToId = 500L
            content = ChatChoiceHelper.formatReplyText(card1, ChatChoiceHelper.ChoiceSelection(listOf("B"), false))
        }
        val afterReselect = listOf(mSource, mMerged, mReselect)
        assertEquals(listOf("A"), ChatChoiceHelper.inferAnswerFromMessages(afterReselect, 500L, card0, 3, 0)!!.selectedIds)
        assertEquals(listOf("B"), ChatChoiceHelper.inferAnswerFromMessages(afterReselect, 500L, card1, 3, 1)!!.selectedIds)
        assertEquals(502L, ChatChoiceHelper.inferAnswerFromMessages(afterReselect, 500L, card1, 3, 1)!!.replyMsgId)
        assertTrue(ChatChoiceHelper.inferAnswerFromMessages(afterReselect, 500L, card2, 3, 2)!!.selectedNone)

        // Removing card 1 keeps card 0 and card 2; selecting another message replaces draft
        draft = ChatChoiceHelper.removeCardFromChoiceDraft(draft, 500L, 1)
        assertNull(ChatChoiceHelper.getDraftSelection(draft, 500L, 1))
        assertNotNull(ChatChoiceHelper.getDraftSelection(draft, 500L, 0))
        assertNotNull(ChatChoiceHelper.getDraftSelection(draft, 500L, 2))

        draft = ChatChoiceHelper.updateChoiceDraft(
            draft, "r1", 600L, 0, card2, ChatChoiceHelper.ChoiceSelection(listOf("A"), false), 1
        )
        assertEquals(600L, draft!!.msgId)
        assertNull(ChatChoiceHelper.getDraftSelection(draft, 500L, 0))
        assertEquals(listOf("A"), ChatChoiceHelper.getDraftSelection(draft, 600L, 0)!!.selectedIds)
    }

    @Test
    fun multiCardDraft_disambiguatesDuplicateDefaultTitlesWithIndexTags() {
        val u0 = ChatChoiceHelper.parseChoiceJson("""{"options":["甲","乙"]}""")!!
        val u1 = ChatChoiceHelper.parseChoiceJson("""{"options":["红","蓝"]}""")!!

        var draft = ChatChoiceHelper.updateChoiceDraft(
            null, "r1", 700L, 0, u0, ChatChoiceHelper.ChoiceSelection(listOf("A"), false), 2
        )
        draft = ChatChoiceHelper.updateChoiceDraft(
            draft, "r1", 700L, 1, u1, ChatChoiceHelper.ChoiceSelection(listOf("B"), false), 2
        )

        val merged = ChatChoiceHelper.formatMultiReplyText(draft)
        assertTrue(merged.contains("> [选择题 #1] 请选择"))
        assertTrue(merged.contains("> [选择题 #2] 请选择"))

        val m0 = Models.ChatMessage().apply { id = 700L; content = "two untitled" }
        val m1 = Models.ChatMessage().apply { id = 701L; replyToId = 700L; content = merged }
        val msgs = listOf(m0, m1)
        assertEquals(listOf("A"), ChatChoiceHelper.inferAnswerFromMessages(msgs, 700L, u0, 2, 0)!!.selectedIds)
        assertEquals(listOf("B"), ChatChoiceHelper.inferAnswerFromMessages(msgs, 700L, u1, 2, 1)!!.selectedIds)
    }
}
