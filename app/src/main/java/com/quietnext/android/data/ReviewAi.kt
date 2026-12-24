package com.quietnext.android.data

import org.json.JSONArray
import org.json.JSONObject

data class ReviewAiDraft(
    val front: String,
    val back: String,
    val kind: String,
    val options: List<String>,
    val correct: List<Int>,
    val source: String,
    val explain: String,
)

object ReviewAi {
    private val KINDS = listOf("front", "cloze", "single", "multi", "judge")

    fun systemPrompt(kinds: List<String>, count: Int): String {
        val allowed = kinds.filter { it in KINDS }.ifEmpty { KINDS }
        val kindsEn = allowed.joinToString(", ")
        return """
你是 QuietNext 的认知制卡引擎。把用户提供的笔记材料拆成适合间隔重复的原子题目。
规则：一题只考一个事实；题干短而明确；不要编造材料中没有的事实；材料不足时少出题。
题型只用这几种：$kindsEn。
- cloze：front 是一句含 ___ 的原文，back 是填进去的词。
- single：front 是题干，options 给 4 个选项，correct 是正确项下标（从 0 起，只有一个）。
- multi：同上，但 correct 有 2 个或以上下标。
- judge：front 是陈述句，options 固定为 ["正确","错误"]，correct 只有一个下标。
- front：front 是问题，back 是答案。
每道题都要带 explain（一两句解析）和 source（出自材料的哪篇文档标题）。
生成不超过 $count 道题，使用材料本身的语言。
只输出 JSON，不要 Markdown 代码块或解释：{"cards":[{"kind":"single","front":"…","options":["…","…"],"correct":[0],"back":"…","explain":"…","source":"文档标题"}]}
        """.trim()
    }

    fun sourceMaterial(docs: List<DocumentEntity>, maxChars: Int = 16_000): String {
        val sb = StringBuilder()
        for (doc in docs) {
            if (sb.length >= maxChars) break
            val body = if (doc.kind == DocKind.BOARD || doc.kind == DocKind.TABLE) "" else doc.content
            val block = "【${doc.title}】\n$body\n\n"
            val remain = maxChars - sb.length
            sb.append(if (block.length > remain) block.take(remain) else block)
        }
        return sb.toString().trim()
    }

    private fun clean(content: String): String {
        var text = content.trim()
        val fence = text.indexOf("```")
        if (fence >= 0) {
            val after = text.substring(fence + 3).trimStart()
            val stripped = after.removePrefix("json").removePrefix("JSON")
            val end = stripped.lastIndexOf("```")
            if (end >= 0) text = stripped.substring(0, end).trim()
        }
        val think = Regex("(?s)Thinking.*?</think>")
        text = think.replace(text, "")
        return text.trim()
    }

    fun parse(content: String, limit: Int, allowedKinds: List<String>): List<ReviewAiDraft> {
        val text = clean(content)
        val root: Any = runCatching { JSONObject(text) }.getOrNull()
            ?: runCatching { JSONArray(text) }.getOrNull()
            ?: runCatching {
                val start = text.indexOf('{')
                val end = text.lastIndexOf('}')
                if (start >= 0 && end > start) JSONObject(text.substring(start, end + 1)) else null
            }.getOrNull()
            ?: return emptyList()
        val cards = when (root) {
            is JSONObject -> root.optJSONArray("cards")
            is JSONArray -> root
            else -> null
        } ?: return emptyList()
        val allowed = allowedKinds.filter { it in KINDS }.ifEmpty { KINDS }
        val out = mutableListOf<ReviewAiDraft>()
        for (i in 0 until cards.length()) {
            if (out.size >= limit) break
            val card = cards.optJSONObject(i) ?: continue
            val rawKind = card.optString("kind", "front").lowercase()
            val asked = if (rawKind in KINDS) rawKind else "front"
            var kind = if (asked in allowed) asked else "front"
            val requestedChoice = asked in setOf("single", "multi", "judge")
            val optionsArray = card.optJSONArray("options")
            val options = mutableListOf<String>()
            if (optionsArray != null) {
                for (j in 0 until optionsArray.length()) {
                    optionsArray.optString(j).trim().takeIf { it.isNotEmpty() }?.let { options.add(it) }
                }
            }
            val correctArray = card.optJSONArray("correct")
            var correct = mutableListOf<Int>()
            if (correctArray != null) {
                for (j in 0 until correctArray.length()) correct.add(correctArray.optInt(j, -1))
            }
            var downgraded = false
            if (requestedChoice && (options.size < 2 || correct.isEmpty() || correct.any { it !in options.indices })) {
                downgraded = true
            }
            if (asked == "single" || asked == "judge") {
                correct = correct.take(1).toMutableList()
            }
            var front = card.optString("front").trim()
            var back = card.optString("back").trim()
            if ((front.isEmpty() || back.isEmpty()) && card.has("content")) {
                val c = card.optString("content")
                val idx = c.indexOf("---div---")
                if (idx >= 0) {
                    front = c.substring(0, idx).trim()
                    back = c.substring(idx + 9).trim()
                }
            }
            if (requestedChoice && back.isEmpty() && correct.isNotEmpty()) {
                back = correct.filter { it in options.indices }.joinToString("、") { options[it] }
            }
            if (downgraded) kind = "front"
            if (kind == "cloze" && !front.contains("___")) kind = "front"
            if (front.isEmpty() || back.isEmpty()) continue
            out.add(
                ReviewAiDraft(
                    front = front,
                    back = back,
                    kind = kind,
                    options = if (kind in setOf("single", "multi", "judge")) options else emptyList(),
                    correct = if (kind in setOf("single", "multi", "judge")) correct else emptyList(),
                    source = card.optString("source").trim().take(80),
                    explain = card.optString("explain").trim().take(600),
                ),
            )
        }
        return out
    }
}
