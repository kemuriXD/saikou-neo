package ani.saikou.neo.shared.sources

import android.os.Build
import ani.saikou.neo.shared.log.AppLog
import okhttp3.OkHttpClient
import org.conscrypt.Conscrypt
import java.net.Socket
import java.security.KeyStore
import java.security.Provider
import java.security.cert.CertPathValidatorException
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509ExtendedTrustManager
import javax.net.ssl.X509TrustManager

/**
 * Android 9 and older have TLS 1.3 switched off and don't trust ISRG Root X2, so a host that needs either fails to
 * connect (#802). Those versions get a bundled TLS library instead (ADR 0092). Android 10 turned TLS 1.3 on.
 */
internal fun needsBundledTls(sdk: Int): Boolean = sdk < Build.VERSION_CODES.Q

/** A TLS setup for OkHttp: the socket factory and the trust manager it was built with. */
internal class TlsSetup(
    val socketFactory: SSLSocketFactory,
    val trustManager: X509TrustManager,
)

/**
 * TLS from [provider], trusting [platformTrust]'s roots plus [extraRoots]. The provider is used only for this context and
 * is never registered with the process, so nothing else in the app changes. It checks the extra roots too, so it must
 * offer a trust manager: see [bundledProvider].
 */
internal fun bundledTls(
    provider: Provider,
    extraRoots: List<X509Certificate> = listOf(isrgRootX2()),
    platformTrust: X509TrustManager = platformTrustManager(),
): TlsSetup {
    val trust = PlatformThenExtraTrustManager(platformTrust, extraRoots.takeIf { it.isNotEmpty() }?.let { trustManagerFor(it, provider) })
    val context = SSLContext.getInstance("TLSv1.3", provider)
    context.init(null, arrayOf(trust), null)
    return TlsSetup(context.socketFactory, trust)
}

/** Uses [tls] on Android 9 and older and leaves the system TLS alone from Android 10. */
internal fun OkHttpClient.Builder.bundledTlsWhenNeeded(
    sdk: Int = Build.VERSION.SDK_INT,
    tls: () -> TlsSetup? = { deviceTls },
): OkHttpClient.Builder {
    if (!needsBundledTls(sdk)) return this
    val setup = tls() ?: return this
    return sslSocketFactory(setup.socketFactory, setup.trustManager)
}

/** Built once. Null if the bundled library can't start, so the client falls back to the system TLS. */
private val deviceTls: TlsSetup? by lazy { tlsOrNull { bundledTls(bundledProvider()) } }

/**
 * [build], or null if it fails in any way: a missing or broken native library surfaces as a [LinkageError], anything
 * else as an [Exception]. The system TLS then stays, rather than the app failing to build its client.
 */
@Suppress("TooGenericExceptionCaught") // Any failure here must leave the system TLS, never crash the app.
internal fun tlsOrNull(build: () -> TlsSetup): TlsSetup? =
    try {
        build()
    } catch (e: LinkageError) {
        AppLog.w("BundledTls", "Bundled TLS couldn't load; using the system's", e)
        null
    } catch (e: Exception) {
        AppLog.w("BundledTls", "Bundled TLS couldn't start; using the system's", e)
        null
    }

/** The bundled library as a provider of its own, not registered with the process. */
internal fun bundledProvider(): Provider = Conscrypt.newProviderBuilder().provideTrustManager(true).build()

/** The system's own trust manager, with the roots Android trusts by default. */
internal fun platformTrustManager(): X509TrustManager {
    val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
    factory.init(null as KeyStore?)
    return factory.trustManagers.filterIsInstance<X509TrustManager>().single()
}

private fun trustManagerFor(
    roots: List<X509Certificate>,
    provider: Provider,
): X509TrustManager {
    val store = KeyStore.getInstance(KeyStore.getDefaultType())
    store.load(null, null)
    roots.forEachIndexed { index, root -> store.setCertificateEntry("extra-$index", root) }
    // The bundled library's own checker: it knows the key type names TLS 1.3 reports, which the JDK's doesn't.
    val factory = TrustManagerFactory.getInstance("PKIX", provider)
    factory.init(store)
    return factory.trustManagers.filterIsInstance<X509TrustManager>().single()
}

/**
 * Trusts a server chain when the system does. Only when the system refuses it for its path, because none of its roots
 * is known, is the chain tried against the extra roots, so a pin or policy refusal stands. Calls that carry the socket or
 * engine reach the system with the host name, as they would without this wrapper.
 */
private class PlatformThenExtraTrustManager(
    private val platform: X509TrustManager,
    private val extra: X509TrustManager?,
) : X509ExtendedTrustManager() {
    override fun checkClientTrusted(
        chain: Array<X509Certificate>,
        authType: String,
    ) = platform.checkClientTrusted(chain, authType)

    override fun checkClientTrusted(
        chain: Array<X509Certificate>,
        authType: String,
        socket: Socket?,
    ) = (platform as? X509ExtendedTrustManager)?.checkClientTrusted(chain, authType, socket) ?: checkClientTrusted(chain, authType)

    override fun checkClientTrusted(
        chain: Array<X509Certificate>,
        authType: String,
        engine: SSLEngine?,
    ) = (platform as? X509ExtendedTrustManager)?.checkClientTrusted(chain, authType, engine) ?: checkClientTrusted(chain, authType)

    override fun checkServerTrusted(
        chain: Array<X509Certificate>,
        authType: String,
    ) = checkServer(chain, authType) { platform.checkServerTrusted(chain, authType) }

    override fun checkServerTrusted(
        chain: Array<X509Certificate>,
        authType: String,
        socket: Socket?,
    ) = checkServer(chain, authType) {
        (platform as? X509ExtendedTrustManager)?.checkServerTrusted(chain, authType, socket) ?: platform.checkServerTrusted(chain, authType)
    }

    override fun checkServerTrusted(
        chain: Array<X509Certificate>,
        authType: String,
        engine: SSLEngine?,
    ) = checkServer(chain, authType) {
        (platform as? X509ExtendedTrustManager)?.checkServerTrusted(chain, authType, engine) ?: platform.checkServerTrusted(chain, authType)
    }

    private inline fun checkServer(
        chain: Array<X509Certificate>,
        authType: String,
        byPlatform: () -> Unit,
    ) {
        try {
            byPlatform()
        } catch (platformRefused: CertificateException) {
            if (extra == null || !platformRefused.isAboutThePath()) throw platformRefused
            try {
                extra.checkServerTrusted(chain, authType)
            } catch (extraRefused: CertificateException) {
                platformRefused.addSuppressed(extraRefused)
                throw platformRefused
            }
        }
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> = platform.acceptedIssuers + (extra?.acceptedIssuers ?: emptyArray())
}

/** Whether the refusal came from checking the chain's path, as when its root isn't trusted, rather than from a pin or policy. */
private fun CertificateException.isAboutThePath(): Boolean =
    generateSequence<Throwable>(this) {
        it.cause
    }.any { it is CertPathValidatorException }

/** ISRG Root X2, which Android only trusts from version 14. Valid until 2040-09-17. */
internal fun isrgRootX2(): X509Certificate =
    CertificateFactory.getInstance("X.509").generateCertificate(ISRG_ROOT_X2_PEM.byteInputStream()) as X509Certificate

private const val ISRG_ROOT_X2_PEM = """-----BEGIN CERTIFICATE-----
MIICGzCCAaGgAwIBAgIQQdKd0XLq7qeAwSxs6S+HUjAKBggqhkjOPQQDAzBPMQsw
CQYDVQQGEwJVUzEpMCcGA1UEChMgSW50ZXJuZXQgU2VjdXJpdHkgUmVzZWFyY2gg
R3JvdXAxFTATBgNVBAMTDElTUkcgUm9vdCBYMjAeFw0yMDA5MDQwMDAwMDBaFw00
MDA5MTcxNjAwMDBaME8xCzAJBgNVBAYTAlVTMSkwJwYDVQQKEyBJbnRlcm5ldCBT
ZWN1cml0eSBSZXNlYXJjaCBHcm91cDEVMBMGA1UEAxMMSVNSRyBSb290IFgyMHYw
EAYHKoZIzj0CAQYFK4EEACIDYgAEzZvVn4CDCuwJSvMWSj5cz3es3mcFDR0HttwW
+1qLFNvicWDEukWVEYmO6gbf9yoWHKS5xcUy4APgHoIYOIvXRdgKam7mAHf7AlF9
ItgKbppbd9/w+kHsOdx1ymgHDB/qo0IwQDAOBgNVHQ8BAf8EBAMCAQYwDwYDVR0T
AQH/BAUwAwEB/zAdBgNVHQ4EFgQUfEKWrt5LSDv6kviejM9ti6lyN5UwCgYIKoZI
zj0EAwMDaAAwZQIwe3lORlCEwkSHRhtFcP9Ymd70/aTSVaYgLXTWNLxBo1BfASdW
tL4ndQavEi51mI38AjEAi/V3bNTIZargCyzuFJ0nN6T5U6VR5CmD1/iQMVtCnwr1
/q4AaOeMSQ+2b1tbFfLn
-----END CERTIFICATE-----
"""
