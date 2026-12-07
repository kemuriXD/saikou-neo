package ani.saikou.neo.shared.discord

import ani.saikou.neo.shared.pairing.CollectedFromTvs
import ani.saikou.neo.shared.pairing.DiscordGrantNotSentException
import ani.saikou.neo.shared.pairing.DiscordGrantResult
import ani.saikou.neo.shared.pairing.PairedTv
import ani.saikou.neo.shared.pairing.PairedTvStore
import ani.saikou.neo.shared.pairing.PairingException
import ani.saikou.neo.shared.pairing.TvForgotPhoneException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class DiscordTvsViewModelTest {
    private val main = StandardTestDispatcher()
    private val redirect = "app://oauth/discord"
    private val identityKey =
        ani.saikou.neo.shared.pairing
            .IdentityKey(ByteArray(65) { 4 })
    private val livingRoom = PairedTv("tv-1", "Living room TV", 1_700_000_000, identityKey)
    private val bedroom = PairedTv("tv-2", "Bedroom Fire TV", 1_700_000_000, identityKey)
    private val spareRoom = PairedTv("tv-3", "Spare room TV", 1_700_000_000)
    private val grant = DiscordGrant("the-access", "the-refresh", 9_000, setOf("identify", "sdk.social_layer_presence"))
    private val profile = DiscordProfile("1", "kemuri", "Kemuri", "https://cdn.discordapp.com/embed/avatars/0.png")

    private class Saved(
        var attempt: DiscordPendingSignIn? = null,
        var connected: Set<String> = emptySet(),
    ) : DiscordTvStore {
        override fun readAttempt() = attempt

        override fun saveAttempt(pending: DiscordPendingSignIn) {
            attempt = pending
        }

        override fun clearAttempt() {
            attempt = null
        }

        override fun readConnected() = connected

        override fun saveConnected(tvIds: Set<String>) {
            connected = tvIds
        }
    }

    private class Tvs(
        var tvs: List<PairedTv>,
    ) : PairedTvStore {
        override fun readTvs() = tvs

        override fun saveTvs(tvs: List<PairedTv>) {
            this.tvs = tvs
        }
    }

    /** What the fakes saw. */
    private class Calls {
        val sentTo = mutableListOf<String>()
        val revoked = mutableListOf<DiscordGrant>()
        val disconnected = mutableListOf<String>()
        val joined = mutableListOf<String>()
        val left = mutableListOf<String>()
    }

    private fun TestScope.model(
        saved: Saved = Saved(),
        tvs: Tvs = Tvs(listOf(livingRoom, bedroom, spareRoom)),
        reached: Set<String> = setOf("tv-1"),
        calls: Calls = Calls(),
        send: suspend (PairedTv) -> DiscordGrantResult = { DiscordGrantResult.Saved(profile) },
        disconnect: suspend (PairedTv) -> Unit = {},
        swap: suspend () -> Unit = {},
    ) = DiscordTvsViewModel(
        clientId = "1234",
        request =
            DiscordGrantRequest(saved, "1234", redirect, { 1_000 }) { _, _ ->
                swap()
                DiscordAuthResult.Success(grant)
            },
        store = saved,
        tvStore = tvs,
        findTvs = { CollectedFromTvs(emptyList(), reached.associateWith { true }, reached = reached) },
        send = { tv, _ ->
            calls.sentTo += tv.id
            send(tv)
        },
        disconnect = { tv ->
            disconnect(tv)
            calls.disconnected += tv.id
        },
        revoke = { calls.revoked += it },
        onConnected = { calls.joined += it },
        onDisconnected = { calls.left += it },
        io = main,
    )

    private fun answer(saved: Saved) = "$redirect?code=the-code&state=${saved.attempt!!.attempt.state}"

    @BeforeTest
    fun useTestMain() = Dispatchers.setMain(main)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    @Test
    fun yourTvsSayWhichAreConnectedInReachOrNeedPairing() =
        runTest(main) {
            val model = model(saved = Saved(connected = setOf("tv-1")))

            model.refresh()
            advanceUntilIdle()

            val rows = model.state.value.tvs
            assertEquals(listOf(true, false, false), rows.map { it.connected })
            assertEquals(listOf(true, false, null), rows.map { it.inReach })
            assertEquals(listOf(false, false, true), rows.map { it.tv.needsPairing })
        }

    @Test
    fun connectingAReachableTvAsksDiscordWithoutTheConsentScreen() =
        runTest(main) {
            val saved = Saved()
            val model = model(saved = saved)
            advanceUntilIdle()

            model.connect("tv-1")
            val url = model.browser.first()

            assertTrue("prompt=none" in url)
            assertEquals("tv-1", saved.attempt?.tvId)
        }

    @Test
    fun aTvThatKeepsTheGrantEndsOnConnected() =
        runTest(main) {
            val saved = Saved()
            val calls = Calls()
            val model = model(saved = saved, calls = calls)
            model.connect("tv-1")
            model.browser.first()

            model.finish(answer(saved))
            val connected = model.connected.first()
            advanceUntilIdle()

            assertEquals("Living room TV", connected)
            assertEquals(setOf("tv-1"), saved.connected)
            assertEquals(listOf("tv-1"), calls.sentTo)
            assertEquals(listOf("tv-1"), calls.joined)
            assertTrue(calls.revoked.isEmpty())
            assertTrue(
                model.state.value.tvs
                    .first()
                    .connected,
            )
            assertNull(model.state.value.problem)
        }

    @Test
    fun aTvThatJustKeptTheGrantCountsAsInReachEvenIfTheLastLookMissedIt() =
        runTest(main) {
            val saved = Saved()
            val model = model(saved = saved, reached = emptySet())
            model.refresh()
            advanceUntilIdle()
            model.connect("tv-1")
            model.browser.first()

            model.finish(answer(saved))
            advanceUntilIdle()

            assertEquals(
                true,
                model.state.value.tvs
                    .first()
                    .inReach,
            )
        }

    @Test
    fun aGrantTheTvRefusesIsEndedWithDiscord() =
        runTest(main) {
            val saved = Saved()
            val calls = Calls()
            val model = model(saved = saved, calls = calls, send = { DiscordGrantResult.Refused })
            model.connect("tv-1")
            model.browser.first()

            model.finish(answer(saved))
            advanceUntilIdle()

            assertEquals(listOf(grant), calls.revoked)
            assertEquals(DiscordTvProblem.Failed, model.state.value.problem)
            assertTrue(saved.connected.isEmpty())
        }

    @Test
    fun aTvOutOfReachGetsNothingAndTheGrantIsEnded() =
        runTest(main) {
            val saved = Saved()
            val calls = Calls()
            val model =
                model(saved = saved, calls = calls, send = { throw DiscordGrantNotSentException(PairingException("not on this network")) })
            model.connect("tv-1")
            model.browser.first()

            model.finish(answer(saved))
            advanceUntilIdle()

            assertEquals(listOf(grant), calls.revoked)
            assertEquals(DiscordTvProblem.OutOfReach("Living room TV"), model.state.value.problem)
        }

    @Test
    fun aTvThatStopsAnsweringAfterTheGrantWentKeepsItsGrant() =
        runTest(main) {
            val saved = Saved()
            val calls = Calls()
            // The TV may have kept it, and ending it would take its status away.
            val model = model(saved = saved, calls = calls, send = { throw PairingException("no answer") })
            model.connect("tv-1")
            model.browser.first()

            model.finish(answer(saved))
            advanceUntilIdle()

            assertTrue(calls.revoked.isEmpty())
            assertEquals(DiscordTvProblem.OutOfReach("Living room TV"), model.state.value.problem)
            // Listed as connected, so Disconnect and Sign out still reach it.
            assertEquals(setOf("tv-1"), saved.connected)
        }

    @Test
    fun aTvThatRemovedThisPhoneNeedsPairingAgain() =
        runTest(main) {
            val saved = Saved()
            val model = model(saved = saved, send = { throw DiscordGrantNotSentException(TvForgotPhoneException()) })
            model.connect("tv-1")
            model.browser.first()

            model.finish(answer(saved))
            advanceUntilIdle()

            assertEquals(DiscordTvProblem.PairAgain("Living room TV"), model.state.value.problem)
        }

    @Test
    fun whenDiscordWantsConsentItAsksAgainWithTheConsentScreen() =
        runTest(main) {
            val saved = Saved()
            val model = model(saved = saved)
            model.connect("tv-1")
            model.browser.first()

            model.finish("$redirect?error=consent_required&state=${saved.attempt!!.attempt.state}")
            val again = model.browser.first()

            assertTrue("prompt=none" !in again)
            assertEquals("tv-1", saved.attempt?.tvId)
        }

    @Test
    fun anAnswerForAnotherSignInChangesNothing() =
        runTest(main) {
            val saved = Saved()
            val calls = Calls()
            val model = model(saved = saved, calls = calls)
            model.connect("tv-1")
            model.browser.first()

            model.finish("$redirect?code=x&state=someone-else")
            advanceUntilIdle()

            assertTrue(calls.sentTo.isEmpty())
            assertNull(model.state.value.problem)
            assertEquals("tv-1", saved.attempt?.tvId)
        }

    @Test
    fun disconnectClearsThatTv() =
        runTest(main) {
            val saved = Saved(connected = setOf("tv-1", "tv-2"))
            val calls = Calls()
            val model = model(saved = saved, calls = calls)

            model.disconnect("tv-1")
            advanceUntilIdle()

            assertEquals(listOf("tv-1"), calls.disconnected)
            assertEquals(setOf("tv-2"), saved.connected)
            assertEquals(listOf("tv-1"), calls.left)
            assertEquals(
                listOf(false, true),
                model.state.value.tvs
                    .take(2)
                    .map { it.connected },
            )
        }

    @Test
    fun aTvThatCantBeReachedStaysConnectedAndSaysSo() =
        runTest(main) {
            val saved = Saved(connected = setOf("tv-1"))
            val model = model(saved = saved, disconnect = { throw PairingException("away") })

            model.disconnect("tv-1")
            advanceUntilIdle()

            assertEquals(setOf("tv-1"), saved.connected)
            assertEquals(DiscordTvProblem.CouldntDisconnect("Living room TV"), model.state.value.problem)
        }

    @Test
    fun signOutDisconnectsEveryTvItCanReachAndNamesTheRest() =
        runTest(main) {
            val saved = Saved(connected = setOf("tv-1", "tv-2"))
            val calls = Calls()
            val model = model(saved = saved, calls = calls, disconnect = { if (it.id == "tv-2") throw PairingException("away") })

            model.signOut()
            advanceUntilIdle()

            assertEquals(listOf("tv-1"), calls.disconnected)
            assertTrue(saved.connected.isEmpty())
            assertEquals(listOf("Bedroom Fire TV"), model.state.value.stillShowing)
            assertEquals(setOf("tv-1", "tv-2"), calls.left.toSet())

            model.dismissStillShowing()
            assertTrue(
                model.state.value.stillShowing
                    .isEmpty(),
            )
        }

    @Test
    fun anAnswerAfterSignOutConnectsNothing() =
        runTest(main) {
            val saved = Saved()
            val calls = Calls()
            val model = model(saved = saved, calls = calls)
            model.connect("tv-1")
            model.browser.first()
            val late = answer(saved)

            model.signOut()
            advanceUntilIdle()
            model.finish(late)
            advanceUntilIdle()

            assertTrue(calls.sentTo.isEmpty())
            assertTrue(saved.connected.isEmpty())
        }

    @Test
    fun aGrantSwappedWhileSigningOutIsEndedNotSent() =
        runTest(main) {
            val saved = Saved(connected = setOf("tv-2"))
            val calls = Calls()
            val swapping = CompletableDeferred<Unit>()
            val model = model(saved = saved, calls = calls, swap = { swapping.await() })
            model.connect("tv-1")
            model.browser.first()

            // The answer is read first, then Sign out takes its turn before the grant goes out.
            model.finish(answer(saved))
            advanceUntilIdle()
            model.signOut()
            advanceUntilIdle()
            swapping.complete(Unit)
            advanceUntilIdle()

            assertTrue(calls.sentTo.isEmpty())
            assertEquals(listOf(grant), calls.revoked)
            assertTrue(saved.connected.isEmpty())
        }
}
