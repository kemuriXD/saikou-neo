package ani.saikou.neo.tv.discover

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import ani.saikou.neo.shared.catalogue.AnimeSeason
import ani.saikou.neo.shared.catalogue.GenreFilter
import ani.saikou.neo.shared.catalogue.ShowFormat
import ani.saikou.neo.shared.home.More
import ani.saikou.neo.shared.home.SeeMoreState
import ani.saikou.neo.shared.search.SearchGenre
import ani.saikou.neo.tv.home.card
import ani.saikou.neo.tv.home.posterTag
import ani.saikou.neo.tv.theme.NeoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class GenreScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val shows = List(24) { card(it) }
    private var state by mutableStateOf(SeeMoreState(shows, More.Ready))
    private val filters = mutableListOf<GenreFilter>()
    private var retries = 0

    private fun show(first: SeeMoreState = state) {
        state = first
        compose.setContent {
            NeoTheme {
                GenreScreen(
                    SearchGenre.ROMANCE,
                    state,
                    years = (2026 downTo 1960).toList(),
                    onOpen = {},
                    onLoadMore = {},
                    onRetry = {
                        retries++
                        state = state.copy(more = More.Loading, problem = null)
                    },
                    // As the ViewModel does: the shows go while the filtered ones load.
                    onFilter = {
                        filters += it
                        state = SeeMoreState(filter = it)
                    },
                )
            }
        }
        compose.waitForIdle()
    }

    private fun press(
        key: Key,
        times: Int = 1,
    ) = repeat(times) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun assertFocusOn(text: String) = compose.onNode(hasText(text) and isFocused()).assertExists()

    /** From the first poster to the season pill, then [right] more. */
    private fun toPill(right: Int = 0) {
        press(Key.DirectionRight, times = 2)
        press(Key.DirectionUp)
        press(Key.DirectionLeft, times = 3)
        press(Key.DirectionRight, times = right)
    }

    @Test
    fun startsOnTheFirstShowWithEveryFilterOpen() {
        show()

        compose.onNodeWithTag(posterTag(0)).assertIsFocused()
        listOf("Romance", "Any season", "Any year", "Any format").forEach { compose.onNodeWithText(it).assertExists() }
    }

    @Test
    fun upFromTheFirstRowReachesThePills() {
        show()

        press(Key.DirectionUp)

        compose.onNode(isFocused() and (hasText("Any season") or hasText("Any year") or hasText("Any format"))).assertExists()
    }

    // The year is on its pill already.
    @Test
    fun withAYearPickedTheShowsHaveTheirEpisodesInItsPlace() {
        state =
            SeeMoreState(
                shows.map { it.copy(format = "TV", episodes = 12, seasonYear = 2026) },
                More.Done,
                filter = GenreFilter(year = 2026),
            )
        show()

        compose.onAllNodesWithText("TV · 12 episodes").onFirst().assertExists()
        compose.onNodeWithText("TV · 2026").assertDoesNotExist()
    }

    @Test
    fun downFromAPillReturnsToThePosterLeft() {
        show()
        press(Key.DirectionRight, times = 2)
        press(Key.DirectionUp)

        press(Key.DirectionDown)

        compose.onNodeWithTag(posterTag(2)).assertIsFocused()
    }

    @Test
    fun downAfterFilteringReachesTheFirstShow() {
        show()
        toPill(right = 1)
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        state = state.copy(items = shows, more = More.Done)
        compose.waitForIdle()

        press(Key.DirectionDown)

        compose.onNodeWithTag(posterTag(0)).assertIsFocused()
    }

    @Test
    fun downWhileLoadingReachesTheFirstShowOnceItIsThere() {
        show()
        toPill(right = 1)
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)

        press(Key.DirectionDown)
        assertFocusOn("2026")
        state = state.copy(items = shows, more = More.Done)
        compose.waitForIdle()

        compose.onNodeWithTag(posterTag(0)).assertIsFocused()
    }

    @Test
    fun downFromAPillReachesClearFilters() {
        show(SeeMoreState(emptyList(), More.Done, filter = GenreFilter(year = 1974)))
        press(Key.DirectionUp)
        press(Key.DirectionLeft, times = 2)
        assertFocusOn("Any season")

        press(Key.DirectionDown)

        assertFocusOn("Clear filters")
    }

    @Test
    fun choosingASeasonFiltersAndReturnsFocusToItsPill() {
        show()
        toPill()
        assertFocusOn("Any season")

        press(Key.DirectionCenter)
        // On the current choice, with the seasons in order under it.
        assertFocusOn("Any season")
        press(Key.DirectionDown, times = 4)
        press(Key.DirectionCenter)

        assertEquals(listOf(GenreFilter(season = AnimeSeason.FALL)), filters)
        assertFocusOn("Fall")

        // The filtered shows come in without taking focus.
        state = state.copy(items = shows, more = More.Done)
        compose.waitForIdle()
        assertFocusOn("Fall")
    }

    @Test
    fun filtersCombine() {
        show(SeeMoreState(shows, More.Ready, filter = GenreFilter(season = AnimeSeason.FALL)))
        toPill(right = 1)

        press(Key.DirectionCenter)
        press(Key.DirectionDown, times = 3)
        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)

        assertEquals(GenreFilter(AnimeSeason.FALL, 2024, ShowFormat.TV), filters.last())
    }

    @Test
    fun theYearPanelOpensOnTheYearSet() {
        show(SeeMoreState(shows, More.Ready, filter = GenreFilter(year = 1975)))
        toPill(right = 1)

        press(Key.DirectionCenter)
        assertFocusOn("1975")
        press(Key.DirectionDown)
        assertFocusOn("1974")
    }

    @Test
    fun backClosesThePanelAndChangesNothing() {
        show()
        toPill(right = 2)
        press(Key.DirectionCenter)
        press(Key.DirectionDown)

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()

        assertFocusOn("Any format")
        assertEquals(emptyList<GenreFilter>(), filters)
    }

    @Test
    fun theListFollowsTheChoiceFocusRestsOn() {
        show()
        toPill()
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()

        assertEquals(listOf(GenreFilter(season = AnimeSeason.WINTER)), filters)
        // The shows coming in leave focus in the panel.
        state = state.copy(items = shows, more = More.Done)
        compose.waitForIdle()
        assertFocusOn("Winter")
        press(Key.DirectionCenter)
        assertEquals(1, filters.size)
    }

    @Test
    fun backPutsBackTheFilterAfterLookingAtAnother() {
        show()
        toPill()
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()

        assertEquals(listOf(GenreFilter(season = AnimeSeason.WINTER), GenreFilter.NONE), filters)
        assertFocusOn("Any season")
    }

    @Test
    fun nothingMatchingNamesTheSeasonAndYear() {
        show(SeeMoreState(emptyList(), More.Done, filter = GenreFilter(AnimeSeason.FALL, 1974)))

        compose.onNodeWithText("No romance shows from Fall 1974").assertExists()
    }

    @Test
    fun nothingMatchingAFormatSaysSoOfTheFilters() {
        show(SeeMoreState(emptyList(), More.Done, filter = GenreFilter(year = 1974, format = ShowFormat.TV)))

        compose.onNodeWithText("No romance shows fit these filters").assertExists()
    }

    @Test
    fun nothingMatchingOffersToClearTheFilters() {
        show(SeeMoreState(emptyList(), More.Done, filter = GenreFilter(year = 1974)))

        compose.onNodeWithText("No romance shows from 1974").assertExists()
        assertFocusOn("Clear filters")
        press(Key.DirectionCenter)
        assertEquals(listOf(GenreFilter.NONE), filters)

        state = state.copy(items = shows, more = More.Ready)
        compose.waitForIdle()
        compose.onNodeWithTag(posterTag(0)).assertIsFocused()
    }

    // The button goes as the page loads again, so focus needs somewhere to land.
    @Test
    fun tryingAgainAfterAFilterFailedLandsOnTheFirstShow() {
        show()
        toPill()
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        state = state.copy(more = More.Failed)
        compose.waitForIdle()

        assertFocusOn("Try again")
        press(Key.DirectionCenter)
        assertEquals(1, retries)
        state = state.copy(items = shows, more = More.Ready)
        compose.waitForIdle()

        compose.onNodeWithTag(posterTag(0)).assertIsFocused()
    }

    @Test
    fun yearsRunFromThisOneBackAndTakeInNextYearWithUnairedAnimeShown() {
        assertEquals(listOf(2026, 2025), genreYears(2026, showUnaired = false).take(2))
        assertEquals(listOf(2027, 2026), genreYears(2026, showUnaired = true).take(2))
        assertEquals(1960, genreYears(2026, showUnaired = false).last())
    }

    // The year's pill isn't the first on screen, so focus can't end up on it by default.
    @Test
    fun choosingAYearReturnsFocusToItsPill() {
        show()
        toPill(right = 1)
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)

        assertEquals(listOf(GenreFilter(year = 2026)), filters)
        assertFocusOn("2026")
        press(Key.DirectionRight)
        assertFocusOn("Any format")
    }

    @Test
    fun aPanelOpenedAgainWhileItClosesTakesFocus() {
        show()
        toPill(right = 1)
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        compose.mainClock.autoAdvance = false
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        repeat(3) { compose.mainClock.advanceTimeByFrame() }
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        repeat(3) { compose.mainClock.advanceTimeByFrame() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()

        press(Key.DirectionDown)
        assertFocusOn("2025")
    }

    @Test
    fun postersDoNotTakeFocusFromAPillMovedTo() {
        show(SeeMoreState())
        // The first press only brings focus in.
        press(Key.DirectionRight, times = 3)
        assertFocusOn("Any format")

        state = SeeMoreState(shows, More.Ready)
        compose.waitForIdle()

        assertFocusOn("Any format")
    }

    // Otherwise a press meant for the next filter would clear them all.
    @Test
    fun nothingMatchingLeavesFocusOnAPillMovedTo() {
        show()
        toPill(right = 1)
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        press(Key.DirectionRight)

        state = state.copy(more = More.Done)
        compose.waitForIdle()

        assertFocusOn("Any format")
    }

    @Test
    fun theSeasonPillKeepsFocusWhenAniListStopsAnsweringUnderItsPanel() {
        show()
        toPill()
        press(Key.DirectionCenter)
        state = state.copy(saved = true)
        compose.waitForIdle()

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()

        assertFocusOn("Any season")
    }

    // The backup copy has no seasons.
    @Test
    fun whileAniListIsNotAnsweringTheSeasonCannotBeChosen() {
        show(SeeMoreState(shows, More.Ready, saved = true))
        toPill()

        assertFocusOn("Any year")
    }

    @Test
    fun aSeasonAlreadySetCanStillBeCleared() {
        show(SeeMoreState(shows, More.Ready, filter = GenreFilter(season = AnimeSeason.FALL), saved = true))
        toPill()

        assertFocusOn("Fall")
    }
}
