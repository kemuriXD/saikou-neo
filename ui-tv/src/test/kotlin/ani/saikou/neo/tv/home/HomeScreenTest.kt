package ani.saikou.neo.tv.home

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertLeftPositionInRootIsEqualTo
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertTopPositionInRootIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import ani.saikou.neo.shared.account.ListButtonState
import ani.saikou.neo.shared.account.ListStatus
import ani.saikou.neo.shared.catalogue.AnimeCard
import ani.saikou.neo.shared.home.FeaturedReason
import ani.saikou.neo.shared.home.HomeRow
import ani.saikou.neo.shared.home.HomeState
import ani.saikou.neo.shared.home.Logo
import ani.saikou.neo.shared.home.RestedShow
import ani.saikou.neo.shared.home.RowState
import ani.saikou.neo.shared.settings.SpotlightChoice
import ani.saikou.neo.tv.theme.LocalLook
import ani.saikou.neo.tv.theme.Look
import ani.saikou.neo.tv.theme.NeoDimensions
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.LIST_BUTTON_TAG
import ani.saikou.neo.tv.ui.LIST_PANEL_TAG
import ani.saikou.neo.tv.ui.Pulsing
import ani.saikou.neo.tv.ui.SAVED_SIGN_TAG
import ani.saikou.neo.tv.ui.fakeImages
import ani.saikou.neo.tv.ui.forgetFakeImages
import ani.saikou.neo.tv.ui.listStatusTag
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
// A 1080p TV is 960 x 540 dp.
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class HomeScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val hidden = SemanticsMatcher.keyIsDefined(SemanticsProperties.HideFromAccessibility)

    private fun show(state: HomeState = loaded) {
        compose.setContent { NeoTheme { HomeScreen(state) } }
    }

    /** Shows [loaded] and picks a show whenever the dots ask, as the ViewModel does. Returns the picks. */
    private fun showPicking(): List<Int> {
        val picks = mutableListOf<Int>()
        compose.setContent {
            var state by remember { mutableStateOf(loaded) }
            NeoTheme {
                HomeScreen(state, onPick = { index ->
                    picks += index
                    state = state.copy(spotlight = state.spotlight!!.copy(index = index, picked = true))
                })
            }
        }
        return picks
    }

    /**
     * [loaded], with a story for the first show far longer than two lines. Robolectric barely measures text, so long
     * lines don't wrap; the story is six short lines instead.
     */
    private fun withStory() =
        loaded.copy(spotlight = loaded.spotlight!!.copy(synopses = mapOf(0 to List(6) { "Line $it of the story." }.joinToString("\n"))))

    /** Shows [loaded], runs [before], then recreates Home as after the app was killed, with [reloaded] instead. */
    private fun restoreWith(
        reloaded: HomeState,
        before: () -> Unit,
    ) {
        val restoration = StateRestorationTester(compose)
        var compositions = 0
        restoration.setContent {
            // remember starts over in the recreated composition, so only that one sees the reloaded rows.
            val first = remember { compositions++ == 0 }
            NeoTheme { HomeScreen(if (first) loaded else reloaded) }
        }
        before()
        restoration.emulateSavedInstanceStateRestore()
    }

    // One press at a time, so the screen catches up in between, as it does on a remote.
    private fun press(
        key: Key,
        times: Int = 1,
    ) = repeat(times) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    /** From Play into the top row (#449). */
    private fun enterRows() = press(Key.DirectionDown)

    /** From Play, past Details, to the dots. */
    private fun toDots() = press(Key.DirectionRight, times = 2)

    @Test
    fun startsOnPlay() {
        show()

        compose.onNodeWithTag(SPOTLIGHT_PLAY_TAG).assertIsFocused().assertTextEquals("Play")
    }

    // ADR 0053: private mode puts a sign at the top right, which never takes focus.
    @Test
    fun privateModeShowsASignThatFocusSkips() {
        compose.setContent { NeoTheme { HomeScreen(loaded, privateMode = true) } }

        compose.onNodeWithTag(PRIVATE_MODE_SIGN_TAG).assertIsDisplayed().assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Focused))
        compose.onNodeWithText("Private mode", useUnmergedTree = true).assertExists()
    }

    // #78: a newer build shows at the top right. Up from Play reaches it, and OK opens Settings > Updates.
    @Test
    fun anUpdateShowsAPillThatOpensUpdates() {
        var opened = 0
        compose.setContent { NeoTheme { HomeScreen(loaded, update = "0.2.0 Alpha", onOpenUpdate = { opened++ }) } }

        compose.onNodeWithText("Update 0.2.0 Alpha", useUnmergedTree = true).assertExists()
        press(Key.DirectionUp)
        compose.onNodeWithTag(HOME_UPDATE_TAG).assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, opened)
    }

    @Test
    fun noUpdateNoPill() {
        show()

        compose.onNodeWithTag(HOME_UPDATE_TAG).assertDoesNotExist()
    }

    // #319: rows AniList sent before, shown because it failed, put a sign at the top right that focus skips.
    @Test
    fun savedRowsShowASignThatFocusSkips() {
        val saved = loaded.copy(rows = loaded.rows.mapValues { (_, row) -> (row as? RowState.Loaded)?.copy(saved = true) ?: row })
        var inView = false
        compose.setContent { NeoTheme { HomeScreen(saved, onSavedInView = { inView = it }) } }

        compose.onNodeWithTag(SAVED_SIGN_TAG).assertIsDisplayed().assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Focused))
        compose.onNodeWithText("Backup copy", useUnmergedTree = true).assertExists()
        assertTrue(inView)
    }

    @Test
    fun freshRowsHaveNoSavedSign() {
        show()

        compose.onNodeWithTag(SAVED_SIGN_TAG).assertDoesNotExist()
    }

    @Test
    fun thereIsNoSignWithPrivateModeOff() {
        show()

        compose.onNodeWithTag(PRIVATE_MODE_SIGN_TAG).assertDoesNotExist()
    }

    @Test
    fun theSpotlightSitsAboveTheRows() {
        show()

        // A title in words is one 34 dp line here.
        compose
            .onNodeWithTag(SPOTLIGHT_TITLE_TAG)
            .assertTextEquals("Show 0")
            .assertLeftPositionInRootIsEqualTo(112.dp)
            .assertHeightIsEqualTo(34.dp)
        // The text sits on the buttons, and the bars end level with them.
        compose.onNodeWithTag(SPOTLIGHT_PLAY_TAG).assertLeftPositionInRootIsEqualTo(112.dp).assertTopPositionInRootIsEqualTo(276.dp)
        compose.onNodeWithContentDescription("Details").assertWidthIsEqualTo(44.dp)
        compose.onNodeWithTag(SPOTLIGHT_DOTS_TAG).assertTopPositionInRootIsEqualTo(317.dp)
        compose.onNodeWithText("Trending now").assertTopPositionInRootIsEqualTo(348.dp)
    }

    @Test
    fun theFirstRowsCardsFitWholeUnderTheSpotlight() {
        show(continuing)

        // 348 + 32 + 117 = 497, inside the 540 dp screen.
        compose
            .onNodeWithTag(homeCardTag(HomeRow.CONTINUE_WATCHING, 1))
            .assertTopPositionInRootIsEqualTo(380.dp)
            .assertHeightIsEqualTo(117.dp)
    }

    @Test
    fun theTitleIsTheLogoWhenThereIsOne() {
        fakeImages(compose.activity, 800, 310)
        val spotlight = loaded.spotlight!!
        show(loaded.copy(spotlight = spotlight.copy(logos = mapOf(0 to Logo.Image("https://logos.test/logo.png")))))

        compose.onNodeWithTag(SPOTLIGHT_LOGO_TAG).assertContentDescriptionEquals("Show 0").assertHeightIsEqualTo(68.dp)
    }

    // Spirited Away's logo is almost ten times as wide as it is tall, so it's drawn 344 × 35.
    @Test
    fun aWideLogosSpaceIsOnlyAsTallAsItIsDrawn() {
        fakeImages(compose.activity, 3600, 370)
        showWithLogo()

        compose.waitUntil { compose.onNodeWithTag(SPOTLIGHT_LOGO_TAG).getUnclippedBoundsInRoot().height in 35.dp..36.dp }
        compose.onNodeWithTag(SPOTLIGHT_LOGO_TAG).assertWidthIsEqualTo(344.dp)
        assertGapUnder(SPOTLIGHT_LOGO_TAG)
    }

    // Tensei Kizoku's logo is 0.8:1, so it's drawn 54 × 68.
    @Test
    fun aTallLogoTakesTheFullHeight() {
        fakeImages(compose.activity, 600, 750)
        showWithLogo()

        compose.waitUntil { compose.onNodeWithTag(SPOTLIGHT_LOGO_TAG).getUnclippedBoundsInRoot().width in 54.dp..55.dp }
        compose.onNodeWithTag(SPOTLIGHT_LOGO_TAG).assertHeightIsEqualTo(68.dp)
        assertGapUnder(SPOTLIGHT_LOGO_TAG)
    }

    @Test
    fun aTitleInWordsHasTheSameGap() {
        show()

        assertGapUnder(SPOTLIGHT_TITLE_TAG)
    }

    // A logo still on its way after five seconds leaves the title in words until the next show, so it never swaps in.
    @Test
    fun aLogoThatIsSlowToLoadLeavesTheTitleInWords() {
        val ready = CompletableDeferred<Unit>()
        fakeImages(compose.activity, 800, 310, ready = ready)
        showWithLogo()

        compose.mainClock.advanceTimeBy(5_100)
        compose.onNodeWithTag(SPOTLIGHT_TITLE_TAG).assertTextEquals("Show 0")
        ready.complete(Unit)
        compose.waitForIdle()

        compose.onNodeWithTag(SPOTLIGHT_LOGO_TAG).assertDoesNotExist()
        compose.onNodeWithTag(SPOTLIGHT_TITLE_TAG).assertTextEquals("Show 0")
    }

    // The first show comes in one go: its text waits for its logo, even on a TV slower than the logo's own wait.
    @Test
    fun theFirstShowWaitsForItsLogo() {
        val ready = CompletableDeferred<Unit>()
        fakeImages(compose.activity, 800, 310, ready = ready)
        showWithLogo()

        compose.mainClock.advanceTimeBy(2_000)
        compose.onNodeWithTag(SPOTLIGHT_META_TAG).assertDoesNotExist()
        ready.complete(Unit)
        compose.waitForIdle()

        compose.onNodeWithTag(SPOTLIGHT_LOGO_TAG).assertExists()
        compose.onNodeWithTag(SPOTLIGHT_META_TAG).assertExists()
    }

    @Test
    fun theFirstShowWaitsForItsBackdrop() {
        val ready = CompletableDeferred<Unit>()
        val asked = fakeImages(compose.activity, 800, 310, ready = ready)
        val spotlight = loaded.spotlight!!
        show(loaded.copy(spotlight = spotlight.copy(fanArt = mapOf(0 to "https://art.test/0.jpg"))))

        compose.waitUntil { "https://art.test/0.jpg" in asked }
        compose.onNodeWithTag(SPOTLIGHT_META_TAG).assertDoesNotExist()
        ready.complete(Unit)
        compose.waitForIdle()

        compose.onNodeWithTag(SPOTLIGHT_META_TAG).assertExists()
    }

    @Test
    fun theFirstShowWaitsForItsStoryAndReason() {
        var state by mutableStateOf(loaded.copy(spotlight = loaded.spotlight!!.copy(detailsLoaded = false)))
        compose.setContent { NeoTheme { HomeScreen(state) } }

        compose.onNodeWithTag(SPOTLIGHT_META_TAG).assertDoesNotExist()
        state = loaded
        compose.waitForIdle()

        compose.onNodeWithTag(SPOTLIGHT_META_TAG).assertExists()
    }

    // As the spotlight moves on, Play keeps the old show's label until the new show's text comes in.
    @Test
    fun theMainButtonChangesWithTheText() {
        var state by mutableStateOf(loaded.copy(progress = continuing.progress.mapKeys { (id, _) -> id - 900 }))
        compose.setContent { NeoTheme { HomeScreen(state) } }
        compose.onNodeWithTag(SPOTLIGHT_PLAY_TAG).assertTextEquals("Resume E7")

        compose.mainClock.autoAdvance = false
        state = state.copy(spotlight = state.spotlight!!.copy(index = 1))
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithTag(SPOTLIGHT_PLAY_TAG).assertTextEquals("Resume E7")
        compose.mainClock.advanceTimeBy(1_000)

        compose.onNodeWithTag(SPOTLIGHT_PLAY_TAG).assertTextEquals("Resume E8")
        compose.mainClock.autoAdvance = true
    }

    @Test
    fun focusSaysWhichCardItIsOn() {
        val rested = mutableListOf<AnimeCard?>()
        compose.setContent { NeoTheme { HomeScreen(loaded, onRest = { rested += it }) } }

        enterRows()
        press(Key.DirectionRight)

        assertEquals(listOf(0, 1), rested.filterNotNull().map { it.id })
        // Back up to the spotlight, focus is on no card.
        press(Key.DirectionUp, times = 2)
        assertNull(rested.last())
    }

    // So Details opens with the logo already loaded.
    @Test
    fun theLogoOfTheCardFocusRestsOnStartsLoading() {
        val asked = fakeImages(compose.activity, 800, 310)

        show(loaded.copy(rested = RestedShow(card(0), Logo.Image("https://logos.test/rested.png"))))

        compose.waitUntil { "https://logos.test/rested.png" in asked }
    }

    private fun showWithLogo() {
        val spotlight = loaded.spotlight!!
        show(loaded.copy(spotlight = spotlight.copy(logos = mapOf(0 to Logo.Image("https://logos.test/logo.png")))))
    }

    /** The line under the title sits 12 dp below it. */
    private fun assertGapUnder(titleTag: String) {
        val title = compose.onNodeWithTag(titleTag).getUnclippedBoundsInRoot()
        val meta = compose.onNodeWithTag(SPOTLIGHT_META_TAG).getUnclippedBoundsInRoot()
        assertEquals(12f, (meta.top - title.bottom).value, 0.01f)
    }

    @After
    fun forgetImages() = forgetFakeImages()

    @Test
    fun theStoryTakesTwoLinesUnderTheDetails() {
        show(withStory())

        // Two 24 dp lines, cut short with an ellipsis.
        compose.onNodeWithTag(SPOTLIGHT_SYNOPSIS_TAG).assertHeightIsEqualTo(48.dp)
    }

    @Test
    fun aLongStoryIsNoWiderThanTheDesign() {
        show(loaded.copy(spotlight = loaded.spotlight!!.copy(synopses = mapOf(0 to "A story that goes on. ".repeat(40)))))

        compose.onNodeWithTag(SPOTLIGHT_SYNOPSIS_TAG).assertWidthIsEqualTo(400.dp)
    }

    /** Shows [loaded] until the first show is in, then [next], such as a later show still loading its logo. */
    private fun showAfterFirst(next: HomeState) {
        var state by mutableStateOf(loaded)
        compose.setContent { NeoTheme { HomeScreen(state) } }
        compose.waitForIdle()
        state = next
        compose.waitForIdle()
    }

    @Test
    fun aLogoStillLeavesTwoLinesForTheStory() {
        // A logo that's still loading keeps its full 68 dp box.
        val spotlight = withStory().spotlight!!
        showAfterFirst(loaded.copy(spotlight = spotlight.copy(logos = spotlight.logos + (0 to Logo.Loading))))

        compose.onNodeWithTag(SPOTLIGHT_SYNOPSIS_TAG).assertHeightIsEqualTo(48.dp)
    }

    @Test
    fun aReasonAndALogoStillLeaveTwoLinesForTheStory() {
        val spotlight = withStory().spotlight!!
        showAfterFirst(
            loaded.copy(
                spotlight =
                    spotlight.copy(
                        logos = spotlight.logos + (0 to Logo.Loading),
                        reasons = mapOf(0 to FeaturedReason.Trending(1)),
                    ),
            ),
        )

        compose.onNodeWithTag(SPOTLIGHT_SYNOPSIS_TAG).assertHeightIsEqualTo(48.dp)
        // The line fits in the spotlight's space, which starts 62 dp down.
        assertTrue(compose.onNodeWithTag(SPOTLIGHT_REASON_TAG).getUnclippedBoundsInRoot().top >= 62.dp)
    }

    @Test
    fun aTitleOnTwoLinesStillLeavesTwoLinesForTheStory() {
        val long = loaded.spotlight!!.shows[0].let { it.copy(title = it.title.copy(english = "A title on\ntwo lines")) }
        val spotlight = withStory().spotlight!!
        show(loaded.copy(spotlight = spotlight.copy(shows = listOf(long) + spotlight.shows.drop(1))))

        compose.onNodeWithTag(SPOTLIGHT_TITLE_TAG).assertHeightIsEqualTo(68.dp)
        compose.onNodeWithTag(SPOTLIGHT_SYNOPSIS_TAG).assertHeightIsEqualTo(48.dp)
        compose.onNodeWithTag(SPOTLIGHT_PLAY_TAG).assertTopPositionInRootIsEqualTo(276.dp)
    }

    // Coil skips its own crossfade for art already in memory, which preloaded art always is.
    @Test
    fun theArtFadesIntoTheNextShowsArt() {
        val spotlight = loaded.spotlight!!
        val withArt = spotlight.copy(shows = spotlight.shows.map { it.copy(bannerImageUrl = "https://anilist.test/art-${it.id}.jpg") })
        fakeImages(compose.activity, 10, 10)
        var state by mutableStateOf(loaded.copy(spotlight = withArt))
        compose.setContent { NeoTheme { HomeScreen(state) } }
        compose.waitForIdle()

        compose.mainClock.autoAdvance = false
        state = state.copy(spotlight = withArt.copy(index = 1))
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(200)

        compose.onAllNodesWithTag(BACKDROP_ART_TAG).assertCountEquals(2)
        compose.mainClock.advanceTimeBy(1_000)
        compose.onAllNodesWithTag(BACKDROP_ART_TAG).assertCountEquals(1)
    }

    @Test
    fun theNextShowFadesInWhileTheButtonsStayPut() {
        var state by mutableStateOf(withStory())
        compose.setContent { NeoTheme { HomeScreen(state) } }
        compose.onNodeWithTag(SPOTLIGHT_PLAY_TAG).assertIsFocused()

        compose.mainClock.autoAdvance = false
        state = state.copy(spotlight = state.spotlight!!.copy(index = 1))
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(100)

        // As the old text goes, both shows are on screen.
        compose.onAllNodesWithTag(SPOTLIGHT_TITLE_TAG).assertCountEquals(2)
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithTag(SPOTLIGHT_TITLE_TAG).assertTextEquals("Show 1")
        compose.onNodeWithTag(SPOTLIGHT_PLAY_TAG).assertIsFocused().assertTopPositionInRootIsEqualTo(276.dp)
    }

    @Test
    fun aShowWithoutAStoryHasNoSynopsis() {
        show()

        compose.onNodeWithTag(SPOTLIGHT_SYNOPSIS_TAG).assertDoesNotExist()
    }

    @Test
    fun oneDownFromPlayReachesTrendingWhenItIsTheTopRow() {
        show()

        press(Key.DirectionDown)

        compose.onNodeWithTag(homeCardTag(HomeRow.TRENDING, 0)).assertIsFocused()
    }

    @Test
    fun downFromDetailsAlsoReachesTheTopRow() {
        show()

        press(Key.DirectionRight)
        press(Key.DirectionDown)

        compose.onNodeWithTag(homeCardTag(HomeRow.TRENDING, 0)).assertIsFocused()
    }

    @Test
    fun downFromTheDotsReachesTheTopRow() {
        show()

        toDots()
        press(Key.DirectionDown)

        compose.onNodeWithTag(homeCardTag(HomeRow.TRENDING, 0)).assertIsFocused()
    }

    @Test
    fun leftAndRightOnTheDotsChangeTheShow() {
        val picks = showPicking()

        toDots()
        press(Key.DirectionRight, times = 2)
        press(Key.DirectionLeft)

        assertEquals(listOf(1, 2, 1), picks)
        compose.onNodeWithTag(SPOTLIGHT_DOTS_TAG).assertIsFocused()
        compose.onNodeWithTag(SPOTLIGHT_TITLE_TAG).assertTextEquals("Show 1")
    }

    @Test
    fun theDotsStopAtTheFirstAndLastShow() {
        val picks = showPicking()

        toDots()
        press(Key.DirectionLeft)
        press(Key.DirectionRight, times = 7)

        assertEquals(listOf(1, 2, 3, 4, 5), picks)
        compose.onNodeWithTag(SPOTLIGHT_DOTS_TAG).assertIsFocused()
    }

    @Test
    fun theRowsHideTheSpotlightTextAndComeUp() {
        show()

        enterRows()

        compose.onNodeWithTag(SPOTLIGHT_TAG).assert(hidden)
        compose.onNodeWithTag(SPOTLIGHT_DOTS_TAG).assert(hidden)
        // Heading at 206 dp, posters 32 dp below it, from 112 dp, clear of the sidebar, 18 dp apart.
        // Card 1 is unfocused, so its bounds aren't scaled.
        compose.onNodeWithText("Trending now").assertTopPositionInRootIsEqualTo(206.dp)
        compose
            .onNodeWithTag(homeCardTag(HomeRow.TRENDING, 1))
            .assertTopPositionInRootIsEqualTo(238.dp)
            .assertLeftPositionInRootIsEqualTo((112 + 126 + 18).dp)
            .assertWidthIsEqualTo(126.dp)
            .assertHeightIsEqualTo(189.dp)
        // The next row's heading shows whole under it.
        compose.onNodeWithText("This season").assertTopPositionInRootIsEqualTo(492.dp)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun theNextRowsHeadingDoesNotPeekInUnderTheSpotlight() {
        show(continuing)

        // Continue watching's cards end at 497 dp. The next row's heading is cut by the screen's edge, so it waits (#503).
        val screen = compose.onRoot().captureToImage().toPixelMap()
        val strip = screen.height * 500 / 540 until screen.height
        val lit = (0 until screen.width).sumOf { x -> strip.count { y -> screen[x, y].let { it.red + it.green + it.blue } > 1.5f } }
        assertEquals(0, lit)
    }

    @Test
    fun upFromTheFirstRowBringsTheSpotlightBack() {
        show()

        enterRows()
        press(Key.DirectionUp)

        compose.onNodeWithTag(SPOTLIGHT_PLAY_TAG).assertIsFocused()
        compose.onNodeWithTag(SPOTLIGHT_TAG).assert(!hidden)
        compose.onNodeWithText("Trending now").assertTopPositionInRootIsEqualTo(348.dp)
    }

    @Test
    fun theSpotlightSaysWhenItIsInView() {
        val inView = mutableListOf<Boolean>()
        compose.setContent { NeoTheme { HomeScreen(loaded, onSpotlightInView = { inView += it }) } }

        enterRows()
        press(Key.DirectionUp)

        assertEquals(listOf(true, false, true), inView)
    }

    private val offline =
        HomeState(
            rows =
                HomeRow.entries.associateWith {
                    RowState.Failed
                } + (HomeRow.CONTINUE_WATCHING to RowState.Loaded(emptyList())),
            offline = true,
        )

    @Test
    fun offlineHomeSaysSoWithTryAgainFocused() {
        show(offline)

        compose.onNodeWithText("You’re offline").assertExists()
        compose.onNodeWithText("Try again").assertIsFocused()
        compose.onNodeWithTag(SPOTLIGHT_TAG).assertDoesNotExist()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun theOfflineScreenHasNoWordBehindIt() {
        show(offline)

        // The lower right, where a large faint word used to sit, is plain background (#360).
        val screen = compose.onRoot().captureToImage().toPixelMap()
        val background = screen[screen.width - 2, 2]
        val marked =
            (screen.width * 3 / 5 until screen.width).sumOf { x ->
                (screen.height * 3 / 5 until screen.height).count { y -> screen[x, y] != background }
            }
        assertEquals(0, marked)
    }

    @Test
    fun tryAgainAndNetworkSettingsDoWhatTheySay() {
        val calls = mutableListOf<String>()
        compose.setContent {
            NeoTheme { HomeScreen(offline, onRetry = { calls += "retry" }, onNetworkSettings = { calls += "settings" }) }
        }

        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)

        assertEquals(listOf("retry", "settings"), calls)
    }

    @Test
    fun theOfflineScreenSaysWhenItIsInView() {
        var state by mutableStateOf(offline)
        val inView = mutableListOf<Boolean>()
        compose.setContent { NeoTheme { HomeScreen(state, onOfflineInView = { inView += it }) } }
        compose.waitForIdle()

        state = loaded
        compose.waitForIdle()

        assertEquals(listOf(true, false), inView)
    }

    @Test
    fun downBringsTheNextRowUpToTheSamePlace() {
        show()

        enterRows()
        press(Key.DirectionDown)

        compose.onNodeWithTag(homeCardTag(HomeRow.THIS_SEASON, 0)).assertIsFocused()
        compose.onNodeWithText("This season").assertTopPositionInRootIsEqualTo(206.dp)
    }

    @Test
    fun theLastRowComesUpToTheSamePlace() {
        show()

        enterRows()
        press(Key.DirectionDown, times = 2)

        compose.onNodeWithTag(homeCardTag(HomeRow.POPULAR, 0)).assertIsFocused()
        compose.onNodeWithText("Popular").assertTopPositionInRootIsEqualTo(206.dp)
    }

    @Test
    fun aRowReturnsToTheCardYouLeft() {
        show()

        enterRows()
        press(Key.DirectionRight, times = 3)
        press(Key.DirectionDown)
        press(Key.DirectionUp)

        compose.onNodeWithTag(homeCardTag(HomeRow.TRENDING, 3)).assertIsFocused()
    }

    @Test
    fun aRowTwoRowsAwayReturnsToTheCardYouLeft() {
        show()

        enterRows()
        press(Key.DirectionRight, times = 5)
        press(Key.DirectionDown, times = 2)
        press(Key.DirectionUp, times = 2)

        compose.onNodeWithTag(homeCardTag(HomeRow.TRENDING, 5)).assertIsFocused()
    }

    @Test
    fun aRowLeftAtItsEndReturnsToItsLastCard() {
        show()

        enterRows()
        // The last cards can't reach the keyline, so they sit further right than other rows' cards.
        press(Key.DirectionRight, times = 11)
        press(Key.DirectionDown)
        press(Key.DirectionUp)

        compose.onNodeWithTag(homeCardTag(HomeRow.TRENDING, 11)).assertIsFocused()
    }

    @Test
    fun aRowYouHaveNotVisitedStartsAtItsFirstCard() {
        show()

        enterRows()
        press(Key.DirectionRight, times = 11)
        press(Key.DirectionDown)

        compose.onNodeWithTag(homeCardTag(HomeRow.THIS_SEASON, 0)).assertIsFocused()
    }

    @Test
    fun aFailedRowIsLeftOut() {
        show(loaded.copy(rows = loaded.rows + (HomeRow.THIS_SEASON to RowState.Failed)))

        enterRows()
        press(Key.DirectionDown)

        compose.onNodeWithTag(homeCardTag(HomeRow.POPULAR, 0)).assertIsFocused()
    }

    @Test
    fun rowsKeepTheirPlaceWhenHomeIsRecreated() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { NeoTheme { HomeScreen(loaded) } }
        enterRows()
        press(Key.DirectionDown)
        press(Key.DirectionRight, times = 5)

        restoration.emulateSavedInstanceStateRestore()

        compose.onNodeWithTag(homeCardTag(HomeRow.THIS_SEASON, 5)).assertIsFocused()
        // Card 5 rests on the grid margin, so card 4 ends one gutter before it.
        compose.onNodeWithTag(homeCardTag(HomeRow.THIS_SEASON, 4)).assertLeftPositionInRootIsEqualTo((112 - 18 - 126).dp)
        compose.onNodeWithText("This season").assertTopPositionInRootIsEqualTo(206.dp)
    }

    @Test
    fun continueWatchingShowsTheEpisodeTheTitleAndTimeLeft() {
        show(continuing)

        compose.onNodeWithText("Continue watching").assertExists()
        compose.onNodeWithText("Show 900").assertExists()
        compose.onNodeWithText("E7 · 14 min left").assertExists()
        // The board's large episode number was a stand-in, so the card leaves it out.
        compose.onNodeWithText("07", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun aShowYouAreWatchingKeepsItsUsualCardInOtherRows() {
        show(continuing.copy(progress = continuing.progress + (0 to continuing.progress.getValue(900))))

        compose.onNodeWithTag(homeCardTag(HomeRow.TRENDING, 0)).assertWidthIsEqualTo(126.dp)
    }

    @Test
    fun continueWatchingIsLeftOutWithNothingToContinue() {
        show()

        compose.onNodeWithText("Continue watching").assertDoesNotExist()
        compose.onNodeWithText("Trending now").assertExists()
    }

    @Test
    fun oneDownFromPlayReachesContinueWatching() {
        show(continuing)

        enterRows()

        compose.onNodeWithTag(homeCardTag(HomeRow.CONTINUE_WATCHING, 0)).assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithTag(homeCardTag(HomeRow.TRENDING, 0)).assertIsFocused()
    }

    // After the first sign-in, Continue watching gets its cards once Home is on screen, above Trending (#597).
    @Test
    fun aRowAddedAboveTheTopRowShowsAndOneDownReachesIt() {
        var state by mutableStateOf(loaded)
        compose.setContent { NeoTheme { HomeScreen(state) } }

        state = continuing
        compose.waitForIdle()

        compose.onNodeWithText("Continue watching").assertIsDisplayed()
        enterRows()
        compose.onNodeWithTag(homeCardTag(HomeRow.CONTINUE_WATCHING, 0)).assertIsFocused()
        press(Key.DirectionUp)
        compose.onNodeWithTag(SPOTLIGHT_PLAY_TAG).assertIsFocused()
    }

    // Three wide cards fit beside the rail, so three shows need no See more.
    @Test
    fun continueWatchingHasNoSeeMoreWhileItsShowsFit() {
        show(continuing(3))

        compose.onNodeWithTag(homeCardTag(HomeRow.CONTINUE_WATCHING, 2)).assertExists()
        compose.onNodeWithTag(seeMoreTag(HomeRow.CONTINUE_WATCHING)).assertDoesNotExist()
    }

    @Test
    fun continueWatchingEndsWithSeeMoreOnceItsShowsDontFit() {
        val seeMore = mutableListOf<HomeRow>()
        compose.setContent { NeoTheme { HomeScreen(continuing(4), onSeeMore = { seeMore += it }) } }

        enterRows()
        press(Key.DirectionRight, times = 4)
        compose.onNodeWithTag(seeMoreTag(HomeRow.CONTINUE_WATCHING)).assertIsFocused()
        press(Key.DirectionCenter)

        assertEquals(listOf(HomeRow.CONTINUE_WATCHING), seeMore)
    }

    @Test
    fun aContinueWatchingCardKeepsFocusWhenHomeIsRecreated() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { NeoTheme { HomeScreen(continuing) } }
        enterRows()
        press(Key.DirectionRight)

        restoration.emulateSavedInstanceStateRestore()

        compose.onNodeWithTag(homeCardTag(HomeRow.CONTINUE_WATCHING, 1)).assertIsFocused()
    }

    /** Continue watching with [ids] in that order, as after watching moved one to the front. */
    private fun continuingIn(vararg ids: Int) =
        continuing(6).let { it.copy(rows = it.rows + (HomeRow.CONTINUE_WATCHING to RowState.Loaded(ids.map(::card)))) }

    /** Home with six shows to continue, then back on it, as after watching, with Continue watching as [after]. */
    private fun backFromWatching(after: HomeState) {
        var state by mutableStateOf(continuing(6))
        val restoration = StateRestorationTester(compose)
        restoration.setContent { NeoTheme { HomeScreen(state) } }
        enterRows()
        press(Key.DirectionRight, times = 3)
        compose.onNodeWithTag(homeCardTag(HomeRow.CONTINUE_WATCHING, 3)).assertIsFocused()
        state = after
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
    }

    @Test
    fun backFromWatchingFocusFollowsTheShowToTheFrontOfContinueWatching() {
        backFromWatching(continuingIn(903, 900, 901, 902, 904, 905))

        compose.onNodeWithTag(homeCardTag(HomeRow.CONTINUE_WATCHING, 0)).assertIsFocused()
        compose.onNodeWithTag(homeCardTag(HomeRow.CONTINUE_WATCHING, 0)).assertTextContains("Show 903", substring = true)
    }

    @Test
    fun focusFollowsTheShowWhenContinueWatchingReordersAfterHomeIsBack() {
        // Home comes back with the old order, then Continue watching catches up with what was just watched.
        var state by mutableStateOf(continuing(6))
        val restoration = StateRestorationTester(compose)
        restoration.setContent { NeoTheme { HomeScreen(state) } }
        enterRows()
        press(Key.DirectionRight, times = 3)
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        compose.onNodeWithTag(homeCardTag(HomeRow.CONTINUE_WATCHING, 3)).assertIsFocused()

        state = continuingIn(903, 900, 901, 902, 904, 905)
        compose.waitForIdle()

        compose.onNodeWithTag(homeCardTag(HomeRow.CONTINUE_WATCHING, 0)).assertIsFocused()
        compose.onNodeWithTag(homeCardTag(HomeRow.CONTINUE_WATCHING, 0)).assertTextContains("Show 903", substring = true)
    }

    @Test
    fun backFromWatchingAShowThatLeftContinueWatchingFocusesTheFirstCard() {
        backFromWatching(continuingIn(900, 901, 902, 904, 905))

        compose.onNodeWithTag(homeCardTag(HomeRow.CONTINUE_WATCHING, 0)).assertIsFocused()
    }

    @Test
    fun playIsReadyWhileHomeLoads() {
        show(HomeState(HomeRow.entries.associateWith { RowState.Loading }))

        // In the same place as once the show is in, with only Play to press.
        compose
            .onNodeWithTag(SPOTLIGHT_PLAY_TAG)
            .assertIsFocused()
            .assertTextEquals("Play")
            .assertTopPositionInRootIsEqualTo(276.dp)
        compose.onNodeWithContentDescription("Details").assertDoesNotExist()
        press(Key.DirectionDown)
        compose.onNodeWithTag(SPOTLIGHT_PLAY_TAG).assertIsFocused()
    }

    @Test
    fun playOpensTheShowOnceItArrives() {
        val opened = mutableListOf<Int>()
        var state by mutableStateOf(HomeState(loaded.rows + (HomeRow.TRENDING to RowState.Loading)))
        compose.setContent { NeoTheme { HomeScreen(state, onOpen = { opened += it }) } }

        press(Key.DirectionCenter)
        state = loaded
        compose.waitForIdle()
        press(Key.DirectionCenter)

        compose.onNodeWithTag(SPOTLIGHT_PLAY_TAG).assertIsFocused()
        assertEquals(listOf(0), opened)
    }

    @Test
    fun playKeepsFocusUntilTheSpotlightArrivesEvenIfLowerRowsLoadFirst() {
        show(HomeState(loaded.rows + (HomeRow.TRENDING to RowState.Loading)))

        press(Key.DirectionDown)
        press(Key.DirectionRight)

        compose.onNodeWithTag(SPOTLIGHT_PLAY_TAG).assertIsFocused()
    }

    @Test
    fun rightOnTheDetailsButtonGoesToTheDots() {
        show()

        press(Key.DirectionRight, times = 2)

        compose.onNodeWithTag(SPOTLIGHT_DOTS_TAG).assertIsFocused()
    }

    @Test
    fun aLineAboveTheTitleSaysWhyTheShowIsFeatured() {
        show(loaded.copy(spotlight = loaded.spotlight!!.copy(reasons = mapOf(0 to FeaturedReason.Trending(2)))))

        compose.onNodeWithTag(SPOTLIGHT_REASON_TAG).assertTextEquals("#2 trending")
        val reason = compose.onNodeWithTag(SPOTLIGHT_REASON_TAG).getUnclippedBoundsInRoot()
        assertTrue(reason.bottom <= compose.onNodeWithTag(SPOTLIGHT_TITLE_TAG).getUnclippedBoundsInRoot().top)
    }

    @Test
    fun aHighlyRatedShowSaysItsPlace() {
        show(loaded.copy(spotlight = loaded.spotlight!!.copy(reasons = mapOf(0 to FeaturedReason.HighestRated(1)))))

        compose.onNodeWithTag(SPOTLIGHT_REASON_TAG).assertTextEquals("#1 highest rated")
    }

    @Test
    fun theReasonIsLeftOutWithNothingToSay() {
        show()

        compose.onNodeWithTag(SPOTLIGHT_REASON_TAG).assertDoesNotExist()
    }

    @Test
    fun aShowWithProgressOffersResume() {
        show(loaded.copy(progress = continuing.progress.mapKeys { (id, _) -> id - 900 }))

        compose.onNodeWithTag(SPOTLIGHT_PLAY_TAG).assertTextEquals("Resume E7")
    }

    // Focus grows Play from its middle, and room for that keeps the design's gap to the next button.
    @Test
    fun theFocusedMainButtonKeepsItsGap() {
        show()

        compose.onNodeWithTag(SPOTLIGHT_PLAY_TAG).assertIsFocused()
        // Bounds leave out the focus scale, so the drawn edge is half the growth further right.
        val play = compose.onNodeWithTag(SPOTLIGHT_PLAY_TAG).getUnclippedBoundsInRoot()
        val drawnRight = play.right + play.width * (NeoDimensions().focusScale - 1) / 2
        val next = compose.onNodeWithContentDescription("Details").getUnclippedBoundsInRoot()
        assertEquals(12f, (next.left - drawnRight).value, 0.5f)
    }

    @Test
    fun theMetaLineStartsWithTheRating() {
        val spotlight = loaded.spotlight!!
        show(loaded.copy(spotlight = spotlight.copy(shows = listOf(spotlight.show.copy(averageScore = 84)) + spotlight.shows.drop(1))))

        compose.onNodeWithTag(SPOTLIGHT_META_TAG).assertTextEquals("★ 8.4 · TV · 2026 · 12 episodes")
    }

    @Test
    fun withNoSpotlightPlayKeepsFocus() {
        show(loaded.copy(spotlight = null))

        compose.onNodeWithTag(SPOTLIGHT_PLAY_TAG).assertIsFocused()
    }

    @Test
    fun aSavedCardThatIsGoneHandsFocusToTheCardNowInItsPlace() {
        // The app was killed, and This season came back without the saved show.
        val reloaded = (loaded.rows.getValue(HomeRow.THIS_SEASON) as RowState.Loaded).items.filter { it.id != 105 }
        restoreWith(loaded.copy(rows = loaded.rows + (HomeRow.THIS_SEASON to RowState.Loaded(reloaded)))) {
            enterRows()
            press(Key.DirectionDown)
            press(Key.DirectionRight, times = 5)
        }

        compose.onNodeWithTag(homeCardTag(HomeRow.THIS_SEASON, 5)).assertIsFocused()
    }

    @Test
    fun aSavedRowThatFailsHandsFocusToTrending() {
        restoreWith(loaded.copy(rows = loaded.rows + (HomeRow.THIS_SEASON to RowState.Failed))) {
            enterRows()
            press(Key.DirectionDown)
        }

        compose.onNodeWithTag(homeCardTag(HomeRow.TRENDING, 0)).assertIsFocused()
    }

    // Guards against Home ever handling Back itself: Home is the start screen, so Back must reach the activity.
    @Test
    fun backOnHomeLeavesTheApp() {
        show()

        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }

        compose.activityRule.scenario.onActivity { assertTrue(it.isFinishing) }
    }

    @Test
    fun eachRowEndsWithSeeMore() {
        val opened = mutableListOf<HomeRow>()
        compose.setContent { NeoTheme { HomeScreen(loaded, onSeeMore = { opened += it }) } }

        enterRows()
        press(Key.DirectionDown, times = 2)
        press(Key.DirectionRight, times = 12)
        compose.onNodeWithTag(seeMoreTag(HomeRow.POPULAR)).assertIsFocused()
        press(Key.DirectionCenter)

        assertEquals(listOf(HomeRow.POPULAR), opened)
    }

    @Test
    fun aRowLeftOnSeeMoreReturnsToIt() {
        show()

        enterRows()
        press(Key.DirectionRight, times = 12)
        press(Key.DirectionDown)
        press(Key.DirectionUp)

        compose.onNodeWithTag(seeMoreTag(HomeRow.TRENDING)).assertIsFocused()
    }

    @Test
    fun seeMoreKeepsItsRowInPlace() {
        show()

        enterRows()
        press(Key.DirectionRight, times = 12)

        // The button is shorter than a card, but the row rests where it does for a card: at 238 dp.
        compose.onNodeWithTag(homeCardTag(HomeRow.TRENDING, 11)).assertTopPositionInRootIsEqualTo(238.dp)
    }

    private val pulsing = SemanticsMatcher.expectValue(Pulsing, true)

    @Test
    fun whileHomeLoadsItsPlaceholdersPulse() {
        show(HomeState(rows = HomeRow.entries.associateWith { RowState.Loading }))

        // Five lines of the spotlight, its two buttons and seven bars, then the first row's heading and four cards.
        val count = compose.onAllNodes(pulsing, useUnmergedTree = true).fetchSemanticsNodes().size
        assertTrue("$count placeholders pulse", count >= 5 + 2 + 7 + 1 + 4)
    }

    @Test
    fun aCardPulsesUntilItsPictureIsIn() {
        val ready = CompletableDeferred<Unit>()
        fakeImages(compose.activity, 800, 310, ready = ready)
        val trending = (loaded.rows.getValue(HomeRow.TRENDING) as RowState.Loaded).items
        val withPicture = trending.mapIndexed { i, card -> if (i == 0) card.copy(coverImageUrl = "https://example.test/0.jpg") else card }
        show(loaded.copy(rows = loaded.rows + (HomeRow.TRENDING to RowState.Loaded(withPicture))))

        fun pulsingIn(index: Int) =
            compose.onAllNodes(pulsing and hasAnyAncestor(hasTestTag(homeCardTag(HomeRow.TRENDING, index))), useUnmergedTree = true)

        pulsingIn(0).assertCountEquals(1)
        // Without a picture, nothing is coming, so the card stays still.
        pulsingIn(1).assertCountEquals(0)
        ready.complete(Unit)
        compose.waitForIdle()
        pulsingIn(0).assertCountEquals(0)
    }

    // Play holds focus while Home loads, so the remote has somewhere to start, but it only shows with the show.
    @Test
    fun playStaysHiddenUntilTheShowIsIn() {
        var state by mutableStateOf(HomeState(rows = HomeRow.entries.associateWith { RowState.Loading }))
        compose.setContent { NeoTheme { HomeScreen(state) } }

        compose.onNodeWithTag(SPOTLIGHT_PLAY_TAG).assertIsFocused().assert(hidden)
        state = loaded
        compose.waitForIdle()
        compose.onNodeWithTag(SPOTLIGHT_PLAY_TAG).assertIsFocused().assert(!hidden)
    }

    // Signed out, or before the entry is read.
    @Test
    fun withoutAnEntryThereIsNoListButton() {
        show()

        compose.onNodeWithTag(LIST_BUTTON_TAG).assertDoesNotExist()
    }

    // ADR 0051: the panel is for the show it opened on, so the spotlight stops moving on.
    @Test
    fun theListButtonShowsTheStatusAndOpensThePanelForThatShow() {
        val picks = mutableListOf<Int>()
        val changes = mutableListOf<Pair<Int, ListStatus?>>()
        val shown = loaded.spotlight!!.show
        compose.setContent {
            NeoTheme {
                HomeScreen(
                    loaded,
                    onPick = { picks += it },
                    list = { ListButtonState.Shown(ListStatus.WATCHING, 12) },
                    onListChange = { id, status -> changes += id to status },
                )
            }
        }
        compose.onNodeWithTag(LIST_BUTTON_TAG).assert(hasContentDescription("Watching", substring = true))

        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        compose.onNodeWithTag(listStatusTag(ListStatus.WATCHING)).assertIsFocused()
        press(Key.DirectionDown)
        press(Key.DirectionCenter)

        assertEquals(listOf(0), picks)
        assertEquals(listOf(shown.id to ListStatus.PLANNING), changes)
        compose.onNodeWithTag(LIST_PANEL_TAG).assertDoesNotExist()
        compose.onNodeWithTag(LIST_BUTTON_TAG).assertIsFocused()
    }

    private val art = "https://art.test/rested.jpg"

    // Over the rows, the top of the screen is about the card focus rests on.
    @Test
    fun theShowFocusRestsOnIsDescribedOverTheRows() {
        fakeImages(compose.activity, 960, 540)
        val story = card(3).copy(description = "A quiet story.<br><br>It goes on.")
        show(loaded.copy(rested = RestedShow(story, Logo.None, art)))

        enterRows()

        compose.onNodeWithTag(FOCUSED_SHOW_TAG, useUnmergedTree = true).assertExists()
        compose
            .onNode(hasText("Show 3") and hasAnyAncestor(hasTestTag(FOCUSED_SHOW_TAG)), useUnmergedTree = true)
            .assertTopPositionInRootIsEqualTo(49.5.dp)
        compose.onNodeWithTag(FOCUSED_SHOW_STORY_TAG, useUnmergedTree = true).assertTextEquals("A quiet story. It goes on.")
    }

    // Focus passes over cards too fast to look each one up, so the last show stays up until the next one's known.
    @Test
    fun theDescribedShowStaysUntilTheNextOne() {
        var state by mutableStateOf(loaded.copy(rested = RestedShow(card(3), Logo.None)))
        compose.setContent { NeoTheme { HomeScreen(state) } }
        enterRows()

        fun described(title: String) =
            compose.onAllNodes(hasText(title) and hasAnyAncestor(hasTestTag(FOCUSED_SHOW_TAG)), useUnmergedTree = true)

        state = state.copy(rested = null)
        compose.waitForIdle()
        described("Show 3").assertCountEquals(1)

        state = state.copy(rested = RestedShow(card(4)))
        compose.mainClock.advanceTimeBy(2_000)
        described("Show 3").assertCountEquals(0)
    }

    // #860: Off in Settings, Home starts with its rows.
    @Test
    fun withoutASpotlightHomeStartsOnTheFirstCard() {
        val inView = mutableListOf<Boolean>()
        compose.setContent {
            NeoTheme { HomeScreen(loaded, onSpotlightInView = { inView += it }, spotlightChoice = SpotlightChoice.OFF) }
        }
        compose.waitForIdle()

        compose.onNodeWithTag(SPOTLIGHT_TAG).assertDoesNotExist()
        compose.onNodeWithTag(homeCardTag(HomeRow.TRENDING, 0)).assertIsFocused()
        assertEquals(setOf(false), inView.toSet())

        press(Key.DirectionDown)
        press(Key.DirectionRight, times = 3)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onNodeWithTag(homeCardTag(HomeRow.TRENDING, 0)).assertIsFocused()
    }

    @Test
    fun withoutASpotlightUpFromTheFirstRowReachesTheUpdate() {
        var opened = 0
        compose.setContent {
            NeoTheme { HomeScreen(loaded, update = "1.0.0", onOpenUpdate = { opened++ }, spotlightChoice = SpotlightChoice.OFF) }
        }
        compose.waitForIdle()

        press(Key.DirectionUp)
        compose.onNodeWithTag(HOME_UPDATE_TAG).assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, opened)
        press(Key.DirectionDown)
        compose.onNodeWithTag(homeCardTag(HomeRow.TRENDING, 0)).assertIsFocused()
    }

    @Test
    fun aStillSpotlightNeverMovesOnByItself() {
        val inView = mutableListOf<Boolean>()
        compose.setContent {
            NeoTheme { HomeScreen(loaded, onSpotlightInView = { inView += it }, spotlightChoice = SpotlightChoice.STILL) }
        }
        compose.waitForIdle()

        compose.onNodeWithTag(SPOTLIGHT_PLAY_TAG).assertIsFocused()
        assertEquals(setOf(false), inView.toSet())
    }

    @Test
    fun onlyTheRowsPickedShow() {
        compose.setContent { NeoTheme { HomeScreen(loaded, rows = setOf(HomeRow.POPULAR)) } }
        compose.waitForIdle()

        compose.onNodeWithTag(homeCardTag(HomeRow.TRENDING, 0)).assertDoesNotExist()
        enterRows()
        compose.onNodeWithTag(homeCardTag(HomeRow.POPULAR, 0)).assertIsFocused()
    }

    // Home would be empty with only a row that has nothing in it, so the others show.
    @Test
    fun withNoSpotlightAndNothingInTheRowsPickedTheOthersShow() {
        val state = loaded.copy(rows = loaded.rows + (HomeRow.CONTINUE_WATCHING to RowState.Loaded(emptyList())))
        compose.setContent {
            NeoTheme { HomeScreen(state, spotlightChoice = SpotlightChoice.OFF, rows = setOf(HomeRow.CONTINUE_WATCHING)) }
        }
        compose.waitForIdle()

        compose.onNodeWithTag(homeCardTag(HomeRow.TRENDING, 0)).assertIsFocused()
    }

    @Test
    fun withTitleArtworkOffTheTitleIsInWords() {
        val spotlight = loaded.spotlight!!
        val state = loaded.copy(spotlight = spotlight.copy(logos = spotlight.logos + (0 to Logo.Image("https://x/logo.png"))))
        compose.setContent {
            NeoTheme { CompositionLocalProvider(LocalLook provides Look(titleArtwork = false)) { HomeScreen(state) } }
        }
        compose.waitForIdle()

        compose.onNodeWithTag(SPOTLIGHT_LOGO_TAG).assertDoesNotExist()
        compose.onNodeWithTag(SPOTLIGHT_TITLE_TAG).assertTextEquals("Show 0")
    }

    @Test
    fun withMoveLessTheRowsComeUpAtOnce() {
        compose.mainClock.autoAdvance = false
        compose.setContent { NeoTheme { CompositionLocalProvider(LocalLook provides Look(moveLess = true)) { HomeScreen(loaded) } } }
        repeat(20) { compose.mainClock.advanceTimeByFrame() }
        val card = homeCardTag(HomeRow.TRENDING, 1)
        val before = compose.onNodeWithTag(card).getUnclippedBoundsInRoot().top

        compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        repeat(3) { compose.mainClock.advanceTimeByFrame() }

        assertEquals(142f, (before - compose.onNodeWithTag(card).getUnclippedBoundsInRoot().top).value, 2f)
    }
}
