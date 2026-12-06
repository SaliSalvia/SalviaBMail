package ir.salisec.autosender.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RateLimitTest {
    @Test
    fun retryAfterDeltaSecondsTakesPrecedenceOverProviderBody() {
        assertEquals(12_000L, parseRetryDelayMs("try again in 7s", "12"))
    }

    @Test
    fun retryAfterHttpDateIsParsedRelativeToInjectedClock() {
        val now = java.time.Instant.parse("2015-10-21T07:27:00Z").toEpochMilli()
        assertEquals(60_000L, parseRetryDelayMs("", "Wed, 21 Oct 2015 07:28:00 GMT", now))
    }

    @Test
    fun pastRetryAfterDateMeansNoAdditionalWait() {
        val now = java.time.Instant.parse("2015-10-21T07:29:00Z").toEpochMilli()
        assertEquals(0L, parseRetryDelayMs("", "Wed, 21 Oct 2015 07:28:00 GMT", now))
    }

    @Test
    fun malformedOrNegativeRetryAfterFallsBackToProviderBody() {
        assertEquals(7_500L, parseRetryDelayMs("try again in 7.5s", "not-a-date"))
        assertEquals(7_500L, parseRetryDelayMs("try again in 7.5s", "-1"))
    }

    @Test
    fun providerBodyDelaysAndDailyClassificationRemainSupported() {
        val google = classifyRateLimit("retryDelay: 23s, quota per day", null)
        assertTrue(google.daily)
        assertEquals(23_000L, google.retryAfterMs)

        val groq = classifyRateLimit("Please try again in 2m52.8s", null)
        assertFalse(groq.daily)
        assertEquals(172_800L, groq.retryAfterMs)

        assertNull(classifyRateLimit("temporary busy", null).retryAfterMs)
    }
}
