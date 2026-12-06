package cn.aibbm.jianqiao

object SystemNoticeHelper {

    const val COLLAPSED_MAX_LINES = 3
    const val SYSTEM_NOTICE_SENDER_NAME = "系统通知"
    const val EXPAND_LABEL = "展开全文 ▾"
    const val COLLAPSE_LABEL = "收起 ▴"

    // Visual wrap estimate (~21 CJK chars per line inside centered 12sp capsule on a standard phone)
    private const val ESTIMATED_CHARS_PER_LINE = 21

    @JvmStatic
    fun isSystemNotice(senderRole: String?, msgType: String?): Boolean {
        val role = senderRole?.trim() ?: ""
        val type = msgType?.trim() ?: ""
        return role.equals("system", ignoreCase = true) || type.equals("system", ignoreCase = true)
    }

    @JvmStatic
    fun isSystemSender(senderRole: String?, msgType: String?, senderName: String?): Boolean {
        if (isSystemNotice(senderRole, msgType)) return true
        val name = senderName?.trim() ?: ""
        return name == SYSTEM_NOTICE_SENDER_NAME
    }

    @JvmStatic
    fun noticeKey(msg: Models.ChatMessage?, fallbackPosition: Int): String {
        if (msg != null && msg.id > 0L) {
            return "id:${msg.id}"
        }
        val created = msg?.createdAt?.trim() ?: ""
        val hash = (msg?.content ?: "").hashCode()
        return "pos:$fallbackPosition:$created:$hash"
    }

    /**
     * Pure-text heuristic estimating whether a system notice will exceed [maxLines]
     * (used before TextView layout is available and in JVM unit tests).
     */
    @JvmStatic
    @JvmOverloads
    fun needsCollapseByTextHeuristic(
        rawContent: String?,
        maxLines: Int = COLLAPSED_MAX_LINES
    ): Boolean {
        val text = rawContent?.replace("\r\n", "\n")?.replace('\r', '\n')?.trim() ?: ""
        if (text.isEmpty() || maxLines <= 0) return false

        val lines = text.split('\n')
        if (lines.size > maxLines) {
            return true
        }

        var estimatedLines = 0
        for (line in lines) {
            val cleaned = MarkdownPreviewFormatter.formatPreview(line)
            if (cleaned.isEmpty()) {
                estimatedLines += 1
            } else {
                val units = estimateVisualUnits(cleaned)
                estimatedLines += Math.max(1, (units + ESTIMATED_CHARS_PER_LINE - 1) / ESTIMATED_CHARS_PER_LINE)
            }
            if (estimatedLines > maxLines) {
                return true
            }
        }
        return false
    }

    /**
     * Exact post-layout decision using Android TextView Layout line metrics.
     * - When collapsed: show toggle ONLY if lineCount > maxLines or ellipsis is active on the last visible line.
     * - When expanded: always show collapse toggle so the user can fold it back.
     */
    @JvmStatic
    @JvmOverloads
    fun shouldShowToggle(
        isExpanded: Boolean,
        measuredLineCount: Int,
        ellipsisCountOnLastVisibleLine: Int,
        maxLines: Int = COLLAPSED_MAX_LINES
    ): Boolean {
        if (isExpanded) return true
        return measuredLineCount > maxLines || ellipsisCountOnLastVisibleLine > 0
    }

    @JvmStatic
    fun toggleExpanded(expandedKeys: MutableSet<String>, key: String): Boolean {
        return if (expandedKeys.contains(key)) {
            expandedKeys.remove(key)
            false
        } else {
            expandedKeys.add(key)
            true
        }
    }

    @JvmStatic
    fun extractSingleLineSummary(rawContent: String?): String {
        return MarkdownPreviewFormatter.formatPreview(rawContent)
    }

    private fun estimateVisualUnits(s: String): Int {
        var units = 0
        for (ch in s) {
            // ASCII takes roughly half width compared to CJK glyphs
            units += if (ch.code < 128) 1 else 2
        }
        return (units + 1) / 2
    }
}
