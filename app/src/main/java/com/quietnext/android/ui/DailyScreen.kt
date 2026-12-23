package com.quietnext.android.ui

import com.quietnext.android.R

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quietnext.android.AppContainer
import com.quietnext.android.core.QIconButton
import com.quietnext.android.core.QTextButton
import com.quietnext.android.core.useQuietColors
import com.quietnext.android.data.DailyCard
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun DailyScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenDocument: (String) -> Unit,
) {
    val settings by container.settingsStore.settings.collectAsStateWithLifecycle()
    val colors = useQuietColors()
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf(0) }
    var card by remember { mutableStateOf<DailyCard?>(null) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(settings.dailyKind, settings.dailySentences, step) {
        loading = true
        card = runCatching { container.repository.dailyCard(step) }.getOrNull()
        loading = false
    }

    Box(
        modifier = Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(colors.sidebarTop, colors.page, colors.sidebarBottom)),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                QTextButton(text = "返回", onClick = onBack)
                Spacer(Modifier.weight(1f))
                Text(
                    text = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy年M月d日 EEEE", Locale.SIMPLIFIED_CHINESE)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.secondaryText,
                )
            }
            Spacer(Modifier.height(28.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChip("每日一句", settings.dailyKind == "sentence") {
                    container.settingsStore.update { it.copy(dailyKind = "sentence") }
                    step = 0
                }
                ChoiceChip("每日一篇", settings.dailyKind == "article") {
                    container.settingsStore.update { it.copy(dailyKind = "article") }
                    step = 0
                }
            }
            Spacer(Modifier.height(26.dp))
            val current = card
            Box(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(colors.card)
                    .border(1.dp, colors.divider, RoundedCornerShape(24.dp))
                    .padding(horizontal = 26.dp, vertical = 30.dp),
            ) {
                if (loading) {
                    Text("正在准备今天的内容…", color = colors.secondaryText, modifier = Modifier.align(Alignment.Center))
                } else if (current == null) {
                    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("今天的内容暂时不可用", style = MaterialTheme.typography.titleMedium, color = colors.text)
                        Spacer(Modifier.height(10.dp))
                        QTextButton("再试一次", onClick = { step++ }, icon = R.drawable.ic_qne_rotate_ccw_square)
                    }
                } else if (settings.dailyKind == "sentence") {
                    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            "每日一句",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(22.dp))
                        Text(
                            text = "“${current.sentence.orEmpty()}”",
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontFamily = FontFamily.Serif,
                                fontStyle = FontStyle.Italic,
                                fontWeight = FontWeight.Medium,
                            ),
                            color = colors.text,
                            textAlign = TextAlign.Center,
                            lineHeight = MaterialTheme.typography.headlineMedium.lineHeight,
                        )
                    }
                } else {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "每日一篇",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            current.articleTitle.orEmpty(),
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.text,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.height(18.dp))
                        Text(
                            current.paragraph.orEmpty(),
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontFamily = FontFamily.Serif,
                                lineHeight = MaterialTheme.typography.bodyLarge.lineHeight * 1.15f,
                            ),
                            color = colors.text,
                        )
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
            Row(
                modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                QTextButton(
                    text = "换一个",
                    onClick = { step++ },
                    icon = R.drawable.ic_qne_rotate_ccw_square,
                    modifier = Modifier.weight(1f),
                )
                val current = card
                if (settings.dailyKind == "article" && current?.documentId != null) {
                    QTextButton(
                        text = "打开原文",
                        onClick = { current.documentId?.let(onOpenDocument) },
                        icon = R.drawable.ic_qn_ai,
                        primary = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = if (settings.dailyKind == "sentence") {
                    "金句在 设置 › 每日 中管理；清空后会自动从勾选的随机文档中抽取句子。"
                } else {
                    "每日一篇会从 设置 › 每日 中勾选的文档或文件夹里随机挑选，并展示最长的一段。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = colors.tertiaryText,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 560.dp),
            )
            Spacer(Modifier.height(20.dp))
        }
    }
}
