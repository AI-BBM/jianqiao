package cn.aibbm.jianqiao

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationSyncHelperTest {

    private fun room(token: String, unread: Int, archived: Boolean = false): Models.RoomInfo {
        return Models.RoomInfo().apply {
            this.token = token
            this.unreadCount = unread
            this.archived = archived
        }
    }

    @Test
    fun notificationIdForRoom_handlesNormalEmptyAndMinValueHashSafely() {
        assertEquals(NotificationSyncHelper.INVALID_NOTIF_ID, NotificationSyncHelper.notificationIdForRoom(""))
        assertEquals(NotificationSyncHelper.INVALID_NOTIF_ID, NotificationSyncHelper.notificationIdForRoom("   "))
        assertEquals(NotificationSyncHelper.INVALID_NOTIF_ID, NotificationSyncHelper.notificationIdForRoom(null))

        val normalId1 = NotificationSyncHelper.notificationIdForRoom("room_alpha_123")
        val normalId2 = NotificationSyncHelper.notificationIdForRoom("room_alpha_123")
        assertEquals(normalId1, normalId2)
        assertTrue("Expected ID in [2000, 101999], got $normalId1", normalId1 in 2000..101999)
        assertNotEquals(NotificationSyncHelper.FOREGROUND_NOTIF_ID, normalId1)

        // Classic Java String whose hashCode() is Integer.MIN_VALUE (-2147483648)
        val minHashToken = "polygenelubricants"
        assertEquals(Int.MIN_VALUE, minHashToken.hashCode())
        val minHashId = NotificationSyncHelper.notificationIdForRoom(minHashToken)
        assertEquals(2000, minHashId)
        assertTrue("Expected ID in [2000, 101999], got $minHashId", minHashId in 2000..101999)
        assertNotEquals(NotificationSyncHelper.FOREGROUND_NOTIF_ID, minHashId)

        val samples = listOf("a", "room-1", "room-2", "Gydeness", "测试会话_999", "00000000-1111-2222-3333-444444444444")
        for (sample in samples) {
            val id = NotificationSyncHelper.notificationIdForRoom(sample)
            assertTrue("ID $id for '$sample' out of range [2000, 101999]", id in 2000..101999)
            assertNotEquals(NotificationSyncHelper.FOREGROUND_NOTIF_ID, id)
        }
    }

    @Test
    fun isMessageNotification_strictlyIsolatesForegroundServiceNotification() {
        // Foreground keep-alive service notification MUST NEVER be classified as a message notification
        assertFalse(
            NotificationSyncHelper.isMessageNotification(
                NotificationSyncHelper.FOREGROUND_NOTIF_ID,
                NotificationSyncHelper.CHANNEL_SERVICE
            )
        )
        assertFalse(
            NotificationSyncHelper.isMessageNotification(
                NotificationSyncHelper.FOREGROUND_NOTIF_ID,
                NotificationSyncHelper.CHANNEL_MESSAGES
            )
        )
        assertFalse(
            NotificationSyncHelper.isMessageNotification(
                NotificationSyncHelper.FOREGROUND_NOTIF_ID,
                null
            )
        )
        assertFalse(
            NotificationSyncHelper.isMessageNotification(
                2500,
                NotificationSyncHelper.CHANNEL_SERVICE
            )
        )

        // Message notifications
        assertTrue(
            NotificationSyncHelper.isMessageNotification(
                2000,
                NotificationSyncHelper.CHANNEL_MESSAGES
            )
        )
        assertTrue(
            NotificationSyncHelper.isMessageNotification(
                54321,
                NotificationSyncHelper.CHANNEL_MESSAGES
            )
        )
        assertTrue(
            NotificationSyncHelper.isMessageNotification(
                2000,
                null
            )
        )
        assertTrue(
            NotificationSyncHelper.isMessageNotification(
                999,
                NotificationSyncHelper.CHANNEL_MESSAGES
            )
        )

        // Non-message / invalid IDs on unknown or null channels
        assertFalse(NotificationSyncHelper.isMessageNotification(0, null))
        assertFalse(NotificationSyncHelper.isMessageNotification(-1, null))
        assertFalse(NotificationSyncHelper.isMessageNotification(1002, null))
        assertFalse(NotificationSyncHelper.isMessageNotification(1999, "other_channel"))
    }

    @Test
    fun roomsToCancelOnSync_and_shouldCancelAllMessageNotifications_coverAllReadStates() {
        // Empty / null room list should NOT trigger cancel-all
        assertTrue(NotificationSyncHelper.roomsToCancelOnSync(null).isEmpty())
        assertTrue(NotificationSyncHelper.roomsToCancelOnSync(emptyList()).isEmpty())
        assertFalse(NotificationSyncHelper.shouldCancelAllMessageNotifications(null))
        assertFalse(NotificationSyncHelper.shouldCancelAllMessageNotifications(emptyList()))

        // Partially read: cancel only read rooms, keep unread rooms intact
        val partial = listOf(
            room("room_a", 0),
            room("room_b", 3),
            room("room_c", 0),
            room("room_a", 0),
            room("", 0)
        )
        assertEquals(listOf("room_a", "room_c"), NotificationSyncHelper.roomsToCancelOnSync(partial))
        assertFalse(NotificationSyncHelper.shouldCancelAllMessageNotifications(partial))

        // All read: cancel every room AND allow cancel-all fallback for orphaned message notifications
        val allRead = listOf(
            room("room_a", 0),
            room("room_b", 0)
        )
        assertEquals(listOf("room_a", "room_b"), NotificationSyncHelper.roomsToCancelOnSync(allRead))
        assertTrue(NotificationSyncHelper.shouldCancelAllMessageNotifications(allRead))

        // Unread exists
        val stillUnread = listOf(
            room("room_a", 2),
            room("room_b", 1)
        )
        assertTrue(NotificationSyncHelper.roomsToCancelOnSync(stillUnread).isEmpty())
        assertFalse(NotificationSyncHelper.shouldCancelAllMessageNotifications(stillUnread))

        // Archived room does not block all-read reconciliation and should be cancelled
        val archivedOnly = listOf(
            room("room_active", 0, archived = false),
            room("room_old", 5, archived = true)
        )
        assertEquals(listOf("room_active", "room_old"), NotificationSyncHelper.roomsToCancelOnSync(archivedOnly))
        assertTrue(NotificationSyncHelper.shouldCancelAllMessageNotifications(archivedOnly))
    }

    @Test
    fun parseReadEventRoomToCancel_handlesReadMessagePresenceAndMalformedPayloads() {
        // Explicit event: read with unread_count = 0
        assertEquals(
            "room_alpha",
            NotificationSyncHelper.parseReadEventRoomToCancel(
                "read",
                """{"room_token":"room_alpha","last_read_msg_id":108,"unread_count":0}"""
            )
        )

        // Explicit event: read with omitted unread_count defaults to 0
        assertEquals(
            "room_alpha",
            NotificationSyncHelper.parseReadEventRoomToCancel(
                "READ",
                """{"room_token":"room_alpha","last_read_msg_id":108}"""
            )
        )

        // Implicit read payload (no event: read header, matches ForegroundSseClient heuristic)
        assertEquals(
            "room_beta",
            NotificationSyncHelper.parseReadEventRoomToCancel(
                "message",
                """{"room_token":"room_beta","last_read_msg_id":205,"unread_count":0}"""
            )
        )
        assertEquals(
            "room_beta",
            NotificationSyncHelper.parseReadEventRoomToCancel(
                null,
                """{"room_token":"room_beta","last_read_msg_id":205,"unread_count":0}"""
            )
        )

        // Read event still having unread messages must NOT cancel notification
        assertEquals(
            "",
            NotificationSyncHelper.parseReadEventRoomToCancel(
                "read",
                """{"room_token":"room_alpha","last_read_msg_id":100,"unread_count":2}"""
            )
        )

        // Regular message event must NOT trigger cancellation
        assertEquals(
            "",
            NotificationSyncHelper.parseReadEventRoomToCancel(
                "message",
                """{"room_token":"room_alpha","room_name":"项目群","message":{"id":109,"content":"hello"}}"""
            )
        )

        // Presence event must NOT trigger cancellation
        assertEquals(
            "",
            NotificationSyncHelper.parseReadEventRoomToCancel(
                "presence",
                """{"room_token":"room_alpha","total_count":4,"online_count":2,"offline_count":2}"""
            )
        )

        // Read receipt event from customer MUST NOT cancel admin's room notification
        assertEquals(
            "",
            NotificationSyncHelper.parseReadEventRoomToCancel(
                "read_receipt",
                """{"room_token":"room_alpha","member_id":"u_1","role":"customer","name":"王总","last_read_msg_id":109,"read_at":"2026-12-09T03:54:00Z"}"""
            )
        )
        assertEquals(
            "",
            NotificationSyncHelper.parseReadEventRoomToCancel(
                "message",
                """{"room_token":"room_alpha","member_id":"u_1","role":"customer","name":"王总","last_read_msg_id":109,"read_at":"2026-12-09T03:54:00Z"}"""
            )
        )

        // Missing room_token or malformed JSON
        assertEquals(
            "",
            NotificationSyncHelper.parseReadEventRoomToCancel(
                "read",
                """{"last_read_msg_id":108,"unread_count":0}"""
            )
        )
        assertEquals("", NotificationSyncHelper.parseReadEventRoomToCancel("read", "{invalid json"))
        assertEquals("", NotificationSyncHelper.parseReadEventRoomToCancel("read", ""))
        assertEquals("", NotificationSyncHelper.parseReadEventRoomToCancel("read", null))
    }
}
