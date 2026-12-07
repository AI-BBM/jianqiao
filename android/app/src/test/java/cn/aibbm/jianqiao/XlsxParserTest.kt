package cn.aibbm.jianqiao

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class XlsxParserTest {

    private fun buildZip(entries: Map<String, ByteArray>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { zos ->
            for ((name, data) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(data)
                zos.closeEntry()
            }
        }
        return bos.toByteArray()
    }

    private fun utf8(s: String): ByteArray = s.toByteArray(StandardCharsets.UTF_8)

    @Test
    fun docFormatDetect_routesXlsxCsvAndLegacyXlsAccurately() {
        assertEquals(DocFormat.KIND_SPREADSHEET, DocFormat.detect("07_黄花园区6#三楼_电气分部分项工程量清单.xlsx", ""))
        assertEquals(
            DocFormat.KIND_SPREADSHEET,
            DocFormat.detect("report", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
        )
        assertEquals(DocFormat.KIND_SPREADSHEET, DocFormat.detect("export.CSV", ""))
        assertEquals(DocFormat.KIND_SPREADSHEET, DocFormat.detect("data", "text/csv; charset=utf-8"))
        assertEquals(DocFormat.KIND_SPREADSHEET, DocFormat.detect("data", "application/csv"))

        // Legacy binary .xls stays unsupported with dedicated helper detection
        assertEquals(DocFormat.KIND_UNSUPPORTED, DocFormat.detect("legacy_budget.xls", ""))
        assertEquals(DocFormat.KIND_UNSUPPORTED, DocFormat.detect("legacy", "application/vnd.ms-excel"))
        assertTrue(DocFormat.isLegacyXls("legacy_budget.xls", ""))
        assertTrue(DocFormat.isLegacyXls("file", "application/vnd.ms-excel"))
        assertFalse(DocFormat.isLegacyXls("modern.xlsx", ""))
    }

    @Test
    fun columnRefAndNumberFormattingHelpers_handleEdgeCases() {
        assertEquals(0, XlsxParser.columnLettersToIndex("A"))
        assertEquals(25, XlsxParser.columnLettersToIndex("Z"))
        assertEquals(26, XlsxParser.columnLettersToIndex("AA"))
        assertEquals(16383, XlsxParser.columnLettersToIndex("XFD"))
        assertEquals("A", XlsxParser.columnIndexToLetters(0))
        assertEquals("AA", XlsxParser.columnIndexToLetters(26))
        assertEquals("XFD", XlsxParser.columnIndexToLetters(16383))
        assertEquals("C15", XlsxParser.formatCellCoord(14, 2))

        // Floating-point noise and trailing .0 cleanup without scientific notation
        assertEquals("100", XlsxParser.formatNumericValue("100.0"))
        assertEquals("12.3", XlsxParser.formatNumericValue("12.300000000000001"))
        assertEquals("0.3", XlsxParser.formatNumericValue("0.30000000000000004"))
        assertEquals("1000000", XlsxParser.formatNumericValue("1000000.0"))
        assertEquals("0", XlsxParser.formatNumericValue("-0.0"))

        // Percent formatting
        assertEquals("15%", XlsxParser.formatPercentValue("0.15"))
        assertEquals("15.5%", XlsxParser.formatPercentValue("0.155"))
        assertEquals("14%", XlsxParser.formatPercentValue("0.14000000000000001"))

        // Excel serial date formatting (1900 and 1904 modes)
        assertEquals("2025-01-01", XlsxParser.formatExcelSerialDate(45658.0, false, XlsxParser.StyleFormatKind.DATE))
        assertEquals(
            "2025-01-01 14:30",
            XlsxParser.formatExcelSerialDate(45658.0 + (14.5 / 24.0), false, XlsxParser.StyleFormatKind.DATETIME)
        )
        assertEquals("1904-01-02", XlsxParser.formatExcelSerialDate(1.0, true, XlsxParser.StyleFormatKind.DATE))
    }

    @Test
    fun parseXlsx_parsesMultiSheetSharedStringsRichTextFormulasDatesMergesAndTrimsTrailingEmpty() {
        val workbookXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
                      xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
              <workbookPr date1904="false"/>
              <sheets>
                <sheet name="电气工程量清单" sheetId="1" r:id="rId1"/>
                <sheet name="汇总表" sheetId="2" r:id="rId2"/>
              </sheets>
            </workbook>
        """.trimIndent()

        val relsXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
              <Relationship Id="rId1" Target="worksheets/sheet1.xml"/>
              <Relationship Id="rId2" Target="/xl/worksheets/sheet2.xml"/>
            </Relationships>
        """.trimIndent()

        // Includes plain <t>, rich text <r><t>, and phonetic <rPh> that MUST be ignored
        val sharedStringsXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" count="4" uniqueCount="4">
              <si><t>黄花园区6#三楼电气清单</t></si>
              <si>
                <r><t>配电箱</t></r>
                <r><t>安装</t></r>
                <rPh sb="0" eb="3"><t>peidianxiang</t></rPh>
              </si>
              <si><t>项目名称</t></si>
              <si><t>备注</t></si>
            </sst>
        """.trimIndent()

        val stylesXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <numFmts count="1">
                <numFmt numFmtId="164" formatCode="yyyy-mm-dd"/>
              </numFmts>
              <cellStyleXfs count="1">
                <xf numFmtId="0"/>
              </cellStyleXfs>
              <cellXfs count="4">
                <xf numFmtId="0"/>
                <xf numFmtId="164"/>
                <xf numFmtId="10"/>
                <xf numFmtId="22"/>
              </cellXfs>
            </styleSheet>
        """.trimIndent()

        val sheet1Xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <sheetData>
                <row r="1">
                  <c r="A1" t="s"><v>0</v></c>
                </row>
                <row r="2">
                  <c r="A2" t="s"><v>2</v></c>
                  <c r="B2" t="inlineStr"><is><t>数量</t></is></c>
                  <c r="C2" t="inlineStr"><is><r><t>日期</t></r></is></c>
                  <c r="D2" t="inlineStr"><is><t>税率</t></is></c>
                  <c r="E2" t="inlineStr"><is><t>状态</t></is></c>
                  <c r="F2" t="s"><v>3</v></c>
                </row>
                <row r="3">
                  <c r="A3" t="s"><v>1</v></c>
                  <c r="B3"><f>10+2.3</f><v>12.300000000000001</v></c>
                  <c r="C3" s="1"><v>45658</v></c>
                  <c r="D3" s="2"><v>0.13</v></c>
                  <c r="E3" t="b"><v>1</v></c>
                  <c r="F3" t="str"><f>"合格"</f><v>合格</v></c>
                </row>
                <row r="4">
                  <c r="A4"><v></v></c>
                  <c r="G4"><v></v></c>
                </row>
                <row r="5"/>
              </sheetData>
              <mergeCells count="1">
                <mergeCell ref="A1:F1"/>
              </mergeCells>
            </worksheet>
        """.trimIndent()

        val sheet2Xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <sheetData>
                <row r="1">
                  <c r="A1" t="inlineStr"><is><t>总造价</t></is></c>
                  <c r="C1"><v>100.0</v></c>
                </row>
              </sheetData>
            </worksheet>
        """.trimIndent()

        val zipBytes = buildZip(
            mapOf(
                "xl/workbook.xml" to utf8(workbookXml),
                "xl/_rels/workbook.xml.rels" to utf8(relsXml),
                "xl/sharedStrings.xml" to utf8(sharedStringsXml),
                "xl/styles.xml" to utf8(stylesXml),
                "xl/worksheets/sheet1.xml" to utf8(sheet1Xml),
                "xl/worksheets/sheet2.xml" to utf8(sheet2Xml)
            )
        )

        val wb = XlsxParser.parseXlsx(ByteArrayInputStream(zipBytes))
        assertEquals("xlsx", wb.sourceType)
        assertEquals(2, wb.sheets.size)

        val s1 = wb.sheets[0]
        assertEquals("电气工程量清单", s1.name)
        // Trailing empty rows (4, 5) and empty col G trimmed cleanly
        assertEquals(3, s1.rowCount)
        assertEquals(6, s1.colCount)
        assertFalse(s1.truncated)
        assertEquals("黄花园区6#三楼电气清单", s1.rows[0][0])
        assertEquals(1, s1.merges.size)
        assertEquals(XlsxParser.MergeRegion(0, 0, 0, 5), s1.merges[0])

        // Rich text concatenated & phonetic <rPh> ignored
        assertEquals("配电箱安装", s1.rows[2][0])
        // Formula cached numeric value with IEEE 754 noise cleaned
        assertEquals("12.3", s1.rows[2][1])
        // Custom date format
        assertEquals("2025-01-01", s1.rows[2][2])
        // Built-in percent format
        assertEquals("13%", s1.rows[2][3])
        // Boolean cell
        assertEquals("TRUE", s1.rows[2][4])
        // Formula cached string value
        assertEquals("合格", s1.rows[2][5])

        // Sheet 2 with sparse skipped column B
        val s2 = wb.sheets[1]
        assertEquals("汇总表", s2.name)
        assertEquals(1, s2.rowCount)
        assertEquals(3, s2.colCount)
        assertEquals(listOf("总造价", "", "100"), s2.rows[0])
    }

    @Test
    fun parseXlsx_truncatesLargeSheetAndRejectsCorruptOrOversizedZip() {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
        for (r in 1..15) {
            sb.append("""<row r="$r"><c r="A$r"><v>$r</v></c><c r="B$r" t="inlineStr"><is><t>行$r</t></is></c></row>""")
        }
        sb.append("</sheetData></worksheet>")

        val zipBytes = buildZip(
            mapOf("xl/worksheets/sheet1.xml" to utf8(sb.toString()))
        )

        val wb = XlsxParser.parseXlsx(ByteArrayInputStream(zipBytes), maxRows = 10, maxCols = 64)
        assertEquals(1, wb.sheets.size)
        val sheet = wb.sheets[0]
        assertEquals(10, sheet.rowCount)
        assertEquals(15, sheet.totalRows)
        assertTrue(sheet.truncatedRows)
        assertTrue(sheet.truncated)

        // Corrupt ZIP throws IOException cleanly
        try {
            XlsxParser.parseXlsx(ByteArrayInputStream("not-a-zip-archive".toByteArray()))
            fail("Expected IOException for corrupt ZIP")
        } catch (_: IOException) {
            // expected
        }

        // Zip bomb guard: reject XML entry exceeding maxEntryBytes
        val bombZip = buildZip(
            mapOf("xl/worksheets/sheet1.xml" to ByteArray(2048) { 'A'.code.toByte() })
        )
        try {
            XlsxParser.parseXlsx(
                ByteArrayInputStream(bombZip),
                maxRows = 500,
                maxCols = 64,
                maxEntryBytes = 512
            )
            fail("Expected IOException for oversized XML entry")
        } catch (_: IOException) {
            // expected
        }
    }

    @Test
    fun parseCsv_handlesRfc4180QuotesNewlinesUtf8BomAndGbkChinese() {
        val utf8Csv = "\uFEFF序号,名称,说明\r\n1,\"配电箱,主回路\",\"第一行\n含\"\"双引号\"\"内容\"\r\n2,电缆,普通文本\r\n\r\n"
        val wbUtf8 = XlsxParser.parseCsv(utf8Csv.toByteArray(StandardCharsets.UTF_8), "清单.csv")
        assertEquals("csv", wbUtf8.sourceType)
        assertEquals(1, wbUtf8.sheets.size)
        val s1 = wbUtf8.sheets[0]
        assertEquals(3, s1.rowCount)
        assertEquals(3, s1.colCount)
        assertEquals(listOf("序号", "名称", "说明"), s1.rows[0])
        assertEquals("配电箱,主回路", s1.rows[1][1])
        assertEquals("第一行\n含\"双引号\"内容", s1.rows[1][2])
        assertEquals(listOf("2", "电缆", "普通文本"), s1.rows[2])

        // GBK Chinese CSV (default encoding from Windows Excel)
        val gbkBytes = "项目编码,工程名称,金额\r\n030401,照明配电箱,12500.5\r\n".toByteArray(Charset.forName("GB18030"))
        val wbGbk = XlsxParser.parseCsv(gbkBytes, "预算.csv")
        assertEquals(listOf("项目编码", "工程名称", "金额"), wbGbk.sheets[0].rows[0])
        assertEquals(listOf("030401", "照明配电箱", "12500.5"), wbGbk.sheets[0].rows[1])
    }
}
