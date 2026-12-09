package ani.saikou.neo.tv.library

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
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
import ani.saikou.neo.shared.account.AniListProfile
import ani.saikou.neo.shared.account.ListStatus
import ani.saikou.neo.shared.catalogue.AnimeTitle
import ani.saikou.neo.shared.library.EditDraft
import ani.saikou.neo.shared.library.LibraryChoice
import ani.saikou.neo.shared.library.LibraryContent
import ani.saikou.neo.shared.library.LibraryList
import ani.saikou.neo.shared.library.LibraryProfile
import ani.saikou.neo.shared.library.LibraryShow
import ani.saikou.neo.shared.library.LibraryState
import ani.saikou.neo.shared.library.ScoreFormat
import ani.saikou.neo.tv.theme.NeoTheme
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
    private var saveResult = true

    // Set, a save or remove waits for it, as one that's slow to finish would.
    private var saveAnswer: CompletableDeferred<Boolean>? = null
    private var removeAnswer: CompletableDeferred<Boolean>? = null

    private fun screen(
        canEdit: Boolean = true,
        mal: Boolean = false,
        list: LibraryList = LibraryList.WATCHING,
    ) = compose.setContent {
        NeoTheme {
            LibraryScreen(
                LibraryState(LibraryChoice(list = list), LibraryContent.Ready(profile, counts, listOf(show), 1_000)),
                account,
                LibraryActions(
                    {},
                    {},
                    {},
                    {},
                    {},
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

    // Saves a change, then leaves with Back and opens the same show again while the save is still going.
    private fun saveThenReopen(): CompletableDeferred<Boolean> {
        val answer = CompletableDeferred<Boolean>().also { saveAnswer = it }
        screen()
        openPanel()
        nextEpisode()
        compose.onNodeWithTag(EDIT_SAVE_TAG).press()
        back()
        openPanel()
        return answer
    }

    @Test
    fun aSaveFinishingAfterBackLeavesTheSameShowsNewPanelOpen() {
        val answer = saveThenReopen()
        nextEpisode()
        answer(answer, done = true)
        compose.onNodeWithTag(EDIT_PANEL_TAG).assertExists()
        compose.onNodeWithText("4 / 12 episodes").assertExists()
    }

    @Test
    fun aSaveFailingAfterBackDoesNotMarkTheNewPanel() {
        val answer = saveThenReopen()
        answer(answer, done = false)
        compose.onNodeWithText("Saving failed. Try again.").assertDoesNotExist()
        compose.onNodeWithTag(EDIT_PANEL_TAG).assertExists()
    }

    @Test
    fun aSaveFailingWhileClosedDoesNotMarkTheNextPanel() {
        val answer = CompletableDeferred<Boolean>().also { saveAnswer = it }
        screen()
        openPanel()
        nextEpisode()
        compose.onNodeWithTag(EDIT_SAVE_TAG).press()
        back()
        answer(answer, done = false)
        openPanel()
        compose.onNodeWithText("Saving failed. Try again.").assertDoesNotExist()
    }

    @Test
    fun aNewPanelSavesWhileAnEarlierSaveIsStillGoing() {
        saveThenReopen()
        nextEpisode()
        compose.onNodeWithTag(EDIT_SAVE_TAG).press()
        compose.waitForIdle()
        assertEquals(2, saved.size)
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
        compose.onNodeWithText("Saving failed. Try again.").assertDoesNotExist()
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
        compose.onNodeWithText("8 / 10").assertExists()
        compose.onNodeWithText("3 / 12 episodes").assertExists()
    }

    @Test
    fun saveSendsWhatChanged() {
        screen()
        openPanel()
        compose.onNodeWithTag(EDIT_SCORE_TAG).performSemanticsAction(SemanticsActions.RequestFocus)
        key(Key.DirectionRight)
        compose.onNodeWithTag(EDIT_PROGRESS_TAG).performSemanticsAction(SemanticsActions.RequestFocus)
        key(Key.DirectionRight)
        compose.onNodeWithTag(EDIT_SAVE_TAG).press()
        compose.waitForIdle()
        assertEquals(1, saved.size)
        assertEquals(9.0, saved.single().score, 0.0)
        assertEquals(4, saved.single().progress)
        compose.onNodeWithTag(EDIT_PANEL_TAG).assertDoesNotExist()
    }

    @Test
    fun downFromProgressLandsOnSave() {
        screen()
        openPanel()
        compose.onNodeWithTag(EDIT_PROGRESS_TAG).performSemanticsAction(SemanticsActions.RequestFocus)
        key(Key.DirectionDown)
        compose.onNodeWithTag(EDIT_SAVE_TAG).assertIsFocused()
    }

    @Test
    fun okOnStatusMovesToTheNextOne() {
        screen()
        openPanel()
        compose.onNodeWithTag(EDIT_STATUS_TAG).press()
        compose.onNodeWithTag(EDIT_STATUS_TAG).assertTextContains("Planning", substring = true)
    }

    @Test
    fun aFailedSaveKeepsThePanelOpenAndSaysSo() {
        saveResult = false
        screen()
        openPanel()
        compose.onNodeWithTag(EDIT_PROGRESS_TAG).performSemanticsAction(SemanticsActions.RequestFocus)
        key(Key.DirectionRight)
        compose.onNodeWithTag(EDIT_SAVE_TAG).press()
        compose.waitForIdle()
        compose.onNodeWithText("Saving failed. Try again.").assertExists()
        compose.onNodeWithTag(EDIT_PANEL_TAG).assertExists()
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
    fun backClosesWithoutSaving() {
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
    fun profileSaysHoldingOkEdits() {
        screen()
        compose.onNodeWithText("to edit", substring = true).assertExists()
    }

    @Test
    fun privateModeHasNoEditHint() {
        screen(canEdit = false)
        compose.onNodeWithText("to edit", substring = true).assertDoesNotExist()
    }

    @Test
    fun myAnimeListIsNamedOnlyWhenConnected() {
        screen(mal = false)
        openPanel()
        compose.onNodeWithText("MyAnimeList").assertDoesNotExist()
    }

    @Test
    fun aScoreOnlyChangeSaysMyAnimeListWontGetIt() {
        screen(mal = true)
        openPanel()
        compose.onNodeWithText("MyAnimeList only gets your status and progress.").assertDoesNotExist()
        compose.onNodeWithTag(EDIT_SCORE_TAG).performSemanticsAction(SemanticsActions.RequestFocus)
        key(Key.DirectionRight)
        compose.onNodeWithText("MyAnimeList only gets your status and progress.").assertExists()
    }

    @Test
    fun privateModeCannotEdit() {
        screen(canEdit = false)
        holdPoster()
        compose.onNodeWithTag(EDIT_PANEL_TAG).assertDoesNotExist()
    }
}
