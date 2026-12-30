package com.quietnext.android.data

import org.json.JSONArray
import org.json.JSONObject

data class BookmarkEntry(
    val title: String,
    val url: String,
    val description: String = "",
    val folder: List<String> = emptyList(),
)

object BookmarksImport {
    private enum class Capture { NONE, FOLDER, TITLE, DESCRIPTION }

    fun isBookmarkExport(fileName: String, text: String): Boolean {
        val lower = fileName.lowercase()
        val trimmed = text.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        if (trimmed.contains("NETSCAPE-Bookmark-file", ignoreCase = true)) return true
        if (lower.endsWith(".json") || trimmed.startsWith("{") || trimmed.startsWith("[")) {
            return trimmed.contains("\"children\"") && (trimmed.contains("\"url\"") || trimmed.contains("\"roots\"") || trimmed.contains("\"type\""))
        }
        return false
    }

    fun videoSite(url: String): String? {
        val host = runCatching { java.net.URI(url.trim()).host }.getOrNull()?.lowercase()
            ?.removePrefix("www.")?.removePrefix("m.") ?: return null
        fun has(domain: String) = host == domain || host.endsWith(".$domain")
        return when {
            has("bilibili.com") || host == "b23.tv" -> "哔哩哔哩"
            has("youtube.com") || host == "youtu.be" -> "YouTube"
            has("douyin.com") -> "抖音"
            has("tiktok.com") -> "TikTok"
            has("vimeo.com") -> "Vimeo"
            has("youku.com") -> "优酷"
            has("iqiyi.com") -> "爱奇艺"
            has("v.qq.com") || has("film.qq.com") -> "腾讯视频"
            has("ixigua.com") -> "西瓜视频"
            has("kuaishou.com") -> "快手"
            has("mgtv.com") -> "芒果TV"
            has("acfun.cn") -> "AcFun"
            has("twitch.tv") -> "Twitch"
            has("netflix.com") -> "Netflix"
            has("douyu.com") -> "斗鱼"
            has("huya.com") -> "虎牙"
            has("weibo.com") || host == "weibo.cn" -> "微博视频"
            has("xiaohongshu.com") || host == "xhslink.com" -> "小红书"
            host == "haokan.baidu.com" -> "好看视频"
            host.startsWith("tv.") && has("sohu.com") -> "搜狐视频"
            else -> null
        }
    }

    private val VIDEO_SUFFIXES = mapOf(
        "哔哩哔哩" to listOf("_哔哩哔哩_bilibili", " - 哔哩哔哩", "_哔哩哔哩", " - bilibili", "_bilibili"),
        "YouTube" to listOf(" - YouTube", " — YouTube", " - youtube"),
        "抖音" to listOf(" - 抖音", " - 抖音短视频"),
        "Vimeo" to listOf(" - Vimeo", " on Vimeo"),
        "优酷" to listOf(" - 优酷", "_优酷"),
        "爱奇艺" to listOf(" - 爱奇艺", "_爱奇艺"),
        "腾讯视频" to listOf(" - 腾讯视频", "_腾讯视频"),
        "西瓜视频" to listOf(" - 西瓜视频", "_西瓜视频"),
        "快手" to listOf(" - 快手", "_快手"),
        "芒果TV" to listOf(" - 芒果TV", "_芒果TV"),
        "AcFun" to listOf(" - AcFun", "_AcFun"),
        "Twitch" to listOf(" - Twitch", " - Twitch.tv"),
        "Netflix" to listOf(" - Netflix"),
    )

    fun cleanVideoTitle(title: String, site: String): String {
        var t = cleanText(title)
        for (suffix in VIDEO_SUFFIXES[site].orEmpty()) {
            if (t.endsWith(suffix)) {
                val base = t.dropLast(suffix.length).trim()
                if (base.isNotEmpty()) {
                    t = base
                    break
                }
            }
        }
        return t.ifEmpty { cleanText(title) }
    }

    fun parse(fileName: String, bytes: ByteArray): List<BookmarkEntry> {
        val text = bytes.toString(Charsets.UTF_8).trimStart('\uFEFF')
        val trimmed = text.trimStart()
        val lower = fileName.lowercase()
        return if (lower.endsWith(".json") || trimmed.startsWith("{") || trimmed.startsWith("[")) {
            parseJson(text)
        } else {
            parseHtml(text)
        }
    }

    private fun parseJson(text: String): List<BookmarkEntry> {
        val root: Any = runCatching { JSONObject(text) }.getOrNull()
            ?: runCatching { JSONArray(text) }.getOrNull()
            ?: return emptyList()
        val out = mutableListOf<BookmarkEntry>()
        val seen = mutableSetOf<String>()
        val folders = mutableListOf<String>()
        fun walk(node: Any?) {
            when (node) {
                is JSONArray -> {
                    for (i in 0 until node.length()) walk(node.opt(i))
                }
                is JSONObject -> {
                    val type = node.optString("type")
                    val children = node.optJSONArray("children")
                    if (type == "url" || (node.has("url") && children == null)) {
                        val url = node.optString("url").trim()
                        if (isHttpUrl(url) && seen.add(url)) {
                            val title = node.optString("title").trim().ifEmpty { node.optString("name").trim() }.ifEmpty { url }
                            out.add(BookmarkEntry(title, url, "", folders.toList()))
                        }
                    } else {
                        val name = node.optString("name").trim().ifEmpty { node.optString("title").trim() }
                        if (name.isNotEmpty() && children != null) {
                            folders.add(name)
                            walk(children)
                            folders.removeAt(folders.lastIndex)
                        } else if (children != null) {
                            walk(children)
                        } else {
                            for (key in node.keys()) walk(node.opt(key))
                        }
                    }
                }
            }
        }
        val roots = (root as? JSONObject)?.optJSONObject("roots")
        when {
            roots != null -> for (key in roots.keys()) walk(roots.opt(key))
            root is JSONObject && root.optJSONObject("root") != null -> walk(root.optJSONObject("root"))
            else -> walk(root)
        }
        return out
    }

    private fun parseHtml(html: String): List<BookmarkEntry> {
        val entries = mutableListOf<BookmarkEntry>()
        val seen = mutableSetOf<String>()
        val folders = mutableListOf<String>()
        val folderStack = mutableListOf<Boolean>()
        var pendingFolder: String? = null
        var capture = Capture.NONE
        val buf = StringBuilder()
        var linkUrl = ""
        var lastEntry = -1
        var i = 0

        fun finishDescription() {
            if (lastEntry >= 0 && lastEntry < entries.size) {
                val desc = cleanText(buf.toString())
                if (desc.isNotEmpty() && entries[lastEntry].description.isEmpty()) {
                    entries[lastEntry] = entries[lastEntry].copy(description = desc)
                }
            }
            lastEntry = -1
        }

        while (i < html.length) {
            val lt = html.indexOf('<', i)
            if (lt < 0) {
                if (capture != Capture.NONE) buf.append(html.substring(i))
                break
            }
            val text = html.substring(i, lt)
            if (capture != Capture.NONE && text.isNotEmpty()) buf.append(text)
            val gt = html.indexOf('>', lt + 1)
            if (gt < 0) break
            val tag = html.substring(lt + 1, gt)
            i = gt + 1
            val closing = tag.startsWith("/")
            val body = tag.removePrefix("/").trim()
            val name = body.split(Regex("[\\s/]")).firstOrNull().orEmpty().lowercase()
            when (name) {
                "h3" -> {
                    if (closing) {
                        val t = cleanText(buf.toString())
                        if (t.isNotEmpty()) pendingFolder = t
                        capture = Capture.NONE
                        buf.setLength(0)
                    } else {
                        capture = Capture.FOLDER
                        buf.setLength(0)
                    }
                }
                "a" -> {
                    if (closing) {
                        val url = decodeEntities(linkUrl.trim())
                        val title = cleanText(buf.toString())
                        if (isHttpUrl(url) && seen.add(url)) {
                            entries.add(BookmarkEntry(title.ifEmpty { url }, url, "", folders.toList()))
                            lastEntry = entries.lastIndex
                        } else {
                            lastEntry = -1
                        }
                        capture = Capture.NONE
                        buf.setLength(0)
                        linkUrl = ""
                    } else {
                        capture = Capture.TITLE
                        buf.setLength(0)
                        linkUrl = attr(body, "href").orEmpty()
                        lastEntry = -1
                    }
                }
                "dd" -> if (!closing && lastEntry >= 0) {
                    capture = Capture.DESCRIPTION
                    buf.setLength(0)
                }
                "dt", "dl" -> {
                    if (capture == Capture.DESCRIPTION) {
                        finishDescription()
                        buf.setLength(0)
                        capture = Capture.NONE
                    }
                    if (name == "dl") {
                        if (!closing) {
                            val f = pendingFolder
                            pendingFolder = null
                            if (f != null) {
                                folders.add(f)
                                folderStack.add(true)
                            } else {
                                folderStack.add(false)
                            }
                        } else {
                            if (folderStack.removeLastOrNull() == true && folders.isNotEmpty()) folders.removeAt(folders.lastIndex)
                        }
                    }
                }
                else -> if (capture == Capture.DESCRIPTION && !closing && name in setOf("br", "p", "div")) {
                    buf.append(' ')
                }
            }
        }
        if (capture == Capture.DESCRIPTION) finishDescription()
        return entries
    }

    private fun isHttpUrl(url: String): Boolean {
        val lower = url.trim().lowercase()
        return lower.startsWith("http://") || lower.startsWith("https://")
    }

    private fun attr(tag: String, key: String): String? {
        val re = runCatching { Regex("(?i)(?:^|[\\s])${Regex.escape(key)}\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))") }.getOrNull() ?: return null
        val m = re.find(tag) ?: return null
        return m.groupValues.drop(1).firstOrNull { it.isNotEmpty() }
    }

    private fun cleanText(s: String): String =
        decodeEntities(s).split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")

    private fun decodeEntities(s: String): String {
        return s.replace(Regex("(?i)&(#x[0-9a-f]+|#\\d+|amp|lt|gt|quot|apos|nbsp);")) { m ->
            when (m.groupValues[1].lowercase()) {
                "amp" -> "&"
                "lt" -> "<"
                "gt" -> ">"
                "quot" -> "\""
                "apos" -> "'"
                "nbsp" -> " "
                else -> {
                    val ent = m.groupValues[1]
                    val code = if (ent.startsWith("#x", true)) ent.substring(2).toIntOrNull(16) else ent.substring(1).toIntOrNull()
                    if (code != null && Character.isValidCodePoint(code)) String(Character.toChars(code)) else m.value
                }
            }
        }
    }

    fun toMarkdown(entries: List<BookmarkEntry>, title: String): String {
        val videoCounts = LinkedHashMap<String, Int>()
        entries.forEach { e -> videoSite(e.url)?.let { videoCounts[it] = (videoCounts[it] ?: 0) + 1 } }
        val videos = videoCounts.values.sum()
        val summary = if (videos > 0) {
            val parts = videoCounts.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                .joinToString("、") { "${it.key} ${it.value}" }
            "共导入 ${entries.size} 个书签，其中视频网站书签 $videos 个（$parts）。"
        } else {
            "共导入 ${entries.size} 个书签。"
        }
        val sb = StringBuilder()
        sb.append("# ").append(title.ifBlank { "导入的书签" }).append("\n\n")
        sb.append(summary).append("\n\n---\n\n")
        var currentFolder = emptyList<String>()
        entries.forEach { entry ->
            if (entry.folder != currentFolder) {
                val common = entry.folder.zip(currentFolder).takeWhile { it.first == it.second }.size
                if (common < entry.folder.size) {
                    entry.folder.drop(common).forEachIndexed { idx, seg ->
                        val level = (common + idx + 1).coerceIn(1, 4)
                        sb.append("#".repeat(level)).append(' ').append(seg).append("\n\n")
                    }
                } else if (entry.folder.isNotEmpty() && currentFolder.size > entry.folder.size) {
                    val level = entry.folder.size.coerceIn(1, 4)
                    sb.append("#".repeat(level)).append(' ').append(entry.folder.last()).append("\n\n")
                }
                currentFolder = entry.folder
            }
            val site = videoSite(entry.url)
            val displayTitle = if (site != null) cleanVideoTitle(entry.title, site) else cleanText(entry.title)
            val description = when {
                entry.description.isNotBlank() -> entry.description.trim()
                site != null -> "$site · 视频网站书签"
                else -> ""
            }
            sb.append("- [").append(displayTitle.replace("[", "\\[").replace("]", "\\]")).append("](").append(entry.url).append(")")
            if (description.isNotBlank()) sb.append(" — ").append(description)
            sb.append("\n")
        }
        return sb.toString().trimEnd() + "\n"
    }
}
