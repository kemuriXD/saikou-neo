package ani.saikou.neo.tv.discover

import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTopPositionInRootIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import ani.saikou.neo.shared.catalogue.AnimeSeason
import ani.saikou.neo.shared.discover.DiscoverRow
import ani.saikou.neo.shared.discover.DiscoverState
import ani.saikou.neo.shared.home.RowState
import ani.saikou.neo.shared.search.SearchGenre
import ani.saikou.neo.tv.details.detailsPosterTag
import ani.saikou.neo.tv.home.card
import ani.saikou.neo.tv.theme.NeoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DiscoverScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val season = DiscoverRow.Season(AnimeSeason.FALL, 2026)
    private val action = DiscoverRow.Genre(SearchGenre.ACTION)
    private val romance = DiscoverRow.Genre(SearchGenre.ROMANCE)

    private val loaded =
        DiscoverState(
            mapOf(
                season to RowState.Loaded(List(8) { card(it) }),
                action to RowState.Loaded(List(8) { card(100 + it) }),
                romance to RowState.Loaded(List(8) { card(200 + it) }),
            ),
        )

    private val opened = mutableListOf<Int>()
    private val seenMore = mutableListOf<DiscoverRow>()

    private val rested = mutableListOf<Int?>()

    private fun show(state: DiscoverState = loaded) {
        compose.setContent {
            NeoTheme {
                DiscoverScreen(state, onOpen = { opened += it }, onSeeMore = { seenMore += it }, onRest = { rested += it?.id })
            }
        }
    }

    /** A row's heading. The genre along the top with the same name is a button. */
    private fun heading(text: String) = compose.onNode(hasText(text) and !hasClickAction())

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    @Test
    fun everyGenreIsAlongTheTopAndOpensItsPage() {
        show()
        SearchGenre.entries.forEach { compose.onNodeWithTag(genreChipTag(it)).assertExists() }

        press(Key.DirectionUp)
        compose.onNodeWithTag(genreChipTag(SearchGenre.ACTION)).assertIsFocused()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)

        compose.runOnIdle { assertEquals(listOf<DiscoverRow>(DiscoverRow.Genre(SearchGenre.entries[1])), seenMore) }
    }

    @Test
    fun focusReturnsToTheGenreItLeftFrom() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { NeoTheme { DiscoverScreen(loaded) } }
        press(Key.DirectionUp)
        press(Key.DirectionRight)

        restoration.emulateSavedInstanceStateRestore()

        compose.onNodeWithTag(genreChipTag(SearchGenre.entries[1])).assertIsFocused()
    }

    @Test
    fun theShowFocusRestsOnIsReported() {
        show()
        press(Key.DirectionRight)

        compose.runOnIdle { assertEquals(listOf<Int?>(0, 1), rested.distinct()) }
    }

    @Test
    fun eachRowIsHeadedByItsTheme() {
        show()

        heading("Popular right now").assertExists()
        heading("Action").assertExists()
    }

    @Test
    fun focusStartsOnThisSeasonsFirstPosterAndSelectingItOpensDetails() {
        show()

        compose.onNodeWithTag(detailsPosterTag(0)).assertIsFocused()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.runOnIdle { assertEquals(listOf(0), opened) }
    }

    @Test
    fun downMovesToTheNextRowsFirstPoster() {
        show()

        compose.onRoot().performKeyInput {
            pressKey(Key.DirectionRight)
            pressKey(Key.DirectionDown)
        }

        compose.onNodeWithTag(detailsPosterTag(100)).assertIsFocused()
    }

    @Test
    fun aRowWithNoShowsOfItsOwnIsLeftOut() {
        show(DiscoverState(rows = loaded.rows + (action to RowState.Loaded(emptyList()))))

        heading("Romance").assertExists()
        heading("Action").assertDoesNotExist()
    }

    // The first row's heading starts 144 dp down, and the others come up to the same place.
    @Test
    fun aRowMovedToRestsWhereTheFirstOneStarted() {
        show()
        heading("Popular right now").assertTopPositionInRootIsEqualTo(144.dp)

        compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        compose.waitForIdle()
        heading("Action").assertTopPositionInRootIsEqualTo(144.dp)

        repeat(8) { compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) } }
        compose.waitForIdle()
        heading("Action").assertTopPositionInRootIsEqualTo(144.dp)
    }

    @Test
    fun rowsScrolledAwayDoNotShowBehindTheTitleAndGenres() {
        show()
        val before = titleBand()

        compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        compose.waitForIdle()

        assertEquals(before, titleBand())
    }

    /** What's drawn across the screen from the top to just under the genres. */
    private fun titleBand(): List<Color> {
        val pixels = compose.onRoot().captureToImage().toPixelMap()
        val bottom = with(compose.density) { 130.dp.roundToPx() }
        return (0 until bottom step 2).flatMap { y -> (0 until pixels.width step 2).map { x -> pixels[x, y] } }
    }

    @Test
    fun eachRowEndsInSeeMoreForThatRow() {
        show()

        listOf(season, action, romance).forEach { row ->
            repeat(8) { compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) } }
            compose.onNode(hasText("See more") and isFocused()).assertExists()
            compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
            compose.runOnIdle { assertEquals(row, seenMore.last()) }
            compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        }
    }

    // Every row has a See more, so focus has to know which one it left from.
    @Test
    fun focusReturnsToTheSeeMoreItLeftFrom() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { NeoTheme { DiscoverScreen(loaded, onSeeMore = { seenMore += it }) } }
        compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        repeat(8) { compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) } }

        restoration.emulateSavedInstanceStateRestore()

        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.runOnIdle { assertEquals(listOf<DiscoverRow>(action), seenMore) }
    }

    // As after Back from Details: the screen is made again from what it saved.
    @Test
    fun focusReturnsToThePosterItLeftFrom() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { NeoTheme { DiscoverScreen(loaded) } }
        compose.onRoot().performKeyInput {
            pressKey(Key.DirectionDown)
            pressKey(Key.DirectionRight)
        }
        compose.onNodeWithTag(detailsPosterTag(101)).assertIsFocused()

        restoration.emulateSavedInstanceStateRestore()

        compose.onNodeWithTag(detailsPosterTag(101)).assertIsFocused()
    }

    @Test
    fun aLoadingRowPulsesInItsPlace() {
        show(loaded.copy(rows = loaded.rows + (season to RowState.Loading)))

        heading("Popular right now").assertExists()
        compose.onNodeWithTag(DISCOVER_SKELETON_TAG).assertExists()
        // Focus starts on the first row that has loaded.
        compose.onNodeWithTag(detailsPosterTag(100)).assertIsFocused()
    }

    @Test
    fun aRowThatFailedIsLeftOut() {
        show(loaded.copy(rows = loaded.rows + (action to RowState.Failed)))

        heading("Action").assertDoesNotExist()
        assertTrue(compose.onAllNodesWithTag(detailsPosterTag(100)).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun offlineDiscoverSaysSoAsHomeDoes() {
        show(loaded.copy(offline = true))

        compose.onNodeWithText("You’re offline").assertExists()
    }
}
