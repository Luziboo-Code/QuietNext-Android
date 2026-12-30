package com.quietnext.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EpubLayoutTest {
    private val book = EpubBook(
        title = "书",
        author = "作者",
        chapters = listOf(
            EpubChapter(
                "第一章",
                listOf(
                    EpubBlock.Heading(1, "第一章"),
                    EpubBlock.Paragraph("这是一段很长的正文。".repeat(12)),
                    EpubBlock.Paragraph("第二段正文。".repeat(8)),
                    EpubBlock.Divider,
                    EpubBlock.Paragraph("最后一段。"),
                ),
            ),
            EpubChapter("第二章", listOf(EpubBlock.Paragraph("第二章内容。"))),
        ),
        toc = listOf(EpubTocEntry("第一章", 0, 0), EpubTocEntry("第二章", 1, 0)),
    )

    @Test
    fun paginatesAndRestoresProgressByChapterAndBlock() {
        val pages = EpubLayout.paginate(book, 17f, 1.65f, 0.85f, 360f, 300f)
        assertTrue(pages.size >= 3)
        assertEquals(0, pages.first().chapter)
        assertEquals(0, pages.first().start)
        val chapterOneFirst = pages.indexOfFirst { it.chapter == 1 }
        assertTrue(chapterOneFirst > 0)
        assertEquals(chapterOneFirst, EpubLayout.pageForProgress(pages, 1, 0))
        assertTrue(EpubLayout.pageForProgress(pages, 0, 2) > 0)
        assertEquals(pages.lastIndex, EpubLayout.pageForProgress(pages, 99, 0))
        val target = EpubLayout.pageOfBlock(pages, 1, 0)
        assertEquals(chapterOneFirst, target)
        assertEquals(1, pages[target].chapter)
    }

    @Test
    fun emptyBookStillHasOnePage() {
        val empty = EpubBook("空", "", emptyList(), emptyList())
        assertEquals(1, EpubLayout.paginate(empty, 17f, 1.5f, 0.8f, 300f, 400f).size)
    }
}
