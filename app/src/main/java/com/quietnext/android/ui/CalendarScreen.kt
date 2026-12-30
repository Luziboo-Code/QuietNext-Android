package com.quietnext.android.ui

import com.quietnext.android.R

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quietnext.android.AppContainer
import com.quietnext.android.core.ColorSwatch
import com.quietnext.android.core.QCard
import com.quietnext.android.core.QIconButton
import com.quietnext.android.core.QTextButton
import com.quietnext.android.core.useQuietColors
import com.quietnext.android.data.CalendarEventEntity
import com.quietnext.android.data.CalendarSearch
import com.quietnext.android.data.CalendarTransfer
import com.quietnext.android.data.windowsCalendarToEntity
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

private enum class CalendarViewMode { MONTH, WEEK, DAY }

@Composable
fun CalendarScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenDocument: (String) -> Unit,
) {
    val events by container.repository.events.collectAsStateWithLifecycle(initialValue = emptyList())
    val colors = useQuietColors()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var monthAnchor by remember { mutableStateOf(LocalDate.now().withDayOfMonth(1)) }
    var selectedDate by remember { mutableStateOf(LocalDate.now()) }
    var viewMode by rememberSaveable { mutableStateOf(CalendarViewMode.MONTH) }
    var filter by rememberSaveable { mutableStateOf("all") }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var regexSearch by rememberSaveable { mutableStateOf(false) }
    var showNewEditor by remember { mutableStateOf(false) }
    var editTarget by remember { mutableStateOf<CalendarEventEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<CalendarEventEntity?>(null) }
    var pendingPermissionEvent by remember { mutableStateOf<CalendarEventEntity?>(null) }
    var showMenu by remember { mutableStateOf(false) }
    var showImport by remember { mutableStateOf(false) }
    var showBatchDelete by remember { mutableStateOf(false) }

    fun showMessage(text: String) {
        scope.launch { snackbar.showSnackbar(text) }
    }

    fun persistEvent(event: CalendarEventEntity) {
        scope.launch {
            runCatching { container.repository.saveEvent(event) }
                .onSuccess { showMessage(if (event.reminderAt != null) "已保存活动并设置提醒" else "已保存活动") }
                .onFailure { showMessage("保存失败：${it.message ?: "未知错误"}") }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val event = pendingPermissionEvent
        pendingPermissionEvent = null
        if (event != null) persistEvent(event)
        if (!granted) {
            showMessage("未授予通知权限：活动仍会保存，但到期时不会弹出系统通知。")
        }
    }

    fun saveEventWithPermission(event: CalendarEventEntity) {
        val wantsNotification = event.reminderAt != null && !event.completed
        val needsRequest = wantsNotification && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needsRequest) {
            pendingPermissionEvent = event
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            persistEvent(event)
        }
    }

    val searchResult = remember(events, filter, searchQuery, regexSearch) {
        CalendarSearch.filter(events, filter, searchQuery, regexSearch)
    }
    val visibleEvents = searchResult.first
    val searchError = searchResult.second
    val eventsByDate = remember(visibleEvents) {
        val zone = ZoneId.systemDefault()
        val result = HashMap<LocalDate, MutableList<CalendarEventEntity>>()
        for (event in visibleEvents) {
            val startDate = Instant.ofEpochMilli(event.startAt).atZone(zone).toLocalDate()
            val endDate = event.endAt?.takeIf { it > event.startAt }
                ?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
                ?.takeIf { it >= startDate }
                ?: startDate
            var day = startDate
            var guard = 0
            while (!day.isAfter(endDate) && guard < 370) {
                result.getOrPut(day) { mutableListOf() }.add(event)
                day = day.plusDays(1)
                guard++
            }
        }
        result
    }

    fun moveSelection(deltaMonths: Long = 0, deltaDays: Long = 0) {
        when (viewMode) {
            CalendarViewMode.MONTH -> {
                val next = monthAnchor.plusMonths(deltaMonths)
                monthAnchor = next
                selectedDate = if (YearMonth.from(next) == YearMonth.from(LocalDate.now())) LocalDate.now() else next
            }
            CalendarViewMode.WEEK -> {
                val next = selectedDate.plusDays(deltaDays * 7)
                selectedDate = next
                monthAnchor = next.withDayOfMonth(1)
            }
            CalendarViewMode.DAY -> {
                val next = selectedDate.plusDays(deltaDays)
                selectedDate = next
                monthAnchor = next.withDayOfMonth(1)
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(colors.page)) {
        Column(modifier = Modifier.fillMaxSize()) {
            AppTopBar(
                title = "日历",
                subtitle = "活动与日期提醒",
                onBack = onBack,
                actions = {
                    QIconButton(
                        icon = R.drawable.ic_qn_calendar,
                        contentDescription = "回到今天",
                        onClick = {
                            val today = LocalDate.now()
                            monthAnchor = today.withDayOfMonth(1)
                            selectedDate = today
                        },
                    )
                    Box {
                        QIconButton(
                            icon = R.drawable.ic_qn_ellipsis,
                            contentDescription = "日历操作",
                            onClick = { showMenu = true },
                        )
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("导入日程") },
                                onClick = {
                                    showMenu = false
                                    showImport = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("导出 CSV") },
                                onClick = {
                                    showMenu = false
                                    val csv = CalendarTransfer.exportCsv(events)
                                    val send = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/csv"
                                        putExtra(Intent.EXTRA_SUBJECT, "QuietNext 日历")
                                        putExtra(Intent.EXTRA_TEXT, csv)
                                    }
                                    runCatching {
                                        context.startActivity(Intent.createChooser(send, "导出日历 CSV"))
                                    }.onSuccess { showMessage("已生成 CSV，选择应用导出") }
                                        .onFailure { showMessage("导出失败：${it.message ?: "未知错误"}") }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("批量删除") },
                                onClick = {
                                    showMenu = false
                                    showBatchDelete = true
                                },
                            )
                        }
                    }
                },
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("搜索标题、内容、备注（跨月份）") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                )
                ChoiceChip("正则", regexSearch) { regexSearch = !regexSearch }
                if (searchQuery.isNotBlank()) {
                    QIconButton(R.drawable.ic_qn_x, "清除搜索", { searchQuery = "" }, modifier = Modifier.size(40.dp))
                }
            }
            if (searchError != null) {
                Text(
                    "正则表达式无效：$searchError",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.danger,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ChoiceChip("月", viewMode == CalendarViewMode.MONTH) {
                    viewMode = CalendarViewMode.MONTH
                    monthAnchor = selectedDate.withDayOfMonth(1)
                }
                ChoiceChip("周", viewMode == CalendarViewMode.WEEK) { viewMode = CalendarViewMode.WEEK }
                ChoiceChip("日", viewMode == CalendarViewMode.DAY) { viewMode = CalendarViewMode.DAY }
                Spacer(Modifier.width(4.dp))
                ChoiceChip("全部", filter == "all") { filter = "all" }
                ChoiceChip("未完成", filter == "open") { filter = "open" }
                ChoiceChip("已完成", filter == "done") { filter = "done" }
            }
            BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                val wide = maxWidth >= 720.dp
                val monthContent: @Composable () -> Unit = {
                    MonthCalendarCard(
                        monthAnchor = monthAnchor,
                        selectedDate = selectedDate,
                        today = LocalDate.now(),
                        eventsByDate = eventsByDate,
                        onPreviousMonth = { moveSelection(deltaMonths = -1) },
                        onNextMonth = { moveSelection(deltaMonths = 1) },
                        onSelectDate = { selectedDate = it },
                    )
                }
                val agendaContent: @Composable () -> Unit = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                Column {
                                    Text(
                                        text = selectedDate.format(DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.SIMPLIFIED_CHINESE)),
                                        style = MaterialTheme.typography.titleLarge,
                                        color = colors.text,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = "共 ${eventsByDate[selectedDate].orEmpty().size} 项活动",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.secondaryText,
                                    )
                                }
                                if (viewMode == CalendarViewMode.DAY) {
                                    Spacer(Modifier.width(6.dp))
                                    QIconButton(R.drawable.ic_qn_chevron_left, "前一天", { moveSelection(deltaDays = -1) })
                                    QIconButton(R.drawable.ic_qn_chevron_right, "后一天", { moveSelection(deltaDays = 1) })
                                }
                            }
                            QTextButton(
                                text = "新建活动",
                                onClick = { showNewEditor = true },
                                primary = true,
                                icon = R.drawable.ic_qn_plus,
                            )
                        }
                        val dayEvents = eventsByDate[selectedDate].orEmpty().sortedBy { it.startAt }
                        if (dayEvents.isEmpty()) {
                            QCard(modifier = Modifier.fillMaxWidth(), padding = 20.dp) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                                    QIcon(R.drawable.ic_qn_calendar, contentDescription = null, tint = colors.tertiaryText, modifier = Modifier.size(32.dp))
                                    Spacer(Modifier.height(8.dp))
                                    Text("这一天还没有活动", style = MaterialTheme.typography.titleMedium, color = colors.text)
                                    Spacer(Modifier.height(4.dp))
                                    Text("点击「新建活动」记录日程，并可设置日期提醒。", style = MaterialTheme.typography.bodySmall, color = colors.secondaryText)
                                }
                            }
                        } else {
                            dayEvents.forEach { event ->
                                CalendarEventCard(
                                    event = event,
                                    onToggleComplete = { completed ->
                                        scope.launch {
                                            runCatching { container.repository.toggleEventCompleted(event.id, completed) }
                                                .onFailure { showMessage("更新失败：${it.message ?: "未知错误"}") }
                                        }
                                    },
                                    onEdit = { editTarget = event },
                                    onDelete = { deleteTarget = event },
                                    onOpenDocument = { id -> onOpenDocument(id) },
                                )
                            }
                        }
                        QCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp) {
                            Row(verticalAlignment = Alignment.Top) {
                                QIcon(R.drawable.ic_qne_reminder, contentDescription = null, tint = colors.primary, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    "提醒时间到达时会在通知栏弹出提醒；应用被系统限制后台时，提醒可能会略有延迟。可在设置中启用通知权限。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.secondaryText,
                                )
                            }
                        }
                    }
                }
                val weekContent: @Composable () -> Unit = {
                    WeekCalendarCard(
                        selectedDate = selectedDate,
                        today = LocalDate.now(),
                        eventsByDate = eventsByDate,
                        onPreviousWeek = { moveSelection(deltaDays = -1) },
                        onNextWeek = { moveSelection(deltaDays = 1) },
                        onSelectDay = { selectedDate = it },
                        onEditEvent = { editTarget = it },
                    )
                }
                if (wide && viewMode == CalendarViewMode.MONTH) {
                    Row(
                        modifier = Modifier.fillMaxSize().navigationBarsPadding(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Column(modifier = Modifier.weight(0.54f).verticalScroll(rememberScrollState())) { monthContent() }
                        Column(modifier = Modifier.weight(0.46f).verticalScroll(rememberScrollState())) { agendaContent() }
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        when (viewMode) {
                            CalendarViewMode.MONTH -> {
                                monthContent()
                                agendaContent()
                            }
                            CalendarViewMode.WEEK -> weekContent()
                            CalendarViewMode.DAY -> agendaContent()
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                }
            }
        }
        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp),
        )
    }

    if (showNewEditor) {
        EventEditorDialog(
            initial = null,
            defaultDate = selectedDate,
            onSave = { event ->
                showNewEditor = false
                saveEventWithPermission(event)
            },
            onDismiss = { showNewEditor = false },
        )
    }

    editTarget?.let { event ->
        EventEditorDialog(
            initial = event,
            defaultDate = selectedDate,
            onSave = { updated ->
                editTarget = null
                saveEventWithPermission(updated)
            },
            onDismiss = { editTarget = null },
        )
    }

    if (showImport) {
        ImportEventsDialog(
            year = selectedDate.year,
            onImport = { items ->
                scope.launch {
                    val existing = runCatching { container.repository.getAllEvents().associateBy { it.id } }.getOrDefault(emptyMap())
                    var added = 0
                    var updated = 0
                    for (item in items) {
                        val entity = windowsCalendarToEntity(item, existing[item.id])
                        val existed = existing.containsKey(item.id)
                        runCatching {
                            container.repository.saveEvent(entity)
                            if (existed) updated++ else added++
                        }.onFailure { showMessage("导入失败：${it.message ?: "未知错误"}") }
                    }
                    showMessage("已导入 $added 条，更新 $updated 条")
                    showImport = false
                }
            },
            onDismiss = { showImport = false },
        )
    }

    if (showBatchDelete) {
        BatchDeleteDialog(
            events = visibleEvents,
            onDelete = { ids ->
                scope.launch {
                    ids.forEach { id -> runCatching { container.repository.deleteEvent(id) } }
                    showMessage("已删除 ${ids.size} 条活动")
                    showBatchDelete = false
                }
            },
            onDismiss = { showBatchDelete = false },
        )
    }

    deleteTarget?.let { event ->
        ConfirmDialog(
            title = "删除活动",
            message = "删除「${event.title.ifBlank { "未命名活动" }}」？关联的提醒也会取消。",
            confirmLabel = "删除",
            danger = true,
            onConfirm = {
                scope.launch {
                    runCatching { container.repository.deleteEvent(event.id) }
                        .onSuccess { showMessage("已删除活动") }
                        .onFailure { showMessage("删除失败：${it.message ?: "未知错误"}") }
                }
            },
            onDismiss = { deleteTarget = null },
        )
    }
}

@Composable
private fun MonthCalendarCard(
    monthAnchor: LocalDate,
    selectedDate: LocalDate,
    today: LocalDate,
    eventsByDate: Map<LocalDate, List<CalendarEventEntity>>,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onSelectDate: (LocalDate) -> Unit,
) {
    val colors = useQuietColors()
    val weekdayLabels = listOf("日", "一", "二", "三", "四", "五", "六")
    val daysInMonth = monthAnchor.lengthOfMonth()
    val offset = monthAnchor.dayOfWeek.value % 7
    val cellCount = ((offset + daysInMonth + 6) / 7) * 7
    QCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = monthAnchor.format(DateTimeFormatter.ofPattern("yyyy年M月", Locale.SIMPLIFIED_CHINESE)),
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.text,
                        fontWeight = FontWeight.Bold,
                    )
                }
                QIconButton(R.drawable.ic_qn_chevron_left, "上个月", onPreviousMonth)
                QIconButton(R.drawable.ic_qn_chevron_right, "下个月", onNextMonth)
            }
            Spacer(Modifier.height(4.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                weekdayLabels.forEach { label ->
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (label == "六" || label == "日") colors.tertiaryText else colors.secondaryText,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f).padding(vertical = 6.dp),
                    )
                }
            }
            var cell = 0
            while (cell < cellCount) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    for (column in 0..6) {
                        val index = cell + column
                        val day = index - offset + 1
                        if (day in 1..daysInMonth) {
                            val date = monthAnchor.withDayOfMonth(day)
                            val selected = date == selectedDate
                            val isToday = date == today
                            val dayEvents = eventsByDate[date].orEmpty()
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(58.dp)
                                    .padding(2.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        when {
                                            selected -> colors.primary
                                            isToday -> colors.primarySoft
                                            else -> Color.Transparent
                                        },
                                    )
                                    .clickable { onSelectDate(date) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = day.toString(),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = when {
                                            selected -> Color.White
                                            isToday -> colors.primary
                                            else -> colors.text
                                        },
                                        fontWeight = if (selected || isToday) FontWeight.SemiBold else FontWeight.Normal,
                                    )
                                    if (dayEvents.isNotEmpty()) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                            dayEvents.take(3).forEach { event ->
                                                Box(
                                                    modifier = Modifier
                                                        .size(5.dp)
                                                        .clip(CircleShape)
                                                        .background(if (selected) Color.White else eventColor(event.color, colors)),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            Spacer(Modifier.weight(1f).height(58.dp))
                        }
                    }
                }
                cell += 7
            }
        }
    }
}

@Composable
private fun WeekCalendarCard(
    selectedDate: LocalDate,
    today: LocalDate,
    eventsByDate: Map<LocalDate, List<CalendarEventEntity>>,
    onPreviousWeek: () -> Unit,
    onNextWeek: () -> Unit,
    onSelectDay: (LocalDate) -> Unit,
    onEditEvent: (CalendarEventEntity) -> Unit,
) {
    val colors = useQuietColors()
    val offset = selectedDate.dayOfWeek.value % 7
    val start = selectedDate.minusDays(offset.toLong())
    val days = (0L..6L).map { start.plusDays(it) }
    QCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${days.first().format(DateTimeFormatter.ofPattern("M月d日"))} – ${days.last().format(DateTimeFormatter.ofPattern("M月d日"))}",
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.text,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                QIconButton(R.drawable.ic_qn_chevron_left, "上一周", onPreviousWeek)
                QIconButton(R.drawable.ic_qn_chevron_right, "下一周", onNextWeek)
            }
            days.forEach { day ->
                val isSelected = day == selectedDate
                val isToday = day == today
                val dayEvents = eventsByDate[day].orEmpty().sortedBy { it.startAt }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isSelected) colors.primarySoft else Color.Transparent)
                        .clickable { onSelectDay(day) }
                        .padding(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = day.format(DateTimeFormatter.ofPattern("E M月d日", Locale.SIMPLIFIED_CHINESE)),
                            style = MaterialTheme.typography.labelLarge,
                            color = when {
                                isToday -> colors.primary
                                isSelected -> colors.text
                                else -> colors.secondaryText
                            },
                            fontWeight = if (isToday || isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "${dayEvents.size} 项",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.tertiaryText,
                        )
                    }
                    dayEvents.forEach { event ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.card)
                                .clickable { onEditEvent(event) }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(eventColor(event.color, colors)),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = event.title.ifBlank { "未命名活动" },
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (event.completed) colors.secondaryText else colors.text,
                                textDecoration = if (event.completed) TextDecoration.LineThrough else null,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = if (event.allDay) "全天" else formatEventTime(event.startAt),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.secondaryText,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun eventColor(name: String, colors: com.quietnext.android.core.QuietColors): Color = when (name) {
    "green" -> Color(0xFF35BD4B)
    "orange" -> Color(0xFFFF811A)
    "red" -> Color(0xFFD14345)
    "purple" -> Color(0xFF9B6BF5)
    "teal" -> Color(0xFF2DBEAB)
    "indigo" -> Color(0xFF5B65F5)
    "yellow" -> Color(0xFFFFC60A)
    "pink" -> Color(0xFFE255A0)
    else -> colors.primary
}

@Composable
private fun CalendarEventCard(
    event: CalendarEventEntity,
    onToggleComplete: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onOpenDocument: (String) -> Unit,
) {
    val colors = useQuietColors()
    val accent = eventColor(event.color, colors)
    var menuOpen by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.card)
            .border(1.dp, colors.divider, shape)
            .clickable(onClick = onEdit)
            .padding(start = 4.dp, end = 2.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(modifier = Modifier.width(4.dp).height(50.dp).clip(RoundedCornerShape(2.dp)).background(accent))
        Box(
            modifier = Modifier.size(48.dp).clickable { onToggleComplete(!event.completed) },
            contentAlignment = Alignment.Center,
        ) {
            Checkbox(
                checked = event.completed,
                onCheckedChange = { onToggleComplete(it) },
                modifier = Modifier.size(36.dp),
            )
        }
        Column(modifier = Modifier.weight(1f).padding(top = 2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (event.allDay) "全天" else formatEventRange(event),
                    style = MaterialTheme.typography.labelLarge,
                    color = accent,
                    fontWeight = FontWeight.SemiBold,
                )
                if (event.reminderAt != null) {
                    Spacer(Modifier.width(6.dp))
                    QIcon(R.drawable.ic_qne_reminder, contentDescription = "有提醒", tint = colors.secondaryText, modifier = Modifier.size(14.dp))
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = event.title.ifBlank { "未命名活动" },
                style = MaterialTheme.typography.titleMedium,
                color = if (event.completed) colors.secondaryText else colors.text,
                fontWeight = FontWeight.SemiBold,
                textDecoration = if (event.completed) TextDecoration.LineThrough else null,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (event.details.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = event.details,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.text,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (event.note.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = event.note,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.secondaryText,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (event.documentId != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "已关联文档",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.primary,
                )
            }
        }
        Box {
            QIconButton(
                icon = R.drawable.ic_qn_ellipsis,
                contentDescription = "活动操作",
                onClick = { menuOpen = true },
                tint = colors.secondaryText,
            )
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("编辑") },
                    leadingIcon = { QIcon(R.drawable.ic_qn_square_pen, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onEdit()
                    },
                )
                if (event.documentId != null) {
                    DropdownMenuItem(
                        text = { Text("打开关联文档") },
                        leadingIcon = { QIcon(R.drawable.ic_qn_expand, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            event.documentId?.let(onOpenDocument)
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text("删除", color = colors.danger) },
                    leadingIcon = { QIcon(R.drawable.ic_qn_bin, contentDescription = null, tint = colors.danger) },
                    onClick = {
                        menuOpen = false
                        onDelete()
                    },
                )
            }
        }
    }
}

private fun formatEventTime(millis: Long): String =
    java.text.SimpleDateFormat("HH:mm", Locale.getDefault()).format(java.util.Date(millis))

private fun formatEventRange(event: CalendarEventEntity): String {
    val start = formatEventTime(event.startAt)
    val end = event.endAt?.takeIf { it > event.startAt }?.let { formatEventTime(it) }
    return if (end != null && end != start) "$start–$end" else start
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventEditorDialog(
    initial: CalendarEventEntity?,
    defaultDate: LocalDate,
    onSave: (CalendarEventEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = useQuietColors()
    val zone = ZoneId.systemDefault()
    val initialDate = remember(initial) {
        initial?.let { Instant.ofEpochMilli(it.startAt).atZone(zone).toLocalDate() } ?: defaultDate
    }
    val initialStart = remember(initial) {
        initial?.let { Instant.ofEpochMilli(it.startAt).atZone(zone).toLocalTime() } ?: LocalTime.of(9, 0)
    }
    val initialEnd = remember(initial) {
        initial?.endAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalTime() }
            ?: initialStart.plusHours(1).let { if (it.hour == 0 && it.minute == 0) LocalTime.of(23, 59) else it }
    }
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var details by remember { mutableStateOf(initial?.details.orEmpty()) }
    var note by remember { mutableStateOf(initial?.note.orEmpty()) }
    var date by remember { mutableStateOf(initialDate) }
    var startHour by remember { mutableStateOf(initialStart.hour) }
    var startMinute by remember { mutableStateOf(initialStart.minute) }
    var endHour by remember { mutableStateOf(initialEnd.hour) }
    var endMinute by remember { mutableStateOf(initialEnd.minute) }
    var allDay by remember { mutableStateOf(initial?.allDay ?: false) }
    var color by remember { mutableStateOf(initial?.color ?: "blue") }
    var completed by remember { mutableStateOf(initial?.completed ?: false) }
    val initialReminderOffset = remember(initial) {
        initial?.let { event ->
            event.reminderAt?.let { reminder ->
                val base = event.startAt + if (event.allDay) 9 * 3_600_000L else 0L
                ((reminder - base) / 60_000L).toInt()
            }
        }
    }
    var reminderOffset by remember { mutableStateOf<Int?>(initialReminderOffset) }
    var error by remember { mutableStateOf<String?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showStartPicker by remember { mutableStateOf(false) }
    var showEndPicker by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier.fillMaxSize().imePadding().padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier.widthIn(max = 540.dp).fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = colors.card,
            ) {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = if (initial == null) "新建活动" else "编辑活动",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.text,
                        fontWeight = FontWeight.Bold,
                    )
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it; error = null },
                        label = { Text("标题") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    )
                    OutlinedTextField(
                        value = details,
                        onValueChange = { details = it },
                        label = { Text("活动内容（可选）") },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp, max = 140.dp),
                        shape = RoundedCornerShape(12.dp),
                    )
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("备注（可选）") },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp, max = 140.dp),
                        shape = RoundedCornerShape(12.dp),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, colors.divider, RoundedCornerShape(12.dp))
                            .clickable { showDatePicker = true }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Column {
                            Text("日期", style = MaterialTheme.typography.labelMedium, color = colors.secondaryText)
                            Text(
                                date.format(DateTimeFormatter.ofPattern("yyyy年M月d日", Locale.SIMPLIFIED_CHINESE)),
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.text,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (!allDay) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 52.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(1.dp, colors.divider, RoundedCornerShape(12.dp))
                                    .clickable { showStartPicker = true }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Column {
                                    Text("开始", style = MaterialTheme.typography.labelMedium, color = colors.secondaryText)
                                    Text(
                                        String.format(Locale.getDefault(), "%02d:%02d", startHour, startMinute),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = colors.text,
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 52.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(1.dp, colors.divider, RoundedCornerShape(12.dp))
                                    .clickable { showEndPicker = true }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Column {
                                    Text("结束", style = MaterialTheme.typography.labelMedium, color = colors.secondaryText)
                                    Text(
                                        String.format(Locale.getDefault(), "%02d:%02d", endHour, endMinute),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = colors.text,
                                    )
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { allDay = !allDay },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = allDay, onCheckedChange = { allDay = it }, modifier = Modifier.size(40.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("全天活动", style = MaterialTheme.typography.bodyMedium, color = colors.text)
                    }
                    Text("颜色", style = MaterialTheme.typography.labelLarge, color = colors.secondaryText)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        listOf("blue", "green", "purple", "orange", "red", "pink", "teal", "indigo", "yellow").forEach { name ->
                            ColorSwatch(
                                color = eventColor(name, colors),
                                selected = color == name,
                                onClick = { color = name },
                                label = name,
                            )
                        }
                    }
                    Text("提醒", style = MaterialTheme.typography.labelLarge, color = colors.secondaryText)
                    val reminderOptions: List<Pair<Int?, String>> = buildList {
                        add(null to "不提醒")
                        add(0 to "准时")
                        add(-5 to "提前 5 分钟")
                        add(-15 to "提前 15 分钟")
                        add(-60 to "提前 1 小时")
                        add(-1440 to "提前 1 天")
                        if (initialReminderOffset != null && initialReminderOffset !in listOf(0, -5, -15, -60, -1440)) {
                            if (initialReminderOffset >= 0) add(initialReminderOffset to "延后 ${initialReminderOffset} 分钟")
                            else add(initialReminderOffset to "提前 ${-initialReminderOffset} 分钟")
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        reminderOptions.forEach { (offset, label) ->
                            ChoiceChip(label, reminderOffset == offset) { reminderOffset = offset }
                        }
                    }
                    if (reminderOffset != null) {
                        Text(
                            "所选时间早于当前时间时，会保存活动但不会立即弹出提醒。",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.tertiaryText,
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { completed = !completed },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = completed, onCheckedChange = { completed = it }, modifier = Modifier.size(40.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("已完成", style = MaterialTheme.typography.bodyMedium, color = colors.text)
                    }
                    error?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = colors.danger)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        QTextButton(
                            text = "取消",
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f),
                        )
                        QTextButton(
                            text = "保存",
                            onClick = {
                                if (title.isBlank()) {
                                    error = "标题不能为空"
                                    return@QTextButton
                                }
                                val startTime = if (allDay) LocalTime.MIDNIGHT else LocalTime.of(startHour, startMinute)
                                val endTime = if (allDay) LocalTime.of(23, 59) else LocalTime.of(endHour, endMinute)
                                val startAt = date.atTime(startTime).atZone(zone).toInstant().toEpochMilli()
                                val endAt = date.atTime(endTime).atZone(zone).toInstant().toEpochMilli()
                                if (!allDay && endAt <= startAt) {
                                    error = "结束时间要晚于开始时间"
                                    return@QTextButton
                                }
                                val base = startAt + if (allDay) 9 * 3_600_000L else 0L
                                val reminderAt = reminderOffset?.let { base + it * 60_000L }
                                error = null
                                onSave(
                                    CalendarEventEntity(
                                        id = initial?.id ?: UUID.randomUUID().toString(),
                                        title = title.trim(),
                                        note = note.trim(),
                                        details = details.trim(),
                                        startAt = startAt,
                                        endAt = endAt,
                                        allDay = allDay,
                                        reminderAt = reminderAt,
                                        documentId = initial?.documentId,
                                        color = color,
                                        completed = completed,
                                        createdAt = initial?.createdAt ?: System.currentTimeMillis(),
                                    ),
                                )
                            },
                            enabled = title.isNotBlank(),
                            primary = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { millis ->
                        date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                    }
                    showDatePicker = false
                }) { Text("确定", color = colors.primary) }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("取消", color = colors.secondaryText) }
            },
        ) {
            DatePicker(state = state)
        }
    }

    if (showStartPicker) {
        val state = rememberTimePickerState(initialHour = startHour, initialMinute = startMinute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { showStartPicker = false },
            title = { Text("开始时间", fontWeight = FontWeight.SemiBold) },
            text = {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TimeInput(state = state)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    startHour = state.hour
                    startMinute = state.minute
                    showStartPicker = false
                }) { Text("确定", color = colors.primary) }
            },
            dismissButton = {
                TextButton(onClick = { showStartPicker = false }) { Text("取消", color = colors.secondaryText) }
            },
        )
    }

    if (showEndPicker) {
        val state = rememberTimePickerState(initialHour = endHour, initialMinute = endMinute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { showEndPicker = false },
            title = { Text("结束时间", fontWeight = FontWeight.SemiBold) },
            text = {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TimeInput(state = state)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    endHour = state.hour
                    endMinute = state.minute
                    showEndPicker = false
                }) { Text("确定", color = colors.primary) }
            },
            dismissButton = {
                TextButton(onClick = { showEndPicker = false }) { Text("取消", color = colors.secondaryText) }
            },
        )
    }
}

@Composable
private fun ImportEventsDialog(
    year: Int,
    onImport: (List<com.quietnext.android.data.WinCalendarEvent>) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = useQuietColors()
    var text by remember { mutableStateOf(CalendarTransfer.help()) }
    val parsed = remember(text, year) { CalendarTransfer.parse(text, year) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(modifier = Modifier.fillMaxSize().imePadding().padding(16.dp), contentAlignment = Alignment.Center) {
            Surface(modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = colors.card) {
                Column(modifier = Modifier.padding(18.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("导入日程", style = MaterialTheme.typography.titleLarge, color = colors.text, fontWeight = FontWeight.Bold)
                    Text(
                        "粘贴每行一条的日期标题、CSV 模板，或助手返回的 {\"events\":[...]} JSON。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.secondaryText,
                    )
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 300.dp),
                        textStyle = MaterialTheme.typography.bodySmall,
                        shape = RoundedCornerShape(12.dp),
                    )
                    val preview = parsed.first.take(4)
                    if (preview.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            preview.forEach { event ->
                                Text(
                                    "${Instant.ofEpochSecond(event.start).atZone(ZoneId.systemDefault()).toLocalDate()} · ${event.title}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.secondaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (parsed.first.size > 4) {
                                Text("还有 ${parsed.first.size - 4} 条", style = MaterialTheme.typography.bodySmall, color = colors.tertiaryText)
                            }
                        }
                    } else {
                        Text("没有可导入的条目：每行至少要有日期和标题。", style = MaterialTheme.typography.bodySmall, color = colors.danger)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        QTextButton("取消", onClick = onDismiss, modifier = Modifier.weight(1f))
                        QTextButton(
                            text = if (parsed.second > 0) "导入 ${parsed.first.size} 条（跳过 ${parsed.second}）" else "导入 ${parsed.first.size} 条",
                            onClick = { onImport(parsed.first) },
                            enabled = parsed.first.isNotEmpty(),
                            primary = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BatchDeleteDialog(
    events: List<CalendarEventEntity>,
    onDelete: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = useQuietColors()
    var selected by remember { mutableStateOf(setOf<String>()) }
    val ordered = remember(events) { events.sortedBy { it.startAt } }
    var armed by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
            Surface(modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = colors.card) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("批量删除", style = MaterialTheme.typography.titleLarge, color = colors.text, fontWeight = FontWeight.Bold)
                    if (ordered.isEmpty()) {
                        Text("暂无活动", style = MaterialTheme.typography.bodyMedium, color = colors.secondaryText)
                    } else {
                        Column(modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                            ordered.forEach { event ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                                        .clickable {
                                            armed = false
                                            selected = if (event.id in selected) selected - event.id else selected + event.id
                                        },
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(
                                        checked = event.id in selected,
                                        onCheckedChange = { checked ->
                                            armed = false
                                            selected = if (checked) selected + event.id else selected - event.id
                                        },
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(event.title.ifBlank { "未命名活动" }, style = MaterialTheme.typography.bodyMedium, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            Instant.ofEpochMilli(event.startAt).atZone(ZoneId.systemDefault()).toLocalDate().toString(),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.secondaryText,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        QTextButton("取消", onClick = onDismiss, modifier = Modifier.weight(1f))
                        QTextButton(
                            text = if (armed) "确认删除 ${selected.size} 条" else "删除选中（${selected.size}）",
                            onClick = {
                                if (!armed) armed = true else onDelete(selected.toList())
                            },
                            enabled = selected.isNotEmpty(),
                            danger = true,
                            primary = false,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}
