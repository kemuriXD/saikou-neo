package ani.saikou.neo.shared.report

import ani.saikou.neo.shared.pairing.ReportFromTv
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
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PhoneReportViewModelTest {
    private val main = StandardTestDispatcher()
    private val preview = ReportPreview(mapOf("model" to "Pixel 8"), ReportAccount("7", "kemuri"))
    private val fromTv = ReportFromTv("SN-4K7QX", "secret", 1_700_000_000, "tv-1", "Living room TV")
    private val sent = mutableListOf<PhoneReportDraft>()
    private val finished = mutableListOf<String>()

    @BeforeTest
    fun useTestMain() = Dispatchers.setMain(main)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private fun TestScope.viewModel(
        finishing: ReportFromTv? = null,
        thisScreen: ByteArray? = null,
        result: suspend () -> SendResult = { SendResult.Sent("SN-2M9PX") },
    ) = PhoneReportViewModel(finishing, thisScreen, preview = { preview }, finished = { finished += it }) { draft ->
        sent += draft
        result()
    }.also { advanceUntilIdle() }

    @Test
    fun aNewReportShowsWhatWouldBeIncludedAndTheScreenItCameFrom() =
        runTest(main) {
            val state = viewModel(thisScreen = byteArrayOf(1)).state.value

            assertEquals(preview, state.preview)
            assertNull(state.picked)
            assertEquals(PhoneReportStep.Editing, state.step)
            assertTrue(state.screenshots.single().thisScreen)
            assertFalse(state.canSend)
        }

    @Test
    fun aNewReportSendsThePickedCategoryWhatHappenedAndTheScreenshots() =
        runTest(main) {
            val model = viewModel(thisScreen = byteArrayOf(1))

            model.pick(ReportCategory.PLAYBACK)
            model.describe("Froze after the opening")
            model.addScreenshot(byteArrayOf(2))
            model.send()
            advanceUntilIdle()

            val draft = sent.single()
            assertEquals("playback", draft.category)
            assertEquals("Froze after the opening", draft.description)
            assertEquals(listOf(1.toByte(), 2.toByte()), draft.screenshots.map { it.single() })
            assertEquals(PhoneReportStep.Sent("SN-2M9PX", screenshots = 2), model.state.value.step)
        }

    @Test
    fun itTakesThreeScreenshotsAtMost() =
        runTest(main) {
            val model = viewModel(thisScreen = byteArrayOf(1))

            repeat(4) { model.addScreenshot(byteArrayOf(it.toByte())) }

            assertEquals(BugReportLimits.SCREENSHOTS, model.state.value.screenshots.size)
            assertFalse(model.state.value.canAddScreenshot)
        }

    @Test
    fun aPickedPictureIsAddedOnceReadAndOneThatCantBeReadIsLeftOut() =
        runTest(main) {
            val model = viewModel()

            model.addScreenshot { byteArrayOf(4) }
            model.addScreenshot { null }
            advanceUntilIdle()

            assertEquals(
                listOf(4.toByte()),
                model.state.value.screenshots
                    .map { it.bytes.single() },
            )
        }

    @Test
    fun aScreenshotCanBeRemovedIncludingThisScreen() =
        runTest(main) {
            val model = viewModel(thisScreen = byteArrayOf(1))
            model.addScreenshot(byteArrayOf(2))

            model.removeScreenshot(
                model.state.value.screenshots
                    .first()
                    .id,
            )

            assertEquals(
                listOf(2.toByte()),
                model.state.value.screenshots
                    .map { it.bytes.single() },
            )
        }

    @Test
    fun finishingATvReportNeedsNoCategoryButSomethingToAdd() =
        runTest(main) {
            val model = viewModel(finishing = fromTv)
            assertFalse(model.state.value.canSend)

            model.describe("  ")
            assertFalse(model.state.value.canSend)

            model.describe("Froze")
            assertTrue(model.state.value.canSend)
        }

    @Test
    fun finishingATvReportSendsTheDetailsWithItsCodeAndTakesItOffTheList() =
        runTest(main) {
            val model = viewModel(finishing = fromTv) { SendResult.Sent("SN-4K7QX") }

            model.addScreenshot(byteArrayOf(3))
            model.send()
            advanceUntilIdle()

            assertNull(sent.single().category)
            assertEquals(PhoneReportStep.Sent("SN-4K7QX", screenshots = 1, details = true), model.state.value.step)
            assertEquals(listOf("SN-4K7QX"), finished)
        }

    @Test
    fun offlineCanBeTriedAgainWithEverythingKept() =
        runTest(main) {
            var answer: SendResult = SendResult.Failed
            val model = viewModel { answer }
            model.pick(ReportCategory.SYNC)
            model.describe("Lost progress")

            model.send()
            advanceUntilIdle()
            assertEquals(PhoneReportStep.NotSent(NotSentReason.OFFLINE), model.state.value.step)
            assertEquals("Lost progress", model.state.value.description)

            answer = SendResult.Sent("SN-2M9PX")
            model.send()
            advanceUntilIdle()
            assertEquals(2, sent.size)
            assertEquals(PhoneReportStep.Sent("SN-2M9PX", screenshots = 0), model.state.value.step)
        }

    @Test
    fun aLimitCantBeTriedAgainUntilLater() =
        runTest(main) {
            val model = viewModel { SendResult.Wait(ReportWait.DAY) }
            model.pick(ReportCategory.SYNC)

            model.send()
            advanceUntilIdle()
            model.send()
            advanceUntilIdle()

            assertEquals(1, sent.size)
            assertEquals(PhoneReportStep.NotSent(NotSentReason.DAILY_LIMIT), model.state.value.step)
        }

    @Test
    fun nothingChangesOnceItsSent() =
        runTest(main) {
            val model = viewModel()
            model.pick(ReportCategory.SYNC)
            model.send()
            advanceUntilIdle()

            model.pick(ReportCategory.OTHER)
            model.describe("Changed")
            model.addScreenshot(byteArrayOf(1))
            model.send()
            advanceUntilIdle()

            assertEquals(ReportCategory.SYNC, model.state.value.picked)
            assertEquals("", model.state.value.description)
            assertEquals(1, sent.size)
        }

    @Test
    fun openOnGitHubHoldsWhatWasWrittenAndTheCode() =
        runTest(main) {
            val model = viewModel()
            model.pick(ReportCategory.SYNC)
            model.describe("Lost progress")
            assertNull(model.gitHubLink())

            model.send()
            advanceUntilIdle()

            assertEquals(
                gitHubIssueUrl("SN-2M9PX", "Lost progress", "Pixel 8", ReportCategory.SYNC, ReportDevice.PHONE),
                model.gitHubLink(),
            )
        }

    @Test
    fun openOnGitHubForATvReportNamesTheTvNotThisPhone() =
        runTest(main) {
            val model = viewModel(finishing = fromTv, result = { SendResult.Sent("SN-4K7QX") })
            model.describe("Froze")
            model.send()
            advanceUntilIdle()

            assertEquals(gitHubIssueUrl("SN-4K7QX", "Froze", "TV: Living room TV", null, ReportDevice.TV), model.gitHubLink())
        }
}
