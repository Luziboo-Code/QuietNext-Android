package com.quietnext.android.ui

import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange

enum class MdCommand {
    H1, H2, H3,
    BOLD, ITALIC, UNDERLINE, STRIKE, HIGHLIGHT, CODE,
    QUOTE, BULLET, NUMBERED, TODO,
    CODE_BLOCK, TABLE, DIVIDER, MATH_BLOCK, CALLOUT,
}

object MarkdownEditorOps {
    private val anyBlockPrefix = Regex("^(>\\s*|[-*+]\\s+(\\[[ xX]]\\s+)?|\\d+[.)]\\s+)")
    private val quoteExisting = Regex("^\\s*>\\s?")
    private val bulletExisting = Regex("^\\s*[-*+]\\s+(?!\\[[ xX]])")
    private val numberedExisting = Regex("^\\s*\\d+[.)]\\s+")
    private val todoExisting = Regex("^\\s*[-*+]\\s+\\[[ xX]]\\s+")
    private val headingExisting = Regex("^#{1,6}\\s+")

    fun applyCommand(value: TextFieldValue, command: MdCommand): TextFieldValue = when (command) {
        MdCommand.H1 -> toggleHeading(value, 1)
        MdCommand.H2 -> toggleHeading(value, 2)
        MdCommand.H3 -> toggleHeading(value, 3)
        MdCommand.BOLD -> wrap(value, "**", "**", "加粗文本")
        MdCommand.ITALIC -> wrap(value, "*", "*", "斜体文本")
        MdCommand.UNDERLINE -> wrap(value, "<u>", "</u>", "下划线文本")
        MdCommand.STRIKE -> wrap(value, "~~", "~~", "删除文本")
        MdCommand.HIGHLIGHT -> wrap(value, "==", "==", "高亮文本")
        MdCommand.CODE -> wrap(value, "`", "`", "code")
        MdCommand.QUOTE -> toggleLinePrefix(value, "> ", quoteExisting)
        MdCommand.BULLET -> toggleLinePrefix(value, "- ", bulletExisting)
        MdCommand.NUMBERED -> toggleLinePrefix(value, "1. ", numberedExisting)
        MdCommand.TODO -> toggleLinePrefix(value, "- [ ] ", todoExisting)
        MdCommand.CODE_BLOCK -> {
            val (start, end) = orderedSelection(value)
            val text = value.text
            val selected = if (end > start) text.substring(start, end) else "code"
            val prefix = if (start > 0 && text[start - 1] != '\n') "\n" else ""
            val suffix = if (end < text.length && text[end] != '\n') "\n" else ""
            insert(value, "$prefix```\n$selected\n```$suffix", selected)
        }
        MdCommand.TABLE -> insertBlock(value, "| 列 1 | 列 2 | 列 3 |\n| --- | --- | --- |\n| 内容 | 内容 | 内容 |\n", "列 1")
        MdCommand.DIVIDER -> insertBlock(value, "---\n", null)
        MdCommand.MATH_BLOCK -> insertBlock(value, "$$\nE = mc^2\n$$\n", "E = mc^2")
        MdCommand.CALLOUT -> insertBlock(value, "> [!NOTE] 提示\n> 在这里输入提示内容\n", "在这里输入提示内容")
    }

    fun applyColor(value: TextFieldValue, colorHex: String): TextFieldValue {
        return wrap(value, "<span style=\"color:$colorHex\">", "</span>", "彩色文本")
    }

    fun wrap(value: TextFieldValue, prefix: String, suffix: String, placeholder: String): TextFieldValue {
        val text = value.text
        val (start, end) = orderedSelection(value)
        if (end > start) {
            val selected = text.substring(start, end)
            val alreadyWrapped = prefix.isNotEmpty() && selected.length >= prefix.length + suffix.length &&
                selected.startsWith(prefix) && selected.endsWith(suffix)
            return if (alreadyWrapped) {
                val inner = selected.removePrefix(prefix).removeSuffix(suffix)
                val newText = text.replaceRange(start, end, inner)
                TextFieldValue(newText, TextRange(start, start + inner.length))
            } else {
                val newText = text.replaceRange(start, end, prefix + selected + suffix)
                TextFieldValue(newText, TextRange(start + prefix.length, end + prefix.length))
            }
        }
        val newText = text.replaceRange(start, start, prefix + placeholder + suffix)
        return TextFieldValue(
            newText,
            TextRange(start + prefix.length, start + prefix.length + placeholder.length),
        )
    }

    fun insert(value: TextFieldValue, snippet: String, selectPlaceholder: String? = null): TextFieldValue {
        val text = value.text
        val (start, end) = orderedSelection(value)
        val newText = text.replaceRange(start, end, snippet)
        val newSelection = if (selectPlaceholder != null && snippet.contains(selectPlaceholder)) {
            val index = snippet.indexOf(selectPlaceholder)
            TextRange(start + index, start + index + selectPlaceholder.length)
        } else {
            TextRange(start + snippet.length)
        }
        return TextFieldValue(newText, newSelection)
    }

    fun insertBlock(value: TextFieldValue, block: String, selectPlaceholder: String? = null): TextFieldValue {
        val text = value.text
        val (start, end) = orderedSelection(value)
        var snippet = block
        val atLineStart = start == 0 || text[start - 1] == '\n'
        if (atLineStart && snippet.startsWith("\n")) snippet = snippet.removePrefix("\n")
        if (end == text.length && !snippet.endsWith("\n")) snippet += "\n"
        val newText = text.replaceRange(start, end, snippet)
        val selection = if (selectPlaceholder != null && snippet.contains(selectPlaceholder)) {
            val index = snippet.indexOf(selectPlaceholder)
            TextRange(start + index, start + index + selectPlaceholder.length)
        } else {
            TextRange(start + snippet.length)
        }
        return TextFieldValue(newText, selection)
    }

    fun toggleHeading(value: TextFieldValue, level: Int): TextFieldValue {
        val text = value.text
        val cursor = value.selection.max.coerceIn(0, text.length)
        val lineStart = lineStartAt(text, cursor)
        val lineEnd = lineEndAt(text, cursor)
        val line = text.substring(lineStart, lineEnd)
        val currentLevel = Regex("^(#{1,6})\\s+").find(line)?.groupValues?.get(1)?.length
        val content = line.replaceFirst(headingExisting, "")
        val newLine = if (currentLevel == level) content else "#".repeat(level) + " " + content
        val newText = text.replaceRange(lineStart, lineEnd, newLine)
        val newCursor = (cursor + newLine.length - line.length).coerceIn(lineStart, lineStart + newLine.length)
        return TextFieldValue(newText, TextRange(newCursor))
    }

    fun toggleLinePrefix(value: TextFieldValue, prefix: String, existingRegex: Regex): TextFieldValue {
        val text = value.text
        val (selStart, selEnd) = orderedSelection(value)
        val blockStart = lineStartAt(text, selStart)
        val effectiveEnd = if (selEnd > selStart && selEnd > 0 && text[selEnd - 1] == '\n') selEnd - 1 else selEnd
        val blockEnd = lineEndAt(text, effectiveEnd.coerceIn(0, text.length))
        val block = text.substring(blockStart, blockEnd)
        val lines = block.split("\n")
        val nonBlankLines = lines.filter { it.isNotBlank() }
        val allMatch = nonBlankLines.isNotEmpty() && nonBlankLines.all { existingRegex.containsMatchIn(it) }
        val newLines = lines.map { line ->
            if (line.isBlank()) return@map line
            val indent = line.takeWhile { it == ' ' || it == '\t' }
            val rest = line.drop(indent.length)
            if (allMatch) {
                indent + rest.replaceFirst(existingRegex, "")
            } else {
                val cleaned = rest.replaceFirst(anyBlockPrefix, "")
                indent + prefix + cleaned
            }
        }
        val newBlock = newLines.joinToString("\n")
        if (newBlock == block) return value
        val newText = text.replaceRange(blockStart, blockEnd, newBlock)
        val delta = newBlock.length - block.length
        val newCursor = (value.selection.max + delta).coerceIn(blockStart, (blockStart + newBlock.length).coerceAtMost(newText.length))
        return TextFieldValue(newText, TextRange(newCursor))
    }

    fun lineStartOffset(text: String, lineIndex: Int): Int {
        if (lineIndex <= 0) return 0
        var line = 0
        var index = 0
        while (index < text.length && line < lineIndex) {
            if (text[index] == '\n') line++
            index++
        }
        return index.coerceAtMost(text.length)
    }

    private fun lineStartAt(text: String, position: Int): Int {
        if (position <= 0) return 0
        val index = text.lastIndexOf('\n', position - 1)
        return if (index < 0) 0 else index + 1
    }

    private fun lineEndAt(text: String, position: Int): Int {
        if (position >= text.length) return text.length
        val index = text.indexOf('\n', position)
        return if (index < 0) text.length else index
    }

    private fun orderedSelection(value: TextFieldValue): Pair<Int, Int> {
        val start = minOf(value.selection.start, value.selection.end).coerceIn(0, value.text.length)
        val end = maxOf(value.selection.start, value.selection.end).coerceIn(0, value.text.length)
        return start to end
    }
}
