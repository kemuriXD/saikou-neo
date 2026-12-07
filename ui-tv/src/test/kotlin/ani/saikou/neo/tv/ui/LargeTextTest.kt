package ani.saikou.neo.tv.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ani.saikou.neo.shared.settings.Setting
import ani.saikou.neo.shared.settings.Settings
import ani.saikou.neo.tv.settings.SettingsScreen
import ani.saikou.neo.tv.settings.settingTag
import ani.saikou.neo.tv.theme.NeoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** #709: at the largest text size, rows grow to hold their text, and at the default size nothing moves. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LargeTextTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun spoilersRowHeight(): Dp {
        compose.setContent {
            NeoTheme { SettingsScreen(Settings(), onChoose = { _, _ -> }) }
        }
        val row = compose.onNodeWithTag(settingTag(Setting.HIDE_SPOILERS)).getUnclippedBoundsInRoot()
        return row.bottom - row.top
    }

    // Two lines of help under the title need more than the 62 dp the row has at the default size.
    @Test
    @Config(fontScale = 1.3f)
    fun atTheLargestSizeASettingsRowGrowsToHoldItsHelp() {
        val height = spoilersRowHeight()

        assertTrue("the row is still $height", height > 62.dp)
    }

    @Test
    fun atTheDefaultSizeASettingsRowKeepsItsHeight() {
        assertEquals(62.dp, spoilersRowHeight())
    }

    @Test
    @Config(fontScale = 0.9f)
    fun smallTextKeepsTheDesignedRoom() {
        var room = 0.dp
        compose.setContent { room = 40.dp.forText() }

        compose.runOnIdle { assertEquals(40.dp, room) }
    }

    @Test
    @Config(fontScale = 1.3f)
    fun largerTextGrowsTheRoomWithIt() {
        var room = 0.dp
        compose.setContent { room = 40.dp.forText() }

        compose.runOnIdle { assertEquals(52.dp.value, room.value, 0.01f) }
    }
}
