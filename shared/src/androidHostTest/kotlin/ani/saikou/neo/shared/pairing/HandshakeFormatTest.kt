package ani.saikou.neo.shared.pairing

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

/** The handshake's first message says which side to update when the formats differ (#611). */
class HandshakeFormatTest {
    private val loopback = InetAddress.getLoopbackAddress()
    private val host = loopback.hostAddress!!
    private val tvKeys = PairingKeyPair.generate()
    private val session = newPairingSessionId()
    private val servers = mutableListOf<ServerSocket>()

    @AfterTest
    fun closeServers() = servers.forEach(ServerSocket::close)

    private fun server() = ServerSocket(0, 50, loopback).also { servers += it }

    /** Real sockets, so a stuck test fails instead of hanging the build. */
    private fun handshake(block: suspend CoroutineScope.() -> Unit) = runBlocking { withTimeout(10_000) { block() } }

    private suspend fun pairFormats(
        phone: Int,
        tv: Int,
    ): PairingFormatException {
        val listener = PairingListener(tvKeys, session, server(), handshakeTimeoutMillis = 1_000, format = tv)
        return coroutineScopeWith(listener) {
            assertFailsWith<PairingFormatException> { connectToTv(host, listener.port, tvKeys.publicKey, session, 2_000, format = phone) }
        }
    }

    private suspend fun <T> coroutineScopeWith(
        listener: PairingListener,
        block: suspend () -> T,
    ): T =
        coroutineScope {
            val tv = launch { ignoreClosing { listener.accept() } }
            try {
                block()
            } finally {
                listener.close()
                tv.cancel()
            }
        }

    @Test
    fun anOlderPhoneHearsToUpdateItself() =
        handshake {
            assertEquals(OutdatedSide.Phone, pairFormats(phone = 1, tv = 2).outdated)
        }

    @Test
    fun aNewerPhoneHearsToUpdateTheTv() =
        handshake {
            assertEquals(OutdatedSide.Tv, pairFormats(phone = 2, tv = 1).outdated)
        }

    @Test
    fun aPhoneAndTvOnANewerFormatStillPair() =
        handshake {
            val listener = PairingListener(tvKeys, session, server(), handshakeTimeoutMillis = 1_000, format = 2)
            val tv = async { listener.accept() }
            val phone = connectToTv(host, listener.port, tvKeys.publicKey, session, 2_000, format = 2)
            assertEquals(tv.await().checkCode, phone.checkCode)
            phone.close()
            listener.close()
        }

    private val tvIdentity = SoftwareSigner()
    private val phoneIdentity = SoftwareSigner()
    private val phones =
        object : PairedPhoneStore {
            override fun readPhones() = listOf(PairedPhone("phone-1", "Pixel 9", phoneIdentity.publicKey(), 100))

            override fun savePhones(phones: List<PairedPhone>) = Unit

            override fun updatePhones(change: (List<PairedPhone>) -> List<PairedPhone>) = Unit
        }

    private suspend fun reconnectFormats(
        phone: Int,
        tv: Int,
    ): Pair<PairingFormatException, Boolean> =
        coroutineScope {
            val listener = ReconnectListener("tv-1", tvIdentity, phones, server(), handshakeTimeoutMillis = 1_000, format = tv)
            var reached = false
            val serving = launch { ignoreClosing { listener.serve { reached = true } } }
            try {
                val e =
                    assertFailsWith<PairingFormatException> {
                        reconnectToTv(host, listener.port, "tv-1", tvIdentity.publicKey(), "phone-1", phoneIdentity, 2_000, format = phone)
                    }
                e to reached
            } finally {
                listener.close()
                serving.cancel()
            }
        }

    @Test
    fun anOlderPhoneReconnectingHearsToUpdateItself() =
        handshake {
            val (e, reached) = reconnectFormats(phone = 1, tv = 2)
            assertEquals(OutdatedSide.Phone, e.outdated)
            assertFalse(reached)
        }

    @Test
    fun aNewerPhoneReconnectingHearsToUpdateTheTv() =
        handshake {
            val (e, reached) = reconnectFormats(phone = 2, tv = 1)
            assertEquals(OutdatedSide.Tv, e.outdated)
            assertFalse(reached)
        }

    @Test
    fun aOneByteAnswerOnTheSameFormatIsJustAFailure() =
        handshake {
            val server = server()
            launch(Dispatchers.IO) {
                server.accept().use {
                    it.readFrame()
                    it.writeFrame(byteArrayOf(PAIRING_FORMAT.toByte()))
                }
            }
            val e = assertFailsWith<PairingException> { connectToTv(host, server.localPort, tvKeys.publicKey, session, 2_000) }
            assertFalse(e is PairingFormatException)
        }

    /** The listeners throw when they're closed at the end of a test. */
    private suspend fun ignoreClosing(block: suspend () -> Unit) {
        try {
            block()
        } catch (_: PairingException) {
            // Closed.
        }
    }
}
