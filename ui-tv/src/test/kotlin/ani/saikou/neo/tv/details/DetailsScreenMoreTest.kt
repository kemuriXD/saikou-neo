package ani.saikou.neo.tv.details

import android.graphics.Color
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertLeftPositionInRootIsEqualTo
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertTopPositionInRootIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.tv.material3.Text
import ani.saikou.neo.shared.account.ListButtonState
import ani.saikou.neo.shared.account.ListStatus
import ani.saikou.neo.shared.catalogue.AirDate
import ani.saikou.neo.shared.catalogue.AniZipEpisode
import ani.saikou.neo.shared.catalogue.AniZipEpisodes
import ani.saikou.neo.shared.catalogue.AnimeTitle
import ani.saikou.neo.shared.catalogue.NextEpisode
import ani.saikou.neo.shared.details.AniListWatched
import ani.saikou.neo.shared.details.DetailsSection
import ani.saikou.neo.shared.details.DetailsState
import ani.saikou.neo.shared.details.episodeList
import ani.saikou.neo.shared.home.Logo
import ani.saikou.neo.shared.home.WatchProgress
import ani.saikou.neo.shared.library.EditDraft
import ani.saikou.neo.shared.library.LibraryShow
import ani.saikou.neo.shared.library.ScoreFormat
import ani.saikou.neo.tv.home.card
import ani.saikou.neo.tv.home.loaded
import ani.saikou.neo.tv.library.EDIT_SCORE_TAG
import ani.saikou.neo.tv.theme.Look
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.LIST_BUTTON_TAG
import ani.saikou.neo.tv.ui.LIST_MORE_TAG
import ani.saikou.neo.tv.ui.LIST_PANEL_TAG
import ani.saikou.neo.tv.ui.LIST_SCORE_TAG
import ani.saikou.neo.tv.ui.listStatusTag
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.time.Duration.Companion.minutes

/** Recreation, recommendations, the watch order, the lifted header and title, loading and the list button. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DetailsScreenMoreTest : DetailsScreenTestBase() {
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

        compose.onNodeWithTag(DETAILS_POSTER_ROW_TAG).assertLeftPositionInRootIsEqualTo(96.dp)
        compose.onNodeWithTag(detailsPosterTag(10)).assertLeftPositionInRootIsEqualTo(112.dp)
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
        compose.onNodeWithTag(detailsTabTag(DetailsSection.WATCH_ORDER)).assertIsSelected().assertTopPositionInRootIsEqualTo(84.dp)
    }

    // Down in a section, Back brings the page back to the top before it leaves Details.
    @Test
    fun backOnALiftedPageGoesToTheTopFirst() {
        showFromHome(DetailsState.Loaded(details))
        press(Key.DirectionDown)
        press(Key.DirectionDown)

        back()
        compose.onNodeWithTag(DETAILS_MAIN_BUTTON_TAG).assertIsFocused()
        compose.onNodeWithTag(DETAILS_OVERVIEW_TAB_TAG).assertTopPositionInRootIsEqualTo(318.dp)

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
        compose.onNodeWithTag(detailsTabTag(DetailsSection.WATCH_ORDER)).assertIsSelected().assertTopPositionInRootIsEqualTo(318.dp)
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
    fun watchOrderListsTheSeriesInReleaseOrderAndSaysWhereYouAre() {
        showWatchOrder(DetailsState.Loaded(franchise))

        compose.onNodeWithTag(detailsTabTag(DetailsSection.WATCH_ORDER)).assertIsSelected()
        compose.onNodeWithText("3 entries, in release order").assertExists()
        // The prequel came out in 2025, before this show and its film in 2026.
        val left = { id: Int -> compose.onNodeWithTag(watchOrderTag(id)).getUnclippedBoundsInRoot().left }
        assertTrue(left(8) < left(7))
        assertTrue(left(7) < left(9))
        compose.onNodeWithText("You’re here").assertExists()
        // The others say how they're related to this show while it isn't known which are watched.
        compose.onNodeWithText("Prequel").assertExists()
        compose.onNodeWithText("Side story").assertExists()
    }

    @Test
    fun signedInTheStepsSayWhichAreWatched() {
        showWatchOrder(DetailsState.Loaded(franchise, seriesWatched = setOf(8)))

        compose.onNodeWithText("Watched").assertExists()
        compose.onNodeWithText("You’re here").assertExists()
        compose.onNodeWithText("Not watched").assertExists()
    }

    // A long title wraps to two lines, and every step's card is the same height, so the row stays level.
    @Test
    fun aLongTitleLeavesThePostersLevel() {
        val long = card(9).copy(title = AnimeTitle(null, "Show 9: The Movie of the Long Title That Goes On", null), format = "MOVIE")
        showWatchOrder(
            DetailsState.Loaded(
                franchise.copy(related = franchise.related.map { if (it.card.id == 9) it.copy(card = long) else it }),
            ),
        )

        val top = { id: Int -> compose.onNodeWithTag(watchOrderTag(id)).getUnclippedBoundsInRoot().top }
        assertEquals(top(8), top(9))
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

    @Test
    fun theLiftedHeaderNamesTheShow() {
        show(DetailsState.Loaded(details, logo = Logo.None))
        press(Key.DirectionDown)

        compose.onNodeWithTag(DETAILS_COMPACT_TITLE_TAG).assertTextEquals("Show 7")
    }

    // A long title takes the room the header has, rather than half of it.
    @Test
    fun aLongTitleUsesTheHeadersRoom() {
        val name = "Frieren: Beyond Journey’s End, the Complete Second Season and Its Specials"
        val long = details.copy(card = card(7).copy(title = card(7).title.copy(english = name)))
        show(DetailsState.Loaded(long, logo = Logo.None))
        press(Key.DirectionDown)
        press(Key.DirectionDown)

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
            .assertHeightIsEqualTo(46.dp)
    }

    @Test
    fun withTitleArtworkOffTheLiftedHeaderIsInWords() {
        imagesAre(800, 310)
        compose.setContent { NeoTheme(Look(titleArtwork = false)) { DetailsScreen(DetailsState.Loaded(details, logo = Logo.Image(LOGO))) } }
        compose.waitForIdle()
        press(Key.DirectionDown)
        press(Key.DirectionDown)

        compose.onNodeWithTag(DETAILS_HEADER_LOGO_TAG).assertDoesNotExist()
        compose.onNodeWithTag(DETAILS_COMPACT_TITLE_TAG).assertTextEquals("Show 7")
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

    /** Down to episode [last] of a show with [episodes], under a logo: all of its row is on the screen, with room under it. */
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
        assertTrue("The row ends at ${row.bottom}", row.bottom <= 528.5.dp)
        assertEquals(72f, (row.bottom - row.top).value, 0.5f)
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

    /** As on the spotlight, the title comes first and its genres and episodes sit 12 dp under it. */
    private fun assertTitleGaps(titleTag: String) {
        val title = compose.onNodeWithTag(titleTag).getUnclippedBoundsInRoot()
        val meta = compose.onNodeWithTag(DETAILS_META_TAG).getUnclippedBoundsInRoot()
        assertEquals(12f, (meta.top - title.bottom).value, 0.01f)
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

    @Test
    fun loadingShowsPlaceholdersInsteadOfText() {
        show(DetailsState.Loading)

        compose.onNodeWithTag(DETAILS_LOADING_TAG).assertExists()
        compose.onNodeWithText("Show 7").assertDoesNotExist()
    }

    @Test
    fun aFailedLoadSaysSo() {
        show(DetailsState.Failed())

        compose.onNodeWithText("This show didn’t load").assertExists()
        compose.onNodeWithText("Trying again in 30 seconds").assertDoesNotExist()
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

        compose.onNodeWithText("This TV has no internet connection.").assertExists()
        compose.onNodeWithText("Trying again in 30 seconds").assertExists()
        compose.runOnIdle { assertEquals(listOf(true), inView) }
        failed = DetailsState.Loading
        compose.runOnIdle { assertEquals(listOf(true, false), inView) }
    }

    @Test
    fun signedOutThereIsNoListButton() {
        show(DetailsState.Loaded(details, episodes = episodeList(details, deathNote, today)))

        compose.onNodeWithTag(LIST_BUTTON_TAG).assertDoesNotExist()
    }

    @Test
    fun theListPanelOpensOnTheShowsStatus() {
        val loaded = DetailsState.Loaded(details, episodes = episodeList(details, deathNote, today))
        compose.setContent { NeoTheme { DetailsScreen(loaded, list = ListButtonState.Shown(ListStatus.PAUSED, 37)) } }
        compose.onNodeWithTag(LIST_BUTTON_TAG).assert(hasContentDescription("Paused"))

        press(Key.DirectionRight)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)

        compose.onNodeWithTag(listStatusTag(ListStatus.PAUSED)).assertIsFocused()
        compose.onNodeWithText("Saves to AniList").assertExists()
    }

    // One with no episodes out yet can still be planned: focus starts on the list button, as nothing plays.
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

        compose.onNodeWithTag(LIST_BUTTON_TAG).assertIsFocused()
        press(Key.DirectionCenter)
        compose.onNodeWithTag(LIST_SCORE_TAG).assertDoesNotExist()
        press(Key.DirectionDown)
        press(Key.DirectionCenter)

        assertEquals(listOf<ListStatus?>(ListStatus.PLANNING), changes)
    }

    // Eight rows and a line only just fit, and More options is the last of them.
    @Test
    fun everyRowOfTheListPanelFitsOnTheScreen() {
        val show = LibraryShow(7, details.card.title, null, ListStatus.WATCHING, 3, 8.0, 12, true, null, null, null)
        val watching = EditDraft(show, ScoreFormat.POINT_10)
        compose.setContent {
            NeoTheme {
                DetailsScreen(
                    DetailsState.Loaded(details),
                    list = ListButtonState.Shown(ListStatus.WATCHING, 37, watching),
                    malConnected = true,
                )
            }
        }
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)

        val last = compose.onNodeWithTag(LIST_MORE_TAG)
        // Cut off at the foot, less of it would show than there is.
        assertEquals(
            last.getUnclippedBoundsInRoot().height.value,
            last.fetchSemanticsNode().boundsInRoot.height /
                last
                    .fetchSemanticsNode()
                    .layoutInfo.density.density,
            0.6f,
        )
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

    // Beside the main button it's only its icon, and a long Resume doesn't squeeze it.
    @Test
    fun theListButtonKeepsItsWidthBesideALongResume() {
        val progress = WatchProgress(21, 1.minutes, 25.minutes, null)
        val loaded = DetailsState.Loaded(details, episodes = episodeList(details, deathNote, today), progress = progress)
        compose.setContent { NeoTheme { DetailsScreen(loaded, list = ListButtonState.Shown(ListStatus.WATCHING, 37)) } }

        compose.onNodeWithTag(LIST_BUTTON_TAG).assertWidthIsEqualTo(44.dp)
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

        compose.onNodeWithTag(episodeTag(2)).assert(hasText("Watched", substring = true))
        compose.onNodeWithTag(episodeTag(3)).assert(!hasText("Watched", substring = true))
        compose.onNodeWithText("for more").assertExists()
    }

    @Test
    fun signedOutTheMenuPlaysButMarksNothing() {
        showMarks(aniList = null)

        press(Key.Menu)

        compose.onNodeWithTag(EPISODE_PLAY_TAG).assertIsFocused()
        compose.onNodeWithTag(EPISODE_SERVER_TAG).assertExists()
        compose.onNodeWithTag(MARK_WATCHED_TAG).assertDoesNotExist()
        compose.onNodeWithTag(EPISODE_RESET_TAG).assertDoesNotExist()
    }

    /** Details signed in with [progress] on AniList, with its episode menu's calls in [calls]. */
    private fun showMenu(
        calls: MutableList<String>,
        progress: WatchProgress? = null,
        aniList: Int = 0,
    ) {
        val loaded =
            DetailsState.Loaded(
                details,
                episodes = episodeList(details, deathNote, today),
                progress = progress,
                aniList = AniListWatched(1, aniList),
            )
        compose.setContent {
            NeoTheme {
                DetailsScreen(
                    loaded,
                    streams = { episode, _, _ -> Text("Servers for $episode") },
                    onPlayEpisode = { calls += "play $it" },
                    onReset = { calls += "reset $it" },
                )
            }
        }
        toTheEpisodes()
        press(Key.Menu)
    }

    @Test
    fun theMenuPlaysItsEpisodeAndGivesFocusBack() {
        val calls = mutableListOf<String>()
        showMenu(calls)

        press(Key.DirectionCenter)

        assertEquals(listOf("play 1"), calls)
        compose.onNodeWithTag(EPISODE_MENU_TAG).assertDoesNotExist()
    }

    @Test
    fun theMenuOpensTheEpisodesServers() {
        showMenu(mutableListOf())

        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        compose.waitForIdle()

        compose.onNodeWithText("Servers for 1").assertExists()
        back()
        compose.onNodeWithTag(episodeTag(1)).assertIsFocused()
    }

    @Test
    fun theMenuForgetsAnEpisodesPlace() {
        val calls = mutableListOf<String>()
        showMenu(calls, WatchProgress(1, 12.minutes, 24.minutes, null))

        repeat(3) { press(Key.DirectionDown) }
        compose.onNodeWithTag(EPISODE_RESET_TAG).assertIsFocused()
        press(Key.DirectionCenter)

        assertEquals(listOf("reset 1"), calls)
        compose.onNodeWithTag(episodeTag(1)).assertIsFocused()
    }

    @Test
    fun anEpisodePastTheNextIsMarkedUpToThere() {
        showMenu(mutableListOf())
        compose.onNodeWithTag(MARK_WATCHED_TAG).assert(hasText("Mark watched"))
        back()
        press(Key.DirectionDown)
        press(Key.Menu)

        compose.onNodeWithTag(MARK_WATCHED_TAG).assert(hasText("Mark watched up to here"))
    }

    // OK on the score opens the edit panel on it, and Back comes back to the row it was opened from.
    @Test
    fun theScoreOpensInTheEditPanel() {
        val show = LibraryShow(7, details.card.title, null, ListStatus.WATCHING, 3, 8.0, 12, true, null, null, null)
        val list = ListButtonState.Shown(ListStatus.WATCHING, 12, EditDraft(show, ScoreFormat.POINT_10))
        val saved = mutableListOf<Double>()
        compose.setContent {
            NeoTheme { DetailsScreen(DetailsState.Loaded(details), list = list, onListSave = { saved += it.score }, malConnected = true) }
        }
        repeat(2) { press(Key.DirectionRight) }
        press(Key.DirectionCenter)
        compose.onNodeWithText("Saves to AniList and MyAnimeList").assertExists()
        compose.onNodeWithTag(LIST_SCORE_TAG).assert(hasText("8"))

        repeat(6) { press(Key.DirectionDown) }
        compose.onNodeWithTag(LIST_SCORE_TAG).assertIsFocused()
        press(Key.DirectionCenter)
        compose.waitForIdle()
        compose.onNodeWithTag(EDIT_SCORE_TAG).assertIsFocused()

        back()
        compose.onNodeWithTag(LIST_SCORE_TAG).assertIsFocused()
        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        back()

        assertEquals(listOf(9.0), saved)
        compose.onNodeWithTag(LIST_SCORE_TAG).assertIsFocused()
    }

    @Test
    fun whatTheStudioMadeIsUnderTheRecommendations() {
        var asked = 0
        val state = DetailsState.Loaded(recommended, fromStudio = listOf(card(20), card(21)))
        compose.setContent { NeoTheme { DetailsScreen(state, onRecommendationsShown = { asked++ }) } }
        assertEquals(0, asked)
        press(Key.DirectionDown)
        repeat(2) { press(Key.DirectionRight) }
        assertEquals(1, asked)
        compose.onNodeWithText("People who liked this also watched").assertExists()
        compose.onNodeWithText("From the same studio").assertExists()

        repeat(2) { press(Key.DirectionDown) }
        compose.waitForIdle()

        compose.onNode(isFocused() and hasAnyAncestor(hasTestTag(DETAILS_STUDIO_ROW_TAG))).assertIsDisplayed()
        press(Key.DirectionUp)
        compose.onNodeWithTag(detailsPosterTag(10)).assertIsFocused()
    }

    // A show that hasn't started opens on when it does, with adding it to the list as the main button.
    @Test
    fun aShowThatHasntStartedCountsDown() {
        val airs = System.currentTimeMillis() / 1000 + 4 * 3600 + 39 * 60 + 30
        val soon = details.copy(status = "NOT_YET_RELEASED", nextEpisode = NextEpisode(1, airs))
        compose.setContent {
            NeoTheme { DetailsScreen(DetailsState.Loaded(soon), list = ListButtonState.Shown(null, 12)) }
        }

        compose.onNodeWithTag(DETAILS_MAIN_BUTTON_TAG).assertDoesNotExist()
        compose.onNodeWithTag(LIST_BUTTON_TAG).assertIsFocused()
        compose.onNodeWithTag(detailsTabTag(DetailsSection.EPISODES)).assertIsSelected()
        compose.onNodeWithTag(DETAILS_COUNTDOWN_TAG).assert(hasText("4 h 40 min") and hasText("Until episode 1"))
    }

    // AniList often knows how many episodes a show will have long before it knows when they air.
    @Test
    fun aShowThatIsntOutDoesntOfferToPlayWithoutAnAirDate() {
        val later = details.copy(status = "NOT_YET_RELEASED", nextEpisode = null)
        compose.setContent {
            NeoTheme { DetailsScreen(DetailsState.Loaded(later), list = ListButtonState.Shown(null, 12)) }
        }

        compose.onNodeWithTag(DETAILS_MAIN_BUTTON_TAG).assertDoesNotExist()
        compose.onNodeWithTag(LIST_BUTTON_TAG).assertIsFocused().assert(hasText("Add to list"))
    }

    @Test
    fun anUnwatchedEpisodesMenuMarksItWatchedUpToThere() {
        val marked = mutableListOf<Pair<Int, Boolean>>()
        showMarks(AniListWatched(userId = 1, progress = 0)) { episode, watched -> marked += episode to watched }

        press(Key.Menu)
        repeat(2) { press(Key.DirectionDown) }
        compose.onNodeWithTag(MARK_WATCHED_TAG).assertIsFocused()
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
        repeat(2) { press(Key.DirectionDown) }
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

        compose.onNodeWithTag(EPISODE_PLAY_TAG).assertIsFocused()
        assertEquals(emptyList<Pair<Int, Boolean>>(), marked)
        // The page stays lifted under the menu, so the row it opened beside stays put.
        compose.onNodeWithTag(detailsTabTag(DetailsSection.EPISODES)).assertTopPositionInRootIsEqualTo(84.dp)
        repeat(2) { press(Key.DirectionDown) }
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
