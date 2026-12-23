package com.quietnext.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {
    @Test
    fun parsesCommonBlocks() {
        val source = """
            # 标题
            
            一段 **加粗** 与 *斜体*，还有 `code` 和 ==高亮==。
            
            - [ ] 待办
            - [x] 完成
            
            > 引用
            
            ```kotlin
            val a = 1
            ```
            
            | A | B |
            | --- | --- |
            | 1 | 2 |
            
            ---
        """.trimIndent()
        val blocks = MarkdownParser.parseBlocks(source)
        assertTrue(blocks.any { it is MdBlock.Heading && it.level == 1 && it.text == "标题" })
        val todo = blocks.filterIsInstance<MdBlock.ListItem>()
        assertEquals(2, todo.size)
        assertEquals(false, todo[0].checked)
        assertEquals(true, todo[1].checked)
        assertTrue(blocks.any { it is MdBlock.Code && it.language == "kotlin" && it.code.contains("val a = 1") })
        assertTrue(blocks.any { it is MdBlock.Table && it.headers == listOf("A", "B") && it.rows == listOf(listOf("1", "2")) })
        assertTrue(blocks.any { it == MdBlock.Divider })
        assertTrue(blocks.any { it is MdBlock.Quote && it.lines == listOf("引用") })
    }

    @Test
    fun parsesInlineStyles() {
        val tokens = MarkdownParser.parseInline("a **b** *c* ~~d~~ ==e== [f](https://x.y) [[Doc]] \$x^2\$")
        assertTrue(tokens.any { it is InlineToken.Bold })
        assertTrue(tokens.any { it is InlineToken.Italic })
        assertTrue(tokens.any { it is InlineToken.Strike })
        assertTrue(tokens.any { it is InlineToken.Highlight })
        assertTrue(tokens.any { it is InlineToken.Link && it.url == "https://x.y" })
        assertTrue(tokens.any { it is InlineToken.WikiLink && it.title == "Doc" })
        assertTrue(tokens.any { it is InlineToken.MathSpan && it.formula == "x^2" })
    }

    @Test
    fun calloutAndImageAndHtml() {
        val source = "> [!NOTE] 提示\n> 内容\n\n![图](asset://a.png)"
        val blocks = MarkdownParser.parseBlocks(source)
        assertTrue(blocks.any { it is MdBlock.Callout && it.kind == "NOTE" && it.title == "提示" })
        assertTrue(blocks.any { it is MdBlock.Image && it.alt == "图" })
        val html = MarkdownParser.exportHtml("**加粗** <script>", "标题")
        assertTrue(html.contains("<strong>加粗</strong>"))
        assertTrue(html.contains("&lt;script&gt;"))
    }

    @Test
    fun dailyPickerIsStableAndRotates() {
        val docs = listOf(
            DocumentEntity(id = "1", title = "A", content = "短句。这是一段更长的内容用来做每日一篇的选择示例。", createdAt = 1, updatedAt = 1),
            DocumentEntity(id = "2", title = "B", content = "另一篇内容，也有不少文字。", createdAt = 1, updatedAt = 1),
        )
        val first = DailyPicker.pickArticle(20000, 0, docs)
        val second = DailyPicker.pickArticle(20000, 0, docs)
        assertEquals(first, second)
        val values = (0..5).map { DailyPicker.pickSentence(20000, it, listOf("一", "二", "三"), emptyList()) }
        assertEquals(setOf("一", "二", "三"), values.toSet())
    }
}
