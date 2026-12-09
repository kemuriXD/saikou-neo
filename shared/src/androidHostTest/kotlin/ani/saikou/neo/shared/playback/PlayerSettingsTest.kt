package ani.saikou.neo.shared.playback

import ani.saikou.neo.shared.catalogue.AnimeCard
import ani.saikou.neo.shared.catalogue.AnimeDetails
import ani.saikou.neo.shared.catalogue.AnimeTitle
import ani.saikou.neo.shared.home.WatchProgress
import ani.saikou.neo.shared.settings.AudioDefault
import ani.saikou.neo.shared.settings.NextEpisode
import ani.saikou.neo.shared.settings.QualityDefault
import ani.saikou.neo.shared.settings.Rewind
import ani.saikou.neo.shared.settings.Settings
import ani.saikou.neo.shared.settings.SubtitleLanguage
import ani.saikou.neo.shared.settings.SubtitlesDefault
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
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private val source = InstalledSource("com.example.settings", "Demo source", "1.0.0")
private val server = FoundServer("e7-sub", "Server 1", ServerEdition.SUB, 24)
private val opening = Segment(SegmentKind.Opening, 60_000, 150_000)

private val show =
    AnimeDetails(
        card = AnimeCard(21, AnimeTitle("A show", null, null), null, null, null, "TV", 12, null, null, null),
        description = null,
        status = null,
        episodeMinutes = 24,
        genres = emptyList(),
        studios = emptyList(),
        nextEpisode = null,
        malId = 5114,
    )

private class ChosenStreams(
    private val heights: List<Int> = listOf(1080),
    private val audio: List<String> = emptyList(),
) : StreamFinder<String> {
    override suspend fun stream(
        source: InstalledSource,
        server: FoundServer,
    ) = FoundStream("stream", heights.max(), heights, audio)

    override suspend fun refresh(
        source: InstalledSource,
        server: FoundServer,
        expired: String,
    ) = stream(source, server)
}

private object SameServer : ServerFinder {
    override suspend fun servers(
        source: InstalledSource,
        show: AnimeDetails,
        episode: Int,
    ) = listOf(server)
}

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerSettingsTest {
    private val main = UnconfinedTestDispatcher()

    init {
        Dispatchers.setMain(main)
    }

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private fun test(body: suspend TestScope.() -> Unit) = runTest(main) { body() }

    private fun player(
        settings: Settings = Settings(),
        streams: ChosenStreams = ChosenStreams(),
        stoppedAt: Long? = null,
        resume: Boolean = false,
        audio: String? = null,
    ) = PlayerViewModel(
        streams,
        PlayRequest(
            show,
            7,
            null,
            listOf(PlayServer(source, server, 1)),
            0,
            progress = stoppedAt?.let { WatchProgress(7, it.milliseconds, 24.minutes, null, 0) },
            audio = audio,
            resume = resume,
        ),
        servers = SameServer,
        skipTimes = { _, _, _ -> listOf(opening) },
        settings = { settings },
    )

    @Test
    fun resumingGoesBackTheChosenFewSeconds() =
        test {
            val stopped = 12.minutes.inWholeMilliseconds
            val asked = player(stoppedAt = stopped)
            assertEquals(PlayerPhase.Resume(stopped), asked.state.value.phase)
            asked.resume()
            assertEquals(stopped - 5_000, asked.state.value.startAtMs)

            assertEquals(stopped - 15_000, player(Settings(rewind = Rewind.S15), stoppedAt = stopped, resume = true).state.value.startAtMs)
            assertEquals(stopped, player(Settings(rewind = Rewind.OFF), stoppedAt = stopped, resume = true).state.value.startAtMs)
        }

    @Test
    fun aRewoundResumeShowsWhereItStoppedEverywhereButStartsBeforeIt() =
        test {
            val stopped = 11.minutes.inWholeMilliseconds + 34_000
            val player = player(Settings(rewind = Rewind.S5), stoppedAt = stopped)
            assertEquals(PlayerPhase.Resume(stopped), player.state.value.phase)

            player.resume()
            // The loading screen shows where it stopped and says it starts a little before it.
            assertEquals(stopped, player.state.value.stoppedAtMs)
            assertEquals(stopped - 5_000, player.state.value.startAtMs)
            assertEquals(true, player.state.value.rewound)

            // Failing before the video starts says it stopped at the same time, and trying again starts at the same spot.
            player.failed(PlayerError.Failed(FailReason.SourceDown), 0)
            assertEquals(stopped, (player.state.value.phase as PlayerPhase.Stopped).atMs)
            player.tryAgain()
            assertEquals(stopped, player.state.value.stoppedAtMs)
            assertEquals(stopped - 5_000, player.state.value.startAtMs)
        }

    @Test
    fun startingOverIsntRewound() =
        test {
            val player = player(stoppedAt = 12.minutes.inWholeMilliseconds)
            player.startOver()
            assertEquals(0, player.state.value.startAtMs)
        }

    @Test
    fun upNextCountsDownFromTheChosenSeconds() =
        test {
            val player = player(Settings(nextEpisode = NextEpisode.AFTER_5)).also { it.started() }

            player.reachedUpNext()

            assertEquals(UpNext(5, totalSeconds = 5), player.state.value.upNext)
            advanceTimeBy(5.seconds + 1.seconds)
            assertEquals(8, (player.state.value.going as NextPlay.Play).request.episode)
        }

    @Test
    fun withTheNextEpisodeOffUpNextWaitsForPlay() =
        test {
            val player = player(Settings(nextEpisode = NextEpisode.OFF)).also { it.started() }

            player.reachedUpNext()
            advanceTimeBy(1.minutes)

            assertNull(
                player.state.value.upNext
                    ?.secondsLeft,
            )
            assertNull(player.state.value.going)
            // The video ending leaves Up next waiting too.
            player.ended()
            advanceTimeBy(1.minutes)
            assertNull(player.state.value.going)

            player.playNext()
            assertEquals(8, (player.state.value.going as NextPlay.Play).request.episode)
        }

    @Test
    fun eachPartSkipsAsChosen() =
        test {
            val skips = player(Settings(skipOpenings = SkipChoice.SkipOnItsOwn)).also { it.started() }
            skips.at(1_000, 24.minutes.inWholeMilliseconds)
            assertEquals(opening.endMs, skips.at(61_000, 24.minutes.inWholeMilliseconds))

            val plays = player(Settings(skipOpenings = SkipChoice.Never)).also { it.started() }
            plays.at(1_000, 24.minutes.inWholeMilliseconds)
            assertNull(plays.at(61_000, 24.minutes.inWholeMilliseconds))
            assertNull(plays.state.value.skip)
        }

    @Test
    fun theChosenQualityPlaysFirst() =
        test {
            val streams = ChosenStreams(listOf(360, 1080, 720))
            assertNull(player(streams = streams).state.value.pickedHeight)
            assertEquals(720, player(Settings(quality = QualityDefault.P720), streams).state.value.pickedHeight)
            assertEquals(360, player(Settings(quality = QualityDefault.P480), streams).state.value.pickedHeight)
            assertEquals(1080, player(Settings(quality = QualityDefault.P480), ChosenStreams(listOf(1080))).state.value.pickedHeight)
        }

    @Test
    fun theChosenAudioPlaysFirstUnlessTheEpisodeBeforePlayedOther() =
        test {
            val streams = ChosenStreams(audio = listOf("English", "Japanese"))
            assertEquals(0, player(streams = streams).state.value.pickedAudio)
            assertEquals(1, player(Settings(audio = AudioDefault.JAPANESE), streams).state.value.pickedAudio)
            assertEquals(0, player(Settings(audio = AudioDefault.JAPANESE), streams, audio = "English").state.value.pickedAudio)
            assertEquals(
                0,
                player(Settings(audio = AudioDefault.ENGLISH), ChosenStreams(audio = listOf("eng", "jpn"))).state.value.pickedAudio,
            )
        }

    @Test
    fun eachServerOpensWithTheChosenTracks() =
        test {
            val chosen =
                Settings(subtitles = SubtitlesDefault.OFF, subtitleLanguage = SubtitleLanguage.FRENCH, audio = AudioDefault.ENGLISH)
            val player = player(chosen).also { it.started() }
            assertEquals(1, player.state.value.opened)
            assertEquals(false, player.state.value.subtitlesOn)
            assertEquals(SubtitleLanguage.FRENCH, player.state.value.subtitleLanguage)
            assertEquals("en", player.state.value.audioLanguage)

            // A new quality keeps whatever the viewer turned on since.
            player.changeQuality(720, 1_000)
            assertEquals(1, player.state.value.opened)

            val defaults = player()
            assertEquals(true, defaults.state.value.subtitlesOn)
            assertEquals(SubtitleLanguage.SERVER, defaults.state.value.subtitleLanguage)
            assertNull(defaults.state.value.audioLanguage)
        }

    @Test
    fun audioNamesAreMatchedByLanguage() {
        assertEquals(1, AudioDefault.JAPANESE.pick(listOf("English Dub", "Japanese (Original)")))
        assertEquals(0, AudioDefault.JAPANESE.pick(listOf("jpn", "eng")))
        assertEquals(1, AudioDefault.ENGLISH.pick(listOf("ja", "en")))
        assertNull(AudioDefault.ENGLISH.pick(listOf("Spanish")))
        assertNull(AudioDefault.SERVER.pick(listOf("English")))
    }

    @Test
    fun qualityIsTheBestAtOrUnderTheChoice() {
        assertNull(QualityDefault.BEST.pick(listOf(720, 1080)))
        assertEquals(1080, QualityDefault.P1080.pick(listOf(2160, 1080, 720)))
        assertEquals(720, QualityDefault.P1080.pick(listOf(720, 480)))
        assertEquals(720, QualityDefault.P480.pick(listOf(1080, 720)))
    }
}
