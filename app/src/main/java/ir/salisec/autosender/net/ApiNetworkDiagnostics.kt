package ir.salisec.autosender.net

import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException
import java.net.UnknownServiceException
import java.net.ProtocolException
import java.security.cert.CertificateException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException

/**
 * Central endpoint policy and transport diagnostics for every user-configurable HTTP API.
 *
 * HTTPS is always accepted. Plain HTTP is opt-in because it exposes API keys, prompts and
 * recipient/business data to anyone able to observe the network. The application still uses
 * normal Android routing, DNS, VPN and ProxySelector behavior through OkHttp.
 */
object ApiEndpointPolicy {
    fun validationError(rawUrl: String, allowInsecureHttp: Boolean): String? {
        val raw = rawUrl.trim()
        if (raw.isEmpty()) return "نشانی API خالی است."
        val uri = try {
            URI(raw)
        } catch (_: Exception) {
            return "نشانی API معتبر نیست؛ URL کامل با https:// یا http:// وارد کنید."
        }
        val scheme = uri.scheme?.lowercase()
        if (scheme != "https" && scheme != "http") {
            return "فقط API مبتنی بر HTTP یا HTTPS پشتیبانی می‌شود."
        }
        if (uri.host.isNullOrBlank()) return "نام میزبان در نشانی API معتبر نیست."
        if (uri.rawUserInfo != null) {
            return "اطلاعات ورود را داخل URL قرار ندهید؛ از فیلد کلید و هدر احراز هویت استفاده کنید."
        }
        if (uri.port != -1 && uri.port !in 1..65535) return "شماره پورت API معتبر نیست."
        if (scheme == "http" && !allowInsecureHttp) {
            return "این API از HTTP بدون رمزنگاری استفاده می‌کند. برای اتصال به شبکه محلی/آزمایشی، گزینه «اجازه HTTP ناامن» را در تنظیمات شبکه فعال کنید؛ برای API دارای کلید یا داده واقعی، HTTPS را ترجیح دهید."
        }
        return null
    }

    fun hostLabel(rawUrl: String): String =
        runCatching { URI(rawUrl.trim()).host?.takeIf { it.isNotBlank() } }.getOrNull() ?: "API"
}

/** Converts transport failures into accurate, actionable diagnostics without blaming VPN by default. */
object ApiNetworkDiagnostics {
    /**
     * These failures happen before an HTTP request body can be delivered to the API.
     * They are safe to fail over to another provider without risking duplicate generation.
     * A generic SocketException/IOException is intentionally NOT classified as pre-send:
     * it may occur after the request was transmitted.
     */
    fun isDefinitelyPreSendFailure(error: Throwable): Boolean {
        val cause = rootCause(error)
        return when (cause) {
            is UnknownHostException,
            is ConnectException,
            is java.net.NoRouteToHostException,
            is SSLHandshakeException,
            is SSLPeerUnverifiedException,
            is CertificateException,
            is UnknownServiceException -> true
            is SocketTimeoutException ->
                cause.message.orEmpty().contains("connect", ignoreCase = true)
            else -> false
        }
    }

    fun friendlyNetworkError(service: String, error: Throwable): String {
        val cause = rootCause(error)
        val label = service.ifBlank { "API" }
        return when (cause) {
            is UnknownHostException ->
                "DNS نتوانست میزبان " + label + " را پیدا کند. آدرس و DNS شبکه را بررسی کنید؛ این خطا به‌تنهایی نشانه خرابی VPN نیست."
            is SSLPeerUnverifiedException ->
                "هویت TLS میزبان " + label + " تأیید نشد (گواهی یا نام دامنه با میزبان مطابقت ندارد). گواهی سرور و آدرس Endpoint را بررسی کنید."
            is SSLHandshakeException, is CertificateException ->
                "اعتبارسنجی گواهی TLS برای " + label + " ناموفق بود. گواهی، زنجیره CA، ساعت دستگاه و در صورت استفاده از CA شخصی، «حالت سازگاری شبکه» را بررسی کنید."
            is SSLException ->
                "مذاکره TLS با " + label + " ناموفق بود. نسخه TLS، گواهی سرور و پیکربندی HTTPS مقصد را بررسی کنید."
            is SocketTimeoutException ->
                "اتصال به " + label + " در مهلت مقرر پاسخ نداد. وضعیت میزبان، پورت و زمان پاسخ سرویس را بررسی کنید."
            is ConnectException ->
                "اتصال TCP به " + label + " برقرار نشد. میزبان، پورت، فایروال و دسترس‌پذیری سرویس را بررسی کنید."
            is UnknownServiceException ->
                "پروتکل ارتباطی " + label + " پشتیبانی نمی‌شود یا HTTP ساده توسط سیاست امنیتی مسدود شده است."
            is ProtocolException ->
                "پاسخ یا تغییرمسیر HTTP از " + label + " با پروتکل مورد انتظار سازگار نیست."
            is IOException ->
                "ارتباط شبکه با " + label + " شکست خورد (" + cause.javaClass.simpleName + "). جزئیات فنی را بررسی کنید؛ این خطا به‌تنهایی علت را مشخص نمی‌کند."
            else ->
                "ارتباط با " + label + " ناموفق بود (" + cause.javaClass.simpleName + "): " + cause.message.orEmpty().take(140)
        }
    }

    fun friendlyHttpError(service: String, code: Int, body: String): String {
        val label = service.ifBlank { "API" }
        val text = body.lowercase()
        return when (code) {
            400 -> label + " درخواست را نپذیرفت (HTTP 400). قالب JSON، نام مدل و پارامترهای درخواست را بررسی کنید: " + body.take(180)
            401 -> "کلید یا اطلاعات احراز هویت " + label + " نامعتبر است (HTTP 401)."
            402 -> "حساب " + label + " به اعتبار یا طرح پرداخت نیاز دارد (HTTP 402)."
            403 -> {
                val geoBlocked = listOf(
                    "country not supported",
                    "unsupported country",
                    "not available in your country",
                    "not available in your region",
                    "region not supported",
                    "unsupported region",
                    "ip restricted",
                    "ip address is restricted",
                    "your ip is not allowed",
                    "geographically restricted",
                    "geo-restricted",
                    "geo-blocked",
                    "sanctioned country",
                    "sanctioned region",
                    "access from this country is not permitted"
                ).any { text.contains(it) }
                if (geoBlocked) {
                    "دسترسی " + label + " از موقعیت یا IP فعلی صریحاً محدود شده است (HTTP 403). متن کامل پاسخ سرویس را بررسی کنید؛ تغییر VPN فقط در صورت محدودیت جغرافیایی واقعی مؤثر است."
                } else {
                    "دسترسی " + label + " رد شد (HTTP 403). مجوز کلید، دسترسی مدل، سیاست حساب و متن پاسخ سرویس را بررسی کنید؛ این کد به‌تنهایی اثبات مسدودسازی IP نیست: " + body.take(180)
                }
            }
            404 -> label + " مسیر API یا مدل را پیدا نکرد (HTTP 404). Endpoint و نسخه مسیر را بررسی کنید."
            408 -> "درخواست " + label + " منقضی شد (HTTP 408). سرویس مقصد بیش از مهلت مجاز پاسخ نداده است."
            413 -> "بدنه درخواست برای " + label + " بیش از حد بزرگ است (HTTP 413). اندازه prompt یا پیوست را کاهش دهید."
            415 -> "نوع محتوای ارسالی برای " + label + " پشتیبانی نمی‌شود (HTTP 415). Content-Type باید با API مقصد سازگار باشد."
            422 -> "ساختار یا پارامترهای درخواست " + label + " معتبر نیست (HTTP 422): " + body.take(180)
            429 -> "محدودیت نرخ یا سهمیه " + label + " فعال شده است (HTTP 429). Retry-After و سقف حساب را بررسی کنید."
            407 -> "پراکسی برای اتصال به " + label + " احراز هویت می‌خواهد (HTTP 407). تنظیمات پراکسی سیستم را بررسی کنید."
            in 500..599 -> "سرویس " + label + " خطای سمت سرور داد (HTTP " + code + "). وضعیت سرویس مقصد را بررسی و بعداً دوباره امتحان کنید."
            else -> label + " پاسخ HTTP " + code + " داد: " + body.take(180)
        }
    }

    private fun rootCause(error: Throwable): Throwable {
        var current = error
        val seen = HashSet<Throwable>()
        while (current.cause != null && seen.add(current)) current = current.cause!!
        return current
    }
}
