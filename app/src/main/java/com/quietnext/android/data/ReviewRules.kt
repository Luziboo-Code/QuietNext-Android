package com.quietnext.android.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

object ReviewRules {
    const val DAY = 86_400L
    const val MINUTE = 60L

    fun schedule(card: WinReviewCard, rating: Int, at: Long, retention: Int = 90): WinReviewCard {
        val ease = if (card.ease <= 0.0) 2.5 else card.ease.coerceIn(1.3, 2.8)
        val wasReview = card.state == "review"
        var lapses = card.lapses
        val pair: Pair<Long, String> = when (card.state) {
            "new" -> when (rating) {
                0 -> MINUTE to "learning"
                1 -> 6 * MINUTE to "learning"
                2 -> 10 * MINUTE to "learning"
                else -> 4 * DAY to "review"
            }
            "learning", "relearning" -> when (rating) {
                0 -> 10 * MINUTE to "learning"
                1 -> DAY to "learning"
                2 -> 2 * DAY to "review"
                else -> 4 * DAY to "review"
            }
            "review" -> {
                val base = card.interval.coerceAtLeast(DAY)
                when (rating) {
                    0 -> {
                        lapses += 1
                        DAY to "relearning"
                    }
                    1 -> (base * 1.2).toLong() to "review"
                    2 -> (base * ease).toLong() to "review"
                    else -> (base * ease * 1.3).toLong() to "review"
                }
            }
            else -> when (rating) {
                0 -> MINUTE to "learning"
                1 -> 6 * MINUTE to "learning"
                2 -> 10 * MINUTE to "learning"
                else -> 4 * DAY to "review"
            }
        }
        val rawInterval = pair.first
        val state = pair.second
        val newEase = when (rating) {
            0 -> (ease - 0.2).coerceAtLeast(1.3)
            1 -> (ease - 0.15).coerceAtLeast(1.3)
            2 -> ease
            else -> (ease + 0.15).coerceAtMost(2.8)
        }
        val target = when (retention) {
            85 -> 1.15
            95 -> 0.8
            else -> 1.0
        }
        val adjusted = if (wasReview) (rawInterval * target).toLong() else rawInterval
        val interval = adjusted.coerceIn(MINUTE, 3650 * DAY)
        return card.copy(
            interval = interval,
            due = at + interval,
            state = state,
            reps = card.reps + 1,
            last = at,
            lapses = lapses,
            ease = newEase,
        )
    }

    fun previewInterval(card: WinReviewCard, rating: Int, at: Long, retention: Int = 90): Long =
        schedule(card, rating, at, retention).interval

    fun isRight(card: WinReviewCard, picks: List<Int>): Boolean {
        val a = picks.distinct().sorted()
        val b = card.correct.distinct().sorted()
        return b.isNotEmpty() && a == b
    }

    fun answerText(card: WinReviewCard): String =
        if (card.kind in setOf("single", "multi", "judge") && card.options.isNotEmpty()) {
            card.correct.filter { it in card.options.indices }.joinToString("、") { card.options[it] }
        } else {
            card.back
        }

    fun statusLabel(state: String): String = when (state) {
        "new" -> "新卡片"
        "learning", "relearning" -> "学习中"
        "review" -> "复习中"
        else -> state
    }

    fun kindLabel(kind: String): String = when (kind) {
        "cloze" -> "填空"
        "single" -> "单选"
        "multi" -> "多选"
        "judge" -> "判断"
        else -> "问答"
    }

    fun dueLabel(card: WinReviewCard, at: Long): String {
        if (card.state == "new") return "新卡片"
        if (card.due <= at) return "待复习"
        return "${((card.due - at + DAY - 1) / DAY).coerceAtLeast(1)} 天后"
    }

    fun human(secs: Long): String {
        val s = secs.coerceAtLeast(MINUTE)
        return when {
            s < 3600 -> "${(s / MINUTE).coerceAtLeast(1)} 分钟"
            s < DAY -> "${s / 3600} 小时"
            s < 30 * DAY -> "${s / DAY} 天"
            s < 365 * DAY -> "${s / (30 * DAY)} 个月"
            else -> "${s / (365 * DAY)} 年"
        }
    }

    fun sortCards(cards: List<WinReviewCard>, at: Long, filter: String): List<WinReviewCard> {
        val filtered = cards.filter { c ->
            when (filter) {
                "due" -> c.state != "new" && c.due <= at
                "new" -> c.state == "new"
                else -> true
            }
        }
        return filtered.sortedWith(compareBy({ it.state == "new" }, { it.due }, { it.front }))
    }

    fun isDue(card: WinReviewCard, at: Long): Boolean = card.state != "new" && card.due <= at

    fun dayStart(secs: Long): Long {
        val zone = ZoneId.systemDefault()
        val date = Instant.ofEpochSecond(secs.coerceAtLeast(0)).atZone(zone).toLocalDate()
        return LocalDate.of(date.year, date.month, date.dayOfMonth).atStartOfDay(zone).toEpochSecond()
    }

    fun reviewedToday(log: List<WinReviewLog>, at: Long): Int {
        val start = dayStart(at)
        return log.count { it.time >= start }
    }

    fun newToday(log: List<WinReviewLog>, at: Long): Int {
        val start = dayStart(at)
        return log.count { it.time >= start && it.wasNew }
    }

    fun retentionToday(log: List<WinReviewLog>, at: Long): Int? {
        val start = dayStart(at)
        val today = log.filter { it.time >= start }
        if (today.isEmpty()) return null
        return today.count { it.rating >= 2 } * 100 / today.size
    }

    fun buildQueue(
        cards: List<WinReviewCard>,
        log: List<WinReviewLog>,
        at: Long,
        newPerDay: Int,
        maxPerDay: Int,
        random: Boolean,
    ): List<String> {
        val newBudget = (newPerDay - newToday(log, at)).coerceAtLeast(0)
        val reviewRoom = (maxPerDay - reviewedToday(log, at)).coerceAtLeast(0)
        val due = cards.filter { it.state != "new" && it.due <= at }.sortedBy { it.due }
        val fresh = cards.filter { it.state == "new" }.sortedBy { it.created }
        val queue = (due.map { it.id } + fresh.take(newBudget).map { it.id }).take(reviewRoom).toMutableList()
        if (random && queue.size > 1) {
            val rnd = java.util.Random(System.currentTimeMillis() xor (queue.size.toLong() shl 17))
            for (i in queue.size - 1 downTo 1) {
                val j = rnd.nextInt(i + 1)
                val tmp = queue[i]
                queue[i] = queue[j]
                queue[j] = tmp
            }
        }
        return queue
    }
}
