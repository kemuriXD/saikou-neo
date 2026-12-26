package ani.saikou.neo.shared.pairing

import ani.saikou.neo.shared.sources.ListedSource
import ani.saikou.neo.shared.sources.OfferResult
import ani.saikou.neo.shared.sources.PickedSources
import ani.saikou.neo.shared.sources.SourcesOnTv
import ani.saikou.neo.shared.sources.TvSource
import ani.saikou.neo.shared.sources.TvSources
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Send a source to a paired TV without a code (#773). Robolectric for org.json. */
@RunWith(RobolectricTestRunner::class)
class SourcesLinkTest {
    private val loopback = InetAddress.getLoopbackAddress()
    private val tvIdentity = SoftwareSigner()
    private val phoneIdentity = SoftwareSigner()
    private val phone = PairedPhone(PHONE_ID, "Pixel 9", phoneIdentity.publicKey(), 100)
    private val phones = ReportsLinkTest.MemoryPhones(listOf(phone))
    private val servers = mutableListOf<ServerSocket>()
    private val has = TvSources(listOf(TvSource("com.example.old", "1.0.0", hasList = true)), 1..5)
    private val picked =
        PickedSources.FromList(
            "https://example.com/sources.json",
            listOf(ListedSource("com.example.fresh", "Fresh", "1.0.0", 1, "https://example.com/fresh.apk")),
        )
    private val offers = mutableListOf<Pair<PairedPhone, PickedSources>>()

    @AfterTest
    fun closeServers() = servers.forEach(ServerSocket::close)

    private fun linked(block: suspend CoroutineScope.() -> Unit) = runBlocking { withTimeout(10_000) { block() } }

    private fun CoroutineScope.tv(sources: SourcesOnTv?): ReconnectListener {
        val server = ServerSocket(0, 50, loopback).also { servers += it }
        val listener = ReconnectListener(TV_ID, tvIdentity, phones, server)
        val reports = ReportsForPhones(ReportsLinkTest.MemoryWaiting(), phones) { 0L }
        launch {
            try {
                listener.serve { servePhone(it, reports, { true }, { null }, NoMalAccount, sources = sources) { 0 } }
            } catch (_: PairingException) {
                // Closed at the end of the test.
            }
        }
        return listener
    }

    private fun sources(shows: Boolean = true) =
        SourcesOnTv({ has }) { from, picks ->
            offers += from to picks
            shows
        }

    private suspend fun reach(
        listener: ReconnectListener,
        identity: IdentitySigner = phoneIdentity,
    ) = reconnectToTv(loopback.hostAddress!!, listener.port, TV_ID, tvIdentity.publicKey(), PHONE_ID, identity, timeoutMillis = 2_000)

    @Test
    fun aPairedPhoneHearsWhatTheTvHasAndSendsItsPicks() =
        linked {
            val listener = tv(sources())

            assertEquals(has, askTvSources(reach(listener)))
            assertEquals(OfferResult.Taken, offerSources(reach(listener), picked))

            assertEquals(listOf<Pair<PairedPhone, PickedSources>>(phone to picked), offers)
            listener.close()
        }

    @Test
    fun aTvThatCannotShowThemNowSaysItIsBusy() =
        linked {
            val listener = tv(sources(shows = false))

            assertEquals(OfferResult.Busy, offerSources(reach(listener), picked))
            listener.close()
        }

    @Test
    fun picksThatFailTheTvsChecksAreRefusedAndNeverShown() =
        linked {
            val listener = tv(sources())
            val notSecure = PickedSources.OneApk("http://example.com/source.apk")

            assertEquals(OfferResult.Refused, offerSources(reach(listener), notSecure))
            assertTrue(offers.isEmpty())
            listener.close()
        }

    @Test
    fun aPhoneWithoutTheSavedKeyGetsNothing() =
        linked {
            val listener = tv(sources())

            assertFailsWith<PairingException> { offerSources(reach(listener, SoftwareSigner()), picked) }
            assertTrue(offers.isEmpty())
            listener.close()
        }

    @Test
    fun aTvWithoutThisAnswersNothingAndThePhoneHearsAFailure() =
        linked {
            val listener = tv(sources = null)

            assertFailsWith<PairingException> { askTvSources(reach(listener)) }
            listener.close()
        }

    @Test
    fun onlyTheRightMessagesCount() {
        assertTrue(SourcesLinkMessages.isGetTvSources(SourcesLinkMessages.getTvSources()))
        assertFalse(SourcesLinkMessages.isGetTvSources(SourcesLinkMessages.busy()))
        assertFalse(SourcesLinkMessages.isBusy(SourcesMessages.received()))
        assertTrue(SourcesMessages.isPicked("""{"v":1,"type":"sources","apk":"nonsense"}""".encodeToByteArray()))
        assertFalse(SourcesMessages.isPicked(ByteArray(65_001) { ' '.code.toByte() }))
    }
}

private const val TV_ID = "tv-1"
private const val PHONE_ID = "phone-1"
