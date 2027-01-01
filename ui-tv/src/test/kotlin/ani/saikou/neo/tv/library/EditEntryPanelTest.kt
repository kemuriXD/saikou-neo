package ani.saikou.neo.tv.library

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import ani.saikou.neo.shared.account.AniListProfile
import ani.saikou.neo.shared.account.EntryDate
import ani.saikou.neo.shared.account.ListStatus
import ani.saikou.neo.shared.catalogue.AnimeTitle
import ani.saikou.neo.shared.library.EditDraft
import ani.saikou.neo.shared.library.EntryDetails
import ani.saikou.neo.shared.library.LibraryChoice
import ani.saikou.neo.shared.library.LibraryContent
import ani.saikou.neo.shared.library.LibraryList
import ani.saikou.neo.shared.library.LibraryProfile
import ani.saikou.neo.shared.library.LibraryShow
import ani.saikou.neo.shared.library.LibraryState
import ani.saikou.neo.shared.library.ScoreFormat
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.listStatusTag
import ani.saikou.neo.tv.ui.today
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class EditEntryPanelTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val account = AniListProfile(7, "Kemuri", null, null)
    private val profile = LibraryProfile(7, "Kemuri", null, null, ScoreFormat.POINT_10, 100, 1440)
    private val counts = LibraryList.entries.associateWith { 0 } + (LibraryList.WATCHING to 1)
    private val show = LibraryShow(1, AnimeTitle(null, "Alpha", null), null, ListStatus.WATCHING, 3, 8.0, 12, false, null, null, null)

    private val saved = mutableListOf<EditDraft>()
    private val removed = mutableListOf<LibraryShow>()
    private val opened = mutableListOf<Int>()
    private var saveResult = true

    // Set, a save or remove waits for it, as one that's slow to finish would.
    private var saveAnswer: CompletableDeferred<Boolean>? = null
    private var removeAnswer: CompletableDeferred<Boolean>? = null

    private fun screen(
        canEdit: Boolean = true,
        mal: Boolean = false,
        list: LibraryList = LibraryList.WATCHING,
        show: LibraryShow = this.show,
    ) = compose.setContent {
        NeoTheme {
            LibraryScreen(
                LibraryState(LibraryChoice(list = list), LibraryContent.Ready(profile, counts, listOf(show), 1_000)),
                account,
                LibraryActions(
                    {},
                    {},
                    {},
                    { opened += it },
                    {},
                    {},
                    {},
                    canEdit = canEdit,
                    malConnected = mal,
                    onSave = {
                        saved += it
                        saveAnswer?.await() ?: saveResult
                    },
                    onRemove = {
                        removed += it
                        removeAnswer?.await() ?: true
                    },
                ),
                now = { 1_000 },
            )
        }
    }

    private fun openPanel() {
        holdPoster()
    }

    // A long press of OK: the key stays down, so the system repeats it.
    private fun holdPoster() {
        compose.onNodeWithTag(libraryPosterTag(0)).performSemanticsAction(SemanticsActions.RequestFocus)
        compose.runOnUiThread {
            val view = compose.activity.window.decorView
            val key = KeyEvent.KEYCODE_DPAD_CENTER
            view.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, key, 0))
            view.dispatchKeyEvent(KeyEvent(0, 600, KeyEvent.ACTION_DOWN, key, 1))
            view.dispatchKeyEvent(KeyEvent(0, 700, KeyEvent.ACTION_UP, key, 0))
        }
        compose.waitForIdle()
    }

    private fun SemanticsNodeInteraction.press() {
        performSemanticsAction(SemanticsActions.RequestFocus)
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
    }

    private fun key(key: Key) = compose.onRoot().performKeyInput { pressKey(key) }

    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    private fun nextEpisode() {
        compose.onNodeWithTag(EDIT_PROGRESS_TAG).performSemanticsAction(SemanticsActions.RequestFocus)
        key(Key.DirectionRight)
    }

    private fun answer(
        answer: CompletableDeferred<Boolean>,
        done: Boolean,
    ) {
        compose.runOnUiThread { answer.complete(done) }
        compose.waitForIdle()
    }

    // As long as the panel waits after a change before it saves it.
    private fun rest() {
        compose.mainClock.advanceTimeBy(1_100)
        compose.waitForIdle()
    }

    private fun focus(tag: String) = compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.RequestFocus)

    @Test
    fun aChangeSavesItselfOnceLeftAlone() {
        screen()
        openPanel()
        focus(EDIT_SCORE_TAG)
        key(Key.DirectionRight)
        nextEpisode()
        assertEquals(0, saved.size)
        rest()

        assertEquals(listOf(9.0 to 4), saved.map { it.score to it.progress })
        compose.onNodeWithTag(EDIT_PANEL_TAG).assertExists()
    }

    @Test
    fun backSavesAtOnce() {
        screen()
        openPanel()
        nextEpisode()
        back()

        assertEquals(4, saved.single().progress)
        compose.onNodeWithTag(EDIT_PANEL_TAG).assertDoesNotExist()
    }

    @Test
    fun aChangeThatFailsSaysSoAndTryAgainSendsIt() {
        saveResult = false
        screen()
        openPanel()
        nextEpisode()
        rest()
        compose.onNodeWithTag(EDIT_RETRY_TAG).assertExists()

        saveResult = true
        compose.onNodeWithTag(EDIT_RETRY_TAG).press()
        compose.waitForIdle()
        assertEquals(listOf(4, 4), saved.map { it.progress })
        compose.onNodeWithTag(EDIT_RETRY_TAG).assertDoesNotExist()
        compose.onNodeWithTag(EDIT_STATUS_TAG).assertIsFocused()
    }

    @Test
    fun aSaveFailingAfterBackBringsThePanelBack() {
        val answer = CompletableDeferred<Boolean>().also { saveAnswer = it }
        screen()
        openPanel()
        nextEpisode()
        back()
        answer(answer, done = false)

        compose.onNodeWithTag(EDIT_RETRY_TAG).assertExists()
        compose.onNodeWithText("4 of 12").assertExists()
        // Back from there gives the change up.
        back()
        compose.onNodeWithTag(EDIT_PANEL_TAG).assertDoesNotExist()
        assertEquals(1, saved.size)
    }

    @Test
    fun aSaveFailingAfterBackLeavesAPanelOpenedSinceAlone() {
        val answer = CompletableDeferred<Boolean>().also { saveAnswer = it }
        screen()
        openPanel()
        nextEpisode()
        back()
        openPanel()
        answer(answer, done = false)

        compose.onNodeWithTag(EDIT_PANEL_TAG).assertExists()
        compose.onNodeWithTag(EDIT_RETRY_TAG).assertDoesNotExist()
    }

    @Test
    fun aRemoveFailingAfterBackDoesNotMarkTheNextPanel() {
        val answer = CompletableDeferred<Boolean>().also { removeAnswer = it }
        screen()
        openPanel()
        compose.onNodeWithTag(EDIT_REMOVE_TAG).press()
        back()
        answer(answer, done = false)
        openPanel()
        compose.onNodeWithTag(EDIT_RETRY_TAG).assertDoesNotExist()
    }

    @Test
    fun aRemoveFinishingAfterBackPutsFocusOnTheList() {
        val answer = CompletableDeferred<Boolean>().also { removeAnswer = it }
        screen()
        openPanel()
        compose.onNodeWithTag(EDIT_REMOVE_TAG).press()
        back()
        answer(answer, done = true)
        compose.onNodeWithTag(libraryListTag(LibraryList.WATCHING)).assertIsFocused()
        compose.onNodeWithTag(libraryPosterTag(0)).assertIsNotFocused()
    }

    @Test
    fun holdingAPosterOpensThePanelOnStatus() {
        screen()
        openPanel()
        compose.onNodeWithTag(EDIT_PANEL_TAG).assertExists()
        compose.onNodeWithTag(EDIT_STATUS_TAG).assertIsFocused()
        compose.onNodeWithText("8 of 10").assertExists()
        compose.onNodeWithText("3 of 12").assertExists()
    }

    @Test
    fun okOnListOffersEveryListAndPickingOneGoesBack() {
        screen()
        openPanel()
        compose.onNodeWithTag(EDIT_STATUS_TAG).press()
        compose.waitForIdle()
        compose.onNodeWithTag(listStatusTag(ListStatus.WATCHING)).assertIsFocused()
        compose.onNodeWithTag(listStatusTag(ListStatus.PAUSED)).press()
        compose.waitForIdle()

        compose.onNodeWithTag(EDIT_STATUS_TAG).assertIsFocused().assertTextContains("Paused", substring = true)
        rest()
        assertEquals(ListStatus.PAUSED, saved.single().status)
    }

    @Test
    fun backFromTheListsGoesBackToTheEntry() {
        screen()
        openPanel()
        compose.onNodeWithTag(EDIT_STATUS_TAG).press()
        back()

        compose.onNodeWithTag(EDIT_STATUS_TAG).assertIsFocused()
    }

    @Test
    fun aDateIsPickedInItsOwnRowsAndBackKeepsIt() {
        screen()
        openPanel()
        compose.onNodeWithTag(EDIT_STARTED_TAG).assertTextContains("Not yet").press()
        compose.waitForIdle()
        compose.onNodeWithTag(EDIT_DAY_TAG).assertIsFocused()
        key(Key.DirectionRight)
        compose.onNodeWithTag(EDIT_YEAR_TAG).performSemanticsAction(SemanticsActions.RequestFocus)
        key(Key.DirectionLeft)
        back()

        compose.onNodeWithTag(EDIT_STARTED_TAG).assertIsFocused()
        rest()
        val now = today()
        val started = saved.last().details.started
        assertEquals(now.year - 1 to now.month, started?.year to started?.month)
    }

    @Test
    fun noDateTakesTheDateOff() {
        screen(show = show.copy(details = EntryDetails(finished = EntryDate(2026, 1, 16))))
        openPanel()
        compose.onNodeWithTag(EDIT_FINISHED_TAG).assertTextContains("Jan 16, 2026").press()
        compose.waitForIdle()
        compose.onNodeWithTag(EDIT_NO_DATE_TAG).press()
        rest()

        assertEquals(null, saved.single().details.finished)
    }

    @Test
    fun rewatchesStepAndPrivateTurnsOn() {
        screen()
        openPanel()
        focus(EDIT_REWATCHES_TAG)
        key(Key.DirectionRight)
        compose.onNodeWithTag(EDIT_PRIVATE_TAG).assertTextContains("Off").press()
        compose.onNodeWithTag(EDIT_PRIVATE_TAG).assertTextContains("On")
        rest()

        assertEquals(EntryDetails(rewatches = 1, private = true), saved.single().details)
    }

    @Test
    fun everyRowFitsWithoutScrolling() {
        screen(mal = true)
        openPanel()

        compose.onNodeWithTag(EDIT_REMOVE_TAG).assertHeightIsEqualTo(38.dp)
        // A row cut off by the panel's edge is shorter on screen than it is.
        val row = compose.onNodeWithTag(EDIT_REMOVE_TAG).fetchSemanticsNode()
        assertEquals(row.size.height.toFloat(), row.boundsInRoot.height)
    }

    @Test
    fun aPrivateShowSaysItSavesToAniListOnly() {
        screen(mal = true, show = show.copy(details = EntryDetails(private = true)))
        openPanel()

        compose.onNodeWithText("Private shows save to AniList only").assertExists()
    }

    @Test
    fun openDetailsSavesAndOpensThem() {
        screen()
        openPanel()
        nextEpisode()
        compose.onNodeWithTag(EDIT_OPEN_TAG).press()
        compose.waitForIdle()

        assertEquals(1, saved.size)
        assertEquals(listOf(1), opened)
    }

    @Test
    fun myAnimeListIsNamedWhenConnected() {
        screen(mal = true)
        openPanel()
        compose.onNodeWithText("Saves as you go. Scores stay on AniList").assertExists()
    }

    @Test
    fun removeTakesTheShowOffTheList() {
        screen()
        openPanel()
        compose.onNodeWithTag(EDIT_REMOVE_TAG).press()
        compose.waitForIdle()
        assertEquals(listOf(show), removed)
    }

    @Test
    fun backWithNothingChangedSavesNothing() {
        screen()
        openPanel()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onNodeWithTag(EDIT_PANEL_TAG).assertDoesNotExist()
        assertEquals(0, saved.size)
    }

    @Test
    fun backPutsFocusOnTheEditedPosterOnAnyList() {
        screen(list = LibraryList.COMPLETED)
        openPanel()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onNodeWithTag(libraryPosterTag(0)).assertIsFocused()
    }

    @Test
    fun privateModeCannotEdit() {
        screen(canEdit = false)
        holdPoster()
        compose.onNodeWithTag(EDIT_PANEL_TAG).assertDoesNotExist()
    }
}
