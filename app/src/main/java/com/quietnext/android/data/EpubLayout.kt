package com.quietnext.android.data

data class EpubPage(
    val chapter: Int,
    val start: Int,
    val blocks: List<EpubBlock>,
)

object EpubLayout {
    private fun units(text: String): Double = text.sumOf { ch ->
        if (ch.code >= 0x2E80) 1.0 else 0.55
    }

    private fun lines(text: String, fontSize: Float, width: Float): Int {
        val perLine = ((width - 24f) / fontSize).coerceAtLeast(1.0f).toDouble()
        if (text.isEmpty()) return 0
        return kotlin.math.ceil(units(text) / perLine).toInt().coerceAtLeast(1)
    }

    private fun blockHeight(
        block: EpubBlock,
        fontSize: Float,
        lineHeight: Float,
        paraGap: Float,
        width: Float,
    ): Float {
        val base = fontSize * lineHeight
        return when (block) {
            is EpubBlock.Heading -> {
                val scale = when (block.level) {
                    1 -> 1.55f
                    2 -> 1.35f
                    3 -> 1.18f
                    else -> 1.08f
                }
                val size = fontSize * scale
                val lineH = size * 1.35f
                lineH * lines(block.text, size, width) + paraGap * fontSize * 0.8f
            }
            is EpubBlock.Paragraph -> base * lines(block.text, fontSize, width) + paraGap * fontSize
            is EpubBlock.Quote -> base * lines(block.text, fontSize, width) + paraGap * fontSize + 8f
            is EpubBlock.ListItem -> base * lines("· ${block.text}", fontSize, width) + paraGap * fontSize * 0.65f
            is EpubBlock.Code -> (fontSize * 0.86f * 1.45f) * lines(block.text, fontSize * 0.86f, width) + paraGap * fontSize
            is EpubBlock.Image -> fontSize * 2.4f + paraGap * fontSize
            EpubBlock.Divider -> 20f + paraGap * fontSize
        }
    }

    fun paginate(
        book: EpubBook,
        fontSize: Float,
        lineHeight: Float,
        paraGap: Float,
        pageWidth: Float,
        pageHeight: Float,
    ): List<EpubPage> {
        val pages = mutableListOf<EpubPage>()
        val usableWidth = pageWidth.coerceAtLeast(140f)
        val usableHeight = pageHeight.coerceAtLeast(140f)
        if (book.chapters.isEmpty()) return listOf(EpubPage(0, 0, listOf(EpubBlock.Paragraph("（空书）"))))
        book.chapters.forEachIndexed { ci, chapter ->
            if (chapter.blocks.isEmpty()) {
                pages.add(EpubPage(ci, 0, listOf(EpubBlock.Paragraph(chapter.title))))
                return@forEachIndexed
            }
            var cur = mutableListOf<EpubBlock>()
            var curStart = 0
            var used = 0f
            chapter.blocks.forEachIndexed { bi, block ->
                val height = blockHeight(block, fontSize, lineHeight, paraGap, usableWidth)
                if (cur.isNotEmpty() && used + height > usableHeight) {
                    pages.add(EpubPage(ci, curStart, cur))
                    cur = mutableListOf()
                    curStart = bi
                    used = 0f
                }
                if (cur.isEmpty()) curStart = bi
                cur.add(block)
                used += height
                if (used > usableHeight && cur.size == 1) {
                    pages.add(EpubPage(ci, curStart, cur))
                    cur = mutableListOf()
                    curStart = bi + 1
                    used = 0f
                }
            }
            if (cur.isNotEmpty()) pages.add(EpubPage(ci, curStart, cur))
        }
        if (pages.isEmpty()) pages.add(EpubPage(0, 0, listOf(EpubBlock.Paragraph("（空书）"))))
        return pages
    }

    fun pageForProgress(pages: List<EpubPage>, chapter: Long, start: Long): Int {
        if (pages.isEmpty()) return 0
        val ch = chapter.toInt().coerceAtLeast(0)
        val st = start.toInt().coerceAtLeast(0)
        val exact = pages.indexOfLast { it.chapter == ch && it.start <= st }
        if (exact >= 0) return exact
        val firstChapter = pages.indexOfFirst { it.chapter == ch }
        if (firstChapter >= 0) return firstChapter
        return if (ch <= 0) 0 else pages.indexOfLast { it.chapter <= ch }.coerceAtLeast(0)
    }

    fun pageOfBlock(pages: List<EpubPage>, chapter: Int, start: Int): Int {
        val idx = pages.indexOfLast { it.chapter == chapter && it.start <= start }
        if (idx >= 0) return idx
        val first = pages.indexOfFirst { it.chapter == chapter }
        return if (first >= 0) first else pages.indexOfFirst { it.chapter >= chapter }.coerceAtLeast(0)
    }
}
