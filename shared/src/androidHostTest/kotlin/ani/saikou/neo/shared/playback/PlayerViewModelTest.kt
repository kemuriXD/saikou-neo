package ani.saikou.neo.shared.playback

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import ani.saikou.neo.shared.account.WatchingUpdates
import ani.saikou.neo.shared.catalogue.AnimeCard
import ani.saikou.neo.shared.catalogue.AnimeDetails
import ani.saikou.neo.shared.catalogue.AnimeTitle
import ani.saikou.neo.shared.crash.CrashContext
import ani.saikou.neo.shared.crash.CrashLogScrubber
import ani.saikou.neo.shared.crash.RecordingReporter
import ani.saikou.neo.shared.home.WatchHistory
import ani.saikou.neo.shared.home.WatchProgress
import ani.saikou.neo.shared.log.AppLog
import ani.saikou.neo.shared.log.LogLevel
import ani.saikou.neo.shared.log.RecordingSink
import ani.saikou.neo.shared.settings.SubOrDub
import ani.saikou.neo.shared.sources.InstalledSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private val demo = InstalledSource("com.example.demo", "Demo source", "1.0.0")
private val example = InstalledSource("com.example.example", "Example source", "1.0.0")

private val show =
    AnimeDetails(
        card = AnimeCard(1535, AnimeTitle("Death Note", null, null), null, null, null, "TV", 37, null, null, null),
        description = null,
        status = null,
        episodeMinutes = 23,
        genres = emptyList(),
        studios = emptyList(),
        nextEpisode = null,
    )

private val one = FoundServer("1", "Server 1", ServerEdition.SUB, 24)
private val two = FoundServer("2", "Server 2", ServerEdition.SUB, 24)
private val three = FoundServer("3", "Server 3", ServerEdition.DUB, 24)

private val servers = listOf(PlayServer(demo, one, 2), PlayServer(demo, two, 2), PlayServer(example, three, 1))

/** Answers with "stream N" for server N, or by throwing what [failing] holds for it. A gated server waits for its gate. */
private class FakeStreams(
    private val failing: MutableMap<String, MutableList<Exception>> = mutableMapOf(),
) : StreamFinder<String> {
    val asked = mutableListOf<String>()
    val refreshed = mutableListOf<String>()
    val gates = mutableMapOf<String, CompletableDeferred<Unit>>()
    var cancelled = false

    fun fail(
        server: FoundServer,
        vararg errors: Exception,
    ) {
        failing[server.id] = errors.toMutableList()
    }

    fun gate(server: FoundServer) = CompletableDeferred<Unit>().also { gates[server.id] = it }

    override suspend fun stream(
        source: InstalledSource,
        server: FoundServer,
    ): FoundStream<String> {
        asked += server.id
        try {
            gates[server.id]?.await()
        } catch (e: kotlinx.coroutines.CancellationException) {
            cancelled = true
            throw e
        }
        failing[server.id]?.removeFirstOrNull()?.let { throw it }
        return FoundStream("stream ${server.id}", 1080)
    }

    override suspend fun refresh(
        source: InstalledSource,
        server: FoundServer,
        expired: String,
    ): FoundStream<String> {
        refreshed += expired
        failing[server.id]?.removeFirstOrNull()?.let { throw it }
        return FoundStream("fresh ${server.id}", 1080)
    }
}

/** Keeps what the player saves, in order. */
private class FakeHistory : WatchHistory {
    val saved = mutableListOf<Pair<Int, WatchProgress>>()
    override val shows = kotlinx.coroutines.flow.flowOf(emptyMap<Int, WatchProgress>())

    override fun save(
        animeId: Int,
        progress: WatchProgress,
    ) {
        saved += animeId to progress
    }

    override fun forget(animeId: Int) = Unit
}

/** A source's own error. Its one constructor keeps coroutines' tests from copying it, as release builds never do. */
private class Broken(
    show: Int,
) : Exception("Broken at https://cdn.example.org/a?token=secret for show $show")

private const val NOW = 1_793_921_400L
private val LENGTH = 24.minutes.inWholeMilliseconds

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerViewModelTest {
    private val main = UnconfinedTestDispatcher()

    init {
        Dispatchers.setMain(main)
    }

    private val reports = RecordingReporter().also { CrashContext.install(it, CrashLogScrubber()) }

    @AfterTest
    fun resetMain() {
        Dispatchers.resetMain()
        CrashContext.reset()
    }

    private fun test(body: suspend TestScope.() -> Unit) = runTest(main) { body() }

    private fun request(picked: Int = 0) = PlayRequest(show, 7, "The Hitman Is Back", servers, picked)

    private fun player(
        finder: StreamFinder<String>,
        picked: Int = 0,
    ) = PlayerViewModel(finder, request(picked))

    private val PlayerViewModel<String>.phase get() = state.value.phase

    @Test
    fun startsOnThePickedServer() =
        test {
            val finder = FakeStreams()
            val gate = finder.gate(two)
            val player = player(finder, picked = 1)

            assertEquals(PlayServer(demo, two, 2), player.state.value.server)
            assertEquals(PlayerPhase.Starting(null), player.phase)
            assertEquals(0, player.state.value.load)

            gate.complete(Unit)

            assertEquals(PlayerPhase.Starting(FoundStream("stream 2", 1080)), player.phase)
            assertEquals(1, player.state.value.load)
        }

    private fun playing(finder: FakeStreams = FakeStreams()) = player(finder).also { it.started() }

    @Test
    fun changingQualityLoadsTheSameStreamAgainFromTheSameSpot() =
        test {
            val finder = FakeStreams()
            val player = playing(finder)

            player.changeQuality(720, positionMs = 60_000)

            val state = player.state.value
            assertEquals(PlayerPhase.Starting(FoundStream("stream 1", 1080), quiet = true), state.phase)
            assertEquals(720, state.pickedHeight)
            assertEquals(60_000, state.startAtMs)
            assertEquals(2, state.load)
            assertEquals(listOf("1"), finder.asked)
        }

    @Test
    fun changingToTheQualityPlayingDoesNothing() =
        test {
            val player = playing()

            player.changeQuality(1080, positionMs = 60_000)

            assertEquals(1, player.state.value.load)
            assertEquals(1080, player.state.value.height(FoundStream("stream 1", 1080)))
        }

    @Test
    fun changingSeparateAudioLoadsAgainFromTheSameSpot() =
        test {
            val player = playing()

            player.changeAudio(1, positionMs = 60_000)

            assertEquals(1, player.state.value.pickedAudio)
            assertEquals(60_000, player.state.value.startAtMs)
            assertEquals(2, player.state.value.load)
        }

    @Test
    fun changingServerKeepsYourPlaceAndDropsTheQuality() =
        test {
            val finder = FakeStreams()
            val player = playing(finder)
            player.changeQuality(720, positionMs = 10_000)
            player.started()

            player.changeServer(servers[2], positionMs = 60_000)

            val state = player.state.value
            assertEquals(servers[2], state.server)
            assertEquals(60_000, state.startAtMs)
            assertEquals(null, state.pickedHeight)
            assertEquals(listOf("1", "3"), finder.asked)
            assertEquals(PlayerPhase.Starting(FoundStream("stream 3", 1080)), state.phase)
        }

    @Test
    fun changingToTheServerPlayingDoesNothing() =
        test {
            val finder = FakeStreams()
            val player = playing(finder)

            player.changeServer(servers[0], positionMs = 60_000)

            assertEquals(listOf("1"), finder.asked)
            assertEquals(1, player.state.value.load)
        }

    @Test
    fun aRefreshedLinkKeepsThePickedQuality() =
        test {
            val player = playing()
            player.changeQuality(720, positionMs = 10_000)
            player.started()

            player.failed(PlayerError.Expired, positionMs = 20_000)

            assertEquals(720, player.state.value.pickedHeight)
        }

    @Test
    fun itSaysWhetherTheNextServerWillBeTried() =
        test {
            val finder = FakeStreams()
            finder.gate(one)
            finder.gate(two)
            val player = player(finder)
            assertTrue(player.state.value.willTryNext)

            advanceTimeBy(25.1.seconds)

            assertEquals(false, player.state.value.willTryNext)
            assertEquals(false, player(FakeStreams(), picked = 2).state.value.willTryNext)
        }

    // #760: a server that failed is marked, so it isn't picked again by mistake.
    @Test
    fun theServersListedAndThoseThatFailedAreKept() =
        test {
            val finder = FakeStreams()
            finder.fail(one, SourceFailure(FailReason.SourceDown))
            finder.fail(two, SourceFailure(FailReason.NotFound))
            val player = player(finder)

            assertEquals(servers, player.state.value.servers)
            assertEquals(setOf(PlayServer(demo, one, 2), PlayServer(demo, two, 2)), player.state.value.failed)
            assertIs<PlayerPhase.Stopped>(player.phase)
        }

    @Test
    fun aServerThatFailedIsNoLongerMarkedOnceItPlays() =
        test {
            val finder = FakeStreams()
            finder.fail(one, SourceFailure(FailReason.SourceDown))
            val player = player(finder)
            player.started()

            player.changeServer(PlayServer(demo, one, 2), 0)
            player.started()

            assertEquals(PlayServer(demo, one, 2), player.state.value.server)
            assertEquals(emptySet(), player.state.value.failed)
        }

    @Test
    fun startedPlays() =
        test {
            val player = player(FakeStreams())

            player.started()

            assertEquals(PlayerPhase.Playing(FoundStream("stream 1", 1080)), player.phase)
        }

    @Test
    fun aStreamCallOver25SecondsTriesTheNextServerOnce() =
        test {
            val finder = FakeStreams()
            finder.gate(one)
            finder.gate(two)
            val player = player(finder)

            advanceTimeBy(24.9.seconds)
            assertEquals(PlayServer(demo, one, 2), player.state.value.server)

            advanceTimeBy(0.2.seconds)
            assertEquals(PlayServer(demo, two, 2), player.state.value.server)
            assertEquals(PlayerPhase.Starting(null), player.phase)
        }

    @Test
    fun aSecondFailureBeforeStartingStops() =
        test {
            val finder = FakeStreams()
            finder.fail(one, SourceFailure(FailReason.SourceDown))
            finder.fail(two, SourceFailure(FailReason.Blocked))
            val player = player(finder)

            assertEquals(listOf("1", "2"), finder.asked)
            assertEquals(PlayServer(demo, two, 2), player.state.value.server)
            assertEquals(PlayerPhase.Stopped(FailReason.Blocked, null, null, PlayServer(example, three, 1)), player.phase)
        }

    @Test
    fun theLastServerStopsWithoutANext() =
        test {
            val finder = FakeStreams()
            finder.fail(three, SourceFailure(FailReason.NotFound))
            val player = player(finder, picked = 2)

            assertEquals(listOf("3"), finder.asked)
            assertEquals(PlayerPhase.Stopped(FailReason.NotFound, null, null, null), player.phase)
        }

    @Test
    fun anythingElseAStreamCallThrowsMeansTheSiteIsDown() =
        test {
            val finder = FakeStreams()
            finder.fail(three, IllegalStateException("Broken"))
            val player = player(finder, picked = 2)

            assertEquals(PlayerPhase.Stopped(FailReason.SourceDown, null, null, null), player.phase)
        }

    @Test
    fun aPlayerFailureBeforeStartingTriesTheNextServer() =
        test {
            val finder = FakeStreams()
            val player = player(finder)

            player.failed(PlayerError.Failed(FailReason.SourceDown, 404), positionMs = 0)

            assertEquals(PlayServer(demo, two, 2), player.state.value.server)
            assertEquals(PlayerPhase.Starting(FoundStream("stream 2", 1080)), player.phase)
            assertEquals(2, player.state.value.load)
        }

    @Test
    fun movingToTheNextServerIsNotLoggedAsAStop() =
        test {
            val sink = RecordingSink()
            AppLog.addSink(sink)
            try {
                val player = player(FakeStreams())

                player.failed(PlayerError.Failed(FailReason.SourceDown, 404), positionMs = 0)

                val warnings = sink.lines.filter { it.level == LogLevel.Warn }.map { it.message }
                assertTrue(warnings.any { it.startsWith("Server failed: SourceDown, HTTP 404") }, warnings.toString())
                assertTrue(warnings.none { it.startsWith("Playback stopped") }, warnings.toString())
            } finally {
                AppLog.removeSink(sink)
            }
        }

    @Test
    fun aFailureAfterStartingStopsWithThePosition() =
        test {
            val finder = FakeStreams()
            val player = player(finder)
            player.started()

            player.failed(PlayerError.Failed(FailReason.SourceDown, 503), positionMs = 724_000)

            assertEquals(PlayServer(demo, one, 2), player.state.value.server)
            assertEquals(PlayerPhase.Stopped(FailReason.SourceDown, 503, 724_000, PlayServer(demo, two, 2)), player.phase)
        }

    // #829: another server would load into the same full memory, and this one did nothing wrong.
    @Test
    fun runningOutOfMemoryStopsWithoutBlamingTheServer() =
        test {
            val finder = FakeStreams()
            val player = player(finder)

            player.failed(PlayerError.Failed(FailReason.OutOfMemory), positionMs = 0)

            assertEquals(PlayerPhase.Stopped(FailReason.OutOfMemory, null, 0, null), player.phase)
            assertEquals(emptySet(), player.state.value.failed)
            assertEquals(listOf("1"), finder.asked)
        }

    @Test
    fun tryingAgainAfterRunningOutOfMemoryAsksTheSameServerFromTheSameSpot() =
        test {
            val finder = FakeStreams()
            val player = playing(finder)
            player.failed(PlayerError.Failed(FailReason.OutOfMemory), positionMs = 724_000)

            player.tryAgain()

            assertEquals(listOf("1", "1"), finder.asked)
            assertEquals(724_000, player.state.value.startAtMs)
        }

    @Test
    fun stopIsLogged() =
        test {
            val sink = RecordingSink()
            AppLog.addSink(sink)
            try {
                val player = player(FakeStreams())
                player.started()

                player.failed(PlayerError.Failed(FailReason.SourceDown, 503), positionMs = 724_000)

                assertTrue(sink.lines.any { it.level == LogLevel.Info && it.tag == "Player" && "Playing show" in it.message })
                assertTrue(
                    sink.lines.any {
                        it.level == LogLevel.Warn && it.tag == "Player" && "SourceDown" in it.message && "503" in it.message
                    },
                )
            } finally {
                AppLog.removeSink(sink)
            }
        }

    @Test
    fun anExpiredLinkRefreshesOnceAndKeepsThePosition() =
        test {
            val finder = FakeStreams()
            val player = player(finder)
            player.started()

            player.failed(PlayerError.Expired, positionMs = 60_000)

            assertEquals(listOf("stream 1"), finder.refreshed)
            assertEquals(PlayerPhase.Starting(FoundStream("fresh 1", 1080), quiet = true), player.phase)
            assertEquals(60_000, player.state.value.startAtMs)
            assertEquals(2, player.state.value.load)
        }

    @Test
    fun anExpiredLinkBeforeTheVideoStartsKeepsTheStartingView() =
        test {
            val player = player(FakeStreams())

            player.failed(PlayerError.Expired, positionMs = 0)

            assertEquals(PlayerPhase.Starting(FoundStream("fresh 1", 1080)), player.phase)
        }

    @Test
    fun aSecondExpiryStops() =
        test {
            val player = player(FakeStreams())
            player.started()
            player.failed(PlayerError.Expired, positionMs = 60_000)
            player.started()

            player.failed(PlayerError.Expired, positionMs = 90_000)

            assertEquals(PlayerPhase.Stopped(FailReason.LinkExpired, null, 90_000, PlayServer(demo, two, 2)), player.phase)
        }

    @Test
    fun aRefreshThatFailsStops() =
        test {
            val finder = FakeStreams()
            val player = player(finder)
            player.started()
            finder.fail(one, SourceFailure(FailReason.RateLimited(30)))

            player.failed(PlayerError.Expired, positionMs = 60_000)

            assertEquals(PlayerPhase.Stopped(FailReason.RateLimited(30), null, 60_000, PlayServer(demo, two, 2)), player.phase)
        }

    @Test
    fun tryNextKeepsThePosition() =
        test {
            val player = player(FakeStreams())
            player.started()
            player.failed(PlayerError.Failed(FailReason.SourceDown), positionMs = 724_000)

            player.tryNext()

            assertEquals(PlayServer(demo, two, 2), player.state.value.server)
            assertEquals(PlayerPhase.Starting(FoundStream("stream 2", 1080)), player.phase)
            assertEquals(724_000, player.state.value.startAtMs)
        }

    @Test
    fun tryAgainKeepsThePositionAndCanRefreshAgain() =
        test {
            val finder = FakeStreams()
            val player = player(finder)
            player.started()
            player.failed(PlayerError.Expired, positionMs = 10_000)
            player.started()
            player.failed(PlayerError.Expired, positionMs = 20_000)

            player.tryAgain()
            player.started()
            player.failed(PlayerError.Expired, positionMs = 30_000)

            assertEquals(listOf("1", "1"), finder.asked)
            assertEquals(2, finder.refreshed.size)
            assertEquals(30_000, player.state.value.startAtMs)
            assertEquals(PlayerPhase.Starting(FoundStream("fresh 1", 1080), quiet = true), player.phase)
        }

    @Test
    fun tryNextMovesOnFromTheServerThatStopped() =
        test {
            val finder = FakeStreams()
            finder.fail(one, SourceFailure(FailReason.SourceDown))
            finder.fail(two, SourceFailure(FailReason.SourceDown))
            val player = player(finder)

            player.tryNext()

            assertEquals(listOf("1", "2", "3"), finder.asked)
            assertEquals(PlayServer(example, three, 1), player.state.value.server)
            assertEquals(PlayerPhase.Starting(FoundStream("stream 3", 1080)), player.phase)
        }

    @Test
    fun aStreamCallThatWontStopStillTimesOut() =
        test {
            val finder =
                object : StreamFinder<String> {
                    override suspend fun stream(
                        source: InstalledSource,
                        server: FoundServer,
                    ): FoundStream<String> {
                        withContext(NonCancellable) { delay(60.seconds) }
                        return FoundStream("late", 1080)
                    }

                    override suspend fun refresh(
                        source: InstalledSource,
                        server: FoundServer,
                        expired: String,
                    ) = awaitCancellation()
                }
            val player = player(finder, picked = 2)

            advanceTimeBy(25.1.seconds)

            assertEquals(PlayerPhase.Stopped(FailReason.NoAnswer, null, null, null), player.phase)
        }

    @Test
    fun leavingCancelsTheStreamCall() =
        test {
            val finder = FakeStreams()
            finder.gate(one)
            val store = ViewModelStore()
            ViewModelProvider.create(store, viewModelFactory { initializer { player(finder) } })[PlayerViewModel::class]

            store.clear()

            assertTrue(finder.cancelled)
        }

    @Test
    fun reportsSayWhatIsPlaying() =
        test {
            player(FakeStreams(), picked = 2)

            assertEquals(
                mapOf("anime_id" to "1535", "episode" to "7", "extension" to "com.example.example", "extension_version" to "1.0.0"),
                reports.keys,
            )
        }

    @Test
    fun movingOnToAnotherSourcesServerChangesTheExtension() =
        test {
            val finder = FakeStreams()
            finder.fail(two, SourceFailure(FailReason.SourceDown))
            player(finder, picked = 1)

            assertEquals("com.example.example", reports.keys["extension"])
        }

    @Test
    fun leavingThePlayerBlanksWhatItWasPlaying() =
        test {
            val store = ViewModelStore()
            ViewModelProvider.create(store, viewModelFactory { initializer { player(FakeStreams()) } })[PlayerViewModel::class]

            store.clear()

            assertEquals(setOf(""), reports.keys.values.toSet())
        }

    @Test
    fun aStopIsRecordedWithTheCleanedTextOfWhatFailed() =
        test {
            val finder = FakeStreams()
            val error = Broken(21)
            finder.fail(three, error)
            player(finder, picked = 2)

            val (message, sent) = reports.recovered.single()
            assertEquals("Player: Playback stopped: SourceDown: Broken: Broken at [url] for show [id]", message)
            assertEquals(error, sent)
        }

    @Test
    fun aStopTheVideoReportsIsRecordedToo() =
        test {
            playing().failed(PlayerError.Failed(FailReason.SourceDown, 503), positionMs = 724_000)

            assertEquals(listOf("Player: Playback stopped: SourceDown, HTTP 503"), reports.recovered.map { it.first })
        }

    @Test
    fun movingToTheNextServerIsNotRecorded() =
        test {
            player(FakeStreams()).failed(PlayerError.Failed(FailReason.SourceDown, 404), positionMs = 0)

            assertTrue(reports.recovered.isEmpty())
        }

    @Test
    fun playRequestListsTheShownServersInPageOrder() {
        val state =
            ServersState(
                sources =
                    listOf(
                        SourceServers(demo, SourceAnswer.Found(listOf(one, two))),
                        SourceServers(
                            InstalledSource("com.example.starter", "Starter source", "1.0.0"),
                            SourceAnswer.Failed(FailReason.Blocked),
                        ),
                        SourceServers(example, SourceAnswer.Found(listOf(three))),
                    ),
                ready = true,
            )

        val request = state.playRequest(example, three, show, 7, "The Hitman Is Back")

        assertEquals(PlayRequest(show, 7, "The Hitman Is Back", servers, picked = 2), request)
    }

    @Test
    fun playRequestListsSubBeforeDub() {
        val state = ServersState(sources = listOf(SourceServers(demo, SourceAnswer.Found(listOf(three, one)))), ready = true)

        val request = state.playRequest(demo, three, show, 7, null)

        assertEquals(listOf(PlayServer(demo, one, 2), PlayServer(demo, three, 2)), request.servers)
        assertEquals(1, request.picked)
    }

    @Test
    fun playRequestListsOnlyTheEditionThePageShows() {
        val state =
            ServersState(
                sources = listOf(SourceServers(demo, SourceAnswer.Found(listOf(one, three)))),
                subOrDub = SubOrDub.SUB,
                ready = true,
            )

        val request = state.playRequest(demo, one, show, 7, null)

        assertEquals(listOf(PlayServer(demo, one, 1)), request.servers)
    }

    @Test
    fun playRequestCarriesTheDetailsArtwork() {
        val state = ServersState(sources = listOf(SourceServers(demo, SourceAnswer.Found(listOf(one)))), ready = true)

        val request = state.playRequest(demo, one, show, 7, null, backdrop = "https://example.com/backdrop.jpg")

        assertEquals("https://example.com/backdrop.jpg", request.art)
    }

    @Test
    fun withoutDetailsArtworkThePlayerUsesTheBanner() {
        val banner = show.copy(card = show.card.copy(bannerImageUrl = "https://example.com/banner.jpg"))

        assertEquals("https://example.com/banner.jpg", PlayRequest(banner, 7, null, servers, 0).art)
    }

    private fun resuming(
        finder: FakeStreams = FakeStreams(),
        history: FakeHistory = FakeHistory(),
        progress: WatchProgress? = WatchProgress(7, 12.minutes + 4.seconds, 24.minutes, null),
    ) = PlayerViewModel(finder, request().copy(progress = progress), history = history, now = { NOW })

    @Test
    fun aPartWatchedEpisodeAsksBeforeAskingAServer() =
        test {
            val finder = FakeStreams()
            val player = resuming(finder)

            assertEquals(PlayerPhase.Resume(724_000), player.phase)
            assertEquals(emptyList(), finder.asked)
        }

    @Test
    fun resumeStartsFromWhereItStopped() =
        test {
            val finder = FakeStreams()
            val player = resuming(finder)

            player.resume()

            assertEquals(PlayerPhase.Starting(FoundStream("stream 1", 1080)), player.phase)
            // Five seconds before where it stopped, as the settings start.
            assertEquals(719_000, player.state.value.startAtMs)
            assertEquals(listOf("1"), finder.asked)
        }

    @Test
    fun startOverStartsFromTheBeginning() =
        test {
            val player = resuming()

            player.startOver()

            assertEquals(PlayerPhase.Starting(FoundStream("stream 1", 1080)), player.phase)
            assertEquals(0, player.state.value.startAtMs)
        }

    @Test
    fun progressInAnotherEpisodeStartsAtOnce() =
        test {
            val player = resuming(progress = WatchProgress(6, 12.minutes, 24.minutes, null))

            assertEquals(PlayerPhase.Starting(FoundStream("stream 1", 1080)), player.phase)
            assertEquals(0, player.state.value.startAtMs)
        }

    private class FakeUpdates(
        private val watched: MutableList<Pair<Int, Int>>,
        private val asks: Int?,
    ) : WatchingUpdates {
        val answers = mutableListOf<List<Any>>()
        val titles = mutableListOf<AnimeTitle?>()

        override fun watching(
            animeId: Int,
            episode: Int,
            title: AnimeTitle?,
        ) {
            watched += animeId to episode
            titles += title
        }

        override suspend fun asksFirst(animeId: Int) = asks

        override fun answer(
            animeId: Int,
            forUser: Int,
            update: Boolean,
            episode: Int,
            title: AnimeTitle?,
        ) {
            answers += listOf(animeId, forUser, update, episode)
            titles += title
        }
    }

    private fun counting(
        watched: MutableList<Pair<Int, Int>>,
        updates: FakeUpdates = FakeUpdates(watched, asks = null),
    ) = PlayerViewModel(FakeStreams(), request(), history = FakeHistory(), updates = updates)

    // ADR 0056: the notice names the show even when AniList can't be reached to read it.
    @Test
    fun theShowsTitleGoesWithTheEpisodeAndTheAnswer() =
        test {
            val watched = mutableListOf<Pair<Int, Int>>()
            val updates = FakeUpdates(watched, asks = null)
            counting(watched, updates).also { it.started() }.played(positionMs = LENGTH, durationMs = LENGTH)
            val asking = FakeUpdates(watched, asks = 1)
            counting(watched, asking).also { it.started() }.apply {
                played(positionMs = LENGTH, durationMs = LENGTH)
                answer(update = true)
            }

            assertEquals(listOf<AnimeTitle?>(show.card.title), updates.titles)
            assertEquals(listOf<AnimeTitle?>(show.card.title), asking.titles)
        }

    @Test
    fun withNothingToAskLeavingIsStraightAway() =
        test {
            val watched = mutableListOf<Pair<Int, Int>>()
            val player = counting(watched).also { it.started() }
            player.played(positionMs = LENGTH, durationMs = LENGTH)

            assertFalse(player.leave())
            assertNull(player.state.value.askAniList)
            assertEquals(listOf(1535 to 7), watched)
        }

    // Ask for each show (ADR 0053): the first episode waits for an answer, given on the way out.
    @Test
    fun askingHoldsTheEpisodeUntilLeavingAndSendsTheAnswer() =
        test {
            val watched = mutableListOf<Pair<Int, Int>>()
            val updates = FakeUpdates(watched, asks = 1)
            val player = counting(watched, updates).also { it.started() }
            assertFalse(player.leave())

            player.played(positionMs = LENGTH, durationMs = LENGTH)
            assertEquals(emptyList(), watched)
            assertTrue(player.state.value.holdsForAniList)
            assertTrue(player.leave())
            assertEquals(7, player.state.value.askAniList)

            player.answer(update = true)

            assertEquals(listOf(listOf<Any>(1535, 1, true, 7)), updates.answers)
            assertNull(player.state.value.askAniList)
            assertFalse(player.leave())
        }

    @Test
    fun backOnTheQuestionSendsNothing() =
        test {
            val watched = mutableListOf<Pair<Int, Int>>()
            val updates = FakeUpdates(watched, asks = 1)
            val player = counting(watched, updates).also { it.started() }
            player.played(positionMs = 60_000, durationMs = LENGTH)
            player.movingOn(8)
            assertTrue(player.leave())

            player.noAnswer()

            assertEquals(emptyList(), updates.answers)
            assertEquals(emptyList(), watched)
            assertNull(player.state.value.askAniList)
            assertFalse(player.leave())
        }

    @Test
    fun fourFifthsThroughCountsTheEpisodeOnce() =
        test {
            val watched = mutableListOf<Pair<Int, Int>>()
            val player = counting(watched).also { it.started() }

            player.played(positionMs = 19.minutes.inWholeMilliseconds, durationMs = LENGTH)
            assertEquals(emptyList(), watched)
            player.played(positionMs = 19.minutes.inWholeMilliseconds + 12_000, durationMs = LENGTH)
            player.played(positionMs = LENGTH, durationMs = LENGTH)

            assertEquals(listOf(1535 to 7), watched)
        }

    @Test
    fun movingOnToTheNextEpisodeCountsThisOne() =
        test {
            val watched = mutableListOf<Pair<Int, Int>>()
            val player = counting(watched).also { it.started() }
            player.played(positionMs = 60_000, durationMs = LENGTH)

            player.movingOn(5)
            assertEquals(emptyList(), watched)
            player.movingOn(8)
            player.played(positionMs = LENGTH, durationMs = LENGTH)

            assertEquals(listOf(1535 to 7), watched)
        }

    @Test
    fun theSpotIsSavedWhilePlaying() =
        test {
            val history = FakeHistory()
            val player = resuming(history = history, progress = null).also { it.started() }

            player.played(positionMs = 60_000, durationMs = LENGTH)

            assertEquals(listOf(1535 to WatchProgress(7, 60.seconds, 24.minutes, null, savedAt = NOW)), history.saved)
        }

    @Test
    fun nothingIsSavedBeforeTheVideoPlays() =
        test {
            val history = FakeHistory()
            val player = resuming(history = history)
            player.played(positionMs = 0, durationMs = 0)
            player.resume()
            player.played(positionMs = 0, durationMs = LENGTH)

            assertEquals(emptyList(), history.saved)
        }

    @Test
    fun aServerThatStopsSavesWhereItStopped() =
        test {
            val history = FakeHistory()
            val player = resuming(history = history, progress = null).also { it.started() }
            player.played(positionMs = 60_000, durationMs = LENGTH)

            player.failed(PlayerError.Failed(FailReason.SourceDown, 503), positionMs = 90_000)

            assertEquals(WatchProgress(7, 90_000.milliseconds, 24.minutes, null, savedAt = NOW), history.saved.last().second)
        }

    @Test
    fun anExpiredLinkKeepsThePlaceForTheSameServerOrAnother() =
        test {
            val finder = FakeStreams()
            val history = FakeHistory()
            val player = resuming(finder, history).also { it.resume() }
            player.started()
            player.played(positionMs = 800_000, durationMs = LENGTH)
            player.failed(PlayerError.Expired, positionMs = 800_000)
            player.started()
            player.failed(PlayerError.Expired, positionMs = 810_000)

            assertEquals(PlayerPhase.Stopped(FailReason.LinkExpired, null, 810_000, PlayServer(demo, two, 2)), player.phase)
            assertEquals(
                810_000.milliseconds,
                history.saved
                    .last()
                    .second.watched,
            )

            player.tryAgain()

            assertEquals(810_000, player.state.value.startAtMs)
            assertEquals(listOf("1", "1"), finder.asked)
        }
}
