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

@OptIn(ExperimentalCoroutinesApi::class)
class ClosedUnexpectedlyViewModelTest {
    private val main = StandardTestDispatcher()
    private val crash = UnexpectedClose(CloseKind.Crash, "R2D2X7KM")
    private val sent = mutableListOf<Pair<String, String>>()

    @BeforeTest
    fun useTestMain() = Dispatchers.setMain(main)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private fun TestScope.viewModel(
        closes: UnexpectedCloses,
        canSend: Boolean = true,
        result: suspend () -> SendResult = { SendResult.Sent("SN-4K7M") },
    ) = ClosedUnexpectedlyViewModel(closes, canSend) { category, description ->
        sent += category to description
        result()
    }.also { advanceUntilIdle() }

    @Test
    fun nothingShowsWhenTheLastRunClosedNormally() =
        runTest(main) {
            assertEquals(ClosedPrompt.Hidden, viewModel(UnexpectedCloses()).state.value)
        }

    @Test
    fun anUnexpectedCloseAsks() =
        runTest(main) {
            assertEquals(ClosedPrompt.Asking, viewModel(UnexpectedCloses(crash)).state.value)
        }

    @Test
    fun aCloseFoundAfterTheScreenOpenedStillAsks() =
        runTest(main) {
            val closes = UnexpectedCloses()
            val model = viewModel(closes)

            closes.found(crash)
            advanceUntilIdle()

            assertEquals(ClosedPrompt.Asking, model.state.value)
        }

    @Test
    fun aBuildThatCannotSendNeverAsks() =
        runTest(main) {
            assertEquals(ClosedPrompt.Hidden, viewModel(UnexpectedCloses(crash), canSend = false).state.value)
        }

    @Test
    fun sendGoesAsACrashNamingTheRunCrashlyticsKnows() =
        runTest(main) {
            val model = viewModel(UnexpectedCloses(crash))

            model.send()
            advanceUntilIdle()

            assertEquals(listOf("crash" to "Closed unexpectedly: crash. Run R2D2X7KM."), sent)
            assertEquals(ClosedPrompt.Sent("SN-4K7M"), model.state.value)
        }

    @Test
    fun aFreezeAndAnUnknownCloseSayWhatTheyWere() =
        runTest(main) {
            viewModel(UnexpectedCloses(UnexpectedClose(CloseKind.Freeze, "A"))).send()
            viewModel(UnexpectedCloses(UnexpectedClose(CloseKind.Unknown, null))).send()
            advanceUntilIdle()

            assertEquals(
                listOf("Closed unexpectedly: freeze. Run A.", "Closed unexpectedly: unknown reason."),
                sent.map { it.second },
            )
        }

    @Test
    fun sendingShowsUntilTheAnswerComes() =
        runTest(main) {
            val answer = CompletableDeferred<SendResult>()
            val model = viewModel(UnexpectedCloses(crash)) { answer.await() }

            model.send()
            advanceUntilIdle()
            assertEquals(ClosedPrompt.Sending, model.state.value)

            model.send()
            answer.complete(SendResult.Sent("SN-4K7M"))
            advanceUntilIdle()
            assertEquals(1, sent.size)
        }

    @Test
    fun aFailedSendCanBeTriedAgain() =
        runTest(main) {
            var result: SendResult = SendResult.Failed
            val model = viewModel(UnexpectedCloses(crash)) { result }

            model.send()
            advanceUntilIdle()
            assertEquals(ClosedPrompt.NotSent, model.state.value)

            result = SendResult.Sent("SN-9QWE")
            model.send()
            advanceUntilIdle()
            assertEquals(ClosedPrompt.Sent("SN-9QWE"), model.state.value)
        }

    @Test
    fun notNowClosesItForGood() =
        runTest(main) {
            val closes = UnexpectedCloses(crash)
            val model = viewModel(closes)

            model.close()
            advanceUntilIdle()

            assertEquals(ClosedPrompt.Hidden, model.state.value)
            assertNull(closes.pending.value)
            assertEquals(ClosedPrompt.Hidden, viewModel(closes).state.value)
        }

    @Test
    fun doneAfterSendingClosesItForGood() =
        runTest(main) {
            val closes = UnexpectedCloses(crash)
            val model = viewModel(closes)

            model.send()
            advanceUntilIdle()
            model.close()
            advanceUntilIdle()

            assertEquals(ClosedPrompt.Hidden, model.state.value)
            assertEquals(ClosedPrompt.Hidden, viewModel(closes).state.value)
        }

    @Test
    fun aSentReportIsNotOfferedAgainEvenBeforeDone() =
        runTest(main) {
            val closes = UnexpectedCloses(crash)

            viewModel(closes).send()
            advanceUntilIdle()

            assertNull(closes.pending.value)
        }

    @Test
    fun aBuildThatTurnsOutUnableToSendHidesIt() =
        runTest(main) {
            val model = viewModel(UnexpectedCloses(crash)) { SendResult.Unavailable }

            model.send()
            advanceUntilIdle()

            assertEquals(ClosedPrompt.Hidden, model.state.value)
        }

    @Test
    fun closingWhileSendingHidesItAndTheSendCarriesOn() =
        runTest(main) {
            val answer = CompletableDeferred<SendResult>()
            val closes = UnexpectedCloses(crash)
            val model = viewModel(closes) { answer.await() }

            model.send()
            advanceUntilIdle()
            model.close()
            advanceUntilIdle()
            assertEquals(ClosedPrompt.Hidden, model.state.value)

            answer.complete(SendResult.Sent("SN-4K7M"))
            advanceUntilIdle()
            assertEquals(ClosedPrompt.Hidden, model.state.value)
            assertNull(closes.pending.value)
        }

    @Test
    fun answeringForgetsTheCloseOnce() {
        var forgotten = 0
        val closes = UnexpectedCloses(crash) { forgotten++ }

        closes.clear()
        closes.clear()

        assertEquals(1, forgotten)
    }
}
