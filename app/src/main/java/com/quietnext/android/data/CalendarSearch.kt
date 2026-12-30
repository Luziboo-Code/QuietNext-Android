package com.quietnext.android.data

object CalendarSearch {
    fun filter(
        events: List<CalendarEventEntity>,
        filter: String,
        query: String,
        regex: Boolean,
        spanMonth: String? = null,
    ): Pair<List<CalendarEventEntity>, String?> {
        val q = query.trim()
        var matcher: ((CalendarEventEntity) -> Boolean)? = null
        if (q.isNotEmpty()) {
            if (regex) {
                val compiled = try {
                    Regex(q, RegexOption.IGNORE_CASE)
                } catch (e: Exception) {
                    return emptyList<CalendarEventEntity>() to (e.message ?: "无效的正则表达式")
                }
                matcher = { event ->
                    compiled.containsMatchIn(event.title) ||
                        compiled.containsMatchIn(event.details) ||
                        compiled.containsMatchIn(event.note)
                }
            } else {
                val terms = q.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
                matcher = { event ->
                    val haystack = "${event.title}\n${event.details}\n${event.note}".lowercase()
                    terms.all { haystack.contains(it) }
                }
            }
        }
        val filtered = events.filter { event ->
            val statusOk = when (filter) {
                "open" -> !event.completed
                "done" -> event.completed
                else -> true
            }
            if (!statusOk) return@filter false
            val m = matcher
            if (m != null) return@filter m(event)
            if (spanMonth != null) {
                val month = java.time.Instant.ofEpochMilli(event.startAt)
                    .atZone(java.time.ZoneId.systemDefault())
                    .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM"))
                if (month != spanMonth) return@filter false
            }
            true
        }
        return filtered to null
    }
}
