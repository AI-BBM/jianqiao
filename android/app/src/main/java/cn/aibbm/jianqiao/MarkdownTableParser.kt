package cn.aibbm.jianqiao

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object MarkdownTableParser {

    enum class ColumnAlign {
        LEFT,
        CENTER,
        RIGHT
    }

    sealed class Block

    data class TextBlock(
        val markdown: String
    ) : Block()

    data class TableBlock(
        val headers: List<String>,
        val alignments: List<ColumnAlign>,
        val rows: List<List<String>>,
        val rawMarkdown: String
    ) : Block() {
        val columnCount: Int get() = headers.size
        val rowCount: Int get() = rows.size
    }

    /**
     * Pure view/window configuration policy for DocumentViewerActivity.
     * Table fullscreen mode enters sensor landscape + immersive full-bleed layout
     * with no top header, no copy button, and a minimal translucent floating back pill.
     */
    data class TableFullscreenConfig(
        val isTableFullscreen: Boolean,
        val forceSensorLandscape: Boolean,
        val lockPortrait: Boolean,
        val immersiveSystemBars: Boolean,
        val showTopHeader: Boolean,
        val showCopyButton: Boolean,
        val showFloatingBackButton: Boolean,
        val floatingBackLabel: String,
        val floatingBackContentDesc: String,
        val contentTopClearanceDp: Int,
        val contentSidePaddingDp: Int
    )

    @JvmStatic
    fun resolveFullscreenConfig(tableMarkdown: String?): TableFullscreenConfig {
        val isTableMode = !tableMarkdown.isNullOrBlank()
        return if (isTableMode) {
            TableFullscreenConfig(
                isTableFullscreen = true,
                forceSensorLandscape = true,
                lockPortrait = false,
                immersiveSystemBars = true,
                showTopHeader = false,
                showCopyButton = false,
                showFloatingBackButton = true,
                floatingBackLabel = "← 返回",
                floatingBackContentDesc = "返回",
                contentTopClearanceDp = 52,
                contentSidePaddingDp = 12
            )
        } else {
            TableFullscreenConfig(
                isTableFullscreen = false,
                forceSensorLandscape = false,
                lockPortrait = true,
                immersiveSystemBars = false,
                showTopHeader = true,
                showCopyButton = false,
                showFloatingBackButton = false,
                floatingBackLabel = "← 返回",
                floatingBackContentDesc = "返回",
                contentTopClearanceDp = 12,
                contentSidePaddingDp = 12
            )
        }
    }

    private val FENCE_REGEX = Regex("^\\s{0,3}(`{3,}|~{3,}).*$")
    private val SEP_CELL_REGEX = Regex("^:?-{1,}:?$")

    @JvmStatic
    fun hasMarkdownTable(markdown: String?): Boolean {
        if (markdown.isNullOrBlank() || !markdown.contains('|')) return false
        return parse(markdown).any { it is TableBlock }
    }

    @JvmStatic
    fun parse(markdown: String?): List<Block> {
        if (markdown.isNullOrEmpty()) return emptyList()
        val lines = markdown.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val blocks = ArrayList<Block>()
        val textBuf = ArrayList<String>()

        var inFence = false
        var fenceChar = '`'
        var fenceLen = 0
        var i = 0

        fun flushText() {
            if (textBuf.isEmpty()) return
            // Trim leading/trailing blank lines around tables while preserving internal structure
            var start = 0
            var end = textBuf.size
            while (start < end && textBuf[start].isBlank()) start++
            while (end > start && textBuf[end - 1].isBlank()) end--
            if (end > start) {
                blocks.add(TextBlock(textBuf.subList(start, end).joinToString("\n")))
            }
            textBuf.clear()
        }

        while (i < lines.size) {
            val line = lines[i]
            val fenceMatch = FENCE_REGEX.matchEntire(line)
            if (fenceMatch != null) {
                val marker = fenceMatch.groupValues[1]
                if (!inFence) {
                    inFence = true
                    fenceChar = marker[0]
                    fenceLen = marker.length
                } else if (marker[0] == fenceChar && marker.length >= fenceLen && line.trim().all { it == fenceChar }) {
                    inFence = false
                }
                textBuf.add(line)
                i++
                continue
            }

            if (!inFence && i + 1 < lines.size) {
                val headerCells = splitTableRowIfCandidate(line)
                val sepAligns = parseSeparatorRow(lines[i + 1])
                if (headerCells != null && sepAligns != null && headerCells.isNotEmpty() && sepAligns.size == headerCells.size) {
                    flushText()
                    val rawTableLines = ArrayList<String>()
                    rawTableLines.add(line)
                    rawTableLines.add(lines[i + 1])
                    val bodyRows = ArrayList<List<String>>()
                    val colCount = headerCells.size
                    var j = i + 2
                    while (j < lines.size) {
                        val rowLine = lines[j]
                        if (rowLine.isBlank() || FENCE_REGEX.matches(rowLine)) break
                        val rowCells = splitTableRowIfCandidate(rowLine) ?: break
                        rawTableLines.add(rowLine)
                        bodyRows.add(normalizeRowLength(rowCells, colCount))
                        j++
                    }
                    blocks.add(
                        TableBlock(
                            headers = headerCells,
                            alignments = sepAligns,
                            rows = bodyRows,
                            rawMarkdown = rawTableLines.joinToString("\n")
                        )
                    )
                    i = j
                    continue
                }
            }

            textBuf.add(line)
            i++
        }

        flushText()
        return blocks
    }

    /**
     * Estimates comfortable per-column width (in dp) so wide 4~10 column tables never collapse into
     * 1-2 character vertical strips. CJK / full-width characters count as 2 units, ASCII as 1 unit.
     */
    @JvmStatic
    fun computeColumnWidthsDp(table: TableBlock, isFullscreen: Boolean): List<Int> {
        val minDp = if (isFullscreen) 84 else 72
        val maxDp = if (isFullscreen) 300 else 210
        val unitDp = if (isFullscreen) 8.5f else 8.0f
        val horizontalPadDp = if (isFullscreen) 28 else 24

        val colCount = table.columnCount
        val out = ArrayList<Int>(colCount)
        for (c in 0 until colCount) {
            var maxUnits = visualUnits(stripInlineMarkers(table.headers[c])) + 2 // bold header breathing room
            for (row in table.rows) {
                if (c < row.size) {
                    val u = visualUnits(stripInlineMarkers(row[c]))
                    if (u > maxUnits) maxUnits = u
                }
            }
            val desired = (maxUnits * unitDp).roundToInt() + horizontalPadDp
            out.add(min(maxDp, max(minDp, desired)))
        }
        return out
    }

    private fun splitTableRowIfCandidate(line: String): List<String>? {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || !containsUnescapedPipe(trimmed)) return null

        var body = trimmed
        val hasLeadingPipe = body.startsWith("|")
        if (hasLeadingPipe) {
            body = body.substring(1)
        }
        if (endsWithUnescapedPipe(body)) {
            body = body.substring(0, body.length - 1)
        }

        val cells = ArrayList<String>()
        val cur = StringBuilder()
        var idx = 0
        while (idx < body.length) {
            val ch = body[idx]
            if (ch == '\\' && idx + 1 < body.length && body[idx + 1] == '|') {
                cur.append('|')
                idx += 2
                continue
            }
            if (ch == '|') {
                cells.add(cur.toString().trim())
                cur.setLength(0)
                idx++
                continue
            }
            cur.append(ch)
            idx++
        }
        cells.add(cur.toString().trim())

        // Require at least 2 columns, OR 1 column explicitly wrapped with leading pipe
        if (cells.size < 2 && !hasLeadingPipe) return null
        return cells
    }

    private fun parseSeparatorRow(line: String): List<ColumnAlign>? {
        val cells = splitTableRowIfCandidate(line) ?: return null
        if (cells.isEmpty()) return null
        val aligns = ArrayList<ColumnAlign>(cells.size)
        for (rawCell in cells) {
            val cell = rawCell.replace(" ", "")
            if (!SEP_CELL_REGEX.matches(cell)) return null
            val leftColon = cell.startsWith(":")
            val rightColon = cell.endsWith(":")
            val align = when {
                leftColon && rightColon -> ColumnAlign.CENTER
                rightColon -> ColumnAlign.RIGHT
                else -> ColumnAlign.LEFT
            }
            aligns.add(align)
        }
        return aligns
    }

    private fun normalizeRowLength(cells: List<String>, colCount: Int): List<String> {
        if (cells.size == colCount) return cells
        val out = ArrayList<String>(colCount)
        for (i in 0 until colCount) {
            out.add(if (i < cells.size) cells[i] else "")
        }
        return out
    }

    private fun containsUnescapedPipe(s: String): Boolean {
        var i = 0
        while (i < s.length) {
            if (s[i] == '\\' && i + 1 < s.length && s[i + 1] == '|') {
                i += 2
                continue
            }
            if (s[i] == '|') return true
            i++
        }
        return false
    }

    private fun endsWithUnescapedPipe(s: String): Boolean {
        if (!s.endsWith("|")) return false
        var backslashes = 0
        var i = s.length - 2
        while (i >= 0 && s[i] == '\\') {
            backslashes++
            i--
        }
        return (backslashes % 2) == 0
    }

    private fun stripInlineMarkers(raw: String): String {
        return raw
            .replace(Regex("!\\[([^\\]]*)]\\([^)]*\\)"), "$1")
            .replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1")
            .replace("**", "")
            .replace("__", "")
            .replace("~~", "")
            .replace("`", "")
            .trim()
    }

    private fun visualUnits(s: String): Int {
        var units = 0
        for (ch in s) {
            units += if (ch.code >= 0x2E80) 2 else 1
        }
        return units
    }
}
