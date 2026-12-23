package com.quietnext.android.ui

import com.quietnext.android.R

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.quietnext.android.AppContainer
import com.quietnext.android.core.QIconButton
import com.quietnext.android.core.QTextButton
import com.quietnext.android.core.useQuietColors
import com.quietnext.android.data.DocumentEntity
import kotlinx.coroutines.launch

@Composable
fun SplitEditorScreen(
    container: AppContainer,
    firstDoc: DocumentEntity,
    firstVm: EditorViewModel,
    secondDoc: DocumentEntity,
    onBack: () -> Unit,
    onOpenDocument: (String) -> Unit,
) {
    val colors = useQuietColors()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbar = remember { SnackbarHostState() }
    val documents by container.repository.activeDocuments.collectAsStateWithLifecycle(initialValue = emptyList())
    val secondVm: EditorViewModel = viewModel(
        key = "editor:${secondDoc.id}",
        factory = remember(secondDoc.id) { EditorViewModelFactory(container.repository, secondDoc.id) },
    )

    val focusFirst = remember { FocusRequester() }
    val focusSecond = remember { FocusRequester() }
    var fieldFirst by remember(firstDoc.id) { mutableStateOf(TextFieldValue(firstVm.content)) }
    var fieldSecond by remember(secondDoc.id) { mutableStateOf(TextFieldValue(secondVm.content)) }
    var readingFirst by rememberSaveable(firstDoc.id) { mutableStateOf(false) }
    var readingSecond by rememberSaveable(secondDoc.id) { mutableStateOf(false) }
    var activeIndex by rememberSaveable { mutableStateOf(0) }
    var pendingFocusFirst by remember { mutableStateOf(false) }
    var pendingFocusSecond by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    var previewAsset by remember { mutableStateOf<String?>(null) }
    var showSplitColor by remember { mutableStateOf(false) }
    var showSplitInsert by remember { mutableStateOf(false) }

    LaunchedEffect(firstVm.loaded, firstVm.content) {
        if (firstVm.loaded && firstVm.content != fieldFirst.text) {
            val cursor = maxOf(fieldFirst.selection.start, fieldFirst.selection.end).coerceIn(0, firstVm.content.length)
            fieldFirst = TextFieldValue(firstVm.content, TextRange(cursor))
        }
    }
    LaunchedEffect(secondVm.loaded, secondVm.content) {
        if (secondVm.loaded && secondVm.content != fieldSecond.text) {
            val cursor = maxOf(fieldSecond.selection.start, fieldSecond.selection.end).coerceIn(0, secondVm.content.length)
            fieldSecond = TextFieldValue(secondVm.content, TextRange(cursor))
        }
    }
    LaunchedEffect(readingFirst, pendingFocusFirst) {
        if (pendingFocusFirst && !readingFirst) {
            pendingFocusFirst = false
            runCatching { focusFirst.requestFocus() }
        }
    }
    LaunchedEffect(readingSecond, pendingFocusSecond) {
        if (pendingFocusSecond && !readingSecond) {
            pendingFocusSecond = false
            runCatching { focusSecond.requestFocus() }
        }
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                scope.launch {
                    runCatching { firstVm.saveNow() }
                    runCatching { secondVm.saveNow() }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun saveBothAndBack() {
        if (leaving) return
        leaving = true
        scope.launch {
            val a = runCatching { firstVm.saveNow() }.getOrNull()
            val b = runCatching { secondVm.saveNow() }.getOrNull()
            leaving = false
            if (a != null && b != null) {
                onBack()
            } else {
                snackbar.showSnackbar("保存失败，请重试后再退出分屏")
            }
        }
    }

    BackHandler { saveBothAndBack() }

    fun toggleTodo(first: Boolean, lineIndex: Int, wasChecked: Boolean) {
        val targetDoc = if (first) firstDoc else secondDoc
        val vm = if (first) firstVm else secondVm
        val lines = vm.content.split("\n").toMutableList()
        if (lineIndex !in lines.indices) return
        val regex = Regex("^(\\s*[-*+]\\s+)\\[([ xX])](.*)$")
        val match = regex.matchEntire(lines[lineIndex]) ?: return
        lines[lineIndex] = match.groupValues[1] + "[" + (if (wasChecked) " " else "x") + "]" + match.groupValues[3]
        vm.replaceContent(lines.joinToString("\n"))
    }

    fun resolveWiki(title: String) {
        val clean = title.trim()
        val target = documents.firstOrNull { it.title.trim().equals(clean, ignoreCase = true) }
        if (target != null) {
            scope.launch {
                runCatching { firstVm.saveNow() }
                runCatching { secondVm.saveNow() }
                onOpenDocument(target.id)
            }
        } else {
            scope.launch { snackbar.showSnackbar("未找到名为「$clean」的文档") }
        }
    }

    val activeVm = if (activeIndex == 0) firstVm else secondVm
    val activeReading = if (activeIndex == 0) readingFirst else readingSecond
    val activeField = if (activeIndex == 0) fieldFirst else fieldSecond

    fun applyActiveField(newValue: TextFieldValue) {
        if (activeIndex == 0) {
            fieldFirst = newValue
            firstVm.replaceContent(newValue.text)
            pendingFocusFirst = true
        } else {
            fieldSecond = newValue
            secondVm.replaceContent(newValue.text)
            pendingFocusSecond = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(colors.page)) {
        val wide = maxWidth >= 720.dp
        Column(modifier = Modifier.fillMaxSize().imePadding().navigationBarsPadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().statusBarsPadding().heightIn(min = 60.dp).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                QIconButton(R.drawable.ic_qn_x, "退出分屏", onClick = { saveBothAndBack() }, enabled = !leaving)
                Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                    Text(
                        "分屏编辑",
                        style = androidx.compose.material3.MaterialTheme.typography.titleLarge,
                        color = colors.text,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "左右并排编辑两篇文档，分别自动保存",
                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                        color = colors.secondaryText,
                    )
                }
            }
            if (!wide) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ChoiceChip("A · ${firstVm.title.ifBlank { "未命名" }.take(10)}", activeIndex == 0) { activeIndex = 0 }
                    Spacer(Modifier.width(8.dp))
                    ChoiceChip("B · ${secondVm.title.ifBlank { "未命名" }.take(10)}", activeIndex == 1) { activeIndex = 1 }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ChoiceChip("当前活动窗口：A", activeIndex == 0) { activeIndex = 0 }
                    Spacer(Modifier.width(8.dp))
                    ChoiceChip("当前活动窗口：B", activeIndex == 1) { activeIndex = 1 }
                }
            }
            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                if (wide) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            SplitPaneHeader(
                                doc = firstDoc,
                                vm = firstVm,
                                reading = readingFirst,
                                active = activeIndex == 0,
                                focusRequester = focusFirst,
                                onActivate = { activeIndex = 0 },
                                onToggleReading = {
                                    val next = !readingFirst
                                    readingFirst = next
                                    if (next) keyboard?.hide() else pendingFocusFirst = true
                                },
                            )
                            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                                if (readingFirst) {
                                    PreviewPane(
                                        doc = firstDoc,
                                        markdown = firstVm.content,
                                        onToggleTodo = { line, checked -> toggleTodo(true, line, checked) },
                                        onWikiLink = { resolveWiki(it) },
                                        onOpenUrl = { if (!openUrl(context, it)) scope.launch { snackbar.showSnackbar("无法打开链接") } },
                                        onAssetClick = { source -> if (source.startsWith("asset://")) previewAsset = source else if (!openUrl(context, source)) scope.launch { snackbar.showSnackbar("无法打开链接") } },
                                        modifier = Modifier.fillMaxSize(),
                                        showHeader = false,
                                    )
                                } else {
                                    SplitTextArea(
                                        vm = firstVm,
                                        fieldValue = fieldFirst,
                                        onValueChange = {
                                            fieldFirst = it
                                            firstVm.onContentChange(it.text)
                                            activeIndex = 0
                                        },
                                        focusRequester = focusFirst,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }
                        Box(Modifier.width(1.dp).fillMaxHeight().background(colors.divider))
                        Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            SplitPaneHeader(
                                doc = secondDoc,
                                vm = secondVm,
                                reading = readingSecond,
                                active = activeIndex == 1,
                                focusRequester = focusSecond,
                                onActivate = { activeIndex = 1 },
                                onToggleReading = {
                                    val next = !readingSecond
                                    readingSecond = next
                                    if (next) keyboard?.hide() else pendingFocusSecond = true
                                },
                            )
                            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                                if (readingSecond) {
                                    PreviewPane(
                                        doc = secondDoc,
                                        markdown = secondVm.content,
                                        onToggleTodo = { line, checked -> toggleTodo(false, line, checked) },
                                        onWikiLink = { resolveWiki(it) },
                                        onOpenUrl = { if (!openUrl(context, it)) scope.launch { snackbar.showSnackbar("无法打开链接") } },
                                        onAssetClick = { source -> if (source.startsWith("asset://")) previewAsset = source else if (!openUrl(context, source)) scope.launch { snackbar.showSnackbar("无法打开链接") } },
                                        modifier = Modifier.fillMaxSize(),
                                        showHeader = false,
                                    )
                                } else {
                                    SplitTextArea(
                                        vm = secondVm,
                                        fieldValue = fieldSecond,
                                        onValueChange = {
                                            fieldSecond = it
                                            secondVm.onContentChange(it.text)
                                            activeIndex = 1
                                        },
                                        focusRequester = focusSecond,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }
                    }
                } else {
                    val doc = if (activeIndex == 0) firstDoc else secondDoc
                    val vm = activeVm
                    val field = activeField
                    val reading = activeReading
                    val focus = if (activeIndex == 0) focusFirst else focusSecond
                    Column(modifier = Modifier.fillMaxSize()) {
                        SplitPaneHeader(
                            doc = doc,
                            vm = vm,
                            reading = reading,
                            active = true,
                            focusRequester = focus,
                            onActivate = { },
                            onToggleReading = {
                                if (activeIndex == 0) {
                                    val next = !readingFirst
                                    readingFirst = next
                                    if (next) keyboard?.hide() else pendingFocusFirst = true
                                } else {
                                    val next = !readingSecond
                                    readingSecond = next
                                    if (next) keyboard?.hide() else pendingFocusSecond = true
                                }
                            },
                        )
                        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                            if (reading) {
                                PreviewPane(
                                    doc = doc,
                                    markdown = vm.content,
                                    onToggleTodo = { line, checked -> toggleTodo(activeIndex == 0, line, checked) },
                                    onWikiLink = { resolveWiki(it) },
                                    onOpenUrl = { if (!openUrl(context, it)) scope.launch { snackbar.showSnackbar("无法打开链接") } },
                                    onAssetClick = { source -> if (source.startsWith("asset://")) previewAsset = source else if (!openUrl(context, source)) scope.launch { snackbar.showSnackbar("无法打开链接") } },
                                    modifier = Modifier.fillMaxSize(),
                                    showHeader = false,
                                )
                            } else {
                                SplitTextArea(
                                    vm = vm,
                                    fieldValue = field,
                                    onValueChange = { newValue ->
                                        if (activeIndex == 0) {
                                            fieldFirst = newValue
                                            firstVm.onContentChange(newValue.text)
                                        } else {
                                            fieldSecond = newValue
                                            secondVm.onContentChange(newValue.text)
                                        }
                                    },
                                    focusRequester = focus,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                }
            }
            if (!activeReading) {
                EditorToolbar(
                    canUndo = activeVm.canUndo,
                    canRedo = activeVm.canRedo,
                    onUndo = { activeVm.undo() },
                    onRedo = { activeVm.redo() },
                    onCommand = { command ->
                        applyActiveField(MarkdownEditorOps.applyCommand(activeField, command))
                    },
                    onColor = { showSplitColor = true },
                    onInsert = { showSplitInsert = true },
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().background(colors.card).padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(1.dp))
                    val activeDoc = if (activeIndex == 0) firstDoc else secondDoc
                    Text(
                        "${activeDoc.title.ifBlank { "未命名文档" }} · 阅读模式",
                        style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                        color = colors.secondaryText,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    QTextButton(
                        text = "切换为编辑",
                        onClick = {
                            if (activeIndex == 0) {
                                readingFirst = false
                                pendingFocusFirst = true
                            } else {
                                readingSecond = false
                                pendingFocusSecond = true
                            }
                        },
                        primary = true,
                        icon = R.drawable.ic_qn_square_pen,
                    )
                }
            }
        }
        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 80.dp, start = 12.dp, end = 12.dp),
        )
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
                    if (file != null && openFileExternally(context, file, mime)) previewAsset = null
                    else scope.launch { snackbar.showSnackbar("没有可以打开此文件的应用") }
                },
                onDismiss = { previewAsset = null },
            )
        }
    }

    if (showSplitColor) {
        AlertDialog(
            onDismissRequest = { showSplitColor = false },
            title = { Text("文字颜色", fontWeight = FontWeight.SemiBold) },
            text = {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    colors.textPalette.forEach { color ->
                        Box(
                            modifier = Modifier.size(48.dp).clickable {
                                val hex = String.format("#%06X", 0xFFFFFF and color.toArgb())
                                applyActiveField(MarkdownEditorOps.applyColor(activeField, hex))
                                showSplitColor = false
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
            },
            confirmButton = {
                TextButton(onClick = { showSplitColor = false }) { Text("取消", color = colors.secondaryText) }
            },
        )
    }

    if (showSplitInsert) {
        val commands = listOf(
            "一级标题" to MdCommand.H1,
            "二级标题" to MdCommand.H2,
            "三级标题" to MdCommand.H3,
            "项目符号列表" to MdCommand.BULLET,
            "编号列表" to MdCommand.NUMBERED,
            "待办事项" to MdCommand.TODO,
            "引用" to MdCommand.QUOTE,
            "提示块" to MdCommand.CALLOUT,
            "代码块" to MdCommand.CODE_BLOCK,
            "表格" to MdCommand.TABLE,
            "分割线" to MdCommand.DIVIDER,
            "公式块" to MdCommand.MATH_BLOCK,
        )
        AlertDialog(
            onDismissRequest = { showSplitInsert = false },
            title = { Text("插入内容", fontWeight = FontWeight.SemiBold) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                ) {
                    commands.forEach { (label, command) ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    applyActiveField(MarkdownEditorOps.applyCommand(activeField, command))
                                    showSplitInsert = false
                                }
                                .padding(horizontal = 8.dp, vertical = 12.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(label, style = androidx.compose.material3.MaterialTheme.typography.bodyLarge, color = colors.text)
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showSplitInsert = false }) { Text("关闭", color = colors.secondaryText) }
            },
        )
    }
}

@Composable
private fun SplitPaneHeader(
    doc: DocumentEntity,
    vm: EditorViewModel,
    reading: Boolean,
    active: Boolean,
    focusRequester: FocusRequester,
    onActivate: () -> Unit,
    onToggleReading: () -> Unit,
) {
    val colors = useQuietColors()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .background(if (active) colors.primarySoft else colors.tableHeader)
            .clickable(onClick = onActivate)
            .padding(start = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(docIcon(doc).take(2), fontSize = 18.sp)
        Spacer(Modifier.width(8.dp))
        BasicTextField(
            value = vm.title,
            onValueChange = {
                onActivate()
                vm.onTitleChange(it)
            },
            singleLine = true,
            textStyle = androidx.compose.material3.MaterialTheme.typography.titleMedium.copy(
                color = colors.text,
                fontWeight = FontWeight.SemiBold,
            ),
            cursorBrush = SolidColor(colors.primary),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                Box {
                    if (vm.title.isEmpty()) {
                        Text(
                            "未命名文档",
                            style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                            color = colors.tertiaryText,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    inner()
                }
            },
        )
        QIconButton(
            icon = if (reading) R.drawable.ic_qn_square_pen else R.drawable.ic_qn_eye_open,
            contentDescription = if (reading) "切换到编辑" else "切换到阅读",
            onClick = {
                onActivate()
                onToggleReading()
            },
            tint = colors.text,
        )
    }
}

@Composable
private fun SplitTextArea(
    vm: EditorViewModel,
    fieldValue: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier,
) {
    val colors = useQuietColors()
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        BasicTextField(
            value = fieldValue,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth().heightIn(min = 320.dp).focusRequester(focusRequester),
            textStyle = androidx.compose.material3.MaterialTheme.typography.bodyLarge.copy(color = colors.text),
            cursorBrush = SolidColor(colors.primary),
            decorationBox = { inner ->
                Box {
                    if (fieldValue.text.isEmpty()) {
                        Text(
                            "开始写点什么…",
                            style = androidx.compose.material3.MaterialTheme.typography.bodyLarge,
                            color = colors.tertiaryText,
                        )
                    }
                    inner()
                }
            },
        )
        Spacer(Modifier.height(24.dp))
    }
}
