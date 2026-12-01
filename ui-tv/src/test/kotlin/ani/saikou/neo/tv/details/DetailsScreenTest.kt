package ani.saikou.neo.tv.details

import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertLeftPositionInRootIsEqualTo
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertTopPositionInRootIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso
import androidx.tv.material3.Button
import androidx.tv.material3.Text
import ani.saikou.neo.shared.account.ListButtonState
import ani.saikou.neo.shared.account.ListStatus
import ani.saikou.neo.shared.account.ListedProgress
import ani.saikou.neo.shared.catalogue.AirDate
import ani.saikou.neo.shared.catalogue.AniZipEpisode
import ani.saikou.neo.shared.catalogue.AniZipEpisodes
import ani.saikou.neo.shared.catalogue.AniZipExtra
import ani.saikou.neo.shared.catalogue.AnimeDetails
import ani.saikou.neo.shared.catalogue.AnimeSeason
import ani.saikou.neo.shared.catalogue.AnimeTitle
import ani.saikou.neo.shared.catalogue.EpisodeKind
import ani.saikou.neo.shared.catalogue.NextEpisode
import ani.saikou.neo.shared.catalogue.RelatedAnime
import ani.saikou.neo.shared.catalogue.Relation
import ani.saikou.neo.shared.details.AniListWatched
import ani.saikou.neo.shared.details.DetailsSection
import ani.saikou.neo.shared.details.DetailsState
import ani.saikou.neo.shared.details.Ratings
import ani.saikou.neo.shared.details.episodeList
import ani.saikou.neo.shared.home.Logo
import ani.saikou.neo.shared.home.WatchProgress
import ani.saikou.neo.shared.playback.FoundServer
import ani.saikou.neo.shared.playback.PlayRequest
import ani.saikou.neo.shared.playback.PlayServer
import ani.saikou.neo.shared.playback.ServerEdition
import ani.saikou.neo.shared.playback.ServersState
import ani.saikou.neo.shared.playback.SourceAnswer
import ani.saikou.neo.shared.playback.SourceServers
import ani.saikou.neo.shared.settings.SubOrDub
import ani.saikou.neo.shared.sources.InstalledSource
import ani.saikou.neo.tv.NeoNavigation
import ani.saikou.neo.tv.home.HomeScreen
import ani.saikou.neo.tv.home.card
import ani.saikou.neo.tv.home.loaded
import ani.saikou.neo.tv.theme.NeoColors
import ani.saikou.neo.tv.theme.NeoDimensions
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.LIST_BUTTON_TAG
import ani.saikou.neo.tv.ui.LIST_PANEL_TAG
import ani.saikou.neo.tv.ui.LIST_REMOVE_TAG
import ani.saikou.neo.tv.ui.fakeImages
import ani.saikou.neo.tv.ui.fakeImagesNeverArrive
import ani.saikou.neo.tv.ui.forgetFakeImages
import ani.saikou.neo.tv.ui.listStatusTag
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DetailsScreenTest {
    private val hidden = SemanticsMatcher.keyIsDefined(SemanticsProperties.HideFromAccessibility)
    private val today = AirDate(2026, 10, 26)

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun show(
        state: DetailsState,
        onOpen: (Int) -> Unit = {},
        onRecommendations: () -> Unit = {},
    ) {
        compose.setContent { NeoTheme { DetailsScreen(state, onOpen = onOpen, onRecommendations = onRecommendations) } }
    }

    /** Inside the app's navigation, opened from Home, as on the TV. */
    private fun showFromHome(state: DetailsState) {
        compose.setContent {
            NeoTheme {
                NeoNavigation(
                    home = { openDetails, _ -> HomeScreen(loaded, onOpen = openDetails) },
                    seeMore = { _, _ -> },
                    details = { _, openDetails, openRecommendations, _, _ ->
                        DetailsScreen(state, onOpen = openDetails, onRecommendations = { openRecommendations(7) })
                    },
                    recommendations = { _, _ -> Text("All the recommendations") },
                )
            }
        }
        press(Key.DirectionCenter)
        compose.waitForIdle()
    }

    private fun press(key: Key) = compose.onRoot().performKeyInput { pressKey(key) }

    private fun back() {
        compose.waitForIdle()
        // Through the window, as the remote's Back key arrives.
        Espresso.pressBack()
        compose.waitForIdle()
    }

    @Test
    fun theTopSaysWhatTheAnimeIs() {
        show(DetailsState.Loaded(details))

        compose.onNodeWithText("Show 7").assertExists()
        compose.onNodeWithText("Drama · Mystery · 12 episodes").assertExists()
        // The format and season wait for the header on the lifted page.
        compose.onNodeWithText("TV · Fall 2026 · 12 episodes").assertDoesNotExist()
    }

    @Test
    fun theOverviewHasASynopsisPreviewAndTheFacts() {
        show(DetailsState.Loaded(details))

        compose.onNodeWithTag(DETAILS_OVERVIEW_TAB_TAG).assertIsSelected()
        compose.onNodeWithTag(DETAILS_SYNOPSIS_TAG).assertExists()
        compose.onNodeWithText("Fall 2026").assertExists()
        compose.onNodeWithText("OLM").assertExists()
        // AniList's score is there before the other sites answer.
        compose.onNodeWithTag(ratingTag("AniList"), useUnmergedTree = true).assertContentDescriptionEquals("AniList 8.5")
        // The editors' note waits for the reader.
        compose.onNodeWithText("Streamed early.").assertDoesNotExist()
    }

    // Like each fact, the synopsis has a caption saying what it is. It sits on the grid margin, outside the focus outline.
    @Test
    fun theSynopsisHasACaption() {
        show(DetailsState.Loaded(details))

        val caption = compose.onNodeWithText("Synopsis").assertLeftPositionInRootIsEqualTo(58.dp).getUnclippedBoundsInRoot()
        val synopsis = compose.onNodeWithTag(DETAILS_SYNOPSIS_TAG).getUnclippedBoundsInRoot()
        // Clear of the outline focus draws around the synopsis.
        assertTrue(caption.bottom + 6.dp <= synopsis.top)
        // Still on screen under the facts.
        assertTrue(synopsis.bottom <= 540.dp)
    }

    @Test
    fun downMovesToTheSynopsisAndBringsTheOverviewUp() {
        show(DetailsState.Loaded(details))

        press(Key.DirectionDown)
        press(Key.DirectionDown)

        compose.onNodeWithTag(DETAILS_SYNOPSIS_TAG).assertIsFocused()
        compose.onNodeWithTag(DETAILS_OVERVIEW_TAB_TAG).assertTopPositionInRootIsEqualTo(76.dp)
        // A small header stays at the top.
        compose.onNodeWithTag(DETAILS_HEADER_TAG).assertTopPositionInRootIsEqualTo(24.dp).assertHeightIsEqualTo(40.dp)
        // The facts below the synopsis come into view with it.
        compose.onNodeWithText("OLM").assertIsDisplayed()
        compose.onNodeWithTag(DETAILS_SYNOPSIS_TAG).assertHeightIsEqualTo((12 + 2 * 20 + 12).dp)
    }

    // Lifted, the tabs sit up and to the right of the synopsis. Sideways from a section never jumps up to them.
    @Test
    fun sidewaysFromTheSynopsisStaysOnIt() {
        show(DetailsState.Loaded(everything))
        press(Key.DirectionDown)
        press(Key.DirectionDown)

        press(Key.DirectionRight)
        compose.onNodeWithTag(DETAILS_SYNOPSIS_TAG).assertIsFocused()
        press(Key.DirectionLeft)
        compose.onNodeWithTag(DETAILS_SYNOPSIS_TAG).assertIsFocused()
    }

    // Keys sent together arrive before the screen redraws, as when the remote is quick.

    /** From the main button, to Episodes beside it and into the list. The main button plays (#499). */
    private fun toTheEpisodes() {
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
    }

    private fun pressQuickly(keys: List<Key>) = compose.onRoot().performKeyInput { keys.forEach { pressKey(it) } }

    // Down straight after moving to a tab never lands in the section it's leaving, which would then vanish.
    @Test
    fun quickDownAfterMovingTabsDoesNotLoseFocus() {
        show(DetailsState.Loaded(franchise))
        press(Key.DirectionDown)

        pressQuickly(listOf(Key.DirectionRight, Key.DirectionRight, Key.DirectionDown))
        compose.waitForIdle()

        compose.onNodeWithTag(detailsTabTag(DetailsSection.WATCH_ORDER)).assertIsSelected()
        assertTrue(focusedTag() in setOf(detailsTabTag(DetailsSection.WATCH_ORDER), watchOrderTag(9)))
    }

    /** The test tag of whatever has focus, or null when nothing has. */
    private fun focusedTag(): String? =
        compose
            .onAllNodes(isFocused())
            .fetchSemanticsNodes()
            .firstNotNullOfOrNull { it.config.getOrNull(SemanticsProperties.TestTag) }

    // Down straight after Episodes goes towards the episodes it chose, not back to the Overview.
    @Test
    fun quickDownAfterTheEpisodesButtonStaysWithTheEpisodes() {
        show(DetailsState.Loaded(details, episodes = episodeList(details, deathNote, today)))

        pressQuickly(listOf(Key.DirectionRight, Key.DirectionCenter, Key.DirectionDown, Key.DirectionDown))
        compose.waitForIdle()

        compose.onNodeWithTag(detailsTabTag(DetailsSection.EPISODES)).assertIsSelected()
        compose.onNodeWithTag(DETAILS_SYNOPSIS_TAG).assertDoesNotExist()
    }

    @Test
    fun upBringsTheTopBack() {
        show(DetailsState.Loaded(details))

        press(Key.DirectionDown)
        press(Key.DirectionDown)
        press(Key.DirectionUp)

        compose.onNodeWithTag(DETAILS_OVERVIEW_TAB_TAG).assertIsFocused().assertTopPositionInRootIsEqualTo(352.dp)
        compose.onNodeWithTag(DETAILS_COMPACT_TITLE_TAG).assertDoesNotExist()
    }

    @Test
    fun theFocusedSynopsisGlowsAroundItsBorderButNotInsideIt() {
        show(DetailsState.Loaded(details))
        press(Key.DirectionDown)
        press(Key.DirectionDown)

        // Robolectric doesn't always redraw the window on its own before a capture.
        compose.runOnUiThread {
            compose.activity.window.decorView
                .invalidate()
        }
        compose.waitForIdle()
        val screen = compose.onRoot().captureToImage().toPixelMap()
        val box = compose.onNodeWithTag(DETAILS_SYNOPSIS_TAG).getUnclippedBoundsInRoot()
        val density = compose.density.density

        fun brightness(y: Dp) = screen[(300 * density).toInt(), (y.value * density).toInt()].red
        // The page's shading only changes from left to right, so these are all over the same page colour.
        val page = brightness(box.top - 40.dp)
        assertEquals("inside, in the padding above the text", page, brightness(box.top + 7.dp), 0.01f)
        assertTrue("just outside the border", brightness(box.top - 6.dp) > page + 0.03f)
    }

    @Test
    fun selectingTheSynopsisOpensTheWholeOfIt() {
        show(DetailsState.Loaded(details))

        press(Key.DirectionDown)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)

        compose.onNodeWithTag(DETAILS_READER_TAG).assertIsFocused()
        // The preview stays underneath, so look for the story inside the reader.
        compose
            .onNode(
                hasText("Maomao returns to the pleasure district.\n\nOne day, she senses an anomaly.") and
                    hasAnyAncestor(hasTestTag(DETAILS_READER_TAG)),
            ).assertExists()
        compose.onNodeWithText("Streamed early.").assertExists()
        compose.onNodeWithText("Source: Crunchyroll").assertExists()
    }

    @Test
    fun theNoteLabelSitsAGapAboveTheNote() {
        show(DetailsState.Loaded(details))

        press(Key.DirectionDown)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        compose.waitForIdle()

        val label = compose.onNodeWithText("NOTE").getUnclippedBoundsInRoot()
        val note = compose.onNodeWithText("Streamed early.").getUnclippedBoundsInRoot()
        assertEquals(4.dp, note.top - label.bottom)
        assertEquals(18.dp, label.bottom - label.top)
    }

    @Test
    fun backClosesTheReaderAndReturnsToTheSynopsis() {
        showFromHome(DetailsState.Loaded(details))

        press(Key.DirectionDown)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        back()

        compose.onNodeWithTag(DETAILS_READER_TAG).assertDoesNotExist()
        compose.onNodeWithTag(DETAILS_SYNOPSIS_TAG).assertIsFocused()
        // Focus turns the muted text paper. It once had focus but drew unfocused, as it missed the focus event.
        val preview = compose.onNodeWithTag(DETAILS_SYNOPSIS_TAG).captureToImage().toPixelMap()
        val paper = NeoColors().paper
        val brightest = (0 until preview.width).flatMap { x -> (0 until preview.height).map { y -> preview[x, y].red } }.max()
        assertEquals(paper.red, brightest, 0.02f)
    }

    @Test
    fun leavesOutWhatAniListDoesNotKnow() {
        val bare = card(7).copy(format = null, episodes = null, season = null, averageScore = null)
        show(DetailsState.Loaded(details.copy(card = bare, genres = emptyList(), studios = emptyList(), description = null)))

        // The year alone in the facts, and no line about it at the top.
        compose.onAllNodesWithText("2026").assertCountEquals(1)
        compose.onNodeWithTag(DETAILS_META_TAG).assertDoesNotExist()
        compose.onNodeWithTag(DETAILS_SYNOPSIS_TAG).assertDoesNotExist()
        compose.onNodeWithTag(DETAILS_RATING_TAG).assertDoesNotExist()
        compose.onNodeWithTag(DETAILS_RATINGS_TAG).assertDoesNotExist()
    }

    @Test
    fun theMeanRatingSitsAboveTheMainButtonWithAStar() {
        show(DetailsState.Loaded(details, ratings = Ratings(aniList = 84, mal = 86, imdb = 89)))

        val rating = compose.onNodeWithTag(DETAILS_RATING_TAG).assertContentDescriptionEquals("Rated 8.6 out of 10")
        compose.onNodeWithText("/10", useUnmergedTree = true).assertExists()
        val button = compose.onNodeWithTag(DETAILS_MAIN_BUTTON_TAG).getUnclippedBoundsInRoot()
        assertTrue(rating.getUnclippedBoundsInRoot().bottom <= button.top)
    }

    @Test
    fun eachSiteShowsItsLogoAndItsRatingOutOfTen() {
        show(DetailsState.Loaded(details, ratings = Ratings(aniList = 84, mal = 86, imdb = 89)))

        compose.onNodeWithTag(ratingTag("AniList"), useUnmergedTree = true).assertContentDescriptionEquals("AniList 8.4")
        compose.onNodeWithTag(ratingTag("MyAnimeList"), useUnmergedTree = true).assertContentDescriptionEquals("MyAnimeList 8.6")
        compose.onNodeWithTag(ratingTag("IMDb"), useUnmergedTree = true).assertContentDescriptionEquals("IMDb 8.9")
        compose.onNodeWithTag(ratingTag("Rotten Tomatoes"), useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun aFilmShowsRottenTomatoesBesideTheStar() {
        show(DetailsState.Loaded(details, ratings = Ratings(aniList = 86, mal = 88, imdb = 86, rottenTomatoes = 96)))

        val star = compose.onNodeWithTag(DETAILS_RATING_TAG).assertContentDescriptionEquals("Rated 8.9 out of 10")
        val tomatoes =
            compose
                .onNodeWithTag(ratingTag("Rotten Tomatoes"), useUnmergedTree = true)
                .assertContentDescriptionEquals("Rotten Tomatoes 9.6")
        val starBounds = star.getUnclippedBoundsInRoot()
        val tomatoBounds = tomatoes.getUnclippedBoundsInRoot()
        assertTrue(tomatoBounds.left > starBounds.right)
        assertTrue(tomatoBounds.top < compose.onNodeWithTag(DETAILS_RATINGS_TAG).getUnclippedBoundsInRoot().top)
    }

    // Each logo has its score beside it, and the sites follow one another on the same line.
    @Test
    fun theSitesSitSideBySide() {
        show(DetailsState.Loaded(details, ratings = Ratings(aniList = 84, mal = 86, imdb = 89)))

        val aniList = compose.onNodeWithTag(ratingTag("AniList"), useUnmergedTree = true).getUnclippedBoundsInRoot()
        val imdb = compose.onNodeWithTag(ratingTag("IMDb"), useUnmergedTree = true).getUnclippedBoundsInRoot()
        val mal = compose.onNodeWithTag(ratingTag("MyAnimeList"), useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue(imdb.left > aniList.right)
        // Centred on one line, though MAL's letters are taller than AniList's mark.
        assertEquals(((aniList.top + aniList.bottom) / 2).value, ((mal.top + mal.bottom) / 2).value, 1f)
        // One line: the logo and its score beside it.
        assertTrue(imdb.bottom - imdb.top < 24.dp)
    }

    @Test
    fun theLayoutFollowsTheDesign() {
        show(DetailsState.Loaded(details))

        compose.onNodeWithTag(DETAILS_TITLE_TAG).assertLeftPositionInRootIsEqualTo(58.dp)
        compose.onNodeWithTag(DETAILS_OVERVIEW_TAB_TAG).assertTopPositionInRootIsEqualTo(352.dp)
        assertButtonsSitOverTheTabs()
    }

    /** The title block sits on the tabs, so the buttons end 40 dp above them however tall the title is. */
    private fun assertButtonsSitOverTheTabs() {
        val button = compose.onNodeWithTag(DETAILS_MAIN_BUTTON_TAG).getUnclippedBoundsInRoot()
        assertEquals(312f, button.bottom.value, 0.01f)
    }

    @Test
    fun overviewIsTheCurrentTabWithItsLabelOnTheGridMargin() {
        show(DetailsState.Loaded(details))

        compose
            .onNodeWithTag(DETAILS_OVERVIEW_TAB_TAG)
            .assertIsSelected()
            .assertHeightIsEqualTo(36.dp)
        compose.onNodeWithText("Overview", useUnmergedTree = true).assertLeftPositionInRootIsEqualTo(58.dp)
    }

    @Test
    fun detailsOpensOnPlayWithoutProgress() {
        show(DetailsState.Loaded(details))

        compose.onNodeWithTag(DETAILS_MAIN_BUTTON_TAG).assertIsFocused().assertTextEquals("Play")
        compose.onNodeWithTag(DETAILS_EPISODES_BUTTON_TAG).assertTextEquals("Episodes")
    }

    // AniList's place alone is the next episode from its start, never opened here, so it's Play (#608).
    @Test
    fun detailsOpensOnPlayForAnEpisodeNeverStarted() {
        show(DetailsState.Loaded(details, listed = ListedProgress(details.card.id, 3, 500, 24)))

        compose.onNodeWithTag(DETAILS_MAIN_BUTTON_TAG).assertIsFocused().assertTextEquals("Play")
    }

    @Test
    fun detailsOpensOnResumeWithProgress() {
        show(DetailsState.Loaded(details, progress = WatchProgress(7, 12.minutes, 24.minutes, null)))

        compose.onNodeWithTag(DETAILS_MAIN_BUTTON_TAG).assertIsFocused().assertTextEquals("Resume E7 · 12 min left")
    }

    // Focus grows the main button from its middle, so the room after it grows too, and the gap stays 16 dp.
    @Test
    fun theFocusedMainButtonKeepsItsGap() {
        show(DetailsState.Loaded(details, progress = WatchProgress(7, 12.minutes, 24.minutes, null)))

        val main = compose.onNodeWithTag(DETAILS_MAIN_BUTTON_TAG).assertIsFocused().getUnclippedBoundsInRoot()
        val episodes = compose.onNodeWithTag(DETAILS_EPISODES_BUTTON_TAG).getUnclippedBoundsInRoot()
        val grown = (main.right - main.left) * (NeoDimensions().focusScaleButton - 1) / 2
        // Within half a dp: the room is rounded to whole pixels.
        assertTrue(episodes.left - (main.right + grown) >= 15.5.dp)
    }

    @Test
    fun theEpisodesButtonGoesToTheEpisodes() {
        show(DetailsState.Loaded(details, episodes = episodeList(details, deathNote, today)))

        press(Key.DirectionRight)
        compose.onNodeWithTag(DETAILS_EPISODES_BUTTON_TAG).assertIsFocused()
        press(Key.DirectionCenter)

        compose.onNodeWithTag(detailsTabTag(DetailsSection.EPISODES)).assertIsSelected()
        compose.onNodeWithTag(episodeTag(1)).assertIsFocused()
    }

    @Test
    fun anEpisodePickedInThePlayerOpensItsStreamsAndBackFindsItInItsRange() {
        var fromPlayer by mutableStateOf<Int?>(null)
        val twoCours = details.copy(card = details.card.copy(episodes = 22))
        compose.setContent {
            NeoTheme {
                DetailsScreen(
                    DetailsState.Loaded(twoCours, episodes = episodeList(twoCours, null, today)),
                    streams = { episode, _, _ -> Text("Streams for $episode") },
                    openStreams = fromPlayer,
                    onStreamsOpened = { fromPlayer = null },
                )
            }
        }
        compose.waitForIdle()
        toTheEpisodes()
        compose.onNodeWithTag(episodeTag(1)).assertIsFocused()

        fromPlayer = 20
        compose.waitForIdle()
        compose.onNodeWithText("Streams for 20").assertExists()
        assertEquals(null, fromPlayer)

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onNodeWithText("Streams for 20").assertDoesNotExist()
        compose.onNodeWithTag(episodeTag(20)).assertIsFocused()
    }

    @Test
    fun anEpisodePickedInThePlayerFocusesItsStreamsAndBackReturnsToIt() {
        var fromPlayer by mutableStateOf<Int?>(null)
        val state = DetailsState.Loaded(details, episodes = episodeList(details, null, today))
        val source = InstalledSource("com.example.demo", "Demo source", "1.0.0")
        val server = FoundServer("a", "Demo, Sub", ServerEdition.SUB, 24)
        compose.setContent {
            NeoTheme {
                NeoNavigation(
                    home = { openDetails, _ -> HomeScreen(loaded, onOpen = openDetails) },
                    seeMore = { _, _ -> },
                    details = { _, _, _, _, openPlayer ->
                        DetailsScreen(
                            state,
                            // The sources are known as the page opens, as they are coming back from the player.
                            streams = { episode, back, _ ->
                                StreamsPage(
                                    ServersState(listOf(SourceServers(source, SourceAnswer.Found(listOf(server)))), SubOrDub.BOTH),
                                    episode,
                                    "Show 7",
                                    onPick = { _, _ -> openPlayer(PlayRequest(details, episode, null, emptyList(), picked = 0)) },
                                    onEdition = {},
                                    onRetry = {},
                                    actions = StreamsActions(onRetry = {}, onBack = back, onAddSource = {}),
                                )
                            },
                            openStreams = fromPlayer,
                            onStreamsOpened = { fromPlayer = null },
                        )
                    },
                    player = { _, back, _ ->
                        val drawer = remember { FocusRequester() }
                        LaunchedEffect(Unit) { drawer.requestFocus() }
                        Button(
                            onClick = {
                                fromPlayer = 3
                                back()
                            },
                            modifier = Modifier.focusRequester(drawer),
                        ) { Text("Episode 3") }
                    },
                )
            }
        }
        press(Key.DirectionCenter)
        compose.waitForIdle()
        toTheEpisodes()
        compose.onNodeWithTag(episodeTag(1)).assertIsFocused()
        press(Key.DirectionCenter)
        compose.onNodeWithTag(sourceTag(source.id)).assertIsFocused()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        compose.onNodeWithText("Episode 3").assertIsFocused()

        press(Key.DirectionCenter)
        compose.waitForIdle()

        compose.onNodeWithTag(DETAILS_STREAMS_CRUMB_TAG).assert(hasText("E3", substring = true))
        compose.onNodeWithTag(sourceTag(source.id)).assertIsFocused()
        back()
        compose.onNodeWithTag(episodeTag(3)).assertIsFocused()
    }

    private val demoSource = InstalledSource("com.example.demo", "Demo source", "1.0.0")
    private val subServer = FoundServer("a", "Demo, Sub", ServerEdition.SUB, 24)
    private val dubServer = FoundServer("b", "Demo, Dub", ServerEdition.DUB, 24)

    /**
     * Opens episode 1's servers from Details, plays the Dub server, and leaves the player after [whilePlaying] changes
     * what's underneath, as an episode that counts does.
     */
    private fun playTheDubServerAndLeave(whilePlaying: (MutableState<DetailsState.Loaded>, MutableState<List<FoundServer>>) -> Unit) {
        val state =
            mutableStateOf(DetailsState.Loaded(details, episodes = episodeList(details, null, today), aniList = AniListWatched(1, 0)))
        val servers = mutableStateOf(listOf(subServer, dubServer))
        compose.setContent {
            NeoTheme {
                NeoNavigation(
                    home = { openDetails, _ -> HomeScreen(loaded, onOpen = openDetails) },
                    seeMore = { _, _ -> },
                    details = { _, _, _, _, openPlayer ->
                        DetailsScreen(
                            state.value,
                            streams = { episode, back, modifier ->
                                StreamsPage(
                                    ServersState(listOf(SourceServers(demoSource, SourceAnswer.Found(servers.value))), SubOrDub.BOTH),
                                    episode,
                                    "Show 7",
                                    onPick = { _, _ -> openPlayer(PlayRequest(details, episode, null, emptyList(), picked = 0)) },
                                    onEdition = {},
                                    onRetry = {},
                                    actions = StreamsActions(onRetry = {}, onBack = back, onAddSource = {}),
                                    modifier = modifier,
                                )
                            },
                        )
                    },
                    player = { _, back, _ ->
                        val leave = remember { FocusRequester() }
                        LaunchedEffect(Unit) { leave.requestFocus() }
                        Button(
                            onClick = {
                                whilePlaying(state, servers)
                                back()
                            },
                            modifier = Modifier.focusRequester(leave),
                        ) { Text("Leave") }
                    },
                )
            }
        }
        press(Key.DirectionCenter)
        compose.waitForIdle()
        toTheEpisodes()
        compose.onNodeWithTag(episodeTag(1)).assertIsFocused()
        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        press(Key.DirectionDown)
        compose.onNodeWithTag(serverTag(demoSource.id, dubServer.id)).assertIsFocused()
        press(Key.DirectionCenter)
        compose.onNodeWithText("Leave").assertIsFocused()
        press(Key.DirectionCenter)
        compose.waitForIdle()
    }

    // #464: the episodes stay composed under the servers, and the one picked used to take focus back from them.
    @Test
    fun leavingThePlayerFocusesTheServerPlayedEvenWhenTheEpisodeCounted() {
        playTheDubServerAndLeave { state, _ -> state.value = state.value.copy(aniList = AniListWatched(1, 1)) }

        compose.onNodeWithTag(serverTag(demoSource.id, dubServer.id)).assertIsFocused()
        press(Key.DirectionUp)
        compose.onNodeWithTag(serverTag(demoSource.id, subServer.id)).assertIsFocused()
    }

    @Test
    fun leavingThePlayerFocusesTheSourceWhenTheServerPlayedIsGone() {
        playTheDubServerAndLeave { _, servers -> servers.value = listOf(subServer) }

        compose.onNodeWithTag(sourceTag(demoSource.id)).assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithTag(serverTag(demoSource.id, subServer.id)).assertIsFocused()
    }

    // #480: the list opened before this TV's place was read, on 1–12, and Resume E25 landed on the ranges instead.
    @Test
    fun theEpisodesButtonOpensTheRangeWithTheNextEpisode() {
        val long = details.copy(card = details.card.copy(episodes = 64))
        var state by mutableStateOf(DetailsState.Loaded(long, episodes = episodeList(long, null, today)))
        compose.setContent { NeoTheme { DetailsScreen(state) } }
        compose.waitForIdle()
        toTheEpisodes()
        compose.onNodeWithTag(episodeTag(1)).assertIsFocused()
        back()

        state = state.copy(progress = WatchProgress(25, 2.minutes, 24.minutes, null))
        compose.waitForIdle()
        compose.onNodeWithTag(DETAILS_MAIN_BUTTON_TAG).assertIsFocused()
        toTheEpisodes()
        compose.waitForIdle()

        compose.onNodeWithTag(episodeTag(25)).assertIsFocused()
        compose.onNodeWithText("25–36").assertIsSelected()
    }

    // #481: Up next played on from episode 1 to episode 2. Back shows episode 2's servers, with the server played focused once
    // the source has answered, as MainActivity wires it.
    @Test
    fun backFromAPlayerThatMovedOnShowsTheServersOfTheEpisodePlaying() {
        var fromPlayer by mutableStateOf<Int?>(null)
        var played by mutableStateOf<Pair<Int, PlayServer>?>(null)
        var episode2 by mutableStateOf<SourceAnswer>(SourceAnswer.Looking)
        val state = DetailsState.Loaded(details, episodes = episodeList(details, null, today))
        compose.setContent {
            NeoTheme {
                NeoNavigation(
                    home = { openDetails, _ -> HomeScreen(loaded, onOpen = openDetails) },
                    seeMore = { _, _ -> },
                    details = { _, _, _, _, openPlayer ->
                        DetailsScreen(
                            state,
                            streams = { episode, back, modifier ->
                                val answer = if (episode == 1) SourceAnswer.Found(listOf(subServer, dubServer)) else episode2
                                StreamsPage(
                                    ServersState(listOf(SourceServers(demoSource, answer)), SubOrDub.BOTH),
                                    episode,
                                    "Show 7",
                                    onPick = { source, server ->
                                        openPlayer(PlayRequest(details, episode, null, listOf(PlayServer(source, server, 2)), picked = 0))
                                    },
                                    onEdition = {},
                                    onRetry = {},
                                    actions = StreamsActions(onRetry = {}, onBack = back, onAddSource = {}),
                                    modifier = modifier,
                                    played = played?.takeIf { it.first == episode }?.second,
                                )
                            },
                            openStreams = fromPlayer,
                            onStreamsOpened = { fromPlayer = null },
                        )
                    },
                    player = { request, back, playNext ->
                        val next = remember { FocusRequester() }
                        LaunchedEffect(Unit) { next.requestFocus() }
                        Column {
                            Text("Playing E${request.episode}")
                            Button(
                                onClick = { playNext(request.copy(episode = request.episode + 1)) },
                                modifier = Modifier.focusRequester(next),
                            ) { Text("Next") }
                            Button(
                                onClick = {
                                    fromPlayer = request.episode
                                    played = request.episode to request.servers[request.picked]
                                    back()
                                },
                            ) { Text("Leave") }
                        }
                    },
                )
            }
        }
        press(Key.DirectionCenter)
        compose.waitForIdle()
        toTheEpisodes()
        compose.onNodeWithTag(episodeTag(1)).assertIsFocused()
        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        press(Key.DirectionDown)
        compose.onNodeWithTag(serverTag(demoSource.id, dubServer.id)).assertIsFocused()
        press(Key.DirectionCenter)
        compose.onNodeWithText("Next").assertIsFocused()
        press(Key.DirectionCenter)
        compose.waitForIdle()
        compose.onNodeWithText("Playing E2").assertExists()
        press(Key.DirectionDown)
        compose.onNodeWithText("Leave").assertIsFocused()
        press(Key.DirectionCenter)
        compose.waitForIdle()

        compose.onNodeWithTag(DETAILS_STREAMS_CRUMB_TAG).assert(hasText("E2", substring = true))
        compose.onNodeWithTag(sourceTag(demoSource.id)).assertIsFocused()
        episode2 = SourceAnswer.Found(listOf(subServer, dubServer))
        compose.waitForIdle()
        compose.onNodeWithTag(serverTag(demoSource.id, dubServer.id)).assertIsFocused()
    }

    @Test
    fun downFromTheMainButtonReachesTheTabs() {
        show(DetailsState.Loaded(details))

        press(Key.DirectionDown)

        compose.onNodeWithTag(DETAILS_OVERVIEW_TAB_TAG).assertIsFocused()
    }

    // #499: Resume and Play play the episode they name, and Details stays as it is underneath.
    @Test
    fun theMainButtonPlays() {
        var played = 0
        val state = DetailsState.Loaded(details, episodes = episodeList(details, deathNote, today))
        compose.setContent { NeoTheme { DetailsScreen(state, onPlay = { played++ }) } }

        press(Key.DirectionCenter)

        assertEquals(1, played)
        compose.onNodeWithTag(DETAILS_MAIN_BUTTON_TAG).assertIsFocused()
        compose.onNodeWithTag(DETAILS_OVERVIEW_TAB_TAG).assertIsSelected()
    }

    // Without a server to play on, the episode's servers open on the lifted page, and Back finds it in the list.
    @Test
    fun theMainButtonsEpisodeServersOpenOnTheLiftedPage() {
        var servers by mutableStateOf<Int?>(null)
        val progress = WatchProgress(9, 12.minutes, 24.minutes, null)
        val state = DetailsState.Loaded(details, episodes = episodeList(details, deathNote, today), progress = progress)
        compose.setContent {
            NeoTheme {
                DetailsScreen(
                    state,
                    streams = { episode, _, _ -> Text("Streams for $episode") },
                    openStreams = servers,
                    onStreamsOpened = { servers = null },
                    onPlay = { servers = 9 },
                )
            }
        }

        press(Key.DirectionCenter)
        compose.waitForIdle()

        compose.onNodeWithTag(DETAILS_STREAMS_CRUMB_TAG).assertTopPositionInRootIsEqualTo(76.dp)
        compose.onNodeWithText("Streams for 9").assertIsDisplayed()
        back()
        compose.onNodeWithTag(episodeTag(9)).assertIsFocused()
    }

    @Test
    fun theEpisodesButtonLiftsThePageOntoTheEpisodes() {
        show(DetailsState.Loaded(details, episodes = episodeList(details, deathNote, today)))

        toTheEpisodes()

        compose.onNodeWithTag(detailsTabTag(DetailsSection.EPISODES)).assertIsSelected()
        compose.onNodeWithTag(episodeTag(1)).assertIsFocused()
        compose.onNodeWithTag(detailsTabTag(DetailsSection.EPISODES)).assertTopPositionInRootIsEqualTo(76.dp)
    }

    @Test
    fun anEpisodeShowsItsTitleDateLengthAndSynopsis() {
        showEpisodes(DetailsState.Loaded(details, episodes = episodeList(details, deathNote, today)))

        compose.onNodeWithText("12 episodes").assertExists()
        compose.onNodeWithText("1 · Rebirth").assertExists()
        compose.onNodeWithText("23 min · Aired 4 Oct 2006").assertExists()
        compose.onNodeWithText("A notebook falls from the sky.").assertExists()
        // AniZip doesn't know the second, so it has only its number.
        compose.onNodeWithText("Episode 2").assertExists()
    }

    // Episode 1 is out, so it says Aired whatever its date. Only one that isn't out yet says Airs (#599).
    @Test
    fun onlyAnEpisodeNotOutYetSaysWhenItAirs() {
        val later = AirDate(2099, 12, 4)
        val dated = AniZipEpisodes(listOf(1, 2).map { AniZipEpisode(it, null, null, null, later, 23) }, emptyList())
        val list = episodeList(details, dated, today).copy(upcoming = setOf(2))
        showEpisodes(DetailsState.Loaded(details, episodes = list))

        compose.onNodeWithTag(episodeTag(1)).assert(hasText("23 min · Aired 4 Dec 2099"))
        compose.onNodeWithTag(episodeTag(2)).assert(hasText("23 min · Airs 4 Dec 2099"))
    }

    @Test
    fun episodesSayWhichAreWatchedAndHowMuchIsLeft() {
        val progress = WatchProgress(3, 12.minutes, 24.minutes, null)
        showEpisodes(DetailsState.Loaded(details, episodes = episodeList(details, deathNote, today), progress = progress))

        // The list opens on the episode in progress, with the one before it watched.
        compose.onNodeWithTag(episodeTag(2)).assert(hasText("Watched"))
        compose.onNodeWithTag(episodeTag(3)).assert(hasText("12 min left"))
        compose.onNodeWithTag(episodeTag(4)).assert(!hasText("Watched") and !hasText("12 min left"))
    }

    @Test
    fun theEpisodeInProgressSaysWhereThisTvSavedItsPosition() {
        val progress = WatchProgress(3, 12.minutes, 24.minutes, null)
        showEpisodes(DetailsState.Loaded(details, episodes = episodeList(details, deathNote, today), progress = progress))

        compose.onNodeWithTag(episodeTag(3)).assert(hasText("Position saved on this TV · 12:00", substring = true))
        compose.onNodeWithTag(episodeTag(4)).assert(!hasText("Position saved on this TV", substring = true))
    }

    @Test
    fun episodesNotStartedSayWhichAreFillerOrRecaps() {
        val progress = WatchProgress(3, 12.minutes, 24.minutes, null)
        val kinds = mapOf(2 to EpisodeKind.Filler, 3 to EpisodeKind.Filler, 4 to EpisodeKind.Recap, 5 to EpisodeKind.Filler)
        val episodes = episodeList(details, deathNote, today).copy(kinds = kinds)
        showEpisodes(DetailsState.Loaded(details, episodes = episodes, progress = progress))

        // How far this TV got comes first.
        compose.onNodeWithTag(episodeTag(2)).assert(hasText("Watched") and !hasText("Filler"))
        compose.onNodeWithTag(episodeTag(3)).assert(hasText("12 min left") and !hasText("Filler"))
        compose.onNodeWithTag(episodeTag(4)).assert(hasText("Recap"))
        compose.onNodeWithTag(episodeTag(5)).assert(hasText("Filler"))
        compose.onNodeWithTag(episodeTag(6)).assert(!hasText("Filler") and !hasText("Recap"))
    }

    @Test
    fun theEpisodesButtonLandsOnTheEpisodeInProgress() {
        val progress = WatchProgress(9, 12.minutes, 24.minutes, null)
        show(DetailsState.Loaded(details, episodes = episodeList(details, deathNote, today), progress = progress))

        toTheEpisodes()

        compose.onNodeWithTag(episodeTag(9)).assertIsFocused()
    }

    // ADR 0050: AniList has episode 7 watched, this TV stopped part way through episode 3.
    private val disagreeing =
        DetailsState.Loaded(
            details,
            episodes = episodeList(details, deathNote, today),
            progress = WatchProgress(3, 12.minutes, 24.minutes, null),
            listed = ListedProgress(details.card.id, 7, null, 24),
        )

    @Test
    fun resumeAsksWhereToPickUpWithAniListFirst() {
        show(disagreeing)

        press(Key.DirectionCenter)

        compose.onNodeWithTag(PICK_UP_ANILIST_TAG).assertIsFocused().assert(hasText("Start episode 8"))
        compose.onNodeWithTag(PICK_UP_ANILIST_TAG).assert(hasText("Episode 7 marked watched on AniList"))
        compose.onNodeWithTag(PICK_UP_THIS_TV_TAG).assert(hasText("Resume episode 3") and hasText("At 12:00"))
    }

    @Test
    fun backClosesTheQuestionWithNothingPicked() {
        var picked = 0
        compose.setContent {
            NeoTheme { DetailsScreen(disagreeing, onKeepAniList = { picked++ }, onKeepThisTv = { picked++ }) }
        }
        press(Key.DirectionCenter)

        back()

        compose.onNodeWithTag(PICK_UP_TAG).assertDoesNotExist()
        compose.onNodeWithTag(DETAILS_MAIN_BUTTON_TAG).assertIsFocused()
        assertEquals(0, picked)
    }

    // #499: the place picked plays once it's said which it was.
    @Test
    fun pickingThisTvSaysSoThenPlaysIt() {
        val calls = mutableListOf<String>()
        compose.setContent {
            NeoTheme { DetailsScreen(disagreeing, onKeepThisTv = { calls += "this TV" }, onPlay = { calls += "play" }) }
        }
        press(Key.DirectionCenter)

        press(Key.DirectionRight)
        press(Key.DirectionCenter)

        assertEquals(listOf("this TV", "play"), calls)
        compose.onNodeWithTag(PICK_UP_TAG).assertDoesNotExist()
    }

    @Test
    fun pickingAniListSaysSoThenPlaysIt() {
        val calls = mutableListOf<String>()
        compose.setContent {
            NeoTheme { DetailsScreen(disagreeing, onKeepAniList = { calls += "AniList" }, onPlay = { calls += "play" }) }
        }
        press(Key.DirectionCenter)

        press(Key.DirectionCenter)

        assertEquals(listOf("AniList", "play"), calls)
    }

    @Test
    fun aniListFurtherOnWithNothingPartWatchedHereDoesntAsk() {
        var played = 0
        val state = disagreeing.copy(progress = WatchProgress(3, 23.minutes, 24.minutes, null))
        compose.setContent { NeoTheme { DetailsScreen(state, onPlay = { played++ }) } }

        press(Key.DirectionCenter)
        compose.onNodeWithTag(PICK_UP_TAG).assertDoesNotExist()
        assertEquals(1, played)

        toTheEpisodes()
        // AniList keeps no position, so episode 8 isn't marked as begun on this TV.
        compose.onNodeWithTag(episodeTag(8)).assertIsFocused().assert(!hasText("Position saved on this TV", substring = true))
        compose.onNodeWithTag(episodeTag(7)).assert(hasText("Watched"))
    }

    @Test
    fun downIntoTheEpisodesLandsOnTheNextToWatchInItsRange() {
        val twoCours = details.copy(card = details.card.copy(episodes = 22))
        val progress = WatchProgress(15, 12.minutes, 24.minutes, null)
        showEpisodes(DetailsState.Loaded(twoCours, episodes = episodeList(twoCours, null, today), progress = progress))

        compose.onNodeWithText("1–12").assertExists()
        compose.onNodeWithText("13–22").assertExists()
        // Down to the ranges lands on the one with episode 15, then down again on the episode.
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        compose.onNodeWithTag(episodeTag(15)).assertIsFocused()
    }

    @Test
    fun theHeaderSaysHowManyHaveAiredWhileSomeAreStillToCome() {
        val airing = AniZipEpisodes(listOf(AniZipEpisode(4, null, null, null, AirDate(2026, 11, 2), 24)), emptyList())
        showEpisodes(DetailsState.Loaded(details, episodes = episodeList(details, airing, today)))

        compose.onNodeWithText("12 episodes · 11 aired").assertExists()
    }

    @Test
    fun withoutEpisodeDataTheRowsShowTheBackdropAndTheirNumber() {
        showEpisodes(DetailsState.Loaded(details, episodes = episodeList(details, null, today)))

        compose.onNodeWithText("12 episodes").assertExists()
        compose.onNode(hasTestTag(EPISODE_THUMB_TAG) and hasAnyAncestor(hasTestTag(episodeTag(1))), useUnmergedTree = true).assertExists()
        compose.onNodeWithTag(episodeTag(1)).assert(hasText("Episode 1"))
    }

    @Test
    fun aLongSeriesJumpsInRangesOfFifty() {
        val long = details.copy(card = details.card.copy(episodes = null), nextEpisode = NextEpisode(202, 0))
        showEpisodes(DetailsState.Loaded(long, episodes = episodeList(long, null, today)))

        compose.onNodeWithText("201 episodes so far").assertExists()
        compose.onNodeWithText("151–201").assertExists()
        // Down from the tabs lands on the first range; Right moves to the next and shows it.
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        compose.onNodeWithText("Episode 51").assertExists()
        compose.onNodeWithText("Episode 1").assertDoesNotExist()
    }

    // As with posters, the ranges run from the screen's edge and stop a margin short of the other, so focus can grow.
    @Test
    fun theRangesHaveRoomToGrowAtBothEnds() {
        val long = details.copy(card = details.card.copy(episodes = 1180))
        showEpisodes(DetailsState.Loaded(long, episodes = episodeList(long, null, today)))

        compose.onNodeWithTag(EPISODE_RANGES_TAG).assertLeftPositionInRootIsEqualTo(0.dp).assertWidthIsEqualTo(960.dp)
        // The chip, which holds its label, starts on the grid margin.
        compose.onNodeWithText("1–50").assertLeftPositionInRootIsEqualTo(58.dp)
    }

    // Moving along the ranges keeps the focused one inside the margins, and the last ends on the right margin.
    @Test
    fun theFocusedRangeStaysInsideTheMargins() {
        val long = details.copy(card = details.card.copy(episodes = 1180))
        showEpisodes(DetailsState.Loaded(long, episodes = episodeList(long, null, today)))
        press(Key.DirectionDown)

        repeat(10) { press(Key.DirectionRight) }
        compose.waitForIdle()
        val eleventh = compose.onNodeWithText("501–550").getUnclippedBoundsInRoot()
        assertTrue("the 11th range ends at ${eleventh.right}", eleventh.right <= 902.dp)

        repeat(13) { press(Key.DirectionRight) }
        compose.waitForIdle()
        compose.onNode(hasText("1151–1180") and isFocused()).assertExists()
        val last = compose.onNodeWithText("1151–1180").getUnclippedBoundsInRoot()
        assertEquals(902f, last.right.value, 0.5f)

        repeat(23) { press(Key.DirectionLeft) }
        compose.waitForIdle()
        compose.onNodeWithText("1–50").assertLeftPositionInRootIsEqualTo(58.dp)
    }

    // A range partly past a margin fades out across it, so none is cut off at the screen's edge.
    @Test
    fun rangesFadeOutBeforeTheScreensEdge() {
        val long = details.copy(card = details.card.copy(episodes = 1180))
        showEpisodes(DetailsState.Loaded(long, episodes = episodeList(long, null, today)))
        press(Key.DirectionDown)
        // The fade is linear, so a bright glyph 3 dp in still shows faintly.
        assertNothingDrawn(from = 958.dp, to = 959.dp)

        repeat(23) { press(Key.DirectionRight) }
        assertNothingDrawn(from = 0.dp, to = 2.dp)
    }

    // The fade mustn't cut off the focused range's growth and glow above and below the row.
    @Test
    fun theFocusedRangeGlowsAboveAndBelowTheRow() {
        val long = details.copy(card = details.card.copy(episodes = 1180))
        showEpisodes(DetailsState.Loaded(long, episodes = episodeList(long, null, today)))
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        compose.mainClock.advanceTimeBy(1000)
        compose.runOnUiThread {
            compose.activity.window.decorView
                .invalidate()
        }
        compose.waitForIdle()
        val screen = compose.onRoot().captureToImage().toPixelMap()
        val density = compose.density.density
        val chip = compose.onNodeWithText("101–150").getUnclippedBoundsInRoot()
        val x = (((chip.left + chip.right) / 2).value * density).toInt()

        fun brightness(y: Dp) = screen[x, (y.value * density).toInt()].red
        // The page's shading only changes from left to right, and the glow is gone 30 dp out.
        val page = brightness(chip.top - 30.dp)
        assertTrue("just above the row", brightness(chip.top - 3.dp) > page + 0.03f)
        assertTrue("just below the row", brightness(chip.bottom + 3.dp) > page + 0.03f)
    }

    /** Across the ranges' height, each column from [from] to [to] is the page's colour, as just above them. */
    private fun assertNothingDrawn(
        from: Dp,
        to: Dp,
    ) {
        compose.mainClock.advanceTimeBy(1000)
        compose.runOnUiThread {
            compose.activity.window.decorView
                .invalidate()
        }
        compose.waitForIdle()
        val screen = compose.onRoot().captureToImage().toPixelMap()
        val density = compose.density.density
        val chip = compose.onNodeWithTag(EPISODE_RANGES_TAG).getUnclippedBoundsInRoot()
        var x = from
        while (x <= to) {
            val column = (x.value * density).toInt()
            // The page's shading only changes from left to right.
            val page = screen[column, ((chip.top - 4.dp).value * density).toInt()]
            var y = chip.top
            while (y < chip.bottom) {
                val pixel = screen[column, (y.value * density).toInt()]
                assertEquals("red at $x, $y", page.red, pixel.red, 0.02f)
                assertEquals("green at $x, $y", page.green, pixel.green, 0.02f)
                y += 2.dp
            }
            x += 1.dp
        }
    }

    // Holding Right across a long series' ranges shouldn't rebuild the list for every range it passes.
    @Test
    fun aRangeShowsOnceFocusRestsOnIt() {
        val long = details.copy(card = details.card.copy(episodes = 201))
        showEpisodes(DetailsState.Loaded(long, episodes = episodeList(long, null, today)))
        press(Key.DirectionDown)
        compose.mainClock.autoAdvance = false

        press(Key.DirectionRight)
        press(Key.DirectionRight)
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithText("Episode 1").assertExists()

        compose.mainClock.advanceTimeBy(200)
        compose.onNodeWithText("Episode 101").assertExists()
        compose.onNodeWithText("Episode 51").assertDoesNotExist()
    }

    // Only the list waits for focus to rest. The range marked as shown moves with focus, so two never look chosen.
    @Test
    fun theChosenRangeMovesWithFocusAtOnce() {
        val long = details.copy(card = details.card.copy(episodes = 201))
        showEpisodes(DetailsState.Loaded(long, episodes = episodeList(long, null, today)))
        press(Key.DirectionDown)
        compose.mainClock.autoAdvance = false

        press(Key.DirectionRight)
        press(Key.DirectionRight)
        compose.waitForIdle()

        compose.onNodeWithText("101–150").assertIsSelected()
        compose.onNodeWithText("1–50").assertIsNotSelected()
    }

    // Down straight after moving goes into the range now chosen, not the one still showing.
    @Test
    fun downBeforeARangeShowsGoesIntoThatRange() {
        val long = details.copy(card = details.card.copy(episodes = 201))
        showEpisodes(DetailsState.Loaded(long, episodes = episodeList(long, null, today)))
        press(Key.DirectionDown)
        compose.mainClock.autoAdvance = false

        press(Key.DirectionRight)
        compose.waitForIdle()
        press(Key.DirectionDown)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()

        compose.onNodeWithTag(episodeTag(51)).assertIsFocused()
    }

    @Test
    fun aFilmListsItselfThenItsExtras() {
        val film = details.copy(card = details.card.copy(format = "MOVIE", episodes = 1))
        val aniZip =
            AniZipEpisodes(
                listOf(AniZipEpisode(1, "Complete Movie", null, null, AirDate(2001, 7, 20), 125)),
                listOf(AniZipExtra("Behind the microphone", 6)),
            )
        showEpisodes(DetailsState.Loaded(film, episodes = episodeList(film, aniZip, today)))

        compose.onNodeWithText("Film · 1 extra").assertExists()
        compose.onNodeWithText("Complete Movie").assertExists()
        compose.onNodeWithText("2 h 5 min · Released 20 Jul 2001").assertExists()
        compose.onNodeWithText("EXTRAS").assertExists()
        compose.onNodeWithText("Behind the microphone").assertExists()
    }

    @Test
    fun theSectionShownSurvivesRecreation() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { NeoTheme { DetailsScreen(DetailsState.Loaded(details, episodes = episodeList(details, null, today))) } }
        press(Key.DirectionDown)
        press(Key.DirectionRight)

        restoration.emulateSavedInstanceStateRestore()

        compose.onNodeWithTag(detailsTabTag(DetailsSection.EPISODES)).assertIsSelected()
    }

    /** Shows [state], runs [before], then recreates Details as after the app was killed: loading first, then [reloaded]. */
    private fun recreate(
        state: DetailsState,
        reloaded: DetailsState = state,
        before: () -> Unit,
    ) {
        val restoration = StateRestorationTester(compose)
        var compositions = 0
        restoration.setContent {
            // remember starts over in the recreated composition, so only that one loads again.
            val first = remember { compositions++ == 0 }
            var shown by remember { mutableStateOf(if (first) state else DetailsState.Loading) }
            if (!first) LaunchedEffect(Unit) { shown = reloaded }
            NeoTheme { DetailsScreen(shown) }
        }
        before()
        compose.waitForIdle()
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
    }

    @Test
    fun focusStaysOnTheEpisodeAfterRecreation() {
        recreate(DetailsState.Loaded(details, episodes = episodeList(details, null, today))) {
            toTheEpisodes()
            press(Key.DirectionDown)
            press(Key.DirectionDown)
            compose.onNodeWithTag(episodeTag(3)).assertIsFocused()
        }

        compose.onNodeWithTag(episodeTag(3)).assertIsFocused()
    }

    @Test
    fun focusStaysOnASectionTabAfterRecreation() {
        recreate(DetailsState.Loaded(franchise)) {
            press(Key.DirectionDown)
            press(Key.DirectionRight)
            press(Key.DirectionRight)
        }

        compose.onNodeWithTag(detailsTabTag(DetailsSection.WATCH_ORDER)).assertIsFocused()
    }

    @Test
    fun focusStaysOnAWatchOrderStepAfterRecreation() {
        recreate(DetailsState.Loaded(franchise)) {
            press(Key.DirectionDown)
            press(Key.DirectionRight)
            press(Key.DirectionRight)
            press(Key.DirectionDown)
            press(Key.DirectionLeft)
        }

        compose.onNodeWithTag(watchOrderTag(7)).assertIsFocused()
    }

    // The show reloaded without its related shows, so the step that had focus isn't there to take it back.
    @Test
    fun focusStartsAsUsualWhenWhatHadItIsGoneAfterRecreation() {
        recreate(DetailsState.Loaded(franchise), reloaded = DetailsState.Loaded(details)) {
            press(Key.DirectionDown)
            press(Key.DirectionRight)
            press(Key.DirectionRight)
            press(Key.DirectionDown)
            compose.onNodeWithTag(watchOrderTag(9)).assertIsFocused()
        }

        compose.onNodeWithTag(DETAILS_MAIN_BUTTON_TAG).assertIsFocused()
    }

    @Test
    fun theFirstRecommendationHasRoomToGrowOnTheLeft() {
        show(DetailsState.Loaded(recommended))
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionRight)

        compose.onNodeWithTag(DETAILS_POSTER_ROW_TAG).assertLeftPositionInRootIsEqualTo(0.dp)
        compose.onNodeWithTag(detailsPosterTag(10)).assertLeftPositionInRootIsEqualTo(58.dp)
    }

    // The Recommendations tab sits over the second poster, but the row starts at its first.
    @Test
    fun downFromTheTabsLandsOnTheFirstPoster() {
        show(DetailsState.Loaded(recommended))
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionRight)

        press(Key.DirectionDown)

        compose.onNodeWithTag(detailsPosterTag(10)).assertIsFocused()
    }

    @Test
    fun backFromAnotherShowInTheWatchOrderReturnsToItsStep() {
        showFromHome(DetailsState.Loaded(franchise))
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        compose.waitForIdle()

        back()

        compose.onNodeWithTag(watchOrderTag(9)).assertIsFocused()
        compose.onNodeWithTag(detailsTabTag(DetailsSection.WATCH_ORDER)).assertIsSelected().assertTopPositionInRootIsEqualTo(76.dp)
    }

    // Down in a section, Back brings the page back to the top before it leaves Details.
    @Test
    fun backOnALiftedPageGoesToTheTopFirst() {
        showFromHome(DetailsState.Loaded(details))
        press(Key.DirectionDown)
        press(Key.DirectionDown)

        back()
        compose.onNodeWithTag(DETAILS_MAIN_BUTTON_TAG).assertIsFocused()
        compose.onNodeWithTag(DETAILS_OVERVIEW_TAB_TAG).assertTopPositionInRootIsEqualTo(352.dp)

        back()
        compose.onNodeWithTag(DETAILS_MAIN_BUTTON_TAG).assertDoesNotExist()
    }

    // Back from another show finds the first one on its step, then takes it to the top, then leaves.
    @Test
    fun backAfterAnotherShowStepsUpThenOut() {
        showFromHome(DetailsState.Loaded(franchise))
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        compose.waitForIdle()

        back()
        back()
        compose.onNodeWithTag(DETAILS_MAIN_BUTTON_TAG).assertIsFocused()
        compose.onNodeWithTag(detailsTabTag(DetailsSection.WATCH_ORDER)).assertIsSelected().assertTopPositionInRootIsEqualTo(352.dp)
    }

    /** Details with its Watch order tab chosen, and focus on the tab. */
    private fun showWatchOrder(
        state: DetailsState,
        onOpen: (Int) -> Unit = {},
    ) {
        show(state, onOpen = onOpen)
        press(Key.DirectionDown)
        repeat(2) { press(Key.DirectionRight) }
    }

    @Test
    fun watchOrderNumbersTheSeriesInReleaseOrderAndSaysWhereYouAre() {
        showWatchOrder(DetailsState.Loaded(franchise, progress = WatchProgress(3, 10.minutes, 24.minutes, null)))

        compose.onNodeWithTag(detailsTabTag(DetailsSection.WATCH_ORDER)).assertIsSelected()
        compose.onNodeWithText("Release order from AniList relations.").assertExists()
        // The prequel came out in 2025, before this show and its film in 2026.
        val left = { id: Int -> compose.onNodeWithTag(watchOrderTag(id)).getUnclippedBoundsInRoot().left }
        assertTrue(left(8) < left(7))
        assertTrue(left(7) < left(9))
        compose.onNodeWithText("YOU ARE HERE").assertExists()
        compose.onNodeWithText("E3 · TV · 12 eps").assertExists()
        compose.onNodeWithText("Movie · 12 eps").assertExists()
        // The others say how they're related to this show.
        compose.onNodeWithText("PREQUEL").assertExists()
        compose.onNodeWithText("SIDE STORY").assertExists()
    }

    // Shows in a franchise often share the start of their titles, so a title has two lines, and every title the room
    // for them, so the lines under the titles stay level.
    @Test
    fun watchOrderTitlesTakeTwoLinesAndTheLinesUnderThemStayLevel() {
        val long = card(9).copy(title = AnimeTitle(null, "Show 9: The Movie of the Long Title That Goes On", null), format = "MOVIE")
        showWatchOrder(
            DetailsState.Loaded(
                franchise.copy(
                    related =
                        franchise.related.map {
                            if (it.card.id ==
                                9
                            ) {
                                it.copy(card = long)
                            } else {
                                it
                            }
                        },
                ),
            ),
        )

        val top = { text: String -> compose.onAllNodesWithText(text)[0].getUnclippedBoundsInRoot().top }
        assertEquals(top("TV · 12 eps"), top("Movie · 12 eps"))
        assertTrue(compose.onNodeWithText(long.title.english!!).getUnclippedBoundsInRoot().let { it.bottom - it.top } > 30.dp)
    }

    // A focused poster grows, so its label sits 16 dp below it to stay clear.
    @Test
    fun aWatchOrderLabelSitsClearOfItsPoster() {
        showWatchOrder(DetailsState.Loaded(franchise))

        val poster = compose.onNodeWithTag(watchOrderTag(9)).getUnclippedBoundsInRoot()
        val label = compose.onNodeWithText("SIDE STORY").getUnclippedBoundsInRoot()
        assertEquals(16f, (label.top - poster.bottom).value, 0.5f)
    }

    @Test
    fun downIntoTheWatchOrderLandsOnTheStepAfterThisShow() {
        var opened: Int? = null
        showWatchOrder(DetailsState.Loaded(franchise), onOpen = { opened = it })

        press(Key.DirectionDown)
        compose.onNodeWithTag(watchOrderTag(9)).assertIsFocused()
        press(Key.DirectionCenter)

        assertEquals(9, opened)
    }

    @Test
    fun theLineFillsUpToTheStepFocusIsOn() {
        showWatchOrder(DetailsState.Loaded(franchise))
        val pink = NeoColors().pink

        // A dot's colour just inside its ring, clear of its number.
        fun dot(id: Int) =
            compose
                .onNodeWithTag(watchOrderDotTag(id))
                .captureToImage()
                .toPixelMap()
                .let { it[it.width / 5, it.height / 2] }

        fun filled(id: Int) = (dot(id).red - pink.red).let { it * it } < 0.01f && (dot(id).green - pink.green).let { it * it } < 0.01f
        // From the tabs, the line runs up to this show.
        assertTrue(filled(8))
        assertTrue(filled(7))
        assertTrue(!filled(9))
        // On the film after it, it runs on to the film.
        press(Key.DirectionDown)
        compose.waitForIdle()
        assertTrue(filled(9))
    }

    @Test
    fun selectingThisShowInTheWatchOrderStaysHere() {
        var opened: Int? = null
        showWatchOrder(DetailsState.Loaded(franchise), onOpen = { opened = it })

        press(Key.DirectionDown)
        press(Key.DirectionLeft)
        compose.onNodeWithTag(watchOrderTag(7)).assertIsFocused()
        press(Key.DirectionCenter)

        assertEquals(null, opened)
    }

    @Test
    fun recommendationsShowPostersThenSeeMore() {
        var seeMore = 0
        show(DetailsState.Loaded(recommended), onRecommendations = { seeMore++ })
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionRight)

        compose.onNodeWithTag(detailsTabTag(DetailsSection.RECOMMENDATIONS)).assertIsSelected()
        compose.onNodeWithText("Show 10").assertExists()
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        compose.onNodeWithTag(DETAILS_SEE_MORE_TAG).assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, seeMore)
    }

    @Test
    fun withNoMoreRecommendationsThereIsNoSeeMore() {
        show(DetailsState.Loaded(recommended.copy(moreRecommendations = false)))
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionRight)

        compose.onNodeWithText("Show 10").assertExists()
        compose.onNodeWithTag(DETAILS_SEE_MORE_TAG).assertDoesNotExist()
    }

    @Test
    fun backFromAllTheRecommendationsReturnsToSeeMore() {
        showFromHome(DetailsState.Loaded(recommended))
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        compose.waitForIdle()
        compose.onNodeWithText("All the recommendations").assertExists()

        back()

        compose.onNodeWithTag(DETAILS_SEE_MORE_TAG).assertIsFocused()
    }

    /** Details with its Episodes tab chosen, and focus on the tab. */
    private fun showEpisodes(state: DetailsState) {
        show(state)
        press(Key.DirectionDown)
        press(Key.DirectionRight)
    }

    @Test
    fun theLiftedHeaderSaysWhatTheShowIs() {
        show(
            DetailsState.Loaded(
                details,
                logo = Logo.None,
                ratings = Ratings(aniList = 84),
                progress = WatchProgress(7, 12.minutes, 24.minutes, null),
            ),
        )
        press(Key.DirectionDown)
        press(Key.DirectionDown)

        compose.onNodeWithTag(DETAILS_COMPACT_TITLE_TAG).assertTextEquals("Show 7")
        compose.onNodeWithText("★ 8.4/10 · TV · 2026 · 12 eps").assertExists()
        // The title is already in the row, so there's no line under it.
        compose.onNodeWithTag(DETAILS_HEADER_TITLE_TAG).assertDoesNotExist()
        // Nothing could move focus up to a button there, so it has none.
        compose.onNode(hasText("Resume", substring = true) and hasAnyAncestor(hasTestTag(DETAILS_HEADER_TAG))).assertDoesNotExist()
    }

    // A long title takes the room the header has, rather than half of it.
    @Test
    fun aLongTitleUsesTheHeadersRoom() {
        val name = "Frieren: Beyond Journey's End, the Complete Second Season and Its Specials"
        val long = details.copy(card = card(7).copy(title = card(7).title.copy(english = name)))
        show(DetailsState.Loaded(long, logo = Logo.None))
        press(Key.DirectionDown)
        press(Key.DirectionDown)

        // Everything but the meta: 854 dp across, less about 200 for it.
        val title = compose.onNodeWithTag(DETAILS_COMPACT_TITLE_TAG).getUnclippedBoundsInRoot()
        assertTrue(title.right - title.left > 450.dp)
    }

    @Test
    fun theLiftedHeaderShowsTheLogo() {
        imagesAre(800, 310)
        show(DetailsState.Loaded(details, logo = Logo.Image(LOGO)))
        compose.waitUntil { compose.onAllNodesWithTag(DETAILS_TITLE_TAG).fetchSemanticsNodes().isEmpty() }
        press(Key.DirectionDown)
        press(Key.DirectionDown)

        compose
            .onNodeWithTag(DETAILS_HEADER_LOGO_TAG)
            .assertContentDescriptionEquals("Show 7")
            .assertHeightIsEqualTo(40.dp)
        compose.onNode(hasText("Play") and hasAnyAncestor(hasTestTag(DETAILS_HEADER_TAG))).assertDoesNotExist()
        // A logo can be hard to read small, so the title follows it in words, under the header's row.
        compose.onNodeWithTag(DETAILS_HEADER_TITLE_TAG).assertTextEquals("Show 7").assertTopPositionInRootIsEqualTo(74.dp)
        assertTabsSitUnderTheHeaderTitle()
    }

    /** The lifted tabs make room for the title under the logo, 12 dp below it. */
    private fun assertTabsSitUnderTheHeaderTitle() {
        val title = compose.onNodeWithTag(DETAILS_HEADER_TITLE_TAG).getUnclippedBoundsInRoot()
        compose.onNodeWithTag(DETAILS_OVERVIEW_TAB_TAG).assertTopPositionInRootIsEqualTo(title.bottom + 12.dp)
    }

    // A long title wraps inside the title block's width, rather than running across the screen, and the tabs make room.
    @Test
    fun aLongTitleUnderTheLogoWraps() {
        imagesAre(800, 310)
        val name = "Frieren: Beyond Journey's End, the Complete Second Season and Its Specials"
        val long = details.copy(card = card(7).copy(title = card(7).title.copy(english = name)))
        show(DetailsState.Loaded(long, logo = Logo.Image(LOGO)))
        compose.waitUntil { compose.onAllNodesWithTag(DETAILS_TITLE_TAG).fetchSemanticsNodes().isEmpty() }
        press(Key.DirectionDown)
        press(Key.DirectionDown)

        // Two lines, as tall as the label's two lines: 19.5 dp for the first, 20 for the next.
        val title = compose.onNodeWithTag(DETAILS_HEADER_TITLE_TAG).assertHeightIsEqualTo(39.5.dp).getUnclippedBoundsInRoot()
        assertTrue(title.right - title.left <= 440.dp)
        assertTabsSitUnderTheHeaderTitle()
    }

    // A logo's title line pushes the lifted tabs down, and the list must end on the screen all the same.
    @Test
    fun theLastEpisodeShowsInFull() {
        assertTheLastEpisodeShowsInFull(episodes = 8, last = 8, downs = 7, ranges = false)
    }

    @Test
    fun theLastEpisodeOfARangeShowsInFull() {
        assertTheLastEpisodeShowsInFull(episodes = 22, last = 12, downs = 11, ranges = true)
    }

    /** Down to episode [last] of a show with [episodes], under a logo: its row ends the list's 16 dp above the screen's foot. */
    private fun assertTheLastEpisodeShowsInFull(
        episodes: Int,
        last: Int,
        downs: Int,
        ranges: Boolean,
    ) {
        imagesAre(800, 310)
        val show = details.copy(card = details.card.copy(episodes = episodes))
        val told =
            AniZipEpisodes(
                (1..episodes).map { AniZipEpisode(it, "Title $it", "What happens in $it.", null, AirDate(2006, 10, 4), 23) },
                emptyList(),
            )
        show(DetailsState.Loaded(show, logo = Logo.Image(LOGO), episodes = episodeList(show, told, today)))
        compose.waitUntil { compose.onAllNodesWithTag(DETAILS_TITLE_TAG).fetchSemanticsNodes().isEmpty() }
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        if (ranges) press(Key.DirectionDown)
        press(Key.DirectionDown)
        compose.onNodeWithTag(episodeTag(1)).assertIsFocused()

        repeat(downs) { press(Key.DirectionDown) }
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()

        compose.onNodeWithTag(episodeTag(last)).assertIsFocused()
        val row = compose.onNodeWithTag(episodeTag(last)).getUnclippedBoundsInRoot()
        assertEquals(540f - 16f, row.bottom.value, 0.5f)
    }

    @Test
    fun theTitleIsTheLogoWhenThereIsOne() {
        imagesAre(800, 310)
        show(DetailsState.Loaded(details, logo = Logo.Image(LOGO)))

        compose.waitUntil { compose.onAllNodesWithTag(DETAILS_TITLE_TAG).fetchSemanticsNodes().isEmpty() }
        compose
            .onNodeWithTag(DETAILS_LOGO_TAG)
            .assertContentDescriptionEquals("Show 7")
            .assertHeightIsEqualTo(80.dp)
        assertButtonsSitOverTheTabs()
    }

    // Spirited Away's logo is almost ten times as wide as it is tall, so it's drawn 360 × 37.
    @Test
    fun aWideLogosSpaceIsOnlyAsTallAsItIsDrawn() {
        imagesAre(3600, 370)
        show(DetailsState.Loaded(details, logo = Logo.Image(LOGO)))

        compose.waitUntil { compose.onAllNodesWithTag(DETAILS_TITLE_TAG).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithTag(DETAILS_LOGO_TAG).assertWidthIsEqualTo(360.dp).assertHeightIsEqualTo(37.dp)
        assertTitleGaps(DETAILS_LOGO_TAG)
    }

    // Tensei Kizoku's logo is 0.8:1, so it's drawn 64 × 80.
    @Test
    fun aTallLogoTakesTheFullHeight() {
        imagesAre(600, 750)
        show(DetailsState.Loaded(details, logo = Logo.Image(LOGO)))

        compose.waitUntil { compose.onAllNodesWithTag(DETAILS_TITLE_TAG).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithTag(DETAILS_LOGO_TAG).assertWidthIsEqualTo(64.dp).assertHeightIsEqualTo(80.dp)
        assertTitleGaps(DETAILS_LOGO_TAG)
    }

    @Test
    fun aTitleInWordsHasTheSameGaps() {
        show(DetailsState.Loaded(details, logo = Logo.None))

        assertTitleGaps(DETAILS_TITLE_TAG)
    }

    /** As on the spotlight, the title comes first and its genres and episodes sit 10 dp under it. */
    private fun assertTitleGaps(titleTag: String) {
        val title = compose.onNodeWithTag(titleTag).getUnclippedBoundsInRoot()
        val meta = compose.onNodeWithTag(DETAILS_META_TAG).getUnclippedBoundsInRoot()
        assertEquals(10f, (meta.top - title.bottom).value, 0.01f)
    }

    // :shared picks logos from the sizes the artwork sites report, so the TV app shows any shape it's given.
    @Test
    fun aSquareLogoIsShown() {
        imagesAre(680, 680)
        show(DetailsState.Loaded(details, logo = Logo.Image(LOGO)))

        compose.waitUntil { compose.onAllNodesWithTag(DETAILS_TITLE_TAG).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithTag(DETAILS_LOGO_TAG).assertExists()
    }

    @Test
    fun aSolidLogoIsShown() {
        imagesAre(800, 310, color = Color.DKGRAY)
        show(DetailsState.Loaded(details, logo = Logo.Image(LOGO)))

        compose.waitUntil { compose.onAllNodesWithTag(DETAILS_TITLE_TAG).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithTag(DETAILS_LOGO_TAG).assertExists()
    }

    // A first visit downloads the logo once Details has its art. The title waits unseen for it a moment.
    @Test
    fun aLogoThatLoadsWithinTheWaitIsShown() {
        val ready = CompletableDeferred<Unit>()
        imagesAre(800, 310, ready = ready)
        show(DetailsState.Loaded(details, logo = Logo.Image(LOGO)))

        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithTag(DETAILS_HERO_TAG).assert(hidden)
        ready.complete(Unit)
        compose.waitForIdle()

        compose.onNodeWithTag(DETAILS_LOGO_TAG).assertExists()
        compose.onNodeWithTag(DETAILS_HERO_TAG).assert(!hidden)
    }

    // If it isn't ready in time, the title stays in words for the visit rather than swapping in front of the viewer.
    @Test
    fun aLogoThatIsNotReadyInTimeLeavesTheTitleInWordsForTheVisit() {
        val ready = CompletableDeferred<Unit>()
        imagesAre(800, 310, ready = ready)
        show(DetailsState.Loaded(details, logo = Logo.Image(LOGO)))

        compose.mainClock.advanceTimeBy(1_600)
        compose.onNodeWithTag(DETAILS_TITLE_TAG).assertTextEquals("Show 7")
        compose.onNodeWithTag(DETAILS_HERO_TAG).assert(!hidden)
        ready.complete(Unit)
        compose.waitForIdle()

        compose.onNodeWithTag(DETAILS_LOGO_TAG).assertDoesNotExist()
        compose.onNodeWithTag(DETAILS_TITLE_TAG).assertTextEquals("Show 7")
    }

    @Test
    fun theTitleIsInWordsWhileTheLogoLoads() {
        imagesNeverArrive()
        show(DetailsState.Loaded(details, logo = Logo.Image(LOGO)))

        compose.onNodeWithTag(DETAILS_TITLE_TAG).assertTextEquals("Show 7").assertIsDisplayed()
    }

    @Test
    fun theTitleIsInWordsWhileTheArtIsFound() {
        show(DetailsState.Loaded(details, logo = Logo.Loading))

        compose.onNodeWithTag(DETAILS_TITLE_TAG).assertTextEquals("Show 7")
        compose.onNodeWithTag(DETAILS_LOGO_TAG).assertDoesNotExist()
    }

    @Test
    fun withoutALogoTheTitleIsInWords() {
        show(DetailsState.Loaded(details, logo = Logo.None))

        compose.onNodeWithTag(DETAILS_TITLE_TAG).assertTextEquals("Show 7")
        compose.onNodeWithTag(DETAILS_LOGO_TAG).assertDoesNotExist()
    }

    private fun imagesAre(
        width: Int,
        height: Int,
        color: Int = Color.TRANSPARENT,
        ready: Deferred<Unit>? = null,
    ) = fakeImages(compose.activity, width, height, color, ready)

    private fun imagesNeverArrive() = fakeImagesNeverArrive(compose.activity)

    @After
    fun forgetImages() = forgetFakeImages()

    @Test
    fun loadingShowsPlaceholdersInsteadOfText() {
        show(DetailsState.Loading)

        compose.onNodeWithTag(DETAILS_LOADING_TAG).assertExists()
        compose.onNodeWithText("Show 7").assertDoesNotExist()
    }

    @Test
    fun aFailedLoadSaysSo() {
        show(DetailsState.Failed())

        compose.onNodeWithText("Couldn't load this anime.").assertExists()
        compose.onNodeWithText("Tries again by itself every 30 s.").assertDoesNotExist()
    }

    @Test
    fun aFailedLoadCanBeTriedAgain() {
        var retried = 0
        compose.setContent { NeoTheme { DetailsScreen(DetailsState.Failed(), onRetry = { retried++ }) } }

        compose.onNodeWithText("Try again").assertIsFocused()
        press(Key.DirectionCenter)

        assertEquals(1, retried)
    }

    @Test
    fun offlineItSaysThereIsNoConnectionAndTriesAgainWhileShown() {
        val inView = mutableListOf<Boolean>()
        var failed by mutableStateOf<DetailsState>(DetailsState.Failed(offline = true))
        compose.setContent { NeoTheme { DetailsScreen(failed, onFailedInView = { inView += it }) } }

        compose.onNodeWithText("No internet connection, so this anime couldn’t load.").assertExists()
        compose.onNodeWithText("Tries again by itself every 30 s.").assertExists()
        compose.runOnIdle { assertEquals(listOf(true), inView) }
        failed = DetailsState.Loading
        compose.runOnIdle { assertEquals(listOf(true, false), inView) }
    }

    private companion object {
        const val LOGO = "https://logos.test/logo.png"

        // Built from details, which comes later in this object.
        val franchise
            get() =
                details.copy(
                    related =
                        listOf(
                            RelatedAnime(card(8).copy(seasonYear = 2025), Relation.PREQUEL),
                            RelatedAnime(card(9).copy(format = "MOVIE"), Relation.SIDE_STORY),
                        ),
                )

        // Every tab, so the Recommendations tab sits up and to the right of the synopsis, as on the TV.
        val everything
            get() = franchise.copy(recommendations = listOf(card(10), card(11)), moreRecommendations = true)

        val recommended
            get() = details.copy(recommendations = listOf(card(10), card(11)), moreRecommendations = true)

        val deathNote =
            AniZipEpisodes(
                listOf(AniZipEpisode(1, "Rebirth", "A notebook falls from the sky.", null, AirDate(2006, 10, 4), 23)),
                emptyList(),
            )

        val details =
            AnimeDetails(
                card = card(7).copy(averageScore = 85, season = AnimeSeason.FALL),
                description =
                    "Maomao returns to the <i>pleasure district</i>.\n<br><br>\nOne day, she senses an anomaly." +
                        "<br><br><i>Note: Streamed early.</i><br><br>(Source: Crunchyroll)",
                status = "RELEASING",
                episodeMinutes = 24,
                genres = listOf("Drama", "Mystery"),
                studios = listOf("OLM"),
                nextEpisode = null,
            )
    }

    @Test
    fun signedOutThereIsNoListButton() {
        show(DetailsState.Loaded(details, episodes = episodeList(details, deathNote, today)))

        compose.onNodeWithTag(LIST_BUTTON_TAG).assertDoesNotExist()
    }

    @Test
    fun theListPanelOpensOnTheShowsStatusAndOffersToRemoveIt() {
        val loaded = DetailsState.Loaded(details, episodes = episodeList(details, deathNote, today))
        compose.setContent { NeoTheme { DetailsScreen(loaded, list = ListButtonState.Shown(ListStatus.PAUSED, 37)) } }
        compose.onNodeWithTag(LIST_BUTTON_TAG).assert(hasText("Paused"))

        press(Key.DirectionRight)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)

        compose.onNodeWithTag(listStatusTag(ListStatus.PAUSED)).assertIsFocused()
        compose.onNodeWithTag(listStatusTag(ListStatus.COMPLETED)).assert(hasText("Marks all 37 episodes watched"))
        compose.onNodeWithTag(LIST_REMOVE_TAG).assertIsDisplayed()
    }

    // One with no episodes out yet can still be planned: focus starts on the tabs, and Up finds the button.
    @Test
    fun aShowNotOnTheListCanBeAddedBeforeItsEpisodesAreOut() {
        val unaired = details.copy(card = details.card.copy(episodes = null), nextEpisode = null)
        val changes = mutableListOf<ListStatus?>()
        compose.setContent {
            NeoTheme {
                DetailsScreen(DetailsState.Loaded(unaired), list = ListButtonState.Shown(null, null), onListChange = { changes += it })
            }
        }
        compose.onNodeWithTag(DETAILS_MAIN_BUTTON_TAG).assertDoesNotExist()
        compose.onNodeWithTag(LIST_BUTTON_TAG).assert(hasText("Add to list"))

        press(Key.DirectionUp)
        press(Key.DirectionCenter)
        compose.onNodeWithTag(LIST_REMOVE_TAG).assertDoesNotExist()
        press(Key.DirectionDown)
        press(Key.DirectionCenter)

        assertEquals(listOf<ListStatus?>(ListStatus.PLANNING), changes)
    }

    @Test
    fun backClosesTheListPanelWithNothingChanged() {
        var changed = false
        compose.setContent {
            NeoTheme {
                DetailsScreen(DetailsState.Loaded(details), list = ListButtonState.Shown(ListStatus.WATCHING, 37), onListChange = {
                    changed =
                        true
                })
            }
        }
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)

        back()

        compose.onNodeWithTag(LIST_PANEL_TAG).assertDoesNotExist()
        compose.onNodeWithTag(LIST_BUTTON_TAG).assertIsFocused()
        assertFalse(changed)
    }

    // The actions can run past the hero, as in the design, so a long Resume doesn't squeeze the list button.
    @Test
    fun theListButtonKeepsItsWidthBesideALongResume() {
        val progress = WatchProgress(21, 1.minutes, 25.minutes, null)
        val loaded = DetailsState.Loaded(details, episodes = episodeList(details, deathNote, today), progress = progress)
        compose.setContent { NeoTheme { DetailsScreen(loaded, list = ListButtonState.Shown(ListStatus.WATCHING, 37)) } }

        val width = compose.onNodeWithTag(LIST_BUTTON_TAG).getUnclippedBoundsInRoot().let { it.right - it.left }
        assertTrue("$width", width > 100.dp)
    }

    private fun showMarks(
        aniList: AniListWatched?,
        onMark: (Int, Boolean) -> Unit = { _, _ -> },
    ) {
        val loaded = DetailsState.Loaded(details, episodes = episodeList(details, deathNote, today), aniList = aniList)
        compose.setContent { NeoTheme { DetailsScreen(loaded, onMark = onMark) } }
        // Episodes goes to the first one.
        toTheEpisodes()
    }

    // ADR 0052: signed in, the marks come from AniList's progress, and a hint says how to change them.
    @Test
    fun signedInTheEpisodesUpToAniListsProgressAreWatched() {
        showMarks(AniListWatched(userId = 1, progress = 2))

        compose.onNodeWithTag(episodeTag(2)).assert(hasText("Watched"))
        compose.onNodeWithTag(episodeTag(3)).assert(!hasText("Watched"))
        compose.onNodeWithText("to mark watched").assertExists()
    }

    @Test
    fun signedOutThereIsNoHintOrMenu() {
        showMarks(aniList = null)

        press(Key.Menu)

        compose.onNodeWithText("to mark watched").assertDoesNotExist()
        compose.onNodeWithTag(EPISODE_MENU_TAG).assertDoesNotExist()
    }

    @Test
    fun anUnwatchedEpisodesMenuMarksItWatchedUpToThere() {
        val marked = mutableListOf<Pair<Int, Boolean>>()
        showMarks(AniListWatched(userId = 1, progress = 0)) { episode, watched -> marked += episode to watched }

        press(Key.Menu)
        compose.onNodeWithTag(MARK_WATCHED_TAG).assertIsFocused().assert(hasText("AniList moves to episode 1"))
        press(Key.DirectionCenter)

        assertEquals(listOf(1 to true), marked)
        compose.onNodeWithTag(EPISODE_MENU_TAG).assertDoesNotExist()
        compose.onNodeWithTag(episodeTag(1)).assertIsFocused()
    }

    @Test
    fun aWatchedEpisodesMenuMarksItUnwatched() {
        val marked = mutableListOf<Pair<Int, Boolean>>()
        showMarks(AniListWatched(userId = 1, progress = 3)) { episode, watched -> marked += episode to watched }

        // Focus lands on the first episode, watched.
        press(Key.Menu)
        compose.onNodeWithTag(MARK_UNWATCHED_TAG).assertIsFocused().assert(hasText("AniList goes back to none watched"))
        press(Key.DirectionCenter)

        assertEquals(listOf(1 to false), marked)
    }

    // Letting go of the OK held to open the menu doesn't pick the row it opens on.
    @Test
    fun holdingOkOpensTheMenuWithoutMarkingAnything() {
        val marked = mutableListOf<Pair<Int, Boolean>>()
        showMarks(AniListWatched(userId = 1, progress = 0)) { episode, watched -> marked += episode to watched }

        compose.onRoot().performKeyInput {
            keyDown(Key.DirectionCenter)
            advanceEventTime(1_500)
            keyUp(Key.DirectionCenter)
        }

        compose.onNodeWithTag(MARK_WATCHED_TAG).assertIsFocused()
        assertEquals(emptyList<Pair<Int, Boolean>>(), marked)
        // The page stays lifted under the menu, so the row it opened beside stays put.
        compose.onNodeWithTag(detailsTabTag(DetailsSection.EPISODES)).assertTopPositionInRootIsEqualTo(76.dp)
        press(Key.DirectionCenter)
        assertEquals(listOf(1 to true), marked)
    }

    @Test
    fun backClosesTheEpisodeMenuWithNothingMarked() {
        val marked = mutableListOf<Pair<Int, Boolean>>()
        showMarks(AniListWatched(userId = 1, progress = 0)) { episode, watched -> marked += episode to watched }

        press(Key.Menu)
        back()

        compose.onNodeWithTag(EPISODE_MENU_TAG).assertDoesNotExist()
        compose.onNodeWithTag(episodeTag(1)).assertIsFocused()
        assertEquals(emptyList<Pair<Int, Boolean>>(), marked)
    }
}
