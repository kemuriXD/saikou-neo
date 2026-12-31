package ani.saikou.neo.tv.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NeoColorsTest {
    private val colors = NeoColors()

    // Stable's pink and the alpha and beta green, whichever build runs the tests, so both get the accent checks.
    private val accents =
        listOf(Accent.Stable, Accent.Preview).map {
            NeoColors(accentFill = it.fill, accentText = it.text, accentSoft = it.fill.copy(alpha = 0.2f))
        }

    @Test
    fun coloursMatchTheDesign() {
        assertEquals(Color(0xFF0A0A10), colors.bgBase)
        assertEquals(Color(0xFF14141C), colors.bgRaised)
        assertEquals(Color(0xFF1F1F2A), colors.bgHigh)
        assertEquals(Color(0xFFF7F6F3), colors.textPrimary)
        assertEquals(Color(0xFFF7F6F3), colors.focusFill)
        assertEquals(Color(0xFF0F0F17), colors.focusText)
        assertEquals(Accent(Color(0xFFFF0080), Color(0xFFFF6BB5)), Accent.Stable)
        assertEquals(Accent(Color(0xFF00B45A), Color(0xFF5BF0A0)), Accent.Preview)
    }

    @Test
    fun textIsReadableOnEverySurfaceItSitsOn() {
        val panel = colors.panel.compositeOver(colors.bgBase)
        listOf(
            colors.bgBase,
            colors.bgRaised,
            colors.bgHigh,
            panel,
            colors.row.compositeOver(panel),
            colors.glassLow.compositeOver(colors.bgBase),
            colors.glassMid.compositeOver(panel),
            colors.glassHigh.compositeOver(colors.bgBase),
        ).forEach { surface ->
            listOf(colors.textPrimary, colors.textSecondary, colors.textTertiary, colors.good, colors.warning, colors.error).forEach {
                assertReadable(it, surface)
            }
            accents.forEach { assertReadable(it.accentText, surface) }
        }
    }

    @Test
    fun aSettingThatsOnIsReadableInItsBox() {
        accents.forEach { assertReadable(it.accentText, it.accentSoft.compositeOver(it.row.compositeOver(it.bgBase))) }
    }

    @Test
    fun accentShapesStandOut() {
        accents.forEach { colors ->
            assertStandsOut(colors.accentFill, colors.bgBase)
            assertStandsOut(colors.accentFill, colors.bgHigh)
        }
    }

    @Test
    fun textOnFocusAndTheAccentIsReadable() {
        assertReadable(colors.focusText, colors.focusFill)
        assertReadable(colors.focusTextMuted, colors.focusFill)
        assertReadable(colors.focusText, colors.focusSoft.compositeOver(colors.focusFill))
        accents.forEach { assertReadable(it.onAccent, it.accentFill) }
    }

    private fun assertReadable(
        text: Color,
        background: Color,
    ) {
        val ratio = contrastRatio(text.compositeOver(background), background)
        assertTrue("Contrast $ratio is below 4.5:1", ratio >= 4.5f)
    }

    private fun assertStandsOut(
        shape: Color,
        background: Color,
    ) {
        val ratio = contrastRatio(shape.compositeOver(background), background)
        assertTrue("Contrast $ratio is below 3:1", ratio >= 3f)
    }

    /** WCAG 2.1 contrast ratio between two opaque colours. */
    private fun contrastRatio(
        a: Color,
        b: Color,
    ): Float {
        val (light, dark) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (light + 0.05f) / (dark + 0.05f)
    }
}
