package com.quietnext.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class ReviewRulesTest {
    private val at = 1_800_000_000L

    @Test
    fun schedulesNewAndReviewCardsLikeDesktopFsrsShape() {
        val fresh = WinReviewCard(id = "c1", front = "Q", back = "A")
        val again = ReviewRules.schedule(fresh, 0, at)
        assertEquals("learning", again.state)
        assertEquals(60L, again.interval)
        assertEquals(at + 60, again.due)
        assertEquals(1, again.reps)
        assertEquals(2.3, again.ease, 0.0001)

        val easy = ReviewRules.schedule(fresh, 3, at)
        assertEquals("review", easy.state)
        assertEquals(4 * ReviewRules.DAY, easy.interval)
        assertEquals(2.65, easy.ease, 0.0001)

        val learned = ReviewRules.schedule(WinReviewCard(id = "c2", front = "Q", back = "A", state = "learning"), 2, at)
        assertEquals("review", learned.state)
        assertEquals(2 * ReviewRules.DAY, learned.interval)

        val review = WinReviewCard(
            id = "c3", front = "Q", back = "A", state = "review", interval = 10 * ReviewRules.DAY, ease = 2.5,
        )
        val good = ReviewRules.schedule(review, 2, at, retention = 90)
        assertEquals(25 * ReviewRules.DAY, good.interval)
        val easyReview = ReviewRules.schedule(review, 3, at, retention = 85)
        assertEquals(((10 * ReviewRules.DAY * 2.5 * 1.3).toLong() * 1.15).toLong(), easyReview.interval)
        val againReview = ReviewRules.schedule(review, 0, at)
        assertEquals("relearning", againReview.state)
        assertEquals(1, againReview.lapses)
        assertEquals(ReviewRules.DAY, againReview.interval)
    }

    @Test
    fun specificKindsAndQueueRespectDailyBudgets() {
        val single = WinReviewCard(
            id = "s", front = "1?", back = "1", kind = "single", options = listOf("1", "2"), correct = listOf(0),
        )
        assertTrue(ReviewRules.isRight(single, listOf(0)))
        assertFalse(ReviewRules.isRight(single, listOf(1)))
        assertEquals("1", ReviewRules.answerText(single))
        assertEquals("2", ReviewRules.answerText(single.copy(correct = listOf(1))))
        assertTrue(ReviewRules.isRight(single, listOf(0)))

        val now = 1_800_000_000L
        val cards = listOf(
            WinReviewCard(id = "due1", front = "D", back = "A", due = now - 10, state = "review"),
            WinReviewCard(id = "due2", front = "D2", back = "A", due = now - 5, state = "learning"),
            WinReviewCard(id = "new1", front = "N1", back = "A", created = 10),
            WinReviewCard(id = "new2", front = "N2", back = "A", created = 20),
            WinReviewCard(id = "new3", front = "N3", back = "A", created = 30),
        )
        val log = listOf(
            WinReviewLog(time = now, card = "x", rating = 2, interval = 60, wasNew = true),
        )
        val queue = ReviewRules.buildQueue(cards, log, now, newPerDay = 3, maxPerDay = 4, random = false)
        // 1 new used today -> budget 2 new + 2 due, capped by remaining daily review room (4 - 1 = 3).
        assertEquals(listOf("due1", "due2", "new1"), queue)
        assertEquals(1, ReviewRules.reviewedToday(log, now))
        assertEquals(1, ReviewRules.newToday(log, now))
        assertEquals(100, ReviewRules.retentionToday(log, now))
        assertEquals("新卡片", ReviewRules.dueLabel(cards[2], now))
        assertEquals("待复习", ReviewRules.dueLabel(cards[0], now))
        assertEquals("3 天", ReviewRules.human(3 * ReviewRules.DAY))
    }
}
