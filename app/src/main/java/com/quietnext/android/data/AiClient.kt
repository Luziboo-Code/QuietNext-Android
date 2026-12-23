package com.quietnext.android.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class AiConfig(
    val endpoint: String,
    val model: String,
    val apiKey: String,
)

data class AiMessage(
    val role: String,
    val content: String,
)

class AiClient(private val paths: AppPaths) {
    fun buildSystemPrompt(): String {
        val base = "你是 QuietNext 笔记应用中的本地 AI 助手。请用简洁、准确的中文回答，输出适合直接插入笔记的 Markdown。不要编造未提供的信息。"
        val skills = mutableListOf<String>()
        var budget = 24_000
        val files = paths.skills.listFiles { file -> file.isFile && file.extension.equals("md", true) }
            ?.sortedBy { it.name }
            .orEmpty()
        for (file in files) {
            if (budget <= 0) break
            val text = runCatching { file.readText(Charsets.UTF_8).take(minOf(8_000, budget)) }.getOrNull() ?: continue
            if (text.isBlank()) continue
            budget -= text.length
            skills.add("【技能：${file.nameWithoutExtension}】\n$text")
        }
        if (skills.isEmpty()) return base
        return base + "\n\n你可以参考以下技能说明：\n\n" + skills.joinToString("\n\n---\n\n")
    }

    fun skillNames(): List<String> =
        paths.skills.listFiles { file -> file.isFile && file.extension.equals("md", true) }
            ?.sortedBy { it.name }
            ?.map { it.nameWithoutExtension }
            .orEmpty()

    fun endpointUrl(base: String): String {
        val clean = base.trim().trimEnd('/')
        return if (clean.endsWith("/chat/completions")) clean else "$clean/chat/completions"
    }

    suspend fun chat(
        config: AiConfig,
        messages: List<AiMessage>,
        maxContinuations: Int = 2,
        onProgress: (String) -> Unit = {},
    ): String = withContext(Dispatchers.IO) {
        validate(config)
        val conversation = messages.toMutableList()
        val accumulated = StringBuilder()
        var continuations = 0
        while (true) {
            val result = request(config, conversation)
            accumulated.append(result.content)
            onProgress(accumulated.toString())
            if (result.finishReason == "length" && continuations < maxContinuations) {
                conversation.add(AiMessage("assistant", result.content))
                conversation.add(AiMessage("user", "请接着上文继续写，不要重复已经输出的内容。"))
                continuations++
            } else {
                break
            }
        }
        accumulated.toString()
    }

    suspend fun testConnection(config: AiConfig): String = withContext(Dispatchers.IO) {
        validate(config)
        request(
            config,
            listOf(
                AiMessage("system", "You are a concise assistant. Reply with OK only."),
                AiMessage("user", "ping"),
            ),
        ).content.take(120)
    }

    fun validate(config: AiConfig) {
        if (config.endpoint.isBlank()) throw IllegalArgumentException("请先填写 AI 接口地址")
        if (!config.endpoint.trim().startsWith("http://") && !config.endpoint.trim().startsWith("https://")) {
            throw IllegalArgumentException("接口地址需要以 http:// 或 https:// 开头")
        }
        if (config.model.isBlank()) throw IllegalArgumentException("请先填写模型名称")
        if (config.apiKey.isBlank()) throw IllegalArgumentException("请先填写 API 密钥")
    }

    private data class Reply(val content: String, val finishReason: String?)

    private fun request(config: AiConfig, messages: List<AiMessage>): Reply {
        val body = JSONObject().apply {
            put("model", config.model.trim())
            put("stream", false)
            put(
                "messages",
                JSONArray().apply {
                    messages.forEach { message ->
                        put(
                            JSONObject().apply {
                                put("role", message.role)
                                put("content", message.content)
                            },
                        )
                    }
                },
            )
        }
        val connection = (URL(endpointUrl(config.endpoint)).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 120_000
            doOutput = true
            useCaches = false
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Authorization", "Bearer ${config.apiKey.trim()}")
            setRequestProperty("Accept", "application/json")
        }
        try {
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val message = runCatching {
                    val obj = JSONObject(text)
                    obj.optJSONObject("error")?.optString("message")
                        ?: obj.optString("message")
                        ?: obj.optString("error")
                }.getOrNull().orEmpty().ifBlank { text.take(300) }
                throw IllegalStateException("AI 请求失败（HTTP $code）：$message")
            }
            val root = JSONObject(text)
            val choice = root.optJSONArray("choices")?.optJSONObject(0)
                ?: throw IllegalStateException("AI 响应缺少 choices")
            val message = choice.optJSONObject("message")
                ?: throw IllegalStateException("AI 响应缺少 message")
            val content = extractContent(message)
            if (content.isBlank()) throw IllegalStateException("AI 返回了空内容")
            return Reply(content, choice.optString("finish_reason").ifBlank { null })
        } finally {
            connection.disconnect()
        }
    }

    private fun extractContent(message: JSONObject): String {
        val content = message.opt("content")
        return when (content) {
            null, JSONObject.NULL -> ""
            is String -> content
            is JSONArray -> buildString {
                for (i in 0 until content.length()) {
                    val part = content.optJSONObject(i) ?: continue
                    append(part.optString("text"))
                }
            }
            else -> content.toString()
        }
    }

    fun saveSkillFileId(file: File): String = file.name
}
