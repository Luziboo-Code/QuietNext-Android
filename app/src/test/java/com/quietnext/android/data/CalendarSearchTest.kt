package com.quietnext.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

class CalendarSearchTest {
    private val events = listOf(
        CalendarEventEntity(id = "e1", title = "项目评审会议", note = "三楼会议室", details = "讨论方案A", startAt = 1_000_000),
        CalendarEventEntity(id = "e2", title = "April trip", note = "London", details = "book flights", startAt = 2_000_000),
    )

    @Test
    fun plainAndRegexSearchMatchTitleContentNotes() {
        val (hits, err) = CalendarSearch.filter(events, "all", "项目 会议室", regex = false)
        assertEquals(null, err)
        assertEquals(listOf("e1"), hits.map { it.id })
        assertEquals(1, CalendarSearch.filter(events, "all", "london", regex = false).first.size)
        val (regexHits, regexErr) = CalendarSearch.filter(events, "all", "^(项目|april).*(会议|trip)$", regex = true)
        assertEquals(null, regexErr)
        assertEquals(listOf("e1", "e2"), regexHits.map { it.id })
        val (bad, badErr) = CalendarSearch.filter(events, "all", "(", regex = true)
        assertTrue(bad.isEmpty())
        assertTrue(badErr != null)
        assertEquals(listOf("e2"), CalendarSearch.filter(events, "all", "flights", false).first.map { it.id })
    }
}
