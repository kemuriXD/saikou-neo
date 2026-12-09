package ani.saikou.neo.shared.report

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PastReportsViewModelTest {
    private val main = StandardTestDispatcher()
    private val day = 24 * 60 * 60 * 1000L
    private val now = 1_790_000_000_000L

    private class Past(
        reports: List<PastReport>,
    ) : PastReports {
        val kept = MutableStateFlow(reports)
        override val reports: Flow<List<PastReport>> = kept

        override suspend fun add(report: PastReport) {
            kept.value += report
        }

        override suspend fun delete(code: String) {
            kept.value = kept.value.filterNot { it.code == code }
        }

        override suspend fun clear() {
            kept.value = emptyList()
        }
    }

    private val recent = PastReport("SN-AAAA", now - day, "playback", "player")
    private val old = PastReport("SN-BBBB", now - 100 * day, "crash", "home")
    private val gone = PastReport("SN-CCCC", now - 200 * day, "sync", "details")

    @BeforeTest
    fun useTestMain() = Dispatchers.setMain(main)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private fun TestScope.viewModel(past: PastReports) = PastReportsViewModel(past, clock = { now }).also { advanceUntilIdle() }

    @Test
    fun theListIsUnknownUntilItsRead() {
        val model = PastReportsViewModel(Past(emptyList()), clock = { now })

        assertNull(model.state.value.rows)
    }

    @Test
    fun itShowsTheReportsNewestFirstWithWhetherTheyveExpired() =
        runTest(main) {
            val model = viewModel(Past(listOf(old, gone, recent)))

            assertEquals(
                listOf(PastReportRow(recent, PastReportStatus.SENT), PastReportRow(old, PastReportStatus.EXPIRED)),
                model.state.value.rows,
            )
        }

    @Test
    fun itsClosedUntilOpened() =
        runTest(main) {
            val model = viewModel(Past(emptyList()))
            assertFalse(model.state.value.open)

            model.open()
            assertTrue(model.state.value.open)

            model.close()
            assertFalse(model.state.value.open)
        }

    @Test
    fun oneCanBeDeleted() =
        runTest(main) {
            val past = Past(listOf(recent, old))
            val model = viewModel(past)

            model.delete("SN-AAAA")
            advanceUntilIdle()

            assertEquals(listOf(old), past.kept.value)
            assertEquals(listOf(PastReportRow(old, PastReportStatus.EXPIRED)), model.state.value.rows)
        }

    @Test
    fun deletingOneOffersUndo() =
        runTest(main) {
            val past = Past(listOf(recent, old))
            val model = viewModel(past)

            model.delete("SN-AAAA")
            advanceTimeBy(1_000)

            assertEquals(recent, model.state.value.deleted)
        }

    @Test
    fun undoPutsItBack() =
        runTest(main) {
            val past = Past(listOf(recent, old))
            val model = viewModel(past)
            model.delete("SN-AAAA")
            advanceTimeBy(1_000)

            model.undo()
            advanceUntilIdle()

            assertEquals(setOf(recent, old), past.kept.value.toSet())
            assertEquals(
                listOf(recent, old),
                model.state.value.rows
                    ?.map { it.report },
            )
            assertNull(model.state.value.deleted)
        }

    @Test
    fun undoGoesAfterAWhile() =
        runTest(main) {
            val past = Past(listOf(recent, old))
            val model = viewModel(past)
            model.delete("SN-AAAA")

            advanceUntilIdle()
            assertNull(model.state.value.deleted)
            model.undo()
            advanceUntilIdle()

            assertEquals(listOf(old), past.kept.value)
        }

    @Test
    fun closingEndsUndo() =
        runTest(main) {
            val model = viewModel(Past(listOf(recent)))
            model.open()
            model.delete("SN-AAAA")
            advanceTimeBy(1_000)

            model.close()

            assertNull(model.state.value.deleted)
        }

    @Test
    fun clearingAllAsksFirst() =
        runTest(main) {
            val past = Past(listOf(recent, old))
            val model = viewModel(past)

            model.askToClear()
            advanceUntilIdle()

            assertTrue(model.state.value.confirmingClear)
            assertEquals(listOf(recent, old), past.kept.value)
        }

    @Test
    fun clearAllClearsThemAll() =
        runTest(main) {
            val past = Past(listOf(recent, old))
            val model = viewModel(past)

            model.askToClear()
            model.clear()
            advanceUntilIdle()

            assertEquals(emptyList(), past.kept.value)
            assertEquals(emptyList(), model.state.value.rows)
            assertFalse(model.state.value.confirmingClear)
        }

    @Test
    fun keepingThemLeavesTheList() =
        runTest(main) {
            val past = Past(listOf(recent))
            val model = viewModel(past)

            model.askToClear()
            model.keep()
            advanceUntilIdle()

            assertFalse(model.state.value.confirmingClear)
            assertEquals(listOf(recent), past.kept.value)
        }

    @Test
    fun clearWithoutBeingAskedDoesNothing() =
        runTest(main) {
            val past = Past(listOf(recent))
            val model = viewModel(past)

            model.clear()
            advanceUntilIdle()

            assertEquals(listOf(recent), past.kept.value)
        }

    @Test
    fun anEmptyListHasNothingToClear() =
        runTest(main) {
            val model = viewModel(Past(emptyList()))

            model.askToClear()

            assertFalse(model.state.value.confirmingClear)
        }

    @Test
    fun closingPutsTheQuestionAway() =
        runTest(main) {
            val model = viewModel(Past(listOf(recent)))
            model.open()
            model.askToClear()

            model.close()

            assertFalse(model.state.value.confirmingClear)
        }
}
