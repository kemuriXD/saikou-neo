package ani.saikou.neo.phone

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import ani.saikou.neo.phone.theme.PhoneTheme
import ani.saikou.neo.shared.report.ClosedPrompt
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h917dp-xhdpi")
class ClosedUnexpectedlyDialogTest {
    @get:Rule
    val compose = createComposeRule()

    private var sends = 0
    private var closes = 0

    private fun show(prompt: ClosedPrompt) {
        compose.setContent { PhoneTheme { ClosedUnexpectedlyDialog(prompt, onSend = { sends++ }, onClose = { closes++ }) } }
    }

    @Test
    fun hiddenShowsNothing() {
        show(ClosedPrompt.Hidden)

        compose.onNodeWithTag(CLOSED_UNEXPECTEDLY_TAG).assertDoesNotExist()
    }

    @Test
    fun askingOffersSendReportAndNotNow() {
        show(ClosedPrompt.Asking)

        compose.onNodeWithText("Saikou Neo closed unexpectedly").assertExists()
        compose.onNodeWithText("Send report").performClick()
        compose.onNodeWithText("Not now").performClick()
        // The sheet slides away before it answers.
        compose.waitForIdle()

        assertEquals(1, sends)
        assertEquals(1, closes)
    }

    @Test
    fun sendingCannotBePressedAgainButCanBeLeft() {
        show(ClosedPrompt.Sending)

        compose.onNodeWithText("Sending…").assertIsNotEnabled()
        compose.onNodeWithText("Not now").performClick()
        // The sheet slides away before it answers.
        compose.waitForIdle()

        assertEquals(1, closes)
    }

    @Test
    fun aFailedSendSaysThePhoneNotTheTv() {
        show(ClosedPrompt.NotSent)

        compose.onNodeWithText("The phone couldn’t reach the internet. Check its connection, then try again.").assertExists()
    }

    @Test
    fun sentShowsTheCodeAndDone() {
        show(ClosedPrompt.Sent("SN-4K7M"))

        compose.onNodeWithText("Thanks. Quote SN-4K7M if you contact us about it.").assertExists()
        compose.onNodeWithText("Not now").assertDoesNotExist()
        compose.onNodeWithText("Done").performClick()
        // The sheet slides away before it answers.
        compose.waitForIdle()

        assertEquals(1, closes)
    }

    @Test
    fun notSentOffersTryAgain() {
        show(ClosedPrompt.NotSent)

        compose.onNodeWithText("Try again").performClick()

        assertEquals(1, sends)
    }
}
