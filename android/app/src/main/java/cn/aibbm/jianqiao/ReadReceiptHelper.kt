package cn.aibbm.jianqiao

import org.json.JSONObject
import java.text.Collator
import java.util.Locale
import kotlin.math.max

/**
 * Pure Kotlin helper for admin-only message-level read receipts, aligned 100% with
 * web/src/utils/readReceipts.js. Zero android.* dependencies for deterministic JVM JUnit coverage.
 */
object ReadReceiptHelper {

    enum class ReadStatus {
        UNREAD,
        PARTIAL,
        ALL
    }

    enum class SummaryMode {
        CUSTOMERS,
        ASSISTANT
    }

    data class AssistantReadStatus(
        val assistant: Models.RoomMember,
        val isRead: Boolean,
        val readAt: String
    )

    data class MessageReadSummary(
        val total: Int,
        val readCount: Int,
        val unreadCount: Int,
        val status: ReadStatus,
        val label: String,
        val readMembers: List<Models.RoomMember>,
        val unreadMembers: List<Models.RoomMember>,
        val mode: SummaryMode = SummaryMode.CUSTOMERS,
        val assistantStatus: AssistantReadStatus? = null
    )

    data class ApplyResult(
        val members: List<Models.RoomMember>,
        val matched: Boolean,
        val changed: Boolean
    )

    data class AssistantApplyResult(
        val assistant: Models.RoomMember?,
        val matched: Boolean,
        val changed: Boolean
    )

    @JvmStatic
    fun isCustomerRole(role: String?): Boolean {
        val r = role?.trim()?.lowercase(Locale.ROOT) ?: ""
        return r == "customer" || r == "user"
    }

    @JvmStatic
    fun isOfficialSenderRole(role: String?): Boolean {
        val r = role?.trim()?.lowercase(Locale.ROOT) ?: ""
        return r == "staff" || r == "admin"
    }

    @JvmStatic
    fun isAiSenderRole(role: String?): Boolean {
        val r = role?.trim()?.lowercase(Locale.ROOT) ?: ""
        return r == "ai" || r == "assistant" || r == "bot"
    }

    @JvmStatic
    fun isOfficialOrAiSenderRole(role: String?): Boolean {
        return isOfficialSenderRole(role) || isAiSenderRole(role)
    }

    @JvmStatic
    fun extractCustomerMembers(members: List<Models.RoomMember>?): List<Models.RoomMember> {
        if (members.isNullOrEmpty()) return emptyList()
        return members.filter { isCustomerRole(it.role) }
    }

    private fun buildAssistantStatus(msgId: Long, assistant: Models.RoomMember?): AssistantReadStatus? {
        if (msgId <= 0L || assistant == null) return null
        val normalized = cloneMember(assistant).apply {
            memberId = memberId?.trim().orEmpty().ifEmpty { "ai:assistant" }
            name = name?.trim().orEmpty().ifEmpty { "项目助手" }
            role = role?.trim()?.lowercase(Locale.ROOT).orEmpty().ifEmpty { "ai" }
            lastReadMsgId = max(0L, lastReadMsgId)
            readAt = readAt?.trim().orEmpty()
        }
        return AssistantReadStatus(
            assistant = normalized,
            isRead = normalized.lastReadMsgId >= msgId,
            readAt = normalized.readAt ?: ""
        )
    }

    @JvmStatic
    @JvmOverloads
    fun shouldShowMessageReadStatus(
        isAdmin: Boolean,
        msg: Models.ChatMessage?,
        members: List<Models.RoomMember>?,
        assistant: Models.RoomMember? = null
    ): Boolean {
        if (!isAdmin || msg == null) return false
        if (!msg.isServerMessage()) return false
        if (msg.isSystemNotice()) return false

        val hasCustomers = extractCustomerMembers(members).isNotEmpty()
        val hasAssistant = assistant != null

        if (msg.isAdminOnly()) {
            // Stealth (admin_only) messages are invisible to external customers
            return if (isAiSenderRole(msg.senderRole)) false else hasAssistant
        }

        if (isCustomerRole(msg.senderRole)) {
            return hasAssistant
        }
        if (isOfficialSenderRole(msg.senderRole)) {
            return hasCustomers || hasAssistant
        }
        if (isAiSenderRole(msg.senderRole)) {
            return hasCustomers
        }
        return false
    }

    @JvmStatic
    @JvmOverloads
    fun computeMessageReadSummary(
        msg: Models.ChatMessage?,
        members: List<Models.RoomMember>?,
        assistant: Models.RoomMember? = null
    ): MessageReadSummary {
        val empty = MessageReadSummary(
            total = 0,
            readCount = 0,
            unreadCount = 0,
            status = ReadStatus.UNREAD,
            label = "",
            readMembers = emptyList(),
            unreadMembers = emptyList(),
            mode = SummaryMode.CUSTOMERS,
            assistantStatus = null
        )
        val msgId = msg?.id ?: 0L
        if (msg == null || msgId <= 0L || msg.isSystemNotice()) {
            return empty
        }

        val customers = extractCustomerMembers(members)
        val assistantStatus = buildAssistantStatus(msgId, assistant)

        fun buildAssistantOnlySummary(): MessageReadSummary {
            if (assistantStatus == null) return empty
            val isRead = assistantStatus.isRead
            return MessageReadSummary(
                total = 1,
                readCount = if (isRead) 1 else 0,
                unreadCount = if (isRead) 0 else 1,
                status = if (isRead) ReadStatus.ALL else ReadStatus.UNREAD,
                label = if (isRead) "助手已读" else "助手未读",
                readMembers = if (isRead) listOf(assistantStatus.assistant) else emptyList(),
                unreadMembers = if (isRead) emptyList() else listOf(assistantStatus.assistant),
                mode = SummaryMode.ASSISTANT,
                assistantStatus = assistantStatus
            )
        }

        // Stealth (admin_only) messages are invisible to external customers:
        // admin stealth messages track assistant read only; AI stealth replies hide read status
        if (msg.isAdminOnly()) {
            return if (isAiSenderRole(msg.senderRole)) empty else buildAssistantOnlySummary()
        }

        // Plan C:
        // 1) Customer message -> show assistant read/unread
        if (isCustomerRole(msg.senderRole)) {
            return buildAssistantOnlySummary()
        }
        // 2) Official/Admin message -> customers when customers exist (+ assistantStatus for modal),
        //    else assistant read/unread for internal-only rooms
        if (isOfficialSenderRole(msg.senderRole)) {
            if (customers.isEmpty()) {
                return buildAssistantOnlySummary()
            }
        } else if (isAiSenderRole(msg.senderRole)) {
            // 3) AI message -> customers only when customers exist
            if (customers.isEmpty()) {
                return empty
            }
        } else {
            return empty
        }

        val readMembers = ArrayList<Models.RoomMember>()
        val unreadMembers = ArrayList<Models.RoomMember>()
        for (c in customers) {
            if (c.lastReadMsgId >= msgId) {
                readMembers.add(c)
            } else {
                unreadMembers.add(c)
            }
        }

        val collator = Collator.getInstance(Locale.CHINA)
        readMembers.sortWith { a, b ->
            val tsA = RoomMembersHelper.parseIsoTimestampMs(a.readAt)
            val tsB = RoomMembersHelper.parseIsoTimestampMs(b.readAt)
            if (tsB != tsA) return@sortWith tsB.compareTo(tsA)
            collator.compare(a.name ?: "", b.name ?: "")
        }

        unreadMembers.sortWith { a, b ->
            val onlineDiff = (if (b.online) 1 else 0) - (if (a.online) 1 else 0)
            if (onlineDiff != 0) return@sortWith onlineDiff
            collator.compare(a.name ?: "", b.name ?: "")
        }

        val total = customers.size
        val readCount = readMembers.size
        val unreadCount = unreadMembers.size

        val status = when {
            readCount >= total -> ReadStatus.ALL
            readCount > 0 -> ReadStatus.PARTIAL
            else -> ReadStatus.UNREAD
        }

        val label = when {
            total == 1 -> if (readCount >= 1) "已读" else "未读"
            readCount >= total -> "全部已读"
            readCount > 0 -> "$readCount/${total}人已读"
            else -> "未读"
        }

        return MessageReadSummary(
            total = total,
            readCount = readCount,
            unreadCount = unreadCount,
            status = status,
            label = label,
            readMembers = readMembers,
            unreadMembers = unreadMembers,
            mode = SummaryMode.CUSTOMERS,
            assistantStatus = if (isOfficialSenderRole(msg.senderRole)) assistantStatus else null
        )
    }

    @JvmStatic
    fun applyReadReceiptToAssistant(
        assistant: Models.RoomMember?,
        receipt: Models.ReadReceiptEvent?
    ): AssistantApplyResult {
        if (receipt == null) {
            return AssistantApplyResult(assistant, matched = false, changed = false)
        }
        val memberId = receipt.memberId?.trim().orEmpty()
        val role = receipt.role?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (!RoomMembersHelper.isAiRole(role) && memberId != "ai:assistant") {
            return AssistantApplyResult(assistant, matched = false, changed = false)
        }

        val incomingId = max(0L, receipt.lastReadMsgId)
        val incomingReadAt = receipt.readAt?.trim().orEmpty()
        val incomingName = receipt.name?.trim().orEmpty()

        if (assistant == null) {
            val created = Models.RoomMember().apply {
                this.memberId = memberId.ifEmpty { "ai:assistant" }
                this.name = incomingName.ifEmpty { "项目助手" }
                this.role = role.ifEmpty { "ai" }
                this.online = true
                this.isSelf = false
                this.lastReadMsgId = incomingId
                this.readAt = incomingReadAt
            }
            return AssistantApplyResult(created, matched = false, changed = true)
        }

        val prevId = max(0L, assistant.lastReadMsgId)
        val prevReadAt = assistant.readAt?.trim().orEmpty()
        if (incomingId < prevId) {
            return AssistantApplyResult(cloneMember(assistant), matched = true, changed = false)
        }

        var nextReadAt = prevReadAt
        if (incomingId > prevId) {
            if (incomingReadAt.isNotEmpty()) nextReadAt = incomingReadAt
        } else if (incomingReadAt.isNotEmpty()) {
            val prevTs = RoomMembersHelper.parseIsoTimestampMs(prevReadAt)
            val nextTs = RoomMembersHelper.parseIsoTimestampMs(incomingReadAt)
            if (prevReadAt.isEmpty() || (nextTs > 0L && nextTs > prevTs)) {
                nextReadAt = incomingReadAt
            }
        }

        val nextName = if (incomingName.isNotEmpty()) incomingName else (assistant.name ?: "项目助手")
        val changed = incomingId != prevId || nextReadAt != prevReadAt || nextName != (assistant.name ?: "")
        if (!changed) {
            return AssistantApplyResult(cloneMember(assistant), matched = true, changed = false)
        }

        val updated = cloneMember(assistant).apply {
            this.name = nextName
            this.lastReadMsgId = incomingId
            this.readAt = nextReadAt
        }
        return AssistantApplyResult(updated, matched = true, changed = true)
    }

    @JvmStatic
    fun mergeAssistantReadCursor(
        prevAssistant: Models.RoomMember?,
        nextAssistant: Models.RoomMember?
    ): Models.RoomMember? {
        if (nextAssistant == null) return null
        val cloned = cloneMember(nextAssistant)
        if (prevAssistant == null) return cloned

        val prevId = max(0L, prevAssistant.lastReadMsgId)
        val nextId = max(0L, cloned.lastReadMsgId)
        if (prevId > nextId) {
            cloned.lastReadMsgId = prevId
            if (!prevAssistant.readAt.isNullOrBlank()) {
                cloned.readAt = prevAssistant.readAt.trim()
            }
        } else if (prevId == nextId && cloned.readAt.isNullOrBlank() && !prevAssistant.readAt.isNullOrBlank()) {
            cloned.readAt = prevAssistant.readAt.trim()
        }
        return cloned
    }

    @JvmStatic
    fun parseMessageDeletedEventJson(rawBody: String?): Models.MessageDeletedEvent? {
        if (rawBody.isNullOrBlank()) return null
        return try {
            val obj = JSONObject(rawBody)
            val roomToken = obj.optString("room_token", "").trim()
            val messageId = obj.optLong("message_id", 0L)
            if (roomToken.isEmpty() || messageId <= 0L) return null
            Models.MessageDeletedEvent().apply {
                this.roomToken = roomToken
                this.messageId = messageId
            }
        } catch (_: Exception) {
            null
        }
    }

    @JvmStatic
    fun parseReadReceiptEventJson(rawBody: String?): Models.ReadReceiptEvent? {
        if (rawBody.isNullOrBlank()) return null
        return try {
            val obj = JSONObject(rawBody)
            val roomToken = obj.optString("room_token", "").trim()
            val memberId = obj.optString("member_id", obj.optString("memberId", "")).trim()
            if (roomToken.isEmpty() || memberId.isEmpty()) return null
            Models.ReadReceiptEvent().apply {
                this.roomToken = roomToken
                this.memberId = memberId
                this.role = obj.optString("role", "customer").trim().lowercase(Locale.ROOT).ifEmpty { "customer" }
                this.name = obj.optString("name", "").trim()
                this.lastReadMsgId = max(0L, obj.optLong("last_read_msg_id", obj.optLong("lastReadMsgId", 0L)))
                this.readAt = obj.optString("read_at", obj.optString("readAt", "")).trim()
            }
        } catch (_: Exception) {
            null
        }
    }

    @JvmStatic
    fun applyReadReceiptToMembers(
        members: List<Models.RoomMember>?,
        receipt: Models.ReadReceiptEvent?
    ): ApplyResult {
        val base = members ?: emptyList()
        if (receipt == null) {
            return ApplyResult(base, matched = false, changed = false)
        }
        val memberId = receipt.memberId?.trim().orEmpty()
        val role = receipt.role?.trim()?.lowercase(Locale.ROOT).orEmpty().ifEmpty { "customer" }
        val name = receipt.name?.trim().orEmpty()
        val incomingId = max(0L, receipt.lastReadMsgId)
        val incomingReadAt = receipt.readAt?.trim().orEmpty()

        if (memberId.isEmpty() || RoomMembersHelper.isAiRole(role)) {
            return ApplyResult(base, matched = false, changed = false)
        }

        val copy = ArrayList<Models.RoomMember>(base.size + 1)
        var matched = false
        var changed = false

        for (prev in base) {
            if (prev.memberId?.trim() == memberId) {
                matched = true
                val prevId = max(0L, prev.lastReadMsgId)
                val prevReadAt = prev.readAt?.trim().orEmpty()
                if (incomingId < prevId) {
                    copy.add(cloneMember(prev))
                } else {
                    var nextReadAt = prevReadAt
                    if (incomingId > prevId) {
                        if (incomingReadAt.isNotEmpty()) nextReadAt = incomingReadAt
                    } else if (incomingReadAt.isNotEmpty()) {
                        val prevTs = RoomMembersHelper.parseIsoTimestampMs(prevReadAt)
                        val nextTs = RoomMembersHelper.parseIsoTimestampMs(incomingReadAt)
                        if (prevReadAt.isEmpty() || (nextTs > 0L && nextTs > prevTs)) {
                            nextReadAt = incomingReadAt
                        }
                    }
                    val nextName = if (name.isNotEmpty()) name else (prev.name ?: "成员")
                    if (incomingId != prevId || nextReadAt != prevReadAt || nextName != (prev.name ?: "")) {
                        changed = true
                    }
                    copy.add(cloneMember(prev).apply {
                        this.name = nextName
                        this.lastReadMsgId = incomingId
                        this.readAt = nextReadAt
                    })
                }
            } else {
                copy.add(cloneMember(prev))
            }
        }

        if (!matched) {
            val added = Models.RoomMember().apply {
                this.memberId = memberId
                this.name = if (name.isNotEmpty()) name else "客户"
                this.role = role
                this.online = true
                this.isSelf = false
                this.lastSeenAt = incomingReadAt
                this.lastReadMsgId = incomingId
                this.readAt = incomingReadAt
            }
            copy.add(added)
            changed = true
        }

        return ApplyResult(copy, matched = matched, changed = changed)
    }

    private fun cloneMember(src: Models.RoomMember): Models.RoomMember {
        return Models.RoomMember().apply {
            memberId = src.memberId
            name = src.name
            role = src.role
            online = src.online
            isSelf = src.isSelf
            joinedAt = src.joinedAt
            lastSeenAt = src.lastSeenAt
            lastReadMsgId = src.lastReadMsgId
            readAt = src.readAt
        }
    }

    @JvmStatic
    fun mergeRoomMembersReadCursors(
        prevMembers: List<Models.RoomMember>?,
        nextMembers: List<Models.RoomMember>?
    ): List<Models.RoomMember> {
        val nextList = nextMembers ?: return emptyList()
        if (prevMembers.isNullOrEmpty() || nextList.isEmpty()) {
            return nextList.map { cloneMember(it) }
        }
        val prevById = HashMap<String, Models.RoomMember>(prevMembers.size)
        for (m in prevMembers) {
            val id = m.memberId?.trim().orEmpty()
            if (id.isNotEmpty()) prevById[id] = m
        }
        val out = ArrayList<Models.RoomMember>(nextList.size)
        for (m in nextList) {
            val cloned = cloneMember(m)
            val id = cloned.memberId?.trim().orEmpty()
            val prev = if (id.isNotEmpty()) prevById[id] else null
            if (prev != null) {
                val prevId = max(0L, prev.lastReadMsgId)
                val nextId = max(0L, cloned.lastReadMsgId)
                if (prevId > nextId) {
                    cloned.lastReadMsgId = prevId
                    if (!prev.readAt.isNullOrBlank()) {
                        cloned.readAt = prev.readAt.trim()
                    }
                } else if (prevId == nextId && cloned.readAt.isNullOrBlank() && !prev.readAt.isNullOrBlank()) {
                    cloned.readAt = prev.readAt.trim()
                }
            }
            out.add(cloned)
        }
        return out
    }

    @JvmStatic
    @JvmOverloads
    fun formatReadAt(raw: String?, nowMs: Long = System.currentTimeMillis()): String {
        return RoomMembersHelper.formatLastSeen(raw, nowMs)
    }
}
