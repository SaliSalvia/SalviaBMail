package ir.salisec.autosender.net

import java.security.KeyStore
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * Opt-in network compatibility for restrictive network environments (v3.1).
 *
 * By default Android 7+ apps trust only system CAs, so an HTTPS-intercepting VPN
 * or filtering proxy that presents a user-installed CA makes EVERY API call fail
 * with a handshake error — the "all APIs suddenly error out" report. When the
 * user enables «حالت سازگاری شبکه» in settings, [enabled] becomes true and the
 * composite trust manager below ALSO accepts user-installed CA certificates,
 * without changing the default-secure behavior for everyone else.
 */
object NetworkCompat {

    /** Mirrors Settings.trustUserCas; updated at app start and whenever settings change. */
    @Volatile
    var enabled: Boolean = false

    /** Non-secret reason when Android cannot construct the optional compatibility TLS layer. */
    @Volatile
    var initializationError: String? = null
        private set

    /** True only when the current OkHttp client was built with the compatibility socket factory. */
    @Volatile
    var compatibilitySocketFactoryInstalled: Boolean = false
        private set

    private val secureTrustManager: X509TrustManager by lazy {
        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        factory.init(null as KeyStore?)
        factory.trustManagers.filterIsInstance<X509TrustManager>().first()
    }

    /** Trust manager over the device CA store (system + user-installed CAs). */
    private val userCAsTrustManager: X509TrustManager? by lazy {
        try {
            val caStore = KeyStore.getInstance("AndroidCAStore").apply { load(null) }
            val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            factory.init(caStore)
            factory.trustManagers.filterIsInstance<X509TrustManager>().first()
        } catch (_: Exception) {
            // Device/ROM without the CA store entry: compatibility mode unavailable.
            null
        }
    }

    private val compositeTrustManager: X509TrustManager by lazy {
        val secure = secureTrustManager
        val inclusive = userCAsTrustManager
        object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) =
                secure.checkClientTrusted(chain, authType)

            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
                val delegate = if (enabled && inclusive != null) inclusive else secure
                delegate.checkServerTrusted(chain, authType)
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> {
                val delegate = if (enabled && inclusive != null) inclusive else secure
                return delegate.acceptedIssuers
            }
        }
    }

    private val compatSocketFactory: SSLSocketFactory by lazy {
        SSLContext.getInstance("TLS").apply {
            init(null, arrayOf(compositeTrustManager), null)
        }.socketFactory
    }

    /**
     * Applies the compatibility trust layer to an OkHttp client builder. The socket
     * factory is installed once at app start; the [enabled] flag decides per
     * handshake which trust manager actually validates the server.
     */
    fun apply(builder: okhttp3.OkHttpClient.Builder): okhttp3.OkHttpClient.Builder =
        try {
            val socketFactory = compatSocketFactory
            val trustManager = compositeTrustManager
            builder.sslSocketFactory(socketFactory, trustManager).also {
                initializationError = null
                compatibilitySocketFactoryInstalled = true
            }
        } catch (e: Exception) {
            initializationError = e.message?.take(180) ?: e.javaClass.simpleName
            compatibilitySocketFactoryInstalled = false
            builder
        }
}
