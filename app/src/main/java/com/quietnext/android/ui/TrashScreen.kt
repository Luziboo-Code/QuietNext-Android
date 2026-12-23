package com.quietnext.android.ui

import com.quietnext.android.R

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quietnext.android.AppContainer
import com.quietnext.android.core.EmptyState
import com.quietnext.android.core.QCard
import com.quietnext.android.core.QIconButton
import com.quietnext.android.core.useQuietColors
import com.quietnext.android.data.DocumentEntity
import kotlinx.coroutines.launch

@Composable
fun TrashScreen(container: AppContainer, onBack: () -> Unit) {
    val trash by container.repository.trashDocuments.collectAsStateWithLifecycle(initialValue = emptyList())
    val colors = useQuietColors()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var deleteTarget by remember { mutableStateOf<DocumentEntity?>(null) }
    var emptyConfirm by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize().background(colors.page)) {
        Column(modifier = Modifier.fillMaxSize()) {
            AppTopBar(
                title = "回收站",
                subtitle = "共 ${trash.size} 项",
                onBack = onBack,
                actions = {
                    if (trash.isNotEmpty()) {
                        QIconButton(
                            icon = R.drawable.ic_qn_bin,
                            contentDescription = "清空回收站",
                            onClick = { emptyConfirm = true },
                            tint = colors.danger,
                        )
                    }
                },
            )
            if (trash.isEmpty()) {
                EmptyState(
                    icon = R.drawable.ic_qn_bin,
                    title = "回收站是空的",
                    description = "移入回收站的文档会保留在这里，直到你恢复或永久删除它们。",
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f).navigationBarsPadding(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(trash, key = { it.id }) { doc ->
                        QCard(modifier = Modifier.fillMaxWidth(), padding = 12.dp) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(colors.tableHeader),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (doc.encrypted) QIcon(R.drawable.ic_qn_bin, contentDescription = null, tint = colors.warning)
                                    else Text(docIcon(doc).take(2), fontSize = 20.sp)
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = doc.title.ifBlank { "未命名文档" },
                                            style = MaterialTheme.typography.titleMedium,
                                            color = colors.text,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        if (doc.encrypted) {
                                            Spacer(Modifier.width(4.dp))
                                            Text("🔒", fontSize = 12.sp)
                                        }
                                    }
                                    Text(
                                        text = docKindLabel(doc.kind) + " · 删除于 " + relativeTime(doc.deletedAt ?: doc.updatedAt),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.secondaryText,
                                        maxLines = 1,
                                    )
                                    val excerpt = cardExcerpt(doc)
                                    if (excerpt.isNotBlank()) {
                                        Text(
                                            text = excerpt,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.tertiaryText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                QIconButton(
                                    icon = R.drawable.ic_qn_restore,
                                    contentDescription = "恢复文档",
                                    onClick = {
                                        scope.launch {
                                            runCatching { container.repository.restoreDocument(doc.id) }
                                                .onSuccess { snackbar.showSnackbar("已恢复「${doc.title.ifBlank { "未命名文档" }}」") }
                                                .onFailure { snackbar.showSnackbar("恢复失败：${it.message ?: "未知错误"}") }
                                        }
                                    },
                                )
                                QIconButton(
                                    icon = R.drawable.ic_qn_bin,
                                    contentDescription = "永久删除",
                                    onClick = { deleteTarget = doc },
                                    tint = colors.danger,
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

    deleteTarget?.let { doc ->
        ConfirmDialog(
            title = "永久删除",
            message = "永久删除「${doc.title.ifBlank { "未命名文档" }}」及其评论、历史版本？此操作无法撤销。",
            confirmLabel = "永久删除",
            danger = true,
            onConfirm = {
                scope.launch {
                    runCatching { container.repository.permanentlyDeleteDocument(doc.id) }
                        .onSuccess { snackbar.showSnackbar("已永久删除") }
                        .onFailure { snackbar.showSnackbar("删除失败：${it.message ?: "未知错误"}") }
                }
            },
            onDismiss = { deleteTarget = null },
        )
    }

    if (emptyConfirm) {
        ConfirmDialog(
            title = "清空回收站",
            message = "永久删除回收站中的所有文档、评论与历史版本？此操作无法撤销。",
            confirmLabel = "清空",
            danger = true,
            onConfirm = {
                scope.launch {
                    runCatching { container.repository.emptyTrash() }
                        .onSuccess { snackbar.showSnackbar("回收站已清空") }
                        .onFailure { snackbar.showSnackbar("清空失败：${it.message ?: "未知错误"}") }
                }
            },
            onDismiss = { emptyConfirm = false },
        )
    }
}
