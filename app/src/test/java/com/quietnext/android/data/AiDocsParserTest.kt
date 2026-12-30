package com.quietnext.android.data

import org.junit.Assert.assertEquals
import org.junit.Test

class AiDocsParserTest {
    @Test
    fun parsesDocsJsonAndHeadingFallback() {
        val json = """
            改写完成：
            ```json
            {"docs":[{"title":"笔记一","content":"# 笔记一\n新内容一"},{"title":"笔记二","content":"新内容二"}]}
            ```
        """.trimIndent()
        val docs = AiDocsParser.docsInReply(json)
        assertEquals(2, docs.size)
        assertEquals("笔记一", docs[0].first)
        assertEquals("# 笔记一\n新内容一", docs[0].second)

        val sections = AiDocsParser.sectionsInReply(
            "说明文字\n## 1. 笔记一\n正文一\n### 子标题\n更多\n## 笔记二\n正文二",
            listOf("笔记一", "笔记二", "无关"),
        )
        assertEquals(2, sections.size)
        assertEquals("笔记一", sections[0].first)
        assertEquals("正文一\n### 子标题\n更多", sections[0].second)
        assertEquals("笔记二", sections[1].first)
        assertEquals("正文二", sections[1].second)
    }
}
