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
    fun geoBlockedIpIsExplained() {
        val msg = friendlyHttpError(AiProvider.GROQ, 403, """{"error":{"message":"Forbidden"}}""")
        assertTrue(msg.contains("IP"))
        assertTrue(msg.contains("VPN"))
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
