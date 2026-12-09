package cn.aibbm.jianqiao

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomListSortHelperTest {

    private fun makeRoom(
        token: String,
        name: String,
        lastMessageAt: String,
        unread: Int = 0,
        archived: Boolean = false
    ): Models.RoomInfo {
        return Models.RoomInfo().apply {
            this.token = token
            this.name = name
            this.lastMessageAt = lastMessageAt
            this.unreadCount = unread
            this.archived = archived
        }
    }

    private fun sampleRooms(): List<Models.RoomInfo> = listOf(
        makeRoom("A", "项目 Alpha", "2026-12-04T10:15:00Z", unread = 2),
        makeRoom("B", "客户 Beta", "2026-12-04T12:00:00Z", unread = 5),
        makeRoom("C", "需求 Gamma", "2026-12-04T08:00:00Z", unread = 0),
        makeRoom("D", "普通 Delta", "2026-12-04T13:30:00Z", unread = 1),
        makeRoom("ARCH", "已归档", "2026-12-04T23:59:00Z", unread = 99, archived = true)
    )

    @Test
    fun consecutivePins_orderLatestPinnedOnTopAndSurviveSerialization() {
        val rooms = sampleRooms()
        var pinned = emptyList<String>()

        // Consecutively pin A -> B -> C (same millisecond)
        val rA = RoomListSortHelper.togglePin(pinned, "A")
        assertTrue(rA.pinned)
        pinned = rA.order

        val rB = RoomListSortHelper.togglePin(pinned, "B")
        assertTrue(rB.pinned)
        pinned = rB.order

        val rC = RoomListSortHelper.togglePin(pinned, "C")
        assertTrue(rC.pinned)
        pinned = rC.order

        assertEquals(listOf("C", "B", "A"), pinned)

        // Round-trip JSON persistence
        val json = RoomListSortHelper.serializePinOrderJson(pinned)
        val reloaded = RoomListSortHelper.deserializePinOrderJson(json, null)
        assertEquals(listOf("C", "B", "A"), reloaded)

        // Pinned zone [C, B, A] sits above normal zone [D] (archived excluded)
        val sorted = RoomListSortHelper.filterAndSortRooms(rooms, reloaded, "")
        assertEquals(listOf("C", "B", "A", "D"), sorted.map { it.token })
    }

    @Test
    fun unpinAndRepin_returnsToRecencyThenMovesBackToTop() {
        val rooms = sampleRooms()
        var pinned = listOf("C", "B", "A")

        // Unpin B -> pinned becomes [C, A]; normal zone becomes [D (13:30), B (12:00)]
        val unpinned = RoomListSortHelper.togglePin(pinned, "B")
        assertFalse(unpinned.pinned)
        pinned = unpinned.order
        assertEquals(listOf("C", "A"), pinned)
        assertEquals(
            listOf("C", "A", "D", "B"),
            RoomListSortHelper.filterAndSortRooms(rooms, pinned, "").map { it.token }
        )

        // Re-pin B -> becomes latest pinned [B, C, A]
        val repinned = RoomListSortHelper.togglePin(pinned, "B")
        assertTrue(repinned.pinned)
        pinned = repinned.order
        assertEquals(listOf("B", "C", "A"), pinned)
        assertEquals(
            listOf("B", "C", "A", "D"),
            RoomListSortHelper.filterAndSortRooms(rooms, pinned, "").map { it.token }
        )
    }

    @Test
    fun normalZone_newMessageFloatsRoomToTopOfNormalZoneBelowPinned() {
        val rooms = sampleRooms()
        val pinned = listOf("C")
        assertEquals(
            listOf("C", "D", "B", "A"),
            RoomListSortHelper.filterAndSortRooms(rooms, pinned, "").map { it.token }
        )

        // Room A receives a newer message at 14:00 -> floats above D, still below pinned C
        val roomA = rooms.first { it.token == "A" }
        val incoming = Models.ChatMessage().apply {
            id = 500L
            content = "最新消息"
            senderName = "客户"
            senderRole = "customer"
            createdAt = "2026-12-04T14:00:00Z"
        }
        RoomListSortHelper.applyMessageUpdate(roomA, incoming, 1764856800000L)

        assertEquals(
            listOf("C", "A", "D", "B"),
            RoomListSortHelper.filterAndSortRooms(rooms, pinned, "").map { it.token }
        )
        assertEquals("最新消息", roomA.lastPreview)
        assertEquals(500L, roomA.lastMessageId)
    }

    @Test
    fun searchFilter_preservesTwoZoneSortingOrder() {
        val rooms = sampleRooms()
        val pinned = listOf("C")
        // Query "a" matches Alpha (A), Beta (B), Gamma (C), Delta (D)
        val filtered = RoomListSortHelper.filterAndSortRooms(rooms, pinned, "a")
        assertEquals(listOf("C", "D", "B", "A"), filtered.map { it.token })
    }

    @Test
    fun legacyStringSetMigrationAndTotalUnreadCount() {
        val legacy = linkedSetOf("X", "Y")
        val migrated = RoomListSortHelper.deserializePinOrderJson("", legacy)
        assertEquals(2, migrated.size)
        assertTrue(migrated.contains("X"))
        assertTrue(migrated.contains("Y"))
        assertTrue(RoomListSortHelper.isPinned(migrated, "X"))
        assertFalse(RoomListSortHelper.isPinned(migrated, "Z"))

        // Total unread sums all non-archived rooms (2 + 5 + 0 + 1 = 8), ignores archived 99
        assertEquals(8, RoomListSortHelper.countTotalUnread(sampleRooms()))
    }

    @Test
    fun buildPinConfirmDialogSpec_formatsPinUnpinAndFallbackName() {
        val pinSpec = RoomListSortHelper.buildPinConfirmDialogSpec("舰桥开发群", false)
        assertEquals("置顶聊天", pinSpec.title)
        assertEquals("确定将「舰桥开发群」置顶到会话列表顶部吗？", pinSpec.message)
        assertEquals("确认置顶", pinSpec.positiveLabel)
        assertEquals("取消", pinSpec.negativeLabel)
        assertEquals("已置顶聊天", pinSpec.resultToast)
        assertTrue(pinSpec.willPin)

        val unpinSpec = RoomListSortHelper.buildPinConfirmDialogSpec("  舰桥开发群  ", true)
        assertEquals("取消置顶", unpinSpec.title)
        assertEquals("确定取消「舰桥开发群」的置顶吗？", unpinSpec.message)
        assertEquals("确认取消", unpinSpec.positiveLabel)
        assertEquals("取消", unpinSpec.negativeLabel)
        assertEquals("已取消置顶", unpinSpec.resultToast)
        assertFalse(unpinSpec.willPin)

        val fallbackPin = RoomListSortHelper.buildPinConfirmDialogSpec("   ", false)
        assertEquals("确定将「该会话」置顶到会话列表顶部吗？", fallbackPin.message)

        val fallbackUnpin = RoomListSortHelper.buildPinConfirmDialogSpec(null, true)
        assertEquals("确定取消「该会话」的置顶吗？", fallbackUnpin.message)
    }

    @Test
    fun systemNotice_neverIncrementsUnreadAndPreservesRealUnreadPreview() {
        val sysByType = Models.ChatMessage().apply {
            id = 601L
            msgType = "system"
            senderRole = "system"
            senderName = "系统通知"
            content = "构建已完成"
            createdAt = "2026-12-09T08:00:00Z"
        }
        val sysByRoleOnly = Models.ChatMessage().apply {
            id = 602L
            msgType = "text"
            senderRole = "SYSTEM"
            senderName = "系统通知"
            content = "任务流转通知"
            createdAt = "2026-12-09T08:01:00Z"
        }
        val normalCustomer = Models.ChatMessage().apply {
            id = 603L
            msgType = "text"
            senderRole = "customer"
            senderName = "王总"
            content = "请问进度如何"
            createdAt = "2026-12-09T08:02:00Z"
        }

        // System notices MUST NOT increment unread count
        assertFalse(RoomListSortHelper.shouldIncrementUnreadForMessage(false, false, false, sysByType))
        assertFalse(RoomListSortHelper.shouldIncrementUnreadForMessage(false, false, false, sysByRoleOnly))

        // Normal messages increment unread when not viewing, not self, and not already read
        assertTrue(RoomListSortHelper.shouldIncrementUnreadForMessage(false, false, false, normalCustomer))
        assertFalse(RoomListSortHelper.shouldIncrementUnreadForMessage(true, false, false, normalCustomer))
        assertFalse(RoomListSortHelper.shouldIncrementUnreadForMessage(false, true, false, normalCustomer))
        assertFalse(RoomListSortHelper.shouldIncrementUnreadForMessage(false, false, true, normalCustomer))

        // Room with existing real unread count preserves its real unread preview on silent system notice
        val roomWithUnread = makeRoom("A", "项目 Alpha", "2026-12-09T07:50:00Z", unread = 2).apply {
            lastPreview = "王总的重要提问"
            lastSenderName = "王总"
            lastSenderRole = "customer"
        }
        RoomListSortHelper.applyMessageUpdate(roomWithUnread, sysByType, 1765267200000L)
        assertEquals(2, roomWithUnread.unreadCount)
        assertEquals("王总的重要提问", roomWithUnread.lastPreview)
        assertEquals("王总", roomWithUnread.lastSenderName)
        assertEquals(601L, roomWithUnread.lastMessageId)

        // Room with 0 unread stays 0 unread when receiving a system notice
        val idleRoom = makeRoom("C", "需求 Gamma", "2026-12-09T07:00:00Z", unread = 0)
        RoomListSortHelper.applyMessageUpdate(idleRoom, sysByType, 1765267200000L)
        assertEquals(0, idleRoom.unreadCount)
        assertEquals(601L, idleRoom.lastMessageId)
    }
}
