package com.quietnext.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiProvidersTest {
    @Test
    fun presetsAreWellFormedAndResolveEndpoints() {
        val list = AiProviders.all(emptyList())
        assertTrue(list.size > 8)
        assertEquals(AiProviders.CUSTOM, list.last().id)
        assertEquals(list.size, list.map { it.id }.toSet().size)
        val nonEmptyBases = list.map { it.base }.filter { it.isNotEmpty() }
        assertEquals(nonEmptyBases.size, nonEmptyBases.toSet().size)
        assertEquals("commandcode", AiProviders.idForBase("https://api.commandcode.ai/provider/v1/", emptyList()))
        assertEquals(AiProviders.CUSTOM, AiProviders.idForBase("https://example.invalid/v1", emptyList()))
        assertEquals(list.lastIndex, AiProviders.indexOf(AiProviders.CUSTOM, "https://api.deepseek.com/v1", emptyList()).first)
        val (deepseekIndex, known) = AiProviders.indexOf("", "https://api.deepseek.com/v1/", emptyList())
        assertTrue(known)
        assertEquals("deepseek", list[deepseekIndex].id)
    }

    @Test
    fun profilesKeysAndLegacyMigrationWork() {
        val profile = AiProfile("user-1", "我的网关", "https://gateway.example/v1", "model-x")
        val withProfile = AiProviders.all(listOf(profile))
        assertTrue(withProfile.any { it.id == "user-1" && it.models == listOf("model-x") })
        assertEquals("user-1", AiProviders.idForBase("https://gateway.example/v1/", listOf(profile)))

        val settings = AppSettings(
            aiEndpoint = "https://api.deepseek.com/v1",
            aiKey = "sk-legacy",
            aiKeys = emptyMap(),
            aiProvider = "",
        )
        val migrated = AiProviders.migrate(settings)
        assertEquals("deepseek", migrated.aiProvider)
        assertEquals("sk-legacy", migrated.aiKeys["https://api.deepseek.com/v1"])
        assertEquals("sk-legacy", AiProviders.keyFor(migrated, "https://api.deepseek.com/v1/"))

        val switched = AiProviders.withKey(migrated, "https://api.openai.com/v1", "sk-openai")
        assertEquals("sk-openai", AiProviders.keyFor(switched, "https://api.openai.com/v1"))
        assertEquals("sk-legacy", AiProviders.keyFor(switched, "https://api.deepseek.com/v1"))
        assertEquals("", AiProviders.keyFor(switched, "https://unknown.example/v1"))
    }
}
