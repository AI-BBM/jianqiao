package cn.aibbm.jianqiao

import android.util.Xml
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.io.Reader
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/**
 * Pure-native, zero-external-dependency Excel (.xlsx) and CSV parser.
 * Uses ZipInputStream + XmlPullParser on Android (with a zero-dependency JDK DOM-backed
 * XmlPullParser fallback for pure JVM unit tests where android.util.Xml is stubbed).
 */
object XlsxParser {
    const val MAX_XML_ENTRY_BYTES: Int = 20 * 1024 * 1024
    const val MAX_TOTAL_UNZIP_BYTES: Int = 48 * 1024 * 1024
    const val MAX_CSV_BYTES: Int = 10 * 1024 * 1024
    const val MAX_PREVIEW_ROWS: Int = 500
    const val MAX_PREVIEW_COLS: Int = 64
    const val MAX_SHEETS: Int = 32

    enum class StyleFormatKind {
        GENERAL,
        DATE,
        DATETIME,
        TIME,
        PERCENT
    }

    data class MergeRegion(
        val startRow: Int,
        val startCol: Int,
        val endRow: Int,
        val endCol: Int
    )

    data class SheetData(
        val name: String,
        val rows: List<List<String>>,
        val merges: List<MergeRegion>,
        val totalRows: Int,
        val totalCols: Int,
        val truncatedRows: Boolean,
        val truncatedCols: Boolean
    ) {
        val truncated: Boolean
            get() = truncatedRows || truncatedCols

        val rowCount: Int
            get() = rows.size

        val colCount: Int
            get() = if (rows.isEmpty()) 0 else rows[0].size
    }

    data class WorkbookData(
        val sheets: List<SheetData>,
        val sourceType: String
    )

    fun interface ParserFactory {
        @Throws(Exception::class)
        fun newParser(): XmlPullParser
    }

    private data class SheetRef(val name: String, val relId: String)

    private data class WorkbookMeta(
        val date1904: Boolean,
        val sheetRefs: List<SheetRef>
    )

    private data class StylesMeta(
        val xfFormatKinds: List<StyleFormatKind>
    ) {
        fun kindForStyleIndex(styleIndex: Int): StyleFormatKind {
            return if (styleIndex in xfFormatKinds.indices) xfFormatKinds[styleIndex] else StyleFormatKind.GENERAL
        }
    }

    @JvmStatic
    @Throws(Exception::class)
    fun parseFile(file: File, displayName: String?, mimeType: String?): WorkbookData {
        if (DocFormat.isCsvFile(displayName ?: file.name, mimeType)) {
            return parseCsvFile(file, displayName ?: file.name)
        }
        FileInputStream(file).use { fis ->
            return parseXlsx(fis)
        }
    }

    @JvmStatic
    @JvmOverloads
    @Throws(Exception::class)
    fun parseXlsx(
        zipInput: InputStream,
        maxRows: Int = MAX_PREVIEW_ROWS,
        maxCols: Int = MAX_PREVIEW_COLS,
        maxEntryBytes: Int = MAX_XML_ENTRY_BYTES,
        parserFactory: ParserFactory = defaultParserFactory()
    ): WorkbookData {
        val entries = LinkedHashMap<String, ByteArray>()
        var totalRead = 0
        var sawZipEntry = false

        ZipInputStream(zipInput).use { zis ->
            var entry: ZipEntry? = zis.nextEntry
            while (entry != null) {
                sawZipEntry = true
                if (!entry.isDirectory) {
                    val norm = normalizeZipPath(entry.name)
                    val lower = norm.lowercase(Locale.ROOT)
                    if (isRelevantXlsxEntry(lower)) {
                        val remaining = MAX_TOTAL_UNZIP_BYTES - totalRead
                        if (remaining <= 0) {
                            throw IOException("表格压缩包解压内容超过安全上限")
                        }
                        val limit = min(maxEntryBytes, remaining)
                        val bytes = readEntryStrictlyLimited(zis, limit)
                        entries[lower] = bytes
                        totalRead += bytes.size
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        if (!sawZipEntry || entries.isEmpty()) {
            throw IOException("无效或损坏的 .xlsx 文件")
        }

        val workbookBytes = entries["xl/workbook.xml"]
        val relsBytes = entries["xl/_rels/workbook.xml.rels"]
        val sharedStringsBytes = entries["xl/sharedstrings.xml"]
        val stylesBytes = entries["xl/styles.xml"]

        val sharedStrings = if (sharedStringsBytes != null && sharedStringsBytes.isNotEmpty()) {
            parseSharedStrings(sharedStringsBytes, parserFactory)
        } else {
            emptyList()
        }

        val styles = if (stylesBytes != null && stylesBytes.isNotEmpty()) {
            parseStyles(stylesBytes, parserFactory)
        } else {
            StylesMeta(emptyList())
        }

        val relMap = if (relsBytes != null && relsBytes.isNotEmpty()) {
            parseWorkbookRels(relsBytes, parserFactory)
        } else {
            emptyMap()
        }

        val wbMeta = if (workbookBytes != null && workbookBytes.isNotEmpty()) {
            parseWorkbookMeta(workbookBytes, parserFactory)
        } else {
            WorkbookMeta(false, emptyList())
        }

        val resolvedSheets = ArrayList<Pair<String, ByteArray>>()
        val usedPaths = HashSet<String>()

        for ((idx, ref) in wbMeta.sheetRefs.withIndex()) {
            if (resolvedSheets.size >= MAX_SHEETS) break
            val targetPath = relMap[ref.relId]?.lowercase(Locale.ROOT)
            val sheetBytes = if (targetPath != null) entries[targetPath] else null
            if (targetPath != null && sheetBytes != null) {
                usedPaths.add(targetPath)
                resolvedSheets.add(ref.name.ifBlank { "Sheet${idx + 1}" } to sheetBytes)
            }
        }

        // Fallback: scan xl/worksheets/sheet*.xml if workbook.xml or rels were missing/incomplete
        if (resolvedSheets.isEmpty()) {
            val fallbackEntries = entries.entries
                .filter { it.key.startsWith("xl/worksheets/") && it.key.endsWith(".xml") && !usedPaths.contains(it.key) }
                .sortedWith(compareBy({ extractSheetOrderNumber(it.key) }, { it.key }))
            for ((idx, entry) in fallbackEntries.withIndex()) {
                if (resolvedSheets.size >= MAX_SHEETS) break
                resolvedSheets.add("Sheet${idx + 1}" to entry.value)
            }
        }

        if (resolvedSheets.isEmpty()) {
            throw IOException("未在 .xlsx 文件中找到任何工作表")
        }

        val parsedSheets = ArrayList<SheetData>(resolvedSheets.size)
        for ((name, bytes) in resolvedSheets) {
            parsedSheets.add(
                parseWorksheetXml(
                    sheetName = name,
                    xmlBytes = bytes,
                    sharedStrings = sharedStrings,
                    styles = styles,
                    date1904 = wbMeta.date1904,
                    maxRows = maxRows,
                    maxCols = maxCols,
                    parserFactory = parserFactory
                )
            )
        }

        return WorkbookData(parsedSheets, "xlsx")
    }

    @JvmStatic
    @Throws(Exception::class)
    fun parseCsvFile(file: File, displayName: String? = null): WorkbookData {
        FileInputStream(file).use { fis ->
            val bytes = readStreamUpTo(fis, MAX_CSV_BYTES)
            return parseCsv(bytes, displayName ?: file.name)
        }
    }

    @JvmStatic
    @JvmOverloads
    fun parseCsv(
        rawBytes: ByteArray,
        sheetTitle: String? = null,
        maxRows: Int = MAX_PREVIEW_ROWS,
        maxCols: Int = MAX_PREVIEW_COLS
    ): WorkbookData {
        val text = decodeCsvBytes(rawBytes)
        val rawRows = ArrayList<MutableList<String>>()
        var currentRow = ArrayList<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        val len = text.length

        while (i < len) {
            val ch = text[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < len && text[i + 1] == '"') {
                        field.append('"')
                        i += 2
                        continue
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> {
                        if (field.isEmpty()) {
                            inQuotes = true
                        } else {
                            field.append(ch)
                        }
                    }
                    ',' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                    }
                    '\r' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                        rawRows.add(currentRow)
                        currentRow = ArrayList()
                        if (i + 1 < len && text[i + 1] == '\n') {
                            i++
                        }
                    }
                    '\n' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                        rawRows.add(currentRow)
                        currentRow = ArrayList()
                    }
                    else -> field.append(ch)
                }
            }
            i++
        }

        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(field.toString())
            rawRows.add(currentRow)
        }

        // Trim trailing empty rows and compute real bounds
        var lastNonEmptyRow = -1
        var maxUsedCol = -1
        for (rIdx in rawRows.indices) {
            val row = rawRows[rIdx]
            var rowLastNonEmpty = -1
            for (cIdx in row.indices) {
                if (row[cIdx].isNotEmpty()) {
                    rowLastNonEmpty = cIdx
                }
            }
            if (rowLastNonEmpty >= 0) {
                lastNonEmptyRow = rIdx
                if (rowLastNonEmpty > maxUsedCol) {
                    maxUsedCol = rowLastNonEmpty
                }
            }
        }

        val totalRows = if (lastNonEmptyRow >= 0) lastNonEmptyRow + 1 else 0
        val totalCols = if (maxUsedCol >= 0) maxUsedCol + 1 else 0
        val displayRows = min(totalRows, maxRows)
        val displayCols = min(totalCols, maxCols)

        val normalizedRows = ArrayList<List<String>>(displayRows)
        for (rIdx in 0 until displayRows) {
            val src = rawRows[rIdx]
            val out = ArrayList<String>(displayCols)
            for (cIdx in 0 until displayCols) {
                out.add(if (cIdx < src.size) src[cIdx] else "")
            }
            normalizedRows.add(out)
        }

        val name = sheetTitle?.trim().orEmpty().ifEmpty { "CSV 表格" }
        val sheet = SheetData(
            name = name,
            rows = normalizedRows,
            merges = emptyList(),
            totalRows = totalRows,
            totalCols = totalCols,
            truncatedRows = totalRows > maxRows,
            truncatedCols = totalCols > maxCols
        )
        return WorkbookData(listOf(sheet), "csv")
    }

    @JvmStatic
    fun decodeCsvBytes(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        // UTF-8 BOM
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            return String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8)
        }
        // Strict UTF-8 validation; fallback to GB18030 (superset of GBK/GB2312) for Windows Excel CSVs
        return try {
            val decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            try {
                String(bytes, Charset.forName("GB18030"))
            } catch (_: Exception) {
                String(bytes, StandardCharsets.UTF_8)
            }
        }
    }

    @JvmStatic
    fun columnLettersToIndex(letters: String?): Int {
        if (letters.isNullOrBlank()) return -1
        var result = 0
        for (ch in letters.trim()) {
            val upper = ch.uppercaseChar()
            if (upper !in 'A'..'Z') return -1
            result = result * 26 + (upper - 'A' + 1)
        }
        return result - 1
    }

    @JvmStatic
    fun columnIndexToLetters(colIndex: Int): String {
        if (colIndex < 0) return ""
        var n = colIndex + 1
        val sb = StringBuilder()
        while (n > 0) {
            val rem = (n - 1) % 26
            sb.append(('A'.code + rem).toChar())
            n = (n - 1) / 26
        }
        return sb.reverse().toString()
    }

    @JvmStatic
    fun parseCellRef(ref: String?): Pair<Int, Int>? {
        if (ref.isNullOrBlank()) return null
        val s = ref.trim()
        var idx = 0
        while (idx < s.length && s[idx].isLetter()) {
            idx++
        }
        if (idx == 0 || idx >= s.length) return null
        val col = columnLettersToIndex(s.substring(0, idx))
        val rowNum = s.substring(idx).toIntOrNull() ?: return null
        if (col < 0 || rowNum <= 0) return null
        return (rowNum - 1) to col
    }

    @JvmStatic
    fun formatCellCoord(rowIndex: Int, colIndex: Int): String {
        if (rowIndex < 0 || colIndex < 0) return ""
        return "${columnIndexToLetters(colIndex)}${rowIndex + 1}"
    }

    @JvmStatic
    fun formatNumericValue(raw: String?): String {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty()) return ""
        val d = s.toDoubleOrNull() ?: return s
        if (!d.isFinite()) return s
        if (d == 0.0) return "0"
        return try {
            val bd = BigDecimal(d, MathContext(12, RoundingMode.HALF_UP)).stripTrailingZeros()
            if (bd.compareTo(BigDecimal.ZERO) == 0) "0" else bd.toPlainString()
        } catch (_: Exception) {
            s
        }
    }

    @JvmStatic
    fun formatPercentValue(raw: String?): String {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty()) return ""
        val d = s.toDoubleOrNull() ?: return s
        if (!d.isFinite()) return s
        val pct = d * 100.0
        if (pct == 0.0) return "0%"
        return try {
            val bd = BigDecimal(pct, MathContext(10, RoundingMode.HALF_UP))
                .setScale(4, RoundingMode.HALF_UP)
                .stripTrailingZeros()
            val plain = if (bd.compareTo(BigDecimal.ZERO) == 0) "0" else bd.toPlainString()
            "$plain%"
        } catch (_: Exception) {
            "$s%"
        }
    }

    @JvmStatic
    fun formatExcelSerialDate(serial: Double, date1904: Boolean, kind: StyleFormatKind): String {
        if (!serial.isFinite()) return ""
        val wholeDays = floor(serial).toInt()
        val fracDay = serial - wholeDays
        var totalSeconds = (fracDay * 86400.0).roundToLong().toInt()
        var dayOffset = wholeDays
        if (totalSeconds >= 86400) {
            totalSeconds -= 86400
            dayOffset += 1
        } else if (totalSeconds < 0) {
            totalSeconds = 0
        }

        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60

        if (kind == StyleFormatKind.TIME) {
            return if (seconds > 0) {
                String.format(Locale.ROOT, "%02d:%02d:%02d", hours, minutes, seconds)
            } else {
                String.format(Locale.ROOT, "%02d:%02d", hours, minutes)
            }
        }

        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.ROOT)
        cal.clear()
        if (date1904) {
            cal.set(1904, Calendar.JANUARY, 1, 0, 0, 0)
            cal.add(Calendar.DAY_OF_YEAR, dayOffset)
        } else {
            // Excel 1900 date system includes the non-existent 1900-02-29 (serial 60)
            val adjusted = if (dayOffset < 60) dayOffset + 1 else dayOffset
            cal.set(1899, Calendar.DECEMBER, 30, 0, 0, 0)
            cal.add(Calendar.DAY_OF_YEAR, adjusted)
        }

        val datePart = String.format(
            Locale.ROOT,
            "%04d-%02d-%02d",
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
        if (kind == StyleFormatKind.DATETIME && totalSeconds > 0) {
            return String.format(Locale.ROOT, "%s %02d:%02d", datePart, hours, minutes)
        }
        return datePart
    }

    @JvmStatic
    fun classifyNumberFormat(numFmtId: Int, formatCode: String?): StyleFormatKind {
        when (numFmtId) {
            9, 10 -> return StyleFormatKind.PERCENT
            14, 15, 16, 17, 27, 28, 29, 30, 31, 36, 50, 51, 52, 53, 54, 55, 56, 57, 58 -> return StyleFormatKind.DATE
            18, 19, 20, 21, 32, 33, 34, 35, 45, 46, 47 -> return StyleFormatKind.TIME
            22 -> return StyleFormatKind.DATETIME
        }
        val code = formatCode?.trim().orEmpty()
        if (code.isEmpty() || code.equals("General", ignoreCase = true)) {
            return StyleFormatKind.GENERAL
        }
        // Use first section (positive numbers) and strip quoted literals, escapes, and bracket tags
        val firstSection = code.substringBefore(';')
        val cleaned = stripFormatDecorations(firstSection)
        if (cleaned.contains('%')) {
            return StyleFormatKind.PERCENT
        }
        val lower = cleaned.lowercase(Locale.ROOT)
        val hasDateToken = lower.contains('y') || lower.contains('d') ||
            cleaned.contains('年') || cleaned.contains('日')
        val hasTimeToken = lower.contains('h') || lower.contains('s') ||
            cleaned.contains('时') || cleaned.contains('分')
        return when {
            hasDateToken && hasTimeToken -> StyleFormatKind.DATETIME
            hasDateToken -> StyleFormatKind.DATE
            hasTimeToken -> StyleFormatKind.TIME
            else -> StyleFormatKind.GENERAL
        }
    }

    private fun stripFormatDecorations(section: String): String {
        val sb = StringBuilder(section.length)
        var inQuotes = false
        var inBracket = false
        var i = 0
        while (i < section.length) {
            val c = section[i]
            if (inQuotes) {
                if (c == '"') inQuotes = false
                i++
                continue
            }
            if (c == '\\') {
                i += 2
                continue
            }
            if (c == '"') {
                inQuotes = true
                i++
                continue
            }
            if (c == '[') {
                inBracket = true
                i++
                continue
            }
            if (c == ']') {
                inBracket = false
                i++
                continue
            }
            if (!inBracket) {
                sb.append(c)
            }
            i++
        }
        return sb.toString()
    }

    private fun parseWorkbookMeta(bytes: ByteArray, factory: ParserFactory): WorkbookMeta {
        val p = factory.newParser()
        p.setInput(ByteArrayInputStream(bytes), "UTF-8")
        var date1904 = false
        val refs = ArrayList<SheetRef>()
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                val tag = localName(p.name)
                if (tag == "workbookPr") {
                    val v = attrByLocalName(p, "date1904")
                    date1904 = v == "1" || v.equals("true", ignoreCase = true)
                } else if (tag == "sheet") {
                    val name = attrByLocalName(p, "name")
                    val relId = attrByLocalName(p, "id")
                    val state = attrByLocalName(p, "state")
                    if (!state.equals("veryHidden", ignoreCase = true)) {
                        refs.add(SheetRef(name, relId))
                    }
                }
            }
            ev = p.next()
        }
        return WorkbookMeta(date1904, refs)
    }

    private fun parseWorkbookRels(bytes: ByteArray, factory: ParserFactory): Map<String, String> {
        val out = HashMap<String, String>()
        val p = factory.newParser()
        p.setInput(ByteArrayInputStream(bytes), "UTF-8")
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG && localName(p.name) == "Relationship") {
                val id = attrByLocalName(p, "Id")
                val target = attrByLocalName(p, "Target")
                if (id.isNotEmpty() && target.isNotEmpty()) {
                    out[id] = resolveWorkbookTarget(target)
                }
            }
            ev = p.next()
        }
        return out
    }

    private fun parseSharedStrings(bytes: ByteArray, factory: ParserFactory): List<String> {
        val list = ArrayList<String>()
        val p = factory.newParser()
        p.setInput(ByteArrayInputStream(bytes), "UTF-8")

        var inSi = false
        var inT = false
        var rPhDepth = 0
        val buf = StringBuilder()

        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> {
                    when (localName(p.name)) {
                        "si" -> {
                            inSi = true
                            inT = false
                            rPhDepth = 0
                            buf.setLength(0)
                        }
                        "rPh" -> {
                            if (inSi) rPhDepth++
                        }
                        "t" -> {
                            if (inSi && rPhDepth == 0) inT = true
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inSi && inT && rPhDepth == 0) {
                        val txt = p.text
                        if (txt != null) buf.append(txt)
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (localName(p.name)) {
                        "t" -> inT = false
                        "rPh" -> if (rPhDepth > 0) rPhDepth--
                        "si" -> {
                            if (inSi) {
                                list.add(buf.toString())
                                inSi = false
                                inT = false
                                rPhDepth = 0
                            }
                        }
                    }
                }
            }
            ev = p.next()
        }
        return list
    }

    private fun parseStyles(bytes: ByteArray, factory: ParserFactory): StylesMeta {
        val customFmts = HashMap<Int, String>()
        val xfKinds = ArrayList<StyleFormatKind>()
        val p = factory.newParser()
        p.setInput(ByteArrayInputStream(bytes), "UTF-8")

        var inCellXfs = false
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> {
                    when (localName(p.name)) {
                        "numFmt" -> {
                            val id = attrByLocalName(p, "numFmtId").toIntOrNull()
                            val code = attrByLocalName(p, "formatCode")
                            if (id != null) {
                                customFmts[id] = code
                            }
                        }
                        "cellXfs" -> inCellXfs = true
                        "xf" -> {
                            if (inCellXfs) {
                                val fmtId = attrByLocalName(p, "numFmtId").toIntOrNull() ?: 0
                                xfKinds.add(classifyNumberFormat(fmtId, customFmts[fmtId]))
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (localName(p.name) == "cellXfs") {
                        inCellXfs = false
                    }
                }
            }
            ev = p.next()
        }
        return StylesMeta(xfKinds)
    }

    private fun parseWorksheetXml(
        sheetName: String,
        xmlBytes: ByteArray,
        sharedStrings: List<String>,
        styles: StylesMeta,
        date1904: Boolean,
        maxRows: Int,
        maxCols: Int,
        parserFactory: ParserFactory
    ): SheetData {
        val p = parserFactory.newParser()
        p.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        val rowMap = LinkedHashMap<Int, MutableMap<Int, String>>()
        val rawMerges = ArrayList<MergeRegion>()

        var maxNonEmptyRow = -1
        var maxNonEmptyCol = -1
        var currentRowIdx = -1
        var nextColIdx = 0

        var inCell = false
        var cellRowIdx = -1
        var cellColIdx = -1
        var cellType = ""
        var cellStyleIdx = -1
        var inV = false
        var inIs = false
        var inT = false
        var rPhDepth = 0
        val valueBuf = StringBuilder()

        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> {
                    when (localName(p.name)) {
                        "row" -> {
                            val rAttr = attrByLocalName(p, "r").toIntOrNull()
                            currentRowIdx = if (rAttr != null && rAttr > 0) rAttr - 1 else (currentRowIdx + 1)
                            nextColIdx = 0
                        }
                        "c" -> {
                            inCell = true
                            inV = false
                            inIs = false
                            inT = false
                            rPhDepth = 0
                            valueBuf.setLength(0)

                            val refAttr = attrByLocalName(p, "r")
                            val parsedRef = parseCellRef(refAttr)
                            if (parsedRef != null) {
                                cellRowIdx = parsedRef.first
                                cellColIdx = parsedRef.second
                            } else {
                                cellRowIdx = max(0, currentRowIdx)
                                cellColIdx = nextColIdx
                            }
                            nextColIdx = cellColIdx + 1
                            cellType = attrByLocalName(p, "t")
                            cellStyleIdx = attrByLocalName(p, "s").toIntOrNull() ?: -1
                        }
                        "v" -> if (inCell) inV = true
                        "is" -> if (inCell) inIs = true
                        "rPh" -> if (inCell && inIs) rPhDepth++
                        "t" -> if (inCell && inIs && rPhDepth == 0) inT = true
                        "mergeCell" -> {
                            val ref = attrByLocalName(p, "ref")
                            val merge = parseMergeRef(ref)
                            if (merge != null) {
                                rawMerges.add(merge)
                            }
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inCell && (inV || (inIs && inT && rPhDepth == 0))) {
                        val txt = p.text
                        if (txt != null) valueBuf.append(txt)
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (localName(p.name)) {
                        "v" -> inV = false
                        "t" -> inT = false
                        "rPh" -> if (rPhDepth > 0) rPhDepth--
                        "is" -> inIs = false
                        "c" -> {
                            if (inCell) {
                                val resolved = resolveCellText(
                                    cellType = cellType,
                                    rawValue = valueBuf.toString(),
                                    styleIdx = cellStyleIdx,
                                    sharedStrings = sharedStrings,
                                    styles = styles,
                                    date1904 = date1904
                                )
                                if (resolved.isNotEmpty() && cellRowIdx >= 0 && cellColIdx >= 0) {
                                    if (cellRowIdx > maxNonEmptyRow) maxNonEmptyRow = cellRowIdx
                                    if (cellColIdx > maxNonEmptyCol) maxNonEmptyCol = cellColIdx
                                    if (cellRowIdx < maxRows && cellColIdx < maxCols) {
                                        val rowCells = rowMap.getOrPut(cellRowIdx) { HashMap() }
                                        rowCells[cellColIdx] = resolved
                                    }
                                }
                                inCell = false
                            }
                        }
                    }
                }
            }
            ev = p.next()
        }

        // Include merge bounds only if merged top-left cell itself had content (avoid blank styled areas)
        val totalRows = if (maxNonEmptyRow >= 0) maxNonEmptyRow + 1 else 0
        val totalCols = if (maxNonEmptyCol >= 0) maxNonEmptyCol + 1 else 0
        val displayRows = min(totalRows, maxRows)
        val displayCols = min(totalCols, maxCols)

        val grid = ArrayList<List<String>>(displayRows)
        for (r in 0 until displayRows) {
            val rowCells = rowMap[r]
            val rowList = ArrayList<String>(displayCols)
            for (c in 0 until displayCols) {
                rowList.add(rowCells?.get(c) ?: "")
            }
            grid.add(rowList)
        }

        val visibleMerges = ArrayList<MergeRegion>()
        for (m in rawMerges) {
            if (m.startRow < displayRows && m.startCol < displayCols) {
                val clampedEndRow = min(m.endRow, displayRows - 1)
                val clampedEndCol = min(m.endCol, displayCols - 1)
                if (clampedEndRow >= m.startRow && clampedEndCol >= m.startCol &&
                    (clampedEndRow > m.startRow || clampedEndCol > m.startCol)
                ) {
                    visibleMerges.add(MergeRegion(m.startRow, m.startCol, clampedEndRow, clampedEndCol))
                }
            }
        }

        return SheetData(
            name = sheetName,
            rows = grid,
            merges = visibleMerges,
            totalRows = totalRows,
            totalCols = totalCols,
            truncatedRows = totalRows > maxRows,
            truncatedCols = totalCols > maxCols
        )
    }

    private fun resolveCellText(
        cellType: String,
        rawValue: String,
        styleIdx: Int,
        sharedStrings: List<String>,
        styles: StylesMeta,
        date1904: Boolean
    ): String {
        return when (cellType) {
            "s" -> {
                val idx = rawValue.trim().toIntOrNull() ?: return ""
                if (idx in sharedStrings.indices) sharedStrings[idx] else ""
            }
            "inlineStr", "str", "e" -> rawValue
            "b" -> {
                val v = rawValue.trim()
                if (v == "1" || v.equals("true", ignoreCase = true)) "TRUE" else if (v.isEmpty()) "" else "FALSE"
            }
            else -> {
                val v = rawValue.trim()
                if (v.isEmpty()) return ""
                val kind = styles.kindForStyleIndex(styleIdx)
                when (kind) {
                    StyleFormatKind.DATE, StyleFormatKind.DATETIME, StyleFormatKind.TIME -> {
                        val serial = v.toDoubleOrNull()
                        if (serial != null) formatExcelSerialDate(serial, date1904, kind) else v
                    }
                    StyleFormatKind.PERCENT -> formatPercentValue(v)
                    StyleFormatKind.GENERAL -> formatNumericValue(v)
                }
            }
        }
    }

    private fun parseMergeRef(ref: String?): MergeRegion? {
        if (ref.isNullOrBlank()) return null
        val parts = ref.trim().split(':')
        if (parts.size != 2) return null
        val start = parseCellRef(parts[0]) ?: return null
        val end = parseCellRef(parts[1]) ?: return null
        val r1 = min(start.first, end.first)
        val c1 = min(start.second, end.second)
        val r2 = max(start.first, end.first)
        val c2 = max(start.second, end.second)
        return MergeRegion(r1, c1, r2, c2)
    }

    private fun isRelevantXlsxEntry(lowerPath: String): Boolean {
        return lowerPath == "xl/workbook.xml" ||
            lowerPath == "xl/_rels/workbook.xml.rels" ||
            lowerPath == "xl/sharedstrings.xml" ||
            lowerPath == "xl/styles.xml" ||
            (lowerPath.startsWith("xl/worksheets/") && lowerPath.endsWith(".xml"))
    }

    private fun extractSheetOrderNumber(path: String): Int {
        val name = path.substringAfterLast('/')
        val digits = name.filter { it.isDigit() }
        return digits.toIntOrNull() ?: Int.MAX_VALUE
    }

    private fun normalizeZipPath(raw: String?): String {
        var s = (raw ?: "").replace('\\', '/')
        while (s.startsWith("/")) s = s.substring(1)
        return s
    }

    private fun resolveWorkbookTarget(target: String): String {
        val s = normalizeZipPath(target)
        return when {
            s.startsWith("../") -> normalizeZipPath(s.substring(3))
            s.lowercase(Locale.ROOT).startsWith("xl/") -> s
            else -> "xl/$s"
        }
    }

    @Throws(IOException::class)
    private fun readEntryStrictlyLimited(input: InputStream, maxBytes: Int): ByteArray {
        val bos = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            total += n
            if (total > maxBytes) {
                throw IOException("XML 条目超过安全大小限制 ($maxBytes bytes)")
            }
            bos.write(buf, 0, n)
        }
        return bos.toByteArray()
    }

    @Throws(IOException::class)
    private fun readStreamUpTo(input: InputStream, maxBytes: Int): ByteArray {
        val bos = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            val take = min(n, maxBytes - total)
            if (take > 0) {
                bos.write(buf, 0, take)
                total += take
            }
            if (total >= maxBytes) break
        }
        return bos.toByteArray()
    }

    private fun localName(raw: String?): String {
        if (raw == null) return ""
        val idx = raw.indexOf(':')
        return if (idx >= 0) raw.substring(idx + 1) else raw
    }

    private fun attrByLocalName(p: XmlPullParser, wantedLocal: String): String {
        val count = p.attributeCount
        for (i in 0 until count) {
            if (wantedLocal == localName(p.getAttributeName(i))) {
                return p.getAttributeValue(i)?.trim().orEmpty()
            }
        }
        return ""
    }

    private fun defaultParserFactory(): ParserFactory = ParserFactory {
        val androidParser: XmlPullParser? = try {
            Xml.newPullParser()
        } catch (_: Throwable) {
            null
        }
        androidParser ?: DomBackedXmlPullParser()
    }

    /**
     * Zero-dependency JDK DOM-backed XmlPullParser used ONLY in host JVM unit tests where
     * android.util.Xml.newPullParser() is stubbed to return null.
     * Production Android devices always use native android.util.Xml.newPullParser().
     */
    private class DomBackedXmlPullParser : XmlPullParser {
        private data class Event(
            val type: Int,
            val name: String? = null,
            val text: String? = null,
            val attrs: List<Pair<String, String>> = emptyList()
        )

        private val events = ArrayList<Event>()
        private var pos = 0

        override fun setInput(inputStream: InputStream?, inputEncoding: String?) {
            events.clear()
            pos = 0
            events.add(Event(XmlPullParser.START_DOCUMENT))
            if (inputStream != null) {
                val dbf = DocumentBuilderFactory.newInstance()
                dbf.isNamespaceAware = true
                try {
                    dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                } catch (_: Throwable) {}
                val doc = dbf.newDocumentBuilder().parse(inputStream)
                walk(doc.documentElement)
            }
            events.add(Event(XmlPullParser.END_DOCUMENT))
        }

        private fun walk(node: Node?) {
            if (node == null) return
            when (node.nodeType) {
                Node.ELEMENT_NODE -> {
                    val el = node as Element
                    val attrs = ArrayList<Pair<String, String>>()
                    val map = el.attributes
                    for (i in 0 until map.length) {
                        val a = map.item(i)
                        val name = a.localName ?: a.nodeName
                        attrs.add(name to (a.nodeValue ?: ""))
                    }
                    val tagName = el.localName ?: el.tagName
                    events.add(Event(XmlPullParser.START_TAG, name = tagName, attrs = attrs))
                    var child = el.firstChild
                    while (child != null) {
                        walk(child)
                        child = child.nextSibling
                    }
                    events.add(Event(XmlPullParser.END_TAG, name = tagName))
                }
                Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> {
                    val txt = node.nodeValue
                    if (!txt.isNullOrEmpty()) {
                        events.add(Event(XmlPullParser.TEXT, text = txt))
                    }
                }
            }
        }

        private fun current(): Event = events[min(pos, events.lastIndex)]
        override fun getEventType(): Int = current().type
        override fun next(): Int {
            if (pos < events.lastIndex) pos++
            return current().type
        }
        override fun getName(): String? = current().name
        override fun getText(): String? = current().text
        override fun getAttributeCount(): Int = current().attrs.size
        override fun getAttributeName(index: Int): String = current().attrs[index].first
        override fun getAttributeValue(index: Int): String = current().attrs[index].second
        override fun getAttributeValue(namespace: String?, name: String?): String? =
            current().attrs.firstOrNull { it.first == name }?.second

        // Unused XmlPullParser methods
        override fun setFeature(name: String?, state: Boolean) {}
        override fun getFeature(name: String?): Boolean = false
        override fun setProperty(name: String?, value: Any?) {}
        override fun getProperty(name: String?): Any? = null
        override fun setInput(`in`: Reader?) {}
        override fun getInputEncoding(): String? = "UTF-8"
        override fun defineEntityReplacementText(entityName: String?, replacementText: String?) {}
        override fun getNamespaceCount(depth: Int): Int = 0
        override fun getNamespacePrefix(pos: Int): String? = null
        override fun getNamespaceUri(pos: Int): String? = null
        override fun getNamespace(prefix: String?): String? = null
        override fun getDepth(): Int = 0
        override fun getPositionDescription(): String = ""
        override fun getLineNumber(): Int = -1
        override fun getColumnNumber(): Int = -1
        override fun isWhitespace(): Boolean = false
        override fun getTextCharacters(holderForStartAndLength: IntArray?): CharArray = CharArray(0)
        override fun getNamespace(): String = ""
        override fun getPrefix(): String? = null
        override fun isEmptyElementTag(): Boolean = false
        override fun getAttributeNamespace(index: Int): String = ""
        override fun getAttributePrefix(index: Int): String? = null
        override fun getAttributeType(index: Int): String = "CDATA"
        override fun isAttributeDefault(index: Int): Boolean = false
        override fun nextToken(): Int = next()
        override fun require(type: Int, namespace: String?, name: String?) {}
        override fun nextText(): String = ""
        override fun nextTag(): Int = next()
    }
}
