package ani.saikou.neo.shared.pairing

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class ReportsFromTvsViewModelTest {
    private val main = StandardTestDispatcher()

    private class Inbox(
        var saved: List<ReportFromTv> = emptyList(),
    ) : ReportsFromTvsStore {
        override fun read() = saved

        override fun add(reports: List<ReportFromTv>) {
            saved = saved.withAdded(reports)
        }

        override fun remove(code: String) {
            saved = saved.filterNot { it.code == code }
        }
    }

    private fun report(code: String) = ReportFromTv(code, "secret", 1_700_000_000, "tv-1", "Living room TV")

    @BeforeTest
    fun useTestMain() = Dispatchers.setMain(main)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    @Test
    fun itShowsSavedReportsNewestFirst() =
        runTest(main) {
            val inbox = Inbox(listOf(report("SN-22222"), report("SN-33333")))

            val model = ReportsFromTvsViewModel(inbox, collect = {}, io = main)
            advanceUntilIdle()

            assertEquals(listOf("SN-33333", "SN-22222"), model.reports.value.map { it.code })
        }

    @Test
    fun refreshCollectsFromTheTvsThenShowsWhatCame() =
        runTest(main) {
            val inbox = Inbox()
            val model = ReportsFromTvsViewModel(inbox, collect = { inbox.add(listOf(report("SN-44444"))) }, io = main)

            model.refresh()
            advanceUntilIdle()

            assertEquals(listOf("SN-44444"), model.reports.value.map { it.code })
        }

    @Test
    fun whileTheAppIsOpenItLooksAgainEveryThirtySeconds() =
        runTest(main) {
            var asked = 0
            val model = ReportsFromTvsViewModel(Inbox(), collect = { asked++ }, io = main)

            model.startLooking()
            runCurrent()
            assertEquals(1, asked)
            advanceTimeBy(29_000)
            assertEquals(1, asked)
            advanceTimeBy(2_000)
            assertEquals(2, asked)

            model.stopLooking()
            advanceTimeBy(120_000)
            assertEquals(2, asked)
        }

    @Test
    fun startingToLookTwiceLooksOnce() =
        runTest(main) {
            var asked = 0
            val model = ReportsFromTvsViewModel(Inbox(), collect = { asked++ }, io = main)

            model.startLooking()
            model.startLooking()
            advanceTimeBy(31_000)

            assertEquals(2, asked)
            model.stopLooking()
        }

    @Test
    fun refreshingAgainWhileItsStillAskingAsksOnce() =
        runTest(main) {
            var asked = 0
            val model =
                ReportsFromTvsViewModel(Inbox(), collect = {
                    asked++
                    kotlinx.coroutines.delay(1_000)
                }, io = main)

            model.refresh()
            model.refresh()
            advanceUntilIdle()

            assertEquals(1, asked)
        }

    @Test
    fun dismissTakesOneOffTheListForGood() =
        runTest(main) {
            val inbox = Inbox(listOf(report("SN-22222"), report("SN-33333")))
            val model = ReportsFromTvsViewModel(inbox, collect = {}, io = main)

            model.dismiss("SN-22222")
            advanceUntilIdle()

            assertEquals(listOf("SN-33333"), model.reports.value.map { it.code })
            assertEquals(listOf("SN-33333"), inbox.saved.map { it.code })
        }
}
