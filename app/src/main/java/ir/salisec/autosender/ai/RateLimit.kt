package ir.salisec.autosender.ai

import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * What a 429 means for a free-tier provider:
 *  - [daily] = the per-day (or "limit: 0") quota is used up / not granted -> do not retry this model today.
 *  - otherwise it is a per-minute limit -> wait [retryAfterMs] (if the provider said how long) and retry.
 */
internal data class RateLimitInfo(val daily: Boolean, val retryAfterMs: Long?)

// Google: quotaId "GenerateRequestsPerDayPerProjectPerModel-FreeTier" / "limit: 0"
// Groq:   "... on tokens per day (TPD): Limit 100000 ..." / "requests per day (RPD)"
// OpenRouter: "Rate limit exceeded: free-models-per-day ..."
private val DAILY_RX = Regex(
    """per[\s_-]?day|daily|limit:\s*0\b""",
    RegexOption.IGNORE_CASE
)

// Google: "retryDelay": "23s"
private val GOOGLE_RETRY_RX = Regex(
    """retrydelay"?\s*:\s*"?(\d+(?:\.\d+)?)s""",
    RegexOption.IGNORE_CASE
)

// Groq: "Please try again in 7.5s" / "try again in 2m52.8s"
private val GROQ_RETRY_RX = Regex(
    """try again in\s*(?:(\d+(?:\.\d+)?)m)?\s*(\d+(?:\.\d+)?)s""",
    RegexOption.IGNORE_CASE
)

/**
 * Parse both legal Retry-After forms: delta-seconds and HTTP-date (RFC 7231).
 * [nowEpochMs] is injectable to keep date-form tests deterministic.
 */
internal fun parseRetryDelayMs(
    body: String,
    retryAfterHeader: String?,
    nowEpochMs: Long = System.currentTimeMillis()
): Long? {
    retryAfterHeader?.trim()?.takeIf { it.isNotEmpty() }?.let { header ->
        val seconds = header.toDoubleOrNull()
        if (seconds != null && seconds.isFinite() && seconds >= 0.0) {
            return secondsToMillis(seconds)
        }
        val dateDelay = runCatching {
            val retryAt = ZonedDateTime.parse(
                header,
                DateTimeFormatter.RFC_1123_DATE_TIME.withLocale(Locale.US)
            ).toInstant().toEpochMilli()
            (retryAt - nowEpochMs).coerceAtLeast(0L)
        }.getOrNull()
        if (dateDelay != null) return dateDelay
    }

    GOOGLE_RETRY_RX.find(body)?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.let {
        if (it.isFinite() && it >= 0.0) return secondsToMillis(it)
    }
    GROQ_RETRY_RX.find(body)?.let { match ->
        val minutes = match.groupValues.getOrNull(1)?.toDoubleOrNull() ?: 0.0
        val seconds = match.groupValues.getOrNull(2)?.toDoubleOrNull()
        if (minutes.isFinite() && minutes >= 0.0 && seconds != null && seconds.isFinite() && seconds >= 0.0) {
            return secondsToMillis(minutes * 60.0 + seconds)
        }
    }
    return null
}

private fun secondsToMillis(seconds: Double): Long =
    (seconds * 1000.0).coerceAtMost(Long.MAX_VALUE.toDouble()).toLong()

internal fun classifyRateLimit(
    body: String,
    retryAfterHeader: String?,
    nowEpochMs: Long = System.currentTimeMillis()
): RateLimitInfo = RateLimitInfo(
    daily = DAILY_RX.containsMatchIn(body),
    retryAfterMs = parseRetryDelayMs(body, retryAfterHeader, nowEpochMs)
)
