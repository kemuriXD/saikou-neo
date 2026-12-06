package ani.saikou.neo.phone

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import ani.saikou.neo.phone.theme.PhoneTheme
import ani.saikou.neo.shared.account.AniListProfile
import ani.saikou.neo.shared.account.MalConnectState
import ani.saikou.neo.shared.account.MalProblem
import ani.saikou.neo.shared.account.MalTvRow
import ani.saikou.neo.shared.pairing.PairedTv
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// The design's phone frames are 412 × 917 dp.
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h917dp")
class MalScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private val livingRoom = PairedTv("tv-1", "Living room TV", 1_700_000_000)
    private val bedroom = PairedTv("tv-2", "Bedroom Fire TV", 1_700_000_000)
    private val den = PairedTv("tv-3", "Den Fire TV", 1_700_000_000)

    private fun show(
        state: MalConnectState,
        actions: MalActions = MalActions(),
    ) = compose.setContent { PhoneTheme { MalScreen(state, actions) } }

    @Test
    fun yourTvsSayWhoEachIsConnectedAs() {
        show(
            MalConnectState(
                listOf(
                    MalTvRow(livingRoom, "kemuri_ml", inReach = true),
                    MalTvRow(bedroom, null, inReach = true),
                    MalTvRow(den, "kemuri_ml", inReach = false),
                ),
            ),
        )

        compose.onNodeWithText("Connected as kemuri_ml").assertIsDisplayed()
        compose.onNodeWithText("Not connected").assertIsDisplayed()
        compose.onNodeWithText("Connected as kemuri_ml · Out of reach").assertIsDisplayed()
    }

    @Test
    fun connectToATvOpensThePicker() {
        var opened = 0
        show(MalConnectState(listOf(MalTvRow(livingRoom, null, null))), MalActions(openPicker = { opened++ }))

        compose.onNodeWithText("Connect to a TV").performClick()

        assertEquals(1, opened)
    }

    @Test
    fun whileConnectingTheTvSaysSoAndConnectWaits() {
        show(MalConnectState(listOf(MalTvRow(livingRoom, null, true)), connecting = "Living room TV"))

        compose.onNodeWithText("Connecting…").assertIsDisplayed()
        compose.onNodeWithText("Connect to a TV").assertIsNotEnabled()
    }

    @Test
    fun aCancelledSignInOffersTryAgainAndDismiss() {
        var retries = 0
        var dismissed = 0
        show(
            MalConnectState(listOf(MalTvRow(livingRoom, null, true)), problem = MalProblem.Cancelled),
            MalActions(retry = { retries++ }, dismiss = { dismissed++ }),
        )

        compose.onNodeWithText("MyAnimeList sign-in cancelled").assertIsDisplayed()
        compose.onNodeWithText("Try again").performClick()
        compose.onNodeWithText("Dismiss").performClick()

        assertEquals(1, retries)
        assertEquals(1, dismissed)
    }

    @Test
    fun aTvOutOfReachIsNamed() {
        show(MalConnectState(problem = MalProblem.OutOfReach("Living room TV")))

        compose.onNodeWithText("Couldn’t reach Living room TV").assertIsDisplayed()
        compose.onNodeWithText("Try again").assertIsDisplayed()
    }

    @Test
    fun aTvNotSignedInToAniListOnlyDismisses() {
        show(MalConnectState(problem = MalProblem.NotSignedIn("Living room TV")))

        compose.onNodeWithText("Living room TV isn’t signed in to AniList").assertIsDisplayed()
        compose.onNodeWithText("Dismiss").assertIsDisplayed()
        compose.onNodeWithText("Try again").assertDoesNotExist()
    }

    @Test
    fun thePickerConnectsOnlyATvInReach() {
        val picked = mutableListOf<String>()
        compose.setContent {
            PhoneTheme {
                MalPickerScreen(
                    MalConnectState(listOf(MalTvRow(livingRoom, null, true), MalTvRow(bedroom, null, false))),
                    onBack = {},
                    onPick = { picked += it },
                )
            }
        }

        compose.onNodeWithText("Signed in to AniList · In reach now").assertIsDisplayed()
        compose.onNodeWithText("Turn it on and join the same Wi-Fi").assertIsDisplayed()
        compose.onNodeWithText("Bedroom Fire TV").performClick()
        compose.onNodeWithText("Living room TV").performClick()

        assertEquals(listOf("tv-1"), picked)
    }

    @Test
    fun thePickerSaysWhileItsLooking() {
        compose.setContent {
            PhoneTheme { MalPickerScreen(MalConnectState(listOf(MalTvRow(livingRoom, null, null)), finding = true), {}, {}) }
        }

        compose.onNodeWithText("Looking for your TVs…").assertIsDisplayed()
    }

    @Test
    fun accountOpensMyAnimeList() {
        var opened = 0
        compose.setContent {
            PhoneTheme {
                AccountScreen(AniListProfile(1, "Kemuri", null), "0.4.0 alpha", onBack = {}, onOpen = {}, onMyAnimeList = { opened++ })
            }
        }

        compose.onNodeWithText("Keep it in step with your TV’s list").performClick()

        assertEquals(1, opened)
    }

    @Test
    fun accountHidesMyAnimeListWhenTheBuildCantSignIn() {
        compose.setContent { PhoneTheme { AccountScreen(AniListProfile(1, "Kemuri", null), "0.4.0 alpha", onBack = {}, onOpen = {}) } }

        compose.onNodeWithText("Connections").assertDoesNotExist()
    }
}
