package ani.saikou.neo.tv.search

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertLeftPositionInRootIsEqualTo
import androidx.compose.ui.test.assertTopPositionInRootIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import ani.saikou.neo.shared.catalogue.LoadProblem
import ani.saikou.neo.shared.catalogue.SearchFilter
import ani.saikou.neo.shared.search.SearchGenre
import ani.saikou.neo.shared.search.SearchResults
import ani.saikou.neo.shared.search.SearchState
import ani.saikou.neo.tv.home.card
import ani.saikou.neo.tv.home.posterTag
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.LocalReportThis
import ani.saikou.neo.tv.ui.REPORT_THIS_TAG
import ani.saikou.neo.tv.ui.ReportThis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class SearchScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val found = SearchState("fri", SearchResults.Found("fri", List(8) { card(it) }))
    private val typed = mutableListOf<String>()
    private val opened = mutableListOf<Int>()
    private val genres = mutableListOf<SearchGenre>()
    private val filters = mutableListOf<SearchFilter>()
    private val recentChosen = mutableListOf<String>()
    private val fiveRecent = listOf("frieren", "sakamoto days", "the apothecary diaries", "one piece", "dandadan")

    private fun show(
        state: SearchState = SearchState(),
        canReport: Boolean = false,
    ) = show(canReport) { state }

    private fun show(
        canReport: Boolean = false,
        state: () -> SearchState,
    ) {
        compose.setContent {
            NeoTheme {
                val report: ReportThis? = if (canReport) ReportThis { _, _ -> } else null
                CompositionLocalProvider(LocalReportThis provides report) {
                    SearchScreen(
                        state = state(),
                        onType = { typed += it.toString() },
                        onDelete = { typed += "delete" },
                        onClear = { typed += "clear" },
                        onRetry = { typed += "retry" },
                        onOpen = { opened += it },
                        onGenre = { genres += it },
                        onFilter = { filters += it },
                        onRecent = { recentChosen += it },
                    )
                }
            }
        }
    }

    private fun press(
        key: Key,
        times: Int = 1,
    ) = repeat(times) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    // The keyboard and results are centred together: 240 dp of keys, 32 dp apart from 560 dp of results.
    @Test
    fun theKeyboardSitsLeftOfTheResults() {
        show(found)

        // "Search anime" is a heading like the results', so the field lines up with the first row of results.
        compose
            .onNodeWithText("Search anime")
            .assertLeftPositionInRootIsEqualTo(112.dp)
            .assertTopPositionInRootIsEqualTo(27.dp)
            .assertHeightIsEqualTo(28.dp)
        compose.onNodeWithTag(keyTag('a')).assertLeftPositionInRootIsEqualTo(112.dp).assertTopPositionInRootIsEqualTo(127.dp)
        compose.onNodeWithText("Results for “fri”").assertLeftPositionInRootIsEqualTo(372.dp).assertTopPositionInRootIsEqualTo(27.dp)
        // The chips sit under the heading, the posters under them.
        compose.onNodeWithTag(filterTag(SearchFilter.ALL)).assertLeftPositionInRootIsEqualTo(372.dp).assertTopPositionInRootIsEqualTo(69.dp)
        compose.onNodeWithTag(posterTag(0)).assertLeftPositionInRootIsEqualTo(372.dp).assertTopPositionInRootIsEqualTo(119.dp)
        // Four posters a row, spread over the width.
        compose.onNodeWithTag(posterTag(3)).assertLeftPositionInRootIsEqualTo(786.dp)
    }

    // A focused poster grows, rings and glows, so the results leave room for it on every side.
    @Test
    fun resultsLeaveRoomForAFocusedPoster() {
        show(found)

        compose.onNodeWithTag(RESULTS_TAG).assertLeftPositionInRootIsEqualTo(358.dp).assertTopPositionInRootIsEqualTo(105.dp)
    }

    // Rows scrolled up fade out under the chips, and the focused row rests below the fade.
    @Test
    fun aScrolledRowRestsBelowTheFade() {
        show(SearchState("fri", SearchResults.Found("fri", List(24) { card(it) })))

        press(Key.DirectionRight, times = 6)
        press(Key.DirectionDown)

        compose.onNodeWithTag(posterTag(4)).assertIsFocused().assertTopPositionInRootIsEqualTo(127.dp)
    }

    @Test
    fun theLastRowEndsAboveTheSafeArea() {
        show(SearchState("fri", SearchResults.Found("fri", List(24) { card(it) })))

        press(Key.DirectionRight, times = 6)
        press(Key.DirectionDown, times = 5)

        compose.onNodeWithTag(posterTag(20)).assertIsFocused()
        val bottom = compose.onNodeWithTag(posterTag(20)).getUnclippedBoundsInRoot().bottom
        assertTrue("Last row ends at $bottom", bottom <= 513.dp)
    }

    @Test
    fun upFromTheTopKeysStaysOnTheKeys() {
        show(found)
        compose.onNodeWithTag(keyTag('a')).assertIsFocused()

        // It jumped across to the filters (#364).
        press(Key.DirectionRight, times = 5)
        press(Key.DirectionUp)
        compose.onNodeWithTag(keyTag('f')).assertIsFocused()

        press(Key.DirectionRight)
        compose.onNodeWithTag(posterTag(0)).assertIsFocused()
    }

    @Test
    fun startsOnTheFirstKeyAndTypesWithTheRemote() {
        show()

        compose.onNodeWithTag(keyTag('a')).assertIsFocused()
        press(Key.DirectionRight, times = 5)
        press(Key.DirectionCenter)
        press(Key.DirectionDown, times = 6)
        press(Key.DirectionCenter)

        assertEquals(listOf("f", "clear"), typed)
    }

    @Test
    fun theQueryShowsInTheField() {
        show(found)

        compose.onNodeWithText("fri").assertExists()
    }

    @Test
    fun selectingAResultOpensIt() {
        show(found)

        press(Key.DirectionRight, times = 6)
        compose.onNodeWithTag(posterTag(0)).assertIsFocused()
        press(Key.DirectionCenter)

        assertEquals(listOf(0), opened)
    }

    @Test
    fun allIsChosenToBeginWith() {
        show(found)

        compose.onNodeWithTag(filterTag(SearchFilter.ALL)).assertIsSelected()
        compose.onNodeWithText("Airing now").assertIsNotSelected()
    }

    @Test
    fun choosingAChipFiltersTheSearch() {
        show(found.copy(filter = SearchFilter.MOVIES))

        press(Key.DirectionRight, times = 6)
        press(Key.DirectionUp)
        // Up from the results lands on the chosen chip.
        compose.onNodeWithTag(filterTag(SearchFilter.MOVIES)).assertIsFocused()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)

        assertEquals(listOf(SearchFilter.AIRING), filters)
    }

    @Test
    fun aChipKeepsFocusWhenItsSearchFindsNothing() {
        var state by mutableStateOf(found.copy(filter = SearchFilter.MOVIES))
        show { state }
        press(Key.DirectionRight, times = 6)
        press(Key.DirectionUp)

        state = SearchState("fri", SearchResults.Found("fri", emptyList()), SearchFilter.MOVIES)
        compose.waitForIdle()

        compose.onNodeWithTag(filterTag(SearchFilter.MOVIES)).assertIsFocused()
    }

    @Test
    fun theChosenChipShowsWhileItsResultsLoad() {
        show(SearchState("fri", SearchResults.Loading, SearchFilter.TV))

        compose.onNodeWithTag(filterTag(SearchFilter.TV)).assertIsSelected()
    }

    // Finding nothing at all is no use narrowing, but a filter that found nothing can be changed back.
    @Test
    fun aFilterThatFoundNothingCanBeChangedBack() {
        show(SearchState("frieren", SearchResults.Found("frieren", emptyList()), SearchFilter.MOVIES))

        compose.onNodeWithTag(filterTag(SearchFilter.MOVIES)).assertIsSelected()
        compose.onNodeWithTag(filterTag(SearchFilter.ALL)).assertExists()
        // Not a spelling mistake, so no spelling hint and no genres.
        compose.onNodeWithText("Nothing for “frieren” in Movies").assertExists()
        compose.onNodeWithText("Choose All to see every result.").assertExists()
        compose.onNodeWithText("Or try a genre").assertDoesNotExist()
    }

    @Test
    fun beforeTypingGenresGiveSomewhereToStart() {
        show()

        compose.onNodeWithText("Slice of Life").assertExists()
        // The top keys sit level with the second row of tiles.
        press(Key.DirectionRight, times = 6)
        press(Key.DirectionUp)
        press(Key.DirectionCenter)

        assertEquals(listOf(SearchGenre.ACTION), genres)
    }

    @Test
    fun noResultsSaysSoAndOffersGenres() {
        show(SearchState("sakamota dyas", SearchResults.Found("sakamota dyas", emptyList())))

        compose.onNodeWithText("Nothing called “sakamota dyas”").assertTopPositionInRootIsEqualTo(27.dp)
        compose.onNodeWithText("Or try a genre").assertExists()
        compose.onNodeWithText("Comedy").assertExists()
        compose.onNodeWithTag(filterTag(SearchFilter.ALL)).assertDoesNotExist()
    }

    @Test
    fun noResultsSuggestsTheShowYouMeant() {
        show(SearchState("sakamota dyas", SearchResults.Found("sakamota dyas", emptyList(), suggestion = card(7))))

        compose.onNodeWithText("Did you mean").assertExists()
        // Under the heading and the hint, each the design's height, 14 dp apart.
        compose.onNodeWithTag(SUGGESTION_TAG).assertTopPositionInRootIsEqualTo(105.dp)
        press(Key.DirectionRight, times = 6)
        compose.onNodeWithTag(SUGGESTION_TAG).assertIsFocused()
        press(Key.DirectionCenter)

        assertEquals(listOf(7), opened)
    }

    @Test
    fun aFailedSearchOffersTryAgain() {
        show(SearchState("fri", SearchResults.Failed(LoadProblem.OTHER)))

        press(Key.DirectionRight, times = 6)
        compose.onNodeWithText("Try again").assertIsFocused()
        press(Key.DirectionCenter)

        assertEquals(listOf("retry"), typed)
    }

    // A report can't be sent offline, and there's nothing to report.
    @Test
    fun noInternetOnlyOffersTryAgain() {
        show(SearchState("fri", SearchResults.Failed(LoadProblem.NO_NETWORK)), canReport = true)

        compose.onNodeWithText("Try again").assertExists()
        compose.onNodeWithTag(REPORT_THIS_TAG).assertDoesNotExist()
    }

    @Test
    fun otherProblemsCanBeReported() {
        var problem by mutableStateOf(LoadProblem.OTHER)
        show(canReport = true) { SearchState("fri", SearchResults.Failed(problem)) }
        compose.onNodeWithTag(REPORT_THIS_TAG).assertExists()

        problem = LoadProblem.RATE_LIMITED
        compose.onNodeWithTag(REPORT_THIS_TAG).assertExists()
    }

    // Results for the last query stay while the next one loads, under what's typed now.
    @Test
    fun theHeadingNamesWhatsTyped() {
        show(SearchState("frie", SearchResults.Found("fri", List(8) { card(it) })))

        compose.onNodeWithText("Results for “frie”").assertExists()
    }

    @Test
    fun eachProblemHasItsOwnMessage() {
        var problem by mutableStateOf(LoadProblem.NO_NETWORK)
        show { SearchState("fri", SearchResults.Failed(problem)) }

        compose.onNodeWithText("No internet connection").assertExists()
        compose.onNodeWithText("Check the TV’s Wi-Fi or cable, then try again.").assertExists()

        problem = LoadProblem.RATE_LIMITED
        compose.onNodeWithText("AniList is busy").assertExists()
        compose.onNodeWithText("It’s had a lot of requests from this TV. Wait a minute, then try again.").assertExists()

        problem = LoadProblem.OTHER
        compose.onNodeWithText("Couldn’t search").assertExists()
        compose.onNodeWithText("AniList didn’t answer. Try again in a moment.").assertExists()
    }

    // Try again stays in one place whatever went wrong, so it keeps focus when a second try fails differently.
    @Test
    fun tryAgainKeepsFocusWhenTheProblemChanges() {
        var problem by mutableStateOf(LoadProblem.NO_NETWORK)
        show { SearchState("fri", SearchResults.Failed(problem)) }
        press(Key.DirectionRight, times = 6)
        compose.onNodeWithText("Try again").assertIsFocused()

        problem = LoadProblem.RATE_LIMITED
        compose.waitForIdle()

        compose.onNodeWithText("Try again").assertIsFocused()
    }

    // Under the keys: a label, then the searches as chips, the newest first.
    @Test
    fun recentSearchesShowUnderTheKeyboard() {
        show(SearchState(recent = listOf("frieren", "one piece")))

        compose
            .onNodeWithText("Recent searches")
            .assertLeftPositionInRootIsEqualTo(112.dp)
            .assertTopPositionInRootIsEqualTo(417.dp)
            .assertHeightIsEqualTo(18.dp)
        compose.onNodeWithTag(recentTag(0)).assertLeftPositionInRootIsEqualTo(112.dp).assertTopPositionInRootIsEqualTo(441.dp)
        compose.onNodeWithText("frieren").assertExists()
        compose.onNodeWithText("one piece").assertExists()
    }

    @Test
    fun withNoRecentSearchesThereIsNoLabel() {
        show()

        compose.onNodeWithText("Recent searches").assertDoesNotExist()
    }

    // Down from any key under them lands on the newest search, not the one nearest.
    @Test
    fun downFromTheKeysChoosesARecentSearch() {
        show(SearchState(recent = listOf("frieren", "one piece")))

        press(Key.DirectionRight, times = 5)
        press(Key.DirectionDown, times = 7)
        compose.onNodeWithTag(recentTag(0)).assertIsFocused()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)

        assertEquals(listOf("one piece"), recentChosen)
    }

    // Long searches wrap onto a second line at most; the rest wait off screen rather than below the safe area.
    @Test
    fun recentSearchesEndAboveTheSafeArea() {
        show(SearchState(recent = fiveRecent))

        val safeBottom = with(compose.density) { 513.dp.toPx() }
        fiveRecent.indices.forEach { index ->
            compose.onAllNodesWithTag(recentTag(index)).fetchSemanticsNodes().forEach { node ->
                assertTrue("Recent search $index ends at ${node.boundsInRoot.bottom}", node.boundsInRoot.bottom <= safeBottom)
            }
        }
        compose.onNodeWithTag(recentTag(0)).assertExists()
    }
}
