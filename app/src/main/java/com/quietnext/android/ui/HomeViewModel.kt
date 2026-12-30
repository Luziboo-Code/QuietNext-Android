package com.quietnext.android.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.quietnext.android.AppContainer
import com.quietnext.android.data.DocKind
import com.quietnext.android.data.DocumentEntity
import com.quietnext.android.data.FolderEntity
import com.quietnext.android.data.TemplateEntity
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface HomeEvent {
    data class OpenDocument(val document: DocumentEntity) : HomeEvent
    data class Message(val text: String) : HomeEvent
    data class FolderUnlocked(val folderId: String) : HomeEvent
}

class HomeViewModel(private val container: AppContainer) : ViewModel() {
    private val repository = container.repository
    private val settingsStore = container.settingsStore

    val folders = repository.folders.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val documents = repository.activeDocuments.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val trashDocuments = repository.trashDocuments.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val templates = repository.templates.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val settings = settingsStore.settings

    private val _events = MutableSharedFlow<HomeEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<HomeEvent> = _events.asSharedFlow()

    var currentFolderId by mutableStateOf<String?>(null)
    var selectedTab by mutableStateOf("documents")
    var expandedFolders by mutableStateOf<Set<String>>(emptySet())
    var viewMode by mutableStateOf("grid")
    var sortMode by mutableStateOf("manual")
    var minRating by mutableStateOf(1)
    var manageMode by mutableStateOf(false)
    var selectedIds by mutableStateOf<Set<String>>(emptySet())
    private var expansionInitialized = false

    fun initializeExpansion(allFolders: List<FolderEntity>) {
        if (expansionInitialized || allFolders.isEmpty()) return
        expansionInitialized = true
        expandedFolders = allFolders.filter { it.parentId == null }.map { it.id }.toSet()
    }

    fun openFolderInHome(folderId: String?) {
        currentFolderId = folderId
        selectedTab = "documents"
        if (folderId != null) expandedFolders = expandedFolders + folderId
    }

    fun toggleFolderExpanded(folderId: String) {
        expandedFolders = if (folderId in expandedFolders) expandedFolders - folderId else expandedFolders + folderId
    }

    fun selectTab(tab: String) {
        selectedTab = tab
        manageMode = false
        selectedIds = emptySet()
    }

    fun toggleManageMode() {
        manageMode = !manageMode
        selectedIds = emptySet()
    }

    fun toggleSelection(id: String) {
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
    }

    fun selectAll(ids: Set<String>) {
        selectedIds = ids
    }

    fun clearSelection() {
        selectedIds = emptySet()
        manageMode = false
    }

    private fun emitMessage(text: String) {
        _events.tryEmit(HomeEvent.Message(text))
    }

    private fun errorText(error: Throwable): String = error.message ?: error.javaClass.simpleName

    fun createDocument(
        kind: String,
        folderId: String?,
        parentId: String? = null,
        title: String,
        content: String? = null,
        icon: String = "",
    ) {
        viewModelScope.launch {
            runCatching { repository.createDocument(kind, folderId, parentId, title, content, icon) }
                .onSuccess { _events.tryEmit(HomeEvent.OpenDocument(it)) }
                .onFailure { emitMessage(errorText(it)) }
        }
    }

    fun createFromTemplate(template: TemplateEntity, folderId: String?) {
        viewModelScope.launch {
            runCatching {
                val title = template.name
                val content = repository.fillTemplate(template.content, title)
                repository.createDocument(DocKind.DOC, folderId, null, title, content)
            }.onSuccess { _events.tryEmit(HomeEvent.OpenDocument(it)) }
                .onFailure { emitMessage(errorText(it)) }
        }
    }

    fun createFolder(name: String, parentId: String?) {
        viewModelScope.launch {
            runCatching { repository.createFolder(name, parentId) }
                .onSuccess { emitMessage("已创建文件夹「${it.name}」") }
                .onFailure { emitMessage(errorText(it)) }
        }
    }

    fun renameFolder(id: String, name: String) {
        viewModelScope.launch {
            runCatching { repository.renameFolder(id, name) }
                .onSuccess { emitMessage("已重命名") }
                .onFailure { emitMessage(errorText(it)) }
        }
    }

    fun moveFolder(id: String, parentId: String?) {
        viewModelScope.launch {
            runCatching { repository.moveFolder(id, parentId) }
                .onSuccess { emitMessage("已移动文件夹") }
                .onFailure { emitMessage(errorText(it)) }
        }
    }

    fun moveFolderOrder(id: String, up: Boolean) {
        viewModelScope.launch {
            runCatching { repository.moveFolderOrder(id, up) }
                .onFailure { emitMessage(errorText(it)) }
        }
    }

    fun deleteFolder(id: String, onDialogNeeded: (FolderEntity) -> Unit) {
        val folder = folders.value.firstOrNull { it.id == id } ?: return
        onDialogNeeded(folder)
    }

    fun deleteFolderConfirmed(folder: FolderEntity) {
        viewModelScope.launch {
            runCatching { repository.deleteFolder(folder.id) }
                .onSuccess { emitMessage("文件夹已删除，其中的文档已移入回收站") }
                .onFailure { emitMessage(errorText(it)) }
        }
    }

    fun moveDocument(id: String, folderId: String?, parentId: String? = null) {
        viewModelScope.launch {
            runCatching { repository.moveDocument(id, folderId, parentId) }
                .onSuccess { emitMessage("已移动文档") }
                .onFailure { emitMessage(errorText(it)) }
        }
    }

    fun moveDocumentOrder(id: String, up: Boolean) {
        viewModelScope.launch {
            runCatching { repository.moveDocumentOrder(id, up) }
                .onFailure { emitMessage(errorText(it)) }
        }
    }

    fun renameDocument(id: String, title: String) {
        viewModelScope.launch {
            val doc = documents.value.firstOrNull { it.id == id } ?: return@launch
            runCatching { repository.saveDocument(doc.copy(title = title.ifBlank { "未命名文档" }), snapshot = false) }
                .onSuccess { emitMessage("已重命名") }
                .onFailure { emitMessage(errorText(it)) }
        }
    }

    fun setFavorite(id: String, value: Boolean) {
        viewModelScope.launch {
            runCatching { repository.setFavorite(id, value) }
                .onFailure { emitMessage(errorText(it)) }
        }
    }

    fun setPinned(id: String, value: Boolean) {
        viewModelScope.launch {
            runCatching { repository.setPinned(id, value) }
                .onFailure { emitMessage(errorText(it)) }
        }
    }

    fun setRating(id: String, value: Int) {
        viewModelScope.launch {
            runCatching { repository.setRating(id, value) }
                .onFailure { emitMessage(errorText(it)) }
        }
    }

    fun setIconAndCover(id: String, icon: String, cover: String) {
        viewModelScope.launch {
            runCatching { repository.setIconAndCover(id, icon, cover) }
                .onSuccess { emitMessage("已更新图标与封面") }
                .onFailure { emitMessage(errorText(it)) }
        }
    }

    fun duplicateDocument(id: String) {
        viewModelScope.launch {
            runCatching { repository.duplicateDocument(id) }
                .onSuccess { emitMessage("已创建副本「${it?.title.orEmpty()}」") }
                .onFailure { emitMessage(errorText(it)) }
        }
    }

    fun trashDocument(id: String) {
        viewModelScope.launch {
            runCatching { repository.trashDocument(id) }
                .onSuccess { emitMessage("已移入回收站") }
                .onFailure { emitMessage(errorText(it)) }
        }
    }

    fun batchFavorite(ids: Set<String>) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            runCatching { ids.forEach { repository.setFavorite(it, true) } }
                .onSuccess {
                    emitMessage("已收藏 ${ids.size} 篇文档")
                    clearSelection()
                }
                .onFailure { emitMessage(errorText(it)) }
        }
    }

    fun batchTrash(ids: Set<String>) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            runCatching { ids.forEach { repository.trashDocument(it) } }
                .onSuccess {
                    emitMessage("已将 ${ids.size} 篇文档移入回收站")
                    clearSelection()
                }
                .onFailure { emitMessage(errorText(it)) }
        }
    }

    fun batchMove(ids: Set<String>, folderId: String?) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            runCatching { ids.forEach { repository.moveDocument(it, folderId, null) } }
                .onSuccess {
                    emitMessage("已移动 ${ids.size} 篇文档")
                    clearSelection()
                }
                .onFailure { emitMessage(errorText(it)) }
        }
    }

    fun batchMoveOrder(ids: Set<String>, up: Boolean) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                val active = repository.database.documentDao().getActive()
                val selected = active.filter { it.id in ids }
                    .sortedWith(if (up) compareBy<DocumentEntity> { it.sortOrder } else compareByDescending { it.sortOrder })
                selected.forEach { doc -> repository.moveDocumentOrder(doc.id, up) }
            }.onSuccess {
                emitMessage(if (up) "已上移 ${ids.size} 篇文档" else "已下移 ${ids.size} 篇文档")
            }.onFailure { emitMessage(errorText(it)) }
        }
    }

    fun randomOpen() {
        viewModelScope.launch {
            val target = repository.randomDocument()
            if (target == null) {
                emitMessage("还没有勾选用于随机打开的文档或文件夹，请到 设置 › 每日 中选择。")
            } else {
                repository.markOpened(target.id)
                _events.tryEmit(HomeEvent.OpenDocument(target))
            }
        }
    }

    fun importFromUri(uri: android.net.Uri) {
        viewModelScope.launch {
            runCatching {
                val name = container.paths.queryDisplayName(uri).orEmpty()
                if (name.endsWith(".qnbackup", ignoreCase = true)) {
                    val count = repository.importBackupFromUri(uri)
                    emitMessage("已从备份恢复 $count 篇文档")
                    null
                } else {
                    repository.importDocumentFromUri(uri)
                }
            }.onSuccess { doc ->
                if (doc != null) _events.tryEmit(HomeEvent.OpenDocument(doc))
            }.onFailure { emitMessage("导入失败：${errorText(it)}") }
        }
    }

    fun openDocument(doc: DocumentEntity) {
        viewModelScope.launch {
            repository.markOpened(doc.id)
            _events.tryEmit(HomeEvent.OpenDocument(doc))
        }
    }

    fun folderChildrenDocs(folderId: String): List<DocumentEntity> = documents.value.filter { it.folderId == folderId }

    suspend fun decryptDocument(id: String, password: String): DocumentEntity = repository.decryptDocument(id, password)

    suspend fun decryptFolder(id: String, password: String, navigateAfterUnlock: Boolean = true) {
        repository.decryptFolder(id, password)
        if (navigateAfterUnlock) _events.tryEmit(HomeEvent.FolderUnlocked(id))
    }

    suspend fun encryptDocument(id: String, password: String): DocumentEntity = repository.encryptDocument(id, password)

    suspend fun encryptFolder(id: String, password: String) {
        repository.encryptFolder(id, password)
    }

    fun showMessage(message: String) {
        emitMessage(message)
    }
}

class HomeViewModelFactory(private val container: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = HomeViewModel(container) as T
}
