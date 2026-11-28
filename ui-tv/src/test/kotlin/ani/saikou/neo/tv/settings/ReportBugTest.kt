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
import ani.saikou.neo.shared.report.PhoneHandOff
import ani.saikou.neo.shared.report.ReportAccount
import ani.saikou.neo.shared.report.ReportBugState
import ani.saikou.neo.shared.report.ReportCategory
import ani.saikou.neo.shared.report.ReportPreview
import ani.saikou.neo.shared.report.ReportStep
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
    private var onPhones = 0
    private var pairings = 0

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
                            onAddOnPhone = { onPhones++ },
                            onPairPhone = { pairings++ },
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
        compose.onNodeWithText("Screenshot not available").assertIsDisplayed()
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
    fun withAPairedPhoneSentOffersAddDetailsOnMyPhone() {
        show(state.value.copy(picked = ReportCategory.OTHER, step = ReportStep.Sent("SN-4K7M", PhoneHandOff.Ready)))

        compose.onNodeWithText("Thanks. Your report is in.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Report code S N - 4 K 7 M").assertIsDisplayed()
        compose.onNodeWithText("Add details on my phone").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, onPhones)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(1, dones)
    }

    @Test
    fun withNoPairedPhoneSentOffersPairing() {
        show(state.value.copy(picked = ReportCategory.OTHER, step = ReportStep.Sent("SN-4K7M", PhoneHandOff.NoPhone)))

        compose.onNodeWithText("To add what happened or screenshots, pair a phone first. It takes a minute.").assertIsDisplayed()
        compose.onNodeWithText("Pair a phone").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, pairings)
    }

    @Test
    fun handedOffItSaysWhichPhoneAndOffersDone() {
        val onPhone = PhoneHandOff.OnPhone(listOf("kemuri’s Pixel 8"))
        show(state.value.copy(picked = ReportCategory.OTHER, step = ReportStep.Sent("SN-4K7M", onPhone)))
        press(Key.DirectionRight)

        compose.onNodeWithText("Finish it on your phone").assertIsDisplayed()
        compose
            .onNodeWithText("We sent this report to kemuri’s Pixel 8. Open Saikou Neo there, then choose Finish report.")
            .assertIsDisplayed()
        compose.onNodeWithText("Done").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, dones)
    }

    @Test
    fun handedOffToSeveralPhonesItSaysYourPhones() {
        val onPhones = PhoneHandOff.OnPhone(listOf("Pixel", "Galaxy"))
        show(state.value.copy(picked = ReportCategory.OTHER, step = ReportStep.Sent("SN-4K7M", onPhones)))

        compose
            .onNodeWithText("We sent this report to your paired phones. Open Saikou Neo on one of them, then choose Finish report.")
            .assertIsDisplayed()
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
