package com.quietnext.android.ui

import com.quietnext.android.R

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quietnext.android.core.ColorSwatch
import com.quietnext.android.core.QTextButton
import com.quietnext.android.data.MoveTarget
import com.quietnext.android.core.useQuietColors
import com.quietnext.android.data.DocumentEntity
import com.quietnext.android.data.FolderEntity

data class MoveOption(
    val folderId: String?,
    val parentDocumentId: String?,
    val label: String,
    val depth: Int,
    val isFolder: Boolean,
)

fun buildMoveOptions(
    folders: List<FolderEntity>,
    documents: List<DocumentEntity>,
    excludeFolderId: String? = null,
    excludeDocumentId: String? = null,
): List<MoveOption> {
    val result = mutableListOf<MoveOption>()
    val excludedFolders = mutableSetOf<String>()
    if (excludeFolderId != null) {
        val childrenByParent = folders.groupBy { it.parentId }
        val queue = ArrayDeque<String>()
        queue.add(excludeFolderId)
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            if (!excludedFolders.add(current)) continue
            childrenByParent[current].orEmpty().forEach { queue.add(it.id) }
        }
    }
    fun addFolders(parentId: String?, depth: Int) {
        folders.filter { it.parentId == parentId }.sortedWith(compareBy<FolderEntity> { it.sortOrder }.thenBy { it.name })
            .forEach { folder ->
                if (folder.id in excludedFolders) return@forEach
                result.add(MoveOption(folder.id, null, folder.name, depth, true))
                addFolders(folder.id, depth + 1)
            }
    }
    result.add(MoveOption(null, null, "根目录", 0, true))
    addFolders(null, 1)
    if (excludeDocumentId != null) {
        val active = documents.filter { it.id != excludeDocumentId && it.deletedAt == null }
        val excludedDocs = mutableSetOf<String>()
        val queue = ArrayDeque<String>()
        queue.add(excludeDocumentId)
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            if (!excludedDocs.add(current)) continue
            active.filter { it.parentId == current }.forEach { queue.add(it.id) }
        }
        active.filter { it.id !in excludedDocs }.sortedBy { it.title.lowercase() }.forEach { doc ->
            result.add(MoveOption(doc.folderId, doc.id, doc.title.ifBlank { "未命名文档" }, 1, false))
        }
    }
    return result
}

@Composable
fun MoveTargetDialog(
    title: String,
    options: List<MoveOption>,
    recent: List<MoveTarget> = emptyList(),
    onSelect: (MoveOption) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = useQuietColors()
    val recentOptions = recent.mapNotNull { r ->
        val option = options.firstOrNull { it.folderId == r.folderId && it.parentDocumentId == r.parentDocumentId }
            ?: options.firstOrNull { r.folderId != null && r.parentDocumentId == null && it.folderId == r.folderId && it.parentDocumentId == null }
            ?: options.firstOrNull { r.folderId == null && r.parentDocumentId == null && it.folderId == null && it.parentDocumentId == null }
        option?.let { it to r.label.ifBlank { it.label } }
    }.distinctBy { it.first.folderId to it.first.parentDocumentId }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.SemiBold) },
        text = {
            LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                if (recentOptions.isNotEmpty()) {
                    item(key = "recent-title") {
                        Text(
                            "最近目标",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.secondaryText,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                    }
                    items(recentOptions.size, key = { "recent:$it" }) { index ->
                        val (option, label) = recentOptions[index]
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                .background(colors.primarySoft)
                                .clickable {
                                    onSelect(option)
                                    onDismiss()
                                }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            QIcon(
                                icon = if (option.isFolder) R.drawable.ic_qn_folder else R.drawable.ic_qn_file_text,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.size(10.dp))
                            Text(
                                if (option.folderId == null && option.parentDocumentId == null) "主页" else label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    item(key = "recent-divider") {
                        Text("全部目标", style = MaterialTheme.typography.labelMedium, color = colors.secondaryText, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
                    }
                }
                items(options) { option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                onSelect(option)
                                onDismiss()
                            }
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Spacer(Modifier.size((option.depth * 14).dp))
                        QIcon(
                            icon = if (option.isFolder) R.drawable.ic_qn_folder else R.drawable.ic_qn_file_text,
                            contentDescription = null,
                            tint = if (option.isFolder) colors.warning else colors.tertiaryText,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.size(10.dp))
                        Text(
                            text = if (option.isFolder) option.label else "作为「${option.label}」的子文档",
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
fun PasswordDialog(
    title: String,
    description: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    initialPassword: String = "",
    requireConfirmation: Boolean = false,
    errorText: String? = null,
    loading: Boolean = false,
) {
    val colors = useQuietColors()
    var password by remember { mutableStateOf(initialPassword) }
    var confirm by remember { mutableStateOf(initialPassword) }
    val mismatch = requireConfirmation && confirm.isNotEmpty() && password != confirm
    AlertDialog(
        onDismissRequest = { if (!loading) onDismiss() },
        title = { Text(title, fontWeight = FontWeight.SemiBold) },
        text = {
            Column {
                Text(description, style = MaterialTheme.typography.bodySmall, color = colors.secondaryText)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("密码") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    enabled = !loading,
                )
                if (requireConfirmation) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = confirm,
                        onValueChange = { confirm = it },
                        label = { Text("再次输入密码") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        enabled = !loading,
                        isError = mismatch,
                    )
                    if (mismatch) {
                        Text("两次输入的密码不一致", color = colors.danger, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (!errorText.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(errorText, color = colors.danger, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(password) },
                enabled = !loading && password.isNotEmpty() && (!requireConfirmation || password == confirm),
            ) { Text(if (loading) "处理中…" else confirmLabel, color = colors.primary, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !loading) { Text("取消", color = colors.secondaryText) }
        },
    )
}

private val iconChoices = listOf(
    "", "📄", "📝", "📚", "📌", "✅", "💡", "🔍", "🗂️", "📅", "✏️", "🎨",
    "🧠", "🌟", "🔥", "🎯", "💼", "🏠", "🌿", "☕", "🎵", "🧪", "🧩", "🔒",
)

private val emojiChoices = iconChoices.filter { it.isNotBlank() }

@Composable
fun IconCoverDialog(
    doc: DocumentEntity,
    onSave: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = useQuietColors()
    var icon by remember { mutableStateOf(doc.icon) }
    var cover by remember { mutableStateOf(doc.cover) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("图标与封面", fontWeight = FontWeight.SemiBold) },
        text = {
            Column {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(88.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            coverBrush(colors, cover)
                                ?: Brush.linearGradient(listOf(colors.tableHeader, colors.tableHeader)),
                        )
                        .padding(14.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(icon.ifBlank { docDefaultIcon(doc.kind) }, style = MaterialTheme.typography.headlineMedium)
                        Spacer(Modifier.size(10.dp))
                        Text(doc.title.ifBlank { "未命名文档" }, style = MaterialTheme.typography.titleMedium, color = colors.text)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("封面", style = MaterialTheme.typography.labelLarge, color = colors.secondaryText)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf("").plus(coverNames().filter { it.isNotBlank() }).forEach { name ->
                        Box(
                            modifier = Modifier.size(52.dp).clickable { cover = name },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (name.isBlank()) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(colors.tableHeader)
                                        .then(
                                            if (cover.isBlank()) Modifier.background(colors.primary.copy(alpha = 0.18f)) else Modifier,
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) { Text("无", style = MaterialTheme.typography.labelMedium, color = colors.secondaryText) }
                            } else {
                                ColorSwatch(
                                    color = coverSwatchColor(name, colors),
                                    selected = cover == name,
                                    onClick = { cover = name },
                                    label = coverColorLabel(name),
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("文档图标", style = MaterialTheme.typography.labelLarge, color = colors.secondaryText)
                Spacer(Modifier.height(4.dp))
                Column {
                    iconChoices.chunked(6).forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            rowItems.forEach { choice ->
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (icon == choice) colors.primarySoft else Color.Transparent)
                                        .clickable { icon = choice },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = choice.ifBlank { "–" },
                                        fontSize = if (choice.isBlank()) 14.sp else 20.sp,
                                        color = if (icon == choice) colors.primary else colors.text,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(icon, cover)
                onDismiss()
            }) { Text("保存", color = colors.primary, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = colors.secondaryText) } },
    )
}

@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    danger: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = useQuietColors()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.SemiBold) },
        text = { Text(message, color = colors.secondaryText) },
        confirmButton = {
            TextButton(onClick = {
                onConfirm()
                onDismiss()
            }) { Text(confirmLabel, color = if (danger) colors.danger else colors.primary, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = colors.secondaryText) } },
    )
}
