package com.quietnext.android.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface FolderDao {
    @Query("SELECT * FROM folders ORDER BY sortOrder ASC, name COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folders ORDER BY sortOrder ASC, name COLLATE NOCASE ASC")
    suspend fun getAll(): List<FolderEntity>

    @Query("SELECT * FROM folders WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): FolderEntity?

    @Upsert
    suspend fun upsert(folder: FolderEntity)

    @Upsert
    suspend fun upsertAll(folders: List<FolderEntity>)

    @Query("DELETE FROM folders WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM folders")
    suspend fun clear()
}

@Dao
interface DocumentDao {
    @Query("SELECT * FROM documents WHERE deletedAt IS NULL ORDER BY pinned DESC, sortOrder ASC, updatedAt DESC")
    fun observeActive(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun observeTrash(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE id = :id LIMIT 1")
    fun observeById(id: String): Flow<DocumentEntity?>

    @Query("SELECT * FROM documents WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): DocumentEntity?

    @Query("SELECT * FROM documents WHERE deletedAt IS NULL ORDER BY pinned DESC, sortOrder ASC, updatedAt DESC")
    suspend fun getActive(): List<DocumentEntity>

    @Query("SELECT * FROM documents WHERE deletedAt IS NOT NULL")
    suspend fun getTrash(): List<DocumentEntity>

    @Query("SELECT * FROM documents WHERE kind = :kind AND deletedAt IS NULL ORDER BY updatedAt DESC")
    fun observeByKind(kind: String): Flow<List<DocumentEntity>>

    @Query(
        "SELECT * FROM documents WHERE deletedAt IS NULL AND " +
            "(title LIKE '%' || :query || '%' ESCAPE '\\' OR content LIKE '%' || :query || '%' ESCAPE '\\' " +
            "OR excerpt LIKE '%' || :query || '%' ESCAPE '\\') ORDER BY updatedAt DESC",
    )
    suspend fun search(query: String): List<DocumentEntity>

    @Upsert
    suspend fun upsert(document: DocumentEntity)

    @Upsert
    suspend fun upsertAll(documents: List<DocumentEntity>)

    @Query("DELETE FROM documents WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM documents")
    suspend fun clear()

    @Query("SELECT COUNT(*) FROM documents WHERE deletedAt IS NULL")
    suspend fun countActive(): Int
}

@Dao
interface CommentDao {
    @Query("SELECT * FROM comments WHERE documentId = :documentId ORDER BY createdAt ASC")
    fun observeForDocument(documentId: String): Flow<List<CommentEntity>>

    @Query("SELECT * FROM comments WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): CommentEntity?

    @Upsert
    suspend fun upsert(comment: CommentEntity)

    @Upsert
    suspend fun upsertAll(comments: List<CommentEntity>)

    @Query("DELETE FROM comments WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM comments WHERE documentId = :documentId")
    suspend fun deleteForDocument(documentId: String)

    @Query("DELETE FROM comments")
    suspend fun clear()

    @Query("SELECT * FROM comments")
    suspend fun getAll(): List<CommentEntity>
}

@Dao
interface VersionDao {
    @Query("SELECT * FROM versions WHERE documentId = :documentId ORDER BY createdAt DESC")
    fun observeForDocument(documentId: String): Flow<List<VersionEntity>>

    @Query("SELECT * FROM versions WHERE documentId = :documentId ORDER BY createdAt DESC")
    suspend fun getForDocument(documentId: String): List<VersionEntity>

    @Query("SELECT * FROM versions WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): VersionEntity?

    @Upsert
    suspend fun upsert(version: VersionEntity)

    @Upsert
    suspend fun upsertAll(versions: List<VersionEntity>)

    @Query("DELETE FROM versions WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM versions WHERE documentId = :documentId")
    suspend fun deleteForDocument(documentId: String)

    @Query("DELETE FROM versions")
    suspend fun clear()

    @Query("SELECT * FROM versions")
    suspend fun getAll(): List<VersionEntity>
}

@Dao
interface EventDao {
    @Query("SELECT * FROM events ORDER BY startAt ASC")
    fun observeAll(): Flow<List<CalendarEventEntity>>

    @Query("SELECT * FROM events ORDER BY startAt ASC")
    suspend fun getAll(): List<CalendarEventEntity>

    @Query("SELECT * FROM events WHERE reminderAt IS NOT NULL AND completed = 0 ORDER BY reminderAt ASC")
    suspend fun getPendingReminders(): List<CalendarEventEntity>

    @Query("SELECT * FROM events WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): CalendarEventEntity?

    @Upsert
    suspend fun upsert(event: CalendarEventEntity)

    @Upsert
    suspend fun upsertAll(events: List<CalendarEventEntity>)

    @Query("DELETE FROM events WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM events")
    suspend fun clear()
}

@Dao
interface TemplateDao {
    @Query("SELECT * FROM templates ORDER BY name COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<TemplateEntity>>

    @Query("SELECT * FROM templates ORDER BY updatedAt DESC")
    suspend fun getAll(): List<TemplateEntity>

    @Upsert
    suspend fun upsert(template: TemplateEntity)

    @Upsert
    suspend fun upsertAll(templates: List<TemplateEntity>)

    @Query("DELETE FROM templates WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM templates")
    suspend fun clear()
}

@Dao
interface AiMessageDao {
    @Query("SELECT * FROM ai_messages WHERE documentId = :documentId ORDER BY createdAt ASC")
    fun observeForDocument(documentId: String?): Flow<List<AiMessageEntity>>

    @Query("SELECT * FROM ai_messages ORDER BY createdAt ASC")
    suspend fun getAll(): List<AiMessageEntity>

    @Upsert
    suspend fun upsert(message: AiMessageEntity)

    @Upsert
    suspend fun upsertAll(messages: List<AiMessageEntity>)

    @Query("DELETE FROM ai_messages WHERE documentId = :documentId")
    suspend fun deleteForDocument(documentId: String?)

    @Query("DELETE FROM ai_messages")
    suspend fun clear()
}

@Database(
    entities = [
        FolderEntity::class,
        DocumentEntity::class,
        CommentEntity::class,
        VersionEntity::class,
        CalendarEventEntity::class,
        TemplateEntity::class,
        AiMessageEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun folderDao(): FolderDao
    abstract fun documentDao(): DocumentDao
    abstract fun commentDao(): CommentDao
    abstract fun versionDao(): VersionDao
    abstract fun eventDao(): EventDao
    abstract fun templateDao(): TemplateDao
    abstract fun aiMessageDao(): AiMessageDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE events ADD COLUMN details TEXT NOT NULL DEFAULT ''")
            }
        }
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE documents ADD COLUMN epubChapter INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE documents ADD COLUMN epubStart INTEGER NOT NULL DEFAULT 0")
            }
        }
    }
}
