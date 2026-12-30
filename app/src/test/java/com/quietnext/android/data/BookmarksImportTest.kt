package com.quietnext.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BookmarksImportTest {
    private val netscape = """
        <!DOCTYPE NETSCAPE-Bookmark-file-1>
        <DL><p>
          <DT><H3>学习</H3>
          <DL><p>
            <DT><A HREF="https://www.bilibili.com/video/BV1GJ411x7h7">示例视频_哔哩哔哩_bilibili</A>
            <DD>一个讲解视频
            <DT><A HREF="https://example.com/a">Example</A>
          </DL><p>
          <DT><A HREF="https://youtu.be/abc">Hello - YouTube</A>
        </DL>
    """.trimIndent()

    @Test
    fun parsesNetscapeAndRecognizesVideoSites() {
        assertTrue(BookmarksImport.isBookmarkExport("bookmarks.html", netscape))
        val entries = BookmarksImport.parse("bookmarks.html", netscape.toByteArray())
        assertEquals(3, entries.size)
        assertEquals(listOf("学习"), entries[0].folder)
        assertEquals("一个讲解视频", entries[0].description)
        assertEquals("哔哩哔哩", BookmarksImport.videoSite(entries[0].url))
        assertEquals("YouTube", BookmarksImport.videoSite(entries[2].url))
        assertEquals("哔哩哔哩", BookmarksImport.videoSite("https://b23.tv/abc"))
        val md = BookmarksImport.toMarkdown(entries, "我的书签")
        assertTrue(md.contains("共导入 3 个书签"))
        assertTrue(md.contains("视频网站书签 2 个（YouTube 1、哔哩哔哩 1）"))
        assertTrue(md.contains("# 学习"))
        assertTrue(md.contains("- [示例视频](https://www.bilibili.com/video/BV1GJ411x7h7) — 一个讲解视频"))
        assertTrue(md.contains("- [Hello](https://youtu.be/abc) — YouTube · 视频网站书签"))
    }

    @Test
    fun parsesChromeJsonBookmarks() {
        val json = """{"roots":{"bookmark_bar":{"type":"folder","name":"书签栏","children":[{"type":"url","name":"Docs","url":"https://example.com/docs"},{"type":"folder","name":"视频","children":[{"type":"url","name":"Clip","url":"https://www.youtube.com/watch?v=1"}]}]}}}"""
        assertTrue(BookmarksImport.isBookmarkExport("bookmarks.json", json))
        val entries = BookmarksImport.parse("bookmarks.json", json.toByteArray())
        assertEquals(2, entries.size)
        assertEquals("Docs", entries[0].title)
        assertEquals(listOf("书签栏"), entries[0].folder)
        assertEquals(listOf("书签栏", "视频"), entries[1].folder)
        assertEquals("YouTube", BookmarksImport.videoSite(entries[1].url))
    }
}
