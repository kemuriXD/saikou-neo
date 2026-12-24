package ani.saikou.neo.tv.player

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import ani.saikou.neo.extension.api.Quality
import ani.saikou.neo.extension.api.Stream
import ani.saikou.neo.extension.api.StreamFormat
import ani.saikou.neo.shared.catalogue.AnimeCard
import ani.saikou.neo.shared.catalogue.AnimeDetails
import ani.saikou.neo.shared.catalogue.AnimeTitle
import ani.saikou.neo.shared.discord.status.DiscordNowPlaying
import ani.saikou.neo.shared.discord.status.DiscordStatusSettings
import ani.saikou.neo.shared.discord.status.DiscordStatusText
import ani.saikou.neo.shared.playback.FailReason
import ani.saikou.neo.shared.playback.FoundServer
import ani.saikou.neo.shared.playback.FoundStream
import ani.saikou.neo.shared.playback.PlayRequest
import ani.saikou.neo.shared.playback.PlayServer
import ani.saikou.neo.shared.playback.PlayerPhase
import ani.saikou.neo.shared.playback.PlayerState
import ani.saikou.neo.shared.playback.ServerEdition
import ani.saikou.neo.shared.sources.InstalledSource
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DiscordWhilePlayingTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val server =
        PlayServer(InstalledSource("com.example.demo", "Demo source", "1.0.0"), FoundServer("1", "Demo", ServerEdition.SUB, 1), 1)
    private val show =
        AnimeDetails(
            card =
                AnimeCard(
                    1535,
                    AnimeTitle("Death Note", null, null),
                    "https://example.com/cover.jpg",
                    null,
                    null,
                    "TV",
                    37,
                    null,
                    null,
                    null,
                ),
            description = null,
            status = null,
            episodeMinutes = 23,
            genres = emptyList(),
            studios = emptyList(),
            nextEpisode = null,
        )
    private val request = PlayRequest(show, 7, "Rebirth", listOf(server), picked = 0)
    private val answered = FoundStream(Stream(listOf(Quality(1080, "https://example.com/1080.m3u8", StreamFormat.Hls))), 1080)
    private val playingState = PlayerState(server, PlayerPhase.Playing(answered))

    private var settings = DiscordStatusSettings()
    private val sent = mutableListOf<String>()
    private val nowPlaying =
        DiscordNowPlaying(
            show = { sent += "${it.details} ${it.state} from ${it.startMillis}" },
            clear = { sent += "clear" },
            settings = { settings },
            text =
                DiscordStatusText(
                    "Saikou Neo",
                    "logo",
                    "Watching anime",
                    { n, t -> "Episode $n of $t" },
                    "View on AniList",
                    "Watch on Saikou Neo",
                    { episode, title -> "$episode · $title" },
                ),
            nowMillis = { 2_000_000L },
        )
    private val playback = FakePlayback()

    private fun watch(state: PlayerState<Stream>) {
        compose.setContent { DiscordWhilePlaying(nowPlaying, state, request, playback) }
        compose.waitForIdle()
    }

    @Test
    fun aPlayingEpisodeShowsWithWhereItIs() {
        watch(playingState)

        assertEquals(listOf("Death Note Episode 7 of 37 from ${2_000_000L - 724_000}"), sent)
    }

    @Test
    fun theEpisodesTitleShowsWhenThePhoneTurnedItOn() {
        settings = DiscordStatusSettings(episodeTitle = true)
        watch(playingState)

        assertEquals(listOf("Death Note Episode 7 of 37 · Rebirth from ${2_000_000L - 724_000}"), sent)
    }

    @Test
    fun aStartingEpisodeShowsWithoutATimer() {
        watch(PlayerState(server, PlayerPhase.Starting(null)))

        assertEquals(listOf("Death Note Episode 7 of 37 from null"), sent)
    }

    @Test
    fun pausingClearsStraightAway() {
        watch(playingState)

        playback.pause()
        compose.waitForIdle()

        assertEquals("clear", sent.last())
    }

    @Test
    fun aStoppedPlayerShowsNothing() {
        watch(PlayerState(server, PlayerPhase.Stopped(FailReason.SourceDown, null, null, null)))

        assertEquals(emptyList<String>(), sent)
    }

    @Test
    fun leavingThePlayerClears() {
        var inPlayer by mutableStateOf(true)
        compose.setContent { if (inPlayer) DiscordWhilePlaying(nowPlaying, playingState, request, playback) }
        compose.waitForIdle()

        inPlayer = false
        compose.waitForIdle()

        assertEquals("clear", sent.last())
    }

    @Test
    fun goingToTheBackgroundClearsStraightAway() {
        watch(playingState)

        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        compose.waitForIdle()

        assertEquals("clear", sent.last())
    }
}
