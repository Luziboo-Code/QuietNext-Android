package com.quietnext.android.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object DocKind {
    const val DOC = "DOC"
    const val MARKDOWN = "MARKDOWN"
    const val TABLE = "TABLE"
    const val BOARD = "BOARD"
    const val EPUB = "EPUB"
}

@Entity(tableName = "folders", indices = [Index("parentId")])
data class FolderEntity(
    @PrimaryKey val id: String,
    val name: String,
    val parentId: String? = null,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
    val locked: Boolean = false,
    val lockVerifier: String? = null,
)

@Entity(
    tableName = "documents",
    indices = [Index("folderId"), Index("parentId"), Index("kind"), Index("updatedAt")],
)
data class DocumentEntity(
    @PrimaryKey val id: String,
    val title: String,
    val folderId: String? = null,
    val parentId: String? = null,
    val kind: String = DocKind.DOC,
    val content: String = "",
    val icon: String = "",
    val cover: String = "",
    val favorite: Boolean = false,
    val pinned: Boolean = false,
    val rating: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
    val lastOpenedAt: Long = 0L,
    val deletedAt: Long? = null,
    val encrypted: Boolean = false,
    val sourceFormat: String = "markdown",
    val sortOrder: Int = 0,
    val excerpt: String = "",
    val wordCount: Int = 0,
    val reminderAt: Long? = null,
    val epubChapter: Long = 0L,
    val epubStart: Long = 0L,
)

@Entity(tableName = "comments", indices = [Index("documentId")])
data class CommentEntity(
    @PrimaryKey val id: String,
    val documentId: String,
    val quote: String,
    val body: String,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "versions", indices = [Index("documentId")])
data class VersionEntity(
    @PrimaryKey val id: String,
    val documentId: String,
    val title: String,
    val content: String,
    val label: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "events", indices = [Index("startAt"), Index("documentId")])
data class CalendarEventEntity(
    @PrimaryKey val id: String,
    val title: String,
    val note: String = "",
    val startAt: Long,
    val endAt: Long? = null,
    val allDay: Boolean = false,
    val reminderAt: Long? = null,
    val documentId: String? = null,
    val color: String = "blue",
    val completed: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val details: String = "",
)

@Entity(tableName = "templates")
data class TemplateEntity(
    @PrimaryKey val id: String,
    val name: String,
    val content: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
)

@Entity(tableName = "ai_messages", indices = [Index("documentId")])
data class AiMessageEntity(
    @PrimaryKey val id: String,
    val documentId: String?,
    val role: String,
    val content: String,
    val createdAt: Long = System.currentTimeMillis(),
)

data class AssetInfo(
    val relativeName: String,
    val originalName: String,
    val mimeType: String,
    val size: Long,
)

data class SearchHit(
    val document: DocumentEntity,
    val snippet: String,
    val matchStart: Int,
    val matchEnd: Int,
)
