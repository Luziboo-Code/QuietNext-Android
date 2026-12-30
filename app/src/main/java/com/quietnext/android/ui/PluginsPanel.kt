package com.quietnext.android.ui

import com.quietnext.android.R

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quietnext.android.AppContainer
import com.quietnext.android.core.QTextButton
import com.quietnext.android.core.useQuietColors
import com.quietnext.android.data.DocKind
import com.quietnext.android.data.DocumentEntity
import com.quietnext.android.data.Plugins
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PluginsPanel(
    container: AppContainer,
    onMessage: (String) -> Unit,
    onOpenDocument: ((DocumentEntity) -> Unit)? = null,
) {
    val colors = useQuietColors()
    val scope = rememberCoroutineScope()
    val settings by container.settingsStore.settings.collectAsStateWithLifecycle()
    val plugin = Plugins.all.first()
    val enabled = Plugins.enabled(settings, plugin.id)
    var url by remember { mutableStateOf("") }
    var cookie by remember { mutableStateOf(settings.biliCookie) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var messageError by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            QIcon(R.drawable.ic_qn_subtitle, contentDescription = null, tint = colors.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(plugin.name, style = MaterialTheme.typography.bodyLarge, color = colors.text, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Checkbox(
                checked = enabled,
                onCheckedChange = { checked ->
                    container.settingsStore.update { current ->
                        current.copy(
                            pluginsOff = if (checked) current.pluginsOff - plugin.id else current.pluginsOff + plugin.id,
                        )
                    }
                },
            )
        }
        if (!enabled) {
            Text("插件已关闭，开启后可使用。", style = MaterialTheme.typography.bodySmall, color = colors.secondaryText)
        } else {
            Text(
                "B 站字幕设置",
                style = MaterialTheme.typography.labelLarge,
                color = colors.secondaryText,
            )
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text("视频链接（支持 b23.tv 短链、BV 号或 av 号）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
            )
            OutlinedTextField(
                value = cookie,
                onValueChange = {
                    cookie = it
                    container.settingsStore.update { current -> current.copy(biliCookie = it.trim()) }
                },
                label = { Text("Cookie（SESSDATA，仅保存在本机）— B 站字幕需登录后才有，填一次即可") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QTextButton(
                    text = if (busy) "正在提取…" else "提取字幕并新建文档",
                    onClick = {
                        if (busy) return@QTextButton
                        if (url.trim().isEmpty()) {
                            message = "请先粘贴 B 站视频链接"
                            messageError = true
                            return@QTextButton
                        }
                        busy = true
                        message = "正在提取字幕…"
                        messageError = false
                        container.settingsStore.update { it.copy(biliCookie = cookie.trim()) }
                        scope.launch {
                            runCatching {
                                val pair = withContext(Dispatchers.IO) { Plugins.fetch(url.trim(), cookie.trim()) }
                                val title = pair.first.ifBlank { "B站视频字幕" }
                                val doc = container.repository.createDocument(
                                    kind = DocKind.DOC,
                                    title = title,
                                    content = pair.second,
                                )
                                url = ""
                                doc
                            }.onSuccess { doc ->
                                message = "已新建文档「${doc.title}」"
                                messageError = false
                                onMessage(message!!)
                                onOpenDocument?.invoke(doc)
                            }.onFailure {
                                message = it.message ?: "字幕提取失败"
                                messageError = true
                            }
                            busy = false
                        }
                    },
                    primary = true,
                    enabled = !busy,
                )
                message?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (messageError) colors.danger else colors.secondaryText,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Text(
                "字幕会写入一篇新的 Markdown 文档，不额外联网保存其他内容。Cookie 通过 Android Keystore 加密保存在本机。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.tertiaryText,
            )
        }
    }
}

@Composable
fun PluginsDialog(
    container: AppContainer,
    onDismiss: () -> Unit,
    onOpenDocument: ((DocumentEntity) -> Unit)? = null,
) {
    val colors = useQuietColors()
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(modifier = Modifier.fillMaxSize().imePadding().padding(16.dp), contentAlignment = Alignment.Center) {
            Surface(
                modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth().heightIn(max = 700.dp),
                shape = RoundedCornerShape(20.dp),
                color = colors.card,
            ) {
                Column(modifier = Modifier.padding(18.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("插件", style = MaterialTheme.typography.titleLarge, color = colors.text, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        QTextButton(text = "关闭", onClick = onDismiss)
                    }
                    PluginsPanel(container = container, onMessage = { }, onOpenDocument = onOpenDocument)
                }
            }
        }
    }
}
