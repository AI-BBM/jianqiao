package cn.aibbm.jianqiao

import java.util.Locale
import java.util.UUID

/**
 * Pure JVM-testable state machine for WeChat-style optimistic message sending,
 * HTTP/SSE race deduplication, restart downgrade, and local/server list merging.
 */
object ChatSendStateHelper {

    data class MergeIncomingResult(
        val messages: List<Models.ChatMessage>,
        val matchedLocalId: String?,
        val matchedLocalAttachmentPath: String?,
        val updatedExisting: Boolean
    )

    @JvmStatic
    fun generateLocalId(): String {
        return "local_" + UUID.randomUUID().toString().replace("-", "")
    }

    @JvmStatic
    @JvmOverloads
    fun createOptimisticTextMessage(
        roomToken: String,
        content: String,
        auth: Models.AuthState,
        createdAtIso: String,
        localId: String = generateLocalId()
    ): Models.ChatMessage {
        return Models.ChatMessage().apply {
            this.id = 0L
            this.localId = localId
            this.sendState = Models.ChatMessage.STATE_SENDING
            this.roomToken = roomToken
            this.msgType = "text"
            this.content = content
            this.createdAt = createdAtIso
            this.failReason = ""
            applySenderIdentity(this, auth)
        }
    }

    @JvmStatic
    @JvmOverloads
    fun createOptimisticAttachmentMessage(
        roomToken: String,
        fileName: String,
        mimeType: String,
        fileSize: Long,
        localAttachmentPath: String,
        auth: Models.AuthState,
        createdAtIso: String,
        localId: String = generateLocalId()
    ): Models.ChatMessage {
        val safeMime = mimeType.trim().ifEmpty { AppState.resolveMimeType(fileName, "application/octet-stream") }
        return Models.ChatMessage().apply {
            this.id = 0L
            this.localId = localId
            this.sendState = Models.ChatMessage.STATE_SENDING
            this.roomToken = roomToken
            this.msgType = if (safeMime.lowercase(Locale.ROOT).startsWith("image/")) "image" else "file"
            this.content = ""
            this.attachmentName = fileName.trim().ifEmpty { "附件文件" }
            this.attachmentMime = safeMime
            this.attachmentSize = fileSize.coerceAtLeast(0L)
            this.localAttachmentPath = localAttachmentPath
            this.createdAt = createdAtIso
            this.failReason = ""
            applySenderIdentity(this, auth)
        }
    }

    private fun applySenderIdentity(msg: Models.ChatMessage, auth: Models.AuthState) {
        if (auth.isAdmin) {
            msg.senderRole = "staff"
            msg.senderName = auth.staffName?.trim()?.ifEmpty { ChatMentionHelper.OFFICIAL_STAFF_NAME }
                ?: ChatMentionHelper.OFFICIAL_STAFF_NAME
            msg.senderId = ""
        } else {
            msg.senderRole = "customer"
            val nick = auth.nickname?.trim().orEmpty()
            val masked = auth.phoneMasked?.trim().orEmpty()
            msg.senderName = when {
                nick.isNotEmpty() -> nick
                masked.isNotEmpty() -> masked
                else -> "我"
            }
            msg.senderId = auth.userId?.trim().orEmpty()
        }
    }

    @JvmStatic
    fun reconcileSendSuccess(
        current: List<Models.ChatMessage>,
        localId: String,
        serverMsg: Models.ChatMessage
    ): List<Models.ChatMessage> {
        val normalizedServer = copyAsSentServerMessage(serverMsg)
        val out = ArrayList<Models.ChatMessage>(current.size + 1)
        var replaced = false
        for (m in current) {
            if (localId.isNotEmpty() && m.localId == localId) {
                if (!replaced) {
                    out.add(normalizedServer)
                    replaced = true
                }
                continue
            }
            if (normalizedServer.id > 0L && m.id == normalizedServer.id) {
                if (!replaced) {
                    out.add(normalizedServer)
                    replaced = true
                }
                continue
            }
            out.add(m)
        }
        if (!replaced) {
            out.add(normalizedServer)
        }
        return out
    }

    @JvmStatic
    fun mergeIncomingServerMessage(
        current: List<Models.ChatMessage>,
        incoming: Models.ChatMessage,
        isMine: Boolean
    ): MergeIncomingResult {
        val normalized = copyAsSentServerMessage(incoming)
        val out = ArrayList<Models.ChatMessage>(current.size + 1)

        // 1. Exact server ID match -> update in place
        if (normalized.id > 0L) {
            var foundIdx = -1
            for (i in current.indices) {
                if (current[i].id == normalized.id) {
                    foundIdx = i
                    break
                }
            }
            if (foundIdx >= 0) {
                for (i in current.indices) {
                    out.add(if (i == foundIdx) normalized else current[i])
                }
                return MergeIncomingResult(
                    out,
                    matchedLocalId = null,
                    matchedLocalAttachmentPath = null,
                    updatedExisting = true
                )
            }
        }

        // 2. If message is mine, deduplicate FIFO against an in-flight STATE_SENDING optimistic message
        if (isMine) {
            var matchedIdx = -1
            var matchedLocalId: String? = null
            var matchedLocalAttPath: String? = null
            for (i in current.indices) {
                val candidate = current[i]
                if (matchesSendingOptimistic(candidate, normalized)) {
                    matchedIdx = i
                    matchedLocalId = candidate.localId
                    matchedLocalAttPath = candidate.localAttachmentPath?.takeIf { it.isNotEmpty() }
                    break
                }
            }
            if (matchedIdx >= 0) {
                for (i in current.indices) {
                    out.add(if (i == matchedIdx) normalized else current[i])
                }
                return MergeIncomingResult(
                    out,
                    matchedLocalId = matchedLocalId,
                    matchedLocalAttachmentPath = matchedLocalAttPath,
                    updatedExisting = true
                )
            }
        }

        // 3. Otherwise append cleanly
        out.addAll(current)
        out.add(normalized)
        return MergeIncomingResult(
            out,
            matchedLocalId = null,
            matchedLocalAttachmentPath = null,
            updatedExisting = false
        )
    }

    @JvmStatic
    fun matchesSendingOptimistic(local: Models.ChatMessage, server: Models.ChatMessage): Boolean {
        if (local.sendState != Models.ChatMessage.STATE_SENDING) return false
        if (local.localId.isNullOrEmpty()) return false
        if (local.roomToken.isNotEmpty() && server.roomToken.isNotEmpty() && local.roomToken != server.roomToken) {
            return false
        }
        if (roleCategory(local.senderRole) != roleCategory(server.senderRole)) {
            return false
        }
        val localHasAtt = local.hasAttachment()
        val serverHasAtt = server.hasAttachment()
        if (localHasAtt || serverHasAtt) {
            if (!localHasAtt || !serverHasAtt) return false
            val ln = local.attachmentName?.trim().orEmpty()
            val sn = server.attachmentName?.trim().orEmpty()
            if (ln.isEmpty() || !ln.equals(sn, ignoreCase = true)) return false
            if (local.attachmentSize > 0L && server.attachmentSize > 0L && local.attachmentSize != server.attachmentSize) {
                return false
            }
            return true
        }
        val lc = local.content?.trim().orEmpty()
        val sc = server.content?.trim().orEmpty()
        return lc.isNotEmpty() && lc == sc
    }

    private fun roleCategory(role: String?): String {
        val r = role?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return when (r) {
            "staff", "admin" -> "staff"
            "customer", "user" -> "customer"
            else -> r
        }
    }

    @JvmStatic
    fun mergeServerMessagesPreservingLocal(
        current: List<Models.ChatMessage>,
        incomingServerMessages: List<Models.ChatMessage>
    ): List<Models.ChatMessage> {
        val serverById = LinkedHashMap<Long, Models.ChatMessage>()
        val localOutbox = ArrayList<Models.ChatMessage>()

        for (m in current) {
            if (m.isLocalPendingOrFailed()) {
                localOutbox.add(m)
            } else if (m.id > 0L) {
                serverById[m.id] = m
            }
        }
        for (srv in incomingServerMessages) {
            if (srv.id > 0L) {
                val normalized = copyAsSentServerMessage(srv)
                serverById[normalized.id] = normalized
                // If an incoming server message matches a STATE_SENDING local item, remove that duplicate local item
                val iter = localOutbox.iterator()
                while (iter.hasNext()) {
                    val local = iter.next()
                    if (matchesSendingOptimistic(local, normalized)) {
                        iter.remove()
                        break
                    }
                }
            }
        }

        val sortedServer = serverById.values.sortedBy { it.id }
        val out = ArrayList<Models.ChatMessage>(sortedServer.size + localOutbox.size)
        out.addAll(sortedServer)
        out.addAll(localOutbox)
        return out
    }

    @JvmStatic
    @JvmOverloads
    fun downgradeSendingToFailed(
        messages: List<Models.ChatMessage>,
        reason: String = "发送中断，请点击重试"
    ): List<Models.ChatMessage> {
        val out = ArrayList<Models.ChatMessage>(messages.size)
        for (m in messages) {
            if (m.sendState == Models.ChatMessage.STATE_SENDING) {
                m.sendState = Models.ChatMessage.STATE_FAILED
                if (m.failReason.isNullOrBlank()) {
                    m.failReason = reason
                }
            }
            out.add(m)
        }
        return out
    }

    @JvmStatic
    fun extractOldestServerId(messages: List<Models.ChatMessage>): Long {
        var minId = Long.MAX_VALUE
        for (m in messages) {
            if (m.isServerMessage() && m.id < minId) {
                minId = m.id
            }
        }
        return if (minId == Long.MAX_VALUE) 0L else minId
    }

    @JvmStatic
    fun extractLatestServerId(messages: List<Models.ChatMessage>): Long {
        var maxId = 0L
        for (m in messages) {
            if (m.isServerMessage() && m.id > maxId) {
                maxId = m.id
            }
        }
        return maxId
    }

    @JvmStatic
    fun sanitizeFailReason(rawError: String?): String {
        val raw = rawError?.trim().orEmpty()
        if (raw.isEmpty()) return "发送失败，请重试"
        val lower = raw.lowercase(Locale.ROOT)
        return when {
            lower.contains("unable to resolve host") ||
                lower.contains("unknownhost") ||
                lower.contains("no address associated") ||
                lower.contains("network is unreachable") ||
                lower.contains("enetunreach") -> "网络未连接，请检查网络"
            lower.contains("timeout") || lower.contains("timed out") -> "网络请求超时，请稍后重试"
            lower.contains("failed to connect") ||
                lower.contains("econnrefused") ||
                lower.contains("connection reset") ||
                lower.contains("broken pipe") ||
                lower.contains("unexpected end of stream") -> "服务器连接失败，请稍后重试"
            lower.contains("ssl") || lower.contains("handshake") -> "安全连接中断，请重试"
            raw.length > 64 -> raw.substring(0, 64) + "..."
            else -> raw
        }
    }

    private fun copyAsSentServerMessage(src: Models.ChatMessage): Models.ChatMessage {
        src.sendState = Models.ChatMessage.STATE_SENT
        src.failReason = ""
        return src
    }
}
