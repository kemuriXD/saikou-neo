package ani.saikou.neo.shared.report

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ReportBugViewModelTest {
    private val main = StandardTestDispatcher()
    private val context = mapOf("screen" to "home")
    private val preview = ReportPreview(mapOf("model" to "AFTMM"), ReportAccount("7", "kemuri"))
    private val sent = mutableListOf<Pair<String, Map<String, String>>>()

    @BeforeTest
    fun useTestMain() = Dispatchers.setMain(main)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private fun TestScope.viewModel(result: suspend () -> SendResult = { SendResult.Sent("SN-4K7M") }) =
        ReportBugViewModel(context, preview = { preview }) { category, context ->
            sent += category to context
            result()
        }.also { advanceUntilIdle() }

    @Test
    fun itShowsWhatWouldBeIncludedBeforeAnythingIsPicked() =
        runTest(main) {
            val state = viewModel().state.value

            assertNull(state.picked)
            assertEquals(ReportStep.Picking, state.step)
            assertEquals(preview, state.preview)
        }

    @Test
    fun nothingIsSentBeforeSomethingIsPicked() =
        runTest(main) {
            val model = viewModel()

            model.send()
            advanceUntilIdle()

            assertTrue(sent.isEmpty())
            assertEquals(ReportStep.Picking, model.state.value.step)
        }

    @Test
    fun sendingSendsThePickedCategoryWithTheEarlierScreensContext() =
        runTest(main) {
            val model = viewModel()

            model.pick(ReportCategory.SYNC)
            model.send()
            advanceUntilIdle()

            assertEquals("sync" to mapOf("screen" to "home"), sent.single())
            assertEquals(ReportStep.Sent("SN-4K7M"), model.state.value.step)
        }

    @Test
    fun fromAnErrorItStartsWithTheErrorsCategoryPickedSoSendGoesAtOnce() =
        runTest(main) {
            val model =
                ReportBugViewModel(context, preview = { preview }, picked = ReportCategory.PLAYBACK) { category, context ->
                    sent += category to context
                    SendResult.Sent("SN-4K7M")
                }
            advanceUntilIdle()

            assertEquals(ReportCategory.PLAYBACK, model.state.value.picked)
            model.send()
            advanceUntilIdle()
            assertEquals("playback" to mapOf("screen" to "home"), sent.single())
        }

    @Test
    fun theCategoriesSendTheDesignsIds() {
        assertEquals(
            listOf("playback", "matching", "sync", "source", "display", "other"),
            ReportCategory.entries.map { it.id },
        )
    }

    @Test
    fun itShowsSendingUntilAnAnswerComes() =
        runTest(main) {
            val answer = CompletableDeferred<SendResult>()
            val model = viewModel { answer.await() }
            model.pick(ReportCategory.PLAYBACK)

            model.send()
            advanceUntilIdle()
            assertEquals(ReportStep.Sending, model.state.value.step)
            // A second press while sending sends nothing more.
            model.send()
            answer.complete(SendResult.Sent("SN-4K7M"))
            advanceUntilIdle()

            assertEquals(1, sent.size)
            assertEquals(ReportStep.Sent("SN-4K7M"), model.state.value.step)
        }

    @Test
    fun aFailedSendSaysTheTvCouldntReachTheInternetAndKeepsThePick() =
        runTest(main) {
            var result: SendResult = SendResult.Failed
            val model = viewModel { result }
            model.pick(ReportCategory.SOURCE)
            model.send()
            advanceUntilIdle()

            assertEquals(ReportStep.NotSent(NotSentReason.OFFLINE), model.state.value.step)
            assertEquals(ReportCategory.SOURCE, model.state.value.picked)

            result = SendResult.Sent("SN-9QWE")
            model.send()
            advanceUntilIdle()
            assertEquals(ReportStep.Sent("SN-9QWE"), model.state.value.step)
        }

    @Test
    fun theLimitsSayWhatToWaitFor() =
        runTest(main) {
            var result: SendResult = SendResult.Wait(ReportWait.DAY)
            val model = viewModel { result }
            model.pick(ReportCategory.OTHER)
            model.send()
            advanceUntilIdle()
            assertEquals(ReportStep.NotSent(NotSentReason.DAILY_LIMIT), model.state.value.step)

            model.done()
            model.pick(ReportCategory.OTHER)
            result = SendResult.Wait(ReportWait.MINUTE)
            model.send()
            advanceUntilIdle()
            assertEquals(ReportStep.NotSent(NotSentReason.ONE_A_MINUTE), model.state.value.step)
        }

    @Test
    fun aLimitCantBeTriedAgain() =
        runTest(main) {
            val model = viewModel { SendResult.Wait(ReportWait.MINUTE) }
            model.pick(ReportCategory.OTHER)
            model.send()
            advanceUntilIdle()

            model.send()
            advanceUntilIdle()

            assertEquals(1, sent.size)
        }

    @Test
    fun doneGoesBackToTheListWithNothingPicked() =
        runTest(main) {
            val model = viewModel()
            model.pick(ReportCategory.DISPLAY)
            model.send()
            advanceUntilIdle()

            model.done()

            assertNull(model.state.value.picked)
            assertEquals(ReportStep.Picking, model.state.value.step)
        }

    @Test
    fun theCategoryCantChangeWhileSending() =
        runTest(main) {
            val answer = CompletableDeferred<SendResult>()
            val model = viewModel { answer.await() }
            model.pick(ReportCategory.PLAYBACK)
            model.send()
            advanceUntilIdle()

            model.pick(ReportCategory.OTHER)

            assertEquals(ReportCategory.PLAYBACK, model.state.value.picked)
        }
}
