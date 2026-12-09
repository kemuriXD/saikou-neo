package ani.saikou.neo.shared.pairing

import ani.saikou.neo.shared.account.AniListToken
import ani.saikou.neo.shared.log.AppLog
import ani.saikou.neo.shared.log.LogLevel
import ani.saikou.neo.shared.log.LogLine
import ani.saikou.neo.shared.log.LogSink
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PairTvViewModelTest {
    private val main = StandardTestDispatcher()
    private val invite = PairingInvite("192.168.1.20", 4000, ByteArray(65) { if (it == 0) 0x04 else 1 }, ByteArray(32))
    private val scanned = PairingRequest.Scanned(invite)
    private val token = AniListToken("the-token", 9_000)
    private val livingRoom = PairedTvReply("tv-1", "Living room TV")
    private val oldTvKey = IdentityKey(ByteArray(65) { if (it == 0) 0x04 else 2 })
    private val tvKey = IdentityKey(ByteArray(65) { if (it == 0) 0x04 else 3 })
    private val thisPhone = DeviceIdentity("phone-1", "Pixel 9", IdentityKey(ByteArray(65) { if (it == 0) 0x04 else 4 }))

    @BeforeTest
    fun useTestMain() = Dispatchers.setMain(main)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    @Test
    fun pairingFailureIsLogged() =
        runTest(main) {
            val logged = mutableListOf<LogLine>()
            val sink = LogSink { logged += it }
            AppLog.addSink(sink)
            try {
                val model = viewModel { throw PairingException("No route to host") }

                model.start(scanned)
                advanceUntilIdle()

                assertEquals(PairTvState.Unreachable, model.state.value)
                assertTrue(logged.any { it.level == LogLevel.Warn && it.tag == "Pairing" })
            } finally {
                AppLog.removeSink(sink)
            }
        }

    /** A TV that answers [reply] once the account comes, or stays quiet until [says] when [reply] is null. */
    private class FakeTv(
        private val reply: (() -> PairedTvReply)?,
    ) : TvLink {
        override val checkCode = "482913"
        val sent = mutableListOf<AniListToken>()
        val identities = mutableListOf<DeviceIdentity?>()
        val stops = mutableListOf<PairingStop>()
        var closed = false
        private val said = CompletableDeferred<TvAnswer>()

        fun says(answer: TvAnswer) = said.complete(answer)

        fun drops() = said.completeExceptionally(PairingException("Connection reset"))

        override suspend fun answer(): TvAnswer = said.await()

        override suspend fun sendAccount(
            token: AniListToken,
            phone: DeviceIdentity?,
        ) {
            sent += token
            identities += phone
            val reply = reply ?: return
            val _ = runCatching(reply).fold({ says(TvAnswer.SignedIn(it)) }, { said.completeExceptionally(it) })
        }

        override suspend fun stop(reason: PairingStop) {
            stops += reason
            close()
        }

        override fun close() {
            closed = true
            drops()
        }
    }

    private class MemoryTvStore(
        var tvs: List<PairedTv> = emptyList(),
    ) : PairedTvStore {
        override fun readTvs() = tvs

        override fun saveTvs(tvs: List<PairedTv>) {
            this.tvs = tvs
        }
    }

    private fun TestScope.viewModel(
        store: PairedTvStore = MemoryTvStore(),
        account: AniListToken? = token,
        identity: DeviceIdentity? = thisPhone,
        connect: suspend (PairingRequest) -> TvLink,
    ) = PairTvViewModel(connect, account = { account }, identity = { identity }, store = store, io = main, now = { 1_761_868_800 })
        .also { advanceUntilIdle() }

    @Test
    fun connectingShowsUntilTheTvAnswersThenTheCheckCode() =
        runTest(main) {
            val answer = CompletableDeferred<TvLink>()
            val model = viewModel { answer.await() }

            model.start(scanned)
            advanceUntilIdle()
            assertEquals(PairTvState.Connecting, model.state.value)

            answer.complete(FakeTv { livingRoom })
            advanceUntilIdle()
            assertEquals(PairTvState.CheckCode("482913"), model.state.value)
        }

    @Test
    fun nothingIsSentUntilItMatchesIsTapped() =
        runTest(main) {
            val tv = FakeTv { livingRoom }
            val model = viewModel { tv }

            model.start(scanned)
            advanceUntilIdle()
            assertTrue(tv.sent.isEmpty())

            model.confirm()
            advanceUntilIdle()
            assertEquals(listOf(token), tv.sent)
            assertEquals(PairTvState.SignedIn("Living room TV"), model.state.value)
            assertTrue(tv.closed)
        }

    @Test
    fun itDoesNotMatchStopsPairingAndSendsNothing() =
        runTest(main) {
            val tv = FakeTv { livingRoom }
            val store = MemoryTvStore()
            val model = viewModel(store) { tv }

            model.start(scanned)
            advanceUntilIdle()
            model.reject()
            advanceUntilIdle()

            assertEquals(PairTvState.Stopped(PairingStop.NoMatch), model.state.value)
            assertEquals(listOf(PairingStop.NoMatch), tv.stops)
            assertTrue(tv.sent.isEmpty())
            assertTrue(tv.closed)
            assertTrue(store.tvs.isEmpty())
        }

    @Test
    fun cancelOnTheTvShowsWithoutWaitingForItMatches() =
        runTest(main) {
            val tv = FakeTv { livingRoom }
            val model = viewModel { tv }

            model.start(scanned)
            advanceUntilIdle()
            tv.says(TvAnswer.Stopped(PairingStop.Cancelled))
            advanceUntilIdle()

            assertEquals(PairTvState.Stopped(PairingStop.Cancelled), model.state.value)
            assertTrue(tv.sent.isEmpty())
            assertTrue(tv.closed)
        }

    @Test
    fun aTvThatStopsWaitingSaysSo() =
        runTest(main) {
            val tv = FakeTv { livingRoom }
            val model = viewModel { tv }

            model.start(scanned)
            advanceUntilIdle()
            tv.says(TvAnswer.Stopped(PairingStop.TimedOut))
            advanceUntilIdle()

            assertEquals(PairTvState.Stopped(PairingStop.TimedOut), model.state.value)
        }

    @Test
    fun anAccountAniListRefusesSaysTheTvCouldNotSignIn() =
        runTest(main) {
            val tv = FakeTv(reply = null)
            val store = MemoryTvStore()
            val model = viewModel(store) { tv }

            model.start(scanned)
            advanceUntilIdle()
            model.confirm()
            runCurrent()
            tv.says(TvAnswer.Stopped(PairingStop.Refused))
            advanceUntilIdle()

            assertEquals(PairTvState.Stopped(PairingStop.Refused), model.state.value)
            assertTrue(store.tvs.isEmpty())
        }

    @Test
    fun aTvSayingItDoesNotMatchIsTreatedAsLost() =
        runTest(main) {
            val tv = FakeTv { livingRoom }
            val model = viewModel { tv }

            model.start(scanned)
            advanceUntilIdle()
            tv.says(TvAnswer.Stopped(PairingStop.NoMatch))
            advanceUntilIdle()

            assertEquals(PairTvState.Unreachable, model.state.value)
        }

    @Test
    fun aConnectionDroppedAtTheCheckCodeCannotBeReached() =
        runTest(main) {
            val tv = FakeTv { livingRoom }
            val model = viewModel { tv }

            model.start(scanned)
            advanceUntilIdle()
            tv.drops()
            advanceUntilIdle()

            assertEquals(PairTvState.Unreachable, model.state.value)
        }

    @Test
    fun aTvThatNeverAnswersItMatchesCannotBeReachedAfterThirtySeconds() =
        runTest(main) {
            val tv = FakeTv(reply = null)
            val model = viewModel { tv }

            model.start(scanned)
            advanceUntilIdle()
            model.confirm()
            advanceTimeBy(29_000)
            assertEquals(PairTvState.CheckCode("482913", sending = true), model.state.value)
            advanceTimeBy(2_000)

            assertEquals(PairTvState.Unreachable, model.state.value)
            assertTrue(tv.closed)
        }

    @Test
    fun cancelStopsConnecting() =
        runTest(main) {
            val never = CompletableDeferred<TvLink>()
            val model = viewModel { never.await() }

            model.start(scanned)
            advanceUntilIdle()
            model.cancel()
            advanceUntilIdle()

            assertEquals(PairTvState.Idle, model.state.value)
            never.complete(FakeTv { livingRoom })
            advanceUntilIdle()
            assertEquals(PairTvState.Idle, model.state.value)
        }

    @Test
    fun aConnectionThatFinishesAfterCancelIsClosed() =
        runTest(main) {
            val answer = CompletableDeferred<TvLink>()
            val tv = FakeTv { livingRoom }
            val model = viewModel { withContext(NonCancellable) { answer.await() } }

            model.start(scanned)
            advanceUntilIdle()
            model.cancel()
            answer.complete(tv)
            advanceUntilIdle()

            assertEquals(PairTvState.Idle, model.state.value)
            assertTrue(tv.closed)
        }

    @Test
    fun closingWhileTheAccountIsGoingStillAddsTheTv() =
        runTest(main) {
            val tv = FakeTv(reply = null)
            val store = MemoryTvStore()
            val model = viewModel(store) { tv }

            model.start(scanned)
            advanceUntilIdle()
            model.confirm()
            runCurrent()
            model.cancel()
            tv.says(TvAnswer.SignedIn(livingRoom))
            advanceUntilIdle()

            assertEquals(PairTvState.SignedIn("Living room TV"), model.state.value)
            assertEquals(listOf("tv-1"), store.tvs.map { it.id })
        }

    @Test
    fun cancelOnTheCheckCodeTellsTheTvWithoutSending() =
        runTest(main) {
            val tv = FakeTv { livingRoom }
            val model = viewModel { tv }

            model.start(scanned)
            advanceUntilIdle()
            model.cancel()
            advanceUntilIdle()

            assertEquals(PairTvState.Idle, model.state.value)
            assertEquals(listOf(PairingStop.Cancelled), tv.stops)
            assertTrue(tv.closed)
            assertTrue(tv.sent.isEmpty())
        }

    @Test
    fun aTvThatCannotBeReachedOffersTryAgain() =
        runTest(main) {
            var attempts = 0
            val model =
                viewModel {
                    attempts++
                    if (attempts == 1) throw PairingException("No route") else FakeTv { livingRoom }
                }

            model.start(scanned)
            advanceUntilIdle()
            assertEquals(PairTvState.Unreachable, model.state.value)

            model.retry()
            advanceUntilIdle()
            assertEquals(PairTvState.CheckCode("482913"), model.state.value)
        }

    @Test
    fun aTypedCodeNoTvIsShowingSaysSoAndOffersTypingAgain() =
        runTest(main) {
            val model = viewModel { throw WrongTvCodeException() }

            model.start(PairingRequest.Typed("K74Q9M"))
            advanceUntilIdle()

            assertEquals(PairTvState.WrongCode, model.state.value)
            assertTrue(model.typed)
        }

    @Test
    fun aTypedCodeThatCannotReachTheTvGoesBackToTyping() =
        runTest(main) {
            val model = viewModel { throw PairingException("No TV answered on this network") }

            model.start(PairingRequest.Typed("K74Q9M"))
            advanceUntilIdle()
            assertEquals(PairTvState.Unreachable, model.state.value)
            assertTrue(model.typed)

            model.start(scanned)
            advanceUntilIdle()
            assertFalse(model.typed)
        }

    @Test
    fun aTvThatDropsTheAccountEndsOnCouldNotReach() =
        runTest(main) {
            val store = MemoryTvStore()
            val model = viewModel(store) { FakeTv { throw PairingException("Closed") } }

            model.start(scanned)
            advanceUntilIdle()
            model.confirm()
            advanceUntilIdle()

            assertEquals(PairTvState.Unreachable, model.state.value)
            assertTrue(store.tvs.isEmpty())
        }

    @Test
    fun withoutAnAccountNothingIsSent() =
        runTest(main) {
            val tv = FakeTv { livingRoom }
            val model = viewModel(account = null) { tv }

            model.start(scanned)
            advanceUntilIdle()
            model.confirm()
            advanceUntilIdle()

            assertEquals(PairTvState.Unreachable, model.state.value)
            assertTrue(tv.sent.isEmpty())
        }

    @Test
    fun theTvIsAddedToYourTvsWithTheDateItWasPaired() =
        runTest(main) {
            val store = MemoryTvStore(listOf(PairedTv("tv-2", "Bedroom Fire TV", 100)))
            val model = viewModel(store) { FakeTv { livingRoom } }

            model.start(scanned)
            advanceUntilIdle()
            model.confirm()
            advanceUntilIdle()

            val expected = listOf(PairedTv("tv-2", "Bedroom Fire TV", 100), PairedTv("tv-1", "Living room TV", 1_761_868_800))
            assertEquals(expected, store.tvs)
            assertEquals(expected, model.tvs.value)
        }

    @Test
    fun pairingTheSameTvAgainReplacesIt() =
        runTest(main) {
            val store = MemoryTvStore(listOf(PairedTv("tv-1", "Old name", 100)))
            val model = viewModel(store) { FakeTv { livingRoom } }

            model.start(scanned)
            advanceUntilIdle()
            model.confirm()
            advanceUntilIdle()

            assertEquals(listOf(PairedTv("tv-1", "Living room TV", 1_761_868_800)), store.tvs)
        }

    @Test
    fun thePhonesIdentityGoesWithTheAccount() =
        runTest(main) {
            val tv = FakeTv { livingRoom }
            val model = viewModel { tv }

            model.start(scanned)
            advanceUntilIdle()
            model.confirm()
            advanceUntilIdle()

            assertEquals(listOf<DeviceIdentity?>(thisPhone), tv.identities)
        }

    @Test
    fun aPhoneWithoutAnIdentityStillPairs() =
        runTest(main) {
            val tv = FakeTv { livingRoom }
            val model = viewModel(identity = null) { tv }

            model.start(scanned)
            advanceUntilIdle()
            model.confirm()
            advanceUntilIdle()

            assertEquals(listOf<DeviceIdentity?>(null), tv.identities)
            assertEquals(PairTvState.SignedIn("Living room TV"), model.state.value)
        }

    @Test
    fun theTvsKeyIsSavedWithItsEntryInYourTvs() =
        runTest(main) {
            val store = MemoryTvStore()
            val model = viewModel(store) { FakeTv { livingRoom.copy(key = tvKey) } }

            model.start(scanned)
            advanceUntilIdle()
            model.confirm()
            advanceUntilIdle()

            assertEquals(listOf(PairedTv("tv-1", "Living room TV", 1_761_868_800, tvKey)), store.tvs)
        }

    /** Pairs with a TV that replies [reply], and returns what Your TVs holds afterwards. */
    private fun TestScope.pairWith(
        store: MemoryTvStore,
        reply: PairedTvReply,
    ): PairTvViewModel {
        val model = viewModel(store) { FakeTv { reply } }
        model.start(scanned)
        advanceUntilIdle()
        model.confirm()
        advanceUntilIdle()
        return model
    }

    @Test
    fun pairingTheSameTvAgainUpdatesItsNameAndDate() =
        runTest(main) {
            val store = MemoryTvStore(listOf(PairedTv("tv-1", "Old name", 100, tvKey)))

            pairWith(store, livingRoom.copy(key = tvKey))

            assertEquals(listOf(PairedTv("tv-1", "Living room TV", 1_761_868_800, tvKey)), store.tvs)
        }

    @Test
    fun aTvClaimingASavedIdWithAnotherKeyDoesNotReplaceIt() =
        runTest(main) {
            val saved = listOf(PairedTv("tv-1", "Living room TV", 100, oldTvKey))
            val store = MemoryTvStore(saved)

            val model = pairWith(store, PairedTvReply("tv-1", "Impostor", tvKey))

            assertEquals(saved, store.tvs)
            assertEquals(saved, model.tvs.value)
        }

    @Test
    fun aTvWithoutAKeyDoesNotReplaceOneThatHasIt() =
        runTest(main) {
            val saved = listOf(PairedTv("tv-1", "Living room TV", 100, oldTvKey))
            val store = MemoryTvStore(saved)

            pairWith(store, livingRoom)

            assertEquals(saved, store.tvs)
        }

    @Test
    fun aTvPairedBeforeKeysGetsItsKeyWhenItPairsAgain() =
        runTest(main) {
            val store = MemoryTvStore(listOf(PairedTv("tv-1", "Living room TV", 100)))

            pairWith(store, livingRoom.copy(key = tvKey))

            assertEquals(listOf(PairedTv("tv-1", "Living room TV", 1_761_868_800, tvKey)), store.tvs)
        }

    @Test
    fun aTvThatSignedOutShowsAsSignedOutInYourTvs() =
        runTest(main) {
            val bedroom = PairedTv("tv-2", "Bedroom Fire TV", 100, tvKey)
            val store = MemoryTvStore(listOf(PairedTv("tv-1", "Living room TV", 100, tvKey), bedroom))
            val model = viewModel(store) { error("not called") }
            advanceUntilIdle()

            model.showReached(setOf("tv-1", "tv-9"), mapOf("tv-1" to false, "tv-9" to false), emptySet())
            advanceUntilIdle()

            val expected = listOf(PairedTv("tv-1", "Living room TV", 100, tvKey, signedIn = false), bedroom)
            assertEquals(expected, model.tvs.value)
            assertEquals(expected, store.tvs)
        }

    @Test
    fun aTvThatSignsInAgainShowsAsSignedIn() =
        runTest(main) {
            val store = MemoryTvStore(listOf(PairedTv("tv-1", "Living room TV", 100, tvKey, signedIn = false)))
            val model = viewModel(store) { error("not called") }
            advanceUntilIdle()

            model.showReached(setOf("tv-1"), mapOf("tv-1" to true), emptySet())
            advanceUntilIdle()

            assertEquals(listOf(PairedTv("tv-1", "Living room TV", 100, tvKey)), store.tvs)
        }

    @Test
    fun onlyTheTvsReachedThisTimeShowAsInReach() =
        runTest(main) {
            val store =
                MemoryTvStore(listOf(PairedTv("tv-1", "Living room TV", 100, tvKey), PairedTv("tv-2", "Bedroom Fire TV", 100, tvKey)))
            val model = viewModel(store) { error("not called") }
            advanceUntilIdle()
            assertEquals(emptySet(), model.reachable.value)

            model.showReached(setOf("tv-1"), emptyMap(), emptySet())
            advanceUntilIdle()
            assertEquals(setOf("tv-1"), model.reachable.value)

            model.showReached(setOf("tv-2"), emptyMap(), emptySet())
            advanceUntilIdle()
            assertEquals(setOf("tv-2"), model.reachable.value)
        }

    @Test
    fun aTvRemovedWhileTheLookIsSavedStaysRemoved() =
        runTest(main) {
            val bedroom = PairedTv("tv-2", "Bedroom Fire TV", 100, tvKey)
            val store = MemoryTvStore(listOf(PairedTv("tv-1", "Living room TV", 100, tvKey), bedroom))
            // Saving on a dispatcher of its own lets the two changes overlap, as they can in the app.
            val io = StandardTestDispatcher(testScheduler)
            val model = PairTvViewModel({ error("not called") }, { token }, { thisPhone }, store, io = io)
            advanceUntilIdle()

            model.showReached(setOf("tv-1"), mapOf("tv-1" to false), emptySet())
            model.removeTv("tv-2")
            advanceUntilIdle()

            val expected = listOf(PairedTv("tv-1", "Living room TV", 100, tvKey, signedIn = false))
            assertEquals(expected, model.tvs.value)
            assertEquals(expected, store.tvs)
        }

    @Test
    fun aTvThatRemovedThisPhoneNeedsPairingAgainAndStaysSo() =
        runTest(main) {
            val store = MemoryTvStore(listOf(PairedTv("tv-1", "Living room TV", 100, tvKey)))
            val model = viewModel(store) { error("not called") }
            advanceUntilIdle()

            model.showReached(emptySet(), emptyMap(), setOf("tv-1"))
            advanceUntilIdle()

            val expected = listOf(PairedTv("tv-1", "Living room TV", 100, tvKey, removedPhone = true))
            assertEquals(expected, model.tvs.value)
            assertEquals(expected, store.tvs)
            assertTrue(
                model.tvs.value
                    .single()
                    .needsPairing,
            )

            // A later look that misses the TV doesn't forget it has to pair again.
            model.showReached(emptySet(), emptyMap(), emptySet())
            advanceUntilIdle()
            assertEquals(expected, store.tvs)
        }

    @Test
    fun pairingAgainWithATvThatRemovedThisPhoneReachesItAgain() =
        runTest(main) {
            val store = MemoryTvStore(listOf(PairedTv("tv-1", "Living room TV", 100, tvKey, removedPhone = true)))

            pairWith(store, livingRoom.copy(key = tvKey))

            assertEquals(listOf(PairedTv("tv-1", "Living room TV", 1_761_868_800, tvKey)), store.tvs)
            assertFalse(store.tvs.single().needsPairing)
        }

    @Test
    fun aTvPairedBeforeSavedKeysNeedsPairingAgain() {
        assertTrue(PairedTv("tv-1", "Living room TV", 100, key = null).needsPairing)
        assertFalse(PairedTv("tv-1", "Living room TV", 100, tvKey).needsPairing)
    }

    @Test
    fun pairingAgainWithASignedOutTvShowsItSignedIn() =
        runTest(main) {
            val store = MemoryTvStore(listOf(PairedTv("tv-1", "Living room TV", 100, tvKey, signedIn = false)))

            pairWith(store, livingRoom.copy(key = tvKey))

            assertEquals(listOf(PairedTv("tv-1", "Living room TV", 1_761_868_800, tvKey)), store.tvs)
        }

    @Test
    fun aTypedCodeThatIsNotFoundCannotBeReached() =
        runTest(main) {
            val model = viewModel { connectForPairing(it, lookup = { CodeLookup.NoTv }) { _, _, _, _ -> error("not called") } }

            model.start(PairingRequest.Typed("K7P2QX"))
            advanceUntilIdle()

            assertEquals(PairTvState.Unreachable, model.state.value)
        }

    @Test
    fun aTypedCodeNoTvIsShowingSaysTheCodeIsWrong() =
        runTest(main) {
            val model = viewModel { connectForPairing(it, lookup = { CodeLookup.WrongCode }) { _, _, _, _ -> error("not called") } }

            model.start(PairingRequest.Typed("K7P2QX"))
            advanceUntilIdle()

            assertEquals(PairTvState.WrongCode, model.state.value)
        }

    @Test
    fun aTvOnAnotherPairingFormatSaysWhichSideToUpdate() =
        runTest(main) {
            for (side in OutdatedSide.entries) {
                val model = viewModel { connectForPairing(it, lookup = { error("not called") }) { _, _, _, _ -> error("not called") } }

                model.start(PairingRequest.WrongFormat(side))
                advanceUntilIdle()

                assertEquals(PairTvState.WrongFormat(side), model.state.value)
            }
        }

    @Test
    fun aHandshakeOnAnotherFormatSaysWhichSideToUpdate() =
        runTest(main) {
            val model = viewModel { throw PairingFormatException(OutdatedSide.Phone) }

            model.start(PairingRequest.Scanned(invite))
            advanceUntilIdle()

            assertEquals(PairTvState.WrongFormat(OutdatedSide.Phone), model.state.value)
        }

    @Test
    fun yourTvsShowWhichOnesNeedAnUpdateUntilTheyAreReachedOnTheSameFormat() =
        runTest(main) {
            val model = viewModel(MemoryTvStore(listOf(PairedTv("tv-1", "Living room TV", 100, tvKey)))) { error("not called") }

            model.showOutdated(mapOf("tv-1" to OutdatedSide.Tv), reached = emptySet())
            assertEquals(mapOf("tv-1" to OutdatedSide.Tv), model.outdated.value)

            // Not found this time: it keeps what the phone last learned.
            model.showOutdated(emptyMap(), reached = emptySet())
            assertEquals(mapOf("tv-1" to OutdatedSide.Tv), model.outdated.value)

            model.showOutdated(emptyMap(), reached = setOf("tv-1"))
            assertEquals(emptyMap<String, OutdatedSide>(), model.outdated.value)
        }

    @Test
    fun aTypedCodeConnectsToTheTvItLooksUp() =
        runTest(main) {
            var reached: String? = null
            val model =
                viewModel {
                    connectForPairing(it, lookup = { code ->
                        if (code ==
                            "K7P2QX"
                        ) {
                            CodeLookup.Found(invite)
                        } else {
                            CodeLookup.WrongCode
                        }
                    }) { host, _, _, _ ->
                        reached = host
                        FakeTv { livingRoom }
                    }
                }

            model.start(PairingRequest.Typed("K7P2QX"))
            advanceUntilIdle()

            assertEquals("192.168.1.20", reached)
            assertEquals(PairTvState.CheckCode("482913"), model.state.value)
        }

    @Test
    fun confirmDoesNothingBeforeTheCheckCode() =
        runTest(main) {
            val never = CompletableDeferred<TvLink>()
            val model = viewModel { never.await() }

            model.start(scanned)
            advanceUntilIdle()
            model.confirm()
            advanceUntilIdle()

            assertEquals(PairTvState.Connecting, model.state.value)
            assertNull(model.tvs.value.firstOrNull())
        }

    @Test
    fun removeForgetsOnlyThatTv() =
        runTest(main) {
            val bedroom = PairedTv("tv-2", "Bedroom Fire TV", 100)
            val store = MemoryTvStore(listOf(PairedTv("tv-1", "Living room TV", 50), bedroom))
            val model = viewModel(store) { FakeTv { livingRoom } }

            model.removeTv("tv-1")
            advanceUntilIdle()

            assertEquals(listOf(bedroom), store.tvs)
            assertEquals(listOf(bedroom), model.tvs.value)
        }

    @Test
    fun removingATvThatIsNotThereChangesNothing() =
        runTest(main) {
            val bedroom = PairedTv("tv-2", "Bedroom Fire TV", 100)
            val store = MemoryTvStore(listOf(bedroom))
            val model = viewModel(store) { FakeTv { livingRoom } }

            model.removeTv("tv-9")
            advanceUntilIdle()

            assertEquals(listOf(bedroom), store.tvs)
            assertEquals(listOf(bedroom), model.tvs.value)
        }

    @Test
    fun renameGivesOnlyThatTvTheNewName() =
        runTest(main) {
            val bedroom = PairedTv("tv-2", "Bedroom Fire TV", 100)
            val store = MemoryTvStore(listOf(PairedTv("tv-1", "Amazon AFTSSS", 50, tvKey), bedroom))
            val model = viewModel(store) { FakeTv { livingRoom } }

            model.renameTv("tv-1", "  Living room  ")
            advanceUntilIdle()

            val expected = listOf(PairedTv("tv-1", "Living room", 50, tvKey, renamed = true), bedroom)
            assertEquals(expected, store.tvs)
            assertEquals(expected, model.tvs.value)
        }

    @Test
    fun aBlankNameChangesNothing() =
        runTest(main) {
            val saved = listOf(PairedTv("tv-1", "Amazon AFTSSS", 50))
            val store = MemoryTvStore(saved)
            val model = viewModel(store) { FakeTv { livingRoom } }

            model.renameTv("tv-1", "   ")
            advanceUntilIdle()

            assertEquals(saved, store.tvs)
        }

    @Test
    fun aLongNameIsCutTo64Characters() =
        runTest(main) {
            val store = MemoryTvStore(listOf(PairedTv("tv-1", "Amazon AFTSSS", 50)))
            val model = viewModel(store) { FakeTv { livingRoom } }

            model.renameTv("tv-1", "a".repeat(100))
            advanceUntilIdle()

            assertEquals("a".repeat(64), store.tvs.single().name)
        }

    @Test
    fun aRenamedTvKeepsItsNameWhenItPairsAgain() =
        runTest(main) {
            val store = MemoryTvStore(listOf(PairedTv("tv-1", "Living room", 100, tvKey, renamed = true)))

            val model = pairWith(store, livingRoom.copy(name = "Amazon AFTSSS", key = tvKey))

            assertEquals(listOf(PairedTv("tv-1", "Living room", 1_761_868_800, tvKey, renamed = true)), store.tvs)
            assertEquals(PairTvState.SignedIn("Living room"), model.state.value)
        }

    @Test
    fun aRenamedTvWithoutAKeyDoesNotPassItsNameOn() =
        runTest(main) {
            val store = MemoryTvStore(listOf(PairedTv("tv-1", "Living room", 100, renamed = true)))

            pairWith(store, livingRoom.copy(name = "Amazon AFTSSS", key = tvKey))

            assertEquals(listOf(PairedTv("tv-1", "Amazon AFTSSS", 1_761_868_800, tvKey)), store.tvs)
        }
}
