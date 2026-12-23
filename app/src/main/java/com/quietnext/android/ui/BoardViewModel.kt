package com.quietnext.android.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.quietnext.android.data.BoardCodec
import com.quietnext.android.data.BoardElement
import com.quietnext.android.data.BoardModel
import com.quietnext.android.data.DocumentEntity
import com.quietnext.android.data.QuietRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class BoardViewModel(
    private val repository: QuietRepository,
    val docId: String,
) : ViewModel() {
    private val _model = MutableStateFlow(BoardModel())
    val model: StateFlow<BoardModel> = _model.asStateFlow()
    val document: StateFlow<DocumentEntity?> = repository.observeDocument(docId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    var loaded by mutableStateOf(false)
        private set
    var saveState by mutableStateOf(SaveState.SAVED)
        private set
    var saveError by mutableStateOf<String?>(null)
        private set
    var selectedId by mutableStateOf<String?>(null)
    var draft by mutableStateOf<BoardElement?>(null)
    var lastCanvasWidth: Int = 0
    var lastCanvasHeight: Int = 0

    var strokeColor by mutableStateOf(0xFF1F2329.toInt())
    var fillColor by mutableStateOf(0x00000000)
    var strokeWidth by mutableStateOf(5f)
    var fontSize by mutableStateOf(44f)

    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set

    private val undoStack = ArrayDeque<BoardModel>()
    private val redoStack = ArrayDeque<BoardModel>()
    private var saveJob: Job? = null

    init {
        viewModelScope.launch {
            val doc = repository.database.documentDao().getById(docId)
            if (doc != null) {
                _model.value = BoardCodec.decode(doc.content)
                loaded = true
                runCatching { repository.markOpened(docId) }
            } else {
                loaded = true
                saveState = SaveState.ERROR
                saveError = "文档不存在"
            }
        }
    }

    private fun setModel(newModel: BoardModel) {
        _model.value = newModel
        val selected = selectedId
        if (selected != null && newModel.elements.none { it.id == selected }) {
            selectedId = null
        }
    }

    private fun updateHistoryFlags() {
        canUndo = undoStack.isNotEmpty()
        canRedo = redoStack.isNotEmpty()
    }

    fun pushHistory() {
        undoStack.addLast(_model.value)
        while (undoStack.size > MAX_HISTORY) undoStack.removeFirst()
        redoStack.clear()
        updateHistoryFlags()
    }

    fun undo() {
        val previous = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(_model.value)
        while (redoStack.size > MAX_HISTORY) redoStack.removeFirst()
        setModel(previous)
        updateHistoryFlags()
        scheduleSave()
    }

    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(_model.value)
        while (undoStack.size > MAX_HISTORY) undoStack.removeFirst()
        setModel(next)
        updateHistoryFlags()
        scheduleSave()
    }

    fun selectedElement(): BoardElement? {
        val id = selectedId ?: return null
        return _model.value.elements.firstOrNull { it.id == id }
    }

    fun select(id: String?) {
        selectedId = id
        if (id != null) {
            val element = _model.value.elements.firstOrNull { it.id == id }
            if (element != null) {
                strokeColor = element.strokeColor
                fillColor = element.backgroundColor
                strokeWidth = element.strokeWidth.coerceAtLeast(1f)
                fontSize = element.fontSize.coerceAtLeast(8f)
            }
        }
    }

    fun hitElementAt(x: Float, y: Float, tolerance: Float): BoardElement? {
        return _model.value.elements.asReversed().firstOrNull { it.contains(x, y, tolerance) }
    }

    fun addElement(element: BoardElement, selectAfter: Boolean = true) {
        pushHistory()
        setModel(_model.value.copy(elements = _model.value.elements + element))
        if (selectAfter) select(element.id)
        scheduleSave()
    }

    fun replaceElements(newElements: List<BoardElement>) {
        pushHistory()
        setModel(_model.value.copy(elements = newElements))
        selectedId = null
        scheduleSave()
    }

    fun clearElements() {
        if (_model.value.elements.isEmpty()) return
        pushHistory()
        setModel(_model.value.copy(elements = emptyList()))
        selectedId = null
        scheduleSave()
    }

    fun updateElement(id: String, transform: (BoardElement) -> BoardElement) {
        val current = _model.value.elements.firstOrNull { it.id == id } ?: return
        val updated = transform(current)
        if (updated == current) return
        pushHistory()
        setModel(_model.value.copy(elements = _model.value.elements.map { if (it.id == id) updated else it }))
        scheduleSave()
    }

    fun deleteElement(id: String) {
        if (_model.value.elements.none { it.id == id }) return
        pushHistory()
        setModel(_model.value.copy(elements = _model.value.elements.filterNot { it.id == id }))
        if (selectedId == id) selectedId = null
        scheduleSave()
    }

    fun duplicateSelected() {
        val original = selectedElement() ?: return
        val copy = original.copy(
            id = BoardElement.newId(),
            x = original.x + 28f,
            y = original.y + 28f,
            seed = (System.currentTimeMillis() and 0x7fffffff).toInt(),
        )
        addElement(copy)
    }

    fun bringToFront(id: String) {
        val current = _model.value.elements.firstOrNull { it.id == id } ?: return
        if (_model.value.elements.lastOrNull()?.id == id) return
        pushHistory()
        setModel(_model.value.copy(elements = _model.value.elements.filterNot { it.id == id } + current))
        scheduleSave()
    }

    fun sendToBack(id: String) {
        val current = _model.value.elements.firstOrNull { it.id == id } ?: return
        if (_model.value.elements.firstOrNull()?.id == id) return
        pushHistory()
        setModel(_model.value.copy(elements = listOf(current) + _model.value.elements.filterNot { it.id == id }))
        scheduleSave()
    }

    fun beginChange() {
        pushHistory()
    }

    fun applyLive(transform: (BoardModel) -> BoardModel) {
        setModel(transform(_model.value))
    }

    fun commitChange() {
        scheduleSave()
    }

    fun applyStyle(stroke: Int, fill: Int, width: Float, font: Float) {
        strokeColor = stroke
        fillColor = fill
        strokeWidth = width.coerceAtLeast(1f)
        fontSize = font.coerceAtLeast(8f)
        val id = selectedId ?: return
        val current = _model.value.elements.firstOrNull { it.id == id } ?: return
        pushHistory()
        val updated = current.copy(
            strokeColor = stroke,
            backgroundColor = fill,
            strokeWidth = width.coerceAtLeast(1f),
            fontSize = font.coerceAtLeast(8f),
        )
        setModel(_model.value.copy(elements = _model.value.elements.map { if (it.id == id) updated else it }))
        scheduleSave()
    }

    fun setViewport(zoom: Float, panX: Float, panY: Float) {
        val current = _model.value
        if (current.zoom == zoom && current.scrollX == panX && current.scrollY == panY) return
        _model.value = current.copy(zoom = zoom, scrollX = panX, scrollY = panY)
        scheduleSave()
    }

    private fun scheduleSave() {
        saveState = SaveState.SAVING
        saveError = null
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(600)
            saveInternal()
        }
    }

    private suspend fun saveInternal(): DocumentEntity? {
        val doc = repository.database.documentDao().getById(docId)
        if (doc == null) {
            saveState = SaveState.ERROR
            saveError = "文档不存在"
            return null
        }
        return runCatching {
            repository.saveDocument(
                doc.copy(content = BoardCodec.encode(_model.value)),
                snapshot = false,
            )
        }.fold(
            onSuccess = { saved ->
                saveState = SaveState.SAVED
                saveError = null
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

    private companion object {
        const val MAX_HISTORY = 60
    }
}

class BoardViewModelFactory(
    private val repository: QuietRepository,
    private val docId: String,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = BoardViewModel(repository, docId) as T
}
