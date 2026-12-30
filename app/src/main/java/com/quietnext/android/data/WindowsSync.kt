package com.quietnext.android.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.math.BigInteger
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

private const val WIN_INDEX = ".quiet/index.json"
private const val WIN_FORMAT = ".quiet/format.json"
private const val WIN_MANIFEST = ".quietnext-sync/manifest.json"
private const val DOWNLOAD_CONCURRENCY = 6
private const val UPLOAD_CONCURRENCY = 6
private const val THUMB_ASSET_PREFIX = ".assets/thumbs/"

internal fun isSyncedAssetPath(path: String): Boolean =
    WindowsFormat.isAssetPath(path) && !path.startsWith(THUMB_ASSET_PREFIX)

internal data class WinMeta(
    val id: String,
    val created: Long = 0,
    val modified: Long = 0,
    val pinned: Boolean = false,
    val starred: Long = 0,
    val rating: Int = 0,
    val order: Long? = null,
    val rootOrder: Long? = null,
    val epubChapter: Long = 0,
    val epubStart: Long = 0,
) {
    fun canonical(): String {
        val base = "$id|$created|$modified|$pinned|$starred|$rating|${order ?: ""}|${rootOrder ?: ""}"
        return if (epubChapter == 0L && epubStart == 0L) base else "$base|$epubChapter|$epubStart"
    }
}

private data class RemoteWindowsDoc(
    val id: String,
    val path: String,
    val folderPath: String,
    val format: WindowsDocFormat,
    val title: String,
    val icon: String,
    val content: String,
    val rawBytes: ByteArray,
    val meta: WinMeta,
    val modifiedMs: Long,
    val remoteFp: String,
    val remoteSig: String,
)

private data class RemoteDocCandidate(
    val path: String,
    val format: WindowsDocFormat,
    val meta: WinMeta,
    val id: String,
    val manifestObj: JSONObject?,
    val preSig: String,
    val metadataOnly: Boolean,
)

private data class RemoteWindowsFolder(
    val id: String,
    val path: String,
    val parentPath: String?,
    val name: String,
    val meta: WinMeta,
)

private data class RemoteWindowsBundle(
    val docs: List<RemoteWindowsDoc>,
    val folders: List<RemoteWindowsFolder>,
    val index: JSONObject,
    val indexBytes: ByteArray?,
    val manifest: JSONObject?,
    val manifestFiles: JSONObject,
    val formatBytes: ByteArray?,
    val docsById: Map<String, RemoteWindowsDoc>,
    val moves: Map<String, String>,
    val indexById: Map<String, String>,
    val skippedCount: Int,
    val empty: Boolean,
    val assetSigs: Map<String, String>,
    val assetHashes: MutableMap<String, String>,
    val remoteAssetLocalNames: Set<String>,
    val assetDownloads: List<Pair<String, String>>,
    val expectedAssetBytes: Long,
)

private data class StoredDocState(
    val path: String,
    val localFp: String,
    val remoteFp: String,
    val remoteSig: String = "",
)

private data class StoredState(
    val lastSyncAt: Long = 0L,
    val docs: Map<String, StoredDocState> = emptyMap(),
    val folders: Map<String, String> = emptyMap(),
    val assets: Map<String, String> = emptyMap(),
    val assetSigs: Map<String, String> = emptyMap(),
    val assetHashes: Map<String, String> = emptyMap(),
    val assetStamps: Map<String, String> = emptyMap(),
    val quietFiles: Map<String, QuietFileState> = emptyMap(),
)

private class AssetMap(initial: Map<String, String>) {
    val localToCloud = LinkedHashMap<String, String>().apply { putAll(initial) }
    private val cloudToLocal = LinkedHashMap<String, String>().apply {
        initial.forEach { (local, cloud) -> put(cloud, local) }
    }

    fun localFor(cloudPath: String): String {
        cloudToLocal[cloudPath]?.let { return it }
        val existingLocal = localToCloud.entries.firstOrNull { it.value == cloudPath }?.key
        if (existingLocal != null) {
            cloudToLocal[cloudPath] = existingLocal
            return existingLocal
        }
        val base = cloudPath.substringAfterLast('/').ifBlank { "asset" }
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
        val stem = base.substringBeforeLast('.', base).take(40)
        val ext = if (base.contains('.')) "." + base.substringAfterLast('.') else ""
        val safeExt = ext.replace(Regex("[^A-Za-z0-9._-]"), "").take(12)
        var local = "win_${sha256Hex(cloudPath).take(12)}_$stem$safeExt"
        var n = 2
        while (local in localToCloud) {
            local = "win_${sha256Hex(cloudPath).take(12)}_$stem${"_$n"}$safeExt"
            n++
        }
        localToCloud[local] = cloudPath
        cloudToLocal[cloudPath] = local
        return local
    }

    fun cloudFor(localName: String): String {
        localToCloud[localName]?.let { return it }
        val clean = localName.replace(Regex("[\\\\/:*?\"<>|]"), "_")
        val cloud = ".assets/$clean"
        localToCloud[localName] = cloud
        cloudToLocal[cloud] = localName
        return cloud
    }
}

private data class PlannedLocalDoc(
    val doc: DocumentEntity,
    val path: String,
    val oldPath: String?,
    val format: WindowsDocFormat,
    val folderPath: String,
    val localFp: String,
)

private data class UploadedRemoteInfo(
    val path: String,
    val remoteFp: String,
)

private data class FinalRemoteDoc(
    val path: String,
    val remoteFp: String,
    val folderPath: String,
    val remoteSig: String,
)

class WindowsSyncManager(
    private val repository: QuietRepository,
    private val settingsStore: SettingsStore,
) {
    private val stateFile: File = File(repository.paths.root, "windows-sync-state.json")

    suspend fun sync(action: SyncAction, onProgress: (String) -> Unit = {}): SyncReport = withContext(Dispatchers.IO) {
        val settings = settingsStore.settings.value
        val store = windowsObjectStore(settings)
        val label = windowsRemoteLabel(settings)
        onProgress("读取本地资料库…")
        val localBundle = repository.buildSyncBundle()
        val localAssetFiles = repository.listAssetFiles().associateBy { it.name }
        val state = loadState()
        val assetMap = AssetMap(state.assets)
        val remote = loadRemote(store, assetMap, state, localBundle, localAssetFiles, action, onProgress)
        onProgress("合并本地与云端…")

        if (remote.empty && (action == SyncAction.DOWNLOAD || action == SyncAction.OVERWRITE_LOCAL)) {
            throw RemoteBackupMissingException(
                "云端还没有 Windows 同步目录：${label}.quietnext-sync/manifest.json（或 .quiet/index.json）",
            )
        }

        val now = System.currentTimeMillis()
        val downloadEnabled = action == SyncAction.DOWNLOAD || action == SyncAction.BIDIRECTIONAL || action == SyncAction.OVERWRITE_LOCAL
        val uploadEnabled = action == SyncAction.UPLOAD || action == SyncAction.BIDIRECTIONAL || action == SyncAction.OVERWRITE_REMOTE
        val replaceLocal = action == SyncAction.OVERWRITE_LOCAL
        val replaceRemote = action == SyncAction.OVERWRITE_REMOTE
        val nowSec = now / 1000

        if (replaceLocal) {
            downloadRemoteAssets(store, remote, onProgress)
            onProgress("写入本地资料库…")
            val result = overwriteLocal(localBundle, remote, assetMap, label, action, state, now, onProgress)
            val quietPlan = planQuietSync(
                store,
                JSONObject(remote.manifestFiles.toString()),
                state,
                settings,
                action,
                uploadEnabled,
                now,
                onProgress,
            )
            applyQuietPlanLocal(quietPlan)
            saveState(result.second.copy(quietFiles = quietPlan.quietFiles))
            settingsStore.update { it.copy(syncLastAt = now) }
            return@withContext result.first
        }

        val localFolders = localBundle.folders
        val remoteFoldersById = remote.folders.associateBy { it.id }
        val localFolderPaths = computeLocalFolderPaths(localFolders, remote.folders, state)

        // Build folder tree for the merged local library.
        val finalFolders = LinkedHashMap<String, FolderEntity>()
        localFolders.forEach { finalFolders[it.id] = it }
        val pathToFolderId = HashMap<String, String>()
        localFolders.forEach { folder ->
            localFolderPaths[folder.id]?.let { pathToFolderId[it] = folder.id }
        }
        var localChanged = false
        if (downloadEnabled && !replaceRemote) {
            val sortedRemote = remote.folders.sortedBy { it.path.count { ch -> ch == '/' } }
            for (rf in sortedRemote) {
                val existing = finalFolders[rf.id]
                if (existing != null) {
                    if (action == SyncAction.DOWNLOAD) {
                        val parentId = rf.parentPath?.let { pathToFolderId[it] }
                        val updated = existing.copy(
                            name = rf.name,
                            parentId = parentId,
                            sortOrder = (rf.meta.order ?: rf.meta.rootOrder ?: 0L).toInt(),
                            createdAt = rf.meta.created.takeIf { it > 0 }?.times(1000) ?: existing.createdAt,
                            updatedAt = rf.meta.modified.takeIf { it > 0 }?.times(1000) ?: existing.updatedAt,
                        )
                        if (updated != existing) {
                            finalFolders[rf.id] = updated
                            localChanged = true
                        }
                    }
                    pathToFolderId.putIfAbsent(rf.path, rf.id)
                } else {
                    val parentId = rf.parentPath?.let { pathToFolderId[it] }
                    val added = FolderEntity(
                        id = rf.id,
                        name = rf.name,
                        parentId = parentId,
                        sortOrder = (rf.meta.order ?: rf.meta.rootOrder ?: 0L).toInt(),
                        createdAt = rf.meta.created.takeIf { it > 0 }?.times(1000) ?: now,
                        updatedAt = rf.meta.modified.takeIf { it > 0 }?.times(1000) ?: now,
                    )
                    finalFolders[rf.id] = added
                    pathToFolderId[rf.path] = rf.id
                    localChanged = true
                }
            }
        }
        val finalFolderPathById = finalFolders.keys.associateWith { id ->
            localFolderPaths[id] ?: remoteFoldersById[id]?.path ?: WindowsFormat.safeFileName(finalFolders.getValue(id).name)
        }

        // Build remote folder path -> local folder id map for applying remote docs.
        val remoteFolderPathToId = HashMap<String, String>()
        remote.folders.forEach { rf ->
            if (finalFolders.containsKey(rf.id)) remoteFolderPathToId[rf.path] = rf.id
            else if (downloadEnabled && !replaceRemote) remoteFolderPathToId[rf.path] = rf.id
        }

        // Plan local documents and their remote paths.
        val allLocalDocs = localBundle.documents
        val localActive = allLocalDocs.filter { it.deletedAt == null }.toMutableList()
        val movedLocalIds = mutableSetOf<String>()
        if (downloadEnabled && !replaceRemote && remote.moves.isNotEmpty()) {
            for ((oldPath, newPath) in remote.moves) {
                val storedId = state.docs.entries.firstOrNull { it.value.path == oldPath }?.key ?: continue
                val rd = remote.docsById[storedId] ?: continue
                if (rd.path != newPath) continue
                val idx = localActive.indexOfFirst { it.id == storedId }
                if (idx < 0) continue
                val doc = localActive[idx]
                val newFolderId = rd.folderPath.takeIf { it.isNotEmpty() }?.let { rf ->
                    remoteFolderPathToId[rf] ?: pathToFolderId[rf]
                }
                val updated = doc.copy(title = rd.title, folderId = newFolderId)
                if (updated != doc) {
                    localActive[idx] = updated
                    localChanged = true
                }
                movedLocalIds.add(storedId)
            }
        }
        val managedLocal = localActive.filter { it.kind != DocKind.TABLE && !it.encrypted }
        val skippedLocalCount = localActive.size - managedLocal.size
        val skippedLocalDocIds = (localActive - managedLocal.toSet()).map { it.id }.toSet()

        val takenPaths = mutableSetOf<String>()
        remote.manifestFiles.keys().forEach { takenPaths.add(it.lowercase()) }
        remote.index.keys().forEach { key ->
            if (!key.endsWith("/")) takenPaths.add(key.lowercase())
        }
        remote.docs.forEach { takenPaths.add(it.path.lowercase()) }
        finalFolders.values.forEach { folder ->
            finalFolderPathById[folder.id]?.let { takenPaths.add(it.lowercase()) }
        }

        val plannedLocal = LinkedHashMap<String, PlannedLocalDoc>()
        for (doc in managedLocal) {
            val folderPath = doc.folderId?.let { finalFolderPathById[it] } ?: ""
            val existingPath = remote.docsById[doc.id]?.path
                ?: remote.indexById[doc.id]
                ?: state.docs[doc.id]?.path
            val plan = planLocalDoc(doc, folderPath, existingPath, takenPaths)
            plannedLocal[doc.id] = plan
            takenPaths.add(plan.path.lowercase())
        }

        val finalDocsById = LinkedHashMap<String, DocumentEntity>()
        allLocalDocs.forEach { finalDocsById[it.id] = it }
        for (doc in localActive) finalDocsById[doc.id] = doc

        val uploads = LinkedHashMap<String, PlannedLocalDoc>()
        val deleteRemotePaths = LinkedHashSet<String>()
        val deleteIndexPaths = LinkedHashSet<String>()
        val finalRemoteDocs = LinkedHashMap<String, FinalRemoteDoc>()
        val deletedLocalDocIds = LinkedHashSet<String>()
        var downloadedDocs = 0

        fun applyRemoteDoc(remoteDoc: RemoteWindowsDoc) {
            val existing = finalDocsById[remoteDoc.id]
            val folderId = remoteDoc.folderPath.takeIf { it.isNotEmpty() }?.let { remoteFolderPathToId[it] }
            val kind = when (remoteDoc.format) {
                WindowsDocFormat.EXCALIDRAW -> DocKind.BOARD
                WindowsDocFormat.MARKDOWN -> DocKind.MARKDOWN
                WindowsDocFormat.EPUB -> DocKind.EPUB
                else -> DocKind.DOC
            }
            val sourceFormat = when (remoteDoc.format) {
                WindowsDocFormat.DOCX_XML -> "docx-xml"
                WindowsDocFormat.MARKDOWN -> "markdown"
                WindowsDocFormat.EXCALIDRAW -> "excalidraw"
                WindowsDocFormat.SQLITE -> "sqlite"
                WindowsDocFormat.EPUB -> "epub"
            }
            val created = remoteDoc.meta.created.takeIf { it > 0 }?.times(1000) ?: existing?.createdAt ?: now
            val modified = remoteDoc.modifiedMs.takeIf { it > 0 } ?: existing?.updatedAt ?: now
            val entity = DocumentEntity(
                id = remoteDoc.id,
                title = remoteDoc.title,
                folderId = folderId,
                parentId = null,
                kind = kind,
                content = remoteDoc.content,
                icon = remoteDoc.icon.ifBlank { existing?.icon.orEmpty() },
                cover = existing?.cover.orEmpty(),
                favorite = remoteDoc.meta.starred > 0,
                pinned = remoteDoc.meta.pinned,
                rating = remoteDoc.meta.rating.coerceIn(0, 5),
                createdAt = created,
                updatedAt = modified,
                lastOpenedAt = existing?.lastOpenedAt ?: 0L,
                deletedAt = null,
                encrypted = false,
                sourceFormat = sourceFormat,
                sortOrder = (remoteDoc.meta.order ?: remoteDoc.meta.rootOrder ?: existing?.sortOrder?.toLong() ?: 0L).toInt(),
                excerpt = if (kind == DocKind.BOARD || kind == DocKind.EPUB) "" else MarkdownParser.excerpt(remoteDoc.content),
                wordCount = if (kind == DocKind.BOARD || kind == DocKind.EPUB) 0 else MarkdownParser.wordCount(remoteDoc.content),
                reminderAt = existing?.reminderAt,
                epubChapter = remoteDoc.meta.epubChapter,
                epubStart = remoteDoc.meta.epubStart,
            )
            if (remoteDoc.format == WindowsDocFormat.EPUB && remoteDoc.rawBytes.isNotEmpty()) {
                runCatching { repository.saveEpubBytes(remoteDoc.id, remoteDoc.rawBytes) }
            }
            val changed = existing != entity
            finalDocsById[remoteDoc.id] = entity
            finalRemoteDocs[remoteDoc.id] = FinalRemoteDoc(remoteDoc.path, remoteDoc.remoteFp, remoteDoc.folderPath, remoteDoc.remoteSig)
            if (changed) localChanged = true
            downloadedDocs++
        }

        fun queueUpload(plan: PlannedLocalDoc) {
            uploads[plan.doc.id] = plan
        }

        // Local docs previously synced but now missing/trashed on Android.
        for ((id, stored) in state.docs) {
            val active = managedLocal.firstOrNull { it.id == id }
            if (active != null) continue
            val remoteDoc = remote.docsById[id] ?: continue
            if (action == SyncAction.UPLOAD || replaceRemote) continue
            if (action == SyncAction.DOWNLOAD || replaceLocal) continue
            // Bidirectional.
            val remoteChanged = remoteDoc.remoteFp != stored.remoteFp
            if (!remoteChanged) {
                deleteRemotePaths.add(remoteDoc.path)
                deleteIndexPaths.add(remoteDoc.path)
                deletedLocalDocIds.add(id)
            } else {
                val policy = settings.syncConflict
                when {
                    policy == "localWins" -> {
                        deleteRemotePaths.add(remoteDoc.path)
                        deleteIndexPaths.add(remoteDoc.path)
                        deletedLocalDocIds.add(id)
                    }
                    else -> applyRemoteDoc(remoteDoc)
                }
            }
        }

        if (replaceRemote) {
            // Overwrite cloud with local managed documents; delete other remote managed docs below.
            plannedLocal.values.forEach { queueUpload(it) }
            finalDocsById.forEach { (id, doc) ->
                if (id in skippedLocalDocIds || doc.deletedAt != null) return@forEach
                val plan = plannedLocal[id] ?: return@forEach
                // final remote info is filled after upload.
            }
            val targetPaths = plannedLocal.values.map { it.path.lowercase() }.toSet()
            remote.docs.forEach { rd ->
                if (rd.path.lowercase() !in targetPaths) {
                    deleteRemotePaths.add(rd.path)
                    deleteIndexPaths.add(rd.path)
                }
            }
        } else {
            for (rd in remote.docs) {
                val plan = plannedLocal[rd.id]
                if (plan != null) {
                    val baseline = state.docs[rd.id]
                    val remoteChanged = baseline == null || rd.remoteFp != baseline.remoteFp
                    val localChangedSince = baseline == null || plan.localFp != baseline.localFp
                    val pathChanged = plan.path != rd.path
                    when (action) {
                        SyncAction.UPLOAD -> {
                            if (baseline == null || localChangedSince || pathChanged) queueUpload(plan)
                            finalRemoteDocs[rd.id] = FinalRemoteDoc(rd.path, rd.remoteFp, rd.folderPath, rd.remoteSig)
                        }
                        SyncAction.DOWNLOAD -> {
                            applyRemoteDoc(rd)
                        }
                        SyncAction.BIDIRECTIONAL -> {
                            if (rd.id in movedLocalIds) {
                                finalRemoteDocs[rd.id] = FinalRemoteDoc(rd.path, rd.remoteFp, rd.folderPath, rd.remoteSig)
                            } else when {
                                !localChangedSince && !remoteChanged && !pathChanged -> {
                                    finalRemoteDocs[rd.id] = FinalRemoteDoc(rd.path, rd.remoteFp, rd.folderPath, rd.remoteSig)
                                }
                                localChangedSince && !remoteChanged -> queueUpload(plan)
                                !localChangedSince && remoteChanged -> applyRemoteDoc(rd)
                                else -> {
                                    val policy = settings.syncConflict
                                    when {
                                        policy == "localWins" -> queueUpload(plan)
                                        policy == "remoteWins" -> applyRemoteDoc(rd)
                                        policy == "newerWins" -> {
                                            if (plan.doc.updatedAt >= rd.modifiedMs) queueUpload(plan) else applyRemoteDoc(rd)
                                        }
                                        else -> {
                                            // keepBoth: keep local and upload it, plus keep the remote version as a local conflict copy.
                                            queueUpload(plan)
                                            val copyId = UUID.randomUUID().toString()
                                            val copyEntity = DocumentEntity(
                                                id = copyId,
                                                title = "${plan.doc.title}（冲突副本）",
                                                folderId = plan.doc.folderId,
                                                parentId = null,
                                                kind = if (rd.format == WindowsDocFormat.EXCALIDRAW) DocKind.BOARD else if (rd.format == WindowsDocFormat.EPUB) DocKind.EPUB else DocKind.MARKDOWN,
                                                content = rd.content,
                                                icon = rd.icon,
                                                favorite = false,
                                                pinned = false,
                                                rating = 0,
                                                createdAt = now,
                                                updatedAt = now,
                                                sourceFormat = when (rd.format) {
                                                    WindowsDocFormat.DOCX_XML -> "docx-xml"
                                                    WindowsDocFormat.EXCALIDRAW -> "excalidraw"
                                                    WindowsDocFormat.EPUB -> "epub"
                                                    else -> "markdown"
                                                },
                                                sortOrder = plan.doc.sortOrder + 1,
                                                excerpt = if (rd.format == WindowsDocFormat.EXCALIDRAW) "" else MarkdownParser.excerpt(rd.content),
                                                wordCount = if (rd.format == WindowsDocFormat.EXCALIDRAW) 0 else MarkdownParser.wordCount(rd.content),
                                            )
                                            finalDocsById[copyId] = copyEntity
                                            val copyFolderPath = copyEntity.folderId?.let { finalFolderPathById[it] } ?: ""
                                            val copyPlan = planLocalDoc(copyEntity, copyFolderPath, null, takenPaths)
                                            takenPaths.add(copyPlan.path.lowercase())
                                            queueUpload(copyPlan)
                                            finalRemoteDocs[rd.id] = FinalRemoteDoc(rd.path, rd.remoteFp, rd.folderPath, rd.remoteSig)
                                            localChanged = true
                                        }
                                    }
                                }
                            }
                        }
                        else -> {}
                    }
                } else {
                    val localExisting = finalDocsById[rd.id]
                    val localDeletedOrMissing = localExisting == null || localExisting.deletedAt != null
                    val deletedInTrashButActiveMissing = localDeletedOrMissing && state.docs.containsKey(rd.id)
                    when (action) {
                        SyncAction.UPLOAD, SyncAction.OVERWRITE_REMOTE -> {
                            // Keep remote-only docs untouched.
                        }
                        SyncAction.DOWNLOAD -> applyRemoteDoc(rd)
                        SyncAction.BIDIRECTIONAL -> {
                            if (deletedInTrashButActiveMissing && state.docs[rd.id]?.remoteFp == rd.remoteFp) {
                                // Local was deleted and remote did not change: keep the local deletion.
                            } else {
                                applyRemoteDoc(rd)
                            }
                        }
                        else -> {}
                    }
                }
            }
            // Local docs that have no remote counterpart.
            for (plan in plannedLocal.values) {
                val rd = remote.docsById[plan.doc.id]
                if (rd != null) continue
                val baseline = state.docs[plan.doc.id]
                when (action) {
                    SyncAction.UPLOAD, SyncAction.BIDIRECTIONAL -> queueUpload(plan)
                    SyncAction.DOWNLOAD -> {}
                    else -> {}
                }
                if (baseline != null && action == SyncAction.BIDIRECTIONAL) {
                    // Remote deleted this document; propagate deletion if local did not change.
                    val localUnchanged = plan.localFp == baseline.localFp
                    if (localUnchanged) {
                        queueUpload(plan) // overwritten below if deletion wins
                        uploads.remove(plan.doc.id)
                        finalDocsById.remove(plan.doc.id)
                        deletedLocalDocIds.add(plan.doc.id)
                        localChanged = true
                    } else {
                        queueUpload(plan)
                    }
                }
            }
        }

        // Ensure any remote folder path referenced by applied docs exists.
        // (remote.folders already includes implicit folders from loadRemote.)

        // Assets: large files are streamed to disk by loadRemote; decide which local files need uploading.
        val knownAssetHashes = remote.assetHashes
        val pendingDownloadClouds = remote.assetDownloads.mapTo(mutableSetOf()) { it.first }
        val assetFiles = repository.listAssetFiles().associateBy { it.name }
        var uploadedAssets = 0
        val uploadedAssetClouds = LinkedHashSet<String>()
        val assetUploads = LinkedHashSet<String>()
        if (uploadEnabled) {
            if (replaceRemote) {
                assetFiles.keys.forEach { assetUploads.add(it) }
            } else {
                for ((localName, file) in assetFiles) {
                    val cloudPath = assetMap.cloudFor(localName)
                    if (cloudPath in pendingDownloadClouds) continue
                    val stamp = assetStamp(file)
                    val hash = knownAssetHashes[cloudPath]
                        ?: state.assetHashes[cloudPath]?.takeIf { it.isNotBlank() && state.assetStamps[cloudPath] == stamp }
                        ?: WindowsHash.ofFile(file).also { knownAssetHashes[cloudPath] = it }
                    val manifestObj = remote.manifestFiles.optJSONObject(cloudPath)
                    val remoteSig = remote.assetSigs[cloudPath]
                    val matchesRemote = manifestObjectMatchesValues(manifestObj, file.length(), hash)
                    val remoteUnchanged = remoteSig != null && remoteSig.isNotBlank() && remoteSig == state.assetSigs[cloudPath]
                    val same = matchesRemote || (remoteUnchanged && hash == state.assetHashes[cloudPath])
                    if (!same) assetUploads.add(localName)
                }
            }
        }
        val assetDeletes = LinkedHashSet<String>()
        if (replaceRemote) {
            val targetCloud = assetFiles.keys.map { assetMap.cloudFor(it) }.toSet()
            remote.assetSigs.keys.forEach { cloud ->
                if (cloud !in targetCloud) assetDeletes.add(cloud)
            }
        }

        // Build/write remote changes when uploading.
        val remoteIndex = JSONObject(remote.index.toString())
        val manifestFiles = JSONObject(remote.manifestFiles.toString())
        val manifestRoot = remote.manifest?.let { JSONObject(it.toString()) } ?: JSONObject()
        val manifestMoves = if (replaceRemote) JSONObject() else {
            remote.manifest?.optJSONObject("moves")?.let { JSONObject(it.toString()) } ?: JSONObject()
        }
        fun recordMove(oldPath: String, newPath: String) {
            if (oldPath.isBlank() || newPath.isBlank() || oldPath == newPath) return
            val keys = manifestMoves.keys().asSequence().toList()
            for (key in keys) {
                if (manifestMoves.optString(key) == newPath) manifestMoves.remove(key)
            }
            manifestMoves.remove(newPath)
            manifestMoves.put(oldPath, newPath)
            manifestFiles.remove(oldPath)
        }
        if (replaceRemote) {
            val keys = manifestFiles.keys().asSequence().toList()
            keys.forEach { manifestFiles.remove(it) }
            val indexKeys = remoteIndex.keys().asSequence().toList()
            indexKeys.forEach { remoteIndex.remove(it) }
        }
        val uploadedDocInfo = HashMap<String, UploadedRemoteInfo>()
        var uploadedDocs = 0
        var remoteFilesChanged = false

        // Prepare asset cloud paths and upload assets first.
        if (uploadEnabled) {
            var assetIndex = 0
            for (localName in assetUploads) {
                val file = assetFiles[localName] ?: repository.assetFile(localName).takeIf { it.isFile } ?: continue
                assetIndex++
                onProgress("上传附件 $assetIndex/${assetUploads.size}（${file.length() / 1024} KB）")
                val bytes = file.readBytes()
                val cloudPath = assetMap.cloudFor(localName)
                store.put(cloudPath, bytes)
                putManifestSig(manifestFiles, cloudPath, bytes, now)
                knownAssetHashes[cloudPath] = WindowsHash.ofBytes(bytes)
                uploadedAssetClouds.add(cloudPath)
                uploadedAssets++
                remoteFilesChanged = true
            }
            for (cloudPath in assetDeletes) {
                store.delete(cloudPath)
                manifestFiles.remove(cloudPath)
                remoteFilesChanged = true
            }
            // Update/cleanup index keys for folders.
            val folderPathKeys = finalFolders.values.mapNotNull { finalFolderPathById[it.id] }.toSet()
            if (replaceRemote) {
                finalFolders.values.forEach { folder ->
                    val path = finalFolderPathById[folder.id] ?: return@forEach
                    val key = "$path/"
                    val existing = remoteIndex.optJSONObject(key)
                    remoteIndex.put(key, buildFolderIndexEntry(existing, folder, path))
                    remoteFilesChanged = true
                }
            } else {
                // Add/update local folders.
                for (folder in finalFolders.values) {
                    val remoteFolder = remoteFoldersById[folder.id]
                    val path = finalFolderPathById[folder.id] ?: continue
                    if (remoteFolder == null || remoteFolder.path != path) {
                        val oldKey = remoteFolder?.path?.let { "$it/" }
                            ?: state.folders[folder.id]?.takeIf { it.isNotBlank() && it != path }?.let { "$it/" }
                        if (oldKey != null && oldKey != "$path/") {
                            remoteIndex.remove(oldKey)
                        }
                        val key = "$path/"
                        val existing = remoteIndex.optJSONObject(key)
                        remoteIndex.put(key, buildFolderIndexEntry(existing, folder, path))
                        remoteFilesChanged = true
                    }
                }
            }
            // Upload/create index entries.
            for (plan in uploads.values) {
                val existingMeta = (plan.oldPath?.let { remote.index.optJSONObject(it) } ?: remote.index.optJSONObject(plan.path))
                val meta = buildUploadMeta(existingMeta, plan.doc, plan.folderPath)
                val indexEntry = mergeDocIndexEntry(existingMeta, meta, plan.folderPath)
                val oldKey = when {
                    plan.oldPath != null && plan.oldPath != plan.path -> plan.oldPath
                    else -> null
                }
                if (oldKey != null) {
                    remoteIndex.remove(oldKey)
                    deleteIndexPaths.add(oldKey)
                    deleteRemotePaths.add(oldKey)
                    recordMove(oldKey, plan.path)
                }
                remoteIndex.put(plan.path, indexEntry)
                remoteFilesChanged = true
            }
            if (replaceRemote) {
                // Remove folder entries that aren't part of this library.
                remoteIndex.keys().asSequence().toList().forEach { key ->
                    if (key.endsWith("/") && key.trimEnd('/') !in folderPathKeys) {
                        remoteIndex.remove(key)
                    }
                }
            }
            // Handle remote deletes.
            for (path in deleteIndexPaths) remoteIndex.remove(path)
            for (path in deleteRemotePaths) {
                store.delete(path)
                manifestFiles.remove(path)
                remoteFilesChanged = true
            }
            // Format file.
            val formatBytes = remote.formatBytes ?: "{\"format\": 4}\n".toByteArray(Charsets.UTF_8)
            if (remote.formatBytes == null) {
                store.put(WIN_FORMAT, formatBytes)
                putManifestSig(manifestFiles, WIN_FORMAT, formatBytes, now)
                remoteFilesChanged = true
            }
            // Index file.
            if (remoteFilesChanged || remote.indexBytes == null) {
                onProgress("更新云端索引…")
                val indexBytes = (remoteIndex.toString(2) + "\n").toByteArray(Charsets.UTF_8)
                store.put(WIN_INDEX, indexBytes)
                putManifestSig(manifestFiles, WIN_INDEX, indexBytes, now)
                remoteFilesChanged = true
            }
            // Document uploads.
            val assetCloudPath: (String) -> String = { local -> assetMap.cloudFor(local) }
            val docUploadItems = uploads.values.map { plan ->
                plan to serializeUpload(plan, assetCloudPath)
            }
            if (docUploadItems.isNotEmpty()) {
                val toPut = mutableListOf<Pair<PlannedLocalDoc, ByteArray>>()
                val skippedEpub = mutableListOf<Pair<PlannedLocalDoc, ByteArray>>()
                for (item in docUploadItems) {
                    val skip = item.first.format == WindowsDocFormat.EPUB && !replaceRemote &&
                        manifestObjectMatchesBytes(manifestFiles.optJSONObject(item.first.path), item.second)
                    if (skip) skippedEpub.add(item) else toPut.add(item)
                }
                if (toPut.isNotEmpty()) {
                    uploadInBatches(store, toPut.map { it.first.path to it.second }, "上传文档", onProgress)
                    for ((plan, bytes) in toPut) putManifestSig(manifestFiles, plan.path, bytes, plan.doc.updatedAt)
                }
                for ((plan, bytes) in docUploadItems) {
                    uploadedDocs++
                    remoteFilesChanged = true
                    if (manifestMoves.has(plan.path)) manifestMoves.remove(plan.path)
                    val existingMeta = (plan.oldPath?.let { remote.index.optJSONObject(it) } ?: remote.index.optJSONObject(plan.path))
                    val meta = buildUploadMeta(existingMeta, plan.doc, plan.folderPath)
                    val remoteTitle = if (plan.format == WindowsDocFormat.DOCX_XML) plan.doc.title.ifBlank { WindowsFormat.titleFromFileName(plan.path) }
                        else WindowsFormat.titleFromFileName(plan.path)
                    val remoteIcon = if (plan.format == WindowsDocFormat.DOCX_XML) plan.doc.icon else ""
                    val remoteFp = remoteFingerprint(plan.path, bytes, meta, remoteTitle, remoteIcon)
                    val remoteSig = remoteMetadataSig(plan.path, meta, manifestFiles.optJSONObject(plan.path))
                    uploadedDocInfo[plan.doc.id] = UploadedRemoteInfo(plan.path, remoteFp)
                    finalRemoteDocs[plan.doc.id] = FinalRemoteDoc(plan.path, remoteFp, plan.folderPath, remoteSig)
                }
            }
        }

        // Record remote-only docs that remain untouched on upload action for state? not local docs.
        // Build final local bundle and apply if needed.
        val finalComments = localBundle.comments
        val finalVersions = localBundle.versions
        val finalEvents = localBundle.events
        val finalTemplates = localBundle.templates
        val finalAi = localBundle.aiMessages

        val finalDocsList = finalDocsById.values.toList()
        if (localChanged) {
            onProgress("更新本机资料库…")
            val bundle = LibraryBundle(
                version = 1,
                exportedAt = now,
                folders = finalFolders.values.toList(),
                documents = finalDocsList,
                comments = finalComments,
                versions = finalVersions,
                events = finalEvents,
                templates = finalTemplates,
                aiMessages = finalAi,
            )
            repository.importSyncedLibrary(bundle)
        }

        val quietPlan = planQuietSync(
            store,
            manifestFiles,
            state,
            settings,
            action,
            uploadEnabled,
            now,
            onProgress,
        )
        applyQuietPlanLocal(quietPlan)
        downloadRemoteAssets(store, remote, onProgress)
        if (uploadEnabled && (remoteFilesChanged || quietPlan.manifestChanged || remote.manifest == null)) {
            onProgress("更新云端同步清单…")
            manifestRoot.put("version", 1)
            manifestRoot.put("updated", nowSec)
            manifestRoot.put("files", manifestFilesForWrite(manifestFiles))
            val moveKeys = manifestMoves.keys().asSequence().toList()
            for (key in moveKeys) {
                val target = manifestMoves.optString(key)
                if (manifestFiles.has(key) || target.isBlank() || !manifestFiles.has(target)) {
                    manifestMoves.remove(key)
                }
            }
            if (manifestMoves.length() > 0) manifestRoot.put("moves", manifestMoves) else manifestRoot.remove("moves")
            val manifestBytes = (manifestRoot.toString(2) + "\n").toByteArray(Charsets.UTF_8)
            store.put(WIN_MANIFEST, manifestBytes)
            remoteFilesChanged = true
        }

        // Build new sync state.
        val newDocsState = LinkedHashMap<String, StoredDocState>()
        for ((id, remoteInfo) in finalRemoteDocs) {
            val doc = finalDocsById[id]?.takeIf { it.deletedAt == null } ?: continue
            if (id in skippedLocalDocIds || doc.kind == DocKind.TABLE || doc.encrypted) continue
            val localFp = fingerprintLocal(doc, remoteInfo.path, remoteInfo.folderPath)
            newDocsState[id] = StoredDocState(remoteInfo.path, localFp, remoteInfo.remoteFp, remoteInfo.remoteSig)
        }
        // Also keep unchanged state entries for remote docs that still exist on cloud and remain mapped.
        // (State for docs not touched above but unchanged is already preserved via finalRemoteDocs only where
        // they were evaluated; local-only docs without remote are intentionally omitted.)
        for (plan in plannedLocal.values) {
            val id = plan.doc.id
            if (id in newDocsState || id in deletedLocalDocIds) continue
            val remoteInfo = finalRemoteDocs[id] ?: continue
            newDocsState[id] = StoredDocState(
                remoteInfo.path,
                fingerprintLocal(plan.doc, remoteInfo.path, remoteInfo.folderPath),
                remoteInfo.remoteFp,
                remoteInfo.remoteSig,
            )
        }
        val newFolderState = LinkedHashMap<String, String>()
        finalFolders.values.forEach { folder ->
            finalFolderPathById[folder.id]?.let { newFolderState[folder.id] = it }
        }
        val newAssetSigs = LinkedHashMap<String, String>()
        val newAssetHashes = LinkedHashMap<String, String>()
        val newAssetStamps = LinkedHashMap<String, String>()
        val newAssetMap = LinkedHashMap(assetMap.localToCloud)
        val finalAssetFiles = repository.listAssetFiles().associateBy { it.name }
        for ((localName, file) in finalAssetFiles) {
            val cloudPath = assetMap.cloudFor(localName)
            newAssetMap[localName] = cloudPath
            val stamp = assetStamp(file)
            newAssetStamps[cloudPath] = stamp
            val hash = knownAssetHashes[cloudPath]
                ?: state.assetHashes[cloudPath]?.takeIf { it.isNotBlank() && state.assetStamps[cloudPath] == stamp }
                ?: WindowsHash.ofFile(file).also { knownAssetHashes[cloudPath] = it }
            newAssetHashes[cloudPath] = hash
            val sig = if (cloudPath in uploadedAssetClouds) {
                manifestObjectSig(manifestFiles.optJSONObject(cloudPath))
            } else {
                remote.assetSigs[cloudPath].orEmpty()
            }
            if (sig.isNotBlank()) newAssetSigs[cloudPath] = sig
        }
        val newState = StoredState(
            lastSyncAt = now,
            docs = newDocsState,
            folders = newFolderState,
            assets = newAssetMap,
            assetSigs = newAssetSigs,
            assetHashes = newAssetHashes,
            assetStamps = newAssetStamps,
            quietFiles = quietPlan.quietFiles,
        )
        saveState(newState)
        settingsStore.update { it.copy(syncLastAt = now) }

        val skipped = skippedLocalCount + remote.skippedCount
        val suffixParts = mutableListOf<String>()
        if (skippedLocalCount > 0) suffixParts.add("跳过 $skippedLocalCount 个 Android 数据表/加密文档")
        if (remote.skippedCount > 0) suffixParts.add("跳过 ${remote.skippedCount} 个 Windows 数据表文件")
        val suffix = if (suffixParts.isEmpty()) "" else "；" + suffixParts.joinToString("，")
        val assetSuffix = if (remote.assetDownloads.isNotEmpty()) "，下载附件 ${remote.assetDownloads.size} 个" else ""
        val message = when (action) {
            SyncAction.UPLOAD -> "已上传到 ${store.label}（Windows 兼容目录）$suffix"
            SyncAction.OVERWRITE_REMOTE -> "已用本机覆盖 Windows 云端目录（${store.label}）$suffix"
            SyncAction.DOWNLOAD -> "已从 ${store.label} 读取 Windows 同步目录：下载 $downloadedDocs 篇$assetSuffix$suffix"
            SyncAction.BIDIRECTIONAL -> "Windows 兼容同步完成：上传 $uploadedDocs 篇，下载 $downloadedDocs 篇$assetSuffix$suffix"
            SyncAction.OVERWRITE_LOCAL -> "已用 Windows 云端目录覆盖本地（${store.label}）$suffix"
        }
        SyncReport(
            uploaded = uploadedDocs > 0 || uploadedAssets > 0,
            downloaded = downloadedDocs > 0,
            documentCount = finalDocsById.values.count { it.deletedAt == null },
            folderCount = finalFolders.size,
            message = message,
        )
    }

    private suspend fun overwriteLocal(
        local: LibraryBundle,
        remote: RemoteWindowsBundle,
        assetMap: AssetMap,
        label: String,
        action: SyncAction,
        state: StoredState,
        now: Long,
        onProgress: (String) -> Unit,
    ): Pair<SyncReport, StoredState> {
        val finalFolders = LinkedHashMap<String, FolderEntity>()
        val pathToId = HashMap<String, String>()
        remote.folders.sortedBy { it.path.count { ch -> ch == '/' } }.forEach { rf ->
            val parentId = rf.parentPath?.let { pathToId[it] }
            finalFolders[rf.id] = FolderEntity(
                id = rf.id,
                name = rf.name,
                parentId = parentId,
                sortOrder = (rf.meta.order ?: rf.meta.rootOrder ?: 0L).toInt(),
                createdAt = rf.meta.created.takeIf { it > 0 }?.times(1000) ?: now,
                updatedAt = rf.meta.modified.takeIf { it > 0 }?.times(1000) ?: now,
            )
            pathToId[rf.path] = rf.id
        }
        val finalDocsById = LinkedHashMap<String, DocumentEntity>()
        val newDocsState = LinkedHashMap<String, StoredDocState>()
        val finalRemoteDocs = HashMap<String, FinalRemoteDoc>()
        var downloaded = 0
        for (rd in remote.docs) {
            val existing = local.documents.firstOrNull { it.id == rd.id }
            val kind = when (rd.format) {
                WindowsDocFormat.EXCALIDRAW -> DocKind.BOARD
                WindowsDocFormat.MARKDOWN -> DocKind.MARKDOWN
                WindowsDocFormat.EPUB -> DocKind.EPUB
                else -> DocKind.DOC
            }
            val entity = DocumentEntity(
                id = rd.id,
                title = rd.title,
                folderId = rd.folderPath.takeIf { it.isNotEmpty() }?.let { pathToId[it] },
                parentId = null,
                kind = kind,
                content = rd.content,
                icon = rd.icon.ifBlank { existing?.icon.orEmpty() },
                cover = existing?.cover.orEmpty(),
                favorite = rd.meta.starred > 0,
                pinned = rd.meta.pinned,
                rating = rd.meta.rating.coerceIn(0, 5),
                createdAt = rd.meta.created.takeIf { it > 0 }?.times(1000) ?: now,
                updatedAt = rd.modifiedMs.takeIf { it > 0 } ?: now,
                sourceFormat = when (rd.format) {
                    WindowsDocFormat.DOCX_XML -> "docx-xml"
                    WindowsDocFormat.MARKDOWN -> "markdown"
                    WindowsDocFormat.EXCALIDRAW -> "excalidraw"
                    WindowsDocFormat.SQLITE -> "sqlite"
                    WindowsDocFormat.EPUB -> "epub"
                },
                sortOrder = (rd.meta.order ?: rd.meta.rootOrder ?: 0L).toInt(),
                excerpt = if (kind == DocKind.BOARD || kind == DocKind.EPUB) "" else MarkdownParser.excerpt(rd.content),
                wordCount = if (kind == DocKind.BOARD || kind == DocKind.EPUB) 0 else MarkdownParser.wordCount(rd.content),
                epubChapter = rd.meta.epubChapter,
                epubStart = rd.meta.epubStart,
            )
            if (rd.format == WindowsDocFormat.EPUB && rd.rawBytes.isNotEmpty()) {
                runCatching { repository.saveEpubBytes(rd.id, rd.rawBytes) }
            }
            finalDocsById[rd.id] = entity
            finalRemoteDocs[rd.id] = FinalRemoteDoc(rd.path, rd.remoteFp, rd.folderPath, rd.remoteSig)
            downloaded++
        }
        val bundle = LibraryBundle(
            version = 1,
            exportedAt = now,
            folders = finalFolders.values.toList(),
            documents = finalDocsById.values.toList(),
            comments = local.comments,
            versions = local.versions,
            events = local.events,
            templates = local.templates,
            aiMessages = local.aiMessages,
        )
        repository.importSyncedLibrary(bundle)
        val docsState = LinkedHashMap<String, StoredDocState>()
        for ((id, info) in finalRemoteDocs) {
            val doc = finalDocsById[id] ?: continue
            docsState[id] = StoredDocState(
                info.path,
                fingerprintLocal(doc, info.path, info.folderPath),
                info.remoteFp,
                info.remoteSig,
            )
        }
        val folderState = LinkedHashMap<String, String>()
        finalFolders.values.forEach { folder ->
            folderState[folder.id] = remote.folders.firstOrNull { it.id == folder.id }?.path
                ?: WindowsFormat.safeFileName(folder.name)
        }
        val assetFiles = repository.listAssetFiles().associateBy { it.name }
        val assetState = LinkedHashMap<String, String>()
        val assetSigsState = LinkedHashMap<String, String>()
        val assetHashesState = LinkedHashMap<String, String>()
        val assetStampsState = LinkedHashMap<String, String>()
        for (cloudPath in remote.assetSigs.keys) {
            val localName = assetMap.localFor(cloudPath)
            val file = assetFiles[localName] ?: continue
            val stamp = assetStamp(file)
            assetState[localName] = cloudPath
            assetStampsState[cloudPath] = stamp
            assetHashesState[cloudPath] = remote.assetHashes[cloudPath]
                ?: state.assetHashes[cloudPath]?.takeIf { it.isNotBlank() && state.assetStamps[cloudPath] == stamp }
                ?: WindowsHash.ofFile(file)
            remote.assetSigs[cloudPath]?.takeIf { it.isNotBlank() }?.let { assetSigsState[cloudPath] = it }
        }
        for ((localName, file) in assetFiles) {
            if (localName in assetState) continue
            val cloudPath = assetMap.cloudFor(localName)
            assetState[localName] = cloudPath
            assetStampsState[cloudPath] = assetStamp(file)
            assetHashesState[cloudPath] = WindowsHash.ofFile(file)
        }
        val newState = StoredState(
            lastSyncAt = now,
            docs = docsState,
            folders = folderState,
            assets = assetState,
            assetSigs = assetSigsState,
            assetHashes = assetHashesState,
            assetStamps = assetStampsState,
        )
        settingsStore.update { it.copy(syncLastAt = now) }
        val skipped = remote.skippedCount
        val suffix = if (skipped > 0) "；跳过 $skipped 个 Windows 数据表文件" else ""
        val report = SyncReport(
            uploaded = false,
            downloaded = true,
            documentCount = finalDocsById.size,
            folderCount = finalFolders.size,
            message = "已用 Windows 云端目录覆盖本地（${label.trimEnd('/')}）：下载 $downloaded 篇$suffix",
        )
        return report to newState
    }

    private suspend fun loadRemote(
        store: WindowsObjectStore,
        assetMap: AssetMap,
        state: StoredState,
        local: LibraryBundle,
        localAssetFiles: Map<String, File>,
        action: SyncAction,
        onProgress: (String) -> Unit,
    ): RemoteWindowsBundle {
        onProgress("读取云端清单…")
        val (indexBytes, manifestBytes, formatBytes) = coroutineScope {
            val indexDeferred = async { store.get(WIN_INDEX) }
            val manifestDeferred = async { store.get(WIN_MANIFEST) }
            val formatDeferred = async { store.get(WIN_FORMAT) }
            Triple(indexDeferred.await(), manifestDeferred.await(), formatDeferred.await())
        }
        val index = indexBytes?.let { runCatching { JSONObject(String(it, Charsets.UTF_8)) }.getOrNull() } ?: JSONObject()
        val manifest = manifestBytes?.let { bytes ->
            runCatching { JSONObject(sanitizeManifestJson(String(bytes, Charsets.UTF_8))) }.getOrNull()
        }
        val manifestFiles = manifest?.optJSONObject("files")?.let { JSONObject(it.toString()) } ?: JSONObject()
        val manifestMoves = LinkedHashMap<String, String>()
        manifest?.optJSONObject("moves")?.keys()?.asSequence()?.forEach { oldPath ->
            val newPath = manifest.optJSONObject("moves")?.optString(oldPath).orEmpty()
            if (oldPath.isNotBlank() && newPath.isNotBlank() && oldPath != newPath) manifestMoves[oldPath] = newPath
        }

        val indexById = HashMap<String, String>()
        index.keys().asSequence().forEach { key ->
            if (!key.endsWith("/")) {
                val id = index.optJSONObject(key)?.optString("id").orEmpty()
                if (id.isNotBlank()) indexById.putIfAbsent(id, key)
            }
        }

        // Assets listed in the Windows manifest, streamed to disk only when needed.
        val assetSigs = LinkedHashMap<String, String>()
        val assetHashes = LinkedHashMap<String, String>()
        val remoteAssetLocalNames = LinkedHashSet<String>()
        val assetKeys = manifestFiles.keys().asSequence()
            .filter { isSyncedAssetPath(it) }
            .toList()
        val assetDownloads = mutableListOf<Pair<String, String>>()
        for (cloudPath in assetKeys) {
            val manifestObj = manifestFiles.optJSONObject(cloudPath)
            val sig = assetMetadataSig(cloudPath, manifestObj)
            assetSigs[cloudPath] = sig
            val localName = assetMap.localFor(cloudPath)
            remoteAssetLocalNames.add(localName)
            val file = localAssetFiles[localName]
            val manifestHash = manifestHashToken(manifestObj)
            val manifestSize = manifestObj?.optLong("size", Long.MIN_VALUE) ?: Long.MIN_VALUE
            val stateHash = state.assetHashes[cloudPath]
            val stamp = file?.let { assetStamp(it) }
            val remoteUnchanged = sig.isNotBlank() && state.assetSigs[cloudPath] == sig
            var hashComputed = false
            var localHash: String? = null
            fun ensureLocalHash(): String? {
                if (!hashComputed && file != null) {
                    hashComputed = true
                    localHash = WindowsHash.ofFile(file)
                    if (localHash != null) assetHashes[cloudPath] = localHash!!
                }
                return localHash
            }
            var matchesRemote = false
            if (file != null && manifestHash.isNotBlank() && manifestSize == file.length()) {
                val shortcut = stamp != null && stamp == state.assetStamps[cloudPath] &&
                    stateHash != null && stateHash == manifestHash
                if (shortcut) {
                    matchesRemote = true
                    hashComputed = true
                    localHash = stateHash
                    if (stateHash != null) assetHashes[cloudPath] = stateHash
                } else {
                    matchesRemote = ensureLocalHash() == manifestHash
                }
            }
            val localSameAsState = when {
                hashComputed -> stateHash != null && stateHash.isNotBlank() && localHash == stateHash
                stamp != null && stamp == state.assetStamps[cloudPath] ->
                    stateHash != null && stateHash.isNotBlank()
                else -> false
            }
            val skip = when {
                action == SyncAction.UPLOAD || action == SyncAction.OVERWRITE_REMOTE -> true
                file == null -> false
                matchesRemote -> true
                action == SyncAction.DOWNLOAD || action == SyncAction.OVERWRITE_LOCAL -> remoteUnchanged && localSameAsState
                else -> remoteUnchanged
            }
            if (!skip) assetDownloads.add(cloudPath to localName)
        }
        val expectedAssetBytes = assetDownloads.sumOf { (cloudPath, _) ->
            manifestFiles.optJSONObject(cloudPath)?.optLong("size", 0L) ?: 0L
        }

        // Candidate document paths from manifest and index.
        val candidates = LinkedHashSet<String>()
        manifestFiles.keys().asSequence().forEach { path ->
            if (!WindowsFormat.isInternalPath(path) && WindowsFormat.isDocumentPath(path)) candidates.add(path)
        }
        index.keys().asSequence().forEach { path ->
            if (!path.endsWith("/") && !WindowsFormat.isInternalPath(path) && WindowsFormat.isDocumentPath(path)) candidates.add(path)
        }

        val docCandidates = mutableListOf<RemoteDocCandidate>()
        var skippedRemoteTables = 0
        for (path in candidates) {
            val format = WindowsFormat.formatOf(path) ?: continue
            if (format == WindowsDocFormat.SQLITE) {
                // Leave Windows data tables untouched for the desktop app.
                skippedRemoteTables++
                continue
            }
            val metaObj = index.optJSONObject(path)
            val manifestObj = manifestFiles.optJSONObject(path)
            val rawMeta = parseMeta(metaObj, indexById.entries.firstOrNull { it.value == path }?.key ?: stableId("doc:$path"))
                .let { m ->
                    if (m.modified == 0L) {
                        val modNanos = manifestObj?.optLong("modified", 0L) ?: 0L
                        if (modNanos > 0) m.copy(modified = modNanos / 1_000_000_000L) else m
                    } else m
                }
            val id = indexById.entries.firstOrNull { it.value == path }?.key ?: rawMeta.id
            val normalizedMeta = rawMeta.copy(id = id)
            val preSig = remoteMetadataSig(path, normalizedMeta, manifestObj)
            val stored = state.docs[id]
            val epubLocalFile = if (format == WindowsDocFormat.EPUB) repository.epubFile(id) else null
            val epubLocalSame = epubLocalFile != null && epubLocalFile.isFile &&
                manifestObjectMatchesFile(manifestObj, epubLocalFile)
            val metadataOnly = when (action) {
                SyncAction.OVERWRITE_REMOTE -> true
                SyncAction.UPLOAD -> stored == null || (stored.path == path && stored.remoteFp.isNotBlank())
                SyncAction.BIDIRECTIONAL ->
                    (epubLocalSame && stored != null && stored.path == path) ||
                        (preSig.isNotBlank() && stored != null && stored.path == path &&
                            stored.remoteSig == preSig && stored.remoteFp.isNotBlank())
                else -> false
            }
            docCandidates.add(
                RemoteDocCandidate(
                    path = path,
                    format = format,
                    meta = normalizedMeta,
                    id = id,
                    manifestObj = manifestObj,
                    preSig = preSig,
                    metadataOnly = metadataOnly,
                ),
            )
        }

        val docDownloads = docCandidates.filter { !it.metadataOnly }.map { it.path }
        val docBytes = if (docDownloads.isNotEmpty()) {
            downloadInBatches(store, docDownloads, "下载文档", onProgress)
        } else {
            emptyMap()
        }

        val docs = mutableListOf<RemoteWindowsDoc>()
        val foldersFromIndex = mutableListOf<RemoteWindowsFolder>()
        index.keys().asSequence().forEach { key ->
            if (key.endsWith("/")) {
                val path = key.trimEnd('/')
                if (path.isNotEmpty() && !WindowsFormat.isInternalPath(key) && path.split('/').none { it.startsWith('.') }) {
                    val obj = index.optJSONObject(key)
                    val meta = parseMeta(obj, stableId("folder:$path"))
                    foldersFromIndex.add(
                        RemoteWindowsFolder(
                            id = meta.id,
                            path = path,
                            parentPath = path.substringBeforeLast('/', "").ifBlank { null },
                            name = path.substringAfterLast('/'),
                            meta = meta,
                        ),
                    )
                }
            }
        }

        for (candidate in docCandidates) {
            val stored = state.docs[candidate.id]
            val modifiedMs = candidate.meta.modified.takeIf { it > 0 }?.times(1000)
                ?: candidate.manifestObj?.optLong("modified", 0L)?.takeIf { it > 0 }?.div(1_000_000L)
                ?: 0L
            val folderPath = candidate.path.substringBeforeLast('/', "")
            if (candidate.metadataOnly) {
                val storedFp = stored?.takeIf { it.path == candidate.path }?.remoteFp.orEmpty()
                val title = WindowsFormat.titleFromFileName(candidate.path)
                val epubFp = if (candidate.format == WindowsDocFormat.EPUB) {
                    repository.readEpubBytes(candidate.id)?.let { bytes ->
                        remoteFingerprint(candidate.path, bytes, candidate.meta, title, "")
                    }
                } else null
                docs.add(
                    RemoteWindowsDoc(
                        id = candidate.id,
                        path = candidate.path,
                        folderPath = folderPath,
                        format = candidate.format,
                        title = title,
                        icon = "",
                        content = "",
                        rawBytes = ByteArray(0),
                        meta = candidate.meta,
                        modifiedMs = modifiedMs,
                        remoteFp = epubFp ?: storedFp,
                        remoteSig = candidate.preSig,
                    ),
                )
                continue
            }
            val bytes = docBytes[candidate.path] ?: continue
            val format = candidate.format
            val parsed: Triple<String, String, String> = when (format) {
                WindowsDocFormat.DOCX_XML -> {
                    val parsedDoc = WindowsFormat.docxToMarkdown(String(bytes, Charsets.UTF_8), candidate.path) { cloud ->
                        assetMap.localFor(cloud)
                    }
                    Triple(parsedDoc.title, parsedDoc.icon, parsedDoc.content)
                }
                WindowsDocFormat.MARKDOWN -> {
                    val raw = String(bytes, Charsets.UTF_8)
                    val content = WindowsFormat.rewriteMarkdownAssetLinks(
                        raw, candidate.path, toAndroid = true,
                        assetLocalName = { cloud -> assetMap.localFor(cloud) },
                        assetCloudPath = { local -> assetMap.cloudFor(local) },
                    )
                    Triple(WindowsFormat.titleFromFileName(candidate.path), "", content)
                }
                WindowsDocFormat.EXCALIDRAW -> Triple(
                    WindowsFormat.titleFromFileName(candidate.path), "",
                    WindowsFormat.excalidrawToAndroid(String(bytes, Charsets.UTF_8)),
                )
                WindowsDocFormat.EPUB -> Triple(WindowsFormat.titleFromFileName(candidate.path), "", "")
                WindowsDocFormat.SQLITE -> continue
            }
            val remoteFp = remoteFingerprint(candidate.path, bytes, candidate.meta, parsed.first, parsed.second)
            docs.add(
                RemoteWindowsDoc(
                    id = candidate.id,
                    path = candidate.path,
                    folderPath = folderPath,
                    format = format,
                    title = parsed.first,
                    icon = parsed.second,
                    content = parsed.third,
                    rawBytes = bytes,
                    meta = candidate.meta,
                    modifiedMs = modifiedMs,
                    remoteFp = remoteFp,
                    remoteSig = candidate.preSig,
                ),
            )
        }

        val foldersByPath = LinkedHashMap<String, RemoteWindowsFolder>()
        foldersFromIndex.forEach { foldersByPath[it.path] = it }
        fun ensureFolderPath(path: String) {
            if (path.isBlank()) return
            val parent = path.substringBeforeLast('/', "").ifBlank { null }
            if (parent != null) ensureFolderPath(parent)
            if (foldersByPath.containsKey(path)) return
            foldersByPath[path] = RemoteWindowsFolder(
                id = stableId("folder:$path"),
                path = path,
                parentPath = parent,
                name = path.substringAfterLast('/'),
                meta = WinMeta(id = stableId("folder:$path")),
            )
        }
        docs.forEach { doc ->
            if (doc.folderPath.isNotEmpty()) ensureFolderPath(doc.folderPath)
        }
        val folders = foldersByPath.values.sortedBy { it.path.count { ch -> ch == '/' } }
        val docsById = docs.associateBy { it.id }
        val empty = manifestBytes == null && indexBytes == null && docs.isEmpty() && assetSigs.isEmpty()
        return RemoteWindowsBundle(
            docs = docs,
            folders = folders,
            index = index,
            indexBytes = indexBytes,
            manifest = manifest,
            manifestFiles = manifestFiles,
            formatBytes = formatBytes,
            docsById = docsById,
            moves = manifestMoves,
            indexById = indexById,
            skippedCount = skippedRemoteTables,
            empty = empty,
            assetSigs = assetSigs,
            assetHashes = assetHashes,
            remoteAssetLocalNames = remoteAssetLocalNames,
            assetDownloads = assetDownloads,
            expectedAssetBytes = expectedAssetBytes,
        )
    }

    private data class QuietSyncPlan(
        val quietFiles: Map<String, QuietFileState> = emptyMap(),
        val calendarEvents: List<CalendarEventEntity>? = null,
        val reviewBytes: ByteArray? = null,
        val examBytes: ByteArray? = null,
        val manifestChanged: Boolean = false,
    )

    private suspend fun applyQuietPlanLocal(plan: QuietSyncPlan) {
        plan.calendarEvents?.let { repository.replaceAllEvents(it) }
        plan.reviewBytes?.let { repository.writeQuietFile("review.json", it) }
        plan.examBytes?.let { repository.writeQuietFile("exams.json", it) }
    }

    private suspend fun planQuietSync(
        store: WindowsObjectStore,
        manifestFiles: JSONObject,
        state: StoredState,
        settings: AppSettings,
        action: SyncAction,
        uploadEnabled: Boolean,
        now: Long,
        onProgress: (String) -> Unit,
    ): QuietSyncPlan {
        var manifestChanged = false
        val policy = settings.syncConflict
        val nextQuiet = LinkedHashMap<String, QuietFileState>()
        var calendarToApply: List<CalendarEventEntity>? = null
        var reviewBytesToWrite: ByteArray? = null
        var examBytesToWrite: ByteArray? = null

        fun remoteSig(path: String): String {
            val obj = manifestFiles.optJSONObject(path) ?: return ""
            val sig = assetMetadataSig(path, obj)
            return sig.ifBlank { quietSha256(path + "|" + obj.toString()) }
        }
        fun remoteExists(path: String): Boolean = manifestFiles.has(path) && !manifestFiles.isNull(path)
        suspend fun fetch(path: String): ByteArray? {
            if (!remoteExists(path)) return null
            return store.get(path)
        }
        suspend fun upload(path: String, bytes: ByteArray): String {
            onProgress("上传 ${path.substringAfterLast('/')}…")
            store.put(path, bytes)
            putManifestSig(manifestFiles, path, bytes, now)
            manifestChanged = true
            return remoteSig(path)
        }
        fun remember(path: String, localHash: String, remoteSig: String, base: Map<String, String>) {
            if (localHash.isBlank() && remoteSig.isBlank() && base.isEmpty()) return
            nextQuiet[path] = QuietFileState(localHash, remoteSig, base)
        }

        // ---- calendar.json ----
        val localEventsAll = repository.getAllEvents()
        val seedEvents = localEventsAll.filter { it.isSeedEventForSync() }
        val localEvents = localEventsAll.filterNot { it.isSeedEventForSync() }
        val localWin = localEvents.map(::calendarEventToWindows)
        val localWinFp = localWin.associate { it.id to it.fingerprint() }
        val existingById = localEventsAll.associateBy { it.id }
        fun entitiesFor(winEvents: List<WinCalendarEvent>): List<CalendarEventEntity> =
            winEvents.map { windowsCalendarToEntity(it, existingById[it.id]) } + seedEvents
        fun localHashFor(winEvents: List<WinCalendarEvent>): String =
            WindowsHash.ofBytes(serializeCalendarEventsForSync(winEvents.map { windowsCalendarToEntity(it, existingById[it.id]) }))
        val localCalHash = localHashFor(localWin)
        val calStored = state.quietFiles[WIN_CALENDAR_FILE] ?: QuietFileState()
        val calRemoteSigCurrent = remoteSig(WIN_CALENDAR_FILE)
        val calRemoteExists = remoteExists(WIN_CALENDAR_FILE)
        val localCalHasContent = localWin.isNotEmpty()
        val localCalChanged = if (calStored.localHash.isBlank()) localCalHasContent else calStored.localHash != localCalHash
        val remoteCalChanged = calRemoteExists && (calStored.remoteSig.isBlank() || calStored.remoteSig != calRemoteSigCurrent)
        var finalCalWin = localWin
        var calBaseFinal = calStored.base
        var calLocalHashFinal = localCalHash
        var calRemoteSigFinal = calStored.remoteSig

        when {
            action == SyncAction.DOWNLOAD || action == SyncAction.OVERWRITE_LOCAL -> {
                if (calRemoteExists) {
                    val bytes = fetch(WIN_CALENDAR_FILE)
                    if (bytes != null) {
                        val remoteWin = parseWindowsCalendar(String(bytes, Charsets.UTF_8))
                        val finalList = if (action == SyncAction.OVERWRITE_LOCAL) {
                            remoteWin
                        } else {
                            mergeCalendarEvents(localWin, remoteWin, calStored.base, "remoteWins").merged
                        }
                        finalCalWin = finalList
                        if (finalList.associate { it.id to it.fingerprint() } != localWinFp) {
                            calendarToApply = entitiesFor(finalList)
                        }
                        calLocalHashFinal = localHashFor(finalList)
                        calRemoteSigFinal = calRemoteSigCurrent
                        calBaseFinal = remoteWin.associate { it.id to it.fingerprint() }
                    } else {
                        calRemoteSigFinal = ""
                    }
                } else {
                    calRemoteSigFinal = ""
                }
            }
            action == SyncAction.UPLOAD || action == SyncAction.OVERWRITE_REMOTE -> {
                if (localCalHasContent || calStored.localHash.isNotBlank()) {
                    val bytes = serializeCalendarEventsForSync(localEvents)
                    calRemoteSigFinal = if (action == SyncAction.OVERWRITE_REMOTE ||
                        !manifestObjectMatchesBytes(manifestFiles.optJSONObject(WIN_CALENDAR_FILE), bytes)
                    ) {
                        upload(WIN_CALENDAR_FILE, bytes)
                    } else {
                        calRemoteSigCurrent
                    }
                    calBaseFinal = localWinFp
                }
                calLocalHashFinal = localCalHash
            }
            else -> {
                when {
                    !calRemoteExists -> {
                        calRemoteSigFinal = ""
                        if (localCalChanged && uploadEnabled && (localCalHasContent || calStored.localHash.isNotBlank())) {
                            val bytes = serializeCalendarEventsForSync(localEvents)
                            calRemoteSigFinal = upload(WIN_CALENDAR_FILE, bytes)
                            calBaseFinal = localWinFp
                        }
                    }
                    !remoteCalChanged -> {
                        calRemoteSigFinal = calRemoteSigCurrent
                        if (localCalChanged && uploadEnabled) {
                            val bytes = serializeCalendarEventsForSync(localEvents)
                            calRemoteSigFinal = upload(WIN_CALENDAR_FILE, bytes)
                            calBaseFinal = localWinFp
                        }
                    }
                    else -> {
                        val bytes = fetch(WIN_CALENDAR_FILE)
                        if (bytes != null) {
                            val remoteWin = parseWindowsCalendar(String(bytes, Charsets.UTF_8))
                            val merged = mergeCalendarEvents(localWin, remoteWin, calStored.base, policy)
                            finalCalWin = merged.merged
                            if (merged.localNeedsWrite) calendarToApply = entitiesFor(merged.merged)
                            if (merged.remoteNeedsUpload && uploadEnabled) {
                                val uploadBytes = serializeWindowsCalendar(merged.merged)
                                calRemoteSigFinal = upload(WIN_CALENDAR_FILE, uploadBytes)
                                calBaseFinal = merged.base
                            } else {
                                calRemoteSigFinal = calRemoteSigCurrent
                                calBaseFinal = remoteWin.associate { it.id to it.fingerprint() }
                            }
                            calLocalHashFinal = localHashFor(finalCalWin)
                        } else {
                            calRemoteSigFinal = ""
                            if (localCalChanged && uploadEnabled) {
                                val uploadBytes = serializeCalendarEventsForSync(localEvents)
                                calRemoteSigFinal = upload(WIN_CALENDAR_FILE, uploadBytes)
                                calBaseFinal = localWinFp
                            }
                        }
                    }
                }
            }
        }
        remember(WIN_CALENDAR_FILE, calLocalHashFinal, calRemoteSigFinal, calBaseFinal)

        // ---- review.json ----
        val reviewName = WIN_REVIEW_FILE.removePrefix(".quiet/")
        val localReviewRaw = repository.readQuietFile(reviewName)
        val localReview = localReviewRaw?.let { parseWindowsReview(String(it, Charsets.UTF_8)) } ?: WinReviewStore()
        val localReviewHash = localReviewRaw?.let { WindowsHash.ofBytes(it) } ?: ""
        val localReviewHasContent = localReview.cards.isNotEmpty() || localReview.log.isNotEmpty()
        val revStored = state.quietFiles[WIN_REVIEW_FILE] ?: QuietFileState()
        val revRemoteSigCurrent = remoteSig(WIN_REVIEW_FILE)
        val revRemoteExists = remoteExists(WIN_REVIEW_FILE)
        val localRevChanged = if (revStored.localHash.isBlank()) localReviewHasContent else revStored.localHash != localReviewHash
        val remoteRevChanged = revRemoteExists && (revStored.remoteSig.isBlank() || revStored.remoteSig != revRemoteSigCurrent)
        var revBaseFinal = revStored.base
        var revRemoteSigFinal = revStored.remoteSig

        when {
            action == SyncAction.DOWNLOAD || action == SyncAction.OVERWRITE_LOCAL -> {
                if (revRemoteExists) {
                    val bytes = fetch(WIN_REVIEW_FILE)
                    if (bytes != null) {
                        val remoteStore = parseWindowsReview(String(bytes, Charsets.UTF_8))
                        if (action == SyncAction.OVERWRITE_LOCAL) {
                            if (localReviewRaw == null || !localReviewRaw.contentEquals(bytes)) reviewBytesToWrite = bytes
                            revBaseFinal = remoteStore.cards.associate { it.id to it.fingerprint() }
                        } else {
                            val cards = mergeReviewCards(localReview.cards, remoteStore.cards, revStored.base, "remoteWins")
                            val logs = mergeReviewLogs(localReview.log, remoteStore.log)
                            val mergedStore = WinReviewStore(cards.merged, logs.merged)
                            val localNeeds = cards.localNeedsWrite || logs.localNeedsWrite ||
                                (localReviewRaw == null && (mergedStore.cards.isNotEmpty() || mergedStore.log.isNotEmpty()))
                            if (localNeeds) reviewBytesToWrite = serializeWindowsReview(mergedStore)
                            revBaseFinal = remoteStore.cards.associate { it.id to it.fingerprint() }
                        }
                        revRemoteSigFinal = revRemoteSigCurrent
                    } else {
                        revRemoteSigFinal = ""
                    }
                } else {
                    revRemoteSigFinal = ""
                }
            }
            action == SyncAction.UPLOAD || action == SyncAction.OVERWRITE_REMOTE -> {
                if (localReviewHasContent || revStored.localHash.isNotBlank()) {
                    val bytes = localReviewRaw ?: serializeWindowsReview(localReview)
                    revRemoteSigFinal = if (action == SyncAction.OVERWRITE_REMOTE ||
                        !manifestObjectMatchesBytes(manifestFiles.optJSONObject(WIN_REVIEW_FILE), bytes)
                    ) {
                        upload(WIN_REVIEW_FILE, bytes)
                    } else {
                        revRemoteSigCurrent
                    }
                    revBaseFinal = localReview.cards.associate { it.id to it.fingerprint() }
                }
            }
            else -> {
                when {
                    !revRemoteExists -> {
                        revRemoteSigFinal = ""
                        if (localRevChanged && uploadEnabled && (localReviewHasContent || revStored.localHash.isNotBlank())) {
                            val bytes = localReviewRaw ?: serializeWindowsReview(localReview)
                            revRemoteSigFinal = upload(WIN_REVIEW_FILE, bytes)
                            revBaseFinal = localReview.cards.associate { it.id to it.fingerprint() }
                        }
                    }
                    !remoteRevChanged -> {
                        revRemoteSigFinal = revRemoteSigCurrent
                        if (localRevChanged && uploadEnabled) {
                            val bytes = localReviewRaw ?: serializeWindowsReview(localReview)
                            revRemoteSigFinal = upload(WIN_REVIEW_FILE, bytes)
                            revBaseFinal = localReview.cards.associate { it.id to it.fingerprint() }
                        }
                    }
                    else -> {
                        val bytes = fetch(WIN_REVIEW_FILE)
                        if (bytes != null) {
                            val remoteStore = parseWindowsReview(String(bytes, Charsets.UTF_8))
                            val cards = mergeReviewCards(localReview.cards, remoteStore.cards, revStored.base, policy)
                            val logs = mergeReviewLogs(localReview.log, remoteStore.log)
                            val mergedStore = WinReviewStore(cards.merged, logs.merged)
                            val localNeeds = cards.localNeedsWrite || logs.localNeedsWrite ||
                                (localReviewRaw == null && (mergedStore.cards.isNotEmpty() || mergedStore.log.isNotEmpty()))
                            val remoteNeeds = cards.remoteNeedsUpload || logs.remoteNeedsUpload
                            if (localNeeds) reviewBytesToWrite = serializeWindowsReview(mergedStore)
                            if (remoteNeeds && uploadEnabled) {
                                val upBytes = serializeWindowsReview(mergedStore)
                                revRemoteSigFinal = upload(WIN_REVIEW_FILE, upBytes)
                                revBaseFinal = cards.base
                            } else {
                                revRemoteSigFinal = revRemoteSigCurrent
                                revBaseFinal = remoteStore.cards.associate { it.id to it.fingerprint() }
                            }
                        } else {
                            revRemoteSigFinal = ""
                            if (localRevChanged && uploadEnabled) {
                                val upBytes = localReviewRaw ?: serializeWindowsReview(localReview)
                                revRemoteSigFinal = upload(WIN_REVIEW_FILE, upBytes)
                                revBaseFinal = localReview.cards.associate { it.id to it.fingerprint() }
                            }
                        }
                    }
                }
            }
        }
        val finalReviewBytes = reviewBytesToWrite
        val finalReviewHash = finalReviewBytes?.let { WindowsHash.ofBytes(it) } ?: localReviewHash
        remember(WIN_REVIEW_FILE, finalReviewHash, revRemoteSigFinal, revBaseFinal)

        // ---- exams.json ----
        val examName = WIN_EXAMS_FILE.removePrefix(".quiet/")
        val localExamRaw = repository.readQuietFile(examName)
        val localExams = localExamRaw?.let { parseWindowsExams(String(it, Charsets.UTF_8)) } ?: emptyList()
        val localExamHash = localExamRaw?.let { WindowsHash.ofBytes(it) } ?: ""
        val localExamHasContent = localExams.isNotEmpty()
        val examStored = state.quietFiles[WIN_EXAMS_FILE] ?: QuietFileState()
        val examRemoteSigCurrent = remoteSig(WIN_EXAMS_FILE)
        val examRemoteExists = remoteExists(WIN_EXAMS_FILE)
        val localExamChanged = if (examStored.localHash.isBlank()) localExamHasContent else examStored.localHash != localExamHash
        val remoteExamChanged = examRemoteExists && (examStored.remoteSig.isBlank() || examStored.remoteSig != examRemoteSigCurrent)
        var examRemoteSigFinal = examStored.remoteSig

        when {
            action == SyncAction.DOWNLOAD || action == SyncAction.OVERWRITE_LOCAL -> {
                if (examRemoteExists) {
                    val bytes = fetch(WIN_EXAMS_FILE)
                    if (bytes != null) {
                        val remoteList = parseWindowsExams(String(bytes, Charsets.UTF_8))
                        if (action == SyncAction.OVERWRITE_LOCAL) {
                            if (localExamRaw == null || !localExamRaw.contentEquals(bytes)) examBytesToWrite = bytes
                        } else {
                            val merged = mergeExamRecords(localExams, remoteList)
                            if (merged.localNeedsWrite) examBytesToWrite = serializeWindowsExams(merged.merged)
                        }
                        examRemoteSigFinal = examRemoteSigCurrent
                    } else {
                        examRemoteSigFinal = ""
                    }
                } else {
                    examRemoteSigFinal = ""
                }
            }
            action == SyncAction.UPLOAD || action == SyncAction.OVERWRITE_REMOTE -> {
                if (localExamHasContent || examStored.localHash.isNotBlank()) {
                    val bytes = localExamRaw ?: serializeWindowsExams(localExams)
                    examRemoteSigFinal = if (action == SyncAction.OVERWRITE_REMOTE ||
                        !manifestObjectMatchesBytes(manifestFiles.optJSONObject(WIN_EXAMS_FILE), bytes)
                    ) {
                        upload(WIN_EXAMS_FILE, bytes)
                    } else {
                        examRemoteSigCurrent
                    }
                }
            }
            else -> {
                when {
                    !examRemoteExists -> {
                        examRemoteSigFinal = ""
                        if (localExamChanged && uploadEnabled && (localExamHasContent || examStored.localHash.isNotBlank())) {
                            val bytes = localExamRaw ?: serializeWindowsExams(localExams)
                            examRemoteSigFinal = upload(WIN_EXAMS_FILE, bytes)
                        }
                    }
                    !remoteExamChanged -> {
                        examRemoteSigFinal = examRemoteSigCurrent
                        if (localExamChanged && uploadEnabled) {
                            val bytes = localExamRaw ?: serializeWindowsExams(localExams)
                            examRemoteSigFinal = upload(WIN_EXAMS_FILE, bytes)
                        }
                    }
                    else -> {
                        val bytes = fetch(WIN_EXAMS_FILE)
                        if (bytes != null) {
                            val remoteList = parseWindowsExams(String(bytes, Charsets.UTF_8))
                            val merged = mergeExamRecords(localExams, remoteList)
                            if (merged.localNeedsWrite) examBytesToWrite = serializeWindowsExams(merged.merged)
                            if (merged.remoteNeedsUpload && uploadEnabled) {
                                examRemoteSigFinal = upload(WIN_EXAMS_FILE, serializeWindowsExams(merged.merged))
                            } else {
                                examRemoteSigFinal = examRemoteSigCurrent
                            }
                        } else {
                            examRemoteSigFinal = ""
                            if (localExamChanged && uploadEnabled) {
                                val upBytes = localExamRaw ?: serializeWindowsExams(localExams)
                                examRemoteSigFinal = upload(WIN_EXAMS_FILE, upBytes)
                            }
                        }
                    }
                }
            }
        }
        val finalExamBytes = examBytesToWrite
        val finalExamHash = finalExamBytes?.let { WindowsHash.ofBytes(it) } ?: localExamHash
        remember(WIN_EXAMS_FILE, finalExamHash, examRemoteSigFinal, emptyMap())

        return QuietSyncPlan(
            quietFiles = nextQuiet,
            calendarEvents = calendarToApply,
            reviewBytes = reviewBytesToWrite,
            examBytes = examBytesToWrite,
            manifestChanged = manifestChanged,
        )
    }

    private suspend fun downloadRemoteAssets(
        store: WindowsObjectStore,
        remote: RemoteWindowsBundle,
        onProgress: (String) -> Unit,
    ) {
        if (remote.assetDownloads.isEmpty()) return
        onProgress("文档已更新，开始下载附件 ${remote.assetDownloads.size} 个…")
        downloadAssetsInPool(store, remote.assetDownloads, remote.expectedAssetBytes, onProgress)
        for ((cloudPath, localName) in remote.assetDownloads) {
            val manifestHash = manifestHashToken(remote.manifestFiles.optJSONObject(cloudPath))
            val hash = if (manifestHash.isNotBlank()) {
                manifestHash
            } else {
                repository.assetFile(localName).takeIf { it.isFile }?.let { WindowsHash.ofFile(it) }.orEmpty()
            }
            if (hash.isNotBlank()) remote.assetHashes[cloudPath] = hash
        }
    }

    private suspend fun downloadInBatches(
        store: WindowsObjectStore,
        paths: List<String>,
        label: String,
        onProgress: (String) -> Unit,
    ): LinkedHashMap<String, ByteArray> {
        if (paths.isEmpty()) return LinkedHashMap()
        val results = coroutineScope {
            val map = ConcurrentHashMap<String, ByteArray>()
            val next = AtomicInteger(0)
            val completed = AtomicInteger(0)
            val workers = minOf(DOWNLOAD_CONCURRENCY, paths.size)
            repeat(workers) {
                launch {
                    while (true) {
                        val index = next.getAndIncrement()
                        if (index >= paths.size) break
                        val path = paths[index]
                        val bytes = store.get(path)
                        if (bytes != null) map[path] = bytes
                        val done = completed.incrementAndGet()
                        onProgress("$label $done/${paths.size}（${path.substringAfterLast('/')}）")
                    }
                }
            }
            map
        }
        val ordered = LinkedHashMap<String, ByteArray>()
        for (path in paths) results[path]?.let { ordered[path] = it }
        return ordered
    }

    private suspend fun downloadAssetsInPool(
        store: WindowsObjectStore,
        items: List<Pair<String, String>>,
        expectedBytes: Long,
        onProgress: (String) -> Unit,
    ) {
        if (items.isEmpty()) return
        val next = AtomicInteger(0)
        val completed = AtomicInteger(0)
        val downloadedBytes = AtomicLong(0)
        val lastReportAt = AtomicLong(0)
        val startedAt = System.currentTimeMillis()
        fun report(copied: Long, force: Boolean) {
            val done = completed.get()
            val now = System.currentTimeMillis()
            if (!force && now - lastReportAt.get() < 500) return
            lastReportAt.set(now)
            val elapsed = (now - startedAt).coerceAtLeast(1L)
            val speed = downloadedBytes.get() * 1000L / elapsed
            val doneBytes = downloadedBytes.get()
            val mbDone = String.format(Locale.US, "%.1f", doneBytes / (1024.0 * 1024.0))
            val mbTotal = String.format(Locale.US, "%.1f", expectedBytes / (1024.0 * 1024.0))
            val speedText = if (speed > 0) " · ${speed / 1024L} KB/s" else ""
            val etaText = if (speed > 0 && expectedBytes > doneBytes) {
                val etaMinutes = ((expectedBytes - doneBytes) / speed + 59) / 60
                " · 剩余约 ${maxOf(1L, etaMinutes)} 分钟"
            } else {
                ""
            }
            onProgress("读取附件 $done/${items.size}（$mbDone/$mbTotal MB$speedText$etaText）")
        }
        report(0, true)
        coroutineScope {
            val workers = minOf(DOWNLOAD_CONCURRENCY, items.size)
            repeat(workers) {
                launch {
                    while (true) {
                        val index = next.getAndIncrement()
                        if (index >= items.size) break
                        val (cloudPath, localName) = items[index]
                        val temp = repository.assetTempFile(localName)
                        temp.delete()
                        var lastCopied = 0L
                        try {
                            val ok = store.getToFile(cloudPath, temp) { copied, _ ->
                                val delta = (copied - lastCopied).coerceAtLeast(0)
                                lastCopied = copied
                                downloadedBytes.addAndGet(delta)
                                report(copied, false)
                            }
                            if (ok) repository.commitAssetTemp(localName, temp) else temp.delete()
                        } catch (e: IOException) {
                            temp.delete()
                            throw e
                        }
                        completed.incrementAndGet()
                        report(lastCopied, true)
                    }
                }
            }
        }
    }

    private suspend fun uploadInBatches(
        store: WindowsObjectStore,
        items: List<Pair<String, ByteArray>>,
        label: String,
        onProgress: (String) -> Unit,
    ) {
        if (items.isEmpty()) return
        val next = AtomicInteger(0)
        val completed = AtomicInteger(0)
        coroutineScope {
            val workers = minOf(UPLOAD_CONCURRENCY, items.size)
            repeat(workers) {
                launch {
                    while (true) {
                        val index = next.getAndIncrement()
                        if (index >= items.size) break
                        val item = items[index]
                        onProgress("$label ${index + 1}/${items.size}（${item.first.substringAfterLast('/')}）")
                        store.put(item.first, item.second)
                        val done = completed.incrementAndGet()
                        if (done == items.size) onProgress("$label $done/${items.size}")
                    }
                }
            }
        }
    }

    private fun computeLocalFolderPaths(
        localFolders: List<FolderEntity>,
        remoteFolders: List<RemoteWindowsFolder>,
        state: StoredState,
    ): Map<String, String> {
        val remoteById = remoteFolders.associateBy { it.id }
        val children = localFolders.groupBy { it.parentId }
        val taken = remoteFolders.map { it.path.lowercase() }.toMutableSet()
        val result = LinkedHashMap<String, String>()
        fun visit(folder: FolderEntity) {
            if (result.containsKey(folder.id)) return
            val parentPath = folder.parentId?.let { result[it] } ?: ""
            val safe = WindowsFormat.safeFileName(folder.name)
            val remote = remoteById[folder.id]
            if (remote != null && remote.path.substringAfterLast('/') == safe && (remote.parentPath ?: "") == parentPath) {
                result[folder.id] = remote.path
            } else {
                val oldRemotePath = remote?.path?.lowercase() ?: state.folders[folder.id]?.lowercase()
                var n = 1
                while (true) {
                    val baseName = if (n == 1) safe else "$safe $n"
                    val candidate = if (parentPath.isEmpty()) baseName else "$parentPath/$baseName"
                    val lower = candidate.lowercase()
                    if (lower !in taken || lower == oldRemotePath) {
                        result[folder.id] = candidate
                        taken.add(lower)
                        break
                    }
                    n++
                }
            }
            children[folder.id]?.sortedBy { it.sortOrder }?.forEach { visit(it) }
        }
        localFolders.filter { it.parentId == null }.sortedBy { it.sortOrder }.forEach { visit(it) }
        // Orphans or cycles.
        var guard = 0
        for (folder in localFolders) {
            if (result.containsKey(folder.id)) continue
            var name = WindowsFormat.safeFileName(folder.name)
            if (name.lowercase() in taken) name = "$name ${++guard}"
            result[folder.id] = name
            taken.add(name.lowercase())
        }
        return result
    }

    private fun planLocalDoc(
        doc: DocumentEntity,
        folderPath: String,
        existingPath: String?,
        takenPaths: Set<String>,
    ): PlannedLocalDoc {
        val existingFormat = existingPath?.let { WindowsFormat.formatOf(it) }
        val format = when {
            doc.kind == DocKind.EPUB -> WindowsDocFormat.EPUB
            doc.kind == DocKind.BOARD -> WindowsDocFormat.EXCALIDRAW
            existingPath != null && existingFormat == WindowsDocFormat.DOCX_XML -> WindowsDocFormat.DOCX_XML
            existingPath != null && existingFormat == WindowsDocFormat.EPUB -> WindowsDocFormat.EPUB
            else -> WindowsDocFormat.MARKDOWN
        }
        val existingParent = existingPath?.substringBeforeLast('/', "")
        val existingName = existingPath?.substringAfterLast('/')
        val existingStem = existingName?.substringBeforeLast('.', existingName)
        val safe = WindowsFormat.safeFileName(doc.title)
        val stemMatches = existingStem != null && (
            existingStem == safe || existingStem == doc.title ||
                (existingStem.startsWith("$safe ") && existingStem.removePrefix("$safe ").toIntOrNull()?.let { it >= 2 } == true)
            )
        val extMatches = existingPath != null && existingFormat == format
        val path = if (existingPath != null && existingParent == folderPath && stemMatches && extMatches) {
            existingPath
        } else {
            val takenWithoutOld = if (existingPath != null) takenPaths.filterNot { it == existingPath.lowercase() }.toSet() else takenPaths
            WindowsFormat.freePath(folderPath, doc.title, format.extension, takenWithoutOld)
        }
        val localFp = fingerprintLocal(doc, path, folderPath)
        return PlannedLocalDoc(doc, path, existingPath?.takeIf { it != path }, format, folderPath, localFp)
    }

    private fun serializeUpload(plan: PlannedLocalDoc, assetCloudPath: (String) -> String): ByteArray {
        if (plan.format == WindowsDocFormat.EPUB) {
            return repository.readEpubBytes(plan.doc.id) ?: ByteArray(0)
        }
        val text = when (plan.format) {
            WindowsDocFormat.DOCX_XML -> WindowsFormat.markdownToDocx(
                title = plan.doc.title,
                markdown = plan.doc.content,
                icon = plan.doc.icon,
                docPath = plan.path,
                assetCloudPath = assetCloudPath,
            )
            WindowsDocFormat.MARKDOWN -> WindowsFormat.rewriteMarkdownAssetLinks(
                markdown = plan.doc.content,
                docPath = plan.path,
                toAndroid = false,
                assetLocalName = { local -> assetCloudPath(local) },
                assetCloudPath = assetCloudPath,
            )
            WindowsDocFormat.EXCALIDRAW -> WindowsFormat.androidToExcalidraw(plan.doc.content) + "\n"
            WindowsDocFormat.SQLITE, WindowsDocFormat.EPUB -> ""
        }
        return text.toByteArray(Charsets.UTF_8)
    }

    private fun fingerprintLocal(doc: DocumentEntity, remotePath: String, folderPath: String): String {
        val epubStamp = if (doc.kind == DocKind.EPUB) {
            val file = repository.epubFile(doc.id)
            "${file.length()}:${file.lastModified()}"
        } else {
            ""
        }
        val baseFields = mutableListOf(
            remotePath,
            folderPath,
            doc.kind,
            doc.title,
            doc.content,
            doc.icon,
            doc.pinned.toString(),
            doc.favorite.toString(),
            doc.rating.toString(),
            doc.sortOrder.toString(),
        )
        if (doc.kind == DocKind.EPUB) {
            baseFields.add(doc.epubChapter.toString())
            baseFields.add(doc.epubStart.toString())
            baseFields.add(epubStamp)
        }
        val source = baseFields.joinToString("\u0001")
        return sha256Hex(source)
    }

    private fun remoteFingerprint(
        path: String,
        bytes: ByteArray,
        meta: WinMeta,
        title: String,
        icon: String,
    ): String {
        return sha256Hex("$path\u0001${sha256Hex(bytes)}\u0001${meta.canonical()}\u0001$title\u0001$icon")
    }

    private fun manifestObjectMatchesFile(obj: JSONObject?, file: File): Boolean {
        if (obj == null || !file.isFile) return false
        val hashRaw = obj.opt("hash")
        if (hashRaw == null || hashRaw == JSONObject.NULL) return false
        val size = obj.optLong("size", -1L)
        if (size >= 0 && size != file.length()) return false
        return runCatching { WindowsHash.ofFile(file) == hashRaw.toString() }.getOrDefault(false)
    }

    private fun parseMeta(obj: JSONObject?, fallbackId: String): WinMeta {
        if (obj == null) return WinMeta(id = fallbackId)
        val id = obj.optString("id").ifBlank { fallbackId }
        return WinMeta(
            id = id,
            created = obj.optLong("created", 0L),
            modified = obj.optLong("modified", 0L),
            pinned = obj.optBoolean("pinned", false),
            starred = obj.optLong("starred", 0L),
            rating = obj.optInt("rating", 0),
            order = if (obj.has("order")) obj.optLong("order") else null,
            rootOrder = if (obj.has("root_order")) obj.optLong("root_order") else null,
            epubChapter = obj.optLong("epub_chapter", 0L),
            epubStart = obj.optLong("epub_start", 0L),
        )
    }

    private fun buildUploadMeta(existing: JSONObject?, doc: DocumentEntity, folderPath: String): WinMeta {
        val old = parseMeta(existing, doc.id)
        val created = old.created.takeIf { it > 0 } ?: (doc.createdAt / 1000)
        val modified = (doc.updatedAt / 1000).takeIf { it > 0 } ?: (System.currentTimeMillis() / 1000)
        val order = doc.sortOrder.toLong() + 1
        return WinMeta(
            id = doc.id,
            created = created,
            modified = modified,
            pinned = doc.pinned,
            starred = if (doc.favorite) 1L else 0L,
            rating = doc.rating.coerceIn(0, 5),
            order = if (folderPath.isEmpty()) null else order,
            rootOrder = if (folderPath.isEmpty()) order else null,
            epubChapter = if (doc.kind == DocKind.EPUB) doc.epubChapter.coerceAtLeast(0) else 0,
            epubStart = if (doc.kind == DocKind.EPUB) doc.epubStart.coerceAtLeast(0) else 0,
        )
    }

    private fun mergeDocIndexEntry(existing: JSONObject?, meta: WinMeta, folderPath: String): JSONObject {
        val obj = runCatching { JSONObject(existing?.toString() ?: "{}") }.getOrElse { JSONObject() }
        obj.put("id", meta.id)
        obj.put("created", meta.created)
        obj.put("modified", meta.modified)
        if (meta.pinned) obj.put("pinned", true) else obj.remove("pinned")
        if (meta.starred > 0) obj.put("starred", meta.starred) else obj.remove("starred")
        if (meta.rating > 0) obj.put("rating", meta.rating) else obj.remove("rating")
        if (folderPath.isEmpty()) {
            obj.put("root_order", meta.rootOrder ?: 1L)
            obj.remove("order")
        } else {
            obj.put("order", meta.order ?: 1L)
            obj.remove("root_order")
        }
        if (meta.epubChapter > 0) obj.put("epub_chapter", meta.epubChapter) else obj.remove("epub_chapter")
        if (meta.epubStart > 0) obj.put("epub_start", meta.epubStart) else obj.remove("epub_start")
        return obj
    }

    private fun buildFolderIndexEntry(existing: JSONObject?, folder: FolderEntity, path: String): JSONObject {
        val obj = runCatching { JSONObject(existing?.toString() ?: "{}") }.getOrElse { JSONObject() }
        obj.put("id", folder.id)
        obj.put("created", folder.createdAt / 1000)
        obj.put("modified", folder.updatedAt / 1000)
        val order = folder.sortOrder.toLong() + 1
        if (path.contains('/')) {
            obj.put("order", order)
            obj.remove("root_order")
        } else {
            obj.put("root_order", order)
            obj.remove("order")
        }
        return obj
    }

    private fun putManifestSig(files: JSONObject, path: String, bytes: ByteArray, modifiedMs: Long) {
        val hash = WindowsHash.ofBytes(bytes)
        val nanos = (if (modifiedMs > 0) modifiedMs else System.currentTimeMillis()) * 1_000_000L
        files.put(
            path,
            JSONObject()
                .put("size", bytes.size.toLong())
                .put("modified", nanos)
                .put("hash", hash),
        )
    }

    private fun loadState(): StoredState {
        if (!stateFile.isFile) return StoredState()
        val root = runCatching { JSONObject(stateFile.readText(Charsets.UTF_8)) }.getOrNull() ?: return StoredState()
        val docsObj = root.optJSONObject("docs") ?: JSONObject()
        val docs = LinkedHashMap<String, StoredDocState>()
        docsObj.keys().asSequence().forEach { id ->
            val o = docsObj.optJSONObject(id) ?: return@forEach
            val path = o.optString("path")
            if (path.isNotBlank()) {
                docs[id] = StoredDocState(
                    path = path,
                    localFp = o.optString("local", ""),
                    remoteFp = o.optString("remote", ""),
                    remoteSig = o.optString("remoteSig", ""),
                )
            }
        }
        val foldersObj = root.optJSONObject("folders") ?: JSONObject()
        val folders = LinkedHashMap<String, String>()
        foldersObj.keys().asSequence().forEach { id ->
            val path = foldersObj.optString(id)
            if (path.isNotBlank()) folders[id] = path
        }
        val assetsObj = root.optJSONObject("assets") ?: JSONObject()
        val assets = LinkedHashMap<String, String>()
        assetsObj.keys().asSequence().forEach { local ->
            val cloud = assetsObj.optString(local)
            if (local.isNotBlank() && cloud.isNotBlank()) assets[local] = cloud
        }
        val assetSigsObj = root.optJSONObject("assetSigs") ?: JSONObject()
        val assetSigs = LinkedHashMap<String, String>()
        assetSigsObj.keys().asSequence().forEach { cloud ->
            val sig = assetSigsObj.optString(cloud)
            if (cloud.isNotBlank() && sig.isNotBlank()) assetSigs[cloud] = sig
        }
        val assetHashesObj = root.optJSONObject("assetHashes") ?: JSONObject()
        val assetHashes = LinkedHashMap<String, String>()
        assetHashesObj.keys().asSequence().forEach { cloud ->
            val hash = assetHashesObj.optString(cloud)
            if (cloud.isNotBlank() && hash.isNotBlank()) assetHashes[cloud] = hash
        }
        val assetStampsObj = root.optJSONObject("assetStamps") ?: JSONObject()
        val assetStamps = LinkedHashMap<String, String>()
        assetStampsObj.keys().asSequence().forEach { cloud ->
            val stamp = assetStampsObj.optString(cloud)
            if (cloud.isNotBlank() && stamp.isNotBlank()) assetStamps[cloud] = stamp
        }
        val quietObj = root.optJSONObject("quietFiles") ?: JSONObject()
        val quietFiles = LinkedHashMap<String, QuietFileState>()
        quietObj.keys().asSequence().forEach { path ->
            val o = quietObj.optJSONObject(path) ?: return@forEach
            val baseObj = o.optJSONObject("base") ?: JSONObject()
            val base = LinkedHashMap<String, String>()
            baseObj.keys().asSequence().forEach { id -> base[id] = baseObj.optString(id) }
            quietFiles[path] = QuietFileState(
                localHash = o.optString("local", ""),
                remoteSig = o.optString("remote", ""),
                base = base,
            )
        }
        return StoredState(
            lastSyncAt = root.optLong("lastSyncAt", 0L),
            docs = docs,
            folders = folders,
            assets = assets,
            assetSigs = assetSigs,
            assetHashes = assetHashes,
            assetStamps = assetStamps,
            quietFiles = quietFiles,
        )
    }

    private fun saveState(state: StoredState) {
        val root = JSONObject()
        root.put("version", 1)
        root.put("lastSyncAt", state.lastSyncAt)
        val docs = JSONObject()
        state.docs.forEach { (id, s) ->
            docs.put(
                id,
                JSONObject()
                    .put("path", s.path)
                    .put("local", s.localFp)
                    .put("remote", s.remoteFp)
                    .put("remoteSig", s.remoteSig),
            )
        }
        root.put("docs", docs)
        val folders = JSONObject()
        state.folders.forEach { (id, path) -> folders.put(id, path) }
        root.put("folders", folders)
        val assets = JSONObject()
        state.assets.forEach { (local, cloud) -> assets.put(local, cloud) }
        root.put("assets", assets)
        val assetSigs = JSONObject()
        state.assetSigs.forEach { (cloud, sig) -> assetSigs.put(cloud, sig) }
        root.put("assetSigs", assetSigs)
        val assetHashes = JSONObject()
        state.assetHashes.forEach { (cloud, hash) -> assetHashes.put(cloud, hash) }
        root.put("assetHashes", assetHashes)
        val assetStamps = JSONObject()
        state.assetStamps.forEach { (cloud, stamp) -> assetStamps.put(cloud, stamp) }
        root.put("assetStamps", assetStamps)
        val quiet = JSONObject()
        state.quietFiles.forEach { (path, s) ->
            val base = JSONObject()
            s.base.forEach { (id, fp) -> base.put(id, fp) }
            quiet.put(
                path,
                JSONObject()
                    .put("local", s.localHash)
                    .put("remote", s.remoteSig)
                    .put("base", base),
            )
        }
        root.put("quietFiles", quiet)
        runCatching {
            stateFile.parentFile?.mkdirs()
            stateFile.writeText(root.toString(2), Charsets.UTF_8)
        }
    }
}

private fun stableId(seed: String): String =
    UUID.nameUUIDFromBytes("quietnext-windows:$seed".toByteArray(Charsets.UTF_8)).toString()

private fun sha256Hex(text: String): String = sha256Hex(text.toByteArray(Charsets.UTF_8))

private fun sha256Hex(bytes: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
    return digest.joinToString("") { "%02x".format(it) }
}

private fun assetStamp(file: File): String = "${file.length()}:${file.lastModified()}"

internal fun manifestHashToken(manifestObj: JSONObject?): String {
    if (manifestObj == null) return ""
    val value = manifestObj.opt("hash") ?: return ""
    return when (value) {
        is String -> value
        is Number -> value.toString()
        else -> ""
    }
}

internal fun sanitizeManifestJson(text: String): String {
    val pattern = Regex("(\"hash\"\\s*:\\s*)(\\d+)(\\s*[,}])")
    return pattern.replace(text) { match ->
        "${match.groupValues[1]}\"${match.groupValues[2]}\"${match.groupValues[3]}"
    }
}

internal fun manifestFilesForWrite(files: JSONObject): JSONObject {
    val out = JSONObject()
    files.keys().asSequence().forEach { path ->
        val entry = files.optJSONObject(path) ?: return@forEach
        val copy = JSONObject(entry.toString())
        val hash = manifestHashToken(entry)
        if (hash.isNotBlank()) {
            runCatching { BigInteger(hash) }.getOrNull()?.let { copy.put("hash", it) }
        }
        out.put(path, copy)
    }
    return out
}

internal fun manifestObjectMatchesValues(manifestObj: JSONObject?, size: Long, hash: String): Boolean {
    if (manifestObj == null || hash.isBlank()) return false
    val manifestSize = manifestObj.optLong("size", Long.MIN_VALUE)
    if (manifestSize == Long.MIN_VALUE || manifestSize != size) return false
    val manifestHash = manifestHashToken(manifestObj)
    return manifestHash.isNotBlank() && manifestHash == hash
}

internal fun manifestObjectMatchesBytes(manifestObj: JSONObject?, bytes: ByteArray): Boolean =
    manifestObjectMatchesValues(manifestObj, bytes.size.toLong(), WindowsHash.ofBytes(bytes))

internal fun manifestObjectSig(manifestObj: JSONObject?): String {
    if (manifestObj == null) return ""
    val size = manifestObj.optLong("size", Long.MIN_VALUE)
    val modified = manifestObj.optLong("modified", Long.MIN_VALUE)
    val hash = manifestHashToken(manifestObj)
    if (size == Long.MIN_VALUE && modified == Long.MIN_VALUE && hash.isBlank()) return ""
    return "$size|$modified|$hash"
}

internal fun remoteMetadataSig(path: String, meta: WinMeta, manifestObj: JSONObject?): String {
    val sig = manifestObjectSig(manifestObj)
    if (sig.isBlank()) return ""
    return sha256Hex("$path\u0001${meta.canonical()}\u0001$sig")
}

internal fun assetMetadataSig(cloudPath: String, manifestObj: JSONObject?): String {
    val sig = manifestObjectSig(manifestObj)
    if (sig.isBlank()) return ""
    return sha256Hex("$cloudPath\u0001$sig")
}
