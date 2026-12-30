package com.quietnext.android.ui

import com.quietnext.android.R

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quietnext.android.AppContainer
import com.quietnext.android.core.EmptyState
import com.quietnext.android.core.InfoRow
import com.quietnext.android.core.QCard
import com.quietnext.android.core.QIconButton
import com.quietnext.android.core.QTextButton
import com.quietnext.android.core.RatingStars
import com.quietnext.android.core.useQuietColors
import com.quietnext.android.data.AiConfig
import com.quietnext.android.data.AiDocsParser
import com.quietnext.android.data.AiMessage
import com.quietnext.android.data.AiProviders
import com.quietnext.android.data.AiMessageEntity
import com.quietnext.android.data.BookmarkFetcher
import com.quietnext.android.data.BookmarkInfo
import com.quietnext.android.data.CommentEntity
import com.quietnext.android.data.Crypto
import com.quietnext.android.data.DocKind
import com.quietnext.android.data.DocumentEntity
import com.quietnext.android.data.FolderEntity
import com.quietnext.android.data.MarkdownParser
import com.quietnext.android.data.MdBlock
import com.quietnext.android.data.TemplateEntity
import com.quietnext.android.data.VersionEntity
import kotlinx.coroutines.launch

@Composable
private fun FullscreenPanel(
    title: String,
    subtitle: String? = null,
    onClose: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = useQuietColors()
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        androidx.compose.material3.Surface(
            modifier = Modifier.fillMaxSize(),
            color = colors.page,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    QIconButton(
                        icon = R.drawable.ic_qn_x,
                        contentDescription = "关闭",
                        onClick = onClose,
                        tint = colors.text,
                    )
                    Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                        Text(
                            title,
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.text,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!subtitle.isNullOrBlank()) {
                            Text(
                                subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.secondaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    actions()
                }
                content()
            }
        }
    }
}

// ---------------------------------------------------------------------------
// AI assistant
// ---------------------------------------------------------------------------

@Composable
fun AiPanelDialog(
    doc: DocumentEntity,
    selectedText: String,
    container: AppContainer,
    onInsert: (String) -> Unit,
    onReplaceCurrent: (String) -> Unit,
    onReplaceDocument: (String, String) -> Unit,
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val colors = useQuietColors()
    val settings by container.settingsStore.settings.collectAsStateWithLifecycle()
    val messages by container.repository.observeAiMessages(doc.id)
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val folders by container.repository.folders.collectAsStateWithLifecycle(initialValue = emptyList())
    val documents by container.repository.activeDocuments.collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val listState = rememberLazyListState()
    var input by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var partial by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var includeDoc by remember { mutableStateOf(true) }
    var includeSelection by remember { mutableStateOf(selectedText.isNotBlank()) }
    var showPicker by remember { mutableStateOf(false) }
    var pickerQuery by remember { mutableStateOf("") }
    var selectedRefs by remember { mutableStateOf(setOf<String>()) }
    var shutFolders by remember { mutableStateOf(setOf<String>()) }
    var modeEach by remember { mutableStateOf(false) }
    val key = AiProviders.keyFor(settings, settings.aiEndpoint)
    val configured = settings.aiEndpoint.isNotBlank() && settings.aiModel.isNotBlank() && key.isNotBlank()
    val skills = remember { container.aiClient.skillNames() }
    val allDocs = remember(documents, doc.id) {
        documents.filter { it.id != doc.id && (it.kind == DocKind.DOC || it.kind == DocKind.MARKDOWN) }
    }
    val foldersById = remember(folders) { folders.associateBy { it.id } }
    fun folderAncestorsContains(folderId: String?, ancestor: String): Boolean {
        var cursor = folderId
        var hops = 0
        while (cursor != null && hops++ < 64) {
            if (cursor == ancestor) return true
            cursor = foldersById[cursor]?.parentId
        }
        return false
    }
    fun docUnderFolder(document: DocumentEntity, folderId: String): Boolean =
        folderAncestorsContains(document.folderId, folderId) || folderAncestorsContains(document.parentId, folderId)
    val pickedFolderIds = selectedRefs.filter { id -> folders.any { it.id == id } }.toSet()
    val pickedDocs = allDocs.filter { d -> d.id in selectedRefs || pickedFolderIds.any { docUnderFolder(d, it) } }

    data class PickRow(val id: String, val title: String, val folder: Boolean, val depth: Int, val picked: Boolean, val shut: Boolean)
    fun buildRows(): List<PickRow> {
        val query = pickerQuery.trim().lowercase()
        fun docMatch(d: DocumentEntity): Boolean = query.isEmpty() || d.title.lowercase().contains(query)
        fun folderMatch(f: FolderEntity): Boolean {
            if (query.isEmpty()) return true
            if (f.name.lowercase().contains(query)) return true
            if (folders.any { it.parentId == f.id && folderMatch(it) }) return true
            return allDocs.any { it.folderId == f.id && docMatch(it) }
        }
        fun docPicked(d: DocumentEntity): Boolean = d.id in selectedRefs || pickedFolderIds.any { docUnderFolder(d, it) }
        val out = mutableListOf<PickRow>()
        fun emitDoc(d: DocumentEntity, depth: Int) {
            if (!docMatch(d)) return
            out.add(PickRow(d.id, d.title.ifBlank { "未命名文档" }, false, depth, docPicked(d), false))
            allDocs.filter { it.parentId == d.id }.sortedBy { it.title.lowercase() }.forEach { emitDoc(it, depth + 1) }
        }
        fun emitFolder(f: FolderEntity, depth: Int) {
            if (!folderMatch(f)) return
            val closed = query.isEmpty() && f.id in shutFolders
            out.add(PickRow(f.id, f.name, true, depth, f.id in selectedRefs, closed))
            if (closed) return
            folders.filter { it.parentId == f.id }.sortedWith(compareBy<FolderEntity> { it.sortOrder }.thenBy { it.name.lowercase() })
                .forEach { emitFolder(it, depth + 1) }
            allDocs.filter { it.folderId == f.id && it.parentId == null }.sortedBy { it.title.lowercase() }
                .forEach { emitDoc(it, depth + 1) }
        }
        folders.filter { it.parentId == null }.sortedWith(compareBy<FolderEntity> { it.sortOrder }.thenBy { it.name.lowercase() })
            .forEach { emitFolder(it, 0) }
        allDocs.filter { it.folderId == null && it.parentId == null }.sortedBy { it.title.lowercase() }
            .forEach { emitDoc(it, 0) }
        return out
    }
    val pickRows = remember(folders, allDocs, selectedRefs, shutFolders, pickerQuery, doc.id) { buildRows() }

    val itemCount = messages.size + if (partial.isNotEmpty() || sending) 1 else 0
    LaunchedEffect(itemCount) {
        if (itemCount > 0) runCatching { listState.animateScrollToItem(itemCount - 1) }
    }

    fun selectedMaterial(startDoc: DocumentEntity): String {
        val capPer = 40_000
        var left = 120_000
        val extras = pickedDocs.filter { it.id != startDoc.id }
        val sb = StringBuilder()
        for (d in extras) {
            if (left <= 0) break
            val text = MarkdownParser.plainText(d.content)
            if (text.isBlank()) continue
            val cap = minOf(capPer, left)
            val body = if (text.length > cap) text.take(cap) + "\n\n（文档过长，后面已截断）" else text
            left -= minOf(cap, body.length)
            sb.append("【${d.title}】\n$body\n\n")
        }
        return sb.toString()
    }

    fun replacePickedDocument(reply: String) {
        val docs = pickedDocs
        if (docs.isEmpty()) return
        var pairs = AiDocsParser.docsInReply(reply)
        if (pairs.isEmpty()) pairs = AiDocsParser.sectionsInReply(reply, docs.map { it.title })
        if (pairs.isEmpty()) {
            error = "回复里没有按文档分开的内容：可让 AI 在每篇前加「## 标题」，或给出 docs JSON"
            return
        }
        var done = 0
        var missed = 0
        for ((title, content) in pairs) {
            val target = docs.firstOrNull { it.title.trim() == title.trim() || it.title.trim().ifBlank { "未命名文档" } == title.trim() }
            if (target == null) {
                missed++
                continue
            }
            onReplaceDocument(target.id, content)
            done++
        }
        notice = when {
            done == 0 -> "回复里的标题与所选文档对不上，没有替换"
            missed > 0 -> "已替换 $done 篇，$missed 篇未找到"
            else -> "已替换 $done 篇文档"
        }
    }

    fun send() {
        val prompt = input.trim()
        if (prompt.isEmpty() || sending || !configured) return
        error = null
        notice = null
        sending = true
        partial = ""
        input = ""
        scope.launch {
            try {
                val repo = container.repository
                repo.saveAiMessage(
                    AiMessageEntity(
                        id = repo.newId(),
                        documentId = doc.id,
                        role = "user",
                        content = prompt,
                        createdAt = System.currentTimeMillis(),
                    ),
                )
                val baseSystem = container.aiClient.buildSystemPrompt()
                val config = AiConfig(settings.aiEndpoint, settings.aiModel, key)
                val picked = pickedDocs
                if (modeEach && picked.isNotEmpty()) {
                    val done = mutableListOf<String>()
                    val failed = mutableListOf<String>()
                    picked.forEachIndexed { index, target ->
                        partial = "正在分别处理 ${index + 1}/${picked.size}：${target.title}"
                        runCatching {
                            val systemParts = mutableListOf(baseSystem)
                            systemParts.add("请改写下面这篇文档《${target.title}》的正文；只输出改写后的完整 Markdown 正文，不要解释。")
                            val plain = MarkdownParser.plainText(target.content).let {
                                if (it.length > 40_000) it.take(40_000) + "\n\n（文档过长，后面已截断）" else it
                            }
                            systemParts.add("文档《${target.title}》内容：\n$plain")
                            if (includeSelection && selectedText.isNotBlank()) {
                                systemParts.add("用户在文档中选中的文字：\n$selectedText")
                            }
                            container.aiClient.chat(
                                config,
                                listOf(
                                    AiMessage("system", systemParts.joinToString("\n\n---\n\n")),
                                    AiMessage("user", prompt),
                                ),
                            )
                        }.onSuccess { reply ->
                            onReplaceDocument(target.id, reply.trim())
                            done.add(target.title)
                        }.onFailure {
                            failed.add("${target.title}（${it.message ?: "失败"}）")
                        }
                    }
                    partial = ""
                    val summary = buildString {
                        append("已分别替换 ${done.size} 篇文档")
                        if (done.isNotEmpty()) append("：${done.joinToString("、")}")
                        if (failed.isNotEmpty()) append("。失败 ${failed.size} 篇：${failed.joinToString("、")}")
                    }
                    repo.saveAiMessage(
                        AiMessageEntity(
                            id = repo.newId(),
                            documentId = doc.id,
                            role = "assistant",
                            content = summary,
                            createdAt = System.currentTimeMillis(),
                        ),
                    )
                    notice = summary
                    if (failed.isNotEmpty()) error = summary
                } else {
                    val systemParts = mutableListOf(baseSystem)
                    if (includeDoc) {
                        val body = doc.content.let { if (it.length > 60_000) it.take(60_000) + "\n\n（内容过长，后面已截断）" else it }
                        systemParts.add("以下是当前打开文档《${doc.title.ifBlank { "未命名文档" }}》的全文（Markdown）：\n\n$body")
                    }
                    if (includeSelection && selectedText.isNotBlank()) {
                        systemParts.add("用户在文档中选中的文字：\n\n$selectedText")
                    }
                    val material = selectedMaterial(doc)
                    if (material.isNotBlank() || picked.isNotEmpty()) {
                        val names = picked.joinToString("、") { it.title }
                        systemParts.add(
                            "用户引用了多篇文档，并会把你的回答整体写入当前文档。若需要分别替换所选文档，请在回复中按文档输出 docs JSON（{\"docs\":[{\"title\":\"标题\",\"content\":\"正文\"}]}）或为每篇使用「## 标题」分节。所选文档：$names\n\n$material",
                        )
                    }
                    val history = messages
                        .filter { it.role == "user" || it.role == "assistant" }
                        .map { AiMessage(it.role, it.content) }
                    val apiMessages = listOf(AiMessage("system", systemParts.joinToString("\n\n---\n\n"))) +
                        history + AiMessage("user", prompt)
                    val reply = container.aiClient.chat(
                        config = config,
                        messages = apiMessages,
                        onProgress = { partial = it },
                    )
                    repo.saveAiMessage(
                        AiMessageEntity(
                            id = repo.newId(),
                            documentId = doc.id,
                            role = "assistant",
                            content = reply,
                            createdAt = System.currentTimeMillis(),
                        ),
                    )
                    partial = ""
                }
            } catch (throwable: Throwable) {
                partial = ""
                error = throwable.message ?: "AI 请求失败"
            } finally {
                sending = false
            }
        }
    }

    FullscreenPanel(
        title = "AI 助手",
        subtitle = if (configured) {
            "${settings.aiModel} · ${settings.aiEndpoint.removePrefix("https://").removePrefix("http://").take(42)}" +
                if (skills.isNotEmpty()) " · 技能 ${skills.size}" else ""
        } else {
            "尚未配置 AI 接口"
        },
        onClose = onDismiss,
        actions = {
            QIconButton(
                icon = R.drawable.ic_qn_settings_gear,
                contentDescription = "AI 设置",
                onClick = {
                    onDismiss()
                    onOpenSettings()
                },
            )
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChoiceChip("引用当前文档全文", includeDoc) { includeDoc = !includeDoc }
            if (selectedText.isNotBlank()) {
                ChoiceChip("引用选中文字", includeSelection) { includeSelection = !includeSelection }
            }
            QTextButton(
                text = if (pickedDocs.isEmpty()) "引用文档…" else "引用文档（${pickedDocs.size}）",
                onClick = { showPicker = !showPicker },
                primary = showPicker,
            )
            if (pickedDocs.isNotEmpty()) {
                ChoiceChip("整体替换", !modeEach) { modeEach = false }
                ChoiceChip("分别替换", modeEach) { modeEach = true }
            }
        }
        if (showPicker) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("勾选要一起交给 AI 的文档或文件夹", style = MaterialTheme.typography.labelSmall, color = colors.secondaryText)
                OutlinedTextField(
                    value = pickerQuery,
                    onValueChange = { pickerQuery = it },
                    placeholder = { Text("搜索文档或文件夹") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                )
                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 210.dp).verticalScroll(rememberScrollState())
                        .border(1.dp, colors.divider, RoundedCornerShape(10.dp)).padding(4.dp),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    if (pickRows.isEmpty()) {
                        Text("没有匹配的文档或文件夹", color = colors.tertiaryText, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
                    }
                    pickRows.forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp))
                                .clickable {
                                    selectedRefs = if (row.id in selectedRefs) selectedRefs - row.id else selectedRefs + row.id
                                }
                                .padding(start = 6.dp + (row.depth * 16).dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                if (row.picked) "✓" else "　",
                                color = colors.primary,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            QIcon(if (row.folder) R.drawable.ic_qn_folder else R.drawable.ic_qn_file_text, contentDescription = null, tint = colors.secondaryText, modifier = Modifier.size(15.dp))
                            Text(
                                row.title,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (row.folder) {
                                QIconButton(
                                    icon = if (row.shut) R.drawable.ic_qn_chevron_right else R.drawable.ic_qn_chevron_left,
                                    contentDescription = if (row.shut) "展开" else "收起",
                                    onClick = {
                                        shutFolders = if (row.id in shutFolders) shutFolders - row.id else shutFolders + row.id
                                    },
                                    modifier = Modifier.size(30.dp),
                                    tint = colors.tertiaryText,
                                )
                            }
                        }
                    }
                }
                if (pickedDocs.isNotEmpty()) {
                    Text(
                        "已选 ${pickedDocs.size} 篇：${pickedDocs.take(4).joinToString("、") { it.title }}${if (pickedDocs.size > 4) " 等" else ""}",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.secondaryText,
                    )
                }
            }
        }
        if (!configured) {
            EmptyState(
                icon = R.drawable.ic_qn_ai,
                title = "还没有配置 AI 助手",
                description = "在 设置 › AI 配置 中选择服务商或新建配置，填写模型与密钥。密钥只保存在本机，并通过 Android Keystore 加密。",
                actionLabel = "前往 AI 设置",
                onAction = {
                    onDismiss()
                    onOpenSettings()
                },
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
        } else {
            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                if (messages.isEmpty() && partial.isEmpty() && !sending) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        QIcon(R.drawable.ic_qn_ai, contentDescription = null, tint = colors.primary, modifier = Modifier.size(32.dp))
                        Spacer(Modifier.height(10.dp))
                        Text("让 AI 帮你润色、改写、总结或续写", style = MaterialTheme.typography.titleMedium, color = colors.text)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "可引用多篇文档或文件夹一起处理；回答可以插入光标、整体替换当前文档，或分别替换所选文档。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.secondaryText,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(messages, key = { it.id }) { message ->
                            AiMessageBubble(
                                role = message.role,
                                content = message.content,
                                canInsert = true,
                                pickedCount = pickedDocs.size,
                                onInsert = { onInsert(message.content) },
                                onReplaceCurrent = if (message.role == "assistant") {
                                    { onReplaceCurrent(message.content); notice = "已整体替换当前文档" }
                                } else null,
                                onReplacePicked = if (message.role == "assistant" && pickedDocs.isNotEmpty()) {
                                    { replacePickedDocument(message.content) }
                                } else null,
                                onCopy = { clipboard.setText(AnnotatedString(message.content)) },
                            )
                        }
                        if (partial.isNotEmpty() || sending) {
                            item(key = "streaming") {
                                AiMessageBubble(
                                    role = "assistant",
                                    content = partial.ifEmpty { "正在思考…" },
                                    canInsert = partial.isNotEmpty() && !sending,
                                    streaming = sending,
                                    onInsert = { if (partial.isNotEmpty()) onInsert(partial) },
                                    onCopy = { if (partial.isNotEmpty()) clipboard.setText(AnnotatedString(partial)) },
                                )
                            }
                        }
                    }
                }
            }
            notice?.let {
                Text(
                    text = it,
                    color = colors.primary,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
                )
            }
            if (!error.isNullOrBlank()) {
                Text(
                    text = error!!,
                    color = colors.danger,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = { Text("询问 AI，或让它润色 / 改写 / 续写…") },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    maxLines = 5,
                    enabled = !sending,
                )
                Spacer(Modifier.width(4.dp))
                QIconButton(
                    icon = R.drawable.ic_qn_send,
                    contentDescription = "发送",
                    onClick = { send() },
                    enabled = input.isNotBlank() && !sending,
                    tint = colors.primary,
                )
            }
        }
    }
}

@Composable
private fun AiMessageBubble(
    role: String,
    content: String,
    canInsert: Boolean,
    streaming: Boolean = false,
    pickedCount: Int = 0,
    onInsert: () -> Unit,
    onReplaceCurrent: (() -> Unit)? = null,
    onReplacePicked: (() -> Unit)? = null,
    onCopy: () -> Unit,
) {
    val colors = useQuietColors()
    val isUser = role == "user"
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(if (isUser) colors.primary else colors.card)
                .then(if (isUser) Modifier else Modifier.border(1.dp, colors.divider, RoundedCornerShape(16.dp)))
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            if (streaming) {
                Text("生成中…", style = MaterialTheme.typography.labelMedium, color = colors.secondaryText)
                Spacer(Modifier.height(4.dp))
            }
            if (isUser) {
                Text(content, style = MaterialTheme.typography.bodyLarge, color = Color.White)
            } else {
                MarkdownPreview(markdown = content, onWikiLink = { }, onAssetClick = { })
                if (!streaming && content.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        QTextButton(
                            text = "插入到光标",
                            onClick = onInsert,
                            enabled = canInsert,
                            icon = R.drawable.ic_qn_plus,
                            primary = true,
                        )
                        if (onReplaceCurrent != null) {
                            QTextButton(text = "整体替换", onClick = onReplaceCurrent, icon = R.drawable.ic_qn_note_replace)
                        }
                        if (onReplacePicked != null && pickedCount > 0) {
                            QTextButton(text = "分别替换所选（$pickedCount）", onClick = onReplacePicked, icon = R.drawable.ic_qn_note_replace)
                        }
                        QIconButton(
                            icon = R.drawable.ic_qn_copy,
                            contentDescription = "复制回答",
                            onClick = onCopy,
                            tint = colors.secondaryText,
                        )
                    }
                }
            }
        }
    }
}


// ---------------------------------------------------------------------------
// Comments / annotations
// ---------------------------------------------------------------------------

@Composable
fun CommentsDialog(
    doc: DocumentEntity,
    initialQuote: String,
    container: AppContainer,
    onDismiss: () -> Unit,
) {
    val colors = useQuietColors()
    val comments by container.repository.observeComments(doc.id)
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()
    var quote by remember { mutableStateOf(initialQuote) }
    var body by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<CommentEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<CommentEntity?>(null) }

    FullscreenPanel(
        title = "批注",
        subtitle = "${doc.title.ifBlank { "未命名文档" }} · ${comments.size} 条批注",
        onClose = onDismiss,
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "composer") {
                QCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("添加批注", style = MaterialTheme.typography.titleMedium, color = colors.text)
                        OutlinedTextField(
                            value = quote,
                            onValueChange = { quote = it },
                            label = { Text("引用文字（可选）") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                        )
                        OutlinedTextField(
                            value = body,
                            onValueChange = { body = it },
                            label = { Text("批注内容") },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 86.dp, max = 150.dp),
                            shape = RoundedCornerShape(10.dp),
                        )
                        if (!errorText.isNullOrBlank()) {
                            Text(errorText!!, color = colors.danger, style = MaterialTheme.typography.bodySmall)
                        }
                        QTextButton(
                            text = "添加批注",
                            onClick = {
                                val text = body.trim()
                                if (text.isEmpty()) return@QTextButton
                                scope.launch {
                                    runCatching {
                                        container.repository.addComment(doc.id, quote, text)
                                    }.onSuccess {
                                        body = ""
                                        errorText = null
                                    }.onFailure { errorText = it.message ?: "批注保存失败" }
                                }
                            },
                            enabled = body.isNotBlank(),
                            primary = true,
                            icon = R.drawable.ic_qn_plus,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            if (comments.isEmpty()) {
                item(key = "empty") {
                    Text(
                        "还没有批注。在编辑器里选中一段文字后打开批注，引用会自动带入。",
                        color = colors.secondaryText,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
            items(comments, key = { it.id }) { comment ->
                CommentCard(
                    comment = comment,
                    onEdit = { editing = comment },
                    onDelete = { deleteTarget = comment },
                )
            }
        }
    }

    editing?.let { comment ->
        CommentEditorDialog(
            comment = comment,
            onSave = { newQuote, newBody ->
                scope.launch {
                    runCatching { container.repository.updateComment(comment.id, newQuote, newBody) }
                        .onSuccess {
                            editing = null
                            errorText = null
                        }
                        .onFailure { errorText = it.message ?: "批注更新失败" }
                }
            },
            onDismiss = { editing = null },
        )
    }

    deleteTarget?.let { comment ->
        ConfirmDialog(
            title = "删除批注",
            message = "删除这条批注？此操作会立即保存。",
            confirmLabel = "删除",
            danger = true,
            onConfirm = {
                scope.launch {
                    runCatching { container.repository.deleteComment(comment.id) }
                        .onSuccess { deleteTarget = null }
                        .onFailure {
                            errorText = it.message ?: "删除批注失败"
                            deleteTarget = null
                        }
                }
            },
            onDismiss = { deleteTarget = null },
        )
    }
}

@Composable
private fun CommentCard(
    comment: CommentEntity,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = useQuietColors()
    QCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp) {
        Column {
            if (comment.quote.isNotBlank()) {
                Row(verticalAlignment = Alignment.Top) {
                    Box(
                        Modifier
                            .width(3.dp)
                            .heightIn(min = 30.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(colors.quoteBar),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        comment.quote,
                        style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                        color = colors.secondaryText,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    comment.body,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.text,
                    modifier = Modifier.weight(1f),
                )
                QIconButton(R.drawable.ic_qn_square_pen, "编辑批注", onEdit, tint = colors.secondaryText)
                QIconButton(R.drawable.ic_qn_bin, "删除批注", onDelete, tint = colors.danger)
            }
            Text(
                "创建于 ${formatDate(comment.createdAt, withTime = true)}",
                style = MaterialTheme.typography.labelMedium,
                color = colors.tertiaryText,
            )
        }
    }
}

@Composable
private fun CommentEditorDialog(
    comment: CommentEntity,
    onSave: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = useQuietColors()
    var quote by remember { mutableStateOf(comment.quote) }
    var body by remember { mutableStateOf(comment.body) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑批注", fontWeight = FontWeight.SemiBold) },
        text = {
            Column {
                OutlinedTextField(
                    value = quote,
                    onValueChange = { quote = it },
                    label = { Text("引用文字（可选）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    label = { Text("批注内容") },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 100.dp, max = 220.dp),
                    shape = RoundedCornerShape(10.dp),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(quote.trim(), body.trim())
                    onDismiss()
                },
                enabled = body.isNotBlank(),
            ) { Text("保存", color = colors.primary, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = colors.secondaryText) } },
    )
}

// ---------------------------------------------------------------------------
// Version history
// ---------------------------------------------------------------------------

@Composable
fun HistoryDialog(
    doc: DocumentEntity,
    viewModel: EditorViewModel,
    container: AppContainer,
    onDismiss: () -> Unit,
    onRestored: (DocumentEntity) -> Unit,
    onOpenDocument: (String) -> Unit,
) {
    val colors = useQuietColors()
    val versions by container.repository.observeVersions(doc.id)
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()
    var selectedId by remember { mutableStateOf<String?>(null) }
    val selected = versions.firstOrNull { it.id == selectedId }
    var confirmRestore by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    var renameTarget by remember { mutableStateOf<VersionEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<VersionEntity?>(null) }

    fun manualSave() {
        scope.launch {
            runCatching {
                viewModel.saveNow()
                container.repository.createVersion(doc.id, "手动保存")
            }.onSuccess { notice = "已保存当前版本" }
                .onFailure { notice = "保存失败：${it.message ?: "未知错误"}" }
        }
    }

    FullscreenPanel(
        title = if (selected != null) "版本预览" else "版本历史",
        subtitle = if (selected != null) {
            "${selected.title} · ${formatDate(selected.createdAt, withTime = true)}"
        } else {
            "${doc.title.ifBlank { "未命名文档" }} · ${versions.size} 个版本"
        },
        onClose = {
            if (selected != null) selectedId = null else onDismiss()
        },
        actions = {
            if (selected == null) {
                QIconButton(R.drawable.ic_qne_history, "立即保存版本", onClick = { manualSave() })
            }
        },
    ) {
        if (!notice.isNullOrBlank()) {
            Text(
                notice!!,
                color = colors.primary,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        if (selected == null) {
            if (versions.isEmpty()) {
                EmptyState(
                    icon = R.drawable.ic_qne_history,
                    title = "还没有历史版本",
                    description = "编辑文档时会自动每 5 分钟保留一个版本，每篇文档最多保留 30 个。你也可以立刻手动保存一个版本。",
                    actionLabel = "立即保存版本",
                    onAction = { manualSave() },
                    modifier = Modifier.fillMaxWidth().weight(1f),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item(key = "history-hint") {
                        QCard(modifier = Modifier.fillMaxWidth(), padding = 12.dp) {
                            Text(
                                "选择版本可只读预览、命名、恢复、另存为副本或删除。恢复前会自动保存当前内容。",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.secondaryText,
                            )
                        }
                    }
                    items(versions, key = { it.id }) { version ->
                        QCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { selectedId = version.id },
                            padding = 14.dp,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(colors.primarySoft),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    QIcon(R.drawable.ic_qne_history, contentDescription = null, tint = colors.primary, modifier = Modifier.size(20.dp))
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        version.title.ifBlank { "未命名文档" },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = colors.text,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        formatDate(version.createdAt, withTime = true) + " · " + version.label.ifBlank { "自动保存" },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.secondaryText,
                                    )
                                    val preview = MarkdownParser.excerpt(version.content, 80)
                                    if (preview.isNotBlank()) {
                                        Text(
                                            preview,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.tertiaryText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                QIconButton(
                                    icon = R.drawable.ic_qn_bin,
                                    contentDescription = "删除版本",
                                    onClick = { deleteTarget = version },
                                    tint = colors.danger,
                                )
                            }
                        }
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                QTextButton(
                    text = "恢复此版本",
                    onClick = { confirmRestore = true },
                    primary = true,
                    icon = R.drawable.ic_qn_restore,
                )
                QTextButton(
                    text = "另存为副本",
                    onClick = {
                        scope.launch {
                            runCatching {
                                viewModel.saveNow()
                                container.repository.saveVersionAsDocument(selected.id)
                            }.onSuccess { copy ->
                                if (copy != null) {
                                    onDismiss()
                                    onOpenDocument(copy.id)
                                } else notice = "无法创建副本"
                            }.onFailure { notice = "创建副本失败：${it.message ?: "未知错误"}" }
                        }
                    },
                    icon = R.drawable.ic_qn_copy,
                )
                QTextButton(
                    text = "重命名",
                    onClick = { renameTarget = selected },
                    icon = R.drawable.ic_qn_square_pen,
                )
                QTextButton(
                    text = "删除",
                    onClick = { deleteTarget = selected },
                    icon = R.drawable.ic_qn_bin,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Column(modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth().align(Alignment.TopCenter)) {
                    Text(
                        selected.title.ifBlank { "未命名文档" },
                        style = MaterialTheme.typography.headlineMedium,
                        color = colors.text,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(12.dp))
                    if (Crypto.isEncrypted(selected.content)) {
                        Text("此历史版本已加密，请先解锁文档后再查看。", color = colors.danger)
                    } else {
                        MarkdownPreview(markdown = selected.content)
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }

    if (confirmRestore && selected != null) {
        ConfirmDialog(
            title = "恢复历史版本",
            message = "将文档恢复为 ${formatDate(selected.createdAt, withTime = true)} 的版本？当前内容会先自动保存为一个新版本。",
            confirmLabel = "恢复",
            onConfirm = {
                val versionId = selected.id
                scope.launch {
                    runCatching { container.repository.restoreVersion(versionId) }
                        .onSuccess { restored ->
                            if (restored != null) {
                                viewModel.applyDocument(restored, force = true)
                                onDismiss()
                                onRestored(restored)
                            } else {
                                notice = "恢复失败：版本或文档不存在"
                            }
                        }
                        .onFailure { notice = "恢复失败：${it.message ?: "未知错误"}" }
                }
            },
            onDismiss = { confirmRestore = false },
        )
    }

    renameTarget?.let { version ->
        QInputDialogSimple(
            title = "命名版本",
            label = "版本名称",
            initial = version.label,
            confirmLabel = "保存",
            onConfirm = { value ->
                scope.launch {
                    runCatching { container.repository.renameVersion(version.id, value) }
                        .onSuccess {
                            notice = "已更新版本名称"
                            renameTarget = null
                        }
                        .onFailure {
                            notice = "重命名失败：${it.message ?: "未知错误"}"
                            renameTarget = null
                        }
                }
            },
            onDismiss = { renameTarget = null },
        )
    }

    deleteTarget?.let { version ->
        ConfirmDialog(
            title = "删除历史版本",
            message = "永久删除 ${formatDate(version.createdAt, withTime = true)} 的历史版本？此操作无法撤销。",
            confirmLabel = "删除",
            danger = true,
            onConfirm = {
                scope.launch {
                    runCatching { container.repository.deleteVersion(version.id) }
                        .onSuccess {
                            if (selectedId == version.id) selectedId = null
                            deleteTarget = null
                            notice = "已删除版本"
                        }
                        .onFailure {
                            notice = "删除失败：${it.message ?: "未知错误"}"
                            deleteTarget = null
                        }
                }
            },
            onDismiss = { deleteTarget = null },
        )
    }
}

@Composable
fun QInputDialogSimple(
    title: String,
    label: String,
    initial: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = useQuietColors()
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.SemiBold) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(value.trim())
                    onDismiss()
                },
                enabled = value.isNotBlank(),
            ) { Text(confirmLabel, color = colors.primary, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = colors.secondaryText) } },
    )
}

// ---------------------------------------------------------------------------
// Document info, outline, bookmark, rating, split and template pickers
// ---------------------------------------------------------------------------

@Composable
fun DocInfoDialog(
    doc: DocumentEntity,
    folders: List<FolderEntity>,
    onDismiss: () -> Unit,
) {
    val colors = useQuietColors()
    val clipboard = LocalClipboardManager.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("文档信息", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                InfoRow("标题", doc.title.ifBlank { "未命名文档" })
                InfoRow("类型", docKindLabel(doc.kind))
                InfoRow("位置", folderPath(folders, doc.folderId).joinToString(" / ") { it.name }.ifBlank { "根目录" })
                if (doc.parentId != null) InfoRow("父文档", "有（子文档）")
                InfoRow("创建时间", formatDate(doc.createdAt, withTime = true))
                InfoRow("最近更新", formatDate(doc.updatedAt, withTime = true))
                InfoRow("最近打开", doc.lastOpenedAt.takeIf { it > 0 }?.let { formatDate(it, withTime = true) } ?: "尚未记录")
                if (doc.kind == DocKind.DOC || doc.kind == DocKind.MARKDOWN) {
                    InfoRow("字数", "${doc.wordCount}")
                }
                InfoRow("评分", if (doc.rating > 0) "★".repeat(doc.rating) else "未评分")
                InfoRow("状态", listOfNotNull(
                    if (doc.favorite) "已收藏" else null,
                    if (doc.pinned) "已置顶" else null,
                    if (doc.encrypted) "已加密" else null,
                ).joinToString("、").ifBlank { "普通" })
                InfoRow("文档 ID", doc.id)
                Spacer(Modifier.height(6.dp))
                QTextButton(
                    text = "复制文档 ID",
                    onClick = { clipboard.setText(AnnotatedString(doc.id)) },
                    icon = R.drawable.ic_qn_copy,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭", color = colors.primary) } },
    )
}

@Composable
fun OutlineDialog(
    doc: DocumentEntity,
    onJump: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = useQuietColors()
    val headings = remember(doc.content) {
        MarkdownParser.parseBlocks(doc.content).filterIsInstance<MdBlock.Heading>()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("目录", fontWeight = FontWeight.SemiBold) },
        text = {
            if (headings.isEmpty()) {
                Text("这篇文档还没有标题。用 # 创建标题后即可在这里快速跳转。", color = colors.secondaryText)
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                    items(headings, key = { "${it.line}-${it.level}-${it.text}" }) { heading ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    onJump(heading.line)
                                    onDismiss()
                                }
                                .padding(start = ((heading.level - 1) * 14).coerceAtMost(56).dp, end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "H${heading.level}",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.primary,
                                modifier = Modifier.width(34.dp),
                            )
                            Text(
                                MarkdownParser.inlinePlain(heading.text),
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.text,
                                fontWeight = if (heading.level <= 2) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭", color = colors.primary) } },
    )
}

@Composable
fun BookmarkDialog(
    onInsert: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = useQuietColors()
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<BookmarkInfo?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("插入网页书签", fontWeight = FontWeight.SemiBold) },
        text = {
            Column {
                Text(
                    "输入网址后抓取页面标题与描述；只在点击抓取时访问网络。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.secondaryText,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = url,
                    onValueChange = {
                        url = it
                        info = null
                        error = null
                    },
                    label = { Text("网址") },
                    placeholder = { Text("https://example.com") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                )
                Spacer(Modifier.height(8.dp))
                QTextButton(
                    text = if (loading) "正在抓取…" else "抓取网页信息",
                    onClick = {
                        if (url.isBlank() || loading) return@QTextButton
                        loading = true
                        error = null
                        info = null
                        scope.launch {
                            runCatching { BookmarkFetcher.fetch(url) }
                                .onSuccess { info = it }
                                .onFailure { error = it.message ?: "抓取失败" }
                            loading = false
                        }
                    },
                    enabled = url.isNotBlank() && !loading,
                    icon = R.drawable.ic_qne_link,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!error.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text("抓取失败：$error。仍可插入普通链接。", style = MaterialTheme.typography.bodySmall, color = colors.danger)
                }
                info?.let { bookmark ->
                    Spacer(Modifier.height(8.dp))
                    QCard(modifier = Modifier.fillMaxWidth(), padding = 10.dp) {
                        Column {
                            Text(bookmark.title, style = MaterialTheme.typography.titleMedium, color = colors.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (bookmark.description.isNotBlank()) {
                                Spacer(Modifier.height(3.dp))
                                Text(bookmark.description, style = MaterialTheme.typography.bodySmall, color = colors.secondaryText, maxLines = 4, overflow = TextOverflow.Ellipsis)
                            }
                            Spacer(Modifier.height(3.dp))
                            Text(bookmark.url, style = MaterialTheme.typography.labelMedium, color = colors.tertiaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val bookmark = info
                    val markdown = if (bookmark != null) {
                        buildString {
                            append("[${bookmark.title}](${bookmark.url})")
                            if (bookmark.description.isNotBlank()) {
                                append("\n> ")
                                append(bookmark.description.replace("\n", " "))
                            }
                        }
                    } else {
                        val clean = url.trim()
                        "[$clean]($clean)"
                    }
                    onInsert(markdown)
                    onDismiss()
                },
                enabled = info != null || (url.isNotBlank() && error != null),
            ) { Text("插入书签", color = colors.primary, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = colors.secondaryText) } },
    )
}

@Composable
fun RatingPickerDialog(
    current: Int,
    onSave: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = useQuietColors()
    var rating by remember { mutableStateOf(current.coerceIn(0, 5)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("文档评分", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                RatingStars(rating = rating, onRatingChange = { rating = it }, size = 30.dp)
                Spacer(Modifier.height(8.dp))
                Text(
                    if (rating == 0) "未评分（再次点击同一颗星可清除）" else "${rating} 星（再次点击同一颗星可清除）",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.secondaryText,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(rating)
                onDismiss()
            }) { Text("保存", color = colors.primary, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = colors.secondaryText) } },
    )
}

@Composable
fun SplitPickerDialog(
    documents: List<DocumentEntity>,
    excludeId: String,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = useQuietColors()
    var query by remember { mutableStateOf("") }
    val eligible = documents.filter { doc ->
        doc.id != excludeId && doc.deletedAt == null && !doc.encrypted &&
            (doc.kind == DocKind.DOC || doc.kind == DocKind.MARKDOWN) &&
            (query.isBlank() || doc.title.contains(query, ignoreCase = true))
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("分屏编辑：选择另一篇文档", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("筛选文档") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                )
                Spacer(Modifier.height(8.dp))
                if (eligible.isEmpty()) {
                    Text("没有可并排编辑的其他文本文档。", color = colors.secondaryText, style = MaterialTheme.typography.bodyMedium)
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp)) {
                        items(eligible, key = { it.id }) { doc ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        onPick(doc.id)
                                        onDismiss()
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(colors.primarySoft),
                                    contentAlignment = Alignment.Center,
                                ) { Text(docIcon(doc).take(2), fontSize = 18.sp) }
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(doc.title.ifBlank { "未命名文档" }, style = MaterialTheme.typography.bodyLarge, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(relativeTime(doc.updatedAt), style = MaterialTheme.typography.bodySmall, color = colors.secondaryText)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = colors.secondaryText) } },
    )
}

@Composable
fun TemplatePickerDialog(
    templates: List<TemplateEntity>,
    onPick: (TemplateEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = useQuietColors()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("在光标处插入模板", fontWeight = FontWeight.SemiBold) },
        text = {
            if (templates.isEmpty()) {
                Text("还没有模板，请到侧栏的「模板」页面创建。", color = colors.secondaryText)
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp)) {
                    items(templates, key = { it.id }) { template ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    onPick(template)
                                    onDismiss()
                                }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                        ) {
                            Text(template.name, style = MaterialTheme.typography.titleMedium, color = colors.text)
                            Text(
                                template.content.take(90).replace("\n", " "),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.secondaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = colors.secondaryText) } },
    )
}
