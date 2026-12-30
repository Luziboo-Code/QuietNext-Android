package com.quietnext.android.data

data class AiProfile(
    val id: String,
    val name: String,
    val base: String,
    val model: String,
)

data class AiProvider(
    val id: String,
    val name: String,
    val base: String,
    val models: List<String>,
)

object AiProviders {
    const val CUSTOM = "custom"
    const val USER_PREFIX = "user-"

    private fun builtin(id: String, name: String, base: String, models: List<String>) =
        AiProvider(id, name, base, models)

    val presets: List<AiProvider> = listOf(
        builtin("commandcode", "Command Code", "https://api.commandcode.ai/provider/v1", listOf("deepseek/deepseek-v4-flash", "deepseek/deepseek-v4.1-flash")),
        builtin("openai", "OpenAI", "https://api.openai.com/v1", listOf("gpt-4o-mini", "gpt-4o", "gpt-4.1", "o4-mini")),
        builtin("deepseek", "DeepSeek 深度求索", "https://api.deepseek.com/v1", listOf("deepseek-chat", "deepseek-reasoner")),
        builtin("moonshot", "月之暗面 Kimi", "https://api.moonshot.cn/v1", listOf("moonshot-v1-8k", "moonshot-v1-32k", "moonshot-v1-128k")),
        builtin("zhipu", "智谱 GLM", "https://open.bigmodel.cn/api/paas/v4", listOf("glm-4-flash", "glm-4-air", "glm-4-plus")),
        builtin("qwen", "通义千问", "https://dashscope.aliyuncs.com/compatible-mode/v1", listOf("qwen-plus", "qwen-turbo", "qwen-max")),
        builtin("siliconflow", "硅基流动", "https://api.siliconflow.cn/v1", listOf("deepseek-ai/DeepSeek-V3", "Qwen/Qwen2.5-7B-Instruct")),
        builtin("ark", "火山方舟", "https://ark.cn-beijing.volces.com/api/v3", listOf("doubao-pro-32k")),
        builtin("openrouter", "OpenRouter", "https://openrouter.ai/api/v1", listOf("openai/gpt-4o-mini", "anthropic/claude-3.5-sonnet", "google/gemini-2.0-flash-001")),
        builtin("groq", "Groq", "https://api.groq.com/openai/v1", listOf("llama-3.3-70b-versatile", "llama-3.1-8b-instant")),
        builtin("ollama", "Ollama（本地）", "http://127.0.0.1:11434/v1", listOf("llama3.1", "qwen2.5", "deepseek-r1")),
        builtin("lmstudio", "LM Studio（本地）", "http://127.0.0.1:1234/v1", listOf("local-model")),
    )

    private val customProvider = builtin(CUSTOM, "自定义", "", emptyList())

    fun all(profiles: List<AiProfile>): List<AiProvider> {
        val list = presets.toMutableList()
        for (p in profiles) {
            if (p.id.isBlank() || p.base.isBlank()) continue
            list.add(AiProvider(p.id, p.name.ifBlank { p.base }, p.base, if (p.model.isBlank()) emptyList() else listOf(p.model)))
        }
        list.add(customProvider)
        return list
    }

    fun normalizeBase(base: String): String = base.trim().trimEnd('/')

    fun byBase(base: String, profiles: List<AiProfile>): AiProvider? {
        val target = normalizeBase(base)
        if (target.isEmpty()) return null
        return all(profiles).firstOrNull { it.base.isNotEmpty() && normalizeBase(it.base) == target }
    }

    fun idForBase(base: String, profiles: List<AiProfile>): String =
        byBase(base, profiles)?.id ?: CUSTOM

    fun indexOf(id: String, base: String, profiles: List<AiProfile>): Pair<Int, Boolean> {
        val list = all(profiles)
        if (id.isNotEmpty()) {
            val index = list.indexOfFirst { it.id == id }
            if (index >= 0) return index to list[index].base.isNotEmpty()
        }
        val target = normalizeBase(base)
        val match = list.indexOfFirst { it.base.isNotEmpty() && normalizeBase(it.base) == target }
        if (match >= 0) return match to true
        return list.lastIndex to false
    }

    fun keyFor(settings: AppSettings, base: String): String {
        val target = normalizeBase(base)
        settings.aiKeys[target]?.let { return it }
        if (normalizeBase(settings.aiEndpoint) == target && settings.aiKey.isNotEmpty()) return settings.aiKey
        return ""
    }

    fun withKey(settings: AppSettings, base: String, key: String): AppSettings {
        val target = normalizeBase(base)
        if (target.isEmpty()) return settings
        return settings.copy(aiKeys = settings.aiKeys + (target to key))
    }

    /** Migrate the pre-profile single aiKey into the per-endpoint key map. */
    fun migrate(settings: AppSettings): AppSettings {
        var updated = settings
        if (updated.aiKeys.isEmpty() && updated.aiKey.isNotEmpty() && updated.aiEndpoint.isNotBlank()) {
            updated = updated.copy(aiKeys = mapOf(normalizeBase(updated.aiEndpoint) to updated.aiKey))
        }
        if (updated.aiProvider.isBlank() && updated.aiEndpoint.isNotBlank()) {
            updated = updated.copy(aiProvider = idForBase(updated.aiEndpoint, updated.aiProfiles))
        }
        return updated
    }
}
