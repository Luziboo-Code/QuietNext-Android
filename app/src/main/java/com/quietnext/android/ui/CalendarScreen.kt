package com.quietnext.android.ui

import com.quietnext.android.R

import android.Manifest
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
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
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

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
    var showNewEditor by remember { mutableStateOf(false) }
    var editTarget by remember { mutableStateOf<CalendarEventEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<CalendarEventEntity?>(null) }
    var pendingPermissionEvent by remember { mutableStateOf<CalendarEventEntity?>(null) }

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

    val eventsByDate = remember(events) {
        events.groupBy { event ->
            Instant.ofEpochMilli(event.startAt).atZone(ZoneId.systemDefault()).toLocalDate()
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
                },
            )
            BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                val wide = maxWidth >= 720.dp
                val monthContent: @Composable () -> Unit = {
                    MonthCalendarCard(
                        monthAnchor = monthAnchor,
                        selectedDate = selectedDate,
                        today = LocalDate.now(),
                        eventsByDate = eventsByDate,
                        onPreviousMonth = {
                            val next = monthAnchor.minusMonths(1)
                            monthAnchor = next
                            selectedDate = if (YearMonth.from(next) == YearMonth.from(LocalDate.now())) LocalDate.now() else next
                        },
                        onNextMonth = {
                            val next = monthAnchor.plusMonths(1)
                            monthAnchor = next
                            selectedDate = if (YearMonth.from(next) == YearMonth.from(LocalDate.now())) LocalDate.now() else next
                        },
                        onSelectDate = { selectedDate = it },
                    )
                }
                val agendaContent: @Composable () -> Unit = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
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
                if (wide) {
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
                        monthContent()
                        agendaContent()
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
    val weekdayLabels = listOf("一", "二", "三", "四", "五", "六", "日")
    val daysInMonth = monthAnchor.lengthOfMonth()
    val offset = monthAnchor.dayOfWeek.value - 1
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
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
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
                                    .height(52.dp)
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
                            Spacer(Modifier.weight(1f).height(52.dp))
                        }
                    }
                }
                cell += 7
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
                    text = if (event.allDay) "全天" else formatEventTime(event.startAt),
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

private fun formatEventTime(millis: Long): String {
    return java.text.SimpleDateFormat("HH:mm", Locale.getDefault()).format(java.util.Date(millis))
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
    val initialTime = remember(initial) {
        initial?.let { Instant.ofEpochMilli(it.startAt).atZone(zone).toLocalTime() } ?: LocalTime.of(9, 0)
    }
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var note by remember { mutableStateOf(initial?.note.orEmpty()) }
    var date by remember { mutableStateOf(initialDate) }
    var hour by remember { mutableStateOf(initialTime.hour) }
    var minute by remember { mutableStateOf(initialTime.minute) }
    var allDay by remember { mutableStateOf(initial?.allDay ?: false) }
    var color by remember { mutableStateOf(initial?.color ?: "blue") }
    val initialOffset = remember(initial) {
        initial?.let { event ->
            event.reminderAt?.let { reminder ->
                ((reminder - event.startAt) / 60_000L).toInt()
            }
        }
    }
    var reminderOffset by remember { mutableStateOf<Int?>(initialOffset) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }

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
                        onValueChange = { title = it },
                        label = { Text("标题") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    )
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("备注（可选）") },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 88.dp, max = 160.dp),
                        shape = RoundedCornerShape(12.dp),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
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
                        if (!allDay) {
                            Box(
                                modifier = Modifier
                                    .width(124.dp)
                                    .heightIn(min = 52.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(1.dp, colors.divider, RoundedCornerShape(12.dp))
                                    .clickable { showTimePicker = true }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                Column {
                                    Text("时间", style = MaterialTheme.typography.labelMedium, color = colors.secondaryText)
                                    Text(
                                        String.format(Locale.getDefault(), "%02d:%02d", hour, minute),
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
                        listOf("blue", "green", "orange", "red", "purple", "teal", "indigo", "yellow", "pink").forEach { name ->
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
                        add(0 to "开始时")
                        add(-10 to "提前 10 分钟")
                        add(-30 to "提前 30 分钟")
                        add(-60 to "提前 1 小时")
                        if (initialOffset != null && initialOffset !in listOf(0, -10, -30, -60)) {
                            if (initialOffset > 0) add(initialOffset to "延后 ${initialOffset} 分钟")
                            else add(initialOffset to "提前 ${-initialOffset} 分钟")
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
                                val time = if (allDay) LocalTime.MIDNIGHT else LocalTime.of(hour, minute)
                                val startAt = date.atTime(time).atZone(zone).toInstant().toEpochMilli()
                                val reminderAt = reminderOffset?.let { startAt + it * 60_000L }
                                onSave(
                                    CalendarEventEntity(
                                        id = initial?.id ?: UUID.randomUUID().toString(),
                                        title = title.trim().ifBlank { "未命名活动" },
                                        note = note.trim(),
                                        startAt = startAt,
                                        endAt = initial?.endAt,
                                        allDay = allDay,
                                        reminderAt = reminderAt,
                                        documentId = initial?.documentId,
                                        color = color,
                                        completed = initial?.completed ?: false,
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

    if (showTimePicker) {
        val state = rememberTimePickerState(initialHour = hour, initialMinute = minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("选择时间", fontWeight = FontWeight.SemiBold) },
            text = {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TimeInput(state = state)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    hour = state.hour
                    minute = state.minute
                    showTimePicker = false
                }) { Text("确定", color = colors.primary) }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text("取消", color = colors.secondaryText) }
            },
        )
    }
}
