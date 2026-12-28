package pi.kit.mob.pi

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pi.kit.mob.data.ModelProfile
import pi.kit.mob.data.PiConfigSnapshot
import pi.kit.mob.data.ProfileAddressing
import pi.kit.mob.locales.ProviderNetworkFailure
import javax.net.ssl.SSLHandshakeException

class ProfileRoutesTest {
    private val profile = ModelProfile(id = "official", provider = "deepseek", apiKey = "demo", modelId = "model-x")

    private fun json(text: String) = Json.parseToJsonElement(text) as JsonObject

    @Test
    fun `a poisoned cached route cannot move an official model`() {
        val bundled = json("""{"id":"model-x","api":"openai-completions","baseUrl":"https://api.deepseek.com"}""")
        val stale = json("""{"id":"model-x","api":"openai-completions","baseUrl":"https://relay.example/v1"}""")
        val entry = isolatedNativeProfile(profile, mapOf("model-x" to bundled), mapOf("model-x" to stale))!!
        val model = (entry["models"] as JsonArray).single() as JsonObject
        val id = ProfileAddressing.runtimeProviderId(profile)
        val loaded = ProfileRoutes(PiConfigSnapshot(profiles = listOf(profile)), mapOf(id to entry))
        val route = loaded.route(profile)!!
        assertEquals("https://api.deepseek.com", route.baseUrl)
        assertTrue(route.matches(JsonObject(model + ("provider" to kotlinx.serialization.json.JsonPrimitive(id)))))
        assertFalse(route.matches(JsonObject(stale + ("provider" to kotlinx.serialization.json.JsonPrimitive(id)))))
        assertFalse(route.copy(api = "anthropic-messages").matches(JsonObject(model + ("provider" to kotlinx.serialization.json.JsonPrimitive(id)))))
        assertTrue(loaded.canUse(profile))
        assertFalse(loaded.canUse(profile.copy(apiKey = "rotated")))
        assertFalse(loaded.canUse(profile.copy(baseUrl = "https://relay.example/v1")))
        assertFalse(loaded.canUse(profile.copy(modelId = "missing")))
    }

    @Test
    fun `an uncatalogued id is not invented for an ambiguous provider`() {
        val first = json("""{"api":"openai-completions","baseUrl":"https://api.example/v1"}""")
        val second = json("""{"api":"anthropic-messages","baseUrl":"https://api.example"}""")
        assertNull(isolatedNativeProfile(profile, mapOf("first" to first, "second" to second), emptyMap()))
    }

    private fun deepseekFact(compat: String = """{"supportsStore":false,"maxTokensField":"max_tokens","requiresReasoningContentOnAssistantMessages":true,"thinkingFormat":"deepseek","supportsStrictMode":true,"supportsMidConvoSystemMessages":true}""") = json(
        """
        {
          "id": "deepseek-flash",
          "api": "openai-completions",
          "baseUrl": "https://api.deepseek.com",
          "reasoning": true,
          "thinkingLevelMap": {"minimal": null, "low": "low", "medium": null, "high": "high", "max": "max"},
          "input": ["text", "image"],
          "contextWindow": 1000000,
          "maxTokens": 384000,
          "compat": $compat
        }
        """.trimIndent(),
    )

    private fun projectedModel(profile: ModelProfile = this.profile, fact: JsonObject = deepseekFact()): JsonObject =
        isolatedNativeProfile(
            profile,
            mapOf("deepseek-flash" to fact),
            mapOf("deepseek-flash" to fact),
        )!!["models"]!!.jsonArray.single().jsonObject

    @Test
    fun `an official DeepSeek profile keeps the official dialect`() {
        val compat = projectedModel()["compat"]!!.jsonObject
        assertEquals("deepseek", compat["thinkingFormat"]!!.jsonPrimitive.content)
        assertFalse("supportsReasoningEffort" in compat)
        assertEquals(true, compat["supportsStrictMode"]!!.jsonPrimitive.boolean)
        val levels = projectedModel()["thinkingLevelMap"]!!.jsonObject
        assertFalse("off" in levels)
    }

    @Test
    fun `a relay in front of DeepSeek is asked with reasoning_effort alone and no strict tools`() {
        // cf.api.fan's DeepSeek relay rejects a request carrying both `thinking` and
        // `reasoning_effort`; pi-ai's `openai` format sends only the latter, and `off`
        // needs an explicit `none` because that format has no `thinking.type` switch.
        // The native `supportsStrictMode: true` cannot travel either: pi-ai marks the
        // four constrained-sampling built-ins strict and leaves grep/find/ls non-strict,
        // and a relay enforcing DeepSeek's strict rule rejects the mixed request.
        val model = projectedModel(profile.copy(baseUrl = "https://cf.api.fan/v1"))
        val compat = model["compat"]!!.jsonObject
        assertEquals("openai", compat["thinkingFormat"]!!.jsonPrimitive.content)
        assertEquals(true, compat["supportsReasoningEffort"]!!.jsonPrimitive.boolean)
        assertEquals("max_tokens", compat["maxTokensField"]!!.jsonPrimitive.content)
        assertEquals(false, compat["supportsStore"]!!.jsonPrimitive.boolean)
        assertEquals(
            true,
            compat["requiresReasoningContentOnAssistantMessages"]!!.jsonPrimitive.boolean,
        )
        assertEquals(false, compat["supportsStrictMode"]!!.jsonPrimitive.boolean)
        assertEquals(true, compat["supportsMidConvoSystemMessages"]!!.jsonPrimitive.boolean)
        val levels = model["thinkingLevelMap"]!!.jsonObject
        assertEquals("none", levels["off"]!!.jsonPrimitive.content)
        assertEquals("max", levels["max"]!!.jsonPrimitive.content)
        assertEquals("https://cf.api.fan/v1", model["baseUrl"]!!.jsonPrimitive.content)
        assertEquals("openai-completions", model["api"]!!.jsonPrimitive.content)
    }

    @Test
    fun `an explicit official origin is not treated as a relay`() {
        val compat = projectedModel(profile.copy(baseUrl = "https://api.deepseek.com/v1"))["compat"]!!.jsonObject
        assertEquals("deepseek", compat["thinkingFormat"]!!.jsonPrimitive.content)
        assertFalse("supportsReasoningEffort" in compat)
    }

    @Test
    fun `a relay model that never sends reasoning_effort is left alone`() {
        // Xiaomi's compat pins supportsReasoningEffort=false: it sends only `thinking.type`,
        // which the relay accepts, and switching it to `reasoning_effort` would ask for a
        // field its host does not understand.
        val fact = deepseekFact(
            """{"thinkingFormat":"deepseek","supportsReasoningEffort":false,"maxTokensField":"max_tokens"}""",
        )
        val model = projectedModel(profile.copy(baseUrl = "https://cf.api.fan/v1"), fact)
        val compat = model["compat"]!!.jsonObject
        assertEquals("deepseek", compat["thinkingFormat"]!!.jsonPrimitive.content)
        assertEquals(false, compat["supportsReasoningEffort"]!!.jsonPrimitive.boolean)
        assertFalse("off" in model["thinkingLevelMap"]!!.jsonObject)
    }

    @Test
    fun `a relayed second profile copies the same dialect fix for every model`() {
        val relay = profile.copy(provider = "deepseek", baseUrl = "https://cf.api.fan/v1")
        val entry = builtInProviderObject(
            relay.copy(modelId = "deepseek-flash", models = listOf("deepseek-flash", "deepseek-v4-pro")),
            mapOf("deepseek-flash" to deepseekFact(), "deepseek-v4-pro" to deepseekFact()),
        )!!
        for (model in entry["models"]!!.jsonArray) {
            val obj = model.jsonObject
            val compat = obj["compat"]?.jsonObject ?: error("model has no compat: $obj")
            assertEquals("openai", compat["thinkingFormat"]!!.jsonPrimitive.content)
            assertEquals(false, compat["supportsStrictMode"]!!.jsonPrimitive.boolean)
            assertEquals("none", obj["thinkingLevelMap"]!!.jsonObject["off"]!!.jsonPrimitive.content)
        }
        // The official profile still gets the native dialect even when it is the first one.
        val official = builtInProviderObject(
            profile.copy(modelId = "deepseek-flash"),
            mapOf("deepseek-flash" to deepseekFact()),
        )!!
        val compat = official["models"]!!.jsonArray.single().jsonObject["compat"]!!.jsonObject
        assertEquals("deepseek", compat["thinkingFormat"]!!.jsonPrimitive.content)
    }

    @Test
    fun `network diagnosis distinguishes trust and name problems without echoing details`() {
        val trust = SSLHandshakeException("Trust anchor for certification path not found")
        assertEquals(ProviderNetworkFailure.Certificate, providerNetworkFailure(trust))
        assertEquals(ProviderNetworkFailure.Hostname, providerNetworkFailure("ERR_TLS_CERT_ALTNAME_INVALID"))
        assertEquals(ProviderNetworkFailure.Dns, providerNetworkFailure("getaddrinfo ENOTFOUND host"))
        assertEquals(ProviderNetworkFailure.Timeout, providerNetworkFailure("UND_ERR_CONNECT_TIMEOUT"))
        assertEquals(ProviderNetworkFailure.Connection, providerNetworkFailure("Connection error."))
        assertEquals(401, providerAuthStatus("401 body with reflected credential"))
        assertNull(providerAuthStatus("model has 401 tokens"))
        assertEquals("relay.example", endpointHost("https://relay.example:8443/private?key=secret"))
        assertNull(endpointHost("https://user:secret@relay.example/v1"))
    }
}
