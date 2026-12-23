package com.quietnext.android.data

import java.time.LocalDate
import kotlin.math.max

sealed interface MdBlock {
    data class Heading(val level: Int, val text: String, val line: Int) : MdBlock
    data class Paragraph(val text: String, val line: Int) : MdBlock
    data class ListItem(
        val ordered: Boolean,
        val marker: String,
        val checked: Boolean?,
        val indent: Int,
        val text: String,
        val line: Int,
    ) : MdBlock
    data class Quote(val lines: List<String>, val startLine: Int) : MdBlock
    data class Callout(val kind: String, val title: String, val lines: List<String>, val startLine: Int) : MdBlock
    data class Code(val language: String, val code: String, val startLine: Int, val endLine: Int) : MdBlock
    data object Divider : MdBlock
    data class Image(val alt: String, val source: String, val line: Int) : MdBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>, val startLine: Int) : MdBlock
    data class Math(val formula: String, val line: Int) : MdBlock
}

sealed interface InlineToken {
    data class Text(val text: String) : InlineToken
    data class Bold(val children: List<InlineToken>) : InlineToken
    data class Italic(val children: List<InlineToken>) : InlineToken
    data class Strike(val children: List<InlineToken>) : InlineToken
    data class Underline(val children: List<InlineToken>) : InlineToken
    data class Highlight(val children: List<InlineToken>) : InlineToken
    data class CodeSpan(val text: String) : InlineToken
    data class Link(val text: String, val url: String) : InlineToken
    data class Image(val alt: String, val source: String) : InlineToken
    data class WikiLink(val title: String) : InlineToken
    data class MathSpan(val formula: String) : InlineToken
    data class Colored(val children: List<InlineToken>, val color: String) : InlineToken
}

object MarkdownParser {
    private val headingRegex = Regex("^(#{1,6})\\s+(.*)$")
    private val todoRegex = Regex("^(\\s*)[-*+]\\s+\\[([ xX])]\\s+(.*)$")
    private val bulletRegex = Regex("^(\\s*)[-*+]\\s+(.*)$")
    private val orderedRegex = Regex("^(\\s*)(\\d+)[.)]\\s+(.*)$")
    private val imageRegex = Regex("^!\\[([^]]*)]\\(([^)]+)\\)$")
    private val tableDividerRegex = Regex("^\\s*\\|?\\s*:?-{3,}:?\\s*(\\|\\s*:?-{3,}:?\\s*)*\\|?\\s*$")
    private val calloutRegex = Regex("^>\\s*\\[!([A-Za-z]+)]\\s*(.*)$")
    private val dividerRegex = Regex("^\\s{0,3}([-*_])(\\s*\\1){2,}\\s*$")
    private val urlRegex = Regex("https?://[^\\s<>()]+")

    fun parseBlocks(markdown: String): List<MdBlock> {
        val lines = markdown.replace("\r\n", "\n").replace('\r', '\n').split("\n")
        val blocks = mutableListOf<MdBlock>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()
            if (trimmed.isEmpty()) {
                i++
                continue
            }
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                val fence = trimmed.take(3)
                val language = trimmed.removePrefix(fence).trim()
                val start = i
                i++
                val code = StringBuilder()
                while (i < lines.size && !lines[i].trim().startsWith(fence)) {
                    if (code.isNotEmpty()) code.append('\n')
                    code.append(lines[i])
                    i++
                }
                val end = if (i < lines.size) i else lines.size - 1
                if (i < lines.size) i++
                blocks.add(MdBlock.Code(language, code.toString(), start, end))
                continue
            }
            if (trimmed.startsWith("$$")) {
                val start = i
                val first = trimmed.removePrefix("$$")
                if (first.endsWith("$$") && first.length >= 2) {
                    blocks.add(MdBlock.Math(first.dropLast(2).trim(), start))
                    i++
                    continue
                }
                val formula = StringBuilder(first)
                i++
                while (i < lines.size && !lines[i].trim().endsWith("$$")) {
                    if (formula.isNotEmpty()) formula.append('\n')
                    formula.append(lines[i].trim())
                    i++
                }
                if (i < lines.size) {
                    formula.append('\n').append(lines[i].trim().dropLast(2))
                    i++
                }
                blocks.add(MdBlock.Math(formula.toString().trim(), start))
                continue
            }
            if (i + 1 < lines.size && line.contains('|') && tableDividerRegex.matches(lines[i + 1])) {
                val headers = parseTableRow(line)
                val rows = mutableListOf<List<String>>()
                val start = i
                i += 2
                while (i < lines.size && lines[i].isNotBlank() && lines[i].contains('|')) {
                    rows.add(parseTableRow(lines[i]))
                    i++
                }
                blocks.add(MdBlock.Table(headers, rows, start))
                continue
            }
            if (trimmed.startsWith(">")) {
                val callout = calloutRegex.matchEntire(line.trim())
                if (callout != null) {
                    val kind = callout.groupValues[1].uppercase()
                    val title = callout.groupValues[2]
                    val start = i
                    val content = mutableListOf<String>()
                    i++
                    while (i < lines.size && lines[i].trim().startsWith(">")) {
                        content.add(lines[i].trim().removePrefix(">").removePrefix(" ").let { rest -> rest.removePrefix(">").removePrefix(" ") })
                        i++
                    }
                    blocks.add(MdBlock.Callout(kind, title, content, start))
                } else {
                    val start = i
                    val content = mutableListOf<String>()
                    while (i < lines.size && lines[i].trim().startsWith(">")) {
                        content.add(lines[i].trim().removePrefix(">").removePrefix(" "))
                        i++
                    }
                    blocks.add(MdBlock.Quote(content, start))
                }
                continue
            }
            val heading = headingRegex.matchEntire(line)
            if (heading != null) {
                blocks.add(MdBlock.Heading(heading.groupValues[1].length, heading.groupValues[2].trim(), i))
                i++
                continue
            }
            val image = imageRegex.matchEntire(trimmed)
            if (image != null) {
                blocks.add(MdBlock.Image(image.groupValues[1], image.groupValues[2].trim(), i))
                i++
                continue
            }
            if (dividerRegex.matches(line)) {
                blocks.add(MdBlock.Divider)
                i++
                continue
            }
            val todo = todoRegex.matchEntire(line)
            if (todo != null) {
                blocks.add(
                    MdBlock.ListItem(
                        ordered = false,
                        marker = "-",
                        checked = todo.groupValues[2].equals("x", ignoreCase = true),
                        indent = todo.groupValues[1].length / 2,
                        text = todo.groupValues[3],
                        line = i,
                    ),
                )
                i++
                continue
            }
            val bullet = bulletRegex.matchEntire(line)
            if (bullet != null) {
                blocks.add(
                    MdBlock.ListItem(
                        ordered = false,
                        marker = "-",
                        checked = null,
                        indent = bullet.groupValues[1].length / 2,
                        text = bullet.groupValues[2],
                        line = i,
                    ),
                )
                i++
                continue
            }
            val ordered = orderedRegex.matchEntire(line)
            if (ordered != null) {
                blocks.add(
                    MdBlock.ListItem(
                        ordered = true,
                        marker = ordered.groupValues[2],
                        checked = null,
                        indent = ordered.groupValues[1].length / 2,
                        text = ordered.groupValues[3],
                        line = i,
                    ),
                )
                i++
                continue
            }
            val start = i
            val paragraphLines = mutableListOf(line)
            i++
            while (i < lines.size && isParagraphContinuation(lines[i])) {
                paragraphLines.add(lines[i])
                i++
            }
            blocks.add(MdBlock.Paragraph(paragraphLines.joinToString("\n"), start))
        }
        return blocks
    }

    private fun isParagraphContinuation(line: String): Boolean {
        val trimmed = line.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed.startsWith("```") || trimmed.startsWith("~~~") || trimmed.startsWith("$$")) return false
        if (trimmed.startsWith(">")) return false
        if (headingRegex.matches(line)) return false
        if (dividerRegex.matches(line)) return false
        if (todoRegex.matches(line) || bulletRegex.matches(line) || orderedRegex.matches(line)) return false
        if (imageRegex.matchEntire(trimmed) != null) return false
        return true
    }

    private fun parseTableRow(line: String): List<String> {
        val trimmed = line.trim().removePrefix("|").removeSuffix("|")
        return trimmed.split("|").map { it.trim().replace("\\|", "|") }
    }

    fun parseInline(text: String): List<InlineToken> {
        val result = mutableListOf<InlineToken>()
        val plain = StringBuilder()
        var i = 0
        fun flush() {
            if (plain.isNotEmpty()) {
                result.add(InlineToken.Text(plain.toString()))
                plain.clear()
            }
        }
        while (i < text.length) {
            val ch = text[i]
            when {
                ch == '\\' && i + 1 < text.length -> {
                    plain.append(text[i + 1])
                    i += 2
                }
                ch == '`' -> {
                    val end = text.indexOf('`', i + 1)
                    if (end > i) {
                        flush()
                        result.add(InlineToken.CodeSpan(text.substring(i + 1, end)))
                        i = end + 1
                    } else {
                        plain.append(ch)
                        i++
                    }
                }
                text.startsWith("![", i) -> {
                    val close = text.indexOf(']', i + 2)
                    if (close > 0 && close + 1 < text.length && text[close + 1] == '(') {
                        val end = text.indexOf(')', close + 2)
                        if (end > close) {
                            flush()
                            result.add(InlineToken.Image(text.substring(i + 2, close), text.substring(close + 2, end).trim()))
                            i = end + 1
                            continue
                        }
                    }
                    plain.append(ch)
                    i++
                }
                ch == '[' && i + 1 < text.length && text[i + 1] != '[' -> {
                    val close = text.indexOf(']', i + 1)
                    if (close > 0 && close + 1 < text.length && text[close + 1] == '(') {
                        val end = text.indexOf(')', close + 2)
                        if (end > close) {
                            flush()
                            result.add(InlineToken.Link(text.substring(i + 1, close), text.substring(close + 2, end).trim()))
                            i = end + 1
                            continue
                        }
                    }
                    plain.append(ch)
                    i++
                }
                text.startsWith("[[", i) -> {
                    val end = text.indexOf("]]", i + 2)
                    if (end > i) {
                        flush()
                        result.add(InlineToken.WikiLink(text.substring(i + 2, end)))
                        i = end + 2
                    } else {
                        plain.append(ch)
                        i++
                    }
                }
                text.startsWith("**", i) || text.startsWith("__", i) -> {
                    val marker = text.substring(i, i + 2)
                    val end = findClosing(text, marker, i + 2)
                    if (end > i) {
                        flush()
                        result.add(InlineToken.Bold(parseInline(text.substring(i + 2, end))))
                        i = end + 2
                    } else {
                        plain.append(ch)
                        i++
                    }
                }
                text.startsWith("~~", i) -> {
                    val end = findClosing(text, "~~", i + 2)
                    if (end > i) {
                        flush()
                        result.add(InlineToken.Strike(parseInline(text.substring(i + 2, end))))
                        i = end + 2
                    } else {
                        plain.append(ch)
                        i++
                    }
                }
                text.startsWith("==", i) -> {
                    val end = findClosing(text, "==", i + 2)
                    if (end > i) {
                        flush()
                        result.add(InlineToken.Highlight(parseInline(text.substring(i + 2, end))))
                        i = end + 2
                    } else {
                        plain.append(ch)
                        i++
                    }
                }
                text.startsWith("<u>", i, ignoreCase = true) -> {
                    val end = text.indexOf("</u>", i + 3, ignoreCase = true)
                    if (end > i) {
                        flush()
                        result.add(InlineToken.Underline(parseInline(text.substring(i + 3, end))))
                        i = end + 4
                    } else {
                        plain.append(ch)
                        i++
                    }
                }
                text.startsWith("<span", i, ignoreCase = true) -> {
                    val tagEnd = text.indexOf('>', i)
                    val end = if (tagEnd > 0) text.indexOf("</span>", tagEnd, ignoreCase = true) else -1
                    if (tagEnd > 0 && end > tagEnd) {
                        val tag = text.substring(i, tagEnd + 1)
                        val colorMatch = Regex("color\\s*:\\s*([^;\"']+)").find(tag)
                        if (colorMatch != null) {
                            flush()
                            result.add(
                                InlineToken.Colored(
                                    parseInline(text.substring(tagEnd + 1, end)),
                                    colorMatch.groupValues[1].trim(),
                                ),
                            )
                            i = end + 7
                        } else {
                            plain.append(ch)
                            i++
                        }
                    } else {
                        plain.append(ch)
                        i++
                    }
                }
                ch == '$' -> {
                    val end = text.indexOf('$', i + 1)
                    if (end > i + 1 && !text.substring(i + 1, end).contains('\n')) {
                        flush()
                        result.add(InlineToken.MathSpan(text.substring(i + 1, end)))
                        i = end + 1
                    } else {
                        plain.append(ch)
                        i++
                    }
                }
                (ch == '*' || ch == '_') && (i + 1 < text.length && text[i + 1] != ch) -> {
                    val end = findClosing(text, ch.toString(), i + 1)
                    if (end > i) {
                        flush()
                        result.add(InlineToken.Italic(parseInline(text.substring(i + 1, end))))
                        i = end + 1
                    } else {
                        plain.append(ch)
                        i++
                    }
                }
                else -> {
                    val urlMatch = urlRegex.matchAt(text, i)
                    if (urlMatch != null) {
                        flush()
                        result.add(InlineToken.Link(urlMatch.value, urlMatch.value))
                        i += urlMatch.value.length
                    } else {
                        plain.append(ch)
                        i++
                    }
                }
            }
        }
        flush()
        return result
    }

    private fun findClosing(text: String, marker: String, from: Int): Int {
        var index = from
        while (index < text.length) {
            val found = text.indexOf(marker, index)
            if (found < 0) return -1
            if (found > from && (found == 0 || text[found - 1] != '\\')) {
                if (marker == "*" || marker == "_") {
                    if (found + 1 < text.length && text[found + 1] == marker[0]) {
                        index = found + 2
                        continue
                    }
                }
                return found
            }
            index = found + 1
        }
        return -1
    }

    fun plainText(markdown: String): String {
        return parseBlocks(markdown).joinToString("\n") { block ->
            when (block) {
                is MdBlock.Heading -> block.text
                is MdBlock.Paragraph -> inlinePlain(block.text)
                is MdBlock.ListItem -> inlinePlain(block.text)
                is MdBlock.Quote -> block.lines.joinToString(" ") { inlinePlain(it) }
                is MdBlock.Callout -> (listOf(block.title) + block.lines).joinToString(" ") { inlinePlain(it) }
                is MdBlock.Code -> block.code
                is MdBlock.Divider -> ""
                is MdBlock.Image -> block.alt
                is MdBlock.Table -> (listOf(block.headers) + block.rows).joinToString(" ") { it.joinToString(" ") }
                is MdBlock.Math -> block.formula
            }
        }.trim()
    }

    fun inlinePlain(text: String): String {
        return parseInline(text).joinToString("") { token ->
            when (token) {
                is InlineToken.Text -> token.text
                is InlineToken.Bold -> token.children.joinToString("") { inlinePlainToken(it) }
                is InlineToken.Italic -> token.children.joinToString("") { inlinePlainToken(it) }
                is InlineToken.Strike -> token.children.joinToString("") { inlinePlainToken(it) }
                is InlineToken.Underline -> token.children.joinToString("") { inlinePlainToken(it) }
                is InlineToken.Highlight -> token.children.joinToString("") { inlinePlainToken(it) }
                is InlineToken.Colored -> token.children.joinToString("") { inlinePlainToken(it) }
                is InlineToken.CodeSpan -> token.text
                is InlineToken.Link -> token.text
                is InlineToken.Image -> token.alt
                is InlineToken.WikiLink -> token.title
                is InlineToken.MathSpan -> token.formula
            }
        }
    }

    private fun inlinePlainToken(token: InlineToken): String = when (token) {
        is InlineToken.Text -> token.text
        is InlineToken.Bold -> token.children.joinToString("") { inlinePlainToken(it) }
        is InlineToken.Italic -> token.children.joinToString("") { inlinePlainToken(it) }
        is InlineToken.Strike -> token.children.joinToString("") { inlinePlainToken(it) }
        is InlineToken.Underline -> token.children.joinToString("") { inlinePlainToken(it) }
        is InlineToken.Highlight -> token.children.joinToString("") { inlinePlainToken(it) }
        is InlineToken.Colored -> token.children.joinToString("") { inlinePlainToken(it) }
        is InlineToken.CodeSpan -> token.text
        is InlineToken.Link -> token.text
        is InlineToken.Image -> token.alt
        is InlineToken.WikiLink -> token.title
        is InlineToken.MathSpan -> token.formula
    }

    fun excerpt(markdown: String, limit: Int = 180): String {
        val text = plainText(markdown).replace(Regex("\\s+"), " ").trim()
        if (text.length <= limit) return text
        return text.take(limit).trimEnd() + "…"
    }

    fun wordCount(markdown: String): Int {
        val text = plainText(markdown)
        val cjk = text.count { it.code in 0x4E00..0x9FFF || it.code in 0x3400..0x4DBF }
        val latin = Regex("[A-Za-z0-9]+").findAll(text).count()
        return cjk + latin
    }

    fun exportHtml(markdown: String, title: String): String {
        val body = parseBlocks(markdown).joinToString("\n") { blockToHtml(it) }
        return """
            <!doctype html>
            <html><head><meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <title>${escapeHtml(title)}</title>
            <style>
            body{font-family:-apple-system,"Segoe UI","Noto Sans SC",sans-serif;line-height:1.65;color:#1f2329;max-width:760px;margin:40px auto;padding:0 24px}
            h1,h2,h3,h4{line-height:1.3;margin-top:1.4em} h1{font-size:1.9em} h2{font-size:1.5em} h3{font-size:1.25em}
            code{background:#f2f3f5;padding:2px 5px;border-radius:4px;font-family:ui-monospace,Consolas,monospace}
            pre{background:#f7f7f7;border:1px solid #eaebeb;padding:14px;border-radius:8px;overflow:auto}
            pre code{background:transparent;padding:0} blockquote{border-left:3px solid #bbc;padding-left:14px;color:#646a73;margin:1em 0}
            .callout{border-radius:8px;padding:12px 16px;margin:1em 0;border:1px solid #c6dafc;background:#f0f5fe}
            table{border-collapse:collapse;width:100%;margin:1em 0} th,td{border:1px solid #dee0e3;padding:7px 10px;text-align:left}
            th{background:#f2f3f5} hr{border:0;border-top:1px solid #dee0e3;margin:1.5em 0}
            img{max-width:100%;border-radius:8px} .math{font-family:serif;font-style:italic;color:#373c43}
            a{color:#1456f0} .mark{background:#fff1b5;padding:0 2px}
            </style></head><body>
            <h1>${escapeHtml(title)}</h1>
            $body
            </body></html>
        """.trimIndent()
    }

    private fun blockToHtml(block: MdBlock): String = when (block) {
        is MdBlock.Heading -> "<h${block.level}>${inlineToHtml(block.text)}</h${block.level}>"
        is MdBlock.Paragraph -> "<p>${inlineToHtml(block.text).replace("\n", "<br>")}</p>"
        is MdBlock.ListItem -> {
            val prefix = when {
                block.checked != null -> "<input type=\"checkbox\" disabled ${if (block.checked) "checked" else ""}> "
                block.ordered -> "${block.marker}. "
                else -> "• "
            }
            val tag = if (block.ordered) "ol" else "ul"
            "<$tag><li>${prefix}${inlineToHtml(block.text)}</li></$tag>"
        }
        is MdBlock.Quote -> "<blockquote>${block.lines.joinToString("<br>") { inlineToHtml(it) }}</blockquote>"
        is MdBlock.Callout -> "<div class=\"callout\"><strong>${escapeHtml(block.title.ifBlank { block.kind })}</strong><br>${block.lines.joinToString("<br>") { inlineToHtml(it) }}</div>"
        is MdBlock.Code -> "<pre><code>${escapeHtml(block.code)}</code></pre>"
        MdBlock.Divider -> "<hr>"
        is MdBlock.Image -> "<figure><img alt=\"${escapeHtml(block.alt)}\" src=\"${escapeHtml(block.source)}\"><figcaption>${escapeHtml(block.alt)}</figcaption></figure>"
        is MdBlock.Table -> {
            val head = block.headers.joinToString("") { "<th>${inlineToHtml(it)}</th>" }
            val rows = block.rows.joinToString("") { row ->
                "<tr>" + row.joinToString("") { "<td>${inlineToHtml(it)}</td>" } + "</tr>"
            }
            "<table><thead><tr>$head</tr></thead><tbody>$rows</tbody></table>"
        }
        is MdBlock.Math -> "<div class=\"math\">${escapeHtml(block.formula)}</div>"
    }

    private fun inlineToHtml(text: String): String {
        return parseInline(text).joinToString("") { tokenToHtml(it) }
    }

    private fun tokenToHtml(token: InlineToken): String = when (token) {
        is InlineToken.Text -> escapeHtml(token.text).replace("\n", "<br>")
        is InlineToken.Bold -> "<strong>${token.children.joinToString("") { tokenToHtml(it) }}</strong>"
        is InlineToken.Italic -> "<em>${token.children.joinToString("") { tokenToHtml(it) }}</em>"
        is InlineToken.Strike -> "<s>${token.children.joinToString("") { tokenToHtml(it) }}</s>"
        is InlineToken.Underline -> "<u>${token.children.joinToString("") { tokenToHtml(it) }}</u>"
        is InlineToken.Highlight -> "<span class=\"mark\">${token.children.joinToString("") { tokenToHtml(it) }}</span>"
        is InlineToken.Colored -> "<span style=\"color:${escapeHtml(token.color)}\">${token.children.joinToString("") { tokenToHtml(it) }}</span>"
        is InlineToken.CodeSpan -> "<code>${escapeHtml(token.text)}</code>"
        is InlineToken.Link -> "<a href=\"${escapeHtml(token.url)}\">${escapeHtml(token.text)}</a>"
        is InlineToken.Image -> "<img alt=\"${escapeHtml(token.alt)}\" src=\"${escapeHtml(token.source)}\">"
        is InlineToken.WikiLink -> "<a href=\"#\">${escapeHtml(token.title)}</a>"
        is InlineToken.MathSpan -> "<span class=\"math\">${escapeHtml(token.formula)}</span>"
    }

    fun escapeHtml(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}

object DailyPicker {
    data class DailyArticle(val title: String, val documentId: String, val paragraph: String)

    fun pickSentence(
        epochDay: Long,
        step: Int,
        savedSentences: List<String>,
        randomDocuments: List<DocumentEntity>,
    ): String {
        val pool = savedSentences.filter { it.isNotBlank() }.ifEmpty {
            randomDocuments.flatMap { sentencesFromMarkdown(it.content) }
        }.ifEmpty { AppSettings.DEFAULT_QUOTES }
        val seed = epochDay * 1000003L + step * 7919L
        val index = ((seed % pool.size) + pool.size) % pool.size
        return pool[index.toInt()]
    }

    fun pickArticle(
        epochDay: Long,
        step: Int,
        randomDocuments: List<DocumentEntity>,
    ): DailyArticle? {
        if (randomDocuments.isEmpty()) return null
        val eligible = randomDocuments.filter { it.content.isNotBlank() && it.deletedAt == null }
        if (eligible.isEmpty()) return null
        val seed = epochDay * 1000033L + step * 104729L
        val start = ((seed % eligible.size) + eligible.size) % eligible.size
        for (offset in eligible.indices) {
            val doc = eligible[((start + offset) % eligible.size).toInt()]
            val paragraph = longestParagraph(doc.content)
            if (paragraph.isNotBlank()) {
                return DailyArticle(doc.title.ifBlank { "未命名文档" }, doc.id, paragraph)
            }
        }
        return null
    }

    fun longestParagraph(markdown: String): String {
        val candidates = MarkdownParser.parseBlocks(markdown).mapNotNull { block ->
            when (block) {
                is MdBlock.Paragraph -> MarkdownParser.inlinePlain(block.text).trim()
                is MdBlock.Quote -> block.lines.joinToString(" ") { MarkdownParser.inlinePlain(it) }.trim()
                is MdBlock.Callout -> block.lines.joinToString(" ") { MarkdownParser.inlinePlain(it) }.trim()
                is MdBlock.ListItem -> MarkdownParser.inlinePlain(block.text).trim()
                else -> null
            }
        }.filter { it.isNotBlank() }
        return candidates.maxByOrNull { it.length } ?: MarkdownParser.plainText(markdown).trim()
    }

    fun sentencesFromMarkdown(markdown: String): List<String> {
        val plain = MarkdownParser.plainText(markdown).replace(Regex("\\s+"), " ").trim()
        if (plain.isEmpty()) return emptyList()
        val result = mutableListOf<String>()
        val current = StringBuilder()
        for (ch in plain) {
            current.append(ch)
            if (ch == '。' || ch == '！' || ch == '？' || ch == '.' || ch == '!' || ch == '?' || ch == ';' || ch == '；') {
                val sentence = current.toString().trim()
                if (sentence.length >= 6) result.add(sentence)
                current.clear()
            }
        }
        if (current.length >= 6) result.add(current.toString().trim())
        return result
    }

    fun todayEpochDay(): Long = LocalDate.now().toEpochDay()
}
