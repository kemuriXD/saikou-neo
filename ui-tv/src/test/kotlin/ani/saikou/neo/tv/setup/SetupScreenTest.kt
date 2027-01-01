package ani.saikou.neo.tv.setup

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.tv.material3.Text
import ani.saikou.neo.shared.account.AniListProfile
import ani.saikou.neo.shared.playback.SkipChoice
import ani.saikou.neo.shared.settings.NextEpisode
import ani.saikou.neo.shared.settings.Settings
import ani.saikou.neo.shared.settings.SubOrDub
import ani.saikou.neo.shared.setup.OpeningsAndEndings
import ani.saikou.neo.shared.setup.SetupState
import ani.saikou.neo.shared.setup.SetupStep
import ani.saikou.neo.shared.sources.InstalledSource
import ani.saikou.neo.tv.theme.NeoTheme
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
class SetupScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val state =
        mutableStateOf(
            SetupState(
                done = false,
                step = SetupStep.HOW_YOU_WATCH,
                settings = Settings(subOrDub = SubOrDub.BOTH, nextEpisode = NextEpisode.AFTER_10),
                account = null,
                sources = emptyList(),
                custom = null,
            ),
        )
    private val adding = mutableStateOf(false)
    private val board = mutableStateOf(false)
    private val setupFocus = FocusRequester()
    private lateinit var focus: FocusManager
    private val calls = mutableListOf<String>()
    private val actions =
        SetupActions(
            onSubOrDub = { calls += "sub-or-dub $it" },
            onOpeningsAndEndings = { calls += "openings $it" },
            onNextEpisode = { calls += "next-episode $it" },
            onNext = { calls += "next" },
            onSignIn = { calls += "sign-in" },
            onBack = {
                calls += "back"
                false
            },
            onSkip = { calls += "skip" },
            onFromPhone = { calls += "from-phone" },
            onTypeCode = { calls += "type-code" },
        )

    private fun press(key: Key) = compose.onRoot().performKeyInput { pressKey(key) }

    private fun show() =
        compose.setContent {
            NeoTheme {
                focus = LocalFocusManager.current
                SetupScreen(
                    state.value,
                    actions,
                    signIn = { Text("Sign-in board") },
                    addSource = { if (board.value) Text("Phone board") },
                    addingSource = adding.value,
                    boardOpen = board.value,
                    modifier = Modifier.focusRequester(setupFocus),
                )
            }
        }

    @Test
    fun howYouWatchShowsTheChoicesWithContinueFocused() {
        show()
        compose.onNodeWithText("How do you like to watch?").assertExists()
        compose.onNodeWithContentDescription("Step 2 of 4").assertExists()
        compose.onNodeWithText("‹  Both  ›").assertExists()
        compose.onNodeWithText("‹  Ask  ›").assertExists()
        compose.onNodeWithText("‹  After 10 s  ›").assertExists()
        compose.waitForIdle()
        compose.onNodeWithText("Continue").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf("next"), calls)
    }

    @Test
    fun leftAndRightChangeAChoiceGoingRound() {
        show()
        compose.waitForIdle()
        press(Key.DirectionUp)
        press(Key.DirectionUp)
        press(Key.DirectionUp)
        compose.onNodeWithTag("setup-sub-or-dub").assertIsFocused()
        press(Key.DirectionRight)
        press(Key.DirectionLeft)
        assertEquals(listOf("sub-or-dub SUB", "sub-or-dub DUB"), calls)
    }

    @Test
    fun downFromTheLastChoiceGoesToContinue() {
        show()
        compose.waitForIdle()
        press(Key.DirectionUp)
        press(Key.DirectionDown)
        compose.onNodeWithText("Continue").assertIsFocused()
    }

    @Test
    fun differingSkipSettingsShowCustomAndContinueKeepsThem() {
        state.value =
            state.value.copy(settings = state.value.settings.copy(skipOpenings = SkipChoice.Never, skipEndings = SkipChoice.Ask))
        show()
        compose.onNodeWithText("‹  Custom  ›").assertExists()
        compose.waitForIdle()
        // A choice says more once it has focus.
        press(Key.DirectionUp)
        press(Key.DirectionUp)
        compose.onNodeWithText("Set differently in Settings. Custom keeps both").assertExists()
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(listOf("next"), calls)
    }

    @Test
    fun customStepsOnToTheSameChoiceForBoth() {
        state.value =
            SetupState(
                done = false,
                step = SetupStep.HOW_YOU_WATCH,
                settings = Settings(skipOpenings = SkipChoice.Never, skipEndings = SkipChoice.Ask),
                account = null,
                sources = emptyList(),
                custom = OpeningsAndEndings.Custom(SkipChoice.Never, SkipChoice.Ask),
            )
        show()
        compose.waitForIdle()
        press(Key.DirectionUp)
        press(Key.DirectionUp)
        press(Key.DirectionRight)
        assertEquals(listOf("openings ${OpeningsAndEndings.Both(SkipChoice.Ask)}"), calls)
    }

    @Test
    fun backAsksAndSkipSetupSkips() {
        show()
        compose.waitForIdle()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("Continue").assertIsFocused()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(listOf("back", "skip"), calls)
    }

    @Test
    fun theWelcomeSetsUpSignsInOrSkips() {
        state.value = state.value.copy(step = SetupStep.WELCOME)
        show()
        compose.onNodeWithText("Watch anime on your TV").assertExists()
        compose.onNodeWithContentDescription("Step 1 of 4").assertExists()
        compose.waitForIdle()
        compose.onNodeWithText("Set up this TV").assertIsFocused()
        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(listOf("next", "sign-in", "skip"), calls)
    }

    @Test
    fun allSetStartsWatching() {
        state.value = state.value.copy(step = SetupStep.ALL_SET)
        show()
        compose.onNodeWithText("You’re all set").assertExists()
        compose.waitForIdle()
        compose.onNodeWithText("Start watching").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf("next"), calls)
    }

    @Test
    fun eachScreenFocusesItsFirstButton() {
        state.value = state.value.copy(step = SetupStep.WELCOME)
        show()
        mapOf(
            SetupStep.HOW_YOU_WATCH to "Continue",
            SetupStep.ADD_A_SOURCE to "Add with my phone",
            SetupStep.ALL_SET to "Start watching",
            SetupStep.WELCOME to "Set up this TV",
        ).forEach { (step, button) ->
            state.value = state.value.copy(step = step)
            compose.waitForIdle()
            compose.onNodeWithText(button).assertIsFocused()
        }
    }

    @Test
    fun aSourceComesFromThePhoneOrATypedCodeOrLater() {
        state.value = state.value.copy(step = SetupStep.ADD_A_SOURCE)
        show()
        compose.waitForIdle()
        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(listOf("from-phone", "type-code", "next"), calls)
    }

    @Test
    fun thePhonesBoardHasNothingUnderItAndLeavingItGoesBack() {
        state.value = state.value.copy(step = SetupStep.ADD_A_SOURCE)
        board.value = true
        show()
        compose.onNodeWithText("Phone board").assertExists()
        compose.onNodeWithText("Add a source to start watching").assertDoesNotExist()

        board.value = false
        compose.waitForIdle()
        compose.onNodeWithText("Add with my phone").assertIsFocused()
    }

    @Test
    fun signedOutYourListIsTheSignInBoard() {
        state.value = state.value.copy(step = SetupStep.YOUR_LIST)
        show()
        compose.onNodeWithText("Sign-in board").assertExists()
    }

    @Test
    fun signedInYourListSaysSoWithContinueFocused() {
        state.value = state.value.copy(step = SetupStep.YOUR_LIST, account = AniListProfile(1, "Hikari", null))
        show()
        compose.onNodeWithText("Welcome back, Hikari").assertExists()
        compose.onNodeWithText("Hikari").assertExists()
        compose.waitForIdle()
        compose.onNodeWithText("Continue").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf("next"), calls)
    }

    @Test
    fun noSourcesShowsTheBoard() {
        state.value = state.value.copy(step = SetupStep.ADD_A_SOURCE)
        show()
        compose.onNodeWithText("Add a source to start watching").assertExists()
    }

    @Test
    fun addedSourcesShowWithContinueFocused() {
        state.value =
            state.value.copy(
                step = SetupStep.ADD_A_SOURCE,
                sources = listOf(InstalledSource("e", "Example source", "1.4.0")),
            )
        show()
        compose.onNodeWithText("Your sources are ready").assertExists()
        compose.onNodeWithText("Version 1.4.0").assertExists()
        compose.waitForIdle()
        compose.onNodeWithText("Continue").assertIsFocused()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        compose.onNodeWithText("Add a source to start watching").assertExists()
    }

    @Test
    fun theBoardStaysWhileSourcesInstallAndTheListShowsOnceTheyHave() {
        state.value = state.value.copy(step = SetupStep.ADD_A_SOURCE)
        adding.value = true
        show()
        // Three ticked: each one installed shows up in the state before the next starts.
        repeat(3) { installed ->
            state.value = state.value.copy(sources = List(installed + 1) { InstalledSource("s$it", "Source $it", "1.0") })
            compose.waitForIdle()
            compose.onNodeWithText("Add a source to start watching").assertExists()
        }
        adding.value = false
        compose.waitForIdle()
        compose.onNodeWithText("Your sources are ready").assertExists()
        compose.onNodeWithText("Continue").assertIsFocused()
    }

    @Test
    fun addAnotherKeepsTheBoardUntilWhatItAddsHasInstalled() {
        state.value =
            state.value.copy(step = SetupStep.ADD_A_SOURCE, sources = listOf(InstalledSource("e", "Example source", "1.4.0")))
        show()
        compose.waitForIdle()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        compose.onNodeWithText("Add a source to start watching").assertExists()
        adding.value = true
        state.value = state.value.copy(sources = state.value.sources.orEmpty() + InstalledSource("f", "Another", "1.0"))
        compose.waitForIdle()
        compose.onNodeWithText("Add a source to start watching").assertExists()
        adding.value = false
        compose.waitForIdle()
        compose.onNodeWithText("Your sources are ready").assertExists()
    }

    @Test
    fun laterAfterAddAnotherGoesBackToTheList() {
        state.value =
            state.value.copy(step = SetupStep.ADD_A_SOURCE, sources = listOf(InstalledSource("e", "Example source", "1.4.0")))
        show()
        compose.waitForIdle()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        compose.onNodeWithText("Do this later").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithText("Your sources are ready").assertExists()
    }

    @Test
    fun focusGoesBackIntoSetupWhenAsked() {
        show()
        compose.waitForIdle()
        press(Key.DirectionUp)
        compose.onNodeWithTag("setup-next-episode").assertIsFocused()
        compose.runOnUiThread { focus.clearFocus(force = true) }
        compose.onNodeWithTag("setup-next-episode").assertIsNotFocused()
        compose.runOnUiThread { assertTrue(setupFocus.requestFocus()) }
        compose.onNode(isFocused() and hasAnyAncestor(hasTestTag(SETUP_TAG))).assertExists()
    }
}
