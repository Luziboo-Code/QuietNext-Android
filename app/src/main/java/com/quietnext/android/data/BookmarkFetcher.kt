package com.quietnext.android.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

data class BookmarkInfo(
    val url: String,
    val title: String,
    val description: String,
)

object BookmarkFetcher {
    suspend fun fetch(rawUrl: String): BookmarkInfo = withContext(Dispatchers.IO) {
        val normalized = normalizeUrl(rawUrl)
        val connection = (URL(normalized).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 15_000
            instanceFollowRedirects = true
            useCaches = false
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) QuietNext/1.0")
            setRequestProperty("Accept", "text/html,application/xhtml+xml")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                return@withContext BookmarkInfo(normalized, fallbackTitle(normalized), "")
            }
            val bytes = connection.inputStream.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var total = 0
                while (total < MAX_HTML_BYTES) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    val allow = minOf(read, MAX_HTML_BYTES - total)
                    output.write(buffer, 0, allow)
                    total += allow
                    if (allow < read) break
                }
                output.toByteArray()
            }
            var html = bytes.toString(Charsets.UTF_8)
            val charsetMatch = Regex("(?i)charset=([a-zA-Z0-9_\\-]+)").find(connection.contentType.orEmpty())
            if (charsetMatch != null) {
                val charsetName = charsetMatch.groupValues[1]
                runCatching { html = bytes.toString(java.nio.charset.Charset.forName(charsetName)) }
            }
            val title = extractTitle(html).ifBlank { fallbackTitle(normalized) }
            val description = extractDescription(html)
            BookmarkInfo(normalized, title, description)
        } finally {
            connection.disconnect()
        }
    }

    private fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        require(trimmed.isNotEmpty()) { "网址不能为空" }
        val withScheme = when {
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
            else -> "https://$trimmed"
        }
        val url = URL(withScheme)
        require(url.protocol == "http" || url.protocol == "https") { "只支持 http 或 https 网址" }
        return url.toString()
    }

    private fun fallbackTitle(url: String): String {
        return runCatching { URL(url).host.removePrefix("www.") }.getOrDefault(url)
    }

    private fun extractTitle(html: String): String {
        val match = Regex("(?is)<title[^>]*>(.*?)</title>").find(html) ?: return ""
        return cleanText(match.groupValues[1]).take(200)
    }

    private fun extractDescription(html: String): String {
        val patterns = listOf(
            Regex("(?is)<meta[^>]+(?:name|property)=[\"'](?:description|og:description)[\"'][^>]*content=[\"']([^\"']*)[\"']"),
            Regex("(?is)<meta[^>]+content=[\"']([^\"']*)[\"'][^>]*(?:name|property)=[\"'](?:description|og:description)[\"']"),
            Regex("(?is)<meta[^>]+(?:name|property)=[\"']twitter:description[\"'][^>]*content=[\"']([^\"']*)[\"']"),
        )
        for (pattern in patterns) {
            val match = pattern.find(html) ?: continue
            val value = cleanText(match.groupValues[1])
            if (value.isNotBlank()) return value.take(360)
        }
        return ""
    }

    private fun cleanText(raw: String): String {
        return raw
            .replace(Regex("(?is)<[^>]+>"), " ")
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
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private const val MAX_HTML_BYTES = 512 * 1024
}
