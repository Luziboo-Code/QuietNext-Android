package com.quietnext.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WindowsFormatTest {
    @Test
    fun docxXmlConvertsCommonBlocksAndLinks() {
        val xml = """
            <title icon="📝">示例 <b>文档</b></title>
            <p>普通 <b>加粗</b> <em>斜体</em> <u>下划线</u> <del>删除</del> <code>code</code><br/>第二行 <a href="https://a.com">链接</a></p>
            <h1>一级标题</h1>
            <ul><li>一<ul><li>一.一</li></ul></li><li>二</li></ul>
            <ol><li seq="3">三</li><li>四</li></ol>
            <checkbox done="true">完成</checkbox>
            <blockquote><p>引用</p></blockquote>
            <pre lang="rust"><code>fn main() { println!("&lt;hi&gt;"); }</code></pre>
            <hr/>
            <callout emoji="💡"><p>提示</p></callout>
            <table><thead><tr><th><p>A</p></th><th><p>B</p></th></tr></thead><tbody><tr><td><p>1</p></td><td><p>2</p></td></tr></tbody></table>
            <img src="../.assets/guides/home.jpg" caption="图"/>
        """.trimIndent()
        val parsed = WindowsFormat.docxToMarkdown(xml, "Guides/Example.xml") { localNameFor(it) }
        assertEquals("示例 文档", parsed.title)
        assertEquals("📝", parsed.icon)
        assertTrue(parsed.content.contains("**加粗**"))
        assertTrue(parsed.content.contains("*斜体*"))
        assertTrue(parsed.content.contains("<u>下划线</u>"))
        assertTrue(parsed.content.contains("~~删除~~"))
        assertTrue(parsed.content.contains("`code`"))
        assertTrue(parsed.content.contains("# 一级标题"))
        assertTrue(parsed.content.contains("- 一"))
        assertTrue(parsed.content.contains("  - 一.一"))
        assertTrue(parsed.content.contains("3. 三"))
        assertTrue(parsed.content.contains("- [x] 完成"))
        assertTrue(parsed.content.contains("> 引用"))
        assertTrue(parsed.content.contains("```rust"))
        assertTrue(parsed.content.contains("---"))
        assertTrue(parsed.content.contains("| A | B |"))
        assertTrue(parsed.content.contains("asset://n_"))
    }

    @Test
    fun markdownRoundTripsThroughDocxXml() {
        val markdown = """
            # 标题

            正文 **加粗** 和 *斜体*，`code`，[链接](https://example.com)。

            - 第一项
              - 子项
            - 第二项

            - [x] 已完成

            > 引用

            ```kotlin
            println("hi")
            ```

            | 列1 | 列2 |
            | --- | --- |
            | a | b |

            ![图](asset://local_asset.png)
        """.trimIndent()
        val xml = WindowsFormat.markdownToDocx("测试文档", markdown, "📄", "Notes/Test.xml") { ".assets/${it.removePrefix("local_")}" }
        assertTrue(xml.contains("<title icon=\"📄\">测试文档</title>"))
        assertTrue(xml.contains("<h1>标题</h1>"))
        assertTrue(xml.contains("<b>加粗</b>"))
        assertTrue(xml.contains("<em>斜体</em>"))
        assertTrue(xml.contains("<pre lang=\"kotlin\"><code>println(&quot;hi&quot;)</code></pre>"))
        assertTrue(xml.contains("<table>"))
        assertTrue(xml.contains("src=\"../.assets/asset.png\""))
        val back = WindowsFormat.docxToMarkdown(xml, "Notes/Test.xml") { localNameFor(it) }
        assertEquals("测试文档", back.title)
        assertEquals("📄", back.icon)
        assertTrue(back.content.contains("# 标题"))
        assertTrue(back.content.contains("**加粗**"))
        assertTrue(back.content.contains("- [x] 已完成"))
        assertTrue(back.content.contains("asset://n_"))
    }

    @Test
    fun markdownAssetLinksRewriteInBothDirections() {
        val cloud = "见 ![封面](../.assets/guides/home.jpg) 与 [附件](../.assets/guides/meeting-notes.md)"
        val android = WindowsFormat.rewriteMarkdownAssetLinks(
            cloud,
            "Writing and formatting/Guide.md",
            toAndroid = true,
            assetLocalName = { localNameFor(it) },
            assetCloudPath = { ".assets/guides/${it.removePrefix("n_")}" },
        )
        val home = localNameFor(".assets/guides/home.jpg")
        assertTrue(android.contains("asset://$home"))
        val back = WindowsFormat.rewriteMarkdownAssetLinks(
            android,
            "Writing and formatting/Guide.md",
            toAndroid = false,
            assetLocalName = { localNameFor(it) },
            assetCloudPath = { ".assets/guides/home.jpg" },
        )
        assertTrue(back.contains("../.assets/guides/home.jpg"))
    }

    @Test
    fun fileNameSanitizationMatchesDesktopRules() {
        assertEquals("a／b＼c：d", WindowsFormat.safeFileName("a/b\\c:d"))
        assertEquals("隐藏", WindowsFormat.safeFileName("  ..隐藏. "))
        assertEquals("CON_", WindowsFormat.safeFileName("CON"))
        val taken = setOf("sub/文档.md", "sub/文档 2.md")
        assertEquals("sub/文档 3.md", WindowsFormat.freePath("sub", "文档", "md", taken))
        assertEquals("../.assets/p.png", WindowsFormat.relativeCloudPath("a/b.md", ".assets/p.png"))
    }

    @Test
    fun documentPathClassification() {
        assertTrue(WindowsFormat.isDocumentPath("Writing/Guide.xml"))
        assertTrue(WindowsFormat.isDocumentPath("Plan.md"))
        assertTrue(WindowsFormat.isDocumentPath("Sketch.excalidraw"))
        assertFalse(WindowsFormat.isDocumentPath(".quiet/index.json"))
        assertFalse(WindowsFormat.isDocumentPath(".assets/guides/home.jpg"))
        assertTrue(WindowsFormat.isAssetPath(".assets/guides/home.jpg"))
    }

    private fun localNameFor(cloudPath: String): String {
        val safe = cloudPath.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_")
        return "n_${Integer.toHexString(cloudPath.hashCode())}_$safe"
    }
}
