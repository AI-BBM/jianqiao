package cn.aibbm.jianqiao

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LoginOnboardingPolicyTest {

    private fun room(token: String, name: String, archived: Boolean = false): Models.RoomInfo {
        return Models.RoomInfo().apply {
            this.token = token
            this.name = name
            this.archived = archived
        }
    }

    @Test
    fun classifySmsSendErrorDistinguishesMissingInvalidAndNormalErrors() {
        assertEquals(
            LoginOnboardingPolicy.SmsSendErrorKind.NEED_INVITE_URL,
            LoginOnboardingPolicy.classifySmsSendError(403, "SMS_ACCESS_DENIED", "missing_invite")
        )
        assertEquals(
            LoginOnboardingPolicy.SmsSendErrorKind.NEED_INVITE_URL,
            LoginOnboardingPolicy.classifySmsSendError(403, "SMS_ACCESS_DENIED", "")
        )
        assertEquals(
            LoginOnboardingPolicy.SmsSendErrorKind.INVALID_INVITE_URL,
            LoginOnboardingPolicy.classifySmsSendError(403, "SMS_ACCESS_DENIED", "invalid_invite")
        )
        assertEquals(
            LoginOnboardingPolicy.SmsSendErrorKind.NORMAL_ERROR,
            LoginOnboardingPolicy.classifySmsSendError(429, "SMS_COOLDOWN", "")
        )
        assertEquals(
            LoginOnboardingPolicy.SmsSendErrorKind.NORMAL_ERROR,
            LoginOnboardingPolicy.classifySmsSendError(400, "INVALID_PHONE", "")
        )
    }

    @Test
    fun extractRoomTokenFromInputHandlesFullUrlsParamsAndRawTokens() {
        assertEquals(
            "abc123_XYZ",
            LoginOnboardingPolicy.extractRoomTokenFromInput("https://chat.aibbm.cn/r/abc123_XYZ")
        )
        assertEquals(
            "room-9988",
            LoginOnboardingPolicy.extractRoomTokenFromInput("请点这里加入 https://chat.aibbm.cn/r/room-9988?from=wx#top")
        )
        assertEquals(
            "tok_12345678",
            LoginOnboardingPolicy.extractRoomTokenFromInput("tok_12345678")
        )
        assertEquals("", LoginOnboardingPolicy.extractRoomTokenFromInput(""))
        assertEquals("", LoginOnboardingPolicy.extractRoomTokenFromInput("https://chat.aibbm.cn/app"))
        assertEquals("", LoginOnboardingPolicy.extractRoomTokenFromInput("short"))
    }

    @Test
    fun validateNicknameInputRejectsBlankTooLongAndEmbeddedMobileNumbers() {
        assertFalse(LoginOnboardingPolicy.validateNicknameInput("").valid)
        assertFalse(LoginOnboardingPolicy.validateNicknameInput("   ").valid)
        assertFalse(LoginOnboardingPolicy.validateNicknameInput("a".repeat(33)).valid)
        assertFalse(LoginOnboardingPolicy.validateNicknameInput("13800138000").valid)
        assertFalse(LoginOnboardingPolicy.validateNicknameInput("张总15912345678").valid)

        val okZh = LoginOnboardingPolicy.validateNicknameInput("  王总  ")
        assertTrue(okZh.valid)
        assertEquals("王总", okZh.normalized)

        val okEn = LoginOnboardingPolicy.validateNicknameInput("Alex_2026")
        assertTrue(okEn.valid)
        assertEquals("Alex_2026", okEn.normalized)

        val okExact32 = LoginOnboardingPolicy.validateNicknameInput("张".repeat(32))
        assertTrue(okExact32.valid)
    }

    @Test
    fun resolvePostLoginLandingRoutesNicknameSingleRoomAndMultiRoomCorrectly() {
        val r1 = room("tok1", "项目A")
        val r2 = room("tok2", "项目B")
        val archived = room("tok3", "归档项目", archived = true)

        // 1. User needs nickname -> always prompt nickname first even if only 1 room
        val needNick = LoginOnboardingPolicy.resolvePostLoginLanding(
            isAdmin = false,
            needNickname = true,
            rooms = listOf(r1)
        )
        assertEquals(LoginOnboardingPolicy.LandingAction.PROMPT_NICKNAME, needNick.action)
        assertNull(needNick.singleRoom)

        // 2. Normal user with exactly 1 active room -> direct to that room
        val singleUser = LoginOnboardingPolicy.resolvePostLoginLanding(
            isAdmin = false,
            needNickname = false,
            rooms = listOf(r1, archived)
        )
        assertEquals(LoginOnboardingPolicy.LandingAction.OPEN_SINGLE_ROOM, singleUser.action)
        assertEquals("tok1", singleUser.singleRoom?.token)

        // 3. Normal user with >= 2 active rooms -> room list
        val multiUser = LoginOnboardingPolicy.resolvePostLoginLanding(
            isAdmin = false,
            needNickname = false,
            rooms = listOf(r1, r2)
        )
        assertEquals(LoginOnboardingPolicy.LandingAction.OPEN_ROOM_LIST, multiUser.action)
        assertNull(multiUser.singleRoom)

        // 4. Admin with 1 room -> room list (never auto-jump or nickname prompt)
        val singleAdmin = LoginOnboardingPolicy.resolvePostLoginLanding(
            isAdmin = true,
            needNickname = true,
            rooms = listOf(r1)
        )
        assertEquals(LoginOnboardingPolicy.LandingAction.OPEN_ROOM_LIST, singleAdmin.action)
        assertNull(singleAdmin.singleRoom)
    }

    @Test
    fun modelParsersExtractReasonNeedNicknameAndNicknameUpdateResponse() {
        val denied = Models.parseSmsSendResult(
            403,
            """{"ok":false,"code":"SMS_ACCESS_DENIED","reason":"missing_invite","error":"该手机号尚未绑定项目"}"""
        )
        assertFalse(denied.ok)
        assertEquals("SMS_ACCESS_DENIED", denied.code)
        assertEquals("missing_invite", denied.reason)
        assertEquals("该手机号尚未绑定项目", denied.errorMessage)

        val loginNeedNick = Models.parseSmsLoginResult(
            200,
            """{"ok":true,"role":"user","session_token":"u_tok","need_nickname":true,"user":{"user_id":"u1","nickname":"用户8000","phone_masked":"138****8000"},"rooms":[{"token":"r1","name":"项目A"}]}"""
        )
        assertTrue(loginNeedNick.ok)
        assertTrue(loginNeedNick.authState.needNickname)
        assertEquals("用户8000", loginNeedNick.authState.nickname)
        assertEquals(1, loginNeedNick.authState.userRooms.size)

        val nickOk = Models.parseNicknameUpdateResult(
            200,
            """{"ok":true,"need_nickname":false,"user":{"user_id":"u1","nickname":"王总"}}"""
        )
        assertTrue(nickOk.ok)
        assertFalse(nickOk.needNickname)
        assertEquals("王总", nickOk.nickname)
    }
}
