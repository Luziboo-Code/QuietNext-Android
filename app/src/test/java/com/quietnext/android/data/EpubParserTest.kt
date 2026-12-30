package com.quietnext.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class EpubParserTest {
    private fun zip(files: Map<String, String>, stored: Boolean): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            files.forEach { (name, content) ->
                val bytes = content.toByteArray(Charsets.UTF_8)
                val entry = ZipEntry(name)
                if (stored) {
                    entry.method = ZipEntry.STORED
                    entry.size = bytes.size.toLong()
                    entry.compressedSize = bytes.size.toLong()
                    entry.crc = CRC32().apply { update(bytes) }.value
                } else {
                    entry.method = ZipEntry.DEFLATED
                }
                z.putNextEntry(entry)
                z.write(bytes)
                z.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun sample(anchorToc: Boolean = true, deflated: Boolean = true): ByteArray = zip(
        mapOf(
            "META-INF/container.xml" to """<?xml version="1.0"?><container><rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""",
            "OEBPS/content.opf" to """<?xml version="1.0"?><package><metadata><dc:title>图解算法</dc:title><dc:creator>小明</dc:creator></metadata>
                <manifest>
                  <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
                  <item id="c1" href="text/ch1.xhtml" media-type="application/xhtml+xml"/>
                  <item id="c2" href="text/ch2.xhtml" media-type="application/xhtml+xml"/>
                </manifest><spine toc="ncx"><itemref idref="c1"/><itemref idref="c2"/></spine></package>""",
            "OEBPS/nav.xhtml" to """<html><body><nav epub:type="toc"><ol>
                <li><a href="text/ch1.xhtml#part2">第二节</a></li>
                <li><a href="text/ch2.xhtml">第二章</a></li>
                </ol></nav></body></html>""",
            "OEBPS/text/ch1.xhtml" to """<html><body><h1 id="top">第一章</h1><p>Hello &amp; 你好</p>
                <h2 id="part2">1.2 小节</h2><blockquote>引用</blockquote><ul><li>列表项</li></ul>
                <pre>fn main() {}</pre><hr/><p><img alt="示意图"/></p></body></html>""",
            "OEBPS/text/ch2.xhtml" to """<html><body><h1>第二章</h1><p>第二段</p></body></html>""",
        ),
        stored = !deflated,
    )

    @Test
    fun parsesStoredAndDeflatedEpubsWithTocAndBlocks() {
        for (deflated in listOf(true, false)) {
            val book = EpubParser.parse(sample(anchorToc = true, deflated = deflated))
            assertEquals("图解算法", book.title)
            assertEquals("小明", book.author)
            assertEquals(2, book.chapters.size)
            // The TOC title names the chapter when its entry points into that chapter.
            assertEquals(listOf("第二节", "第二章"), book.chapters.map { it.title })
            assertEquals(2, book.toc.size)
            assertEquals("第二节", book.toc[0].title)
            assertEquals(0, book.toc[0].chapter)
            assertEquals(2, book.toc[0].start)
            assertEquals("第二章", book.toc[1].title)
            assertEquals(1, book.toc[1].chapter)
            val ch1 = book.chapters[0].blocks
            assertTrue(ch1.any { it is EpubBlock.Heading && it.level == 1 && it.text == "第一章" })
            assertTrue(ch1.any { it is EpubBlock.Paragraph && it.text == "Hello & 你好" })
            assertTrue(ch1.any { it is EpubBlock.Quote && it.text == "引用" })
            assertTrue(ch1.any { it is EpubBlock.ListItem && it.text == "列表项" })
            assertTrue(ch1.any { it is EpubBlock.Code && it.text == "fn main() {}" })
            assertTrue(ch1.any { it is EpubBlock.Paragraph && it.text.contains("[图片：示意图]") })
            val text = book.plainText(1000)
            assertTrue(text.contains("作者：小明"))
            assertTrue(text.contains("## 第二节"))
            assertTrue(text.contains("第一章"))
            assertTrue(text.contains("Hello & 你好"))
        }
    }

    @Test
    fun fallsBackToHeadingsWhenNavIsCollapsedAndTruncatesAssistantText() {
        val files = mapOf(
            "META-INF/container.xml" to "<container><rootfile full-path='book.opf'/></container>",
            "book.opf" to "<package><metadata><title>单文件书</title></metadata><manifest><item id='a' href='all.xhtml' media-type='application/xhtml+xml'/></manifest><spine><itemref idref='a'/></spine></package>",
            "all.xhtml" to "<html><body><h1>第一节</h1><p>内容一</p><h1>第二节</h1><p>内容二</p></body></html>",
        )
        val bytes = zip(files, stored = false)
        val book = EpubParser.parse(bytes)
        assertEquals(2, book.toc.size)
        assertEquals("第一节", book.toc[0].title)
        assertEquals("第二节", book.toc[1].title)
        assertTrue(book.chapters[0].blocks.size >= 4)
        val clipped = book.plainText(30)
        assertTrue(clipped.endsWith("（内容过长，后面已截断）"))
        assertTrue(clipped.length <= 30 + 20)
    }

    @Test
    fun rejectsNonEpubBytes() {
        val result = runCatching { EpubParser.parse("not a zip".toByteArray()) }
        assertTrue(result.isFailure)
    }
}
