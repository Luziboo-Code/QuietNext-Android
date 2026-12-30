package com.quietnext.android.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

data class MoveTarget(
    val folderId: String? = null,
    val parentDocumentId: String? = null,
    val label: String = "",
)

data class AppSettings(
    val language: String = "zh-CN",
    val themeMode: String = "system",
    val documentTheme: String = "feishu",
    val sidebarColor: String = "",
    val iconColored: Boolean = true,
    val documentFontSize: Int = 16,
    val dailyKind: String = "sentence",
    val dailySentences: List<String> = DEFAULT_QUOTES,
    val randomDocIds: Set<String> = emptySet(),
    val randomFolderIds: Set<String> = emptySet(),
    val aiEndpoint: String = "https://api.openai.com/v1",
    val aiModel: String = "gpt-4o-mini",
    val aiKey: String = "",
    val aiProvider: String = "",
    val aiProfiles: List<AiProfile> = emptyList(),
    val aiKeys: Map<String, String> = emptyMap(),
    val unifiedPassword: String = "",
    val syncProvider: String = "none",
    val syncUrl: String = "",
    val syncBucket: String = "",
    val syncRegion: String = "us-east-1",
    val syncAccessKey: String = "",
    val syncSecretKey: String = "",
    val syncPrefix: String = "",
    val syncAuto: Boolean = false,
    val syncConflict: String = "keepBoth",
    val syncLastAt: Long = 0L,
    val welcomeSeen: Boolean = false,
    val lastExportAt: Long = 0L,
    val initialSeedDone: Boolean = false,
    val reviewNewPerDay: Int = 20,
    val reviewMaxPerDay: Int = 200,
    val reviewRetention: Int = 90,
    val reviewRandom: Boolean = false,
    val reviewExamSize: Int = 10,
    val epubFont: String = "",
    val epubFontSize: Float = 17f,
    val epubLineHeight: Float = 1.65f,
    val epubParaGap: Float = 0.85f,
    val epubDoublePage: Boolean = false,
    val epubTheme: String = "",
    val pluginsOff: Set<String> = emptySet(),
    val biliCookie: String = "",
    val moveRecent: List<MoveTarget> = emptyList(),
) {
    companion object {
        val DEFAULT_QUOTES = listOf(
            "把想法写下来，它就有了可以生长的形状。",
            "慢慢来，比较快。",
            "今天的一小步，会成为明天清楚的路线。",
        )
    }
}

class SettingsStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("quietnext_settings", Context.MODE_PRIVATE)
    private val secure = SecureSecretStore(context)
    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    fun update(transform: (AppSettings) -> AppSettings) {
        var updated = transform(_settings.value)
        if (updated.aiEndpoint.isNotBlank() && updated.aiKey.isNotEmpty()) {
            updated = AiProviders.withKey(updated, updated.aiEndpoint, updated.aiKey)
        }
        _settings.value = updated
        persist(updated)
    }

    private fun load(): AppSettings {
        val defaults = AppSettings()
        val storedKey = secure.decrypt(prefs.getString("aiKey", "") ?: "")
        val storedKeys = readKeys(secure.decrypt(prefs.getString("aiKeys", "") ?: ""))
        val endpoint = prefs.getString("aiEndpoint", defaults.aiEndpoint) ?: defaults.aiEndpoint
        val loaded = AppSettings(
            language = prefs.getString("language", defaults.language) ?: defaults.language,
            themeMode = prefs.getString("themeMode", defaults.themeMode) ?: defaults.themeMode,
            documentTheme = prefs.getString("documentTheme", defaults.documentTheme) ?: defaults.documentTheme,
            sidebarColor = prefs.getString("sidebarColor", defaults.sidebarColor) ?: defaults.sidebarColor,
            iconColored = prefs.getBoolean("iconColored", defaults.iconColored),
            documentFontSize = prefs.getInt("documentFontSize", defaults.documentFontSize),
            dailyKind = prefs.getString("dailyKind", defaults.dailyKind) ?: defaults.dailyKind,
            dailySentences = readStringList("dailySentences", defaults.dailySentences),
            randomDocIds = readStringSet("randomDocIds"),
            randomFolderIds = readStringSet("randomFolderIds"),
            aiEndpoint = endpoint,
            aiModel = prefs.getString("aiModel", defaults.aiModel) ?: defaults.aiModel,
            aiKey = storedKey,
            aiProvider = prefs.getString("aiProvider", defaults.aiProvider) ?: defaults.aiProvider,
            aiProfiles = readProfiles(prefs.getString("aiProfiles", "") ?: ""),
            aiKeys = storedKeys.ifEmpty { if (storedKey.isNotEmpty() && endpoint.isNotBlank()) mapOf(AiProviders.normalizeBase(endpoint) to storedKey) else emptyMap() },
            unifiedPassword = secure.decrypt(prefs.getString("unifiedPassword", "") ?: ""),
            syncProvider = prefs.getString("syncProvider", defaults.syncProvider) ?: defaults.syncProvider,
            syncUrl = prefs.getString("syncUrl", defaults.syncUrl) ?: defaults.syncUrl,
            syncBucket = prefs.getString("syncBucket", defaults.syncBucket) ?: defaults.syncBucket,
            syncRegion = prefs.getString("syncRegion", defaults.syncRegion) ?: defaults.syncRegion,
            syncAccessKey = secure.decrypt(prefs.getString("syncAccessKey", "") ?: ""),
            syncSecretKey = secure.decrypt(prefs.getString("syncSecretKey", "") ?: ""),
            syncPrefix = prefs.getString("syncPrefix", defaults.syncPrefix) ?: defaults.syncPrefix,
            syncAuto = prefs.getBoolean("syncAuto", defaults.syncAuto),
            syncConflict = prefs.getString("syncConflict", defaults.syncConflict) ?: defaults.syncConflict,
            syncLastAt = prefs.getLong("syncLastAt", defaults.syncLastAt),
            welcomeSeen = prefs.getBoolean("welcomeSeen", defaults.welcomeSeen),
            lastExportAt = prefs.getLong("lastExportAt", defaults.lastExportAt),
            initialSeedDone = prefs.getBoolean("initialSeedDone", defaults.initialSeedDone),
            reviewNewPerDay = prefs.getInt("reviewNewPerDay", defaults.reviewNewPerDay),
            reviewMaxPerDay = prefs.getInt("reviewMaxPerDay", defaults.reviewMaxPerDay),
            reviewRetention = prefs.getInt("reviewRetention", defaults.reviewRetention),
            reviewRandom = prefs.getBoolean("reviewRandom", defaults.reviewRandom),
            reviewExamSize = prefs.getInt("reviewExamSize", defaults.reviewExamSize),
            epubFont = prefs.getString("epubFont", defaults.epubFont) ?: defaults.epubFont,
            epubFontSize = prefs.getFloat("epubFontSize", defaults.epubFontSize),
            epubLineHeight = prefs.getFloat("epubLineHeight", defaults.epubLineHeight),
            epubParaGap = prefs.getFloat("epubParaGap", defaults.epubParaGap),
            epubDoublePage = prefs.getBoolean("epubDoublePage", defaults.epubDoublePage),
            epubTheme = prefs.getString("epubTheme", defaults.epubTheme) ?: defaults.epubTheme,
            pluginsOff = readStringSet("pluginsOff"),
            biliCookie = secure.decrypt(prefs.getString("biliCookie", "") ?: ""),
            moveRecent = readMoveRecent(prefs.getString("moveRecent", "") ?: ""),
        )
        return AiProviders.migrate(loaded)
    }

    private fun persist(value: AppSettings) {
        prefs.edit()
            .putString("language", value.language)
            .putString("themeMode", value.themeMode)
            .putString("documentTheme", value.documentTheme)
            .putString("sidebarColor", value.sidebarColor)
            .putBoolean("iconColored", value.iconColored)
            .putInt("documentFontSize", value.documentFontSize)
            .putString("dailyKind", value.dailyKind)
            .putString("dailySentences", JSONArray(value.dailySentences).toString())
            .putString("randomDocIds", JSONArray(value.randomDocIds.toList()).toString())
            .putString("randomFolderIds", JSONArray(value.randomFolderIds.toList()).toString())
            .putString("aiEndpoint", value.aiEndpoint)
            .putString("aiModel", value.aiModel)
            .putString("aiKey", secure.encrypt(value.aiKey))
            .putString("aiProvider", value.aiProvider)
            .putString("aiProfiles", profilesJson(value.aiProfiles))
            .putString("aiKeys", secure.encrypt(keysJson(value.aiKeys)))
            .putString("unifiedPassword", secure.encrypt(value.unifiedPassword))
            .putString("syncProvider", value.syncProvider)
            .putString("syncUrl", value.syncUrl)
            .putString("syncBucket", value.syncBucket)
            .putString("syncRegion", value.syncRegion)
            .putString("syncAccessKey", secure.encrypt(value.syncAccessKey))
            .putString("syncSecretKey", secure.encrypt(value.syncSecretKey))
            .putString("syncPrefix", value.syncPrefix)
            .putBoolean("syncAuto", value.syncAuto)
            .putString("syncConflict", value.syncConflict)
            .putLong("syncLastAt", value.syncLastAt)
            .putBoolean("welcomeSeen", value.welcomeSeen)
            .putLong("lastExportAt", value.lastExportAt)
            .putBoolean("initialSeedDone", value.initialSeedDone)
            .putInt("reviewNewPerDay", value.reviewNewPerDay)
            .putInt("reviewMaxPerDay", value.reviewMaxPerDay)
            .putInt("reviewRetention", value.reviewRetention)
            .putBoolean("reviewRandom", value.reviewRandom)
            .putInt("reviewExamSize", value.reviewExamSize)
            .putString("epubFont", value.epubFont)
            .putFloat("epubFontSize", value.epubFontSize)
            .putFloat("epubLineHeight", value.epubLineHeight)
            .putFloat("epubParaGap", value.epubParaGap)
            .putBoolean("epubDoublePage", value.epubDoublePage)
            .putString("epubTheme", value.epubTheme)
            .putString("pluginsOff", JSONArray(value.pluginsOff.toList()).toString())
            .putString("biliCookie", secure.encrypt(value.biliCookie))
            .putString("moveRecent", moveRecentJson(value.moveRecent))
            .apply()
    }

    private fun profilesJson(profiles: List<AiProfile>): String {
        val array = JSONArray()
        profiles.forEach { p ->
            array.put(JSONObject().put("id", p.id).put("name", p.name).put("base", p.base).put("model", p.model))
        }
        return array.toString()
    }

    private fun readProfiles(raw: String): List<AiProfile> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val o = array.optJSONObject(i) ?: continue
                    add(AiProfile(o.optString("id"), o.optString("name"), o.optString("base"), o.optString("model")))
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun keysJson(keys: Map<String, String>): String {
        val obj = JSONObject()
        keys.forEach { (base, key) -> obj.put(AiProviders.normalizeBase(base), key) }
        return obj.toString()
    }

    private fun readKeys(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val result = LinkedHashMap<String, String>()
            obj.keys().asSequence().forEach { key ->
                val value = obj.optString(key)
                if (key.isNotBlank() && value.isNotBlank()) result[key] = value
            }
            result
        }.getOrDefault(emptyMap())
    }

    private fun moveRecentJson(items: List<MoveTarget>): String {
        val array = JSONArray()
        items.forEach { item ->
            val obj = JSONObject()
            obj.put("label", item.label)
            if (item.folderId != null) obj.put("folderId", item.folderId) else obj.put("folderId", JSONObject.NULL)
            if (item.parentDocumentId != null) obj.put("parentDocumentId", item.parentDocumentId)
            array.put(obj)
        }
        return array.toString()
    }

    private fun readMoveRecent(raw: String): List<MoveTarget> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val o = array.optJSONObject(i) ?: continue
                    add(
                        MoveTarget(
                            folderId = if (o.isNull("folderId")) null else o.optString("folderId"),
                            parentDocumentId = if (o.isNull("parentDocumentId")) null else o.optString("parentDocumentId"),
                            label = o.optString("label"),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun readStringList(key: String, default: List<String>): List<String> {
        val raw = prefs.getString(key, null) ?: return default
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) add(array.optString(i))
            }
        }.getOrDefault(default)
    }

    private fun readStringSet(key: String): Set<String> {
        val raw = prefs.getString(key, null) ?: return emptySet()
        return runCatching {
            val array = JSONArray(raw)
            buildSet {
                for (i in 0 until array.length()) add(array.optString(i))
            }
        }.getOrDefault(emptySet())
    }
}
