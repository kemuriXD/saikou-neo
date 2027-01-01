package ani.saikou.neo.tv.library

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import ani.saikou.neo.shared.account.AniListProfile
import ani.saikou.neo.shared.account.ListStatus
import ani.saikou.neo.shared.catalogue.AnimeTitle
import ani.saikou.neo.shared.catalogue.LoadProblem
import ani.saikou.neo.shared.library.LibraryChoice
import ani.saikou.neo.shared.library.LibraryContent
import ani.saikou.neo.shared.library.LibraryFilter
import ani.saikou.neo.shared.library.LibraryList
import ani.saikou.neo.shared.library.LibraryProfile
import ani.saikou.neo.shared.library.LibraryShow
import ani.saikou.neo.shared.library.LibrarySort
import ani.saikou.neo.shared.library.LibraryState
import ani.saikou.neo.shared.library.ScoreFormat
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
class LibraryScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val account = AniListProfile(7, "Kemuri", null, null)
    private val profile = LibraryProfile(7, "Kemuri", null, null, ScoreFormat.POINT_10, 1284, 21 * 1440)
    private val counts = LibraryList.entries.associateWith { 0 } + (LibraryList.WATCHING to 2)

    private val picked = mutableListOf<LibraryList>()
    private val filtered = mutableListOf<LibraryFilter>()
    private val sorted = mutableListOf<LibrarySort>()
    private val opened = mutableListOf<Int>()
    private var retries = 0
    private var browsed = 0

    private val actions =
        LibraryActions(
            onPick = { picked += it },
            onFilter = { filtered += it },
            onSort = { sorted += it },
            onOpen = { opened += it },
            onRetry = { retries++ },
            onBrowse = { browsed++ },
            onSignIn = {},
        )

    private fun show(
        id: Int,
        title: String,
        progress: Int = 3,
    ) = LibraryShow(id, AnimeTitle(null, title, null), null, ListStatus.WATCHING, progress, 0.0, 12, false, null, null, null)

    private fun screen(
        content: LibraryContent,
        choice: LibraryChoice = LibraryChoice(),
    ) = compose.setContent { NeoTheme { LibraryScreen(LibraryState(choice, content), account, actions, now = { 1_000 }) } }

    private fun ready(
        vararg shows: LibraryShow,
        syncedAt: Long = 1_000,
    ) = LibraryContent.Ready(profile, counts, shows.toList(), syncedAt)

    // The TV's buttons take a press of OK on the focused one, not a touch.
    private fun SemanticsNodeInteraction.press() {
        performSemanticsAction(SemanticsActions.RequestFocus)
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
    }

    @Test
    fun yourNameCountsAndProgressShow() {
        screen(ready(show(1, "Alpha"), show(2, "Beta", progress = 12)))
        compose.onNodeWithText("Kemuri").assertExists()
        compose.onNodeWithText("2 shows · 1,284 episodes · 21 days").assertExists()
        compose.onNodeWithText("E4 of 12").assertExists()
    }

    @Test
    fun theFirstPosterOpensItsDetails() {
        screen(ready(show(1, "Alpha"), show(2, "Beta")))
        compose.onNodeWithTag(libraryPosterTag(1)).press()
        assertEquals(listOf(2), opened)
    }

    @Test
    fun focusStartsOnThePickedList() {
        screen(ready(show(1, "Alpha")))
        compose.waitForIdle()
        compose.onNodeWithTag(libraryListTag(LibraryList.WATCHING)).assertIsFocused()
    }

    @Test
    fun pickingAListAsksForIt() {
        screen(ready(show(1, "Alpha")))
        compose.onNodeWithText("Completed").press()
        assertEquals(listOf(LibraryList.COMPLETED), picked)
    }

    @Test
    fun filtersAndSortAskFromThePanelAndCloseIt() {
        screen(ready(show(1, "Alpha")))
        compose.onNodeWithTag(LIBRARY_ORDER_TAG).press()
        compose.onNodeWithText("Synced with AniList just now").assertExists()
        compose.onNodeWithText("All shows").assertIsFocused()
        compose.onNodeWithText("Airing").press()
        compose.waitForIdle()
        compose.onNodeWithTag(LIBRARY_ORDER_TAG).assertIsFocused().press()
        compose.onNodeWithText("By title").press()
        assertEquals(listOf(LibraryFilter.AIRING), filtered)
        assertEquals(listOf(LibrarySort.TITLE), sorted)
    }

    @Test
    fun anEmptyListSaysSoAndOffersBrowsing() {
        screen(ready(), LibraryChoice(list = LibraryList.PLANNING))
        compose.onNodeWithText("Browse shows").press()
        assertEquals(1, browsed)
    }

    @Test
    fun aFilterThatLeavesNothingIsNotAnEmptyList() {
        screen(ready(), LibraryChoice(filter = LibraryFilter.AIRING))
        compose.onNodeWithText("Nothing matches").assertExists()
        compose.onNodeWithText("Browse shows").assertDoesNotExist()
        compose.onNodeWithText("Show all").press()
        assertEquals(listOf(LibraryFilter.ALL), filtered)
    }

    @Test
    fun loadingShowsItsNoteAndNoCounts() {
        screen(LibraryContent.Loading)
        compose.onNodeWithText("Loading your list…").assertExists()
    }

    @Test
    fun failedOffersTryAgain() {
        screen(LibraryContent.Failed(LoadProblem.OTHER))
        compose.onNodeWithText("AniList isn’t answering").assertExists()
        compose.onNodeWithText("Not synced").assertExists()
        compose.onNodeWithText("Try again").assertIsFocused().press()
        assertEquals(1, retries)
    }

    @Test
    fun anOldSyncSaysHowLongAgo() {
        screen(ready(show(1, "Alpha"), syncedAt = 1_000 - 5 * 60))
        compose.onNodeWithTag(LIBRARY_ORDER_TAG).press()
        compose.onNodeWithText("Synced with AniList 5 minutes ago").assertExists()
    }

    @Test
    fun signedOutLeadsToSignIn() {
        screen(LibraryContent.SignedOut)
        compose.onNodeWithText("Bring your list to the TV").assertExists()
    }

    @Test
    fun changingSortScrollsBackToTheTop() {
        val many = (1..24).map { show(it, "Show $it") }
        var state by mutableStateOf(LibraryState(LibraryChoice(), ready(*many.toTypedArray())))
        compose.setContent { NeoTheme { LibraryScreen(state, account, actions, now = { 1_000 }) } }
        compose.onNodeWithTag(LIBRARY_GRID_TAG).performScrollToIndex(23)
        compose.onNodeWithTag(libraryPosterTag(0)).assertIsNotDisplayed()
        state = LibraryState(LibraryChoice(sort = LibrarySort.TITLE), ready(*many.reversed().toTypedArray()))
        compose.waitForIdle()
        compose.onNodeWithTag(libraryPosterTag(0)).assertIsDisplayed()
    }
}
