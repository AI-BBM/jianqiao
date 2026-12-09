package cn.aibbm.jianqiao

import org.json.JSONObject

/**
 * Pure Kotlin helper for deterministic notification ID generation, foreground-service-safe
 * notification classification, room unread reconciliation, and SSE read-event parsing.
 * Zero android.* dependencies for deterministic JVM JUnit coverage.
 */
object NotificationSyncHelper {
    const val CHANNEL_SERVICE: String = "webchat_service_v2"
    const val CHANNEL_MESSAGES: String = "webchat_messages"
    const val FOREGROUND_NOTIF_ID: Int = 1001
    const val MESSAGE_NOTIF_ID_MIN: Int = 2000
    const val MESSAGE_NOTIF_ID_SPAN: Int = 100000
    const val INVALID_NOTIF_ID: Int = -1

    /**
     * Deterministically maps a room token to a message notification ID in [2000, 101999].
     * Uses bitmasking instead of Math.abs to avoid Integer.MIN_VALUE overflow and guarantees
     * zero collision with [FOREGROUND_NOTIF_ID]. Returns [INVALID_NOTIF_ID] for blank tokens.
     */
    @JvmStatic
    fun notificationIdForRoom(roomToken: String?): Int {
        val token = roomToken?.trim().orEmpty()
        if (token.isEmpty()) return INVALID_NOTIF_ID
        return (token.hashCode() and 0x7fffffff) % MESSAGE_NOTIF_ID_SPAN + MESSAGE_NOTIF_ID_MIN
    }

    /**
     * Determines whether an active status-bar notification belongs to chat messages and is safe
     * to cancel. Strictly excludes the foreground keep-alive service notification
     * ([FOREGROUND_NOTIF_ID] and [CHANNEL_SERVICE]).
     */
    @JvmStatic
    fun isMessageNotification(id: Int, channelId: String?): Boolean {
        if (id == FOREGROUND_NOTIF_ID) return false
        val ch = channelId?.trim().orEmpty()
        if (ch == CHANNEL_SERVICE) return false
        if (ch == CHANNEL_MESSAGES) return true
        return id >= MESSAGE_NOTIF_ID_MIN
    }

    /**
     * Computes room tokens whose notifications should be cancelled based on synced room list state
     * (rooms with zero/negative unread count or archived rooms).
     */
    @JvmStatic
    fun roomsToCancelOnSync(rooms: List<Models.RoomInfo?>?): List<String> {
        if (rooms.isNullOrEmpty()) return emptyList()
        val seen = LinkedHashSet<String>()
        for (r in rooms) {
            if (r == null) continue
            val token = r.token?.trim().orEmpty()
            if (token.isEmpty()) continue
            if (r.archived || r.unreadCount <= 0) {
                seen.add(token)
            }
        }
        return ArrayList(seen)
    }

    /**
     * Returns true when [rooms] is non-empty and every non-archived room has zero unread messages,
     * allowing a safe sweep of any orphaned message notifications without touching the foreground
     * service notification.
     */
    @JvmStatic
    fun shouldCancelAllMessageNotifications(rooms: List<Models.RoomInfo?>?): Boolean {
        if (rooms.isNullOrEmpty()) return false
        var hasValidRoom = false
        for (r in rooms) {
            if (r == null) continue
            hasValidRoom = true
            if (!r.archived && r.unreadCount > 0) {
                return false
            }
        }
        return hasValidRoom
    }

    /**
     * Parses an SSE read event (compatible with explicit `event: read` and implicit payloads
     * containing `last_read_msg_id` without `message`, matching [ForegroundSseClient]).
     * Returns the room token whose notification should be cancelled when `unread_count <= 0`,
     * or empty string otherwise.
     */
    @JvmStatic
    fun parseReadEventRoomToCancel(eventType: String?, rawJson: String?): String {
        if (rawJson.isNullOrBlank()) return ""
        return try {
            val ev = JSONObject(rawJson)
            val type = eventType?.trim().orEmpty()
            if (type.equals("read_receipt", ignoreCase = true) || ev.has("member_id")) {
                return ""
            }
            val isReadEvent = type.equals("read", ignoreCase = true) ||
                (!ev.has("message") && ev.has("last_read_msg_id"))
            if (!isReadEvent) return ""

            val roomToken = ev.optString("room_token", "").trim()
            if (roomToken.isEmpty()) return ""

            val unreadCount = if (ev.has("unread_count")) {
                ev.optInt("unread_count", 0)
            } else {
                ev.optInt("unread", 0)
            }
            if (unreadCount <= 0) roomToken else ""
        } catch (_: Exception) {
            ""
        }
    }
}
