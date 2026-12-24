package com.quietnext.android.data

import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.UUID

internal const val WIN_CALENDAR_FILE = ".quiet/calendar.json"
internal const val WIN_REVIEW_FILE = ".quiet/review.json"
internal const val WIN_EXAMS_FILE = ".quiet/exams.json"

internal data class QuietFileState(
    val localHash: String = "",
    val remoteSig: String = "",
    val base: Map<String, String> = emptyMap(),
)

data class WinCalendarEvent(
    val id: String,
    val title: String,
    val start: Long,
    val end: Long,
    val allDay: Boolean = false,
    val color: Int = 0,
    val done: Boolean = false,
    val content: String = "",
    val notes: String = "",
    val reminderBefore: Long? = null,
) {
    fun fingerprint(): String = quietSha256(
        listOf(
            id, title, start.toString(), end.toString(), allDay.toString(), color.toString(),
            done.toString(), content, notes, reminderBefore?.toString() ?: "",
        ).joinToString("\u0001"),
    )

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("title", title)
        .put("start", start)
        .put("end", end)
        .put("all_day", allDay)
        .put("color", color)
        .put("done", done)
        .put("content", content)
        .put("notes", notes)
        .put("reminder_before", reminderBefore?.let { it } ?: JSONObject.NULL)
}

data class WinReviewCard(
    val id: String,
    val front: String,
    val back: String,
    val kind: String = "front",
    val options: List<String> = emptyList(),
    val correct: List<Int> = emptyList(),
    val source: String = "",
    val explain: String = "",
    val created: Long = 0L,
    val due: Long = 0L,
    val interval: Long = 0L,
    val ease: Double = 2.5,
    val reps: Int = 0,
    val lapses: Int = 0,
    val state: String = "new",
    val last: Long = 0L,
) {
    fun fingerprint(): String = quietSha256(
        listOf(
            id, front, back, kind, options.joinToString("\u001F"), correct.joinToString(","),
            source, explain, created.toString(), due.toString(), interval.toString(),
            ease.toString(), reps.toString(), lapses.toString(), state, last.toString(),
        ).joinToString("\u0001"),
    )

    fun toJson(): JSONObject {
        val obj = JSONObject()
            .put("id", id)
            .put("front", front)
            .put("back", back)
            .put("kind", kind)
        if (options.isNotEmpty()) obj.put("options", JSONArray(options))
        if (correct.isNotEmpty()) obj.put("correct", JSONArray(correct))
        if (source.isNotEmpty()) obj.put("source", source)
        if (explain.isNotEmpty()) obj.put("explain", explain)
        obj.put("created", created)
            .put("due", due)
            .put("interval", interval)
            .put("ease", ease)
            .put("reps", reps)
            .put("lapses", lapses)
            .put("state", state)
            .put("last", last)
        return obj
    }
}

data class WinReviewLog(
    val time: Long,
    val card: String,
    val rating: Int,
    val interval: Long,
    val wasNew: Boolean = false,
) {
    fun key(): String = "$time|$card|$rating|$interval|$wasNew"

    fun toJson(): JSONObject = JSONObject()
        .put("time", time)
        .put("card", card)
        .put("rating", rating)
        .put("interval", interval)
        .put("was_new", wasNew)
}

data class WinReviewStore(
    val cards: List<WinReviewCard> = emptyList(),
    val log: List<WinReviewLog> = emptyList(),
) {
    fun toJson(): JSONObject = JSONObject()
        .put("cards", JSONArray(cards.map { it.toJson() }))
        .put("log", JSONArray(log.map { it.toJson() }))
}

data class WinExamRecord(
    val time: Long,
    val right: Int,
    val total: Int,
) {
    fun key(): String = "$time|$right|$total"

    fun toJson(): JSONObject = JSONObject()
        .put("time", time)
        .put("right", right)
        .put("total", total)
}

internal data class QuietMerge<T>(
    val merged: List<T>,
    val localNeedsWrite: Boolean,
    val remoteNeedsUpload: Boolean,
    val base: Map<String, String>,
)

internal fun quietSha256(text: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }
}

private fun optStringArray(obj: JSONObject, key: String): List<String> {
    val array = obj.optJSONArray(key) ?: return emptyList()
    return buildList {
        for (i in 0 until array.length()) add(array.optString(i))
    }
}

private fun optIntArray(obj: JSONObject, key: String): List<Int> {
    val array = obj.optJSONArray(key) ?: return emptyList()
    return buildList {
        for (i in 0 until array.length()) add(array.optInt(i))
    }
}

internal fun parseWindowsCalendar(text: String): List<WinCalendarEvent> {
    val array = runCatching { JSONArray(text.trim()) }.getOrNull() ?: return emptyList()
    val events = mutableListOf<WinCalendarEvent>()
    for (i in 0 until array.length()) {
        val obj = array.optJSONObject(i) ?: continue
        val id = obj.optString("id")
        if (id.isBlank()) continue
        val start = obj.optLong("start", 0L)
        var end = obj.optLong("end", start - 1)
        if (end <= start) end = start + 3600
        events.add(
            WinCalendarEvent(
                id = id,
                title = obj.optString("title"),
                start = start,
                end = end,
                allDay = obj.optBoolean("all_day", false),
                color = obj.optInt("color", 0),
                done = obj.optBoolean("done", false),
                content = obj.optString("content"),
                notes = obj.optString("notes"),
                reminderBefore = if (obj.isNull("reminder_before")) null else obj.optLong("reminder_before", 0L),
            ),
        )
    }
    return events
}

internal fun serializeWindowsCalendar(events: List<WinCalendarEvent>): ByteArray {
    val array = JSONArray()
    events.sortedWith(compareBy({ it.start }, { it.id })).forEach { array.put(it.toJson()) }
    return array.toString(2).toByteArray(Charsets.UTF_8)
}

internal fun parseWindowsReview(text: String): WinReviewStore {
    val root = runCatching { JSONObject(text.trim()) }.getOrNull() ?: return WinReviewStore()
    val cardsArray = root.optJSONArray("cards") ?: JSONArray()
    val cards = mutableListOf<WinReviewCard>()
    for (i in 0 until cardsArray.length()) {
        val obj = cardsArray.optJSONObject(i) ?: continue
        val id = obj.optString("id")
        if (id.isBlank()) continue
        cards.add(
            WinReviewCard(
                id = id,
                front = obj.optString("front"),
                back = obj.optString("back"),
                kind = obj.optString("kind", "front").ifBlank { "front" },
                options = optStringArray(obj, "options"),
                correct = optIntArray(obj, "correct"),
                source = obj.optString("source"),
                explain = obj.optString("explain"),
                created = obj.optLong("created", 0L),
                due = obj.optLong("due", 0L),
                interval = obj.optLong("interval", 0L),
                ease = obj.optDouble("ease", 2.5).takeIf { it.isFinite() } ?: 2.5,
                reps = obj.optInt("reps", 0),
                lapses = obj.optInt("lapses", 0),
                state = obj.optString("state", "new").ifBlank { "new" },
                last = obj.optLong("last", 0L),
            ),
        )
    }
    val logArray = root.optJSONArray("log") ?: JSONArray()
    val log = mutableListOf<WinReviewLog>()
    for (i in 0 until logArray.length()) {
        val obj = logArray.optJSONObject(i) ?: continue
        log.add(
            WinReviewLog(
                time = obj.optLong("time", 0L),
                card = obj.optString("card"),
                rating = obj.optInt("rating", 0),
                interval = obj.optLong("interval", 0L),
                wasNew = obj.optBoolean("was_new", false),
            ),
        )
    }
    return WinReviewStore(cards, log)
}

internal fun serializeWindowsReview(store: WinReviewStore): ByteArray =
    store.toJson().toString(2).toByteArray(Charsets.UTF_8)

internal fun parseWindowsExams(text: String): List<WinExamRecord> {
    val array = runCatching { JSONArray(text.trim()) }.getOrNull() ?: return emptyList()
    val records = mutableListOf<WinExamRecord>()
    for (i in 0 until array.length()) {
        val obj = array.optJSONObject(i) ?: continue
        records.add(
            WinExamRecord(
                time = obj.optLong("time", 0L),
                right = obj.optInt("right", 0),
                total = obj.optInt("total", 0),
            ),
        )
    }
    return records
}

internal fun serializeWindowsExams(records: List<WinExamRecord>): ByteArray {
    val array = JSONArray()
    records.sortedBy { it.time }.takeLast(50).forEach { array.put(it.toJson()) }
    return array.toString(2).toByteArray(Charsets.UTF_8)
}

internal fun CalendarEventEntity.isSeedEventForSync(): Boolean =
    id == "event_welcome" && title == "试试创建一条日历提醒"

internal fun calendarEventToWindows(event: CalendarEventEntity): WinCalendarEvent {
    val startMs = event.startAt
    val endMs = when {
        event.endAt != null && event.endAt > startMs -> event.endAt
        event.allDay -> startMs + 86_400_000L - 60_000L
        else -> startMs + 3_600_000L
    }
    val baseMs = startMs + if (event.allDay) 9 * 3_600_000L else 0L
    val reminderBefore = event.reminderAt?.let { ((baseMs - it) / 1000L) }
    return WinCalendarEvent(
        id = event.id,
        title = event.title,
        start = startMs / 1000L,
        end = endMs / 1000L,
        allDay = event.allDay,
        color = windowsColorIndex(event.color),
        done = event.completed,
        content = event.details,
        notes = event.note,
        reminderBefore = reminderBefore,
    )
}

internal fun windowsCalendarToEntity(event: WinCalendarEvent, existing: CalendarEventEntity?): CalendarEventEntity {
    val startMs = event.start * 1000L
    val endMs = event.end * 1000L
    val baseMs = startMs + if (event.allDay) 9 * 3_600_000L else 0L
    val reminderAt = event.reminderBefore?.let { baseMs - it * 1000L }
    return CalendarEventEntity(
        id = event.id,
        title = event.title,
        note = event.notes,
        details = event.content,
        startAt = startMs,
        endAt = endMs,
        allDay = event.allDay,
        reminderAt = reminderAt,
        documentId = existing?.documentId,
        color = colorNameFromWindowsIndex(event.color),
        completed = event.done,
        createdAt = existing?.createdAt ?: System.currentTimeMillis(),
    )
}

internal fun windowsColorIndex(name: String): Int = when (name.lowercase()) {
    "blue", "indigo" -> 0
    "green", "teal" -> 1
    "purple" -> 2
    "orange", "yellow" -> 3
    "red" -> 4
    "pink" -> 5
    else -> 0
}

internal fun colorNameFromWindowsIndex(index: Int): String =
    listOf("blue", "green", "purple", "orange", "red", "pink")[index.mod(6)]

private fun fpMap(items: List<WinCalendarEvent>): Map<String, String> = items.associate { it.id to it.fingerprint() }
private fun fpMapCards(items: List<WinReviewCard>): Map<String, String> = items.associate { it.id to it.fingerprint() }

internal fun mergeCalendarEvents(
    local: List<WinCalendarEvent>,
    remote: List<WinCalendarEvent>,
    base: Map<String, String>,
    conflictPolicy: String,
): QuietMerge<WinCalendarEvent> {
    val localById = local.associateBy { it.id }
    val remoteById = remote.associateBy { it.id }
    val ids = LinkedHashSet<String>().apply {
        addAll(localById.keys)
        addAll(remoteById.keys)
        addAll(base.keys)
    }
    val merged = mutableListOf<WinCalendarEvent>()
    for (id in ids) {
        val l = localById[id]
        val r = remoteById[id]
        val b = base[id]
        when {
            l == null && r == null -> Unit
            l != null && r == null -> {
                if (b == null) {
                    merged.add(l)
                } else if (b == l.fingerprint()) {
                    // Remote deleted, local untouched: propagate the deletion.
                } else {
                    // Remote deleted while local changed.
                    if (conflictPolicy != "remoteWins") merged.add(l)
                }
            }
            l == null && r != null -> {
                if (b == null) {
                    merged.add(r)
                } else if (b == r.fingerprint()) {
                    // Local deleted, remote untouched: upload the deletion (nothing kept).
                } else {
                    // Local deleted while remote changed; keep the remote change unless localWins.
                    if (conflictPolicy != "localWins") merged.add(r)
                }
            }
            l != null && r != null -> {
                val lf = l.fingerprint()
                val rf = r.fingerprint()
                when {
                    lf == rf -> merged.add(l)
                    b != null && lf == b && rf != b -> merged.add(r)
                    b != null && lf != b && rf == b -> merged.add(l)
                    else -> {
                        val pickRemote = conflictPolicy == "remoteWins"
                        if (pickRemote) {
                            merged.add(r)
                        } else {
                            merged.add(l)
                            if (conflictPolicy == "keepBoth") {
                                merged.add(r.copy(id = UUID.randomUUID().toString(), title = "${r.title}（冲突副本）"))
                            }
                        }
                    }
                }
            }
        }
    }
    val mergedSorted = merged.sortedWith(compareBy({ it.start }, { it.id }))
    val localFp = fpMap(local)
    val remoteFp = fpMap(remote)
    val mergedFp = fpMap(mergedSorted)
    return QuietMerge(
        merged = mergedSorted,
        localNeedsWrite = mergedFp != localFp,
        remoteNeedsUpload = mergedFp != remoteFp,
        base = mergedFp,
    )
}

internal fun mergeReviewCards(
    local: List<WinReviewCard>,
    remote: List<WinReviewCard>,
    base: Map<String, String>,
    conflictPolicy: String,
): QuietMerge<WinReviewCard> {
    val localById = local.associateBy { it.id }
    val remoteById = remote.associateBy { it.id }
    val ids = LinkedHashSet<String>().apply {
        addAll(localById.keys)
        addAll(remoteById.keys)
        addAll(base.keys)
    }
    val merged = mutableListOf<WinReviewCard>()
    for (id in ids) {
        val l = localById[id]
        val r = remoteById[id]
        val b = base[id]
        when {
            l == null && r == null -> Unit
            l != null && r == null -> {
                if (b == null) {
                    merged.add(l)
                } else if (b == l.fingerprint()) {
                    // Remote deleted, local untouched.
                } else if (conflictPolicy != "remoteWins") {
                    merged.add(l)
                }
            }
            l == null && r != null -> {
                if (b == null) {
                    merged.add(r)
                } else if (b == r.fingerprint()) {
                    // Local deleted, remote untouched.
                } else if (conflictPolicy != "localWins") {
                    merged.add(r)
                }
            }
            l != null && r != null -> {
                val lf = l.fingerprint()
                val rf = r.fingerprint()
                when {
                    lf == rf -> merged.add(l)
                    b != null && lf == b && rf != b -> merged.add(r)
                    b != null && lf != b && rf == b -> merged.add(l)
                    else -> {
                        if (conflictPolicy == "remoteWins") {
                            merged.add(r)
                        } else {
                            merged.add(l)
                            if (conflictPolicy == "keepBoth") {
                                merged.add(r.copy(id = UUID.randomUUID().toString(), front = "${r.front}（冲突副本）"))
                            }
                        }
                    }
                }
            }
        }
    }
    val mergedSorted = merged.sortedWith(compareBy({ it.created }, { it.id }))
    val localFp = fpMapCards(local)
    val remoteFp = fpMapCards(remote)
    val mergedFp = fpMapCards(mergedSorted)
    return QuietMerge(
        merged = mergedSorted,
        localNeedsWrite = mergedFp != localFp,
        remoteNeedsUpload = mergedFp != remoteFp,
        base = mergedFp,
    )
}

internal fun mergeReviewLogs(local: List<WinReviewLog>, remote: List<WinReviewLog>): QuietMerge<WinReviewLog> {
    val byKey = LinkedHashMap<String, WinReviewLog>()
    local.forEach { byKey[it.key()] = it }
    remote.forEach { byKey.putIfAbsent(it.key(), it) }
    val merged = byKey.values.sortedWith(compareBy({ it.time }, { it.card }, { it.rating }, { it.interval }))
    val localKeys = local.map { it.key() }.toSet()
    val remoteKeys = remote.map { it.key() }.toSet()
    val mergedKeys = merged.map { it.key() }.toSet()
    return QuietMerge(
        merged = merged,
        localNeedsWrite = mergedKeys != localKeys,
        remoteNeedsUpload = mergedKeys != remoteKeys,
        base = emptyMap(),
    )
}

internal fun mergeExamRecords(local: List<WinExamRecord>, remote: List<WinExamRecord>): QuietMerge<WinExamRecord> {
    val byKey = LinkedHashMap<String, WinExamRecord>()
    local.forEach { byKey[it.key()] = it }
    remote.forEach { byKey.putIfAbsent(it.key(), it) }
    val merged = byKey.values.sortedBy { it.time }.takeLast(50)
    val localKeys = local.takeLast(50).map { it.key() }.toSet()
    val remoteKeys = remote.takeLast(50).map { it.key() }.toSet()
    val mergedKeys = merged.map { it.key() }.toSet()
    return QuietMerge(
        merged = merged,
        localNeedsWrite = mergedKeys != localKeys,
        remoteNeedsUpload = mergedKeys != remoteKeys,
        base = emptyMap(),
    )
}

internal fun serializeCalendarEventsForSync(events: List<CalendarEventEntity>): ByteArray =
    serializeWindowsCalendar(events.filterNot { it.isSeedEventForSync() }.map(::calendarEventToWindows))
