package com.quietnext.android.data

import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.StringReader
import java.net.URLDecoder
import javax.xml.parsers.DocumentBuilderFactory

enum class WindowsDocFormat(val extension: String) {
    DOCX_XML("xml"),
    MARKDOWN("md"),
    EXCALIDRAW("excalidraw"),
    SQLITE("sqlite"),
    EPUB("epub"),
}

data class WindowsParsedDoc(
    val title: String,
    val icon: String,
    val content: String,
)

object WindowsFormat {
    fun formatOf(path: String): WindowsDocFormat? {
        val name = path.substringAfterLast('/')
        if (name.startsWith('.')) return null
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "xml" -> WindowsDocFormat.DOCX_XML
            "md", "markdown", "mdown" -> WindowsDocFormat.MARKDOWN
            "excalidraw" -> WindowsDocFormat.EXCALIDRAW
            "sqlite" -> WindowsDocFormat.SQLITE
            "epub" -> WindowsDocFormat.EPUB
            else -> null
        }
    }

    fun isDocumentPath(path: String): Boolean {
        val parts = path.trim().trimStart('/').split('/')
        if (parts.any { it.isBlank() || it.startsWith('.') }) return false
        return formatOf(path) != null
    }

    fun isAssetPath(path: String): Boolean =
        path.startsWith(".assets/") && path.split('/').none { it == ".." || it == "." }

    fun isInternalPath(path: String): Boolean =
        path.startsWith(".quiet/") || path.startsWith(".quietnext-sync/")

    fun titleFromFileName(path: String): String {
        val name = path.substringAfterLast('/')
        val stem = name.substringBeforeLast('.', name)
        return stem.ifBlank { "未命名文档" }
    }

    fun safeFileName(title: String): String {
        val illegal = mapOf(
            '/' to '／', '\\' to '＼', ':' to '：', '*' to '＊', '?' to '？',
            '"' to '＂', '<' to '＜', '>' to '＞', '|' to '｜',
        )
        var text = title.map { ch -> illegal[ch] ?: if (ch.isISOControl()) ' ' else ch }
            .joinToString("")
            .trim()
            .replace(Regex("\\s+"), " ")
            .trim('.', ' ')
        if (text.isEmpty()) text = "未命名文档"
        val bytes = text.toByteArray(Charsets.UTF_8)
        if (bytes.size > 120) {
            var end = 120
            while (end > 0 && (bytes[end].toInt() and 0xC0) == 0x80) end--
            text = String(bytes, 0, end, Charsets.UTF_8).trimEnd('.', ' ')
            if (text.isEmpty()) text = "未命名文档"
        }
        val stem = text.substringBefore('.').uppercase()
        val reserved = stem in setOf("CON", "PRN", "AUX", "NUL") ||
            (stem.length == 4 && (stem.startsWith("COM") || stem.startsWith("LPT")) &&
                stem[3].isDigit() && stem[3] != '0')
        return if (reserved) text.replaceFirst(stem, "${stem}_") else text
    }

    fun freePath(
        folderPath: String,
        title: String,
        extension: String,
        takenLower: Set<String>,
    ): String {
        val base = safeFileName(title)
        val dir = folderPath.trim('/')
        var n = 1
        while (true) {
            val name = if (n == 1) "$base.$extension" else "$base $n.$extension"
            val candidate = if (dir.isEmpty()) name else "$dir/$name"
            if (candidate.lowercase() !in takenLower) return candidate
            n++
        }
    }

    fun relativeCloudPath(fromDocPath: String, toPath: String): String {
        val from = fromDocPath.split('/').dropLast(1).filter { it.isNotBlank() }
        val to = toPath.split('/').filter { it.isNotBlank() }
        val common = from.zip(to).takeWhile { it.first == it.second }.size
        val parts = mutableListOf<String>()
        repeat(from.size - common) { parts.add("..") }
        parts.addAll(to.drop(common))
        return parts.joinToString("/").ifBlank { "." }
    }

    fun resolveCloudPath(fromDocPath: String, href: String): String? {
        val raw = href.trim()
        if (raw.isEmpty() || raw.startsWith('/') || raw.startsWith('\\') ||
            raw.contains("://") || raw.startsWith('#')
        ) {
            return null
        }
        val decoded = runCatching { URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8") }.getOrDefault(raw)
        val base = fromDocPath.split('/').dropLast(1).filter { it.isNotBlank() }.toMutableList()
        val clean = decoded.substringBefore('#').substringBefore('?')
        for (part in clean.split('/', '\\')) {
            when (part) {
                "", "." -> {}
                ".." -> if (base.isEmpty()) return null else base.removeAt(base.lastIndex)
                else -> base.add(part)
            }
        }
        return base.joinToString("/")
    }

    fun encodeCloudPathForMarkdown(path: String): String =
        path.split('/').joinToString("/") { seg ->
            seg.replace("\\", "\\\\").replace(" ", "%20").replace("(", "%28").replace(")", "%29")
        }

    /** Rewrites Markdown links between `.assets/...` cloud paths and Android `asset://` names. */
    fun rewriteMarkdownAssetLinks(
        markdown: String,
        docPath: String,
        toAndroid: Boolean,
        assetLocalName: (cloudPath: String) -> String,
        assetCloudPath: (localName: String) -> String,
    ): String {
        val regex = Regex("(!?\\[([^\\]]*)]\\()([^)\\s]+)((?:\\s+\"[^\"]*\")?\\))")
        return regex.replace(markdown) { match ->
            val prefix = match.groupValues[1]
            val label = match.groupValues[2]
            val target = match.groupValues[3]
            val suffix = match.groupValues[4]
            val rewritten = if (toAndroid) {
                val resolved = resolveCloudPath(docPath, target)
                if (resolved != null && resolved.startsWith(".assets/")) "asset://${assetLocalName(resolved)}" else target
            } else {
                if (target.startsWith("asset://")) {
                    val local = target.removePrefix("asset://")
                    val cloud = assetCloudPath(local)
                    encodeCloudPathForMarkdown(relativeCloudPath(docPath, cloud))
                } else {
                    target
                }
            }
            "$prefix$rewritten$suffix"
        }
    }

    // ------------------------------------------------------------------
    // DocxXML -> Markdown
    // ------------------------------------------------------------------

    private fun parseXmlRoot(xml: String): Element? = runCatching {
        val factory = DocumentBuilderFactory.newInstance()
        runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        factory.isExpandEntityReferences = false
        val builder = factory.newDocumentBuilder()
        builder.setEntityResolver { _, _ -> InputSource(StringReader("")) }
        val body = xml.trimStart().replaceFirst(Regex("^<\\?xml[^>]*\\?>\\s*"), "")
        builder.parse(InputSource(StringReader("<root>$body</root>"))).documentElement
    }.getOrNull()

    private fun childElements(node: Element): List<Element> {
        val result = mutableListOf<Element>()
        var child = node.firstChild
        while (child != null) {
            if (child is Element) result.add(child)
            child = child.nextSibling
        }
        return result
    }

    private fun rawXmlText(node: Node): String = when (node) {
        is org.w3c.dom.Text -> node.data
        is Element -> {
            if (node.tagName.equals("br", ignoreCase = true)) "\n"
            else buildString {
                var child = node.firstChild
                while (child != null) {
                    append(rawXmlText(child))
                    child = child.nextSibling
                }
            }
        }
        else -> ""
    }

    private fun isXmlBlockTag(tag: String): Boolean = tag.lowercase() in setOf(
        "p", "h1", "h2", "h3", "h4", "h5", "h6", "h7", "h8", "h9",
        "ul", "ol", "li", "checkbox", "blockquote", "hr", "pre", "img", "table",
        "grid", "column", "callout", "whiteboard", "figure", "datatable", "source",
    )

    private fun xmlInlineToMarkdown(
        node: Node,
        docPath: String,
        assetLocalName: (String) -> String,
    ): String = when (node) {
        is org.w3c.dom.Text -> node.data
        is Element -> {
            val tag = node.tagName.lowercase()
            val inner = buildString {
                var child = node.firstChild
                while (child != null) {
                    append(xmlInlineToMarkdown(child, docPath, assetLocalName))
                    child = child.nextSibling
                }
            }
            when (tag) {
                "br" -> "\n"
                "b", "strong" -> if (inner.isBlank()) inner else "**$inner**"
                "em", "i" -> if (inner.isBlank()) inner else "*$inner*"
                "u" -> if (inner.isBlank()) inner else "<u>$inner</u>"
                "del", "s", "strike" -> if (inner.isBlank()) inner else "~~$inner~~"
                "code" -> if (inner.contains('`')) inner else "`$inner`"
                "a" -> {
                    val href = node.getAttribute("href").takeIf { it.isNotBlank() }
                    if (href != null && inner.isNotBlank()) "[$inner]($href)" else inner
                }
                "latex" -> if (inner.isBlank()) "" else "$${inner.trim()}$"
                "img" -> {
                    val src = node.getAttribute("src").ifBlank { node.getAttribute("href") }
                    val caption = node.getAttribute("caption")
                    val resolved = resolveCloudPath(docPath, src)
                    val target = if (resolved != null && resolved.startsWith(".assets/")) {
                        "asset://${assetLocalName(resolved)}"
                    } else {
                        src
                    }
                    if (!src.isBlank()) "![$caption]($target)" else inner
                }
                "source" -> {
                    val src = node.getAttribute("path").ifBlank { node.getAttribute("token") }
                    val name = node.getAttribute("name").ifBlank { src.substringAfterLast('/') }
                    val resolved = resolveCloudPath(docPath, src)
                    val target = if (resolved != null && resolved.startsWith(".assets/")) {
                        "asset://${assetLocalName(resolved)}"
                    } else {
                        src
                    }
                    if (target.isBlank()) inner else "[$name]($target)"
                }
                else -> inner
            }
        }
        else -> ""
    }

    private fun inlineChildrenMarkdown(
        parent: Element,
        docPath: String,
        assetLocalName: (String) -> String,
    ): String = buildString {
        var child = parent.firstChild
        while (child != null) {
            if (child !is Element || !isXmlBlockTag(child.tagName)) {
                append(xmlInlineToMarkdown(child, docPath, assetLocalName))
            }
            child = child.nextSibling
        }
    }.trim()

    private fun convertTable(
        table: Element,
        docPath: String,
        assetLocalName: (String) -> String,
    ): String {
        val rows = mutableListOf<List<String>>()
        var hasHeader = false
        fun collectRows(parent: Element, inHead: Boolean) {
            for (child in childElements(parent)) {
                when (child.tagName.lowercase()) {
                    "thead" -> collectRows(child, true)
                    "tbody", "tfoot" -> collectRows(child, false)
                    "tr" -> {
                        val cells = childElements(child)
                            .filter { it.tagName.equals("td", true) || it.tagName.equals("th", true) }
                            .map { cell ->
                                convertBlocks(cell, docPath, assetLocalName).joinToString("<br>")
                                    .replace("|", "\\|")
                                    .replace("\n", "<br>")
                            }
                        if (cells.isNotEmpty()) {
                            if (inHead) hasHeader = true
                            rows.add(cells)
                        }
                    }
                }
            }
        }
        collectRows(table, false)
        if (rows.isEmpty()) return ""
        val width = rows.maxOf { it.size }
        val padded = rows.map { it + List(width - it.size) { "" } }
        val header = padded.first()
        val body = padded.drop(1)
        val out = StringBuilder()
        out.append("| ").append(header.joinToString(" | ")).append(" |\n")
        out.append("| ").append(List(width) { "---" }.joinToString(" | ")).append(" |\n")
        for (row in body) out.append("| ").append(row.joinToString(" | ")).append(" |\n")
        return out.toString().trimEnd()
    }

    private fun convertBlocks(
        parent: Element,
        docPath: String,
        assetLocalName: (String) -> String,
    ): List<String> = convertBlockElements(childElements(parent), docPath, assetLocalName)

    private fun convertBlockElements(
        elements: List<Element>,
        docPath: String,
        assetLocalName: (String) -> String,
    ): List<String> {
        val blocks = mutableListOf<String>()
        for (el in elements) {
            val tag = el.tagName.lowercase()
            when {
                tag == "title" -> {}
                tag == "document" || tag == "doc" || tag == "fragment" -> {
                    blocks.addAll(convertBlocks(el, docPath, assetLocalName))
                }
                tag == "p" -> {
                    val inline = inlineChildrenMarkdown(el, docPath, assetLocalName)
                    if (inline.isNotBlank()) blocks.add(inline)
                    val nested = childElements(el).filter { isXmlBlockTag(it.tagName) }
                    if (nested.isNotEmpty()) {
                        for (child in nested) blocks.addAll(convertBlockElements(listOf(child), docPath, assetLocalName))
                    }
                }
                Regex("h[1-9]").matches(tag) -> {
                    val level = tag.substring(1).toIntOrNull()?.coerceIn(1, 6) ?: 1
                    val inline = inlineChildrenMarkdown(el, docPath, assetLocalName)
                    if (inline.isNotBlank()) blocks.add("${"#".repeat(level)} $inline")
                }
                tag == "ul" || tag == "ol" -> blocks.addAll(convertList(el, tag == "ol", docPath, assetLocalName, 0))
                tag == "checkbox" -> {
                    val done = el.getAttribute("done") == "true"
                    val inline = inlineChildrenMarkdown(el, docPath, assetLocalName)
                    blocks.add("- [${if (done) "x" else " "}] $inline")
                    for (child in childElements(el).filter { isXmlBlockTag(it.tagName) }) {
                        blocks.addAll(convertBlockElements(listOf(child), docPath, assetLocalName))
                    }
                }
                tag == "blockquote" -> {
                    val inner = convertBlocks(el, docPath, assetLocalName).joinToString("\n\n")
                    blocks.add(prefixLines(inner, "> "))
                }
                tag == "callout" -> {
                    val emoji = el.getAttribute("emoji").ifBlank { "💡" }
                    val inner = convertBlocks(el, docPath, assetLocalName).joinToString("\n\n")
                    blocks.add(prefixLines("$emoji $inner", "> "))
                }
                tag == "hr" -> blocks.add("---")
                tag == "pre" -> {
                    val codeEl = childElements(el).firstOrNull { it.tagName.equals("code", true) }
                    val raw = if (codeEl != null) rawXmlText(codeEl) else rawXmlText(el)
                    val lang = el.getAttribute("lang")
                    blocks.add("```${lang}\n${raw.trimEnd('\n')}\n```")
                }
                tag == "table" -> {
                    val table = convertTable(el, docPath, assetLocalName)
                    if (table.isNotBlank()) blocks.add(table)
                }
                tag == "grid" || tag == "column" -> blocks.addAll(convertBlocks(el, docPath, assetLocalName))
                tag == "img" -> {
                    val src = el.getAttribute("src").ifBlank { el.getAttribute("href") }
                    val caption = el.getAttribute("caption")
                    val resolved = resolveCloudPath(docPath, src)
                    val target = if (resolved != null && resolved.startsWith(".assets/")) {
                        "asset://${assetLocalName(resolved)}"
                    } else {
                        src
                    }
                    if (target.isNotBlank()) blocks.add("![$caption]($target)")
                }
                tag == "figure" -> {
                    val source = childElements(el).firstOrNull { it.tagName.equals("source", true) }
                    if (source != null) {
                        val src = source.getAttribute("path").ifBlank { source.getAttribute("token") }
                        val name = source.getAttribute("name").ifBlank { src.substringAfterLast('/') }
                        val resolved = resolveCloudPath(docPath, src)
                        val target = if (resolved != null && resolved.startsWith(".assets/")) {
                            "asset://${assetLocalName(resolved)}"
                        } else {
                            src
                        }
                        if (target.isNotBlank()) blocks.add("[$name]($target)")
                    }
                }
                tag == "whiteboard" -> blocks.add("> [内嵌画板：请在 Windows 桌面版查看]")
                tag == "datatable" -> blocks.add("> [数据表组件：请在 Windows 桌面版查看]")
                tag == "source" -> {
                    val src = el.getAttribute("path").ifBlank { el.getAttribute("token") }
                    val name = el.getAttribute("name").ifBlank { src.substringAfterLast('/') }
                    val resolved = resolveCloudPath(docPath, src)
                    val target = if (resolved != null && resolved.startsWith(".assets/")) {
                        "asset://${assetLocalName(resolved)}"
                    } else {
                        src
                    }
                    if (target.isNotBlank()) blocks.add("[$name]($target)")
                }
                else -> {
                    val inline = inlineChildrenMarkdown(el, docPath, assetLocalName)
                    if (inline.isNotBlank()) blocks.add(inline)
                    val nested = childElements(el).filter { isXmlBlockTag(it.tagName) }
                    for (child in nested) blocks.addAll(convertBlockElements(listOf(child), docPath, assetLocalName))
                }
            }
        }
        return blocks
    }

    private fun convertBlocksElement(
        el: Element,
        docPath: String,
        assetLocalName: (String) -> String,
    ): List<String> = convertBlockElements(listOf(el), docPath, assetLocalName)

    private fun convertList(
        list: Element,
        ordered: Boolean,
        docPath: String,
        assetLocalName: (String) -> String,
        depth: Int,
    ): List<String> {
        val out = mutableListOf<String>()
        val indent = "  ".repeat(depth)
        var index = 1
        for (li in childElements(list)) {
            if (!li.tagName.equals("li", true)) continue
            val inline = inlineChildrenMarkdown(li, docPath, assetLocalName)
            if (ordered) {
                li.getAttribute("seq").toIntOrNull()?.let { if (it > 0) index = it }
            }
            val marker = if (ordered) "${index++}." else "-"
            out.add("$indent$marker $inline")
            val nestedBlocks = mutableListOf<String>()
            for (child in childElements(li)) {
                if (!isXmlBlockTag(child.tagName)) continue
                if (child.tagName.equals("ul", true) || child.tagName.equals("ol", true)) {
                    out.addAll(convertList(child, child.tagName.equals("ol", true), docPath, assetLocalName, depth + 1))
                } else {
                    val nested = convertBlocksElement(child, docPath, assetLocalName)
                    nestedBlocks.addAll(nested)
                }
            }
            for (nested in nestedBlocks) out.add(prefixLines(nested, "$indent  "))
        }
        return out
    }

    private fun prefixLines(text: String, prefix: String): String =
        text.split('\n').joinToString("\n") { "$prefix$it" }

    fun docxToMarkdown(
        xml: String,
        docPath: String,
        assetLocalName: (String) -> String,
    ): WindowsParsedDoc {
        val root = parseXmlRoot(xml) ?: return WindowsParsedDoc(titleFromFileName(docPath), "", xml)
        val titleEl = collectElements(root).firstOrNull { it.tagName.equals("title", true) }
        val title = titleEl?.let { rawXmlText(it).trim() }.orEmpty().ifBlank { titleFromFileName(docPath) }
        val icon = titleEl?.getAttribute("icon").orEmpty()
        val blocks = convertBlocks(root, docPath, assetLocalName)
        return WindowsParsedDoc(title = title, icon = icon, content = blocks.joinToString("\n\n"))
    }

    private fun collectElements(root: Element): List<Element> {
        val out = mutableListOf<Element>()
        fun walk(el: Element) {
            out.add(el)
            for (child in childElements(el)) walk(child)
        }
        for (child in childElements(root)) walk(child)
        return out
    }

    // ------------------------------------------------------------------
    // Markdown -> DocxXML
    // ------------------------------------------------------------------

    private fun xmlEsc(text: String): String = buildString {
        for (ch in text) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                else -> append(ch)
            }
        }
    }

    private fun xmlTextWithBreaks(text: String): String = xmlEsc(text).replace("\n", "<br/>")

    private fun inlineTokensToXml(
        tokens: List<InlineToken>,
        docPath: String,
        assetCloudPath: (String) -> String,
    ): String = buildString {
        for (token in tokens) {
            when (token) {
                is InlineToken.Text -> append(xmlTextWithBreaks(token.text))
                is InlineToken.Bold -> append("<b>").append(inlineTokensToXml(token.children, docPath, assetCloudPath)).append("</b>")
                is InlineToken.Italic -> append("<em>").append(inlineTokensToXml(token.children, docPath, assetCloudPath)).append("</em>")
                is InlineToken.Strike -> append("<del>").append(inlineTokensToXml(token.children, docPath, assetCloudPath)).append("</del>")
                is InlineToken.Underline -> append("<u>").append(inlineTokensToXml(token.children, docPath, assetCloudPath)).append("</u>")
                is InlineToken.CodeSpan -> append("<code>").append(xmlEsc(token.text)).append("</code>")
                is InlineToken.Highlight -> append("<span background-color=\"light-yellow\">")
                    .append(inlineTokensToXml(token.children, docPath, assetCloudPath)).append("</span>")
                is InlineToken.Link -> {
                    val href = if (token.url.startsWith("asset://")) {
                        val cloud = assetCloudPath(token.url.removePrefix("asset://"))
                        encodeCloudPathForMarkdown(relativeCloudPath(docPath, cloud))
                    } else {
                        token.url
                    }
                    append("<a href=\"").append(xmlEsc(href)).append("\">")
                        .append(xmlEsc(token.text)).append("</a>")
                }
                is InlineToken.Image -> {
                    val src = if (token.source.startsWith("asset://")) {
                        encodeCloudPathForMarkdown(relativeCloudPath(docPath, assetCloudPath(token.source.removePrefix("asset://"))))
                    } else {
                        token.source
                    }
                    append("<img src=\"").append(xmlEsc(src)).append("\"")
                    if (token.alt.isNotBlank()) append(" caption=\"").append(xmlEsc(token.alt)).append("\"")
                    append(" align=\"center\"/>")
                }
                is InlineToken.WikiLink -> append(xmlEsc(token.title))
                is InlineToken.MathSpan -> append("<latex>").append(xmlEsc(token.formula)).append("</latex>")
                is InlineToken.Colored -> append(inlineTokensToXml(token.children, docPath, assetCloudPath))
            }
        }
    }

    private fun markdownInlineToXml(
        text: String,
        docPath: String,
        assetCloudPath: (String) -> String,
    ): String = inlineTokensToXml(MarkdownParser.parseInline(text), docPath, assetCloudPath)

    private data class ListTree(val item: MdBlock.ListItem, val children: MutableList<ListTree> = mutableListOf())

    private fun renderListTree(
        nodes: List<ListTree>,
        out: StringBuilder,
        docPath: String,
        assetCloudPath: (String) -> String,
    ) {
        var i = 0
        while (i < nodes.size) {
            val first = nodes[i]
            if (first.item.checked != null) {
                out.append("  <checkbox done=\"").append(if (first.item.checked == true) "true" else "false").append("\">")
                out.append(markdownInlineToXml(first.item.text, docPath, assetCloudPath))
                if (first.children.isNotEmpty()) {
                    out.append('\n')
                    renderListTree(first.children, out, docPath, assetCloudPath)
                    out.append("  ")
                }
                out.append("</checkbox>\n")
                i++
                continue
            }
            val ordered = first.item.ordered
            val tag = if (ordered) "ol" else "ul"
            out.append("<$tag>\n")
            while (
                i < nodes.size &&
                nodes[i].item.checked == null &&
                nodes[i].item.ordered == ordered
            ) {
                val node = nodes[i]
                out.append("  <li>")
                out.append(markdownInlineToXml(node.item.text, docPath, assetCloudPath))
                if (node.children.isNotEmpty()) {
                    out.append('\n')
                    renderListTree(node.children, out, docPath, assetCloudPath)
                    out.append("  ")
                }
                out.append("</li>\n")
                i++
            }
            out.append("</$tag>\n")
        }
    }

    fun markdownToDocx(
        title: String,
        markdown: String,
        icon: String = "",
        docPath: String,
        assetCloudPath: (String) -> String,
    ): String {
        val out = StringBuilder()
        out.append("<title")
        if (icon.isNotBlank()) out.append(" icon=\"").append(xmlEsc(icon)).append("\"")
        out.append(">").append(xmlEsc(title.ifBlank { titleFromFileName(docPath) })).append("</title>\n")
        val blocks = MarkdownParser.parseBlocks(markdown)
        var i = 0
        while (i < blocks.size) {
            val block = blocks[i]
            when (block) {
                is MdBlock.Heading -> {
                    val level = block.level.coerceIn(1, 6)
                    out.append("<h$level>").append(markdownInlineToXml(block.text, docPath, assetCloudPath)).append("</h$level>\n")
                    i++
                }
                is MdBlock.Paragraph -> {
                    out.append("<p>").append(markdownInlineToXml(block.text, docPath, assetCloudPath)).append("</p>\n")
                    i++
                }
                is MdBlock.Code -> {
                    out.append("<pre")
                    if (block.language.isNotBlank()) out.append(" lang=\"").append(xmlEsc(block.language)).append("\"")
                    out.append("><code>").append(xmlEsc(block.code)).append("</code></pre>\n")
                    i++
                }
                is MdBlock.Quote -> {
                    out.append("<blockquote>\n")
                    for (line in block.lines) {
                        out.append("  <p>").append(markdownInlineToXml(line, docPath, assetCloudPath)).append("</p>\n")
                    }
                    out.append("</blockquote>\n")
                    i++
                }
                is MdBlock.Callout -> {
                    val emoji = when (block.kind.uppercase()) {
                        "TIP", "SUCCESS" -> "✅"
                        "WARNING", "CAUTION" -> "⚠️"
                        "DANGER", "ERROR" -> "❗"
                        "NOTE", "INFO" -> "ℹ️"
                        else -> "💡"
                    }
                    val bg = when (block.kind.uppercase()) {
                        "WARNING", "CAUTION" -> "light-yellow"
                        "DANGER", "ERROR" -> "light-red"
                        "SUCCESS" -> "light-green"
                        else -> "light-blue"
                    }
                    val border = when (block.kind.uppercase()) {
                        "WARNING", "CAUTION" -> "yellow"
                        "DANGER", "ERROR" -> "red"
                        "SUCCESS" -> "green"
                        else -> "blue"
                    }
                    out.append("<callout emoji=\"").append(emoji).append("\" background-color=\"")
                        .append(bg).append("\" border-color=\"").append(border).append("\">\n")
                    if (block.title.isNotBlank()) {
                        out.append("  <p><b>").append(markdownInlineToXml(block.title, docPath, assetCloudPath)).append("</b></p>\n")
                    }
                    for (line in block.lines) {
                        if (line.isNotBlank()) out.append("  <p>").append(markdownInlineToXml(line, docPath, assetCloudPath)).append("</p>\n")
                    }
                    out.append("</callout>\n")
                    i++
                }
                is MdBlock.Divider -> {
                    out.append("<hr/>\n")
                    i++
                }
                is MdBlock.Image -> {
                    val src = if (block.source.startsWith("asset://")) {
                        encodeCloudPathForMarkdown(relativeCloudPath(docPath, assetCloudPath(block.source.removePrefix("asset://"))))
                    } else {
                        block.source
                    }
                    out.append("<img src=\"").append(xmlEsc(src)).append("\"")
                    if (block.alt.isNotBlank()) out.append(" caption=\"").append(xmlEsc(block.alt)).append("\"")
                    out.append(" align=\"center\"/>\n")
                    i++
                }
                is MdBlock.Table -> {
                    val width = maxOf(block.headers.size, block.rows.maxOfOrNull { it.size } ?: 0).coerceAtLeast(1)
                    fun cell(text: String): String =
                        "<p>${markdownInlineToXml(text, docPath, assetCloudPath)}</p>"
                    out.append("<table><colgroup>")
                    repeat(width) { out.append("<col width=\"160\"/>") }
                    out.append("</colgroup><thead><tr>")
                    for (c in 0 until width) {
                        out.append("<th>").append(cell(block.headers.getOrElse(c) { "" })).append("</th>")
                    }
                    out.append("</tr></thead><tbody>\n")
                    for (row in block.rows) {
                        out.append("<tr>")
                        for (c in 0 until width) {
                            out.append("<td>").append(cell(row.getOrElse(c) { "" })).append("</td>")
                        }
                        out.append("</tr>\n")
                    }
                    out.append("</tbody></table>\n")
                    i++
                }
                is MdBlock.Math -> {
                    out.append("<p><latex>").append(xmlEsc(block.formula)).append("</latex></p>\n")
                    i++
                }
                is MdBlock.ListItem -> {
                    val items = mutableListOf<MdBlock.ListItem>()
                    while (i < blocks.size && blocks[i] is MdBlock.ListItem) {
                        items.add(blocks[i] as MdBlock.ListItem)
                        i++
                    }
                    val roots = mutableListOf<ListTree>()
                    val stack = mutableListOf<Pair<Int, MutableList<ListTree>>>()
                    for (item in items) {
                        val node = ListTree(item)
                        while (stack.isNotEmpty() && stack.last().first >= item.indent) stack.removeAt(stack.lastIndex)
                        if (stack.isEmpty()) roots.add(node) else stack.last().second.add(node)
                        stack.add(item.indent to node.children)
                    }
                    renderListTree(roots, out, docPath, assetCloudPath)
                }
            }
        }
        if (!out.contains("<p>") && !out.contains("<h") && !out.contains("<ul>") && !out.contains("<ol>") &&
            !out.contains("<table>") && !out.contains("<pre") && !out.contains("<checkbox") &&
            !out.contains("<blockquote") && !out.contains("<callout") && !out.contains("<img")
        ) {
            out.append("<p></p>\n")
        }
        return out.toString()
    }

    fun excalidrawToAndroid(raw: String): String = BoardCodec.encode(BoardCodec.fromExcalidraw(raw))

    fun androidToExcalidraw(content: String): String =
        BoardCodec.toExcalidraw(BoardCodec.decode(content))
}
