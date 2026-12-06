package cn.aibbm.jianqiao

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownTableParserTest {

    @Test
    fun plainMessageWithoutTable_returnsSingleTextBlockAndFastCheckFalse() {
        val plain = "你好 @小旭，今天进度正常，无表格内容。"
        assertFalse(MarkdownTableParser.hasMarkdownTable(plain))
        val blocks = MarkdownTableParser.parse(plain)
        assertEquals(1, blocks.size)
        assertTrue(blocks[0] is MarkdownTableParser.TextBlock)
        assertEquals(plain, (blocks[0] as MarkdownTableParser.TextBlock).markdown)
    }

    @Test
    fun parsesMixedTextAndWideGfmTableWithAlignmentsEscapesAndPadding() {
        val md = """
            以下是 8 列定量对比结果：

            | 标的 | 周期 | 胜率 | 盈亏比 | 最大回撤 | 夏普 | 状态 | 备注 |
            | :--- | :---: | ---: | ---: | ---: | ---: | :---: | :--- |
            | **沪深300** | 日线 | 64.2% | 2.1 | -8.3% | 1.85 | `运行中` | A\|B 策略 |
            | 中证500 | 小时 | 58.0% | 1.9 | -11.2% | 1.42 |

            请查看上述数据。
        """.trimIndent()

        assertTrue(MarkdownTableParser.hasMarkdownTable(md))
        val blocks = MarkdownTableParser.parse(md)
        assertEquals(3, blocks.size)

        val before = blocks[0] as MarkdownTableParser.TextBlock
        assertEquals("以下是 8 列定量对比结果：", before.markdown)

        val table = blocks[1] as MarkdownTableParser.TableBlock
        assertEquals(8, table.columnCount)
        assertEquals(2, table.rowCount)
        assertEquals("标的", table.headers[0])
        assertEquals("备注", table.headers[7])
        assertEquals(MarkdownTableParser.ColumnAlign.LEFT, table.alignments[0])
        assertEquals(MarkdownTableParser.ColumnAlign.CENTER, table.alignments[1])
        assertEquals(MarkdownTableParser.ColumnAlign.RIGHT, table.alignments[2])
        // Escaped pipe unescaped cleanly
        assertEquals("A|B 策略", table.rows[0][7])
        // Short row padded to 8 columns
        assertEquals(8, table.rows[1].size)
        assertEquals("", table.rows[1][6])
        assertEquals("", table.rows[1][7])

        val after = blocks[2] as MarkdownTableParser.TextBlock
        assertEquals("请查看上述数据。", after.markdown)

        // Column widths give comfortable width (never squashed to 1-char vertical strip)
        val inlineWidths = MarkdownTableParser.computeColumnWidthsDp(table, false)
        assertEquals(8, inlineWidths.size)
        assertTrue(inlineWidths.all { it >= 72 })
        assertTrue(inlineWidths.sum() > 560)
    }

    @Test
    fun strictlyIgnoresPipesInsideFencedCodeBlocks() {
        val md = """
            示例命令：
            ```markdown
            | 列1 | 列2 |
            | --- | --- |
            | A | B |
            ```
            结束。
        """.trimIndent()

        assertFalse(MarkdownTableParser.hasMarkdownTable(md))
        val blocks = MarkdownTableParser.parse(md)
        assertEquals(1, blocks.size)
        assertTrue(blocks[0] is MarkdownTableParser.TextBlock)
    }

    @Test
    fun supportsTablesWithoutOuterPipesAndMultipleTablesInOneMessage() {
        val md = """
            名称 | 数值
            --- | ---:
            Alpha | 100

            阶段 | 结论
            :---: | :---
            一阶段 | 通过
        """.trimIndent()

        val blocks = MarkdownTableParser.parse(md)
        assertEquals(2, blocks.size)
        val t1 = blocks[0] as MarkdownTableParser.TableBlock
        val t2 = blocks[1] as MarkdownTableParser.TableBlock
        assertEquals(listOf("名称", "数值"), t1.headers)
        assertEquals(listOf("Alpha", "100"), t1.rows[0])
        assertEquals(MarkdownTableParser.ColumnAlign.RIGHT, t1.alignments[1])
        assertEquals(listOf("阶段", "结论"), t2.headers)
        assertEquals(MarkdownTableParser.ColumnAlign.CENTER, t2.alignments[0])
    }

    @Test
    fun resolveFullscreenConfig_tableModeEnablesLandscapeImmersiveAndFloatingBackWithoutHeaderOrCopy() {
        val md = "| A | B |\n| --- | --- |\n| 1 | 2 |"
        val cfg = MarkdownTableParser.resolveFullscreenConfig(md)
        assertTrue(cfg.isTableFullscreen)
        assertTrue(cfg.forceSensorLandscape)
        assertFalse(cfg.lockPortrait)
        assertTrue(cfg.immersiveSystemBars)
        assertFalse(cfg.showTopHeader)
        assertFalse(cfg.showCopyButton)
        assertTrue(cfg.showFloatingBackButton)
        assertEquals("← 返回", cfg.floatingBackLabel)
        assertEquals("返回", cfg.floatingBackContentDesc)
        assertTrue(cfg.contentTopClearanceDp >= 48)
        assertTrue(cfg.contentSidePaddingDp >= 8)
    }

    @Test
    fun resolveFullscreenConfig_regularDocumentModePreservesHeaderAndPortraitLock() {
        for (input in listOf<String?>(null, "", "   \n\t  ")) {
            val cfg = MarkdownTableParser.resolveFullscreenConfig(input)
            assertFalse(cfg.isTableFullscreen)
            assertFalse(cfg.forceSensorLandscape)
            assertTrue(cfg.lockPortrait)
            assertFalse(cfg.immersiveSystemBars)
            assertTrue(cfg.showTopHeader)
            assertFalse(cfg.showCopyButton)
            assertFalse(cfg.showFloatingBackButton)
        }
    }
}
