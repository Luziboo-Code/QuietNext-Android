package com.quietnext.android.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

data class PluginInfo(val id: String, val name: String, val icon: String)

object Plugins {
    const val BILIBILI = "bilibili-subs"
    const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36"

    val all: List<PluginInfo> = listOf(
        PluginInfo(BILIBILI, "B 站视频字幕", "subtitle"),
    )

    fun enabled(settings: AppSettings, id: String): Boolean = id !in settings.pluginsOff

    fun md5Hex(data: ByteArray): String =
        MessageDigest.getInstance("MD5").digest(data).joinToString("") { "%02x".format(it) }

    fun mixinKey(img: String, sub: String): String {
        val tab = intArrayOf(
            46, 47, 18, 2, 53, 8, 23, 32, 15, 50, 10, 31, 58, 3, 45, 35, 27, 43, 5, 49, 33, 9, 42, 19, 29, 28, 14, 39,
            12, 38, 41, 13, 37, 48, 7, 16, 24, 55, 40, 61, 26, 17, 0, 1, 60, 51, 30, 4, 22, 25, 54, 21, 56, 59, 6, 63,
            57, 62, 11, 36, 20, 34, 44, 52,
        )
        val raw = img + sub
        return tab.take(32).mapNotNull { raw.getOrNull(it) }.joinToString("")
    }

    fun wbiQuery(params: List<Pair<String, String>>, mixin: String, wts: Long): String {
        val pairs = (params + ("wts" to wts.toString())).sortedBy { it.first }
        val q = pairs.joinToString("&") { (k, v) ->
            "$k=" + v.replace("\"", "").replace("'", "").replace("!", "").replace("(", "").replace(")", "").replace("*", "")
        }
        val rid = md5Hex((q + mixin).toByteArray(Charsets.UTF_8))
        return "$q&w_rid=$rid"
    }

    fun extractBvid(s: String): String? {
        var i = 0
        while (i + 12 <= s.length) {
            if (s.startsWith("BV", i)) {
                val tail = s.substring(i + 2, i + 12)
                if (tail.all { it.isLetterOrDigit() }) return s.substring(i, i + 12)
            }
            i++
        }
        return null
    }

    fun extractAid(s: String): String? {
        var rest = s
        var offset = 0
        while (true) {
            val av = rest.indexOf("av")
            val aid = rest.indexOf("aid=")
            val at = listOfNotNull(
                av.takeIf { it >= 0 }?.let { it to 2 },
                aid.takeIf { it >= 0 }?.let { it to 4 },
            ).minByOrNull { it.first }?.first ?: break
            val skip = if (rest.startsWith("aid=", at)) 4 else 2
            val tail = rest.substring(at + skip)
            val digits = tail.takeWhile { it.isDigit() }
            if (digits.length >= 2) return digits
            offset += at + skip
            rest = rest.substring(at + skip)
        }
        return null
    }

    fun stamp(secs: Double): String {
        val total = secs.coerceAtLeast(0.0).let { kotlin.math.round(it).toLong() }
        val h = total / 3600
        val m = (total / 60) % 60
        val s = total % 60
        return if (h > 0) "[$h:${m.toString().padStart(2, '0')}:${s.toString().padStart(2, '0')}]"
        else "[${m.toString().padStart(2, '0')}:${s.toString().padStart(2, '0')}]"
    }

    fun subtitleMarkdown(bvid: String, language: String, lines: List<Pair<Double, String>>): String {
        val out = StringBuilder()
        out.append("原视频：[${bvid.ifBlank { "B 站视频" }}](https://www.bilibili.com/video/$bvid)\n\n")
        if (language.isNotBlank()) out.append("字幕：${language.trim()}\n\n")
        lines.forEach { (t, raw) ->
            val text = raw.trim().replace('\n', ' ')
            if (text.isNotEmpty()) out.append("${stamp(t)} $text\n\n")
        }
        return out.toString()
    }

    fun cookieHeader(input: String): String {
        val raw = input.trim().removePrefix("Cookie:").trim()
        return when {
            raw.isEmpty() -> ""
            raw.contains('=') -> raw
            else -> "SESSDATA=$raw"
        }
    }

    private data class Info(val title: String, val bvid: String, val cids: List<Pair<String, String>>)

    private fun httpGet(url: String, cookie: String): Pair<String, String> {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            useCaches = false
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Referer", "https://www.bilibili.com/")
            if (cookie.isNotEmpty()) setRequestProperty("Cookie", cookie)
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            return connection.url.toString() to body
        } finally {
            connection.disconnect()
        }
    }

    private fun fetchJson(url: String, cookie: String): JSONObject {
        val (_, body) = httpGet(url, cookie)
        return JSONObject(body)
    }

    private fun info(input: String, cookie: String): Info {
        var text = input.trim()
        if (text.isEmpty()) throw IllegalArgumentException("请先粘贴 B 站视频链接")
        if (text.contains("b23.tv") || (text.contains("http") && extractBvid(text) == null && extractAid(text) == null)) {
            text = try {
                httpGet(text, cookie).first
            } catch (e: Exception) {
                throw IllegalStateException("短链接解析失败：${e.message}")
            }
        }
        val query = extractBvid(text)?.let { "bvid=$it" }
            ?: extractAid(text)?.let { "aid=$it" }
            ?: throw IllegalArgumentException("链接里找不到 BV 号或 av 号")
        val v = fetchJson("https://api.bilibili.com/x/web-interface/view?$query", cookie)
        if (v.optInt("code", -1) != 0) {
            throw IllegalStateException("视频信息读取失败：${v.optString("message").ifBlank { "未知错误" }}")
        }
        val data = v.optJSONObject("data") ?: throw IllegalStateException("视频信息为空")
        val title = data.optString("title").ifBlank { "B站视频" }
        val bvid = data.optString("bvid")
        val cids = mutableListOf<Pair<String, String>>()
        val pages = data.optJSONArray("pages")
        if (pages != null) {
            for (i in 0 until pages.length()) {
                val page = pages.optJSONObject(i) ?: continue
                val cid = page.optLong("cid", 0L).takeIf { it > 0 }?.toString() ?: continue
                val part = page.optString("part")
                cids.add(cid to if (pages.length() > 1) "P${i + 1} $part" else "")
            }
        }
        if (cids.isEmpty()) {
            val cid = data.optLong("cid", 0L).takeIf { it > 0 }?.toString()
                ?: throw IllegalStateException("视频没有可用的分P信息")
            cids.add(cid to "")
        }
        return Info(title, bvid, cids)
    }

    private fun subtitlesOf(bvid: String, cid: String, cookie: String): List<JSONObject> {
        val nav = runCatching { fetchJson("https://api.bilibili.com/x/web-interface/nav", cookie) }.getOrNull() ?: JSONObject()
        val wbi = nav.optJSONObject("data")?.optJSONObject("wbi_img")
        fun key(field: String): String {
            val url = wbi?.optString(field).orEmpty()
            return url.substringAfterLast('/').substringBefore('.')
        }
        val img = key("img_url")
        val sub = key("sub_url")
        if (img.isEmpty() || sub.isEmpty()) throw IllegalStateException("拿不到 WBI 签名密钥，请稍后再试")
        val wts = System.currentTimeMillis() / 1000L
        val q = wbiQuery(listOf("bvid" to bvid, "cid" to cid), mixinKey(img, sub), wts)
        val p = fetchJson("https://api.bilibili.com/x/player/wbi/v2?$q", cookie)
        if (p.optInt("code", -1) != 0) {
            throw IllegalStateException("读取字幕列表失败：${p.optString("message").ifBlank { "未知错误" }}")
        }
        val array = p.optJSONObject("data")?.optJSONObject("subtitle")?.optJSONArray("subtitles") ?: return emptyList()
        return buildList {
            for (i in 0 until array.length()) array.optJSONObject(i)?.let { add(it) }
        }
    }

    private fun pickSubtitle(list: List<JSONObject>): JSONObject? {
        fun score(v: JSONObject): Int = when (v.optString("lan").lowercase()) {
            "zh-cn", "zh-hans", "zh" -> 0
            "ai-zh" -> 1
            else -> if (v.optString("lan").lowercase().startsWith("zh")) 2 else if (v.optString("lan").isEmpty()) 4 else 3
        }
        return list.filter { it.optString("subtitle_url").isNotEmpty() }.minByOrNull(::score)
    }

    suspend fun fetch(input: String, cookie: String): Pair<String, String> = withContext(Dispatchers.IO) {
        val header = cookieHeader(cookie)
        val info = info(input, header)
        val lines = mutableListOf<Pair<Double, String>>()
        val languages = mutableListOf<String>()
        for ((cid, heading) in info.cids) {
            val list = subtitlesOf(info.bvid, cid, header)
            val sub = pickSubtitle(list) ?: throw IllegalStateException(
                if (header.isEmpty()) "这个视频没有可用字幕。B 站的字幕（含 AI 字幕）需要登录后才能读取：请填写 Cookie（SESSDATA）后再试。"
                else "这个视频没有字幕（含 AI 字幕）。",
            )
            var url = sub.optString("subtitle_url")
            if (url.startsWith("//")) url = "https:$url"
            val doc = fetchJson(url, header)
            val body = doc.optJSONArray("body") ?: throw IllegalStateException("字幕文件格式异常")
            if (heading.isNotEmpty()) lines.add(0.0 to "【$heading】")
            for (i in 0 until body.length()) {
                val item = body.optJSONObject(i) ?: continue
                val from = item.optDouble("from", 0.0)
                val text = item.optString("content")
                if (text.trim().isNotEmpty()) lines.add(from to text)
            }
            val lanDoc = sub.optString("lan_doc")
            if (lanDoc.isNotEmpty() && lanDoc !in languages) languages.add(lanDoc)
        }
        if (lines.isEmpty()) throw IllegalStateException("字幕内容为空")
        val md = subtitleMarkdown(info.bvid, languages.joinToString(" / "), lines)
        info.title to md
    }
}
