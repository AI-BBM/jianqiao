package cn.aibbm.jianqiao

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object RoomListSortHelper {

    data class TogglePinResult(
        val pinned: Boolean,
        val order: List<String>
    )

    data class PinConfirmDialogSpec(
        val title: String,
        val message: String,
        val positiveLabel: String,
        val negativeLabel: String,
        val resultToast: String,
        val willPin: Boolean
    )

    @JvmStatic
    fun buildPinConfirmDialogSpec(roomDisplayName: String?, alreadyPinned: Boolean): PinConfirmDialogSpec {
        val safeName = roomDisplayName?.trim().orEmpty().ifEmpty { "该会话" }
        return if (!alreadyPinned) {
            PinConfirmDialogSpec(
                title = "置顶聊天",
                message = "确定将「$safeName」置顶到会话列表顶部吗？",
                positiveLabel = "确认置顶",
                negativeLabel = "取消",
                resultToast = "已置顶聊天",
                willPin = true
            )
        } else {
            PinConfirmDialogSpec(
                title = "取消置顶",
                message = "确定取消「$safeName」的置顶吗？",
                positiveLabel = "确认取消",
                negativeLabel = "取消",
                resultToast = "已取消置顶",
                willPin = false
            )
        }
    }

    @JvmStatic
    fun normalizePinOrder(raw: Collection<String>?): List<String> {
        if (raw == null || raw.isEmpty()) return emptyList()
        val seen = LinkedHashSet<String>()
        for (item in raw) {
            val tok = item.trim()
            if (tok.isNotEmpty()) {
                seen.add(tok)
            }
        }
        return ArrayList(seen)
    }

    @JvmStatic
    fun serializePinOrderJson(order: List<String>?): String {
        val clean = normalizePinOrder(order)
        val arr = JSONArray()
        for (tok in clean) {
            arr.put(tok)
        }
        return JSONObject()
            .put("version", 2)
            .put("order", arr)
            .toString()
    }

    /**
     * Deserializes ordered pinned room tokens (`index 0` = most recently pinned).
     * Seamlessly migrates legacy unordered `Set<String>` (`pinned_rooms`) if the v2 key is empty.
     */
    @JvmStatic
    fun deserializePinOrderJson(rawJson: String?, legacySet: Set<String>?): List<String> {
        val trimmed = rawJson?.trim().orEmpty()
        if (trimmed.isNotEmpty()) {
            try {
                if (trimmed.startsWith("[")) {
                    val arr = JSONArray(trimmed)
                    val out = ArrayList<String>(arr.length())
                    for (i in 0 until arr.length()) {
                        out.add(arr.optString(i, ""))
                    }
                    return normalizePinOrder(out)
                }
                val obj = JSONObject(trimmed)
                val arr = obj.optJSONArray("order")
                if (arr != null) {
                    val out = ArrayList<String>(arr.length())
                    for (i in 0 until arr.length()) {
                        out.add(arr.optString(i, ""))
                    }
                    return normalizePinOrder(out)
                }
            } catch (_: Exception) {
                // Fall through to legacy migration
            }
        }
        if (legacySet != null && legacySet.isNotEmpty()) {
            return normalizePinOrder(legacySet)
        }
        return emptyList()
    }

    /**
     * Toggles pin status for [token]:
     * - Pinning inserts [token] at index 0 (strictly ahead of earlier pins even within the same millisecond).
     * - Unpinning removes [token] cleanly so it returns to the normal recency zone.
     */
    @JvmStatic
    fun togglePin(currentOrder: List<String>?, token: String?): TogglePinResult {
        val clean = token?.trim().orEmpty()
        val list = normalizePinOrder(currentOrder)
        if (clean.isEmpty()) {
            return TogglePinResult(false, list)
        }
        return if (list.contains(clean)) {
            TogglePinResult(false, list.filter { it != clean })
        } else {
            val next = ArrayList<String>(list.size + 1)
            next.add(clean)
            next.addAll(list)
            TogglePinResult(true, next)
        }
    }

    @JvmStatic
    fun isPinned(pinnedOrder: List<String>?, token: String?): Boolean {
        val clean = token?.trim().orEmpty()
        if (clean.isEmpty() || pinnedOrder == null) return false
        return pinnedOrder.contains(clean)
    }

    /**
     * WeChat two-zone room filtering & sorting:
     * 1. Pinned zone (top): strictly ordered by reverse pin order (`index 0` = newest pinned on top).
     * 2. Normal zone (below pinned): ordered by latest message timestamp descending, tie-breaking by lastMessageId descending.
     */
    @JvmStatic
    fun filterAndSortRooms(
        rooms: List<Models.RoomInfo?>?,
        pinnedOrder: List<String>?,
        rawQuery: String?
    ): List<Models.RoomInfo> {
        if (rooms == null || rooms.isEmpty()) return emptyList()
        val query = rawQuery?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val normalizedPins = normalizePinOrder(pinnedOrder)
        val pinRank = HashMap<String, Int>(normalizedPins.size)
        for (i in normalizedPins.indices) {
            pinRank[normalizedPins[i]] = i
        }

        val filtered = ArrayList<Models.RoomInfo>(rooms.size)
        for (r in rooms) {
            if (r == null || r.archived) continue
            if (query.isNotEmpty()) {
                val haystack = buildString {
                    append(r.displayName()).append(' ')
                    append(r.customerName ?: "").append(' ')
                    append(r.customerPhone ?: "").append(' ')
                    append(r.displayPreview())
                }.lowercase(Locale.ROOT)
                if (!haystack.contains(query)) continue
            }
            filtered.add(r)
        }

        filtered.sortWith { a, b ->
            val rankA = pinRank[a.token] ?: -1
            val rankB = pinRank[b.token] ?: -1
            val aPinned = rankA >= 0
            val bPinned = rankB >= 0
            if (aPinned && bPinned) {
                return@sortWith rankA.compareTo(rankB)
            }
            if (aPinned != bPinned) {
                return@sortWith if (aPinned) -1 else 1
            }
            val tsA = parseTimestampMs(a.lastMessageAt)
            val tsB = parseTimestampMs(b.lastMessageAt)
            if (tsA != tsB) {
                return@sortWith tsB.compareTo(tsA)
            }
            b.lastMessageId.compareTo(a.lastMessageId)
        }
        return filtered
    }

    @JvmStatic
    fun countTotalUnread(rooms: List<Models.RoomInfo?>?): Int {
        if (rooms == null) return 0
        var total = 0
        for (r in rooms) {
            if (r == null || r.archived) continue
            if (r.unreadCount > 0) {
                total += r.unreadCount
            }
        }
        return total
    }

    @JvmStatic
    fun shouldIncrementUnreadForMessage(
        viewingThisRoom: Boolean,
        isSelfOrStaffOwn: Boolean,
        alreadyRead: Boolean,
        message: Models.ChatMessage?
    ): Boolean {
        if (message == null) return false
        if (viewingThisRoom || isSelfOrStaffOwn || alreadyRead) return false
        if (message.isSystemNotice() || KeepAliveHelper.isSystemNoticeEvent(message.senderRole, message.msgType)) {
            return false
        }
        return true
    }

    @JvmStatic
    fun applyMessageUpdate(
        target: Models.RoomInfo?,
        message: Models.ChatMessage?,
        nowMs: Long
    ) {
        if (target == null || message == null) return
        val isSystem = message.isSystemNotice() ||
            KeepAliveHelper.isSystemNoticeEvent(message.senderRole, message.msgType)
        val preserveUnreadPreview = isSystem && target.unreadCount > 0

        if (!preserveUnreadPreview) {
            val contentTrimmed = message.content?.trim().orEmpty()
            val preview = when {
                contentTrimmed.isNotEmpty() -> contentTrimmed
                message.hasAttachment() -> if (message.isImageAttachment()) "[图片]" else "[文件] ${message.attachmentName ?: "附件"}"
                else -> "新消息"
            }
            target.lastPreview = preview
            if (!message.senderName.isNullOrEmpty()) {
                target.lastSenderName = message.senderName
            }
            if (!message.senderRole.isNullOrEmpty()) {
                target.lastSenderRole = message.senderRole
            }
            if (!message.senderId.isNullOrEmpty()) {
                target.lastSenderId = message.senderId
            }
            val created = message.createdAt?.trim().orEmpty()
            target.lastMessageAt = if (created.isNotEmpty()) created else formatUtcIso(nowMs)
        }
        if (message.id > target.lastMessageId) {
            target.lastMessageId = message.id
        }
        target.messageCount += 1
    }

    @JvmStatic
    fun formatUtcIso(epochMs: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date(epochMs))
    }

    @JvmStatic
    fun parseTimestampMs(raw: String?): Long {
        if (raw == null) return 0L
        val s = raw.trim()
        if (s.isEmpty()) return 0L
        var normalized = s.replace('T', ' ')
        var tz = TimeZone.getDefault()
        if (normalized.endsWith("Z") || normalized.endsWith("z")) {
            normalized = normalized.substring(0, normalized.length - 1).trim()
            tz = TimeZone.getTimeZone("UTC")
        } else {
            val tzIdx = maxOf(normalized.lastIndexOf('+'), normalized.lastIndexOf('-'))
            if (tzIdx >= 16) {
                val offset = normalized.substring(tzIdx).trim()
                if (offset.length == 6 && offset[3] == ':') {
                    tz = TimeZone.getTimeZone("GMT$offset")
                    normalized = normalized.substring(0, tzIdx).trim()
                } else if (offset.length == 5) {
                    tz = TimeZone.getTimeZone("GMT${offset.substring(0, 3)}:${offset.substring(3)}")
                    normalized = normalized.substring(0, tzIdx).trim()
                }
            }
        }
        val dot = normalized.indexOf('.')
        if (dot > 0) {
            normalized = normalized.substring(0, dot)
        }
        val pattern = when {
            normalized.length >= 19 -> "yyyy-MM-dd HH:mm:ss"
            normalized.length >= 16 -> "yyyy-MM-dd HH:mm"
            else -> return 0L
        }
        return try {
            val sdf = SimpleDateFormat(pattern, Locale.ROOT)
            sdf.timeZone = tz
            sdf.parse(normalized)?.time ?: 0L
        } catch (_: Exception) {
            0L
        }
    }
}
