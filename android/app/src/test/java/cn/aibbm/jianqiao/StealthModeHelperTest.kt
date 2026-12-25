package cn.aibbm.jianqiao

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StealthModeHelperTest {

    @Test
    fun perRoomStealthState_persistsAcrossRoomSwitchesWithoutCrossTalk() {
        var rooms = StealthModeHelper.clearSet()

        assertFalse(StealthModeHelper.isEnabledInSet(rooms, "room_a", isAdmin = true))
        assertFalse(StealthModeHelper.isEnabledInSet(rooms, "room_b", isAdmin = true))

        // Enable room A -> switch to room B (default false) -> switch back to room A (still true)
        rooms = StealthModeHelper.setEnabledInSet(rooms, "room_a", enabled = true, isAdmin = true)
        assertTrue(StealthModeHelper.isEnabledInSet(rooms, "room_a", isAdmin = true))
        assertFalse(StealthModeHelper.isEnabledInSet(rooms, "room_b", isAdmin = true))
        assertTrue(StealthModeHelper.isEnabledInSet(rooms, "room_a", isAdmin = true))

        // Enable both room A & room B, then disable only room A -> room B remains enabled
        rooms = StealthModeHelper.setEnabledInSet(rooms, "room_b", enabled = true, isAdmin = true)
        assertTrue(StealthModeHelper.isEnabledInSet(rooms, "room_a", isAdmin = true))
        assertTrue(StealthModeHelper.isEnabledInSet(rooms, "room_b", isAdmin = true))

        rooms = StealthModeHelper.setEnabledInSet(rooms, "room_a", enabled = false, isAdmin = true)
        assertFalse(StealthModeHelper.isEnabledInSet(rooms, "room_a", isAdmin = true))
        assertTrue(StealthModeHelper.isEnabledInSet(rooms, "room_b", isAdmin = true))
        assertEquals(setOf("room_b"), rooms)
    }

    @Test
    fun serializeAndParseRoundTrip_preservesEnabledRoomsAndDropsDisabledOnes() {
        var rooms = StealthModeHelper.clearSet()
        rooms = StealthModeHelper.setEnabledInSet(rooms, "room_a", enabled = true, isAdmin = true)
        rooms = StealthModeHelper.setEnabledInSet(rooms, "room_b", enabled = true, isAdmin = true)
        rooms = StealthModeHelper.setEnabledInSet(rooms, "room_a", enabled = false, isAdmin = true)

        val json = StealthModeHelper.serializeEnabledRoomsJson(rooms)
        val parsedObj = JSONObject(json)
        assertFalse(parsedObj.has("room_a"))
        assertTrue(parsedObj.getBoolean("room_b"))

        val restored = StealthModeHelper.parseEnabledRoomsJson(json)
        assertFalse(StealthModeHelper.isEnabledInSet(restored, "room_a", isAdmin = true))
        assertTrue(StealthModeHelper.isEnabledInSet(restored, "room_b", isAdmin = true))
        assertEquals(setOf("room_b"), restored)
    }

    @Test
    fun nonAdminGate_alwaysReturnsFalseAndPreventsMutation() {
        val rooms = StealthModeHelper.setEnabledInSet(
            StealthModeHelper.clearSet(),
            "room_a",
            enabled = true,
            isAdmin = true
        )

        // Non-admin read MUST always be false
        assertFalse(StealthModeHelper.isEnabledInSet(rooms, "room_a", isAdmin = false))
        assertFalse(StealthModeHelper.isEnabled(null, "room_a", isAdmin = false))

        // Non-admin write MUST NOT mutate enabled room set
        val afterAttemptedEnable = StealthModeHelper.setEnabledInSet(
            rooms,
            "room_b",
            enabled = true,
            isAdmin = false
        )
        assertEquals(setOf("room_a"), afterAttemptedEnable)

        val afterAttemptedDisable = StealthModeHelper.setEnabledInSet(
            rooms,
            "room_a",
            enabled = false,
            isAdmin = false
        )
        assertEquals(setOf("room_a"), afterAttemptedDisable)
    }

    @Test
    fun clearSetAndBlankTokensAndCorruptedJson_handleGracefully() {
        val rooms = StealthModeHelper.setEnabledInSet(
            StealthModeHelper.clearSet(),
            "  room_a  ",
            enabled = true,
            isAdmin = true
        )
        assertTrue(StealthModeHelper.isEnabledInSet(rooms, "room_a", isAdmin = true))
        assertTrue(StealthModeHelper.isEnabledInSet(rooms, "  room_a ", isAdmin = true))
        assertFalse(StealthModeHelper.isEnabledInSet(rooms, "", isAdmin = true))
        assertFalse(StealthModeHelper.isEnabledInSet(rooms, "   ", isAdmin = true))
        assertFalse(StealthModeHelper.isEnabledInSet(rooms, null, isAdmin = true))

        val unchanged = StealthModeHelper.setEnabledInSet(rooms, "   ", enabled = true, isAdmin = true)
        assertEquals(setOf("room_a"), unchanged)

        // Clear resets everything
        val cleared = StealthModeHelper.clearSet()
        assertTrue(cleared.isEmpty())
        assertFalse(StealthModeHelper.isEnabledInSet(cleared, "room_a", isAdmin = true))

        // Corrupted or mixed JSON safely ignored / sanitized
        assertTrue(StealthModeHelper.parseEnabledRoomsJson(null).isEmpty())
        assertTrue(StealthModeHelper.parseEnabledRoomsJson("").isEmpty())
        assertTrue(StealthModeHelper.parseEnabledRoomsJson("{broken_json").isEmpty())
        assertTrue(StealthModeHelper.parseEnabledRoomsJson("[\"room_a\"]").isEmpty())

        val mixed = StealthModeHelper.parseEnabledRoomsJson(
            """{"room_ok":true,"  room_trim ":true,"room_false":false,"room_str":"true","room_num":1,"":true}"""
        )
        assertEquals(setOf("room_ok", "room_trim"), mixed)

        // Null context calls must never crash
        assertFalse(StealthModeHelper.isEnabled(null, "room_a"))
        StealthModeHelper.setEnabled(null, "room_a", true)
        StealthModeHelper.clearAll(null)
    }
}
