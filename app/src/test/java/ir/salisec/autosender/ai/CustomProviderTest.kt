package ir.salisec.autosender.ai

import ir.salisec.autosender.data.AddedProvider
import ir.salisec.autosender.data.AddedProviderCodec
import ir.salisec.autosender.data.AiProvider
import ir.salisec.autosender.data.ProviderCatalog
import ir.salisec.autosender.data.ProviderConfig
import ir.salisec.autosender.data.Settings
import ir.salisec.autosender.data.newProviderId
import ir.salisec.autosender.data.normalizeChatEndpoint
import ir.salisec.autosender.data.parseHeaderLines
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomProviderTest {

    private val client = AiClient(okhttp3.OkHttpClient())

    private fun catalogProvider(id: String = "ADD1", key: String = "k"): AddedProvider {
        val a = ProviderCatalog.instantiate(ProviderCatalog.presets.first(), id)
        return a.copy(config = a.config.copy(key = key))
    }

    private fun customProvider(id: String = "ADD2", key: String = "k", endpoint: String = ""): AddedProvider {
        val b = ProviderCatalog.blankCustom(id, "My API")
        return b.copy(config = b.config.copy(key = key, endpoint = endpoint))
    }

    // ---- catalog ------------------------------------------------------------------------------

    @Test fun catalogPresetsAreHttpsChatCompletionsEndpoints() {
        assertTrue(ProviderCatalog.presets.isNotEmpty())
        ProviderCatalog.presets.forEach { p ->
            assertTrue(p.title, p.endpoint.startsWith("https://"))
            assertTrue(p.title, p.endpoint.endsWith("/chat/completions"))
            assertEquals(p.endpoint, normalizeChatEndpoint(p.endpoint, p.endpoint))
        }
        assertEquals(ProviderCatalog.presets.size, ProviderCatalog.presets.map { it.title }.toSet().size)
    }

    @Test fun updatedDeepSeekAndTogetherHostsMatchVendorDocumentation() {
        val deepSeek = ProviderCatalog.presets.first { it.title == "DeepSeek" }
        val together = ProviderCatalog.presets.first { it.title == "Together AI" }
        assertEquals("https://api.deepseek.com/chat/completions", deepSeek.endpoint)
        assertEquals("deepseek-flash", deepSeek.fallbackModel)
        assertEquals("https://api.together.ai/v1/chat/completions", together.endpoint)
    }

    @Test fun instantiatedPresetCarriesItsOwnEndpointAndIsCustom() {
        val a = catalogProvider()
        assertTrue(a.provider.custom)
        assertEquals(a.provider.defaultEndpoint, a.config.endpoint)
        assertEquals(ProviderCatalog.presets.first().title, a.provider.title)
    }

    @Test fun newProviderIdsAreUnique() {
        assertEquals("ADD1", newProviderId(emptyList(), 1L))
        assertEquals("ADD2", newProviderId(listOf("add1"), 1L))
    }

    // ---- persistence codec ---------------------------------------------------------------------

    @Test fun codecRoundTripKeepsEveryField() {
        val a = catalogProvider()
        val withAdvanced = a.copy(
            config = a.config.copy(
                model = "gpt-4o-mini",
                reviewModel = "gpt-4o",
                verified = true,
                availableModels = "gpt-4o,gpt-4o-mini",
                authHeader = "api-key",
                extraHeaders = "X-Org: acme\nX-Trace: 1",
                modelsUrl = "https://example.com/v1/models"
            )
        )
        val b = customProvider(key = "secret", endpoint = "https://relay.example.com/v1/chat/completions")
        val decoded = AddedProviderCodec.decode(AddedProviderCodec.encode(listOf(withAdvanced, b)))
        assertEquals(listOf(withAdvanced, b), decoded)
    }

    @Test fun decodeIsLenientAndNeverReturnsBuiltinOrDuplicateIds() {
        assertTrue(AddedProviderCodec.decode(null).isEmpty())
        assertTrue(AddedProviderCodec.decode("").isEmpty())
        assertTrue(AddedProviderCodec.decode("not json").isEmpty())
        val raw = """[{"id":"A1","title":"One"},{"id":"a1","title":"Dup"},{"id":"GROQ","title":"Hijack"},{"id":""},5]"""
        val out = AddedProviderCodec.decode(raw)
        assertEquals(1, out.size)
        assertEquals("A1", out[0].provider.id)
        assertEquals("One", out[0].provider.title)
        assertTrue(out[0].provider.custom)
    }

    // ---- Settings integration ------------------------------------------------------------------

    @Test fun addedProvidersJoinTheChainAfterBuiltins() {
        val a = catalogProvider("ADD1", "oa")
        val b = customProvider("ADD2", "k", "https://x.example.com/v1/chat/completions")
        val s = Settings(groq = ProviderConfig(key = "q"), addedProviders = listOf(a, b), freeOnlyAi = false)
        assertEquals(listOf(AiProvider.GROQ, a.provider, b.provider), s.aiProviderChain())
        assertEquals(
            listOf(b.provider, AiProvider.GROQ, a.provider),
            s.copy(aiProvider = "ADD2").aiProviderChain()
        )
        assertEquals(listOf(b.provider), s.copy(aiProvider = "ADD2", aiFallbackEnabled = false, freeOnlyAi = false).aiProviderChain())
    }

    @Test fun customProviderNeedsAnEndpointToBeUsable() {
        val noEndpoint = customProvider(key = "k", endpoint = "")
        assertFalse(Settings(addedProviders = listOf(noEndpoint), freeOnlyAi = false).hasAiKey())
        val ready = customProvider(key = "k", endpoint = "https://x.example.com/v1/chat/completions")
        assertTrue(Settings(addedProviders = listOf(ready), freeOnlyAi = false).hasAiKey())
    }

    @Test fun configOfAnAddedProviderIsReadAndWrittenInPlace() {
        val a = catalogProvider("ADD1", "oa")
        val b = customProvider("ADD2", "k", "https://x.example.com/v1/chat/completions")
        val s = Settings(addedProviders = listOf(a, b))
        val next = s.withConfig(a.provider, s.config(a.provider).copy(model = "gpt-x"))
        assertEquals("gpt-x", next.config(a.provider).model)
        assertEquals("oa", next.config(a.provider).key)
        assertEquals(s.config(b.provider), next.config(b.provider))
    }

    @Test fun providerLookupIsCaseInsensitiveAndFallsBackToHcnsec() {
        val a = catalogProvider("ADD1")
        val s = Settings(addedProviders = listOf(a))
        assertEquals(a.provider, s.providerById("add1"))
        assertEquals(AiProvider.GROQ, s.providerById("groq"))
        assertEquals(AiProvider.HCNSEC, s.providerById("gone"))
        assertNull(s.providerByIdOrNull("gone"))
        assertEquals(a.provider, s.copy(aiProvider = "ADD1").provider())
    }

    @Test fun probeResultGoesToTheAddedProviderAndIsDroppedWhenItWasDeleted() {
        val a = catalogProvider("ADD1", "oa")
        val probe = ModelProbeResult(
            selectedModel = "gpt-4o",
            reviewModel = "gpt-4o-mini",
            availableModels = listOf("gpt-4o", "gpt-4o-mini"),
            latencyMs = 5,
            probedCandidates = listOf("gpt-4o"),
            provider = "ADD1"
        )
        val next = Settings(addedProviders = listOf(a)).withProbe(probe)
        assertEquals("gpt-4o", next.config(a.provider).model)
        assertEquals("gpt-4o-mini", next.config(a.provider).reviewModel)
        assertTrue(next.config(a.provider).verified)
        // provider removed while the probe was running: nothing else may be touched
        assertEquals(Settings(), Settings().withProbe(probe))
    }

    // ---- request headers ------------------------------------------------------------------------

    @Test fun extraHeaderLinesAreParsedLeniently() {
        val raw = "X-Title: My App\n\n# comment\nbad line\n:novalue\nName-Only:\nHTTP-Referer: https://e.com/a:b\nin valid: x"
        assertEquals(
            listOf("X-Title" to "My App", "HTTP-Referer" to "https://e.com/a:b"),
            parseHeaderLines(raw)
        )
        assertTrue(ProviderConfig().extraHeaderPairs().isEmpty())
    }

    @Test fun providerSpecificTokenDialectUsesDocumentedCompletionField() {
        val cerebras = ProviderCatalog.instantiate(
            ProviderCatalog.presets.first { it.title == "Cerebras" },
            "CEREBRAS_TEST"
        ).provider
        assertTrue(client.usesCompletionTokenParam(AiProvider.GROQ, "openai/gpt-oss-120b"))
        assertTrue(client.usesCompletionTokenParam(cerebras, "zai-glm-4.7"))
        assertFalse(client.usesCompletionTokenParam(AiProvider.GOOGLE, "gemini-3.1-flash-lite"))
        val cohere = ProviderCatalog.instantiate(
            ProviderCatalog.presets.first { it.title == "Cohere" },
            "COHERE_TEST"
        ).provider
        assertFalse(client.usesCompletionTokenParam(cohere, "command-a-plus-05-2026"))
    }

    @Test fun catalogEndpointsAndFallbacksMatchCurrentProviderContracts() {
        val together = ProviderCatalog.presets.first { it.title == "Together AI" }
        assertEquals("https://api.together.ai/v1/chat/completions", together.endpoint)
        assertEquals("Qwen/Qwen3.5-9B", together.fallbackModel)

        val deepseek = ProviderCatalog.presets.first { it.title == "DeepSeek" }
        assertEquals("deepseek-flash", deepseek.fallbackModel)

        val cerebras = ProviderCatalog.presets.first { it.title == "Cerebras" }
        assertEquals("zai-glm-4.7", cerebras.fallbackModel)

        val cohere = ProviderCatalog.presets.first { it.title == "Cohere" }
        assertEquals("https://api.cohere.ai/compatibility/v1/chat/completions", cohere.endpoint)
        assertEquals("command-a-plus-05-2026", cohere.fallbackModel)
    }

    @Test fun cohereCompatibilityMapsSystemToDeveloperRole() {
        val input = org.json.JSONArray()
            .put(org.json.JSONObject().put("role", "system").put("content", "system instructions"))
            .put(org.json.JSONObject().put("role", "user").put("content", "hello"))
        val adapted = client.adaptMessagesForProvider(
            ProviderCatalog.instantiate(
                ProviderCatalog.presets.first { it.title == "Cohere" },
                "COHERE_TEST"
            ).provider,
            "https://api.cohere.ai/compatibility/v1/chat/completions",
            input
        )
        assertEquals("developer", adapted.getJSONObject(0).getString("role"))
        assertEquals("user", adapted.getJSONObject(1).getString("role"))
    }

    // ---- model catalogs of other providers ------------------------------------------------------

    @Test fun togetherStyleBareArrayIsParsedAndNonChatTypesDropped() {
        val raw = """[{"id":"meta-llama/Llama-3.3-70B-Instruct-Turbo","type":"chat"},
            {"id":"BAAI/bge-base-en-v1.5","type":"embedding"},{"id":"black-forest-labs/FLUX.1-schnell","type":"image"}]"""
        val parsed = client.parseModelList(catalogProvider().provider, raw)
        assertEquals(listOf("meta-llama/Llama-3.3-70B-Instruct-Turbo"), parsed)
    }

    @Test fun cohereStyleNamesAndPlainStringListsAreParsed() {
        val cohere = """{"models":[{"name":"command-a-03-2025"},{"name":"embed-v4.0"}]}"""
        val parsed = client.parseModelList(catalogProvider().provider, cohere)
        assertEquals(listOf("command-a-03-2025", "embed-v4.0"), parsed)
        assertEquals(listOf("command-a-03-2025"), client.rankModels(parsed))
        assertEquals(
            listOf("a-model", "b-model"),
            client.parseModelList(catalogProvider().provider, """["a-model","b-model"]""")
        )
    }

    // ---- OpenAI-style parameter dialect (max_completion_tokens / fixed temperature) --------------

    @Test fun parameterDialectIsLearnedFromBadRequestAnswers() {
        val p = AiProvider.HCNSEC
        val tokens = """{"error":{"message":"Unsupported parameter: 'max_tokens' is not supported with this model. Use 'max_completion_tokens' instead."}}"""
        assertTrue(client.learnQuirks(p, "o3-test", tokens))
        assertFalse(client.learnQuirks(p, "o3-test", tokens))
        val temp = "Unsupported value: 'temperature' does not support 0.65 with this model. Only the default (1) value is supported."
        assertTrue(client.learnQuirks(p, "o3-test", temp))
        // unrelated 400s teach nothing
        assertFalse(client.learnQuirks(p, "gpt-4o-test", "invalid api key"))
        assertFalse(client.learnQuirks(p, "gpt-4o-test", """{"error":"max_completion_tokens is too large"}"""))
    }
}
