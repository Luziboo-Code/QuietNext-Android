package com.quietnext.android.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

sealed class EpubBlock {
    data class Heading(val level: Int, val text: String) : EpubBlock()
    data class Paragraph(val text: String) : EpubBlock()
    data class Quote(val text: String) : EpubBlock()
    data class Code(val text: String) : EpubBlock()
    data class ListItem(val text: String) : EpubBlock()
    data object Divider : EpubBlock()
    data class Image(val alt: String) : EpubBlock()

    fun plainText(): String = when (this) {
        is Heading -> text
        is Paragraph -> text
        is Quote -> text
        is Code -> text
        is ListItem -> text
        is Image -> "[图片：$alt]"
        Divider -> ""
    }
}

data class EpubChapter(val title: String, val blocks: List<EpubBlock>)

data class EpubTocEntry(val title: String, val chapter: Int, val start: Int)

data class EpubBook(
    val title: String,
    val author: String,
    val chapters: List<EpubChapter>,
    val toc: List<EpubTocEntry>,
) {
    fun plainText(maxChars: Int): String {
        val out = StringBuilder()
        if (author.isNotBlank()) out.append("作者：").append(author).append("\n\n")
        if (toc.isNotEmpty()) {
            out.append("目录：\n")
            toc.forEach { out.append("- ").append(it.title).append("\n") }
            out.append("\n")
        }
        chapters.forEach { ch ->
            out.append("## ").append(ch.title).append("\n")
            ch.blocks.forEach { block ->
                val text = block.plainText()
                if (text.isNotEmpty()) out.append(text).append("\n\n")
            }
        }
        val text = out.toString().trim()
        if (text.length > maxChars) {
            return text.take(maxChars) + "\n\n（内容过长，后面已截断）"
        }
        return text
    }
}

object EpubParser {
    private data class ManifestItem(val path: String, val media: String, val props: String)
    private data class TocLink(val title: String, val path: String, val fragment: String)

    private const val MAX_UNCOMPRESSED = 220 * 1024 * 1024
    private const val MAX_ENTRY = 64 * 1024 * 1024

    fun parse(bytes: ByteArray): EpubBook {
        val files = readZip(bytes)
        fun normalizeName(name: String) = name.trimStart('/').replace('\\', '/')
        val namesByLower = files.keys.associateBy { it.lowercase() }
        fun findFile(name: String): ByteArray? {
            val clean = normalizeName(name)
            return files[clean] ?: files[namesByLower[clean.lowercase()]]
        }
        val container = findFile("META-INF/container.xml")?.toString(Charsets.UTF_8)
            ?: throw IllegalArgumentException("不是有效的 EPUB：缺少 META-INF/container.xml")
        val opfPath = attrInFirstTag(container, "rootfile", "full-path")?.let { percentDecode(it) }
            ?.takeIf { it.isNotBlank() }
            ?: files.keys.firstOrNull { it.lowercase().endsWith(".opf") }
            ?: throw IllegalArgumentException("找不到 EPUB 的 OPF 内容清单")
        val opf = findFile(opfPath)?.toString(Charsets.UTF_8)
            ?: throw IllegalArgumentException("无法读取 EPUB 清单：$opfPath")

        val title = firstElementText(opf, "title") ?: firstElementText(opf, "dc:title") ?: ""
        val author = firstElementText(opf, "creator") ?: firstElementText(opf, "dc:creator") ?: ""

        val manifest = LinkedHashMap<String, ManifestItem>()
        val itemRe = Regex("(?is)<item\\b[^>]*>")
        for (match in itemRe.findAll(opf)) {
            val tag = match.value
            val id = tagAttr(tag, "id") ?: continue
            val rawHref = tagAttr(tag, "href") ?: continue
            val href = percentDecode(rawHref)
            val media = tagAttr(tag, "media-type").orEmpty()
            val props = tagAttr(tag, "properties").orEmpty()
            manifest[id] = ManifestItem(resolvePath(opfPath, href), media, props)
        }
        val spineTag = Regex("(?is)<spine\\b[^>]*>").find(opf)?.value.orEmpty()
        val spineBody = Regex("(?is)<spine\\b[^>]*>(.*?)</spine>").find(opf)?.groupValues?.get(1).orEmpty()
        val chapterPaths = mutableListOf<String>()
        val itemrefRe = Regex("(?is)<itemref\\b[^>]*>")
        for (match in itemrefRe.findAll(spineBody)) {
            val tag = match.value
            if (tagAttr(tag, "linear")?.equals("no", ignoreCase = true) == true) continue
            val idref = tagAttr(tag, "idref") ?: continue
            val item = manifest[idref] ?: continue
            chapterPaths.add(item.path)
        }
        if (chapterPaths.isEmpty()) throw IllegalArgumentException("EPUB 没有可阅读的章节")

        val navPath = manifest.values.firstOrNull { item ->
            item.props.split(Regex("\\s+")).any { it.equals("nav", ignoreCase = true) }
        }?.path
        val ncxId = tagAttr(spineTag, "toc")
        val ncxPath = ncxId?.let { manifest[it]?.path }
            ?: manifest.values.firstOrNull { it.media.equals("application/x-dtbncx+xml", ignoreCase = true) }?.path

        val pathIndex = chapterPaths.withIndex().associate { it.value to it.index }
        val lowerIndex = chapterPaths.withIndex().associate { normalizePath(it.value) to it.index }

        val parsedChapters = mutableListOf<Pair<List<EpubBlock>, Map<String, Int>>>()
        val chapters = mutableListOf<EpubChapter>()
        chapterPaths.forEachIndexed { index, path ->
            val text = findFile(path)?.toString(Charsets.UTF_8).orEmpty()
            val (blocks, anchors) = parseXhtml(text)
            val firstHeading = blocks.firstNotNullOfOrNull { block ->
                (block as? EpubBlock.Heading)?.text?.takeIf { it.isNotBlank() }
            }
            chapters.add(EpubChapter(firstHeading ?: "第 ${index + 1} 节", blocks))
            parsedChapters.add(blocks to anchors)
        }

        val navToc = navPath?.let { findFile(it)?.toString(Charsets.UTF_8) }?.let { nav ->
            entriesFromLinks(navLinks(nav, navPath), pathIndex, lowerIndex, parsedChapters)
        }.orEmpty()
        val ncxToc = ncxPath?.let { findFile(it)?.toString(Charsets.UTF_8) }?.let { ncx ->
            entriesFromLinks(ncxLinks(ncx, ncxPath), pathIndex, lowerIndex, parsedChapters)
        }.orEmpty()
        var toc = if (navToc.size >= ncxToc.size) navToc else ncxToc
        val headings = headingToc(chapters)
        val collapsed = toc.isEmpty() || toc.size <= 1 ||
            toc.all { it.chapter == toc[0].chapter && it.start == toc[0].start }
        if (collapsed && headings.isNotEmpty()) toc = headings
        if (toc.isEmpty()) {
            toc = chapters.mapIndexed { i, ch -> EpubTocEntry(ch.title, i, 0) }
        }
        chapters.forEachIndexed { i, ch ->
            val fromToc = toc.firstOrNull { it.chapter == i && it.start == 0 && it.title.isNotBlank() }
                ?: toc.firstOrNull { it.chapter == i && it.title.isNotBlank() }
            if (fromToc != null) chapters[i] = ch.copy(title = fromToc.title)
        }
        val fallbackTitle = chapterPaths.firstOrNull()?.substringAfterLast('/')?.substringBeforeLast('.', "")
            ?.ifBlank { "EPUB" } ?: "EPUB"
        return EpubBook(
            title = title.trim().ifBlank { fallbackTitle },
            author = author.trim(),
            chapters = chapters,
            toc = toc,
        )
    }

    private fun readZip(bytes: ByteArray): Map<String, ByteArray> {
        val files = LinkedHashMap<String, ByteArray>()
        val zip = try {
            ZipInputStream(ByteArrayInputStream(bytes))
        } catch (e: Exception) {
            throw IllegalArgumentException("不是有效的 EPUB（ZIP）文件")
        }
        var total = 0L
        zip.use { input ->
            while (true) {
                val entry = input.nextEntry ?: break
                if (entry.isDirectory) continue
                val data = readLimited(input, MAX_ENTRY)
                total += data.size
                if (total > MAX_UNCOMPRESSED) throw IllegalArgumentException("EPUB 内容过大")
                files[entry.name.replace('\\', '/')] = data
            }
        }
        if (files.isEmpty()) throw IllegalArgumentException("不是有效的 EPUB（ZIP）文件")
        return files
    }

    private fun readLimited(input: ZipInputStream, limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            total += read
            if (total > limit) throw IllegalArgumentException("EPUB 条目过大")
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun normalizePath(p: String): String =
        p.trimStart('/').replace('\\', '/').lowercase()

    private fun splitHref(href: String): Pair<String, String> {
        val hash = href.indexOf('#')
        val pathPart = if (hash >= 0) href.substring(0, hash) else href
        val frag = if (hash >= 0) href.substring(hash + 1) else ""
        val cleanPath = pathPart.substringBefore('?')
        return cleanPath to percentDecode(frag)
    }

    private fun navLinks(nav: String, navPath: String): List<TocLink> {
        var first: String? = null
        var toc: String? = null
        val navRe = Regex("(?is)<nav\\b([^>]*)>(.*?)</nav>")
        for (match in navRe.findAll(nav)) {
            val attrs = match.groupValues[1]
            val body = match.groupValues[2]
            if (first == null) first = body
            val typ = (tagAttr(attrs, "epub:type") ?: tagAttr(attrs, "type")).orEmpty().lowercase()
            val role = tagAttr(attrs, "role").orEmpty().lowercase()
            if (typ.split(Regex("\\s+")).any { it == "toc" } || role == "doc-toc") {
                toc = body
                break
            }
        }
        val section = toc ?: first ?: nav
        val out = mutableListOf<TocLink>()
        val linkRe = Regex("(?is)<a\\b([^>]*)>(.*?)</a>")
        for (match in linkRe.findAll(section)) {
            val href = tagAttr(match.groupValues[1], "href") ?: continue
            val title = cleanText(match.groupValues[2])
            if (title.isEmpty()) continue
            val (path, frag) = splitHref(href)
            out.add(TocLink(title, resolvePath(navPath, percentDecode(path)), frag))
        }
        return out
    }

    private fun ncxLinks(ncx: String, ncxPath: String): List<TocLink> {
        val out = mutableListOf<TocLink>()
        val re = Regex("(?is)<(?:\\w+:)?navLabel\\b[^>]*>\\s*<(?:\\w+:)?text\\b[^>]*>(.*?)</(?:\\w+:)?text>\\s*(?:</(?:\\w+:)?navLabel>\\s*)?<(?:\\w+:)?content\\b([^>]*)>")
        for (match in re.findAll(ncx)) {
            val title = cleanText(match.groupValues[1])
            if (title.isEmpty()) continue
            val attrs = match.groupValues[2]
            val src = tagAttr(attrs, "src") ?: continue
            val (path, frag) = splitHref(src)
            out.add(TocLink(title, resolvePath(ncxPath, percentDecode(path)), frag))
        }
        if (out.isEmpty()) {
            val fallback = Regex("(?is)<(?:\\w+:)?text\\b[^>]*>(.*?)</(?:\\w+:)?text>.*?<(?:\\w+:)?content\\b[^>]*?\\bsrc\\s*=\\s*[\"']([^\"']+)[\"']")
            for (match in fallback.findAll(ncx)) {
                val title = cleanText(match.groupValues[1])
                if (title.isEmpty()) continue
                val src = decodeEntities(match.groupValues[2])
                val (path, frag) = splitHref(src)
                out.add(TocLink(title, resolvePath(ncxPath, percentDecode(path)), frag))
            }
        }
        return out
    }

    private fun entriesFromLinks(
        links: List<TocLink>,
        paths: Map<String, Int>,
        lower: Map<String, Int>,
        parsed: List<Pair<List<EpubBlock>, Map<String, Int>>>,
    ): List<EpubTocEntry> {
        val out = mutableListOf<EpubTocEntry>()
        for (link in links) {
            val idx = paths[link.path] ?: lower[normalizePath(link.path)] ?: continue
            val start = if (link.fragment.isEmpty()) 0 else parsed.getOrNull(idx)?.second?.get(link.fragment) ?: 0
            if (out.any { it.chapter == idx && it.start == start && it.title == link.title }) continue
            out.add(EpubTocEntry(link.title, idx, start))
        }
        return out
    }

    private fun headingToc(chapters: List<EpubChapter>): List<EpubTocEntry> {
        val out = mutableListOf<EpubTocEntry>()
        chapters.forEachIndexed { ci, ch ->
            var found = false
            ch.blocks.forEachIndexed { bi, block ->
                if (block is EpubBlock.Heading && block.text.isNotBlank()) {
                    out.add(EpubTocEntry(block.text, ci, bi))
                    found = true
                }
            }
            if (!found) out.add(EpubTocEntry(ch.title, ci, 0))
        }
        return out
    }

    private enum class BlockKind { Heading, Paragraph, Quote, Code, ListItem, Image }

    private fun parseXhtml(html: String): Pair<List<EpubBlock>, Map<String, Int>> {
        val bodyMatch = Regex("(?is)<body\\b[^>]*>(.*?)</body>").find(html)
        val partial = bodyMatch?.groupValues?.get(1) ?: html
        val blocks = mutableListOf<EpubBlock>()
        val anchors = HashMap<String, Int>()
        var kind: BlockKind? = null
        var headingLevel = 1
        val buf = StringBuilder()
        var skip = 0
        var i = 0
        fun flush() {
            val k = kind
            kind = null
            val raw = buf.toString()
            buf.setLength(0)
            if (k == null) return
            val text = if (k == BlockKind.Code) {
                raw.lines().joinToString("\n") { it.trimEnd() }.trim()
            } else {
                raw.split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
            }
            if (text.isEmpty()) return
            blocks.add(
                when (k) {
                    BlockKind.Heading -> EpubBlock.Heading(headingLevel, text)
                    BlockKind.Paragraph -> EpubBlock.Paragraph(text)
                    BlockKind.Quote -> EpubBlock.Quote(text)
                    BlockKind.Code -> EpubBlock.Code(text)
                    BlockKind.ListItem -> EpubBlock.ListItem(text)
                    BlockKind.Image -> EpubBlock.Image(text)
                },
            )
        }
        while (i < partial.length) {
            val lt = partial.indexOf('<', i)
            if (lt < 0) {
                if (skip == 0) buf.append(decodeEntities(partial.substring(i)))
                break
            }
            if (lt > i && skip == 0) buf.append(decodeEntities(partial.substring(i, lt)))
            val gt = partial.indexOf('>', lt + 1)
            if (gt < 0) break
            val tag = partial.substring(lt + 1, gt)
            i = gt + 1
            val closing = tag.startsWith("/")
            val bodyPart = tag.removePrefix("/").trim()
            val name = bodyPart.split(Regex("[\\s/]")).firstOrNull().orEmpty().lowercase()
            if (name in setOf("script", "style", "head")) {
                if (!closing) skip++ else skip = (skip - 1).coerceAtLeast(0)
                continue
            }
            if (skip > 0) continue
            if (closing) {
                if (name in setOf("h1", "h2", "h3", "h4", "h5", "h6", "p", "blockquote", "pre", "li", "div", "section", "article", "body", "td", "th", "figcaption")) {
                    flush()
                }
                continue
            }
            when (name) {
                "h1", "h2", "h3", "h4", "h5", "h6" -> {
                    flush()
                    headingLevel = name.substring(1).toIntOrNull() ?: 1
                    kind = BlockKind.Heading
                }
                "p", "div", "section", "article", "body", "td", "th", "figcaption" -> {
                    if (kind != null) flush()
                    kind = BlockKind.Paragraph
                }
                "blockquote" -> {
                    flush()
                    kind = BlockKind.Quote
                }
                "pre" -> {
                    flush()
                    kind = BlockKind.Code
                }
                "li" -> {
                    flush()
                    kind = BlockKind.ListItem
                }
                "hr" -> {
                    flush()
                    blocks.add(EpubBlock.Divider)
                }
                "br" -> if (kind != null) buf.append('\n')
                "img" -> {
                    val alt = tagAttr(bodyPart, "alt").orEmpty()
                    if (alt.isNotBlank()) {
                        val clean = cleanText(alt)
                        if (kind != null) {
                            buf.append("[图片：$clean]")
                        } else {
                            blocks.add(EpubBlock.Image(clean))
                        }
                    }
                }
            }
            val anchor = tagAttr(bodyPart, "id") ?: tagAttr(bodyPart, "name")
            if (!anchor.isNullOrBlank()) anchors.putIfAbsent(anchor, blocks.size)
        }
        flush()
        if (blocks.isEmpty()) {
            val text = cleanText(partial)
            if (text.isNotEmpty()) blocks.add(EpubBlock.Paragraph(text))
        }
        return blocks to anchors
    }

    private fun firstElementText(xml: String, tag: String): String? {
        val re = runCatching { Regex("(?is)<${Regex.escape(tag)}\\b[^>]*>(.*?)</${Regex.escape(tag)}>") }.getOrNull() ?: return null
        val match = re.find(xml) ?: return null
        val text = cleanText(match.groupValues[1])
        return text.takeIf { it.isNotEmpty() }
    }

    private fun cleanText(raw: String): String {
        val noTags = raw.replace(Regex("(?is)<[^>]+>"), " ")
        return decodeEntities(noTags).split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
    }

    private fun tagAttr(tag: String, key: String): String? {
        val re = runCatching {
            Regex("(?i)(?:^|[\\s/])${Regex.escape(key)}\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')")
        }.getOrNull() ?: return null
        val match = re.find(tag) ?: return null
        val value = match.groupValues[1].ifEmpty { match.groupValues[2] }
        return decodeEntities(value)
    }

    private fun attrInFirstTag(xml: String, tag: String, key: String): String? {
        val re = runCatching { Regex("(?is)<${Regex.escape(tag)}\\b[^>]*>") }.getOrNull() ?: return null
        val match = re.find(xml) ?: return null
        return tagAttr(match.value, key)
    }

    private fun decodeEntities(s: String): String {
        val out = StringBuilder(s.length)
        var rest = s
        while (true) {
            val pos = rest.indexOf('&')
            if (pos < 0) break
            out.append(rest, 0, pos)
            val tail = rest.substring(pos)
            val end = tail.indexOf(';')
            if (end in 1..12) {
                val ent = tail.substring(1, end)
                val decoded: String? = when (ent) {
                    "amp" -> "&"
                    "lt" -> "<"
                    "gt" -> ">"
                    "quot" -> "\""
                    "apos" -> "'"
                    "nbsp" -> " "
                    else -> when {
                        ent.startsWith("#x", true) -> ent.substring(2).toIntOrNull(16)?.let { codePoint(it) }
                        ent.startsWith("#") -> ent.substring(1).toIntOrNull()?.let { codePoint(it) }
                        else -> null
                    }
                }
                if (decoded != null) {
                    out.append(decoded)
                    rest = tail.substring(end + 1)
                    continue
                }
            }
            out.append('&')
            rest = tail.substring(1)
        }
        out.append(rest)
        return out.toString()
    }

    private fun codePoint(code: Int): String? =
        if (Character.isValidCodePoint(code)) String(Character.toChars(code)) else null

    private fun percentDecode(s: String): String {
        val bytes = s.toByteArray(Charsets.UTF_8)
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < bytes.size) {
            if (bytes[i] == '%'.code.toByte() && i + 2 < bytes.size) {
                val hi = hexVal(bytes[i + 1])
                val lo = hexVal(bytes[i + 2])
                if (hi != null && lo != null) {
                    out.write((hi shl 4) or lo)
                    i += 3
                    continue
                }
            }
            out.write(bytes[i].toInt())
            i++
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }

    private fun hexVal(b: Byte): Int? {
        val c = b.toInt().toChar()
        return when (c) {
            in '0'..'9' -> c - '0'
            in 'a'..'f' -> c - 'a' + 10
            in 'A'..'F' -> c - 'A' + 10
            else -> null
        }
    }

    private fun resolvePath(baseFile: String, href: String): String {
        val clean = href.substringBefore('#').substringBefore('?')
        if (clean.startsWith("/")) return normalizePath(clean)
        val baseParts = baseFile.substringBeforeLast('/', "").split('/').filter { it.isNotBlank() }.toMutableList()
        val parts = clean.replace('\\', '/').split('/')
        for (part in parts) {
            when (part) {
                "", "." -> Unit
                ".." -> if (baseParts.isNotEmpty()) baseParts.removeAt(baseParts.lastIndex) else Unit
                else -> baseParts.add(part)
            }
        }
        return baseParts.joinToString("/")
    }
}
