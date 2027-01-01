package ani.saikou.neo.tv.player

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.media3.common.Tracks
import androidx.tv.material3.Button
import androidx.tv.material3.Text
import ani.saikou.neo.extension.api.Quality
import ani.saikou.neo.extension.api.Server
import ani.saikou.neo.extension.api.Stream
import ani.saikou.neo.extension.api.StreamFormat
import ani.saikou.neo.shared.catalogue.AniZipEpisode
import ani.saikou.neo.shared.catalogue.AnimeCard
import ani.saikou.neo.shared.catalogue.AnimeDetails
import ani.saikou.neo.shared.catalogue.AnimeTitle
import ani.saikou.neo.shared.catalogue.EpisodeKind
import ani.saikou.neo.shared.details.EpisodeList
import ani.saikou.neo.shared.home.WatchProgress
import ani.saikou.neo.shared.playback.ControlsViewModel
import ani.saikou.neo.shared.playback.FailReason
import ani.saikou.neo.shared.playback.FoundServer
import ani.saikou.neo.shared.playback.FoundStream
import ani.saikou.neo.shared.playback.PanelTab
import ani.saikou.neo.shared.playback.PlayRequest
import ani.saikou.neo.shared.playback.PlayServer
import ani.saikou.neo.shared.playback.PlayerPhase
import ani.saikou.neo.shared.playback.PlayerState
import ani.saikou.neo.shared.playback.Segment
import ani.saikou.neo.shared.playback.SegmentKind
import ani.saikou.neo.shared.playback.ServerEdition
import ani.saikou.neo.shared.playback.SkipOffer
import ani.saikou.neo.shared.playback.UpNextEpisode
import ani.saikou.neo.shared.settings.SubtitleLanguage
import ani.saikou.neo.shared.sources.InstalledSource
import ani.saikou.neo.tv.theme.NeoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

private val demo = InstalledSource("com.example.demo", "Demo source", "1.0.0")
private val sub = PlayServer(demo, FoundServer("1", "Demo, Sub", ServerEdition.SUB, 24), 2)

private val show =
    AnimeDetails(
        card = AnimeCard(1535, AnimeTitle("Death Note", null, null), null, "#e4a15d", null, "TV", 37, null, null, null),
        description = null,
        status = null,
        episodeMinutes = 23,
        genres = emptyList(),
        studios = emptyList(),
        nextEpisode = null,
    )

private val request = PlayRequest(show, 7, "Rebirth", listOf(sub), picked = 0)
private val answered = FoundStream(Stream(listOf(Quality(1080, "https://example.com/1080.m3u8", StreamFormat.Hls))), 1080)

/** A video at 12:04 of 23:40 that notes what it's told. */
internal class FakePlayback : Playback {
    val calls = mutableListOf<String>()
    override var positionMs by mutableLongStateOf(724_000L)
    override val durationMs = 1_420_000L
    override var playing by mutableStateOf(true)
    override var audio by mutableStateOf(listOf(TrackOption(0, 0, "Japanese", selected = true), TrackOption(1, 0, null, selected = false)))
    override var subtitles by mutableStateOf(
        listOf(TrackOption(2, 0, "English", selected = true), TrackOption(3, 0, "French", selected = false)),
    )
    override var speed by mutableFloatStateOf(1f)

    override var subtitleDelayMs by mutableIntStateOf(0)

    override fun changeSubtitleDelay(delayMs: Int) {
        subtitleDelayMs = delayMs
    }

    override fun selectTrack(option: TrackOption) {
        calls += "track ${option.label}"
    }

    override fun subtitlesOff() {
        calls += "subtitles off"
    }

    override fun changeSpeed(speed: Float) {
        calls += "speed $speed"
        this.speed = speed
    }

    override fun play() {
        calls += "play"
        playing = true
    }

    override fun pause() {
        calls += "pause"
        playing = false
    }

    override fun seekTo(positionMs: Long) {
        calls += "seek $positionMs"
        this.positionMs = positionMs
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerControlsTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val playback = FakePlayback()
    private val controls = ControlsViewModel()

    private fun show(
        segments: List<Segment> = emptyList(),
        looks: Looks = Looks(),
    ) {
        compose.setContent {
            NeoTheme {
                PlayerScreen(
                    PlayerState(sub, PlayerPhase.Playing(answered), segments = segments),
                    request,
                    PlayerActions(),
                    playback,
                    controls,
                    video = {},
                    looks = looks,
                )
            }
        }
        compose.waitForIdle()
    }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun hold(key: Key) {
        compose.onRoot().performKeyInput {
            keyDown(key)
            advanceEventTime(1_500)
            keyUp(key)
        }
        compose.waitForIdle()
    }

    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    private fun pausedAWhile(onLeave: () -> Unit = {}) {
        playback.playing = false
        val described =
            EpisodeList(
                12,
                countSoFar = false,
                film = false,
                episodes = (1..12).map { AniZipEpisode(it, "Title $it", "What happens in $it", null, null, 23) },
                extras = emptyList(),
            )
        compose.setContent {
            NeoTheme {
                PlayerScreen(
                    PlayerState(sub, PlayerPhase.Playing(answered)),
                    request.copy(episodes = described),
                    PlayerActions(onLeave = onLeave),
                    playback,
                    restingControls,
                    video = {},
                )
            }
        }
        compose.waitForIdle()
    }

    private val restingControls = ControlsViewModel(restAfter = Duration.ZERO)

    // #257: after a long pause the episode's details show in place of the controls.
    @Test
    fun aLongPauseShowsTheEpisode() {
        pausedAWhile()

        compose.onNodeWithTag(PLAYER_PAUSED_TAG).assertExists()
        compose.onNodeWithText("Paused").assertExists()
        compose.onNodeWithText("Death Note").assertExists()
        compose.onNodeWithText("Episode 7 · Rebirth · 11:36 left").assertExists()
        compose.onNodeWithText("Resume").assertIsFocused()
        assertFalse(controlsShown())
    }

    // Any button hides it and plays on, and does nothing else.
    @Test
    fun anyButtonCarriesOn() {
        pausedAWhile()
        press(Key.DirectionLeft)

        assertEquals(listOf("play"), playback.calls)
        compose.onNodeWithTag(PLAYER_PAUSED_TAG).assertDoesNotExist()
        assertFalse(controlsShown())
    }

    // OK is the press of the Resume button, and it counts once.
    @Test
    fun okCarriesOnOnce() {
        pausedAWhile()
        press(Key.DirectionCenter)

        assertEquals(listOf("play"), playback.calls)
        compose.onNodeWithTag(PLAYER_PAUSED_TAG).assertDoesNotExist()
        assertFalse(controlsShown())
    }

    @Test
    fun backCarriesOnTooAndStaysInThePlayer() {
        var left = false
        pausedAWhile(onLeave = { left = true })
        back()

        assertEquals(listOf("play"), playback.calls)
        assertFalse(left)
        compose.onNodeWithTag(PLAYER_PAUSED_TAG).assertDoesNotExist()
    }

    // #77: Next plays the next episode. With none, there's no button.
    @Test
    fun nextPlaysTheNextEpisode() {
        var next by mutableStateOf<UpNextEpisode?>(UpNextEpisode(8, "The Cleanup Crew", null, null))
        val pressed = mutableListOf<String>()
        compose.setContent {
            NeoTheme {
                PlayerScreen(
                    PlayerState(sub, PlayerPhase.Playing(answered), next = next),
                    request,
                    PlayerActions(onNext = { pressed += "next" }),
                    playback,
                    controls,
                    video = {},
                )
            }
        }
        press(Key.DirectionDown)

        repeat(3) { press(Key.DirectionRight) }
        compose.onNodeWithTag(PLAYER_NEXT_TAG).assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf("next"), pressed)

        next = null
        compose.waitForIdle()
        compose.onNodeWithTag(PLAYER_NEXT_TAG).assertDoesNotExist()
    }

    private fun controlsShown() = compose.onAllNodes(hasTestTag(PLAYER_CONTROLS_TAG)).fetchSemanticsNodes().isNotEmpty()

    // #76: Skip opening shows over the video on its own, and OK skips to the end of the opening without the controls.
    @Test
    fun skipOpeningShowsAndOkSkipsToItsEnd() {
        var skip by mutableStateOf<SkipOffer?>(SkipOffer(SegmentKind.Opening, toMs = 150_000, secondsLeft = 5))
        compose.setContent {
            NeoTheme {
                PlayerScreen(
                    PlayerState(sub, PlayerPhase.Playing(answered), skip = skip),
                    request,
                    PlayerActions(onSkip = { skip?.toMs.also { skip = null } }),
                    playback,
                    controls,
                    video = {},
                )
            }
        }
        compose.waitForIdle()

        compose.onNodeWithText("Skip opening").assertExists()
        press(Key.DirectionCenter)

        assertTrue("seek 150000" in playback.calls)
        assertFalse(controlsShown())
        compose.onNodeWithTag(PLAYER_SKIP_TAG).assertDoesNotExist()
    }

    // With the controls up, OK works them and the offer waits under them.
    @Test
    fun theControlsCoverSkipOpening() {
        compose.setContent {
            NeoTheme {
                PlayerScreen(
                    PlayerState(sub, PlayerPhase.Playing(answered), skip = SkipOffer(SegmentKind.Opening, 150_000, 5)),
                    request,
                    PlayerActions(onSkip = { error("Skipped with the controls up") }),
                    playback,
                    controls,
                    video = {},
                )
            }
        }
        press(Key.DirectionDown)

        assertTrue(controlsShown())
        compose.onNodeWithTag(PLAYER_SKIP_TAG).assertDoesNotExist()
    }

    private fun panelOpen() = compose.onAllNodes(hasTestTag(PLAYER_PANEL_TAG)).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun menuOpensThePanelOnThePickedSubtitleWithoutPausing() {
        show()
        press(Key.Menu)

        assertTrue(panelOpen())
        assertFalse(controlsShown())
        assertEquals(emptyList<String>(), playback.calls)
        compose.onNodeWithText("English").assertIsFocused()
    }

    private fun episodes(
        count: Int = 30,
        kinds: Map<Int, EpisodeKind> = emptyMap(),
    ) = EpisodeList(
        count = count,
        countSoFar = false,
        film = false,
        episodes = (1..count).map { AniZipEpisode(it, "Title $it", null, null, null, 24) },
        extras = emptyList(),
        kinds = kinds,
    )

    private fun showDrawer(
        list: EpisodeList? = episodes(),
        progress: WatchProgress? = null,
        picks: MutableList<Int> = mutableListOf(),
    ) {
        compose.setContent {
            NeoTheme {
                PlayerScreen(
                    PlayerState(sub, PlayerPhase.Playing(answered)),
                    request.copy(episodes = list, progress = progress),
                    PlayerActions(onEpisode = { picks += it }),
                    playback,
                    controls,
                    video = {},
                )
            }
        }
        compose.waitForIdle()
    }

    private fun drawerOpen() = compose.onAllNodes(hasTestTag(PLAYER_EPISODES_TAG)).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun upOpensTheDrawerOnThePlayingEpisodeAndBackClosesIt() {
        showDrawer()
        press(Key.DirectionUp)

        assertTrue(drawerOpen())
        compose.onNodeWithTag(drawerEpisodeTag(7)).assertIsFocused()
        assertEquals(emptyList<String>(), playback.calls)

        back()
        assertFalse(drawerOpen())
        assertFalse(controlsShown())
    }

    @Test
    fun upFromTheBarOpensTheDrawerAndBackReturnsToTheBar() {
        showDrawer()
        press(Key.DirectionDown)
        press(Key.DirectionUp)
        compose.onNodeWithTag(PLAYER_BAR_TAG).assertIsFocused()
        press(Key.DirectionUp)
        assertTrue(drawerOpen())

        back()
        assertTrue(controlsShown())
        compose.onNodeWithTag(PLAYER_BAR_TAG).assertIsFocused()
    }

    @Test
    fun oneRemoteBackClosesTheDrawer() {
        showDrawer()
        press(Key.DirectionUp)
        assertTrue(drawerOpen())

        remoteBack()

        assertFalse(drawerOpen())
    }

    @Test
    fun theEpisodesButtonOpensTheDrawerAndGetsFocusBack() {
        showDrawer()
        press(Key.DirectionDown)
        repeat(3) { press(Key.DirectionRight) }
        compose.onNodeWithText("Episodes").assertIsFocused()
        press(Key.DirectionCenter)
        assertTrue(drawerOpen())

        back()
        compose.onNodeWithText("Episodes").assertIsFocused()
    }

    @Test
    fun theDrawerOpensOnTheRangeOfThePlayingEpisode() {
        showDrawer()
        press(Key.DirectionUp)

        compose.onNodeWithText("1–12").assertIsSelected()
        compose.onNodeWithTag(drawerEpisodeTag(7)).assertIsFocused()
    }

    @Test
    fun theDrawerMarksWatchedPlayingAndFiller() {
        val progress = WatchProgress(5, 12.minutes, 24.minutes, null)
        showDrawer(episodes(kinds = mapOf(8 to EpisodeKind.Filler)), progress)
        press(Key.DirectionUp)

        compose.onNodeWithTag(drawerEpisodeTag(7)).assert(hasText("Playing now", substring = true))
        compose.onNodeWithTag(drawerEpisodeTag(8)).assert(hasText("Episode 8 · Filler · 24 min"))
        compose.onNodeWithTag(drawerEpisodeTag(6)).assert(!hasText("Filler", substring = true))
    }

    @Test
    fun pickingAnotherEpisodeAsksForItAndPickingThePlayingOneJustCloses() {
        val picks = mutableListOf<Int>()
        showDrawer(picks = picks)
        press(Key.DirectionUp)
        press(Key.DirectionCenter)
        assertFalse(drawerOpen())
        assertEquals(emptyList<Int>(), picks)

        press(Key.DirectionUp)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(listOf(8), picks)
    }

    @Test
    fun theArrowsStayInTheDrawerButAScreenComingBackCanTakeFocus() {
        val details = FocusRequester()
        compose.setContent {
            NeoTheme {
                Box {
                    PlayerScreen(
                        PlayerState(
                            sub,
                            PlayerPhase.Playing(answered),
                        ),
                        request.copy(episodes = episodes()),
                        PlayerActions(),
                        playback,
                        controls,
                        video = {
                        },
                    )
                    // Details, as it comes back under the player when an episode is picked.
                    Button({}, Modifier.focusRequester(details).testTag("details")) { Text("Details") }
                }
            }
        }
        compose.waitForIdle()
        press(Key.DirectionUp)
        press(Key.DirectionLeft)
        compose.onNodeWithTag(drawerEpisodeTag(7)).assertIsFocused()

        compose.runOnUiThread { details.requestFocus() }
        compose.waitForIdle()

        compose.onNodeWithTag("details").assertIsFocused()
    }

    @Test
    fun withNoOtherEpisodeUpDoesNothing() {
        showDrawer(episodes(count = 1))
        press(Key.DirectionUp)
        assertFalse(drawerOpen())
    }

    private fun showForPicking(
        calls: MutableList<String>,
        stream: FoundStream<Stream> = answered.copy(heights = listOf(1080, 720, 480)),
    ) {
        val other = PlayServer(demo, FoundServer("2", "Demo, Dub", ServerEdition.DUB, 24), 2)
        compose.setContent {
            NeoTheme {
                PlayerScreen(
                    PlayerState(sub, PlayerPhase.Playing(stream), servers = listOf(sub, other)),
                    request.copy(servers = listOf(sub, other)),
                    PlayerActions(
                        onQuality = { height, at -> calls += "quality $height at $at" },
                        onAudio = { audio, at -> calls += "audio $audio at $at" },
                        onServer = { server, at -> calls += "server ${server.server.id} at $at" },
                    ),
                    playback,
                    controls,
                    video = {},
                )
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun qualityListsEveryHeightWithNoAutoAndPicksFromTheSameSpot() {
        val calls = mutableListOf<String>()
        showForPicking(calls)
        controls.openPanel(PanelTab.Quality)
        compose.waitForIdle()

        compose.onNodeWithText("1080p").assertExists()
        compose.onNodeWithText("720p").assertExists()
        compose.onNodeWithText("480p").assertExists()
        assertEquals(0, compose.onAllNodesWithText("Auto").fetchSemanticsNodes().size)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)

        assertEquals(listOf("quality 720 at 724000"), calls)
    }

    @Test
    fun serverListsEachOneAndPicksFromTheSameSpot() {
        val calls = mutableListOf<String>()
        showForPicking(calls)
        controls.openPanel(PanelTab.Server)
        compose.waitForIdle()

        compose.onNodeWithText("Demo, Sub").assertIsFocused()
        press(Key.DirectionDown)
        press(Key.DirectionCenter)

        assertEquals(listOf("server 2 at 724000"), calls)
    }

    // #760: from Play, the request held only the saved server, so the tab listed that one, unticked and out of reach.
    @Test
    fun theServerTabListsEveryServerTheTickedOneFocusedAndMarksAFailedOne() {
        val other = PlayServer(demo, FoundServer("2", "Demo, Dub", ServerEdition.DUB, 24), 2)
        val third = PlayServer(demo, FoundServer("3", "Demo, Backup", ServerEdition.SUB, 24), 2)
        val standIn = PlayServer(demo, FoundServer("", "Demo, Sub", ServerEdition.SUB, null), 1)
        val calls = mutableListOf<String>()
        compose.setContent {
            NeoTheme {
                PlayerScreen(
                    PlayerState(sub, PlayerPhase.Playing(answered), servers = listOf(third, sub, other), failed = setOf(third)),
                    request.copy(servers = listOf(standIn)),
                    PlayerActions(onServer = { server, at -> calls += "server ${server.server.id} at $at" }),
                    playback,
                    controls,
                    video = {},
                )
            }
        }
        compose.waitForIdle()
        controls.openPanel(PanelTab.Server)
        compose.waitForIdle()

        compose.onNodeWithText("Demo, Sub").assertIsFocused().assertIsSelected()
        compose.onNodeWithText("Didn’t play · Sub").assertExists()
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        press(Key.DirectionUp)
        press(Key.DirectionUp)
        press(Key.DirectionCenter)

        assertEquals(listOf("server 2 at 724000", "server 3 at 724000"), calls)
    }

    @Test
    fun audioServedApartIsListedFromTheStream() {
        val calls = mutableListOf<String>()
        showForPicking(calls, answered.copy(audio = listOf("Korean", "Hindi")))
        controls.openPanel(PanelTab.Tracks)
        compose.waitForIdle()

        assertEquals(0, compose.onAllNodesWithText("Japanese").fetchSemanticsNodes().size)
        repeat(2) { press(Key.DirectionUp) }
        compose.onNodeWithText("Hindi").assertIsFocused()
        press(Key.DirectionCenter)

        assertEquals(listOf("audio 1 at 724000"), calls)
    }

    @Test
    fun subtitleTimingMovesEarlierAndLaterAndOkPutsItBack() {
        show()
        press(Key.Menu)
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        compose.onNodeWithTag(PLAYER_PANEL_TIMING_TAG).assertIsFocused()
        compose.onNodeWithText("0.0 s").assertExists()

        press(Key.DirectionRight)
        press(Key.DirectionRight)
        assertEquals(200, playback.subtitleDelayMs)
        compose.onNodeWithText("+0.2 s").assertExists()

        press(Key.DirectionLeft)
        press(Key.DirectionLeft)
        press(Key.DirectionLeft)
        assertEquals(-100, playback.subtitleDelayMs)
        compose.onNodeWithTag(PLAYER_PANEL_TIMING_TAG).assertIsFocused()

        press(Key.DirectionCenter)
        assertEquals(0, playback.subtitleDelayMs)
    }

    @Test
    fun aServerStoppingClosesThePanel() {
        var phase by mutableStateOf<PlayerPhase<Stream>>(PlayerPhase.Playing(answered))
        compose.setContent {
            NeoTheme {
                PlayerScreen(PlayerState(sub, phase), request, PlayerActions(), playback, controls, video = {})
            }
        }
        compose.waitForIdle()
        press(Key.Menu)
        assertTrue(panelOpen())

        phase = PlayerPhase.Stopped(FailReason.SourceDown, null, 1_000, null)
        compose.waitForIdle()

        assertEquals(null, controls.state.value.panel)
    }

    @Test
    fun menuAgainClosesThePanel() {
        show()
        press(Key.Menu)
        press(Key.Menu)

        assertFalse(panelOpen())
    }

    @Test
    fun backClosesThePanelLeavingTheVideo() {
        show()
        press(Key.Menu)
        back()

        assertFalse(panelOpen())
        assertFalse(controlsShown())
    }

    @Test
    fun picksASubtitleAndStaysOpen() {
        show()
        press(Key.Menu)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)

        assertEquals(listOf("track French"), playback.calls)
        assertTrue(panelOpen())
    }

    @Test
    fun offTurnsSubtitlesOff() {
        show()
        press(Key.Menu)
        press(Key.DirectionUp)
        compose.onNodeWithText("Off").assertIsFocused()
        press(Key.DirectionCenter)

        assertEquals(listOf("subtitles off"), playback.calls)
    }

    @Test
    fun upMovesToAudioAndNamesAnUnnamedTrack() {
        show()
        press(Key.Menu)
        repeat(2) { press(Key.DirectionUp) }
        compose.onNodeWithText("Audio 2").assertIsFocused()
        press(Key.DirectionCenter)

        assertEquals(listOf("track null"), playback.calls)
    }

    // #720: a stream's only audio track, with no name or language, was called Track 1.
    @Test
    fun theOnlyUnnamedAudioTrackIsTheOriginalAudio() {
        playback.audio = listOf(TrackOption(0, 0, null, selected = true))
        show()
        press(Key.Menu)

        compose.onNodeWithText("Original audio").assertExists()
        assertEquals(0, compose.onAllNodesWithText("Track 1").fetchSemanticsNodes().size)
    }

    // #603: a stream with no audio tracks to pick has no Audio list.
    @Test
    fun withNoAudioToPickThereIsNoAudioList() {
        playback.audio = emptyList()
        show()
        press(Key.Menu)

        assertEquals(0, compose.onAllNodesWithText("Audio").fetchSemanticsNodes().size)
        compose.onNodeWithText("English").assertIsFocused()
        press(Key.DirectionLeft)
        compose.onNodeWithText("English").assertIsFocused()
        assertEquals(emptyList<String>(), playback.calls)
    }

    private fun manySubtitles(count: Int = 20) {
        playback.subtitles = List(count) { TrackOption(2 + it, 0, "Language $it", selected = it == 10) }
    }

    // Long lists take turns, and Left and Right swap them without seeking.
    @Test
    fun leftAndRightSwapLongLists() {
        manySubtitles()
        show()
        press(Key.Menu)
        compose.onNodeWithText("Language 10").assertIsFocused()
        compose.onNodeWithText("Japanese").assertDoesNotExist()

        press(Key.DirectionLeft)
        compose.onNodeWithText("Japanese").assertIsFocused()
        press(Key.DirectionLeft)
        compose.onNodeWithText("Japanese").assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithText("Language 10").assertIsFocused()
        assertEquals(emptyList<String>(), playback.calls)
    }

    @Test
    fun aLongListScrollsToItsEndsAndKeepsFocus() {
        manySubtitles()
        show()
        press(Key.Menu)

        repeat(9) { press(Key.DirectionDown) }
        compose.onNodeWithText("Language 19").assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithTag(PLAYER_PANEL_LOOK_TAG).assertIsFocused()
        press(Key.DirectionUp)
        compose.onNodeWithText("Language 19").assertIsFocused()
        repeat(20) { press(Key.DirectionUp) }
        compose.onNodeWithText("Off").assertIsFocused()
    }

    // Focus on the name of a list shows it, and stays on the name.
    @Test
    fun theNamesOverLongListsSwapThem() {
        manySubtitles()
        show()
        press(Key.Menu)
        repeat(12) { press(Key.DirectionUp) }
        compose.onNodeWithTag(playerPanelHalfTag(PanelHalf.Subtitles)).assertIsFocused().assertIsSelected()

        press(Key.DirectionLeft)
        compose.onNodeWithTag(playerPanelHalfTag(PanelHalf.Audio)).assertIsFocused().assertIsSelected()
        compose.onNodeWithText("Japanese").assertExists()
        press(Key.DirectionDown)
        compose.onNodeWithText("Japanese").assertIsFocused()
    }

    @Test
    fun manyServersTakeTurnsWithTheQualities() {
        val calls = mutableListOf<String>()
        val servers = List(12) { PlayServer(demo, FoundServer("$it", "Server $it", ServerEdition.SUB, 24), 12) }
        compose.setContent {
            NeoTheme {
                PlayerScreen(
                    PlayerState(servers[4], PlayerPhase.Playing(answered.copy(heights = listOf(1080, 720))), servers = servers),
                    request.copy(servers = servers),
                    PlayerActions(onServer = { server, _ -> calls += server.server.id }),
                    playback,
                    controls,
                    video = {},
                )
            }
        }
        compose.waitForIdle()
        controls.openPanel(PanelTab.Quality)
        compose.waitForIdle()

        compose.onNodeWithText("1080p").assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithText("Server 4").assertIsFocused()
        repeat(7) { press(Key.DirectionDown) }
        compose.onNodeWithText("Server 11").assertIsFocused()
        press(Key.DirectionCenter)

        assertEquals(listOf("11"), calls)
    }

    @Test
    fun changingSpeedShowsOnTheButton() {
        show()
        press(Key.DirectionDown)
        repeat(5) { press(Key.DirectionRight) }
        press(Key.DirectionCenter)
        compose.onNodeWithText("Normal").assertIsFocused()
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(listOf("speed 1.25"), playback.calls)
        back()

        compose.onNodeWithText("1.25×").assertIsFocused()
    }

    @Test
    fun aButtonOpensItsPanelAndBackReturnsToIt() {
        show()
        press(Key.DirectionDown)
        repeat(5) { press(Key.DirectionRight) }
        compose.onNodeWithText("Speed").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(PanelTab.Speed, controls.state.value.panel)

        back()
        assertFalse(panelOpen())
        assertTrue(controlsShown())
        compose.onNodeWithText("Speed").assertIsFocused()
    }

    // #720: the remote's first Back went to the focus system, which left nothing lit, and only a second Back closed the panel.
    @Test
    fun oneRemoteBackClosesThePanelAndFocusGoesBackToItsButton() {
        show()
        press(Key.DirectionDown)
        repeat(4) { press(Key.DirectionRight) }
        compose.onNodeWithText("Quality").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(PanelTab.Quality, controls.state.value.panel)

        remoteBack()

        assertFalse(panelOpen())
        assertTrue(controlsShown())
        compose.onNodeWithText("Quality").assertIsFocused()
    }

    // From Android 13 the release of Back skips the window's views and goes to the back handler. The press alone, taken
    // so focus stays put, must not act as well, or one Back closed the panel and then hid the controls.
    @Test
    fun oneBackWhoseReleaseGoesToTheBackHandlerClosesThePanelOnly() {
        show()
        press(Key.DirectionDown)
        repeat(4) { press(Key.DirectionRight) }
        press(Key.DirectionCenter)
        assertEquals(PanelTab.Quality, controls.state.value.panel)

        backWithReleaseToHandler()

        assertFalse(panelOpen())
        assertTrue(controlsShown())
        compose.onNodeWithText("Quality").assertIsFocused()

        backWithReleaseToHandler()
        assertFalse(controlsShown())
    }

    // The release can reach the views before the same press reaches the back handler.
    @Test
    fun oneBackWhoseReleaseComesBeforeTheBackHandlerClosesThePanelOnly() {
        show()
        press(Key.DirectionDown)
        repeat(4) { press(Key.DirectionRight) }
        press(Key.DirectionCenter)
        assertEquals(PanelTab.Quality, controls.state.value.panel)

        remoteBack()
        back()

        assertFalse(panelOpen())
        assertTrue(controlsShown())
        compose.onNodeWithText("Quality").assertIsFocused()

        // The next press is a press of its own.
        remoteBack()
        assertFalse(controlsShown())
    }

    /** Back as Android 13 and later send it: the press through the window's views, the release to the back handler. */
    private fun backWithReleaseToHandler() {
        compose.runOnUiThread {
            compose.activity.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_BACK))
        }
        compose.waitForIdle()
        back()
    }

    @Test
    fun oneRemoteBackClosesThePanelOpenedWithMenu() {
        show()
        press(Key.Menu)
        press(Key.DirectionDown)

        remoteBack()

        assertFalse(panelOpen())
        assertFalse(controlsShown())
    }

    @Test
    fun nothingShowsOverTheVideoAtFirst() {
        show()
        assertFalse(controlsShown())
    }

    // #500: OK with the controls hidden shows them and the video keeps playing.
    @Test
    fun okShowsTheControlsOnPlayWithoutPausing() {
        show()
        press(Key.DirectionCenter)

        assertEquals(emptyList<String>(), playback.calls)
        assertTrue(playback.playing)
        assertTrue(controlsShown())
        compose.onNodeWithTag(PLAYER_PLAY_PAUSE_TAG).assertIsFocused()
    }

    @Test
    fun okOnTheBarPausesAndPlaysAgain() {
        show()
        press(Key.DirectionCenter)
        press(Key.DirectionUp)
        compose.onNodeWithTag(PLAYER_BAR_TAG).assertIsFocused()
        press(Key.DirectionCenter)
        press(Key.DirectionCenter)

        assertEquals(listOf("pause", "play"), playback.calls)
    }

    @Test
    fun okOnPlayPauses() {
        show()
        press(Key.DirectionDown)
        compose.onNodeWithTag(PLAYER_PLAY_PAUSE_TAG).assertIsFocused()
        press(Key.DirectionCenter)

        assertEquals(listOf("pause"), playback.calls)
    }

    @Test
    fun playPauseWorksWithTheControlsHiddenOrShown() {
        show()
        press(Key.MediaPlayPause)
        assertEquals(listOf("pause"), playback.calls)
        assertTrue(controlsShown())

        press(Key.MediaPlayPause)
        assertEquals(listOf("pause", "play"), playback.calls)
    }

    @Test
    fun downShowsTheControlsWithoutPausing() {
        show()
        press(Key.DirectionDown)

        assertTrue(controlsShown())
        assertEquals(emptyList<String>(), playback.calls)
    }

    @Test
    fun leftAndRightSeekTenSecondsAndAddUp() {
        show()
        press(Key.DirectionLeft)
        press(Key.DirectionLeft)

        assertEquals(listOf("seek 714000", "seek 704000"), playback.calls)
        assertFalse(controlsShown())
        compose.onNodeWithText("−20 s").assertExists()

        press(Key.DirectionRight)
        assertEquals("seek 714000", playback.calls.last())
    }

    @Test
    fun theControlsShowTheTitleTheTimeAndHowMuchIsLeft() {
        show()
        press(Key.DirectionDown)

        compose.onNodeWithText("Death Note").assertExists()
        compose.onNodeWithText("Episode 7 · Rebirth").assertExists()
        compose.onNodeWithText("12:04").assertExists()
        compose.onNodeWithText("11:36 left").assertExists()
    }

    @Test
    fun rightFromPlayGoesThroughEveryButton() {
        show()
        press(Key.DirectionDown)
        compose.onNodeWithTag(PLAYER_PLAY_PAUSE_TAG).assertIsFocused()

        press(Key.DirectionRight)
        compose.onNodeWithContentDescription("Back 10 seconds").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf("seek 714000"), playback.calls)
        press(Key.DirectionRight)
        compose.onNodeWithContentDescription("Forward 10 seconds").assertIsFocused()
        // With no other episode to go to, there's no Next and no Episodes.
        compose.onNodeWithText("Episodes").assertDoesNotExist()
        press(Key.DirectionRight)
        compose.onNodeWithText("Audio and subtitles").assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithText("Quality").assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithText("Speed").assertIsFocused()
    }

    @Test
    fun upFromPlayGoesToTheBarAndDownComesBack() {
        show()
        press(Key.DirectionDown)
        press(Key.DirectionUp)

        compose.onNodeWithTag(PLAYER_BAR_TAG).assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithTag(PLAYER_PLAY_PAUSE_TAG).assertIsFocused()
    }

    @Test
    fun backHidesTheControls() {
        show()
        press(Key.DirectionDown)
        back()

        assertFalse(controlsShown())
    }

    // #498: the remote's Back goes through the focus system first, which moved focus off the bar and took the press.
    @Test
    fun oneRemoteBackHidesTheControlsWhateverHasFocusAndTheNextLeaves() {
        var left = 0
        compose.setContent {
            NeoTheme {
                PlayerScreen(
                    PlayerState(sub, PlayerPhase.Playing(answered)),
                    request,
                    PlayerActions(onLeave = { left++ }),
                    playback,
                    controls,
                    video = {},
                )
            }
        }
        press(Key.DirectionDown)
        press(Key.DirectionUp)
        compose.onNodeWithTag(PLAYER_BAR_TAG).assertIsFocused()
        remoteBack()
        assertFalse(controlsShown())
        assertEquals(0, left)

        press(Key.DirectionDown)
        compose.onNodeWithTag(PLAYER_PLAY_PAUSE_TAG).assertIsFocused()
        remoteBack()
        assertFalse(controlsShown())
        assertEquals(0, left)

        remoteBack()
        assertEquals(1, left)
    }

    /**
     * Back as the remote sends it: through the window's views, and to the activity only if nothing takes it. The screen
     * changes between the press and the release, as it does on a TV.
     */
    private fun remoteBack() {
        for (action in listOf(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.ACTION_UP)) {
            compose.runOnUiThread {
                compose.activity.dispatchKeyEvent(android.view.KeyEvent(action, android.view.KeyEvent.KEYCODE_BACK))
            }
            compose.waitForIdle()
        }
    }

    @Test
    fun holdingRightScrubsAndOkJumpsThere() {
        show()
        hold(Key.DirectionRight)

        assertTrue(controlsShown())
        compose.onNodeWithTag(PLAYER_SCRUB_TAG).assertExists()
        val target =
            controls.state.value.scrub!!
                .targetMs
        assertTrue(target > 734_000)

        press(Key.DirectionCenter)
        assertEquals("seek $target", playback.calls.last())
        compose.onNodeWithTag(PLAYER_SCRUB_TAG).assertDoesNotExist()
    }

    @Test
    fun backWhileScrubbingStaysWhereYouWere() {
        show()
        hold(Key.DirectionLeft)
        val before = playback.calls.toList()

        back()

        assertEquals(before, playback.calls)
        compose.onNodeWithTag(PLAYER_SCRUB_TAG).assertDoesNotExist()
        assertTrue(controlsShown())
    }

    @Test
    fun subtitlesKeepAboveTheBarAndTheScrubTime() {
        var above: Float? = null
        compose.setContent {
            NeoTheme {
                PlayerScreen(PlayerState(sub, PlayerPhase.Playing(answered)), request, PlayerActions(), playback, controls, video = {
                    above =
                        it
                })
            }
        }
        compose.waitForIdle()
        assertEquals(null, above)

        press(Key.DirectionDown)
        assertEquals(top(PLAYER_BAR_TAG), above)

        press(Key.DirectionUp)
        hold(Key.DirectionRight)
        assertEquals(top(PLAYER_SCRUB_TAG), above)

        back()
        back()
        assertEquals(null, above)
    }

    private fun top(tag: String) =
        compose
            .onNodeWithTag(tag)
            .fetchSemanticsNode()
            .boundsInWindow.top

    @Test
    fun aBrightSceneDoesNotShowThroughThePanel() {
        compose.setContent {
            NeoTheme {
                PlayerScreen(
                    PlayerState(sub, PlayerPhase.Playing(answered)),
                    request,
                    PlayerActions(),
                    playback,
                    controls,
                    video = { Box(Modifier.fillMaxSize().background(Color.White)) },
                )
            }
        }
        compose.waitForIdle()
        press(Key.Menu)

        // Below the last row, where only the panel is (#359).
        val panel = compose.onNodeWithTag(PLAYER_PANEL_TAG).captureToImage().toPixelMap()
        val colour = panel[panel.width / 2, panel.height - 4]
        assertTrue("The panel is $colour", colour.luminance() < 0.05f)
    }

    // #866: a long list starts with the language set in Settings, and Off under it.
    @Test
    fun aLongListStartsWithYourLanguage() {
        manySubtitles()
        playback.subtitles = playback.subtitles + TrackOption(40, 0, "anglais", selected = false, language = "en-US")
        show(looks = Looks(subtitleLanguage = SubtitleLanguage.ENGLISH))
        press(Key.Menu)
        repeat(11) { press(Key.DirectionUp) }

        compose.onNodeWithText("All languages").assertExists()
        compose.onNodeWithText("Off").assertIsFocused()
        press(Key.DirectionUp)
        compose.onNodeWithText("anglais").assertIsFocused()
        compose.onNodeWithText("Your languages").assertExists()
    }

    @Test
    fun withNoneInYourLanguageTheListStaysAsItWas() {
        manySubtitles()
        show(looks = Looks(subtitleLanguage = SubtitleLanguage.ENGLISH))
        press(Key.Menu)

        compose.onNodeWithText("Your languages").assertDoesNotExist()
        compose.onNodeWithText("Language 10").assertIsFocused()
    }
}
