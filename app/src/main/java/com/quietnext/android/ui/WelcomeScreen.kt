package com.quietnext.android.ui

import com.quietnext.android.R

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quietnext.android.AppContainer
import com.quietnext.android.core.QCard
import com.quietnext.android.core.QTextButton
import com.quietnext.android.core.useQuietColors
import kotlinx.coroutines.launch

@Composable
fun WelcomeScreen(container: AppContainer, onDone: () -> Unit) {
    val settings by container.settingsStore.settings.collectAsStateWithLifecycle()
    val colors = useQuietColors()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            busy = true
            message = null
            scope.launch {
                runCatching { container.repository.importBackupFromUri(uri) }
                    .onSuccess { count ->
                        busy = false
                        message = "已恢复 $count 篇文档。"
                    }
                    .onFailure {
                        busy = false
                        message = "恢复失败：${it.message ?: "文件格式不正确"}"
                    }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(colors.sidebarTop, colors.page, colors.sidebarBottom),
                ),
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(24.dp))
            Box(
                modifier = Modifier.size(88.dp).clip(RoundedCornerShape(24.dp)).background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                androidx.compose.foundation.Image(
                    painter = androidx.compose.ui.res.painterResource(R.drawable.ic_app_logo),
                    contentDescription = "QuietNext",
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Spacer(Modifier.height(18.dp))
            Text("QuietNext", style = MaterialTheme.typography.displaySmall, color = colors.text, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                text = "本地优先的多维笔记与知识库",
                style = MaterialTheme.typography.titleMedium,
                color = colors.secondaryText,
            )
            Spacer(Modifier.height(28.dp))
            QCard(modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(), padding = 18.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    WelcomeFeature(
                        icon = R.drawable.ic_qn_cloud_sync,
                        title = "所有内容留在本机",
                        text = "富文本与 Markdown 文档、多维表格、画板、日历、版本历史与附件都保存在设备上，离线也能使用。",
                    )
                    WelcomeFeature(
                        icon = R.drawable.ic_qne_table,
                        title = "不止是文字",
                        text = "多维表格支持表格 / 看板 / 画廊 / 时间轴；画板兼容 .excalidraw；文档内支持代码、公式、表格与图片。",
                    )
                    WelcomeFeature(
                        icon = R.drawable.ic_qn_ft_lock,
                        title = "由你掌控隐私",
                        text = "AES-256-GCM 文档与文件夹加密；可选 WebDAV / S3 双向同步；没有账号、遥测或广告。",
                    )
                    WelcomeFeature(
                        icon = R.drawable.ic_qn_ai,
                        title = "可选的 AI 助手",
                        text = "在设置中填入自己的 OpenAI 兼容接口，可润色、改写、续写，并把回答插入光标处。",
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            QCard(modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(), padding = 16.dp) {
                Column {
                    Text("界面语言", style = MaterialTheme.typography.labelLarge, color = colors.secondaryText)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "当前版本提供简体中文界面。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.text,
                    )
                    Spacer(Modifier.height(14.dp))
                    Text("外观", style = MaterialTheme.typography.labelLarge, color = colors.secondaryText)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChoiceChip("跟随系统", settings.themeMode == "system") {
                            container.settingsStore.update { it.copy(themeMode = "system") }
                        }
                        ChoiceChip("浅色", settings.themeMode == "light") {
                            container.settingsStore.update { it.copy(themeMode = "light") }
                        }
                        ChoiceChip("深色", settings.themeMode == "dark") {
                            container.settingsStore.update { it.copy(themeMode = "dark") }
                        }
                    }
                }
            }
            Spacer(Modifier.height(22.dp))
            if (!message.isNullOrBlank()) {
                Text(
                    message!!,
                    color = if (message!!.startsWith("恢复失败")) colors.danger else colors.success,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(bottom = 10.dp),
                )
            }
            QTextButton(
                text = if (busy) "正在恢复…" else "开始使用",
                onClick = {
                    container.settingsStore.update { it.copy(welcomeSeen = true) }
                    onDone()
                },
                enabled = !busy,
                primary = true,
                modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            QTextButton(
                text = "从备份恢复资料库",
                onClick = { importLauncher.launch(arrayOf("*/*")) },
                enabled = !busy,
                icon = R.drawable.ic_qn_import,
                modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
            )
            Spacer(Modifier.height(20.dp))
            Text(
                "继续即表示你了解：卸载应用会删除应用私有数据，请定期在设置中导出备份。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.tertiaryText,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 460.dp),
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun WelcomeFeature(icon: Int, title: String, text: String) {
    val colors = useQuietColors()
    Row(verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(colors.primarySoft),
            contentAlignment = Alignment.Center,
        ) {
            QIcon(icon, contentDescription = null, tint = colors.primary, modifier = Modifier.size(21.dp))
        }
        Spacer(Modifier.size(12.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium, color = colors.text)
            Spacer(Modifier.height(2.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = colors.secondaryText)
        }
    }
}

@Composable
fun ChoiceChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val colors = useQuietColors()
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) colors.primarySoft else colors.card)
            .border(1.dp, if (selected) colors.primary else colors.divider, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (selected) colors.primary else colors.text,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}
