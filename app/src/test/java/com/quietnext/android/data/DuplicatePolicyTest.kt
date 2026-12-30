package com.quietnext.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DuplicatePolicyTest {
    private fun doc(id: String, createdAt: Long, title: String = "相同标题") = DocumentEntity(
        id = id,
        title = title,
        content = "相同正文",
        createdAt = createdAt,
        updatedAt = createdAt,
    )

    @Test
    fun keepOldestRemovesNewerCopies() {
        val docs = listOf(doc("new", 300), doc("old", 100), doc("middle", 200))
        val removed = DuplicatePolicy.removals(docs, DuplicateKeep.OLDEST)
        assertEquals(listOf("middle", "new"), removed.map { it.id })
        assertTrue(DuplicatePolicy.removals(docs, DuplicateKeep.OLDEST).none { it.id == "old" })
    }

    @Test
    fun keepNewestRemovesOlderCopies() {
        val docs = listOf(doc("new", 300), doc("old", 100), doc("middle", 200))
        val removed = DuplicatePolicy.removals(docs, DuplicateKeep.NEWEST)
        assertEquals(listOf("old", "middle"), removed.map { it.id })
        assertTrue(DuplicatePolicy.removals(docs, DuplicateKeep.NEWEST).none { it.id == "new" })
    }

    @Test
    fun emptyOrSingleGroupRemovesNothing() {
        assertTrue(DuplicatePolicy.removals(emptyList(), DuplicateKeep.OLDEST).isEmpty())
        assertTrue(DuplicatePolicy.removals(listOf(doc("one", 1)), DuplicateKeep.NEWEST).isEmpty())
    }
}
