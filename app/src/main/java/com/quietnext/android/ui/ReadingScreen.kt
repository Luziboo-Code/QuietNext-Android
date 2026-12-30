package com.quietnext.android.ui

import com.quietnext.android.R

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quietnext.android.AppContainer
import com.quietnext.android.core.QCard
import com.quietnext.android.core.QIconButton
import com.quietnext.android.core.QTextButton
import com.quietnext.android.core.useQuietColors
import com.quietnext.android.data.DocKind
import com.quietnext.android.data.DocumentEntity
import kotlinx.coroutines.launch

private val COVER_PALETTES = listOf(
    Triple(44, 95, 138),
    Triple(43, 122, 120),
    Triple(74, 88, 153),
    Triple(156, 91, 58),
    Triple(122, 77, 127),
    Triple(93, 122, 74),
    Triple(68, 84, 106),
    Triple(156, 74, 74),
)

internal fun coverColors(title: String): Pair<Color, Color> {
    var hash = 17u
    for (ch in title) {
        hash = hash * 31u + ch.code.toUInt()
    }
    val (r, g, b) = COVER_PALETTES[(hash.toInt() and 0x7fffffff) % COVER_PALETTES.size]
    val body = Color(r, g, b)
    val spine = Color((r - 28).coerceAtLeast(25), (g - 28).coerceAtLeast(25), (b - 28).coerceAtLeast(25))
    return body to spine
}

internal fun coverTitleSize(title: String): Int = when {
    title.length > 18 -> 13
    title.length > 10 -> 15
    else -> 17
}

internal fun shelfAge(nowMs: Long, thenMs: Long): String {
    if (thenMs <= 0L) return ""
    val agoSec = ((nowMs - thenMs).coerceAtLeast(0L)) / 1000L
    val day = 86_400L
    return when {
        agoSec < day -> "今天"
        agoSec < 2 * day -> "昨天"
        agoSec < 30 * day -> "${agoSec / day} 天前"
        agoSec < 365 * day -> "${agoSec / (30 * day)} 个月前"
        else -> "${agoSec / (365 * day)} 年前"
    }
}

@Composable
fun ReadingScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenBook: (String) -> Unit,
) {
    val colors = useQuietColors()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val documents by container.repository.activeDocuments.collectAsStateWithLifecycle(initialValue = emptyList())
    val books = remember(documents) { documents.filter { it.kind == DocKind.EPUB } }
    var query by rememberSaveable { mutableStateOf("") }
    var sortMode by rememberSaveable { mutableStateOf("added") }
    var recentOnly by rememberSaveable { mutableStateOf(false) }
    var showSort by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<DocumentEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<DocumentEntity?>(null) }

    fun showMessage(text: String) {
        scope.launch { snackbar.showSnackbar(text) }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching { container.repository.importEpubFromUri(uri) }
                    .onSuccess {
                        showMessage("已添加到阅读：${it.title}")
                        onOpenBook(it.id)
                    }
                    .onFailure { showMessage("导入 EPUB 失败：${it.message ?: "未知错误"}") }
            }
        }
    }
    fun addBook() {
        picker.launch(arrayOf("application/epub+zip", "application/octet-stream", "*/*"))
    }

    val filtered = remember(books, query, sortMode, recentOnly) {
        val q = query.trim().lowercase()
        val list = books
            .filter { !recentOnly || it.lastOpenedAt > 0L }
            .filter { q.isEmpty() || it.title.lowercase().contains(q) }
            .toMutableList()
        when (sortMode) {
            "title" -> list.sortBy { it.title.lowercase() }
            "recent" -> list.sortWith(compareByDescending<DocumentEntity> { it.lastOpenedAt }.thenByDescending { it.createdAt })
            else -> list.sortWith(compareByDescending<DocumentEntity> { it.createdAt }.thenBy { it.title.lowercase() })
        }
        list
    }
    val sortLabel = when (sortMode) {
        "title" -> "书名排序"
        "recent" -> "最近阅读"
        else -> "最近添加"
    }
    val now = System.currentTimeMillis()

    Box(modifier = Modifier.fillMaxSize().background(colors.page)) {
        Column(modifier = Modifier.fillMaxSize()) {
            AppTopBar(
                title = "阅读",
                subtitle = "EPUB 保存在文档库并随库同步",
                onBack = onBack,
                actions = {
                    QIconButton(
                        icon = R.drawable.ic_qn_plus,
                        contentDescription = "添加图书",
                        onClick = { addBook() },
                        tint = colors.primary,
                    )
                },
            )
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val wideRail = maxWidth >= 1000.dp
                val mainContent: @Composable () -> Unit = {
                    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                if (recentOnly) "最近阅读" else "全部图书",
                                style = MaterialTheme.typography.titleLarge,
                                color = colors.text,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("(${filtered.size})", style = MaterialTheme.typography.bodyMedium, color = colors.tertiaryText)
                            Spacer(Modifier.weight(1f))
                            if (!wideRail) {
                                QTextButton(text = "添加图书", onClick = { addBook() }, primary = true, icon = R.drawable.ic_qn_plus)
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = query,
                                onValueChange = { query = it },
                                placeholder = { Text("搜索书名") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                            )
                            Box {
                                QTextButton(text = sortLabel, onClick = { showSort = true })
                                DropdownMenu(expanded = showSort, onDismissRequest = { showSort = false }) {
                                    listOf("added" to "最近添加", "recent" to "最近阅读", "title" to "书名排序").forEach { (mode, label) ->
                                        DropdownMenuItem(
                                            text = { Text(label) },
                                            onClick = {
                                                sortMode = mode
                                                showSort = false
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        if (!wideRail) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ChoiceChip("全部图书", !recentOnly) { recentOnly = false }
                                ChoiceChip("最近阅读", recentOnly) { recentOnly = true }
                            }
                        }
                        if (books.isEmpty()) {
                            Column(
                                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Box(
                                    modifier = Modifier.size(72.dp).clip(CircleShape).background(colors.primarySoft),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    QIcon(R.drawable.ic_qn_library_stack, contentDescription = null, tint = colors.primary, modifier = Modifier.size(34.dp))
                                }
                                Spacer(Modifier.height(12.dp))
                                Text("书架还是空的", style = MaterialTheme.typography.titleMedium, color = colors.text, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "添加 EPUB 图书后，它们会保存在文档库的「阅读」中并随库同步。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.secondaryText,
                                    textAlign = TextAlign.Center,
                                )
                                Spacer(Modifier.height(12.dp))
                                QTextButton(text = "添加图书", onClick = { addBook() }, primary = true, icon = R.drawable.ic_qn_plus)
                            }
                        } else if (filtered.isEmpty()) {
                            Column(
                                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Text("没有符合条件的图书", style = MaterialTheme.typography.titleMedium, color = colors.text)
                                Spacer(Modifier.height(6.dp))
                                Text("试试其他书名或清除筛选。", style = MaterialTheme.typography.bodySmall, color = colors.secondaryText)
                                Spacer(Modifier.height(10.dp))
                                QTextButton(text = "清除筛选", onClick = { query = ""; recentOnly = false }, primary = true)
                            }
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(140.dp),
                                modifier = Modifier.fillMaxSize().navigationBarsPadding(),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                verticalArrangement = Arrangement.spacedBy(18.dp),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 8.dp, bottom = 24.dp),
                            ) {
                                items(filtered, key = { it.id }) { book ->
                                    ReadingBookTile(
                                        book = book,
                                        nowMs = now,
                                        onOpen = { onOpenBook(book.id) },
                                        onRename = { renameTarget = book },
                                        onDelete = { deleteTarget = book },
                                    )
                                }
                            }
                        }
                    }
                }
                if (wideRail) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        Column(
                            modifier = Modifier.width(216.dp).fillMaxSize().background(colors.sidebarTop.copy(alpha = 0.45f))
                                .padding(horizontal = 14.dp, vertical = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier.size(52.dp).clip(CircleShape).background(colors.primary),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    QIcon(R.drawable.ic_qn_library_stack, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
                                }
                            }
                            QTextButton(text = "添加图书", onClick = { addBook() }, primary = true, icon = R.drawable.ic_qn_plus, modifier = Modifier.fillMaxWidth())
                            Spacer(Modifier.height(4.dp))
                            Text("书架", style = MaterialTheme.typography.labelMedium, color = colors.tertiaryText)
                            ReadingRailRow("全部图书", !recentOnly, books.size) { recentOnly = false }
                            ReadingRailRow("最近阅读", recentOnly, null) { recentOnly = true }
                            Spacer(Modifier.weight(1f))
                            Text(
                                "EPUB 保存在文档库并随库同步",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.tertiaryText,
                            )
                        }
                        Box(modifier = Modifier.weight(1f).fillMaxSize()) { mainContent() }
                    }
                } else {
                    mainContent()
                }
            }
        }
        SnackbarHost(hostState = snackbar, modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp))
    }

    renameTarget?.let { book ->
        var title by remember(book.id) { mutableStateOf(book.title) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("重命名图书") },
            text = {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("书名") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val next = title.trim()
                    if (next.isNotEmpty()) {
                        scope.launch {
                            runCatching { container.repository.saveDocument(book.copy(title = next), snapshot = false) }
                                .onSuccess { showMessage("已重命名") }
                                .onFailure { showMessage("失败：${it.message ?: "未知错误"}") }
                        }
                    }
                    renameTarget = null
                }) { Text("保存", color = colors.primary) }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("取消") } },
        )
    }
    deleteTarget?.let { book ->
        ConfirmDialog(
            title = "删除图书",
            message = "将「${book.title}」移入回收站？",
            confirmLabel = "删除",
            danger = true,
            onConfirm = {
                scope.launch {
                    runCatching { container.repository.trashDocument(book.id) }
                        .onSuccess { showMessage("已移入回收站") }
                        .onFailure { showMessage("删除失败：${it.message ?: "未知错误"}") }
                }
                deleteTarget = null
            },
            onDismiss = { deleteTarget = null },
        )
    }
}

@Composable
private fun ReadingRailRow(label: String, active: Boolean, count: Int?, onClick: () -> Unit) {
    val colors = useQuietColors()
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
            .background(if (active) colors.primarySoft else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = if (active) colors.primary else colors.text, modifier = Modifier.weight(1f))
        if (count != null) Text(count.toString(), style = MaterialTheme.typography.labelSmall, color = colors.tertiaryText)
    }
}

@Composable
internal fun ReadingBookTile(
    book: DocumentEntity,
    nowMs: Long,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = useQuietColors()
    var menuOpen by remember { mutableStateOf(false) }
    val title = book.title.ifBlank { "EPUB" }
    val (body, spine) = coverColors(title)
    val whenText = if (book.lastOpenedAt > 0L) {
        "上次阅读：${shelfAge(nowMs, book.lastOpenedAt)}"
    } else {
        "尚未阅读 · ${shelfAge(nowMs, book.createdAt)}添加"
    }
    Column(
        modifier = modifier.widthIn(max = 190.dp).clickable(onClick = onOpen),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            whenText,
            style = MaterialTheme.typography.labelSmall,
            color = colors.tertiaryText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
            textAlign = TextAlign.Center,
        )
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(174f / 238f)) {
            Box(
                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(4.dp)).background(body)
                    .border(1.dp, colors.divider, RoundedCornerShape(4.dp)),
            ) {
                Box(modifier = Modifier.align(Alignment.CenterStart).width(10.dp).fillMaxSize().background(spine))
                Text(
                    "QUIETNEXT  EPUB",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.align(Alignment.TopStart).padding(start = 20.dp, top = 10.dp),
                )
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontSize = coverTitleSize(title).sp,
                    lineHeight = (coverTitleSize(title) * 1.36f).sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.CenterStart).padding(start = 22.dp, end = 12.dp, top = 30.dp, bottom = 30.dp),
                )
                Text(
                    "电子书",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.66f),
                    modifier = Modifier.align(Alignment.BottomStart).padding(start = 20.dp, bottom = 10.dp),
                )
            }
            Box(modifier = Modifier.align(Alignment.TopEnd).padding(4.dp)) {
                QIconButton(
                    icon = R.drawable.ic_qn_ellipsis,
                    contentDescription = "图书操作",
                    onClick = { menuOpen = true },
                    modifier = Modifier.size(36.dp),
                )
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text("重命名") }, onClick = { menuOpen = false; onRename() })
                    DropdownMenuItem(text = { Text("删除", color = colors.danger) }, onClick = { menuOpen = false; onDelete() })
                }
            }
        }
        Text(
            title,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.text,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
    }
}
