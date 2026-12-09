package cn.aibbm.jianqiao

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadReceiptHelperTest {

    private fun member(
        id: String,
        name: String,
        role: String,
        lastReadMsgId: Long = 0L,
        readAt: String = "",
        online: Boolean = false
    ): Models.RoomMember {
        return Models.RoomMember().apply {
            this.memberId = id
            this.name = name
            this.role = role
            this.lastReadMsgId = lastReadMsgId
            this.readAt = readAt
            this.online = online
        }
    }

    private fun msg(
        id: Long,
        senderRole: String,
        msgType: String = "",
        sendState: Int = Models.ChatMessage.STATE_SENT
    ): Models.ChatMessage {
        return Models.ChatMessage().apply {
            this.id = id
            this.senderRole = senderRole
            this.msgType = msgType
            this.sendState = sendState
        }
    }

    @Test
    fun parseMembersJson_readsLastReadMsgIdAndReadAtWithZeroDefault() {
        val raw = """
            {
              "ok": true,
              "room_token": "tok_r1",
              "members": [
                {
                  "member_id": "u_1",
                  "name": "王总",
                  "role": "customer",
                  "online": true,
                  "last_read_msg_id": 4883,
                  "read_at": "2026-12-09T03:54:00Z"
                },
                {
                  "member_id": "u_2",
                  "name": "李经理",
                  "role": "customer",
                  "online": false
                }
              ]
            }
        """.trimIndent()

        val parsed = RoomMembersHelper.parseMembersJson(raw)
        assertTrue(parsed.ok)
        assertEquals(2, parsed.members.size)
        assertEquals(4883L, parsed.members[0].lastReadMsgId)
        assertEquals("2026-12-09T03:54:00Z", parsed.members[0].readAt)
        assertEquals(0L, parsed.members[1].lastReadMsgId)
        assertEquals("", parsed.members[1].readAt)
    }

    @Test
    fun parseReadReceiptEventJson_parsesSixFieldContractAndRejectsInvalidPayloads() {
        val raw = """
            {
              "room_token": "tok_abc",
              "member_id": "u_1",
              "role": "customer",
              "name": "王总",
              "last_read_msg_id": 4883,
              "read_at": "2026-12-09T03:54:00Z"
            }
        """.trimIndent()

        val ev = ReadReceiptHelper.parseReadReceiptEventJson(raw)
        assertNotNull(ev)
        assertEquals("tok_abc", ev!!.roomToken)
        assertEquals("u_1", ev.memberId)
        assertEquals("customer", ev.role)
        assertEquals("王总", ev.name)
        assertEquals(4883L, ev.lastReadMsgId)
        assertEquals("2026-12-09T03:54:00Z", ev.readAt)

        assertNull(ReadReceiptHelper.parseReadReceiptEventJson("""{"room_token":"tok_abc"}"""))
        assertNull(ReadReceiptHelper.parseReadReceiptEventJson("""{"member_id":"u_1"}"""))
        assertNull(ReadReceiptHelper.parseReadReceiptEventJson("not-json"))
        assertNull(ReadReceiptHelper.parseReadReceiptEventJson(""))
    }

    @Test
    fun shouldShowMessageReadStatus_enforcesAdminOnlyAndMessageFilters() {
        val members = listOf(
            member("staff:小旭", "小旭", "staff", 5000L, online = true),
            member("u_1", "王总", "customer", 4900L, "2026-12-09T03:54:00Z", online = true)
        )
        val staffMsg = msg(4880L, "staff")
        val aiMsg = msg(4881L, "ai")
        val adminMsg = msg(4882L, "admin")
        val customerMsg = msg(4883L, "customer")
        val systemMsg = msg(4884L, "system", "system")
        val pendingMsg = msg(0L, "staff", sendState = Models.ChatMessage.STATE_SENDING)

        // Customer side MUST strictly return false
        assertFalse(ReadReceiptHelper.shouldShowMessageReadStatus(false, staffMsg, members))
        assertFalse(ReadReceiptHelper.shouldShowMessageReadStatus(false, aiMsg, members))

        // Admin side shows for official/AI delivered messages when customers exist
        assertTrue(ReadReceiptHelper.shouldShowMessageReadStatus(true, staffMsg, members))
        assertTrue(ReadReceiptHelper.shouldShowMessageReadStatus(true, aiMsg, members))
        assertTrue(ReadReceiptHelper.shouldShowMessageReadStatus(true, adminMsg, members))

        // Filtered messages
        assertFalse(ReadReceiptHelper.shouldShowMessageReadStatus(true, customerMsg, members))
        assertFalse(ReadReceiptHelper.shouldShowMessageReadStatus(true, systemMsg, members))
        assertFalse(ReadReceiptHelper.shouldShowMessageReadStatus(true, pendingMsg, members))

        // Internal-only room without customers -> false
        val internalOnly = listOf(member("staff:小旭", "小旭", "staff", 5000L))
        assertFalse(ReadReceiptHelper.shouldShowMessageReadStatus(true, staffMsg, internalOnly))
    }

    @Test
    fun computeMessageReadSummary_handlesSingleAndMultiCustomerRoomsAccurately() {
        val singleMembers = listOf(
            member("staff:小旭", "小旭", "staff", 5000L),
            member("u_1", "王总", "customer", 4900L, "2026-12-09T03:54:00Z", online = true)
        )
        val singleRead = ReadReceiptHelper.computeMessageReadSummary(msg(4900L, "staff"), singleMembers)
        assertEquals(1, singleRead.total)
        assertEquals(1, singleRead.readCount)
        assertEquals(0, singleRead.unreadCount)
        assertEquals(ReadReceiptHelper.ReadStatus.ALL, singleRead.status)
        assertEquals("已读", singleRead.label)

        val singleUnread = ReadReceiptHelper.computeMessageReadSummary(msg(4901L, "staff"), singleMembers)
        assertEquals(ReadReceiptHelper.ReadStatus.UNREAD, singleUnread.status)
        assertEquals("未读", singleUnread.label)

        val multiMembers = listOf(
            member("staff:小旭", "小旭", "staff", 5000L),
            member("u_1", "王总", "customer", 4900L, "2026-12-09T03:54:00Z", online = true),
            member("u_2", "李经理", "customer", 4850L, "2026-12-09T03:40:00Z", online = false)
        )

        val multiAll = ReadReceiptHelper.computeMessageReadSummary(msg(4850L, "staff"), multiMembers)
        assertEquals(2, multiAll.total)
        assertEquals(2, multiAll.readCount)
        assertEquals(ReadReceiptHelper.ReadStatus.ALL, multiAll.status)
        assertEquals("全部已读", multiAll.label)
        assertEquals(listOf("u_1", "u_2"), multiAll.readMembers.map { it.memberId })

        val multiPartial = ReadReceiptHelper.computeMessageReadSummary(msg(4880L, "ai"), multiMembers)
        assertEquals(1, multiPartial.readCount)
        assertEquals(1, multiPartial.unreadCount)
        assertEquals(ReadReceiptHelper.ReadStatus.PARTIAL, multiPartial.status)
        assertEquals("1/2人已读", multiPartial.label)
        assertEquals(listOf("u_1"), multiPartial.readMembers.map { it.memberId })
        assertEquals(listOf("u_2"), multiPartial.unreadMembers.map { it.memberId })

        val multiUnread = ReadReceiptHelper.computeMessageReadSummary(msg(4950L, "staff"), multiMembers)
        assertEquals(0, multiUnread.readCount)
        assertEquals(2, multiUnread.unreadCount)
        assertEquals(ReadReceiptHelper.ReadStatus.UNREAD, multiUnread.status)
        assertEquals("未读", multiUnread.label)
    }

    @Test
    fun applyReadReceiptToMembers_isMonotonicAndAppendsUnseenCustomer() {
        val base = listOf(
            member("u_1", "王总", "customer", 4900L, "2026-12-09T03:54:00Z", online = true),
            member("u_2", "李经理", "customer", 4850L, "2026-12-09T03:40:00Z", online = false)
        )

        val advanceEvent = Models.ReadReceiptEvent().apply {
            roomToken = "tok_r1"
            memberId = "u_2"
            role = "customer"
            name = "李经理"
            lastReadMsgId = 4920L
            readAt = "2026-12-09T04:01:00Z"
        }
        val advanced = ReadReceiptHelper.applyReadReceiptToMembers(base, advanceEvent)
        assertTrue(advanced.matched)
        assertTrue(advanced.changed)
        val li = advanced.members.first { it.memberId == "u_2" }
        assertEquals(4920L, li.lastReadMsgId)
        assertEquals("2026-12-09T04:01:00Z", li.readAt)

        // Older out-of-order receipt MUST NOT regress
        val staleEvent = Models.ReadReceiptEvent().apply {
            roomToken = "tok_r1"
            memberId = "u_2"
            role = "customer"
            name = "李经理"
            lastReadMsgId = 4800L
            readAt = "2026-12-09T03:00:00Z"
        }
        val staleRes = ReadReceiptHelper.applyReadReceiptToMembers(advanced.members, staleEvent)
        assertTrue(staleRes.matched)
        assertFalse(staleRes.changed)
        assertEquals(4920L, staleRes.members.first { it.memberId == "u_2" }.lastReadMsgId)
        assertEquals("2026-12-09T04:01:00Z", staleRes.members.first { it.memberId == "u_2" }.readAt)

        // Unseen customer gets added immediately and returns matched=false
        val unseenEvent = Models.ReadReceiptEvent().apply {
            roomToken = "tok_r1"
            memberId = "u_3"
            role = "customer"
            name = "赵总监"
            lastReadMsgId = 4920L
            readAt = "2026-12-09T04:02:00Z"
        }
        val unseenRes = ReadReceiptHelper.applyReadReceiptToMembers(advanced.members, unseenEvent)
        assertFalse(unseenRes.matched)
        assertTrue(unseenRes.changed)
        assertEquals(3, unseenRes.members.size)
        assertTrue(unseenRes.members.any { it.memberId == "u_3" && it.lastReadMsgId == 4920L })

        // Stale HTTP /members snapshot arriving after newer SSE read_receipt MUST NOT regress cursor
        val staleSnapshot = listOf(
            member("u_1", "王总", "customer", 4900L, "2026-12-09T03:54:00Z", online = true),
            member("u_2", "李经理", "customer", 4850L, "2026-12-09T03:40:00Z", online = true)
        )
        val merged = ReadReceiptHelper.mergeRoomMembersReadCursors(advanced.members, staleSnapshot)
        val liMerged = merged.first { it.memberId == "u_2" }
        assertEquals(4920L, liMerged.lastReadMsgId)
        assertEquals("2026-12-09T04:01:00Z", liMerged.readAt)
        assertTrue(liMerged.online)
    }

    @Test
    fun parseMembersJson_parsesTopLevelAssistantReadCursorWithoutChangingTotalCount() {
        val raw = """
            {
              "ok": true,
              "room_token": "tok_r1",
              "total_count": 1,
              "online_count": 1,
              "members": [
                {
                  "member_id": "staff:小旭",
                  "name": "小旭",
                  "role": "staff",
                  "online": true
                }
              ],
              "assistant": {
                "member_id": "ai:assistant",
                "name": "项目助手",
                "role": "ai",
                "online": true,
                "last_read_msg_id": 5170,
                "read_at": "2026-12-09T07:12:30Z"
              }
            }
        """.trimIndent()

        val parsed = RoomMembersHelper.parseMembersJson(raw)
        assertTrue(parsed.ok)
        assertEquals(1, parsed.totalCount)
        assertEquals(1, parsed.members.size)
        assertNotNull(parsed.assistant)
        assertEquals("ai:assistant", parsed.assistant!!.memberId)
        assertEquals(5170L, parsed.assistant!!.lastReadMsgId)
        assertEquals("2026-12-09T07:12:30Z", parsed.assistant!!.readAt)
    }

    @Test
    fun planC_assistantReadRulesAndMonotonicUpdatesWorkAcrossAllRoomTypes() {
        val assistant = member("ai:assistant", "项目助手", "ai", 5170L, "2026-12-09T07:12:30Z", online = true)
        val customerMembers = listOf(
            member("staff:小旭", "小旭", "staff", 5200L, online = true),
            member("u_1", "王总", "customer", 5180L, "2026-12-09T07:13:00Z", online = true),
            member("u_2", "李经理", "customer", 5160L, "2026-12-09T07:10:00Z", online = false)
        )
        val internalOnly = listOf(member("staff:小旭", "小旭", "staff", 5200L, online = true))

        val custReadMsg = msg(5170L, "customer")
        val custUnreadMsg = msg(5171L, "customer")
        val staffReadMsg = msg(5165L, "staff")
        val staffUnreadMsg = msg(5175L, "admin")
        val aiMsg = msg(5168L, "ai")

        // Strict admin-only gate
        assertFalse(ReadReceiptHelper.shouldShowMessageReadStatus(false, custReadMsg, customerMembers, assistant))
        assertFalse(ReadReceiptHelper.shouldShowMessageReadStatus(false, staffReadMsg, internalOnly, assistant))

        // Customer messages -> 助手已读 / 助手未读
        assertTrue(ReadReceiptHelper.shouldShowMessageReadStatus(true, custReadMsg, customerMembers, assistant))
        val custRead = ReadReceiptHelper.computeMessageReadSummary(custReadMsg, customerMembers, assistant)
        assertEquals(ReadReceiptHelper.SummaryMode.ASSISTANT, custRead.mode)
        assertEquals(ReadReceiptHelper.ReadStatus.ALL, custRead.status)
        assertEquals("助手已读", custRead.label)
        assertTrue(custRead.assistantStatus!!.isRead)

        val custUnread = ReadReceiptHelper.computeMessageReadSummary(custUnreadMsg, customerMembers, assistant)
        assertEquals(ReadReceiptHelper.SummaryMode.ASSISTANT, custUnread.mode)
        assertEquals(ReadReceiptHelper.ReadStatus.UNREAD, custUnread.status)
        assertEquals("助手未读", custUnread.label)
        assertFalse(custUnread.assistantStatus!!.isRead)

        // Internal-only room -> admin/staff messages show 助手已读 / 助手未读; AI messages stay hidden
        assertTrue(ReadReceiptHelper.shouldShowMessageReadStatus(true, staffReadMsg, internalOnly, assistant))
        assertFalse(ReadReceiptHelper.shouldShowMessageReadStatus(true, aiMsg, internalOnly, assistant))
        assertEquals("助手已读", ReadReceiptHelper.computeMessageReadSummary(staffReadMsg, internalOnly, assistant).label)
        assertEquals("助手未读", ReadReceiptHelper.computeMessageReadSummary(staffUnreadMsg, internalOnly, assistant).label)

        // Customer room + staff message -> keeps customer progress AND includes assistantStatus
        val staffInCust = ReadReceiptHelper.computeMessageReadSummary(staffUnreadMsg, customerMembers, assistant)
        assertEquals(ReadReceiptHelper.SummaryMode.CUSTOMERS, staffInCust.mode)
        assertEquals("1/2人已读", staffInCust.label)
        assertNotNull(staffInCust.assistantStatus)
        assertFalse(staffInCust.assistantStatus!!.isRead)

        // Customer room + AI message -> customer progress only
        val aiInCust = ReadReceiptHelper.computeMessageReadSummary(aiMsg, customerMembers, assistant)
        assertEquals(ReadReceiptHelper.SummaryMode.CUSTOMERS, aiInCust.mode)
        assertEquals("1/2人已读", aiInCust.label)
        assertNull(aiInCust.assistantStatus)

        // Monotonic AI SSE update + anti-rollback merge
        val aiEvent = Models.ReadReceiptEvent().apply {
            roomToken = "tok_r1"
            memberId = "ai:assistant"
            role = "ai"
            name = "项目助手"
            lastReadMsgId = 5190L
            readAt = "2026-12-09T07:15:00Z"
        }
        val appliedAi = ReadReceiptHelper.applyReadReceiptToAssistant(assistant, aiEvent)
        assertTrue(appliedAi.matched)
        assertTrue(appliedAi.changed)
        assertEquals(5190L, appliedAi.assistant!!.lastReadMsgId)

        val staleAi = Models.ReadReceiptEvent().apply {
            roomToken = "tok_r1"
            memberId = "ai:assistant"
            role = "ai"
            name = "项目助手"
            lastReadMsgId = 5100L
            readAt = "2026-12-09T07:00:00Z"
        }
        val ignoredStale = ReadReceiptHelper.applyReadReceiptToAssistant(appliedAi.assistant, staleAi)
        assertTrue(ignoredStale.matched)
        assertFalse(ignoredStale.changed)
        assertEquals(5190L, ignoredStale.assistant!!.lastReadMsgId)

        val mergedAssistant = ReadReceiptHelper.mergeAssistantReadCursor(
            appliedAi.assistant,
            member("ai:assistant", "项目助手", "ai", 5170L, "2026-12-09T07:12:30Z", online = true)
        )
        assertEquals(5190L, mergedAssistant!!.lastReadMsgId)
        assertEquals("2026-12-09T07:15:00Z", mergedAssistant.readAt)
    }

    @Test
    fun adminOnlyMessages_neverCountExternalCustomersAndParseVisibilityAndDeleteEvents() {
        val stealthJson = org.json.JSONObject(
            """{"id":5310,"room_token":"tok_r1","sender_role":"staff","content":"内部指令","visibility":"admin_only"}"""
        )
        val parsedStealth = Models.parseMessageJson(stealthJson, "tok_r1")
        assertTrue(parsedStealth.isAdminOnly())
        assertEquals("admin_only", parsedStealth.visibility)

        val publicJson = org.json.JSONObject(
            """{"id":5309,"room_token":"tok_r1","sender_role":"staff","content":"公开回复"}"""
        )
        val parsedPublic = Models.parseMessageJson(publicJson, "tok_r1")
        assertFalse(parsedPublic.isAdminOnly())
        assertEquals("public", parsedPublic.visibility)

        val assistant = member("ai:assistant", "项目助手", "ai", 5310L, "2026-12-09T08:15:00Z", online = true)
        val customerMembers = listOf(
            member("staff:小旭", "小旭", "staff", 5320L, online = true),
            member("u_1", "王总", "customer", 5300L, online = true)
        )

        val staffStealthRead = msg(5310L, "staff").apply { visibility = Models.ChatMessage.VISIBILITY_ADMIN_ONLY }
        val staffStealthUnread = msg(5312L, "admin").apply { visibility = Models.ChatMessage.VISIBILITY_ADMIN_ONLY }
        val aiStealth = msg(5311L, "ai").apply { visibility = Models.ChatMessage.VISIBILITY_ADMIN_ONLY }

        // Admin stealth message in customer room shows 助手已读 / 助手未读, NOT customer unread
        assertTrue(ReadReceiptHelper.shouldShowMessageReadStatus(true, staffStealthRead, customerMembers, assistant))
        val readSummary = ReadReceiptHelper.computeMessageReadSummary(staffStealthRead, customerMembers, assistant)
        assertEquals(ReadReceiptHelper.SummaryMode.ASSISTANT, readSummary.mode)
        assertEquals("助手已读", readSummary.label)

        val unreadSummary = ReadReceiptHelper.computeMessageReadSummary(staffStealthUnread, customerMembers, assistant)
        assertEquals(ReadReceiptHelper.SummaryMode.ASSISTANT, unreadSummary.mode)
        assertEquals("助手未读", unreadSummary.label)

        // AI stealth reply MUST NOT show customer unread
        assertFalse(ReadReceiptHelper.shouldShowMessageReadStatus(true, aiStealth, customerMembers, assistant))
        assertEquals("", ReadReceiptHelper.computeMessageReadSummary(aiStealth, customerMembers, assistant).label)

        // Customer side strictly hidden
        assertFalse(ReadReceiptHelper.shouldShowMessageReadStatus(false, staffStealthRead, customerMembers, assistant))

        // message_deleted SSE event parsing
        val delEv = ReadReceiptHelper.parseMessageDeletedEventJson("""{"room_token":"tok_r1","message_id":5306}""")
        assertNotNull(delEv)
        assertEquals("tok_r1", delEv!!.roomToken)
        assertEquals(5306L, delEv.messageId)
        assertNull(ReadReceiptHelper.parseMessageDeletedEventJson("""{"room_token":"tok_r1"}"""))
        assertNull(ReadReceiptHelper.parseMessageDeletedEventJson("""{"message_id":0,"room_token":"tok_r1"}"""))
    }
}
