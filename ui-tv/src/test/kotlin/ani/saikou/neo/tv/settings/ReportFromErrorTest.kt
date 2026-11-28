package ani.saikou.neo.tv.settings

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import ani.saikou.neo.shared.report.PhoneHandOff
import ani.saikou.neo.shared.report.ReportBugState
import ani.saikou.neo.shared.report.ReportCategory
import ani.saikou.neo.shared.report.ReportStep
import ani.saikou.neo.tv.theme.NeoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReportFromErrorTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val state = mutableStateOf(ReportBugState(picked = ReportCategory.PLAYBACK))
    private var sends = 0
    private var dones = 0
    private var closes = 0

    private fun show(screenshot: ImageBitmap? = ImageBitmap(32, 18)) {
        compose.setContent {
            NeoTheme {
                ReportFromError(
                    ReportBug(
                        state.value,
                        onPick = { state.value = state.value.copy(picked = it) },
                        onSend = { sends++ },
                        onDone = { dones++ },
                    ),
                    screenshot = screenshot,
                    onClose = { closes++ },
                )
            }
        }
        compose.waitForIdle()
    }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    @Test
    fun itOpensWithTheErrorsCategoryPickedAndSendReportFocused() {
        show()

        compose.onNodeWithText("Report a bug").assertExists()
        compose.onNodeWithText("Filled in from the error. Change it if it’s wrong.").assertExists()
        compose.onNodeWithTag(reportChoiceTag(ReportCategory.PLAYBACK)).assertIsSelected()
        compose.onNodeWithTag(REPORT_SEND_TAG).assertIsFocused()
        compose.onNodeWithTag(REPORT_PAST_TAG).assertDoesNotExist()
        press(Key.DirectionCenter)

        assertEquals(1, sends)
    }

    @Test
    fun theScreenshotIsTheErrorScreen() {
        show()

        compose.onNodeWithTag(REPORT_SCREENSHOT_TAG).assertExists()
        compose.onNodeWithText("Screenshot · Error").assertExists()
        compose.onNodeWithText("Screenshot not available").assertDoesNotExist()
    }

    @Test
    fun focusStaysInReportABug() {
        show()

        press(Key.DirectionLeft)
        press(Key.DirectionLeft)
        press(Key.DirectionLeft)

        // Left of the categories there's nothing to go to, not even the error screen under it.
        compose.onNode(isFocused()).assertExists()
    }

    @Test
    fun backGoesBackToTheError() {
        show()

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()

        assertEquals(1, closes)
    }

    // Before Android 13, as on Fire OS 7, Back reaches the app as a key the screens see first.
    @Test
    @Config(sdk = [28])
    fun theRemotesBackKeyGoesBackToTheError() {
        show()

        compose.runOnUiThread {
            compose.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
            compose.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
        }
        compose.waitForIdle()

        assertEquals(1, closes)
    }

    @Test
    fun doneAfterSendingGoesBackToTheError() {
        state.value = state.value.copy(step = ReportStep.Sent("SN-PGZC8", PhoneHandOff.OnPhone(listOf("Pixel 9"))))
        show()

        press(Key.DirectionCenter)

        assertEquals(1, closes)
    }
}
