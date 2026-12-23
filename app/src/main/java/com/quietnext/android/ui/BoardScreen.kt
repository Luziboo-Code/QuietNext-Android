package com.quietnext.android.ui

import com.quietnext.android.R

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.quietnext.android.AppContainer
import com.quietnext.android.core.QIconButton
import com.quietnext.android.core.QTextButton
import com.quietnext.android.core.useQuietColors
import com.quietnext.android.data.BoardCodec
import com.quietnext.android.data.BoardElement
import com.quietnext.android.data.BoardElementType
import com.quietnext.android.data.ExportFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private enum class BoardTool(val label: String) {
    SELECT("选择/移动"),
    PAN("平移画布"),
    RECTANGLE("矩形"),
    DIAMOND("菱形"),
    ELLIPSE("椭圆"),
    ARROW("箭头"),
    LINE("直线"),
    FREEDRAW("自由绘制"),
    TEXT("文字"),
    STICKY("便签"),
    SECTION("分区"),
    IMAGE("图片"),
    ERASER("橡皮擦"),
}

private fun toolIcon(tool: BoardTool): Int = when (tool) {
    BoardTool.SELECT -> R.drawable.ic_qnx_selection
    BoardTool.PAN -> R.drawable.ic_qnx_hand
    BoardTool.RECTANGLE -> R.drawable.ic_qnx_rectangle
    BoardTool.DIAMOND -> R.drawable.ic_qnx_diamond
    BoardTool.ELLIPSE -> R.drawable.ic_qnx_ellipse
    BoardTool.ARROW -> R.drawable.ic_qnx_arrow
    BoardTool.LINE -> R.drawable.ic_qnx_line
    BoardTool.FREEDRAW -> R.drawable.ic_qnx_freedraw
    BoardTool.TEXT -> R.drawable.ic_qnx_text
    BoardTool.STICKY -> R.drawable.ic_qnx_sticky_note
    BoardTool.SECTION -> R.drawable.ic_qnx_frame
    BoardTool.IMAGE -> R.drawable.ic_qnx_image
    BoardTool.ERASER -> R.drawable.ic_qnx_eraser
}

private val boardStrokePalette: List<Int> = listOf(
    0xFF1F2329.toInt(), 0xFFD14345.toInt(), 0xFFED6D0C.toInt(), 0xFFC09A00.toInt(),
    0xFF2E9B47.toInt(), 0xFF1456F0.toInt(), 0xFF7B45D6.toInt(), 0xFF646A73.toInt(),
    0xFFFFFFFF.toInt(),
)

private val boardFillPalette: List<Int> = listOf(
    0x00000000, 0xFFFFE27A.toInt(), 0xFF9EC5FB.toInt(), 0xFFD7ECD6.toInt(),
    0xFFFFDAD8.toInt(), 0xFFE8DEFF.toInt(), 0xFFFFE4CC.toInt(), 0xFFD8F2EE.toInt(),
    0xFFEAEBEC.toInt(),
)

private class BoardViewportState(initialZoom: Float, initialPan: Offset) {
    var zoom by mutableFloatStateOf(initialZoom)
    var pan by mutableStateOf(initialPan)
    fun toScene(position: Offset): Offset = (position - pan) / zoom.coerceAtLeast(0.01f)
}

private fun boardElementResizable(element: BoardElement): Boolean = when (element.type) {
    BoardElementType.RECTANGLE,
    BoardElementType.DIAMOND,
    BoardElementType.ELLIPSE,
    BoardElementType.TEXT,
    BoardElementType.STICKY,
    BoardElementType.SECTION,
    BoardElementType.IMAGE,
    -> true
    else -> false
}

private fun isOnResizeHandle(element: BoardElement, scene: Offset, radius: Float): Boolean {
    return abs(scene.x - element.right()) <= radius && abs(scene.y - element.bottom()) <= radius
}

private fun boardBounds(elements: List<BoardElement>): FloatArray? {
    if (elements.isEmpty()) return null
    var minX = Float.POSITIVE_INFINITY
    var minY = Float.POSITIVE_INFINITY
    var maxX = Float.NEGATIVE_INFINITY
    var maxY = Float.NEGATIVE_INFINITY
    for (element in elements) {
        val bounds = BoardCodec.boundingBox(element)
        minX = min(minX, bounds[0])
        minY = min(minY, bounds[1])
        maxX = max(maxX, bounds[0] + bounds[2])
        maxY = max(maxY, bounds[1] + bounds[3])
    }
    if (!minX.isFinite() || !minY.isFinite()) return null
    return floatArrayOf(minX, minY, maxX, maxY)
}

private fun decodeBoardBitmap(file: File): ImageBitmap? {
    return runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > 2048 || bounds.outHeight / sample > 2048) sample *= 2
        BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
    }.getOrNull()
}

private fun Color.withOpacity(opacity: Float): Color {
    val clamped = opacity.coerceIn(0f, 1f)
    return if (clamped >= 0.999f) this else copy(alpha = alpha * clamped)
}

@Composable
fun BoardEditorScreen(
    container: AppContainer,
    docId: String,
    onBack: () -> Unit,
) {
    val vm: BoardViewModel = viewModel(
        key = "board:$docId",
        factory = remember(docId) { BoardViewModelFactory(container.repository, docId) },
    )
    val model by vm.model.collectAsStateWithLifecycle()
    val document by vm.document.collectAsStateWithLifecycle(null)
    val colors = useQuietColors()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbar = remember { SnackbarHostState() }
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val viewport = remember { BoardViewportState(1f, Offset.Zero) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var toolName by rememberSaveable { mutableStateOf(BoardTool.SELECT.name) }
    val tool = remember(toolName) { runCatching { BoardTool.valueOf(toolName) }.getOrDefault(BoardTool.SELECT) }
    var autoFitDone by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    var styleDialogOpen by remember { mutableStateOf(false) }
    var textEditId by remember { mutableStateOf<String?>(null) }
    var moreMenuOpen by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var pendingImportElements by remember { mutableStateOf<List<BoardElement>?>(null) }
    var pendingExportDoc by remember { mutableStateOf<com.quietnext.android.data.DocumentEntity?>(null) }
    var pendingImagePlacement by remember { mutableStateOf<Pair<Offset, Pair<Float, Float>?>?>(null) }
    var bitmaps by remember { mutableStateOf<Map<String, ImageBitmap>>(emptyMap()) }

    val rectW = with(density) { 180.dp.toPx() }
    val rectH = with(density) { 120.dp.toPx() }
    val stickyW = with(density) { 180.dp.toPx() }
    val stickyH = with(density) { 150.dp.toPx() }
    val sectionW = with(density) { 320.dp.toPx() }
    val sectionH = with(density) { 220.dp.toPx() }
    val textW = with(density) { 300.dp.toPx() }
    val textH = with(density) { 90.dp.toPx() }
    val imageWDefault = with(density) { 240.dp.toPx() }
    val imageHDefault = with(density) { 160.dp.toPx() }
    val elementTolerancePx = with(density) { 18.dp.toPx() }
    val handleHitPx = with(density) { 28.dp.toPx() }
    val moveThresholdPx = with(density) { 8.dp.toPx() }

    fun fitToContent(elements: List<BoardElement>) {
        if (canvasSize.width <= 0 || canvasSize.height <= 0) return
        val bounds = boardBounds(elements)
        if (bounds == null) {
            viewport.zoom = 1f
            viewport.pan = Offset.Zero
            vm.setViewport(1f, 0f, 0f)
            return
        }
        val pad = 64f
        val contentWidth = (bounds[2] - bounds[0]).coerceAtLeast(1f)
        val contentHeight = (bounds[3] - bounds[1]).coerceAtLeast(1f)
        val zoom = min(
            canvasSize.width / (contentWidth + pad * 2),
            canvasSize.height / (contentHeight + pad * 2),
        ).coerceIn(0.08f, 4f)
        val centerX = (bounds[0] + bounds[2]) / 2f
        val centerY = (bounds[1] + bounds[3]) / 2f
        viewport.zoom = zoom
        viewport.pan = Offset(
            canvasSize.width / 2f - centerX * zoom,
            canvasSize.height / 2f - centerY * zoom,
        )
        vm.setViewport(zoom, viewport.pan.x, viewport.pan.y)
    }

    fun zoomBy(factor: Float) {
        if (canvasSize.width <= 0 || canvasSize.height <= 0) return
        val center = Offset(canvasSize.width / 2f, canvasSize.height / 2f)
        val scenePoint = viewport.toScene(center)
        val newZoom = (viewport.zoom * factor).coerceIn(0.1f, 8f)
        viewport.zoom = newZoom
        viewport.pan = center - scenePoint * newZoom
        vm.setViewport(newZoom, viewport.pan.x, viewport.pan.y)
    }

    fun persistViewport() {
        vm.setViewport(viewport.zoom, viewport.pan.x, viewport.pan.y)
    }

    fun saveAndBack() {
        if (leaving) return
        leaving = true
        scope.launch {
            persistViewport()
            val saved = runCatching { vm.saveNow() }.getOrNull()
            leaving = false
            if (saved != null) onBack() else snackbar.showSnackbar("保存失败：${vm.saveError ?: "请重试"}")
        }
    }

    val imageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val placement = pendingImagePlacement
        pendingImagePlacement = null
        if (uri != null && placement != null) {
            scope.launch {
                val info = withContext(Dispatchers.IO) { container.paths.copyUriToAssets(uri) }
                if (info == null) {
                    snackbar.showSnackbar("无法导入所选图片")
                } else {
                    val (position, size) = placement
                    val width = (size?.first ?: imageWDefault).coerceAtLeast(48f)
                    val height = (size?.second ?: imageHDefault).coerceAtLeast(48f)
                    vm.addElement(
                        BoardElement(
                            id = BoardElement.newId(),
                            type = BoardElementType.IMAGE,
                            x = position.x,
                            y = position.y,
                            width = width,
                            height = height,
                            strokeColor = vm.strokeColor,
                            backgroundColor = 0,
                            strokeWidth = vm.strokeWidth,
                            fontSize = vm.fontSize,
                            assetName = info.relativeName,
                        ),
                    )
                    toolName = BoardTool.SELECT.name
                }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val bytes = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("无法读取文件")
                    }
                    if (bytes.size > 16 * 1024 * 1024) error("画板文件过大")
                    BoardCodec.fromExcalidraw(bytes.toString(Charsets.UTF_8)).elements
                }.onSuccess { pendingImportElements = it }
                    .onFailure { snackbar.showSnackbar("导入 Excalidraw 失败：${it.message ?: "格式不正确"}") }
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(CreateDocumentContract()) { uri ->
        val doc = pendingExportDoc
        pendingExportDoc = null
        if (uri != null && doc != null) {
            scope.launch {
                runCatching {
                    val bytes = container.exportManager.exportBytes(doc, ExportFormat.EXCALIDRAW)
                    container.exportManager.writeToUri(uri, bytes)
                }.onSuccess { snackbar.showSnackbar("已导出 .excalidraw") }
                    .onFailure { snackbar.showSnackbar("导出失败：${it.message ?: "未知错误"}") }
            }
        }
    }

    fun startExportExcalidraw() {
        scope.launch {
            persistViewport()
            val saved = runCatching { vm.saveNow() }.getOrNull() ?: return@launch
            pendingExportDoc = saved
            exportLauncher.launch(
                ExportFormat.EXCALIDRAW.mime to container.exportManager.suggestedFileName(saved, ExportFormat.EXCALIDRAW),
            )
        }
    }

    LaunchedEffect(vm.loaded) {
        if (vm.loaded) {
            val current = vm.model.value
            viewport.zoom = current.zoom.coerceIn(0.1f, 8f)
            viewport.pan = Offset(current.scrollX, current.scrollY)
        }
    }
    LaunchedEffect(vm.loaded, canvasSize) {
        if (vm.loaded && canvasSize.width > 0 && canvasSize.height > 0 && !autoFitDone) {
            autoFitDone = true
            val current = vm.model.value
            val hasDisplayedBefore = vm.lastCanvasWidth > 0 || vm.lastCanvasHeight > 0
            if (hasDisplayedBefore) {
                // Configuration change (rotation / resize) recreated the activity.
                // Refit to keep the whole board centred and visible in the new bounds.
                if (current.elements.isNotEmpty()) {
                    fitToContent(current.elements)
                } else {
                    viewport.zoom = current.zoom.coerceIn(0.1f, 8f)
                    viewport.pan = Offset(current.scrollX, current.scrollY)
                }
            } else if (current.elements.isNotEmpty() && current.scrollX == 0f && current.scrollY == 0f && current.zoom == 1f) {
                fitToContent(current.elements)
            }
            vm.lastCanvasWidth = canvasSize.width
            vm.lastCanvasHeight = canvasSize.height
        }
    }
    LaunchedEffect(model.elements, container.paths) {
        val required = model.elements.filter { it.type == BoardElementType.IMAGE && it.assetName.isNotBlank() }
            .map { it.assetName }.distinct().filter { it !in bitmaps }
        if (required.isNotEmpty()) {
            val loaded = withContext(Dispatchers.IO) {
                required.mapNotNull { name ->
                    val file = container.paths.fileForAsset(name) ?: return@mapNotNull null
                    decodeBoardBitmap(file)?.let { name to it }
                }.toMap()
            }
            if (loaded.isNotEmpty()) bitmaps = bitmaps + loaded
        }
    }
    LaunchedEffect(vm.saveState, vm.saveError) {
        if (vm.saveState == SaveState.ERROR && !vm.saveError.isNullOrBlank()) {
            snackbar.showSnackbar("保存失败：${vm.saveError}")
        }
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                scope.launch {
                    persistViewport()
                    runCatching { vm.saveNow() }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun buildElement(
        tool: BoardTool,
        start: Offset,
        end: Offset,
        moved: Boolean,
        freePoints: List<Float>,
    ): BoardElement? {
        val stroke = vm.strokeColor
        val fill = vm.fillColor
        val width = vm.strokeWidth.coerceAtLeast(1f)
        val fontSize = vm.fontSize.coerceAtLeast(8f)
        val id = BoardElement.newId()
        return when (tool) {
            BoardTool.RECTANGLE, BoardTool.DIAMOND, BoardTool.ELLIPSE, BoardTool.STICKY, BoardTool.SECTION -> {
                val dims = if (moved) {
                    BoardCodec.normalizeRect(start.x, start.y, end.x, end.y)
                } else {
                    floatArrayOf(
                        start.x,
                        start.y,
                        when (tool) {
                            BoardTool.STICKY -> stickyW
                            BoardTool.SECTION -> sectionW
                            else -> rectW
                        },
                        when (tool) {
                            BoardTool.STICKY -> stickyH
                            BoardTool.SECTION -> sectionH
                            else -> rectH
                        },
                    )
                }
                val type = when (tool) {
                    BoardTool.DIAMOND -> BoardElementType.DIAMOND
                    BoardTool.ELLIPSE -> BoardElementType.ELLIPSE
                    BoardTool.STICKY -> BoardElementType.STICKY
                    BoardTool.SECTION -> BoardElementType.SECTION
                    else -> BoardElementType.RECTANGLE
                }
                val background = when {
                    tool == BoardTool.STICKY -> if ((fill ushr 24) == 0) 0xFFFFE27A.toInt() else fill
                    tool == BoardTool.SECTION -> if ((fill ushr 24) == 0) 0x107A84FF else fill
                    else -> fill
                }
                BoardElement(
                    id = id,
                    type = type,
                    x = dims[0],
                    y = dims[1],
                    width = dims[2].coerceAtLeast(24f),
                    height = dims[3].coerceAtLeast(24f),
                    strokeColor = stroke,
                    backgroundColor = background,
                    strokeWidth = width,
                    fontSize = fontSize,
                    isSticky = tool == BoardTool.STICKY,
                )
            }
            BoardTool.ARROW, BoardTool.LINE -> {
                val dx = end.x - start.x
                val dy = end.y - start.y
                if (!moved && abs(dx) < 1f && abs(dy) < 1f) return null
                BoardElement(
                    id = id,
                    type = if (tool == BoardTool.ARROW) BoardElementType.ARROW else BoardElementType.LINE,
                    x = start.x,
                    y = start.y,
                    width = abs(dx).coerceAtLeast(1f),
                    height = abs(dy).coerceAtLeast(1f),
                    points = listOf(0f, 0f, dx, dy),
                    strokeColor = stroke,
                    backgroundColor = 0,
                    strokeWidth = width,
                    fontSize = fontSize,
                )
            }
            BoardTool.FREEDRAW -> {
                if (freePoints.size < 4) return null
                var minX = Float.POSITIVE_INFINITY
                var minY = Float.POSITIVE_INFINITY
                var maxX = Float.NEGATIVE_INFINITY
                var maxY = Float.NEGATIVE_INFINITY
                var index = 0
                while (index + 1 < freePoints.size) {
                    val px = freePoints[index]
                    val py = freePoints[index + 1]
                    minX = min(minX, px)
                    minY = min(minY, py)
                    maxX = max(maxX, px)
                    maxY = max(maxY, py)
                    index += 2
                }
                BoardElement(
                    id = id,
                    type = BoardElementType.FREEDRAW,
                    x = start.x,
                    y = start.y,
                    width = (maxX - minX).coerceAtLeast(1f),
                    height = (maxY - minY).coerceAtLeast(1f),
                    points = freePoints.toList(),
                    strokeColor = stroke,
                    backgroundColor = 0,
                    strokeWidth = width,
                    fontSize = fontSize,
                )
            }
            BoardTool.TEXT -> {
                val dims = if (moved) {
                    BoardCodec.normalizeRect(start.x, start.y, end.x, end.y)
                } else {
                    floatArrayOf(start.x, start.y, textW, textH)
                }
                BoardElement(
                    id = id,
                    type = BoardElementType.TEXT,
                    x = dims[0],
                    y = dims[1],
                    width = dims[2].coerceAtLeast(60f),
                    height = dims[3].coerceAtLeast(44f),
                    strokeColor = stroke,
                    backgroundColor = 0,
                    strokeWidth = width,
                    fontSize = fontSize,
                )
            }
            else -> null
        }
    }

    BackHandler { saveAndBack() }

    Box(modifier = Modifier.fillMaxSize().background(colors.page)) {
        Column(modifier = Modifier.fillMaxSize()) {
            AppTopBar(
                title = document?.title?.ifBlank { "未命名画板" } ?: "画板",
                subtitle = "画板 · " + when (vm.saveState) {
                    SaveState.SAVING -> "保存中…"
                    SaveState.ERROR -> "保存失败"
                    SaveState.SAVED -> "已保存"
                },
                onBack = { saveAndBack() },
                actions = {
                    QIconButton(R.drawable.ic_qne_undo, "撤销", { vm.undo() }, enabled = vm.canUndo)
                    QIconButton(R.drawable.ic_qne_redo, "重做", { vm.redo() }, enabled = vm.canRedo)
                    Box {
                        QIconButton(R.drawable.ic_qn_ellipsis, "更多", { moreMenuOpen = true })
                        val selected = model.elements.firstOrNull { it.id == vm.selectedId }
                        DropdownMenu(expanded = moreMenuOpen, onDismissRequest = { moreMenuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("样式设置") },
                                leadingIcon = { QIcon(R.drawable.ic_qn_palette, contentDescription = null) },
                                onClick = {
                                    moreMenuOpen = false
                                    styleDialogOpen = true
                                },
                            )
                            if (selected != null && selected.type in setOf(BoardElementType.TEXT, BoardElementType.STICKY, BoardElementType.SECTION, BoardElementType.RECTANGLE, BoardElementType.DIAMOND, BoardElementType.ELLIPSE)) {
                                DropdownMenuItem(
                                    text = { Text("编辑文字") },
                                    leadingIcon = { QIcon(R.drawable.ic_qn_square_pen, contentDescription = null) },
                                    onClick = {
                                        moreMenuOpen = false
                                        textEditId = selected.id
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("复制选中") },
                                enabled = selected != null,
                                leadingIcon = { QIcon(R.drawable.ic_qn_copy, contentDescription = null) },
                                onClick = {
                                    moreMenuOpen = false
                                    vm.duplicateSelected()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("置于顶层") },
                                enabled = selected != null,
                                leadingIcon = { QIcon(R.drawable.ic_qne_caret_up, contentDescription = null) },
                                onClick = {
                                    moreMenuOpen = false
                                    selected?.let { vm.bringToFront(it.id) }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("置于底层") },
                                enabled = selected != null,
                                leadingIcon = { QIcon(R.drawable.ic_qne_caret_down, contentDescription = null) },
                                onClick = {
                                    moreMenuOpen = false
                                    selected?.let { vm.sendToBack(it.id) }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("删除选中") },
                                enabled = selected != null,
                                leadingIcon = { QIcon(R.drawable.ic_qn_bin, contentDescription = null, tint = colors.danger) },
                                onClick = {
                                    moreMenuOpen = false
                                    selected?.let { vm.deleteElement(it.id) }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("适应画布") },
                                leadingIcon = { QIcon(R.drawable.ic_qne_fit_page, contentDescription = null) },
                                onClick = {
                                    moreMenuOpen = false
                                    fitToContent(model.elements)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("重命名画板") },
                                leadingIcon = { QIcon(R.drawable.ic_qn_square_pen, contentDescription = null) },
                                onClick = {
                                    moreMenuOpen = false
                                    showRename = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("导入 Excalidraw") },
                                leadingIcon = { QIcon(R.drawable.ic_qn_import, contentDescription = null) },
                                onClick = {
                                    moreMenuOpen = false
                                    importLauncher.launch(arrayOf("*/*"))
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("导出 Excalidraw") },
                                leadingIcon = { QIcon(R.drawable.ic_qn_export, contentDescription = null) },
                                onClick = {
                                    moreMenuOpen = false
                                    startExportExcalidraw()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("清空画板", color = colors.danger) },
                                leadingIcon = { QIcon(R.drawable.ic_qn_bin, contentDescription = null, tint = colors.danger) },
                                enabled = model.elements.isNotEmpty(),
                                onClick = {
                                    moreMenuOpen = false
                                    confirmClear = true
                                },
                            )
                        }
                    }
                },
            )
            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                if (!vm.loaded) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("正在载入画板…", color = colors.secondaryText)
                    }
                } else {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .onSizeChanged { newSize ->
                                val oldSize = canvasSize
                                if (oldSize.width > 0 && oldSize.height > 0 &&
                                    (newSize.width != oldSize.width || newSize.height != oldSize.height)
                                ) {
                                    val oldCenter = Offset(oldSize.width / 2f, oldSize.height / 2f)
                                    val sceneAtCenter = viewport.toScene(oldCenter)
                                    val newCenter = Offset(newSize.width / 2f, newSize.height / 2f)
                                    viewport.pan = newCenter - sceneAtCenter * viewport.zoom
                                    vm.setViewport(viewport.zoom, viewport.pan.x, viewport.pan.y)
                                }
                                canvasSize = newSize
                            }
                            .pointerInput(tool) {
                                awaitEachGesture {
                                    val firstDown = awaitFirstDown(requireUnconsumed = false)
                                    val startScreen = firstDown.position
                                    val startScene = viewport.toScene(startScreen)
                                    var mode = "none"
                                    var movingOriginal: BoardElement? = null
                                    var moveStarted = false
                                    var resizeOriginal: BoardElement? = null
                                    var resizeStarted = false
                                    var panStart = viewport.pan
                                    var panStartScreen = startScreen
                                    var moved = false
                                    var lastScene = startScene
                                    var draftElement: BoardElement? = null
                                    val freePoints = mutableListOf<Float>()
                                    var lastCentroid: Offset? = null
                                    var lastDistance = 0f

                                    when (tool) {
                                        BoardTool.SELECT -> {
                                            val selected = vm.selectedElement()
                                            if (selected != null && boardElementResizable(selected) &&
                                                isOnResizeHandle(selected, startScene, handleHitPx / viewport.zoom)
                                            ) {
                                                mode = "resize"
                                                resizeOriginal = selected
                                            } else {
                                                val hit = vm.hitElementAt(startScene.x, startScene.y, elementTolerancePx / viewport.zoom)
                                                if (hit != null) {
                                                    vm.select(hit.id)
                                                    mode = "move"
                                                    movingOriginal = hit
                                                } else {
                                                    vm.select(null)
                                                    mode = "pan"
                                                    panStart = viewport.pan
                                                    panStartScreen = startScreen
                                                }
                                            }
                                        }
                                        BoardTool.PAN -> {
                                            mode = "pan"
                                            panStart = viewport.pan
                                            panStartScreen = startScreen
                                        }
                                        BoardTool.ERASER -> {
                                            val hit = vm.hitElementAt(startScene.x, startScene.y, elementTolerancePx / viewport.zoom)
                                            if (hit != null) {
                                                vm.deleteElement(hit.id)
                                                vm.select(null)
                                            }
                                            mode = "none"
                                        }
                                        else -> {
                                            mode = "draw"
                                            if (tool == BoardTool.FREEDRAW) {
                                                freePoints.add(0f)
                                                freePoints.add(0f)
                                            }
                                        }
                                    }

                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val pressed = event.changes.filter { it.pressed }
                                        if (pressed.isEmpty()) break
                                        if (pressed.size >= 2) {
                                            if (mode == "move" && moveStarted) {
                                                vm.commitChange()
                                                moveStarted = false
                                            }
                                            if (mode == "resize" && resizeStarted) {
                                                vm.commitChange()
                                                resizeStarted = false
                                            }
                                            if (mode == "draw") {
                                                vm.draft = null
                                                draftElement = null
                                            }
                                            mode = "transform"
                                            val p1 = pressed[0].position
                                            val p2 = pressed.getOrNull(1)?.position ?: p1
                                            val centroid = (p1 + p2) / 2f
                                            val distance = (p1 - p2).getDistance().coerceAtLeast(0.01f)
                                            val prevCentroid = lastCentroid
                                            val prevDistance = lastDistance
                                            if (prevCentroid != null) {
                                                val oldZoom = viewport.zoom
                                                val newZoom = (oldZoom * (distance / prevDistance.coerceAtLeast(0.01f))).coerceIn(0.1f, 8f)
                                                val scenePoint = (prevCentroid - viewport.pan) / oldZoom
                                                viewport.zoom = newZoom
                                                viewport.pan = centroid - scenePoint * newZoom
                                            }
                                            lastCentroid = centroid
                                            lastDistance = distance
                                            event.changes.forEach { if (it.pressed) it.consume() }
                                            continue
                                        }
                                        if (mode == "transform") {
                                            val position = pressed.first().position
                                            val previous = lastCentroid ?: position
                                            viewport.pan += position - previous
                                            lastCentroid = position
                                            event.changes.forEach { it.consume() }
                                            continue
                                        }
                                        val change = pressed.first()
                                        val position = change.position
                                        val currentScene = viewport.toScene(position)
                                        if ((position - startScreen).getDistance() > moveThresholdPx) moved = true
                                        lastScene = currentScene
                                        when (mode) {
                                            "pan" -> {
                                                viewport.pan = panStart + (position - panStartScreen)
                                            }
                                            "move" -> {
                                                val original = movingOriginal
                                                if (moved && original != null) {
                                                    if (!moveStarted) {
                                                        vm.beginChange()
                                                        moveStarted = true
                                                    }
                                                    val dx = currentScene.x - startScene.x
                                                    val dy = currentScene.y - startScene.y
                                                    vm.applyLive { current ->
                                                        current.copy(elements = current.elements.map {
                                                            if (it.id == original.id) original.moved(dx, dy) else it
                                                        })
                                                    }
                                                }
                                            }
                                            "resize" -> {
                                                val original = resizeOriginal
                                                if (moved && original != null) {
                                                    if (!resizeStarted) {
                                                        vm.beginChange()
                                                        resizeStarted = true
                                                    }
                                                    val newWidth = (original.width + currentScene.x - startScene.x).coerceAtLeast(24f)
                                                    val newHeight = (original.height + currentScene.y - startScene.y).coerceAtLeast(24f)
                                                    vm.applyLive { current ->
                                                        current.copy(elements = current.elements.map {
                                                            if (it.id == original.id) original.copy(width = newWidth, height = newHeight) else it
                                                        })
                                                    }
                                                }
                                            }
                                            "draw" -> {
                                                if (tool == BoardTool.FREEDRAW) {
                                                    val relX = currentScene.x - startScene.x
                                                    val relY = currentScene.y - startScene.y
                                                    val lastX = freePoints.getOrElse(freePoints.size - 2) { 0f }
                                                    val lastY = freePoints.getOrElse(freePoints.size - 1) { 0f }
                                                    if ((relX - lastX) * (relX - lastX) + (relY - lastY) * (relY - lastY) > 4f) {
                                                        freePoints.add(relX)
                                                        freePoints.add(relY)
                                                    }
                                                    draftElement = buildElement(tool, startScene, currentScene, moved, freePoints)
                                                } else if (tool == BoardTool.TEXT || tool == BoardTool.IMAGE || moved) {
                                                    draftElement = buildElement(tool, startScene, currentScene, moved, freePoints)
                                                }
                                                vm.draft = draftElement
                                            }
                                        }
                                        change.consume()
                                    }

                                    vm.draft = null
                                    when (mode) {
                                        "move" -> if (moveStarted) vm.commitChange()
                                        "resize" -> if (resizeStarted) vm.commitChange()
                                        "pan", "transform" -> persistViewport()
                                        "draw" -> {
                                            if (tool == BoardTool.IMAGE) {
                                                val dx = lastScene.x - startScene.x
                                                val dy = lastScene.y - startScene.y
                                                val dragged = moved && abs(dx) > 12f && abs(dy) > 12f
                                                val position = if (dragged) Offset(min(startScene.x, lastScene.x), min(startScene.y, lastScene.y)) else startScene
                                                val size = if (dragged) abs(dx) to abs(dy) else null
                                                pendingImagePlacement = position to size
                                                imageLauncher.launch(arrayOf("image/*"))
                                                toolName = BoardTool.SELECT.name
                                            } else {
                                                val element = buildElement(tool, startScene, lastScene, moved, freePoints)
                                                if (element != null) {
                                                    vm.addElement(element)
                                                    if (tool == BoardTool.TEXT || tool == BoardTool.STICKY || tool == BoardTool.SECTION) {
                                                        textEditId = element.id
                                                    }
                                                    toolName = BoardTool.SELECT.name
                                                }
                                            }
                                        }
                                    }
                                }
                            },
                    ) {
                        drawRect(color = Color(model.viewBackgroundColor))
                        val zoom = viewport.zoom
                        val pan = viewport.pan
                        withTransform({
                            translate(pan.x, pan.y)
                            scale(zoom, zoom, pivot = Offset.Zero)
                        }) {
                            val draft = vm.draft
                            val allElements = if (draft != null) model.elements + draft else model.elements
                            allElements.forEach { element ->
                                drawBoardElement(element, textMeasurer, bitmaps, density.density)
                            }
                            val selected = model.elements.firstOrNull { it.id == vm.selectedId }
                            if (selected != null) {
                                drawBoardSelection(selected, zoom.coerceAtLeast(0.05f), colors.primary)
                            }
                        }
                    }

                    if (model.elements.isEmpty() && vm.draft == null) {
                        Column(
                            modifier = Modifier.align(Alignment.Center).padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text("空白画板", style = MaterialTheme.typography.titleLarge, color = colors.secondaryText, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "从下方选择形状、箭头、文字、便签或图片工具开始绘制。双指缩放与平移画布。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.tertiaryText,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }

                    Surface(
                        modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = colors.card.copy(alpha = 0.92f),
                        border = BorderStroke(1.dp, colors.divider),
                    ) {
                        Text(
                            "${tool.label} · 双指缩放/平移",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.secondaryText,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }

                    Surface(
                        modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = colors.card,
                        shadowElevation = 2.dp,
                        border = BorderStroke(1.dp, colors.divider),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            QIconButton(R.drawable.ic_qn_minus, "缩小", { zoomBy(0.8f) })
                            Text(
                                "${(viewport.zoom * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.text,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.width(50.dp),
                            )
                            QIconButton(R.drawable.ic_qn_plus, "放大", { zoomBy(1.25f) })
                            QIconButton(R.drawable.ic_qne_fit_page, "适应画布", { fitToContent(model.elements) })
                        }
                    }

                    val editElement = textEditId?.let { id -> model.elements.firstOrNull { it.id == id } }
                    if (editElement != null) {
                        BoardTextDialog(
                            title = when (editElement.type) {
                                BoardElementType.STICKY -> "编辑便签"
                                BoardElementType.SECTION -> "编辑分区名称"
                                else -> "编辑文字"
                            },
                            initial = editElement.text,
                            onSave = { text ->
                                vm.updateElement(editElement.id) { it.copy(text = text) }
                                textEditId = null
                            },
                            onDismiss = { textEditId = null },
                        )
                    }
                }
            }

            Surface(color = colors.card, shadowElevation = 0.dp) {
                Column(modifier = Modifier.navigationBarsPadding()) {
                    HorizontalDivider(color = colors.divider)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .height(56.dp)
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BoardTool.entries.forEach { item ->
                            QIconButton(
                                icon = toolIcon(item),
                                contentDescription = item.label,
                                onClick = {
                                    toolName = item.name
                                    if (item == BoardTool.ERASER) vm.select(null)
                                    if (item != BoardTool.SELECT && item != BoardTool.PAN && item != BoardTool.ERASER && item != BoardTool.TEXT && item != BoardTool.IMAGE) {
                                        // Keep the current style; selection is cleared so style edits apply to new shapes.
                                        vm.select(null)
                                    }
                                },
                                selected = tool == item,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 6.dp)
                                .width(1.dp)
                                .height(26.dp)
                                .background(colors.divider),
                        )
                        QTextButton(
                            text = "样式",
                            onClick = { styleDialogOpen = true },
                            icon = R.drawable.ic_qn_palette,
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                        val selectedNow = model.elements.firstOrNull { it.id == vm.selectedId }
                        QIconButton(
                            icon = R.drawable.ic_qn_copy,
                            contentDescription = "复制选中",
                            onClick = { vm.duplicateSelected() },
                            enabled = selectedNow != null,
                        )
                        QIconButton(
                            icon = R.drawable.ic_qn_bin,
                            contentDescription = "删除选中",
                            onClick = { selectedNow?.let { vm.deleteElement(it.id) } },
                            enabled = selectedNow != null,
                            tint = colors.danger,
                        )
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 72.dp, start = 12.dp, end = 12.dp),
        )
    }

    if (styleDialogOpen) {
        val selected = model.elements.firstOrNull { it.id == vm.selectedId }
        BoardStyleDialog(
            strokeColor = selected?.strokeColor ?: vm.strokeColor,
            fillColor = selected?.backgroundColor ?: vm.fillColor,
            strokeWidth = selected?.strokeWidth ?: vm.strokeWidth,
            fontSize = selected?.fontSize ?: vm.fontSize,
            hasSelection = selected != null,
            onApply = { stroke, fill, width, font ->
                vm.applyStyle(stroke, fill, width, font)
                styleDialogOpen = false
            },
            onDismiss = { styleDialogOpen = false },
        )
    }

    if (confirmClear) {
        ConfirmDialog(
            title = "清空画板",
            message = "删除画板上的所有图形？此操作可以通过撤销恢复。",
            confirmLabel = "清空",
            danger = true,
            onConfirm = {
                vm.clearElements()
                confirmClear = false
            },
            onDismiss = { confirmClear = false },
        )
    }

    if (showRename) {
        QInputDialogSimple(
            title = "重命名画板",
            label = "画板名称",
            initial = document?.title.orEmpty(),
            confirmLabel = "保存",
            onConfirm = { value ->
                scope.launch {
                    runCatching {
                        container.repository.updateDocumentMetadata(docId) { current ->
                            current.copy(title = value.ifBlank { "未命名画板" })
                        }
                    }.onFailure { snackbar.showSnackbar("重命名失败：${it.message ?: "未知错误"}") }
                }
            },
            onDismiss = { showRename = false },
        )
    }

    pendingImportElements?.let { elements ->
        ConfirmDialog(
            title = "导入 Excalidraw",
            message = "导入会用文件中的 ${elements.size} 个图形替换当前画板的 ${model.elements.size} 个图形。之后可以撤销。",
            confirmLabel = "导入并替换",
            onConfirm = {
                vm.replaceElements(elements)
                pendingImportElements = null
                scope.launch { snackbar.showSnackbar("已导入 ${elements.size} 个图形") }
            },
            onDismiss = { pendingImportElements = null },
        )
    }
}

@Composable
private fun BoardTextDialog(
    title: String,
    initial: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = useQuietColors()
    var text by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.SemiBold) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("文字内容") },
                modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp, max = 220.dp),
                shape = RoundedCornerShape(10.dp),
            )
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(text)
                onDismiss()
            }) { Text("保存", color = colors.primary, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = colors.secondaryText) } },
    )
}

@Composable
private fun BoardStyleDialog(
    strokeColor: Int,
    fillColor: Int,
    strokeWidth: Float,
    fontSize: Float,
    hasSelection: Boolean,
    onApply: (Int, Int, Float, Float) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = useQuietColors()
    var stroke by remember { mutableStateOf(strokeColor) }
    var fill by remember { mutableStateOf(fillColor) }
    var width by remember { mutableStateOf(strokeWidth) }
    var font by remember { mutableStateOf(fontSize) }
    val widthOptions = listOf(2f to "细 2", 5f to "中 5", 9f to "粗 9", 14f to "特粗 14")
    val fontOptions = listOf(28f to "小 28", 36f to "中 36", 44f to "标准 44", 56f to "大 56", 72f to "特大 72")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (hasSelection) "样式 · 已选图形" else "样式 · 新图形默认", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                Text("线条 / 文字颜色", style = MaterialTheme.typography.labelLarge, color = colors.secondaryText)
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    boardStrokePalette.forEach { argb ->
                        Box(
                            modifier = Modifier.size(48.dp).clickable { stroke = argb },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb))
                                    .border(if (stroke == argb) 3.dp else 1.dp, if (stroke == argb) colors.primary else colors.divider, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (stroke == argb) {
                                    QIcon(R.drawable.ic_qn_check, contentDescription = null, tint = if (argb == 0xFFFFFFFF.toInt()) colors.text else Color.White, modifier = Modifier.size(15.dp))
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("填充颜色", style = MaterialTheme.typography.labelLarge, color = colors.secondaryText)
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    boardFillPalette.forEach { argb ->
                        val isTransparent = (argb ushr 24) == 0
                        Box(
                            modifier = Modifier.size(48.dp).clickable { fill = argb },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(if (isTransparent) colors.tableHeader else Color(argb))
                                    .border(if (fill == argb) 3.dp else 1.dp, if (fill == argb) colors.primary else colors.divider, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (isTransparent) {
                                    Text("无", style = MaterialTheme.typography.labelMedium, color = colors.secondaryText)
                                } else if (fill == argb) {
                                    QIcon(R.drawable.ic_qn_check, contentDescription = null, tint = colors.text, modifier = Modifier.size(15.dp))
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("线条粗细", style = MaterialTheme.typography.labelLarge, color = colors.secondaryText)
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    widthOptions.forEach { (value, label) ->
                        ChoiceChip(label, abs(width - value) < 0.1f) { width = value }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("文字大小", style = MaterialTheme.typography.labelLarge, color = colors.secondaryText)
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    fontOptions.forEach { (value, label) ->
                        ChoiceChip(label, abs(font - value) < 0.1f) { font = value }
                    }
                }
                if (hasSelection) {
                    Spacer(Modifier.height(8.dp))
                    Text("应用后会修改当前选中的图形；也可以在未选中图形时设置新图形默认样式。", style = MaterialTheme.typography.bodySmall, color = colors.tertiaryText)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onApply(stroke, fill, width, font)
                onDismiss()
            }) { Text("应用", color = colors.primary, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = colors.secondaryText) } },
    )
}

private fun DrawScope.drawBoardElement(
    element: BoardElement,
    textMeasurer: TextMeasurer,
    bitmaps: Map<String, ImageBitmap>,
    density: Float,
) {
    val opacity = element.opacity.coerceIn(0f, 1f)
    val stroke = Color(element.strokeColor).withOpacity(opacity)
    val fill = Color(element.backgroundColor).withOpacity(opacity)
    val strokeWidth = element.strokeWidth.coerceAtLeast(1f)
    val left = element.left()
    val top = element.top()
    val width = element.width.coerceAtLeast(1f)
    val height = element.height.coerceAtLeast(1f)
    val textColor = Color(element.strokeColor).withOpacity(opacity)
    when (element.type) {
        BoardElementType.RECTANGLE -> {
            val corner = CornerRadius(8f, 8f)
            if (fill.alpha > 0f) {
                drawRoundRect(color = fill, topLeft = Offset(left, top), size = Size(width, height), cornerRadius = corner)
            }
            drawRoundRect(
                color = stroke,
                topLeft = Offset(left, top),
                size = Size(width, height),
                cornerRadius = corner,
                style = Stroke(width = strokeWidth),
            )
            if (element.text.isNotBlank()) {
                drawBoardText(textMeasurer, element.text, textColor, element.fontSize, left + 12f, top + 8f, (width - 24f).coerceAtLeast(1f), (height - 16f).coerceAtLeast(1f), density, centerVertical = true)
            }
        }
        BoardElementType.STICKY -> {
            val stickyFill = if (fill.alpha <= 0f) Color(0xFFFFE27A) else fill
            val corner = CornerRadius(18f, 18f)
            drawRoundRect(color = stickyFill, topLeft = Offset(left, top), size = Size(width, height), cornerRadius = corner)
            drawRoundRect(color = stroke, topLeft = Offset(left, top), size = Size(width, height), cornerRadius = corner, style = Stroke(width = max(2f, strokeWidth * 0.6f)))
            drawBoardText(textMeasurer, element.text, textColor, element.fontSize, left + 16f, top + 14f, (width - 32f).coerceAtLeast(1f), (height - 28f).coerceAtLeast(1f), density, centerVertical = false)
        }
        BoardElementType.SECTION -> {
            val sectionFill = if (fill.alpha <= 0f) Color(0x107A84FF) else fill
            val corner = CornerRadius(10f, 10f)
            drawRoundRect(color = sectionFill, topLeft = Offset(left, top), size = Size(width, height), cornerRadius = corner)
            drawRoundRect(
                color = stroke,
                topLeft = Offset(left, top),
                size = Size(width, height),
                cornerRadius = corner,
                style = Stroke(width = max(2f, strokeWidth * 0.6f)),
            )
            if (element.text.isNotBlank()) {
                drawBoardText(textMeasurer, element.text, textColor, max(24f, element.fontSize * 0.75f), left + 16f, top + 12f, (width - 32f).coerceAtLeast(1f), (height - 24f).coerceAtLeast(1f), density, centerVertical = false)
            }
        }
        BoardElementType.DIAMOND -> {
            val path = Path().apply {
                moveTo(left + width / 2f, top)
                lineTo(left + width, top + height / 2f)
                lineTo(left + width / 2f, top + height)
                lineTo(left, top + height / 2f)
                close()
            }
            if (fill.alpha > 0f) drawPath(path, color = fill)
            drawPath(path, color = stroke, style = Stroke(width = strokeWidth, join = StrokeJoin.Round))
            if (element.text.isNotBlank()) {
                drawBoardText(textMeasurer, element.text, textColor, element.fontSize, left + width * 0.22f, top + height * 0.28f, (width * 0.56f).coerceAtLeast(1f), (height * 0.44f).coerceAtLeast(1f), density, centerVertical = true)
            }
        }
        BoardElementType.ELLIPSE -> {
            if (fill.alpha > 0f) drawOval(color = fill, topLeft = Offset(left, top), size = Size(width, height))
            drawOval(color = stroke, topLeft = Offset(left, top), size = Size(width, height), style = Stroke(width = strokeWidth))
            if (element.text.isNotBlank()) {
                drawBoardText(textMeasurer, element.text, textColor, element.fontSize, left + width * 0.18f, top + height * 0.25f, (width * 0.64f).coerceAtLeast(1f), (height * 0.5f).coerceAtLeast(1f), density, centerVertical = true)
            }
        }
        BoardElementType.ARROW, BoardElementType.LINE, BoardElementType.FREEDRAW -> {
            val absolutePoints = if (element.points.size >= 4) {
                buildList {
                    var index = 0
                    while (index + 1 < element.points.size) {
                        add(Offset(element.x + element.points[index], element.y + element.points[index + 1]))
                        index += 2
                    }
                }
            } else {
                listOf(Offset(element.x, element.y), Offset(element.x + element.width, element.y + element.height))
            }
            if (absolutePoints.size >= 2) {
                val path = Path().apply {
                    moveTo(absolutePoints.first().x, absolutePoints.first().y)
                    for (i in 1 until absolutePoints.size) lineTo(absolutePoints[i].x, absolutePoints[i].y)
                }
                drawPath(
                    path = path,
                    color = stroke,
                    style = Stroke(
                        width = strokeWidth,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
                if (element.type == BoardElementType.ARROW) {
                    val end = absolutePoints.last()
                    val prev = absolutePoints[absolutePoints.size - 2]
                    val dx = end.x - prev.x
                    val dy = end.y - prev.y
                    val length = kotlin.math.hypot(dx, dy)
                    if (length > 1f) {
                        val angle = atan2(dy, dx)
                        val headLength = max(16f, strokeWidth * 3.5f)
                        val spread = (Math.PI / 6.0).toFloat()
                        val p1 = Offset(end.x - headLength * cos(angle - spread), end.y - headLength * sin(angle - spread))
                        val p2 = Offset(end.x - headLength * cos(angle + spread), end.y - headLength * sin(angle + spread))
                        drawLine(stroke, end, p1, strokeWidth = strokeWidth, cap = StrokeCap.Round)
                        drawLine(stroke, end, p2, strokeWidth = strokeWidth, cap = StrokeCap.Round)
                    }
                }
            }
        }
        BoardElementType.TEXT -> {
            drawBoardText(textMeasurer, element.text, textColor, element.fontSize, left + 4f, top + 2f, (width - 8f).coerceAtLeast(1f), (height - 4f).coerceAtLeast(1f), density, centerVertical = false)
        }
        BoardElementType.IMAGE -> {
            val bitmap = bitmaps[element.assetName]
            if (bitmap != null) {
                drawImage(
                    image = bitmap,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(bitmap.width, bitmap.height),
                    dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                    dstSize = IntSize(width.roundToInt().coerceAtLeast(1), height.roundToInt().coerceAtLeast(1)),
                    alpha = opacity,
                    filterQuality = FilterQuality.Medium,
                )
            } else {
                drawRoundRect(
                    color = Color(0xFFEAEBEB),
                    topLeft = Offset(left, top),
                    size = Size(width, height),
                    cornerRadius = CornerRadius(8f, 8f),
                )
                drawRoundRect(
                    color = Color(0xFF646A73),
                    topLeft = Offset(left, top),
                    size = Size(width, height),
                    cornerRadius = CornerRadius(8f, 8f),
                    style = Stroke(width = 1f),
                )
                drawBoardText(textMeasurer, "图片", Color(0xFF646A73), 32f, left + 12f, top + 10f, (width - 24f).coerceAtLeast(1f), (height - 20f).coerceAtLeast(1f), density, centerVertical = true)
            }
        }
    }
}

private fun DrawScope.drawBoardText(
    textMeasurer: TextMeasurer,
    text: String,
    color: Color,
    fontSizePx: Float,
    left: Float,
    top: Float,
    width: Float,
    height: Float,
    density: Float,
    centerVertical: Boolean,
) {
    if (text.isBlank() || width <= 1f || height <= 1f) return
    val safeDensity = density.coerceAtLeast(0.5f)
    val fontSp = (fontSizePx.coerceAtLeast(8f) / safeDensity).coerceIn(4f, 96f)
    val style = TextStyle(
        color = color,
        fontSize = fontSp.sp,
        lineHeight = (fontSp * 1.28f).sp,
        fontWeight = FontWeight.Normal,
    )
    val layout = textMeasurer.measure(
        text = AnnotatedString(text),
        style = style,
        overflow = TextOverflow.Ellipsis,
        softWrap = true,
        maxLines = 50,
        constraints = Constraints(maxWidth = width.toInt().coerceAtLeast(1)),
    )
    val drawTop = if (centerVertical) top + ((height - layout.size.height) / 2f).coerceAtLeast(0f) else top
    clipRect(left = left, top = top, right = left + width, bottom = top + height) {
        drawText(layout, topLeft = Offset(left, drawTop))
    }
}

private fun DrawScope.drawBoardSelection(element: BoardElement, zoom: Float, accent: Color) {
    val left = element.left()
    val top = element.top()
    val width = element.width.coerceAtLeast(1f)
    val height = element.height.coerceAtLeast(1f)
    val strokeWidth = 2f / zoom
    drawRect(
        color = accent,
        topLeft = Offset(left, top),
        size = Size(width, height),
        style = Stroke(width = strokeWidth),
    )
    if (boardElementResizable(element)) {
        val handleSize = 18f / zoom
        val handleLeft = left + width - handleSize / 2f
        val handleTop = top + height - handleSize / 2f
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(handleLeft, handleTop),
            size = Size(handleSize, handleSize),
            cornerRadius = CornerRadius(handleSize / 4f, handleSize / 4f),
        )
        drawRoundRect(
            color = accent,
            topLeft = Offset(handleLeft, handleTop),
            size = Size(handleSize, handleSize),
            cornerRadius = CornerRadius(handleSize / 4f, handleSize / 4f),
            style = Stroke(width = strokeWidth),
        )
    }
}
