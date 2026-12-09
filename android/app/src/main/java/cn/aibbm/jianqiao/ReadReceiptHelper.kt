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

    data class MessageReadSummary(
        val total: Int,
        val readCount: Int,
        val unreadCount: Int,
        val status: ReadStatus,
        val label: String,
        val readMembers: List<Models.RoomMember>,
        val unreadMembers: List<Models.RoomMember>
    )

    data class ApplyResult(
        val members: List<Models.RoomMember>,
        val matched: Boolean,
        val changed: Boolean
    )

    @JvmStatic
    fun isCustomerRole(role: String?): Boolean {
        val r = role?.trim()?.lowercase(Locale.ROOT) ?: ""
        return r == "customer" || r == "user"
    }

    @JvmStatic
    fun isOfficialOrAiSenderRole(role: String?): Boolean {
        val r = role?.trim()?.lowercase(Locale.ROOT) ?: ""
        return r == "staff" || r == "admin" || r == "ai" || r == "assistant" || r == "bot"
    }

    @JvmStatic
    fun extractCustomerMembers(members: List<Models.RoomMember>?): List<Models.RoomMember> {
        if (members.isNullOrEmpty()) return emptyList()
        return members.filter { isCustomerRole(it.role) }
    }

    @JvmStatic
    fun shouldShowMessageReadStatus(
        isAdmin: Boolean,
        msg: Models.ChatMessage?,
        members: List<Models.RoomMember>?
    ): Boolean {
        if (!isAdmin || msg == null) return false
        if (!msg.isServerMessage()) return false
        if (msg.isSystemNotice()) return false
        if (!isOfficialOrAiSenderRole(msg.senderRole)) return false
        return extractCustomerMembers(members).isNotEmpty()
    }

    @JvmStatic
    fun computeMessageReadSummary(
        msg: Models.ChatMessage?,
        members: List<Models.RoomMember>?
    ): MessageReadSummary {
        val msgId = msg?.id ?: 0L
        val customers = extractCustomerMembers(members)
        if (msgId <= 0L || customers.isEmpty()) {
            return MessageReadSummary(
                total = 0,
                readCount = 0,
                unreadCount = 0,
                status = ReadStatus.UNREAD,
                label = "",
                readMembers = emptyList(),
                unreadMembers = emptyList()
            )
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
            unreadMembers = unreadMembers
        )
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
