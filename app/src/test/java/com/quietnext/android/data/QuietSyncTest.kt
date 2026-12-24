package com.quietnext.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuietSyncTest {
    private fun event(id: String, title: String, start: Long, end: Long = start + 3600) =
        WinCalendarEvent(id = id, title = title, start = start, end = end, notes = "n")

    @Test
    fun calendarJsonUsesDesktopFieldNamesAndRoundTrips() {
        val event = WinCalendarEvent(
            id = "e1",
            title = "会议",
            start = 1_800_000_000,
            end = 1_800_003_600,
            allDay = false,
            color = 2,
            done = true,
            content = "详情",
            notes = "备注",
            reminderBefore = 300,
        )
        val parsed = parseWindowsCalendar(String(serializeWindowsCalendar(listOf(event))))
        assertEquals(listOf(event), parsed)
        val json = event.toJson()
        assertTrue(json.has("all_day"))
        assertEquals(300, json.getLong("reminder_before"))
        assertEquals("details", calendarEventToWindows(
            windowsCalendarToEntity(event, null),
        ).let { if (it.content == "详情") "details" else "bad" })
    }

    @Test
    fun calendarAndroidConversionMapsColorsAndReminders() {
        val entity = CalendarEventEntity(
            id = "m1",
            title = "提醒",
            note = "备注",
            details = "内容",
            startAt = 1_800_000_000_000,
            endAt = 1_800_003_600_000,
            allDay = false,
            reminderAt = 1_800_000_000_000 - 300_000,
            color = "purple",
            completed = true,
        )
        val win = calendarEventToWindows(entity)
        assertEquals(1_800_000_000, win.start)
        assertEquals(1_800_003_600, win.end)
        assertEquals(2, win.color)
        assertEquals(300L, win.reminderBefore)
        assertEquals("内容", win.content)
        assertEquals("备注", win.notes)
        val back = windowsCalendarToEntity(win, entity)
        assertEquals("purple", back.color)
        assertEquals(entity.reminderAt, back.reminderAt)
        assertEquals("内容", back.details)
        assertEquals(entity.documentId, back.documentId)
        assertTrue(win.done)
    }

    @Test
    fun calendarMergeRespectsBaselineAndConflictPolicy() {
        val a = event("a", "A", 100)
        val b = event("b", "B", 200)
        val base = mapOf("a" to a.fingerprint(), "b" to b.fingerprint())

        val remoteChanged = mergeCalendarEvents(
            local = listOf(a, b),
            remote = listOf(a.copy(title = "A2"), b),
            base = base,
            conflictPolicy = "remoteWins",
        )
        assertEquals("A2", remoteChanged.merged.first { it.id == "a" }.title)
        assertTrue(remoteChanged.localNeedsWrite)
        assertFalse(remoteChanged.remoteNeedsUpload)

        val localChanged = mergeCalendarEvents(
            local = listOf(a.copy(title = "A-local"), b),
            remote = listOf(a, b),
            base = base,
            conflictPolicy = "remoteWins",
        )
        assertEquals("A-local", localChanged.merged.first { it.id == "a" }.title)
        assertFalse(localChanged.localNeedsWrite)
        assertTrue(localChanged.remoteNeedsUpload)

        val bothRemoteWins = mergeCalendarEvents(
            local = listOf(a.copy(title = "A-local"), b),
            remote = listOf(a.copy(title = "A-cloud"), b),
            base = base,
            conflictPolicy = "remoteWins",
        )
        assertEquals("A-cloud", bothRemoteWins.merged.first { it.id == "a" }.title)

        val localDeleted = mergeCalendarEvents(
            local = listOf(b),
            remote = listOf(a, b),
            base = base,
            conflictPolicy = "remoteWins",
        )
        assertEquals(listOf("b"), localDeleted.merged.map { it.id })
        assertTrue(localDeleted.remoteNeedsUpload)

        val remoteDeleted = mergeCalendarEvents(
            local = listOf(a.copy(title = "A-local"), b),
            remote = listOf(b),
            base = base,
            conflictPolicy = "localWins",
        )
        assertEquals("A-local", remoteDeleted.merged.first { it.id == "a" }.title)
        assertTrue(remoteDeleted.remoteNeedsUpload)

        val firstSync = mergeCalendarEvents(
            local = listOf(a),
            remote = listOf(b),
            base = emptyMap(),
            conflictPolicy = "remoteWins",
        )
        assertEquals(setOf("a", "b"), firstSync.merged.map { it.id }.toSet())
        assertTrue(firstSync.localNeedsWrite)
        assertTrue(firstSync.remoteNeedsUpload)
    }

    @Test
    fun reviewJsonMatchesDesktopSchemaAndKinds() {
        val card = WinReviewCard(
            id = "c1",
            front = "1+1?",
            back = "2",
            kind = "single",
            options = listOf("2", "3"),
            correct = listOf(0),
            source = "数学",
            explain = "基础",
            created = 10,
            due = 20,
            interval = 60,
            ease = 2.5,
            reps = 1,
            lapses = 0,
            state = "learning",
            last = 15,
        )
        val store = WinReviewStore(
            cards = listOf(card),
            log = listOf(WinReviewLog(15, "c1", 3, 600, true)),
        )
        val parsed = parseWindowsReview(String(serializeWindowsReview(store)))
        assertEquals(store, parsed)
        val json = card.toJson()
        assertEquals("single", json.getString("kind"))
        assertEquals(1, json.getJSONArray("correct").length())
        assertFalse(card.copy(source = "", explain = "").toJson().has("source"))
        assertEquals(2, parseWindowsExams(String(serializeWindowsExams(listOf(WinExamRecord(1, 2, 3))))).single().right)
    }

    @Test
    fun reviewCardsAndLogsMergeByIdAndUnion() {
        val card = WinReviewCard(id = "c1", front = "Q", back = "A", created = 1)
        val base = mapOf("c1" to card.fingerprint())
        val remote = card.copy(back = "A-cloud")
        val local = card.copy(back = "A-local")

        val remoteWins = mergeReviewCards(listOf(local), listOf(remote), base, "remoteWins")
        assertEquals("A-cloud", remoteWins.merged.single().back)
        val localWins = mergeReviewCards(listOf(local), listOf(remote), base, "localWins")
        assertEquals("A-local", localWins.merged.single().back)
        assertTrue(localWins.remoteNeedsUpload)
        val keepBoth = mergeReviewCards(listOf(local), listOf(remote), base, "keepBoth")
        assertEquals(2, keepBoth.merged.size)

        val logResult = mergeReviewLogs(
            listOf(WinReviewLog(10, "c1", 2, 60, true)),
            listOf(WinReviewLog(20, "c1", 3, 600, false), WinReviewLog(10, "c1", 2, 60, true)),
        )
        assertEquals(2, logResult.merged.size)
        assertTrue(logResult.localNeedsWrite)
        assertFalse(logResult.remoteNeedsUpload)

        val exams = mergeExamRecords(listOf(WinExamRecord(1, 1, 2)), listOf(WinExamRecord(2, 2, 2)))
        assertEquals(2, exams.merged.size)
    }

    @Test
    fun seedCalendarEventIsNotUploadedOrConverted() {
        val seed = CalendarEventEntity(
            id = "event_welcome",
            title = "试试创建一条日历提醒",
            startAt = 1000,
        )
        assertTrue(seed.isSeedEventForSync())
        val bytes = serializeCalendarEventsForSync(listOf(seed, event("x", "Real", 100).let {
            windowsCalendarToEntity(it, null)
        }))
        val parsed = parseWindowsCalendar(String(bytes))
        assertEquals(listOf("x"), parsed.map { it.id })
    }
}
