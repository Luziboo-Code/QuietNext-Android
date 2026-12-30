package com.quietnext.android.data

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object DocxExporter {
    private data class Run(val text: String, val bold: Boolean = false, val italic: Boolean = false, val code: Boolean = false, val link: String? = null)

    fun export(doc: DocumentEntity): ByteArray {
        val links = LinkedHashMap<String, String>()
        val body = StringBuilder()

        fun addParagraph(runs: List<Run>, style: String? = null, indent: Int? = null, spacing: Boolean = true, align: String? = null) {
            body.append("<w:p>")
            if (style != null || indent != null || align != null) {
                body.append("<w:pPr>")
                if (style != null) body.append("<w:pStyle w:val=\"").append(style).append("\"/>")
                if (align != null) body.append("<w:jc w:val=\"").append(align).append("\"/>")
                if (indent != null) body.append("<w:ind w:left=\"").append(indent * 360).append("\"/>")
                if (spacing) body.append("<w:spacing w:before=\"60\" w:after=\"120\"/>")
                body.append("</w:pPr>")
            }
            appendRuns(runs, links, body)
            body.append("</w:p>")
        }

        fun inline(text: String): List<Run> {
            val runs = mutableListOf<Run>()
            val token = Regex("(\\*\\*[^*]+\\*\\*|`[^`]+`|\\[[^\\]]+\\]\\([^)]+\\)|\\*[^*]+\\*)")
            var index = 0
            for (match in token.findAll(text)) {
                if (match.range.first > index) runs.add(Run(text.substring(index, match.range.first)))
                val value = match.value
                when {
                    value.startsWith("**") && value.endsWith("**") -> runs.add(Run(value.substring(2, value.length - 2), bold = true))
                    value.startsWith("`") && value.endsWith("`") -> runs.add(Run(value.substring(1, value.length - 1), code = true))
                    value.startsWith("[") -> {
                        val close = value.indexOf("](")
                        val title = value.substring(1, close)
                        val url = value.substring(close + 2, value.length - 1)
                        runs.add(Run(title, link = url))
                    }
                    value.startsWith("*") && value.endsWith("*") -> runs.add(Run(value.substring(1, value.length - 1), italic = true))
                    else -> runs.add(Run(value))
                }
                index = match.range.last + 1
            }
            if (index < text.length) runs.add(Run(text.substring(index)))
            return runs.ifEmpty { listOf(Run("")) }
        }

        val lines = doc.content.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        var i = 0
        var inCode = false
        val codeLines = mutableListOf<String>()
        var tableRows = mutableListOf<List<String>>()
        fun flushTable() {
            if (tableRows.isEmpty()) return
            body.append("<w:tbl><w:tblPr><w:tblW w:w=\"0\" w:type=\"auto\"/><w:tblBorders>")
            body.append("<w:top w:val=\"single\" w:sz=\"4\" w:color=\"CCCCCC\"/><w:left w:val=\"single\" w:sz=\"4\" w:color=\"CCCCCC\"/>")
            body.append("<w:bottom w:val=\"single\" w:sz=\"4\" w:color=\"CCCCCC\"/><w:right w:val=\"single\" w:sz=\"4\" w:color=\"CCCCCC\"/>")
            body.append("<w:insideH w:val=\"single\" w:sz=\"4\" w:color=\"CCCCCC\"/><w:insideV w:val=\"single\" w:sz=\"4\" w:color=\"CCCCCC\"/>")
            body.append("</w:tblBorders></w:tblPr>")
            tableRows.forEach { row ->
                body.append("<w:tr>")
                row.forEach { cell ->
                    body.append("<w:tc><w:tcPr><w:tcW w:w=\"0\" w:type=\"auto\"/></w:tcPr><w:p>")
                    appendRuns(inline(cell.trim()), links, body)
                    body.append("</w:p></w:tc>")
                }
                body.append("</w:tr>")
            }
            body.append("</w:tbl>")
            body.append("<w:p/>")
            tableRows = mutableListOf()
        }
        while (i < lines.size) {
            val raw = lines[i]
            val trimmed = raw.trim()
            if (trimmed.startsWith("```")) {
                if (inCode) {
                    addParagraph(codeLines.map { Run(it, code = true) }, style = "CodeBlock")
                    codeLines.clear()
                    inCode = false
                } else {
                    flushTable()
                    inCode = true
                }
                i++
                continue
            }
            if (inCode) {
                codeLines.add(raw)
                i++
                continue
            }
            if (trimmed.startsWith("|") && trimmed.endsWith("|") && trimmed.length > 2) {
                if (trimmed.all { it in "|-: " }) {
                    i++
                    continue
                }
                val cells = trimmed.trim('|').split('|').map { it.trim() }
                if (cells.size >= 2) tableRows.add(cells)
                i++
                continue
            }
            flushTable()
            val heading = Regex("^(#{1,6})\\s+(.*)$").find(trimmed)
            if (heading != null) {
                val level = heading.groupValues[1].length
                val style = when (level) {
                    1 -> "Heading1"
                    2 -> "Heading2"
                    3 -> "Heading3"
                    else -> "Heading4"
                }
                addParagraph(inline(heading.groupValues[2]), style = style)
                i++
                continue
            }
            if (trimmed.isEmpty()) {
                i++
                continue
            }
            if (trimmed.matches(Regex("^[-*_]{3,}$"))) {
                addParagraph(listOf(Run("———")), align = "center")
                i++
                continue
            }
            val bullet = Regex("^\\s*[-*+]\\s+(.*)$").find(raw)
            val numbered = Regex("^\\s*\\d+[.)]\\s+(.*)$").find(raw)
            val quote = Regex("^\\s*>\\s?(.*)$").find(raw)
            when {
                bullet != null -> addParagraph(listOf(Run("• ")) + inline(bullet.groupValues[1]), style = "ListParagraph", indent = 1)
                numbered != null -> addParagraph(listOf(Run("• ")) + inline(numbered.groupValues[1]), style = "ListParagraph", indent = 1)
                quote != null -> addParagraph(inline(quote.groupValues[1]).map { it.copy(italic = true) }, style = "Quote", indent = 1)
                else -> {
                    val image = Regex("^!\\[([^]]*)]\\(([^)]+)\\)$").find(trimmed)
                    if (image != null) {
                        addParagraph(listOf(Run("[图片：${image.groupValues[1].ifBlank { image.groupValues[2] }}]")), align = "center")
                    } else {
                        addParagraph(inline(raw))
                    }
                }
            }
            i++
        }
        if (inCode) addParagraph(codeLines.map { Run(it, code = true) }, style = "CodeBlock")
        flushTable()

        val document = buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
            append("<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\" ")
            append("xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><w:body>")
            append(body)
            append("<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"1440\" w:right=\"1440\" w:bottom=\"1440\" w:left=\"1440\"/></w:sectPr>")
            append("</w:body></w:document>")
        }
        val documentRels = buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
            append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">")
            links.values.distinct().forEach { url ->
                append("<Relationship Id=\"").append(links.entries.first { it.value == url }.key)
                    .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/hyperlink\" Target=\"")
                    .append(xmlEscape(url)).append("\" TargetMode=\"External\"/>")
            }
            append("</Relationships>")
        }
        val files = listOf(
            "[Content_Types].xml" to """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/><Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/></Types>""",
            "_rels/.rels" to """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/></Relationships>""",
            "word/document.xml" to document,
            "word/_rels/document.xml.rels" to documentRels,
            "word/styles.xml" to STYLES_XML,
        )
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            files.forEach { (name, text) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun appendRuns(runs: List<Run>, links: LinkedHashMap<String, String>, body: StringBuilder) {
        for (run in runs) {
            val link = run.link?.trim()
            if (!link.isNullOrEmpty() && (link.startsWith("http://") || link.startsWith("https://"))) {
                val id = links.entries.firstOrNull { it.value == link }?.key
                    ?: ("rIdLink${links.size + 1}").also { links[it] = link }
                body.append("<w:hyperlink r:id=\"").append(id).append("\"><w:r>")
                appendRunProps(run, body)
                body.append("<w:t xml:space=\"preserve\">").append(xmlEscape(run.text)).append("</w:t></w:r></w:hyperlink>")
            } else {
                body.append("<w:r>")
                appendRunProps(run, body)
                body.append("<w:t xml:space=\"preserve\">").append(xmlEscape(run.text)).append("</w:t></w:r>")
            }
        }
    }

    private fun appendRunProps(run: Run, body: StringBuilder) {
        if (!run.bold && !run.italic && !run.code) return
        body.append("<w:rPr>")
        if (run.bold) body.append("<w:b/>")
        if (run.italic) body.append("<w:i/>")
        if (run.code) body.append("<w:rFonts w:ascii=\"Consolas\" w:hAnsi=\"Consolas\"/><w:sz w:val=\"20\"/>")
        body.append("</w:rPr>")
    }

    private const val STYLES_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
<w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii="Calibri" w:hAnsi="Calibri" w:eastAsia="宋体"/><w:sz w:val="22"/></w:rPr></w:rPrDefault></w:docDefaults>
<w:style w:type="paragraph" w:default="1" w:styleId="Normal"><w:name w:val="Normal"/><w:qFormat/></w:style>
<w:style w:type="paragraph" w:styleId="Heading1"><w:name w:val="heading 1"/><w:basedOn w:val="Normal"/><w:next w:val="Normal"/><w:qFormat/><w:pPr><w:keepNext/></w:pPr><w:rPr><w:b/><w:sz w:val="40"/></w:rPr></w:style>
<w:style w:type="paragraph" w:styleId="Heading2"><w:name w:val="heading 2"/><w:basedOn w:val="Normal"/><w:next w:val="Normal"/><w:qFormat/><w:pPr><w:keepNext/></w:pPr><w:rPr><w:b/><w:sz w:val="32"/></w:rPr></w:style>
<w:style w:type="paragraph" w:styleId="Heading3"><w:name w:val="heading 3"/><w:basedOn w:val="Normal"/><w:next w:val="Normal"/><w:qFormat/><w:pPr><w:keepNext/></w:pPr><w:rPr><w:b/><w:sz w:val="28"/></w:rPr></w:style>
<w:style w:type="paragraph" w:styleId="Heading4"><w:name w:val="heading 4"/><w:basedOn w:val="Normal"/><w:next w:val="Normal"/><w:qFormat/><w:rPr><w:b/><w:sz w:val="24"/></w:rPr></w:style>
<w:style w:type="paragraph" w:styleId="ListParagraph"><w:name w:val="List Paragraph"/><w:basedOn w:val="Normal"/><w:qFormat/></w:style>
<w:style w:type="paragraph" w:styleId="Quote"><w:name w:val="Quote"/><w:basedOn w:val="Normal"/><w:qFormat/><w:rPr><w:i/><w:color w:val="666666"/></w:rPr></w:style>
<w:style w:type="paragraph" w:styleId="CodeBlock"><w:name w:val="Code Block"/><w:basedOn w:val="Normal"/><w:qFormat/><w:rPr><w:rFonts w:ascii="Consolas" w:hAnsi="Consolas"/><w:sz w:val="20"/></w:rPr></w:style>
</w:styles>"""

    private fun xmlEscape(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
