package ir.salisec.autosender.net

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLException

class ApiEndpointPolicyTest {
    @Test
    fun acceptsHttpsWithoutAdditionalFlags() {
        assertNull(ApiEndpointPolicy.validationError("https://api.example.com/v1/chat/completions", false))
    }

    @Test
    fun rejectsPlainHttpUnlessExplicitlyEnabled() {
        val message = ApiEndpointPolicy.validationError("http://127.0.0.1:11434/v1/chat/completions", false)
        assertNotNull(message)
        assertTrue(message!!.contains("HTTP"))
        assertNull(ApiEndpointPolicy.validationError("http://127.0.0.1:11434/v1/chat/completions", true))
    }

    @Test
    fun rejectsUnsupportedSchemesMalformedHostsAndEmbeddedCredentials() {
        assertNotNull(ApiEndpointPolicy.validationError("ftp://api.example.com/file", true))
        assertNotNull(ApiEndpointPolicy.validationError("https:///v1/chat/completions", true))
        assertNotNull(ApiEndpointPolicy.validationError("https://token:secret@api.example.com/v1", true))
    }

    @Test
    fun transportIoErrorDoesNotBlameVpnWithoutEvidence() {
        val message = ApiNetworkDiagnostics.friendlyNetworkError(
            "Example AI",
            IOException("connection reset")
        )
        assertFalse(message.contains("VPN", ignoreCase = true))
        assertTrue(message.contains("IOException"))
    }

    @Test
    fun dnsAndTlsFailuresHaveDifferentDiagnostics() {
        val dns = ApiNetworkDiagnostics.friendlyNetworkError("Example AI", UnknownHostException("api.example.com"))
        val tls = ApiNetworkDiagnostics.friendlyNetworkError("Example AI", SSLHandshakeException("bad certificate"))
        assertTrue(dns.contains("DNS"))
        assertTrue(tls.contains("TLS"))
        assertFalse(dns == tls)
    }

    @Test
    fun onlyDefinitePreSendFailuresAreSafeForProviderFallback() {
        assertTrue(ApiNetworkDiagnostics.isDefinitelyPreSendFailure(UnknownHostException("provider.example")))
        assertTrue(ApiNetworkDiagnostics.isDefinitelyPreSendFailure(ConnectException("Connection refused")))
        assertTrue(ApiNetworkDiagnostics.isDefinitelyPreSendFailure(SSLHandshakeException("bad certificate")))
        assertTrue(ApiNetworkDiagnostics.isDefinitelyPreSendFailure(SocketTimeoutException("connect timed out")))
        assertFalse(ApiNetworkDiagnostics.isDefinitelyPreSendFailure(SSLException("TLS record failure after request")))
        assertFalse(ApiNetworkDiagnostics.isDefinitelyPreSendFailure(SocketTimeoutException("read timed out")))
        assertFalse(ApiNetworkDiagnostics.isDefinitelyPreSendFailure(IOException("connection reset")))
    }

    @Test
    fun forbiddenAloneIsNotReportedAsGeoBlock() {
        val message = ApiNetworkDiagnostics.friendlyHttpError("Example AI", 403, "Forbidden")
        assertFalse(message.contains("موقعیت یا IP"))
        val unrelated = ApiNetworkDiagnostics.friendlyHttpError(
            "Example AI", 403, """{"message":"The selected model location metadata is unavailable"}"""
        )
        assertFalse(unrelated.contains("موقعیت یا IP"))
        val geo = ApiNetworkDiagnostics.friendlyHttpError("Example AI", 403, "country not supported")
        assertTrue(geo.contains("موقعیت یا IP"))
    }
}
