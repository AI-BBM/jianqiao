package cn.aibbm.jianqiao

import org.commonmark.ext.gfm.strikethrough.Strikethrough
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TableBlock
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.node.AbstractVisitor
import org.commonmark.node.BulletList
import org.commonmark.node.Code
import org.commonmark.node.Emphasis
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.Heading
import org.commonmark.node.Link
import org.commonmark.node.Node
import org.commonmark.node.StrongEmphasis
import org.commonmark.node.Text
import org.commonmark.parser.Parser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownPreviewFormatterTest {

    private val parser: Parser = Parser.builder()
        .extensions(listOf(TablesExtension.create(), StrikethroughExtension.create()))
        .build()

    @Test
    fun formatPreviewStripsMarkdownMarkersCleanly() {
        assertEquals("三、三期路线图总览（全部闭环）", MarkdownPreviewFormatter.formatPreview("### 三、三期路线图总览（全部闭环）"))
        assertEquals(
            "中文同义词与弹窗速查：cad_list_commands 支持 12 组扩展",
            MarkdownPreviewFormatter.formatPreview("- **中文同义词与弹窗速查**：`cad_list_commands` 支持 12 组扩展")
        )
        assertEquals(
            "P0 可靠性加固（#86） → PR #88 已合入关闭",
            MarkdownPreviewFormatter.formatPreview("- **P0 可靠性加固（#86） ** → PR #88 已合入关闭")
        )
        assertEquals(
            "查看 舰桥文档 与 历史记录",
            MarkdownPreviewFormatter.formatPreview("查看 [舰桥文档](https://chat.aibbm.cn/docs) 与 ~~历史记录~~")
        )
        assertEquals(
            "引用内容 回复正文",
            MarkdownPreviewFormatter.formatPreview("> 引用内容\n\n回复正文")
        )
        assertEquals(
            "嵌套引用 与 重点",
            MarkdownPreviewFormatter.formatPreview("> > 嵌套引用 与 ***重点***")
        )
        assertEquals("snake_case_name 保留下划线", MarkdownPreviewFormatter.formatPreview("snake_case_name 保留下划线"))
        assertEquals("第一段 第二段", MarkdownPreviewFormatter.formatPreview("第一段\n---\n第二段"))
        assertEquals("", MarkdownPreviewFormatter.formatPreview("   "))
        assertEquals("", MarkdownPreviewFormatter.formatPreview(null))
    }

    @Test
    fun formatPreviewCleansInlineHeadingsAndTruncatedOrphanAsterisks() {
        // Server-flattened single-line preview with inline heading markers after punctuation/whitespace
        assertEquals(
            "向小旭汇报本次三项执行结果： 1. 特性验收通过",
            MarkdownPreviewFormatter.formatPreview("向小旭汇报本次三项执行结果： ### 1. 特性验收通过")
        )
        assertEquals(
            "结论： 概览 与 细节",
            MarkdownPreviewFormatter.formatPreview("结论：## 概览 与 ### 细节")
        )
        // Must preserve non-heading hash tokens like issue numbers and C#
        assertEquals(
            "修复 #41 与 C# 兼容性",
            MarkdownPreviewFormatter.formatPreview("修复 #41 与 C# 兼容性")
        )
        // Server-truncated previews with unclosed ** or trailing orphan *
        assertEquals(
            "本次已完成内容： Gradle + Kotlin",
            MarkdownPreviewFormatter.formatPreview("本次已完成内容： **Gradle + Kotlin*")
        )
        assertEquals(
            "本次已完成内容： Gradle + Kotlin...",
            MarkdownPreviewFormatter.formatPreview("本次已完成内容： **Gradle + Kotlin*...")
        )
        assertEquals(
            "舰桥最新消息截断",
            MarkdownPreviewFormatter.formatPreview("舰桥最新消息截断*")
        )
        assertEquals(
            "舰桥最新消息截断…",
            MarkdownPreviewFormatter.formatPreview("舰桥最新消息截断*…")
        )
        // Must preserve legitimate arithmetic *
        assertEquals(
            "结果是 2 * 3 = 6",
            MarkdownPreviewFormatter.formatPreview("结果是 2 * 3 = 6")
        )
    }

    @Test
    fun needsFullBubbleWidthDetectsTablesFencesAndRulesOnly() {
        assertFalse(MarkdownPreviewFormatter.needsFullBubbleWidth("收到，马上处理"))
        assertFalse(MarkdownPreviewFormatter.needsFullBubbleWidth("### 标题\n- **加粗** 和 `code`"))
        assertTrue(MarkdownPreviewFormatter.needsFullBubbleWidth("| A | B |\n| --- | --- |\n| 1 | 2 |"))
        assertTrue(MarkdownPreviewFormatter.needsFullBubbleWidth("示例：\n```kotlin\nval x = 1\n```"))
        assertTrue(MarkdownPreviewFormatter.needsFullBubbleWidth("上文\n---\n下文"))
        assertTrue(
            MarkdownPreviewFormatter.needsFullBubbleWidth(
                "请选择：\n```choice\n{\"title\":\"部署方式\",\"options\":[\"A\",\"B\"]}\n```"
            )
        )
        assertFalse(MarkdownPreviewFormatter.needsFullBubbleWidth(null))
    }

    @Test
    fun formatPreviewSanitizesChoiceBlocksWithoutLeakingJson() {
        val raw = "老板请确认：\n\n```choice\n{\"title\":\"选择发布策略\",\"mode\":\"single\",\"options\":[\"灰度\",\"全量\"]}\n```"
        val preview = MarkdownPreviewFormatter.formatPreview(raw)
        assertEquals("老板请确认： [选择题] 选择发布策略", preview)
        assertFalse(preview.contains("{"))
        assertFalse(preview.contains("options"))

        val untitled = "```jianqiao-choice\n{\"options\":[\"选项1\",\"选项2\"]}\n```"
        assertEquals("[选择题]", MarkdownPreviewFormatter.formatPreview(untitled))
    }

    @Test
    fun commonMarkParsesRealFeedbackMessageWithCjkBoldAndInlineCode() {
        val sample = """
            ### 三、三期路线图总览（全部闭环）
            - **中文同义词与弹窗速查**：`cad_list_commands` 支持 12 组扩展
            - **P0 可靠性加固（#86） ** → PR #88 已合入关闭
            - **P1 视觉审图（#87）**已合入
            - 点击**（重要）**提示且保留 `**raw**` 行内代码
            - 保留 `snake_case_var` 与普通 snake_case_text 和 ~~旧方案~~
            - 链接：[舰桥主页](https://chat.aibbm.cn)
        """.trimIndent()

        val normalized = MarkdownPreviewFormatter.normalizeForCommonMark(sample)
        val doc = parser.parse(normalized)

        val headings = mutableListOf<Int>()
        val strongs = mutableListOf<String>()
        val codes = mutableListOf<String>()
        val links = mutableListOf<String>()
        var hasBulletList = false
        var hasStrikethrough = false
        var hasEmphasis = false
        val plainTexts = mutableListOf<String>()

        doc.accept(object : AbstractVisitor() {
            override fun visit(heading: Heading) {
                headings.add(heading.level)
                visitChildren(heading)
            }

            override fun visit(strongEmphasis: StrongEmphasis) {
                strongs.add(collectText(strongEmphasis))
                visitChildren(strongEmphasis)
            }

            override fun visit(code: Code) {
                codes.add(code.literal)
            }

            override fun visit(link: Link) {
                links.add(link.destination)
                visitChildren(link)
            }

            override fun visit(bulletList: BulletList) {
                hasBulletList = true
                visitChildren(bulletList)
            }

            override fun visit(emphasis: Emphasis) {
                hasEmphasis = true
                visitChildren(emphasis)
            }

            override fun visit(text: Text) {
                plainTexts.add(text.literal)
            }

            override fun visit(customNode: org.commonmark.node.CustomNode) {
                if (customNode is Strikethrough) {
                    hasStrikethrough = true
                }
                visitChildren(customNode)
            }
        })

        assertTrue("expected H3 heading", headings.contains(3))
        assertTrue("expected bullet list", hasBulletList)
        assertTrue("expected CJK bold with colon", strongs.any { it.contains("中文同义词与弹窗速查") })
        assertTrue("expected CJK bold with trailing space before **", strongs.any { it.contains("P0 可靠性加固（#86）") })
        assertTrue("expected CJK bold touching CJK text", strongs.any { it.contains("P1 视觉审图（#87）") })
        assertTrue("expected CJK bold wrapped in punctuation", strongs.any { it.contains("（重要）") })
        assertTrue("expected inline code cad_list_commands", codes.contains("cad_list_commands"))
        assertTrue("expected inline code **raw** preserved", codes.contains("**raw**"))
        assertTrue("expected link", links.contains("https://chat.aibbm.cn"))
        assertTrue("expected strikethrough", hasStrikethrough)
        assertFalse("snake_case must not become italic", hasEmphasis)
        assertFalse("no stray ** markers left in text nodes: $plainTexts", plainTexts.any { it.contains("**") })
    }

    @Test
    fun commonMarkParsesTablesAndProtectsFencedCodeBlocks() {
        val sample = """
            | 模块 | 状态 |
            | --- | --- |
            | Markwon | 已接入 |

            ```kotlin
            val raw = "**keep literal ** inside code"
            ```
        """.trimIndent()

        val normalized = MarkdownPreviewFormatter.normalizeForCommonMark(sample)
        val doc = parser.parse(normalized)

        var hasTable = false
        var codeBlockLiteral = ""
        doc.accept(object : AbstractVisitor() {
            override fun visit(customBlock: org.commonmark.node.CustomBlock) {
                if (customBlock is TableBlock) {
                    hasTable = true
                }
                visitChildren(customBlock)
            }

            override fun visit(fencedCodeBlock: FencedCodeBlock) {
                codeBlockLiteral = fencedCodeBlock.literal
            }
        })

        assertTrue("expected GFM table", hasTable)
        assertTrue("code block literal must remain intact", codeBlockLiteral.contains("**keep literal ** inside code"))
    }

    private fun collectText(node: Node): String {
        val sb = StringBuilder()
        node.accept(object : AbstractVisitor() {
            override fun visit(text: Text) {
                sb.append(text.literal)
            }
        })
        return sb.toString()
    }
}
