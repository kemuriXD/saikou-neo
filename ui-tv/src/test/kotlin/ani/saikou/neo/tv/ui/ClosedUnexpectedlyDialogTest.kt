package ani.saikou.neo.tv.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import ani.saikou.neo.shared.report.ClosedPrompt
import ani.saikou.neo.shared.report.PhoneHandOff
import ani.saikou.neo.tv.theme.NeoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-television")
class ClosedUnexpectedlyDialogTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var sends = 0
    private var closes = 0
    private var onPhones = 0
    private var pairings = 0

    private fun show(prompt: ClosedPrompt) {
        compose.setContent {
            NeoTheme {
                ClosedUnexpectedlyDialog(
                    prompt,
                    onSend = { sends++ },
                    onClose = { closes++ },
                    onAddOnPhone = { onPhones++ },
                    onPairPhone = { pairings++ },
                )
            }
        }
    }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    @Test
    fun aDialogKeepsFocusIn() {
        show(ClosedPrompt.Asking)

        press(Key.DirectionUp)
        press(Key.DirectionLeft)

        compose.onNodeWithTag(CLOSED_UNEXPECTEDLY_FIRST_TAG).assertIsFocused()
    }

    @Test
    fun hiddenShowsNothing() {
        show(ClosedPrompt.Hidden)

        compose.onNodeWithTag(CLOSED_UNEXPECTEDLY_TAG).assertDoesNotExist()
    }

    @Test
    fun askingFocusesSendReport() {
        show(ClosedPrompt.Asking)

        compose.onNodeWithText("Saikou Neo closed unexpectedly").assertExists()
        compose.onNodeWithTag(CLOSED_UNEXPECTEDLY_FIRST_TAG).assertIsFocused()
        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)

        assertEquals(1, sends)
        assertEquals(1, closes)
    }

    @Test
    fun sentWithAPairedPhoneOffersAddDetailsOnMyPhone() {
        show(ClosedPrompt.Sent("SN-4K7M", PhoneHandOff.Ready))

        compose.onNodeWithText("Thanks. Quote SN-4K7M if you contact us about it.").assertExists()
        compose.onNodeWithText("Add details on my phone").assertIsFocused()
        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)

        assertEquals(1, onPhones)
        assertEquals(1, closes)
    }

    @Test
    fun sentWithNoPairedPhoneOffersPairing() {
        show(ClosedPrompt.Sent("SN-4K7M", PhoneHandOff.NoPhone))

        compose
            .onNodeWithText("Thanks. Quote SN-4K7M if you contact us about it. To add what happened or screenshots, pair a phone first.")
            .assertExists()
        compose.onNodeWithText("Pair a phone").assertIsFocused()
        press(Key.DirectionCenter)

        assertEquals(1, pairings)
    }

    @Test
    fun handedOffItSaysWhichPhoneAndMovesFocusToDone() {
        var prompt by mutableStateOf<ClosedPrompt>(ClosedPrompt.Sent("SN-4K7M", PhoneHandOff.Ready))
        compose.setContent { NeoTheme { ClosedUnexpectedlyDialog(prompt, onSend = {}, onClose = { closes++ }) } }
        compose.waitForIdle()

        prompt = ClosedPrompt.Sent("SN-4K7M", PhoneHandOff.OnPhone(listOf("Pixel 9")))
        compose.waitForIdle()

        compose.onNodeWithText("Finish it on your phone").assertExists()
        compose.onNodeWithText("We sent this report to Pixel 9. Open Saikou Neo there, then choose Finish report.").assertExists()
        compose.onNodeWithText("Done").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, closes)
    }

    @Test
    fun notSentOffersTryAgain() {
        show(ClosedPrompt.NotSent)

        compose.onNodeWithText("The report didn’t send").assertExists()
        compose.onNodeWithText("Try again").assertIsFocused()
        press(Key.DirectionCenter)

        assertEquals(1, sends)
    }

    @Test
    fun sendingCanBeLeft() {
        show(ClosedPrompt.Sending)

        compose.onNodeWithText("Sending…").assertExists()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)

        assertEquals(1, closes)
    }

    @Test
    fun sendingThenSentMovesFocusToItsFirstButton() {
        var prompt by mutableStateOf<ClosedPrompt>(ClosedPrompt.Asking)
        compose.setContent { NeoTheme { ClosedUnexpectedlyDialog(prompt, onSend = {}, onClose = {}) } }
        compose.waitForIdle()

        prompt = ClosedPrompt.Sending
        compose.waitForIdle()
        prompt = ClosedPrompt.Sent("SN-4K7M", PhoneHandOff.Ready)
        compose.waitForIdle()

        compose.onNodeWithText("Add details on my phone").assertIsFocused()
    }

    @Test
    fun aScreenUnderItThatTakesFocusLaterGivesItBack() {
        var loaded by mutableStateOf(false)
        compose.setContent {
            NeoTheme {
                Box(Modifier.fillMaxSize()) {
                    val play = remember { FocusRequester() }
                    if (loaded) {
                        NeoButton("Play", onClick = {}, modifier = Modifier.focusRequester(play).testTag("play"))
                        LaunchedEffect(Unit) { play.requestFocus() }
                    }
                    ClosedUnexpectedlyDialog(ClosedPrompt.Asking, onSend = {}, onClose = {})
                }
            }
        }
        compose.waitForIdle()

        loaded = true
        compose.waitForIdle()

        compose.onNodeWithTag(CLOSED_UNEXPECTEDLY_FIRST_TAG).assertIsFocused()
    }
}
