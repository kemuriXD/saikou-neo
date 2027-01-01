package ani.saikou.neo.tv.details

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.espresso.Espresso
import ani.saikou.neo.shared.catalogue.AirDate
import ani.saikou.neo.shared.catalogue.AniZipEpisode
import ani.saikou.neo.shared.catalogue.AniZipEpisodes
import ani.saikou.neo.shared.catalogue.AnimeCard
import ani.saikou.neo.shared.catalogue.AnimeDetails
import ani.saikou.neo.shared.catalogue.AnimeTitle
import ani.saikou.neo.shared.details.DetailsState
import ani.saikou.neo.shared.details.episodeList
import ani.saikou.neo.shared.playback.FailReason
import ani.saikou.neo.shared.playback.FoundServer
import ani.saikou.neo.shared.playback.PlayServer
import ani.saikou.neo.shared.playback.ServerEdition
import ani.saikou.neo.shared.playback.ServersState
import ani.saikou.neo.shared.playback.SourceAnswer
import ani.saikou.neo.shared.playback.SourceServers
import ani.saikou.neo.shared.playback.StreamsOutcome
import ani.saikou.neo.shared.settings.SubOrDub
import ani.saikou.neo.shared.sources.InstalledSource
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.LocalReportThis
import ani.saikou.neo.tv.ui.REPORT_THIS_TAG
import ani.saikou.neo.tv.ui.ReportThis
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private val demo = InstalledSource("com.example.demo", "Demo source", "1.0.0")
private val example = InstalledSource("com.example.example", "Example source", "1.0.0")
private val starter = InstalledSource("com.example.starter", "Starter source", "1.0.0")
private val sub = FoundServer("a", "Demo, Sub", ServerEdition.SUB, 24, qualities = listOf(1080, 720))
private val dub = FoundServer("b", "Demo, Dub", ServerEdition.DUB, null)
private val hard = FoundServer("c", "Demo, Hard", ServerEdition.HARD_SUB, null, qualities = listOf(720))

private val details =
    AnimeDetails(
        card = AnimeCard(7, AnimeTitle("Show 7", null, null), null, null, null, "TV", 12, null, null, null),
        description = null,
        status = "FINISHED",
        episodeMinutes = 24,
        genres = emptyList(),
        studios = emptyList(),
        nextEpisode = null,
    )

private val episodes =
    AniZipEpisodes(
        listOf(
            AniZipEpisode(1, "Rebirth", null, null, AirDate(2006, 10, 4), 23),
            AniZipEpisode(2, "Confrontation", null, null, AirDate(2006, 10, 11), 23),
        ),
        emptyList(),
    )

private val servers =
    ServersState(
        sources = listOf(SourceServers(demo, SourceAnswer.Found(listOf(sub, dub))), SourceServers(example, SourceAnswer.Looking)),
        subOrDub = SubOrDub.BOTH,
    )

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StreamsPanelTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val state = mutableStateOf(servers)
    private val picked = mutableListOf<Pair<String, String>>()
    private val editions = mutableListOf<SubOrDub>()
    private val retried = mutableListOf<String>()
    private var askedFor: Int? = null
    private var retries = 0
    private var opens = 0
    private val added = mutableListOf<String>()
    private val fromMain = mutableStateOf<Int?>(null)
    private val failed = mutableStateOf(emptySet<PlayServer>())

    private fun show(setContent: (@Composable () -> Unit) -> Unit = compose::setContent) {
        setContent {
            NeoTheme {
                DetailsScreen(
                    DetailsState.Loaded(details, episodes = episodeList(details, episodes, AirDate(2026, 10, 26))),
                    streams = { episode, back, focus ->
                        askedFor = episode
                        StreamsPanel(
                            state = state.value,
                            episode = episode,
                            title = "Show 7",
                            onPick = { source, server -> picked += source.id to server.name },
                            onEdition = { editions += it },
                            onRetry = { retried += it.id },
                            actions =
                                StreamsActions(
                                    onRetry = { retries++ },
                                    onBack = back,
                                    onAddFromPhone = { added += "phone" },
                                    onTypeLink = { added += "link" },
                                    onOpen = { opens++ },
                                ),
                            focus = focus,
                            failed = failed.value,
                        )
                    },
                    openStreams = fromMain.value,
                    onStreamsOpened = { fromMain.value = null },
                )
            }
        }
    }

    private fun press(key: Key) = compose.onRoot().performKeyInput { pressKey(key) }

    /** Down to the tabs, over to Episodes and into the list, then Select on episode 2. */
    private fun openEpisodeTwo(setContent: (@Composable () -> Unit) -> Unit = compose::setContent) {
        show(setContent)
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        compose.onNodeWithTag(episodeTag(2)).assertIsFocused()
        press(Key.DirectionCenter)
        compose.waitForIdle()
    }

    // #760: a server that stopped answering in the player is marked, and can still be picked.
    @Test
    fun aServerThatFailedIsMarkedAndCanStillBePicked() {
        failed.value = setOf(PlayServer(demo, dub, 2))
        openEpisodeTwo()

        compose.onNodeWithTag(serverTag(demo.id, dub.id)).assert(hasText("Didn’t play", substring = true))
        compose.onNodeWithTag(serverTag(demo.id, sub.id)).assert(hasText("Didn’t play", substring = true).not())
        repeat(2) { press(Key.DirectionDown) }
        compose.onNodeWithTag(serverTag(demo.id, dub.id)).assertIsFocused()
        press(Key.DirectionCenter)

        assertEquals(listOf(demo.id to dub.name), picked)
    }

    @Test
    fun bestAvailableSkipsAServerThatFailed() {
        failed.value = setOf(PlayServer(demo, sub, 2))
        openEpisodeTwo()

        press(Key.DirectionCenter)

        assertEquals(listOf(demo.id to dub.name), picked)
    }

    @Test
    fun choosingAnEpisodeOpensItsServersOverThePage() {
        openEpisodeTwo()

        assertEquals(2, askedFor)
        compose.onNodeWithText("Play episode 2 from").assertExists()
        compose.onNodeWithTag(episodeTag(2)).assertExists()
        compose.onNodeWithTag(STREAMS_BEST_TAG).assertIsFocused()
    }

    @Test
    fun focusStaysInThePanel() {
        openEpisodeTwo()

        press(Key.DirectionLeft)
        press(Key.DirectionRight)
        press(Key.DirectionUp)
        compose.onNode(isFocused() and hasAnyAncestor(hasTestTag(STREAMS_PANEL_TAG))).assertExists()
        repeat(6) { press(Key.DirectionDown) }
        compose.onNodeWithTag(sourceTag(example.id)).assertIsFocused()
    }

    @Test
    fun backReturnsToTheEpisode() {
        openEpisodeTwo()

        Espresso.pressBack()
        compose.waitForIdle()

        compose.onNodeWithTag(STREAMS_PANEL_TAG).assertDoesNotExist()
        compose.onNodeWithTag(episodeTag(2)).assertIsFocused()
    }

    @Test
    fun aServerSaysItsQualityEditionLengthAndSource() {
        openEpisodeTwo()

        compose.onNodeWithTag(editionTag(SubOrDub.BOTH)).assertIsSelected()
        compose.onNodeWithTag(serverTag(demo.id, sub.id)).assert(hasText("1080p · Sub · 24 min · Demo source"))
        compose.onNodeWithTag(serverTag(demo.id, dub.id)).assert(hasText("Dub · Demo source"))
    }

    @Test
    fun withOneEditionThereAreNoPills() {
        state.value = servers.copy(sources = listOf(SourceServers(demo, SourceAnswer.Found(listOf(sub, hard)))))
        openEpisodeTwo()

        compose.onNodeWithTag(editionTag(SubOrDub.BOTH)).assertDoesNotExist()
        compose.onNodeWithTag(STREAMS_BEST_TAG).assertIsFocused()
    }

    @Test
    fun subLeavesOutDubAndPutsHardSubLast() {
        state.value =
            servers.copy(sources = listOf(SourceServers(demo, SourceAnswer.Found(listOf(hard, dub, sub)))), subOrDub = SubOrDub.SUB)
        openEpisodeTwo()

        compose.onNodeWithTag(serverTag(demo.id, dub.id)).assertDoesNotExist()
        compose.onNodeWithTag(serverTag(demo.id, hard.id)).assert(hasText("Hard sub", substring = true))
        press(Key.DirectionDown)
        compose.onNodeWithTag(serverTag(demo.id, sub.id)).assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithTag(serverTag(demo.id, hard.id)).assertIsFocused()
    }

    @Test
    fun aSourceStillLookingSaysSo() {
        openEpisodeTwo()

        compose.onNodeWithText("Still asking 1 source").assertExists()
        compose.onNodeWithTag(sourceTag(example.id)).assert(hasText("Example source") and hasText("Looking…"))
    }

    @Test
    fun pickingAServerPassesItOn() {
        openEpisodeTwo()

        press(Key.DirectionCenter)
        repeat(2) { press(Key.DirectionDown) }
        compose.onNodeWithTag(serverTag(demo.id, dub.id)).assertIsFocused()
        press(Key.DirectionCenter)

        // Best available is the first of them.
        assertEquals(listOf(demo.id to sub.name, demo.id to dub.name), picked)
    }

    @Test
    fun thePillsChangeSubOrDubForThePage() {
        openEpisodeTwo()

        compose.onNodeWithTag(editionTag(SubOrDub.DUB)).requestFocus()
        press(Key.DirectionCenter)

        assertEquals(listOf(SubOrDub.DUB), editions)
    }

    @Test
    fun theListScrollsToAnyNumberOfServers() {
        val many = (1..12).map { InstalledSource("com.example.s$it", "Source $it", "1.0.0") }
        state.value = servers.copy(sources = many.map { SourceServers(it, SourceAnswer.Found(listOf(sub))) })
        openEpisodeTwo()

        compose.onNodeWithTag(STREAMS_BEST_TAG).assertIsFocused()
        repeat(12) { press(Key.DirectionDown) }
        compose.onNodeWithTag(serverTag(many.last().id, sub.id)).assertIsFocused().assertIsDisplayed()
        repeat(12) { press(Key.DirectionUp) }

        compose.onNodeWithTag(STREAMS_BEST_TAG).assertIsFocused().assertIsDisplayed()
    }

    private val failing =
        servers.copy(
            sources =
                listOf(
                    SourceServers(demo, SourceAnswer.Found(listOf(sub))),
                    SourceServers(example, SourceAnswer.Failed(FailReason.NoAnswer)),
                ),
        )

    /** Down past Best available and the one server to the failed source. */
    private fun openTheFailedSource() {
        state.value = failing
        openEpisodeTwo()
        repeat(2) { press(Key.DirectionDown) }
    }

    @Test
    fun aFailedSourceSaysWhyAndIsAskedAgain() {
        openTheFailedSource()

        compose
            .onNodeWithTag(sourceTag(example.id))
            .assertIsFocused()
            .assert(hasText("Didn’t answer in 25 s. Press OK to ask again."))
        press(Key.DirectionCenter)

        assertEquals(listOf(example.id), retried)
        compose.onNodeWithTag(sourceTag(example.id)).assertIsFocused()
    }

    @Test
    fun aSourceThatAnswersAfterRetryTakesFocusToItsFirstServer() {
        openTheFailedSource()
        press(Key.DirectionCenter)

        state.value = failing.copy(sources = failing.sources.take(1) + SourceServers(example, SourceAnswer.Looking))
        compose.waitForIdle()
        state.value = failing.copy(sources = failing.sources.take(1) + SourceServers(example, SourceAnswer.Found(listOf(dub))))
        compose.waitForIdle()

        compose.onNodeWithTag(serverTag(example.id, dub.id)).assertIsFocused()
    }

    @Test
    fun afterMovingOnFocusStaysPutWhenTheRetryAnswers() {
        openTheFailedSource()
        press(Key.DirectionCenter)
        press(Key.DirectionUp)

        state.value = failing.copy(sources = failing.sources.take(1) + SourceServers(example, SourceAnswer.Found(listOf(dub))))
        compose.waitForIdle()

        compose.onNodeWithTag(serverTag(demo.id, sub.id)).assertIsFocused()
        compose.onNodeWithTag(serverTag(example.id, dub.id)).assertExists()
    }

    @Test
    fun aRateLimitedSourceCountsDownAndIsntAskedAgain() {
        state.value =
            failing.copy(
                sources =
                    failing.sources.take(1) + SourceServers(example, SourceAnswer.Failed(FailReason.RateLimited(30), waitSeconds = 12)),
            )
        openEpisodeTwo()
        repeat(2) { press(Key.DirectionDown) }

        compose.onNodeWithTag(sourceTag(example.id)).assertIsFocused().assert(hasText("Too many requests. Try again in 12 s"))
        press(Key.DirectionCenter)

        assertEquals(emptyList<String>(), retried)
    }

    @Test
    fun withNoSourcesItOffersToAddOne() {
        state.value = ServersState(emptyList(), ready = true)
        openEpisodeTwo()

        compose.onNodeWithText("Add a source to watch").assertExists()
        compose.onNodeWithTag(STREAMS_FROM_PHONE_TAG).assertIsFocused()
        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        compose.onNodeWithTag(STREAMS_TYPE_LINK_TAG).assertIsFocused()
        press(Key.DirectionCenter)

        assertEquals(listOf("phone", "link"), added)
    }

    @Test
    fun focusComingBackFromNowhereGoesToTheStreams() {
        // Coming back from Settings, Details' own request for focus can be lost while Settings fades out. Focus then
        // comes in from nowhere with the next key, and the hidden page under the streams mustn't take it (#606).
        state.value = servers
        lateinit var focusManager: FocusManager
        show { content ->
            compose.setContent {
                focusManager = LocalFocusManager.current
                content()
            }
        }
        compose.waitForIdle()
        fromMain.value = 2
        compose.waitForIdle()
        compose.onNodeWithTag(STREAMS_BEST_TAG).assertIsFocused()

        compose.runOnIdle { focusManager.clearFocus(force = true) }
        press(Key.DirectionDown)
        compose.waitForIdle()

        compose.onNodeWithTag(STREAMS_BEST_TAG).assertIsFocused()
    }

    @Test
    fun backFromAddingASourceFocusesTheFirstSource() {
        // Add a source opens Settings, and Details comes back once one is added, with its servers already found (#606).
        state.value = ServersState(emptyList(), ready = true)
        val restoration = StateRestorationTester(compose)
        openEpisodeTwo(restoration::setContent)
        compose.onNodeWithTag(STREAMS_FROM_PHONE_TAG).assertIsFocused()

        state.value = servers
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()

        compose.onNodeWithTag(STREAMS_BEST_TAG).assertIsFocused()
    }

    @Test
    fun whenNothingPlaysItSaysSoAndAsksAgain() {
        state.value = nothing
        openEpisodeTwo()

        compose.onNodeWithText("Episode 2 won’t play right now").assertExists()
        compose.onNodeWithText("We asked all 3 sources", substring = true).assertExists()
        compose.onNodeWithTag(STREAMS_TRY_AGAIN_TAG).assertIsFocused()
        press(Key.DirectionCenter)

        assertEquals(1, retries)
    }

    @Test
    fun seeWhyShowsWhatEachSourceSaid() {
        state.value = nothing
        openEpisodeTwo()

        press(Key.DirectionRight)
        compose.onNodeWithTag(STREAMS_SEE_WHY_TAG).assertIsFocused()
        press(Key.DirectionCenter)
        compose.waitForIdle()

        compose.onNodeWithTag(sourceTag(demo.id)).assertIsFocused().assert(hasText("Didn’t answer in 25 s", substring = true))
        compose.onNodeWithTag(sourceTag(example.id)).assert(hasText("Couldn’t find Show 7. Try another source", substring = true))
        compose.onNodeWithTag(sourceTag(starter.id)).assert(hasText("No servers for this episode", substring = true))
    }

    private val nothing =
        ServersState(
            listOf(
                SourceServers(demo, SourceAnswer.Failed(FailReason.NoAnswer)),
                SourceServers(example, SourceAnswer.Failed(FailReason.NotFound)),
                SourceServers(starter, SourceAnswer.Found(emptyList())),
            ),
            ready = true,
        )

    @Test
    fun comingBackToTheEpisodeAsksAgain() {
        openEpisodeTwo()
        assertEquals(1, opens)

        Espresso.pressBack()
        compose.waitForIdle()
        compose.onNodeWithTag(episodeTag(2)).assertIsFocused()
        press(Key.DirectionCenter)
        compose.waitForIdle()

        assertEquals(2, opens)
    }

    @Test
    fun aNewAnswerIsNotOpeningThePageAgain() {
        openEpisodeTwo()

        state.value = servers.copy(subOrDub = SubOrDub.DUB)
        compose.waitForIdle()

        assertEquals(1, opens)
    }

    @Test
    fun aRateLimitSaysWhenToTryAgain() {
        state.value =
            failing.copy(
                sources =
                    failing.sources.take(1) +
                        SourceServers(example, SourceAnswer.Failed(FailReason.RateLimited(150), waitSeconds = 150)) +
                        SourceServers(starter, SourceAnswer.Failed(FailReason.RateLimited(null))),
            )
        openEpisodeTwo()

        compose.onNodeWithTag(sourceTag(example.id)).assert(hasText("Too many requests. Try again in 3 min"))
        compose.onNodeWithTag(sourceTag(starter.id)).assert(hasText("Too many requests. Try again later", substring = true))
    }

    @Test
    fun backToEpisodesReturnsToTheEpisode() {
        state.value =
            ServersState(listOf(SourceServers(demo, SourceAnswer.Found(listOf(sub)))), subOrDub = SubOrDub.DUB, ready = true)
        openEpisodeTwo()

        compose.onNodeWithTag(STREAMS_BACK_TAG).assertIsFocused()
        press(Key.DirectionCenter)
        compose.waitForIdle()

        compose.onNodeWithTag(STREAMS_BACK_TAG).assertDoesNotExist()
        compose.onNodeWithTag(episodeTag(2)).assertIsFocused()
    }

    @Test
    fun anEpisodeNotOutYetSaysWhenItAirsWithNoReport() {
        state.value = ServersState(emptyList(), ready = true, notOutYet = StreamsOutcome.NotOutYet(AirDate(2026, 12, 13)))
        openEpisodeTwo { content ->
            compose.setContent { CompositionLocalProvider(LocalReportThis provides ReportThis { _, _ -> }) { content() } }
        }

        compose.onNodeWithText("Episode 2 isn’t out yet").assertExists()
        compose.onNodeWithText("It airs 13 Dec 2026.", substring = true).assertExists()
        compose.onNodeWithText("Episode 2 won’t play right now").assertDoesNotExist()
        compose.onNodeWithTag(STREAMS_TRY_AGAIN_TAG).assertDoesNotExist()
        compose.onNodeWithTag(REPORT_THIS_TAG).assertDoesNotExist()
        compose.onNodeWithTag(STREAMS_BACK_TAG).assertIsFocused()
    }

    @Test
    fun noDubIsPlainTextWithOneBack() {
        state.value =
            ServersState(listOf(SourceServers(demo, SourceAnswer.Found(listOf(sub)))), subOrDub = SubOrDub.DUB, ready = true)
        openEpisodeTwo()

        compose.onNodeWithText("No Dub yet for episode 2").assertExists()
        compose.onNodeWithText("Your sources only have Sub for this one.", substring = true).assertExists()
        compose.onNodeWithTag(STREAMS_BACK_TAG).assertIsFocused()
        compose.onNodeWithTag(STREAMS_TRY_AGAIN_TAG).assertDoesNotExist()
    }

    @Test
    fun aFailedSourceAmongServersSaysWhy() {
        state.value =
            servers.copy(
                sources =
                    listOf(
                        SourceServers(demo, SourceAnswer.Found(listOf(sub, dub))),
                        SourceServers(example, SourceAnswer.Failed(FailReason.Blocked)),
                        SourceServers(starter, SourceAnswer.Found(listOf(dub))),
                    ),
                subOrDub = SubOrDub.SUB,
            )
        openEpisodeTwo()

        compose.onNodeWithTag(sourceTag(example.id)).assert(hasText("The site blocked the request", substring = true))
        compose.onNodeWithTag(sourceTag(starter.id)).assert(hasText("Only Dub here"))
    }
}
