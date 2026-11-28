package ani.saikou.neo.tv.settings

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import ani.saikou.neo.shared.report.NotSentReason
import ani.saikou.neo.shared.report.ReportAccount
import ani.saikou.neo.shared.report.ReportBugState
import ani.saikou.neo.shared.report.ReportCategory
import ani.saikou.neo.shared.report.ReportPreview
import ani.saikou.neo.shared.report.ReportStep
import ani.saikou.neo.shared.report.ScreenSnapshot
import ani.saikou.neo.shared.settings.Settings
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
class ReportBugTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val state =
        mutableStateOf(
            ReportBugState(
                snapshot = ScreenSnapshot(null, mapOf("screen" to "home")),
                preview =
                    ReportPreview(
                        mapOf("version" to "0.1.0", "channel" to "alpha", "manufacturer" to "Amazon", "model" to "AFTMM"),
                        ReportAccount("7", "kemuri"),
                    ),
            ),
        )
    private val picked = mutableListOf<ReportCategory>()
    private var sends = 0
    private var dones = 0

    private fun show(report: ReportBugState? = null) {
        report?.let { state.value = it }
        compose.setContent {
            NeoTheme {
                SettingsScreen(
                    Settings(),
                    onChoose = { _, _ -> },
                    start = SettingsCategory.REPORT,
                    report =
                        ReportBug(
                            state.value,
                            onPick = { category ->
                                picked += category
                                state.value = state.value.copy(picked = category)
                            },
                            onSend = { sends++ },
                            onDone = { dones++ },
                        ),
                )
            }
        }
    }

    private fun press(
        key: Key,
        times: Int = 1,
    ) = repeat(times) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    @Test
    fun aBuildThatCantSendHasNoReportABug() {
        compose.setContent { NeoTheme { SettingsScreen(Settings(), onChoose = { _, _ -> }) } }

        compose.onNodeWithTag(settingsCategoryTag(SettingsCategory.REPORT)).assertDoesNotExist()
    }

    @Test
    fun itShowsTheChoicesAndWhatsIncluded() {
        show()

        compose.onNodeWithText("Won’t play or keeps stopping").assertIsDisplayed()
        compose.onNodeWithText("Something else").assertIsDisplayed()
        compose.onNodeWithText("Saikou Neo 0.1.0 alpha · Amazon AFTMM").assertIsDisplayed()
        compose.onNodeWithText("AniList: kemuri").assertIsDisplayed()
        compose.onNodeWithText("No screenshot").assertIsDisplayed()
        compose.onNodeWithText("Nothing leaves the TV until you send.").assertIsDisplayed()
    }

    @Test
    fun sendReportCantBeFocusedUntilSomethingIsPicked() {
        show()
        press(Key.DirectionRight)
        compose.onNodeWithTag(reportChoiceTag(ReportCategory.PLAYBACK)).assertIsFocused()

        press(Key.DirectionRight)

        compose.onNodeWithTag(reportChoiceTag(ReportCategory.PLAYBACK)).assertIsFocused()
    }

    @Test
    fun twoClicksPickAndSend() {
        show()
        press(Key.DirectionRight)
        press(Key.DirectionDown, 2)

        press(Key.DirectionCenter)
        compose.onNodeWithTag(REPORT_SEND_TAG).assertIsFocused()
        press(Key.DirectionCenter)

        assertEquals(listOf(ReportCategory.SYNC), picked)
        assertEquals(1, sends)
        compose.onNodeWithTag(reportChoiceTag(ReportCategory.SYNC)).assertIsSelected()
    }

    @Test
    fun sentShowsTheCodeWithDoneFocused() {
        show(state.value.copy(picked = ReportCategory.OTHER, step = ReportStep.Sent("SN-4K7M")))
        press(Key.DirectionRight)

        compose.onNodeWithText("Thanks. Your report is in.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Report code S N - 4 K 7 M").assertIsDisplayed()
        compose.onNodeWithText("Done").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, dones)
    }

    @Test
    fun noInternetOffersTryAgain() {
        show(state.value.copy(picked = ReportCategory.OTHER, step = ReportStep.NotSent(NotSentReason.OFFLINE)))
        press(Key.DirectionRight)

        compose.onNodeWithText("Try again").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, sends)
    }

    @Test
    fun theDailyLimitSaysSoAndOffersDone() {
        show(state.value.copy(picked = ReportCategory.OTHER, step = ReportStep.NotSent(NotSentReason.DAILY_LIMIT)))

        compose.onNodeWithText("You’ve sent 10 reports today. Try again tomorrow.").assertIsDisplayed()
        compose.onNodeWithText("Done").assertIsDisplayed()
    }

    @Test
    fun aVersionThatNamesItsChannelDoesntSayItTwice() {
        show(state.value.copy(preview = ReportPreview(mapOf("version" to "0.1.0-alpha", "channel" to "alpha", "model" to "AFTMM"), null)))

        compose.onNodeWithText("Saikou Neo 0.1.0-alpha · AFTMM").assertIsDisplayed()
        compose.onNodeWithText("No AniList account").assertIsDisplayed()
    }
}
