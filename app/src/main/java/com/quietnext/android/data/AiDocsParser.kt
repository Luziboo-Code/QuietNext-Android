package com.quietnext.android.data

import org.json.JSONArray
import org.json.JSONObject

object AiDocsParser {
    fun docsInReply(text: String): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        for (block in balancedBlocks(text, '{', '}')) {
            val obj = runCatching { JSONObject(block) }.getOrNull() ?: continue
            val array = obj.optJSONArray("docs") ?: continue
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val title = item.optString("title").trim()
                val content = item.optString("content")
                if (title.isNotEmpty() && content.trim().isNotEmpty()) out.add(title to content.trim())
            }
            if (out.isNotEmpty()) return out
        }
        return out
    }

    private fun normalizeHeading(s: String): String {
        var t = s.trim()
        var idx = 0
        var count = 0
        var i = 0
        while (i < t.length && count < 2) {
            val c = t[i]
            if (c.isDigit() || c in "一二三四五六七八九十") {
                count++
                idx = i + 1
                i++
            } else {
                break
            }
        }
        if (count > 0) {
            val rest = t.substring(idx).trimStart('.', '、', ')', '）', ' ')
            if (rest.isNotEmpty() && rest.length < t.length) t = rest
        }
        return t.trim { it == '#' || it == '*' || it == ' ' || it == '\t' || it == ':' || it == '：' || it in "　、“”‘’《》" }
    }

    fun sectionsInReply(text: String, titles: List<String>): List<Pair<String, String>> {
        val normTitles = titles.map { it to normalizeHeading(it) }
        fun findTitle(line: String): String? {
            val t = line.trim()
            if (t.isEmpty()) return null
            val head = normalizeHeading(t)
            if (head.isEmpty()) return null
            normTitles.firstOrNull { it.second.isNotEmpty() && it.second == head }?.let { return it.first }
            val hashes = t.takeWhile { it == '#' }.length
            if (hashes > 0) {
                normTitles.firstOrNull { it.second.isNotEmpty() && head.contains(it.second) }?.let { return it.first }
            }
            return null
        }
        val out = mutableListOf<Pair<String, String>>()
        var currentTitle: String? = null
        val body = mutableListOf<String>()
        fun flush() {
            val title = currentTitle ?: return
            val content = body.joinToString("\n").trim()
            if (content.isNotEmpty()) out.add(title to content)
            body.clear()
        }
        for (line in text.lines()) {
            val title = findTitle(line)
            if (title != null) {
                flush()
                currentTitle = title
                continue
            }
            if (currentTitle != null) body.add(line)
        }
        flush()
        return out
    }

    private fun balancedBlocks(text: String, open: Char, close: Char): List<String> {
        val out = mutableListOf<String>()
        var i = 0
        while (i < text.length) {
            if (text[i] != open) { i++; continue }
            var depth = 0
            var j = i
            while (j < text.length) {
                if (text[j] == open) depth++
                else if (text[j] == close) {
                    depth--
                    if (depth == 0) {
                        out.add(text.substring(i, j + 1))
                        break
                    }
                }
                j++
            }
            if (j < text.length) i = j + 1 else break
        }
        return out
    }
}
