package ani.saikou.neo.phone

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import ani.saikou.neo.phone.theme.PhoneTheme
import ani.saikou.neo.shared.account.AniListProfile
import ani.saikou.neo.shared.discord.DiscordPhoneState
import ani.saikou.neo.shared.discord.DiscordProblem
import ani.saikou.neo.shared.discord.DiscordProfile
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// The design's phone frames are 412 × 917 dp.
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h917dp")
class DiscordScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private val kemuri = DiscordProfile("80351110224678912", "kemuri", "Kemuri", "https://cdn.discordapp.com/embed/avatars/0.png")
    private val signedOut = DiscordPhoneState(loading = false)

    private fun show(
        state: DiscordPhoneState,
        actions: DiscordActions = DiscordActions(),
    ) = compose.setContent { PhoneTheme { DiscordScreen(state, actions) } }

    @Test
    fun signedOutSaysWhatItDoesAndConnectOpensDiscord() {
        var connects = 0
        show(signedOut, DiscordActions(connect = { connects++ }))

        compose.onNodeWithText("Show what you’re watching on a TV as your Discord status.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("It can’t see your messages or friends.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Connect Discord").performClick()

        assertEquals(1, connects)
    }

    @Test
    fun whileTheAnswerIsReadConnectWaits() {
        show(signedOut.copy(finishing = true))

        compose.onNodeWithText("Connect Discord").assertIsNotEnabled()
    }

    @Test
    fun aCancelledSignInSaysSoWithTryAgainAndDismiss() {
        var retries = 0
        var dismissed = 0
        show(signedOut.copy(problem = DiscordProblem.Cancelled), DiscordActions(retry = { retries++ }, dismiss = { dismissed++ }))

        compose.onNodeWithText("Discord sign-in cancelled").assertIsDisplayed()
        compose.onNodeWithText("Nothing was connected. You can try again whenever you like.").assertIsDisplayed()
        compose.onNodeWithText("Try again").performClick()
        compose.onNodeWithText("Dismiss").performClick()

        assertEquals(1, retries)
        assertEquals(1, dismissed)
    }

    @Test
    fun aSignInThatDidntWorkSaysSo() {
        show(signedOut.copy(problem = DiscordProblem.Failed))

        compose.onNodeWithText("Discord sign-in didn’t work").assertIsDisplayed()
        compose.onNodeWithText("Discord didn’t finish signing you in. Check this phone is online, then try again.").assertIsDisplayed()
        compose.onNodeWithText("Connect Discord").assertIsDisplayed()
    }

    @Test
    fun signedInShowsTheNameAndUsername() {
        show(signedOut.copy(profile = kemuri))

        compose.onNodeWithText("Kemuri").assertIsDisplayed()
        compose.onNodeWithText("Signed in to Discord as kemuri").assertIsDisplayed()
        assertEquals(0, compose.onAllNodesWithText("Connect Discord").fetchSemanticsNodes().size)
    }

    @Test
    fun signOutAsksFirst() {
        var signOuts = 0
        show(signedOut.copy(profile = kemuri), DiscordActions(signOut = { signOuts++ }))

        compose.onNodeWithText("Sign out of Discord").performClick()
        compose.onNodeWithText("Sign out of Discord?").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(0, signOuts)

        compose.onNodeWithText("Sign out of Discord").performClick()
        compose.onNodeWithText("Sign out").performClick()
        // The sheet slides away before it answers.
        compose.waitForIdle()
        assertEquals(1, signOuts)
    }

    @Test
    fun whileLoadingNeitherStateShows() {
        show(DiscordPhoneState())

        assertEquals(0, compose.onAllNodesWithText("Connect Discord").fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithText("Sign out of Discord").fetchSemanticsNodes().size)
    }

    @Test
    fun accountHasADiscordRowUnderConnections() {
        var opened = 0
        compose.setContent {
            PhoneTheme {
                AccountScreen(
                    AniListProfile(1, "Kemuri", null, null),
                    "0.7.0 alpha",
                    onOpen = {},
                    onDiscord = { opened++ },
                )
            }
        }

        compose.onNodeWithText("Connections").assertIsDisplayed()
        compose.onNodeWithText("Show what you’re watching as your status").assertIsDisplayed()
        compose.onNodeWithText("Discord").performClick()

        assertEquals(1, opened)
    }
}
