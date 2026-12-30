package com.quietnext.android.ui

import com.quietnext.android.R

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.quietnext.android.AppContainer
import com.quietnext.android.core.EmptyState
import com.quietnext.android.core.QCard
import com.quietnext.android.core.QIconButton
import com.quietnext.android.core.QTextButton
import com.quietnext.android.core.RatingStars
import com.quietnext.android.core.useQuietColors
import com.quietnext.android.data.CalendarEventEntity
import com.quietnext.android.data.DocKind
import com.quietnext.android.data.DocumentEntity
import com.quietnext.android.data.ExportFormat
import com.quietnext.android.data.MarkdownParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

private enum class AssetPickKind { IMAGE, FILE }

@Composable
fun DocumentScreen(
    container: AppContainer,
    docId: String,
    splitId: String?,
    onBack: () -> Unit,
    onOpenDocument: (String) -> Unit,
    onStartSplit: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val colors = useQuietColors()
    var doc by remember(docId) { mutableStateOf<DocumentEntity?>(null) }
    var checked by remember(docId) { mutableStateOf(false) }
    var splitDoc by remember(splitId) { mutableStateOf<DocumentEntity?>(null) }

    LaunchedEffect(docId) {
        container.repository.observeDocument(docId).collect { value ->
            doc = value
            checked = true
        }
    }
    LaunchedEffect(splitId) {
        if (splitId == null) {
            splitDoc = null
        } else {
            container.repository.observeDocument(splitId).collect { splitDoc = it }
        }
    }

    val current = doc
    when {
        !checked -> {
            Box(Modifier.fillMaxSize().background(colors.page), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        current == null -> {
            Column(Modifier.fillMaxSize().background(colors.page)) {
                AppTopBar(title = "文档", onBack = onBack)
                EmptyState(
                    icon = R.drawable.ic_qn_file_text,
                    title = "找不到这篇文档",
                    description = "它可能已被删除，或来自已经不存在的资料库。",
                    actionLabel = "返回",
                    onAction = onBack,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        current.encrypted -> EncryptedDocumentPane(container, current, onBack)
        current.kind == DocKind.EPUB -> EpubReaderScreen(
            container = container,
            docId = current.id,
            onBack = onBack,
            onOpenDocument = onOpenDocument,
        )
        current.kind == DocKind.TABLE -> TableEditorScreen(container, current.id, onBack)
        current.kind == DocKind.BOARD -> BoardEditorScreen(container, current.id, onBack)
        else -> {
            val vm: EditorViewModel = viewModel(
                key = "editor:${current.id}",
                factory = remember(current.id) { EditorViewModelFactory(container.repository, current.id) },
            )
            val second = splitDoc?.takeIf { candidate ->
                splitId != null && candidate.id != current.id && candidate.deletedAt == null &&
                    !candidate.encrypted && (candidate.kind == DocKind.DOC || candidate.kind == DocKind.MARKDOWN)
            }
            if (second != null) {
                SplitEditorScreen(
                    container = container,
                    firstDoc = current,
                    firstVm = vm,
                    secondDoc = second,
                    onBack = onBack,
                    onOpenDocument = onOpenDocument,
                )
            } else {
                MarkdownEditorScreen(
                    container = container,
                    doc = current,
                    vm = vm,
                    onBack = onBack,
                    onOpenDocument = onOpenDocument,
                    onStartSplit = onStartSplit,
                    onOpenSettings = onOpenSettings,
                )
            }
        }
    }
}

@Composable
private fun EncryptedDocumentPane(
    container: AppContainer,
    doc: DocumentEntity,
    onBack: () -> Unit,
) {
    val colors = useQuietColors()
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().background(colors.page).imePadding()) {
        AppTopBar(title = doc.title.ifBlank { "加密文档" }, subtitle = "已加密 · AES-256-GCM", onBack = onBack)
        Box(modifier = Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
            QCard(modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth(), padding = 22.dp) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        modifier = Modifier.size(64.dp).clip(CircleShape).background(colors.primarySoft),
                        contentAlignment = Alignment.Center,
                    ) {
                        QIcon(R.drawable.ic_qn_ft_lock, contentDescription = null, tint = colors.primary, modifier = Modifier.size(30.dp))
                    }
                    Text("此文档已加密", style = MaterialTheme.typography.titleLarge, color = colors.text, fontWeight = FontWeight.Bold)
                    Text(
                        "输入密码以解密并打开。解密后正文与历史版本会恢复为普通文档内容。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.secondaryText,
                        textAlign = TextAlign.Center,
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = {
                            password = it
                            error = null
                        },
                        label = { Text("密码") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        enabled = !busy,
                    )
                    if (!error.isNullOrBlank()) {
                        Text(error!!, color = colors.danger, style = MaterialTheme.typography.bodySmall)
                    }
                    QTextButton(
                        text = if (busy) "正在解密…" else "解密并打开",
                        onClick = {
                            if (password.isEmpty() || busy) return@QTextButton
                            busy = true
                            error = null
                            scope.launch {
                                runCatching { container.repository.decryptDocument(doc.id, password) }
                                    .onSuccess { password = "" }
                                    .onFailure { error = "密码不正确或加密内容已损坏，请重试。" }
                                busy = false
                            }
                        },
                        enabled = password.isNotEmpty() && !busy,
                        primary = true,
                        icon = R.drawable.ic_qn_ft_lock,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        "也可以回到主页，在文档菜单中解锁或永久解密文档。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.tertiaryText,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MarkdownEditorScreen(
    container: AppContainer,
    doc: DocumentEntity,
    vm: EditorViewModel,
    onBack: () -> Unit,
    onOpenDocument: (String) -> Unit,
    onStartSplit: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val colors = useQuietColors()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val keyboard = LocalSoftwareKeyboardController.current
    val snackbarHostState = remember { SnackbarHostState() }
    val focusRequester = remember { FocusRequester() }
    val folders by container.repository.folders.collectAsStateWithLifecycle(initialValue = emptyList())
    val documents by container.repository.activeDocuments.collectAsStateWithLifecycle(initialValue = emptyList())
    val templates by container.repository.templates.collectAsStateWithLifecycle(initialValue = emptyList())
    val events by container.repository.events.collectAsStateWithLifecycle(initialValue = emptyList())
    val settings by container.settingsStore.settings.collectAsStateWithLifecycle()

    var fieldValue by remember(doc.id) { mutableStateOf(TextFieldValue(vm.content)) }
    var pendingFocus by remember { mutableStateOf(false) }
    var reading by rememberSaveable(doc.id) { mutableStateOf(true) }
    var leaving by remember { mutableStateOf(false) }

    var showMoreSheet by remember { mutableStateOf(false) }
    var showInsertSheet by remember { mutableStateOf(false) }
    var showColorPalette by remember { mutableStateOf(false) }
    var showAi by remember { mutableStateOf(false) }
    var aiSelectedText by remember { mutableStateOf("") }
    var showComments by remember { mutableStateOf(false) }
    var commentsQuote by remember { mutableStateOf("") }
    var showHistory by remember { mutableStateOf(false) }
    var showFind by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }
    var showOutline by remember { mutableStateOf(false) }
    var showBookmark by remember { mutableStateOf(false) }
    var showTemplatePicker by remember { mutableStateOf(false) }
    var showSplitPicker by remember { mutableStateOf(false) }
    var showMoveDialog by remember { mutableStateOf(false) }
    var showIconCover by remember { mutableStateOf(false) }
    var showRating by remember { mutableStateOf(false) }
    var showDocReminder by remember { mutableStateOf(false) }
    var showEncryptPrompt by remember { mutableStateOf(false) }
    var encryptError by remember { mutableStateOf<String?>(null) }
    var encryptBusy by remember { mutableStateOf(false) }
    var showExportPicker by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var pickKind by remember { mutableStateOf<AssetPickKind?>(null) }
    var previewAsset by remember { mutableStateOf<String?>(null) }
    var pendingExport by remember { mutableStateOf<Pair<DocumentEntity, ExportFormat>?>(null) }
    var pendingReminderEvent by remember { mutableStateOf<CalendarEventEntity?>(null) }

    LaunchedEffect(doc.id) { runCatching { container.repository.markOpened(doc.id) } }
    LaunchedEffect(vm.loaded, vm.content) {
        if (vm.loaded && vm.content != fieldValue.text) {
            val cursor = maxOf(fieldValue.selection.start, fieldValue.selection.end).coerceIn(0, vm.content.length)
            fieldValue = TextFieldValue(vm.content, TextRange(cursor))
        }
    }
    LaunchedEffect(vm.saveState, vm.saveError) {
        if (vm.saveState == SaveState.ERROR && !vm.saveError.isNullOrBlank()) {
            snackbarHostState.showSnackbar("保存失败：${vm.saveError}")
        }
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                scope.launch { runCatching { vm.saveNow() } }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun applyEditorField(newValue: TextFieldValue) {
        fieldValue = newValue
        vm.replaceContent(newValue.text)
        pendingFocus = true
    }

    fun insertAtCursor(snippet: String, selectPlaceholder: String? = null) {
        applyEditorField(MarkdownEditorOps.insert(fieldValue, snippet, selectPlaceholder))
    }

    fun handleCommand(command: MdCommand) {
        applyEditorField(MarkdownEditorOps.applyCommand(fieldValue, command))
    }

    fun currentSelectedText(): String {
        val start = minOf(fieldValue.selection.start, fieldValue.selection.end)
        val end = maxOf(fieldValue.selection.start, fieldValue.selection.end)
        return if (end > start) fieldValue.text.substring(start, end) else ""
    }

    val assetLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val kind = pickKind
        pickKind = null
        if (uri != null && kind != null) {
            scope.launch {
                val display = container.paths.queryDisplayName(uri) ?: "附件"
                val info = withContext(Dispatchers.IO) { container.paths.copyUriToAssets(uri) }
                if (info == null) {
                    snackbarHostState.showSnackbar("无法读取所选文件")
                } else {
                    val snippet = if (kind == AssetPickKind.IMAGE) {
                        "![${display}](asset://${info.relativeName})"
                    } else {
                        "[${display}](asset://${info.relativeName})"
                    }
                    applyEditorField(MarkdownEditorOps.insert(fieldValue, snippet))
                    if (kind == AssetPickKind.IMAGE) reading = false
                }
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(CreateDocumentContract()) { uri ->
        val pending = pendingExport
        pendingExport = null
        if (uri != null && pending != null) {
            val (savedDoc, format) = pending
            scope.launch {
                runCatching {
                    val bytes = container.exportManager.exportBytes(savedDoc, format)
                    container.exportManager.writeToUri(uri, bytes)
                }.onSuccess {
                    snackbarHostState.showSnackbar("已导出：${container.exportManager.suggestedFileName(savedDoc, format)}")
                }.onFailure {
                    snackbarHostState.showSnackbar("导出失败：${it.message ?: "未知错误"}")
                }
            }
        }
    }

    fun saveDocEvent(event: CalendarEventEntity) {
        scope.launch {
            runCatching {
                container.repository.saveEvent(event.copy(documentId = doc.id))
                container.repository.updateDocumentMetadata(doc.id) { it.copy(reminderAt = event.reminderAt) }
            }.onSuccess {
                snackbarHostState.showSnackbar(if (event.reminderAt != null) "已保存提醒" else "已保存关联活动")
            }.onFailure {
                snackbarHostState.showSnackbar("保存提醒失败：${it.message ?: "未知错误"}")
            }
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val event = pendingReminderEvent
        pendingReminderEvent = null
        if (event != null) saveDocEvent(event)
        if (!granted) {
            scope.launch { snackbarHostState.showSnackbar("未授予通知权限：提醒会保存在日历中，但不会弹出系统通知。") }
        }
    }

    fun saveEventWithPermission(event: CalendarEventEntity) {
        val wantsNotification = event.reminderAt != null && !event.completed
        if (wantsNotification && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingReminderEvent = event
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            saveDocEvent(event)
        }
    }

    fun triggerAssetPick(kind: AssetPickKind) {
        pickKind = kind
        assetLauncher.launch(if (kind == AssetPickKind.IMAGE) arrayOf("image/*") else arrayOf("*/*"))
    }

    fun saveAndBack() {
        if (leaving) return
        leaving = true
        scope.launch {
            val saved = runCatching { vm.saveNow() }.getOrNull()
            leaving = false
            if (saved != null) {
                onBack()
            } else {
                snackbarHostState.showSnackbar("保存失败：${vm.saveError ?: "请重试后再离开"}")
            }
        }
    }

    fun startExport(format: ExportFormat) {
        showExportPicker = false
        scope.launch {
            val saved = runCatching { vm.saveNow() }.getOrNull() ?: doc
            pendingExport = saved to format
            exportLauncher.launch(format.mime to container.exportManager.suggestedFileName(saved, format))
        }
    }

    fun printDoc() {
        scope.launch {
            val saved = runCatching { vm.saveNow() }.getOrNull() ?: doc
            runCatching { container.exportManager.printDocument(saved) }
                .onSuccess { if (!it) snackbarHostState.showSnackbar("当前文档类型不支持直接打印") }
                .onFailure { snackbarHostState.showSnackbar("打印失败：${it.message ?: "未知错误"}") }
        }
    }

    fun toggleTodoLine(lineIndex: Int, wasChecked: Boolean) {
        val lines = vm.content.split("\n").toMutableList()
        if (lineIndex !in lines.indices) return
        val regex = Regex("^(\\s*[-*+]\\s+)\\[([ xX])](.*)$")
        val match = regex.matchEntire(lines[lineIndex]) ?: return
        val mark = if (wasChecked) " " else "x"
        lines[lineIndex] = match.groupValues[1] + "[" + mark + "]" + match.groupValues[3]
        vm.replaceContent(lines.joinToString("\n"))
    }

    fun resolveWikiLink(title: String) {
        val clean = title.trim()
        val target = documents.firstOrNull { it.title.trim().equals(clean, ignoreCase = true) }
        if (target != null) {
            scope.launch {
                runCatching { vm.saveNow() }
                onOpenDocument(target.id)
            }
        } else {
            scope.launch { snackbarHostState.showSnackbar("未找到名为「$clean」的文档") }
        }
    }

    val children = documents.filter { it.parentId == doc.id }
    val linkedEvent = events.firstOrNull { it.documentId == doc.id }

    BackHandler { saveAndBack() }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(colors.page)) {
        val sideBySide = maxWidth >= 780.dp
        val narrowHeader = maxWidth < 430.dp
        val showToolbar = sideBySide || !reading
        val folderLabel = folderPath(folders, doc.folderId).joinToString(" / ") { it.name }.ifBlank { "我的文档" }

        LaunchedEffect(pendingFocus, reading, sideBySide) {
            if (pendingFocus && (sideBySide || !reading)) {
                pendingFocus = false
                runCatching { focusRequester.requestFocus() }
            }
        }

        Column(modifier = Modifier.fillMaxSize().imePadding().navigationBarsPadding()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .heightIn(min = 60.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                QIconButton(
                    icon = R.drawable.ic_qn_arrow_left,
                    contentDescription = "保存并返回",
                    onClick = { saveAndBack() },
                    enabled = !leaving,
                )
                Column(
                    modifier = Modifier.weight(1f).padding(start = 2.dp, end = 2.dp),
                ) {
                    if (!narrowHeader) {
                        Text(
                            folderLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.secondaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val (statusText, statusColor) = when (vm.saveState) {
                        SaveState.SAVING -> "保存中…" to colors.secondaryText
                        SaveState.ERROR -> "保存失败 · 点击重试" to colors.danger
                        SaveState.SAVED -> (
                            "已保存" + if (vm.lastSavedAt > 0) " · " + formatDate(vm.lastSavedAt, true).takeLast(5) else ""
                            ) to colors.secondaryText
                    }
                    Text(
                        text = if (vm.loaded) statusText else "正在载入…",
                        style = MaterialTheme.typography.labelMedium,
                        color = statusColor,
                        maxLines = 1,
                        modifier = Modifier.clickable(enabled = vm.saveState == SaveState.ERROR) {
                            scope.launch { runCatching { vm.saveNow() } }
                        },
                    )
                }
                QIconButton(
                    icon = if (doc.favorite) R.drawable.ic_qn_star else R.drawable.ic_qn_star,
                    contentDescription = if (doc.favorite) "取消收藏" else "收藏",
                    onClick = {
                        scope.launch {
                            runCatching { container.repository.setFavorite(doc.id, !doc.favorite) }
                                .onFailure { snackbarHostState.showSnackbar("操作失败：${it.message ?: "未知错误"}") }
                        }
                    },
                    tint = if (doc.favorite) Color(0xFFFFB400) else colors.text,
                )
                QIconButton(
                    icon = R.drawable.ic_qn_text_search,
                    contentDescription = "查找替换",
                    onClick = { showFind = true },
                )
                QIconButton(
                    icon = R.drawable.ic_qn_ai,
                    contentDescription = "AI 助手",
                    onClick = {
                        aiSelectedText = currentSelectedText()
                        showAi = true
                    },
                )
                QIconButton(
                    icon = R.drawable.ic_qn_ellipsis,
                    contentDescription = "更多",
                    onClick = { showMoreSheet = true },
                )
            }

            if (!sideBySide) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ChoiceChip("编辑", !reading) {
                        reading = false
                        pendingFocus = true
                    }
                    Spacer(Modifier.width(8.dp))
                    ChoiceChip("阅读", reading) {
                        reading = true
                        keyboard?.hide()
                    }
                }
            }

            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                if (sideBySide) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        EditorPane(
                            container = container,
                            vm = vm,
                            doc = doc,
                            fieldValue = fieldValue,
                            onFieldValueChange = { newValue ->
                                fieldValue = newValue
                                vm.onContentChange(newValue.text)
                            },
                            focusRequester = focusRequester,
                            children = children,
                            onIconClick = { showIconCover = true },
                            onCreateChild = {
                                scope.launch {
                                    runCatching {
                                        vm.saveNow()
                                        container.repository.createDocument(
                                            kind = DocKind.DOC,
                                            folderId = doc.folderId,
                                            parentId = doc.id,
                                            title = "未命名子文档",
                                        )
                                    }.onSuccess { child ->
                                        onOpenDocument(child.id)
                                    }.onFailure {
                                        snackbarHostState.showSnackbar("创建子文档失败：${it.message ?: "未知错误"}")
                                    }
                                }
                            },
                            onOpenChild = { childId ->
                                scope.launch {
                                    runCatching { vm.saveNow() }
                                    onOpenDocument(childId)
                                }
                            },
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                        Box(Modifier.width(1.dp).fillMaxHeight().background(colors.divider))
                        PreviewPane(
                            doc = doc,
                            markdown = vm.content,
                            onToggleTodo = { line, checked -> toggleTodoLine(line, checked) },
                            onWikiLink = { resolveWikiLink(it) },
                            onOpenUrl = { url -> if (!openUrl(context, url)) scope.launch { snackbarHostState.showSnackbar("没有可打开此链接的应用") } },
                            onAssetClick = { source ->
                                if (source.startsWith("asset://")) previewAsset = source else if (!openUrl(context, source)) scope.launch { snackbarHostState.showSnackbar("无法打开链接") }
                            },
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                } else if (reading) {
                    PreviewPane(
                        doc = doc,
                        markdown = vm.content,
                        onToggleTodo = { line, checked -> toggleTodoLine(line, checked) },
                        onWikiLink = { resolveWikiLink(it) },
                        onOpenUrl = { url -> if (!openUrl(context, url)) scope.launch { snackbarHostState.showSnackbar("没有可打开此链接的应用") } },
                        onAssetClick = { source ->
                            if (source.startsWith("asset://")) previewAsset = source else if (!openUrl(context, source)) scope.launch { snackbarHostState.showSnackbar("无法打开链接") }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    EditorPane(
                        container = container,
                        vm = vm,
                        doc = doc,
                        fieldValue = fieldValue,
                        onFieldValueChange = { newValue ->
                            fieldValue = newValue
                            vm.onContentChange(newValue.text)
                        },
                        focusRequester = focusRequester,
                        children = children,
                        onIconClick = { showIconCover = true },
                        onCreateChild = {
                            scope.launch {
                                runCatching {
                                    vm.saveNow()
                                    container.repository.createDocument(
                                        kind = DocKind.DOC,
                                        folderId = doc.folderId,
                                        parentId = doc.id,
                                        title = "未命名子文档",
                                    )
                                }.onSuccess { child ->
                                    onOpenDocument(child.id)
                                }.onFailure {
                                    snackbarHostState.showSnackbar("创建子文档失败：${it.message ?: "未知错误"}")
                                }
                            }
                        },
                        onOpenChild = { childId ->
                            scope.launch {
                                runCatching { vm.saveNow() }
                                onOpenDocument(childId)
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            if (showToolbar) {
                EditorToolbar(
                    canUndo = vm.canUndo,
                    canRedo = vm.canRedo,
                    onUndo = {
                        vm.undo()
                        reading = false
                    },
                    onRedo = {
                        vm.redo()
                        reading = false
                    },
                    onCommand = { handleCommand(it) },
                    onColor = { showColorPalette = true },
                    onInsert = { showInsertSheet = true },
                )
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = if (showToolbar) 72.dp else 16.dp)
                .padding(horizontal = 12.dp),
        )

        if (showMoreSheet) {
            ModalBottomSheet(
                onDismissRequest = { showMoreSheet = false },
                containerColor = colors.card,
            ) {
                LazyColumn(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
                    item {
                        Text(
                            "更多操作",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.text,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        )
                        HorizontalDivider(color = colors.divider)
                    }
                    item {
                        ActionSheetRow(R.drawable.ic_qn_info, "文档信息") {
                            showMoreSheet = false
                            showInfo = true
                        }
                    }
                    item {
                        ActionSheetRow(R.drawable.ic_qne_move, "移动到…") {
                            showMoreSheet = false
                            showMoveDialog = true
                        }
                    }
                    item {
                        ActionSheetRow(R.drawable.ic_qn_star, if (doc.favorite) "取消收藏" else "收藏") {
                            showMoreSheet = false
                            scope.launch {
                                runCatching { container.repository.setFavorite(doc.id, !doc.favorite) }
                                    .onFailure { snackbarHostState.showSnackbar("操作失败：${it.message ?: "未知错误"}") }
                            }
                        }
                    }
                    item {
                        ActionSheetRow(R.drawable.ic_qne_emoji_frequent, "评分") {
                            showMoreSheet = false
                            showRating = true
                        }
                    }
                    item {
                        ActionSheetRow(R.drawable.ic_qne_emoji_frequent, "图标与封面") {
                            showMoreSheet = false
                            showIconCover = true
                        }
                    }
                    item {
                        ActionSheetRow(R.drawable.ic_qn_copy, "复制文档") {
                            showMoreSheet = false
                            scope.launch {
                                runCatching {
                                    vm.saveNow()
                                    container.repository.duplicateDocument(doc.id)
                                }.onSuccess { copy ->
                                    snackbarHostState.showSnackbar("已创建副本「${copy?.title.orEmpty()}」")
                                }.onFailure {
                                    snackbarHostState.showSnackbar("复制失败：${it.message ?: "未知错误"}")
                                }
                            }
                        }
                    }
                    item {
                        ActionSheetRow(R.drawable.ic_qne_columns_2, "分屏编辑") {
                            showMoreSheet = false
                            showSplitPicker = true
                        }
                    }
                    item {
                        ActionSheetRow(R.drawable.ic_qne_history, "版本历史") {
                            showMoreSheet = false
                            showHistory = true
                        }
                    }
                    item {
                        ActionSheetRow(R.drawable.ic_qn_comment, "批注") {
                            showMoreSheet = false
                            commentsQuote = currentSelectedText()
                            showComments = true
                        }
                    }
                    item {
                        ActionSheetRow(R.drawable.ic_qn_text_search, "查找与替换") {
                            showMoreSheet = false
                            showFind = true
                        }
                    }
                    item {
                        ActionSheetRow(R.drawable.ic_qne_catalogue_list, "目录") {
                            showMoreSheet = false
                            showOutline = true
                        }
                    }
                    item {
                        ActionSheetRow(R.drawable.ic_qn_file_text, "插入模板") {
                            showMoreSheet = false
                            showTemplatePicker = true
                        }
                    }
                    item {
                        ActionSheetRow(R.drawable.ic_qne_reminder, "添加提醒") {
                            showMoreSheet = false
                            showDocReminder = true
                        }
                    }
                    item {
                        ActionSheetRow(R.drawable.ic_qn_export, "导出") {
                            showMoreSheet = false
                            showExportPicker = true
                        }
                    }
                    item {
                        ActionSheetRow(R.drawable.ic_qne_printer, "打印") {
                            showMoreSheet = false
                            printDoc()
                        }
                    }
                    item {
                        ActionSheetRow(R.drawable.ic_qn_ft_lock, "加密文档") {
                            showMoreSheet = false
                            encryptError = null
                            showEncryptPrompt = true
                        }
                    }
                    item {
                        ActionSheetRow(R.drawable.ic_qn_bin, "移入回收站", danger = true) {
                            showMoreSheet = false
                            confirmDelete = true
                        }
                    }
                    item { Spacer(Modifier.height(12.dp)) }
                }
            }
        }

        if (showInsertSheet) {
            ModalBottomSheet(
                onDismissRequest = { showInsertSheet = false },
                containerColor = colors.card,
            ) {
                LazyColumn(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
                    item {
                        Text(
                            "插入内容",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.text,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        )
                        HorizontalDivider(color = colors.divider)
                    }
                    val insertCommands = listOf(
                        Triple(R.drawable.ic_qn_file_text, "一级标题", MdCommand.H1),
                        Triple(R.drawable.ic_qn_file_text, "二级标题", MdCommand.H2),
                        Triple(R.drawable.ic_qn_file_text, "三级标题", MdCommand.H3),
                        Triple(R.drawable.ic_qne_list, "项目符号列表", MdCommand.BULLET),
                        Triple(R.drawable.ic_qne_list_ordered, "编号列表", MdCommand.NUMBERED),
                        Triple(R.drawable.ic_qn_todo_check, "待办事项", MdCommand.TODO),
                        Triple(R.drawable.ic_qne_quote, "引用", MdCommand.QUOTE),
                        Triple(R.drawable.ic_qn_info, "提示块", MdCommand.CALLOUT),
                        Triple(R.drawable.ic_qne_code, "代码块", MdCommand.CODE_BLOCK),
                        Triple(R.drawable.ic_qne_table, "表格", MdCommand.TABLE),
                        Triple(R.drawable.ic_qn_minus, "分割线", MdCommand.DIVIDER),
                        Triple(R.drawable.ic_qn_sigma, "公式块", MdCommand.MATH_BLOCK),
                    )
                    items(insertCommands, key = { it.third.name }) { (icon, label, command) ->
                        ActionSheetRow(icon, label) {
                            showInsertSheet = false
                            handleCommand(command)
                        }
                    }
                    item {
                        ActionSheetRow(R.drawable.ic_qne_image, "图片") {
                            showInsertSheet = false
                            triggerAssetPick(AssetPickKind.IMAGE)
                        }
                    }
                    item {
                        ActionSheetRow(R.drawable.ic_qne_paperclip, "文件附件") {
                            showInsertSheet = false
                            triggerAssetPick(AssetPickKind.FILE)
                        }
                    }
                    item {
                        ActionSheetRow(R.drawable.ic_qne_link, "网页书签") {
                            showInsertSheet = false
                            showBookmark = true
                        }
                    }
                    item {
                        ActionSheetRow(R.drawable.ic_qn_file_text, "模板") {
                            showInsertSheet = false
                            showTemplatePicker = true
                        }
                    }
                    item { Spacer(Modifier.height(12.dp)) }
                }
            }
        }

        if (showColorPalette) {
            AlertDialog(
                onDismissRequest = { showColorPalette = false },
                title = { Text("文字颜色", fontWeight = FontWeight.SemiBold) },
                text = {
                    Column {
                        Text(
                            "选中文字后选择颜色；若没有选中，会插入带颜色的占位文字。",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.secondaryText,
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            colors.textPalette.forEachIndexed { index, color ->
                                androidx.compose.foundation.layout.Box(
                                    modifier = Modifier.size(48.dp).clickable {
                                        showColorPalette = false
                                        val hex = String.format("#%06X", 0xFFFFFF and color.toArgb())
                                        applyEditorField(MarkdownEditorOps.applyColor(fieldValue, hex))
                                    },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(CircleShape)
                                            .background(color)
                                            .border(1.dp, colors.divider, CircleShape),
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showColorPalette = false }) { Text("取消", color = colors.secondaryText) } },
            )
        }

        if (showFind) {
            FindReplaceDialog(
                text = fieldValue.text,
                onLocate = { range ->
                    reading = false
                    fieldValue = TextFieldValue(vm.content, range)
                    pendingFocus = true
                },
                onReplaceCurrent = { range, replacement ->
                    val current = fieldValue.text
                    val newText = current.replaceRange(range.start, range.end, replacement)
                    applyEditorField(TextFieldValue(newText, TextRange((range.start + replacement.length).coerceAtMost(newText.length))))
                },
                onReplaceAll = { find, replacement ->
                    val current = fieldValue.text
                    val count = Regex(Regex.escape(find), RegexOption.IGNORE_CASE).findAll(current).count()
                    if (count > 0) {
                        val newText = Regex(Regex.escape(find), RegexOption.IGNORE_CASE).replace(current, replacement)
                        applyEditorField(TextFieldValue(newText, TextRange(0)))
                    }
                    count
                },
                onDismiss = {
                    showFind = false
                    pendingFocus = true
                },
            )
        }

        if (showIconCover) {
            IconCoverDialog(
                doc = doc,
                onSave = { icon, cover ->
                    scope.launch {
                        runCatching { container.repository.setIconAndCover(doc.id, icon, cover) }
                            .onFailure { snackbarHostState.showSnackbar("设置失败：${it.message ?: "未知错误"}") }
                    }
                },
                onDismiss = { showIconCover = false },
            )
        }

        if (showMoveDialog) {
            MoveTargetDialog(
                title = "移动「${doc.title.ifBlank { "未命名文档" }}」",
                options = buildMoveOptions(folders, documents, excludeDocumentId = doc.id),
                onSelect = { option ->
                    scope.launch {
                        runCatching {
                            vm.saveNow()
                            container.repository.moveDocument(doc.id, option.folderId, option.parentDocumentId)
                        }.onSuccess { snackbarHostState.showSnackbar("已移动文档") }
                            .onFailure { snackbarHostState.showSnackbar("移动失败：${it.message ?: "未知错误"}") }
                    }
                },
                onDismiss = { showMoveDialog = false },
            )
        }

        if (showRating) {
            RatingPickerDialog(
                current = doc.rating,
                onSave = { rating ->
                    scope.launch {
                        runCatching { container.repository.setRating(doc.id, rating) }
                            .onFailure { snackbarHostState.showSnackbar("评分失败：${it.message ?: "未知错误"}") }
                    }
                },
                onDismiss = { showRating = false },
            )
        }

        if (showInfo) {
            DocInfoDialog(doc = doc, folders = folders, onDismiss = { showInfo = false })
        }

        if (showOutline) {
            OutlineDialog(
                doc = doc,
                onJump = { line ->
                    val offset = MarkdownEditorOps.lineStartOffset(vm.content, line)
                    reading = false
                    fieldValue = TextFieldValue(vm.content, TextRange(offset))
                    pendingFocus = true
                },
                onDismiss = { showOutline = false },
            )
        }

        if (showBookmark) {
            BookmarkDialog(
                onInsert = { markdown -> insertAtCursor(markdown) },
                onDismiss = { showBookmark = false },
            )
        }

        if (showTemplatePicker) {
            TemplatePickerDialog(
                templates = templates,
                onPick = { template ->
                    val filled = container.repository.fillTemplate(
                        template.content,
                        vm.title,
                        clipboard.getText()?.text.orEmpty(),
                    )
                    insertAtCursor(filled)
                },
                onDismiss = { showTemplatePicker = false },
            )
        }

        if (showSplitPicker) {
            SplitPickerDialog(
                documents = documents,
                excludeId = doc.id,
                onPick = { otherId ->
                    scope.launch {
                        runCatching { vm.saveNow() }
                        onStartSplit(otherId)
                    }
                },
                onDismiss = { showSplitPicker = false },
            )
        }

        if (showAi) {
            AiPanelDialog(
                doc = doc.copy(title = vm.title.ifBlank { "未命名文档" }, content = vm.content),
                selectedText = aiSelectedText,
                container = container,
                onInsert = { text ->
                    insertAtCursor(text)
                },
                onReplaceCurrent = { text ->
                    applyEditorField(TextFieldValue(text, TextRange(text.length)))
                },
                onReplaceDocument = { id, text ->
                    val target = documents.firstOrNull { it.id == id }
                    if (id == doc.id) {
                        applyEditorField(TextFieldValue(text, TextRange(text.length)))
                    } else {
                        scope.launch {
                            runCatching {
                                container.repository.saveContent(id, target?.title ?: "未命名文档", text)
                                vm.saveNow()
                            }.onFailure {
                                snackbarHostState.showSnackbar("替换文档失败：${it.message ?: "未知错误"}")
                            }
                        }
                    }
                },
                onDismiss = {
                    showAi = false
                    pendingFocus = true
                },
                onOpenSettings = onOpenSettings,
            )
        }

        if (showComments) {
            CommentsDialog(
                doc = doc,
                initialQuote = commentsQuote,
                container = container,
                onDismiss = { showComments = false },
            )
        }

        if (showHistory) {
            HistoryDialog(
                doc = doc,
                viewModel = vm,
                container = container,
                onDismiss = {
                    showHistory = false
                    pendingFocus = true
                },
                onRestored = {
                    fieldValue = TextFieldValue(vm.content, TextRange(vm.content.length))
                    scope.launch { snackbarHostState.showSnackbar("已恢复历史版本") }
                },
                onOpenDocument = onOpenDocument,
            )
        }

        if (showDocReminder) {
            EventEditorDialog(
                initial = linkedEvent,
                defaultDate = LocalDate.now(),
                onSave = { event ->
                    showDocReminder = false
                    saveEventWithPermission(event)
                },
                onDismiss = { showDocReminder = false },
            )
        }

        if (showEncryptPrompt) {
            PasswordDialog(
                title = "加密文档",
                description = "使用 AES-256-GCM 加密「${vm.title.ifBlank { doc.title }}」的正文与历史版本。密码不会上传，忘记后无法恢复。",
                confirmLabel = "加密",
                initialPassword = settings.unifiedPassword,
                requireConfirmation = true,
                errorText = encryptError,
                loading = encryptBusy,
                onConfirm = { password ->
                    encryptBusy = true
                    encryptError = null
                    scope.launch {
                        runCatching {
                            vm.saveNow()
                            container.repository.encryptDocument(doc.id, password)
                        }.onSuccess {
                            showEncryptPrompt = false
                            snackbarHostState.showSnackbar("文档已加密")
                        }.onFailure {
                            encryptError = it.message ?: "加密失败"
                        }
                        encryptBusy = false
                    }
                },
                onDismiss = {
                    if (!encryptBusy) {
                        showEncryptPrompt = false
                        encryptError = null
                    }
                },
            )
        }

        if (confirmDelete) {
            ConfirmDialog(
                title = "移入回收站",
                message = "将「${vm.title.ifBlank { doc.title.ifBlank { "未命名文档" } }}」移入回收站？你之后可以在回收站恢复它。",
                confirmLabel = "移入回收站",
                danger = true,
                onConfirm = {
                    scope.launch {
                        runCatching {
                            vm.saveNow()
                            container.repository.trashDocument(doc.id)
                        }.onSuccess { onBack() }
                            .onFailure { snackbarHostState.showSnackbar("删除失败：${it.message ?: "未知错误"}") }
                    }
                },
                onDismiss = { confirmDelete = false },
            )
        }

        if (showExportPicker) {
            AlertDialog(
                onDismissRequest = { showExportPicker = false },
                title = { Text("导出文档", fontWeight = FontWeight.SemiBold) },
                text = {
                    Column {
                        container.exportManager.formatsFor(doc).forEach { format ->
                            ActionSheetRow(R.drawable.ic_qn_file_text, format.labelZh) {
                                startExport(format)
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showExportPicker = false }) { Text("取消", color = colors.secondaryText) } },
            )
        }

        val assetName = previewAsset?.removePrefix("asset://")
        if (assetName != null) {
            val file = container.paths.fileForAsset(assetName)
            val displayName = file?.name ?: assetName
            val mime = mimeForFileName(displayName)
            FilePreviewDialog(
                file = file,
                displayName = displayName,
                mime = mime,
                onOpenExternal = {
                    if (file != null && openFileExternally(context, file, mime)) {
                        previewAsset = null
                    } else {
                        scope.launch { snackbarHostState.showSnackbar("没有可以打开此文件的应用") }
                    }
                },
                onDismiss = { previewAsset = null },
            )
        }
    }
}

@Composable
private fun EditorPane(
    container: AppContainer,
    vm: EditorViewModel,
    doc: DocumentEntity,
    fieldValue: TextFieldValue,
    onFieldValueChange: (TextFieldValue) -> Unit,
    focusRequester: FocusRequester,
    children: List<DocumentEntity>,
    onIconClick: () -> Unit,
    onCreateChild: () -> Unit,
    onOpenChild: (String) -> Unit,
    modifier: Modifier,
) {
    val colors = useQuietColors()
    val scrollState = rememberScrollState()
    Column(modifier = modifier.fillMaxSize().verticalScroll(scrollState), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        coverBrush(colors, doc.cover)
                            ?: Brush.linearGradient(
                                listOf(colors.tableHeader.copy(alpha = 0.35f), Color.Transparent),
                            ),
                    )
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.page.copy(alpha = 0.88f))
                        .clickable(onClick = onIconClick),
                    contentAlignment = Alignment.Center,
                ) {
                    if (doc.encrypted) {
                        QIcon(R.drawable.ic_qn_ft_lock, contentDescription = "已加密", tint = colors.warning, modifier = Modifier.size(24.dp))
                    } else {
                        Text(docIcon(doc).take(2), fontSize = 25.sp)
                    }
                }
                Spacer(Modifier.width(10.dp))
                BasicTextField(
                    value = vm.title,
                    onValueChange = vm::onTitleChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.headlineMedium.copy(
                        color = colors.text,
                        fontWeight = FontWeight.Bold,
                    ),
                    cursorBrush = SolidColor(colors.primary),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        Box {
                            if (vm.title.isEmpty()) {
                                Text(
                                    "未命名文档",
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = colors.tertiaryText,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            inner()
                        }
                    },
                )
            }
            Spacer(Modifier.height(10.dp))
            BasicTextField(
                value = fieldValue,
                onValueChange = onFieldValueChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 360.dp)
                    .focusRequester(focusRequester),
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = colors.text,
                    lineHeight = MaterialTheme.typography.bodyLarge.lineHeight * 1.08f,
                ),
                cursorBrush = SolidColor(colors.primary),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                decorationBox = { inner ->
                    Box {
                        if (fieldValue.text.isEmpty()) {
                            Text(
                                "开始写点什么… 输入 / 或使用下方工具栏插入块",
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.tertiaryText,
                            )
                        }
                        inner()
                    }
                },
            )
            Spacer(Modifier.height(16.dp))
            SubpagesCard(children = children, onCreate = onCreateChild, onOpen = onOpenChild)
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SubpagesCard(
    children: List<DocumentEntity>,
    onCreate: () -> Unit,
    onOpen: (String) -> Unit,
) {
    val colors = useQuietColors()
    QCard(modifier = Modifier.fillMaxWidth(), padding = 12.dp) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "子文档",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                    modifier = Modifier.weight(1f),
                )
                QIconButton(R.drawable.ic_qn_plus, "新建子文档", onCreate, tint = colors.primary)
            }
            if (children.isEmpty()) {
                Text(
                    "暂无子文档。可以把这篇文档拆成多个子页面，它们会出现在这里与侧栏中。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.secondaryText,
                )
            } else {
                children.forEach { child ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onOpen(child.id) }
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (child.encrypted) "🔒" else docIcon(child).take(2),
                            fontSize = 17.sp,
                            modifier = Modifier.width(30.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                child.title.ifBlank { "未命名子文档" },
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(relativeTime(child.updatedAt), style = MaterialTheme.typography.labelMedium, color = colors.tertiaryText)
                        }
                        QIcon(R.drawable.ic_qn_chevron_right, contentDescription = null, tint = colors.tertiaryText, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun PreviewPane(
    doc: DocumentEntity,
    markdown: String,
    onToggleTodo: (Int, Boolean) -> Unit,
    onWikiLink: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
    onAssetClick: (String) -> Unit,
    modifier: Modifier,
    showHeader: Boolean = true,
) {
    val colors = useQuietColors()
    val scrollState = rememberScrollState()
    Box(modifier = modifier.background(colors.page).verticalScroll(scrollState), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 12.dp),
        ) {
            if (showHeader) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            coverBrush(colors, doc.cover)
                                ?: Brush.linearGradient(
                                    listOf(colors.tableHeader.copy(alpha = 0.35f), Color.Transparent),
                                ),
                        )
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(docIcon(doc).take(2), fontSize = 25.sp)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = doc.title.ifBlank { "未命名文档" },
                        style = MaterialTheme.typography.headlineMedium,
                        color = colors.text,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(14.dp))
            }
            MarkdownPreview(
                markdown = markdown,
                onToggleTodo = { line, checked -> onToggleTodo(line, checked) },
                onWikiLink = onWikiLink,
                onOpenUrl = onOpenUrl,
                onAssetClick = onAssetClick,
            )
            Spacer(Modifier.height(24.dp))
            Text(
                text = "字数 ${MarkdownParser.wordCount(markdown)} · 阅读模式",
                style = MaterialTheme.typography.labelMedium,
                color = colors.tertiaryText,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
    }
}

@Composable
private fun ToolbarDivider() {
    val colors = useQuietColors()
    Box(
        modifier = Modifier
            .padding(horizontal = 4.dp)
            .width(1.dp)
            .height(26.dp)
            .background(colors.divider),
    )
}

@Composable
private fun TextToolButton(text: String, contentDescription: String, onClick: () -> Unit) {
    val colors = useQuietColors()
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = colors.text,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
fun EditorToolbar(
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onCommand: (MdCommand) -> Unit,
    onColor: () -> Unit,
    onInsert: () -> Unit,
) {
    val colors = useQuietColors()
    Surface(color = colors.card, shadowElevation = 0.dp) {
        Column {
            HorizontalDivider(color = colors.divider)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .height(56.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                QIconButton(R.drawable.ic_qne_undo, "撤销", onUndo, enabled = canUndo)
                QIconButton(R.drawable.ic_qne_redo, "重做", onRedo, enabled = canRedo)
                ToolbarDivider()
                TextToolButton("H1", "一级标题") { onCommand(MdCommand.H1) }
                TextToolButton("H2", "二级标题") { onCommand(MdCommand.H2) }
                TextToolButton("H3", "三级标题") { onCommand(MdCommand.H3) }
                ToolbarDivider()
                QIconButton(R.drawable.ic_qne_bold, "加粗", { onCommand(MdCommand.BOLD) })
                QIconButton(R.drawable.ic_qne_italic, "斜体", { onCommand(MdCommand.ITALIC) })
                QIconButton(R.drawable.ic_qne_underline, "下划线", { onCommand(MdCommand.UNDERLINE) })
                QIconButton(R.drawable.ic_qne_strikethrough, "删除线", { onCommand(MdCommand.STRIKE) })
                TextToolButton("高亮", "高亮") { onCommand(MdCommand.HIGHLIGHT) }
                QIconButton(R.drawable.ic_qne_code, "行内代码", { onCommand(MdCommand.CODE) })
                ToolbarDivider()
                QIconButton(R.drawable.ic_qne_quote, "引用", { onCommand(MdCommand.QUOTE) })
                QIconButton(R.drawable.ic_qne_list, "项目符号列表", { onCommand(MdCommand.BULLET) })
                QIconButton(R.drawable.ic_qne_list_ordered, "编号列表", { onCommand(MdCommand.NUMBERED) })
                QIconButton(R.drawable.ic_qn_todo_check, "待办事项", { onCommand(MdCommand.TODO) })
                ToolbarDivider()
                QIconButton(R.drawable.ic_qn_palette, "文字颜色", onColor)
                QIconButton(R.drawable.ic_qn_plus, "插入块", onInsert, tint = colors.primary)
            }
        }
    }
}

@Composable
private fun FindReplaceDialog(
    text: String,
    onLocate: (TextRange) -> Unit,
    onReplaceCurrent: (TextRange, String) -> Unit,
    onReplaceAll: (String, String) -> Int,
    onDismiss: () -> Unit,
) {
    val colors = useQuietColors()
    var find by remember { mutableStateOf("") }
    var replace by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    val ranges = remember(text, find) {
        if (find.isEmpty()) emptyList()
        else Regex(Regex.escape(find), RegexOption.IGNORE_CASE).findAll(text)
            .map { TextRange(it.range.first, it.range.last + 1) }
            .toList()
    }
    var index by remember(text, find) { mutableStateOf(0) }
    val clampedIndex = if (ranges.isEmpty()) 0 else index.coerceIn(0, ranges.size - 1)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("查找与替换", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = find,
                    onValueChange = {
                        find = it
                        index = 0
                        message = null
                    },
                    label = { Text("查找") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = replace,
                    onValueChange = { replace = it },
                    label = { Text("替换为") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    when {
                        find.isEmpty() -> "输入要查找的文字"
                        ranges.isEmpty() -> "未找到匹配项"
                        else -> "第 ${clampedIndex + 1} / ${ranges.size} 个匹配"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (find.isNotEmpty() && ranges.isEmpty()) colors.danger else colors.secondaryText,
                )
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QTextButton(
                        text = "上一个",
                        onClick = {
                            if (ranges.isNotEmpty()) {
                                index = (clampedIndex - 1 + ranges.size) % ranges.size
                                onLocate(ranges[index])
                            }
                        },
                        enabled = ranges.isNotEmpty(),
                        modifier = Modifier.weight(1f),
                    )
                    QTextButton(
                        text = "下一个",
                        onClick = {
                            if (ranges.isNotEmpty()) {
                                index = (clampedIndex + 1) % ranges.size
                                onLocate(ranges[index])
                            }
                        },
                        enabled = ranges.isNotEmpty(),
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QTextButton(
                        text = "替换",
                        onClick = {
                            if (ranges.isNotEmpty()) {
                                onReplaceCurrent(ranges[clampedIndex], replace)
                                message = "已替换当前匹配"
                            }
                        },
                        enabled = ranges.isNotEmpty(),
                        modifier = Modifier.weight(1f),
                    )
                    QTextButton(
                        text = "全部替换",
                        onClick = {
                            if (find.isNotEmpty()) {
                                val count = onReplaceAll(find, replace)
                                message = if (count > 0) "已替换 $count 处" else "未找到匹配项"
                            }
                        },
                        enabled = find.isNotEmpty(),
                        primary = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (!message.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(message!!, style = MaterialTheme.typography.bodySmall, color = colors.primary)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭", color = colors.primary) }
        },
    )
}
