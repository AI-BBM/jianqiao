package cn.aibbm.jianqiao

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatSendStateHelperTest {

    private fun staffAuth(name: String = "小旭"): Models.AuthState {
        return Models.AuthState().apply {
            authenticated = true
            isAdmin = true
            staffName = name
        }
    }

    private fun userAuth(userId: String = "u_42", nickname: String = "王总"): Models.AuthState {
        return Models.AuthState().apply {
            authenticated = true
            isAdmin = false
            this.userId = userId
            this.nickname = nickname
            this.phoneMasked = "138****0001"
        }
    }

    private fun serverMsg(
        id: Long,
        roomToken: String = "room_1",
        role: String = "staff",
        senderName: String = "小旭",
        content: String = "hello",
        attachmentName: String = "",
        attachmentSize: Long = 0L,
        createdAt: String = "2026-12-06T10:00:00Z"
    ): Models.ChatMessage {
        return Models.ChatMessage().apply {
            this.id = id
            this.roomToken = roomToken
            this.senderRole = role
            this.senderName = senderName
            this.content = content
            this.attachmentName = attachmentName
            this.attachmentSize = attachmentSize
            this.createdAt = createdAt
            this.sendState = Models.ChatMessage.STATE_SENT
        }
    }

    @Test
    fun createOptimisticTextMessage_populatesSendingStateAndUniqueLocalId() {
        val m1 = ChatSendStateHelper.createOptimisticTextMessage(
            roomToken = "room_a",
            content = "马上处理",
            auth = staffAuth("张工"),
            createdAtIso = "2026-12-06T10:01:00Z"
        )
        val m2 = ChatSendStateHelper.createOptimisticTextMessage(
            roomToken = "room_a",
            content = "马上处理",
            auth = staffAuth("张工"),
            createdAtIso = "2026-12-06T10:01:01Z"
        )

        assertEquals(0L, m1.id)
        assertTrue(m1.localId.startsWith("local_"))
        assertNotEquals(m1.localId, m2.localId)
        assertEquals(Models.ChatMessage.STATE_SENDING, m1.sendState)
        assertTrue(m1.isSending())
        assertTrue(m1.isLocalPendingOrFailed())
        assertFalse(m1.isServerMessage())
        assertEquals("staff", m1.senderRole)
        assertEquals("张工", m1.senderName)
        assertEquals("马上处理", m1.content)
        assertEquals("room_a", m1.roomToken)
    }

    @Test
    fun createOptimisticAttachmentMessage_populatesLocalPathAndCustomerIdentity() {
        val msg = ChatSendStateHelper.createOptimisticAttachmentMessage(
            roomToken = "room_b",
            fileName = "合同扫描.png",
            mimeType = "image/png",
            fileSize = 20480L,
            localAttachmentPath = "/cache/outbox/local_1_contract.png",
            auth = userAuth("u_99", "李老师"),
            createdAtIso = "2026-12-06T10:02:00Z"
        )

        assertEquals(0L, msg.id)
        assertEquals(Models.ChatMessage.STATE_SENDING, msg.sendState)
        assertEquals("customer", msg.senderRole)
        assertEquals("李老师", msg.senderName)
        assertEquals("u_99", msg.senderId)
        assertEquals("合同扫描.png", msg.attachmentName)
        assertEquals("image/png", msg.attachmentMime)
        assertEquals(20480L, msg.attachmentSize)
        assertEquals("/cache/outbox/local_1_contract.png", msg.localAttachmentPath)
        assertTrue(msg.hasAttachment())
        assertTrue(msg.isImageAttachment())
    }

    @Test
    fun httpResponseFirstThenSse_replacesLocalOnceWithoutDuplicate() {
        val existing = mutableListOf(serverMsg(100, content = "旧消息"))
        val local = ChatSendStateHelper.createOptimisticTextMessage(
            roomToken = "room_1",
            content = "新消息",
            auth = staffAuth(),
            createdAtIso = "2026-12-06T10:05:00Z",
            localId = "local_http_first"
        )
        existing.add(local)

        val srv = serverMsg(101, content = "新消息")
        // 1. HTTP response arrives first
        val afterHttp = ChatSendStateHelper.reconcileSendSuccess(existing, "local_http_first", srv)
        assertEquals(2, afterHttp.size)
        assertEquals(100L, afterHttp[0].id)
        assertEquals(101L, afterHttp[1].id)
        assertEquals(Models.ChatMessage.STATE_SENT, afterHttp[1].sendState)

        // 2. SSE arrives later for the same server message
        val afterSse = ChatSendStateHelper.mergeIncomingServerMessage(afterHttp, srv, isMine = true)
        assertEquals(2, afterSse.messages.size)
        assertNull(afterSse.matchedLocalId)
        assertEquals(101L, afterSse.messages[1].id)
    }

    @Test
    fun sseFirstThenHttpResponse_deduplicatesRaceCleanly() {
        val existing = mutableListOf(serverMsg(100, content = "旧消息"))
        val local = ChatSendStateHelper.createOptimisticTextMessage(
            roomToken = "room_1",
            content = "竞态测试消息",
            auth = staffAuth(),
            createdAtIso = "2026-12-06T10:05:00Z",
            localId = "local_sse_first"
        )
        existing.add(local)

        val srv = serverMsg(105, content = "竞态测试消息")
        // 1. SSE arrives BEFORE HTTP response returns
        val afterSse = ChatSendStateHelper.mergeIncomingServerMessage(existing, srv, isMine = true)
        assertEquals(2, afterSse.messages.size)
        assertEquals("local_sse_first", afterSse.matchedLocalId)
        assertEquals(105L, afterSse.messages[1].id)
        assertEquals(Models.ChatMessage.STATE_SENT, afterSse.messages[1].sendState)

        // 2. HTTP response returns afterwards for local_sse_first
        val afterHttp = ChatSendStateHelper.reconcileSendSuccess(afterSse.messages, "local_sse_first", srv)
        assertEquals(2, afterHttp.size)
        assertEquals(100L, afterHttp[0].id)
        assertEquals(105L, afterHttp[1].id)
    }

    @Test
    fun rapidDuplicateTextSends_sseMatchesFifoWithoutCollapsingSecondMessage() {
        val local1 = ChatSendStateHelper.createOptimisticTextMessage(
            roomToken = "room_1",
            content = "收到",
            auth = staffAuth(),
            createdAtIso = "2026-12-06T10:05:00Z",
            localId = "local_dup_1"
        )
        val local2 = ChatSendStateHelper.createOptimisticTextMessage(
            roomToken = "room_1",
            content = "收到",
            auth = staffAuth(),
            createdAtIso = "2026-12-06T10:05:01Z",
            localId = "local_dup_2"
        )
        val list0 = listOf(local1, local2)

        val sse1 = ChatSendStateHelper.mergeIncomingServerMessage(list0, serverMsg(201, content = "收到"), isMine = true)
        assertEquals("local_dup_1", sse1.matchedLocalId)
        assertEquals(2, sse1.messages.size)
        assertEquals(201L, sse1.messages[0].id)
        assertEquals("local_dup_2", sse1.messages[1].localId)
        assertEquals(Models.ChatMessage.STATE_SENDING, sse1.messages[1].sendState)

        val sse2 = ChatSendStateHelper.mergeIncomingServerMessage(sse1.messages, serverMsg(202, content = "收到"), isMine = true)
        assertEquals("local_dup_2", sse2.matchedLocalId)
        assertEquals(2, sse2.messages.size)
        assertEquals(201L, sse2.messages[0].id)
        assertEquals(202L, sse2.messages[1].id)
    }

    @Test
    fun sseAttachmentRace_matchesSendingAttachmentByNameAndSize() {
        val localAtt = ChatSendStateHelper.createOptimisticAttachmentMessage(
            roomToken = "room_1",
            fileName = "报价单.pdf",
            mimeType = "application/pdf",
            fileSize = 51200L,
            localAttachmentPath = "/cache/outbox/local_att_1.pdf",
            auth = staffAuth(),
            createdAtIso = "2026-12-06T10:06:00Z",
            localId = "local_att_1"
        )
        val srvAtt = serverMsg(
            id = 301,
            roomToken = "room_1",
            role = "staff",
            content = "",
            attachmentName = "报价单.pdf",
            attachmentSize = 51200L
        )

        val res = ChatSendStateHelper.mergeIncomingServerMessage(listOf(localAtt), srvAtt, isMine = true)
        assertEquals("local_att_1", res.matchedLocalId)
        assertEquals("/cache/outbox/local_att_1.pdf", res.matchedLocalAttachmentPath)
        assertEquals(1, res.messages.size)
        assertEquals(301L, res.messages[0].id)
    }

    @Test
    fun sseDoesNotSwallowFailedMessage() {
        val failed = ChatSendStateHelper.createOptimisticTextMessage(
            roomToken = "room_1",
            content = "你好",
            auth = staffAuth(),
            createdAtIso = "2026-12-06T09:00:00Z",
            localId = "local_failed_old"
        ).apply {
            sendState = Models.ChatMessage.STATE_FAILED
            failReason = "网络未连接"
        }

        val incoming = serverMsg(401, content = "你好")
        val res = ChatSendStateHelper.mergeIncomingServerMessage(listOf(failed), incoming, isMine = true)
        assertNull(res.matchedLocalId)
        assertEquals(2, res.messages.size)
        assertEquals("local_failed_old", res.messages[0].localId)
        assertEquals(Models.ChatMessage.STATE_FAILED, res.messages[0].sendState)
        assertEquals(401L, res.messages[1].id)
    }

    @Test
    fun downgradeSendingToFailed_onlyConvertsSendingMessages() {
        val sent = serverMsg(10, content = "已发出")
        val sending = ChatSendStateHelper.createOptimisticTextMessage(
            roomToken = "room_1",
            content = "卡在发送中",
            auth = staffAuth(),
            createdAtIso = "2026-12-06T10:00:00Z",
            localId = "local_stuck"
        )
        val alreadyFailed = ChatSendStateHelper.createOptimisticTextMessage(
            roomToken = "room_1",
            content = "之前失败的",
            auth = staffAuth(),
            createdAtIso = "2026-12-06T09:50:00Z",
            localId = "local_prev_fail"
        ).apply {
            sendState = Models.ChatMessage.STATE_FAILED
            failReason = "自定义失败原因"
        }

        val updated = ChatSendStateHelper.downgradeSendingToFailed(listOf(sent, sending, alreadyFailed))
        assertEquals(Models.ChatMessage.STATE_SENT, updated[0].sendState)
        assertEquals(Models.ChatMessage.STATE_FAILED, updated[1].sendState)
        assertTrue(updated[1].failReason.isNotEmpty())
        assertEquals(Models.ChatMessage.STATE_FAILED, updated[2].sendState)
        assertEquals("自定义失败原因", updated[2].failReason)
    }

    @Test
    fun mergeServerWithLocalOutbox_keepsServerSortedAndAppendsLocalAtTail() {
        val localFailed = ChatSendStateHelper.createOptimisticTextMessage(
            roomToken = "room_1",
            content = "断网发失败的",
            auth = staffAuth(),
            createdAtIso = "2026-12-06T10:10:00Z",
            localId = "local_f1"
        ).apply {
            sendState = Models.ChatMessage.STATE_FAILED
            failReason = "网络未连接"
        }
        val localSending = ChatSendStateHelper.createOptimisticTextMessage(
            roomToken = "room_1",
            content = "正在发送中",
            auth = staffAuth(),
            createdAtIso = "2026-12-06T10:11:00Z",
            localId = "local_s1"
        )

        val current = listOf(serverMsg(10), serverMsg(11), localFailed, localSending)
        val incremental = listOf(serverMsg(12), serverMsg(11), serverMsg(13))

        val merged = ChatSendStateHelper.mergeServerMessagesPreservingLocal(current, incremental)
        assertEquals(6, merged.size)
        assertEquals(10L, merged[0].id)
        assertEquals(11L, merged[1].id)
        assertEquals(12L, merged[2].id)
        assertEquals(13L, merged[3].id)
        assertEquals("local_f1", merged[4].localId)
        assertEquals("local_s1", merged[5].localId)
    }

    @Test
    fun extractOldestAndLatestServerId_ignoresLocalZeroIdMessages() {
        val localHead = ChatSendStateHelper.createOptimisticTextMessage(
            roomToken = "room_1",
            content = "local",
            auth = staffAuth(),
            createdAtIso = "2026-12-06T10:00:00Z",
            localId = "local_1"
        )
        val list = listOf(localHead, serverMsg(50), serverMsg(88), localHead)
        assertEquals(50L, ChatSendStateHelper.extractOldestServerId(list))
        assertEquals(88L, ChatSendStateHelper.extractLatestServerId(list))

        val onlyLocal = listOf(localHead)
        assertEquals(0L, ChatSendStateHelper.extractOldestServerId(onlyLocal))
        assertEquals(0L, ChatSendStateHelper.extractLatestServerId(onlyLocal))
    }

    @Test
    fun sanitizeFailReason_mapsCommonNetworkErrorsToFriendlyChinese() {
        assertEquals("网络未连接，请检查网络", ChatSendStateHelper.sanitizeFailReason("Unable to resolve host \"chat.aibbm.cn\": No address associated with hostname"))
        assertEquals("网络请求超时，请稍后重试", ChatSendStateHelper.sanitizeFailReason("java.net.SocketTimeoutException: timeout"))
        assertEquals("服务器连接失败，请稍后重试", ChatSendStateHelper.sanitizeFailReason("Failed to connect to /1.2.3.4:443"))
        assertEquals("发送失败，请重试", ChatSendStateHelper.sanitizeFailReason(""))
        assertEquals("房间已归档", ChatSendStateHelper.sanitizeFailReason("房间已归档"))
    }
}
