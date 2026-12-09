package ani.saikou.neo.shared.sources

import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.TlsVersion
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import java.net.InetAddress
import java.security.MessageDigest
import java.security.cert.CertPathValidatorException
import java.security.cert.CertificateException
import java.util.Date
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException
import javax.net.ssl.X509TrustManager
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BundledTlsTest {
    private val server = MockWebServer()

    private val serverRoot =
        HeldCertificate
            .Builder()
            .certificateAuthority(0)
            .commonName("Test root")
            .build()
    private val serverLeaf =
        HeldCertificate
            .Builder()
            .commonName("localhost")
            .addSubjectAlternativeName("localhost")
            .signedBy(serverRoot)
            .build()

    @BeforeTest
    fun start() {
        val serverCerts = HandshakeCertificates.Builder().heldCertificate(serverLeaf, serverRoot.certificate).build()
        server.useHttps(serverCerts.sslSocketFactory())
        server.start()
    }

    @AfterTest
    fun stop() {
        server.close()
    }

    @Test
    fun onlyAndroidNineAndOlderGetsTheBundledLibrary() {
        assertTrue(needsBundledTls(24))
        assertTrue(needsBundledTls(28))
        assertFalse(needsBundledTls(29))
        assertFalse(needsBundledTls(36))
    }

    @Test
    fun theBundledRootIsIsrgRootX2() {
        val root = isrgRootX2()

        assertEquals("CN=ISRG Root X2,O=Internet Security Research Group,C=US", root.subjectX500Principal.name)
        assertEquals(root.subjectX500Principal, root.issuerX500Principal)
        val fingerprint = MessageDigest.getInstance("SHA-256").digest(root.encoded).joinToString("") { "%02x".format(it) }
        assertEquals("69729b8e15a86efc177a57afb7171dfc64add28c2fca8cf1507e34453ccb1470", fingerprint)
        // Fails once the root expires, so we notice before a stream does.
        root.checkValidity(Date())
    }

    @Test
    fun anExtraRootIsTrustedAlongsideThePlatformRoots() {
        val tls = bundledTls(bundledProvider(), extraRoots = listOf(serverRoot.certificate), platformTrust = rejectAll())

        tls.trustManager.checkServerTrusted(arrayOf(serverLeaf.certificate, serverRoot.certificate), "ECDHE_ECDSA")
    }

    @Test
    fun aRootThatIsNeitherPlatformNorExtraIsRefused() {
        val tls = bundledTls(bundledProvider(), extraRoots = emptyList(), platformTrust = rejectAll())

        assertFailsWith<CertificateException> {
            tls.trustManager.checkServerTrusted(arrayOf(serverLeaf.certificate, serverRoot.certificate), "ECDHE_ECDSA")
        }
    }

    @Test
    fun aRefusalThatIsNotAboutTheRootDoesNotFallBack() {
        // A pin or policy failure from the system must stand, even for a chain the extra root would accept.
        val pinned = rejectAll(CertificateException("Pin verification failed"))
        val tls = bundledTls(bundledProvider(), extraRoots = listOf(serverRoot.certificate), platformTrust = pinned)

        assertFailsWith<CertificateException> {
            tls.trustManager.checkServerTrusted(arrayOf(serverLeaf.certificate, serverRoot.certificate), "ECDHE_ECDSA")
        }
    }

    @Test
    fun theBundledClientStillChecksTheHostName() {
        server.enqueue(MockResponse.Builder().body("ok").build())
        val tls = bundledTls(bundledProvider(), extraRoots = listOf(serverRoot.certificate), platformTrust = rejectAll())
        val client = OkHttpClient.Builder().bundledTlsWhenNeeded(sdk = 28) { tls }.build()
        // The certificate names localhost, not the address.
        val url =
            server
                .url("/")
                .newBuilder()
                .host("127.0.0.1")
                .build()

        assertFailsWith<SSLPeerUnverifiedException> { client.newCall(Request.Builder().url(url).build()).execute() }
    }

    @Test
    fun aServerTheSystemTrustsStillWorksAfterTheSwitch() {
        val platform =
            HandshakeCertificates
                .Builder()
                .addTrustedCertificate(serverRoot.certificate)
                .build()
                .trustManager
        val tls = bundledTls(bundledProvider(), extraRoots = emptyList(), platformTrust = platform)

        tls.trustManager.checkServerTrusted(arrayOf(serverLeaf.certificate, serverRoot.certificate), "ECDHE_ECDSA")
    }

    @Test
    fun theBundledClientSpeaksTlsOneThreeToAnExtraRootHost() {
        server.enqueue(MockResponse.Builder().body("ok").build())
        val tls = bundledTls(bundledProvider(), extraRoots = listOf(serverRoot.certificate), platformTrust = rejectAll())
        val client =
            OkHttpClient
                .Builder()
                .dns(ipv4Only)
                .bundledTlsWhenNeeded(sdk = 28) { tls }
                .build()

        client.newCall(Request.Builder().url(server.url("/")).build()).execute().use {
            assertEquals(TlsVersion.TLS_1_3, it.handshake?.tlsVersion)
            assertEquals("ok", it.body.string())
        }
    }

    @Test
    fun withoutTheExtraRootTheHandshakeFails() {
        server.enqueue(MockResponse.Builder().body("ok").build())
        val tls = bundledTls(bundledProvider(), extraRoots = emptyList(), platformTrust = rejectAll())
        val client =
            OkHttpClient
                .Builder()
                .dns(ipv4Only)
                .bundledTlsWhenNeeded(sdk = 28) { tls }
                .build()

        assertFailsWith<SSLHandshakeException> { client.newCall(Request.Builder().url(server.url("/")).build()).execute() }
    }

    @Test
    fun aBundledLibraryThatFailsToStartLeavesTheSystemTls() {
        // Whatever goes wrong, the client must still be built, with the system TLS.
        assertNull(tlsOrNull { throw NoClassDefFoundError("org/conscrypt/Conscrypt") })
        assertNull(tlsOrNull { throw IllegalStateException("no trust manager") })
        assertNull(tlsOrNull { throw java.io.IOException("key store") })
    }

    @Test
    fun androidTenAndNewerKeepTheSystemTls() {
        val builder = OkHttpClient.Builder()
        val before = builder.build().sslSocketFactory

        val after = builder.bundledTlsWhenNeeded(sdk = 29) { error("must not be built") }.build().sslSocketFactory

        assertEquals(before::class, after::class)
    }

    // The test server listens on IPv4 only.
    private val ipv4Only = Dns { listOf(InetAddress.getByName("127.0.0.1")) }

    /** A system that refuses every chain, by default the way Android does when it knows none of the chain's roots. */
    private fun rejectAll(refusal: CertificateException = noTrustAnchor()) =
        object : X509TrustManager {
            override fun checkClientTrusted(
                chain: Array<java.security.cert.X509Certificate>,
                authType: String,
            ) = throw refusal

            override fun checkServerTrusted(
                chain: Array<java.security.cert.X509Certificate>,
                authType: String,
            ) = throw refusal

            override fun getAcceptedIssuers() = emptyArray<java.security.cert.X509Certificate>()
        }

    private fun noTrustAnchor() = CertificateException(CertPathValidatorException("Trust anchor for certification path not found."))
}
