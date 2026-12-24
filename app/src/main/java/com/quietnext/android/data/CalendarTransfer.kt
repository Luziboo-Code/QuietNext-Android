package com.quietnext.android.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

object CalendarTransfer {
    const val SAMPLE = "1970-01-01 待办事项"
    const val HEADER = "id,日期,标题,开始,结束,全天,备注"

    fun help(): String = buildString {
        append(SAMPLE).append("\n\n")
        append("日期,标题,开始,结束,全天,备注\n")
        append("# 每行一条：2026-03-08 姓名生日 / 3月8日 复查 / 03-08 标题 09:30")
        append("\n# 或粘贴助手返回的 {\"events\":[...]} JSON")
    }

    private fun localEpoch(y: Int, m: Int, d: Int, h: Int, min: Int): Long =
        LocalDate.of(y, m, d).atTime(h, min).atZone(ZoneId.systemDefault()).toEpochSecond()

    private fun leadingDate(text: String, year: Int): Pair<LocalDate, Int>? {
        val s = text.trim()
        fun digits(from: Int): Pair<Int?, Int> {
            var i = from
            while (i < s.length && s[i].isDigit()) i++
            if (i == from) return null to from
            return s.substring(from, i).toIntOrNull() to i
        }
        // Full date: 2026-03-08 / 2026/3/8 / 2026.3.8 / 2026年3月8日
        val (y, i) = digits(0)
        if (y != null && y in 1900..2200 && i < s.length) {
            val sep = s[i]
            if (sep in listOf('-', '/', '.', '年')) {
                var (m, j) = digits(i + 1)
                val sep2 = s.getOrNull(j)
                if (m != null && sep2 in listOf('-', '/', '.', '月')) {
                    val (d, k) = digits(j + 1)
                    val tailEnd = if (sep == '年') {
                        if (s.getOrNull(k) == '日') k + 1 else return null
                    } else {
                        k
                    }
                    if (m in 1..12 && d != null && d in 1..31) {
                        return runCatching { LocalDate.of(y, m, d) to tailEnd }.getOrNull()
                    }
                }
                return null
            }
        }
        // M月D日 / M月D号
        val (m, j) = digits(0)
        if (m != null && s.getOrNull(j) == '月') {
            val (d, k) = digits(j + 1)
            if (d != null && s.getOrNull(k) in listOf('日', '号') && m in 1..12 && d in 1..31) {
                return runCatching { LocalDate.of(year, m, d) to (k + 1) }.getOrNull()
            }
            return null
        }
        // MM-DD / M/D
        if (m != null && s.getOrNull(j) in listOf('-', '/')) {
            val (d, k) = digits(j + 1)
            if (d != null && m in 1..12 && d in 1..31) {
                return runCatching { LocalDate.of(year, m, d) to k }.getOrNull()
            }
        }
        return null
    }

    private fun leadingTime(text: String): Triple<Int, Int, Int>? {
        val regex = Regex("(\\d{1,2}):(\\d{2})")
        val match = regex.find(text) ?: return null
        val h = match.groupValues[1].toIntOrNull() ?: return null
        val m = match.groupValues[2].toIntOrNull() ?: return null
        if (h !in 0..23 || m !in 0..59) return null
        return Triple(h, m, match.range.last + 1)
    }

    private fun splitCells(line: String): List<String> =
        line.trim().trim('|').split(',', '\t', '|', ';').map { it.trim() }

    private enum class Col { ID, DATE, TITLE, START, END, ALL_DAY, NOTES, OTHER }

    private fun headerColumns(line: String): List<Col>? {
        val cells = splitCells(line)
        var hasDate = false
        var hasTitle = false
        val cols = cells.map { cell ->
            val lower = cell.lowercase()
            when {
                lower == "id" -> Col.ID
                cell.contains("日期") || lower == "date" -> { hasDate = true; Col.DATE }
                cell.contains("标题") || cell.contains("事件") || lower == "title" || lower == "event" -> { hasTitle = true; Col.TITLE }
                cell.contains("开始") || lower == "start" -> Col.START
                cell.contains("结束") || lower == "end" -> Col.END
                cell.contains("全天") || lower.replace(" ", "") == "allday" -> Col.ALL_DAY
                cell.contains("备注") || lower == "notes" || lower == "note" -> Col.NOTES
                else -> Col.OTHER
            }
        }
        return if (hasDate && hasTitle) cols else null
    }

    private fun truthy(s: String): Boolean =
        s.trim().lowercase() in setOf("是", "true", "1", "yes", "y", "√", "on", "全天")

    private fun eventFromColumns(cells: List<String>, cols: List<Col>, year: Int): WinCalendarEvent? {
        fun get(col: Col): String = cols.indexOf(col).takeIf { it >= 0 }?.let { cells.getOrNull(it).orEmpty() }.orEmpty()
        val dateMatch = leadingDate(get(Col.DATE), year) ?: return null
        val title = get(Col.TITLE).trim().ifEmpty { return null }
        val id = get(Col.ID).trim().ifEmpty { UUID.randomUUID().toString() }
        val notes = get(Col.NOTES).trim()
        val date = dateMatch.first
        val startClock = leadingTime(get(Col.START))
        val allDay = truthy(get(Col.ALL_DAY)) || startClock == null
        val start: Long
        val end: Long
        if (allDay) {
            start = localEpoch(date.year, date.monthValue, date.dayOfMonth, 0, 0)
            end = start + 86_400 - 60
        } else {
            start = localEpoch(date.year, date.monthValue, date.dayOfMonth, startClock!!.first, startClock.second)
            val endClock = leadingTime(get(Col.END))
            val candidate = endClock?.let { localEpoch(date.year, date.monthValue, date.dayOfMonth, it.first, it.second) }
            end = candidate?.takeIf { it > start } ?: (start + 3600)
        }
        return WinCalendarEvent(
            id = id,
            title = title,
            start = start,
            end = end,
            allDay = allDay,
            notes = notes,
        )
    }

    private fun findBalanced(text: String, open: Char, close: Char): List<String> {
        val out = mutableListOf<String>()
        var i = 0
        while (i < text.length) {
            if (text[i] != open) { i++; continue }
            var depth = 0
            var j = i
            while (j < text.length) {
                if (text[j] == open) depth++
                else if (text[j] == close) {
                    depth--
                    if (depth == 0) {
                        out.add(text.substring(i, j + 1))
                        break
                    }
                }
                j++
            }
            if (j < text.length) i = j + 1 else break
        }
        return out
    }

    private fun proposedEvents(text: String): List<WinCalendarEvent> {
        fun fromObj(obj: JSONObject): WinCalendarEvent? {
            val title = obj.optString("title").trim().ifEmpty { return null }
            val dateText = obj.optString("date").trim()
            val parts = dateText.split('-').mapNotNull { it.trim().toIntOrNull() }
            if (parts.size != 3) return null
            val (y, m, d) = parts
            if (m !in 1..12 || d !in 1..31) return null
            val allDay = obj.optBoolean("all_day", false)
            val start: Long
            val end: Long
            if (allDay) {
                start = localEpoch(y, m, d, 0, 0)
                end = start + 86_400 - 60
            } else {
                val st = leadingTime(obj.optString("start")) ?: return null
                val en = leadingTime(obj.optString("end")) ?: Triple((st.first + 1).coerceAtMost(23), st.second, 0)
                start = localEpoch(y, m, d, st.first, st.second)
                end = localEpoch(y, m, d, en.first, en.second).takeIf { it > start } ?: (start + 3600)
            }
            return WinCalendarEvent(
                id = UUID.randomUUID().toString(),
                title = title,
                start = start,
                end = end,
                allDay = allDay,
                content = obj.optString("content"),
                notes = obj.optString("notes"),
            )
        }
        val out = mutableListOf<WinCalendarEvent>()
        for (block in findBalanced(text, '{', '}')) {
            val obj = runCatching { JSONObject(block) }.getOrNull() ?: continue
            val array = obj.optJSONArray("events") ?: continue
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                fromObj(item)?.let { out.add(it) }
            }
            if (out.isNotEmpty()) return out
        }
        for (block in findBalanced(text, '[', ']')) {
            val array = runCatching { JSONArray(block) }.getOrNull() ?: continue
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                fromObj(item)?.let { out.add(it) }
            }
            if (out.isNotEmpty()) return out
        }
        return out
    }

    fun parse(text: String, year: Int): Pair<List<WinCalendarEvent>, Int> {
        if (text.contains("\"events\"") || text.trimStart().startsWith("[")) {
            val proposed = proposedEvents(text)
            if (proposed.isNotEmpty()) return proposed to 0
        }
        val events = mutableListOf<WinCalendarEvent>()
        var skipped = 0
        var cols: List<Col>? = null
        for (rawLine in text.lines()) {
            val raw = rawLine.trim()
            if (raw.startsWith("#") || raw == SAMPLE) continue
            val line = raw.trimStart('-', '*', '·').trim()
            if (line.isEmpty()) continue
            if (line.all { it in "|-: " }) continue
            if (cols == null) {
                val header = headerColumns(line)
                if (header != null) {
                    cols = header
                    continue
                }
            }
            val existingCols = cols
            if (existingCols != null) {
                val event = eventFromColumns(splitCells(line), existingCols, year)
                if (event != null) events.add(event) else skipped++
                continue
            }
            val split = line.split('|', ',', '\t', ';').map { it.trim() }.filter { it.isNotEmpty() }
            val cells = split.ifEmpty { listOf(line) }
            var date: LocalDate? = null
            var clock: Pair<Int, Int>? = null
            val parts = mutableListOf<String>()
            for (cell in cells) {
                if (date == null) {
                    val match = leadingDate(cell, year)
                    if (match != null) {
                        date = match.first
                        val rest = cell.substring(match.second).trim()
                        val td = leadingTime(rest)
                        if (td != null) {
                            clock = td.first to td.second
                            val tail = rest.substring(td.third).trimStart(':', ' ').trim()
                            if (tail.isNotEmpty()) parts.add(tail)
                        } else if (rest.isNotEmpty()) {
                            parts.add(rest)
                        }
                        continue
                    }
                }
                if (clock == null) {
                    val td = leadingTime(cell)
                    if (td != null) {
                        clock = td.first to td.second
                        val rest = cell.substring(td.third).trim()
                        if (rest.isNotEmpty()) parts.add(rest)
                        continue
                    }
                }
                parts.add(cell)
            }
            val day = date
            if (day == null) { skipped++; continue }
            val title = parts.joinToString(" ").trim('|', ',', ':', '-', ' ').trim()
            if (title.isEmpty()) { skipped++; continue }
            val start: Long
            val end: Long
            val allDay: Boolean
            if (clock != null) {
                start = localEpoch(day.year, day.monthValue, day.dayOfMonth, clock.first, clock.second)
                end = start + 3600
                allDay = false
            } else {
                start = localEpoch(day.year, day.monthValue, day.dayOfMonth, 0, 0)
                end = start + 86_400 - 60
                allDay = true
            }
            events.add(
                WinCalendarEvent(
                    id = UUID.randomUUID().toString(),
                    title = title,
                    start = start,
                    end = end,
                    allDay = allDay,
                ),
            )
        }
        return events to skipped
    }

    fun exportCsv(events: List<CalendarEventEntity>): String {
        val zone = ZoneId.systemDefault()
        val fmtDate = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd")
        val fmtTime = java.time.format.DateTimeFormatter.ofPattern("HH:mm")
        return buildString {
            append(HEADER).append('\n')
            events.sortedBy { it.startAt }.forEach { event ->
                val start = java.time.Instant.ofEpochMilli(event.startAt).atZone(zone)
                val endTime = event.endAt?.takeIf { it > event.startAt }?.let {
                    java.time.Instant.ofEpochMilli(it).atZone(zone)
                }
                val title = event.title.replace(",", "，").replace("\n", " ")
                val notes = event.note.replace(",", "，").replace("\n", " ")
                append(event.id).append(',')
                append(start.toLocalDate().format(fmtDate)).append(',')
                append(title).append(',')
                append(if (event.allDay) "" else start.toLocalTime().format(fmtTime)).append(',')
                append(if (event.allDay) "" else endTime?.toLocalTime()?.format(fmtTime).orEmpty()).append(',')
                append(if (event.allDay) "是" else "否").append(',')
                append(notes).append('\n')
            }
        }
    }
}
