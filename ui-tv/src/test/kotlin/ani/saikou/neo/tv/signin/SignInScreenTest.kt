package ani.saikou.neo.tv.signin

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import ani.saikou.neo.shared.account.AniListProfile
import ani.saikou.neo.shared.pairing.TvPairingNote
import ani.saikou.neo.shared.pairing.TvSignInState
import ani.saikou.neo.tv.theme.NeoTheme
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class SignInScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val state = mutableStateOf<TvSignInState>(TvSignInState.Waiting("saikouneo://pair?v=1", "K74Q9M", 581))
    private var newCodes = 0
    private var left = 0
    private var home = 0
    private var network = 0

    private fun press(key: Key) = compose.onRoot().performKeyInput { pressKey(key) }

    private fun show(
        purpose: SignInPurpose = SignInPurpose.SignIn,
        inSetup: Boolean = false,
    ) = compose.setContent {
        NeoTheme {
            SignInScreen(state.value, { newCodes++ }, { left++ }, { home++ }, { network++ }, inSetup, purpose)
        }
    }

    @Test
    fun waitingShowsTheStepsTheCodeAndHowLongItLasts() {
        show()
        compose.onNodeWithText("Sign in with your phone").assertExists()
        compose.onNodeWithContentDescription("Code K 7 4 Q 9 M").assertExists()
        compose.onNodeWithText("Works for 10 more minutes").assertExists()
        compose.onNodeWithText("Get a new code").assertIsFocused()
        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(1, newCodes)
        assertEquals(1, left)
    }

    @Test
    fun theCheckCodeShowsInTwoGroupsAndOnlyCancelIsOffered() {
        state.value = TvSignInState.CheckCode("482913")
        show()
        compose.onNodeWithContentDescription("Check code 4 8 2 9 1 3").assertExists()
        compose.onNodeWithText("Get a new code").assertDoesNotExist()
        compose.onNodeWithText("Cancel").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, left)
    }

    @Test
    fun anExpiredCodeSaysSoAndOffersANewOne() {
        state.value = TvSignInState.Expired("K74Q9M")
        show()
        compose.onNodeWithText("That code ran out").assertExists()
        compose.onNodeWithText("Get a new code").assertIsFocused()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun focusMovesToGoToHomeWhenThePhoneConfirms() {
        state.value = TvSignInState.CheckCode("482913")
        show()
        compose.onNodeWithText("Cancel").assertIsFocused()

        state.value = TvSignInState.SignedIn(AniListProfile(7, "Hikari", null))
        compose.onNodeWithText("Go to Home").assertIsFocused()
        // Drawn focused too: the paper fill, not the tonal one (seen on the Fire TV).
        val bounds = compose.onNodeWithText("Go to Home").fetchSemanticsNode().boundsInRoot
        val fill = compose.onRoot().captureToImage().toPixelMap()[bounds.left.toInt() + 16, bounds.center.y.toInt()]
        assertTrue("Go to Home isn’t drawn focused: $fill", fill.red > 0.8f && fill.green > 0.8f)
    }

    @Test
    fun focusMovesToGetANewCodeWhenPairingStops() {
        state.value = TvSignInState.CheckCode("482913")
        show()

        state.value = TvSignInState.Stopped
        compose.onNodeWithText("Get a new code").assertIsFocused()
    }

    @Test
    fun aPhoneThatLeftLeavesANoteUnderTheSameCode() {
        state.value = TvSignInState.CheckCode("482913")
        show()

        state.value = TvSignInState.Waiting("saikouneo://pair?v=1", "K74Q9M", 512, TvPairingNote.StoppedOnPhone)
        compose.onNodeWithContentDescription("Code K 7 4 Q 9 M").assertExists()
        compose.onNodeWithText("Pairing was stopped on your phone.").assertExists()
        compose.onNodeWithText("This code still works.").assertExists()
        compose.onNodeWithText("Get a new code").assertIsFocused()
    }

    @Test
    fun eachNoteSaysWhyThePhoneLeft() {
        show()
        val notes =
            mapOf(
                TvPairingNote.StoppedOnPhone to "Pairing was stopped on your phone.",
                TvPairingNote.CancelledOnPhone to "Pairing was cancelled on your phone.",
                TvPairingNote.AniListRefused to "AniList didn’t accept the account.",
                TvPairingNote.AniListUnreachable to "Couldn’t reach AniList.",
                TvPairingNote.LostConnection to "Lost the connection to your phone.",
                TvPairingNote.TookTooLong to "Your phone took too long.",
            )
        notes.forEach { (note, text) ->
            state.value = TvSignInState.Waiting("saikouneo://pair?v=1", "K74Q9M", 512, note)
            compose.onNodeWithText(text).assertExists()
        }
    }

    @Test
    fun noNoteBeforeAPhoneLeaves() {
        show()
        compose.onNodeWithText("This code still works.").assertDoesNotExist()
    }

    @Test
    fun aTvWithNoNetworkSaysSoAndTriesAgain() {
        state.value = TvSignInState.NoNetwork
        show()
        compose.onNodeWithText("This TV isn’t online").assertExists()
        compose.onNodeWithText("Try again").assertIsFocused()
        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(1, newCodes)
        assertEquals(1, network)
    }

    @Test
    fun inSetupItGoesOnWithoutSigningIn() {
        show(inSetup = true)
        compose.onNodeWithText("Not now").assertDoesNotExist()
        compose.onNodeWithText("Watch without signing in").assertExists()
        compose.waitForIdle()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(1, left)
    }

    // The mark in the middle hides part of the code, so a phone has to read it from the rest.
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun theCodeCanBeReadWithTheMarkOverIt() {
        val text = "saikouneo://pair?v=1&h=192.168.1.20&p=48211&k=" + "Ab3_".repeat(11)
        state.value = TvSignInState.Waiting(text, "K74Q9M", 581)
        show()
        compose.waitForIdle()
        val image = compose.onRoot().captureToImage()
        val pixels = IntArray(image.width * image.height).also { image.readPixels(it) }
        val source = RGBLuminanceSource(image.width, image.height, pixels)
        assertEquals(text, QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source))).text)
    }

    @Test
    fun signedInShowsTheNameAndGoesHome() {
        state.value = TvSignInState.SignedIn(AniListProfile(7, "Hikari", null))
        show()
        compose.onNodeWithText("Welcome back, Hikari").assertExists()
        compose.onNodeWithText("Go to Home").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, home)
    }

    @Test
    fun pairingAPhoneHasItsOwnTitleAndSteps() {
        show(SignInPurpose.PairPhone)

        compose.onNodeWithText("Pair a phone with this TV").assertExists()
        compose.onNodeWithText("Sign in with your phone").assertDoesNotExist()
        compose.onNodeWithText("Open Saikou Neo on the phone you want to pair").assertExists()
        compose.onNodeWithText("This TV then uses that phone’s AniList account", substring = true).assertExists()
        compose.onNodeWithText("Get a new code").assertIsFocused()
    }

    @Test
    fun signingInKeepsTheSignInWording() {
        show(SignInPurpose.SignIn)

        compose.onNodeWithText("Sign in with your phone").assertExists()
        compose.onNodeWithText("Open Saikou Neo on your phone").assertExists()
        compose.onNodeWithText("Pair a phone with this TV").assertDoesNotExist()
    }

    @Test
    fun aPairedPhoneSaysSoAndDoneGoesBack() {
        state.value = TvSignInState.SignedIn(AniListProfile(7, "Hikari", null))
        show(SignInPurpose.PairPhone)

        compose.onNodeWithText("Your phone is paired").assertExists()
        compose.onNodeWithText("account Hikari", substring = true).assertExists()
        compose.onNodeWithText("Done").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, left)
        assertEquals(0, home)
    }
}
