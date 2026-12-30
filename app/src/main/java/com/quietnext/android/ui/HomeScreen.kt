package com.quietnext.android.ui

import com.quietnext.android.R

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items as listItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.quietnext.android.AppContainer
import com.quietnext.android.core.QCard
import com.quietnext.android.core.QIconButton
import com.quietnext.android.core.QTextButton
import com.quietnext.android.core.RatingStars
import com.quietnext.android.core.useQuietColors
import com.quietnext.android.data.DocKind
import com.quietnext.android.data.DocumentEntity
import com.quietnext.android.data.ExportFormat
import com.quietnext.android.data.FolderEntity
import com.quietnext.android.data.TemplateEntity
import kotlinx.coroutines.launch

private enum class PwKind {
    OPEN_ENCRYPTED_DOC,
    UNLOCK_FOLDER,
    DECRYPT_DOC,
    ENCRYPT_DOC,
    ENCRYPT_FOLDER,
    DECRYPT_FOLDER,
}

private data class PasswordRequest(
    val kind: PwKind,
    val doc: DocumentEntity? = null,
    val folder: FolderEntity? = null,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    container: AppContainer,
    onOpenDocument: (DocumentEntity) -> Unit,
    onNavigate: (String) -> Unit,
) {
    val vm: HomeViewModel = viewModel(factory = remember { HomeViewModelFactory(container) })
    val folders by vm.folders.collectAsStateWithLifecycle()
    val documents by vm.documents.collectAsStateWithLifecycle()
    val trashDocuments by vm.trashDocuments.collectAsStateWithLifecycle()
    val templates by vm.templates.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val colors = useQuietColors()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val drawerState = rememberDrawerState(DrawerValue.Closed)

    var createFolderDialog by remember { mutableStateOf(false) }
    var createFolderParentId by remember { mutableStateOf<String?>(null) }
    var templatePicker by remember { mutableStateOf(false) }
    var docSheet by remember { mutableStateOf<DocumentEntity?>(null) }
    var folderSheet by remember { mutableStateOf<FolderEntity?>(null) }
    var renameDocTarget by remember { mutableStateOf<DocumentEntity?>(null) }
    var renameFolderTarget by remember { mutableStateOf<FolderEntity?>(null) }
    var moveDocTarget by remember { mutableStateOf<DocumentEntity?>(null) }
    var moveFolderTarget by remember { mutableStateOf<FolderEntity?>(null) }
    var iconCoverTarget by remember { mutableStateOf<DocumentEntity?>(null) }
    var deleteDocTarget by remember { mutableStateOf<DocumentEntity?>(null) }
    var deleteFolderTarget by remember { mutableStateOf<FolderEntity?>(null) }
    var batchMoveIds by remember { mutableStateOf<Set<String>?>(null) }
    var batchDeleteIds by remember { mutableStateOf<Set<String>?>(null) }
    var exportFormatDoc by remember { mutableStateOf<DocumentEntity?>(null) }
    var pendingExport by remember { mutableStateOf<Pair<DocumentEntity, ExportFormat>?>(null) }
    var passwordRequest by remember { mutableStateOf<PasswordRequest?>(null) }
    var passwordError by remember { mutableStateOf<String?>(null) }
    var passwordBusy by remember { mutableStateOf(false) }
    var showPlugins by remember { mutableStateOf(false) }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importFromUri(uri)
    }
    val exportLauncher = rememberLauncherForActivityResult(CreateDocumentContract()) { uri ->
        val pending = pendingExport
        pendingExport = null
        if (uri != null && pending != null) {
            val (doc, format) = pending
            scope.launch {
                runCatching {
                    val bytes = container.exportManager.exportBytes(doc, format)
                    container.exportManager.writeToUri(uri, bytes)
                }.onSuccess {
                    scope.launch { snackbarHostState.showSnackbar("已导出：${container.exportManager.suggestedFileName(doc, format)}") }
                }.onFailure {
                    scope.launch { snackbarHostState.showSnackbar("导出失败：${it.message ?: "未知错误"}") }
                }
            }
        }
    }

    fun requestOpenDoc(doc: DocumentEntity) {
        if (doc.encrypted) {
            passwordError = null
            passwordRequest = PasswordRequest(PwKind.OPEN_ENCRYPTED_DOC, doc = doc)
        } else {
            vm.openDocument(doc)
        }
    }

    fun requestOpenFolder(folder: FolderEntity, expandOnly: Boolean = false) {
        if (folder.locked) {
            passwordError = null
            passwordRequest = PasswordRequest(PwKind.UNLOCK_FOLDER, folder = folder)
        } else if (expandOnly) {
            vm.toggleFolderExpanded(folder.id)
        } else {
            vm.openFolderInHome(folder.id)
        }
    }

    fun startExport(doc: DocumentEntity, format: ExportFormat) {
        if (doc.encrypted) {
            scope.launch { snackbarHostState.showSnackbar("文档已加密，请先解密后再导出") }
            return
        }
        pendingExport = doc to format
        exportLauncher.launch(format.mime to container.exportManager.suggestedFileName(doc, format))
    }

    LaunchedEffect(vm) {
        vm.events.collect { event ->
            when (event) {
                is HomeEvent.OpenDocument -> {
                    if (!drawerState.isClosed) runCatching { drawerState.close() }
                    onOpenDocument(event.document)
                }
                is HomeEvent.Message -> {
                    scope.launch { snackbarHostState.showSnackbar(event.text) }
                }
                is HomeEvent.FolderUnlocked -> {
                    if (!drawerState.isClosed) runCatching { drawerState.close() }
                    vm.openFolderInHome(event.folderId)
                }
            }
        }
    }

    LaunchedEffect(folders) { vm.initializeExpansion(folders) }

    fun submitPassword(password: String) {
        val request = passwordRequest ?: return
        passwordBusy = true
        passwordError = null
        scope.launch {
            try {
                when (request.kind) {
                    PwKind.OPEN_ENCRYPTED_DOC -> {
                        val updated = vm.decryptDocument(request.doc!!.id, password)
                        passwordRequest = null
                        vm.openDocument(updated)
                    }
                    PwKind.UNLOCK_FOLDER -> {
                        vm.decryptFolder(request.folder!!.id, password, navigateAfterUnlock = true)
                        passwordRequest = null
                    }
                    PwKind.DECRYPT_DOC -> {
                        vm.decryptDocument(request.doc!!.id, password)
                        passwordRequest = null
                        vm.showMessage("已解密「${request.doc.title}」")
                    }
                    PwKind.ENCRYPT_DOC -> {
                        vm.encryptDocument(request.doc!!.id, password)
                        passwordRequest = null
                        vm.showMessage("已加密「${request.doc.title}」")
                    }
                    PwKind.ENCRYPT_FOLDER -> {
                        vm.encryptFolder(request.folder!!.id, password)
                        passwordRequest = null
                        vm.showMessage("文件夹已加密")
                    }
                    PwKind.DECRYPT_FOLDER -> {
                        vm.decryptFolder(request.folder!!.id, password, navigateAfterUnlock = false)
                        passwordRequest = null
                        vm.showMessage("文件夹已解密")
                    }
                }
            } catch (error: Throwable) {
                passwordError = when (request.kind) {
                    PwKind.OPEN_ENCRYPTED_DOC, PwKind.UNLOCK_FOLDER, PwKind.DECRYPT_DOC, PwKind.DECRYPT_FOLDER ->
                        "密码不正确或加密内容已损坏，请重试。"
                    PwKind.ENCRYPT_DOC, PwKind.ENCRYPT_FOLDER -> error.message ?: "加密失败"
                }
            } finally {
                passwordBusy = false
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(colors.page)) {
        val wide = maxWidth >= 700.dp
        if (wide) {
            Row(modifier = Modifier.fillMaxSize()) {
                HomeSidebar(
                    vm = vm,
                    folders = folders,
                    documents = documents,
                    trashCount = trashDocuments.size,
                    applySafeInsets = true,
                    modifier = Modifier.width(304.dp).fillMaxHeight(),
                    onCloseDrawer = {},
                    onNavigate = onNavigate,
                    onRequestOpenDoc = ::requestOpenDoc,
                    onRequestOpenFolder = ::requestOpenFolder,
                    onShowDocSheet = { docSheet = it },
                    onShowFolderSheet = { folderSheet = it },
                    onNewFolder = {
                        createFolderParentId = vm.currentFolderId
                        createFolderDialog = true
                    },
                    onNewDoc = { kind, folderId -> vm.createDocument(kind, folderId, null, defaultTitle(kind)) },
                )
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    HomeMain(
                        container = container,
                        vm = vm,
                        folders = folders,
                        documents = documents,
                        snackbarHostState = snackbarHostState,
                        showMenuButton = false,
                        onOpenMenu = {},
                        onOpenDocument = onOpenDocument,
                        onNavigate = onNavigate,
                        onRequestOpenDoc = ::requestOpenDoc,
                        onRequestOpenFolder = { requestOpenFolder(it) },
                        onShowDocSheet = { docSheet = it },
                        onShowFolderSheet = { folderSheet = it },
                        onNewFolder = { parentId ->
                            createFolderParentId = parentId
                            createFolderDialog = true
                        },
                        onCreateQuick = { kind, folderId -> vm.createDocument(kind, folderId, null, defaultTitle(kind)) },
                        onShowTemplates = { templatePicker = true },
                        onImport = { importLauncher.launch(arrayOf("*/*")) },
                        onRequestBatchMove = { ids -> batchMoveIds = ids },
                        onRequestBatchDelete = { ids -> batchDeleteIds = ids },
                        onShowExportFormat = { exportFormatDoc = it },
                        onOpenPlugins = { showPlugins = true },
                        onOpenDaily = { onNavigate("daily") },
                    )
                }
            }
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                gesturesEnabled = true,
                drawerContent = {
                    ModalDrawerSheet(
                        modifier = Modifier.width(304.dp),
                        drawerShape = RoundedCornerShape(topEnd = 20.dp, bottomEnd = 20.dp),
                        drawerContainerColor = colors.sidebarTop,
                        drawerContentColor = colors.text,
                    ) {
                        HomeSidebar(
                            vm = vm,
                            folders = folders,
                            documents = documents,
                            trashCount = trashDocuments.size,
                            applySafeInsets = false,
                            modifier = Modifier.fillMaxSize(),
                            onCloseDrawer = { scope.launch { drawerState.close() } },
                            onNavigate = onNavigate,
                            onRequestOpenDoc = ::requestOpenDoc,
                            onRequestOpenFolder = ::requestOpenFolder,
                            onShowDocSheet = { docSheet = it },
                            onShowFolderSheet = { folderSheet = it },
                            onNewFolder = {
                                createFolderParentId = vm.currentFolderId
                                createFolderDialog = true
                            },
                            onNewDoc = { kind, folderId -> vm.createDocument(kind, folderId, null, defaultTitle(kind)) },
                        )
                    }
                },
            ) {
                HomeMain(
                    container = container,
                    vm = vm,
                    folders = folders,
                    documents = documents,
                    snackbarHostState = snackbarHostState,
                    showMenuButton = true,
                    onOpenMenu = { scope.launch { drawerState.open() } },
                    onOpenDocument = onOpenDocument,
                    onNavigate = onNavigate,
                    onRequestOpenDoc = ::requestOpenDoc,
                    onRequestOpenFolder = { requestOpenFolder(it) },
                    onShowDocSheet = { docSheet = it },
                    onShowFolderSheet = { folderSheet = it },
                    onNewFolder = { parentId ->
                        createFolderParentId = parentId
                        createFolderDialog = true
                    },
                    onCreateQuick = { kind, folderId -> vm.createDocument(kind, folderId, null, defaultTitle(kind)) },
                    onShowTemplates = { templatePicker = true },
                    onImport = { importLauncher.launch(arrayOf("*/*")) },
                    onRequestBatchMove = { ids -> batchMoveIds = ids },
                    onRequestBatchDelete = { ids -> batchDeleteIds = ids },
                    onShowExportFormat = { exportFormatDoc = it },
                    onOpenPlugins = { showPlugins = true },
                    onOpenDaily = { onNavigate("daily") },
                )
            }
        }

        val activeDoc = docSheet
        if (activeDoc != null) {
            val current = documents.firstOrNull { it.id == activeDoc.id } ?: activeDoc
            ModalBottomSheet(
                onDismissRequest = { docSheet = null },
                containerColor = colors.card,
            ) {
                LazyColumn(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(colors.primarySoft),
                                contentAlignment = Alignment.Center,
                            ) { Text(docIcon(current), fontSize = 22.sp) }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(current.title.ifBlank { "未命名文档" }, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(docKindLabel(current.kind) + (if (current.encrypted) " · 已加密" else ""), style = MaterialTheme.typography.bodySmall, color = colors.secondaryText)
                            }
                        }
                        HorizontalDivider(color = colors.divider)
                    }
                    item {
                        ActionSheetRow(R.drawable.ic_qn_file_text, "打开") {
                            docSheet = null
                            requestOpenDoc(current)
                        }
                    }
                    item {
                        ActionSheetRow(
                            if (current.favorite) R.drawable.ic_qn_star else R.drawable.ic_qn_star,
                            if (current.favorite) "取消收藏" else "收藏",
                        ) {
                            vm.setFavorite(current.id, !current.favorite)
                            docSheet = current.copy(favorite = !current.favorite)
                        }
                    }
                    item {
                        ActionSheetRow(
                            R.drawable.ic_qn_pin,
                            if (current.pinned) "取消置顶" else "置顶",
                        ) {
                            vm.setPinned(current.id, !current.pinned)
                            docSheet = current.copy(pinned = !current.pinned)
                        }
                    }
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 16.dp, end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            QIcon(R.drawable.ic_qn_star, contentDescription = null, tint = colors.secondaryText, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(16.dp))
                            Text("评分", style = MaterialTheme.typography.bodyLarge, color = colors.text)
                            Spacer(Modifier.width(8.dp))
                            RatingStars(
                                rating = current.rating,
                                onRatingChange = { value ->
                                    vm.setRating(current.id, value)
                                    docSheet = current.copy(rating = value)
                                },
                            )
                        }
                    }
                    item {
                        ActionSheetRow(R.drawable.ic_qn_square_pen, "重命名") {
                            docSheet = null
                            renameDocTarget = current
                        }
                    }
                    item {
                        ActionSheetRow(R.drawable.ic_qne_move, "移动到…") {
                            docSheet = null
                            moveDocTarget = current
                        }
                    }
                    item {
                        ActionSheetRow(R.drawable.ic_qne_emoji_frequent, "图标与封面") {
                            docSheet = null
                            iconCoverTarget = current
                        }
                    }
                    item {
                        ActionSheetRow(R.drawable.ic_qn_copy, "复制文档") {
                            docSheet = null
                            vm.duplicateDocument(current.id)
                        }
                    }
                    item {
                        ActionSheetRow(R.drawable.ic_qn_import, "导出") {
                            docSheet = null
                            exportFormatDoc = current
                        }
                    }
                    if (current.kind == DocKind.DOC || current.kind == DocKind.MARKDOWN) {
                        item {
                            ActionSheetRow(R.drawable.ic_qn_library_stack, "添加到模板") {
                                docSheet = null
                                scope.launch {
                                    runCatching {
                                        container.repository.saveTemplate(null, current.title.ifBlank { "未命名模板" }, current.content)
                                    }.onSuccess { vm.showMessage("已添加为模板") }
                                        .onFailure { vm.showMessage(it.message ?: "保存模板失败") }
                                }
                            }
                        }
                    }
                    item {
                        ActionSheetRow(
                            if (current.encrypted) R.drawable.ic_qn_ft_lock else R.drawable.ic_qn_ft_lock,
                            if (current.encrypted) "解密文档" else "加密文档",
                        ) {
                            docSheet = null
                            passwordError = null
                            passwordRequest = if (current.encrypted) {
                                PasswordRequest(PwKind.DECRYPT_DOC, doc = current)
                            } else {
                                PasswordRequest(PwKind.ENCRYPT_DOC, doc = current)
                            }
                        }
                    }
                    item {
                        ActionSheetRow(R.drawable.ic_qn_bin, "移入回收站", danger = true) {
                            docSheet = null
                            deleteDocTarget = current
                        }
                    }
                    item { Spacer(Modifier.height(12.dp)) }
                }
            }
        }

        val activeFolder = folderSheet
        if (activeFolder != null) {
            val current = folders.firstOrNull { it.id == activeFolder.id } ?: activeFolder
            ModalBottomSheet(
                onDismissRequest = { folderSheet = null },
                containerColor = colors.card,
            ) {
                LazyColumn(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(folderColor(colors, current.id).copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center,
                            ) { QIcon(R.drawable.ic_qn_folder, contentDescription = null, tint = folderColor(colors, current.id)) }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(current.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text("文件夹" + (if (current.locked) " · 已加密" else ""), style = MaterialTheme.typography.bodySmall, color = colors.secondaryText)
                            }
                        }
                        HorizontalDivider(color = colors.divider)
                    }
                    item {
                        ActionSheetRow(R.drawable.ic_qn_folder_open, "打开文件夹") {
                            folderSheet = null
                            requestOpenFolder(current)
                        }
                    }
                    item {
                        ActionSheetRow(R.drawable.ic_qn_folder_plus, "新建子文件夹") {
                            folderSheet = null
                            createFolderParentId = current.id
                            createFolderDialog = true
                        }
                    }
                    item {
                        ActionSheetRow(R.drawable.ic_qn_file_text, "在此新建文档") {
                            folderSheet = null
                            vm.createDocument(DocKind.DOC, current.id, null, defaultTitle(DocKind.DOC))
                        }
                    }
                    item {
                        ActionSheetRow(R.drawable.ic_qn_square_pen, "重命名") {
                            folderSheet = null
                            renameFolderTarget = current
                        }
                    }
                    item {
                        ActionSheetRow(R.drawable.ic_qne_caret_up, "上移") {
                            vm.moveFolderOrder(current.id, true)
                            folderSheet = null
                        }
                    }
                    item {
                        ActionSheetRow(R.drawable.ic_qn_chevron_down, "下移") {
                            vm.moveFolderOrder(current.id, false)
                            folderSheet = null
                        }
                    }
                    item {
                        ActionSheetRow(R.drawable.ic_qne_move, "移动到…") {
                            folderSheet = null
                            moveFolderTarget = current
                        }
                    }
                    item {
                        ActionSheetRow(
                            if (current.locked) R.drawable.ic_qn_ft_lock else R.drawable.ic_qn_ft_lock,
                            if (current.locked) "解密文件夹" else "加密文件夹",
                        ) {
                            folderSheet = null
                            passwordError = null
                            passwordRequest = if (current.locked) {
                                PasswordRequest(PwKind.DECRYPT_FOLDER, folder = current)
                            } else {
                                PasswordRequest(PwKind.ENCRYPT_FOLDER, folder = current)
                            }
                        }
                    }
                    item {
                        ActionSheetRow(R.drawable.ic_qn_bin, "删除文件夹", danger = true) {
                            folderSheet = null
                            deleteFolderTarget = current
                        }
                    }
                    item { Spacer(Modifier.height(12.dp)) }
                }
            }
        }

        if (createFolderDialog) {
            QInputDialog(
                title = "新建文件夹",
                label = "文件夹名称",
                confirmLabel = "创建",
                initial = "",
                onConfirm = { name -> vm.createFolder(name, createFolderParentId) },
                onDismiss = { createFolderDialog = false },
            )
        }

        if (templatePicker) {
            AlertDialog(
                onDismissRequest = { templatePicker = false },
                title = { Text("从模板创建", fontWeight = FontWeight.SemiBold) },
                text = {
                    Column(modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp)) {
                        if (templates.isEmpty()) {
                            Text("还没有模板。可以在 设置 › 模板 中创建常用模板。", color = colors.secondaryText)
                        } else {
                            LazyColumn {
                                listItems(templates, key = { it.id }) { template ->
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable {
                                                templatePicker = false
                                                vm.createFromTemplate(template, vm.currentFolderId)
                                            }
                                            .padding(horizontal = 8.dp, vertical = 10.dp),
                                    ) {
                                        Text(template.name, style = MaterialTheme.typography.titleMedium, color = colors.text)
                                        Text(
                                            template.content.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty(),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.secondaryText,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    HorizontalDivider(color = colors.divider)
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        templatePicker = false
                        onNavigate("templates")
                    }) { Text("管理模板", color = colors.primary) }
                },
                dismissButton = { TextButton(onClick = { templatePicker = false }) { Text("取消", color = colors.secondaryText) } },
            )
        }

        renameDocTarget?.let { doc ->
            QInputDialog(
                title = "重命名文档",
                label = "标题",
                initial = doc.title,
                confirmLabel = "保存",
                onConfirm = { value ->
                    vm.renameDocument(doc.id, value)
                    renameDocTarget = null
                },
                onDismiss = { renameDocTarget = null },
            )
        }

        renameFolderTarget?.let { folder ->
            QInputDialog(
                title = "重命名文件夹",
                label = "名称",
                initial = folder.name,
                confirmLabel = "保存",
                onConfirm = { value ->
                    vm.renameFolder(folder.id, value)
                    renameFolderTarget = null
                },
                onDismiss = { renameFolderTarget = null },
            )
        }

        fun rememberMoveTarget(option: MoveOption) {
            val target = com.quietnext.android.data.MoveTarget(option.folderId, option.parentDocumentId, option.label)
            container.settingsStore.update { current ->
                val rest = current.moveRecent.filterNot {
                    it.folderId == target.folderId && it.parentDocumentId == target.parentDocumentId
                }
                current.copy(moveRecent = (listOf(target) + rest).take(8))
            }
        }

        moveDocTarget?.let { doc ->
            MoveTargetDialog(
                title = "移动「${doc.title.ifBlank { "未命名文档" }}」",
                options = buildMoveOptions(folders, documents, excludeDocumentId = doc.id),
                recent = settings.moveRecent,
                onSelect = { option ->
                    rememberMoveTarget(option)
                    vm.moveDocument(doc.id, option.folderId, option.parentDocumentId)
                },
                onDismiss = { moveDocTarget = null },
            )
        }

        moveFolderTarget?.let { folder ->
            MoveTargetDialog(
                title = "移动文件夹「${folder.name}」",
                options = buildMoveOptions(folders, documents, excludeFolderId = folder.id),
                recent = settings.moveRecent,
                onSelect = { option ->
                    rememberMoveTarget(option)
                    vm.moveFolder(folder.id, option.folderId)
                },
                onDismiss = { moveFolderTarget = null },
            )
        }

        iconCoverTarget?.let { doc ->
            IconCoverDialog(
                doc = doc,
                onSave = { icon, cover -> vm.setIconAndCover(doc.id, icon, cover) },
                onDismiss = { iconCoverTarget = null },
            )
        }

        deleteDocTarget?.let { doc ->
            ConfirmDialog(
                title = "移入回收站",
                message = "将「${doc.title.ifBlank { "未命名文档" }}」移入回收站？你之后可以在回收站恢复它。",
                confirmLabel = "移入回收站",
                danger = true,
                onConfirm = { vm.trashDocument(doc.id) },
                onDismiss = { deleteDocTarget = null },
            )
        }

        deleteFolderTarget?.let { folder ->
            ConfirmDialog(
                title = "删除文件夹",
                message = "删除文件夹「${folder.name}」？其中的文档会移入回收站，子文件夹也会一并删除。",
                confirmLabel = "删除",
                danger = true,
                onConfirm = { vm.deleteFolderConfirmed(folder) },
                onDismiss = { deleteFolderTarget = null },
            )
        }

        batchMoveIds?.let { ids ->
            MoveTargetDialog(
                title = "移动 ${ids.size} 篇文档",
                options = buildMoveOptions(folders, documents),
                recent = settings.moveRecent,
                onSelect = { option ->
                    rememberMoveTarget(option)
                    vm.batchMove(ids, option.folderId)
                },
                onDismiss = { batchMoveIds = null },
            )
        }

        if (showPlugins) {
        PluginsDialog(
            container = container,
            onDismiss = { showPlugins = false },
            onOpenDocument = { doc ->
                showPlugins = false
                onOpenDocument(doc)
            },
        )
    }

    batchDeleteIds?.let { ids ->
            ConfirmDialog(
                title = "批量移入回收站",
                message = "将选中的 ${ids.size} 篇文档移入回收站？",
                confirmLabel = "移入回收站",
                danger = true,
                onConfirm = { vm.batchTrash(ids) },
                onDismiss = { batchDeleteIds = null },
            )
        }

        exportFormatDoc?.let { doc ->
            AlertDialog(
                onDismissRequest = { exportFormatDoc = null },
                title = { Text("导出「${doc.title.ifBlank { "未命名文档" }}」", fontWeight = FontWeight.SemiBold) },
                text = {
                    Column {
                        if (doc.encrypted) {
                            Text("文档已加密，请先解密后再导出。", color = colors.danger)
                        } else {
                            container.exportManager.formatsFor(doc).forEach { format ->
                                ActionSheetRow(R.drawable.ic_qn_file_text, format.labelZh) {
                                    exportFormatDoc = null
                                    startExport(doc, format)
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { exportFormatDoc = null }) { Text("取消", color = colors.secondaryText) } },
            )
        }

        val request = passwordRequest
        if (request != null) {
            val doc = request.doc
            val folder = request.folder
            val requireConfirm = request.kind == PwKind.ENCRYPT_DOC || request.kind == PwKind.ENCRYPT_FOLDER
            val title = when (request.kind) {
                PwKind.OPEN_ENCRYPTED_DOC -> "打开加密文档"
                PwKind.UNLOCK_FOLDER -> "解锁加密文件夹"
                PwKind.DECRYPT_DOC -> "解密文档"
                PwKind.ENCRYPT_DOC -> "加密文档"
                PwKind.ENCRYPT_FOLDER -> "加密文件夹"
                PwKind.DECRYPT_FOLDER -> "解密文件夹"
            }
            val description = when (request.kind) {
                PwKind.OPEN_ENCRYPTED_DOC -> "输入密码解密并打开「${doc?.title.orEmpty()}」。文档将恢复为未加密状态。"
                PwKind.UNLOCK_FOLDER -> "输入密码解锁文件夹「${folder?.name.orEmpty()}」并解密其中内容。"
                PwKind.DECRYPT_DOC -> "输入密码解密「${doc?.title.orEmpty()}」，解密后内容会恢复为普通文档。"
                PwKind.ENCRYPT_DOC -> "使用 AES-256-GCM 加密「${doc?.title.orEmpty()}」的正文与历史版本，需要此密码才能再次打开。"
                PwKind.ENCRYPT_FOLDER -> "加密文件夹「${folder?.name.orEmpty()}」内所有文档。请妥善记住密码，忘记密码将无法恢复。"
                PwKind.DECRYPT_FOLDER -> "输入密码解密文件夹「${folder?.name.orEmpty()}」内的所有内容。"
            }
            PasswordDialog(
                title = title,
                description = description,
                confirmLabel = when (request.kind) {
                    PwKind.ENCRYPT_DOC, PwKind.ENCRYPT_FOLDER -> "加密"
                    PwKind.OPEN_ENCRYPTED_DOC -> "解密并打开"
                    PwKind.UNLOCK_FOLDER -> "解锁"
                    else -> "解密"
                },
                initialPassword = if (requireConfirm) settings.unifiedPassword else "",
                requireConfirmation = requireConfirm,
                errorText = passwordError,
                loading = passwordBusy,
                onConfirm = ::submitPassword,
                onDismiss = {
                    if (!passwordBusy) {
                        passwordRequest = null
                        passwordError = null
                    }
                },
            )
        }
    }
}

private fun defaultTitle(kind: String): String = when (kind) {
    DocKind.TABLE -> "未命名多维表格"
    DocKind.BOARD -> "未命名画板"
    DocKind.MARKDOWN -> "未命名 Markdown"
    else -> "未命名文档"
}

@Composable
private fun QInputDialog(
    title: String,
    label: String,
    confirmLabel: String,
    initial: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember { mutableStateOf(initial) }
    val colors = useQuietColors()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.SemiBold) },
        text = {
            androidx.compose.material3.OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
            )
        },
        confirmButton = {
            TextButton(onClick = {
                if (value.isNotBlank()) {
                    onConfirm(value.trim())
                    onDismiss()
                }
            }, enabled = value.isNotBlank()) { Text(confirmLabel, color = colors.primary, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = colors.secondaryText) } },
    )
}

@Composable
fun ActionSheetRow(
    icon: Int,
    label: String,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = useQuietColors()
    val tint = if (danger) colors.danger else colors.text
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        QIcon(icon, contentDescription = null, tint = if (danger) colors.danger else colors.secondaryText, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = tint)
    }
}

@Composable
private fun HomeSidebar(
    vm: HomeViewModel,
    folders: List<FolderEntity>,
    documents: List<DocumentEntity>,
    trashCount: Int,
    applySafeInsets: Boolean,
    modifier: Modifier,
    onCloseDrawer: () -> Unit,
    onNavigate: (String) -> Unit,
    onRequestOpenDoc: (DocumentEntity) -> Unit,
    onRequestOpenFolder: (FolderEntity, Boolean) -> Unit,
    onShowDocSheet: (DocumentEntity) -> Unit,
    onShowFolderSheet: (FolderEntity) -> Unit,
    onNewFolder: () -> Unit,
    onNewDoc: (String, String?) -> Unit,
) {
    val colors = useQuietColors()
    val rowModifier = if (applySafeInsets) {
        Modifier.statusBarsPadding().navigationBarsPadding()
    } else {
        Modifier.navigationBarsPadding()
    }
    val sidebarScroll = rememberScrollState()
    val sidebarDocs = documents.filter { it.kind != DocKind.EPUB }
    Column(
        modifier = modifier
            .background(Brush.verticalGradient(listOf(colors.sidebarTop, colors.sidebarBottom)))
            .then(rowModifier)
            .padding(horizontal = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(34.dp).clip(RoundedCornerShape(9.dp)).background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_app_logo),
                    contentDescription = "QuietNext",
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.width(10.dp))
            Text("QuietNext", style = MaterialTheme.typography.titleLarge, color = colors.text, fontWeight = FontWeight.Bold)
        }
        Column(modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(sidebarScroll)) {
        SidebarNavRow(
            icon = R.drawable.ic_qn_home,
            label = "主页",
            selected = vm.currentFolderId == null && vm.selectedTab == "documents",
            onClick = {
                vm.openFolderInHome(null)
                vm.selectTab("documents")
                onCloseDrawer()
            },
        )
        SidebarNavRow(
            icon = R.drawable.ic_qn_calendar,
            label = "日历",
            onClick = {
                onCloseDrawer()
                onNavigate("calendar")
            },
        )
        SidebarNavRow(
            icon = R.drawable.ic_qn_review,
            label = "复习",
            onClick = {
                onCloseDrawer()
                onNavigate("review")
            },
        )
        SidebarNavRow(
            icon = R.drawable.ic_qn_library_stack,
            label = "阅读",
            onClick = {
                onCloseDrawer()
                onNavigate("reading")
            },
        )
        SidebarNavRow(
            icon = R.drawable.ic_qn_shuffle,
            label = "随机打开",
            onClick = {
                onCloseDrawer()
                vm.randomOpen()
            },
        )
        SidebarNavRow(
            icon = R.drawable.ic_qn_bin,
            label = "回收站",
            badge = trashCount.toString().takeIf { trashCount > 0 },
            onClick = {
                onCloseDrawer()
                onNavigate("trash")
            },
        )
        SidebarNavRow(
            icon = R.drawable.ic_qn_library_stack,
            label = "模板",
            onClick = {
                onCloseDrawer()
                onNavigate("templates")
            },
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "我的文档",
                style = MaterialTheme.typography.labelLarge,
                color = colors.secondaryText,
                modifier = Modifier.weight(1f),
            )
            QIconButton(
                icon = R.drawable.ic_qn_folder_plus,
                contentDescription = "新建文件夹",
                onClick = {
                    onCloseDrawer()
                    onNewFolder()
                },
                tint = colors.secondaryText,
            )
            QIconButton(
                icon = R.drawable.ic_qn_plus,
                contentDescription = "新建文档",
                onClick = {
                    onCloseDrawer()
                    onNewDoc(DocKind.DOC, vm.currentFolderId)
                },
                tint = colors.secondaryText,
            )
        }
        Column(modifier = Modifier.fillMaxWidth()) {
            SidebarFolderBranch(
                vm = vm,
                folders = folders,
                documents = sidebarDocs,
                parentId = null,
                depth = 0,
                onRequestOpenDoc = onRequestOpenDoc,
                onRequestOpenFolder = onRequestOpenFolder,
                onShowDocSheet = onShowDocSheet,
                onShowFolderSheet = onShowFolderSheet,
                onCloseDrawer = onCloseDrawer,
            )
            val rootDocs = sidebarDocs
                .filter { it.folderId == null && it.parentId == null }
                .sortedWith(compareByDescending<DocumentEntity> { it.pinned }.thenBy { it.sortOrder }.thenBy { it.title.lowercase() })
            rootDocs.forEach { doc ->
                SidebarDocBranch(
                    documents = documents,
                    doc = doc,
                    depth = 0,
                    onRequestOpenDoc = onRequestOpenDoc,
                    onShowDocSheet = onShowDocSheet,
                    onCloseDrawer = onCloseDrawer,
                )
            }
            if (folders.isEmpty() && sidebarDocs.isEmpty()) {
                Text(
                    text = "还没有文档，点击 + 开始。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.secondaryText,
                    modifier = Modifier.padding(12.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
        }
        }
        HorizontalDivider(color = colors.divider.copy(alpha = 0.6f))
        SidebarNavRow(
            icon = R.drawable.ic_qn_settings_gear,
            label = "设置",
            onClick = {
                onCloseDrawer()
                onNavigate("settings")
            },
        )
    }
}

@Composable
private fun SidebarFolderBranch(
    vm: HomeViewModel,
    folders: List<FolderEntity>,
    documents: List<DocumentEntity>,
    parentId: String?,
    depth: Int,
    onRequestOpenDoc: (DocumentEntity) -> Unit,
    onRequestOpenFolder: (FolderEntity, Boolean) -> Unit,
    onShowDocSheet: (DocumentEntity) -> Unit,
    onShowFolderSheet: (FolderEntity) -> Unit,
    onCloseDrawer: () -> Unit,
) {
    val childFolders = folders
        .filter { it.parentId == parentId }
        .sortedWith(compareBy<FolderEntity> { it.sortOrder }.thenBy { it.name.lowercase() })
    childFolders.forEach { folder ->
        val expanded = folder.id in vm.expandedFolders && !folder.locked
        SidebarFolderRow(
            folder = folder,
            depth = depth,
            expanded = expanded,
            selected = vm.currentFolderId == folder.id && vm.selectedTab == "documents",
            onToggle = {
                if (folder.locked) onRequestOpenFolder(folder, true) else vm.toggleFolderExpanded(folder.id)
            },
            onClick = {
                onCloseDrawer()
                onRequestOpenFolder(folder, false)
            },
            onMenu = { onShowFolderSheet(folder) },
        )
        if (expanded) {
            SidebarFolderBranch(
                vm = vm,
                folders = folders,
                documents = documents,
                parentId = folder.id,
                depth = (depth + 1).coerceAtMost(4),
                onRequestOpenDoc = onRequestOpenDoc,
                onRequestOpenFolder = onRequestOpenFolder,
                onShowDocSheet = onShowDocSheet,
                onShowFolderSheet = onShowFolderSheet,
                onCloseDrawer = onCloseDrawer,
            )
            val directDocs = documents
                .filter { it.folderId == folder.id && it.parentId == null }
                .sortedWith(compareByDescending<DocumentEntity> { it.pinned }.thenBy { it.sortOrder }.thenBy { it.title.lowercase() })
            directDocs.forEach { doc ->
                SidebarDocBranch(
                    documents = documents,
                    doc = doc,
                    depth = (depth + 1).coerceAtMost(4),
                    onRequestOpenDoc = onRequestOpenDoc,
                    onShowDocSheet = onShowDocSheet,
                    onCloseDrawer = onCloseDrawer,
                )
            }
        }
    }
}

@Composable
private fun SidebarFolderRow(
    folder: FolderEntity,
    depth: Int,
    expanded: Boolean,
    selected: Boolean,
    onToggle: () -> Unit,
    onClick: () -> Unit,
    onMenu: () -> Unit,
) {
    val colors = useQuietColors()
    val tint = folderColor(colors, folder.id)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = (depth * 9).coerceAtMost(30).dp)
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) colors.primary.copy(alpha = 0.14f) else Color.Transparent),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(48.dp).clickable(onClick = onToggle),
            contentAlignment = Alignment.Center,
        ) {
            QIcon(
                icon = if (expanded) R.drawable.ic_qn_chevron_down else R.drawable.ic_qn_chevron_right,
                contentDescription = if (expanded) "折叠文件夹" else "展开文件夹",
                tint = colors.secondaryText,
                modifier = Modifier.size(20.dp),
            )
        }
        Row(
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).clickable(onClick = onClick),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            QIcon(
                icon = if (expanded) R.drawable.ic_qn_folder_open else R.drawable.ic_qn_folder,
                contentDescription = null,
                tint = if (folder.locked) colors.warning else tint,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(8.dp))
            if (folder.locked) {
                QIcon(R.drawable.ic_qn_ft_lock, contentDescription = "已加密", tint = colors.warning, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
            }
            Text(
                text = folder.name,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.text,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        QIconButton(
            icon = R.drawable.ic_qn_ellipsis,
            contentDescription = "文件夹操作",
            onClick = onMenu,
            tint = colors.secondaryText,
        )
    }
}

@Composable
private fun SidebarDocBranch(
    documents: List<DocumentEntity>,
    doc: DocumentEntity,
    depth: Int,
    onRequestOpenDoc: (DocumentEntity) -> Unit,
    onShowDocSheet: (DocumentEntity) -> Unit,
    onCloseDrawer: () -> Unit,
) {
    SidebarDocRow(
        doc = doc,
        depth = depth,
        onClick = {
            onCloseDrawer()
            onRequestOpenDoc(doc)
        },
        onMenu = { onShowDocSheet(doc) },
    )
    if (depth < 4) {
        documents.filter { it.parentId == doc.id }
            .sortedWith(compareByDescending<DocumentEntity> { it.pinned }.thenBy { it.sortOrder }.thenBy { it.title.lowercase() })
            .forEach { child ->
                SidebarDocBranch(documents, child, depth + 1, onRequestOpenDoc, onShowDocSheet, onCloseDrawer)
            }
    }
}

@Composable
private fun SidebarDocRow(
    doc: DocumentEntity,
    depth: Int,
    onClick: () -> Unit,
    onMenu: () -> Unit,
) {
    val colors = useQuietColors()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = (depth * 9).coerceAtMost(30).dp)
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            if (doc.encrypted) {
                QIcon(R.drawable.ic_qn_ft_lock, contentDescription = "已加密", tint = colors.warning, modifier = Modifier.size(18.dp))
            } else {
                Text(docIcon(doc).take(2), fontSize = 17.sp)
            }
        }
        Column(modifier = Modifier.weight(1f).padding(end = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = doc.title.ifBlank { "未命名文档" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (doc.pinned) {
                    Spacer(Modifier.width(4.dp))
                    QIcon(R.drawable.ic_qn_pin, contentDescription = "已置顶", tint = colors.pinned, modifier = Modifier.size(13.dp))
                }
                if (doc.favorite) {
                    Spacer(Modifier.width(3.dp))
                    QIcon(R.drawable.ic_qn_star, contentDescription = "已收藏", tint = Color(0xFFFFB400), modifier = Modifier.size(13.dp))
                }
            }
        }
        QIconButton(
            icon = R.drawable.ic_qn_ellipsis,
            contentDescription = "文档操作",
            onClick = onMenu,
            tint = colors.secondaryText,
        )
    }
}

@Composable
private fun SidebarNavRow(
    icon: Int,
    label: String,
    selected: Boolean = false,
    badge: String? = null,
    onClick: () -> Unit,
) {
    val colors = useQuietColors()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) colors.primary.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        QIcon(icon, contentDescription = null, tint = colors.primary, modifier = Modifier.size(21.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (selected) colors.primary else colors.text,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.weight(1f),
        )
        if (badge != null) {
            Text(
                text = badge,
                style = MaterialTheme.typography.labelMedium,
                color = colors.secondaryText,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(colors.hover).padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun HomeMain(
    container: AppContainer,
    vm: HomeViewModel,
    folders: List<FolderEntity>,
    documents: List<DocumentEntity>,
    snackbarHostState: SnackbarHostState,
    showMenuButton: Boolean,
    onOpenMenu: () -> Unit,
    onOpenDocument: (DocumentEntity) -> Unit,
    onNavigate: (String) -> Unit,
    onRequestOpenDoc: (DocumentEntity) -> Unit,
    onRequestOpenFolder: (FolderEntity) -> Unit,
    onShowDocSheet: (DocumentEntity) -> Unit,
    onShowFolderSheet: (FolderEntity) -> Unit,
    onNewFolder: (String?) -> Unit,
    onCreateQuick: (String, String?) -> Unit,
    onShowTemplates: () -> Unit,
    onImport: () -> Unit,
    onRequestBatchMove: (Set<String>) -> Unit,
    onRequestBatchDelete: (Set<String>) -> Unit,
    onShowExportFormat: (DocumentEntity) -> Unit,
    onOpenPlugins: () -> Unit,
    onOpenDaily: () -> Unit,
) {
    val colors = useQuietColors()
    val context = LocalContext.current
    var createMenuOpen by remember { mutableStateOf(false) }
    var sortMenuOpen by remember { mutableStateOf(false) }

    val currentFolderId = vm.currentFolderId
    val currentFolder = folders.firstOrNull { it.id == currentFolderId }
    val path = folderPath(folders, currentFolderId)
    val visibleFolders: List<FolderEntity>
    val baseDocs: List<DocumentEntity>
    val nonBooks = documents.filter { it.kind != DocKind.EPUB }
    when (vm.selectedTab) {
        "books" -> {
            visibleFolders = emptyList()
            baseDocs = documents.filter { it.kind == DocKind.EPUB }
        }
        "recent" -> {
            visibleFolders = emptyList()
            baseDocs = nonBooks.filter { it.lastOpenedAt > 0L }
        }
        "favorite" -> {
            visibleFolders = emptyList()
            baseDocs = nonBooks.filter { it.favorite }
        }
        "rating" -> {
            visibleFolders = emptyList()
            baseDocs = nonBooks.filter { it.rating >= vm.minRating }
        }
        else -> {
            visibleFolders = folders.filter { it.parentId == currentFolderId }
                .sortedWith(compareBy<FolderEntity> { it.sortOrder }.thenBy { it.name.lowercase() })
            baseDocs = nonBooks.filter { it.folderId == currentFolderId && it.parentId == null }
        }
    }
    val sortedDocs = remember(baseDocs, vm.sortMode, vm.selectedTab, vm.minRating) {
        val comparator: Comparator<DocumentEntity> = when (vm.sortMode) {
            "updated" -> compareByDescending { it.updatedAt }
            "opened" -> compareByDescending { it.lastOpenedAt }
            "created" -> compareByDescending { it.createdAt }
            "title" -> compareBy { it.title.lowercase() }
            "rating" -> compareByDescending<DocumentEntity> { it.rating }.thenByDescending { it.updatedAt }
            else -> {
                if (vm.selectedTab == "rating") compareByDescending<DocumentEntity> { it.rating }.thenByDescending { it.updatedAt }
                else compareBy<DocumentEntity> { it.sortOrder }.thenByDescending { it.updatedAt }
            }
        }
        baseDocs.sortedWith(compareByDescending<DocumentEntity> { it.pinned }.then(comparator))
    }
    val visibleDocIds = sortedDocs.map { it.id }.toSet()
    val allSelected = visibleDocIds.isNotEmpty() && vm.selectedIds.containsAll(visibleDocIds)

    val title = when {
        vm.manageMode -> "已选择 ${vm.selectedIds.size} 项"
        vm.selectedTab == "documents" -> currentFolder?.name ?: "主页"
        vm.selectedTab == "recent" -> "最近阅读"
        vm.selectedTab == "favorite" -> "收藏"
        vm.selectedTab == "books" -> "我的图书"
        else -> "评分"
    }

    Box(modifier = Modifier.fillMaxSize().background(colors.page)) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .heightIn(min = 60.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showMenuButton) {
                    QIconButton(R.drawable.ic_qn_panel_left_open, "打开侧栏", onClick = onOpenMenu)
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.text,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = if (showMenuButton) 0.dp else 10.dp, end = 6.dp),
                )
                if (vm.manageMode) {
                    if (visibleDocIds.isNotEmpty()) {
                        TextButton(onClick = {
                            if (allSelected) vm.selectedIds = emptySet() else vm.selectAll(visibleDocIds)
                        }) { Text(if (allSelected) "取消全选" else "全选", color = colors.primary) }
                    }
                    TextButton(onClick = { vm.clearSelection() }) { Text("完成", color = colors.primary) }
                } else {
                    BoxWithConstraints {
                        if (maxWidth >= 520.dp) {
                            Row(
                                modifier = Modifier
                                    .heightIn(min = 44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(colors.tableHeader)
                                    .clickable { onNavigate("search") }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                QIcon(R.drawable.ic_qn_search, contentDescription = null, tint = colors.secondaryText, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("搜索文档…", color = colors.secondaryText, style = MaterialTheme.typography.bodyMedium)
                            }
                            Spacer(Modifier.width(4.dp))
                        } else {
                            QIconButton(R.drawable.ic_qn_search, "搜索", onClick = { onNavigate("search") })
                        }
                    }
                    QTextButton(
                        text = "每日",
                        onClick = onOpenDaily,
                        icon = R.drawable.ic_qn_calendar,
                    )
                    QIconButton(R.drawable.ic_qn_plugins, "插件", onClick = onOpenPlugins)
                    Box {
                        QIconButton(R.drawable.ic_qn_plus, "新建", onClick = { createMenuOpen = true })
                        DropdownMenu(expanded = createMenuOpen, onDismissRequest = { createMenuOpen = false }) {
                            CreateMenuItem(icon = R.drawable.ic_qn_file_text, label = "新文档") {
                                createMenuOpen = false
                                onCreateQuick(DocKind.DOC, currentFolderId)
                            }
                            CreateMenuItem(icon = R.drawable.ic_qn_file_text, label = "Markdown 文档") {
                                createMenuOpen = false
                                onCreateQuick(DocKind.MARKDOWN, currentFolderId)
                            }
                            CreateMenuItem(icon = R.drawable.ic_qne_table, label = "多维表格") {
                                createMenuOpen = false
                                onCreateQuick(DocKind.TABLE, currentFolderId)
                            }
                            CreateMenuItem(icon = R.drawable.ic_qn_square_pen, label = "画板") {
                                createMenuOpen = false
                                onCreateQuick(DocKind.BOARD, currentFolderId)
                            }
                            CreateMenuItem(icon = R.drawable.ic_qn_folder_plus, label = "文件夹") {
                                createMenuOpen = false
                                onNewFolder(currentFolderId)
                            }
                            CreateMenuItem(icon = R.drawable.ic_qn_library_stack, label = "从模板创建") {
                                createMenuOpen = false
                                onShowTemplates()
                            }
                            CreateMenuItem(icon = R.drawable.ic_qn_import, label = "导入文件") {
                                createMenuOpen = false
                                onImport()
                            }
                            CreateMenuItem(icon = R.drawable.ic_qn_globe, label = "导入浏览器书签") {
                                createMenuOpen = false
                                onImport()
                            }
                        }
                    }
                }
            }

            if (vm.selectedTab == "documents" && currentFolderId != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BreadcrumbButton("主页") { vm.openFolderInHome(null) }
                    path.forEach { folder ->
                        Text("›", color = colors.tertiaryText, modifier = Modifier.padding(horizontal = 2.dp))
                        BreadcrumbButton(folder.name) { vm.openFolderInHome(folder.id) }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HomeTabPill("我的文档", vm.selectedTab == "documents") { vm.selectTab("documents") }
                HomeTabPill("我的图书", vm.selectedTab == "books") { vm.selectTab("books") }
                HomeTabPill("最近阅读", vm.selectedTab == "recent") { vm.selectTab("recent") }
                HomeTabPill("收藏", vm.selectedTab == "favorite") { vm.selectTab("favorite") }
                HomeTabPill("评分", vm.selectedTab == "rating") { vm.selectTab("rating") }
            }

            if (vm.selectedTab == "rating") {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("至少", style = MaterialTheme.typography.bodySmall, color = colors.secondaryText)
                    Spacer(Modifier.width(6.dp))
                    for (star in 1..5) {
                        HomeTabPill("$star ★", vm.minRating == star) { vm.minRating = star }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { sortMenuOpen = true }
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        QIcon(R.drawable.ic_qne_view_settings, contentDescription = null, tint = colors.secondaryText, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(sortLabel(vm.sortMode), style = MaterialTheme.typography.bodyMedium, color = colors.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        QIcon(R.drawable.ic_qn_chevron_down, contentDescription = null, tint = colors.secondaryText, modifier = Modifier.size(18.dp))
                    }
                    DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                        listOf(
                            "manual" to "手动排序",
                            "updated" to "最近更新",
                            "opened" to "最近阅读",
                            "created" to "创建时间",
                            "title" to "标题",
                            "rating" to "评分（最高优先）",
                        ).forEach { (mode, label) ->
                            DropdownMenuItem(
                                text = { Text(label) },
                                leadingIcon = {
                                    if (vm.sortMode == mode) QIcon(R.drawable.ic_qn_check, contentDescription = null, tint = colors.primary)
                                    else Spacer(Modifier.size(24.dp))
                                },
                                onClick = {
                                    vm.sortMode = mode
                                    sortMenuOpen = false
                                },
                            )
                        }
                    }
                }
                QIconButton(
                    icon = R.drawable.ic_qn_todo_check,
                    contentDescription = "批量管理",
                    onClick = { vm.toggleManageMode() },
                    selected = vm.manageMode,
                )
                QIconButton(
                    icon = R.drawable.ic_qn_view_grid,
                    contentDescription = "网格视图",
                    onClick = { vm.viewMode = "grid" },
                    selected = vm.viewMode == "grid",
                )
                QIconButton(
                    icon = R.drawable.ic_qn_view_list,
                    contentDescription = "列表视图",
                    onClick = { vm.viewMode = "list" },
                    selected = vm.viewMode == "list",
                )
            }

            val contentModifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .then(if (vm.manageMode) Modifier else Modifier.navigationBarsPadding())
            if (visibleFolders.isEmpty() && sortedDocs.isEmpty()) {
                val (emptyTitle, emptyText) = when (vm.selectedTab) {
                    "recent" -> "还没有最近阅读" to "打开过的文档会出现在这里。"
                    "favorite" -> "还没有收藏" to "点击文档菜单中的收藏，把常用内容放到这里。"
                    "rating" -> "没有符合条件的文档" to "给文档评分后，可以按星级筛选。"
                    "books" -> "书架还是空的" to "添加 EPUB 图书后，它会保存在文档库的「阅读」中并随库同步。"
                    else -> "这个位置还没有内容" to "点击右上角的 + 新建文档、多维表格、画板，或导入文件。"
                }
                Column(
                    modifier = Modifier.fillMaxSize().padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        modifier = Modifier.size(72.dp).clip(CircleShape).background(colors.primarySoft),
                        contentAlignment = Alignment.Center,
                    ) {
                        QIcon(R.drawable.ic_qn_file_text, contentDescription = null, tint = colors.primary, modifier = Modifier.size(32.dp))
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(emptyTitle, style = MaterialTheme.typography.titleMedium, color = colors.text)
                    Spacer(Modifier.height(6.dp))
                    Text(emptyText, style = MaterialTheme.typography.bodyMedium, color = colors.secondaryText, textAlign = TextAlign.Center)
                    if (vm.selectedTab == "documents") {
                        Spacer(Modifier.height(16.dp))
                        QTextButton("新建文档", onClick = { onCreateQuick(DocKind.DOC, currentFolderId) }, primary = true, icon = R.drawable.ic_qn_plus)
                    } else if (vm.selectedTab == "books") {
                        Spacer(Modifier.height(16.dp))
                        QTextButton("添加图书", onClick = onImport, primary = true, icon = R.drawable.ic_qn_plus)
                    }
                }
            } else if (vm.selectedTab == "books") {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 150.dp),
                    modifier = contentModifier,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    gridItems(sortedDocs, key = { "book:${it.id}" }) { book ->
                        ReadingBookTile(
                            book = book,
                            nowMs = System.currentTimeMillis(),
                            onOpen = { onRequestOpenDoc(book) },
                            onRename = { onShowDocSheet(book) },
                            onDelete = { onShowDocSheet(book) },
                        )
                    }
                }
            } else if (vm.viewMode == "grid") {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 148.dp),
                    modifier = contentModifier,
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    gridItems(visibleFolders, key = { "folder:${it.id}" }) { folder ->
                        FolderCard(
                            folder = folder,
                            itemCount = folderItemCount(folder.id, folders, documents),
                            onClick = { onRequestOpenFolder(folder) },
                            onMenu = { onShowFolderSheet(folder) },
                        )
                    }
                    gridItems(sortedDocs, key = { "doc:${it.id}" }) { doc ->
                        DocCard(
                            doc = doc,
                            selected = doc.id in vm.selectedIds,
                            manageMode = vm.manageMode,
                            onClick = {
                                if (vm.manageMode) vm.toggleSelection(doc.id) else onRequestOpenDoc(doc)
                            },
                            onLongClick = { onShowDocSheet(doc) },
                            onMenu = { onShowDocSheet(doc) },
                            onToggleSelect = { vm.toggleSelection(doc.id) },
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = contentModifier,
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listItems(visibleFolders, key = { "folder:${it.id}" }) { folder ->
                        FolderListRow(
                            folder = folder,
                            itemCount = folderItemCount(folder.id, folders, documents),
                            onClick = { onRequestOpenFolder(folder) },
                            onLongClick = { onShowFolderSheet(folder) },
                            onMenu = { onShowFolderSheet(folder) },
                        )
                    }
                    listItems(sortedDocs, key = { "doc:${it.id}" }) { doc ->
                        DocListRow(
                            doc = doc,
                            selected = doc.id in vm.selectedIds,
                            manageMode = vm.manageMode,
                            onClick = {
                                if (vm.manageMode) vm.toggleSelection(doc.id) else onRequestOpenDoc(doc)
                            },
                            onLongClick = { onShowDocSheet(doc) },
                            onMenu = { onShowDocSheet(doc) },
                            onToggleSelect = { vm.toggleSelection(doc.id) },
                        )
                    }
                }
            }

            if (vm.manageMode) {
                Surface(color = colors.card, shadowElevation = 3.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth().navigationBarsPadding().heightIn(min = 60.dp).padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BatchActionButton(R.drawable.ic_qn_star, "收藏", enabled = vm.selectedIds.isNotEmpty()) {
                            vm.batchFavorite(vm.selectedIds)
                        }
                        BatchActionButton(R.drawable.ic_qne_move, "移动", enabled = vm.selectedIds.isNotEmpty()) {
                            onRequestBatchMove(vm.selectedIds)
                        }
                        BatchActionButton(R.drawable.ic_qn_sort_up, "上移", enabled = vm.selectedIds.isNotEmpty()) {
                            vm.batchMoveOrder(vm.selectedIds, true)
                        }
                        BatchActionButton(R.drawable.ic_qn_sort_down, "下移", enabled = vm.selectedIds.isNotEmpty()) {
                            vm.batchMoveOrder(vm.selectedIds, false)
                        }
                        BatchActionButton(R.drawable.ic_qn_bin, "删除", enabled = vm.selectedIds.isNotEmpty(), danger = true) {
                            onRequestBatchDelete(vm.selectedIds)
                        }
                        BatchActionButton(R.drawable.ic_qn_x, "取消", enabled = true) {
                            vm.clearSelection()
                        }
                    }
                }
            }
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = if (vm.manageMode) 88.dp else 12.dp)
                .padding(horizontal = 12.dp),
        )
    }
}

private fun sortLabel(mode: String): String = when (mode) {
    "updated" -> "排序：最近更新"
    "opened" -> "排序：最近阅读"
    "created" -> "排序：创建时间"
    "title" -> "排序：标题"
    "rating" -> "排序：评分"
    else -> "排序：手动排序"
}

private fun folderItemCount(folderId: String, folders: List<FolderEntity>, documents: List<DocumentEntity>): Int {
    return folders.count { it.parentId == folderId } + documents.count { it.folderId == folderId }
}

@Composable
private fun CreateMenuItem(icon: Int, label: String, onClick: () -> Unit) {
    val colors = useQuietColors()
    DropdownMenuItem(
        text = { Text(label) },
        leadingIcon = { QIcon(icon, contentDescription = null, tint = colors.secondaryText) },
        onClick = onClick,
    )
}

@Composable
private fun HomeTabPill(text: String, selected: Boolean, onClick: () -> Unit) {
    val colors = useQuietColors()
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .padding(horizontal = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(if (selected) colors.primarySoft else Color.Transparent)
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = if (selected) colors.primary else colors.secondaryText,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun BreadcrumbButton(text: String, onClick: () -> Unit) {
    val colors = useQuietColors()
    Box(
        modifier = Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.bodySmall, color = colors.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 140.dp))
    }
}

@Composable
private fun RowScope.BatchActionButton(
    icon: Int,
    label: String,
    enabled: Boolean,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = useQuietColors()
    val tint = when {
        !enabled -> colors.tertiaryText.copy(alpha = 0.5f)
        danger -> colors.danger
        else -> colors.text
    }
    Column(
        modifier = Modifier
            .weight(1f)
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        QIcon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(21.dp))
        Spacer(Modifier.height(2.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = tint)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DocCard(
    doc: DocumentEntity,
    selected: Boolean,
    manageMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMenu: () -> Unit,
    onToggleSelect: () -> Unit,
) {
    val colors = useQuietColors()
    val shape = RoundedCornerShape(14.dp)
    val cover = coverBrush(colors, doc.cover) ?: Brush.linearGradient(listOf(colors.primarySoft, colors.page))
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(196.dp)
            .clip(shape)
            .background(colors.card)
            .border(if (selected) 2.dp else 1.dp, if (selected) colors.primary else colors.divider, shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(60.dp).background(cover).padding(start = 10.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(colors.page.copy(alpha = 0.86f)),
                contentAlignment = Alignment.Center,
            ) {
                if (doc.encrypted) QIcon(R.drawable.ic_qn_ft_lock, contentDescription = "已加密", tint = colors.warning, modifier = Modifier.size(20.dp))
                else Text(docIcon(doc).take(2), fontSize = 20.sp)
            }
            Spacer(Modifier.weight(1f))
            if (doc.pinned) QIcon(R.drawable.ic_qn_pin, contentDescription = "已置顶", tint = colors.pinned, modifier = Modifier.size(16.dp))
            if (doc.favorite) {
                Spacer(Modifier.width(4.dp))
                QIcon(R.drawable.ic_qn_star, contentDescription = "已收藏", tint = Color(0xFFFFB400), modifier = Modifier.size(16.dp))
            }
            if (manageMode) {
                Box(
                    modifier = Modifier.size(48.dp).clickable(onClick = onToggleSelect),
                    contentAlignment = Alignment.Center,
                ) {
                    Checkbox(checked = selected, onCheckedChange = { onToggleSelect() }, modifier = Modifier.size(36.dp))
                }
            } else {
                QIconButton(
                    icon = R.drawable.ic_qn_ellipsis,
                    contentDescription = "文档操作",
                    onClick = onMenu,
                    tint = colors.text,
                )
            }
        }
        Column(modifier = Modifier.weight(1f).padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 10.dp)) {
            Text(
                text = doc.title.ifBlank { "未命名文档" },
                style = MaterialTheme.typography.titleMedium,
                color = colors.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = cardExcerpt(doc),
                style = MaterialTheme.typography.bodySmall,
                color = colors.secondaryText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = docKindLabel(doc.kind) + " · " + relativeTime(doc.updatedAt),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.tertiaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (doc.rating > 0) {
                    RatingStars(rating = doc.rating, size = 12.dp)
                }
            }
        }
    }
}

fun cardExcerpt(doc: DocumentEntity): String {
    if (doc.encrypted) return "已加密内容，打开时需要输入密码。"
    if (doc.excerpt.isNotBlank()) return doc.excerpt
    return when (doc.kind) {
        DocKind.TABLE -> "表格、看板、画廊与时间轴视图"
        DocKind.BOARD -> "自由绘制、便签、箭头与图片"
        else -> "空白文档"
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderCard(
    folder: FolderEntity,
    itemCount: Int,
    onClick: () -> Unit,
    onMenu: () -> Unit,
) {
    val colors = useQuietColors()
    val tint = folderColor(colors, folder.id)
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(150.dp)
            .clip(shape)
            .background(colors.card)
            .border(1.dp, colors.divider, shape)
            .combinedClickable(onClick = onClick, onLongClick = onMenu),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(76.dp)
                .background(Brush.linearGradient(listOf(tint.copy(alpha = 0.25f), tint.copy(alpha = 0.08f))))
                .padding(start = 12.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            QIcon(
                icon = if (folder.locked) R.drawable.ic_qn_ft_lock else R.drawable.ic_qn_folder,
                contentDescription = null,
                tint = if (folder.locked) colors.warning else tint,
                modifier = Modifier.size(38.dp),
            )
            Spacer(Modifier.weight(1f))
            QIconButton(
                icon = R.drawable.ic_qn_ellipsis,
                contentDescription = "文件夹操作",
                onClick = onMenu,
                tint = colors.text,
            )
        }
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(
                text = folder.name,
                style = MaterialTheme.typography.titleMedium,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "$itemCount 项 · " + (if (folder.locked) "已加密文件夹" else "文件夹"),
                style = MaterialTheme.typography.bodySmall,
                color = colors.secondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderListRow(
    folder: FolderEntity,
    itemCount: Int,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMenu: () -> Unit,
) {
    val colors = useQuietColors()
    val tint = folderColor(colors, folder.id)
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clip(shape)
            .background(colors.card)
            .border(1.dp, colors.divider, shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(start = 12.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) {
            QIcon(if (folder.locked) R.drawable.ic_qn_ft_lock else R.drawable.ic_qn_folder, contentDescription = null, tint = if (folder.locked) colors.warning else tint, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(folder.name, style = MaterialTheme.typography.titleMedium, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "$itemCount 项 · " + (if (folder.locked) "已加密文件夹" else "文件夹"),
                style = MaterialTheme.typography.bodySmall,
                color = colors.secondaryText,
                maxLines = 1,
            )
        }
        QIconButton(R.drawable.ic_qn_ellipsis, "文件夹操作", onClick = onMenu, tint = colors.secondaryText)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DocListRow(
    doc: DocumentEntity,
    selected: Boolean,
    manageMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMenu: () -> Unit,
    onToggleSelect: () -> Unit,
) {
    val colors = useQuietColors()
    val shape = RoundedCornerShape(14.dp)
    val cover = coverBrush(colors, doc.cover) ?: Brush.linearGradient(listOf(colors.primarySoft, colors.primarySoft))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 74.dp)
            .clip(shape)
            .background(colors.card)
            .border(if (selected) 2.dp else 1.dp, if (selected) colors.primary else colors.divider, shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(start = 12.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(cover),
            contentAlignment = Alignment.Center,
        ) {
            if (doc.encrypted) QIcon(R.drawable.ic_qn_ft_lock, contentDescription = "已加密", tint = colors.warning, modifier = Modifier.size(20.dp))
            else Text(docIcon(doc).take(2), fontSize = 20.sp)
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = doc.title.ifBlank { "未命名文档" },
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (doc.pinned) {
                    Spacer(Modifier.width(4.dp))
                    QIcon(R.drawable.ic_qn_pin, contentDescription = "已置顶", tint = colors.pinned, modifier = Modifier.size(15.dp))
                }
                if (doc.favorite) {
                    Spacer(Modifier.width(4.dp))
                    QIcon(R.drawable.ic_qn_star, contentDescription = "已收藏", tint = Color(0xFFFFB400), modifier = Modifier.size(15.dp))
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = cardExcerpt(doc),
                style = MaterialTheme.typography.bodySmall,
                color = colors.secondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = docKindLabel(doc.kind) + " · " + relativeTime(doc.updatedAt) + if (doc.wordCount > 0) " · ${doc.wordCount} 字" else "",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.tertiaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (doc.rating > 0) RatingStars(rating = doc.rating, size = 12.dp)
            }
        }
        if (manageMode) {
            Box(Modifier.size(48.dp).clickable(onClick = onToggleSelect), contentAlignment = Alignment.Center) {
                Checkbox(checked = selected, onCheckedChange = { onToggleSelect() }, modifier = Modifier.size(36.dp))
            }
        } else {
            QIconButton(R.drawable.ic_qn_ellipsis, "文档操作", onClick = onMenu, tint = colors.secondaryText)
        }
    }
}
