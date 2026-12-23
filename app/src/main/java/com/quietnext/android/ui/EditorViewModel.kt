package com.quietnext.android.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.quietnext.android.data.DocumentEntity
import com.quietnext.android.data.QuietRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class SaveState { SAVED, SAVING, ERROR }

private data class EditSnapshot(val title: String, val content: String)

class EditorViewModel(
    private val repository: QuietRepository,
    val documentId: String,
) : ViewModel() {
    val document: StateFlow<DocumentEntity?> = repository.observeDocument(documentId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    var title by mutableStateOf("")
    var content by mutableStateOf("")
    var loaded by mutableStateOf(false)
    var saveState by mutableStateOf(SaveState.SAVED)
        private set
    var saveError by mutableStateOf<String?>(null)
        private set
    var lastSavedAt by mutableStateOf(0L)
        private set
    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set

    private val undoStack = ArrayDeque<EditSnapshot>()
    private val redoStack = ArrayDeque<EditSnapshot>()
    private var keyboardGroupAt = 0L
    private var saveJob: Job? = null

    init {
        viewModelScope.launch {
            val doc = repository.database.documentDao().getById(documentId)
            if (doc != null) applyDocument(doc, force = true)
        }
    }

    fun applyDocument(doc: DocumentEntity, force: Boolean = false) {
        if (force || !loaded) {
            title = doc.title
            content = doc.content
            loaded = true
            lastSavedAt = doc.updatedAt
            saveState = SaveState.SAVED
            saveError = null
            undoStack.clear()
            redoStack.clear()
            updateUndoFlags()
            keyboardGroupAt = 0L
        }
    }

    fun reloadFromDatabase() {
        viewModelScope.launch {
            val doc = repository.database.documentDao().getById(documentId)
            if (doc != null) applyDocument(doc, force = true)
        }
    }

    private fun pushUndo() {
        undoStack.addLast(EditSnapshot(title, content))
        while (undoStack.size > MAX_UNDO) undoStack.removeFirst()
        redoStack.clear()
        updateUndoFlags()
    }

    private fun updateUndoFlags() {
        canUndo = undoStack.isNotEmpty()
        canRedo = redoStack.isNotEmpty()
    }

    private fun recordTypingSnapshot() {
        val now = System.currentTimeMillis()
        if (now - keyboardGroupAt > 700L) {
            pushUndo()
            keyboardGroupAt = now
        }
    }

    fun onTitleChange(value: String) {
        if (value == title) return
        recordTypingSnapshot()
        title = value
        scheduleSave()
    }

    fun onContentChange(value: String) {
        if (value == content) return
        recordTypingSnapshot()
        content = value
        scheduleSave()
    }

    fun replaceContent(newContent: String, newTitle: String = title, recordUndo: Boolean = true) {
        if (newContent == content && newTitle == title) return
        if (recordUndo) {
            pushUndo()
            keyboardGroupAt = System.currentTimeMillis()
        }
        title = newTitle
        content = newContent
        scheduleSave()
    }

    fun replaceContent(newContent: String) {
        replaceContent(newContent, title, recordUndo = true)
    }

    fun undo() {
        val snapshot = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(EditSnapshot(title, content))
        while (redoStack.size > MAX_UNDO) redoStack.removeFirst()
        title = snapshot.title
        content = snapshot.content
        updateUndoFlags()
        keyboardGroupAt = System.currentTimeMillis()
        scheduleSave()
    }

    fun redo() {
        val snapshot = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(EditSnapshot(title, content))
        while (undoStack.size > MAX_UNDO) undoStack.removeFirst()
        title = snapshot.title
        content = snapshot.content
        updateUndoFlags()
        keyboardGroupAt = System.currentTimeMillis()
        scheduleSave()
    }

    private fun scheduleSave() {
        saveState = SaveState.SAVING
        saveError = null
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(700)
            saveInternal()
        }
    }

    private suspend fun saveInternal(): DocumentEntity? {
        val result = runCatching {
            repository.saveContent(documentId, title, content)
        }
        return result.fold(
            onSuccess = { saved ->
                if (saved != null) {
                    lastSavedAt = saved.updatedAt
                    saveState = SaveState.SAVED
                    saveError = null
                    repository.markOpened(documentId)
                } else {
                    saveState = SaveState.ERROR
                    saveError = "文档不存在"
                }
                saved
            },
            onFailure = { error ->
                saveState = SaveState.ERROR
                saveError = error.message ?: "保存失败"
                null
            },
        )
    }

    suspend fun saveNow(): DocumentEntity? {
        saveJob?.cancel()
        saveState = SaveState.SAVING
        return saveInternal()
    }

    fun updateSaveError(message: String) {
        saveState = SaveState.ERROR
        saveError = message
    }

    private companion object {
        const val MAX_UNDO = 80
    }
}

class EditorViewModelFactory(
    private val repository: QuietRepository,
    private val documentId: String,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = EditorViewModel(repository, documentId) as T
}
