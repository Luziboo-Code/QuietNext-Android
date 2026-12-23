package com.quietnext.android.data

object ImportUtils {
    fun baseName(fileName: String): String {
        val name = fileName.substringAfterLast('/').substringAfterLast('\\')
        return name.substringBeforeLast('.').ifBlank { name }
    }

    fun extensionOf(fileName: String, mime: String = ""): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        if (ext.isNotBlank()) return ext
        return when {
            mime.startsWith("text/markdown") -> "md"
            mime.startsWith("text/html") -> "html"
            mime.startsWith("text/") -> "txt"
            mime == "application/json" -> "json"
            mime == "application/pdf" -> "pdf"
            mime.startsWith("image/") -> "img"
            else -> ""
        }
    }

    /** Returns the title and Markdown content after removing the first H1 when present. */
    fun markdownTitleAndBody(fileName: String, raw: String): Pair<String, String> {
        val text = raw.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
        val lines = text.split("\n")
        val h1Index = lines.indexOfFirst { it.matches(Regex("^#\\s+.+$")) }
        if (h1Index >= 0) {
            val title = lines[h1Index].removePrefix("#").trim()
            val body = (lines.take(h1Index) + lines.drop(h1Index + 1)).joinToString("\n").trim()
            return title.ifBlank { baseName(fileName) } to body
        }
        return baseName(fileName) to text.trim()
    }

    fun htmlToMarkdown(html: String): String {
        var text = html
        text = text.replace(Regex("(?is)<(script|style|head|noscript)[^>]*>.*?</\\1>"), "")
        text = text.replace(Regex("(?s)<!--.*?-->"), "")
        text = text.replace(Regex("(?is)<pre[^>]*>(.*?)</pre>")) { match ->
            val code = match.groupValues[1]
                .replace(Regex("(?i)<br\\s*/?>"), "\n")
                .replace(Regex("<[^>]+>"), "")
                .let(::decodeEntities)
                .trim()
            "\n```\n$code\n```\n"
        }
        text = text.replace(Regex("(?is)<h([1-6])[^>]*>(.*?)</h\\1>")) { match ->
            val level = match.groupValues[1].toInt()
            val body = match.groupValues[2].replace(Regex("<[^>]+>"), "").let(::decodeEntities).trim()
            "\n" + "#".repeat(level) + " " + body + "\n\n"
        }
        text = text.replace(Regex("(?is)<(strong|b)[^>]*>(.*?)</\\1>")) { match ->
            "**" + match.groupValues[2].replace(Regex("<[^>]+>"), "") + "**"
        }
        text = text.replace(Regex("(?is)<(em|i)[^>]*>(.*?)</\\1>")) { match ->
            "*" + match.groupValues[2].replace(Regex("<[^>]+>"), "") + "*"
        }
        text = text.replace(Regex("(?is)<code[^>]*>(.*?)</code>")) { match ->
            "`" + match.groupValues[1].replace(Regex("<[^>]+>"), "").let(::decodeEntities) + "`"
        }
        text = text.replace(Regex("(?is)<a[^>]*href=[\"']([^\"']+)[\"'][^>]*>(.*?)</a>")) { match ->
            "[" + match.groupValues[2].replace(Regex("<[^>]+>"), "").let(::decodeEntities) + "](" + match.groupValues[1] + ")"
        }
        text = text.replace(Regex("(?is)<img[^>]*alt=[\"']([^\"']*)[\"'][^>]*src=[\"']([^\"']+)[\"'][^>]*/?>")) { match ->
            "![${match.groupValues[1]}](${match.groupValues[2]})"
        }
        text = text.replace(Regex("(?is)<img[^>]*src=[\"']([^\"']+)[\"'][^>]*/?>")) { match ->
            "![](${match.groupValues[1]})"
        }
        text = text.replace(Regex("(?i)<li[^>]*>"), "\n- ")
        text = text.replace(Regex("(?i)</li>"), "\n")
        text = text.replace(Regex("(?i)<br\\s*/?>"), "\n")
        text = text.replace(Regex("(?i)</(p|div|tr|table|ul|ol|blockquote)>"), "\n\n")
        text = text.replace(Regex("(?i)<blockquote[^>]*>"), "\n> ")
        text = text.replace(Regex("(?i)</t[dh]>"), " | ")
        text = text.replace(Regex("(?is)<[^>]+>"), "")
        text = decodeEntities(text)
        text = text.replace(Regex("[\\t ]+\\n"), "\n")
        text = text.replace(Regex("\\n{3,}"), "\n\n")
        text = text.replace(Regex("[\\u00A0]"), " ")
        return text.trim()
    }

    private fun decodeEntities(text: String): String {
        return text
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&mdash;", "—")
            .replace("&ndash;", "–")
            .replace("&hellip;", "…")
            .replace("&copy;", "©")
            .replace(Regex("&#(\\d+);")) { match ->
                match.groupValues[1].toIntOrNull()?.let { code -> String(Character.toChars(code)) } ?: match.value
            }
            .replace(Regex("&#x([0-9a-fA-F]+);")) { match ->
                match.groupValues[1].toIntOrNull(16)?.let { code -> String(Character.toChars(code)) } ?: match.value
            }
    }
}
