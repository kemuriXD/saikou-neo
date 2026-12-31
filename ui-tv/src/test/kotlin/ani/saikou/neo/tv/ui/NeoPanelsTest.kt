package ani.saikou.neo.tv.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import ani.saikou.neo.tv.theme.NeoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NeoPanelsTest {
    @get:Rule
    val compose = createComposeRule()

    private fun show(content: @Composable () -> Unit) = compose.setContent { NeoTheme { content() } }

    @Test
    fun aPanelFloatsOnTheRightAsTallAsItsRows() {
        show {
            Box(Modifier.fillMaxSize()) {
                NeoPanel(Modifier.testTag("panel")) {
                    PanelHeading("Your list")
                    NeoOptionRow("Watching", onClick = {})
                }
            }
        }

        val panel = compose.onNodeWithTag("panel").assertWidthIsEqualTo(372.dp).getUnclippedBoundsInRoot()
        assertEquals(944.dp, panel.right)
        assertTrue("${panel.height}", panel.height < 200.dp)
        assertEquals(270f, ((panel.top + panel.bottom) / 2).value, 1f)
    }

    @Test
    fun aTallPanelStopsShortOfTheScreensEdges() {
        show { Box(Modifier.fillMaxSize()) { NeoPanel(Modifier.testTag("panel")) { Box(Modifier.height(2000.dp)) } } }

        val panel = compose.onNodeWithTag("panel").getUnclippedBoundsInRoot()
        assertEquals(19.dp, panel.top)
        assertEquals(521.dp, panel.bottom)
    }

    @Test
    fun aDialogSitsInTheMiddle() {
        show {
            Box(Modifier.fillMaxSize()) {
                NeoDialog("Sign out?", Modifier.testTag("dialog"), body = "Your list stays on AniList.") {
                    NeoConfirmButtons("Stay signed in", {}, "Sign out", {})
                }
            }
        }

        val dialog = compose.onNodeWithTag("dialog").getUnclippedBoundsInRoot()
        assertEquals(460.dp, dialog.width)
        assertEquals(480f, ((dialog.left + dialog.right) / 2).value, 1f)
        assertEquals(270f, ((dialog.top + dialog.bottom) / 2).value, 1f)
        compose.onNodeWithText("Your list stays on AniList.").assertExists()
    }

    @Test
    fun theCurrentChoiceSaysItsSelected() {
        show {
            NeoPanelRows(current = "Watching")
        }

        compose.onNodeWithTag("Watching").assertIsSelected()
        compose.onNodeWithTag("Planning").assertIsNotSelected()
    }

    @Composable
    private fun NeoPanelRows(current: String) =
        Box(Modifier.fillMaxSize()) {
            NeoPanel {
                listOf("Watching", "Planning").forEach {
                    NeoOptionRow(it, onClick = {}, modifier = Modifier.testTag(it), ticked = it == current)
                }
            }
        }
}
