package com.quietnext.android.ui

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownEditingTest {
    @Test
    fun wrapsSelectedTextAndTogglesOff() {
        val value = TextFieldValue("hello world", TextRange(6, 11))
        val bold = MarkdownEditorOps.applyCommand(value, MdCommand.BOLD)
        assertEquals("hello **world**", bold.text)
        assertEquals(TextRange(8, 13), bold.selection)

        val unwrapped = MarkdownEditorOps.applyCommand(TextFieldValue(bold.text, TextRange(6, 19)), MdCommand.STRIKE)
        assertTrue(unwrapped.text.contains("world"))
        val toggleBack = MarkdownEditorOps.wrap(TextFieldValue("**world**", TextRange(0, 9)), "**", "**", "text")
        assertEquals("world", toggleBack.text)
    }

    @Test
    fun insertsPlaceholderWhenNoSelection() {
        val value = TextFieldValue("", TextRange(0))
        val result = MarkdownEditorOps.applyCommand(value, MdCommand.BOLD)
        assertEquals("**加粗文本**", result.text)
        assertEquals(TextRange(2, 6), result.selection)
    }

    @Test
    fun togglesHeadingsAndPrefixes() {
        val heading = MarkdownEditorOps.applyCommand(TextFieldValue("Title", TextRange(2)), MdCommand.H2)
        assertEquals("## Title", heading.text)
        val cleared = MarkdownEditorOps.applyCommand(heading, MdCommand.H2)
        assertEquals("Title", cleared.text)

        val todo = MarkdownEditorOps.applyCommand(TextFieldValue("Task", TextRange(1)), MdCommand.TODO)
        assertEquals("- [ ] Task", todo.text)
        val undone = MarkdownEditorOps.applyCommand(todo, MdCommand.TODO)
        assertEquals("Task", undone.text)

        val quote = MarkdownEditorOps.applyCommand(todo, MdCommand.QUOTE)
        assertEquals("> Task", quote.text)
    }

    @Test
    fun insertsBlocksAndFindsLineOffsets() {
        val value = TextFieldValue("line1\nline2", TextRange(6))
        val table = MarkdownEditorOps.applyCommand(value, MdCommand.TABLE)
        assertTrue(table.text.contains("| 列 1 | 列 2 | 列 3 |"))
        assertTrue(table.text.contains("| --- | --- | --- |"))

        val callout = MarkdownEditorOps.applyCommand(TextFieldValue("", TextRange(0)), MdCommand.CALLOUT)
        assertTrue(callout.text.startsWith("> [!NOTE]"))
        assertEquals(2, MarkdownEditorOps.lineStartOffset("a\nb\nc", 1))
        assertEquals(4, MarkdownEditorOps.lineStartOffset("a\nb\nc", 2))
    }
}
