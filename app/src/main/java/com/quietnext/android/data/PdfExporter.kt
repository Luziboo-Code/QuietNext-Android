package com.quietnext.android.data

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.ByteArrayOutputStream

object PdfExporter {
    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 48f
    private const val TEXT = 0xFF1F2329.toInt()
    private const val SECONDARY = 0xFF646A73.toInt()
    private const val CODE_BG = 0xFFF5F6F7.toInt()
    private const val BORDER = 0xFFDEE0E3.toInt()

    fun export(title: String, markdown: String): ByteArray {
        val document = PdfDocument()
        val writer = Writer(document)
        try {
            writer.startPage()
            writer.drawTitle(title.ifBlank { "未命名文档" })
            val blocks = MarkdownParser.parseBlocks(markdown)
            for (block in blocks) {
                when (block) {
                    is MdBlock.Heading -> writer.drawHeading(block.level, MarkdownParser.inlinePlain(block.text))
                    is MdBlock.Paragraph -> writer.drawParagraph(MarkdownParser.inlinePlain(block.text))
                    is MdBlock.ListItem -> writer.drawListItem(block)
                    is MdBlock.Quote -> writer.drawQuote(block.lines.map { MarkdownParser.inlinePlain(it) })
                    is MdBlock.Callout -> writer.drawCallout(block.kind, block.title, block.lines.map { MarkdownParser.inlinePlain(it) })
                    is MdBlock.Code -> writer.drawCode(block.code)
                    MdBlock.Divider -> writer.drawDivider()
                    is MdBlock.Image -> writer.drawParagraph("[图片：${block.alt.ifBlank { block.source }}]")
                    is MdBlock.Table -> writer.drawTable(block.headers, block.rows)
                    is MdBlock.Math -> writer.drawMath(block.formula)
                }
            }
            writer.finish()
            val output = ByteArrayOutputStream()
            document.writeTo(output)
            return output.toByteArray()
        } finally {
            document.close()
        }
    }

    private class Writer(private val document: PdfDocument) {
        private var pageNumber = 0
        private var page: PdfDocument.Page? = null
        private var canvas: Canvas? = null
        private var y = MARGIN
        private val contentWidth = PAGE_WIDTH - MARGIN * 2
        private val pageBottom = PAGE_HEIGHT - MARGIN

        private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT; textSize = 11.5f; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        private val smallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = SECONDARY; textSize = 9f
        }
        private val codePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT; textSize = 9.5f; typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        private val mathPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT; textSize = 12f; typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
        }
        private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = BORDER; strokeWidth = 1f }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

        fun startPage() {
            pageNumber++
            val info = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            val newPage = document.startPage(info)
            page = newPage
            canvas = newPage.canvas
            y = MARGIN
            drawHeaderFooter()
        }

        private fun drawHeaderFooter() {
            val c = canvas ?: return
            smallPaint.color = Color.GRAY
            c.drawText("QuietNext", MARGIN, 28f, smallPaint)
            c.drawLine(MARGIN, 34f, PAGE_WIDTH - MARGIN, 34f, linePaint)
            c.drawText(pageNumber.toString(), PAGE_WIDTH - MARGIN - 12f, PAGE_HEIGHT - 22f, smallPaint)
            smallPaint.color = SECONDARY
        }

        private fun ensureSpace(height: Float) {
            if (y + height > pageBottom) {
                finishPage()
                startPage()
            }
        }

        private fun finishPage() {
            page?.let { document.finishPage(it) }
            page = null
            canvas = null
        }

        fun finish() {
            finishPage()
        }

        fun drawTitle(text: String) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = TEXT; textSize = 24f; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            y += 18f
            drawWrapped(text, paint, MARGIN, contentWidth, 32f, 14f)
        }

        fun drawHeading(level: Int, text: String) {
            val size = when (level) { 1 -> 19f; 2 -> 16f; 3 -> 14f; else -> 12.5f }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = TEXT; textSize = size; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            y += if (level <= 2) 16f else 10f
            drawWrapped(text, paint, MARGIN, contentWidth, size * 1.35f, 8f)
        }

        fun drawParagraph(text: String) {
            if (text.isBlank()) return
            drawWrapped(text, bodyPaint, MARGIN, contentWidth, 17.5f, 10f)
        }

        fun drawListItem(item: MdBlock.ListItem) {
            val indent = MARGIN + item.indent * 16f + 4f
            val prefix = when {
                item.checked != null -> if (item.checked) "☑ " else "☐ "
                item.ordered -> "${item.marker}. "
                else -> "• "
            }
            val lines = wrapText(prefix + MarkdownParser.inlinePlain(item.text), bodyPaint, contentWidth - (indent - MARGIN))
            ensureSpace(lines.size * 17.5f + 4f)
            val c = canvas ?: return
            var cursorY = y + 13f
            for (line in lines) {
                c.drawText(line, indent, cursorY, bodyPaint)
                cursorY += 17.5f
            }
            y = cursorY - 13f + 4f
        }

        fun drawQuote(lines: List<String>) {
            val text = lines.joinToString("\n") { MarkdownParser.inlinePlain(it) }
            if (text.isBlank()) return
            val statementLines = wrapText(text, bodyPaint, contentWidth - 24f)
            val height = statementLines.size * 17.5f + 8f
            ensureSpace(height + 6f)
            val c = canvas ?: return
            fillPaint.color = BORDER
            c.drawRect(MARGIN + 4f, y, MARGIN + 7f, y + height, fillPaint)
            var cursorY = y + 14f
            for (line in statementLines) {
                c.drawText(line, MARGIN + 18f, cursorY, bodyPaint)
                cursorY += 17.5f
            }
            y += height + 8f
        }

        fun drawCallout(kind: String, title: String, lines: List<String>) {
            val bg = when (kind.uppercase()) {
                "TIP" -> 0xFFEAF7E7.toInt()
                "WARNING" -> 0xFFFFF3E5.toInt()
                "CAUTION", "DANGER" -> 0xFFFEE3E2.toInt()
                else -> 0xFFF0F5FE.toInt()
            }
            val heading = title.ifBlank { kind }
            val text = lines.joinToString("\n") { MarkdownParser.inlinePlain(it) }
            val bodyLines = if (text.isBlank()) emptyList() else wrapText(text, bodyPaint, contentWidth - 24f)
            val height = 22f + 16f + bodyLines.size * 17.5f
            ensureSpace(height + 8f)
            val c = canvas ?: return
            fillPaint.color = bg
            c.drawRoundRect(RectF(MARGIN, y, MARGIN + contentWidth, y + height), 8f, 8f, fillPaint)
            val bold = Paint(bodyPaint).apply { typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) }
            c.drawText(heading, MARGIN + 12f, y + 16f, bold)
            var cursorY = y + 36f
            for (line in bodyLines) {
                c.drawText(line, MARGIN + 12f, cursorY, bodyPaint)
                cursorY += 17.5f
            }
            y += height + 12f
        }

        fun drawCode(code: String) {
            val lines = code.split("\n").flatMap { wrapText(it.ifEmpty { " " }, codePaint, contentWidth - 20f) }
            val height = lines.size * 14f + 16f
            ensureSpace(height + 8f)
            val c = canvas ?: return
            fillPaint.color = CODE_BG
            c.drawRoundRect(RectF(MARGIN, y, MARGIN + contentWidth, y + height), 6f, 6f, fillPaint)
            var cursorY = y + 17f
            for (line in lines) {
                c.drawText(line, MARGIN + 10f, cursorY, codePaint)
                cursorY += 14f
            }
            y += height + 10f
        }

        fun drawDivider() {
            ensureSpace(14f)
            canvas?.drawLine(MARGIN, y + 6f, PAGE_WIDTH - MARGIN, y + 6f, linePaint)
            y += 16f
        }

        fun drawMath(formula: String) {
            val lines = wrapText(formula, mathPaint, contentWidth - 20f)
            ensureSpace(lines.size * 18f + 10f)
            val c = canvas ?: return
            var cursorY = y + 14f
            for (line in lines) {
                c.drawText(line, MARGIN + 12f, cursorY, mathPaint)
                cursorY += 18f
            }
            y += lines.size * 18f + 12f
        }

        fun drawTable(headers: List<String>, rows: List<List<String>>) {
            val columnCount = maxOf(headers.size, rows.maxOfOrNull { it.size } ?: 0, 1)
            val cellWidth = contentWidth / columnCount
            val cellPadding = 4f
            val cellPaint = Paint(bodyPaint).apply { textSize = 10f }
            val headerPaint = Paint(cellPaint).apply { typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD); color = TEXT }
            val allRows = listOf(headers) + rows
            for ((rowIndex, row) in allRows.withIndex()) {
                val cells = (0 until columnCount).map { index ->
                    wrapText(MarkdownParser.inlinePlain(row.getOrElse(index) { "" }), if (rowIndex == 0) headerPaint else cellPaint, cellWidth - cellPadding * 2)
                }
                val lineCount = cells.maxOfOrNull { it.size } ?: 1
                val rowHeight = maxOf(20f, lineCount * 14f + cellPadding * 2)
                ensureSpace(rowHeight + 2f)
                val c = canvas ?: return
                val top = y
                if (rowIndex == 0) {
                    fillPaint.color = 0xFFF2F3F5.toInt()
                    c.drawRect(MARGIN, top, MARGIN + contentWidth, top + rowHeight, fillPaint)
                }
                for (col in 0 until columnCount) {
                    val left = MARGIN + col * cellWidth
                    c.drawRect(left, top, left + cellWidth, top + rowHeight, linePaint)
                    var textY = top + 14f
                    for (line in cells[col]) {
                        c.drawText(line, left + cellPadding, textY, if (rowIndex == 0) headerPaint else cellPaint)
                        textY += 14f
                    }
                }
                y += rowHeight
            }
            y += 8f
        }

        private fun drawWrapped(text: String, paint: Paint, x: Float, width: Float, lineHeight: Float, spacingAfter: Float) {
            val lines = wrapText(text, paint, width)
            ensureSpace(lines.size * lineHeight + 4f)
            val c = canvas ?: return
            var cursorY = y + paint.textSize
            for (line in lines) {
                c.drawText(line, x, cursorY, paint)
                cursorY += lineHeight
            }
            y += lines.size * lineHeight + spacingAfter
        }

        private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
            val result = mutableListOf<String>()
            val paragraphs = text.replace("\r", "").split('\n')
            for (paragraph in paragraphs) {
                if (paragraph.isEmpty()) {
                    result.add("")
                    continue
                }
                var remaining = paragraph
                while (remaining.isNotEmpty()) {
                    val count = paint.breakText(remaining, true, maxWidth.coerceAtLeast(20f), null)
                    if (count <= 0) {
                        result.add(remaining)
                        break
                    }
                    if (count >= remaining.length) {
                        result.add(remaining)
                        break
                    }
                    var split = count
                    val spaceIndex = remaining.lastIndexOf(' ', split)
                    if (spaceIndex > split / 2) split = spaceIndex
                    result.add(remaining.substring(0, split).trimEnd())
                    remaining = remaining.substring(split).trimStart()
                }
            }
            return result
        }
    }
}
