package com.quietnext.android.ui

import com.quietnext.android.R

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.quietnext.android.AppContainer
import com.quietnext.android.core.ColorSwatch
import com.quietnext.android.core.QCard
import com.quietnext.android.core.QIconButton
import com.quietnext.android.core.QTextButton
import com.quietnext.android.core.QuietColors
import com.quietnext.android.core.RatingStars
import com.quietnext.android.core.useQuietColors
import com.quietnext.android.data.ExportFormat
import com.quietnext.android.data.FieldType
import com.quietnext.android.data.MultiTableModel
import com.quietnext.android.data.SelectOption
import com.quietnext.android.data.TableCodec
import com.quietnext.android.data.TableField
import com.quietnext.android.data.TableFilter
import com.quietnext.android.data.TableRecord
import com.quietnext.android.data.TableSort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TableEditorScreen(
    container: AppContainer,
    docId: String,
    onBack: () -> Unit,
) {
    val vm: TableViewModel = viewModel(
        key = "table:$docId",
        factory = remember(docId) { TableViewModelFactory(container.repository, docId) },
    )
    val model by vm.model.collectAsStateWithLifecycle()
    val colors = useQuietColors()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbar = remember { SnackbarHostState() }
    var leaving by remember { mutableStateOf(false) }
    var moreMenuOpen by remember { mutableStateOf(false) }
    var showFieldsManager by remember { mutableStateOf(false) }
    var creatingField by remember { mutableStateOf(false) }
    var editingField by remember { mutableStateOf<TableField?>(null) }
    var deleteFieldTarget by remember { mutableStateOf<TableField?>(null) }
    var editRecord by remember { mutableStateOf<TableRecord?>(null) }
    var editFieldId by remember { mutableStateOf<String?>(null) }
    var deleteRecordTarget by remember { mutableStateOf<TableRecord?>(null) }
    var showFilter by remember { mutableStateOf(false) }
    var showSort by remember { mutableStateOf(false) }
    var showGroup by remember { mutableStateOf(false) }
    var pendingImportModel by remember { mutableStateOf<MultiTableModel?>(null) }
    var pendingExportDoc by remember { mutableStateOf<com.quietnext.android.data.DocumentEntity?>(null) }

    val filtered = remember(model) { TableCodec.filteredAndSorted(model) }

    LaunchedEffect(vm.saveState, vm.saveError) {
        if (vm.saveState == SaveState.ERROR && !vm.saveError.isNullOrBlank()) {
            snackbar.showSnackbar("保存失败：${vm.saveError}")
        }
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) scope.launch { runCatching { vm.saveNow() } }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun saveAndBack() {
        if (leaving) return
        leaving = true
        scope.launch {
            val saved = runCatching { vm.saveNow() }.getOrNull()
            leaving = false
            if (saved != null) onBack() else snackbar.showSnackbar("保存失败，无法离开")
        }
    }

    BackHandler { saveAndBack() }

    val csvImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val fileName = container.paths.queryDisplayName(uri) ?: "导入.csv"
                    val bytes = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: error("无法读取文件")
                    }
                    if (bytes.size > 8 * 1024 * 1024) error("CSV 文件过大")
                    val text = bytes.toString(Charsets.UTF_8)
                    TableCodec.fromCsv(text, vm.model.value.title.ifBlank { ImportUtilsBaseName(fileName) })
                }.onSuccess { pendingImportModel = it }
                    .onFailure { snackbar.showSnackbar("导入 CSV 失败：${it.message ?: "格式不正确"}") }
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(CreateDocumentContract()) { uri ->
        val doc = pendingExportDoc
        pendingExportDoc = null
        if (uri != null && doc != null) {
            scope.launch {
                runCatching {
                    val bytes = container.exportManager.exportBytes(doc, ExportFormat.TABLE_CSV)
                    container.exportManager.writeToUri(uri, bytes)
                }.onSuccess { snackbar.showSnackbar("已导出 CSV") }
                    .onFailure { snackbar.showSnackbar("导出失败：${it.message ?: "未知错误"}") }
            }
        }
    }

    fun startExportCsv() {
        scope.launch {
            val saved = runCatching { vm.saveNow() }.getOrNull() ?: return@launch
            pendingExportDoc = saved
            exportLauncher.launch(
                ExportFormat.TABLE_CSV.mime to container.exportManager.suggestedFileName(saved, ExportFormat.TABLE_CSV),
            )
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(colors.page)) {
        Column(modifier = Modifier.fillMaxSize()) {
            AppTopBar(
                title = "多维表格",
                subtitle = if (vm.loaded) "共 ${model.records.size} 条记录 · 自动保存" else "正在载入…",
                onBack = { saveAndBack() },
                actions = {
                    QIconButton(R.drawable.ic_qn_plus, "新建记录", onClick = { vm.addRecord() }, enabled = vm.loaded)
                    QIconButton(R.drawable.ic_qne_view_settings, "字段管理", onClick = { showFieldsManager = true }, enabled = vm.loaded)
                    Box {
                        QIconButton(R.drawable.ic_qn_ellipsis, "表格菜单", onClick = { moreMenuOpen = true })
                        DropdownMenu(expanded = moreMenuOpen, onDismissRequest = { moreMenuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("导入 CSV") },
                                leadingIcon = { QIcon(R.drawable.ic_qn_import, contentDescription = null) },
                                onClick = {
                                    moreMenuOpen = false
                                    csvImportLauncher.launch(arrayOf("*/*"))
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("导出 CSV") },
                                leadingIcon = { QIcon(R.drawable.ic_qn_export, contentDescription = null) },
                                onClick = {
                                    moreMenuOpen = false
                                    startExportCsv()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("字段管理") },
                                leadingIcon = { QIcon(R.drawable.ic_qne_view_settings, contentDescription = null) },
                                onClick = {
                                    moreMenuOpen = false
                                    showFieldsManager = true
                                },
                            )
                        }
                    }
                },
            )
            if (!vm.loaded) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("▦", fontSize = 22.sp)
                    Spacer(Modifier.width(8.dp))
                    BasicTextField(
                        value = model.title,
                        onValueChange = vm::setTitle,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.titleMedium.copy(color = colors.text, fontWeight = FontWeight.SemiBold),
                        cursorBrush = SolidColor(colors.primary),
                        modifier = Modifier.weight(1f),
                        decorationBox = { inner ->
                            Box {
                                if (model.title.isEmpty()) {
                                    Text("未命名多维表格", style = MaterialTheme.typography.titleMedium, color = colors.tertiaryText)
                                }
                                inner()
                            }
                        },
                    )
                    val status = when (vm.saveState) {
                        SaveState.SAVING -> "保存中…"
                        SaveState.ERROR -> "保存失败"
                        SaveState.SAVED -> "已保存"
                    }
                    Text(status, style = MaterialTheme.typography.labelMedium, color = if (vm.saveState == SaveState.ERROR) colors.danger else colors.secondaryText)
                }
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ChoiceChip("表格", model.view == "table") { vm.setView("table") }
                    Spacer(Modifier.width(8.dp))
                    ChoiceChip("看板", model.view == "kanban") { vm.setView("kanban") }
                    Spacer(Modifier.width(8.dp))
                    ChoiceChip("画廊", model.view == "gallery") { vm.setView("gallery") }
                    Spacer(Modifier.width(8.dp))
                    ChoiceChip("时间轴", model.view == "timeline") { vm.setView("timeline") }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    QIconButton(R.drawable.ic_qn_view_settings, "筛选", { showFilter = true }, selected = model.filters.isNotEmpty())
                    QIconButton(R.drawable.ic_qn_sort_down, "排序", { showSort = true }, selected = model.sorts.isNotEmpty())
                    QIconButton(R.drawable.ic_qne_columns_2, "分组", { showGroup = true }, selected = model.groupByFieldId != null)
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "显示 ${filtered.size} / 共 ${model.records.size}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.secondaryText,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (model.filters.isNotEmpty() || model.sorts.isNotEmpty() || model.groupByFieldId != null) {
                        QIconButton(
                            icon = R.drawable.ic_qn_x,
                            contentDescription = "清除筛选、排序与分组",
                            onClick = { vm.update { it.copy(filters = emptyList(), sorts = emptyList(), groupByFieldId = null) } },
                            tint = colors.danger,
                        )
                    }
                }

                Box(modifier = Modifier.fillMaxWidth().weight(1f).navigationBarsPadding()) {
                    when (model.view) {
                        "kanban" -> KanbanView(
                            model = model,
                            records = filtered,
                            onSelectKanbanField = { fieldId -> vm.update { it.copy(kanbanFieldId = fieldId) } },
                            onAddRecord = { vm.addRecord() },
                            onOpenRecord = { record ->
                                editRecord = record
                                editFieldId = null
                            },
                            onUpdateRecord = { record -> vm.updateRecord(record) },
                            onOpenFields = { showFieldsManager = true },
                        )
                        "gallery" -> GalleryView(
                            model = model,
                            records = filtered,
                            onOpenRecord = { record ->
                                editRecord = record
                                editFieldId = null
                            },
                            onAddRecord = { vm.addRecord() },
                        )
                        "timeline" -> TimelineView(
                            model = model,
                            records = filtered,
                            onOpenRecord = { record ->
                                editRecord = record
                                editFieldId = null
                            },
                            onSelectStart = { fieldId ->
                                vm.update { current ->
                                    current.copy(
                                        timelineStartFieldId = fieldId,
                                        timelineEndFieldId = current.timelineEndFieldId?.takeUnless { it == fieldId }
                                            ?: current.fields.firstOrNull { it.type == FieldType.DATE && it.id != fieldId }?.id,
                                    )
                                }
                            },
                            onSelectEnd = { fieldId -> vm.update { it.copy(timelineEndFieldId = fieldId) } },
                            onOpenFields = { showFieldsManager = true },
                        )
                        else -> TableView(
                            model = model,
                            records = filtered,
                            onCellClick = { record, field ->
                                editRecord = record
                                editFieldId = field.id
                            },
                            onEditRecord = { record ->
                                editRecord = record
                                editFieldId = null
                            },
                            onDeleteRecord = { record -> deleteRecordTarget = record },
                            onAddRecord = { vm.addRecord() },
                            onAddField = {
                                creatingField = true
                                editingField = null
                            },
                            onEditField = { field ->
                                showFieldsManager = false
                                creatingField = false
                                editingField = field
                            },
                        )
                    }
                }
            }
        }
        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp),
        )
    }

    if (showFieldsManager) {
        FieldsManagerDialog(
            fields = model.fields,
            onAdd = {
                showFieldsManager = false
                creatingField = true
                editingField = null
            },
            onEdit = { field ->
                showFieldsManager = false
                creatingField = false
                editingField = field
            },
            onDelete = { field ->
                showFieldsManager = false
                deleteFieldTarget = field
            },
            onDismiss = { showFieldsManager = false },
        )
    }

    if (creatingField || editingField != null) {
        FieldEditorDialog(
            initial = editingField,
            onSave = { field ->
                if (editingField != null) vm.updateField(field) else vm.addField(field)
                creatingField = false
                editingField = null
            },
            onDismiss = {
                creatingField = false
                editingField = null
            },
        )
    }

    deleteFieldTarget?.let { field ->
        ConfirmDialog(
            title = "删除字段",
            message = "删除字段「${field.name}」及该列在所有记录中的数据？此操作无法撤销。",
            confirmLabel = "删除",
            danger = true,
            onConfirm = {
                vm.deleteField(field.id)
                deleteFieldTarget = null
            },
            onDismiss = { deleteFieldTarget = null },
        )
    }

    editRecord?.let { record ->
        val current = model.records.firstOrNull { it.id == record.id } ?: record
        RecordEditorDialog(
            model = model,
            record = current,
            onlyFieldId = editFieldId,
            onSave = { updated ->
                vm.updateRecord(updated)
                editRecord = null
                editFieldId = null
            },
            onDelete = if (editFieldId == null) {
                {
                    deleteRecordTarget = current
                    editRecord = null
                    editFieldId = null
                }
            } else null,
            onDismiss = {
                editRecord = null
                editFieldId = null
            },
        )
    }

    deleteRecordTarget?.let { record ->
        val primary = primaryField(model)
        val title = primary?.let { field -> record.values[field.id].orEmpty() }.orEmpty().ifBlank { "这条记录" }
        ConfirmDialog(
            title = "删除记录",
            message = "永久删除记录「$title」？此操作无法撤销。",
            confirmLabel = "删除",
            danger = true,
            onConfirm = {
                vm.deleteRecord(record.id)
                deleteRecordTarget = null
            },
            onDismiss = { deleteRecordTarget = null },
        )
    }

    if (showFilter) {
        FilterDialog(
            model = model,
            onFiltersChange = { filters -> vm.update { it.copy(filters = filters) } },
            onDismiss = { showFilter = false },
        )
    }

    if (showSort) {
        SortDialog(
            model = model,
            onSortsChange = { sorts -> vm.update { it.copy(sorts = sorts) } },
            onDismiss = { showSort = false },
        )
    }

    if (showGroup) {
        GroupDialog(
            model = model,
            onSelect = { fieldId ->
                vm.update { it.copy(groupByFieldId = fieldId) }
                showGroup = false
            },
            onDismiss = { showGroup = false },
        )
    }

    pendingImportModel?.let { imported ->
        ConfirmDialog(
            title = "导入 CSV",
            message = "导入 CSV 会替换当前表格的字段与记录（将导入 ${imported.fields.size} 个字段、${imported.records.size} 条记录）。是否继续？",
            confirmLabel = "导入并替换",
            onConfirm = {
                vm.replaceModel(imported.copy(view = "table"))
                pendingImportModel = null
                scope.launch { snackbar.showSnackbar("已导入 ${imported.records.size} 条记录") }
            },
            onDismiss = { pendingImportModel = null },
        )
    }
}

private fun ImportUtilsBaseName(fileName: String): String = fileName.substringBeforeLast('.').ifBlank { "导入表格" }

private fun primaryField(model: MultiTableModel): TableField? =
    model.fields.firstOrNull { it.type == FieldType.TEXT } ?: model.fields.firstOrNull()

private fun primaryText(model: MultiTableModel, record: TableRecord): String {
    val field = primaryField(model) ?: return "未命名记录"
    return TableCodec.displayValue(field, record).ifBlank { "未命名记录" }
}

private fun fieldTypeLabel(type: FieldType): String = type.labelZh

private fun tableRowAccent(colorIndex: Int, colors: QuietColors): Color =
    if (colorIndex in 0 until minOf(TableCodec.ROW_COLOR_COUNT, colors.folderPalette.size)) {
        colors.folderPalette[colorIndex]
    } else {
        colors.primary
    }

private fun tableRowBackground(colorIndex: Int, colors: QuietColors): Color =
    if (colorIndex in 0 until minOf(TableCodec.ROW_COLOR_COUNT, colors.folderPalette.size)) {
        colors.folderPalette[colorIndex].copy(alpha = 0.14f)
    } else {
        Color.Transparent
    }

@Composable
private fun TableView(
    model: MultiTableModel,
    records: List<TableRecord>,
    onCellClick: (TableRecord, TableField) -> Unit,
    onEditRecord: (TableRecord) -> Unit,
    onDeleteRecord: (TableRecord) -> Unit,
    onAddRecord: () -> Unit,
    onAddField: () -> Unit,
    onEditField: (TableField) -> Unit,
) {
    val colors = useQuietColors()
    val fields = model.fields
    fun fieldWidth(index: Int) = if (index == 0) 200.dp else 160.dp
    val totalWidth = 48.dp + fields.mapIndexed { index, _ -> fieldWidth(index) }.fold(0.dp) { acc, dp -> acc + dp } + 56.dp
    val hScroll = rememberScrollState()

    Box(modifier = Modifier.fillMaxSize().horizontalScroll(hScroll)) {
        LazyColumn(
            modifier = Modifier.width(totalWidth).fillMaxHeight(),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            item(key = "table-header") {
                Row(modifier = Modifier.height(48.dp).background(colors.tableHeader)) {
                    Box(modifier = Modifier.width(48.dp).fillMaxHeight().border(0.5.dp, colors.divider))
                    fields.forEachIndexed { index, field ->
                        Box(
                            modifier = Modifier
                                .width(fieldWidth(index))
                                .fillMaxHeight()
                                .border(0.5.dp, colors.divider)
                                .clickable { onEditField(field) }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Column {
                                Text(
                                    field.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.text,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(fieldTypeLabel(field.type), style = MaterialTheme.typography.labelMedium, color = colors.tertiaryText)
                            }
                        }
                    }
                    Box(
                        modifier = Modifier.width(56.dp).fillMaxHeight().border(0.5.dp, colors.divider).clickable { onAddField() },
                        contentAlignment = Alignment.Center,
                    ) {
                        QIcon(R.drawable.ic_qn_plus, contentDescription = "添加字段", tint = colors.primary, modifier = Modifier.size(22.dp))
                    }
                }
            }
            if (records.isEmpty()) {
                item(key = "table-empty") {
                    Column(
                        modifier = Modifier.width(totalWidth).height(140.dp).padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text("还没有记录", style = MaterialTheme.typography.titleMedium, color = colors.text)
                        Spacer(Modifier.height(4.dp))
                        Text("点击下方按钮添加第一条记录。", style = MaterialTheme.typography.bodySmall, color = colors.secondaryText)
                        Spacer(Modifier.height(10.dp))
                        QTextButton("新建记录", onClick = onAddRecord, primary = true, icon = R.drawable.ic_qn_plus)
                    }
                }
            }
            itemsIndexed(records, key = { _, record -> record.id }) { index, record ->
                TableRecordRow(
                    index = index,
                    record = record,
                    fields = fields,
                    fieldWidth = { fieldIndex -> fieldWidth(fieldIndex) },
                    onCellClick = { field -> onCellClick(record, field) },
                    onEdit = { onEditRecord(record) },
                    onDelete = { onDeleteRecord(record) },
                )
            }
            item(key = "table-stats") {
                Row(modifier = Modifier.heightIn(min = 52.dp).background(colors.tableHeader.copy(alpha = 0.55f))) {
                    Box(
                        modifier = Modifier.width(48.dp).heightIn(min = 52.dp).border(0.5.dp, colors.divider),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("统计", style = MaterialTheme.typography.labelMedium, color = colors.secondaryText)
                    }
                    fields.forEachIndexed { index, field ->
                        Box(
                            modifier = Modifier
                                .width(fieldWidth(index))
                                .heightIn(min = 52.dp)
                                .border(0.5.dp, colors.divider)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                            Text(
                                TableCodec.stats(field, records),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.secondaryText,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Box(modifier = Modifier.width(56.dp).heightIn(min = 52.dp).border(0.5.dp, colors.divider))
                }
            }
            item(key = "table-add-row") {
                Row(modifier = Modifier.height(52.dp)) {
                    Box(modifier = Modifier.width(48.dp).fillMaxHeight().border(0.5.dp, colors.divider))
                    Row(
                        modifier = Modifier
                            .width(totalWidth - 48.dp)
                            .fillMaxHeight()
                            .border(0.5.dp, colors.divider)
                            .clickable { onAddRecord() }
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        QIcon(R.drawable.ic_qn_plus, contentDescription = null, tint = colors.primary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("新建记录", style = MaterialTheme.typography.bodyMedium, color = colors.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun TableRecordRow(
    index: Int,
    record: TableRecord,
    fields: List<TableField>,
    fieldWidth: (Int) -> androidx.compose.ui.unit.Dp,
    onCellClick: (TableField) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = useQuietColors()
    var menuOpen by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth().background(tableRowBackground(record.colorIndex, colors))) {
        Row(modifier = Modifier.height(56.dp)) {
            Box(
                modifier = Modifier.width(48.dp).fillMaxHeight().border(0.5.dp, colors.divider).clickable { onEdit() },
                contentAlignment = Alignment.Center,
            ) {
                Text("${index + 1}", style = MaterialTheme.typography.labelMedium, color = colors.secondaryText)
            }
            fields.forEachIndexed { fieldIndex, field ->
                val display = TableCodec.displayValue(field, record)
                Box(
                    modifier = Modifier
                        .width(fieldWidth(fieldIndex))
                        .fillMaxHeight()
                        .border(0.5.dp, colors.divider)
                        .clickable { onCellClick(field) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = display.ifBlank { "—" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (display.isBlank()) colors.tertiaryText else colors.text,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Box(
                modifier = Modifier.width(56.dp).fillMaxHeight().border(0.5.dp, colors.divider),
                contentAlignment = Alignment.Center,
            ) {
                Box {
                    QIconButton(
                        icon = R.drawable.ic_qn_ellipsis,
                        contentDescription = "记录操作",
                        onClick = { menuOpen = true },
                        tint = colors.secondaryText,
                    )
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("编辑记录") },
                            leadingIcon = { QIcon(R.drawable.ic_qn_square_pen, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                onEdit()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("删除记录", color = colors.danger) },
                            leadingIcon = { QIcon(R.drawable.ic_qn_bin, contentDescription = null, tint = colors.danger) },
                            onClick = {
                                menuOpen = false
                                onDelete()
                            },
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = colors.divider.copy(alpha = 0.4f))
    }
}

@Composable
private fun KanbanView(
    model: MultiTableModel,
    records: List<TableRecord>,
    onSelectKanbanField: (String) -> Unit,
    onAddRecord: () -> Unit,
    onOpenRecord: (TableRecord) -> Unit,
    onUpdateRecord: (TableRecord) -> Unit,
    onOpenFields: () -> Unit,
) {
    val colors = useQuietColors()
    val groupFields = model.fields.filter { it.type == FieldType.SELECT || it.type == FieldType.MULTI_SELECT || it.type == FieldType.PERSON }
    val selected = groupFields.firstOrNull { it.id == model.kanbanFieldId } ?: groupFields.firstOrNull()
    var menuOpen by remember { mutableStateOf(false) }
    if (selected == null) {
        Column(modifier = Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            QCard(modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth(), padding = 18.dp) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("看板需要单选、多选或人员字段", style = MaterialTheme.typography.titleMedium, color = colors.text)
                    Spacer(Modifier.height(6.dp))
                    Text("添加一个单选字段作为分列依据，记录就会按选项分列显示。", style = MaterialTheme.typography.bodyMedium, color = colors.secondaryText)
                    Spacer(Modifier.height(12.dp))
                    QTextButton("字段管理", onClick = onOpenFields, primary = true, icon = R.drawable.ic_qne_view_settings)
                }
            }
        }
        return
    }
    val groups = TableCodec.groups(model.copy(kanbanFieldId = selected.id), records)
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("分列字段", style = MaterialTheme.typography.labelLarge, color = colors.secondaryText)
            Spacer(Modifier.width(8.dp))
            Box {
                QTextButton(text = selected.name, onClick = { menuOpen = true }, icon = R.drawable.ic_qn_chevron_down)
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    groupFields.forEach { field ->
                        DropdownMenuItem(
                            text = { Text(field.name) },
                            leadingIcon = { if (field.id == selected.id) QIcon(R.drawable.ic_qn_check, contentDescription = null, tint = colors.primary) else Spacer(Modifier.size(24.dp)) },
                            onClick = {
                                menuOpen = false
                                onSelectKanbanField(field.id)
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            QTextButton(text = "新建记录", onClick = onAddRecord, primary = true, icon = R.drawable.ic_qn_plus)
        }
        if (records.isEmpty()) {
            Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text("还没有记录", style = MaterialTheme.typography.titleMedium, color = colors.text)
                Spacer(Modifier.height(6.dp))
                Text("新建记录后，会按「${selected.name}」分列显示。", style = MaterialTheme.typography.bodyMedium, color = colors.secondaryText)
            }
        } else {
            LazyRow(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(groups, key = { it.first }) { (groupName, groupRecords) ->
                    Column(
                        modifier = Modifier
                            .fillParentMaxHeight()
                            .width(260.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.tableHeader.copy(alpha = 0.55f))
                            .padding(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(groupName, style = MaterialTheme.typography.titleMedium, color = colors.text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${groupRecords.size}", style = MaterialTheme.typography.labelLarge, color = colors.secondaryText)
                        }
                        Column(
                            modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            groupRecords.forEach { record ->
                                KanbanCard(
                                    model = model,
                                    record = record,
                                    selectedField = selected,
                                    onOpen = { onOpenRecord(record) },
                                    onMove = { optionId ->
                                        onUpdateRecord(record.copy(values = record.values + (selected.id to optionId)))
                                    },
                                )
                            }
                            QTextButton(
                                text = "新建记录",
                                onClick = onAddRecord,
                                icon = R.drawable.ic_qn_plus,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KanbanCard(
    model: MultiTableModel,
    record: TableRecord,
    selectedField: TableField,
    onOpen: () -> Unit,
    onMove: (String) -> Unit,
) {
    val colors = useQuietColors()
    var menuOpen by remember { mutableStateOf(false) }
    val primary = primaryField(model)
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.card)
            .border(1.dp, colors.divider, shape)
            .clickable(onClick = onOpen)
            .padding(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(4.dp).height(34.dp).clip(RoundedCornerShape(2.dp)).background(tableRowAccent(record.colorIndex, colors)))
            Spacer(Modifier.width(8.dp))
            Text(
                text = primaryText(model, record),
                style = MaterialTheme.typography.titleMedium,
                color = colors.text,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (selectedField.type == FieldType.SELECT && selectedField.options.isNotEmpty()) {
                Box {
                    QIconButton(
                        icon = R.drawable.ic_qn_ellipsis,
                        contentDescription = "移动到分组",
                        onClick = { menuOpen = true },
                        tint = colors.secondaryText,
                    )
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        selectedField.options.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.name) },
                                leadingIcon = {
                                    Box(Modifier.size(10.dp).clip(CircleShape).background(tableRowAccent(option.colorIndex, colors)))
                                },
                                onClick = {
                                    menuOpen = false
                                    onMove(option.id)
                                },
                            )
                        }
                    }
                }
            }
        }
        val extraFields = model.fields.filter {
            it.id != primary?.id && it.id != selectedField.id
        }.take(3)
        extraFields.forEach { field ->
            val text = TableCodec.displayValue(field, record)
            if (text.isNotBlank() && text != "—") {
                Spacer(Modifier.height(3.dp))
                Row {
                    Text("${field.name}：", style = MaterialTheme.typography.labelMedium, color = colors.tertiaryText)
                    Text(text, style = MaterialTheme.typography.bodySmall, color = colors.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun GalleryView(
    model: MultiTableModel,
    records: List<TableRecord>,
    onOpenRecord: (TableRecord) -> Unit,
    onAddRecord: () -> Unit,
) {
    val colors = useQuietColors()
    if (records.isEmpty()) {
        Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text("画廊里还没有卡片", style = MaterialTheme.typography.titleMedium, color = colors.text)
            Spacer(Modifier.height(6.dp))
            Text("每条记录会成为一张卡片。", style = MaterialTheme.typography.bodyMedium, color = colors.secondaryText)
            Spacer(Modifier.height(12.dp))
            QTextButton("新建记录", onClick = onAddRecord, primary = true, icon = R.drawable.ic_qn_plus)
        }
    } else {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 168.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            gridItems(records, key = { it.id }) { record ->
                GalleryCard(model, record, onClick = { onOpenRecord(record) })
            }
        }
    }
}

@Composable
private fun GalleryCard(model: MultiTableModel, record: TableRecord, onClick: () -> Unit) {
    val colors = useQuietColors()
    val shape = RoundedCornerShape(14.dp)
    val accent = tableRowAccent(record.colorIndex, colors)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 132.dp)
            .clip(shape)
            .background(colors.card)
            .border(1.dp, colors.divider, shape)
            .clickable(onClick = onClick)
            .padding(12.dp),
    ) {
        Box(Modifier.width(30.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(accent))
        Spacer(Modifier.height(8.dp))
        Text(
            primaryText(model, record),
            style = MaterialTheme.typography.titleMedium,
            color = colors.text,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(8.dp))
        val otherFields = model.fields.filterNot { it.id == primaryField(model)?.id }.take(3)
        otherFields.forEach { field ->
            val text = TableCodec.displayValue(field, record)
            if (text.isNotBlank() && text != "—") {
                Row(modifier = Modifier.padding(vertical = 1.dp)) {
                    Text("${field.name} ", style = MaterialTheme.typography.labelMedium, color = colors.tertiaryText)
                    Text(text, style = MaterialTheme.typography.bodySmall, color = colors.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun TimelineView(
    model: MultiTableModel,
    records: List<TableRecord>,
    onOpenRecord: (TableRecord) -> Unit,
    onSelectStart: (String) -> Unit,
    onSelectEnd: (String?) -> Unit,
    onOpenFields: () -> Unit,
) {
    val colors = useQuietColors()
    val dateFields = model.fields.filter { it.type == FieldType.DATE }
    if (dateFields.isEmpty()) {
        Column(modifier = Modifier.fillMaxSize().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            QCard(modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth(), padding = 18.dp) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    QIcon(R.drawable.ic_qn_info_mark, contentDescription = null, tint = colors.warning, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.height(8.dp))
                    Text("时间轴需要日期字段", style = MaterialTheme.typography.titleMedium, color = colors.text)
                    Spacer(Modifier.height(4.dp))
                    Text("添加一个日期字段并填写日期后，记录会以横条显示时间范围。", style = MaterialTheme.typography.bodyMedium, color = colors.secondaryText)
                    Spacer(Modifier.height(12.dp))
                    QTextButton("字段管理", onClick = onOpenFields, primary = true, icon = R.drawable.ic_qne_view_settings)
                }
            }
        }
        return
    }
    val startField = dateFields.firstOrNull { it.id == model.timelineStartFieldId } ?: dateFields.first()
    val endField = dateFields.firstOrNull { it.id == model.timelineEndFieldId && it.id != startField.id }
        ?: dateFields.firstOrNull { it.id != startField.id }
    var startMenu by remember { mutableStateOf(false) }
    var endMenu by remember { mutableStateOf(false) }

    data class TimelineEntry(val record: TableRecord, val start: LocalDate, val end: LocalDate)

    val entries = remember(records, startField.id, endField?.id) {
        records.mapNotNull { record ->
            val start = runCatching { LocalDate.parse(record.values[startField.id].orEmpty()) }.getOrNull() ?: return@mapNotNull null
            val endRaw = endField?.let { runCatching { LocalDate.parse(record.values[it.id].orEmpty()) }.getOrNull() }
            val end = if (endRaw != null && endRaw.isAfter(start)) endRaw else start.plusDays(1)
            TimelineEntry(record, start, end)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("起点", style = MaterialTheme.typography.labelLarge, color = colors.secondaryText)
            Spacer(Modifier.width(6.dp))
            Box {
                QTextButton(text = startField.name, onClick = { startMenu = true }, icon = R.drawable.ic_qn_chevron_down)
                DropdownMenu(expanded = startMenu, onDismissRequest = { startMenu = false }) {
                    dateFields.forEach { field ->
                        DropdownMenuItem(
                            text = { Text(field.name) },
                            leadingIcon = { if (field.id == startField.id) QIcon(R.drawable.ic_qn_check, contentDescription = null, tint = colors.primary) else Spacer(Modifier.size(24.dp)) },
                            onClick = {
                                startMenu = false
                                onSelectStart(field.id)
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            Text("终点", style = MaterialTheme.typography.labelLarge, color = colors.secondaryText)
            Spacer(Modifier.width(6.dp))
            Box {
                QTextButton(text = endField?.name ?: "默认 1 天", onClick = { endMenu = true }, icon = R.drawable.ic_qn_chevron_down)
                DropdownMenu(expanded = endMenu, onDismissRequest = { endMenu = false }) {
                    DropdownMenuItem(
                        text = { Text("默认 1 天") },
                        leadingIcon = { if (endField == null) QIcon(R.drawable.ic_qn_check, contentDescription = null, tint = colors.primary) else Spacer(Modifier.size(24.dp)) },
                        onClick = {
                            endMenu = false
                            onSelectEnd(null)
                        },
                    )
                    dateFields.filter { it.id != startField.id }.forEach { field ->
                        DropdownMenuItem(
                            text = { Text(field.name) },
                            leadingIcon = { if (field.id == endField?.id) QIcon(R.drawable.ic_qn_check, contentDescription = null, tint = colors.primary) else Spacer(Modifier.size(24.dp)) },
                            onClick = {
                                endMenu = false
                                onSelectEnd(field.id)
                            },
                        )
                    }
                }
            }
        }
        if (entries.isEmpty()) {
            Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text("还没有带日期的记录", style = MaterialTheme.typography.titleMedium, color = colors.text)
                Spacer(Modifier.height(6.dp))
                Text("在记录的「${startField.name}」字段中填写日期后，就会出现在时间轴上。", style = MaterialTheme.typography.bodyMedium, color = colors.secondaryText)
            }
        } else {
            val minDate = entries.minOf { it.start }
            val maxDate = entries.maxOf { it.end }
            val totalDays = ChronoUnit.DAYS.between(minDate, maxDate).coerceAtLeast(1L)
            val timelineWidth = (totalDays * 11L).coerceIn(260L, 9000L).toInt().dp
            val tickDates = (0..4).map { minDate.plusDays(totalDays * it / 4) }
            val vScroll = rememberScrollState()
            val hScroll = rememberScrollState()
            Box(modifier = Modifier.fillMaxSize().horizontalScroll(hScroll)) {
                Column(modifier = Modifier.verticalScroll(vScroll).padding(bottom = 24.dp)) {
                    Row(
                        modifier = Modifier.height(48.dp).background(colors.tableHeader),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(modifier = Modifier.width(180.dp).padding(horizontal = 12.dp)) {
                            Text("记录", style = MaterialTheme.typography.labelLarge, color = colors.secondaryText)
                        }
                        Row(
                            modifier = Modifier.width(timelineWidth).padding(horizontal = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            tickDates.forEach { date ->
                                Text(
                                    date.format(DateTimeFormatter.ofPattern("M/d", Locale.getDefault())),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.secondaryText,
                                )
                            }
                        }
                    }
                    entries.forEachIndexed { index, entry ->
                        Row(
                            modifier = Modifier.height(52.dp).background(if (index % 2 == 0) Color.Transparent else colors.tableHeader.copy(alpha = 0.35f)),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.width(180.dp).padding(horizontal = 12.dp)) {
                                Text(
                                    primaryText(model, entry.record),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "${entry.start.format(DateTimeFormatter.ofPattern("M/d"))} → ${entry.end.format(DateTimeFormatter.ofPattern("M/d"))}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.tertiaryText,
                                    maxLines = 1,
                                )
                            }
                            Box(modifier = Modifier.width(timelineWidth).height(52.dp)) {
                                val offsetDays = ChronoUnit.DAYS.between(minDate, entry.start).coerceAtLeast(0L)
                                val durationDays = ChronoUnit.DAYS.between(entry.start, entry.end).coerceAtLeast(1L)
                                val offsetDp = timelineWidth.value * (offsetDays.toFloat() / totalDays.toFloat())
                                val barWidthDp = (timelineWidth.value * (durationDays.toFloat() / totalDays.toFloat())).coerceAtLeast(20f)
                                Box(
                                    modifier = Modifier
                                        .offset(x = offsetDp.dp)
                                        .align(Alignment.CenterStart)
                                        .width(barWidthDp.dp)
                                        .height(30.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(tableRowAccent(entry.record.colorIndex, colors).copy(alpha = 0.88f))
                                        .clickable { onOpenRecord(entry.record) }
                                        .padding(horizontal = 8.dp),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    Text(
                                        primaryText(model, entry.record),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecordEditorDialog(
    model: MultiTableModel,
    record: TableRecord,
    onlyFieldId: String?,
    onSave: (TableRecord) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val colors = useQuietColors()
    val fields = if (onlyFieldId != null) model.fields.filter { it.id == onlyFieldId } else model.fields
    var values by remember(record.id, onlyFieldId) { mutableStateOf(record.values) }
    var colorIndex by remember(record.id, onlyFieldId) { mutableStateOf(record.colorIndex) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(modifier = Modifier.fillMaxSize().imePadding().padding(16.dp), contentAlignment = Alignment.Center) {
            Surface(
                modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().heightIn(max = 660.dp),
                shape = RoundedCornerShape(22.dp),
                color = colors.card,
            ) {
                Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                if (onlyFieldId != null) fields.firstOrNull()?.name ?: "编辑单元格" else "记录详情",
                                style = MaterialTheme.typography.titleLarge,
                                color = colors.text,
                                fontWeight = FontWeight.Bold,
                            )
                            Text("修改后点击保存", style = MaterialTheme.typography.bodySmall, color = colors.secondaryText)
                        }
                        QIconButton(R.drawable.ic_qn_x, "关闭", onDismiss, tint = colors.secondaryText)
                    }
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (fields.isEmpty()) {
                            Text("这个表格还没有字段，请先到「字段管理」添加字段。", color = colors.secondaryText)
                        }
                        fields.forEach { field ->
                            Column {
                                Text(
                                    field.name + " · " + fieldTypeLabel(field.type),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.secondaryText,
                                )
                                Spacer(Modifier.height(4.dp))
                                FieldValueEditor(
                                    field = field,
                                    value = values[field.id].orEmpty(),
                                    onChange = { newValue -> values = values + (field.id to newValue) },
                                )
                            }
                        }
                        if (onlyFieldId == null) {
                            Column {
                                Text("行颜色", style = MaterialTheme.typography.labelLarge, color = colors.secondaryText)
                                Spacer(Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(Modifier.size(48.dp).clickable { colorIndex = -1 }, contentAlignment = Alignment.Center) {
                                        ColorSwatch(color = colors.tableHeader, selected = colorIndex < 0, onClick = { colorIndex = -1 }, size = 30.dp, label = "无颜色")
                                    }
                                    for (index in 0 until TableCodec.ROW_COLOR_COUNT) {
                                        Box(Modifier.size(48.dp).clickable { colorIndex = index }, contentAlignment = Alignment.Center) {
                                            ColorSwatch(
                                                color = colors.folderPalette[index % colors.folderPalette.size],
                                                selected = colorIndex == index,
                                                onClick = { colorIndex = index },
                                                size = 30.dp,
                                                label = "行颜色 ${index + 1}",
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (onDelete != null) {
                            QTextButton(
                                text = "删除",
                                onClick = onDelete,
                                danger = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        QTextButton(text = "取消", onClick = onDismiss, modifier = Modifier.weight(1f))
                        QTextButton(
                            text = "保存",
                            onClick = {
                                onSave(record.copy(values = values, colorIndex = colorIndex))
                                onDismiss()
                            },
                            primary = true,
                            modifier = Modifier.weight(1.2f),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FieldValueEditor(field: TableField, value: String, onChange: (String) -> Unit) {
    val colors = useQuietColors()
    when (field.type) {
        FieldType.TEXT -> OutlinedTextField(
            value = value,
            onValueChange = onChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(10.dp),
            placeholder = { Text("输入文本") },
        )
        FieldType.NUMBER -> OutlinedTextField(
            value = value,
            onValueChange = onChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(10.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            placeholder = { Text("输入数字") },
        )
        FieldType.PERSON -> OutlinedTextField(
            value = value,
            onValueChange = onChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(10.dp),
            placeholder = { Text("人员姓名") },
        )
        FieldType.LINK -> OutlinedTextField(
            value = value,
            onValueChange = onChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(10.dp),
            placeholder = { Text("https://example.com") },
        )
        FieldType.DATE -> {
            var showPicker by remember { mutableStateOf(false) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, colors.divider, RoundedCornerShape(12.dp))
                        .clickable { showPicker = true }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(if (value.isBlank()) "选择日期" else value, color = if (value.isBlank()) colors.tertiaryText else colors.text, style = MaterialTheme.typography.bodyLarge)
                }
                if (value.isNotBlank()) {
                    QIconButton(R.drawable.ic_qn_x, "清除日期", { onChange("") }, tint = colors.secondaryText)
                }
            }
            if (showPicker) {
                val initialMillis = runCatching { LocalDate.parse(value) }.getOrNull()
                    ?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli()
                val state = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
                DatePickerDialog(
                    onDismissRequest = { showPicker = false },
                    confirmButton = {
                        TextButton(onClick = {
                            state.selectedDateMillis?.let { millis ->
                                onChange(Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toString())
                            }
                            showPicker = false
                        }) { Text("确定", color = colors.primary) }
                    },
                    dismissButton = { TextButton(onClick = { showPicker = false }) { Text("取消", color = colors.secondaryText) } },
                ) {
                    DatePicker(state = state)
                }
            }
        }
        FieldType.CHECKBOX -> {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).clickable { onChange(if (value == "true") "false" else "true") },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = value == "true", onCheckedChange = { onChange(it.toString()) }, modifier = Modifier.size(40.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (value == "true") "已完成" else "未完成", style = MaterialTheme.typography.bodyLarge, color = colors.text)
            }
        }
        FieldType.SELECT -> {
            if (field.options.isEmpty()) {
                Text("这个单选字段还没有选项，请在字段管理中编辑。", color = colors.secondaryText, style = MaterialTheme.typography.bodySmall)
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ChoiceChip("未选择", value.isBlank()) { onChange("") }
                    field.options.forEach { option ->
                        ChoiceChip(option.name, value == option.id) { onChange(option.id) }
                    }
                }
            }
        }
        FieldType.MULTI_SELECT -> {
            if (field.options.isEmpty()) {
                Text("这个多选字段还没有选项，请在字段管理中编辑。", color = colors.secondaryText, style = MaterialTheme.typography.bodySmall)
            } else {
                val selected = value.split(",").filter { it.isNotBlank() }.toSet()
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    field.options.forEach { option ->
                        ChoiceChip(option.name, option.id in selected) {
                            val next = if (option.id in selected) selected - option.id else selected + option.id
                            onChange(next.joinToString(","))
                        }
                    }
                }
            }
        }
        FieldType.RATING -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RatingStars(
                    rating = value.toIntOrNull() ?: 0,
                    onRatingChange = { onChange(it.toString()) },
                    size = 26.dp,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    if ((value.toIntOrNull() ?: 0) == 0) "未评分" else "${value} 星",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.secondaryText,
                )
            }
        }
    }
}

@Composable
private fun FieldsManagerDialog(
    fields: List<TableField>,
    onAdd: () -> Unit,
    onEdit: (TableField) -> Unit,
    onDelete: (TableField) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = useQuietColors()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("字段管理", fontWeight = FontWeight.SemiBold) },
        text = {
            if (fields.isEmpty()) {
                Text("还没有字段。添加字段后就可以在表格中填写记录。", color = colors.secondaryText)
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                    items(fields, key = { it.id }) { field ->
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(field.name, style = MaterialTheme.typography.bodyLarge, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(fieldTypeLabel(field.type) + if (field.type == FieldType.SELECT || field.type == FieldType.MULTI_SELECT) " · ${field.options.size} 个选项" else "", style = MaterialTheme.typography.labelMedium, color = colors.secondaryText)
                            }
                            QIconButton(R.drawable.ic_qn_square_pen, "编辑字段", { onEdit(field) }, tint = colors.secondaryText)
                            QIconButton(R.drawable.ic_qn_bin, "删除字段", { onDelete(field) }, tint = colors.danger)
                        }
                        HorizontalDivider(color = colors.divider)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onAdd) { Text("添加字段", color = colors.primary, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("关闭", color = colors.secondaryText) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FieldEditorDialog(
    initial: TableField?,
    onSave: (TableField) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = useQuietColors()
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var type by remember { mutableStateOf(initial?.type ?: FieldType.TEXT) }
    var options by remember { mutableStateOf(initial?.options.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "添加字段" else "编辑字段", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("字段名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                )
                Spacer(Modifier.height(10.dp))
                Text("字段类型", style = MaterialTheme.typography.labelLarge, color = colors.secondaryText)
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FieldType.entries.forEach { fieldType ->
                        ChoiceChip(fieldType.labelZh, type == fieldType) { type = fieldType }
                    }
                }
                if (type == FieldType.SELECT || type == FieldType.MULTI_SELECT) {
                    Spacer(Modifier.height(10.dp))
                    Text("选项", style = MaterialTheme.typography.labelLarge, color = colors.secondaryText)
                    options.forEachIndexed { index, option ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier.size(10.dp).clip(CircleShape).background(colors.folderPalette[option.colorIndex % colors.folderPalette.size]),
                            )
                            Spacer(Modifier.width(8.dp))
                            OutlinedTextField(
                                value = option.name,
                                onValueChange = { newName ->
                                    options = options.toMutableList().also { list ->
                                        list[index] = option.copy(name = newName)
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp),
                            )
                            QIconButton(
                                icon = R.drawable.ic_qn_bin,
                                contentDescription = "删除选项",
                                onClick = { options = options.filterIndexed { i, _ -> i != index } },
                                tint = colors.danger,
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    QTextButton(
                        text = "添加选项",
                        onClick = {
                            options = options + SelectOption(
                                id = "opt_" + UUID.randomUUID().toString().replace("-", "").take(8),
                                name = "选项 ${options.size + 1}",
                                colorIndex = options.size % TableCodec.ROW_COLOR_COUNT,
                            )
                        },
                        icon = R.drawable.ic_qn_plus,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val cleanedOptions = if (type == FieldType.SELECT || type == FieldType.MULTI_SELECT) {
                        options.filter { it.name.isNotBlank() }.map { it.copy(name = it.name.trim()) }
                    } else {
                        emptyList()
                    }
                    onSave(
                        TableField(
                            id = initial?.id ?: ("f_" + UUID.randomUUID().toString().replace("-", "").take(10)),
                            name = name.trim(),
                            type = type,
                            options = cleanedOptions,
                        ),
                    )
                    onDismiss()
                },
                enabled = name.isNotBlank(),
            ) { Text("保存", color = colors.primary, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = colors.secondaryText) } },
    )
}

@Composable
private fun RowColorDot(index: Int, colors: QuietColors) {
    Box(
        modifier = Modifier
            .size(8.dp)
            .clip(CircleShape)
            .background(if (index < 0) colors.tertiaryText else colors.folderPalette[index % colors.folderPalette.size]),
    )
}

private val filterOperators = listOf(
    "CONTAINS" to "包含",
    "EQUALS" to "等于",
    "NOT_EQUALS" to "不等于",
    "IS_EMPTY" to "为空",
    "IS_NOT_EMPTY" to "不为空",
    "GT" to "大于",
    "LT" to "小于",
    "IS_CHECKED" to "已勾选",
    "IS_UNCHECKED" to "未勾选",
)

private fun operatorLabel(operator: String): String = filterOperators.firstOrNull { it.first == operator }?.second ?: operator

private fun filterNeedsValue(operator: String): Boolean = operator !in setOf("IS_EMPTY", "IS_NOT_EMPTY", "IS_CHECKED", "IS_UNCHECKED")

@Composable
private fun FilterDialog(
    model: MultiTableModel,
    onFiltersChange: (List<TableFilter>) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = useQuietColors()
    var filters by remember { mutableStateOf(model.filters) }
    var fieldId by remember { mutableStateOf(model.fields.firstOrNull()?.id.orEmpty()) }
    var operator by remember { mutableStateOf("CONTAINS") }
    var value by remember { mutableStateOf("") }
    fun apply(next: List<TableFilter>) {
        filters = next
        onFiltersChange(next)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("筛选", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                if (model.fields.isEmpty()) {
                    Text("请先添加字段。", color = colors.secondaryText)
                } else {
                    Text("现有筛选", style = MaterialTheme.typography.labelLarge, color = colors.secondaryText)
                    if (filters.isEmpty()) {
                        Text("暂无筛选条件", style = MaterialTheme.typography.bodySmall, color = colors.tertiaryText, modifier = Modifier.padding(vertical = 4.dp))
                    } else {
                        filters.forEach { filter ->
                            val field = model.fields.firstOrNull { it.id == filter.fieldId }
                            Row(
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "${field?.name ?: "字段"} ${operatorLabel(filter.operator)} ${filter.value}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.text,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                QIconButton(R.drawable.ic_qn_bin, "移除筛选", {
                                    apply(filters.filterNot { it == filter })
                                }, tint = colors.danger)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider(color = colors.divider)
                    Spacer(Modifier.height(8.dp))
                    Text("添加筛选", style = MaterialTheme.typography.labelLarge, color = colors.secondaryText)
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        model.fields.forEach { field ->
                            ChoiceChip(field.name, fieldId == field.id) { fieldId = field.id }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        filterOperators.forEach { (op, label) ->
                            ChoiceChip(label, operator == op) { operator = op }
                        }
                    }
                    if (filterNeedsValue(operator)) {
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = value,
                            onValueChange = { value = it },
                            label = { Text("筛选值") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    QTextButton(
                        text = "添加筛选",
                        onClick = {
                            if (fieldId.isNotBlank()) {
                                apply(filters + TableFilter(fieldId, operator, value.trim()))
                                value = ""
                            }
                        },
                        enabled = fieldId.isNotBlank(),
                        primary = true,
                        icon = R.drawable.ic_qn_plus,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("完成", color = colors.primary, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = {
            if (filters.isNotEmpty()) {
                TextButton(onClick = { apply(emptyList()) }) { Text("清空", color = colors.danger) }
            }
        },
    )
}

@Composable
private fun SortDialog(
    model: MultiTableModel,
    onSortsChange: (List<TableSort>) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = useQuietColors()
    var sorts by remember { mutableStateOf(model.sorts) }
    var fieldId by remember { mutableStateOf(model.fields.firstOrNull()?.id.orEmpty()) }
    var descending by remember { mutableStateOf(false) }
    fun apply(next: List<TableSort>) {
        sorts = next
        onSortsChange(next)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("排序", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                if (model.fields.isEmpty()) {
                    Text("请先添加字段。", color = colors.secondaryText)
                } else {
                    Text("现有排序", style = MaterialTheme.typography.labelLarge, color = colors.secondaryText)
                    if (sorts.isEmpty()) {
                        Text("暂无排序规则", style = MaterialTheme.typography.bodySmall, color = colors.tertiaryText, modifier = Modifier.padding(vertical = 4.dp))
                    } else {
                        sorts.forEach { sort ->
                            val field = model.fields.firstOrNull { it.id == sort.fieldId }
                            Row(
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "${field?.name ?: "字段"} · ${if (sort.descending) "降序" else "升序"}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.text,
                                    modifier = Modifier.weight(1f),
                                )
                                QIconButton(R.drawable.ic_qn_bin, "移除排序", {
                                    apply(sorts.filterNot { it == sort })
                                }, tint = colors.danger)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider(color = colors.divider)
                    Spacer(Modifier.height(8.dp))
                    Text("添加排序", style = MaterialTheme.typography.labelLarge, color = colors.secondaryText)
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        model.fields.forEach { field ->
                            ChoiceChip(field.name, fieldId == field.id) { fieldId = field.id }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChoiceChip("升序", !descending) { descending = false }
                        ChoiceChip("降序", descending) { descending = true }
                    }
                    Spacer(Modifier.height(8.dp))
                    QTextButton(
                        text = "添加排序",
                        onClick = {
                            if (fieldId.isNotBlank()) {
                                apply(sorts + TableSort(fieldId, descending))
                            }
                        },
                        enabled = fieldId.isNotBlank(),
                        primary = true,
                        icon = R.drawable.ic_qn_plus,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("完成", color = colors.primary, fontWeight = FontWeight.SemiBold) } },
        dismissButton = {
            if (sorts.isNotEmpty()) {
                TextButton(onClick = { apply(emptyList()) }) { Text("清空", color = colors.danger) }
            }
        },
    )
}

@Composable
private fun GroupDialog(
    model: MultiTableModel,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = useQuietColors()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("分组", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                Text("表格视图按分组字段聚合统计；看板与画廊使用各自的设置。", style = MaterialTheme.typography.bodySmall, color = colors.secondaryText)
                Spacer(Modifier.height(8.dp))
                ChoiceChip("不分组", model.groupByFieldId == null) { onSelect(null) }
                Spacer(Modifier.height(6.dp))
                model.fields.forEach { field ->
                    Spacer(Modifier.height(4.dp))
                    ChoiceChip(field.name + " · " + fieldTypeLabel(field.type), model.groupByFieldId == field.id) { onSelect(field.id) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("取消", color = colors.secondaryText) } },
    )
}
