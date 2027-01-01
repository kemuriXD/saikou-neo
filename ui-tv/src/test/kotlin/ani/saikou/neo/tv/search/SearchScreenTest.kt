package ani.saikou.neo.tv.search

import android.view.inputmethod.InputMethodInfo
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.annotation.OptIn
import androidx.compose.foundation.Image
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
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import ani.saikou.neo.shared.catalogue.LoadProblem
import ani.saikou.neo.shared.catalogue.SearchFilter
import ani.saikou.neo.shared.home.Logo
import ani.saikou.neo.shared.home.RestedShow
import ani.saikou.neo.shared.search.SearchGenre
import ani.saikou.neo.shared.search.SearchResults
import ani.saikou.neo.shared.search.SearchState
import ani.saikou.neo.tv.details.detailsPosterTag
import ani.saikou.neo.tv.home.card
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.LocalReportThis
import ani.saikou.neo.tv.ui.REPORT_THIS_TAG
import ani.saikou.neo.tv.ui.ReportThis
import ani.saikou.neo.tv.ui.fakeImages
import ani.saikou.neo.tv.ui.forgetFakeImages
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class SearchScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @After
    fun forgetImages() = forgetFakeImages()

    private val found = SearchState("fri", SearchResults.Found("fri", List(8) { card(it) }))
    private val typed = mutableListOf<String>()
    private val texts = mutableListOf<String>()
    private val opened = mutableListOf<Int>()
    private val genres = mutableListOf<SearchGenre>()
    private val filters = mutableListOf<SearchFilter>()
    private val recentChosen = mutableListOf<String>()
    private val fiveRecent = listOf("frieren", "sakamoto days", "the apothecary diaries", "one piece", "dandadan")

    private fun show(
        state: SearchState = SearchState(),
        canReport: Boolean = false,
        onKeys: Boolean = true,
    ) = show(canReport, onKeys) { state }

    /** Shows Search, and moves down from the field to the first of our keys unless told not to. */
    private fun show(
        canReport: Boolean = false,
        onKeys: Boolean = true,
        state: () -> SearchState,
    ) {
        compose.setContent {
            NeoTheme {
                val report: ReportThis? = if (canReport) ReportThis { _, _ -> } else null
                CompositionLocalProvider(LocalReportThis provides report) {
                    SearchScreen(
                        state = state(),
                        onText = { texts += it },
                        onSearch = { typed += "search" },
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
        if (onKeys) press(Key.DirectionDown)
    }

    private fun press(
        key: Key,
        times: Int = 1,
    ) = repeat(times) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    @Test
    fun theKeysSitLeftOfWhatTheyFind() {
        show(found)

        compose.onNodeWithTag(SEARCH_FIELD_TAG).assertLeftPositionInRootIsEqualTo(112.dp).assertTopPositionInRootIsEqualTo(35.dp)
        compose.onNodeWithTag(keyTag('a')).assertLeftPositionInRootIsEqualTo(112.dp).assertTopPositionInRootIsEqualTo(95.dp)
        compose.onNodeWithTag(filterTag(SearchFilter.ALL)).assertLeftPositionInRootIsEqualTo(414.dp).assertTopPositionInRootIsEqualTo(45.dp)
        compose
            .onNodeWithTag(BEST_MATCH_TAG)
            .assertLeftPositionInRootIsEqualTo(414.dp)
            .assertTopPositionInRootIsEqualTo(93.dp)
            .assertHeightIsEqualTo(160.dp)
        // The rest are in a row under it.
        compose.onNodeWithTag(detailsPosterTag(1)).assertLeftPositionInRootIsEqualTo(414.dp)
        compose.onNodeWithTag(detailsPosterTag(0)).assertDoesNotExist()
    }

    @Test
    fun theLastKeysEndInsideTheSafeArea() {
        show(found)

        val bottom = compose.onNodeWithText("Clear").getUnclippedBoundsInRoot().bottom
        assertTrue("The last keys end at $bottom", bottom <= 513.dp)
    }

    @Test
    fun theOtherResultsAreOneDown() {
        show(found)

        press(Key.DirectionRight, times = 6)
        compose.onNodeWithTag(BEST_MATCH_TAG).assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithTag(detailsPosterTag(1)).assertIsFocused()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)

        assertEquals(listOf(2), opened)
    }

    @Test
    fun oneResultNeedsNoRow() {
        show(SearchState("fri", SearchResults.Found("fri", listOf(card(0)))))

        compose.onNodeWithTag(BEST_MATCH_TAG).assertExists()
        compose.onNodeWithText("More results").assertDoesNotExist()
    }

    // The art is for the show it was looked up for, so a newer best match doesn't borrow it.
    @Test
    fun theBestMatchShowsItsOwnLogoOnly() {
        fakeImages(compose.activity, 800, 190)
        val art = RestedShow(card(0), Logo.Image("logo"), "backdrop")
        var best by mutableStateOf(card(0))
        show { SearchState("fri", SearchResults.Found("fri", listOf(best)), best = art) }
        compose.onNodeWithTag(BEST_MATCH_LOGO_TAG, useUnmergedTree = true).assertExists()

        best = card(5)
        compose.onNodeWithTag(BEST_MATCH_LOGO_TAG, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun upFromTheTopKeysGoesToTheField() {
        show(found)
        compose.onNodeWithTag(keyTag('a')).assertIsFocused()

        // It jumped across to the filters (#364).
        press(Key.DirectionRight, times = 5)
        press(Key.DirectionUp)
        compose.onNodeWithTag(SEARCH_FIELD_TAG).assertIsFocused()

        press(Key.DirectionRight)
        compose.onNodeWithTag(filterTag(SearchFilter.ALL)).assertIsFocused()
    }

    @Test
    fun ourKeysAreOneDownAndTypeWithTheRemote() {
        show()

        compose.onNodeWithTag(keyTag('a')).assertIsFocused()
        press(Key.DirectionRight, times = 5)
        press(Key.DirectionCenter)
        press(Key.DirectionDown, times = 8)
        press(Key.DirectionCenter)

        assertEquals(listOf("f", "clear"), typed)
    }

    @Test
    fun accentsAndSymbolsTakeThePlaceOfTheLetters() {
        show()

        press(Key.DirectionDown, times = 7)
        compose.onNodeWithTag(keySetTag(KeySet.LETTERS)).assertIsFocused().assertIsSelected()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        // The key keeps focus, so going back to the letters is one press away.
        compose.onNodeWithTag(keySetTag(KeySet.ACCENTS)).assertIsFocused().assertIsSelected()
        compose.onNodeWithTag(keyTag('a')).assertDoesNotExist()
        compose.onNodeWithTag(keyTag('\u00e9')).assertExists()
        compose.onNodeWithTag(keyTag('1')).assertExists()

        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        compose.onNodeWithTag(keyTag('&')).assertExists()
    }

    @Test
    fun everyKeyOfASetIsDifferent() {
        KeySet.entries.forEach { set ->
            assertEquals(set.name, 30, set.keys.length)
            assertEquals(set.name, 30, set.keys.toSet().size)
        }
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
        compose.onNodeWithTag(BEST_MATCH_TAG).assertIsFocused()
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
        compose.onNodeWithText("Or browse a genre").assertDoesNotExist()
    }

    @Test
    fun beforeTypingGenresGiveSomewhereToStart() {
        show()

        compose.onNodeWithText("Browse a genre").assertExists()
        press(Key.DirectionRight, times = 6)
        compose.onNodeWithTag(genreTag(SearchGenre.ACTION)).assertIsFocused()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)

        assertEquals(listOf(SearchGenre.COMEDY), genres)
    }

    @Test
    fun whatsPopularIsUnderTheGenres() {
        show(SearchState(popular = List(8) { card(it) }))

        press(Key.DirectionRight, times = 6)
        press(Key.DirectionDown, times = 2)
        compose.onNodeWithTag(detailsPosterTag(0)).assertIsFocused()
        press(Key.DirectionCenter)

        assertEquals(listOf(0), opened)
    }

    @Test
    fun noResultsSaysSoAndOffersGenres() {
        show(SearchState("sakamota dyas", SearchResults.Found("sakamota dyas", emptyList())))

        compose.onNodeWithText("Nothing called “sakamota dyas”").assertTopPositionInRootIsEqualTo(45.dp)
        compose.onNodeWithText("Or browse a genre").assertExists()
        compose.onNodeWithText("Comedy").assertExists()
        compose.onNodeWithTag(filterTag(SearchFilter.ALL)).assertDoesNotExist()
    }

    @Test
    fun noResultsSuggestsTheShowYouMeant() {
        show(SearchState("sakamota dyas", SearchResults.Found("sakamota dyas", emptyList(), suggestion = card(7))))

        compose.onNodeWithText("Did you mean").assertExists()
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

    @Test
    fun eachProblemHasItsOwnMessage() {
        var problem by mutableStateOf(LoadProblem.NO_NETWORK)
        show { SearchState("fri", SearchResults.Failed(problem)) }

        compose.onNodeWithText("You’re offline").assertExists()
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

    @Test
    fun recentSearchesComeFirst() {
        show(SearchState(recent = listOf("frieren", "one piece")))

        compose.onNodeWithText("Recent").assertLeftPositionInRootIsEqualTo(414.dp).assertTopPositionInRootIsEqualTo(45.dp)
        compose.onNodeWithTag(recentTag(0)).assertLeftPositionInRootIsEqualTo(414.dp)
        press(Key.DirectionRight, times = 6)
        compose.onNodeWithTag(recentTag(0)).assertIsFocused()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)

        assertEquals(listOf("one piece"), recentChosen)
    }

    // The pill goes once it's pressed, so focus waits on the field and then goes to what the search found.
    @Test
    fun aRecentSearchLeadsToItsBestMatch() {
        var state by mutableStateOf(SearchState(recent = listOf("fri")))
        show { state }
        press(Key.DirectionRight, times = 6)
        press(Key.DirectionCenter)

        state = SearchState("fri", SearchResults.Loading)
        compose.waitForIdle()
        compose.onNodeWithTag(SEARCH_FIELD_TAG).assertIsFocused()
        state = found
        compose.waitForIdle()

        compose.onNodeWithTag(BEST_MATCH_TAG).assertIsFocused()
    }

    @Test
    fun usingTheRemoteMeanwhileKeepsFocusWhereItIs() {
        var state by mutableStateOf(SearchState(recent = listOf("fri")))
        show { state }
        press(Key.DirectionRight, times = 6)
        press(Key.DirectionCenter)
        state = SearchState("fri", SearchResults.Loading)
        press(Key.DirectionDown)

        state = found
        compose.waitForIdle()

        compose.onNodeWithTag(keyTag('a')).assertIsFocused()
    }

    @Test
    fun withNoRecentSearchesThereIsNoLabel() {
        show()

        compose.onNodeWithText("Recent").assertDoesNotExist()
    }

    // As many as fit on one line; the older ones are left out.
    @Test
    fun recentSearchesStayOnOneLine() {
        show(SearchState(recent = fiveRecent))

        val top = compose.onNodeWithTag(recentTag(0)).getUnclippedBoundsInRoot().top
        fiveRecent.indices.forEach { index ->
            compose.onAllNodesWithTag(recentTag(index)).fetchSemanticsNodes().forEach { node ->
                val bounds = node.boundsInRoot
                assertEquals(with(compose.density) { top.toPx() }, bounds.top, 1f)
                assertTrue("Recent search $index ends at ${bounds.right}", bounds.right <= with(compose.density) { 912.dp.toPx() })
            }
        }
    }

    private val imm get() = compose.activity.getSystemService(InputMethodManager::class.java)

    private fun giveTheTvAKeyboard() =
        shadowOf(imm).setEnabledInputMethodInfoList(listOf(InputMethodInfo("com.example.keyboard", "Keyboard", "Keyboard", null)))

    @Test
    @Config(sdk = [29])
    fun okOnTheFieldOpensTheTvsKeyboard() {
        giveTheTvAKeyboard()
        show(onKeys = false)

        compose.onNodeWithTag(SEARCH_FIELD_TAG).assertIsFocused()
        assertEquals(false, shadowOf(imm).isSoftInputVisible)
        press(Key.DirectionCenter)

        assertEquals(true, shadowOf(imm).isSoftInputVisible)
        compose.onNodeWithTag(SEARCH_FIELD_TAG).assertIsFocused()
    }

    @Test
    @Config(sdk = [29])
    fun withNoKeyboardOnTheTvOkGoesToOurKeys() {
        shadowOf(imm).setEnabledInputMethodInfoList(emptyList())
        show(onKeys = false)

        press(Key.DirectionCenter)

        assertEquals(false, shadowOf(imm).isSoftInputVisible)
        compose.onNodeWithTag(keyTag('a')).assertIsFocused()
    }

    @Test
    fun whatTheTvsKeyboardTypesIsSentAsItChanges() {
        show(onKeys = false)

        compose.onNodeWithTag(SEARCH_FIELD_TAG).performTextInput("fri")
        compose.waitForIdle()
        assertEquals("fri", texts.last())

        compose.onNodeWithTag(SEARCH_FIELD_TAG).performTextReplacement("frieren")
        compose.waitForIdle()
        assertEquals("frieren", texts.last())
    }

    @Test
    fun spacesAloneAreNotTyped() {
        show(onKeys = false)

        compose.onNodeWithTag(SEARCH_FIELD_TAG).performTextInput("  ")
        compose.waitForIdle()

        assertEquals("", texts.last())
    }

    // Both ways of typing work on the same text.
    @Test
    fun theFieldGoesOnFromWhatOurKeysTyped() {
        var state by mutableStateOf(SearchState())
        show { state }
        state = SearchState("fri", SearchResults.Loading)
        compose.waitForIdle()

        press(Key.DirectionUp)
        compose.onNodeWithTag(SEARCH_FIELD_TAG).assertIsFocused().performTextInput("eren")
        compose.waitForIdle()

        assertEquals("frieren", texts.last())
    }

    @Test
    @Config(sdk = [29])
    fun theKeyboardsSearchKeyClosesItAndGoesToTheFirstResult() {
        giveTheTvAKeyboard()
        var state by mutableStateOf(SearchState("frie", SearchResults.Found("fri", listOf(card(3)))))
        show(onKeys = false) { state }
        press(Key.DirectionCenter)

        compose.onNodeWithTag(SEARCH_FIELD_TAG).performImeAction()
        compose.waitForIdle()
        assertEquals(false, shadowOf(imm).isSoftInputVisible)
        assertEquals(listOf("search"), typed)
        // What's there is for an earlier search, so focus waits.
        compose.onNodeWithTag(SEARCH_FIELD_TAG).assertIsFocused()

        state = SearchState("frie", SearchResults.Found("frie", List(3) { card(it) }))
        compose.waitForIdle()
        compose.onNodeWithTag(BEST_MATCH_TAG).assertIsFocused()
    }

    // Letters from a connected keyboard go to the search wherever focus is, and Enter after them searches.
    @Test
    fun aConnectedKeyboardTypesFromAnywhere() {
        show(found)
        compose.onNodeWithTag(keyTag('a')).assertIsFocused()

        press(Key.F)
        press(Key.Backspace)
        press(Key.Spacebar)
        press(Key.Enter)

        assertEquals(listOf("f", "delete", " ", "search"), typed)
    }

    // Some remotes send Enter for OK.
    @Test
    fun enterPressesAKeyWhenNothingWasTyped() {
        show()

        press(Key.Enter)
        press(Key.F)
        press(Key.DirectionRight)
        press(Key.Enter)

        assertEquals(listOf("a", "f", "b"), typed)
    }
}
