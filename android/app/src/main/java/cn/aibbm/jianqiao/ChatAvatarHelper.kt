package cn.aibbm.jianqiao

import java.util.Locale

object ChatAvatarHelper {

    enum class RoleKind {
        AI,
        OFFICIAL,
        MEMBER
    }

    data class AvatarSpec(
        val label: String,
        val colorArgb: Int,
        val roleKind: RoleKind
    )

    // Distinct high-contrast tones (literal ARGB ints so JVM JUnit tests work without Android Color stubs)
    const val COLOR_AI_ACCENT: Int = 0xFF059669.toInt()       // Emerald Green (AI Assistant)
    const val COLOR_OFFICIAL_ACCENT: Int = 0xFFD97706.toInt() // Warm Amber (Official Staff)

    // Deterministic member palette (matching RoomListView aesthetic, visually separated from AI/Official)
    val MEMBER_PALETTE: IntArray = intArrayOf(
        0xFF2563EB.toInt(), // Royal Blue
        0xFF4F46E5.toInt(), // Indigo
        0xFF0284C7.toInt(), // Sky Blue
        0xFF7C3AED.toInt(), // Violet
        0xFF0D7A6F.toInt(), // Deep Teal
        0xFF4B586E.toInt(), // Slate
        0xFFE11D48.toInt()  // Rose
    )

    @JvmStatic
    fun resolveRoleKind(senderName: String?, senderRole: String?): RoleKind {
        val role = senderRole?.trim()?.lowercase(Locale.ROOT) ?: ""
        val name = senderName?.trim() ?: ""
        if (role == "ai" || role == "assistant" || role == "bot" || name.contains("助手")) {
            return RoleKind.AI
        }
        if (role == "staff" || role == "admin" || name == ChatMentionHelper.OFFICIAL_STAFF_NAME) {
            return RoleKind.OFFICIAL
        }
        return RoleKind.MEMBER
    }

    @JvmStatic
    @JvmOverloads
    fun resolve(senderName: String?, senderRole: String?, isMine: Boolean = false): AvatarSpec {
        val trimmedName = senderName?.trim() ?: ""
        val kind = resolveRoleKind(trimmedName, senderRole)

        return when (kind) {
            RoleKind.AI -> {
                val label = when {
                    trimmedName.isEmpty() ||
                        trimmedName == ChatMentionHelper.DEFAULT_BOT_NAME ||
                        trimmedName.equals("AI", ignoreCase = true) ||
                        trimmedName.equals("AI助手", ignoreCase = true) -> "AI"
                    else -> Models.avatarText(trimmedName)
                }
                AvatarSpec(label = label, colorArgb = COLOR_AI_ACCENT, roleKind = RoleKind.AI)
            }
            RoleKind.OFFICIAL -> {
                val display = if (trimmedName.isNotEmpty()) trimmedName else ChatMentionHelper.OFFICIAL_STAFF_NAME
                AvatarSpec(
                    label = Models.avatarText(display),
                    colorArgb = COLOR_OFFICIAL_ACCENT,
                    roleKind = RoleKind.OFFICIAL
                )
            }
            RoleKind.MEMBER -> {
                val display = when {
                    trimmedName.isNotEmpty() -> trimmedName
                    isMine -> "我"
                    else -> "成员"
                }
                val seed = if (trimmedName.isNotEmpty()) trimmedName else if (isMine) "self_user" else "peer_member"
                val idx = Models.avatarColorIndex(seed, MEMBER_PALETTE.size)
                AvatarSpec(
                    label = Models.avatarText(display),
                    colorArgb = MEMBER_PALETTE[idx],
                    roleKind = RoleKind.MEMBER
                )
            }
        }
    }
}
