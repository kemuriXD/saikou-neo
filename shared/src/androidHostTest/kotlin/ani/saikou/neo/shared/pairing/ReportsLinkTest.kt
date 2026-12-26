package ani.saikou.neo.shared.pairing

import ani.saikou.neo.shared.account.MalAccount
import ani.saikou.neo.shared.account.MalAccountStore
import ani.saikou.neo.shared.account.MalProfile
import ani.saikou.neo.shared.account.MalToken
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Robolectric for org.json.
@RunWith(RobolectricTestRunner::class)
class ReportsLinkTest {
    private val loopback = InetAddress.getLoopbackAddress()
    private val tvIdentity = SoftwareSigner()
    private val phoneIdentity = SoftwareSigner()
    private val phones = MemoryPhones(listOf(PairedPhone(PHONE_ID, "Pixel 9", phoneIdentity.publicKey(), 100)))
    private val waiting = MemoryWaiting()
    private val reports = ReportsForPhones(waiting, phones) { 1_000_000L }
    private val servers = mutableListOf<ServerSocket>()

    @AfterTest
    fun closeServers() = servers.forEach(ServerSocket::close)

    private fun linked(block: suspend CoroutineScope.() -> Unit) = runBlocking { withTimeout(10_000) { block() } }

    private fun CoroutineScope.tv(
        signedIn: Boolean = true,
        aniListUser: Int? = null,
        mal: MalAccountStore = NoMalAccount,
    ): ReconnectListener {
        val server = ServerSocket(0, 50, loopback).also { servers += it }
        val listener = ReconnectListener(TV_ID, tvIdentity, phones, server)
        launch {
            try {
                listener.serve { servePhone(it, reports, { signedIn }, { aniListUser }, mal) { 0 } }
            } catch (_: PairingException) {
                // Closed at the end of the test.
            }
        }
        return listener
    }

    private suspend fun phone(listener: ReconnectListener) =
        reconnectToTv(loopback.hostAddress!!, listener.port, TV_ID, tvIdentity.publicKey(), PHONE_ID, phoneIdentity, timeoutMillis = 2_000)

    @Test
    fun aPhoneCollectsWhatWaitsForItAndTheTvStopsKeepingIt() =
        linked {
            reports.keep(CODE, SECRET)
            val listener = tv()
            val saved = mutableListOf<CollectedReport>()

            val got = collectReports(phone(listener)) { saved += it }

            assertEquals(listOf(CODE), got.reports.map { it.code })
            assertEquals(listOf(CollectedReport(CODE, SECRET, 1_000_000L)), saved)
            withContext(Dispatchers.IO) { waitUntil { reports.waitingFor(PHONE_ID).isEmpty() } }
            listener.close()
        }

    @Test
    fun withNothingWaitingThePhoneGetsNothing() =
        linked {
            val listener = tv()

            assertTrue(collectReports(phone(listener)) {}.reports.isEmpty())
            listener.close()
        }

    @Test
    fun thePhoneHearsWhetherTheTvIsSignedIn() =
        linked {
            val signedIn = tv(signedIn = true)
            assertEquals(true, collectReports(phone(signedIn)) {}.signedIn)
            signedIn.close()

            val signedOut = tv(signedIn = false)
            assertEquals(false, collectReports(phone(signedOut)) {}.signedIn)
            signedOut.close()
        }

    @Test
    fun thePhoneHearsWhetherTheTvHasMyAnimeListForWhoIsSignedIn() =
        linked {
            val mal = OneMalAccount(MalAccount(MalProfile(3, "kemuri_ml"), MalToken("a", "r", 9_000), aniListUserId = 7))
            val connected = tv(aniListUser = 7, mal = mal)
            assertEquals(true, collectReports(phone(connected)) {}.myAnimeList)
            connected.close()

            // Kept for another AniList user, so it's no longer used.
            val otherUser = tv(aniListUser = 8, mal = mal)
            assertEquals(false, collectReports(phone(otherUser)) {}.myAnimeList)
            otherUser.close()

            val none = tv(aniListUser = 7)
            assertEquals(false, collectReports(phone(none)) {}.myAnimeList)
            none.close()
        }

    @Test
    fun anAnswerFromATvBeforeMyAnimeListSaysNothingAboutIt() {
        assertNull(ReportMessages.readMyAnimeList("""{"v":1,"type":"reports","reports":[],"signedIn":true}""".encodeToByteArray()))
        assertNull(ReportMessages.readMyAnimeList("""{"v":1,"type":"reports","reports":[],"myAnimeList":"yes"}""".encodeToByteArray()))
    }

    @Test
    fun anAnswerFromATvBeforeSignInStateSaysNothingAboutIt() {
        val text = """{"v":1,"type":"reports","reports":[]}"""

        assertNull(ReportMessages.readSignedIn(text.encodeToByteArray()))
        assertNull(ReportMessages.readSignedIn("""{"v":1,"type":"reports","reports":[],"signedIn":"no"}""".encodeToByteArray()))
    }

    @Test
    fun aCodeThePhoneCouldNotSaveKeepsWaiting() =
        linked {
            reports.keep(CODE, SECRET)
            val listener = tv()

            assertFailsWith<IllegalStateException> { collectReports(phone(listener)) { error("Storage full") } }

            Thread.sleep(300)
            assertEquals(listOf(CODE), reports.waitingFor(PHONE_ID).map { it.code })
            listener.close()
        }

    @Test
    fun theTvOnlyDropsCodesItSent() =
        linked {
            reports.keep(CODE, SECRET)
            val listener = tv()
            val channel = phone(listener)

            withContext(Dispatchers.IO) {
                channel.send(ReportMessages.getReports())
                channel.receive(2_000)
                channel.send(ReportMessages.gotReports(listOf("SN-ZZZZZ")))
            }

            Thread.sleep(300)
            assertEquals(listOf(CODE), reports.waitingFor(PHONE_ID).map { it.code })
            channel.close()
            listener.close()
        }

    @Test
    fun anythingElseFromThePhoneGetsNoReports() =
        linked {
            reports.keep(CODE, SECRET)
            val listener = tv()
            val channel = phone(listener)

            val answer =
                withContext(Dispatchers.IO) {
                    channel.send(PairingMessages.message("account").toString().encodeToByteArray())
                    runCatching { channel.receive(2_000) }
                }

            assertTrue(answer.isFailure)
            channel.close()
            listener.close()
        }

    @Test
    fun aTvThatFailsInAnyWayIsSkippedAndTheNextStillCollected() =
        linked {
            reports.keep(CODE, SECRET)
            val listener = tv()
            val inbox = MemoryInbox()
            val key = tvIdentity.publicKey()
            val tvs =
                listOf(
                    PairedTv("broken", "Bedroom", 1, key),
                    PairedTv("no-network", "Kitchen", 1, key),
                    PairedTv("newer", "Study", 1, key),
                    PairedTv(TV_ID, "Living room", 1, key),
                    PairedTv("old", "Old TV", 1, null),
                )

            val got =
                collectFrom(tvs, inbox) { tv ->
                    when (tv.id) {
                        "broken" -> throw java.security.ProviderException("Keystore failed")
                        "no-network" -> throw IllegalArgumentException("Discovery failed")
                        "newer" -> throw PairingFormatException(OutdatedSide.Phone)
                        else -> phone(listener)
                    }
                }

            assertEquals(listOf(ReportFromTv(CODE, SECRET, 1_000_000L, TV_ID, "Living room")), got.reports)
            assertEquals(got.reports, inbox.read())
            assertEquals(mapOf(TV_ID to true), got.signedIn)
            assertEquals(mapOf(TV_ID to false), got.myAnimeList)
            assertEquals(mapOf("newer" to OutdatedSide.Phone), got.outdated)
            assertEquals(setOf(TV_ID), got.reached)
            listener.close()
        }

    @Test
    fun eachTvReachedIsListedAndOnesThatRemovedThisPhoneAreToo() =
        linked {
            val listener = tv()
            val key = tvIdentity.publicKey()
            val tvs =
                listOf(
                    PairedTv("away", "Bedroom", 1, key),
                    PairedTv("removed", "Kitchen", 1, key),
                    PairedTv(TV_ID, "Living room", 1, key),
                    PairedTv("old", "Old TV", 1, null),
                )

            val got =
                collectFrom(tvs, MemoryInbox()) { tv ->
                    when (tv.id) {
                        "away" -> throw PairingException("The TV isn't on this network with the app open")
                        "removed" -> throw TvForgotPhoneException()
                        else -> phone(listener)
                    }
                }

            assertEquals(setOf(TV_ID), got.reached)
            assertEquals(setOf("removed"), got.removedPhone)
            listener.close()
        }

    @Test
    fun aSlowTvDoesNotHoldUpTheOthers() =
        linked {
            val listener = tv()
            val key = tvIdentity.publicKey()
            val tvs = listOf(PairedTv("slow", "Bedroom", 1, key), PairedTv(TV_ID, "Living room", 1, key))
            val reachedFast = CompletableDeferred<Unit>()
            var slowSawTheOther = false

            val got =
                collectFrom(tvs, MemoryInbox()) { tv ->
                    if (tv.id == "slow") {
                        // Waits for the other TV, which only comes first if they're reached at the same time.
                        slowSawTheOther = withTimeoutOrNull(2_000) { reachedFast.await() } != null
                        throw PairingException("No TV answered")
                    }
                    phone(listener).also { reachedFast.complete(Unit) }
                }

            assertTrue(slowSawTheOther)
            assertEquals(setOf(TV_ID), got.reached)
            listener.close()
        }

    @Test
    fun beforeAndroid14TheTvsAreReachedOneAtATime() =
        linked {
            val key = tvIdentity.publicKey()
            val tvs = listOf(PairedTv("a", "Bedroom", 1, key), PairedTv("b", "Kitchen", 1, key), PairedTv("c", "Hall", 1, key))
            val running =
                java.util.concurrent.atomic
                    .AtomicInteger()
            var most = 0

            collectFrom(tvs, MemoryInbox(), maxAtOnce = 1) {
                most = maxOf(most, running.incrementAndGet())
                kotlinx.coroutines.delay(50)
                running.decrementAndGet()
                throw PairingException("No TV answered")
            }

            assertEquals(1, most)
        }

    @Test
    fun reportsWithABadCodeAreLeftOut() {
        val reports =
            """{"code":"SN-4K7QX","secret":"$SECRET","sentAt":5},{"code":"<b>","secret":"$SECRET","sentAt":5},""" +
                """{"code":"SN-4K7Q0","secret":"$SECRET","sentAt":5}"""
        val text = """{"v":1,"type":"reports","reports":[$reports]}"""

        assertEquals(listOf(CollectedReport("SN-4K7QX", SECRET, 5)), ReportMessages.readReports(text.encodeToByteArray()))
    }

    @Test
    fun reportsWithoutAGoodSecretAreLeftOut() {
        val reports =
            """{"code":"SN-AAAAA","sentAt":5},{"code":"SN-BBBBB","secret":"short","sentAt":5},""" +
                """{"code":"SN-CCCCC","secret":"${SECRET.dropLast(1)}!","sentAt":5},{"code":"SN-DDDDD","secret":"$SECRET","sentAt":5}"""
        val text = """{"v":1,"type":"reports","reports":[$reports]}"""

        assertEquals(listOf("SN-DDDDD"), ReportMessages.readReports(text.encodeToByteArray())?.map { it.code })
    }

    @Test
    fun moreThanTenReportsIsNotAnAnswer() {
        val many = (1..11).joinToString(",") { """{"code":"SN-4K7Q$it","sentAt":5}""" }
        val text = """{"v":1,"type":"reports","reports":[$many]}"""

        assertNull(ReportMessages.readReports(text.encodeToByteArray()))
    }

    @Test
    fun messagesReadBack() {
        assertTrue(ReportMessages.isGetReports(ReportMessages.getReports()))
        assertEquals(listOf(CODE), ReportMessages.readGotReports(ReportMessages.gotReports(listOf(CODE))))
        assertEquals(
            listOf(CollectedReport(CODE, SECRET, 9)),
            ReportMessages.readReports(
                ReportMessages.reports(listOf(WaitingReport(CODE, SECRET, 9, setOf(PHONE_ID))), signedIn = true, myAnimeList = false),
            ),
        )
        assertEquals(false, ReportMessages.readSignedIn(ReportMessages.reports(emptyList(), signedIn = false, myAnimeList = false)))
        assertEquals(true, ReportMessages.readMyAnimeList(ReportMessages.reports(emptyList(), signedIn = true, myAnimeList = true)))
    }

    private fun waitUntil(check: () -> Boolean) {
        repeat(40) {
            if (check()) return
            Thread.sleep(50)
        }
        assertTrue(check())
    }

    internal class MemoryPhones(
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

    internal class MemoryInbox : ReportsFromTvsStore {
        private var reports: List<ReportFromTv> = emptyList()

        override fun read() = reports

        override fun add(reports: List<ReportFromTv>) {
            this.reports = this.reports.withAdded(reports)
        }

        override fun remove(code: String) {
            reports = reports.filterNot { it.code == code }
        }
    }

    internal class MemoryWaiting : WaitingReportStore {
        private var reports: List<WaitingReport> = emptyList()

        @Synchronized
        override fun update(change: (List<WaitingReport>) -> List<WaitingReport>): List<WaitingReport> {
            reports = change(reports)
            return reports
        }
    }

    private companion object {
        const val TV_ID = "tv-1"
        const val PHONE_ID = "phone-1"
        const val CODE = "SN-4K7QX"
        const val SECRET = "ntQLaE2e5-Fh7yzLq2ToHhX4obE3Ih49lXuzDpOtkg8"
    }
}

/** A TV with no MyAnimeList account, for the tests that only collect reports. */
internal object NoMalAccount : MalAccountStore {
    override fun readMalAccount(): MalAccount? = null

    override fun saveMalAccount(account: MalAccount): Boolean = error("Not expected")

    override fun clearMalAccount() = Unit
}

/** A TV that keeps [account]. */
private class OneMalAccount(
    private val account: MalAccount,
) : MalAccountStore {
    override fun readMalAccount(): MalAccount = account

    override fun saveMalAccount(account: MalAccount): Boolean = error("Not expected")

    override fun clearMalAccount() = error("Not expected")
}
