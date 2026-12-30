package com.quietnext.android.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class LibraryBundle(
    val version: Int = 1,
    val exportedAt: Long = System.currentTimeMillis(),
    val folders: List<FolderEntity> = emptyList(),
    val documents: List<DocumentEntity> = emptyList(),
    val comments: List<CommentEntity> = emptyList(),
    val versions: List<VersionEntity> = emptyList(),
    val events: List<CalendarEventEntity> = emptyList(),
    val templates: List<TemplateEntity> = emptyList(),
    val aiMessages: List<AiMessageEntity> = emptyList(),
)

data class LibraryArchive(
    val bundle: LibraryBundle,
    val assets: Map<String, ByteArray> = emptyMap(),
    val epubs: Map<String, ByteArray> = emptyMap(),
)

object BackupCodec {
    const val MANIFEST_ENTRY = "manifest.json"
    const val ASSET_PREFIX = "assets/"
    const val EPUB_PREFIX = "epubs/"
    private const val MAX_TOTAL_BYTES = 512L * 1024 * 1024
    private const val MAX_ENTRY_BYTES = 128L * 1024 * 1024

    fun encodeArchive(archive: LibraryArchive): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry(MANIFEST_ENTRY))
            zip.write(encodeBundle(archive.bundle).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            archive.assets.forEach { (name, bytes) ->
                if (!isSafeAssetName(name)) return@forEach
                zip.putNextEntry(ZipEntry(ASSET_PREFIX + name))
                zip.write(bytes)
                zip.closeEntry()
            }
            archive.epubs.forEach { (name, bytes) ->
                if (!isSafeAssetName(name)) return@forEach
                zip.putNextEntry(ZipEntry(EPUB_PREFIX + name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }

    fun decodeArchive(bytes: ByteArray): LibraryArchive {
        var manifest: String? = null
        val assets = mutableMapOf<String, ByteArray>()
        val epubs = mutableMapOf<String, ByteArray>()
        var total = 0L
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry: ZipEntry? = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val name = entry.name
                    if (name == MANIFEST_ENTRY) {
                        val data = readLimited(zip, MAX_ENTRY_BYTES)
                        total += data.size
                        manifest = data.toString(Charsets.UTF_8)
                    } else if (name.startsWith(EPUB_PREFIX)) {
                    val epubName = name.removePrefix(EPUB_PREFIX)
                    if (isSafeAssetName(epubName) && epubName.endsWith(".epub", ignoreCase = true)) {
                        val data = readLimited(zip, MAX_ENTRY_BYTES)
                        total += data.size
                        if (total > MAX_TOTAL_BYTES) throw IllegalArgumentException("备份文件过大")
                        epubs[epubName] = data
                    }
                } else if (name.startsWith(ASSET_PREFIX)) {
                        val assetName = name.removePrefix(ASSET_PREFIX)
                        if (isSafeAssetName(assetName)) {
                            val data = readLimited(zip, MAX_ENTRY_BYTES)
                            total += data.size
                            if (total > MAX_TOTAL_BYTES) throw IllegalArgumentException("备份文件过大")
                            assets[assetName] = data
                        }
                    }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        val manifestJson = manifest ?: throw IllegalArgumentException("备份文件缺少 manifest.json")
        val bundle = decodeBundle(manifestJson)
        if (bundle.version > 1) throw IllegalArgumentException("此备份来自更新版本的应用，当前版本无法读取")
        return LibraryArchive(bundle, assets, epubs)
    }

    private fun readLimited(input: ZipInputStream, limit: Long): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var count = 0L
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            count += read
            if (count > limit) throw IllegalArgumentException("备份条目过大")
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    private fun isSafeAssetName(name: String): Boolean {
        if (name.isBlank() || name.contains('/') || name.contains('\\') || name.contains("..")) return false
        return name.matches(Regex("[A-Za-z0-9._\\-\\u4e00-\\u9fff]+"))
    }

    fun encodeBundle(bundle: LibraryBundle): String {
        val root = JSONObject()
        root.put("format", "quietnext-backup")
        root.put("version", bundle.version)
        root.put("exportedAt", bundle.exportedAt)
        root.put("folders", JSONArray().apply { bundle.folders.forEach { put(folderToJson(it)) } })
        root.put("documents", JSONArray().apply { bundle.documents.forEach { put(documentToJson(it)) } })
        root.put("comments", JSONArray().apply { bundle.comments.forEach { put(commentToJson(it)) } })
        root.put("versions", JSONArray().apply { bundle.versions.forEach { put(versionToJson(it)) } })
        root.put("events", JSONArray().apply { bundle.events.forEach { put(eventToJson(it)) } })
        root.put("templates", JSONArray().apply { bundle.templates.forEach { put(templateToJson(it)) } })
        root.put("aiMessages", JSONArray().apply { bundle.aiMessages.forEach { put(aiMessageToJson(it)) } })
        return root.toString()
    }

    fun decodeBundle(raw: String): LibraryBundle {
        val root = JSONObject(raw)
        val format = root.optString("format", "")
        if (format.isNotBlank() && format != "quietnext-backup") throw IllegalArgumentException("不是 QuietNext 备份文件")
        val version = root.optInt("version", 1)
        return LibraryBundle(
            version = version,
            exportedAt = root.optLong("exportedAt", System.currentTimeMillis()),
            folders = root.optJSONArray("folders").mapObjectsTyped { folderFromJson(it) },
            documents = root.optJSONArray("documents").mapObjectsTyped { documentFromJson(it) },
            comments = root.optJSONArray("comments").mapObjectsTyped { commentFromJson(it) },
            versions = root.optJSONArray("versions").mapObjectsTyped { versionFromJson(it) },
            events = root.optJSONArray("events").mapObjectsTyped { eventFromJson(it) },
            templates = root.optJSONArray("templates").mapObjectsTyped { templateFromJson(it) },
            aiMessages = root.optJSONArray("aiMessages").mapObjectsTyped { aiMessageFromJson(it) },
        )
    }

    private fun <T> JSONArray?.mapObjectsTyped(transform: (JSONObject) -> T): List<T> {
        if (this == null) return emptyList()
        val result = mutableListOf<T>()
        for (i in 0 until length()) {
            optJSONObject(i)?.let { result.add(transform(it)) }
        }
        return result
    }

    private fun folderToJson(f: FolderEntity) = JSONObject().apply {
        put("id", f.id); put("name", f.name)
        putNullable("parentId", f.parentId)
        put("sortOrder", f.sortOrder)
        put("createdAt", f.createdAt); put("updatedAt", f.updatedAt)
        put("locked", f.locked)
        putNullable("lockVerifier", f.lockVerifier)
    }

    private fun folderFromJson(o: JSONObject) = FolderEntity(
        id = o.getString("id"),
        name = o.optString("name", ""),
        parentId = o.nullableString("parentId"),
        sortOrder = o.optInt("sortOrder", 0),
        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
        updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
        locked = o.optBoolean("locked", false),
        lockVerifier = o.nullableString("lockVerifier"),
    )

    private fun documentToJson(d: DocumentEntity) = JSONObject().apply {
        put("id", d.id); put("title", d.title)
        putNullable("folderId", d.folderId); putNullable("parentId", d.parentId)
        put("kind", d.kind); put("content", d.content)
        put("icon", d.icon); put("cover", d.cover)
        put("favorite", d.favorite); put("pinned", d.pinned); put("rating", d.rating)
        put("createdAt", d.createdAt); put("updatedAt", d.updatedAt)
        put("lastOpenedAt", d.lastOpenedAt)
        putNullable("deletedAt", d.deletedAt)
        put("encrypted", d.encrypted); put("sourceFormat", d.sourceFormat)
        put("sortOrder", d.sortOrder); put("excerpt", d.excerpt); put("wordCount", d.wordCount)
        putNullable("reminderAt", d.reminderAt)
        put("epubChapter", d.epubChapter); put("epubStart", d.epubStart)
    }

    private fun documentFromJson(o: JSONObject) = DocumentEntity(
        id = o.getString("id"),
        title = o.optString("title", ""),
        folderId = o.nullableString("folderId"),
        parentId = o.nullableString("parentId"),
        kind = o.optString("kind", DocKind.DOC),
        content = o.optString("content", ""),
        icon = o.optString("icon", ""),
        cover = o.optString("cover", ""),
        favorite = o.optBoolean("favorite", false),
        pinned = o.optBoolean("pinned", false),
        rating = o.optInt("rating", 0).coerceIn(0, 5),
        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
        updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
        lastOpenedAt = o.optLong("lastOpenedAt", 0L),
        deletedAt = o.nullableLong("deletedAt"),
        encrypted = o.optBoolean("encrypted", false),
        sourceFormat = o.optString("sourceFormat", "markdown"),
        sortOrder = o.optInt("sortOrder", 0),
        excerpt = o.optString("excerpt", ""),
        wordCount = o.optInt("wordCount", 0),
        reminderAt = o.nullableLong("reminderAt"),
        epubChapter = o.optLong("epubChapter", 0L),
        epubStart = o.optLong("epubStart", 0L),
    )

    private fun commentToJson(c: CommentEntity) = JSONObject().apply {
        put("id", c.id); put("documentId", c.documentId); put("quote", c.quote); put("body", c.body); put("createdAt", c.createdAt)
    }

    private fun commentFromJson(o: JSONObject) = CommentEntity(
        id = o.getString("id"), documentId = o.getString("documentId"),
        quote = o.optString("quote", ""), body = o.optString("body", ""),
        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
    )

    private fun versionToJson(v: VersionEntity) = JSONObject().apply {
        put("id", v.id); put("documentId", v.documentId); put("title", v.title); put("content", v.content)
        put("label", v.label); put("createdAt", v.createdAt)
    }

    private fun versionFromJson(o: JSONObject) = VersionEntity(
        id = o.getString("id"), documentId = o.getString("documentId"),
        title = o.optString("title", ""), content = o.optString("content", ""),
        label = o.optString("label", ""), createdAt = o.optLong("createdAt", System.currentTimeMillis()),
    )

    private fun eventToJson(e: CalendarEventEntity) = JSONObject().apply {
        put("id", e.id); put("title", e.title); put("note", e.note); put("details", e.details)
        put("startAt", e.startAt); putNullable("endAt", e.endAt)
        put("allDay", e.allDay); putNullable("reminderAt", e.reminderAt)
        putNullable("documentId", e.documentId); put("color", e.color)
        put("completed", e.completed); put("createdAt", e.createdAt)
    }

    private fun eventFromJson(o: JSONObject) = CalendarEventEntity(
        id = o.getString("id"), title = o.optString("title", ""), note = o.optString("note", ""),
        startAt = o.optLong("startAt", System.currentTimeMillis()), endAt = o.nullableLong("endAt"),
        allDay = o.optBoolean("allDay", false), reminderAt = o.nullableLong("reminderAt"),
        documentId = o.nullableString("documentId"), color = o.optString("color", "blue"),
        completed = o.optBoolean("completed", false), createdAt = o.optLong("createdAt", System.currentTimeMillis()),
        details = o.optString("details", ""),
    )

    private fun templateToJson(t: TemplateEntity) = JSONObject().apply {
        put("id", t.id); put("name", t.name); put("content", t.content)
        put("createdAt", t.createdAt); put("updatedAt", t.updatedAt)
    }

    private fun templateFromJson(o: JSONObject) = TemplateEntity(
        id = o.getString("id"), name = o.optString("name", ""), content = o.optString("content", ""),
        createdAt = o.optLong("createdAt", System.currentTimeMillis()), updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
    )

    private fun aiMessageToJson(m: AiMessageEntity) = JSONObject().apply {
        put("id", m.id); putNullable("documentId", m.documentId); put("role", m.role); put("content", m.content); put("createdAt", m.createdAt)
    }

    private fun aiMessageFromJson(o: JSONObject) = AiMessageEntity(
        id = o.getString("id"), documentId = o.nullableString("documentId"), role = o.optString("role", "user"),
        content = o.optString("content", ""), createdAt = o.optLong("createdAt", System.currentTimeMillis()),
    )

    private fun JSONObject.putNullable(key: String, value: Any?) {
        if (value == null) put(key, JSONObject.NULL) else put(key, value)
    }

    private fun JSONObject.nullableString(key: String): String? =
        if (!has(key) || isNull(key)) null else optString(key)

    private fun JSONObject.nullableLong(key: String): Long? =
        if (!has(key) || isNull(key)) null else optLong(key)

    fun merge(
        local: LibraryArchive,
        remote: LibraryArchive,
        policy: String,
        lastSyncAt: Long,
        now: Long = System.currentTimeMillis(),
    ): LibraryArchive {
        val localBundle = local.bundle
        val remoteBundle = remote.bundle
        val mergedDocs = mutableListOf<DocumentEntity>()
        val localDocs = localBundle.documents.associateBy { it.id }
        val remoteDocs = remoteBundle.documents.associateBy { it.id }
        val allIds = localDocs.keys + remoteDocs.keys
        for (id in allIds) {
            val l = localDocs[id]
            val r = remoteDocs[id]
            when {
                l != null && r == null -> mergedDocs.add(l)
                l == null && r != null -> mergedDocs.add(r)
                l != null && r != null -> {
                    if (l == r) {
                        mergedDocs.add(l)
                    } else {
                        val lChanged = lastSyncAt > 0L && l.updatedAt > lastSyncAt
                        val rChanged = lastSyncAt > 0L && r.updatedAt > lastSyncAt
                        val bothChanged = lChanged && rChanged
                        when {
                            policy == "localWins" -> mergedDocs.add(l)
                            policy == "remoteWins" -> mergedDocs.add(r)
                            policy == "newerWins" -> mergedDocs.add(if (l.updatedAt >= r.updatedAt) l else r)
                            bothChanged && l.deletedAt == null && r.deletedAt == null -> {
                                mergedDocs.add(l)
                                val copyId = UUID.randomUUID().toString()
                                val title = listOf(l.title, r.title).maxByOrNull { it.length }.orEmpty().ifBlank { "未命名文档" }
                                mergedDocs.add(
                                    r.copy(
                                        id = copyId,
                                        title = "$title（冲突副本）",
                                        pinned = false,
                                        updatedAt = now,
                                        lastOpenedAt = 0L,
                                        deletedAt = null,
                                        sortOrder = l.sortOrder + 1,
                                    ),
                                )
                            }
                            l.deletedAt != null || r.deletedAt != null -> {
                                mergedDocs.add(if (l.updatedAt >= r.updatedAt) l else r)
                            }
                            else -> mergedDocs.add(if (l.updatedAt >= r.updatedAt) l else r)
                        }
                    }
                }
            }
        }
        val localFolders = localBundle.folders.associateBy { it.id }
        val remoteFolders = remoteBundle.folders.associateBy { it.id }
        val mergedFolders = (localFolders.keys + remoteFolders.keys).mapNotNull { id ->
            val l = localFolders[id]
            val r = remoteFolders[id]
            when {
                l != null && r == null -> l
                l == null && r != null -> r
                l != null && r != null -> when (policy) {
                    "localWins" -> l
                    "remoteWins" -> r
                    else -> if (l.updatedAt >= r.updatedAt) l else r
                }
                else -> null
            }
        }
        val mergedComments = mergeById(localBundle.comments, remoteBundle.comments) { it.id }
        val mergedVersions = mergeById(localBundle.versions, remoteBundle.versions) { it.id }
        val mergedEvents = mergeById(localBundle.events, remoteBundle.events) { it.id }
        val mergedTemplates = mergeById(localBundle.templates, remoteBundle.templates) { it.id }
        val mergedAi = mergeById(localBundle.aiMessages, remoteBundle.aiMessages) { it.id }
        val assets = LinkedHashMap<String, ByteArray>()
        assets.putAll(remote.assets)
        assets.putAll(local.assets)
        val bundle = LibraryBundle(
            version = 1,
            exportedAt = now,
            folders = mergedFolders,
            documents = mergedDocs,
            comments = mergedComments,
            versions = mergedVersions,
            events = mergedEvents,
            templates = mergedTemplates,
            aiMessages = mergedAi,
        )
        return LibraryArchive(bundle, assets)
    }

    private fun <T> mergeById(local: List<T>, remote: List<T>, id: (T) -> String): List<T> {
        val map = LinkedHashMap<String, T>()
        remote.forEach { map[id(it)] = it }
        local.forEach { map[id(it)] = it }
        return map.values.toList()
    }
}
