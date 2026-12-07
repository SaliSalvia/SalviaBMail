package ir.salisec.autosender.ai

import ir.salisec.autosender.data.AiProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

/** v3.1: every API failure must surface an actionable Persian diagnosis with its HTTP code. */
class FriendlyApiErrorTest {

    @Test
    fun httpCodesAreAlwaysEmbeddedForProviderSkipLogic() {
        listOf(401, 402, 403, 404, 429, 500).forEach { code ->
            val msg = friendlyHttpError(AiProvider.GOOGLE, code, "body")
            assertTrue("missing HTTP $code in: $msg", msg.contains("HTTP $code"))
        }
    }

    @Test
    fun genericForbiddenIsNotMisclassifiedAsGeoBlock() {
        val generic = friendlyHttpError(AiProvider.GROQ, 403, "Forbidden")
        assertTrue(generic.contains("HTTP 403"))
        assertTrue(generic.contains("IP"))
        assertTrue(!generic.contains("موقعیت یا IP"))
        val geo = friendlyHttpError(AiProvider.GROQ, 403, "country not supported")
        assertTrue(geo.contains("موقعیت یا IP"))
    }

    @Test
    fun invalidKeyIsExplained() {
        val msg = friendlyHttpError(AiProvider.GOOGLE, 401, "invalid key")
        assertTrue(msg.contains("کلید"))
    }

    @Test
    fun tlsErrorsPointToVpnCompatModeAndClock() {
        val msg = friendlyNetworkError(
            AiProvider.OPENROUTER,
            SSLHandshakeException("java.security.cert.CertPathValidatorException")
        )
        assertTrue(msg.contains("TLS"))
        assertTrue(msg.contains("حالت سازگاری شبکه"))
    }

    @Test
    fun dnsErrorsAreExplained() {
        val msg = friendlyNetworkError(AiProvider.HCNSEC, UnknownHostException("api.hcnsec.cn"))
        assertTrue(msg.contains("DNS"))
    }
}
