package com.quietnext.android.data

enum class DuplicateKeep {
    /** Keep the earliest copy and remove newer duplicates. */
    OLDEST,
    /** Keep the latest copy and remove older duplicates. */
    NEWEST,
}

object DuplicatePolicy {
    fun removals(docs: List<DocumentEntity>, keep: DuplicateKeep): List<DocumentEntity> {
        if (docs.size <= 1) return emptyList()
        val sorted = docs.sortedWith(compareBy<DocumentEntity> { it.createdAt }.thenBy { it.id })
        return when (keep) {
            DuplicateKeep.OLDEST -> sorted.drop(1)
            DuplicateKeep.NEWEST -> sorted.dropLast(1)
        }
    }
}
