package ani.saikou.neo.shared.library

import ani.saikou.neo.shared.account.ListDate
import ani.saikou.neo.shared.account.ListStatus
import ani.saikou.neo.shared.catalogue.AnimeTitle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class EntryEditorTest {
    private val show = LibraryShow(7, AnimeTitle(null, "Show", null), null, ListStatus.WATCHING, 3, 8.0, 12, false, null, null, null)
    private val sent = mutableListOf<EditDraft>()
    private var removes = 0
    private var gone = 0
    private var answer: suspend () -> Boolean = { true }

    private fun TestScope.editor(scope: CoroutineScope = backgroundScope) =
        EntryEditor(
            EditDraft(show, ScoreFormat.POINT_10),
            scope,
            { ListDate(2027, 1, 1) },
            save = {
                sent += it
                answer()
            },
            remove = {
                removes++
                answer()
            },
        )

    private fun EntryEditor.watched(episodes: Int) = edit(draft.value.copy(progress = episodes))

    @Test
    fun pressesCloseTogetherAreSavedOnceAfterARest() =
        runTest {
            val editor = editor()

            editor.watched(4)
            advanceTimeBy(900.milliseconds)
            editor.watched(5)
            advanceTimeBy(900.milliseconds)
            assertTrue(sent.isEmpty())
            advanceTimeBy(200.milliseconds)

            assertEquals(listOf(5), sent.map { it.progress })
            assertFalse(editor.draft.value.changed)
            assertEquals(5, editor.draft.value.progress)
        }

    @Test
    fun closingSavesAtOnceAndOnlyOnce() =
        runTest {
            val editor = editor()

            editor.watched(4)
            editor.flush()
            assertEquals(1, sent.size)
            editor.flush()
            advanceTimeBy(5.seconds)

            assertEquals(1, sent.size)
        }

    @Test
    fun aValuePutBackSendsNothing() =
        runTest {
            val editor = editor()

            editor.watched(4)
            editor.watched(3)
            advanceTimeBy(2.seconds)

            assertTrue(sent.isEmpty())
        }

    @Test
    fun aLaterChangeWaitsForTheEarlierOne() =
        runTest {
            val first = CompletableDeferred<Boolean>()
            answer = { first.await() }
            val editor = editor()

            editor.watched(4)
            editor.flush()
            editor.watched(5)
            editor.flush()
            runCurrent()
            assertEquals(listOf(4), sent.map { it.progress })
            first.complete(true)
            runCurrent()

            assertEquals(listOf(4, 5), sent.map { it.progress })
            // Only the newer episode is a change by then.
            assertEquals(4, sent.last().show.progress)
        }

    @Test
    fun aFailedSaveKeepsThePicksAndSendsThemAgain() =
        runTest {
            answer = { false }
            val editor = editor()

            editor.watched(4)
            editor.flush()
            assertTrue(editor.failed.value)
            assertEquals(4, editor.draft.value.progress)
            answer = { true }
            editor.retry()

            assertFalse(editor.failed.value)
            assertEquals(listOf(4, 4), sent.map { it.progress })
            assertTrue(sent.last().progressChanged)
        }

    @Test
    fun aSaveOnItsWayFinishesAfterTheScreenIsGone() =
        runTest {
            val scope = CoroutineScope(coroutineContext + Job())
            val first = CompletableDeferred<Boolean>()
            answer = { first.await() }
            val editor = editor(scope)
            editor.watched(4)
            editor.flush()
            editor.watched(5)
            editor.flush()

            scope.cancel()
            first.complete(true)
            runCurrent()

            assertEquals(listOf(4, 5), sent.map { it.progress })
        }

    @Test
    fun removingDropsWhatWasPickedJustBefore() =
        runTest {
            val editor = editor()

            editor.watched(4)
            editor.remove { gone++ }
            editor.flush()
            advanceTimeBy(2.seconds)

            assertEquals(1, removes)
            assertEquals(1, gone)
            assertTrue(sent.isEmpty())
        }

    @Test
    fun aFailedRemoveIsTriedAgainAndPressesMeanwhileAreNot() =
        runTest {
            val first = CompletableDeferred<Boolean>()
            answer = { first.await() }
            val editor = editor()

            editor.remove { gone++ }
            editor.remove { gone++ }
            first.complete(false)
            runCurrent()
            assertEquals(1, removes)
            assertTrue(editor.failed.value)
            answer = { true }
            editor.retry()

            assertEquals(2, removes)
            assertEquals(1, gone)
            assertFalse(editor.failed.value)
        }
}
