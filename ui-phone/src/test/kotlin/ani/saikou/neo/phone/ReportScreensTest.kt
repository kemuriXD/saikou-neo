package ani.saikou.neo.phone

import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import ani.saikou.neo.phone.theme.PhoneTheme
import ani.saikou.neo.shared.account.AniListProfile
import ani.saikou.neo.shared.pairing.ReportFromTv
import ani.saikou.neo.shared.report.NotSentReason
import ani.saikou.neo.shared.report.PhoneReportState
import ani.saikou.neo.shared.report.PhoneReportStep
import ani.saikou.neo.shared.report.PhoneReportViewModel
import ani.saikou.neo.shared.report.ReportAccount
import ani.saikou.neo.shared.report.ReportCategory
import ani.saikou.neo.shared.report.ReportPreview
import ani.saikou.neo.shared.report.ReportScreenshot
import ani.saikou.neo.shared.report.SendResult
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h917dp")
class ReportScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private val kemuri = AniListProfile(5412345, "Kemuri", "https://anilist.co/user/5412345")
    private val fromTv = ReportFromTv("SN-4K7QX", "secret", System.currentTimeMillis() / 1_000 - 120, "tv-1", "Living room TV")
    private val preview = ReportPreview(mapOf("model" to "Pixel 8", "android" to "16", "network" to "Wi-Fi"), ReportAccount("7", "kemuri"))

    private fun show(
        state: PhoneReportState,
        actions: ReportActions = ReportActions(),
    ) = compose.setContent { PhoneTheme { ReportBugScreen(state, "0.1.0 alpha", actions, screen = "account") } }

    @Test
    fun accountOpensReportABugWhenReportsCanBeSent() {
        var opened = 0
        compose.setContent { PhoneTheme { AccountScreen(kemuri, "0.1.0", onBack = {}, onOpen = {}, onReportBug = { opened++ }) } }

        compose.onNodeWithText("Report a bug").performClick()

        assertEquals(1, opened)
    }

    @Test
    fun accountHasNoReportABugInABuildThatCantSendThem() {
        compose.setContent { PhoneTheme { AccountScreen(kemuri, "0.1.0", onBack = {}, onOpen = {}) } }

        assertEquals(0, compose.onAllNodesWithText("Report a bug").fetchSemanticsNodes().size)
    }

    @Test
    fun homeShowsAReportWaitingFromATv() {
        val finished = mutableListOf<String>()
        val dismissed = mutableListOf<String>()
        compose.setContent {
            PhoneTheme {
                HomeScreen(
                    kemuri,
                    onAccount = {},
                    waiting = listOf(fromTv),
                    onFinishReport = { finished += it.code },
                    onDismissReport = { dismissed += it.code },
                )
            }
        }

        compose.onNodeWithText("Waiting for you").assertIsDisplayed()
        compose.onNodeWithText("Report SN-4K7QX from Living room TV").assertIsDisplayed()
        compose.onNodeWithText("Sent 2 minutes ago. Add what happened or screenshots.").assertIsDisplayed()
        compose.onNodeWithText("Finish report").performClick()
        compose.onNodeWithText("Dismiss").performClick()

        assertEquals(listOf("SN-4K7QX"), finished)
        assertEquals(listOf("SN-4K7QX"), dismissed)
    }

    @Test
    fun aReportSentUnderAMinuteAgoSaysJustNow() {
        val now = fromTv.copy(sentAtEpochSeconds = System.currentTimeMillis() / 1_000 - 20)
        compose.setContent { PhoneTheme { HomeScreen(kemuri, onAccount = {}, waiting = listOf(now)) } }

        compose.onNodeWithText("Sent just now. Add what happened or screenshots.").assertIsDisplayed()
    }

    @Test
    fun aTvClockAheadOfThePhoneStillSaysJustNow() {
        val ahead = fromTv.copy(sentAtEpochSeconds = System.currentTimeMillis() / 1_000 + 90)
        show(PhoneReportState(finishing = ahead))

        compose.onNodeWithText("SN-4K7QX · from Living room TV · just now").assertIsDisplayed()
    }

    @Test
    fun aNewReportCantBeSentUntilSomethingIsPicked() {
        val picked = mutableListOf<ReportCategory>()
        show(PhoneReportState(preview = preview), ReportActions(pick = { picked += it }))

        compose.onNodeWithText("Send report").assertIsNotEnabled()
        compose.onNodeWithText("Scroll down to see what’s sent or to add more.").assertIsDisplayed()
        compose.onNodeWithText("AniList didn’t update").performClick()

        assertEquals(listOf(ReportCategory.SYNC), picked)
    }

    @Test
    fun aNewReportShowsWhatsIncluded() {
        show(PhoneReportState(preview = preview, picked = ReportCategory.PLAYBACK))

        compose.onNodeWithText("Sending as: Won’t play or keeps stopping").assertIsDisplayed()
        compose.onNodeWithText("Send report").assertIsEnabled()
        compose.onNodeWithText("Pixel 8 · Android 16 · Wi-Fi").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("kemuri").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("The last few minutes, with tokens and links removed").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun aScreenshotCanBeRemovedAndMoreAdded() {
        val removed = mutableListOf<Int>()
        var added = 0
        show(
            PhoneReportState(screenshots = listOf(ReportScreenshot(3, byteArrayOf(), thisScreen = true))),
            ReportActions(removeScreenshot = { removed += it }, addPicture = { added++ }),
        )

        compose.onNodeWithText("This screen").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Remove screenshot").performClick()
        compose.onNodeWithText("Add").performScrollTo().performClick()

        assertEquals(listOf(3), removed)
        assertEquals(1, added)
    }

    @Test
    fun finishingATvReportAsksOnlyForWhatHappenedAndScreenshots() {
        show(PhoneReportState(finishing = fromTv, description = "Froze"))

        compose.onNodeWithText("Finish report").assertIsDisplayed()
        compose.onNodeWithText("SN-4K7QX · from Living room TV · 2 minutes ago").assertIsDisplayed()
        compose.onNodeWithText("Adds to SN-4K7QX. Nothing else is sent.").assertIsDisplayed()
        compose.onNodeWithText("Send details").assertIsEnabled()
        assertEquals(0, compose.onAllNodesWithText("What went wrong?").fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithText("What’s included").fetchSemanticsNodes().size)
    }

    @Test
    fun offlineOffersTryAgain() {
        var sends = 0
        show(
            PhoneReportState(finishing = fromTv, description = "Froze", step = PhoneReportStep.NotSent(NotSentReason.OFFLINE)),
            ReportActions(send = { sends++ }),
        )

        compose.onNodeWithText("Couldn’t send. Check your connection.").assertIsDisplayed()
        compose.onNodeWithText("Try again").performClick()
        compose.waitForIdle()

        assertEquals(1, sends)
    }

    @Test
    fun theDailyLimitCantBeTriedAgain() {
        show(PhoneReportState(picked = ReportCategory.SYNC, step = PhoneReportStep.NotSent(NotSentReason.DAILY_LIMIT)))

        compose.onNodeWithText("You’ve sent 10 reports today. Try again tomorrow.").assertIsDisplayed()
        assertEquals(0, compose.onAllNodesWithText("Try again").fetchSemanticsNodes().size)
    }

    @Test
    fun aSentReportGivesItsCodeAndOpensOnGitHub() {
        var github = 0
        var done = 0
        show(
            PhoneReportState(step = PhoneReportStep.Sent("SN-2M9PX", screenshots = 1)),
            ReportActions(openGitHub = { github++ }, done = { done++ }),
        )

        compose.onNodeWithText("Report sent").assertIsDisplayed()
        compose.onNodeWithText("SN-2M9PX").assertIsDisplayed()
        compose.onNodeWithText("Open on GitHub").performClick()
        compose.onNodeWithText("Done").performClick()

        assertEquals(1, github)
        assertEquals(1, done)
    }

    @Test
    fun finishingStaysOpenAfterTheReportLeavesTheWaitingList() {
        val waiting = mutableStateOf(listOf(fromTv))
        var gone = 0
        compose.setContent {
            FinishReport(
                waiting.value,
                fromTv.code,
                run = 1,
                start = { PhoneReportViewModel(it, null, preview = { preview }) { SendResult.Sent(it.toString()) } },
                gone = { gone++ },
            ) { model ->
                val state by model.state.collectAsState()
                Text("Finishing ${state.finishing?.code}")
            }
        }

        // Sending the details takes the report off the waiting list, and the Details added screen must stay.
        waiting.value = emptyList()
        compose.waitForIdle()

        compose.onNodeWithText("Finishing SN-4K7QX").assertIsDisplayed()
        assertEquals(0, gone)
    }

    @Test
    fun finishingADismissedReportGoesBack() {
        var gone = 0
        compose.setContent { FinishReport(emptyList(), fromTv.code, run = 1, start = { error("no report") }, gone = { gone++ }) {} }
        compose.waitForIdle()

        assertEquals(1, gone)
    }

    @Test
    fun detailsAddedSaysSo() {
        show(PhoneReportState(finishing = fromTv, step = PhoneReportStep.Sent("SN-4K7QX", screenshots = 2, details = true)))

        compose.onNodeWithText("Details added").assertIsDisplayed()
        compose.onNodeWithText("What you added is now with this report.").assertIsDisplayed()
    }
}
