package com.quietnext.android.ui

import com.quietnext.android.R

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.quietnext.android.core.QIconButton
import com.quietnext.android.core.useQuietColors
import com.quietnext.android.data.AppPaths
import com.quietnext.android.data.InlineToken
import com.quietnext.android.data.MarkdownParser
import com.quietnext.android.data.MdBlock
import java.io.File

@Composable
fun MarkdownPreview(
    markdown: String,
    modifier: Modifier = Modifier,
    onToggleTodo: ((line: Int, checked: Boolean) -> Unit)? = null,
    onWikiLink: ((String) -> Unit)? = null,
    onOpenUrl: ((String) -> Unit)? = null,
    onAssetClick: ((String) -> Unit)? = null,
) {
    val blocks = remember(markdown) { MarkdownParser.parseBlocks(markdown) }
    val context = LocalContext.current
    val paths = rememberContainer().paths
    val colors = useQuietColors()
    val handleAnnotation: (String) -> Unit = { target ->
        when {
            target.startsWith("wiki:") -> onWikiLink?.invoke(target.removePrefix("wiki:"))
            target.startsWith("asset://") -> onAssetClick?.invoke(target)
            target.startsWith("http://") || target.startsWith("https://") || target.startsWith("mailto:") -> {
                if (onOpenUrl != null) onOpenUrl(target) else openUrl(context, target)
            }
        }
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (blocks.isEmpty()) {
            Text(
                text = "这里还没有内容。切换到编辑模式开始写吧。",
                style = MaterialTheme.typography.bodyLarge,
                color = colors.tertiaryText,
            )
        }
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Heading -> {
                    val style = when (block.level) {
                        1 -> MaterialTheme.typography.displaySmall
                        2 -> MaterialTheme.typography.headlineMedium
                        3 -> MaterialTheme.typography.headlineSmall
                        else -> MaterialTheme.typography.titleLarge
                    }
                    Spacer(Modifier.height(if (block.level <= 2) 8.dp else 2.dp))
                    InlineMarkdownText(
                        text = block.text,
                        baseStyle = style.copy(color = colors.text),
                        onAnnotation = handleAnnotation,
                    )
                }
                is MdBlock.Paragraph -> {
                    InlineMarkdownText(
                        text = block.text,
                        baseStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.text),
                        onAnnotation = handleAnnotation,
                    )
                }
                is MdBlock.ListItem -> {
                    val indent = 16.dp * block.indent
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = indent),
                        verticalAlignment = Alignment.Top,
                    ) {
                        if (block.checked != null) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(enabled = onToggleTodo != null) {
                                        onToggleTodo?.invoke(block.line, block.checked)
                                    },
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .border(
                                            1.5.dp,
                                            if (block.checked) colors.primary else colors.tertiaryText,
                                            RoundedCornerShape(6.dp),
                                        )
                                        .background(if (block.checked) colors.primary else Color.Transparent),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (block.checked) {
                                        Text("✓", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        } else {
                            Box(
                                modifier = Modifier.size(28.dp).padding(start = 4.dp, top = 2.dp),
                                contentAlignment = Alignment.TopStart,
                            ) {
                                Text(
                                    text = if (block.ordered) "${block.marker}." else "•",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = colors.secondaryText,
                                )
                            }
                        }
                        InlineMarkdownText(
                            text = block.text,
                            baseStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = if (block.checked == true) colors.secondaryText else colors.text,
                                textDecoration = if (block.checked == true) TextDecoration.LineThrough else null,
                            ),
                            onAnnotation = handleAnnotation,
                            modifier = Modifier.weight(1f).padding(top = 6.dp),
                        )
                    }
                }
                is MdBlock.Quote -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(
                            Modifier
                                .padding(top = 4.dp)
                                .width(3.dp)
                                .heightIn(min = 28.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(colors.quoteBar),
                        )
                        Spacer(Modifier.width(12.dp))
                        InlineMarkdownText(
                            text = block.lines.joinToString("\n"),
                            baseStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.secondaryText),
                            onAnnotation = handleAnnotation,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                is MdBlock.Callout -> CalloutView(block, onAnnotation = handleAnnotation)
                is MdBlock.Code -> CodeBlockView(block)
                MdBlock.Divider -> HorizontalDivider(color = colors.divider, modifier = Modifier.padding(vertical = 6.dp))
                is MdBlock.Image -> ImageBlockView(
                    alt = block.alt,
                    source = block.source,
                    paths = paths,
                    onClick = { onAssetClick?.invoke(block.source) },
                )
                is MdBlock.Table -> TableBlockView(block, onAnnotation = handleAnnotation)
                is MdBlock.Math -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.codeBg)
                            .border(1.dp, colors.codeBorder, RoundedCornerShape(10.dp))
                            .padding(14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        SelectionContainer {
                            Text(
                                text = block.formula,
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontFamily = FontFamily.Serif,
                                    fontStyle = FontStyle.Italic,
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = colors.text,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalloutView(block: MdBlock.Callout, onAnnotation: (String) -> Unit) {
    val colors = useQuietColors()
    val (bg, border, emoji) = when (block.kind.uppercase()) {
        "TIP" -> Triple(Color(0xFFEAF7E7), Color(0xFF8FD18C), "💡")
        "WARNING" -> Triple(Color(0xFFFFF3E5), Color(0xFFF3B37A), "⚠️")
        "CAUTION", "DANGER" -> Triple(Color(0xFFFEE3E2), Color(0xFFE99B98), "❗")
        "IMPORTANT" -> Triple(Color(0xFFF1E7FF), Color(0xFFC6A6F5), "📌")
        else -> Triple(Color(0xFFF0F5FE), Color(0xFFB3CCF8), "ℹ️")
    }
    val dark = colors.page != Color.White
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (dark) border.copy(alpha = 0.16f) else bg)
            .border(1.dp, border.copy(alpha = if (dark) 0.45f else 0.8f), RoundedCornerShape(10.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(emoji, fontSize = 16.sp)
            Spacer(Modifier.width(8.dp))
            Text(
                text = block.title.ifBlank {
                    when (block.kind.uppercase()) {
                        "TIP" -> "提示"
                        "WARNING" -> "注意"
                        "CAUTION", "DANGER" -> "警告"
                        "IMPORTANT" -> "重要"
                        else -> "说明"
                    }
                },
                style = MaterialTheme.typography.titleMedium,
                color = colors.text,
            )
        }
        if (block.lines.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            InlineMarkdownText(
                text = block.lines.joinToString("\n"),
                baseStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.text),
                onAnnotation = onAnnotation,
            )
        }
    }
}

@Composable
private fun CodeBlockView(block: MdBlock.Code) {
    val colors = useQuietColors()
    val clipboard = LocalClipboardManager.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(colors.codeBg)
            .border(1.dp, colors.codeBorder, RoundedCornerShape(10.dp)),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = block.language.ifBlank { "code" },
                style = MaterialTheme.typography.labelMedium,
                color = colors.secondaryText,
                modifier = Modifier.weight(1f),
            )
            QIconButton(
                icon = R.drawable.ic_qn_copy,
                contentDescription = "复制代码",
                onClick = { clipboard.setText(AnnotatedString(block.code)) },
                tint = colors.secondaryText,
            )
        }
        HorizontalDivider(color = colors.codeBorder)
        Box(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(12.dp)) {
            SelectionContainer {
                Text(
                    text = highlightedCode(block.code, block.language, colors),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                    ),
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun ImageBlockView(alt: String, source: String, paths: AppPaths, onClick: () -> Unit) {
    val colors = useQuietColors()
    val file = if (source.startsWith("asset://")) paths.fileForAsset(source.removePrefix("asset://")) else null
    val model: Any? = file ?: source.takeIf { it.startsWith("http") || it.startsWith("content://") || it.startsWith("file://") }
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .border(1.dp, colors.divider, RoundedCornerShape(12.dp))
                .clickable { onClick() },
            contentAlignment = Alignment.Center,
        ) {
            if (model == null) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    QIcon(R.drawable.ic_qn_image_broken, contentDescription = null, tint = colors.tertiaryText)
                    Spacer(Modifier.width(8.dp))
                    Text("图片不可用：${alt.ifBlank { source }}", color = colors.secondaryText, style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                AsyncImage(
                    model = model,
                    contentDescription = alt.ifBlank { "图片" },
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 80.dp, max = 460.dp),
                )
            }
        }
        if (alt.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(alt, style = MaterialTheme.typography.bodySmall, color = colors.secondaryText)
        }
    }
}

@Composable
private fun TableBlockView(block: MdBlock.Table, onAnnotation: (String) -> Unit) {
    val colors = useQuietColors()
    val columnCount = maxOf(block.headers.size, block.rows.maxOfOrNull { it.size } ?: 0, 1)
    val cellWidth = 156.dp
    val border = BorderStroke(0.5.dp, colors.divider)
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(1.dp, colors.divider, shape)
            .horizontalScroll(rememberScrollState()),
    ) {
        Column {
            Row(modifier = Modifier.background(colors.tableHeader)) {
                for (col in 0 until columnCount) {
                    Box(
                        modifier = Modifier
                            .width(cellWidth)
                            .border(border)
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                    ) {
                        InlineMarkdownText(
                            text = block.headers.getOrElse(col) { "" },
                            baseStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = colors.text,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            onAnnotation = onAnnotation,
                        )
                    }
                }
            }
            block.rows.forEach { row ->
                Row {
                    for (col in 0 until columnCount) {
                        Box(
                            modifier = Modifier
                                .width(cellWidth)
                                .border(border)
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                        ) {
                            InlineMarkdownText(
                                text = row.getOrElse(col) { "" },
                                baseStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.text),
                                onAnnotation = onAnnotation,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun InlineMarkdownText(
    text: String,
    baseStyle: TextStyle,
    onAnnotation: (String) -> Unit,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
) {
    val tokens = remember(text) { MarkdownParser.parseInline(text) }
    val colors = useQuietColors()
    val annotated = remember(tokens, colors) { buildInlineAnnotated(tokens, colors) }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    BasicText(
        text = annotated,
        style = baseStyle,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { layout = it },
        modifier = modifier.pointerInput(annotated) {
            detectTapGestures { position ->
                val offset = layout?.getOffsetForPosition(position) ?: return@detectTapGestures
                val annotation = annotated.getStringAnnotations(TAG, offset, offset).firstOrNull()
                if (annotation != null) onAnnotation(annotation.item)
            }
        },
    )
}

const val TAG = "qn-inline"

private fun buildInlineAnnotated(tokens: List<InlineToken>, colors: com.quietnext.android.core.QuietColors): AnnotatedString {
    return buildAnnotatedString {
        tokens.forEach { appendToken(it, colors) }
    }
}

private fun AnnotatedString.Builder.appendToken(token: InlineToken, colors: com.quietnext.android.core.QuietColors) {
    when (token) {
        is InlineToken.Text -> append(token.text)
        is InlineToken.Bold -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
            token.children.forEach { appendToken(it, colors) }
        }
        is InlineToken.Italic -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
            token.children.forEach { appendToken(it, colors) }
        }
        is InlineToken.Strike -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
            token.children.forEach { appendToken(it, colors) }
        }
        is InlineToken.Underline -> withStyle(SpanStyle(textDecoration = TextDecoration.Underline)) {
            token.children.forEach { appendToken(it, colors) }
        }
        is InlineToken.Highlight -> withStyle(SpanStyle(background = colors.mark, color = colors.onMark)) {
            token.children.forEach { appendToken(it, colors) }
        }
        is InlineToken.Colored -> {
            val parsed = runCatching { Color(AndroidColor.parseColor(token.color)) }.getOrNull()
            withStyle(SpanStyle(color = parsed ?: colors.text)) {
                token.children.forEach { appendToken(it, colors) }
            }
        }
        is InlineToken.CodeSpan -> withStyle(
            SpanStyle(
                fontFamily = FontFamily.Monospace,
                fontSize = 0.92.em,
                background = colors.codeBg,
                color = colors.text,
            ),
        ) { append(token.text) }
        is InlineToken.Link -> {
            withStyle(SpanStyle(color = colors.primary, textDecoration = TextDecoration.Underline)) {
                pushStringAnnotation(TAG, token.url)
                append(token.text.ifBlank { token.url })
                pop()
            }
        }
        is InlineToken.WikiLink -> {
            withStyle(SpanStyle(color = colors.primary, background = colors.primarySoft, fontWeight = FontWeight.Medium)) {
                pushStringAnnotation(TAG, "wiki:${token.title}")
                append("[[${token.title}]]")
                pop()
            }
        }
        is InlineToken.MathSpan -> withStyle(
            SpanStyle(fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, color = colors.secondaryText),
        ) { append(token.formula) }
        is InlineToken.Image -> {
            withStyle(SpanStyle(color = colors.primary, textDecoration = TextDecoration.Underline)) {
                pushStringAnnotation(TAG, token.source)
                append("🖼 ${token.alt.ifBlank { "图片" }}")
                pop()
            }
        }
    }
}

private val keywordPattern = Regex(
    "//[^\\n]*|#[^\\n]*|/\\*[\\s\\S]*?\\*/|\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'|\\b\\d+(?:\\.\\d+)?\\b|\\b(fun|val|var|if|else|when|for|while|return|class|object|interface|data|import|package|true|false|null|def|async|await|function|const|let|from|in|is|try|catch|throw|new|public|private|void|int|String|bool|struct|impl|match|select|where)\\b",
)

private fun highlightedCode(code: String, language: String, colors: com.quietnext.android.core.QuietColors): AnnotatedString {
    return buildAnnotatedString {
        var cursor = 0
        for (match in keywordPattern.findAll(code)) {
            if (match.range.first > cursor) append(code.substring(cursor, match.range.first))
            val value = match.value
            val color = when {
                value.startsWith("//") || value.startsWith("#") || value.startsWith("/*") -> colors.tertiaryText
                value.startsWith("\"") || value.startsWith("'") -> Color(0xFF2E9B47)
                value.firstOrNull()?.isDigit() == true -> Color(0xFFED6D0C)
                else -> colors.primary
            }
            withStyle(SpanStyle(color = color, fontWeight = if (value.firstOrNull()?.isLetter() == true) FontWeight.Medium else FontWeight.Normal)) {
                append(value)
            }
            cursor = match.range.last + 1
        }
        if (cursor < code.length) append(code.substring(cursor))
    }
}

@Composable
fun AssetImagePreviewDialog(
    path: File?,
    assetName: String,
    onDismiss: () -> Unit,
    onOpenExternal: (() -> Unit)? = null,
) {
    val colors = useQuietColors()
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(assetName, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (path != null && path.isFile) {
                    AsyncImage(
                        model = path,
                        contentDescription = assetName,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.widthIn(max = 560.dp).heightIn(min = 120.dp, max = 520.dp),
                    )
                } else {
                    Text("无法读取文件", color = colors.secondaryText)
                }
            }
        },
        confirmButton = {
            if (onOpenExternal != null) {
                androidx.compose.material3.TextButton(onClick = onOpenExternal) { Text("用其他应用打开") }
            }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) { Text("关闭") }
        },
    )
}
