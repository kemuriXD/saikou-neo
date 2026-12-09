package ani.saikou.neo.shared.pairing

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import java.net.BindException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class ListenWhenReachableTest {
    private val address = InetAddress.getLoopbackAddress()
    private val socket = ServerSocket()

    @AfterTest
    fun closeSocket() = socket.close()

    @Test
    fun anAddressIsListenedOnAtOnce() =
        runTest {
            val server = listenWhenReachable({ address }, { socket }, RETRY)

            assertEquals(socket, server)
            assertEquals(0, currentTime)
        }

    @Test
    fun noNetworkYetLooksAgainLater() =
        runTest {
            val found = ArrayDeque(listOf(null, null, address))

            val server = listenWhenReachable({ found.removeFirst() }, { socket }, RETRY)

            assertEquals(socket, server)
            assertEquals(2 * RETRY, currentTime)
        }

    @Test
    fun aLookupThatFailsLooksAgainLater() =
        runTest {
            var lookups = 0

            val server =
                listenWhenReachable(
                    { if (lookups++ == 0) throw SocketException("Interfaces changed") else address },
                    { socket },
                    RETRY,
                )

            assertEquals(socket, server)
            assertEquals(RETRY, currentTime)
        }

    @Test
    fun aLookupRefusedOutrightLooksAgainLater() =
        runTest {
            var lookups = 0

            val server =
                listenWhenReachable(
                    { if (lookups++ == 0) throw SecurityException("No network access") else address },
                    { socket },
                    RETRY,
                )

            assertEquals(socket, server)
            assertEquals(RETRY, currentTime)
        }

    @Test
    fun anAddressThatGoesAwayBeforeTheBindLooksAgainLater() =
        runTest {
            var binds = 0

            val server =
                listenWhenReachable(
                    { address },
                    { if (binds++ == 0) throw BindException("Cannot assign requested address") else socket },
                    RETRY,
                )

            assertEquals(socket, server)
            assertEquals(RETRY, currentTime)
        }

    private companion object {
        const val RETRY = 5_000L
    }
}
