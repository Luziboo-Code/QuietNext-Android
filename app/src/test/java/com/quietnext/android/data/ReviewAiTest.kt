package com.quietnext.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewAiTest {
    @Test
    fun parsesPlainFencedAndChoiceCards() {
        val all = listOf("front", "cloze", "single", "multi", "judge")
        val plain = ReviewAi.parse("""{"cards":[{"front":"问题","back":"答案","explain":"解析"}]}""", 5, all)
        assertEquals(1, plain.size)
        assertEquals("问题", plain[0].front)
        assertEquals("答案", plain[0].back)
        assertEquals("解析", plain[0].explain)
        assertEquals("front", plain[0].kind)

        val fenced = ReviewAi.parse(
            "```json\n{\"cards\":[{\"content\":\"问题\\n\\n---div---\\n\\n答案\"}]}\n```",
            5,
            all,
        )
        assertEquals("问题", fenced[0].front)
        assertEquals("答案", fenced[0].back)

        val choices = ReviewAi.parse(
            """{"cards":[{"kind":"single","front":"1+1","options":["2","3","4","5"],"correct":[0]},{"kind":"cloze","front":"没有空格","back":"x"},{"kind":"multi","front":"选","options":["a","b","c"],"correct":[0,2]}]}""",
            5,
            all,
        )
        assertEquals(3, choices.size)
        assertEquals("single", choices[0].kind)
        assertEquals(listOf(0), choices[0].correct)
        assertEquals("2", choices[0].back)
        assertEquals("front", choices[1].kind)
        assertEquals("multi", choices[2].kind)
        assertEquals(listOf(0, 2), choices[2].correct)
        assertEquals("a、c", choices[2].back)
    }

    @Test
    fun respectsRequestedKindsAndDraftValidation() {
        val content = """{"cards":[{"kind":"single","front":"Q","options":["1","2"],"correct":[0]},{"kind":"cloze","front":"___","back":"x"},{"kind":"front","front":"","back":"a"}]}"""
        val onlyFront = ReviewAi.parse(content, 10, listOf("front"))
        assertEquals(2, onlyFront.size)
        assertTrue(onlyFront.all { it.kind == "front" })
        val invalidChoice = ReviewAi.parse(
            """{"cards":[{"kind":"single","front":"Q","options":["only"],"correct":[0]}]}""",
            10,
            listOf("single"),
        )
        assertEquals("front", invalidChoice.single().kind)
        assertEquals(1, ReviewAi.parse(content, 1, listOf("front", "cloze", "single")).size)

        val prompt = ReviewAi.systemPrompt(listOf("single", "judge"), 7)
        assertTrue(prompt.contains("single, judge"))
        assertTrue(prompt.contains("不超过 7"))
    }
}
