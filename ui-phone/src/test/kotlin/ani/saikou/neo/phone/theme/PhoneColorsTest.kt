package ani.saikou.neo.phone.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneColorsTest {
    @Test
    fun pinksMatchTheSaikouLogo() {
        assertEquals(Accent(Color(0xFFFF0080), Color(0xFFFF6BB5)), Accent.Stable)
    }

    @Test
    fun textStandsOutOnEveryFill() {
        val fills =
            listOf(PhoneColors.glassLow, PhoneColors.glassMid, PhoneColors.bar, PhoneColors.sheet, PhoneColors.bgHigh)
                .map { it.compositeOver(PhoneColors.bgBase) } + PhoneColors.bgBase
        fills.forEach { fill ->
            listOf(PhoneColors.textSecondary, PhoneColors.textTertiary, PhoneColors.warning, PhoneColors.error)
                .forEach { assertContrast(it, fill, 4.5f) }
        }
        assertContrast(PhoneColors.focusText, PhoneColors.focusFill, 4.5f)
    }

    // Stable's pinks and the alpha and beta greens, whichever build runs the tests.
    @Test
    fun theAccentStandsOutWhereThePhoneUsesIt() {
        val selected = PhoneColors.barSelected.compositeOver(PhoneColors.barSolid.compositeOver(PhoneColors.bgBase))
        listOf(Accent.Stable, Accent.Preview).forEach { accent ->
            // "Neo" in the title, a TV to pair again, and the selected tab's icon.
            assertContrast(accent.text, PhoneColors.bgBase, 4.5f)
            assertContrast(accent.text, PhoneColors.glassLow.compositeOver(PhoneColors.bgBase), 4.5f)
            assertContrast(accent.text, selected, 4.5f)
            // The first letter on the avatar, and progress on a card.
            assertContrast(PhoneColors.onAccent, accent.fill, 4.5f)
            assertContrast(accent.fill, PhoneColors.glassLow.compositeOver(PhoneColors.bgBase), 3f)
        }
    }

    private fun assertContrast(
        front: Color,
        background: Color,
        minimum: Float,
    ) {
        val (light, dark) = listOf(front.compositeOver(background).luminance(), background.luminance()).sortedDescending()
        val ratio = (light + 0.05f) / (dark + 0.05f)
        assertTrue("Contrast $ratio is below $minimum:1", ratio >= minimum)
    }
}
