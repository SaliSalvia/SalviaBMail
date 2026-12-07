package ir.salisec.autosender.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

// You.com moved the Search API to https://api.ydc-index.io/search (the old
// https://ydc-index.io/v1/search host stopped accepting requests). Stored values
// are migrated by [Prefs.migrateYouEndpoint] so existing installs keep working.
const val YOU_SEARCH_ENDPOINT = "https://api.ydc-index.io/search"
const val HCNS_CHAT_ENDPOINT = "https://api.hcnsec.cn/v1/chat/completions"

/** All app settings + secrets, encrypted at rest (AES, device-bound). */
data class Settings(
    // first-run Thunderbird wizard tracking
    val accountSetupDone: Boolean = false,
    // identity
    val fromName: String = "SaliSecure Security Team",
    val fromEmail: String = "",
    val replyTo: String = "",
    val signature: String = "SaliSecure Security Research Team\nhttps://salisec.ir",
    // hcnsec (OpenAI-compatible)
    val hcnsKey: String = "",
    val hcnsEndpoint: String = HCNS_CHAT_ENDPOINT,
    val hcnsModel: String = "",
    val hcnsReviewModel: String = "",
    val autoSelectBestModel: Boolean = true,
    val hcnsModelVerified: Boolean = false,
    val hcnsAvailableModels: String = "",
    val enableCriticPass: Boolean = true,
    val maxAiCallsPerEmail: Int = 3,
    // AI provider choice: HCNSEC | GOOGLE | GROQ | OPENROUTER | id of an added provider (each keeps its own key + model state;
    // the hcns* fields above are the HCNSEC provider's state, kept as-is for existing installs)
    val aiProvider: String = "HCNSEC",
    // when the chosen provider fails or its free daily quota is used up, try the other keyed providers
    val aiFallbackEnabled: Boolean = true,
    /** When enabled, paid providers are never called; only providers explicitly marked free-tier are eligible. */
    val freeOnlyAi: Boolean = true,
    val google: ProviderConfig = ProviderConfig(endpoint = GOOGLE_CHAT_ENDPOINT),
    val groq: ProviderConfig = ProviderConfig(endpoint = GROQ_CHAT_ENDPOINT),
    val openRouter: ProviderConfig = ProviderConfig(endpoint = OPENROUTER_CHAT_ENDPOINT),
    // providers the user added (catalog presets or fully custom OpenAI-compatible endpoints)
    val addedProviders: List<AddedProvider> = emptyList(),
    // 4 Structural Reference Templates for hcnsec style & persuasion guidance
    val template1: String = "",
    val template2: String = "",
    val template3: String = "",
    val template4: String = "",
    // You.com (public business context only)
    val youKey: String = "",
    val youEndpoint: String = YOU_SEARCH_ENDPOINT,
    val youCount: Int = 6,
    val youVerified: Boolean = false,
    // opt-in network compatibility for VPN/proxy environments: also trust user-installed
    // CA certificates (many Iranian VPN/proxy setups terminate TLS with such a cert).
    // Default remains off: only system CAs are trusted.
    val trustUserCas: Boolean = false,
    // Plain HTTP is opt-in for local/test endpoints; HTTPS remains the default for all APIs.
    val allowInsecureHttpApis: Boolean = false,
    // sending: BREVO_API or SMTP
    val sendMode: String = "BREVO_API",
    val brevoKey: String = "",
    val smtpHost: String = "",
    val smtpPort: Int = 587,
    val smtpSecurity: String = "STARTTLS", // STARTTLS | SSL
    val smtpUser: String = "",
    val smtpPass: String = "",
    val dkimSelector: String = "",
    // inbound IMAP (Thunderbird-compatible)
    val imapHost: String = "",
    val imapPort: Int = 993,
    val imapSecurity: String = "SSL", // SSL | STARTTLS
    val imapUser: String = "",
    val imapPass: String = "",
    // pacing / deliverability hygiene
    val delaySeconds: Int = 75,
    val jitterSeconds: Int = 25,
    val dailyCap: Int = 100,
    val enforceBusinessHours: Boolean = false,
    val businessStartHour: Int = 9,
    val businessEndHour: Int = 17,
    // follow-up sequence cadence (days)
    val followUpDays1: Int = 2,
    val followUpDays2: Int = 7,
    // attachment policy
    val enforceTrialAttachments: Boolean = true,
    val maxAttachmentMb: Int = 4,
    val unsubscribeFooter: String = "اگر تمایلی به دریافت این گزارش‌ها ندارید، کافی است با واژه «حذف» پاسخ دهید؛ بلافاصله از فهرست حذف می‌شوید.",
    // suppression list (opt-out honouring), comma-separated emails and domains
    val suppressed: String = "",
    // persistent SAF URI to /storage/emulated/0/sitest
    val sitestFolderUri: String = ""
) {
    /** Non-blank structural templates (1..4) configured by user for hcnsec. */
    fun referenceTemplates(): List<Pair<Int, String>> = listOf(
        1 to template1.trim(),
        2 to template2.trim(),
        3 to template3.trim(),
        4 to template4.trim()
    ).filter { it.second.isNotBlank() }

    /** Built-in providers followed by the ones the user added (in the order they were added). */
    fun allProviders(): List<AiProvider> = AiProvider.BUILTIN + addedProviders.map { it.provider }

    /** Resolves any provider id (built-in or added); null when it does not exist (e.g. deleted meanwhile). */
    fun providerByIdOrNull(id: String?): AiProvider? {
        val t = id?.trim().orEmpty()
        if (t.isEmpty()) return null
        return allProviders().firstOrNull { it.id.equals(t, ignoreCase = true) }
    }

    /** Like [providerByIdOrNull]; unknown ids fall back to HCNSEC. */
    fun providerById(id: String?): AiProvider = providerByIdOrNull(id) ?: AiProvider.HCNSEC

    /** The provider selected in settings (unknown ids fall back to HCNSEC). */
    fun provider(): AiProvider = providerById(aiProvider)

    fun config(p: AiProvider): ProviderConfig = when (p.id) {
        AiProvider.HCNSEC.id -> ProviderConfig(
            key = hcnsKey,
            endpoint = hcnsEndpoint,
            model = hcnsModel,
            reviewModel = hcnsReviewModel,
            verified = hcnsModelVerified,
            availableModels = hcnsAvailableModels
        )
        AiProvider.GOOGLE.id -> google
        AiProvider.GROQ.id -> groq
        AiProvider.OPENROUTER.id -> openRouter
        else -> addedProviders.firstOrNull { it.provider.id == p.id }?.config
            ?: ProviderConfig(endpoint = p.defaultEndpoint)
    }

    fun withConfig(p: AiProvider, c: ProviderConfig): Settings = when (p.id) {
        AiProvider.HCNSEC.id -> copy(
            hcnsKey = c.key,
            hcnsEndpoint = c.endpoint,
            hcnsModel = c.model,
            hcnsReviewModel = c.reviewModel,
            hcnsModelVerified = c.verified,
            hcnsAvailableModels = c.availableModels
        )
        AiProvider.GOOGLE.id -> copy(google = c)
        AiProvider.GROQ.id -> copy(groq = c)
        AiProvider.OPENROUTER.id -> copy(openRouter = c)
        else -> copy(
            addedProviders = addedProviders.map { if (it.provider.id == p.id) it.copy(config = c) else it }
        )
    }

    fun activeConfig(): ProviderConfig = config(provider())

    /** A provider can be called only with a key and a resolvable endpoint. */
    fun isProviderUsable(p: AiProvider): Boolean {
        val c = config(p)
        return c.key.isNotBlank() && c.endpoint.ifBlank { p.defaultEndpoint }.isNotBlank()
    }

    /**
     * Providers to try, in order: the selected one first (if it is usable), then — when fallback is
     * enabled — every other usable provider (built-ins first, then added ones in creation order).
     * Empty = no AI key configured at all.
     */
    fun aiProviderChain(): List<AiProvider> {
        val active = provider()
        val keyed = allProviders().filter { isProviderUsable(it) && (!freeOnlyAi || it.freeTier) }
        return if (aiFallbackEnabled) {
            keyed.filter { it == active } + keyed.filter { it != active }
        } else {
            keyed.filter { it == active }
        }
    }

    fun hasAiKey(): Boolean = aiProviderChain().isNotEmpty()

    fun hasOutgoingConfigured(): Boolean = fromEmail.isNotBlank() &&
        (if (sendMode == "BREVO_API") brevoKey.isNotBlank()
        else smtpHost.isNotBlank() && smtpUser.isNotBlank() && smtpPass.isNotBlank())

    fun hasIncomingConfigured(): Boolean =
        imapHost.isNotBlank() && imapUser.isNotBlank() && imapPass.isNotBlank()

    fun isThunderbirdSetupNeeded(): Boolean =
        !accountSetupDone && !hasOutgoingConfigured() && !hasIncomingConfigured()
}

/** Pure endpoint migration for the You.com Search API (JVM-testable).
 *  Retired hosts (verified 2026-12: they answer 402/403 without serving the API)
 *  are mapped to the live endpoint; user-custom endpoints are kept as-is. */
internal fun migrateYouEndpointValue(v: String?): String {
    var value = v?.trim().orEmpty()
    if (value.isBlank()) return YOU_SEARCH_ENDPOINT
    if (!value.startsWith("http://", ignoreCase = true) && !value.startsWith("https://", ignoreCase = true)) {
        value = "https://$value"
    }
    return when {
        value.contains("ydc-index.io") -> YOU_SEARCH_ENDPOINT
        value.contains("api.youdotcom.ai") -> YOU_SEARCH_ENDPOINT
        value.contains("api.you.com") -> YOU_SEARCH_ENDPOINT
        else -> value
    }
}

class Prefs(context: Context) {
    private val sp: SharedPreferences = createSecurePrefs(context.applicationContext)

    init {
        // Remove legacy Cloudflare Workers AI credentials/configuration from encrypted storage.
        sp.edit().remove("cloudflare.key").remove("cloudflare.accountId")
            .remove("cloudflare.endpoint").remove("cloudflare.model")
            .remove("cloudflare.reviewModel").remove("cloudflare.verified")
            .remove("cloudflare.availableModels").apply()
    }

    private fun createSecurePrefs(context: Context): SharedPreferences {
        fun buildEncrypted(): SharedPreferences = EncryptedSharedPreferences.create(
            context,
            "sali_secure_prefs",
            MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
        return try {
            buildEncrypted()
        } catch (_: Exception) {
            // Recover cleanly if Tink keyset / KeyStore entry was invalidated after backup/restore
            try {
                context.deleteSharedPreferences("sali_secure_prefs")
                val ks = java.security.KeyStore.getInstance("AndroidKeyStore")
                ks.load(null)
                ks.deleteEntry(MasterKey.DEFAULT_MASTER_KEY_ALIAS)
            } catch (_: Exception) { }
            try {
                buildEncrypted()
            } catch (recoveryError: Exception) {
                // Never fall back to plain SharedPreferences: this store contains API
                // keys and SMTP/IMAP credentials. Fail closed instead of persisting secrets
                // without encryption. The user can clear/reconfigure app data explicitly.
                throw IllegalStateException(
                    "Encrypted preferences could not be initialized; refusing unencrypted storage",
                    recoveryError
                )
            }
        }
    }

    fun load(): Settings {
        val added = AddedProviderCodec.decode(sp.getString("addedProviders", ""))
        val knownIds = AiProvider.BUILTIN.map { it.id } + added.map { it.provider.id }
        val savedChoice = sp.getString("aiProvider", AiProvider.HCNSEC.id)!!.trim()
        val selectedProvider = knownIds.firstOrNull { it.equals(savedChoice, ignoreCase = true) } ?: AiProvider.HCNSEC.id
        return Settings(
        accountSetupDone = sp.getBoolean("accountSetupDone", false),
        fromName = sp.getString("fromName", "SaliSecure Security Team")!!,
        fromEmail = sp.getString("fromEmail", "")!!,
        replyTo = sp.getString("replyTo", "")!!,
        signature = sp.getString("signature", "SaliSecure Security Research Team\nhttps://salisec.ir")!!,
        hcnsKey = sp.getString("hcnsKey", "")!!,
        hcnsEndpoint = normalizeHcnsEndpoint(sp.getString("hcnsEndpoint", HCNS_CHAT_ENDPOINT)),
        hcnsModel = sp.getString("hcnsModel", "")!!,
        hcnsReviewModel = sp.getString("hcnsReviewModel", "")!!,
        autoSelectBestModel = sp.getBoolean("autoSelectBestModel", true),
        hcnsModelVerified = sp.getBoolean("hcnsModelVerified", false),
        hcnsAvailableModels = sp.getString("hcnsAvailableModels", "")!!,
        enableCriticPass = sp.getBoolean("enableCriticPass", true),
        maxAiCallsPerEmail = sp.getInt("maxAiCallsPerEmail", 3).coerceIn(1, 3),
        aiProvider = selectedProvider,
        aiFallbackEnabled = sp.getBoolean("aiFallbackEnabled", true),
        freeOnlyAi = sp.getBoolean("freeOnlyAi", true),
        google = loadProvider("google", AiProvider.GOOGLE),
        groq = loadProvider("groq", AiProvider.GROQ),
        openRouter = loadProvider("openRouter", AiProvider.OPENROUTER),
        addedProviders = added,
        template1 = sp.getString("template1", "")!!,
        template2 = sp.getString("template2", "")!!,
        template3 = sp.getString("template3", "")!!,
        template4 = sp.getString("template4", "")!!,
        youKey = sp.getString("youKey", "")!!,
        youEndpoint = migrateYouEndpoint(sp.getString("youEndpoint", YOU_SEARCH_ENDPOINT)),
        youCount = sp.getInt("youCount", 6).coerceIn(1, 10),
        youVerified = sp.getBoolean("youVerified", false),
        trustUserCas = sp.getBoolean("trustUserCas", false),
        allowInsecureHttpApis = sp.getBoolean("allowInsecureHttpApis", false),
        sendMode = sp.getString("sendMode", "BREVO_API")!!,
        brevoKey = sp.getString("brevoKey", "")!!,
        smtpHost = sp.getString("smtpHost", "")!!,
        smtpPort = sp.getInt("smtpPort", 587),
        smtpSecurity = sp.getString("smtpSecurity", "STARTTLS")!!,
        smtpUser = sp.getString("smtpUser", "")!!,
        smtpPass = sp.getString("smtpPass", "")!!,
        dkimSelector = sp.getString("dkimSelector", "")!!,
        imapHost = sp.getString("imapHost", "")!!,
        imapPort = sp.getInt("imapPort", 993),
        imapSecurity = sp.getString("imapSecurity", "SSL")!!,
        imapUser = sp.getString("imapUser", "")!!,
        imapPass = sp.getString("imapPass", "")!!,
        delaySeconds = sp.getInt("delaySeconds", 75),
        jitterSeconds = sp.getInt("jitterSeconds", 25),
        dailyCap = sp.getInt("dailyCap", 100),
        enforceBusinessHours = sp.getBoolean("enforceBusinessHours", false),
        businessStartHour = sp.getInt("businessStartHour", 9).coerceIn(0, 23),
        businessEndHour = sp.getInt("businessEndHour", 17).coerceIn(1, 24),
        followUpDays1 = sp.getInt("followUpDays1", 2).coerceIn(1, 30),
        followUpDays2 = sp.getInt("followUpDays2", 7).coerceIn(1, 60),
        enforceTrialAttachments = sp.getBoolean("enforceTrialAttachments", true),
        maxAttachmentMb = sp.getInt("maxAttachmentMb", 4).coerceIn(1, 4),
        unsubscribeFooter = sp.getString("unsubscribeFooter", DEFAULT_FOOTER)!!.ifBlank { DEFAULT_FOOTER },
        suppressed = sp.getString("suppressed", "")!!,
        sitestFolderUri = sp.getString("sitestFolderUri", "")!!
        )
    }

    fun save(s: Settings) {
        val e = sp.edit()
        e.putBoolean("accountSetupDone", s.accountSetupDone)
            .putString("fromName", s.fromName.trim())
            .putString("fromEmail", s.fromEmail.trim())
            .putString("replyTo", s.replyTo.trim())
            .putString("signature", s.signature)
            .putString("hcnsKey", s.hcnsKey.trim())
            .putString("hcnsEndpoint", normalizeHcnsEndpoint(s.hcnsEndpoint))
            .putString("hcnsModel", s.hcnsModel.trim())
            .putString("hcnsReviewModel", s.hcnsReviewModel.trim())
            .putBoolean("autoSelectBestModel", s.autoSelectBestModel)
            .putBoolean("hcnsModelVerified", s.hcnsModelVerified)
            .putString("hcnsAvailableModels", s.hcnsAvailableModels)
            .putBoolean("enableCriticPass", s.enableCriticPass)
            .putInt("maxAiCallsPerEmail", s.maxAiCallsPerEmail.coerceIn(1, 3))
            .putString("aiProvider", s.providerById(s.aiProvider).id)
            .putBoolean("aiFallbackEnabled", s.aiFallbackEnabled)
            .putBoolean("freeOnlyAi", s.freeOnlyAi)
            .putString("template1", s.template1.trim())
            .putString("template2", s.template2.trim())
            .putString("template3", s.template3.trim())
            .putString("template4", s.template4.trim())
            .putString("youKey", s.youKey.trim())
            .putString("youEndpoint", migrateYouEndpoint(s.youEndpoint))
            .putInt("youCount", s.youCount.coerceIn(1, 10))
            .putBoolean("youVerified", s.youVerified)
            .putBoolean("trustUserCas", s.trustUserCas)
            .putBoolean("allowInsecureHttpApis", s.allowInsecureHttpApis)
            .putString("sendMode", s.sendMode)
            .putString("brevoKey", s.brevoKey.trim())
            .putString("smtpHost", s.smtpHost.trim())
            .putInt("smtpPort", s.smtpPort)
            .putString("smtpSecurity", s.smtpSecurity)
            .putString("smtpUser", s.smtpUser.trim())
            .putString("smtpPass", s.smtpPass)
            .putString("dkimSelector", s.dkimSelector.trim())
            .putString("imapHost", s.imapHost.trim())
            .putInt("imapPort", s.imapPort)
            .putString("imapSecurity", s.imapSecurity)
            .putString("imapUser", s.imapUser.trim())
            .putString("imapPass", s.imapPass)
            .putInt("delaySeconds", s.delaySeconds)
            .putInt("jitterSeconds", s.jitterSeconds)
            .putInt("dailyCap", s.dailyCap)
            .putBoolean("enforceBusinessHours", s.enforceBusinessHours)
            .putInt("businessStartHour", s.businessStartHour.coerceIn(0, 23))
            .putInt("businessEndHour", s.businessEndHour.coerceIn(1, 24))
            .putInt("followUpDays1", s.followUpDays1.coerceIn(1, 30))
            .putInt("followUpDays2", s.followUpDays2.coerceIn(1, 60))
            .putBoolean("enforceTrialAttachments", s.enforceTrialAttachments)
            .putInt("maxAttachmentMb", s.maxAttachmentMb)
            .putString("unsubscribeFooter", s.unsubscribeFooter)
            .putString("suppressed", s.suppressed)
            .putString("sitestFolderUri", s.sitestFolderUri)
        saveProvider(e, "google", AiProvider.GOOGLE, s.google)
        saveProvider(e, "groq", AiProvider.GROQ, s.groq)
        saveProvider(e, "openRouter", AiProvider.OPENROUTER, s.openRouter)
        e.putString("addedProviders", AddedProviderCodec.encode(s.addedProviders.map { normalizeAdded(it) }))
        e.apply()
    }

    private fun loadProvider(prefix: String, p: AiProvider) = ProviderConfig(
        key = sp.getString("$prefix.key", "")!!,
        endpoint = normalizeChatEndpoint(sp.getString("$prefix.endpoint", p.defaultEndpoint), p.defaultEndpoint),
        model = sp.getString("$prefix.model", "")!!,
        reviewModel = sp.getString("$prefix.reviewModel", "")!!,
        verified = sp.getBoolean("$prefix.verified", false),
        availableModels = sp.getString("$prefix.availableModels", "")!!
    )

    private fun saveProvider(e: SharedPreferences.Editor, prefix: String, p: AiProvider, c: ProviderConfig) {
        e.putString("$prefix.key", c.key.trim())
            .putString("$prefix.endpoint", normalizeChatEndpoint(c.endpoint, p.defaultEndpoint))
            .putString("$prefix.model", c.model.trim())
            .putString("$prefix.reviewModel", c.reviewModel.trim())
            .putBoolean("$prefix.verified", c.verified)
            .putString("$prefix.availableModels", c.availableModels)
    }

    /** Trims secrets/URLs of an added provider before it is persisted. */
    private fun normalizeAdded(a: AddedProvider): AddedProvider {
        val c = a.config
        return a.copy(
            config = c.copy(
                key = c.key.trim(),
                endpoint = normalizeChatEndpoint(c.endpoint, a.provider.defaultEndpoint),
                model = c.model.trim(),
                reviewModel = c.reviewModel.trim(),
                authHeader = c.authHeader.trim(),
                extraHeaders = c.extraHeaders.trim(),
                modelsUrl = c.modelsUrl.trim()
            )
        )
    }

    /** PRIVACY.md "delete all data": wipes every encrypted setting. */
    fun clear() {
        sp.edit().clear().apply()
    }

    internal fun normalizeHcnsEndpoint(v: String?): String {
        var value = v?.trim().orEmpty()
        if (value.isBlank()) return HCNS_CHAT_ENDPOINT
        if (!value.startsWith("http://", ignoreCase = true) && !value.startsWith("https://", ignoreCase = true)) {
            value = "https://$value"
        }
        return when {
            value.endsWith("/chat/completions") -> value
            value.endsWith("/v1") -> "$value/chat/completions"
            value.endsWith("/v1/") -> "${value}chat/completions"
            !value.contains("/v1/") -> "${value.trimEnd('/')}/v1/chat/completions"
            else -> value
        }
    }

    internal fun migrateYouEndpoint(v: String?): String = migrateYouEndpointValue(v)

    /** Opt-out list: never send to a suppressed email or domain. */
    fun suppressedSet(): Set<String> = sp.getString("suppressed", "")!!
        .split(',', '\n', ';')
        .map { it.trim().lowercase() }
        .filter { it.isNotEmpty() }
        .toSet()

    fun isSuppressed(email: String, domain: String = ""): Boolean {
        val set = suppressedSet()
        return set.contains(email.trim().lowercase()) ||
            (domain.isNotBlank() && set.contains(domain.trim().lowercase()))
    }

    fun addSuppressed(entry: String) {
        val e = entry.trim().lowercase()
        if (e.isEmpty()) return
        val next = (suppressedSet() + e).joinToString(",")
        sp.edit().putString("suppressed", next).apply()
    }

    companion object {
        const val DEFAULT_FOOTER =
            "اگر تمایلی به دریافت این گزارش‌ها ندارید، کافی است با واژه «حذف» پاسخ دهید؛ بلافاصله از فهرست حذف می‌شوید."

        val SAMPLE_TEMPLATES = listOf(
            // ۱: قلاب شخصی‌سازی‌شده با حوزه فعالیت + اشاره به ۲ گزارش پیوست + ارزش رایگان
            """سلام [نام یا مدیریت محترم]،
با توجه به فعالیت تخصصی [شرکت] در حوزه [زمینه فعالیت از You.com]، زیرساخت آنلاین شما نقش مستقیم در اعتماد مشتریان و فروش روزانه دارد.
تیم ما ارزیابی امنیتی غیرتهاجمی دامنه‌تان را انجام داد و یکی از یافته‌های مهم آن را در دو فایل PDF پیوست‌شده (نسخه فارسی و انگلیسی) خلاصه کرده است.
اگر مایل باشید جزئیات کامل فنی و نقشه اولویت‌بندی رفع آن را برایتان ارسال کنم، کافی است به همین ایمیل پاسخ دهید.""",
            // ۲: کوتاه، اجرایی و مستقیم برای مدیرعامل
            """با احترام [نام]؛
در بررسی امنیتی دامنه [دامنه] به یک نکته قابل توجه در لایه عمومی سرویس برخوردیم که خلاصه آن (همراه عدد واقعی اسکن) در پیوست آمده است.
با توجه به جایگاه [شرکت] در [صنعت]، بستن سریع این مورد مانع ریسک اعتباری و اختلال سرویس می‌شود.
برای دریافت گزارش کامل فنی و چک‌لیست اقدام فوری، لطفاً به همین ایمیل پاسخ دهید.""",
            // ۳: فنی / CTO-محور
            """سلام تیم فنی محترم [شرکت]،
در اسکن خارجی دامنه [دامنه]، [یافته رایگان با CVSS واقعی] ثبت شد. جزئیات خلاصه ارزیابی در ۲ فایل پیوست (فارسی و انگلیسی) آماده است.
اگر تمایل دارید گزارش کامل فنی به همراه راهکار دقیق بستن آن در اختیار تیم مهندسی قرار گیرد، همین ایمیل را پاسخ دهید تا بلافاصله ارسال شود.""",
            // ۴: نتیجه‌گرا + P.S. قوی
            """درود [نام یا مدیریت محترم]؛
مجموعه‌های فعال در [صنعت] بیش از هر زمان دیگری به پایداری و اعتماد دیجیتال وابسته‌اند. ما دو نسخه خلاصه از ارزیابی امنیتی دامنه [دامنه] را آماده و پیوست کردیم تا تصویر سریعی از وضعیت فعلی داشته باشید.
برای دریافت فایل کامل تمام یافته‌ها و جلسه کوتاه بررسی، یک پاسخ کوتاه (مثلاً واژه «گزارش») کافی است.
پ.ن: خلاصه ۲ صفحه‌ای فارسی و انگلیسی برای بررسی سریع تیم فنی پیوست شده است."""
        )
    }
}
