package ani.saikou.neo.shared.account

import ani.saikou.neo.shared.pairing.CollectedFromTvs
import ani.saikou.neo.shared.pairing.MalGrantResult
import ani.saikou.neo.shared.pairing.OutdatedSide
import ani.saikou.neo.shared.pairing.PairedTv
import ani.saikou.neo.shared.pairing.PairedTvStore
import ani.saikou.neo.shared.pairing.PairingException
import ani.saikou.neo.shared.pairing.PairingFormatException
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
class MalConnectViewModelTest {
    private val main = StandardTestDispatcher()
    private val redirect = "app://oauth/mal"
    private val livingRoom = PairedTv("tv-1", "Living room TV", 1_700_000_000)
    private val bedroom = PairedTv("tv-2", "Bedroom Fire TV", 1_700_000_000)

    private class Saved(
        var attempt: MalConnectAttempt? = null,
        var connections: Map<String, String> = emptyMap(),
    ) : MalConnectStore {
        override fun readAttempt() = attempt

        override fun saveAttempt(attempt: MalConnectAttempt) {
            this.attempt = attempt
        }

        override fun clearAttempt() {
            attempt = null
        }

        override fun readConnections() = connections

        override fun saveConnections(connections: Map<String, String>) {
            this.connections = connections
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

    /** What the fakes saw, so a test can check what went where. */
    private class Calls {
        var exchanged: Pair<String, String>? = null
        var sentTo: PairedTv? = null
        var sentToken: MalToken? = null
        var attemptWhenExchanging: MalConnectAttempt? = null
    }

    private val token = MalToken("the-access", "the-refresh", 9_000)

    private fun TestScope.model(
        saved: Saved = Saved(),
        tvs: Tvs = Tvs(listOf(livingRoom, bedroom)),
        reach: Map<String, Boolean> = mapOf("tv-1" to true),
        myAnimeList: Map<String, Boolean> = emptyMap(),
        calls: Calls = Calls(),
        exchange: MalResult<MalToken> = MalResult.Success(token),
        profile: MalResult<MalProfile> = MalResult.Success(MalProfile(7, "kemuri_ml")),
        send: suspend () -> MalGrantResult = { MalGrantResult.SAVED },
        clientId: String = "cid",
        now: Long = 1_000,
        look: suspend () -> CollectedFromTvs = { CollectedFromTvs(emptyList(), reach, myAnimeList) },
    ) = MalConnectViewModel(
        clientId = clientId,
        redirectUri = redirect,
        store = saved,
        tvStore = tvs,
        findTvs = look,
        exchange = { code, verifier ->
            calls.exchanged = code to verifier
            calls.attemptWhenExchanging = saved.attempt
            exchange
        },
        profile = { profile },
        send = { tv, _, sent ->
            calls.sentTo = tv
            calls.sentToken = sent
            send()
        },
        io = main,
        now = { now },
        newVerifier = { "the-verifier" },
        newState = { "the-state" },
    )

    private fun pending(tvId: String = "tv-1") = MalConnectAttempt(MalSignInAttempt("the-state", "the-verifier", 1_000), tvId)

    @BeforeTest
    fun useTestMain() = Dispatchers.setMain(main)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    @Test
    fun yourTvsShowWhoEachIsConnectedAsAndWhetherItsInReach() =
        runTest(main) {
            val model = model(saved = Saved(connections = mapOf("tv-1" to "kemuri_ml")))

            model.refresh()
            advanceUntilIdle()

            val rows = model.state.value.tvs
            assertEquals(listOf("kemuri_ml", null), rows.map { it.connectedAs })
            assertEquals(listOf(true, false), rows.map { it.inReach })
            assertEquals(false, model.state.value.finding)
        }

    @Test
    fun aTvThatSaysItLostMyAnimeListShowsNotConnectedAndItsNameIsForgotten() =
        runTest(main) {
            val saved = Saved(connections = mapOf("tv-1" to "kemuri_ml", "tv-2" to "kemuri_ml"))
            val model = model(saved = saved, myAnimeList = mapOf("tv-1" to false))

            model.refresh()
            advanceUntilIdle()

            assertEquals(
                listOf(null, "kemuri_ml"),
                model.state.value.tvs
                    .map { it.connectedAs },
            )
            // The TV out of reach, or one too old to say, keeps the name it had.
            assertEquals(mapOf("tv-2" to "kemuri_ml"), saved.connections)
        }

    @Test
    fun aTvThatStillHasMyAnimeListKeepsItsName() =
        runTest(main) {
            val saved = Saved(connections = mapOf("tv-1" to "kemuri_ml"))
            val model = model(saved = saved, myAnimeList = mapOf("tv-1" to true))

            model.refresh()
            advanceUntilIdle()

            assertEquals(
                "kemuri_ml",
                model.state.value.tvs
                    .first()
                    .connectedAs,
            )
            assertEquals(mapOf("tv-1" to "kemuri_ml"), saved.connections)
        }

    @Test
    fun aTvsAniListSignInComesFromWhatItSaidWhenReached() =
        runTest(main) {
            val model = model(reach = mapOf("tv-1" to false))

            model.refresh()
            advanceUntilIdle()

            assertEquals(
                false,
                model.state.value.tvs
                    .first()
                    .tv.signedIn,
            )
        }

    @Test
    fun connectingKeepsTheSignInForThatTvAndOpensMyAnimeList() =
        runTest(main) {
            val saved = Saved()
            val model = model(saved = saved)

            model.connect("tv-1")
            val url = model.browser.first()

            assertEquals("tv-1", saved.attempt?.tvId)
            assertEquals("the-verifier", saved.attempt?.attempt?.verifier)
            assertEquals(MalSignIn.authorizeUrl("cid", redirect, "the-verifier", "the-state"), url)
        }

    @Test
    fun aMyAnimeListSignInIsSentToTheTvAndOnlyTheNameIsKept() =
        runTest(main) {
            val saved = Saved(attempt = pending())
            val calls = Calls()
            val model = model(saved = saved, calls = calls)

            model.finish("$redirect?code=the-code&state=the-state")
            advanceUntilIdle()

            assertEquals("the-code" to "the-verifier", calls.exchanged)
            assertEquals(livingRoom, calls.sentTo)
            assertEquals(token, calls.sentToken)
            assertEquals(mapOf("tv-1" to "kemuri_ml"), saved.connections)
            assertEquals(
                "kemuri_ml",
                model.state.value.tvs
                    .first { it.tv.id == "tv-1" }
                    .connectedAs,
            )
            assertNull(model.state.value.problem)
            assertNull(model.state.value.connecting)
            assertNull(saved.attempt)
        }

    @Test
    fun aLookThatReachedTheTvBeforeItsSignInLandedDoesNotForgetIt() =
        runTest(main) {
            val saved = Saved(attempt = pending())
            val lookDone = CompletableDeferred<Unit>()
            // The look reached the TV before MyAnimeList was on it, and is still waiting on another TV.
            val model =
                model(saved = saved, look = {
                    lookDone.await()
                    CollectedFromTvs(emptyList(), mapOf("tv-1" to true), mapOf("tv-1" to false))
                })
            model.refresh()
            advanceUntilIdle()

            model.finish("$redirect?code=the-code&state=the-state")
            advanceUntilIdle()
            lookDone.complete(Unit)
            advanceUntilIdle()

            assertEquals(mapOf("tv-1" to "kemuri_ml"), saved.connections)
            assertEquals(
                "kemuri_ml",
                model.state.value.tvs
                    .first { it.tv.id == "tv-1" }
                    .connectedAs,
            )
        }

    @Test
    fun theSignInIsForgottenBeforeTheCodeIsSwapped() =
        runTest(main) {
            val saved = Saved(attempt = pending())
            val calls = Calls()
            val model = model(saved = saved, calls = calls)

            model.finish("$redirect?code=the-code&state=the-state")
            advanceUntilIdle()

            assertNull(calls.attemptWhenExchanging)
        }

    @Test
    fun declinedSaysTheSignInWasCancelledAndChangesNothing() =
        runTest(main) {
            val saved = Saved(attempt = pending())
            val calls = Calls()
            val model = model(saved = saved, calls = calls)

            model.finish("$redirect?error=access_denied&state=the-state")
            advanceUntilIdle()

            assertEquals(MalProblem.Cancelled, model.state.value.problem)
            assertNull(calls.sentTo)
            assertTrue(saved.connections.isEmpty())
            assertNull(saved.attempt)
        }

    @Test
    fun anAnswerToAnotherSignInChangesNothing() =
        runTest(main) {
            val saved = Saved(attempt = pending())
            val calls = Calls()
            val model = model(saved = saved, calls = calls)

            model.finish("$redirect?code=the-code&state=someone-elses")
            advanceUntilIdle()

            assertNull(model.state.value.problem)
            assertNull(calls.exchanged)
            assertEquals(pending().tvId, saved.attempt?.tvId)
        }

    @Test
    fun aStaleAnswerSaysItTookTooLong() =
        runTest(main) {
            val saved = Saved(attempt = pending())
            val calls = Calls()
            val model = model(saved = saved, calls = calls, now = 1_000 + 3_600)

            model.finish("$redirect?code=the-code&state=the-state")
            advanceUntilIdle()

            assertEquals(MalProblem.Expired, model.state.value.problem)
            assertNull(calls.exchanged)
            assertNull(saved.attempt)
        }

    @Test
    fun aTvOnAnotherPairingFormatSaysWhichSideToUpdate() =
        runTest(main) {
            val model = model(saved = Saved(attempt = pending()), send = { throw PairingFormatException(OutdatedSide.Tv) })

            model.finish("$redirect?code=the-code&state=the-state")
            advanceUntilIdle()

            assertEquals(MalProblem.WrongFormat("Living room TV", OutdatedSide.Tv), model.state.value.problem)
        }

    @Test
    fun aTvOutOfReachSaysSoAndKeepsNothing() =
        runTest(main) {
            val saved = Saved(attempt = pending())
            val model = model(saved = saved, send = { throw PairingException("gone") })

            model.finish("$redirect?code=the-code&state=the-state")
            advanceUntilIdle()

            assertEquals(MalProblem.OutOfReach("Living room TV"), model.state.value.problem)
            assertTrue(saved.connections.isEmpty())
            assertNull(model.state.value.connecting)
        }

    @Test
    fun aTvNotSignedInToAniListSaysSo() =
        runTest(main) {
            val saved = Saved(attempt = pending())
            val model = model(saved = saved, send = { MalGrantResult.SIGNED_OUT })

            model.finish("$redirect?code=the-code&state=the-state")
            advanceUntilIdle()

            assertEquals(MalProblem.NotSignedIn("Living room TV"), model.state.value.problem)
            assertTrue(saved.connections.isEmpty())
        }

    @Test
    fun aRefusedSwapOrGrantFails() =
        runTest(main) {
            val swap = model(saved = Saved(attempt = pending()), exchange = MalResult.Failure(MalError.InvalidGrant))
            swap.finish("$redirect?code=the-code&state=the-state")
            val refused = model(saved = Saved(attempt = pending()), send = { MalGrantResult.REFUSED })
            refused.finish("$redirect?code=the-code&state=the-state")
            val noProfile = model(saved = Saved(attempt = pending()), profile = MalResult.Failure(MalError.Network("x")))
            noProfile.finish("$redirect?code=the-code&state=the-state")
            advanceUntilIdle()

            assertEquals(MalProblem.Failed, swap.state.value.problem)
            assertEquals(MalProblem.Failed, refused.state.value.problem)
            assertEquals(MalProblem.Failed, noProfile.state.value.problem)
        }

    @Test
    fun aTvRemovedWhileSigningInFailsWithoutSending() =
        runTest(main) {
            val calls = Calls()
            val model = model(saved = Saved(attempt = pending("tv-gone")), calls = calls)

            model.finish("$redirect?code=the-code&state=the-state")
            advanceUntilIdle()

            assertEquals(MalProblem.Failed, model.state.value.problem)
            assertNull(calls.exchanged)
        }

    @Test
    fun tryAgainStartsANewSignInForTheSameTv() =
        runTest(main) {
            val saved = Saved(attempt = pending("tv-2"))
            val model = model(saved = saved)
            model.finish("$redirect?error=access_denied&state=the-state")
            advanceUntilIdle()

            model.retry()
            model.browser.first()

            assertNull(model.state.value.problem)
            assertEquals("tv-2", saved.attempt?.tvId)
        }

    @Test
    fun dismissHidesTheMessage() =
        runTest(main) {
            val model = model(saved = Saved(attempt = pending()))
            model.finish("$redirect?error=access_denied&state=the-state")
            advanceUntilIdle()

            model.dismiss()

            assertNull(model.state.value.problem)
        }

    @Test
    fun withoutAClientIdNothingOpens() =
        runTest(main) {
            val saved = Saved()
            val model = model(saved = saved, clientId = "")

            model.connect("tv-1")
            advanceUntilIdle()

            assertEquals(MalProblem.Failed, model.state.value.problem)
            assertNull(saved.attempt)
        }

    @Test
    fun theSameAnswerTwiceIsSwappedOnce() =
        runTest(main) {
            var swaps = 0
            val saved = Saved(attempt = pending())
            val model =
                model(saved = saved, send = {
                    swaps++
                    MalGrantResult.SAVED
                })

            model.finish("$redirect?code=the-code&state=the-state")
            model.finish("$redirect?code=the-code&state=the-state")
            advanceUntilIdle()

            assertEquals(1, swaps)
            assertNull(model.state.value.problem)
        }

    @Test
    fun aTvLinkThatBreaksOddlyFailsWithoutCrashing() =
        runTest(main) {
            val model = model(saved = Saved(attempt = pending()), send = { throw IllegalStateException("odd") })

            model.finish("$redirect?code=the-code&state=the-state")
            advanceUntilIdle()

            assertEquals(MalProblem.Failed, model.state.value.problem)
            assertNull(model.state.value.connecting)
        }
}
