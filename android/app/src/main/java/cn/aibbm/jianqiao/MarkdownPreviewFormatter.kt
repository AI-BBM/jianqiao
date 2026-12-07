package cn.aibbm.jianqiao

object MarkdownPreviewFormatter {

    private val FENCE_LINE_REGEX = Regex("""(?m)^\s*```[^\n]*$""")
    private val TILDE_FENCE_LINE_REGEX = Regex("""(?m)^\s*~~~[^\n]*$""")
    private val HR_LINE_REGEX = Regex("""(?m)^\s*(?:[-*_]\s*){3,}$""")
    private val HEADING_REGEX = Regex("""(?m)^\s{0,3}#{1,6}\s+""")
    private val INLINE_HEADING_REGEX = Regex("""(?<=[\s：:，,。；;！!？?])#{1,6}\s+""")
    private val BLOCKQUOTE_REGEX = Regex("""(?m)^\s*(?:>\s?)+""")
    private val LIST_MARKER_REGEX = Regex("""(?m)^\s*(?:[-*+]|\d+\.)\s+""")
    private val IMAGE_LINK_REGEX = Regex("""!\[([^]]*)]\(([^)]+)\)""")
    private val LINK_REGEX = Regex("""\[([^]]+)]\(([^)]+)\)""")
    private val BOLD_ASTERISK_REGEX = Regex("""\*\*([^*]+?)\*\*""")
    private val BOLD_UNDERSCORE_REGEX = Regex("""(?<![A-Za-z0-9_])__([^_]+?)__(?![A-Za-z0-9_])""")
    private val STRIKE_REGEX = Regex("""~~([^~]+?)~~""")
    private val INLINE_CODE_REGEX = Regex("""`([^`]+)`""")
    private val ITALIC_ASTERISK_REGEX = Regex("""(?<!\*)\*([^*\n]+?)\*(?!\*)""")
    private val UNCLOSED_DOUBLE_ASTERISK_REGEX = Regex("""\*{2,}""")
    private val TRAILING_ORPHAN_ASTERISK_REGEX = Regex("""\*+(?=\s*(?:\.{3}|…)?\s*$)""")
    private val TABLE_SEP_LINE_REGEX = Regex("""(?m)^\s*\|?(?:\s*:?-+:?\s*\|)+\s*:?-+:?\s*\|?\s*$""")
    private val MULTI_SPACE_REGEX = Regex("""\s+""")

    // Matches **...** spans where spaces snuck right before closing ** or right after opening **
    private val BOLD_SPAN_REGEX = Regex("""\*\*([^\n*](?:[^\n*]*?[^\n*])?|\s*[^\n*]+?\s*)\*\*""")

    /**
     * Strips Markdown syntax for single-line conversation list previews while preserving
     * meaningful text and snake_case identifiers.
     */
    @JvmStatic
    fun formatPreview(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        var s = raw.replace("\r\n", "\n").replace('\r', '\n')
        s = ChatChoiceHelper.replaceChoiceBlocksForPreview(s)
        s = FENCE_LINE_REGEX.replace(s, " ")
        s = TILDE_FENCE_LINE_REGEX.replace(s, " ")
        s = TABLE_SEP_LINE_REGEX.replace(s, " ")
        s = HR_LINE_REGEX.replace(s, " ")
        s = HEADING_REGEX.replace(s, "")
        s = INLINE_HEADING_REGEX.replace(s, " ")
        s = BLOCKQUOTE_REGEX.replace(s, "")
        s = LIST_MARKER_REGEX.replace(s, "")
        s = IMAGE_LINK_REGEX.replace(s) { m ->
            val alt = m.groupValues[1].trim()
            if (alt.isEmpty()) "[图片]" else alt
        }
        s = LINK_REGEX.replace(s) { m -> m.groupValues[1] }
        s = INLINE_CODE_REGEX.replace(s) { m -> m.groupValues[1] }
        s = BOLD_ASTERISK_REGEX.replace(s) { m -> m.groupValues[1].trim() }
        s = BOLD_UNDERSCORE_REGEX.replace(s) { m -> m.groupValues[1].trim() }
        s = STRIKE_REGEX.replace(s) { m -> m.groupValues[1] }
        s = ITALIC_ASTERISK_REGEX.replace(s) { m -> m.groupValues[1] }
        s = UNCLOSED_DOUBLE_ASTERISK_REGEX.replace(s, "")
        s = TRAILING_ORPHAN_ASTERISK_REGEX.replace(s, "")
        s = s.replace("|", " ")
        s = MULTI_SPACE_REGEX.replace(s, " ").trim()
        return s
    }

    /**
     * Returns true when the Markdown message contains wide block elements (GFM tables,
     * fenced code blocks, or horizontal rules) that need full available bubble width so
     * Markwon's TableRowSpan / code block spans do not collapse or wrap awkwardly inside
     * a WRAP_CONTENT chat bubble.
     */
    @JvmStatic
    fun needsFullBubbleWidth(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        val normalized = raw.replace("\r\n", "\n").replace('\r', '\n')
        return TABLE_SEP_LINE_REGEX.containsMatchIn(normalized) ||
            FENCE_LINE_REGEX.containsMatchIn(normalized) ||
            TILDE_FENCE_LINE_REGEX.containsMatchIn(normalized) ||
            HR_LINE_REGEX.containsMatchIn(normalized) ||
            ChatChoiceHelper.hasChoiceBlocks(normalized)
    }

    /**
     * Normalizes real-world CJK Markdown emphasis boundaries before passing to CommonMark/Markwon,
     * leaving fenced code blocks and inline code spans completely untouched:
     * 1. Trims accidental inner edge spaces inside `**... **` so CommonMark recognizes closing `**`.
     * 2. Inserts a hairline Unicode space (U+200A, Zs) after closing `**` when preceded by
     *    punctuation (such as CJK `）`/`」`/`】`) and immediately followed by non-whitespace CJK text.
     */
    @JvmStatic
    fun normalizeForCommonMark(raw: String?): String {
        if (raw.isNullOrEmpty()) return ""
        val lines = raw.replace("\r\n", "\n").split('\n')
        val out = StringBuilder(raw.length + 16)
        var inFence = false
        var fenceChar = '`'
        var fenceLen = 0

        for (idx in lines.indices) {
            if (idx > 0) out.append('\n')
            val line = lines[idx]
            val trimmedStart = line.trimStart()
            if (!inFence) {
                val fc = detectFenceStart(trimmedStart)
                if (fc != null) {
                    inFence = true
                    fenceChar = fc.first
                    fenceLen = fc.second
                    out.append(line)
                    continue
                }
                out.append(normalizeLineOutsideInlineCode(line))
            } else {
                out.append(line)
                if (isFenceEnd(trimmedStart, fenceChar, fenceLen)) {
                    inFence = false
                }
            }
        }
        return out.toString()
    }

    private fun detectFenceStart(trimmedStart: String): Pair<Char, Int>? {
        if (trimmedStart.length < 3) return null
        val ch = trimmedStart[0]
        if (ch != '`' && ch != '~') return null
        var count = 0
        while (count < trimmedStart.length && trimmedStart[count] == ch) count++
        if (count < 3) return null
        // Backtick info string cannot contain backticks
        if (ch == '`' && trimmedStart.indexOf('`', count) >= 0) return null
        return ch to count
    }

    private fun isFenceEnd(trimmedStart: String, fenceChar: Char, minLen: Int): Boolean {
        var count = 0
        while (count < trimmedStart.length && trimmedStart[count] == fenceChar) count++
        if (count < minLen) return false
        return trimmedStart.substring(count).isBlank()
    }

    private fun normalizeLineOutsideInlineCode(line: String): String {
        if (!line.contains("**")) return line
        val sb = StringBuilder(line.length + 8)
        var i = 0
        val n = line.length
        while (i < n) {
            if (line[i] == '`') {
                var ticks = 0
                while (i + ticks < n && line[i + ticks] == '`') ticks++
                val closeIdx = findClosingBackticks(line, i + ticks, ticks)
                if (closeIdx >= 0) {
                    sb.append(line, i, closeIdx + ticks)
                    i = closeIdx + ticks
                } else {
                    sb.append(line, i, i + ticks)
                    i += ticks
                }
            } else {
                val nextTick = line.indexOf('`', i)
                val end = if (nextTick >= 0) nextTick else n
                sb.append(normalizeBoldSegment(line.substring(i, end)))
                i = end
            }
        }
        return sb.toString()
    }

    private fun findClosingBackticks(line: String, start: Int, ticks: Int): Int {
        var i = start
        val n = line.length
        while (i < n) {
            if (line[i] == '`') {
                var count = 0
                while (i + count < n && line[i + count] == '`') count++
                if (count == ticks) return i
                i += count
            } else {
                i++
            }
        }
        return -1
    }

    private fun normalizeBoldSegment(segment: String): String {
        if (!segment.contains("**")) return segment
        val sb = StringBuilder(segment.length + 8)
        var lastEnd = 0
        for (m in BOLD_SPAN_REGEX.findAll(segment)) {
            val start = m.range.first
            val end = m.range.last + 1
            val inner = m.groupValues[1]
            val trimmedInner = inner.trim()
            if (trimmedInner.isEmpty()) continue

            sb.append(segment, lastEnd, start)
            // Ensure opening ** is left-flanking when preceded by non-space and starting with CJK punctuation
            val prevChar = if (start > 0) segment[start - 1] else null
            val firstInner = trimmedInner.first()
            if (prevChar != null && !prevChar.isWhitespace() && !isUnicodePunctuation(prevChar) && isUnicodePunctuation(firstInner)) {
                sb.append('\u200A')
            }
            sb.append("**").append(trimmedInner).append("**")
            // Ensure closing ** is right-flanking when ending with CJK/Unicode punctuation and followed by non-space CJK text
            val lastInner = trimmedInner.last()
            val nextChar = if (end < segment.length) segment[end] else null
            if (nextChar != null && !nextChar.isWhitespace() && !isUnicodePunctuation(nextChar) && isUnicodePunctuation(lastInner)) {
                sb.append('\u200A')
            }
            lastEnd = end
        }
        if (lastEnd < segment.length) {
            sb.append(segment, lastEnd, segment.length)
        }
        return sb.toString()
    }

    private fun isUnicodePunctuation(ch: Char): Boolean {
        val t = Character.getType(ch)
        return t == Character.CONNECTOR_PUNCTUATION.toInt() ||
            t == Character.DASH_PUNCTUATION.toInt() ||
            t == Character.START_PUNCTUATION.toInt() ||
            t == Character.END_PUNCTUATION.toInt() ||
            t == Character.INITIAL_QUOTE_PUNCTUATION.toInt() ||
            t == Character.FINAL_QUOTE_PUNCTUATION.toInt() ||
            t == Character.OTHER_PUNCTUATION.toInt() ||
            t == Character.CURRENCY_SYMBOL.toInt() ||
            t == Character.MATH_SYMBOL.toInt() ||
            t == Character.OTHER_SYMBOL.toInt()
    }
}
