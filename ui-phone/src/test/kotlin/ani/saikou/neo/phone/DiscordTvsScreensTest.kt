package ani.saikou.neo.phone

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import ani.saikou.neo.phone.theme.PhoneTheme
import ani.saikou.neo.shared.discord.DiscordTvProblem
import ani.saikou.neo.shared.discord.DiscordTvRow
import ani.saikou.neo.shared.discord.DiscordTvsState
import ani.saikou.neo.shared.pairing.IdentityKey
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
class DiscordTvsScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private val key = IdentityKey(ByteArray(65) { 4 })
    private val livingRoom = PairedTv("tv-1", "Living room TV", 1, key)
    private val bedroom = PairedTv("tv-2", "Bedroom Fire TV", 1, key)
    private val den = PairedTv("tv-3", "Den Fire TV", 1, key)
    private val kitchen = PairedTv("tv-4", "Kitchen TV", 1, key)
    private val spareRoom = PairedTv("tv-5", "Spare room TV", 1)

    private fun list(
        state: DiscordTvsState,
        actions: DiscordTvActions = DiscordTvActions(),
    ) = compose.setContent { PhoneTheme { Column { DiscordTvList(state, actions) } } }

    @Test
    fun yourTvsSayWhichShowTheStatusAndWhichAreOutOfReach() {
        list(
            DiscordTvsState(
                listOf(
                    DiscordTvRow(livingRoom, connected = true, inReach = true),
                    DiscordTvRow(bedroom, connected = false, inReach = true),
                    DiscordTvRow(den, connected = true, inReach = false),
                ),
            ),
        )

        compose.onNodeWithText("Pick a TV. What you watch on it shows as your Discord status.").assertIsDisplayed()
        compose.onNodeWithText("Not connected").assertIsDisplayed()
        compose.onNodeWithText("Showing your status · Out of reach").assertIsDisplayed()
    }

    @Test
    fun disconnectAsksFirst() {
        val disconnected = mutableListOf<String>()
        list(
            DiscordTvsState(listOf(DiscordTvRow(livingRoom, connected = true, inReach = true))),
            DiscordTvActions(disconnect = { disconnected += it }),
        )

        compose.onNodeWithContentDescription("More for Living room TV").performClick()
        compose.onNodeWithText("Disconnect").performClick()
        compose.onNodeWithText("Disconnect Living room TV?").assertIsDisplayed()
        assertEquals(emptyList<String>(), disconnected)
        compose.onNodeWithText("Disconnect").performClick()
        // The sheet slides away before it answers.
        compose.waitForIdle()

        assertEquals(listOf("tv-1"), disconnected)
    }

    @Test
    fun thePickerListsTvsNotConnectedYetByReach() {
        val picked = mutableListOf<String>()
        compose.setContent {
            PhoneTheme {
                DiscordPickerScreen(
                    DiscordTvsState(
                        listOf(
                            DiscordTvRow(livingRoom, connected = true, inReach = true),
                            DiscordTvRow(bedroom, connected = false, inReach = true),
                            DiscordTvRow(kitchen, connected = false, inReach = false),
                            DiscordTvRow(spareRoom, connected = false, inReach = null),
                        ),
                    ),
                    onBack = {},
                    onPick = { picked += it },
                    actions = DiscordTvActions(),
                )
            }
        }

        compose.onNodeWithText("Ready to connect").assertIsDisplayed()
        compose.onNodeWithText("Open Saikou Neo on it and join the same Wi-Fi").assertIsDisplayed()
        compose.onNodeWithText("Paired with an older version. Pair it again from Home on this phone.").assertIsDisplayed()
        compose.onNodeWithText("Living room TV").assertDoesNotExist()
        compose.onNodeWithText("Kitchen TV").performClick()
        compose.onNodeWithText("Bedroom Fire TV").performClick()

        assertEquals(listOf("tv-2"), picked)
    }

    @Test
    fun aTvOutOfReachSaysNothingWasSentWithTryAgain() {
        var retries = 0
        compose.setContent {
            PhoneTheme {
                Column {
                    DiscordTvMessage(DiscordTvProblem.OutOfReach("Bedroom Fire TV"), DiscordTvActions(retry = { retries++ }))
                }
            }
        }

        compose.onNodeWithText("Couldn’t reach Bedroom Fire TV").assertIsDisplayed()
        compose.onNodeWithText("Nothing was sent.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Try again").performClick()

        assertEquals(1, retries)
    }

    @Test
    fun signOutNamesTheTvsItCouldntReach() {
        compose.setContent { PhoneTheme { Column { DiscordStillShowing(listOf("Den Fire TV", "Kitchen TV")) {} } } }

        compose.onNodeWithText("Den Fire TV and Kitchen TV still show your status").assertIsDisplayed()
        compose.onNodeWithText("They were out of reach when you signed out.", substring = true).assertIsDisplayed()
    }
}
