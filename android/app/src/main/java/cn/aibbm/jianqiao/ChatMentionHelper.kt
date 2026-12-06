package cn.aibbm.jianqiao

import java.util.Locale

object ChatMentionHelper {

    const val DEFAULT_BOT_NAME = "项目助手"
    const val OFFICIAL_STAFF_NAME = "小旭"
    const val MAX_MENTION_QUERY_LEN = 24

    enum class MentionRole(val badgeLabel: String) {
        AI("AI"),
        OFFICIAL("官方"),
        MEMBER("成员")
    }

    data class MentionCandidate(
        val name: String,
        val role: MentionRole,
        val senderRoleRaw: String
    )

    data class ActiveMentionQuery(
        val mentionStart: Int,
        val cursorPos: Int,
        val query: String
    )

    data class MentionReplacement(
        val text: String,
        val cursorPos: Int
    )

    data class MentionRange(
        val start: Int,
        val end: Int,
        val name: String,
        val isSelf: Boolean
    )

    private val URL_REGEX = Regex("https?://[^\\s<>\"'\\)\\]]+", RegexOption.IGNORE_CASE)
    private val EMAIL_REGEX = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")

    /**
     * Builds the mention candidate pool aligned with web `getMentionPool()`:
     * 1. Room `botName` (default `项目助手`, role=AI) pinned first
     * 2. Official staff `小旭` (role=官方) pinned second (deduplicated)
     * 3. Deduplicated speakers from loaded room messages in reverse chronological order
     */
    @JvmStatic
    fun buildMentionCandidates(
        botName: String?,
        messages: List<Models.ChatMessage?>?
    ): List<MentionCandidate> {
        val result = ArrayList<MentionCandidate>()
        val seen = HashSet<String>()

        fun addIfNew(rawName: String?, role: MentionRole, senderRoleRaw: String) {
            val clean = rawName?.trim() ?: ""
            if (clean.isEmpty() || clean.length > MAX_MENTION_QUERY_LEN) return
            val key = clean.lowercase(Locale.ROOT)
            if (seen.add(key)) {
                result.add(MentionCandidate(clean, role, senderRoleRaw))
            }
        }

        val effectiveBot = botName?.trim().takeIf { !it.isNullOrEmpty() } ?: DEFAULT_BOT_NAME
        addIfNew(effectiveBot, MentionRole.AI, "ai")
        addIfNew(OFFICIAL_STAFF_NAME, MentionRole.OFFICIAL, "staff")

        if (messages != null) {
            for (i in messages.size - 1 downTo 0) {
                val msg = messages[i] ?: continue
                if (SystemNoticeHelper.isSystemSender(msg.senderRole, msg.msgType, msg.senderName)) continue
                val name = msg.senderName?.trim() ?: ""
                if (name.isEmpty()) continue
                val role = when {
                    msg.isAssistantRole() -> MentionRole.AI
                    msg.isOfficialStaffRole() || name == OFFICIAL_STAFF_NAME -> MentionRole.OFFICIAL
                    else -> MentionRole.MEMBER
                }
                val rawRole = when (role) {
                    MentionRole.AI -> "ai"
                    MentionRole.OFFICIAL -> "staff"
                    MentionRole.MEMBER -> msg.senderRole?.trim().takeIf { !it.isNullOrEmpty() } ?: "user"
                }
                addIfNew(name, role, rawRole)
            }
        }
        return result
    }

    /**
     * Scans backward from [cursorPos] to find an active `@` or full-width `＠` mention trigger.
     * Rejects emails (e.g., `user@example.com`), whitespace inside the query, and queries longer than 24 chars.
     */
    @JvmStatic
    fun findActiveMentionQuery(text: CharSequence?, cursorPos: Int): ActiveMentionQuery? {
        if (text == null || text.isEmpty() || cursorPos <= 0) return null
        val end = cursorPos.coerceAtMost(text.length)
        for (i in end - 1 downTo 0) {
            val ch = text[i]
            if (ch.isWhitespace()) {
                return null
            }
            if (ch == '@' || ch == '\uFF20') {
                if (i > 0 && !isValidMentionPrefix(text[i - 1])) {
                    return null
                }
                val query = text.subSequence(i + 1, end).toString()
                if (query.length > MAX_MENTION_QUERY_LEN) {
                    return null
                }
                return ActiveMentionQuery(mentionStart = i, cursorPos = end, query = query)
            }
        }
        return null
    }

    @JvmStatic
    fun filterCandidates(
        candidates: List<MentionCandidate>?,
        query: String?
    ): List<MentionCandidate> {
        if (candidates.isNullOrEmpty()) return emptyList()
        val q = query?.trim()?.lowercase(Locale.ROOT) ?: ""
        if (q.isEmpty()) return ArrayList(candidates)
        val prefixMatches = ArrayList<MentionCandidate>()
        val substringMatches = ArrayList<MentionCandidate>()
        for (c in candidates) {
            val lower = c.name.lowercase(Locale.ROOT)
            if (lower.startsWith(q)) {
                prefixMatches.add(c)
            } else if (lower.contains(q)) {
                substringMatches.add(c)
            }
        }
        prefixMatches.addAll(substringMatches)
        return prefixMatches
    }

    @JvmStatic
    fun applyMentionSelection(
        text: String?,
        mentionStart: Int,
        cursorPos: Int,
        candidateName: String
    ): MentionReplacement {
        val src = text ?: ""
        val safeStart = mentionStart.coerceIn(0, src.length)
        val safeEnd = cursorPos.coerceIn(safeStart, src.length)
        val inserted = "@${candidateName.trim()} "
        val updated = src.substring(0, safeStart) + inserted + src.substring(safeEnd)
        return MentionReplacement(text = updated, cursorPos = safeStart + inserted.length)
    }

    /**
     * Computes excluded character ranges in raw Markdown/plain text corresponding to
     * fenced code blocks, inline code spans, URLs, and email addresses.
     */
    @JvmStatic
    fun computeRawExclusions(text: CharSequence?): List<IntRange> {
        if (text.isNullOrEmpty()) return emptyList()
        val s = text.toString()
        val ranges = ArrayList<IntRange>()

        // 1. Fenced code blocks (``` or ~~~)
        var pos = 0
        val len = s.length
        while (pos < len) {
            val lineStart = pos
            var lineEnd = s.indexOf('\n', pos)
            if (lineEnd < 0) lineEnd = len
            val line = s.substring(lineStart, lineEnd)
            val trimmed = line.trimStart()
            val fenceChar = when {
                trimmed.startsWith("```") -> '`'
                trimmed.startsWith("~~~") -> '~'
                else -> null
            }
            if (fenceChar != null) {
                var fenceLen = 0
                while (fenceLen < trimmed.length && trimmed[fenceLen] == fenceChar) {
                    fenceLen++
                }
                var searchPos = if (lineEnd < len) lineEnd + 1 else len
                var blockEnd = len
                while (searchPos < len) {
                    var nextEnd = s.indexOf('\n', searchPos)
                    if (nextEnd < 0) nextEnd = len
                    val nextTrimmed = s.substring(searchPos, nextEnd).trim()
                    if (nextTrimmed.length >= fenceLen && nextTrimmed.all { it == fenceChar }) {
                        blockEnd = nextEnd
                        searchPos = if (nextEnd < len) nextEnd + 1 else len
                        break
                    }
                    searchPos = if (nextEnd < len) nextEnd + 1 else len
                }
                ranges.add(lineStart until blockEnd)
                pos = searchPos
            } else {
                pos = if (lineEnd < len) lineEnd + 1 else len
            }
        }

        // 2. Inline code spans (`...`) outside fenced blocks
        var i = 0
        while (i < len) {
            if (isInsideAny(i, ranges)) {
                i++
                continue
            }
            if (s[i] == '`') {
                var tickCount = 0
                while (i + tickCount < len && s[i + tickCount] == '`') {
                    tickCount++
                }
                val delimiter = "`".repeat(tickCount)
                val closeIdx = s.indexOf(delimiter, i + tickCount)
                if (closeIdx > i + tickCount) {
                    ranges.add(i until (closeIdx + tickCount))
                    i = closeIdx + tickCount
                    continue
                }
                i += tickCount
                continue
            }
            i++
        }

        // 3. URLs and email addresses
        for (m in URL_REGEX.findAll(s)) {
            ranges.add(m.range)
        }
        for (m in EMAIL_REGEX.findAll(s)) {
            ranges.add(m.range)
        }
        return ranges
    }

    /**
     * Extracts all valid `@<name>` mention ranges in [text], skipping any index inside [excludedRanges],
     * URLs, and email addresses. Prefers longest matching [knownNames] before falling back to the
     * general `@[\u4e00-\u9fa5A-Za-z0-9_·-]{1,24}` token pattern.
     */
    @JvmStatic
    @JvmOverloads
    fun findMentionRanges(
        text: CharSequence?,
        knownNames: Collection<String>? = null,
        selfNames: Collection<String>? = null,
        excludedRanges: List<IntRange> = emptyList()
    ): List<MentionRange> {
        if (text.isNullOrEmpty()) return emptyList()
        val s = text.toString()
        val len = s.length

        val allExclusions = ArrayList<IntRange>(excludedRanges.size + 4)
        allExclusions.addAll(excludedRanges)
        for (m in URL_REGEX.findAll(s)) {
            allExclusions.add(m.range)
        }
        for (m in EMAIL_REGEX.findAll(s)) {
            allExclusions.add(m.range)
        }

        val sortedKnown = ArrayList<String>()
        val knownSeen = HashSet<String>()
        if (knownNames != null) {
            for (raw in knownNames) {
                val c = raw.trim()
                if (c.isNotEmpty() && c.length <= MAX_MENTION_QUERY_LEN && knownSeen.add(c.lowercase(Locale.ROOT))) {
                    sortedKnown.add(c)
                }
            }
        }
        if (selfNames != null) {
            for (raw in selfNames) {
                val c = raw.trim()
                if (c.isNotEmpty() && c.length <= MAX_MENTION_QUERY_LEN && knownSeen.add(c.lowercase(Locale.ROOT))) {
                    sortedKnown.add(c)
                }
            }
        }
        sortedKnown.sortByDescending { it.length }

        val selfLowerSet = HashSet<String>()
        if (selfNames != null) {
            for (raw in selfNames) {
                val c = raw.trim()
                if (c.isNotEmpty()) selfLowerSet.add(c.lowercase(Locale.ROOT))
            }
        }

        val out = ArrayList<MentionRange>()
        var i = 0
        while (i < len) {
            val ch = s[i]
            if ((ch == '@' || ch == '\uFF20') && !isInsideAny(i, allExclusions)) {
                if (i > 0 && !isValidMentionPrefix(s[i - 1])) {
                    i++
                    continue
                }
                val afterAt = i + 1
                if (afterAt >= len) {
                    i++
                    continue
                }

                // 1. Try longest known member name match first
                var matchedName: String? = null
                var matchedEnd = -1
                for (known in sortedKnown) {
                    val candidateEnd = afterAt + known.length
                    if (candidateEnd <= len && s.regionMatches(afterAt, known, 0, known.length, ignoreCase = true)) {
                        // Avoid matching only a prefix of a longer identifier (e.g., @AI inside @AIBBM)
                        if (candidateEnd == len || !isMentionBodyChar(s[candidateEnd])) {
                            if (!overlapsAny(i, candidateEnd, allExclusions)) {
                                matchedName = s.substring(afterAt, candidateEnd)
                                matchedEnd = candidateEnd
                                break
                            }
                        }
                    }
                }

                // 2. Fallback to general mention token `@[\u4e00-\u9fa5A-Za-z0-9_·-]{1,24}`
                if (matchedName == null) {
                    var j = afterAt
                    while (j < len && (j - afterAt) < MAX_MENTION_QUERY_LEN && isMentionBodyChar(s[j])) {
                        j++
                    }
                    if (j > afterAt && !overlapsAny(i, j, allExclusions)) {
                        // Guard against trailing hyphen/dot-domain like `@example.com`
                        val nextIsDomainDot = j < len && s[j] == '.' && (j + 1 < len) && s[j + 1].isLetter()
                        if (!nextIsDomainDot) {
                            matchedName = s.substring(afterAt, j)
                            matchedEnd = j
                        }
                    }
                }

                if (matchedName != null && matchedEnd > afterAt) {
                    val isSelf = selfLowerSet.contains(matchedName.lowercase(Locale.ROOT))
                    out.add(MentionRange(start = i, end = matchedEnd, name = matchedName, isSelf = isSelf))
                    i = matchedEnd
                    continue
                }
            }
            i++
        }
        return out
    }

    @JvmStatic
    @JvmOverloads
    fun mentionsCurrentUser(
        content: CharSequence?,
        selfNames: Collection<String>?,
        knownNames: Collection<String>? = null
    ): Boolean {
        if (content.isNullOrBlank() || selfNames.isNullOrEmpty()) return false
        val exclusions = computeRawExclusions(content)
        val ranges = findMentionRanges(
            text = content,
            knownNames = knownNames,
            selfNames = selfNames,
            excludedRanges = exclusions
        )
        return ranges.any { it.isSelf }
    }

    internal fun isValidMentionPrefix(ch: Char): Boolean {
        if (ch.isWhitespace()) return true
        // Reject characters that commonly precede `@` in emails, URLs, or chained @ tokens
        if (ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9') return false
        if (ch == '_' || ch == '.' || ch == '-' || ch == '+' || ch == '%' || ch == '/' || ch == '@' || ch == '\uFF20') {
            return false
        }
        return true
    }

    private fun isMentionBodyChar(ch: Char): Boolean {
        if (ch in '\u4e00'..'\u9fa5') return true
        if (ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9') return true
        return ch == '_' || ch == '\u00B7' || ch == '-'
    }

    private fun isInsideAny(index: Int, ranges: List<IntRange>): Boolean {
        for (r in ranges) {
            if (index in r) return true
        }
        return false
    }

    private fun overlapsAny(start: Int, endExclusive: Int, ranges: List<IntRange>): Boolean {
        val last = endExclusive - 1
        for (r in ranges) {
            if (!r.isEmpty() && start <= r.last && last >= r.first) {
                return true
            }
        }
        return false
    }
}
