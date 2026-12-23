package com.quietnext.android.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.quietnext.android.data.DocumentEntity
import com.quietnext.android.data.FieldType
import com.quietnext.android.data.MultiTableModel
import com.quietnext.android.data.QuietRepository
import com.quietnext.android.data.TableCodec
import com.quietnext.android.data.TableField
import com.quietnext.android.data.TableRecord
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

class TableViewModel(
    private val repository: QuietRepository,
    val docId: String,
) : ViewModel() {
    private val _model = MutableStateFlow(MultiTableModel())
    val model: StateFlow<MultiTableModel> = _model.asStateFlow()

    var loaded by mutableStateOf(false)
        private set
    var saveState by mutableStateOf(SaveState.SAVED)
        private set
    var saveError by mutableStateOf<String?>(null)
        private set

    private var saveJob: Job? = null

    init {
        viewModelScope.launch {
            val doc = repository.database.documentDao().getById(docId)
            if (doc != null) {
                val parsed = TableCodec.decode(doc.content)
                _model.value = if (parsed.fields.isEmpty()) TableCodec.newTableModel(doc.title.ifBlank { "未命名多维表格" }) else parsed
                loaded = true
                runCatching { repository.markOpened(docId) }
            } else {
                loaded = true
                saveState = SaveState.ERROR
                saveError = "文档不存在"
            }
        }
    }

    fun update(transform: (MultiTableModel) -> MultiTableModel) {
        _model.value = transform(_model.value)
        scheduleSave()
    }

    fun setTitle(title: String) {
        update { it.copy(title = title) }
    }

    fun setView(view: String) {
        update { current ->
            var next = current.copy(view = view)
            if (view == "kanban" && next.kanbanFieldId == null) {
                next = next.copy(
                    kanbanFieldId = next.fields.firstOrNull {
                        it.type == FieldType.SELECT || it.type == FieldType.MULTI_SELECT || it.type == FieldType.PERSON
                    }?.id,
                )
            }
            if (view == "timeline" && next.timelineStartFieldId == null) {
                val dateFields = next.fields.filter { it.type == FieldType.DATE }
                next = next.copy(
                    timelineStartFieldId = dateFields.firstOrNull()?.id,
                    timelineEndFieldId = next.timelineEndFieldId ?: dateFields.getOrNull(1)?.id,
                )
            }
            next
        }
    }

    fun addRecord() {
        update { current ->
            val id = "r_" + UUID.randomUUID().toString().replace("-", "").take(10)
            val firstField = current.fields.firstOrNull()
            val value = if (firstField?.type == FieldType.TEXT) mapOf(firstField.id to "新记录") else emptyMap()
            current.copy(
                records = current.records + TableRecord(
                    id = id,
                    values = value,
                    colorIndex = -1,
                    createdAt = System.currentTimeMillis(),
                ),
            )
        }
    }

    fun updateRecord(updated: TableRecord) {
        update { current ->
            current.copy(records = current.records.map { if (it.id == updated.id) updated else it })
        }
    }

    fun deleteRecord(recordId: String) {
        update { current -> current.copy(records = current.records.filterNot { it.id == recordId }) }
    }

    fun addField(field: TableField) {
        update { current -> current.copy(fields = current.fields + field) }
    }

    fun updateField(field: TableField) {
        update { current ->
            current.copy(fields = current.fields.map { if (it.id == field.id) field else it })
        }
    }

    fun deleteField(fieldId: String) {
        update { current ->
            current.copy(
                fields = current.fields.filterNot { it.id == fieldId },
                records = current.records.map { record -> record.copy(values = record.values - fieldId) },
                groupByFieldId = current.groupByFieldId?.takeUnless { it == fieldId },
                kanbanFieldId = current.kanbanFieldId?.takeUnless { it == fieldId },
                timelineStartFieldId = current.timelineStartFieldId?.takeUnless { it == fieldId },
                timelineEndFieldId = current.timelineEndFieldId?.takeUnless { it == fieldId },
                filters = current.filters.filterNot { it.fieldId == fieldId },
                sorts = current.sorts.filterNot { it.fieldId == fieldId },
            )
        }
    }

    fun replaceModel(newModel: MultiTableModel) {
        _model.value = newModel.copy(title = _model.value.title.ifBlank { newModel.title })
        scheduleSave()
    }

    private fun scheduleSave() {
        saveState = SaveState.SAVING
        saveError = null
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(500)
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
        val model = _model.value
        return runCatching {
            repository.saveDocument(
                doc.copy(
                    title = model.title.ifBlank { "未命名多维表格" },
                    content = TableCodec.encode(model),
                ),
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
}

class TableViewModelFactory(
    private val repository: QuietRepository,
    private val docId: String,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = TableViewModel(repository, docId) as T
}
