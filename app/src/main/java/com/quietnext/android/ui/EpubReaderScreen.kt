package com.quietnext.android.ui

import com.quietnext.android.R

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quietnext.android.AppContainer
import com.quietnext.android.core.QCard
import com.quietnext.android.core.QIconButton
import com.quietnext.android.core.QTextButton
import com.quietnext.android.core.useQuietColors
import com.quietnext.android.data.AiConfig
import com.quietnext.android.data.AiMessage
import com.quietnext.android.data.AiProviders
import com.quietnext.android.data.DocKind
import com.quietnext.android.data.DocumentEntity
import com.quietnext.android.data.EpubBlock
import com.quietnext.android.data.EpubBook
import com.quietnext.android.data.EpubLayout
import com.quietnext.android.data.EpubPage
import com.quietnext.android.data.EpubParser
import com.quietnext.android.data.EpubTocEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class ReaderColors(
    val background: Color,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val surface: Color,
    val border: Color,
)

private fun readerColors(name: String, dark: Boolean): ReaderColors = when (name) {
    "cream" -> ReaderColors(Color(0xFFF4EDDA), Color(0xFF3C3328), Color(0xFF8C7B66), Color(0xFF9A6B2F), Color(0xFFECE2CA), Color(0xFFD8CCB1))
    "green" -> ReaderColors(Color(0xFFEAF3EA), Color(0xFF27352B), Color(0xFF6E8472), Color(0xFF3F7D53), Color(0xFFDDE9DD), Color(0xFFC5D8C8))
    "gray" -> ReaderColors(Color(0xFFF0F0EF), Color(0xFF282A2D), Color(0xFF72767C), Color(0xFF1456F0), Color(0xFFE5E5E3), Color(0xFFD2D2D0))
    "dark" -> ReaderColors(Color(0xFF1B1B1D), Color(0xFFDADADC), Color(0xFF92949A), Color(0xFF7FA3F8), Color(0xFF26262A), Color(0xFF3A3A40))
    else -> if (dark) ReaderColors(Color(0xFF1B1B1D), Color(0xFFDADADC), Color(0xFF92949A), Color(0xFF7FA3F8), Color(0xFF26262A), Color(0xFF3A3A40))
    else ReaderColors(Color(0xFFFFFEFA), Color(0xFF1F2329), Color(0xFF8A8F96), Color(0xFF1456F0), Color(0xFFF4F5F7), Color(0xFFE3E5E8))
}

@Composable
fun EpubReaderScreen(
    container: AppContainer,
    docId: String,
    onBack: () -> Unit,
    onOpenDocument: (String) -> Unit = {},
) {
    val colors = useQuietColors()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val clipboard = LocalClipboardManager.current
    val density = LocalDensity.current
    val settings by container.settingsStore.settings.collectAsStateWithLifecycle()
    val doc by container.repository.observeDocument(docId).collectAsStateWithLifecycle(initialValue = null)
    val theme = readerColors(settings.epubTheme, androidx.compose.foundation.isSystemInDarkTheme() || settings.themeMode == "dark")

    var book by remember(docId) { mutableStateOf<EpubBook?>(null) }
    var loadError by remember(docId) { mutableStateOf<String?>(null) }
    var loading by remember(docId) { mutableStateOf(true) }
    var pages by remember(docId) { mutableStateOf<List<EpubPage>>(emptyList()) }
    var pageIndex by remember(docId) { mutableStateOf(0) }
    var lastProgress by remember(docId) { mutableStateOf<Pair<Long, Long>?>(null) }
    var restored by remember(docId) { mutableStateOf(false) }
    var showToc by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showAi by remember { mutableStateOf(false) }
    var showMore by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var renameTitle by remember { mutableStateOf("") }
    var deleteConfirm by remember { mutableStateOf(false) }
    var showNotePick by remember { mutableStateOf(false) }
    var splitNoteId by remember(docId) { mutableStateOf<String?>(null) }

    fun showMessage(text: String) {
        scope.launch { snackbar.showSnackbar(text) }
    }

    LaunchedEffect(docId) {
        loading = true
        loadError = null
        runCatching { container.repository.markOpened(docId) }
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = container.repository.readEpubBytes(docId)
                    ?: throw IllegalStateException("找不到 EPUB 文件")
                EpubParser.parse(bytes)
            }
        }
        result.onSuccess {
            book = it
            loading = false
        }.onFailure {
            loadError = it.message ?: "无法打开 EPUB"
            loading = false
        }
    }

    val currentDouble = settings.epubDoublePage

    Box(modifier = Modifier.fillMaxSize().background(theme.background)) {
        Column(modifier = Modifier.fillMaxSize()) {
            val page = pages.getOrNull(pageIndex)
            val chapterTitle = page?.let { book?.chapters?.getOrNull(it.chapter)?.title }.orEmpty()
            val totalChapters = book?.chapters?.size ?: 0
            AppTopBar(
                title = book?.title?.takeIf { it.isNotBlank() } ?: doc?.title.orEmpty().ifBlank { "EPUB" },
                subtitle = if (chapterTitle.isNotBlank()) chapterTitle else if (book?.author?.isNotBlank() == true) book?.author else "EPUB 阅读",
                onBack = onBack,
                actions = {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        QIconButton(R.drawable.ic_qn_list_ordered, "目录", { showToc = true })
                        QIconButton(R.drawable.ic_qn_settings_gear, "阅读设置", { showSettings = true })
                        QIconButton(
                            if (currentDouble) R.drawable.ic_qn_view_grid else R.drawable.ic_qn_page_width,
                            if (currentDouble) "切换单页" else "切换双页",
                            { container.settingsStore.update { it.copy(epubDoublePage = !it.epubDoublePage) } },
                            selected = currentDouble,
                        )
                        QIconButton(R.drawable.ic_qn_ai, "AI 助手", { showAi = true })
                        QIconButton(R.drawable.ic_qne_columns_2, "分屏记笔记", { showNotePick = true })
                        Box {
                            QIconButton(R.drawable.ic_qn_ellipsis, "更多", { showMore = true })
                            DropdownMenu(expanded = showMore, onDismissRequest = { showMore = false }) {
                                DropdownMenuItem(text = { Text("重命名") }, onClick = {
                                    showMore = false
                                    renameTitle = doc?.title.orEmpty()
                                    showRename = true
                                })
                                DropdownMenuItem(text = { Text("删除", color = colors.danger) }, onClick = {
                                    showMore = false
                                    deleteConfirm = true
                                })
                            }
                        }
                    }
                },
            )
            when {
                loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("正在打开 EPUB…", style = MaterialTheme.typography.bodyLarge, color = theme.muted)
                    }
                }
                loadError != null -> {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text("无法打开 EPUB", style = MaterialTheme.typography.titleLarge, color = theme.text, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        Text(loadError ?: "", style = MaterialTheme.typography.bodyMedium, color = theme.muted, textAlign = TextAlign.Center)
                    }
                }
                book != null -> {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val wide = maxWidth >= 760.dp
                        val splitActive = splitNoteId != null
                        val readerWidth = if (splitActive && wide) maxWidth * 0.58f else maxWidth
                        val readerHeight = if (splitActive && !wide) maxHeight * 0.56f else maxHeight
                        val doubleAllowed = settings.epubDoublePage && readerWidth >= 620.dp
                        val contentWidthPx = with(density) { (readerWidth - 40.dp).toPx() }.coerceAtLeast(160f)
                        val contentHeightPx = with(density) { (readerHeight - 96.dp).toPx() }.coerceAtLeast(180f)
                        val gapPx = with(density) { 20.dp.toPx() }
                        val pageWidthPx = if (doubleAllowed) ((contentWidthPx - gapPx) / 2f).coerceAtLeast(150f) else contentWidthPx

                        LaunchedEffect(
                            book,
                            settings.epubFontSize,
                            settings.epubLineHeight,
                            settings.epubParaGap,
                            doubleAllowed,
                            pageWidthPx.toInt(),
                            contentHeightPx.toInt(),
                        ) {
                            val b = book ?: return@LaunchedEffect
                            val newPages = EpubLayout.paginate(
                                b,
                                settings.epubFontSize,
                                settings.epubLineHeight,
                                settings.epubParaGap,
                                pageWidthPx,
                                contentHeightPx,
                            )
                            pages = newPages
                            val target = lastProgress ?: doc?.let { it.epubChapter to it.epubStart } ?: (0L to 0L)
                            var idx = EpubLayout.pageForProgress(newPages, target.first, target.second)
                            if (doubleAllowed) idx -= idx % 2
                            pageIndex = idx.coerceIn(0, (newPages.size - 1).coerceAtLeast(0))
                        }
                        LaunchedEffect(pages, doc) {
                            if (!restored && pages.isNotEmpty() && doc != null) {
                                var idx = EpubLayout.pageForProgress(pages, doc!!.epubChapter, doc!!.epubStart)
                                if (doubleAllowed) idx -= idx % 2
                                pageIndex = idx.coerceIn(0, pages.lastIndex)
                                restored = true
                            }
                        }
                        LaunchedEffect(pageIndex, pages, docId) {
                            val p = pages.getOrNull(pageIndex) ?: return@LaunchedEffect
                            lastProgress = p.chapter.toLong() to p.start.toLong()
                            val current = doc
                            if (current == null || current.epubChapter != p.chapter.toLong() || current.epubStart != p.start.toLong()) {
                                runCatching { container.repository.updateEpubProgress(docId, p.chapter.toLong(), p.start.toLong()) }
                            }
                        }
                        fun turn(delta: Int) {
                            if (pages.isEmpty()) return
                            val step = if (doubleAllowed) 2 else 1
                            var next = (pageIndex + delta * step).coerceIn(0, pages.lastIndex)
                            if (doubleAllowed) next -= next % 2
                            pageIndex = next.coerceAtLeast(0)
                        }
                        val reader: @Composable (Modifier) -> Unit = { modifier ->
                            Column(modifier = modifier.fillMaxHeight().background(theme.background)) {
                                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                                    ) {
                                        val currentPage = pages.getOrNull(pageIndex)
                                        val showIndices = if (doubleAllowed) listOf(pageIndex, pageIndex + 1).filter { it in pages.indices } else listOf(pageIndex)
                                        showIndices.forEach { idx ->
                                            val p = pages.getOrNull(idx) ?: return@forEach
                                            EpubPageColumn(
                                                page = p,
                                                chapterTitle = book?.chapters?.getOrNull(p.chapter)?.title.orEmpty(),
                                                settings = settings,
                                                colors = theme,
                                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                            )
                                        }
                                        if (showIndices.size == 2) {
                                            Box(modifier = Modifier.width(1.dp).fillMaxHeight().background(theme.border))
                                        }
                                        if (currentPage == null) {
                                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                                Text("正在排版…", color = theme.muted)
                                            }
                                        }
                                    }
                                    Row(modifier = Modifier.fillMaxSize()) {
                                        Box(modifier = Modifier.weight(1f).fillMaxHeight().clickable { turn(-1) })
                                        Box(modifier = Modifier.weight(1f).fillMaxHeight().clickable { turn(1) })
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    QIconButton(R.drawable.ic_qn_chevron_left, "上一页", { turn(-1) }, enabled = pageIndex > 0)
                                    Spacer(Modifier.weight(1f))
                                    val label = if (doubleAllowed && pageIndex + 1 < pages.size) {
                                        "第 ${pageIndex + 1}–${pageIndex + 2} / ${pages.size} 页"
                                    } else {
                                        "第 ${pageIndex + 1} / ${pages.size.coerceAtLeast(1)} 页"
                                    }
                                    Text(label, style = MaterialTheme.typography.labelMedium, color = theme.muted)
                                    Spacer(Modifier.weight(1f))
                                    QIconButton(
                                        R.drawable.ic_qn_chevron_right,
                                        "下一页",
                                        { turn(1) },
                                        enabled = pageIndex + (if (doubleAllowed) 1 else 0) < pages.lastIndex,
                                    )
                                }
                            }
                        }
                        if (doc != null) {
                            if (splitActive && wide) {
                                Row(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
                                    reader(Modifier.weight(0.58f))
                                    Box(modifier = Modifier.width(1.dp).fillMaxHeight().background(colors.divider))
                                    EpubNotePane(
                                        container = container,
                                        noteId = splitNoteId!!,
                                        onClose = { splitNoteId = null },
                                        modifier = Modifier.weight(0.42f).fillMaxHeight(),
                                    )
                                }
                            } else if (splitActive) {
                                Column(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
                                    reader(Modifier.fillMaxWidth().weight(0.56f))
                                    HorizontalDivider(color = colors.divider)
                                    EpubNotePane(
                                        container = container,
                                        noteId = splitNoteId!!,
                                        onClose = { splitNoteId = null },
                                        modifier = Modifier.fillMaxWidth().weight(0.44f),
                                    )
                                }
                            } else {
                                reader(Modifier.fillMaxSize().navigationBarsPadding())
                            }
                        }
                    }
                }
            }
        }
        SnackbarHost(hostState = snackbar, modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp))
    }

    if (showToc) {
        val b = book
        if (b != null) {
            val current = pages.getOrNull(pageIndex)
            val activeToc = b.toc.indices.lastOrNull { i ->
                val t = b.toc[i]
                current != null && (t.chapter < current.chapter || (t.chapter == current.chapter && t.start <= current.start))
            }
            Dialog(onDismissRequest = { showToc = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.CenterEnd) {
                    Surface(modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth().heightIn(max = 700.dp), shape = RoundedCornerShape(18.dp), color = theme.background) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("目录", style = MaterialTheme.typography.titleLarge, color = theme.text, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                QIconButton(R.drawable.ic_qn_x, "关闭目录", { showToc = false })
                            }
                            Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                if (b.toc.isEmpty()) {
                                    Text("目录为空", color = theme.muted, modifier = Modifier.padding(10.dp))
                                }
                                b.toc.forEachIndexed { index, entry ->
                                    val selected = index == activeToc
                                    Text(
                                        entry.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (selected) theme.accent else theme.text,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                val target = EpubLayout.pageOfBlock(pages, entry.chapter, entry.start)
                                                var idx = target
                                                val doubleAllowed = settings.epubDoublePage && pages.getOrNull(idx) != null
                                                if (doubleAllowed) idx -= idx % 2
                                                pageIndex = idx.coerceIn(0, pages.lastIndex.coerceAtLeast(0))
                                                showToc = false
                                            }.padding(horizontal = 10.dp, vertical = 10.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSettings) {
        EpubSettingsDialog(
            settings = settings,
            onChange = { transform -> container.settingsStore.update(transform) },
            onDismiss = { showSettings = false },
        )
    }

    if (showAi) {
        val b = book
        if (b != null) {
            EpubAiDialog(
                book = b,
                container = container,
                onUseInNote = { reply ->
                    val noteId = splitNoteId
                    if (noteId != null) {
                        scope.launch {
                            runCatching {
                                val note = container.repository.database.documentDao().getById(noteId)
                                    ?: throw IllegalStateException("笔记不存在")
                                container.repository.saveContent(noteId, note.title, note.content.trimEnd() + "\n\n" + reply)
                                showMessage("已写入分屏笔记")
                            }.onFailure { showMessage("写入笔记失败：${it.message ?: "未知错误"}") }
                        }
                    } else {
                        clipboard.setText(AnnotatedString(reply))
                        showMessage("已复制到剪贴板")
                    }
                },
                onDismiss = { showAi = false },
            )
        }
    }

    if (showNotePick && doc != null) {
        val bookTitle = book?.title?.takeIf { it.isNotBlank() } ?: doc?.title.orEmpty()
        EpubNotePickerDialog(
            container = container,
            bookTitle = bookTitle,
            onPick = { noteId ->
                splitNoteId = noteId
                showNotePick = false
            },
            onDismiss = { showNotePick = false },
        )
    }

    if (showRename && doc != null) {
        AlertDialog(
            onDismissRequest = { showRename = false },
            title = { Text("重命名图书") },
            text = {
                OutlinedTextField(
                    value = renameTitle,
                    onValueChange = { renameTitle = it },
                    label = { Text("书名") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val title = renameTitle.trim()
                    val current = doc
                    if (title.isNotEmpty() && current != null) {
                        scope.launch {
                            runCatching { container.repository.saveDocument(current.copy(title = title), snapshot = false) }
                                .onSuccess { showMessage("已重命名") }
                                .onFailure { showMessage("重命名失败：${it.message ?: "未知错误"}") }
                        }
                    }
                    showRename = false
                }) { Text("保存", color = colors.primary) }
            },
            dismissButton = { TextButton(onClick = { showRename = false }) { Text("取消") } },
        )
    }

    if (deleteConfirm && doc != null) {
        ConfirmDialog(
            title = "删除图书",
            message = "将「${doc?.title.orEmpty()}」移入回收站？",
            confirmLabel = "删除",
            danger = true,
            onConfirm = {
                val current = doc
                deleteConfirm = false
                if (current != null) {
                    scope.launch {
                        runCatching { container.repository.trashDocument(current.id) }
                            .onSuccess { onBack() }
                            .onFailure { showMessage("删除失败：${it.message ?: "未知错误"}") }
                    }
                }
            },
            onDismiss = { deleteConfirm = false },
        )
    }
}

@Composable
private fun EpubPageColumn(
    page: EpubPage,
    chapterTitle: String,
    settings: com.quietnext.android.data.AppSettings,
    colors: ReaderColors,
    modifier: Modifier,
) {
    val fontSize = settings.epubFontSize.coerceIn(10f, 40f)
    val lineHeight = fontSize * settings.epubLineHeight.coerceIn(1f, 3f)
    val gap = fontSize * settings.epubParaGap.coerceIn(0f, 3f)
    val gapDp = gap.dp
    val family = when (settings.epubFont) {
        "serif" -> FontFamily.Serif
        "sans" -> FontFamily.SansSerif
        "kai" -> FontFamily.Serif
        "mono" -> FontFamily.Monospace
        else -> FontFamily.Default
    }
    Column(modifier = modifier.verticalScroll(rememberScrollState())) {
        if (chapterTitle.isNotBlank()) {
            Text(
                chapterTitle,
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            )
        }
        page.blocks.forEach { block ->
            when (block) {
                is EpubBlock.Heading -> {
                    val scale = when (block.level) {
                        1 -> 1.55f
                        2 -> 1.35f
                        3 -> 1.18f
                        else -> 1.08f
                    }
                    val size = fontSize * scale
                    Text(
                        block.text,
                        style = TextStyle(fontFamily = family, fontSize = size.sp, lineHeight = (size * 1.35f).sp, fontWeight = FontWeight.SemiBold, color = colors.text),
                        modifier = Modifier.padding(bottom = gapDp * 0.8f),
                    )
                }
                is EpubBlock.Paragraph -> {
                    Text(
                        block.text,
                        style = TextStyle(fontFamily = family, fontSize = fontSize.sp, lineHeight = lineHeight.sp, color = colors.text),
                        modifier = Modifier.padding(bottom = gapDp),
                    )
                }
                is EpubBlock.Quote -> {
                    Row(modifier = Modifier.fillMaxWidth().padding(bottom = gapDp)) {
                        Box(modifier = Modifier.width(3.dp).heightIn(min = 22.dp).background(colors.border))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            block.text,
                            style = TextStyle(fontFamily = family, fontSize = fontSize.sp, lineHeight = lineHeight.sp, color = colors.muted),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                is EpubBlock.ListItem -> {
                    Text(
                        "• ${block.text}",
                        style = TextStyle(fontFamily = family, fontSize = fontSize.sp, lineHeight = lineHeight.sp, color = colors.text),
                        modifier = Modifier.padding(bottom = gapDp * 0.65f, start = 6.dp),
                    )
                }
                is EpubBlock.Code -> {
                    Text(
                        block.text,
                        style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = (fontSize * 0.86f).sp, lineHeight = (fontSize * 0.86f * 1.45f).sp, color = colors.text),
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(colors.surface)
                            .border(1.dp, colors.border, RoundedCornerShape(8.dp)).padding(12.dp),
                    )
                    Spacer(Modifier.height(gapDp))
                }
                EpubBlock.Divider -> HorizontalDivider(color = colors.border, modifier = Modifier.padding(vertical = gapDp * 0.5f))
                is EpubBlock.Image -> {
                    Text(
                        "[图片：${block.alt}]",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.muted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(bottom = gapDp, top = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun EpubSettingsDialog(
    settings: com.quietnext.android.data.AppSettings,
    onChange: ((com.quietnext.android.data.AppSettings) -> com.quietnext.android.data.AppSettings) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = useQuietColors()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("阅读设置", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("字体", style = MaterialTheme.typography.labelMedium, color = colors.secondaryText)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("" to "默认", "serif" to "衬线", "sans" to "无衬线", "kai" to "楷体", "mono" to "等宽").forEach { (value, label) ->
                        ChoiceChip(label, settings.epubFont == value) {
                            onChange { it.copy(epubFont = value) }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("字号", style = MaterialTheme.typography.labelMedium, color = colors.secondaryText, modifier = Modifier.weight(1f))
                    QTextButton("−", onClick = { onChange { it.copy(epubFontSize = (it.epubFontSize - 1f).coerceIn(12f, 32f)) } })
                    Text("${settings.epubFontSize.toInt()}", color = colors.text, modifier = Modifier.padding(horizontal = 8.dp))
                    QTextButton("+", onClick = { onChange { it.copy(epubFontSize = (it.epubFontSize + 1f).coerceIn(12f, 32f)) } })
                }
                Text("行距", style = MaterialTheme.typography.labelMedium, color = colors.secondaryText)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1.4f to "紧凑", 1.65f to "标准", 1.9f to "宽松").forEach { (value, label) ->
                        ChoiceChip(label, kotlin.math.abs(settings.epubLineHeight - value) < 0.02f) {
                            onChange { it.copy(epubLineHeight = value) }
                        }
                    }
                }
                Text("段距", style = MaterialTheme.typography.labelMedium, color = colors.secondaryText)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0.5f to "小", 0.85f to "中", 1.2f to "大").forEach { (value, label) ->
                        ChoiceChip(label, kotlin.math.abs(settings.epubParaGap - value) < 0.02f) {
                            onChange { it.copy(epubParaGap = value) }
                        }
                    }
                }
                Text("配色", style = MaterialTheme.typography.labelMedium, color = colors.secondaryText)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("" to "白色", "cream" to "米色", "green" to "护眼", "gray" to "浅灰", "dark" to "深色").forEach { (value, label) ->
                        ChoiceChip(label, settings.epubTheme == value) {
                            onChange { it.copy(epubTheme = value) }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("双页显示", style = MaterialTheme.typography.bodyMedium, color = colors.text)
                        Text("宽屏下并排显示两页", style = MaterialTheme.typography.labelSmall, color = colors.secondaryText)
                    }
                    Checkbox(
                        checked = settings.epubDoublePage,
                        onCheckedChange = { checked -> onChange { it.copy(epubDoublePage = checked) } },
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("完成", color = colors.primary) } },
    )
}

@Composable
private fun EpubAiDialog(
    book: EpubBook,
    container: AppContainer,
    onUseInNote: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = useQuietColors()
    val scope = rememberCoroutineScope()
    val settings by container.settingsStore.settings.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    var prompt by remember { mutableStateOf("请总结这本书的核心内容，并提炼可行动要点。") }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val key = AiProviders.keyFor(settings, settings.aiEndpoint)
    val configured = settings.aiEndpoint.isNotBlank() && settings.aiModel.isNotBlank() && key.isNotBlank()

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(modifier = Modifier.fillMaxSize().imePadding().padding(16.dp), contentAlignment = Alignment.Center) {
            Surface(modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth().heightIn(max = 720.dp), shape = RoundedCornerShape(20.dp), color = colors.card) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("AI 助手 ·《${book.title}》", style = MaterialTheme.typography.titleLarge, color = colors.text, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        QIconButton(R.drawable.ic_qn_x, "关闭", onDismiss)
                    }
                    if (!configured) {
                        Text("请先在设置 › AI 配置中填写接口、模型与密钥。", color = colors.danger, style = MaterialTheme.typography.bodySmall)
                    }
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("总结核心内容与要点", "提炼可行动要点", "列出关键人物与概念").forEach { preset ->
                            ChoiceChip(preset, false) { prompt = preset }
                        }
                    }
                    OutlinedTextField(
                        value = prompt,
                        onValueChange = { prompt = it },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp, max = 120.dp),
                        label = { Text("提问（自动附上当前 EPUB 全文，过长时截断）") },
                        shape = RoundedCornerShape(12.dp),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (error != null) Text(error!!, color = colors.danger, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        else Spacer(Modifier.weight(1f))
                        QTextButton(
                            text = if (busy) "正在生成…" else "发送",
                            onClick = {
                                if (busy || !configured || prompt.isBlank()) return@QTextButton
                                busy = true
                                error = null
                                result = ""
                                scope.launch {
                                    runCatching {
                                        val system = container.aiClient.buildSystemPrompt() +
                                            "\n\n当前打开的 EPUB 电子书《${book.title}》的内容（过长时已截断）：\n" + book.plainText(60_000)
                                        container.aiClient.chat(
                                            AiConfig(settings.aiEndpoint, settings.aiModel, key),
                                            listOf(AiMessage("system", system), AiMessage("user", prompt)),
                                        )
                                    }.onSuccess { result = it }
                                        .onFailure { error = it.message ?: "AI 请求失败" }
                                    busy = false
                                }
                            },
                            enabled = configured && !busy && prompt.isNotBlank(),
                            primary = true,
                        )
                    }
                    if (result.isNotBlank()) {
                        Column(
                            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                                .clip(RoundedCornerShape(12.dp)).background(colors.page).padding(12.dp),
                        ) {
                            MarkdownPreview(markdown = result, onWikiLink = {}, onAssetClick = {})
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            QTextButton(text = "复制", onClick = {
                                clipboard.setText(AnnotatedString(result))
                            })
                            QTextButton(text = "写入分屏笔记 / 复制", onClick = { onUseInNote(result) }, primary = true)
                            Spacer(Modifier.weight(1f))
                            QTextButton(text = "关闭", onClick = onDismiss)
                        }
                    } else {
                        Spacer(Modifier.height(120.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun EpubNotePickerDialog(
    container: AppContainer,
    bookTitle: String,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = useQuietColors()
    val scope = rememberCoroutineScope()
    val documents by container.repository.activeDocuments.collectAsStateWithLifecycle(initialValue = emptyList())
    val candidates = remember(documents) { documents.filter { it.kind == DocKind.DOC || it.kind == DocKind.MARKDOWN } }
    var query by remember { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }
    val visible = candidates.filter { query.trim().isEmpty() || it.title.contains(query.trim(), ignoreCase = true) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(modifier = Modifier.fillMaxSize().imePadding().padding(16.dp), contentAlignment = Alignment.Center) {
            Surface(modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth().heightIn(max = 640.dp), shape = RoundedCornerShape(20.dp), color = colors.card) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("分屏记笔记", style = MaterialTheme.typography.titleLarge, color = colors.text, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        QTextButton("取消", onClick = onDismiss)
                    }
                    Text("选择一篇笔记与《$bookTitle》并排阅读，或新建阅读笔记。", style = MaterialTheme.typography.bodySmall, color = colors.secondaryText)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        QTextButton(
                            text = if (creating) "正在新建…" else "新建阅读笔记",
                            onClick = {
                                if (creating) return@QTextButton
                                creating = true
                                scope.launch {
                                    runCatching {
                                        container.repository.createDocument(
                                            kind = DocKind.DOC,
                                            title = "《$bookTitle》阅读笔记".take(60),
                                            content = "# $bookTitle 阅读笔记\n\n",
                                        )
                                    }.onSuccess { onPick(it.id) }
                                        .onFailure { creating = false }
                                }
                            },
                            primary = true,
                            icon = R.drawable.ic_qn_plus,
                        )
                    }
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("搜索笔记") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                    )
                    Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (visible.isEmpty()) {
                            Text("没有匹配的笔记", color = colors.tertiaryText, modifier = Modifier.padding(10.dp))
                        }
                        visible.forEach { note ->
                            Text(
                                note.title,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                    .clickable { onPick(note.id) }.padding(horizontal = 10.dp, vertical = 11.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EpubNotePane(
    container: AppContainer,
    noteId: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = useQuietColors()
    val scope = rememberCoroutineScope()
    val doc by container.repository.observeDocument(noteId).collectAsStateWithLifecycle(initialValue = null)
    var title by remember(noteId) { mutableStateOf("") }
    var content by remember(noteId) { mutableStateOf("") }
    var loaded by remember(noteId) { mutableStateOf(false) }
    var saveVersion by remember(noteId) { mutableStateOf(0) }
    LaunchedEffect(noteId) {
        val current = container.repository.database.documentDao().getById(noteId)
        if (current != null) {
            title = current.title
            content = current.content
            loaded = true
        }
    }
    LaunchedEffect(content, title, loaded) {
        if (!loaded) return@LaunchedEffect
        delay(700)
        runCatching { container.repository.saveContent(noteId, title.ifBlank { "阅读笔记" }, content) }
        saveVersion++
    }
    Column(modifier = modifier.background(colors.page)) {
        Row(
            modifier = Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            QIcon(R.drawable.ic_qne_columns_2, contentDescription = null, tint = colors.primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(title.ifBlank { doc?.title.orEmpty().ifBlank { "阅读笔记" } }, style = MaterialTheme.typography.titleSmall, color = colors.text, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            QIconButton(R.drawable.ic_qn_x, "关闭分屏笔记", onClose, modifier = Modifier.size(40.dp))
        }
        HorizontalDivider(color = colors.divider)
        OutlinedTextField(
            value = content,
            onValueChange = {
                content = it
                loaded = true
            },
            placeholder = { Text("在这里记下阅读想法…") },
            modifier = Modifier.fillMaxWidth().weight(1f).padding(8.dp),
            shape = RoundedCornerShape(10.dp),
            textStyle = MaterialTheme.typography.bodyMedium,
        )
    }
}
