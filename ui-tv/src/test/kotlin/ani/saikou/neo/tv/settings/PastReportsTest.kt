package ani.saikou.neo.tv.settings

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import ani.saikou.neo.shared.report.PastReport
import ani.saikou.neo.shared.report.PastReportRow
import ani.saikou.neo.shared.report.PastReportStatus
import ani.saikou.neo.shared.report.PastReportsState
import ani.saikou.neo.shared.report.ReportBugState
import ani.saikou.neo.shared.settings.Settings
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NOTICE_UNDO_TAG
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class PastReportsTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val sentAt = 1_795_000_000_000L
    private val rows =
        listOf(
            PastReportRow(PastReport("SN-4K7Q", sentAt, "playback", "player"), PastReportStatus.SENT),
            PastReportRow(PastReport("SN-T3MW", sentAt, "crash", "home"), PastReportStatus.SENT),
            PastReportRow(PastReport("SN-H8PD", sentAt, "something_new", null), PastReportStatus.EXPIRED),
        )
    private val past = mutableStateOf(PastReportsState(rows = rows))
    private val deleted = mutableListOf<String>()
    private var keeps = 0
    private var clears = 0
    private var undos = 0

    private fun show(state: PastReportsState = past.value) {
        past.value = state
        compose.setContent {
            NeoTheme {
                SettingsScreen(
                    Settings(),
                    onChoose = { _, _ -> },
                    start = SettingsCategory.ABOUT,
                    about = testAbout,
                    report =
                        ReportBug(
                            ReportBugState(),
                            past = past.value,
                            pastActions =
                                PastActions(
                                    onOpen = { past.value = past.value.copy(open = true) },
                                    onClose = { past.value = past.value.copy(open = false, confirmingClear = false) },
                                    onDelete = { code ->
                                        deleted += code
                                        past.value =
                                            past.value.copy(
                                                deleted =
                                                    past.value.rows
                                                        ?.first { it.report.code == code }
                                                        ?.report,
                                                rows =
                                                    past.value.rows
                                                        .orEmpty()
                                                        .filterNot { it.report.code == code },
                                            )
                                    },
                                    onAskClear = { past.value = past.value.copy(confirmingClear = true) },
                                    onClear = {
                                        clears++
                                        past.value = past.value.copy(rows = emptyList(), confirmingClear = false)
                                    },
                                    onUndo = {
                                        undos++
                                        past.value = past.value.copy(deleted = null)
                                    },
                                    onKeep = {
                                        keeps++
                                        past.value = past.value.copy(confirmingClear = false)
                                    },
                                ),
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

    private fun openReport() {
        press(Key.DirectionRight)
        press(Key.DirectionDown, 5)
        compose.onNodeWithTag(ABOUT_REPORT_TAG).assertIsFocused()
        press(Key.DirectionCenter)
    }

    // OK on the first report opens its panel, with Delete focused.
    private fun openFirst() {
        press(Key.DirectionRight)
        compose.onNodeWithTag(pastRowTag("SN-4K7Q")).assertIsFocused()
        press(Key.DirectionCenter)
        compose.onNodeWithTag(pastDeleteTag("SN-4K7Q")).assertIsFocused()
    }

    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    @Test
    fun reportABugLeadsToTheListAndItsFirstReport() {
        show()
        openReport()
        press(Key.DirectionDown, 6)
        compose.onNodeWithTag(REPORT_PAST_TAG).assertIsFocused()

        press(Key.DirectionCenter)

        compose.onNodeWithTag(pastRowTag("SN-4K7Q")).assertIsFocused()
        assertEquals(emptyList<String>(), deleted)
    }

    @Test
    fun eachReportShowsWhatWentWrongItsCodeAndScreen() {
        show(past.value.copy(open = true))

        val first = description(pastRowTag("SN-4K7Q"))
        assertTrue(first, first.startsWith("Won’t play or keeps stopping, Report code S N - 4 K 7 Q, Sent "))
        assertTrue(first, first.endsWith(" · Player"))
        assertTrue(description(pastRowTag("SN-T3MW")).startsWith("Closed unexpectedly, "))
        // A category this build doesn't know reads as Something else, and a missing screen is left out.
        val expired = description(pastRowTag("SN-H8PD"))
        assertTrue(expired, expired.startsWith("Something else, "))
        assertTrue(expired, !expired.contains(" · "))
        compose.onNodeWithText("Expired", useUnmergedTree = true).assertIsDisplayed()
    }

    private fun description(tag: String): String =
        compose
            .onNodeWithTag(tag)
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .config[SemanticsProperties.ContentDescription]
            .single()

    @Test
    fun theDateIsTheDayItWasSent() {
        show(past.value.copy(open = true))

        compose.onNodeWithTag(pastRowTag("SN-4K7Q")).assertIsDisplayed()
        val day = java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault()).format(java.util.Date(sentAt))
        assertTrue(description(pastRowTag("SN-4K7Q")).contains("Sent $day"))
    }

    @Test
    fun deleteTakesOneOffAndFocusMovesToTheNextReport() {
        show(past.value.copy(open = true))
        openFirst()
        compose.onNodeWithText("Only taken off the list on this TV", useUnmergedTree = true).assertIsDisplayed()

        press(Key.DirectionCenter)

        assertEquals(listOf("SN-4K7Q"), deleted)
        compose.onNodeWithTag(pastRowTag("SN-T3MW")).assertIsFocused()
    }

    @Test
    fun backFromAReportReturnsToItsRow() {
        show(past.value.copy(open = true))
        openFirst()

        back()

        compose.onNodeWithTag(SETTINGS_PANEL_TAG).assertDoesNotExist()
        compose.onNodeWithTag(pastRowTag("SN-4K7Q")).assertIsFocused()
        assertEquals(emptyList<String>(), deleted)
    }

    @Test
    fun deletingShowsUndoAndOkPutsItBack() {
        show(past.value.copy(open = true))
        openFirst()
        press(Key.DirectionCenter)

        compose.onNodeWithTag(PAST_NOTICE_TAG).assertIsDisplayed()
        compose.onNodeWithText("Report SN-4K7Q deleted").assertIsDisplayed()
        compose.onNodeWithTag(NOTICE_UNDO_TAG).assertIsSelected()
        press(Key.DirectionCenter)

        assertEquals(1, undos)
        compose.onNodeWithTag(PAST_NOTICE_TAG).assertDoesNotExist()
        assertEquals(listOf("SN-4K7Q"), deleted)
    }

    @Test
    fun aDPadKeyTakesFocusOffUndoAndLeavesTheReport() {
        show(past.value.copy(open = true))
        openFirst()
        press(Key.DirectionCenter)

        press(Key.DirectionDown)

        compose.onNodeWithTag(NOTICE_UNDO_TAG).assertIsNotSelected()
        compose.onNodeWithTag(pastRowTag("SN-T3MW")).assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(0, undos)
    }

    @Test
    fun clearAllAsksFirstWithKeepThemFocused() {
        show(past.value.copy(open = true))
        press(Key.DirectionRight)
        press(Key.DirectionDown, 3)
        compose.onNodeWithTag(PAST_CLEAR_TAG).assertIsFocused()

        press(Key.DirectionCenter)

        compose.onNodeWithTag(CLEAR_PAST_DIALOG_TAG).assertIsDisplayed()
        compose.onNodeWithText("This clears the list on this TV. The reports stay with us until they expire.").assertIsDisplayed()
        compose.onNodeWithText("Keep them").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, keeps)
        assertEquals(0, clears)
        compose.onNodeWithTag(PAST_CLEAR_TAG).assertIsFocused()
    }

    @Test
    fun clearAllInTheDialogClearsThem() {
        show(past.value.copy(open = true, confirmingClear = true))

        press(Key.DirectionRight)
        press(Key.DirectionCenter)

        assertEquals(1, clears)
        compose.onNodeWithText("No reports yet").assertIsDisplayed()
    }

    @Test
    fun anEmptyListSaysSoWithoutClearAll() {
        show(PastReportsState(rows = emptyList(), open = true))

        compose.onNodeWithText("No reports yet").assertIsDisplayed()
        compose.onNodeWithText("When you send a report from this TV, its code shows up here.").assertIsDisplayed()
        compose.onNodeWithTag(PAST_CLEAR_TAG).assertDoesNotExist()
    }

    @Test
    fun backReturnsToReportABug() {
        show(past.value.copy(open = true))
        press(Key.DirectionRight)

        back()

        compose.onNodeWithTag(pastRowTag("SN-4K7Q")).assertDoesNotExist()
        compose.onNodeWithTag(ABOUT_REPORT_TAG).assertIsFocused()
    }
}
