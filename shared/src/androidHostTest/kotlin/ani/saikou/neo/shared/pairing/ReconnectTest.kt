package ani.saikou.neo.shared.pairing

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.EOFException
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.Signature
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ReconnectTest {
    private val loopback = InetAddress.getLoopbackAddress()
    private val tvIdentity = SoftwareSigner()
    private val phoneIdentity = SoftwareSigner()
    private val phones = MemoryPhones(listOf(PairedPhone(PHONE_ID, "Pixel 9", phoneIdentity.publicKey(), 100)))
    private val reached = CopyOnWriteArrayList<PairedPhone>()
    private val servers = mutableListOf<ServerSocket>()

    @AfterTest
    fun closeServers() = servers.forEach(ServerSocket::close)

    private class MemoryPhones(
        var phones: List<PairedPhone>,
    ) : PairedPhoneStore {
        override fun readPhones() = phones

        override fun savePhones(phones: List<PairedPhone>) {
            this.phones = phones
        }

        override fun updatePhones(change: (List<PairedPhone>) -> List<PairedPhone>) {
            phones = change(phones)
        }
    }

    /** Real sockets, so a stuck test fails instead of hanging the build. */
    private fun reconnecting(block: suspend CoroutineScope.() -> Unit) = runBlocking { withTimeout(10_000) { block() } }

    /**
     * A TV listening with [identity], handing each phone that gets through to [onPhone], which by default writes back
     * whatever the phone sends once.
     */
    private fun CoroutineScope.tv(
        identity: IdentitySigner = tvIdentity,
        handshakeTimeoutMillis: Long = 500,
        sessionMillis: Long = 10_000,
        onPhone: suspend (ReachedPhone) -> Unit = { echoOnce(it.channel) },
    ): ReconnectListener {
        val server = ServerSocket(0, 50, loopback).also { servers += it }
        val listener = ReconnectListener(TV_ID, identity, phones, server, handshakeTimeoutMillis, sessionMillis)
        launch {
            try {
                listener.serve {
                    reached += it.phone
                    onPhone(it)
                }
            } catch (_: PairingException) {
                // Closed at the end of the test.
            }
        }
        return listener
    }

    private suspend fun echoOnce(
        channel: PairingChannel,
        waitMillis: Int = 1_000,
    ) = withContext(Dispatchers.IO) { channel.send(channel.receive(waitMillis)) }

    private suspend fun phone(
        listener: ReconnectListener,
        tvKey: IdentityKey = tvIdentity.publicKey(),
        identity: IdentitySigner = phoneIdentity,
    ) = reconnectToTv(loopback.hostAddress!!, listener.port, TV_ID, tvKey, PHONE_ID, identity, timeoutMillis = 2_000)

    @Test
    fun aPairedPhoneReachesTheTvAndTheyTalk() =
        reconnecting {
            val listener = tv()

            val channel = phone(listener)
            val echoed =
                withContext(Dispatchers.IO) {
                    channel.send("hello".encodeToByteArray())
                    channel.receive(1_000)
                }

            assertContentEquals("hello".encodeToByteArray(), echoed)
            assertEquals(listOf(PHONE_ID), reached.map { it.id })
            channel.close()
            listener.close()
        }

    @Test
    fun aPhoneThatIsNotOnTheListHearsTheTvForgotIt() =
        reconnecting {
            phones.phones = emptyList()
            val listener = tv()

            assertFailsWith<TvForgotPhoneException> { phone(listener) }
            assertTrue(reached.isEmpty())
            listener.close()
        }

    @Test
    fun aTvWithAnotherKeyIsDropped() =
        reconnecting {
            val listener = tv(identity = SoftwareSigner())

            val failure = assertFailsWith<PairingException> { phone(listener) }

            assertTrue(failure !is TvForgotPhoneException)
            assertTrue(reached.isEmpty())
            listener.close()
        }

    @Test
    fun aRefusalNotSignedByTheSavedTvIsNotBelieved() =
        reconnecting {
            phones.phones = emptyList()
            val listener = tv(identity = SoftwareSigner())

            val failure = assertFailsWith<PairingException> { phone(listener) }

            assertTrue(failure !is TvForgotPhoneException)
            listener.close()
        }

    @Test
    fun aPhoneWithAnotherKeyIsDropped() =
        reconnecting {
            val listener = tv()

            assertFailsWith<PairingException> { phone(listener, identity = SoftwareSigner()) }
            assertTrue(reached.isEmpty())
            listener.close()
        }

    @Test
    fun aReplayedHandshakeIsDropped() =
        reconnecting {
            val listener = tv()
            // Someone on the network records a good reconnect...
            val recorded =
                withContext(Dispatchers.IO) {
                    Socket(loopback, listener.port).use { socket ->
                        val phone = PhoneReconnect(TV_ID, tvIdentity.publicKey(), PHONE_ID, phoneIdentity)
                        val hello = phone.hello()
                        socket.writeFrame(hello)
                        val proof = phone.prove(socket.readFrame())
                        socket.writeFrame(proof)
                        phone.finish(socket.readFrame())
                        hello to proof
                    }
                }

            // ...and plays it back.
            withContext(Dispatchers.IO) {
                Socket(loopback, listener.port).use { socket ->
                    socket.writeFrame(recorded.first)
                    socket.readFrame()
                    socket.writeFrame(recorded.second)
                    assertFailsWith<IOException> { socket.readFrame() }
                }
            }
            assertEquals(1, reached.size)
            listener.close()
        }

    @Test
    fun aSilentPhoneIsDroppedQuickly() =
        reconnecting {
            val listener = tv()

            val started = System.nanoTime()
            withContext(Dispatchers.IO) {
                Socket(loopback, listener.port).use { socket ->
                    socket.soTimeout = 5_000
                    assertIs<EOFException>(assertFailsWith<IOException> { socket.readFrame() })
                }
            }

            assertTrue((System.nanoTime() - started) / 1_000_000 < 2_000)
            listener.close()
        }

    @Test
    fun silentConnectionsFromOneAddressCantKeepAPhoneOut() =
        reconnecting {
            // Long enough that the silent ones would still hold every slot.
            val listener = tv(handshakeTimeoutMillis = 5_000)
            val silent = withContext(Dispatchers.IO) { List(6) { Socket(loopback, listener.port) } }

            val channel = phone(listener)
            // A round trip, so the TV has handed the phone on before checking.
            withContext(Dispatchers.IO) {
                channel.send("hi".encodeToByteArray())
                channel.receive(1_000)
            }

            assertEquals(listOf(PHONE_ID), reached.map { it.id })
            channel.close()
            silent.forEach(Socket::close)
            listener.close()
        }

    @Test
    fun aTvThatNeverAnswersTimesOut() =
        reconnecting {
            val silent = ServerSocket(0, 50, loopback).also { servers += it }
            val accepted = CompletableDeferred<Socket>()
            launch(Dispatchers.IO) { accepted.complete(silent.accept()) }

            val started = System.nanoTime()
            assertFailsWith<PairingException> {
                reconnectToTv(loopback.hostAddress!!, silent.localPort, TV_ID, tvIdentity.publicKey(), PHONE_ID, phoneIdentity, 300)
            }

            assertTrue((System.nanoTime() - started) / 1_000_000 < 2_000)
            accepted.await().close()
        }

    @Test
    fun aHelloForAnotherTvIsRefused() =
        reconnecting {
            val listener = tv()

            assertFailsWith<PairingException> {
                reconnectToTv(loopback.hostAddress!!, listener.port, "another-tv", tvIdentity.publicKey(), PHONE_ID, phoneIdentity, 2_000)
            }
            assertTrue(reached.isEmpty())
            listener.close()
        }

    /** Waits for the phone's next message for up to [millis], so the phone stays connected. */
    private suspend fun hold(
        channel: PairingChannel,
        millis: Int = 5_000,
    ) = withContext(Dispatchers.IO) { runCatching { channel.receive(millis) } }

    /** Whether [channel] was closed by the TV: a read fails well before its timeout. */
    private suspend fun closedByTv(channel: PairingChannel): Boolean =
        withContext(Dispatchers.IO) {
            val started = System.nanoTime()
            runCatching { channel.receive(4_000) }.isFailure && (System.nanoTime() - started) / 1_000_000 < 3_000
        }

    @Test
    fun aPhoneThatStaysTooLongIsClosed() =
        reconnecting {
            val listener = tv(sessionMillis = 300, onPhone = { hold(it.channel) })

            val channel = phone(listener)

            assertTrue(closedByTv(channel))
            channel.close()
            listener.close()
        }

    @Test
    fun aPhoneReconnectingReplacesItsOldConnection() =
        reconnecting {
            val listener = tv(onPhone = { echoOnce(it.channel, waitMillis = 5_000) })

            val first = phone(listener)
            val second = phone(listener)

            assertTrue(closedByTv(first))
            val echoed =
                withContext(Dispatchers.IO) {
                    second.send("hi".encodeToByteArray())
                    second.receive(1_000)
                }
            assertContentEquals("hi".encodeToByteArray(), echoed)
            second.close()
            listener.close()
        }

    @Test
    fun aFifthPhoneAtOnceIsTurnedAway() =
        reconnecting {
            val others = List(5) { SoftwareSigner() }
            phones.phones = others.mapIndexed { i, signer -> PairedPhone("phone-$i", "Phone $i", signer.publicKey(), 100) }
            val listener = tv(onPhone = { echoOnce(it.channel, waitMillis = 5_000) })

            val connected =
                others.mapIndexed { i, signer ->
                    reconnectToTv(loopback.hostAddress!!, listener.port, TV_ID, tvIdentity.publicKey(), "phone-$i", signer, 2_000)
                }

            assertTrue(closedByTv(connected[4]))
            val echoed =
                withContext(Dispatchers.IO) {
                    connected[0].send("hi".encodeToByteArray())
                    connected[0].receive(1_000)
                }
            assertContentEquals("hi".encodeToByteArray(), echoed)
            connected.forEach(PairingChannel::close)
            listener.close()
        }

    private companion object {
        const val TV_ID = "tv-1"
        const val PHONE_ID = "phone-1"
    }
}

/** An identity key held in memory, standing in for the Keystore one. */
internal class SoftwareSigner : IdentitySigner {
    private val keys = PairingKeyPair.generate()

    override fun publicKey() = IdentityKey(keys.publicKey)

    override fun sign(data: ByteArray): ByteArray =
        Signature.getInstance("SHA256withECDSA").run {
            initSign(keys.keyPair.private)
            update(data)
            sign()
        }
}
