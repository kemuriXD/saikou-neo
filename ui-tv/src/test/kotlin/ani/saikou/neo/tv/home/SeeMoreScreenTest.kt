package ani.saikou.neo.tv.home

import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertLeftPositionInRootIsEqualTo
import androidx.compose.ui.test.assertTopPositionInRootIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import ani.saikou.neo.shared.catalogue.AnimeCard
import ani.saikou.neo.shared.catalogue.LoadProblem
import ani.saikou.neo.shared.home.HomeRow
import ani.saikou.neo.shared.home.Logo
import ani.saikou.neo.shared.home.More
import ani.saikou.neo.shared.home.RestedShow
import ani.saikou.neo.shared.home.SeeMoreState
import ani.saikou.neo.shared.home.WatchProgress
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.Pulsing
import ani.saikou.neo.tv.ui.fakeImages
import ani.saikou.neo.tv.ui.fakeImagesNeverArrive
import ani.saikou.neo.tv.ui.forgetFakeImages
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class SeeMoreScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    // Six rows of four, with more to come.
    private val ready = SeeMoreState(List(24) { card(it) }, More.Ready)

    private val opened = mutableListOf<Int>()
    private var loadMoreCalls = 0
    private var retries = 0
    private val rested = mutableListOf<AnimeCard?>()

    private fun show(state: SeeMoreState = ready) {
        compose.setContent {
            NeoTheme {
                SeeMoreScreen(
                    row = HomeRow.TRENDING,
                    state = state,
                    onOpen = { opened += it },
                    onLoadMore = { loadMoreCalls++ },
                    onRetry = { retries++ },
                    onRest = { rested += it },
                )
            }
        }
    }

    // A show's recommendations name the show under the heading.
    @Test
    fun aListForAShowNamesTheShowUnderItsHeading() {
        compose.setContent {
            NeoTheme {
                SeeMoreScreen(title = "Recommendations", state = ready, onOpen = {}, onLoadMore = {}, onRetry = {}, eyebrow = "Death Note")
            }
        }

        compose.onNodeWithText("Death Note").assertTopPositionInRootIsEqualTo(76.dp)
        compose.onNodeWithText("Recommendations").assertTopPositionInRootIsEqualTo(40.dp)
    }

    @Test
    fun focusSaysWhichPosterItIsOn() {
        show()

        compose.onNodeWithTag(posterTag(0)).assertIsFocused()
        press(Key.DirectionRight)

        assertEquals(ready.items.take(2), rested)
    }

    // So Details opens with the logo already loaded.
    @Test
    fun theLogoOfThePosterFocusRestsOnStartsLoading() {
        val asked = fakeImages(compose.activity, 800, 310)

        show(ready.copy(rested = RestedShow(card(0), Logo.Image("https://logos.test/rested.png"))))

        compose.waitUntil { "https://logos.test/rested.png" in asked }
    }

    @After
    fun forgetImages() = forgetFakeImages()

    private fun press(
        key: Key,
        times: Int = 1,
    ) = repeat(times) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    @Test
    fun showsTheRowsTitleOverFourPostersARow() {
        show()

        compose.onNodeWithText("Trending now").assertLeftPositionInRootIsEqualTo(112.dp).assertTopPositionInRootIsEqualTo(40.dp)
        compose
            .onNodeWithTag(posterTag(0))
            .assertLeftPositionInRootIsEqualTo(112.dp)
            .assertTopPositionInRootIsEqualTo(104.dp)
            .assertWidthIsEqualTo(126.dp)
            .assertHeightIsEqualTo(189.dp)
        compose.onNodeWithTag(posterTag(3)).assertLeftPositionInRootIsEqualTo(544.dp)
        compose.onNodeWithTag(posterTag(4)).assertLeftPositionInRootIsEqualTo(112.dp).assertTopPositionInRootIsEqualTo(358.dp)
    }

    // Beside the posters, the show focus rests on.
    @Test
    fun thePanelIsAboutTheShowFocusRestsOn() {
        val shown = card(2).copy(genres = listOf("Mystery", "Drama"), description = "Someone fell ill.")
        show(ready.copy(rested = RestedShow(shown, Logo.None)))

        compose.onNodeWithTag(FOCUSED_PANEL_TAG).assertLeftPositionInRootIsEqualTo(704.dp).assertTopPositionInRootIsEqualTo(104.dp)
        listOf("Show 2", "Mystery · Drama", "Someone fell ill.").forEach {
            compose.onNode(hasText(it) and hasAnyAncestor(hasTestTag(FOCUSED_PANEL_TAG)), useUnmergedTree = true).assertExists()
        }
    }

    @Test
    fun startsOnTheFirstShow() {
        show()

        compose.onNodeWithTag(posterTag(0)).assertIsFocused()
    }

    @Test
    fun selectingAShowOpensIt() {
        show()

        press(Key.DirectionRight)
        press(Key.DirectionCenter)

        assertEquals(listOf(1), opened)
    }

    @Test
    fun theFocusedRowRestsUnderTheTitle() {
        show()

        press(Key.DirectionDown)

        compose.onNodeWithTag(posterTag(4)).assertIsFocused().assertTopPositionInRootIsEqualTo(104.dp)
    }

    @Test
    fun nearingTheEndLoadsMore() {
        show()

        press(Key.DirectionDown, times = 3)
        assertEquals(0, loadMoreCalls)

        // The fifth of six rows is within two rows of the end.
        press(Key.DirectionDown)
        assertEquals(1, loadMoreCalls)
    }

    @Test
    fun whileLoadingThePostersAreSkeletons() {
        show(SeeMoreState())

        compose.onNodeWithText("Trending now").assertExists()
        compose.onAllNodesWithTag(POSTER_SKELETON_TAG).assertCountEquals(8)
    }

    @Test
    fun aFailedFirstPageOffersTryAgain() {
        show(SeeMoreState(emptyList(), More.Failed, problem = LoadProblem.NO_NETWORK))

        compose.onNodeWithText("Couldn’t load these shows").assertExists()
        compose.onNodeWithText("No internet connection. Check the TV’s Wi-Fi or cable, then try again.").assertExists()
        compose.onNodeWithText("Try again").assertIsFocused()
        press(Key.DirectionCenter)

        assertEquals(1, retries)
    }

    @Test
    fun beingRateLimitedSaysToWait() {
        show(SeeMoreState(emptyList(), More.Failed, problem = LoadProblem.RATE_LIMITED))

        compose.onNodeWithText("AniList has had a lot of requests from this TV. Wait a minute, then try again.").assertExists()
    }

    @Test
    fun aFailedLaterPageOffersTryAgainAfterTheLastShow() {
        show(SeeMoreState(List(10) { card(it) }, More.Failed, problem = LoadProblem.OTHER))

        press(Key.DirectionDown, times = 2)
        press(Key.DirectionRight, times = 2)
        compose.onNodeWithText("Couldn’t load more").assertExists()
        compose.onNodeWithText("Try again").assertIsFocused()
        press(Key.DirectionCenter)

        assertEquals(1, retries)
    }

    @Test
    fun focusComesBackToTheSameShowAfterRecreation() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            NeoTheme { SeeMoreScreen(HomeRow.TRENDING, ready, onOpen = {}, onLoadMore = {}, onRetry = {}) }
        }

        press(Key.DirectionDown)
        press(Key.DirectionRight, times = 2)
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()

        compose.onNodeWithTag(posterTag(6)).assertIsFocused()
    }

    // Ten shows in progress, on episodes 1 to 10, each 10 of 24 minutes in.
    private val watching =
        SeeMoreState(
            List(10) { card(it) },
            More.Done,
            progress = List(10) { it to WatchProgress(it + 1, 10.minutes, 24.minutes, still = null) }.toMap(),
        )

    private fun showWatching() {
        compose.setContent {
            NeoTheme { SeeMoreScreen(HomeRow.CONTINUE_WATCHING, watching, onOpen = { opened += it }, onLoadMore = {}, onRetry = {}) }
        }
    }

    // The row's wide cards, three to a row, under the heading.
    @Test
    fun continueWatchingShowsEveryShowOnTheRowsCards() {
        showWatching()

        compose.onNodeWithText("Continue watching").assertLeftPositionInRootIsEqualTo(112.dp)
        compose.onNodeWithText("E1 · 14 min left").assertExists()
        compose
            .onNodeWithTag(posterTag(0))
            .assertIsFocused()
            .assertLeftPositionInRootIsEqualTo(112.dp)
            .assertTopPositionInRootIsEqualTo(104.dp)
            .assertWidthIsEqualTo(208.dp)
            .assertHeightIsEqualTo(117.dp)
        compose.onNodeWithTag(posterTag(2)).assertLeftPositionInRootIsEqualTo(560.dp)
        compose.onNodeWithTag(posterTag(3)).assertLeftPositionInRootIsEqualTo(112.dp).assertTopPositionInRootIsEqualTo(240.dp)
    }

    @Test
    fun aShowInProgressOpensAndFocusComesBackToItsCard() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            NeoTheme { SeeMoreScreen(HomeRow.CONTINUE_WATCHING, watching, onOpen = { opened += it }, onLoadMore = {}, onRetry = {}) }
        }

        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()

        assertEquals(listOf(4), opened)
        compose.onNodeWithTag(posterTag(4)).assertIsFocused()
    }

    private val pulsing = SemanticsMatcher.expectValue(Pulsing, true)

    @Test
    fun whileLoadingTheSkeletonsPulse() {
        show(SeeMoreState())

        compose.onAllNodes(pulsing and hasTestTag(POSTER_SKELETON_TAG), useUnmergedTree = true).assertCountEquals(8)
    }

    @Test
    fun aPosterPulsesWhileItsPictureLoads() {
        fakeImagesNeverArrive(compose.activity)
        show(SeeMoreState(List(24) { card(it).copy(coverImageUrl = "https://example.test/$it.jpg") }, More.Ready))

        compose.onAllNodes(pulsing and hasAnyAncestor(hasTestTag(posterTag(0))), useUnmergedTree = true).assertCountEquals(1)
    }
}
