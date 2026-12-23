package com.quietnext.android.ui

import com.quietnext.android.R

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quietnext.android.AppContainer
import com.quietnext.android.BuildConfig
import com.quietnext.android.core.InfoRow
import com.quietnext.android.core.QCard
import com.quietnext.android.core.QIconButton
import com.quietnext.android.core.QTextButton
import com.quietnext.android.core.useQuietColors
import com.quietnext.android.data.AiConfig
import com.quietnext.android.data.AppSettings
import com.quietnext.android.data.DocumentEntity
import com.quietnext.android.data.DuplicateGroup
import com.quietnext.android.data.FolderEntity
import com.quietnext.android.data.RemoteBackupMissingException
import com.quietnext.android.data.SyncAction
import com.quietnext.android.data.syncObjectKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onNavigate: (String) -> Unit,
) {
    val settingsStore = container.settingsStore
    val repository = container.repository
    val settings by settingsStore.settings.collectAsStateWithLifecycle()
    val documents by repository.activeDocuments.collectAsStateWithLifecycle(initialValue = emptyList())
    val folders by repository.folders.collectAsStateWithLifecycle(initialValue = emptyList())
    val trash by repository.trashDocuments.collectAsStateWithLifecycle(initialValue = emptyList())
    val templates by repository.templates.collectAsStateWithLifecycle(initialValue = emptyList())
    val colors = useQuietColors()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var librarySize by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(documents.size, folders.size, trash.size) {
        librarySize = withContext(Dispatchers.IO) { directorySize(container.paths.root) }
    }
    val assetCount = remember(documents.size, librarySize) {
        container.paths.assets.listFiles()?.size ?: 0
    }

    var showPasswordDialog by remember { mutableStateOf(false) }
    var confirmClearPassword by remember { mutableStateOf(false) }
    var showAddQuote by remember { mutableStateOf(false) }
    var showRandomDialog by remember { mutableStateOf(false) }
    var duplicates by remember { mutableStateOf<List<DuplicateGroup>?>(null) }
    var restoreUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var restoreBusy by remember { mutableStateOf(false) }
    var confirmSyncAction by remember { mutableStateOf<SyncAction?>(null) }
    var syncBusy by remember { mutableStateOf(false) }

    var aiEndpoint by remember { mutableStateOf(settings.aiEndpoint) }
    var aiModel by remember { mutableStateOf(settings.aiModel) }
    var aiKey by remember { mutableStateOf(settings.aiKey) }
    var aiTesting by remember { mutableStateOf(false) }
    var aiMessage by remember { mutableStateOf<String?>(null) }
    var aiMessageError by remember { mutableStateOf(false) }
    var skills by remember { mutableStateOf(repository.skillNames()) }

    var syncProvider by remember { mutableStateOf(settings.syncProvider) }
    var syncFormat by remember { mutableStateOf(settings.syncFormat) }
    var syncUrl by remember { mutableStateOf(settings.syncUrl) }
    var syncBucket by remember { mutableStateOf(settings.syncBucket) }
    var syncRegion by remember { mutableStateOf(settings.syncRegion) }
    var syncAccessKey by remember { mutableStateOf(settings.syncAccessKey) }
    var syncSecretKey by remember { mutableStateOf(settings.syncSecretKey) }
    var syncPrefix by remember { mutableStateOf(settings.syncPrefix) }
    var syncConflict by remember { mutableStateOf(settings.syncConflict) }
    var syncAuto by remember { mutableStateOf(settings.syncAuto) }

    var notificationGranted by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED,
        )
    }

    val backupExportLauncher = rememberLauncherForActivityResult(CreateDocumentContract()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching { repository.exportBackupToUri(uri) }
                    .onSuccess { snackbar.showSnackbar("已导出资料库备份") }
                    .onFailure { snackbar.showSnackbar("导出备份失败：${it.message ?: "未知错误"}") }
            }
        }
    }
    val backupImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) restoreUri = uri
    }
    val importDocLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching { repository.importDocumentFromUri(uri) }
                    .onSuccess { snackbar.showSnackbar("已导入「${it.title}」") }
                    .onFailure { snackbar.showSnackbar("导入失败：${it.message ?: "格式不正确"}") }
            }
        }
    }
    val skillLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching { repository.importSkillFromUri(uri) }
                    .onSuccess {
                        skills = repository.skillNames()
                        snackbar.showSnackbar("已导入技能")
                    }
                    .onFailure { snackbar.showSnackbar("导入技能失败：${it.message ?: "未知错误"}") }
            }
        }
    }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notificationGranted = granted
        if (!granted) {
            scope.launch {
                snackbar.showSnackbar("未授予通知权限：日历提醒不会弹出系统通知，可在系统设置中开启。")
            }
        }
    }

    fun persistSyncConfig() {
        settingsStore.update { current ->
            current.copy(
                syncProvider = syncProvider,
                syncFormat = syncFormat,
                syncUrl = syncUrl.trim(),
                syncBucket = syncBucket.trim(),
                syncRegion = syncRegion.trim(),
                syncAccessKey = syncAccessKey.trim(),
                syncSecretKey = syncSecretKey.trim(),
                syncPrefix = syncPrefix.trim(),
                syncConflict = syncConflict,
                syncAuto = syncAuto,
            )
        }
    }

    fun launchSync(action: SyncAction) {
        if (syncBusy) return
        persistSyncConfig()
        syncBusy = true
        scope.launch {
            val result = runCatching { container.syncManager.sync(action) }
            syncBusy = false
            val failure = result.exceptionOrNull()
            if (failure is RemoteBackupMissingException) {
                val outcome = snackbar.showSnackbar(
                    message = failure.message ?: "云端还没有 QuietNext 备份",
                    actionLabel = "上传本地",
                    withDismissAction = true,
                )
                if (outcome == androidx.compose.material3.SnackbarResult.ActionPerformed) {
                    launchSync(SyncAction.UPLOAD)
                }
            } else if (failure != null) {
                snackbar.showSnackbar("同步失败：${failure.message ?: "未知错误"}")
            } else {
                snackbar.showSnackbar(result.getOrThrow().message)
            }
        }
    }

    fun saveAiConfig() {
        settingsStore.update { current ->
            current.copy(
                aiEndpoint = aiEndpoint.trim(),
                aiModel = aiModel.trim(),
                aiKey = aiKey.trim(),
            )
        }
        scope.launch { snackbar.showSnackbar("已保存 AI 配置") }
    }

    fun testAiConnection() {
        if (aiTesting) return
        aiTesting = true
        aiMessage = null
        scope.launch {
            runCatching {
                container.aiClient.testConnection(AiConfig(aiEndpoint.trim(), aiModel.trim(), aiKey.trim()))
            }.onSuccess {
                aiMessageError = false
                aiMessage = "连接成功：${it.ifBlank { "OK" }.take(80)}"
            }.onFailure {
                aiMessageError = true
                aiMessage = "测试失败：${it.message ?: "未知错误"}"
            }
            aiTesting = false
        }
    }

    val canSync = syncProvider != "none" && !syncBusy

    Box(modifier = Modifier.fillMaxSize().background(colors.page)) {
        Column(modifier = Modifier.fillMaxSize()) {
            AppTopBar(title = "设置", subtitle = "本地优先 · 所有配置保存在这台设备上", onBack = onBack)
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f).navigationBarsPadding(),
                contentPadding = PaddingValues(bottom = 32.dp, top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                item(key = "general") {
                    SettingsSection("通用") {
                        Text("界面语言", style = androidx.compose.material3.MaterialTheme.typography.labelLarge, color = colors.secondaryText)
                        Text(
                            "当前版本提供简体中文界面；多语言界面将在后续版本补充。",
                            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                            color = colors.secondaryText,
                        )
                        Text("外观模式", style = androidx.compose.material3.MaterialTheme.typography.labelLarge, color = colors.secondaryText)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ChoiceChip("跟随系统", settings.themeMode == "system") {
                                settingsStore.update { it.copy(themeMode = "system") }
                            }
                            ChoiceChip("浅色", settings.themeMode == "light") {
                                settingsStore.update { it.copy(themeMode = "light") }
                            }
                            ChoiceChip("深色", settings.themeMode == "dark") {
                                settingsStore.update { it.copy(themeMode = "dark") }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("统一加密密码", style = androidx.compose.material3.MaterialTheme.typography.bodyLarge, color = colors.text)
                                Text(
                                    if (settings.unifiedPassword.isNotEmpty()) "已设置，加密文档时默认使用" else "未设置，每次加密时手动输入",
                                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                    color = colors.secondaryText,
                                )
                            }
                            if (settings.unifiedPassword.isNotEmpty()) {
                                QTextButton(text = "清除", onClick = { confirmClearPassword = true })
                            }
                            QTextButton(
                                text = if (settings.unifiedPassword.isNotEmpty()) "修改" else "设置",
                                onClick = { showPasswordDialog = true },
                            )
                        }
                        Text(
                            "统一密码只作为加密时的默认值，保存在本机并由 Android Keystore 加密；它不会上传，也不会被用于登录。",
                            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                            color = colors.tertiaryText,
                        )
                    }
                }
                item(key = "appearance") {
                    SettingsSection("外观") {
                        Text("文档主题", style = androidx.compose.material3.MaterialTheme.typography.labelLarge, color = colors.secondaryText)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf("feishu" to "飞书", "craft" to "Craft", "notion" to "Notion", "obsidian" to "Obsidian").forEach { (id, label) ->
                                ChoiceChip(label, settings.documentTheme == id) {
                                    settingsStore.update { it.copy(documentTheme = id) }
                                }
                            }
                        }
                        Text("侧栏颜色", style = androidx.compose.material3.MaterialTheme.typography.labelLarge, color = colors.secondaryText)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            listOf("", "#DDEBFF", "#DFF3DC", "#FFE4CC", "#FFE0EE", "#E8DEFF", "#EAEBEC").forEach { hex ->
                                SettingsColorSwatch(hex, settings.sidebarColor == hex) {
                                    settingsStore.update { it.copy(sidebarColor = hex) }
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).clickable {
                                settingsStore.update { it.copy(iconColored = !it.iconColored) }
                            },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                                Checkbox(checked = settings.iconColored, onCheckedChange = { checked ->
                                    settingsStore.update { it.copy(iconColored = checked) }
                                }, modifier = Modifier.size(36.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("彩色图标", style = androidx.compose.material3.MaterialTheme.typography.bodyLarge, color = colors.text)
                                Text("关闭后文件夹与分类图标使用统一的文本颜色", style = androidx.compose.material3.MaterialTheme.typography.bodySmall, color = colors.secondaryText)
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("正文字号", style = androidx.compose.material3.MaterialTheme.typography.bodyLarge, color = colors.text, modifier = Modifier.weight(1f))
                            QIconButton(
                                icon = R.drawable.ic_qn_minus,
                                contentDescription = "减小字号",
                                onClick = { settingsStore.update { it.copy(documentFontSize = (it.documentFontSize - 1).coerceAtLeast(14)) } },
                                enabled = settings.documentFontSize > 14,
                            )
                            Text(
                                "${settings.documentFontSize} sp",
                                style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                                color = colors.text,
                                modifier = Modifier.width(56.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                            QIconButton(
                                icon = R.drawable.ic_qn_plus,
                                contentDescription = "增大字号",
                                onClick = { settingsStore.update { it.copy(documentFontSize = (it.documentFontSize + 1).coerceAtMost(24)) } },
                                enabled = settings.documentFontSize < 24,
                            )
                        }
                        Text(
                            "示例：静下心来，把想法一条条写清楚。",
                            style = androidx.compose.material3.MaterialTheme.typography.bodyLarge,
                            color = colors.text,
                        )
                    }
                }
                item(key = "library") {
                    SettingsSection("文档库") {
                        InfoRow("资料库位置", container.paths.root.absolutePath)
                        InfoRow("文档", "${documents.size} 篇（回收站 ${trash.size} 项）")
                        InfoRow("文件夹", "${folders.size} 个")
                        InfoRow("附件", "$assetCount 个")
                        InfoRow("占用空间", librarySize?.let { formatBytes(it) } ?: "计算中…")
                        InfoRow("上次导出备份", settings.lastExportAt.takeIf { it > 0 }?.let { formatDate(it, withTime = true) } ?: "尚未导出")
                        QTextButton(
                            text = "导出资料库备份 (.qnbackup)",
                            onClick = {
                                val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.getDefault()).format(Date())
                                backupExportLauncher.launch("application/zip" to "QuietNext-backup-$stamp.qnbackup")
                            },
                            icon = R.drawable.ic_qn_export,
                            primary = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        QTextButton(
                            text = "从备份恢复…",
                            onClick = { backupImportLauncher.launch(arrayOf("*/*")) },
                            icon = R.drawable.ic_qn_import,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        QTextButton(
                            text = "导入文档 / 表格 / 画板",
                            onClick = { importDocLauncher.launch(arrayOf("*/*")) },
                            icon = R.drawable.ic_qn_import,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        QTextButton(
                            text = "检查重复文档",
                            onClick = {
                                scope.launch {
                                    runCatching { repository.detectDuplicates() }
                                        .onSuccess { groups ->
                                            if (groups.isEmpty()) {
                                                snackbar.showSnackbar("没有发现标题与正文完全相同的重复文档")
                                            } else {
                                                duplicates = groups
                                            }
                                        }
                                        .onFailure { snackbar.showSnackbar("检查失败：${it.message ?: "未知错误"}") }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        QTextButton(
                            text = "打开回收站",
                            onClick = { onNavigate("trash") },
                            icon = R.drawable.ic_qn_bin,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            "卸载应用会删除应用私有目录中的全部资料；请先在系统文件选择器中保存 .qnbackup 备份。",
                            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                            color = colors.tertiaryText,
                        )
                    }
                }
                item(key = "daily") {
                    SettingsSection("每日") {
                        Text("内容类型", style = androidx.compose.material3.MaterialTheme.typography.labelLarge, color = colors.secondaryText)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ChoiceChip("每日一句", settings.dailyKind == "sentence") {
                                settingsStore.update { it.copy(dailyKind = "sentence") }
                            }
                            ChoiceChip("每日一篇", settings.dailyKind == "article") {
                                settingsStore.update { it.copy(dailyKind = "article") }
                            }
                        }
                        Text("每日一句 · 金句列表", style = androidx.compose.material3.MaterialTheme.typography.labelLarge, color = colors.secondaryText)
                        if (settings.dailySentences.isEmpty()) {
                            Text(
                                "金句列表为空时，会从下方勾选的随机文档中抽取句子。",
                                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                color = colors.secondaryText,
                            )
                        } else {
                            settings.dailySentences.forEachIndexed { index, sentence ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Text(
                                        "“$sentence”",
                                        style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                                        color = colors.text,
                                        modifier = Modifier.weight(1f).padding(top = 8.dp),
                                    )
                                    QIconButton(
                                        icon = R.drawable.ic_qn_bin,
                                        contentDescription = "删除金句",
                                        onClick = {
                                            settingsStore.update { current ->
                                                current.copy(dailySentences = current.dailySentences.filterIndexed { i, _ -> i != index })
                                            }
                                        },
                                        tint = colors.danger,
                                    )
                                }
                            }
                        }
                        QTextButton(
                            text = "添加金句",
                            onClick = { showAddQuote = true },
                            icon = R.drawable.ic_qn_plus,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("随机打开与每日一篇的来源", style = androidx.compose.material3.MaterialTheme.typography.bodyLarge, color = colors.text)
                                Text(
                                    "已勾选 ${settings.randomDocIds.size} 篇文档、${settings.randomFolderIds.size} 个文件夹",
                                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                    color = colors.secondaryText,
                                )
                            }
                            QTextButton(text = "编辑选择", onClick = { showRandomDialog = true })
                        }
                    }
                }
                item(key = "templates") {
                    SettingsSection("模板") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("常用 Markdown 模板", style = androidx.compose.material3.MaterialTheme.typography.bodyLarge, color = colors.text)
                                Text(
                                    "共 ${templates.size} 个模板，可在主页与编辑器的「插入模板」中使用",
                                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                    color = colors.secondaryText,
                                )
                            }
                            QTextButton(text = "管理模板", onClick = { onNavigate("templates") })
                        }
                    }
                }
                item(key = "ai") {
                    SettingsSection("AI 配置") {
                        Text(
                            "使用 OpenAI 兼容的 Chat Completions 接口。密钥只保存在本机，并通过 Android Keystore 加密；只有点击测试或发送时才会访问网络。",
                            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                            color = colors.secondaryText,
                        )
                        OutlinedTextField(
                            value = aiEndpoint,
                            onValueChange = { aiEndpoint = it },
                            label = { Text("接口地址（如 https://api.openai.com/v1）") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                        )
                        OutlinedTextField(
                            value = aiModel,
                            onValueChange = { aiModel = it },
                            label = { Text("模型名称（如 gpt-4o-mini）") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                        )
                        OutlinedTextField(
                            value = aiKey,
                            onValueChange = { aiKey = it },
                            label = { Text("API 密钥") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            QTextButton(
                                text = "保存 AI 配置",
                                onClick = { saveAiConfig() },
                                primary = true,
                                modifier = Modifier.weight(1f),
                            )
                            QTextButton(
                                text = if (aiTesting) "测试中…" else "测试连接",
                                onClick = { testAiConnection() },
                                enabled = !aiTesting,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (!aiMessage.isNullOrBlank()) {
                            Text(
                                aiMessage!!,
                                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                color = if (aiMessageError) colors.danger else colors.success,
                            )
                        }
                        Text(
                            "测试使用当前输入内容；点击「保存 AI 配置」后编辑器中的 AI 才会使用新配置。",
                            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                            color = colors.tertiaryText,
                        )
                        Text(
                            "技能：${if (skills.isEmpty()) "未导入" else skills.joinToString("、")}",
                            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                            color = colors.text,
                        )
                        QTextButton(
                            text = "导入 SKILL.md 技能文件",
                            onClick = { skillLauncher.launch(arrayOf("text/*", "application/octet-stream", "*/*")) },
                            icon = R.drawable.ic_qn_import,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                item(key = "sync") {
                    SettingsSection("同步") {
                        Text(
                            "通过 WebDAV 或 S3 兼容存储同步资料库。Windows 兼容模式直接读写桌面版的云端逐文件目录；Android 归档模式使用旧版整库 quietnext-backup.zip。",
                            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                            color = colors.secondaryText,
                        )
                        Text("同步格式", style = androidx.compose.material3.MaterialTheme.typography.labelLarge, color = colors.secondaryText)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ChoiceChip("Windows 兼容（逐文件）", syncFormat != "archive") { syncFormat = "windows" }
                            ChoiceChip("Android 归档（旧版）", syncFormat == "archive") { syncFormat = "archive" }
                        }
                        Text("存储方式", style = androidx.compose.material3.MaterialTheme.typography.labelLarge, color = colors.secondaryText)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ChoiceChip("未启用", syncProvider == "none") { syncProvider = "none" }
                            ChoiceChip("WebDAV", syncProvider == "webdav") { syncProvider = "webdav" }
                            ChoiceChip("S3", syncProvider == "s3") { syncProvider = "s3" }
                        }
                        if (syncProvider != "none") {
                            OutlinedTextField(
                                value = syncUrl,
                                onValueChange = { syncUrl = it },
                                label = { Text(if (syncProvider == "webdav") "WebDAV 地址" else "S3 端点（如 https://s3.amazonaws.com）") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp),
                            )
                            Text(
                                "支持 http:// 与 https:// 地址；自建 WebDAV / MinIO 可填写 http://主机:端口，如经公网访问建议使用 HTTPS。",
                                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                color = colors.secondaryText,
                            )
                            if (syncProvider == "s3" && syncBucket.isNotBlank()) {
                                val label = if (syncFormat == "archive") {
                                    "远端归档：s3://${syncBucket.trim().trim('/')}/${syncObjectKey(syncPrefix)}"
                                } else {
                                    val prefix = syncPrefix.trim().trim('/')
                                    "Windows 云端目录：s3://${syncBucket.trim().trim('/')}/${if (prefix.isEmpty()) "" else "$prefix/"}"
                                }
                                Text(
                                    label,
                                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                    color = colors.tertiaryText,
                                )
                            }
                            if (syncProvider == "webdav" && syncUrl.isNotBlank()) {
                                val label = if (syncFormat == "archive") {
                                    "远端归档：${syncUrl.trim().trimEnd('/')}/${syncObjectKey(syncPrefix)}"
                                } else {
                                    "Windows 云端目录：${syncUrl.trim().trimEnd('/')}/"
                                }
                                Text(
                                    label,
                                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                    color = colors.tertiaryText,
                                )
                            }
                            if (syncProvider == "s3") {
                                OutlinedTextField(
                                    value = syncBucket,
                                    onValueChange = { syncBucket = it },
                                    label = { Text("存储桶（Bucket）") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(10.dp),
                                )
                                OutlinedTextField(
                                    value = syncRegion,
                                    onValueChange = { syncRegion = it },
                                    label = { Text("区域（Region，如 us-east-1）") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(10.dp),
                                )
                            }
                            OutlinedTextField(
                                value = syncAccessKey,
                                onValueChange = { syncAccessKey = it },
                                label = { Text(if (syncProvider == "webdav") "用户名（可选）" else "Access Key") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp),
                            )
                            OutlinedTextField(
                                value = syncSecretKey,
                                onValueChange = { syncSecretKey = it },
                                label = { Text(if (syncProvider == "webdav") "密码（可选）" else "Secret Key") },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp),
                            )
                            if (syncFormat == "archive" || syncProvider == "s3") {
                                OutlinedTextField(
                                    value = syncPrefix,
                                    onValueChange = { syncPrefix = it },
                                    label = {
                                        Text(
                                            if (syncFormat == "archive") "远端目录前缀（默认 QuietNext）"
                                            else "远端目录前缀（与 Windows 版一致，留空为根目录）",
                                        )
                                    },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(10.dp),
                                )
                            }
                            Text("双向同步的冲突策略", style = androidx.compose.material3.MaterialTheme.typography.labelLarge, color = colors.secondaryText)
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                listOf(
                                    "keepBoth" to "保留双方",
                                    "localWins" to "以本机为准",
                                    "remoteWins" to "以云端为准",
                                    "newerWins" to "较新者优先",
                                ).forEach { (id, label) ->
                                    ChoiceChip(label, syncConflict == id) { syncConflict = id }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable {
                                    syncAuto = !syncAuto
                                    settingsStore.update { it.copy(syncAuto = syncAuto) }
                                },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                                    Checkbox(checked = syncAuto, onCheckedChange = { checked ->
                                        syncAuto = checked
                                        settingsStore.update { it.copy(syncAuto = checked) }
                                    }, modifier = Modifier.size(36.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("每 5 分钟自动同步", style = androidx.compose.material3.MaterialTheme.typography.bodyLarge, color = colors.text)
                                    Text(
                                        "仅在应用运行期间生效，自动执行双向同步并使用上面的冲突策略",
                                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                        color = colors.secondaryText,
                                    )
                                }
                            }
                            QTextButton(
                                text = "保存同步配置",
                                onClick = {
                                    persistSyncConfig()
                                    scope.launch { snackbar.showSnackbar("已保存同步配置") }
                                },
                                primary = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                QTextButton(
                                    text = "上传本地",
                                    onClick = {
                                        persistSyncConfig()
                                        launchSync(SyncAction.UPLOAD)
                                    },
                                    enabled = canSync,
                                    icon = R.drawable.ic_qn_import,
                                    modifier = Modifier.weight(1f),
                                )
                                QTextButton(
                                    text = "下载云端",
                                    onClick = {
                                        persistSyncConfig()
                                        confirmSyncAction = SyncAction.DOWNLOAD
                                    },
                                    enabled = canSync,
                                    icon = R.drawable.ic_qn_export,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            QTextButton(
                                text = if (syncBusy) "同步中…" else "双向同步（合并）",
                                onClick = {
                                    persistSyncConfig()
                                    launchSync(SyncAction.BIDIRECTIONAL)
                                },
                                enabled = canSync,
                                primary = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                QTextButton(
                                    text = "覆盖云端",
                                    onClick = {
                                        persistSyncConfig()
                                        confirmSyncAction = SyncAction.OVERWRITE_REMOTE
                                    },
                                    enabled = canSync,
                                    danger = true,
                                    modifier = Modifier.weight(1f),
                                )
                                QTextButton(
                                    text = "覆盖本地",
                                    onClick = {
                                        persistSyncConfig()
                                        confirmSyncAction = SyncAction.OVERWRITE_LOCAL
                                    },
                                    enabled = canSync,
                                    danger = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        Text(
                            "上次同步：" + (settings.syncLastAt.takeIf { it > 0 }?.let { formatDate(it, withTime = true) } ?: "尚未同步"),
                            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                            color = colors.secondaryText,
                        )
                        Text(
                            if (syncFormat != "archive") {
                                "Windows 兼容模式直接读写桌面版云端目录（.xml / .md / .excalidraw、.assets、.quiet/index.json、.quietnext-sync/manifest.json）。\n" +
                                    "首次同步：云端已有 Windows 文档可点「下载云端」合并或「覆盖本地」拉取；云端为空可点「双向同步（合并）」或「上传本地」。\n" +
                                    "Android 数据表与加密文档暂不参与 Windows 兼容同步，会保留在本机/云端但被跳过。\n" +
                                    "覆盖云端会按本机资料库重建云端文档与清单；覆盖本地会替换本机资料库（先自动备份）。"
                            } else {
                                "Android 归档模式使用整库 quietnext-backup.zip，与 Windows 桌面版逐文件同步目录不互通。\n" +
                                    "首次同步请使用「双向同步（合并）」或「上传本地」；云端尚无备份时，「下载云端」会提示并可一键上传本地。\n" +
                                    "覆盖云端会用本机整个资料库替换远端内容；覆盖本地与下载会用云端内容替换本机。覆盖本地前会先在应用备份目录保存本机备份，且所有覆盖操作都会再次确认。"
                            },
                            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                            color = colors.tertiaryText,
                        )
                    }
                }
                item(key = "permission") {
                    SettingsSection("提醒与权限") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("通知权限", style = androidx.compose.material3.MaterialTheme.typography.bodyLarge, color = colors.text)
                                Text(
                                    if (notificationGranted) "已授权：活动到期时可以弹出系统通知" else "未授权：提醒会保存在日历中，但不会弹出系统通知",
                                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                    color = colors.secondaryText,
                                )
                            }
                            if (!notificationGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                QTextButton(
                                    text = "授权通知",
                                    onClick = { notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                                    primary = true,
                                )
                            }
                        }
                        QTextButton(
                            text = "打开系统通知设置",
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                            putExtra(AndroidSettings.EXTRA_APP_PACKAGE, context.packageName)
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        },
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        QTextButton(
                            text = "前往日历",
                            onClick = { onNavigate("calendar") },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            "提醒使用 Android AlarmManager 调度。系统省电模式或厂商后台限制可能导致提醒略有延迟。其他权限：仅网络访问（用户主动使用同步、AI、网页书签时）。",
                            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                            color = colors.tertiaryText,
                        )
                    }
                }
                item(key = "about") {
                    SettingsSection("关于") {
                        InfoRow("应用", "QuietNext Android")
                        InfoRow("版本", BuildConfig.VERSION_NAME)
                        InfoRow("运行方式", "本地优先，离线可用")
                        Text(
                            "QuietNext 把富文本/Markdown 文档、多维表格、画板、日历提醒、版本历史与附件放在同一处。没有账号、遥测或广告；网络只用于你主动使用的 AI、同步和网页书签。",
                            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                            color = colors.secondaryText,
                        )
                        Text(
                            "图标与字体：界面参考 QuietNext 与 Nucleo UI Outline 图标设计；图形渲染与数据格式遵循第三方开源许可。部分图标与品牌资源可能受其原始许可约束。",
                            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                            color = colors.tertiaryText,
                        )
                    }
                }
                item(key = "bottom-space") { Spacer(Modifier.height(16.dp)) }
            }
        }
        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp),
        )
    }

    if (showPasswordDialog) {
        PasswordDialog(
            title = if (settings.unifiedPassword.isEmpty()) "设置统一密码" else "修改统一密码",
            description = "设置后，加密文档或文件夹时会默认填入此密码。请自行牢记；忘记后无法通过它恢复加密内容。",
            confirmLabel = "保存",
            initialPassword = settings.unifiedPassword,
            requireConfirmation = true,
            onConfirm = { password ->
                settingsStore.update { it.copy(unifiedPassword = password) }
                showPasswordDialog = false
                scope.launch { snackbar.showSnackbar("已保存统一密码") }
            },
            onDismiss = { showPasswordDialog = false },
        )
    }

    if (confirmClearPassword) {
        ConfirmDialog(
            title = "清除统一密码",
            message = "清除后已加密的文档仍需要其各自的密码才能解密；之后加密新内容时将不再默认填入密码。",
            confirmLabel = "清除",
            danger = true,
            onConfirm = {
                settingsStore.update { it.copy(unifiedPassword = "") }
                scope.launch { snackbar.showSnackbar("已清除统一密码") }
            },
            onDismiss = { confirmClearPassword = false },
        )
    }

    if (showAddQuote) {
        QInputDialogSimple(
            title = "添加每日金句",
            label = "金句文字",
            initial = "",
            confirmLabel = "添加",
            onConfirm = { value ->
                settingsStore.update { current ->
                    current.copy(dailySentences = current.dailySentences + value)
                }
            },
            onDismiss = { showAddQuote = false },
        )
    }

    if (showRandomDialog) {
        RandomSourceDialog(
            settings = settings,
            folders = folders,
            documents = documents,
            onSave = { docIds, folderIds ->
                settingsStore.update { current ->
                    current.copy(randomDocIds = docIds, randomFolderIds = folderIds)
                }
                scope.launch { snackbar.showSnackbar("已更新随机内容来源") }
            },
            onDismiss = { showRandomDialog = false },
        )
    }

    duplicates?.let { groups ->
        AlertDialog(
            onDismissRequest = { duplicates = null },
            title = { Text("重复文档", fontWeight = FontWeight.SemiBold) },
            text = {
                Column {
                    Text(
                        "发现 ${groups.size} 组标题与正文完全相同的文档。每组会保留最早创建的一篇，其余移入回收站（可从回收站恢复）。",
                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                        color = colors.secondaryText,
                    )
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                        items(groups, key = { it.docs.first().id }) { group ->
                            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                                Text(
                                    group.title,
                                    style = androidx.compose.material3.MaterialTheme.typography.bodyLarge,
                                    color = colors.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "共 ${group.docs.size} 篇 · 保留最早创建的一篇，${group.docs.size - 1} 篇移入回收站",
                                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                    color = colors.secondaryText,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val count = groups.sumOf { it.docs.size - 1 }
                    duplicates = null
                    scope.launch {
                        runCatching { repository.resolveDuplicates() }
                            .onSuccess { moved ->
                                snackbar.showSnackbar("已保留每组最早的一篇，并将 $moved 篇重复文档移入回收站")
                            }
                            .onFailure { snackbar.showSnackbar("处理失败：${it.message ?: "未知错误"}") }
                    }
                }) { Text("保留最早，移入回收站", color = colors.primary, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { duplicates = null }) { Text("取消", color = colors.secondaryText) }
            },
        )
    }

    restoreUri?.let { uri ->
        ConfirmDialog(
            title = "从备份恢复",
            message = "恢复会替换当前全部文档、文件夹、评论、历史、事件、模板与附件，并会在应用备份目录自动保存一份当前资料库备份。是否继续？",
            confirmLabel = "恢复并替换",
            danger = true,
            onConfirm = {
                val target = uri
                restoreUri = null
                restoreBusy = true
                scope.launch {
                    runCatching { repository.importBackupFromUri(target) }
                        .onSuccess { count -> snackbar.showSnackbar("已从备份恢复 $count 篇文档") }
                        .onFailure { snackbar.showSnackbar("恢复失败：${it.message ?: "备份格式不正确"}") }
                    restoreBusy = false
                }
            },
            onDismiss = { if (!restoreBusy) restoreUri = null },
        )
    }

    confirmSyncAction?.let { action ->
        val windowsMode = syncFormat != "archive"
        val (title, message) = when (action) {
            SyncAction.OVERWRITE_REMOTE -> "覆盖云端" to if (windowsMode) {
                "将用本机文档/文件夹/附件重建 Windows 云端同步目录并更新索引与清单；云端原有的其他受管文档会被移除，是否继续？"
            } else {
                "将把本机整个资料库上传并替换远端内容。云端原有内容会被覆盖，是否继续？"
            }
            SyncAction.OVERWRITE_LOCAL -> "用云端覆盖本地" to if (windowsMode) {
                "将用 Windows 云端目录替换本机资料库的文档、文件夹与附件。本机原资料会先自动备份到应用备份目录，是否继续？"
            } else {
                "将从远端下载资料库并替换本机内容。本机原资料会先自动备份到应用备份目录，是否继续？"
            }
            SyncAction.DOWNLOAD -> "下载云端" to if (windowsMode) {
                "将从 Windows 云端目录读取文档并更新本机资料库（不删除本机独有文档，同 ID 文档以云端为准）。是否继续？"
            } else {
                "将从远端下载资料库并替换本机内容。本机原资料会先自动备份到应用备份目录，是否继续？"
            }
            SyncAction.UPLOAD -> "上传本地" to if (windowsMode) {
                "将把本机资料库文档、文件夹与附件写入 Windows 云端同步目录并更新索引与清单。"
            } else {
                "将把本机资料库上传到远端。"
            }
            SyncAction.BIDIRECTIONAL -> "双向同步" to if (windowsMode) {
                "将按 Windows 兼容目录格式双向合并本机与云端的文档、文件夹与附件。"
            } else {
                "将合并本机与远端资料库。"
            }
        }
        ConfirmDialog(
            title = title,
            message = message,
            confirmLabel = if (action == SyncAction.OVERWRITE_REMOTE || action == SyncAction.OVERWRITE_LOCAL || action == SyncAction.DOWNLOAD) "确认覆盖" else "继续",
            danger = action == SyncAction.OVERWRITE_REMOTE || action == SyncAction.OVERWRITE_LOCAL || action == SyncAction.DOWNLOAD,
            onConfirm = {
                confirmSyncAction = null
                launchSync(action)
            },
            onDismiss = { confirmSyncAction = null },
        )
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = useQuietColors()
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Text(
            title,
            style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
            color = colors.secondaryText,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
        )
        QCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
        }
    }
}

@Composable
private fun SettingsColorSwatch(hex: String, selected: Boolean, onClick: () -> Unit) {
    val colors = useQuietColors()
    val parsed = runCatching { Color(AndroidColor.parseColor(hex)) }.getOrNull()
    val brush = if (parsed == null) {
        Brush.linearGradient(listOf(colors.sidebarTop, colors.sidebarBottom))
    } else {
        Brush.linearGradient(listOf(parsed, parsed))
    }
    Box(
        modifier = Modifier.size(48.dp).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(brush)
                .border(if (selected) 3.dp else 1.dp, if (selected) colors.primary else colors.divider, RoundedCornerShape(10.dp)),
        )
    }
}

@Composable
private fun RandomSourceDialog(
    settings: AppSettings,
    folders: List<FolderEntity>,
    documents: List<DocumentEntity>,
    onSave: (Set<String>, Set<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = useQuietColors()
    var docIds by remember { mutableStateOf(settings.randomDocIds) }
    var folderIds by remember { mutableStateOf(settings.randomFolderIds) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("随机内容来源", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "勾选文档或文件夹后，主页「随机打开」会从所选内容抽取；「每日一篇」也使用这些文档。勾选文件夹会包含其中的全部文档。",
                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                    color = colors.secondaryText,
                )
                Spacer(Modifier.height(6.dp))
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                    if (folders.isNotEmpty()) {
                        item(key = "folder-header") {
                            Text("文件夹", style = androidx.compose.material3.MaterialTheme.typography.labelLarge, color = colors.secondaryText, modifier = Modifier.padding(vertical = 6.dp))
                        }
                        items(folders, key = { "folder:${it.id}" }) { folder ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        folderIds = if (folder.id in folderIds) folderIds - folder.id else folderIds + folder.id
                                    }
                                    .padding(horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                                    Checkbox(checked = folder.id in folderIds, onCheckedChange = null, modifier = Modifier.size(34.dp))
                                }
                                QIcon(
                                    icon = R.drawable.ic_qn_folder,
                                    contentDescription = null,
                                    tint = if (folder.locked) colors.warning else folderColor(colors, folder.id),
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    folder.name,
                                    style = androidx.compose.material3.MaterialTheme.typography.bodyLarge,
                                    color = colors.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                    item(key = "doc-header") {
                        Text("文档", style = androidx.compose.material3.MaterialTheme.typography.labelLarge, color = colors.secondaryText, modifier = Modifier.padding(vertical = 6.dp))
                    }
                    items(documents, key = { "doc:${it.id}" }) { doc ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    docIds = if (doc.id in docIds) docIds - doc.id else docIds + doc.id
                                }
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                                Checkbox(checked = doc.id in docIds, onCheckedChange = null, modifier = Modifier.size(34.dp))
                            }
                            Text(if (doc.encrypted) "🔒" else docIcon(doc).take(2), fontSize = 17.sp, modifier = Modifier.width(30.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    doc.title.ifBlank { "未命名文档" },
                                    style = androidx.compose.material3.MaterialTheme.typography.bodyLarge,
                                    color = colors.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(docKindLabel(doc.kind), style = androidx.compose.material3.MaterialTheme.typography.labelMedium, color = colors.tertiaryText)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(docIds, folderIds)
                onDismiss()
            }) { Text("保存", color = colors.primary, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = colors.secondaryText) } },
    )
}

private fun directorySize(file: File): Long {
    if (!file.exists()) return 0L
    if (file.isFile) return file.length()
    return file.listFiles()?.sumOf { directorySize(it) } ?: 0L
}

private fun formatBytes(bytes: Long): String {
    return when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.getDefault(), "%.1f KB", bytes / 1024.0)
        bytes < 1024L * 1024L * 1024L -> String.format(Locale.getDefault(), "%.1f MB", bytes / (1024.0 * 1024.0))
        else -> String.format(Locale.getDefault(), "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    }
}
