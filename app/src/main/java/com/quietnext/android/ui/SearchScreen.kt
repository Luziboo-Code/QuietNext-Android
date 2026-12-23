package com.quietnext.android.ui

import com.quietnext.android.R

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quietnext.android.AppContainer
import com.quietnext.android.core.EmptyState
import com.quietnext.android.core.QCard
import com.quietnext.android.core.QIconButton
import com.quietnext.android.core.useQuietColors
import com.quietnext.android.data.DocKind
import com.quietnext.android.data.DocumentEntity
import com.quietnext.android.data.SearchHit
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SearchScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenDocument: (DocumentEntity) -> Unit,
) {
    val colors = useQuietColors()
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val folders by container.repository.folders.collectAsStateWithLifecycle(initialValue = emptyList())
    val allDocuments by container.repository.activeDocuments.collectAsStateWithLifecycle(initialValue = emptyList())
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<SearchHit>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var kindFilter by rememberSaveable { mutableStateOf("all") }
    var favoriteOnly by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(query) {
        val current = query.trim()
        if (current.isEmpty()) {
            results = emptyList()
            searching = false
            return@LaunchedEffect
        }
        searching = true
        delay(220)
        results = runCatching { container.repository.search(current) }.getOrDefault(emptyList())
        searching = false
    }

    val filtered = remember(results, kindFilter, favoriteOnly) {
        results.filter { hit ->
            val kindOk = when (kindFilter) {
                "doc" -> hit.document.kind == DocKind.DOC || hit.document.kind == DocKind.MARKDOWN
                "table" -> hit.document.kind == DocKind.TABLE
                "board" -> hit.document.kind == DocKind.BOARD
                else -> true
            }
            val favOk = !favoriteOnly || hit.document.favorite
            kindOk && favOk
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(colors.page)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .heightIn(min = 64.dp)
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            QIconButton(R.drawable.ic_qn_arrow_left, "返回", onBack)
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("搜索标题与正文…") },
                singleLine = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            QIcon(R.drawable.ic_qn_x, contentDescription = "清空搜索")
                        }
                    }
                },
            )
            Spacer(Modifier.width(4.dp))
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChoiceChip("全部", kindFilter == "all") { kindFilter = "all" }
            ChoiceChip("文档", kindFilter == "doc") { kindFilter = "doc" }
            ChoiceChip("多维表格", kindFilter == "table") { kindFilter = "table" }
            ChoiceChip("画板", kindFilter == "board") { kindFilter = "board" }
            ChoiceChip("仅收藏", favoriteOnly) { favoriteOnly = !favoriteOnly }
        }

        if (query.isBlank()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp),
            ) {
                Spacer(Modifier.height(16.dp))
                QCard(modifier = Modifier.fillMaxWidth(), padding = 16.dp) {
                    Column {
                        Text("全文搜索", style = MaterialTheme.typography.titleMedium, color = colors.text)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "输入关键词即可搜索标题与正文。支持按文档类型筛选，也可以只看收藏。已加密文档在解密前只搜索标题。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.secondaryText,
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text("最近更新", style = MaterialTheme.typography.titleMedium, color = colors.text, modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(allDocuments.sortedByDescending { it.updatedAt }.take(8), key = { "recent:${it.id}" }) { doc ->
                        SearchResultCard(
                            document = doc,
                            title = doc.title.ifBlank { "未命名文档" },
                            snippet = cardExcerpt(doc),
                            query = "",
                            folderLabel = folderPath(folders, doc.folderId).joinToString(" / ") { it.name },
                            onClick = {
                                keyboard?.hide()
                                scope.launch {
                                    runCatching { container.repository.markOpened(doc.id) }
                                    onOpenDocument(doc)
                                }
                            },
                        )
                    }
                }
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                Text(
                    text = when {
                        searching -> "正在搜索…"
                        filtered.isEmpty() -> "没有找到匹配的文档"
                        else -> "找到 ${filtered.size} 条结果"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.secondaryText,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
                if (!searching && filtered.isEmpty()) {
                    EmptyState(
                        icon = R.drawable.ic_qn_search,
                        title = "没有结果",
                        description = "试试更短的关键词，或切换筛选条件。",
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f).navigationBarsPadding(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(filtered, key = { it.document.id }) { hit ->
                            SearchResultCard(
                                document = hit.document,
                                title = hit.document.title.ifBlank { "未命名文档" },
                                snippet = hit.document.excerpt.ifBlank {
                                    if (hit.document.encrypted) "已加密文档，打开后输入密码查看内容。" else hit.snippet
                                },
                                query = query.trim(),
                                folderLabel = folderPath(folders, hit.document.folderId).joinToString(" / ") { it.name },
                                onClick = {
                                    keyboard?.hide()
                                    scope.launch {
                                        runCatching { container.repository.markOpened(hit.document.id) }
                                        onOpenDocument(hit.document)
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResultCard(
    document: DocumentEntity,
    title: String,
    snippet: String,
    query: String,
    folderLabel: String,
    onClick: () -> Unit,
) {
    val colors = useQuietColors()
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.card)
            .border(1.dp, colors.divider, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(colors.primarySoft),
            contentAlignment = Alignment.Center,
        ) {
            if (document.encrypted) {
                QIcon(R.drawable.ic_qn_ft_lock, contentDescription = "已加密", tint = colors.warning, modifier = Modifier.size(20.dp))
            } else {
                Text(docIcon(document).take(2), fontSize = 19.sp)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = highlightMatches(title, query, colors.mark, colors.onMark),
                style = MaterialTheme.typography.titleMedium,
                color = colors.text,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (snippet.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = highlightMatches(snippet, query, colors.mark, colors.onMark),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.secondaryText,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = listOfNotNull(
                    docKindLabel(document.kind),
                    folderLabel.takeIf { it.isNotBlank() } ?: "根目录",
                    relativeTime(document.updatedAt),
                    if (document.rating > 0) "★".repeat(document.rating) else null,
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelMedium,
                color = colors.tertiaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun highlightMatches(text: String, query: String, background: androidx.compose.ui.graphics.Color, foreground: androidx.compose.ui.graphics.Color): AnnotatedString {
    if (query.isBlank()) return AnnotatedString(text)
    return buildAnnotatedString {
        var index = 0
        val lowerText = text.lowercase()
        val lowerQuery = query.lowercase()
        while (index < text.length) {
            val found = lowerText.indexOf(lowerQuery, index)
            if (found < 0) {
                append(text.substring(index))
                break
            }
            if (found > index) append(text.substring(index, found))
            withStyle(SpanStyle(background = background, color = foreground, fontWeight = FontWeight.SemiBold)) {
                append(text.substring(found, found + query.length))
            }
            index = found + query.length
        }
    }
}
