package cn.aibbm.jianqiao

import java.util.Locale

object LoginOnboardingPolicy {

    const val MAX_NICKNAME_LENGTH = 32
    const val CODE_SMS_ACCESS_DENIED = "SMS_ACCESS_DENIED"
    const val REASON_MISSING_INVITE = "missing_invite"
    const val REASON_INVALID_INVITE = "invalid_invite"

    enum class SmsSendErrorKind {
        NEED_INVITE_URL,
        INVALID_INVITE_URL,
        NORMAL_ERROR
    }

    enum class LandingAction {
        PROMPT_NICKNAME,
        OPEN_SINGLE_ROOM,
        OPEN_ROOM_LIST
    }

    data class NicknameValidationResult(
        val valid: Boolean,
        val normalized: String,
        val errorMessage: String
    )

    data class PostLoginLanding(
        val action: LandingAction,
        val singleRoom: Models.RoomInfo? = null
    )

    private val CHINA_MOBILE_EMBEDDED_REGEX = Regex("1[3-9]\\d{9}")
    private val ROOM_URL_TOKEN_REGEX = Regex("/r/([A-Za-z0-9_-]{4,64})")
    private val RAW_TOKEN_REGEX = Regex("^[A-Za-z0-9_-]{8,64}$")

    @JvmStatic
    fun classifySmsSendError(httpCode: Int, code: String?, reason: String?): SmsSendErrorKind {
        val normCode = code?.trim()?.uppercase(Locale.ROOT) ?: ""
        val normReason = reason?.trim()?.lowercase(Locale.ROOT) ?: ""
        if (normReason == REASON_INVALID_INVITE) {
            return SmsSendErrorKind.INVALID_INVITE_URL
        }
        if (normReason == REASON_MISSING_INVITE) {
            return SmsSendErrorKind.NEED_INVITE_URL
        }
        if (normCode == CODE_SMS_ACCESS_DENIED && normReason.isEmpty()) {
            return SmsSendErrorKind.NEED_INVITE_URL
        }
        if (httpCode == 403 && normCode == CODE_SMS_ACCESS_DENIED) {
            return SmsSendErrorKind.NEED_INVITE_URL
        }
        return SmsSendErrorKind.NORMAL_ERROR
    }

    /**
     * Extracts room token from a full invite URL (e.g. `https://chat.aibbm.cn/r/<token>?a=1`),
     * pasted message containing `/r/<token>`, or a bare room token.
     */
    @JvmStatic
    fun extractRoomTokenFromInput(raw: String?): String {
        val s = raw?.trim() ?: ""
        if (s.isEmpty()) return ""
        val match = ROOM_URL_TOKEN_REGEX.find(s)
        if (match != null) {
            return match.groupValues[1]
        }
        if (RAW_TOKEN_REGEX.matches(s)) {
            return s
        }
        return ""
    }

    @JvmStatic
    fun isFullRoomUrl(raw: String?): Boolean {
        val s = raw?.trim() ?: ""
        return s.startsWith("http://", ignoreCase = true) ||
            s.startsWith("https://", ignoreCase = true) ||
            s.contains("/r/")
    }

    /**
     * Validates a user-entered nickname:
     * - trimmed length in 1..32
     * - must NOT contain a full 11-digit China mainland mobile number (`1[3-9]\d{9}`)
     */
    @JvmStatic
    fun validateNicknameInput(raw: String?): NicknameValidationResult {
        val trimmed = raw?.trim() ?: ""
        if (trimmed.isEmpty()) {
            return NicknameValidationResult(false, "", "请输入您的称呼或昵称")
        }
        if (trimmed.length > MAX_NICKNAME_LENGTH) {
            return NicknameValidationResult(false, trimmed, "昵称长度不能超过 $MAX_NICKNAME_LENGTH 个字符")
        }
        if (CHINA_MOBILE_EMBEDDED_REGEX.containsMatchIn(trimmed)) {
            return NicknameValidationResult(false, trimmed, "昵称不能包含完整的 11 位手机号")
        }
        return NicknameValidationResult(true, trimmed, "")
    }

    /**
     * Resolves post-login / session-restore landing destination:
     * 1. Non-admin with `needNickname == true` -> prompt for nickname first
     * 2. Non-admin bound to exactly 1 active room -> open that room directly
     * 3. Admin or user with 0 / >=2 active rooms -> open room list
     */
    @JvmStatic
    fun resolvePostLoginLanding(
        isAdmin: Boolean,
        needNickname: Boolean,
        rooms: List<Models.RoomInfo?>?
    ): PostLoginLanding {
        if (!isAdmin && needNickname) {
            return PostLoginLanding(LandingAction.PROMPT_NICKNAME, null)
        }
        if (!isAdmin && rooms != null) {
            val active = rooms.filterNotNull().filter { !it.archived && !it.token.isNullOrBlank() }
            if (active.size == 1) {
                return PostLoginLanding(LandingAction.OPEN_SINGLE_ROOM, active[0])
            }
        }
        return PostLoginLanding(LandingAction.OPEN_ROOM_LIST, null)
    }
}
