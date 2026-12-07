package ir.salisec.autosender.data

import org.json.JSONArray
import org.json.JSONObject

const val GOOGLE_CHAT_ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions"
const val DEEPSEEK_CHAT_ENDPOINT = "https://api.deepseek.com/chat/completions"
const val GROQ_CHAT_ENDPOINT = "https://api.groq.com/openai/v1/chat/completions"
const val OPENROUTER_CHAT_ENDPOINT = "https://openrouter.ai/api/v1/chat/completions"

/**
 * Every provider here speaks the OpenAI chat-completions dialect, so one client
 * ([ir.salisec.autosender.ai.AiClient]) serves all of them.
 *
 * Two families exist:
 *  - the four built-in providers ([BUILTIN]) shipped with earlier versions; their settings keep the
 *    legacy storage layout so existing installs need no migration;
 *  - providers the user adds at runtime ([AddedProvider], stored in [Settings.addedProviders]): either
 *    cloned from the preset catalog ([ProviderCatalog]) or fully custom (any HTTPS OpenAI-compatible
 *    endpoint). Each one keeps its own key, endpoint, model and advanced options.
 */
data class AiProvider(
    val id: String,
    /** Full display name (settings screen). */
    val title: String,
    /** Short label for status chips. */
    val shortName: String,
    val defaultEndpoint: String,
    val keyPlaceholder: String,
    /** Page where the user creates a key; blank when there is none to point to. */
    val keyUrl: String,
    /** Free daily quota tier: quota-aware retries and cross-provider fallback matter here. */
    val freeTier: Boolean,
    /** Used only when model discovery fails and nothing is stored yet. */
    val fallbackModel: String,
    val hint: String,
    /** true for providers the user added (editable name, deletable). */
    val custom: Boolean = false
) {
    companion object {
        val HCNSEC = AiProvider(
            id = "HCNSEC",
            title = "hcnsec",
            shortName = "hcnsec",
            defaultEndpoint = HCNS_CHAT_ENDPOINT,
            keyPlaceholder = "sk-...",
            keyUrl = "",
            freeTier = false,
            fallbackModel = "gpt-4o",
            hint = "پرووایدر اعتباری (سازگار با OpenAI)؛ همان تنظیمات قبلی."
        )
        val GOOGLE = AiProvider(
            id = "GOOGLE",
            title = "Google AI Studio (Gemini)",
            shortName = "Gemini",
            defaultEndpoint = GOOGLE_CHAT_ENDPOINT,
            keyPlaceholder = "AIza...",
            keyUrl = "https://aistudio.google.com/apikey",
            freeTier = true,
            fallbackModel = "gemini-3.1-flash-lite",
            hint = "سطح رایگان با سقف روزانه/دقیقه‌ای جدا برای هر مدل. سقف‌ها زیاد تغییر می‌کنند؛ اگر مدل قوی‌تر سهمیه رایگان نداشته باشد، برنامه خودکار سراغ مدل بعدی می‌رود. توجه: در سطح رایگان، گوگل ممکن است از ورودی‌ها برای بهبود محصولاتش استفاده کند."
        )
        val GROQ = AiProvider(
            id = "GROQ",
            title = "Groq",
            shortName = "Groq",
            defaultEndpoint = GROQ_CHAT_ENDPOINT,
            keyPlaceholder = "gsk_...",
            keyUrl = "https://console.groq.com/keys",
            freeTier = true,
            fallbackModel = "openai/gpt-oss-120b",
            hint = "سطح رایگان با سقف درخواست و توکن در دقیقه و در روز برای هر مدل؛ بسیار سریع. وقتی سقف روزانهٔ یک مدل پر شود، مدل بعدی امتحان می‌شود."
        )
        val OPENROUTER = AiProvider(
            id = "OPENROUTER",
            title = "OpenRouter (فقط مدل‌های :free)",
            shortName = "OpenRouter",
            defaultEndpoint = OPENROUTER_CHAT_ENDPOINT,
            keyPlaceholder = "sk-or-...",
            keyUrl = "https://openrouter.ai/keys",
            freeTier = true,
            fallbackModel = "openrouter/free",
            hint = "مسیریاب رسمی مدل‌های رایگان؛ هر درخواست به یک مدل رایگان سازگار هدایت می‌شود. سقف سطح رایگان فعلی: ۲۰ درخواست در دقیقه و ۵۰ درخواست در روز؛ درخواست‌های ناموفق هم ممکن است در سقف روزانه محاسبه شوند. مدل‌ها و محدودیت‌ها متغیرند. پیش از ارسال گزارش یا داده حساس، سیاست نگهداری داده ارائه‌دهنده نهایی را بررسی کنید."
        )

        /** Providers shipped with the app, in fallback order. */
        val BUILTIN: List<AiProvider> = listOf(HCNSEC, GOOGLE, GROQ, OPENROUTER)

        /** Resolves a built-in provider id; unknown ids fall back to HCNSEC (see [Settings.providerById] for added ones). */
        fun fromId(id: String?): AiProvider =
            BUILTIN.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) } ?: HCNSEC
    }
}

/** Key + endpoint + model state of one provider. Stored encrypted by [Prefs]. */
data class ProviderConfig(
    val key: String = "",
    val endpoint: String = "",
    val model: String = "",
    val reviewModel: String = "",
    val verified: Boolean = false,
    /** Comma-separated model ids discovered by the last probe, strongest first. */
    val availableModels: String = "",
    /**
     * Advanced options, editable for providers the user added (the four built-ins keep defaults).
     * Blank or "Authorization" = `Authorization: Bearer <key>`; any other header name (api-key,
     * x-api-key, ...) receives the raw key instead.
     */
    val authHeader: String = "",
    /** Extra request headers, one `Name: value` per line (blank lines and `#` comments ignored). */
    val extraHeaders: String = "",
    /** Full URL of the models list; blank = derived from [endpoint] (`.../models`). */
    val modelsUrl: String = ""
) {
    fun availableList(): List<String> =
        availableModels.split(',').map { it.trim() }.filter { it.isNotEmpty() }

    /** Valid `Name: value` pairs from [extraHeaders]; malformed lines are skipped. */
    fun extraHeaderPairs(): List<Pair<String, String>> = parseHeaderLines(extraHeaders)
}

private val HEADER_NAME = Regex("^[A-Za-z0-9!#\$%&'*+.^_`|~-]+\$")

/** Parses `Name: value` lines. Names must be valid HTTP tokens; values are trimmed and non-empty. */
fun parseHeaderLines(raw: String): List<Pair<String, String>> =
    raw.lines().mapNotNull { line ->
        val t = line.trim()
        if (t.isEmpty() || t.startsWith("#")) return@mapNotNull null
        val idx = t.indexOf(':')
        if (idx <= 0) return@mapNotNull null
        val name = t.substring(0, idx).trim()
        val value = t.substring(idx + 1).trim()
        if (value.isEmpty() || !HEADER_NAME.matches(name)) null else name to value
    }

/** A provider the user added at runtime (from the catalog or fully custom) plus its own settings. */
data class AddedProvider(
    val provider: AiProvider,
    val config: ProviderConfig = ProviderConfig(endpoint = provider.defaultEndpoint)
)

/** One entry of the preset catalog: a ready-made connection profile the user can clone. */
data class ProviderPreset(
    val title: String,
    val endpoint: String,
    val keyPlaceholder: String,
    val keyUrl: String,
    val freeTier: Boolean = false,
    val fallbackModel: String = ""
)

/**
 * Connection profiles for popular OpenAI-compatible providers. The catalog provides endpoints only,
 * not credits: each provider controls its own pricing, free quota and terms. Models are discovered
 * from the provider's `/models` list, so presets do not hard-code model names (except as a last resort).
 */
object ProviderCatalog {
    private const val CATALOG_HINT =
        "پروفایل اتصال سازگار با OpenAI. قیمت، سهمیهٔ رایگان و شرایط استفاده را فقط در داشبورد رسمی همین سرویس بررسی کنید."

    val presets: List<ProviderPreset> = listOf(
        ProviderPreset("OpenAI", "https://api.openai.com/v1/chat/completions", "sk-...", "https://platform.openai.com/api-keys", false, "gpt-4o-mini"),
        ProviderPreset("DeepSeek", DEEPSEEK_CHAT_ENDPOINT, "sk-...", "https://platform.deepseek.com/api_keys", false, "deepseek-flash"),
        ProviderPreset("Mistral", "https://api.mistral.ai/v1/chat/completions", "...", "https://console.mistral.ai/api-keys", false, "mistral-small-latest"),
        ProviderPreset("xAI (Grok)", "https://api.x.ai/v1/chat/completions", "xai-...", "https://console.x.ai", false, "grok-4.6"),
        ProviderPreset("Cerebras", "https://api.cerebras.ai/v1/chat/completions", "csk-...", "https://cloud.cerebras.ai", false, "zai-glm-4.7"),
        ProviderPreset("SambaNova", "https://api.sambanova.ai/v1/chat/completions", "...", "https://cloud.sambanova.ai/apis", false, "GLM-5.3"),
        ProviderPreset("Together AI", "https://api.together.ai/v1/chat/completions", "...", "https://api.together.ai/settings/api-keys", false, "Qwen/Qwen3.5-9B"),
        ProviderPreset("DeepInfra", "https://api.deepinfra.com/v1/openai/chat/completions", "...", "https://deepinfra.com/dash/api_keys", false, "deepseek-ai/DeepSeek-V4-Flash-0731"),
        ProviderPreset("Fireworks AI", "https://api.fireworks.ai/inference/v1/chat/completions", "fw_...", "https://fireworks.ai/account/api-keys", false, "accounts/fireworks/models/muse-spark-open"),
        ProviderPreset("NVIDIA NIM", "https://integrate.api.nvidia.com/v1/chat/completions", "nvapi-...", "https://build.nvidia.com", false, "deepseek-ai/deepseek-v4-flash"),
        ProviderPreset("Hugging Face", "https://router.huggingface.co/v1/chat/completions", "hf_...", "https://huggingface.co/settings/tokens", false, "meta-llama/Meta-Llama-3-8B-Instruct"),
        ProviderPreset("Cohere", "https://api.cohere.ai/compatibility/v1/chat/completions", "...", "https://dashboard.cohere.com/api-keys", false, "command-a-plus-05-2026")
    )

    /** Builds a new [AddedProvider] from a preset; [id] must be unique among all providers. */
    fun instantiate(preset: ProviderPreset, id: String): AddedProvider = AddedProvider(
        AiProvider(
            id = id,
            title = preset.title,
            shortName = preset.title.take(18),
            defaultEndpoint = preset.endpoint,
            keyPlaceholder = preset.keyPlaceholder,
            keyUrl = preset.keyUrl,
            freeTier = preset.freeTier,
            fallbackModel = preset.fallbackModel,
            hint = CATALOG_HINT,
            custom = true
        )
    )

    /** A blank custom provider: the user supplies name, endpoint and key. */
    fun blankCustom(id: String, title: String): AddedProvider = AddedProvider(
        AiProvider(
            id = id,
            title = title,
            shortName = title.take(18),
            defaultEndpoint = "",
            keyPlaceholder = "API key",
            keyUrl = "",
            freeTier = false,
            fallbackModel = "",
            hint = "هر API سازگار با OpenAI Chat Completions: نشانی HTTPS را ترجیح دهید؛ HTTP فقط برای سرور محلی/آزمایشی و پس از فعال‌سازی اجازه HTTP در تنظیمات شبکه. کلید و هدرهای احراز هویت اختصاصی نیز پشتیبانی می‌شوند.",
            custom = true
        )
    )
}

/** Stable unique id for a newly added provider. */
fun newProviderId(existing: Collection<String>, nowMs: Long = System.currentTimeMillis()): String {
    var n = nowMs
    var id = "ADD" + n.toString(36).uppercase()
    while (existing.any { it.equals(id, ignoreCase = true) }) {
        n++
        id = "ADD" + n.toString(36).uppercase()
    }
    return id
}

/** JSON (de)serialization of [Settings.addedProviders]; the result is stored inside encrypted prefs. */
object AddedProviderCodec {
    fun encode(list: List<AddedProvider>): String {
        val arr = JSONArray()
        list.forEach { a ->
            val p = a.provider
            val c = a.config
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("title", p.title)
                    .put("shortName", p.shortName)
                    .put("defaultEndpoint", p.defaultEndpoint)
                    .put("keyPlaceholder", p.keyPlaceholder)
                    .put("keyUrl", p.keyUrl)
                    .put("freeTier", p.freeTier)
                    .put("fallbackModel", p.fallbackModel)
                    .put("hint", p.hint)
                    .put("key", c.key)
                    .put("endpoint", c.endpoint)
                    .put("model", c.model)
                    .put("reviewModel", c.reviewModel)
                    .put("verified", c.verified)
                    .put("availableModels", c.availableModels)
                    .put("authHeader", c.authHeader)
                    .put("extraHeaders", c.extraHeaders)
                    .put("modelsUrl", c.modelsUrl)
            )
        }
        return arr.toString()
    }

    /** Never throws: malformed JSON yields an empty list; entries with blank/duplicate/built-in ids are dropped. */
    fun decode(raw: String?): List<AddedProvider> {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return emptyList()
        val arr = try { JSONArray(text) } catch (_: Exception) { return emptyList() }
        val seen = AiProvider.BUILTIN.map { it.id.lowercase() }.toMutableSet()
        val out = mutableListOf<AddedProvider>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id", "").trim()
            if (id.isEmpty() || !seen.add(id.lowercase())) continue
            val title = o.optString("title", "").trim().ifBlank { "پرووایدر سفارشی" }
            val defaultEndpoint = o.optString("defaultEndpoint", "").trim()
            val provider = AiProvider(
                id = id,
                title = title,
                shortName = o.optString("shortName", "").trim().ifBlank { title.take(18) },
                defaultEndpoint = defaultEndpoint,
                keyPlaceholder = o.optString("keyPlaceholder", "").ifBlank { "API key" },
                keyUrl = o.optString("keyUrl", ""),
                freeTier = o.optBoolean("freeTier", false),
                fallbackModel = o.optString("fallbackModel", ""),
                hint = o.optString("hint", ""),
                custom = true
            )
            val config = ProviderConfig(
                key = o.optString("key", ""),
                endpoint = normalizeChatEndpoint(o.optString("endpoint", ""), defaultEndpoint),
                model = o.optString("model", ""),
                reviewModel = o.optString("reviewModel", ""),
                verified = o.optBoolean("verified", false),
                availableModels = o.optString("availableModels", ""),
                authHeader = o.optString("authHeader", ""),
                extraHeaders = o.optString("extraHeaders", ""),
                modelsUrl = o.optString("modelsUrl", "")
            )
            out.add(AddedProvider(provider, config))
        }
        return out
    }
}

/**
 * Accepts a full chat-completions URL, a base URL ("https://api.groq.com/openai/v1"), or just a
 * host, and returns the full `.../chat/completions` URL. Blank input falls back to [default].
 */
fun normalizeChatEndpoint(raw: String?, default: String): String {
    var v = raw?.trim().orEmpty()
    if (v.isBlank()) return default
    if (!v.startsWith("http://", ignoreCase = true) && !v.startsWith("https://", ignoreCase = true)) {
        v = "https://$v"
    }
    v = v.trimEnd('/')
    if (v.endsWith("/chat/completions")) return v
    val afterScheme = v.substringAfter("://")
    if (!afterScheme.contains('/')) {
        // Host only: keep the provider's own path when it is the same host, otherwise assume /v1.
        val host = afterScheme.lowercase()
        val defaultHost = default.substringAfter("://").substringBefore('/').lowercase()
        return if (host == defaultHost) default else "$v/v1/chat/completions"
    }
    return "$v/chat/completions"
}
