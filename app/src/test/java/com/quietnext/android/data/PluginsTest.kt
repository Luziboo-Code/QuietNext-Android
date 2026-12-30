package com.quietnext.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginsTest {
    @Test
    fun md5MixinAndWbiSigningMatchDesktopVectors() {
        assertEquals("d41d8cd98f00b204e9800998ecf8427e", Plugins.md5Hex(ByteArray(0)))
        assertEquals("900150983cd24fb0d6963f7d28e17f72", Plugins.md5Hex("abc".toByteArray()))
        val mixin = Plugins.mixinKey("7cd084941338484aae1ad9425b84077c", "4932caff0ff746eab6f01bf08b70ac45")
        assertEquals("ea1db124af3c7062474693fa704f4ff8", mixin)
        val q = Plugins.wbiQuery(listOf("bvid" to "BV1GJ411x7h7", "cid" to "1"), mixin, 1700000000L)
        assertTrue(q.startsWith("bvid=BV1GJ411x7h7&cid=1&wts=1700000000&w_rid="))
        assertEquals(32, q.substringAfter("w_rid=").length)
    }

    @Test
    fun extractsVideoIdsStampsAndCookie() {
        assertEquals("BV1GJ411x7h7", Plugins.extractBvid("https://www.bilibili.com/video/BV1GJ411x7h7/?spm=1"))
        assertEquals("BV1GJ411x7h7", Plugins.extractBvid("BV1GJ411x7h7"))
        assertNull(Plugins.extractBvid("https://space.bilibili.com/1"))
        assertEquals("170001", Plugins.extractAid("https://www.bilibili.com/video/av170001"))
        assertNull(Plugins.extractAid("https://www.bilibili.com/video/BV1GJ411x7h7"))
        assertEquals("[00:00]", Plugins.stamp(0.0))
        assertEquals("[01:05]", Plugins.stamp(65.4))
        assertEquals("[1:02:05]", Plugins.stamp(3725.0))
        assertEquals("SESSDATA=abc123", Plugins.cookieHeader("abc123"))
        assertEquals("SESSDATA=abc123; buvid3=1", Plugins.cookieHeader("Cookie: SESSDATA=abc123; buvid3=1"))
        assertEquals("", Plugins.cookieHeader("  "))
        val md = Plugins.subtitleMarkdown("BV1", "中文", listOf(0.0 to "【P1 第一部分】", 65.0 to "你好"))
        assertTrue(md.contains("[BV1](https://www.bilibili.com/video/BV1)"))
        assertTrue(md.contains("[01:05] 你好"))
    }
}
