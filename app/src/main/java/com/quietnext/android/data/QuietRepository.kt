package com.quietnext.android.data

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.quietnext.android.reminder.ReminderScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID
import kotlin.random.Random

data class DuplicateGroup(val title: String, val docs: List<DocumentEntity>)

data class DailyCard(
    val kind: String,
    val sentence: String? = null,
    val articleTitle: String? = null,
    val documentId: String? = null,
    val paragraph: String? = null,
)

internal fun shouldRunInitialSeed(
    alreadySeeded: Boolean,
    hasExistingData: Boolean,
    welcomeSeen: Boolean,
): Boolean = !alreadySeeded && !hasExistingData && !welcomeSeen

class QuietRepository(
    private val context: Context,
    val database: AppDatabase,
    val paths: AppPaths,
    val settingsStore: SettingsStore,
) {
    private val folderDao get() = database.folderDao()
    private val documentDao get() = database.documentDao()
    private val commentDao get() = database.commentDao()
    private val versionDao get() = database.versionDao()
    private val eventDao get() = database.eventDao()
    private val templateDao get() = database.templateDao()
    private val aiMessageDao get() = database.aiMessageDao()

    val folders: Flow<List<FolderEntity>> = folderDao.observeAll()
    val activeDocuments: Flow<List<DocumentEntity>> = documentDao.observeActive()
    val trashDocuments: Flow<List<DocumentEntity>> = documentDao.observeTrash()
    val events: Flow<List<CalendarEventEntity>> = eventDao.observeAll()
    val templates: Flow<List<TemplateEntity>> = templateDao.observeAll()

    fun observeDocument(id: String): Flow<DocumentEntity?> = documentDao.observeById(id)
    fun observeComments(documentId: String): Flow<List<CommentEntity>> = commentDao.observeForDocument(documentId)
    fun observeVersions(documentId: String): Flow<List<VersionEntity>> = versionDao.observeForDocument(documentId)
    fun observeAiMessages(documentId: String?): Flow<List<AiMessageEntity>> = aiMessageDao.observeForDocument(documentId)

    fun newId(): String = UUID.randomUUID().toString()

    private fun now(): Long = System.currentTimeMillis()

    private fun prepareDocument(doc: DocumentEntity, timestamp: Long): DocumentEntity {
        val isText = doc.kind == DocKind.DOC || doc.kind == DocKind.MARKDOWN
        return when {
            isText && !doc.encrypted -> doc.copy(
                updatedAt = timestamp,
                excerpt = MarkdownParser.excerpt(doc.content),
                wordCount = MarkdownParser.wordCount(doc.content),
            )
            isText && doc.encrypted -> doc.copy(updatedAt = timestamp, excerpt = "", wordCount = 0)
            else -> doc.copy(updatedAt = timestamp, excerpt = "", wordCount = 0)
        }
    }

    // ---------------------------------------------------------------------
    // Seeding
    // ---------------------------------------------------------------------

    suspend fun seedIfNeeded() = withContext(Dispatchers.IO) {
        val settings = settingsStore.settings.value
        if (settings.initialSeedDone) return@withContext
        val hasExistingData =
            folderDao.getAll().isNotEmpty() ||
                documentDao.getActive().isNotEmpty() ||
                documentDao.getTrash().isNotEmpty() ||
                templateDao.getAll().isNotEmpty() ||
                eventDao.getAll().isNotEmpty()
        if (!shouldRunInitialSeed(settings.initialSeedDone, hasExistingData, settings.welcomeSeen)) {
            settingsStore.update { it.copy(initialSeedDone = true) }
            return@withContext
        }
        val timestamp = now()
        val writingFolder = FolderEntity("folder_writing", "写作与格式", null, 0, timestamp, timestamp)
        val exampleFolder = FolderEntity("folder_examples", "示例", null, 1, timestamp, timestamp)

        val welcome = DocumentEntity(
            id = "doc_welcome",
            title = "欢迎使用 QuietNext",
            folderId = null,
            kind = DocKind.DOC,
            icon = "👋",
            cover = "blue",
            pinned = true,
            favorite = true,
            rating = 5,
            createdAt = timestamp,
            updatedAt = timestamp,
            excerpt = MarkdownParser.excerpt(WELCOME_GUIDE),
            wordCount = MarkdownParser.wordCount(WELCOME_GUIDE),
        ).copy(content = WELCOME_GUIDE)

        val writing = DocumentEntity(
            id = "doc_writing",
            title = "写作：文本、标题与段落",
            folderId = writingFolder.id,
            kind = DocKind.DOC,
            icon = "✍️",
            createdAt = timestamp + 1,
            updatedAt = timestamp + 1,
        ).copy(content = WRITING_GUIDE)

        val organize = DocumentEntity(
            id = "doc_organize",
            title = "组织与查找",
            folderId = writingFolder.id,
            kind = DocKind.MARKDOWN,
            icon = "🗂️",
            createdAt = timestamp + 2,
            updatedAt = timestamp + 2,
        ).copy(content = ORGANIZE_GUIDE)

        val tableModel = seedTableModel()
        val table = DocumentEntity(
            id = "doc_table_demo",
            title = tableModel.title,
            folderId = exampleFolder.id,
            kind = DocKind.TABLE,
            icon = "▦",
            cover = "teal",
            createdAt = timestamp + 3,
            updatedAt = timestamp + 3,
            content = TableCodec.encode(tableModel),
        )

        val boardModel = seedBoardModel()
        val board = DocumentEntity(
            id = "doc_board_demo",
            title = "画板示例：蓝图",
            folderId = exampleFolder.id,
            kind = DocKind.BOARD,
            icon = "✏️",
            cover = "indigo",
            createdAt = timestamp + 4,
            updatedAt = timestamp + 4,
            content = BoardCodec.encode(boardModel),
        )

        val templates = listOf(
            TemplateEntity(
                id = "tpl_meeting",
                name = "会议纪要",
                content = "# {{title}} · 会议纪要\n\n- 日期：{{date}} {{time}}（{{weekday}}）\n- 参会人：\n\n## 议题\n\n## 结论\n\n- [ ] 待办事项\n",
                createdAt = timestamp,
                updatedAt = timestamp,
            ),
            TemplateEntity(
                id = "tpl_review",
                name = "每周回顾",
                content = "# {{title}}\n\n## 本周完成\n\n- [ ] \n\n## 遇到的阻碍\n\n## 下周重点\n\n- [ ] \n",
                createdAt = timestamp + 1,
                updatedAt = timestamp + 1,
            ),
            TemplateEntity(
                id = "tpl_reading",
                name = "阅读笔记",
                content = "# {{title}}\n\n> 书名 / 作者\n\n## 核心观点\n\n## 摘录\n\n> \n\n## 我的思考\n\n",
                createdAt = timestamp + 2,
                updatedAt = timestamp + 2,
            ),
        )

        val sampleEvent = CalendarEventEntity(
            id = "event_welcome",
            title = "试试创建一条日历提醒",
            note = "在日历页点击 +，为活动设置日期与提醒时间。",
            startAt = LocalDate.now().atTime(9, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(),
            color = "blue",
        )

        database.withTransaction {
            folderDao.upsertAll(listOf(writingFolder, exampleFolder))
            documentDao.upsertAll(listOf(welcome, writing, organize, table, board))
            templateDao.upsertAll(templates)
            if (eventDao.getAll().isEmpty()) eventDao.upsert(sampleEvent)
        }
        settingsStore.update { it.copy(initialSeedDone = true) }
    }

    private fun seedTableModel(): MultiTableModel {
        val fields = listOf(
            TableField("f_name", "书名", FieldType.TEXT),
            TableField(
                "f_status",
                "阅读状态",
                FieldType.SELECT,
                listOf(
                    SelectOption("status_todo", "待读", 0),
                    SelectOption("status_doing", "在读", 1),
                    SelectOption("status_done", "已读", 2),
                ),
            ),
            TableField("f_date", "开始日期", FieldType.DATE),
            TableField("f_rating", "评分", FieldType.RATING),
            TableField("f_person", "推荐人", FieldType.PERSON),
            TableField("f_done", "完成", FieldType.CHECKBOX),
        )
        val records = listOf(
            TableRecord(
                "row_1",
                mapOf("f_name" to "设计中的设计", "f_status" to "status_doing", "f_date" to LocalDate.now().minusDays(3).toString(), "f_rating" to "4", "f_person" to "我", "f_done" to "false"),
                colorIndex = 0,
            ),
            TableRecord(
                "row_2",
                mapOf("f_name" to "卡片笔记写作法", "f_status" to "status_done", "f_date" to LocalDate.now().minusDays(20).toString(), "f_rating" to "5", "f_person" to "小周", "f_done" to "true"),
                colorIndex = 2,
            ),
            TableRecord(
                "row_3",
                mapOf("f_name" to "思考，快与慢", "f_status" to "status_todo", "f_date" to LocalDate.now().plusDays(2).toString(), "f_rating" to "0", "f_person" to "我", "f_done" to "false"),
                colorIndex = -1,
            ),
            TableRecord(
                "row_4",
                mapOf("f_name" to "深入理解计算机系统", "f_status" to "status_doing", "f_date" to LocalDate.now().minusDays(7).toString(), "f_rating" to "5", "f_person" to "阿林", "f_done" to "false"),
                colorIndex = 1,
            ),
        )
        return MultiTableModel(
            title = "阅读清单（多维表格）",
            fields = fields,
            records = records,
            view = "table",
            kanbanFieldId = "f_status",
            timelineStartFieldId = "f_date",
            filters = emptyList(),
            sorts = emptyList(),
        )
    }

    private fun seedBoardModel(): BoardModel {
        val title = BoardElement(
            id = "board_title",
            type = BoardElementType.TEXT,
            x = 40f,
            y = 24f,
            width = 420f,
            height = 54f,
            text = "QuietNext 画板：本地视觉思考",
            fontSize = 30f,
            strokeColor = 0xFF1F2329.toInt(),
        )
        val section = BoardElement(
            id = "board_section",
            type = BoardElementType.SECTION,
            x = 24f,
            y = 96f,
            width = 660f,
            height = 360f,
            text = "第一步 · 收集想法",
            strokeColor = 0xFF7A84FF.toInt(),
            backgroundColor = 0x107A84FF,
            strokeWidth = 1.5f,
        )
        val sticky1 = BoardElement(
            id = "board_sticky_1",
            type = BoardElementType.STICKY,
            x = 72f,
            y = 156f,
            width = 170f,
            height = 150f,
            text = "所有内容保存在本机\n离线也能使用",
            backgroundColor = 0xFFFFE27A.toInt(),
            strokeColor = 0xFFED6D0C.toInt(),
            fontSize = 18f,
            isSticky = true,
        )
        val sticky2 = BoardElement(
            id = "board_sticky_2",
            type = BoardElementType.STICKY,
            x = 300f,
            y = 210f,
            width = 170f,
            height = 130f,
            text = "双击文字工具即可添加说明",
            backgroundColor = 0xFF9EC5FB.toInt(),
            strokeColor = 0xFF336DF4.toInt(),
            fontSize = 18f,
            isSticky = true,
        )
        val rect = BoardElement(
            id = "board_rect",
            type = BoardElementType.RECTANGLE,
            x = 510f,
            y = 170f,
            width = 130f,
            height = 90f,
            text = "多维表格",
            strokeColor = 0xFF2DBEAB.toInt(),
            backgroundColor = 0xFFD8F2EE.toInt(),
            fontSize = 20f,
        )
        val arrow = BoardElement(
            id = "board_arrow",
            type = BoardElementType.ARROW,
            x = 242f,
            y = 231f,
            width = 58f,
            height = 0f,
            points = listOf(0f, 0f, 58f, 0f),
            strokeColor = 0xFF1F2329.toInt(),
            strokeWidth = 2.5f,
        )
        val note = BoardElement(
            id = "board_note",
            type = BoardElementType.TEXT,
            x = 300f,
            y = 372f,
            width = 340f,
            height = 52f,
            text = "拖动工具移动元素，双指缩放和拖动画布",
            fontSize = 17f,
            strokeColor = 0xFF646A73.toInt(),
        )
        return BoardModel(
            elements = listOf(title, section, sticky1, arrow, sticky2, rect, note),
            viewBackgroundColor = 0xFFFFFEFC.toInt(),
            zoom = 1f,
        )
    }

    // ---------------------------------------------------------------------
    // Documents and folders
    // ---------------------------------------------------------------------

    suspend fun createDocument(
        kind: String = DocKind.DOC,
        folderId: String? = null,
        parentId: String? = null,
        title: String = "未命名文档",
        content: String? = null,
        icon: String = "",
    ): DocumentEntity = withContext(Dispatchers.IO) {
        val timestamp = now()
        val id = newId()
        val initialContent = content ?: when (kind) {
            DocKind.TABLE -> TableCodec.encode(TableCodec.newTableModel(title))
            DocKind.BOARD -> BoardCodec.encode(seedBoardModel().copy(elements = emptyList()))
            else -> ""
        }
        val siblings = documentDao.getActive().filter { it.folderId == folderId && it.parentId == parentId }
        val sortOrder = (siblings.maxOfOrNull { it.sortOrder } ?: -1) + 1
        val base = DocumentEntity(
            id = id,
            title = title.ifBlank { "未命名文档" },
            folderId = folderId,
            parentId = parentId,
            kind = kind,
            content = initialContent,
            icon = icon,
            createdAt = timestamp,
            updatedAt = timestamp,
            lastOpenedAt = timestamp,
            sortOrder = sortOrder,
        )
        val doc = prepareDocument(base, timestamp)
        documentDao.upsert(doc)
        doc
    }

    suspend fun createFolder(name: String, parentId: String? = null): FolderEntity = withContext(Dispatchers.IO) {
        val timestamp = now()
        val siblings = folderDao.getAll().filter { it.parentId == parentId }
        val folder = FolderEntity(
            id = newId(),
            name = name.ifBlank { "新建文件夹" },
            parentId = parentId,
            sortOrder = (siblings.maxOfOrNull { it.sortOrder } ?: -1) + 1,
            createdAt = timestamp,
            updatedAt = timestamp,
        )
        folderDao.upsert(folder)
        folder
    }

    suspend fun saveDocument(document: DocumentEntity, snapshot: Boolean = true): DocumentEntity = withContext(Dispatchers.IO) {
        val timestamp = now()
        val previous = documentDao.getById(document.id)
        val prepared = prepareDocument(document, timestamp)
        if (snapshot && previous != null && !previous.content.isBlank() &&
            (previous.content != prepared.content || previous.title != prepared.title)
        ) {
            maybeAutoSnapshot(previous, timestamp)
        }
        documentDao.upsert(prepared)
        prepared
    }

    suspend fun saveContent(id: String, title: String, content: String): DocumentEntity? = withContext(Dispatchers.IO) {
        val current = documentDao.getById(id) ?: return@withContext null
        saveDocument(current.copy(title = title.ifBlank { "未命名文档" }, content = content), snapshot = true)
    }

    suspend fun updateDocumentMetadata(id: String, transform: (DocumentEntity) -> DocumentEntity): DocumentEntity? = withContext(Dispatchers.IO) {
        val current = documentDao.getById(id) ?: return@withContext null
        val updated = transform(current).copy(updatedAt = now())
        documentDao.upsert(updated)
        updated
    }

    suspend fun markOpened(id: String) = withContext(Dispatchers.IO) {
        val current = documentDao.getById(id) ?: return@withContext
        documentDao.upsert(current.copy(lastOpenedAt = now()))
    }

    suspend fun updateEpubProgress(id: String, chapter: Long, start: Long) = withContext(Dispatchers.IO) {
        val current = documentDao.getById(id) ?: return@withContext
        if (current.kind != DocKind.EPUB) return@withContext
        if (current.epubChapter == chapter && current.epubStart == start) return@withContext
        documentDao.upsert(current.copy(epubChapter = chapter, epubStart = start))
    }

    fun epubFile(id: String): File {
        if (id.isBlank() || id.contains('/') || id.contains('\\') || id.contains("..")) {
            throw IllegalArgumentException("非法 EPUB 标识")
        }
        paths.epubs.mkdirs()
        return File(paths.epubs, "$id.epub")
    }

    fun readEpubBytes(id: String): ByteArray? {
        val file = epubFile(id)
        return if (file.isFile) file.readBytes() else null
    }

    fun saveEpubBytes(id: String, bytes: ByteArray) {
        val target = epubFile(id)
        val tmp = File(target.parentFile, ".${target.name}.tmp")
        tmp.writeBytes(bytes)
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    }

    suspend fun importEpubFromUri(uri: Uri): DocumentEntity = withContext(Dispatchers.IO) {
        val fileName = paths.queryDisplayName(uri) ?: "EPUB.epub"
        val title = ImportUtils.baseName(fileName).ifBlank { "EPUB" }
        val doc = createDocument(kind = DocKind.EPUB, folderId = null, parentId = null, title = title, content = "")
        val target = epubFile(doc.id)
        val tmp = File(target.parentFile, ".${target.name}.tmp")
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                tmp.outputStream().use { output -> input.copyTo(output) }
            } ?: throw IllegalStateException("无法读取 EPUB 文件")
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            val updated = doc.copy(sourceFormat = "epub")
            documentDao.upsert(updated)
            updated
        } catch (error: Throwable) {
            runCatching { tmp.delete() }
            runCatching { target.delete() }
            runCatching { documentDao.deleteById(doc.id) }
            throw error
        }
    }

    suspend fun setFavorite(id: String, favorite: Boolean) = updateDocumentMetadata(id) { it.copy(favorite = favorite) }
    suspend fun setPinned(id: String, pinned: Boolean) = updateDocumentMetadata(id) { it.copy(pinned = pinned) }
    suspend fun setRating(id: String, rating: Int) = updateDocumentMetadata(id) { it.copy(rating = rating.coerceIn(0, 5)) }
    suspend fun setIconAndCover(id: String, icon: String, cover: String) = updateDocumentMetadata(id) { it.copy(icon = icon, cover = cover) }

    suspend fun renameFolder(id: String, name: String) = withContext(Dispatchers.IO) {
        val folder = folderDao.getById(id) ?: return@withContext
        folderDao.upsert(folder.copy(name = name.ifBlank { "未命名文件夹" }, updatedAt = now()))
    }

    suspend fun moveFolder(id: String, newParentId: String?) = withContext(Dispatchers.IO) {
        val folder = folderDao.getById(id) ?: return@withContext
        if (newParentId != null) {
            if (newParentId == id) throw IllegalArgumentException("不能移动到自身")
            val all = folderDao.getAll()
            val descendants = collectFolderDescendants(all, id)
            if (newParentId in descendants) throw IllegalArgumentException("不能移动到子文件夹")
        }
        folderDao.upsert(folder.copy(parentId = newParentId, updatedAt = now()))
    }

    suspend fun moveDocument(id: String, folderId: String?, parentId: String? = null) = withContext(Dispatchers.IO) {
        val doc = documentDao.getById(id) ?: return@withContext
        if (parentId != null) {
            if (parentId == id) throw IllegalArgumentException("不能作为自己的子文档")
            val all = documentDao.getActive().associateBy { it.id }
            var cursor: String? = parentId
            val seen = mutableSetOf<String>()
            while (cursor != null && seen.add(cursor)) {
                if (cursor == id) throw IllegalArgumentException("不能移动到子文档")
                cursor = all[cursor]?.parentId
            }
        }
        if (folderId != null && folderDao.getById(folderId) == null) throw IllegalArgumentException("目标文件夹不存在")
        documentDao.upsert(doc.copy(folderId = folderId, parentId = parentId, updatedAt = now()))
    }

    suspend fun moveDocumentOrder(id: String, up: Boolean) = withContext(Dispatchers.IO) {
        val doc = documentDao.getById(id) ?: return@withContext
        val siblings = documentDao.getActive()
            .filter { it.folderId == doc.folderId && it.parentId == doc.parentId && !it.pinned }
            .sortedWith(compareBy<DocumentEntity> { it.sortOrder }.thenBy { it.id })
        val index = siblings.indexOfFirst { it.id == id }
        if (index < 0) return@withContext
        val target = if (up) index - 1 else index + 1
        if (target !in siblings.indices) return@withContext
        val reordered = siblings.toMutableList()
        val temp = reordered[index]
        reordered[index] = reordered[target]
        reordered[target] = temp
        database.withTransaction {
            reordered.forEachIndexed { order, item -> documentDao.upsert(item.copy(sortOrder = order)) }
        }
    }

    suspend fun moveFolderOrder(id: String, up: Boolean) = withContext(Dispatchers.IO) {
        val folder = folderDao.getById(id) ?: return@withContext
        val siblings = folderDao.getAll()
            .filter { it.parentId == folder.parentId }
            .sortedWith(compareBy<FolderEntity> { it.sortOrder }.thenBy { it.id })
        val index = siblings.indexOfFirst { it.id == id }
        if (index < 0) return@withContext
        val target = if (up) index - 1 else index + 1
        if (target !in siblings.indices) return@withContext
        val reordered = siblings.toMutableList()
        val temp = reordered[index]
        reordered[index] = reordered[target]
        reordered[target] = temp
        database.withTransaction {
            reordered.forEachIndexed { order, item -> folderDao.upsert(item.copy(sortOrder = order)) }
        }
    }

    suspend fun duplicateDocument(id: String): DocumentEntity? = withContext(Dispatchers.IO) {
        val doc = documentDao.getById(id) ?: return@withContext null
        val timestamp = now()
        val siblingDocs = documentDao.getActive().filter { it.folderId == doc.folderId && it.parentId == doc.parentId }
        val copy = doc.copy(
            id = newId(),
            title = (doc.title.ifBlank { "未命名文档" }) + " 副本",
            favorite = false,
            pinned = false,
            rating = 0,
            deletedAt = null,
            createdAt = timestamp,
            updatedAt = timestamp,
            lastOpenedAt = timestamp,
            sortOrder = (siblingDocs.maxOfOrNull { it.sortOrder } ?: -1) + 1,
        )
        documentDao.upsert(copy)
        copy
    }

    suspend fun trashDocument(id: String) = withContext(Dispatchers.IO) {
        val all = documentDao.getActive()
        val ids = collectDocumentTreeIds(all, id)
        if (ids.isEmpty()) return@withContext
        val timestamp = now()
        val toTrash = all.filter { it.id in ids }.map { it.copy(deletedAt = timestamp) }
        documentDao.upsertAll(toTrash)
    }

    suspend fun restoreDocument(id: String) = withContext(Dispatchers.IO) {
        val doc = documentDao.getById(id) ?: return@withContext
        val folder = doc.folderId?.let { folderDao.getById(it) }
        val safeFolderId = if (folder != null && !folder.locked) folder.id else null
        val parent = doc.parentId?.let { documentDao.getById(it) }
        val safeParentId = if (parent != null && parent.deletedAt == null) parent.id else null
        documentDao.upsert(doc.copy(deletedAt = null, folderId = safeFolderId, parentId = safeParentId, updatedAt = now()))
    }

    suspend fun permanentlyDeleteDocument(id: String) = withContext(Dispatchers.IO) {
        val all = documentDao.getTrash() + documentDao.getActive()
        val ids = collectDocumentTreeIds(all, id)
        database.withTransaction {
            for (docId in ids) {
                commentDao.deleteForDocument(docId)
                versionDao.deleteForDocument(docId)
                aiMessageDao.deleteForDocument(docId)
                documentDao.deleteById(docId)
            }
        }
        ids.forEach { docId -> runCatching { epubFile(docId).delete() } }
    }

    suspend fun emptyTrash() = withContext(Dispatchers.IO) {
        val trash = documentDao.getTrash()
        database.withTransaction {
            for (doc in trash) {
                commentDao.deleteForDocument(doc.id)
                versionDao.deleteForDocument(doc.id)
                aiMessageDao.deleteForDocument(doc.id)
                documentDao.deleteById(doc.id)
            }
        }
        trash.forEach { doc -> runCatching { epubFile(doc.id).delete() } }
    }

    suspend fun deleteFolder(id: String) = withContext(Dispatchers.IO) {
        val allFolders = folderDao.getAll()
        val folderIds = collectFolderDescendants(allFolders, id)
        if (folderIds.isEmpty()) return@withContext
        val docs = documentDao.getActive().filter { it.folderId in folderIds }
        val timestamp = now()
        database.withTransaction {
            if (docs.isNotEmpty()) {
                documentDao.upsertAll(docs.map { it.copy(deletedAt = timestamp) })
            }
            folderIds.forEach { folderDao.deleteById(it) }
        }
    }

    fun collectFolderDescendants(all: List<FolderEntity>, rootId: String): Set<String> {
        val childrenByParent = all.groupBy { it.parentId }
        val result = mutableSetOf<String>()
        val queue = ArrayDeque<String>()
        queue.add(rootId)
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            if (!result.add(current)) continue
            childrenByParent[current].orEmpty().forEach { queue.add(it.id) }
        }
        return result
    }

    private fun collectDocumentTreeIds(all: List<DocumentEntity>, rootId: String): Set<String> {
        val byParent = all.groupBy { it.parentId }
        val result = mutableSetOf<String>()
        val queue = ArrayDeque<String>()
        queue.add(rootId)
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            if (!result.add(current)) continue
            byParent[current].orEmpty().forEach { queue.add(it.id) }
        }
        return result
    }

    // ---------------------------------------------------------------------
    // Search, duplicates, random, daily
    // ---------------------------------------------------------------------

    suspend fun search(query: String): List<SearchHit> = withContext(Dispatchers.IO) {
        val raw = query.trim()
        if (raw.isEmpty()) return@withContext emptyList()
        val escaped = raw.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        val docs = documentDao.search(escaped)
        docs.map { doc ->
            val display = when {
                doc.encrypted -> "🔒 已加密内容"
                doc.kind == DocKind.TABLE -> "多维表格 · ${doc.title}"
                doc.kind == DocKind.BOARD -> "画板 · ${doc.title}"
                else -> MarkdownParser.plainText(doc.content).replace(Regex("\\s+"), " ").trim()
            }
            val lower = display.lowercase(Locale.getDefault())
            val queryLower = raw.lowercase(Locale.getDefault())
            val index = lower.indexOf(queryLower)
            val start = if (index >= 0) index else 0
            val snippetStart = (start - 36).coerceAtLeast(0)
            val snippetEnd = (start + raw.length + 80).coerceAtMost(display.length)
            val prefix = if (snippetStart > 0) "…" else ""
            val suffix = if (snippetEnd < display.length) "…" else ""
            val snippet = prefix + display.substring(snippetStart, snippetEnd) + suffix
            val matchStart = if (index >= 0) (if (snippetStart > 0) 1 else 0) + (start - snippetStart) else -1
            SearchHit(doc, snippet, matchStart, if (matchStart >= 0) matchStart + raw.length else -1)
        }
    }

    suspend fun detectDuplicates(): List<DuplicateGroup> = withContext(Dispatchers.IO) {
        val active = documentDao.getActive().filter { !it.encrypted }
        active.groupBy { it.title.trim() + "\u0000" + it.content.trim() }
            .filter { (_, docs) -> docs.size > 1 && docs.any { it.title.isNotBlank() || it.content.isNotBlank() } }
            .map { (_, docs) ->
                val sorted = docs.sortedBy { it.createdAt }
                DuplicateGroup(sorted.first().title.ifBlank { "未命名文档" }, sorted)
            }
    }

    suspend fun resolveDuplicates(keep: DuplicateKeep = DuplicateKeep.OLDEST): Int = withContext(Dispatchers.IO) {
        val groups = detectDuplicates()
        val timestamp = now()
        val toTrash = groups.flatMap { group ->
            DuplicatePolicy.removals(group.docs, keep).map { it.copy(deletedAt = timestamp) }
        }
        if (toTrash.isNotEmpty()) documentDao.upsertAll(toTrash)
        toTrash.size
    }

    private suspend fun randomFolderDocIds(settings: AppSettings): Set<String> {
        val allFolders = folderDao.getAll()
        val folderIds = settings.randomFolderIds.flatMap { collectFolderDescendants(allFolders, it) }.toSet()
        if (folderIds.isEmpty()) return emptySet()
        return documentDao.getActive().filter { it.folderId in folderIds }.map { it.id }.toSet()
    }

    suspend fun randomDocument(): DocumentEntity? = withContext(Dispatchers.IO) {
        val settings = settingsStore.settings.value
        if (settings.randomDocIds.isEmpty() && settings.randomFolderIds.isEmpty()) return@withContext null
        val folderDocIds = randomFolderDocIds(settings)
        val pool = documentDao.getActive().filter { it.id in settings.randomDocIds || it.id in folderDocIds }
        if (pool.isEmpty()) null else pool[Random.nextInt(pool.size)]
    }

    suspend fun checkedRandomDocuments(): List<DocumentEntity> = withContext(Dispatchers.IO) {
        val settings = settingsStore.settings.value
        if (settings.randomDocIds.isEmpty() && settings.randomFolderIds.isEmpty()) return@withContext emptyList()
        val folderDocIds = randomFolderDocIds(settings)
        documentDao.getActive().filter { it.id in settings.randomDocIds || it.id in folderDocIds }
    }

    suspend fun dailyCard(step: Int): DailyCard = withContext(Dispatchers.IO) {
        val settings = settingsStore.settings.value
        val docs = checkedRandomDocuments()
        val epochDay = LocalDate.now().toEpochDay()
        if (settings.dailyKind == "article") {
            val article = DailyPicker.pickArticle(epochDay, step, docs)
            if (article != null) {
                DailyCard("article", articleTitle = article.title, documentId = article.documentId, paragraph = article.paragraph)
            } else {
                DailyCard(
                    "article",
                    articleTitle = "还没有可抽取的随机文档",
                    paragraph = "请在 设置 › 每日 中勾选用于「每日一篇」的文档或文件夹。",
                )
            }
        } else {
            DailyCard("sentence", sentence = DailyPicker.pickSentence(epochDay, step, settings.dailySentences, docs))
        }
    }

    // ---------------------------------------------------------------------
    // Comments, history, templates, AI messages
    // ---------------------------------------------------------------------

    suspend fun addComment(documentId: String, quote: String, body: String) = withContext(Dispatchers.IO) {
        commentDao.upsert(CommentEntity(newId(), documentId, quote.trim(), body.trim(), now()))
    }

    suspend fun updateComment(id: String, quote: String, body: String) = withContext(Dispatchers.IO) {
        val existing = commentDao.getById(id) ?: return@withContext
        commentDao.upsert(existing.copy(quote = quote.trim(), body = body.trim()))
    }

    suspend fun deleteComment(id: String) = withContext(Dispatchers.IO) {
        commentDao.deleteById(id)
    }

    private suspend fun maybeAutoSnapshot(previous: DocumentEntity, timestamp: Long) {
        val versions = versionDao.getForDocument(previous.id)
        val latest = versions.firstOrNull()
        if (latest != null && timestamp - latest.createdAt < AUTO_SNAPSHOT_INTERVAL_MS) return
        insertVersion(previous, "", timestamp)
    }

    private suspend fun insertVersion(doc: DocumentEntity, label: String, timestamp: Long) {
        versionDao.upsert(
            VersionEntity(
                id = newId(),
                documentId = doc.id,
                title = doc.title,
                content = doc.content,
                label = label,
                createdAt = timestamp,
            ),
        )
        val versions = versionDao.getForDocument(doc.id)
        versions.drop(MAX_VERSIONS).forEach { versionDao.deleteById(it.id) }
    }

    suspend fun createVersion(documentId: String, label: String = ""): VersionEntity? = withContext(Dispatchers.IO) {
        val doc = documentDao.getById(documentId) ?: return@withContext null
        val timestamp = now()
        insertVersion(doc, label.trim(), timestamp)
        versionDao.getForDocument(documentId).firstOrNull { it.createdAt == timestamp }
    }

    suspend fun deleteVersion(id: String) = withContext(Dispatchers.IO) {
        versionDao.deleteById(id)
    }

    suspend fun renameVersion(id: String, label: String) = withContext(Dispatchers.IO) {
        val version = versionDao.getById(id) ?: return@withContext
        versionDao.upsert(version.copy(label = label.trim()))
    }

    suspend fun restoreVersion(versionId: String): DocumentEntity? = withContext(Dispatchers.IO) {
        val version = versionDao.getById(versionId) ?: return@withContext null
        val doc = documentDao.getById(version.documentId) ?: return@withContext null
        val timestamp = now()
        if (!doc.content.isBlank()) insertVersion(doc, "恢复前自动保存", timestamp)
        val restoredEncrypted = Crypto.isEncrypted(version.content)
        val restored = prepareDocument(
            doc.copy(
                title = version.title.ifBlank { doc.title },
                content = version.content,
                encrypted = restoredEncrypted,
                updatedAt = timestamp,
            ),
            timestamp,
        )
        documentDao.upsert(restored)
        restored
    }

    suspend fun saveVersionAsDocument(versionId: String): DocumentEntity? = withContext(Dispatchers.IO) {
        val version = versionDao.getById(versionId) ?: return@withContext null
        val timestamp = now()
        val doc = DocumentEntity(
            id = newId(),
            title = version.title.ifBlank { "历史版本副本" },
            kind = DocKind.DOC,
            content = version.content,
            encrypted = Crypto.isEncrypted(version.content),
            createdAt = timestamp,
            updatedAt = timestamp,
            lastOpenedAt = timestamp,
        )
        documentDao.upsert(prepareDocument(doc, timestamp))
        doc
    }

    suspend fun templateById(id: String): TemplateEntity? = templateDao.getAll().firstOrNull { it.id == id }

    suspend fun saveTemplate(id: String?, name: String, content: String): TemplateEntity = withContext(Dispatchers.IO) {
        val timestamp = now()
        val existing = if (id != null) templateDao.getAll().firstOrNull { it.id == id } else null
        val template = TemplateEntity(
            id = existing?.id ?: newId(),
            name = name.ifBlank { "未命名模板" },
            content = content,
            createdAt = existing?.createdAt ?: timestamp,
            updatedAt = timestamp,
        )
        templateDao.upsert(template)
        template
    }

    suspend fun deleteTemplate(id: String) = withContext(Dispatchers.IO) {
        templateDao.deleteById(id)
    }

    fun fillTemplate(content: String, title: String, clipboard: String = ""): String {
        val nowDate = LocalDate.now()
        val nowTime = LocalTime.now()
        return content
            .replace("{{date}}", nowDate.format(DateTimeFormatter.ofPattern("yyyy-MM-dd")))
            .replace("{{time}}", nowTime.format(DateTimeFormatter.ofPattern("HH:mm")))
            .replace("{{weekday}}", nowDate.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.SIMPLIFIED_CHINESE))
            .replace("{{title}}", title.ifBlank { "未命名文档" })
            .replace("{{clipboard}}", clipboard)
    }

    suspend fun saveAiMessage(message: AiMessageEntity) = withContext(Dispatchers.IO) {
        aiMessageDao.upsert(message)
    }

    suspend fun clearAiMessages(documentId: String?) = withContext(Dispatchers.IO) {
        aiMessageDao.deleteForDocument(documentId)
    }

    // ---------------------------------------------------------------------
    // Events and reminders
    // ---------------------------------------------------------------------

    suspend fun saveEvent(event: CalendarEventEntity): CalendarEventEntity = withContext(Dispatchers.IO) {
        eventDao.upsert(event)
        if (event.reminderAt != null && !event.completed) {
            ReminderScheduler.schedule(context, event)
        } else {
            ReminderScheduler.cancel(context, event.id)
        }
        event
    }

    suspend fun deleteEvent(id: String) = withContext(Dispatchers.IO) {
        ReminderScheduler.cancel(context, id)
        eventDao.deleteById(id)
    }

    suspend fun toggleEventCompleted(id: String, completed: Boolean) = withContext(Dispatchers.IO) {
        val event = eventDao.getById(id) ?: return@withContext
        val updated = event.copy(completed = completed)
        eventDao.upsert(updated)
        if (completed) ReminderScheduler.cancel(context, id) else ReminderScheduler.schedule(context, updated)
    }

    suspend fun getAllEvents(): List<CalendarEventEntity> = withContext(Dispatchers.IO) {
        eventDao.getAll()
    }

    suspend fun replaceAllEvents(events: List<CalendarEventEntity>) = withContext(Dispatchers.IO) {
        val old = eventDao.getAll()
        database.withTransaction {
            eventDao.clear()
            if (events.isNotEmpty()) eventDao.upsertAll(events)
        }
        old.forEach { ReminderScheduler.cancel(context, it.id) }
        events.forEach { event ->
            if (event.reminderAt != null && !event.completed) ReminderScheduler.schedule(context, event)
        }
    }

    fun quietFile(name: String): File {
        if (name.contains('/') || name.contains('\\') || name.contains("..")) {
            throw IllegalArgumentException("非法内部文件名：$name")
        }
        val dir = File(paths.root, ".quiet")
        dir.mkdirs()
        return File(dir, name)
    }

    fun readQuietFile(name: String): ByteArray? {
        val file = quietFile(name)
        return if (file.isFile) file.readBytes() else null
    }

    fun writeQuietFile(name: String, bytes: ByteArray) {
        val target = quietFile(name)
        val tmp = File(target.parentFile, ".${target.name}.qsync.tmp")
        tmp.writeBytes(bytes)
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    }

    // ---------------------------------------------------------------------
    // Encryption
    // ---------------------------------------------------------------------

    suspend fun encryptDocument(id: String, password: String): DocumentEntity = withContext(Dispatchers.IO) {
        require(password.isNotEmpty()) { "密码不能为空" }
        val doc = documentDao.getById(id) ?: throw IllegalStateException("文档不存在")
        if (doc.encrypted) throw IllegalStateException("文档已经加密")
        val encryptedContent = Crypto.encrypt(doc.content, password)
        val versions = versionDao.getForDocument(id)
        val encryptedVersions = versions.map { version ->
            if (Crypto.isEncrypted(version.content)) version else version.copy(content = Crypto.encrypt(version.content, password))
        }
        val updated = doc.copy(
            content = encryptedContent,
            encrypted = true,
            excerpt = "",
            wordCount = 0,
            updatedAt = now(),
        )
        database.withTransaction {
            if (encryptedVersions.isNotEmpty()) versionDao.upsertAll(encryptedVersions)
            documentDao.upsert(updated)
        }
        updated
    }

    suspend fun decryptDocument(id: String, password: String): DocumentEntity = withContext(Dispatchers.IO) {
        val doc = documentDao.getById(id) ?: throw IllegalStateException("文档不存在")
        if (!doc.encrypted) return@withContext doc
        val plain = Crypto.decrypt(doc.content, password)
        val versions = versionDao.getForDocument(id)
        val decryptedVersions = versions.map { version ->
            if (Crypto.isEncrypted(version.content)) {
                version.copy(content = Crypto.decrypt(version.content, password))
            } else {
                version
            }
        }
        val updated = prepareDocument(doc.copy(content = plain, encrypted = false), now())
        database.withTransaction {
            if (decryptedVersions.isNotEmpty()) versionDao.upsertAll(decryptedVersions)
            documentDao.upsert(updated)
        }
        updated
    }

    suspend fun encryptFolder(id: String, password: String) = withContext(Dispatchers.IO) {
        require(password.isNotEmpty()) { "密码不能为空" }
        val allFolders = folderDao.getAll()
        val folder = allFolders.firstOrNull { it.id == id } ?: throw IllegalStateException("文件夹不存在")
        if (folder.locked) throw IllegalStateException("文件夹已经加密")
        val folderIds = collectFolderDescendants(allFolders, id)
        val docs = (documentDao.getActive() + documentDao.getTrash()).filter { it.folderId in folderIds }
        if (docs.any { it.encrypted }) throw IllegalStateException("文件夹中存在已加密文档，请先解密后再加密整个文件夹")
        val timestamp = now()
        val encryptedDocs = mutableListOf<DocumentEntity>()
        val encryptedVersions = mutableListOf<VersionEntity>()
        for (doc in docs) {
            encryptedDocs.add(
                doc.copy(
                    content = Crypto.encrypt(doc.content, password),
                    encrypted = true,
                    excerpt = "",
                    wordCount = 0,
                    updatedAt = timestamp,
                ),
            )
            versionDao.getForDocument(doc.id).forEach { version ->
                if (!Crypto.isEncrypted(version.content)) {
                    encryptedVersions.add(version.copy(content = Crypto.encrypt(version.content, password)))
                }
            }
        }
        val verifier = Crypto.encrypt(FOLDER_VERIFY_PLAIN, password)
        val lockedFolders = allFolders.filter { it.id in folderIds }.map {
            it.copy(locked = true, lockVerifier = verifier, updatedAt = timestamp)
        }
        database.withTransaction {
            if (encryptedVersions.isNotEmpty()) versionDao.upsertAll(encryptedVersions)
            if (encryptedDocs.isNotEmpty()) documentDao.upsertAll(encryptedDocs)
            folderDao.upsertAll(lockedFolders)
        }
    }

    suspend fun decryptFolder(id: String, password: String) = withContext(Dispatchers.IO) {
        val allFolders = folderDao.getAll()
        val folder = allFolders.firstOrNull { it.id == id } ?: throw IllegalStateException("文件夹不存在")
        val folderIds = collectFolderDescendants(allFolders, id)
        val verifier = folder.lockVerifier
        if (verifier != null) {
            val decoded = Crypto.decrypt(verifier, password)
            if (decoded != FOLDER_VERIFY_PLAIN) throw IllegalStateException("密码不正确")
        }
        val docs = (documentDao.getActive() + documentDao.getTrash()).filter { it.folderId in folderIds && it.encrypted }
        if (verifier == null && docs.isEmpty()) throw IllegalStateException("文件夹没有可验证的加密内容")
        val timestamp = now()
        val decryptedDocs = mutableListOf<DocumentEntity>()
        val decryptedVersions = mutableListOf<VersionEntity>()
        for (doc in docs) {
            val plain = Crypto.decrypt(doc.content, password)
            decryptedDocs.add(prepareDocument(doc.copy(content = plain, encrypted = false, updatedAt = timestamp), timestamp))
            versionDao.getForDocument(doc.id).forEach { version ->
                if (Crypto.isEncrypted(version.content)) {
                    decryptedVersions.add(version.copy(content = Crypto.decrypt(version.content, password)))
                }
            }
        }
        val unlockedFolders = allFolders.filter { it.id in folderIds }.map {
            it.copy(locked = false, lockVerifier = null, updatedAt = timestamp)
        }
        database.withTransaction {
            if (decryptedVersions.isNotEmpty()) versionDao.upsertAll(decryptedVersions)
            if (decryptedDocs.isNotEmpty()) documentDao.upsertAll(decryptedDocs)
            folderDao.upsertAll(unlockedFolders)
        }
    }

    // ---------------------------------------------------------------------
    // Import / export / backup
    // ---------------------------------------------------------------------

    suspend fun importArchive(archive: LibraryArchive, createPreBackup: Boolean = true) = withContext(Dispatchers.IO) {
        if (createPreBackup) {
            val hasLocal = documentDao.countActive() > 0 || folderDao.getAll().isNotEmpty()
            if (hasLocal) writePreBackup("pre-restore")
        }
        val staging = File(paths.root, "assets-staging")
        if (staging.exists()) staging.deleteRecursively()
        staging.mkdirs()
        val epubStaging = File(paths.root, "epubs-staging")
        if (epubStaging.exists()) epubStaging.deleteRecursively()
        epubStaging.mkdirs()
        try {
            for ((name, bytes) in archive.assets) {
                if (name.contains('/') || name.contains('\\') || name.contains("..")) {
                    throw IllegalArgumentException("备份包含非法资源路径")
                }
                File(staging, name).writeBytes(bytes)
            }
            for ((name, bytes) in archive.epubs) {
                if (name.contains('/') || name.contains('\\') || name.contains("..") || !name.endsWith(".epub", ignoreCase = true)) {
                    throw IllegalArgumentException("备份包含非法 EPUB 路径")
                }
                File(epubStaging, name).writeBytes(bytes)
            }
            applyBundleToDatabase(archive.bundle)
            paths.assets.listFiles()?.forEach { it.deleteRecursively() }
            staging.listFiles()?.forEach { file ->
                val target = File(paths.assets, file.name)
                if (!file.renameTo(target)) {
                    file.copyTo(target, overwrite = true)
                }
            }
            paths.epubs.mkdirs()
            epubStaging.listFiles()?.forEach { file ->
                val target = File(paths.epubs, file.name)
                if (target.exists()) target.delete()
                if (!file.renameTo(target)) {
                    file.copyTo(target, overwrite = true)
                }
            }
        } finally {
            if (staging.exists()) staging.deleteRecursively()
            if (epubStaging.exists()) epubStaging.deleteRecursively()
        }
    }

    suspend fun importSyncedLibrary(bundle: LibraryBundle) = withContext(Dispatchers.IO) {
        applyBundleToDatabase(bundle)
    }

    private suspend fun applyBundleToDatabase(bundle: LibraryBundle) {
        val validFolderIds = bundle.folders.map { it.id }.toSet()
        val foldersCleaned = bundle.folders.map { folder ->
            if (folder.parentId != null && folder.parentId !in validFolderIds) folder.copy(parentId = null) else folder
        }
        val docsCleaned = bundle.documents.map { doc ->
            val safeFolder = doc.folderId?.takeIf { it in validFolderIds }
            val safeParent = doc.parentId?.takeIf { id -> bundle.documents.any { it.id == id && it.id != doc.id } }
            if (safeFolder != doc.folderId || safeParent != doc.parentId) doc.copy(folderId = safeFolder, parentId = safeParent) else doc
        }
        val validDocIds = docsCleaned.map { it.id }.toSet()
        val comments = bundle.comments.filter { it.documentId in validDocIds }
        val versions = bundle.versions.filter { it.documentId in validDocIds }
        val events = bundle.events.map { event ->
            if (event.documentId != null && event.documentId !in validDocIds) event.copy(documentId = null) else event
        }
        val aiMessages = bundle.aiMessages.map { message ->
            if (message.documentId != null && message.documentId !in validDocIds) message.copy(documentId = null) else message
        }
        database.withTransaction {
            commentDao.clear()
            versionDao.clear()
            aiMessageDao.clear()
            eventDao.clear()
            templateDao.clear()
            documentDao.clear()
            folderDao.clear()
            if (foldersCleaned.isNotEmpty()) folderDao.upsertAll(foldersCleaned)
            if (docsCleaned.isNotEmpty()) documentDao.upsertAll(docsCleaned)
            if (comments.isNotEmpty()) commentDao.upsertAll(comments)
            if (versions.isNotEmpty()) versionDao.upsertAll(versions)
            if (events.isNotEmpty()) eventDao.upsertAll(events)
            if (bundle.templates.isNotEmpty()) templateDao.upsertAll(bundle.templates)
            if (aiMessages.isNotEmpty()) aiMessageDao.upsertAll(aiMessages)
        }
        ReminderScheduler.rescheduleAll(context)
    }

    suspend fun buildSyncBundle(): LibraryBundle = withContext(Dispatchers.IO) {
        loadLibraryBundle()
    }

    private suspend fun loadLibraryBundle(): LibraryBundle {
        val active = documentDao.getActive()
        val trash = documentDao.getTrash()
        return LibraryBundle(
            version = 1,
            exportedAt = now(),
            folders = folderDao.getAll(),
            documents = active + trash,
            comments = commentDao.getAll(),
            versions = versionDao.getAll(),
            events = eventDao.getAll(),
            templates = templateDao.getAll(),
            aiMessages = aiMessageDao.getAll(),
        )
    }

    suspend fun buildArchive(): LibraryArchive = withContext(Dispatchers.IO) {
        val assets = paths.assets.listFiles()
            ?.filter { it.isFile && !it.name.endsWith(ASSET_TEMP_SUFFIX) }
            ?.associate { it.name to it.readBytes() }
            .orEmpty()
        val epubs = paths.epubs.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".epub", ignoreCase = true) }
            ?.associate { it.name to it.readBytes() }
            .orEmpty()
        LibraryArchive(loadLibraryBundle(), assets, epubs)
    }

    fun listAssetFiles(): List<File> =
        paths.assets.listFiles()?.filter { it.isFile && !it.name.endsWith(ASSET_TEMP_SUFFIX) }.orEmpty()

    fun assetFile(name: String): File {
        if (name.contains('/') || name.contains('\\') || name.contains("..")) {
            throw IllegalArgumentException("非法资源文件名：$name")
        }
        return File(paths.assets, name)
    }

    fun assetTempFile(name: String): File {
        assetFile(name)
        return File(paths.assets, ".$name$ASSET_TEMP_SUFFIX")
    }

    fun commitAssetTemp(name: String, temp: File): File {
        val target = assetFile(name)
        if (target.exists()) target.delete()
        if (!temp.renameTo(target)) {
            temp.copyTo(target, overwrite = true)
            temp.delete()
        }
        return target
    }

    fun readAssetFile(name: String): ByteArray? {
        val file = assetFile(name)
        return if (file.isFile) file.readBytes() else null
    }

    suspend fun exportArchiveBytes(): ByteArray = BackupCodec.encodeArchive(buildArchive())

    suspend fun importArchiveBytes(bytes: ByteArray) {
        val archive = BackupCodec.decodeArchive(bytes)
        importArchive(archive, createPreBackup = true)
    }

    suspend fun writePreBackup(prefix: String = "pre-sync"): File = withContext(Dispatchers.IO) {
        val archive = buildArchive()
        val file = File(paths.backups, "$prefix-${now()}.qnbackup")
        file.writeBytes(BackupCodec.encodeArchive(archive))
        pruneBackups()
        file
    }

    private fun pruneBackups() {
        val files = paths.backups.listFiles { file -> file.isFile && file.name.endsWith(".qnbackup") }
            ?.sortedByDescending { it.lastModified() }
            .orEmpty()
        files.drop(MAX_BACKUPS_ON_DISK).forEach { it.delete() }
    }

    suspend fun importDocumentFromUri(uri: Uri): DocumentEntity = withContext(Dispatchers.IO) {
        val fileName = paths.queryDisplayName(uri) ?: "导入文档"
        val mime = context.contentResolver.getType(uri) ?: ""
        val ext = ImportUtils.extensionOf(fileName, mime)
        val titleBase = ImportUtils.baseName(fileName)

        if (ext in setOf("html", "htm", "json") || mime == "application/json") {
            val raw = runCatching { readUriText(uri, MAX_TEXT_IMPORT_BYTES) }.getOrNull()
            if (raw != null && BookmarksImport.isBookmarkExport(fileName, raw)) {
                val entries = BookmarksImport.parse(fileName, raw.toByteArray(Charsets.UTF_8))
                if (entries.isNotEmpty()) {
                    return@withContext createDocument(
                        kind = DocKind.DOC,
                        title = titleBase.ifBlank { "导入的书签" },
                        content = BookmarksImport.toMarkdown(entries, titleBase.ifBlank { "导入的书签" }),
                    )
                }
            }
        }

        when {
            ext == "epub" || mime.contains("epub") -> {
                return@withContext importEpubFromUri(uri)
            }
            ext in setOf("md", "markdown", "txt", "html", "htm", "text") || mime.startsWith("text/") -> {
                val text = readUriText(uri, MAX_TEXT_IMPORT_BYTES)
                val isHtml = ext == "html" || ext == "htm" || mime.startsWith("text/html")
                val markdown = if (isHtml) ImportUtils.htmlToMarkdown(text) else text
                val (title, body) = ImportUtils.markdownTitleAndBody(fileName, markdown)
                createDocument(kind = DocKind.DOC, title = title.ifBlank { titleBase }, content = body)
            }
            ext == "excalidraw" || (ext == "json" && runCatching { readUriText(uri, MAX_TEXT_IMPORT_BYTES) }.getOrNull()?.contains("\"type\":\"excalidraw\"") == true) -> {
                val raw = readUriText(uri, MAX_TEXT_IMPORT_BYTES)
                val model = BoardCodec.fromExcalidraw(raw)
                createDocument(kind = DocKind.BOARD, title = titleBase, content = BoardCodec.encode(model))
            }
            ext == "csv" || mime == "text/csv" -> {
                val text = readUriText(uri, MAX_TEXT_IMPORT_BYTES)
                val model = TableCodec.fromCsv(text, titleBase)
                createDocument(kind = DocKind.TABLE, title = titleBase, content = TableCodec.encode(model))
            }
            else -> {
                val asset = paths.copyUriToAssets(uri) ?: throw IllegalStateException("无法读取所选文件")
                val isImage = mime.startsWith("image/") || ext in setOf("png", "jpg", "jpeg", "gif", "webp", "bmp", "svg")
                val line = if (isImage) "![${asset.originalName}](asset://${asset.relativeName})" else "[${asset.originalName}](asset://${asset.relativeName})"
                createDocument(kind = DocKind.DOC, title = asset.originalName, content = line)
            }
        }
    }

    private fun readUriText(uri: Uri, maxBytes: Int): String {
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                total += read
                if (total > maxBytes) throw IllegalStateException("文件过大，无法作为文本文档导入")
                output.write(buffer, 0, read)
            }
            output.toByteArray()
        } ?: throw IllegalStateException("无法读取文件")
        return bytes.toString(Charsets.UTF_8)
    }

    suspend fun importBackupFromUri(uri: Uri): Int = withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(16384)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                total += read
                if (total > MAX_BACKUP_BYTES) throw IllegalStateException("备份文件过大")
                output.write(buffer, 0, read)
            }
            output.toByteArray()
        } ?: throw IllegalStateException("无法读取备份文件")
        val archive = BackupCodec.decodeArchive(bytes)
        importArchive(archive, createPreBackup = true)
        archive.bundle.documents.count { it.deletedAt == null }
    }

    suspend fun exportBackupToUri(uri: Uri) = withContext(Dispatchers.IO) {
        val bytes = exportArchiveBytes()
        context.contentResolver.openOutputStream(uri, "w")?.use { it.write(bytes) }
            ?: throw IllegalStateException("无法写入备份文件")
        settingsStore.update { it.copy(lastExportAt = now()) }
    }

    suspend fun importSkillFromUri(uri: Uri): String? = withContext(Dispatchers.IO) {
        paths.saveSkill(uri)
    }

    fun skillNames(): List<String> =
        paths.skills.listFiles { file -> file.isFile && file.extension.equals("md", true) }
            ?.sortedBy { it.name }
            ?.map { it.nameWithoutExtension }
            .orEmpty()

    companion object {
        private const val AUTO_SNAPSHOT_INTERVAL_MS = 5 * 60 * 1000L
        private const val MAX_VERSIONS = 30
        private const val MAX_BACKUPS_ON_DISK = 8
        private const val MAX_TEXT_IMPORT_BYTES = 8 * 1024 * 1024
        private const val MAX_BACKUP_BYTES = 512L * 1024 * 1024
        private const val FOLDER_VERIFY_PLAIN = "quietnext-folder-check-v1"
        private const val ASSET_TEMP_SUFFIX = ".qsync.tmp"

        private val WELCOME_GUIDE = """
# 欢迎来到 QuietNext

QuietNext 是一个**本地优先**的笔记与知识库。没有账号，不依赖云端工作区；你的文档、图片、多维表格、画板与日历都保存在这台设备上，离线也能使用。

> [!TIP] 先试一试
> 点击右上角的 **+** 新建文档，或者直接编辑这一篇。所有改动会自动保存，并在 5 分钟内自动保留历史版本。

## 你可以在这里做什么

- [x] 用富文本/Markdown 写笔记：标题、列表、待办、引用、提示块、代码、公式、表格、图片和附件
- [x] 用**多维表格**管理阅读清单、项目与任务，在表格 / 看板 / 画廊 / 时间轴之间切换
- [x] 用**画板**自由绘制图形、箭头、文字、便签与图片，并导入导出 `.excalidraw`
- [x] 用**日历**记录活动与日期提醒
- [x] 给文档评分、收藏、置顶，使用回收站、版本历史、批注和全文搜索
- [x] 使用 AES-256-GCM 加密单个文档或整个文件夹
- [x] 通过 WebDAV / S3 兼容存储进行本地与云端双向同步
- [x] 配置 OpenAI 兼容接口，让 AI 助手帮你润色、改写或续写

## 界面导览

- **侧栏**：主页、每日、日历、随记、回收站、模板与设置，以及真实的多级文件夹
- **工具栏**：搜索、新建、视图切换、排序与批量管理
- **编辑器**：顶栏包含更多菜单、AI、搜索与分屏；底部可横向滑动的格式工具栏适配横竖屏
- **手势与触控**：所有按钮至少 48dp，横向与竖向布局会自动适应不同尺寸屏幕

## 常用 Markdown 语法

| 想输入 | 写法 |
| --- | --- |
| 标题 | `# 一级标题` |
| 加粗 / 斜体 | `**加粗**` / `*斜体*` |
| 高亮 / 删除线 | `==高亮==` / `~~删除~~` |
| 待办 | `- [ ] 待办` |
| 提示块 | `> [!NOTE] 标题` |
| 公式 | `${'$'}E = mc^2${'$'}` |
| 链接 | `[标题](https://example.com)` |
| 文档引用 | `[[写作：文本、标题与段落]]` |

## 本地与隐私

- 资料库和附件保存在应用私有目录 `files/QuietNext`。
- 卸载应用会删除私有数据；请先在 **设置 › 文档库** 导出 `.qnbackup` 备份。
- 网络只会在你主动使用同步、AI 助手或网页书签时访问。
- 应用不包含遥测、广告或分析 SDK。

继续阅读：[[写作：文本、标题与段落]] · [[组织与查找]]
        """.trimIndent()

        private val WRITING_GUIDE = """
# 写作：文本、标题与段落

## 标题与段落

用 `#` 到 `######` 创建一到六级标题。段落之间留一个空行，阅读会更清晰。

这是一段普通文字，包含 **加粗**、*斜体*、~~删除线~~、<u>下划线</u>、`行内代码`、==高亮== 与 <span style="color:#D14345">红色文字</span>。

## 列表与待办

- 无序列表
  - 嵌套列表（编辑时前加两个空格）
- [ ] 还没完成的任务
- [x] 已完成的任务

1. 第一步
2. 第二步
3. 第三步

## 引用与提示块

> 普通引用会以左侧竖线显示，适合摘录。

> [!NOTE] 蓝色提示
> 提示块适合放重点说明。

> [!TIP] 绿色提示
> 小技巧放在这里。

> [!WARNING] 橙色提醒
> 需要留意的事项。

## 代码与公式

```kotlin
fun greet(name: String) = "你好，${'$'}name"
```

行内公式：${'$'}a^2 + b^2 = c^2${'$'}

块级公式：

${'$'}${'$'}
E = mc^2
${'$'}${'$'}

## 表格

| 功能 | 快捷方式 |
| --- | --- |
| 查找替换 | 工具栏搜索 |
| 插入图片 | 工具栏 + |
| 版本历史 | 更多菜单 |

---
在阅读模式中，待办复选框可以直接点击勾选。
        """.trimIndent()

        private val ORGANIZE_GUIDE = """
# 组织与查找

## 文件夹与文档

侧栏显示真实的多级文件夹。你可以新建、重命名、移动、上移或下移文件夹和文档。长按或点击菜单可以收藏、置顶、评分与移动。

## 主页标签

- **我的文档**：按文件夹与置顶顺序查看
- **最近阅读**：按最近打开时间排序
- **收藏**：只显示已收藏文档
- **评分**：按 1–5 星筛选，支持按评分排序

## 搜索与查找替换

顶部搜索会同时查找标题与正文，并显示片段。文档编辑器内还有 **查找替换**，可以逐个定位或全部替换。

## 版本历史与回收站

保存文档时最多每 5 分钟自动保留一个历史版本，每篇文档最多 30 个。更多菜单中可以预览、命名、恢复、另存为副本或删除历史版本。

移到回收站的内容会保留评论与历史；恢复时如果原文件夹已不存在，会回到根目录。

## 重复文档

在 **设置 › 文档库 › 重复文档** 中，可以按标题与正文完全一致找出重复项。每组保留最早创建的一篇，其余移到回收站。执行前会要求确认。

## 随机打开与每日

在 **设置 › 每日** 中勾选文档或文件夹后：

- 主页的「随机打开」会从所选内容中抽取一篇
- 「每日一句」优先从金句列表取，列表为空时从所选文档抽取句子
- 「每日一篇」从所选文档随机选一篇并展示最长段落
        """.trimIndent()
    }
}
