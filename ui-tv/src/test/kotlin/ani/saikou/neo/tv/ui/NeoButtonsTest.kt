package ani.saikou.neo.tv.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import ani.saikou.neo.tv.theme.NeoColors
import ani.saikou.neo.tv.theme.NeoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NeoButtonsTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val colors = NeoColors()

    private fun show(content: @Composable () -> Unit) {
        compose.setContent { NeoTheme { Box(Modifier.fillMaxSize().background(NeoTheme.colors.bgBase)) { content() } } }
    }

    /** Puts focus on the content once it's attached, as the screens do. */
    @Composable
    private fun Focused(content: @Composable (Modifier) -> Unit) {
        val focus = remember { FocusRequester() }
        content(Modifier.focusRequester(focus))
        LaunchedEffect(Unit) { focus.requestFocus() }
    }

    private fun pixels(tag: String): PixelMap = capture(compose.onNodeWithTag(tag))

    // Robolectric doesn't always redraw the window after setContent, and then the capture is the blank window.
    private fun capture(node: SemanticsNodeInteraction): PixelMap {
        compose.runOnUiThread {
            compose.activity.window.decorView
                .invalidate()
        }
        compose.waitForIdle()
        return node.captureToImage().toPixelMap()
    }

    private fun assertColor(
        expected: Color,
        actual: Color,
    ) = assertEquals(expected.toArgb().toString(16), expected.red, actual.red, 0.01f)

    private fun PixelMap.center() = this[width / 2, height / 2]

    @Test
    fun theMainActionIsA44TallTextButton() {
        show { NeoButton(text = "Episodes", onClick = {}, icon = Play, modifier = Modifier.testTag("main")) }

        compose.onNodeWithTag("main").assertHeightIsEqualTo(44.dp)
        compose.onNodeWithText("Episodes").assertExists()
    }

    @Test
    fun otherActionsAreRoundIconButtonsThatSayWhatTheyDo() {
        show { NeoIconButton(icon = Play, contentDescription = "Add to list", onClick = {}) }

        compose
            .onNodeWithContentDescription("Add to list")
            .assertWidthIsEqualTo(44.dp)
            .assertHeightIsEqualTo(44.dp)
    }

    @Test
    fun buttonsInARowSit12Apart() {
        show {
            NeoButtonRow {
                NeoButton(text = "Resume episode 7", onClick = {}, modifier = Modifier.testTag("first"))
                NeoIconButton(icon = Play, contentDescription = "Details", onClick = {}, modifier = Modifier.testTag("second"))
            }
        }

        val first = compose.onNodeWithTag("first").getUnclippedBoundsInRoot()
        val second = compose.onNodeWithTag("second").getUnclippedBoundsInRoot()
        assertEquals(12.dp, second.left - first.right)
    }

    @Test
    fun theFocusedButtonFillsWithWhiteAndGrows() {
        show {
            NeoButtonRow(Modifier.padding(24.dp)) {
                Focused { focus -> NeoButton(text = "Episodes", onClick = {}, modifier = focus.testTag("focused")) }
                NeoButton(text = "Episodes", onClick = {}, modifier = Modifier.testTag("resting"))
            }
        }

        compose.onNodeWithTag("focused").assertIsFocused()
        // Sample beside the label, where only the fill shows. The resting one on its far side, clear of the glow.
        val focused = pixels("focused")
        assertEquals(colors.focusFill, focused[4, focused.height / 2])
        val resting = pixels("resting")
        assertColor(colors.glassMid.compositeOver(colors.bgBase), resting[resting.width - 5, resting.height / 2])
        // Grown to 1.06, the focused one draws past its own edge.
        val screen = capture(compose.onRoot())
        val density = compose.density.density
        val bounds = compose.onNodeWithTag("focused").getUnclippedBoundsInRoot()
        val y = ((bounds.top + bounds.bottom) / 2).value * density
        val pastEdge = (bounds.right + 1.dp).value * density
        assertEquals(colors.focusFill, screen[pastEdge.toInt(), y.toInt()])
        val restingRight = compose.onNodeWithTag("resting").getUnclippedBoundsInRoot().right
        assertColor(colors.bgBase, screen[((restingRight + 2.dp).value * density).toInt(), y.toInt()])
    }

    @Test
    fun aDialogsButtonsSitSideBySide() {
        show {
            NeoDialogButtons(Modifier.width(396.dp)) {
                NeoButton(text = "Resume", onClick = {}, icon = Play, modifier = Modifier.testTag("resume"))
                NeoButton(text = "Start over", onClick = {}, modifier = Modifier.testTag("over"))
            }
        }

        val resume = compose.onNodeWithTag("resume").getUnclippedBoundsInRoot()
        val over = compose.onNodeWithTag("over").getUnclippedBoundsInRoot()
        assertEquals(resume.top, over.top)
        assertEquals(12.dp, over.left - resume.right)
    }

    @Test
    fun aDialogsButtonThatDoesNotFitGoesOnTheNextLine() {
        show {
            NeoDialogButtons(Modifier.width(300.dp)) {
                NeoButton(text = "Resume from 12:04", onClick = {}, modifier = Modifier.testTag("resume"))
                NeoButton(text = "Choose another server", onClick = {}, modifier = Modifier.testTag("another"))
            }
        }

        val resume = compose.onNodeWithTag("resume").getUnclippedBoundsInRoot()
        val another = compose.onNodeWithTag("another").getUnclippedBoundsInRoot()
        assertEquals(resume.left, another.left)
        assertEquals(12.dp, another.top - resume.bottom)
    }

    @Test
    fun aLongNameStaysInsideItsDialog() {
        show {
            NeoDialogButtons(Modifier.width(300.dp)) {
                NeoButton(text = "Try again on a server with a very long name", onClick = {}, modifier = Modifier.testTag("again"))
            }
        }

        compose.onNodeWithTag("again").assertWidthIsAtMost(300.dp)
    }

    // Details' buttons can run past the title block, and See more ends a row that scrolls.
    @Test
    fun theLabelShowsWhereTheWidthHasNoLimit() {
        show {
            Column {
                NeoButton(text = "Episodes", onClick = {}, icon = Play, modifier = Modifier.testTag("limited"))
                NeoButtonRow(Modifier.wrapContentWidth(Alignment.Start, unbounded = true)) {
                    NeoButton(text = "Episodes", onClick = {}, icon = Play, modifier = Modifier.testTag("main"))
                    NeoButton(text = "Episodes", onClick = {}, trailingIcon = Play, modifier = Modifier.testTag("more"))
                }
            }
        }

        val width = compose.onNodeWithTag("limited").getUnclippedBoundsInRoot().width
        assertTrue("The button is $width wide", width > 100.dp)
        compose.onNodeWithTag("main").assertWidthIsEqualTo(width)
        compose.onNodeWithTag("more").assertWidthIsEqualTo(width)
    }

    @Test
    fun aConfirmStartsOnTheSafeChoice() {
        show { NeoConfirmButtons(safe = "Stay signed in", onSafe = {}, risky = "Sign out", onRisky = {}) }

        compose.onNodeWithText("Stay signed in").assertIsFocused()
    }

    @Test
    fun theCurrentTabIsASoftPillAndTheOthersAreText() {
        show {
            NeoButtonRow {
                NeoTab(text = "Overview", selected = true, onClick = {}, modifier = Modifier.testTag("current"))
                NeoTab(text = "Related", selected = false, onClick = {}, modifier = Modifier.testTag("other"))
            }
        }

        compose.onNodeWithTag("current").assertIsSelected().assertHeightIsEqualTo(38.dp)
        compose.onNodeWithTag("other").assertIsNotSelected()
        // The current tab has a fill of its own; the other is just its label on the page.
        val screen = capture(compose.onRoot())

        fun pixelAt(
            x: Dp,
            y: Dp,
        ) = screen[(x.value * compose.density.density).toInt(), (y.value * compose.density.density).toInt()]
        val current = compose.onNodeWithTag("current").getUnclippedBoundsInRoot()
        val other = compose.onNodeWithTag("other").getUnclippedBoundsInRoot()
        val middle = (other.top + other.bottom) / 2
        assertColor(colors.glassHigh.compositeOver(colors.bgBase), pixelAt(current.left + 4.dp, middle))
        assertColor(colors.bgBase, pixelAt(other.left + 4.dp, middle))
    }

    @Test
    fun theFocusedTabFillsWithWhiteEvenWhenItIsCurrent() {
        show { Focused { focus -> NeoTab(text = "Overview", selected = true, onClick = {}, modifier = focus.testTag("current")) } }

        compose.onNodeWithTag("current").assertIsFocused()
        val tab = pixels("current")
        assertEquals(colors.focusFill, tab[4, tab.height / 2])
    }

    /** Fails when the node is wider than [most]. */
    private fun SemanticsNodeInteraction.assertWidthIsAtMost(most: Dp) =
        getUnclippedBoundsInRoot().let { assertTrue("${it.width}", it.width <= most) }

    private companion object {
        val Play =
            ImageVector
                .Builder("Play", 12.dp, 12.dp, 12f, 12f)
                .apply {
                    path(fill = SolidColor(Color.Black)) {
                        moveTo(2f, 1f)
                        lineTo(11f, 6f)
                        lineTo(2f, 11f)
                        close()
                    }
                }.build()
    }
}
