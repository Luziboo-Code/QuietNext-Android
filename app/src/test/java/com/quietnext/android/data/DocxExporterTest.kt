package com.quietnext.android.data

import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

class DocxExporterTest {
    @Test
    fun exportsValidDocxWithBlocksTableAndHyperlink() {
        val doc = DocumentEntity(
            id = "d1",
            title = "导出标题",
            content = """
                # 第一章
                第一段包含 **加粗**、*斜体*、`代码` 和 [链接](https://example.com)。
                - 列表项
                > 引用内容
                | 日期 | 姓名 |
                |---|---|
                | 1/2 | 陈美蓉 |
                ```kotlin
                fun main() {}
                ```
                ![示意图](asset://x.png)
            """.trimIndent(),
        )
        val bytes = DocxExporter.export(doc)
        val files = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                files[entry.name] = zip.readBytes()
            }
        }
        assertTrue(files.containsKey("[Content_Types].xml"))
        assertTrue(files.containsKey("word/document.xml"))
        val xml = files.getValue("word/document.xml").toString(Charsets.UTF_8)
        val builder = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        val parsed = builder.parse(ByteArrayInputStream(files.getValue("word/document.xml")))
        assertTrue(parsed.documentElement.tagName.endsWith("document"))
        assertTrue(xml.contains("第一章"))
        assertTrue(xml.contains("bold") || xml.contains("<w:b/>"))
        assertTrue(xml.contains("列表项"))
        assertTrue(xml.contains("<w:tbl>"))
        assertTrue(xml.contains("陈美蓉"))
        assertTrue(xml.contains("fun main() {}"))
        assertTrue(xml.contains("图片"))
        assertTrue(xml.contains("w:hyperlink"))
        val rels = files.getValue("word/_rels/document.xml.rels").toString(Charsets.UTF_8)
        assertTrue(rels.contains("https://example.com"))
    }
}
