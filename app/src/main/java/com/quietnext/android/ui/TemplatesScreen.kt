package com.quietnext.android.ui

import com.quietnext.android.R

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quietnext.android.AppContainer
import com.quietnext.android.core.EmptyState
import com.quietnext.android.core.QCard
import com.quietnext.android.core.QIconButton
import com.quietnext.android.core.QTextButton
import com.quietnext.android.core.useQuietColors
import com.quietnext.android.data.DocKind
import com.quietnext.android.data.TemplateEntity
import kotlinx.coroutines.launch

@Composable
fun TemplatesScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenDocument: (String) -> Unit,
) {
    val templates by container.repository.templates.collectAsStateWithLifecycle(initialValue = emptyList())
    val colors = useQuietColors()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val clipboard = LocalClipboardManager.current
    var editorTarget by remember { mutableStateOf<TemplateEntity?>(null) }
    var showNewEditor by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<TemplateEntity?>(null) }

    Box(modifier = Modifier.fillMaxSize().background(colors.page)) {
        Column(modifier = Modifier.fillMaxSize()) {
            AppTopBar(
                title = "模板",
                subtitle = "常用 Markdown 结构，一键插入到新文档",
                onBack = onBack,
                actions = {
                    QIconButton(
                        icon = R.drawable.ic_qn_plus,
                        contentDescription = "新建模板",
                        onClick = { showNewEditor = true },
                    )
                },
            )
            if (templates.isEmpty()) {
                EmptyState(
                    icon = R.drawable.ic_qn_square_pen,
                    title = "还没有模板",
                    description = "创建会议纪要、每周回顾或阅读笔记模板，之后就可以从主页的「从模板创建」快速开始。",
                    actionLabel = "新建模板",
                    onAction = { showNewEditor = true },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f).navigationBarsPadding(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item(key = "placeholder-hint") {
                        QCard(modifier = Modifier.fillMaxWidth(), padding = 12.dp) {
                            Text(
                                text = "可用占位符：{{date}}、{{time}}、{{weekday}}、{{title}}、{{clipboard}}。使用模板时会自动替换。",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.secondaryText,
                            )
                        }
                    }
                    items(templates, key = { it.id }) { template ->
                        QCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp) {
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            template.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = colors.text,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            "更新于 ${relativeTime(template.updatedAt)}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = colors.tertiaryText,
                                        )
                                    }
                                    QIconButton(
                                        icon = R.drawable.ic_qn_square_pen,
                                        contentDescription = "编辑模板",
                                        onClick = { editorTarget = template },
                                        tint = colors.secondaryText,
                                    )
                                    QIconButton(
                                        icon = R.drawable.ic_qn_bin,
                                        contentDescription = "删除模板",
                                        onClick = { deleteTarget = template },
                                        tint = colors.danger,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 140.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(colors.codeBg)
                                        .border(1.dp, colors.codeBorder, RoundedCornerShape(10.dp))
                                        .padding(10.dp),
                                ) {
                                    Text(
                                        text = template.content,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
                                        color = colors.secondaryText,
                                        maxLines = 5,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(Modifier.height(10.dp))
                                QTextButton(
                                    text = "使用模板新建文档",
                                    onClick = {
                                        scope.launch {
                                            runCatching {
                                                val title = template.name
                                                val content = container.repository.fillTemplate(
                                                    template.content,
                                                    title,
                                                    clipboard.getText()?.text.orEmpty(),
                                                )
                                                container.repository.createDocument(
                                                    kind = DocKind.DOC,
                                                    folderId = null,
                                                    parentId = null,
                                                    title = title,
                                                    content = content,
                                                )
                                            }.onSuccess { doc ->
                                                onOpenDocument(doc.id)
                                            }.onFailure {
                                                snackbar.showSnackbar("创建失败：${it.message ?: "未知错误"}")
                                            }
                                        }
                                    },
                                    primary = true,
                                    icon = R.drawable.ic_qne_circle_play,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }
        }
        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp).navigationBarsPadding(),
        )
    }

    if (showNewEditor) {
        TemplateEditorDialog(
            initial = null,
            onSave = { name, content ->
                scope.launch {
                    runCatching { container.repository.saveTemplate(null, name, content) }
                        .onSuccess { snackbar.showSnackbar("已创建模板「${it.name}」") }
                        .onFailure { snackbar.showSnackbar("保存失败：${it.message ?: "未知错误"}") }
                }
            },
            onDismiss = { showNewEditor = false },
        )
    }

    editorTarget?.let { template ->
        TemplateEditorDialog(
            initial = template,
            onSave = { name, content ->
                scope.launch {
                    runCatching { container.repository.saveTemplate(template.id, name, content) }
                        .onSuccess { snackbar.showSnackbar("已更新模板") }
                        .onFailure { snackbar.showSnackbar("保存失败：${it.message ?: "未知错误"}") }
                }
            },
            onDismiss = { editorTarget = null },
        )
    }

    deleteTarget?.let { template ->
        ConfirmDialog(
            title = "删除模板",
            message = "删除模板「${template.name}」？已创建的文档不受影响。",
            confirmLabel = "删除",
            danger = true,
            onConfirm = {
                scope.launch {
                    runCatching { container.repository.deleteTemplate(template.id) }
                        .onSuccess { snackbar.showSnackbar("已删除模板") }
                        .onFailure { snackbar.showSnackbar("删除失败：${it.message ?: "未知错误"}") }
                }
            },
            onDismiss = { deleteTarget = null },
        )
    }
}

@Composable
private fun TemplateEditorDialog(
    initial: TemplateEntity?,
    onSave: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var content by remember { mutableStateOf(initial?.content.orEmpty()) }
    val colors = useQuietColors()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "新建模板" else "编辑模板", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("模板名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("Markdown 内容") },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 320.dp),
                    shape = RoundedCornerShape(10.dp),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "支持占位符 {{date}}、{{time}}、{{weekday}}、{{title}}、{{clipboard}}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.secondaryText,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(name.trim(), content)
                    onDismiss()
                },
                enabled = name.isNotBlank() && content.isNotBlank(),
            ) { Text("保存", color = colors.primary, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = colors.secondaryText) } },
    )
}
