package ani.saikou.neo.tv

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.tv.material3.Text
import ani.saikou.neo.shared.playback.PlayRequest
import ani.saikou.neo.tv.theme.NeoTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Back pressed again before the screen it closed has gone (#830). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NeoNavigationBackTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var openShow: (Int) -> Unit = {}
    private var play: (PlayRequest) -> Unit = {}
    private var leavePlayer: () -> Unit = {}

    private fun show() {
        compose.setContent {
            NeoTheme {
                NeoNavigation(
                    home = { openDetails, _ ->
                        openShow = openDetails
                        Text("Home")
                    },
                    seeMore = { _, _ -> },
                    details = { animeId, _, _, _, openPlayer ->
                        play = openPlayer
                        Text("Show $animeId")
                    },
                    player = { _, back, _ ->
                        leavePlayer = back
                        BackHandler(onBack = back)
                        Text("Player")
                    },
                )
            }
        }
        compose.runOnIdle { openShow(1) }
        compose.waitForIdle()
    }

    private fun showPlayer() {
        show()
        compose.runOnIdle { play(playRequest) }
        compose.waitForIdle()
    }

    private fun press() = compose.activity.onBackPressedDispatcher.onBackPressed()

    @Test
    fun quickBackFromAShowStopsAtHome() {
        show()

        // All in one go, so none of them waits for the screen to be drawn again.
        compose.runOnUiThread { repeat(6) { press() } }
        compose.waitForIdle()

        compose.onNodeWithText("Home").assertExists()
        compose.onNodeWithText("Show 1").assertDoesNotExist()
        assertFalse(compose.activity.isFinishing)
    }

    @Test
    fun aPlayerOnItsWayOutLeavesTheShowUnderIt() {
        showPlayer()

        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { press() }
        repeat(3) {
            compose.mainClock.advanceTimeByFrame()
            compose.runOnUiThread { leavePlayer() }
        }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()

        compose.onNodeWithText("Show 1").assertExists()
        compose.onNodeWithText("Player").assertDoesNotExist()
    }

    @Test
    fun quickBackFromThePlayerNeverEmptiesTheScreen() {
        showPlayer()

        compose.runOnUiThread { repeat(6) { press() } }
        compose.waitForIdle()

        compose.onNodeWithText("Show 1").assertExists()
        assertFalse(compose.activity.isFinishing)
    }

    @Test
    fun backOnHomeStillLeavesTheApp() {
        show()
        compose.runOnUiThread { press() }
        compose.waitForIdle()

        compose.runOnUiThread { press() }

        assertTrue(compose.activity.isFinishing)
    }
}
