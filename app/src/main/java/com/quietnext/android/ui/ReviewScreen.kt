package com.quietnext.android.ui

import com.quietnext.android.R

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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quietnext.android.AppContainer
import com.quietnext.android.core.QCard
import com.quietnext.android.core.QIconButton
import com.quietnext.android.core.QTextButton
import com.quietnext.android.core.useQuietColors
import com.quietnext.android.data.AiConfig
import com.quietnext.android.data.AiMessage
import com.quietnext.android.data.AiProviders
import com.quietnext.android.data.DocumentEntity
import com.quietnext.android.data.ReviewAi
import com.quietnext.android.data.ReviewAiDraft
import com.quietnext.android.data.ReviewRules
import com.quietnext.android.data.WinExamRecord
import com.quietnext.android.data.WinReviewCard
import com.quietnext.android.data.WinReviewLog
import com.quietnext.android.data.WinReviewStore
import com.quietnext.android.data.parseWindowsExams
import com.quietnext.android.data.parseWindowsReview
import com.quietnext.android.data.serializeWindowsExams
import com.quietnext.android.data.serializeWindowsReview
import kotlinx.coroutines.launch

private data class SessionState(
    val queue: List<String>,
    val at: Int = 0,
    val revealed: Boolean = false,
    val completed: Int = 0,
    val picks: Set<Int> = emptySet(),
    val scored: Boolean = false,
)

private data class ExamState(
    val cards: List<WinReviewCard>,
    val at: Int = 0,
    val picks: List<Set<Int>>,
    val score: Pair<Int, Int>? = null,
)

@Composable
fun ReviewScreen(
    container: AppContainer,
    onBack: () -> Unit,
) {
    val colors = useQuietColors()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val settings by container.settingsStore.settings.collectAsStateWithLifecycle()
    val syncState by container.syncCoordinator.state.collectAsStateWithLifecycle()

    fun loadStore(): WinReviewStore {
        val raw = runCatching { container.repository.readQuietFile("review.json") }.getOrNull()
        return raw?.let { parseWindowsReview(String(it, Charsets.UTF_8)) } ?: WinReviewStore()
    }

    fun loadExams(): List<WinExamRecord> {
        val raw = runCatching { container.repository.readQuietFile("exams.json") }.getOrNull()
        return raw?.let { parseWindowsExams(String(it, Charsets.UTF_8)) } ?: emptyList()
    }

    var review by remember { mutableStateOf(loadStore()) }
    var exams by remember { mutableStateOf(loadExams()) }
    var filter by rememberSaveable { mutableStateOf("all") }
    var session by remember { mutableStateOf<SessionState?>(null) }
    var exam by remember { mutableStateOf<ExamState?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var editingCard by remember { mutableStateOf<WinReviewCard?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var showAi by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<WinReviewCard?>(null) }

    fun showMessage(text: String) {
        scope.launch { snackbar.showSnackbar(text) }
    }

    fun saveReview(cards: List<WinReviewCard>, log: List<WinReviewLog>) {
        val store = WinReviewStore(cards, log)
        runCatching { container.repository.writeQuietFile("review.json", serializeWindowsReview(store)) }
            .onSuccess { review = store }
            .onFailure { showMessage("保存失败：${it.message ?: "未知错误"}") }
    }

    fun saveExams(records: List<WinExamRecord>) {
        val trimmed = records.sortedBy { it.time }.takeLast(50)
        runCatching { container.repository.writeQuietFile("exams.json", serializeWindowsExams(trimmed)) }
            .onSuccess { exams = trimmed }
            .onFailure { showMessage("保存失败：${it.message ?: "未知错误"}") }
    }

    fun startReview() {
        val now = System.currentTimeMillis() / 1000
        val queue = ReviewRules.buildQueue(
            review.cards,
            review.log,
            now,
            settings.reviewNewPerDay,
            settings.reviewMaxPerDay,
            settings.reviewRandom,
        )
        if (queue.isEmpty()) {
            showMessage("现在没有需要复习的卡片")
            return
        }
        exam = null
        showEditor = false
        session = SessionState(queue)
    }

    fun startExam() {
        if (review.cards.isEmpty()) {
            showMessage("还没有可出题的卡片")
            return
        }
        val rnd = java.util.Random(System.currentTimeMillis())
        val shuffled = review.cards.toMutableList()
        for (i in shuffled.size - 1 downTo 1) {
            val j = rnd.nextInt(i + 1)
            val tmp = shuffled[i]
            shuffled[i] = shuffled[j]
            shuffled[j] = tmp
        }
        val take = shuffled.size.coerceAtMost(settings.reviewExamSize.coerceAtLeast(3))
        session = null
        showEditor = false
        exam = ExamState(cards = shuffled.take(take), picks = List(take) { emptySet() })
    }

    var lastNonce by remember { mutableStateOf(syncState.nonce) }
    LaunchedEffect(syncState.nonce) {
        if (syncState.nonce != lastNonce) {
            lastNonce = syncState.nonce
            if (session == null && exam == null && !showEditor) {
                review = loadStore()
                exams = loadExams()
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(colors.page)) {
        Column(modifier = Modifier.fillMaxSize()) {
            val now = System.currentTimeMillis() / 1000
            val due = review.cards.count { ReviewRules.isDue(it, now) }
            val fresh = review.cards.count { it.state == "new" }
            AppTopBar(
                title = "复习",
                subtitle = "$due 张待复习 · $fresh 张新卡片",
                onBack = onBack,
                actions = {
                    if (session != null || exam != null) {
                        QTextButton(
                            text = if (session != null) "结束复习" else "退出试卷",
                            onClick = { session = null; exam = null },
                        )
                    } else {
                        QTextButton(text = "开始复习", onClick = { startReview() }, primary = true)
                    }
                },
            )
            if (session != null) {
                ReviewSessionContent(
                    store = review,
                    session = session!!,
                    retention = settings.reviewRetention,
                    onUpdate = { session = it },
                    onRate = { card, rating ->
                        val at = System.currentTimeMillis() / 1000
                        val scheduled = ReviewRules.schedule(card, rating, at, settings.reviewRetention)
                        val updatedCards = review.cards.map { if (it.id == card.id) scheduled else it }
                        val log = review.log + WinReviewLog(
                            time = at,
                            card = card.id,
                            rating = rating,
                            interval = scheduled.interval,
                            wasNew = card.state == "new",
                        )
                        saveReview(updatedCards, log)
                        val current = session
                        if (current != null) {
                            session = current.copy(
                                at = current.at + 1,
                                completed = current.completed + 1,
                                revealed = false,
                                picks = emptySet(),
                                scored = false,
                            )
                        }
                    },
                    onFinish = { session = null },
                    colors = colors,
                )
            } else if (exam != null) {
                ReviewExamContent(
                    state = exam!!,
                    onUpdate = { exam = it },
                    onStartAnother = { startExam() },
                    onFinish = { exam = null },
                    onScore = { right, total ->
                        saveExams(exams + WinExamRecord(System.currentTimeMillis() / 1000, right, total))
                    },
                    colors = colors,
                )
            } else if (showEditor) {
                ReviewCardEditor(
                    initial = editingCard,
                    colors = colors,
                    onCancel = { showEditor = false; editingCard = null },
                    onSave = { saved ->
                        val nowSec = System.currentTimeMillis() / 1000
                        val existing = editingCard
                        val card = if (existing == null) {
                            saved.copy(
                                id = java.util.UUID.randomUUID().toString(),
                                created = nowSec,
                                due = nowSec,
                                interval = 0,
                                ease = 2.5,
                                reps = 0,
                                lapses = 0,
                                state = "new",
                                last = 0,
                            )
                        } else {
                            saved.copy(
                                id = existing.id,
                                source = existing.source,
                                created = existing.created,
                                due = existing.due,
                                interval = existing.interval,
                                ease = existing.ease,
                                reps = existing.reps,
                                lapses = existing.lapses,
                                state = existing.state,
                                last = existing.last,
                            )
                        }
                        val updated = review.cards.toMutableList()
                        val index = updated.indexOfFirst { it.id == card.id }
                        if (index >= 0) updated[index] = card else updated.add(card)
                        saveReview(updated, review.log)
                        showEditor = false
                        editingCard = null
                    },
                    onDelete = { card -> deleteTarget = card },
                )
            } else {
                val content: @Composable () -> Unit = {
                    Column(
                        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            QTextButton(text = "新建卡片", onClick = { editingCard = null; showEditor = true }, icon = R.drawable.ic_qn_plus)
                            QTextButton(
                                text = if (settings.reviewRandom) "随机" else "顺序",
                                onClick = {
                                    container.settingsStore.update { it.copy(reviewRandom = !it.reviewRandom) }
                                },
                                icon = if (settings.reviewRandom) R.drawable.ic_qn_shuffle else R.drawable.ic_qne_list_ordered,
                            )
                            QTextButton(
                                text = if (exam != null) "退出试卷" else "试卷",
                                onClick = { if (exam != null) exam = null else startExam() },
                                icon = R.drawable.ic_qne_todo_check,
                            )
                            QTextButton(text = "AI 生成卡片", onClick = { showAi = true })
                            QTextButton(text = "复习设置", onClick = { showSettings = true })
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ChoiceChip("全部 (${review.cards.size})", filter == "all") { filter = "all" }
                            ChoiceChip("待复习 ($due)", filter == "due") { filter = "due" }
                            ChoiceChip("新卡片 ($fresh)", filter == "new") { filter = "new" }
                        }
                        val visible = ReviewRules.sortCards(review.cards, now, filter)
                        if (visible.isEmpty()) {
                            QCard(modifier = Modifier.fillMaxWidth(), padding = 24.dp) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                                    QIcon(R.drawable.ic_qn_review, contentDescription = null, tint = colors.primary, modifier = Modifier.size(36.dp))
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        if (review.cards.isEmpty()) "还没有卡片" else "暂无符合条件的卡片",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = colors.text,
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        "正面写问题，背面写答案，之后按间隔安排复习。",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.secondaryText,
                                        textAlign = TextAlign.Center,
                                    )
                                    if (review.cards.isEmpty()) {
                                        Spacer(Modifier.height(10.dp))
                                        QTextButton(
                                            text = "新建卡片",
                                            onClick = { editingCard = null; showEditor = true },
                                            primary = true,
                                            icon = R.drawable.ic_qn_plus,
                                        )
                                    }
                                }
                            }
                        } else {
                            visible.forEach { card ->
                                ReviewCardRow(card = card, now = now, onClick = {
                                    editingCard = card
                                    showEditor = true
                                })
                            }
                        }
                        ReviewStatsCard(container = container, review = review, now = now, colors = colors)
                    }
                }
                Box(modifier = Modifier.fillMaxSize()) {
                    content()
                }
            }
        }
        SnackbarHost(hostState = snackbar, modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp))
    }

    deleteTarget?.let { card ->
        ConfirmDialog(
            title = "删除卡片",
            message = "删除「${card.front.take(40)}」？相关复习记录也会移除。",
            confirmLabel = "删除",
            danger = true,
            onConfirm = {
                val cards = review.cards.filterNot { it.id == card.id }
                val log = review.log.filterNot { it.card == card.id }
                saveReview(cards, log)
                deleteTarget = null
                showEditor = false
                editingCard = null
            },
            onDismiss = { deleteTarget = null },
        )
    }

    if (showSettings) {
        ReviewSettingsDialog(
            container = container,
            onDismiss = { showSettings = false },
        )
    }

    if (showAi) {
        ReviewAiDialog(
            container = container,
            onAdd = { drafts, selectedDocs ->
                val nowSec = System.currentTimeMillis() / 1000
                val fallbackSource = selectedDocs.singleOrNull()?.title.orEmpty()
                val added = drafts.map { draft ->
                    WinReviewCard(
                        id = java.util.UUID.randomUUID().toString(),
                        front = draft.front,
                        back = draft.back,
                        kind = draft.kind,
                        options = draft.options,
                        correct = draft.correct,
                        source = draft.source.ifBlank { fallbackSource },
                        explain = draft.explain,
                        created = nowSec,
                        due = nowSec,
                        interval = 0,
                        ease = 2.5,
                        reps = 0,
                        lapses = 0,
                        state = "new",
                        last = 0,
                    )
                }
                saveReview(review.cards + added, review.log)
                showAi = false
                showMessage("已添加 ${added.size} 张卡片")
            },
            onDismiss = { showAi = false },
        )
    }
}

@Composable
private fun ReviewCardRow(card: WinReviewCard, now: Long, onClick: () -> Unit) {
    val colors = useQuietColors()
    val accent = when (card.state) {
        "new" -> colors.primary
        "review" -> Color(0xFF0F7B6C)
        else -> Color(0xFFD9730D)
    }
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier.fillMaxWidth().clip(shape).background(colors.card).border(1.dp, colors.divider, shape)
            .clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.width(4.dp).height(34.dp).clip(RoundedCornerShape(2.dp)).background(accent))
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                card.front,
                style = MaterialTheme.typography.titleMedium,
                color = colors.text,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${ReviewRules.statusLabel(card.state)} · ${ReviewRules.dueLabel(card, now)} · ${ReviewRules.kindLabel(card.kind)}",
                style = MaterialTheme.typography.bodySmall,
                color = colors.secondaryText,
            )
        }
    }
}

@Composable
private fun ReviewStatsCard(container: AppContainer, review: WinReviewStore, now: Long, colors: com.quietnext.android.core.QuietColors) {
    val settings by container.settingsStore.settings.collectAsStateWithLifecycle()
    @Composable
    fun row(label: String, value: String, color: Color = colors.text) {
        Row(modifier = Modifier.fillMaxWidth().height(30.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = colors.secondaryText, modifier = Modifier.weight(1f))
            Text(value, style = MaterialTheme.typography.bodySmall, color = color, fontWeight = FontWeight.Medium)
        }
    }
    val learning = review.cards.count { it.state == "learning" || it.state == "relearning" }
    val reviewing = review.cards.count { it.state == "review" }
    QCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp) {
        Column {
            Text("统计", style = MaterialTheme.typography.labelLarge, color = colors.secondaryText)
            Spacer(Modifier.height(6.dp))
            row("待复习", review.cards.count { ReviewRules.isDue(it, now) }.toString(), colors.primary)
            row("新卡片", review.cards.count { it.state == "new" }.toString(), Color(0xFF6940A5))
            row("学习中", learning.toString(), Color(0xFFD9730D))
            row("复习中", reviewing.toString(), Color(0xFF0F7B6C))
            row("今日已复习", ReviewRules.reviewedToday(review.log, now).toString())
            row("今日记忆率", ReviewRules.retentionToday(review.log, now)?.let { "$it%" } ?: "—")
            Spacer(Modifier.height(8.dp))
            Text(
                "每日新卡片 ${settings.reviewNewPerDay} 张 · 目标记忆率 ${settings.reviewRetention}%",
                style = MaterialTheme.typography.bodySmall,
                color = colors.tertiaryText,
            )
            if (review.log.isNotEmpty()) {
                Text(
                    "累计复习 ${review.log.size} 次",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.tertiaryText,
                )
            }
        }
    }
}

@Composable
private fun ReviewSessionContent(
    store: WinReviewStore,
    session: SessionState,
    retention: Int,
    onUpdate: (SessionState) -> Unit,
    onRate: (WinReviewCard, Int) -> Unit,
    onFinish: () -> Unit,
    colors: com.quietnext.android.core.QuietColors,
) {
    val total = session.queue.size
    val card = session.queue.getOrNull(session.at)?.let { id -> store.cards.firstOrNull { it.id == id } }
    if (session.at >= total || card == null) {
        Box(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                QIcon(R.drawable.ic_qn_todo_check, contentDescription = null, tint = Color(0xFF0F7B6C), modifier = Modifier.size(56.dp))
                Text("今天的复习完成了", style = MaterialTheme.typography.titleLarge, color = colors.text, fontWeight = FontWeight.Bold)
                Text("复习了 ${session.completed} 张卡片", style = MaterialTheme.typography.bodyMedium, color = colors.secondaryText)
                QTextButton(text = "完成", onClick = onFinish, primary = true)
            }
        }
        return
    }
    val right = session.scored && ReviewRules.isRight(card, session.picks.toList())
    val choice = card.kind in setOf("single", "multi", "judge") && card.options.isNotEmpty()
    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "第 ${session.at + 1} / $total 张",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.secondaryText,
                )
                Box(modifier = Modifier.weight(1f).height(5.dp).clip(RoundedCornerShape(3.dp)).background(colors.divider)) {
                    val fraction = if (total == 0) 0f else session.at.toFloat() / total.toFloat()
                    Box(modifier = Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(5.dp).background(colors.primary))
                }
            }
            QCard(modifier = Modifier.fillMaxWidth(), padding = 20.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            ReviewRules.kindLabel(card.kind),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.primary,
                            modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(colors.primarySoft).padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            ReviewRules.statusLabel(card.state),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.tertiaryText,
                        )
                    }
                    Text(card.front, style = MaterialTheme.typography.headlineSmall, color = colors.text, fontWeight = FontWeight.Medium)
                    if (card.source.isNotBlank()) {
                        Text("出自《${card.source}》", style = MaterialTheme.typography.bodySmall, color = colors.secondaryText)
                    }
                    if (choice) {
                        card.options.forEachIndexed { idx, option ->
                            val chosen = idx in session.picks
                            val correct = idx in card.correct
                            val borderColor = when {
                                !session.revealed && chosen -> colors.primary
                                session.revealed && correct -> colors.primary
                                session.revealed && chosen -> colors.danger
                                else -> colors.divider
                            }
                            val ink = when {
                                !session.revealed -> colors.text
                                correct -> colors.primary
                                chosen -> colors.danger
                                else -> colors.secondaryText
                            }
                            val marked = chosen || (session.revealed && correct)
                            Row(
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (chosen || (session.revealed && correct)) colors.primarySoft else colors.card)
                                    .border(1.dp, borderColor, RoundedCornerShape(10.dp))
                                    .then(if (!session.revealed) Modifier.clickable {
                                        if (card.kind == "multi") {
                                            onUpdate(session.copy(picks = if (idx in session.picks) session.picks - idx else session.picks + idx))
                                        } else {
                                            onUpdate(session.copy(picks = setOf(idx), revealed = true, scored = true))
                                        }
                                    } else Modifier)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier.size(18.dp).clip(CircleShape).border(1.dp, if (marked) ink else colors.divider, CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (marked) Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(ink))
                                }
                                Text(option, style = MaterialTheme.typography.bodyLarge, color = ink, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                    if (session.revealed && (!choice)) {
                        Column(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(colors.primarySoft).padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text("答案", style = MaterialTheme.typography.labelSmall, color = colors.tertiaryText)
                            Text(ReviewRules.answerText(card), style = MaterialTheme.typography.titleMedium, color = colors.text)
                        }
                    }
                    if (session.revealed && card.explain.isNotBlank()) {
                        Column(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).border(1.dp, colors.divider, RoundedCornerShape(12.dp)).padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                if (choice && !right) "解析 · 答错了" else "解析",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (choice && !right) colors.danger else colors.tertiaryText,
                            )
                            Text(card.explain, style = MaterialTheme.typography.bodyMedium, color = colors.text)
                        }
                    }
                }
            }
            if (session.revealed) {
                if (choice) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        QIcon(if (right) R.drawable.ic_qne_todo_check else R.drawable.ic_qne_x, contentDescription = null, tint = if (right) colors.primary else colors.danger, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (right) "回答正确" else "回答错误", style = MaterialTheme.typography.bodySmall, color = if (right) colors.primary else colors.danger)
                    }
                }
                val now = System.currentTimeMillis() / 1000
                val labels = listOf("重来", "困难", "良好", "简单")
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    labels.forEachIndexed { rating, label ->
                        val preview = ReviewRules.human(ReviewRules.previewInterval(card, rating, now, retention))
                        Column(
                            modifier = Modifier.weight(1f).heightIn(min = 58.dp).clip(RoundedCornerShape(10.dp)).background(colors.card)
                                .border(1.dp, colors.divider, RoundedCornerShape(10.dp))
                                .clickable { onRate(card, rating) }.padding(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(label, style = MaterialTheme.typography.bodyMedium, color = colors.text, fontWeight = FontWeight.Medium)
                            Text(preview, style = MaterialTheme.typography.labelSmall, color = colors.tertiaryText)
                        }
                    }
                }
            } else if (card.kind == "multi" && choice) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    QTextButton(
                        text = "提交答案",
                        onClick = { onUpdate(session.copy(revealed = true, scored = true)) },
                        enabled = session.picks.isNotEmpty(),
                        primary = true,
                    )
                }
            } else if (!choice) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    QTextButton(text = "显示答案", onClick = { onUpdate(session.copy(revealed = true)) }, primary = true)
                }
            }
        }
    }
}

@Composable
private fun ReviewExamContent(
    state: ExamState,
    onUpdate: (ExamState) -> Unit,
    onStartAnother: () -> Unit,
    onFinish: () -> Unit,
    onScore: (Int, Int) -> Unit,
    colors: com.quietnext.android.core.QuietColors,
) {
    val score = state.score
    if (score != null) {
        val right = score.first
        val total = score.second
        val percent = if (total > 0) right * 100 / total else 0
        val accent = if (percent >= 80) Color(0xFF0F7B6C) else if (percent >= 60) Color(0xFFD9730D) else colors.danger
        Box(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("$percent%", style = MaterialTheme.typography.headlineMedium, color = accent, fontWeight = FontWeight.Bold)
                Text("试卷已交", style = MaterialTheme.typography.titleLarge, color = colors.text, fontWeight = FontWeight.Bold)
                Text("答对 $right / $total 题", style = MaterialTheme.typography.bodyMedium, color = colors.secondaryText)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QTextButton(text = "再做一套", onClick = onStartAnother)
                    QTextButton(text = "完成", onClick = onFinish, primary = true)
                }
            }
        }
        return
    }
    val item = state.cards.getOrNull(state.at) ?: return
    val picks = state.picks.getOrElse(state.at) { emptySet() }
    val choice = item.kind in setOf("single", "multi", "judge") && item.options.isNotEmpty()
    val last = state.at + 1 >= state.cards.size
    Box(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("第 ${state.at + 1} / ${state.cards.size} 题", style = MaterialTheme.typography.labelMedium, color = colors.secondaryText)
                Box(modifier = Modifier.weight(1f).height(5.dp).clip(RoundedCornerShape(3.dp)).background(colors.divider)) {
                    Box(modifier = Modifier.fillMaxWidth(if (state.cards.isEmpty()) 0f else state.at.toFloat() / state.cards.size).height(5.dp).background(colors.primary))
                }
            }
            QCard(modifier = Modifier.fillMaxWidth(), padding = 20.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(ReviewRules.kindLabel(item.kind), style = MaterialTheme.typography.labelMedium, color = colors.primary)
                        Spacer(Modifier.weight(1f))
                        Text("试题", style = MaterialTheme.typography.labelSmall, color = colors.tertiaryText)
                    }
                    Text(item.front, style = MaterialTheme.typography.headlineSmall, color = colors.text, fontWeight = FontWeight.Medium)
                    if (choice) {
                        item.options.forEachIndexed { idx, option ->
                            val chosen = idx in picks
                            Row(
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (chosen) colors.primarySoft else colors.card)
                                    .border(1.dp, if (chosen) colors.primary else colors.divider, RoundedCornerShape(10.dp))
                                    .clickable {
                                        val currentPicks = state.picks.toMutableList()
                                        val next = if (item.kind == "multi") {
                                            if (idx in picks) picks - idx else picks + idx
                                        } else {
                                            setOf(idx)
                                        }
                                        while (currentPicks.size <= state.at) currentPicks.add(emptySet())
                                        currentPicks[state.at] = next
                                        onUpdate(state.copy(picks = currentPicks))
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(modifier = Modifier.size(18.dp).clip(CircleShape).border(1.dp, if (chosen) colors.primary else colors.divider, CircleShape), contentAlignment = Alignment.Center) {
                                    if (chosen) Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(colors.primary))
                                }
                                Text(option, style = MaterialTheme.typography.bodyLarge, color = colors.text)
                            }
                        }
                    } else {
                        Text("这道题需要自己作答，交卷后计为未答对。", style = MaterialTheme.typography.bodySmall, color = colors.secondaryText)
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                QTextButton(
                    text = if (last) "交卷" else "下一题",
                    onClick = {
                        if (!last) {
                            onUpdate(state.copy(at = state.at + 1))
                        } else {
                            var right = 0
                            state.cards.forEachIndexed { i, card ->
                                val p = state.picks.getOrNull(i).orEmpty()
                                val ok = card.kind in setOf("single", "multi", "judge") &&
                                    card.options.isNotEmpty() && ReviewRules.isRight(card, p.toList())
                                if (ok) right++
                            }
                            onScore(right, state.cards.size)
                            onUpdate(state.copy(score = right to state.cards.size))
                        }
                    },
                    enabled = !choice || picks.isNotEmpty(),
                    primary = true,
                )
            }
        }
    }
}

@Composable
private fun ReviewCardEditor(
    initial: WinReviewCard?,
    colors: com.quietnext.android.core.QuietColors,
    onCancel: () -> Unit,
    onSave: (WinReviewCard) -> Unit,
    onDelete: (WinReviewCard) -> Unit,
) {
    var kind by remember(initial?.id) { mutableStateOf(initial?.kind ?: "front") }
    var front by remember(initial?.id) { mutableStateOf(initial?.front.orEmpty()) }
    var back by remember(initial?.id) { mutableStateOf(initial?.back.orEmpty()) }
    var explain by remember(initial?.id) { mutableStateOf(initial?.explain.orEmpty()) }
    var options by remember(initial?.id) {
        mutableStateOf(
            initial?.options?.takeIf { it.isNotEmpty() }
                ?: if (initial?.kind == "judge") listOf("正确", "错误") else listOf("", ""),
        )
    }
    var correct by remember(initial?.id) { mutableStateOf(initial?.correct?.toSet() ?: emptySet()) }
    var error by remember(initial?.id) { mutableStateOf<String?>(null) }

    fun isChoice(k: String) = k in setOf("single", "multi", "judge")

    Box(modifier = Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(16.dp)) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (initial == null) "新建卡片" else "编辑卡片", style = MaterialTheme.typography.titleLarge, color = colors.text, fontWeight = FontWeight.Bold)
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("题型", style = MaterialTheme.typography.labelMedium, color = colors.secondaryText)
                listOf("front", "cloze", "single", "multi", "judge").forEach { k ->
                    ChoiceChip(ReviewRules.kindLabel(k), kind == k) {
                        if (kind == k) return@ChoiceChip
                        kind = k
                        error = null
                        if (isChoice(k)) {
                            if (k == "judge") options = listOf("正确", "错误") else if (options.size < 2) {
                                val filled = options.filter { it.isNotBlank() }
                                options = (filled + List(2 - filled.size) { "" }).take(8)
                            }
                            if (k == "judge" || correct.isEmpty()) correct = setOf(0)
                        } else {
                            correct = emptySet()
                        }
                    }
                }
            }
            Text(
                when (kind) {
                    "cloze" -> "题干用 ___ 标出要填的空。"
                    "front" -> "正面"
                    else -> "题干"
                },
                style = MaterialTheme.typography.labelSmall,
                color = colors.secondaryText,
            )
            OutlinedTextField(
                value = front,
                onValueChange = { front = it; error = null },
                modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp),
                label = { Text(if (kind == "front") "问题" else "题干") },
                shape = RoundedCornerShape(12.dp),
            )
            if (isChoice(kind)) {
                Text(
                    if (kind == "multi") "选项（勾选所有正确项）" else "选项（勾选正确项）",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.secondaryText,
                )
                options.forEachIndexed { i, option ->
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Checkbox(
                            checked = i in correct,
                            onCheckedChange = { checked ->
                                correct = if (kind == "multi") {
                                    if (checked) correct + i else correct - i
                                } else {
                                    if (checked) setOf(i) else emptySet()
                                }
                            },
                            modifier = Modifier.size(40.dp),
                        )
                        OutlinedTextField(
                            value = option,
                            onValueChange = { value ->
                                options = options.toMutableList().also { it[i] = value }
                            },
                            modifier = Modifier.weight(1f),
                            placeholder = { Text("选项") },
                            shape = RoundedCornerShape(10.dp),
                        )
                        if (options.size > 2) {
                            QIconButton(
                                icon = R.drawable.ic_qne_x,
                                contentDescription = "删除选项",
                                onClick = {
                                    options = options.toMutableList().also { it.removeAt(i) }
                                    correct = correct.mapNotNull { c ->
                                        when {
                                            c == i -> null
                                            c > i -> c - 1
                                            else -> c
                                        }
                                    }.toSet()
                                },
                            )
                        }
                    }
                }
                QTextButton(
                    text = "添加选项",
                    onClick = { if (options.size < 8) options = options + "" },
                    enabled = options.size < 8,
                    icon = R.drawable.ic_qn_plus,
                )
            }
            if (!isChoice(kind)) {
                OutlinedTextField(
                    value = back,
                    onValueChange = { back = it; error = null },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp),
                    label = { Text("答案") },
                    shape = RoundedCornerShape(12.dp),
                )
            }
            OutlinedTextField(
                value = explain,
                onValueChange = { explain = it },
                modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
                label = { Text("解析（可选）") },
                shape = RoundedCornerShape(12.dp),
            )
            error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.danger) }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (initial != null) {
                    QTextButton(text = "删除", onClick = { onDelete(initial) }, danger = true)
                }
                Spacer(Modifier.weight(1f))
                QTextButton(text = "取消", onClick = onCancel)
                QTextButton(
                    text = "保存",
                    onClick = {
                        val f = front.trim()
                        val e = explain.trim()
                        val opts = options.map { it.trim() }
                        val corr = correct.toList()
                        val err = when {
                            f.isEmpty() -> "题干不能为空"
                            kind == "cloze" && !f.contains("___") -> "填空题的题干需要用 ___ 标出空格"
                            isChoice(kind) -> {
                                if (opts.count { it.isNotEmpty() } < 2) "至少要有两个选项"
                                else if (corr.isEmpty()) "请勾选正确项"
                                else if (kind != "multi" && corr.size > 1) "单选题只能有一个正确项"
                                else null
                            }
                            back.trim().isEmpty() -> "答案不能为空"
                            else -> null
                        }
                        if (err != null) {
                            error = err
                            return@QTextButton
                        }
                        val finalOptions: List<String>
                        val finalCorrect: List<Int>
                        val finalBack: String
                        if (isChoice(kind)) {
                            val remap = mutableListOf<Pair<Int, Int>>()
                            val kept = mutableListOf<String>()
                            opts.forEachIndexed { index, value ->
                                if (value.isNotEmpty()) {
                                    remap.add(index to kept.size)
                                    kept.add(value)
                                }
                            }
                            finalOptions = kept
                            finalCorrect = corr.sorted().distinct().mapNotNull { c -> remap.firstOrNull { it.first == c }?.second }
                            finalBack = finalCorrect.joinToString("、") { kept[it] }
                        } else {
                            finalOptions = emptyList()
                            finalCorrect = emptyList()
                            finalBack = back.trim()
                        }
                        onSave(
                            (initial ?: WinReviewCard(id = "", front = f, back = finalBack)).copy(
                                front = f,
                                back = finalBack,
                                kind = kind,
                                options = finalOptions,
                                correct = finalCorrect,
                                explain = e,
                            ),
                        )
                    },
                    primary = true,
                )
            }
        }
    }
}

@Composable
private fun ReviewAiDialog(
    container: AppContainer,
    onAdd: (List<ReviewAiDraft>, List<DocumentEntity>) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = useQuietColors()
    val scope = rememberCoroutineScope()
    val settings by container.settingsStore.settings.collectAsStateWithLifecycle()
    val documents by container.repository.activeDocuments.collectAsStateWithLifecycle(initialValue = emptyList())
    var selectedDocs by remember { mutableStateOf(setOf<String>()) }
    var search by remember { mutableStateOf("") }
    var count by remember { mutableStateOf(5) }
    var kinds by remember { mutableStateOf(setOf("front", "cloze", "single", "multi", "judge")) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<ReviewAiDraft>>(emptyList()) }
    var resultSelection by remember { mutableStateOf(setOf<Int>()) }
    val visibleDocs = remember(documents, search) {
        val query = search.trim().lowercase()
        documents.filter { query.isEmpty() || it.title.lowercase().contains(query) }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(modifier = Modifier.fillMaxSize().imePadding().padding(16.dp), contentAlignment = Alignment.Center) {
            Surface(modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth().heightIn(max = 760.dp), shape = RoundedCornerShape(20.dp), color = colors.card) {
                Column(modifier = Modifier.padding(18.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("AI 生成卡片", style = MaterialTheme.typography.titleLarge, color = colors.text, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        QTextButton(text = "关闭", onClick = onDismiss)
                    }
                    Text(
                        "学习材料来自所选文档，可多选；生成后可先预览再加入。接口、模型与密钥在设置中配置。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.secondaryText,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("选择文档", style = MaterialTheme.typography.labelMedium, color = colors.secondaryText, modifier = Modifier.weight(1f))
                        QTextButton(text = if (visibleDocs.isNotEmpty() && visibleDocs.all { it.id in selectedDocs }) "全不选" else "全选", onClick = {
                            selectedDocs = if (visibleDocs.isNotEmpty() && visibleDocs.all { it.id in selectedDocs }) {
                                selectedDocs - visibleDocs.map { it.id }.toSet()
                            } else {
                                selectedDocs + visibleDocs.map { it.id }
                            }
                        })
                    }
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        placeholder = { Text("搜索文档") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                    )
                    Column(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 180.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        if (documents.isEmpty()) {
                            Text("文档库里还没有文档，先新建一篇笔记。", style = MaterialTheme.typography.bodySmall, color = colors.tertiaryText, modifier = Modifier.padding(8.dp))
                        }
                        visibleDocs.forEach { doc ->
                            Row(
                                modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp).clickable {
                                    selectedDocs = if (doc.id in selectedDocs) selectedDocs - doc.id else selectedDocs + doc.id
                                },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(checked = doc.id in selectedDocs, onCheckedChange = { checked ->
                                    selectedDocs = if (checked) selectedDocs + doc.id else selectedDocs - doc.id
                                })
                                Text(doc.title, style = MaterialTheme.typography.bodyMedium, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    Text("题型", style = MaterialTheme.typography.labelMedium, color = colors.secondaryText)
                    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("front", "cloze", "single", "multi", "judge").forEach { kind ->
                            ChoiceChip(ReviewRules.kindLabel(kind), kind in kinds) {
                                kinds = if (kind in kinds) kinds - kind else kinds + kind
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("卡片数量", style = MaterialTheme.typography.labelMedium, color = colors.secondaryText, modifier = Modifier.weight(1f))
                        QTextButton(text = "−", onClick = { count = (count - 1).coerceAtLeast(1) })
                        Text("$count", style = MaterialTheme.typography.bodyMedium, color = colors.text, modifier = Modifier.padding(horizontal = 8.dp))
                        QTextButton(text = "+", onClick = { count = (count + 1).coerceAtMost(20) })
                    }
                    error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.danger) }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        QTextButton(
                            text = if (busy) "正在生成…" else "生成卡片",
                            onClick = {
                                if (busy) return@QTextButton
                                val docs = documents.filter { it.id in selectedDocs }
                                if (docs.isEmpty()) {
                                    error = "请至少选择一篇文档"
                                    return@QTextButton
                                }
                                val reviewAiKey = AiProviders.keyFor(settings, settings.aiEndpoint)
                                if (reviewAiKey.isBlank()) {
                                    error = "请先在设置中配置 AI 接口与密钥"
                                    return@QTextButton
                                }
                                busy = true
                                error = null
                                scope.launch {
                                    runCatching {
                                        val config = AiConfig(settings.aiEndpoint, settings.aiModel, reviewAiKey)
                                        val content = container.aiClient.chat(
                                            config,
                                            listOf(
                                                AiMessage("system", ReviewAi.systemPrompt(kinds.toList(), count)),
                                                AiMessage("user", "学习材料：\n\n" + ReviewAi.sourceMaterial(docs)),
                                            ),
                                        )
                                        val parsed = ReviewAi.parse(content, count, kinds.toList())
                                        if (parsed.isEmpty()) throw IllegalStateException("AI 没有返回可用的问答卡片")
                                        parsed
                                    }.onSuccess {
                                        results = it
                                        resultSelection = it.indices.toSet()
                                    }.onFailure {
                                        error = it.message ?: "生成失败"
                                    }
                                    busy = false
                                }
                            },
                            enabled = !busy,
                            primary = true,
                        )
                    }
                    if (results.isNotEmpty()) {
                        val selectedDrafts = results.filterIndexed { index, _ -> index in resultSelection }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("生成结果（已选 ${selectedDrafts.size}）", style = MaterialTheme.typography.titleMedium, color = colors.text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            QTextButton(text = "添加选中", onClick = {
                                if (selectedDrafts.isNotEmpty()) onAdd(selectedDrafts, documents.filter { it.id in selectedDocs })
                            }, enabled = selectedDrafts.isNotEmpty(), primary = true)
                        }
                        results.forEachIndexed { index, draft ->
                            Row(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                    .background(colors.page).clickable {
                                        resultSelection = if (index in resultSelection) resultSelection - index else resultSelection + index
                                    }.padding(10.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Checkbox(checked = index in resultSelection, onCheckedChange = { checked ->
                                    resultSelection = if (checked) resultSelection + index else resultSelection - index
                                })
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            ReviewRules.kindLabel(draft.kind),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.primary,
                                            modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(colors.primarySoft).padding(horizontal = 5.dp, vertical = 2.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(draft.front, style = MaterialTheme.typography.bodyMedium, color = colors.text, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                    if (draft.options.isNotEmpty()) {
                                        Text(
                                            draft.options.mapIndexed { i, option -> if (i in draft.correct) "✓$option" else option }.joinToString("  "),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.tertiaryText,
                                        )
                                    }
                                    Text(draft.back, style = MaterialTheme.typography.bodySmall, color = colors.secondaryText, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    if (draft.explain.isNotBlank()) {
                                        Text(draft.explain, style = MaterialTheme.typography.labelSmall, color = colors.tertiaryText, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReviewSettingsDialog(container: AppContainer, onDismiss: () -> Unit) {
    val colors = useQuietColors()
    val settings by container.settingsStore.settings.collectAsStateWithLifecycle()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("复习设置", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("每日新卡片", modifier = Modifier.weight(1f), color = colors.text)
                    QTextButton(text = "−", onClick = {
                        container.settingsStore.update { it.copy(reviewNewPerDay = (it.reviewNewPerDay - 5).coerceIn(0, 200)) }
                    })
                    Text("${settings.reviewNewPerDay}", modifier = Modifier.padding(horizontal = 8.dp), color = colors.text)
                    QTextButton(text = "+", onClick = {
                        container.settingsStore.update { it.copy(reviewNewPerDay = (it.reviewNewPerDay + 5).coerceIn(0, 200)) }
                    })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("每日上限", modifier = Modifier.weight(1f), color = colors.text)
                    QTextButton(text = "−", onClick = {
                        container.settingsStore.update { it.copy(reviewMaxPerDay = (it.reviewMaxPerDay - 25).coerceIn(25, 2000)) }
                    })
                    Text("${settings.reviewMaxPerDay}", modifier = Modifier.padding(horizontal = 8.dp), color = colors.text)
                    QTextButton(text = "+", onClick = {
                        container.settingsStore.update { it.copy(reviewMaxPerDay = (it.reviewMaxPerDay + 25).coerceIn(25, 2000)) }
                    })
                }
                Text("目标记忆率", style = MaterialTheme.typography.labelMedium, color = colors.secondaryText)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(85, 90, 95).forEach { value ->
                        ChoiceChip("$value%", settings.reviewRetention == value) {
                            container.settingsStore.update { it.copy(reviewRetention = value) }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("试卷题量", modifier = Modifier.weight(1f), color = colors.text)
                    QTextButton(text = "−", onClick = {
                        container.settingsStore.update { it.copy(reviewExamSize = (it.reviewExamSize - 5).coerceIn(3, 50)) }
                    })
                    Text("${settings.reviewExamSize}", modifier = Modifier.padding(horizontal = 8.dp), color = colors.text)
                    QTextButton(text = "+", onClick = {
                        container.settingsStore.update { it.copy(reviewExamSize = (it.reviewExamSize + 5).coerceIn(3, 50)) }
                    })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceChip("顺序", !settings.reviewRandom) {
                        container.settingsStore.update { it.copy(reviewRandom = false) }
                    }
                    ChoiceChip("随机", settings.reviewRandom) {
                        container.settingsStore.update { it.copy(reviewRandom = true) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("完成", color = colors.primary) } },
    )
}
