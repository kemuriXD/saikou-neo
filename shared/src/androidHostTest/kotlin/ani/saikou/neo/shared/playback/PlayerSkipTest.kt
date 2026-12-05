package ani.saikou.neo.shared.playback

import ani.saikou.neo.shared.catalogue.AnimeCard
import ani.saikou.neo.shared.catalogue.AnimeDetails
import ani.saikou.neo.shared.catalogue.AnimeTitle
import ani.saikou.neo.shared.settings.Settings
import ani.saikou.neo.shared.sources.InstalledSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds

private val demo = InstalledSource("com.example.demo", "Demo source", "1.0.0")
private val sub = FoundServer("e7-sub", "Server 1", ServerEdition.SUB, 24)
private const val LENGTH = 1_420_000L
private val opening = Segment(SegmentKind.Opening, 60_000, 150_000)
private val ending = Segment(SegmentKind.Ending, 1_300_000, 1_390_000)

private fun show(malId: Int?) =
    AnimeDetails(
        card = AnimeCard(21, AnimeTitle("A show", null, null), null, null, null, "TV", 12, null, null, null),
        description = null,
        status = null,
        episodeMinutes = 24,
        genres = emptyList(),
        studios = emptyList(),
        nextEpisode = null,
        malId = malId,
    )

private object OneStream : StreamFinder<String> {
    override suspend fun stream(
        source: InstalledSource,
        server: FoundServer,
    ) = FoundStream("stream ${server.id}", 1080)

    override suspend fun refresh(
        source: InstalledSource,
        server: FoundServer,
        expired: String,
    ) = stream(source, server)
}

/** Gives [times] for every episode, and keeps what it was asked. */
private class Times(
    private val times: List<Segment> = listOf(opening, ending),
) : SkipTimes {
    val asked = mutableListOf<Triple<Int, Int, Long>>()

    override suspend fun skipTimes(
        malId: Int,
        episode: Int,
        lengthMs: Long,
    ): List<Segment> {
        asked += Triple(malId, episode, lengthMs)
        return times
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerSkipTest {
    private val main = UnconfinedTestDispatcher()

    init {
        Dispatchers.setMain(main)
    }

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private fun test(body: suspend TestScope.() -> Unit) = runTest(main) { body() }

    private fun player(
        times: SkipTimes = Times(),
        malId: Int? = 5114,
        episode: Int = 7,
        choice: (SegmentKind) -> SkipChoice = { SkipChoice.Ask },
    ) = PlayerViewModel(
        OneStream,
        PlayRequest(show(malId), episode, null, listOf(PlayServer(demo, sub, 1)), 0),
        skipTimes = times,
        settings = { Settings(skipOpenings = choice(SegmentKind.Opening), skipEndings = choice(SegmentKind.Ending)) },
    ).also { it.started() }

    private val PlayerViewModel<String>.skip get() = state.value.skip

    @Test
    fun timesAreLookedUpOnceTheStreamsLengthIsKnown() =
        test {
            val times = Times()
            val player = player(times)

            player.at(0, durationMs = 0)
            assertEquals(emptyList<Triple<Int, Int, Long>>(), times.asked)

            player.at(1_000, LENGTH)
            assertEquals(listOf(Triple(5114, 7, LENGTH)), times.asked)
            assertEquals(listOf(opening, ending), player.state.value.segments)
        }

    @Test
    fun aShowWithNoMalIdLooksNothingUp() =
        test {
            val times = Times()
            player(times, malId = null).at(1_000, LENGTH)

            assertEquals(emptyList<Triple<Int, Int, Long>>(), times.asked)
        }

    // A new server with the same cut keeps the times. One far longer or shorter is a different cut.
    @Test
    fun timesAreLookedUpAgainOnlyForADifferentCut() =
        test {
            val times = Times()
            val player = player(times)

            player.at(1_000, LENGTH)
            player.at(2_000, LENGTH + 5_000)
            assertEquals(1, times.asked.size)

            player.at(3_000, LENGTH + 60_000)
            assertEquals(2, times.asked.size)
        }

    @Test
    fun timesThatDontFitTheStreamAreIgnored() =
        test {
            val player = player(Times(listOf(Segment(SegmentKind.Ending, 1_500_000, 1_590_000))))

            player.at(1_000, LENGTH)

            assertEquals(emptyList<Segment>(), player.state.value.segments)
        }

    @Test
    fun skipOpeningIsOfferedDuringTheOpeningAndSkipsToItsEnd() =
        test {
            val player = player()
            player.at(30_000, LENGTH)
            assertNull(player.skip)

            player.at(61_000, LENGTH)
            assertEquals(SkipOffer(SegmentKind.Opening, toMs = 150_000, secondsLeft = SKIP_OFFER_SECONDS), player.skip)

            assertEquals(150_000, player.skip())
            assertNull(player.skip)
        }

    @Test
    fun theOfferLeavesAfterItsTimeAndComesBackOnlyOnTheNextWayIn() =
        test {
            val player = player()
            player.at(61_000, LENGTH)
            advanceTimeBy(3.5.seconds)
            assertEquals(SKIP_OFFER_SECONDS - 3, player.skip?.secondsLeft)

            advanceTimeBy(SKIP_OFFER_SECONDS.seconds)
            player.at(75_000, LENGTH)
            assertNull(player.skip)

            player.at(10_000, LENGTH)
            player.at(62_000, LENGTH)
            assertEquals(SegmentKind.Opening, player.skip?.kind)
        }

    @Test
    fun leavingThePartTakesTheOfferAway() =
        test {
            val player = player()
            player.at(61_000, LENGTH)

            player.at(151_000, LENGTH)

            assertNull(player.skip)
            assertNull(player.skip())
        }

    @Test
    fun anEpisodeWithNoTimesOffersNothing() =
        test {
            val player = player(Times(emptyList()))

            player.at(61_000, LENGTH)

            assertNull(player.skip)
        }

    // On the last episode there's no Up next, so the ending is offered like the opening.
    @Test
    fun skipEndingIsOfferedWhenThereIsNoNextEpisode() =
        test {
            val player = player(episode = 12)

            player.at(1_301_000, LENGTH)

            assertEquals(SkipOffer(SegmentKind.Ending, toMs = 1_390_000, secondsLeft = SKIP_OFFER_SECONDS), player.skip)
        }

    // With a next episode, Up next shows at the start of the ending (ADR 0054) and offers to play on instead.
    @Test
    fun withANextEpisodeUpNextTakesTheEnding() =
        test {
            val player = player(episode = 7)

            player.at(1_301_000, LENGTH)

            assertNull(player.skip)
        }

    @Test
    fun neverOffersNothing() =
        test {
            val player = player(choice = { SkipChoice.Never })

            assertNull(player.at(61_000, LENGTH))
            assertNull(player.skip)
        }

    @Test
    fun skippingOnItsOwnJumpsOncePerWayIn() =
        test {
            val player = player(choice = { SkipChoice.SkipOnItsOwn })
            player.at(1_000, LENGTH)

            assertEquals(150_000, player.at(61_000, LENGTH))
            assertNull(player.skip)
            assertNull(player.at(62_000, LENGTH))
        }
}
