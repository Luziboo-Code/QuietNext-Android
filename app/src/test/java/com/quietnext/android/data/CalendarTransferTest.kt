package com.quietnext.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class CalendarTransferTest {
    private fun localDate(secs: Long): String =
        Instant.ofEpochSecond(secs).atZone(ZoneId.systemDefault()).toLocalDate().toString()

    @Test
    fun readsPastedLinesTablesAndJsonLikeDesktop() {
        val (events, skipped) = CalendarTransfer.parse(
            """
            # comment
            2026-03-08 陈美蓉生日
            3月8日 复查
            03-08,李彬生日
            这一行没有日期
            | 日期 | 姓名 | 营业部 |
            |---|---|---|
            | 1/2 | 陈美蓉 | 钦州 |
            | 1/5 | 刘夏冰 | 廖欣欣部 |
            2026-03-08 09:30 项目周会
            """.trimIndent(),
            year = 2026,
        )
        assertEquals(6, events.size)
        assertEquals(2, skipped)
        assertEquals("陈美蓉生日", events[0].title)
        assertEquals("2026-03-08", localDate(events[0].start))
        assertTrue(events[0].allDay)
        assertEquals("复查", events[1].title)
        assertEquals("2026-03-08", localDate(events[1].start))
        assertEquals("李彬生日", events[2].title)
        assertEquals("陈美蓉 钦州", events[3].title)
        assertEquals("2026-01-02", localDate(events[3].start))
        assertEquals("刘夏冰 廖欣欣部", events[4].title)
        assertEquals("项目周会", events[5].title)
        assertFalse(events[5].allDay)
        assertEquals(3600L, events[5].end - events[5].start)

        val json = "整理好了：\n```json\n{\"events\":[{\"title\":\"生日\",\"date\":\"2026-01-02\",\"all_day\":true}]}\n```"
        val (proposed, skippedJson) = CalendarTransfer.parse(json, 2026)
        assertEquals(1, proposed.size)
        assertEquals(0, skippedJson)
        assertEquals("生日", proposed[0].title)
        assertEquals("2026-01-02", localDate(proposed[0].start))
    }

    @Test
    fun csvTemplateRoundTripsWithIdsAndTimes() {
        val start = java.time.LocalDate.of(2026, 5, 1).atTime(9, 0)
            .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val event = CalendarEventEntity(
            id = "ev-1",
            title = "周会",
            note = "备注",
            startAt = start,
            endAt = start + 3_600_000,
            allDay = false,
            color = "blue",
        )
        val csv = CalendarTransfer.exportCsv(listOf(event))
        assertTrue(csv.startsWith(CalendarTransfer.HEADER))
        val (parsed, skipped) = CalendarTransfer.parse(csv, 2026)
        assertEquals(0, skipped)
        val one = parsed.single()
        assertEquals("ev-1", one.id)
        assertEquals("周会", one.title)
        assertEquals("备注", one.notes)
        assertEquals(event.startAt / 1000L, one.start)
        assertEquals(event.endAt!! / 1000L, one.end)
        assertFalse(one.allDay)
    }
}
