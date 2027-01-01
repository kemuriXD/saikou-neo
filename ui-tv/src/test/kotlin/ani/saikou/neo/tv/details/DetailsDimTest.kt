package ani.saikou.neo.tv.details

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import ani.saikou.neo.tv.theme.NeoColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DetailsDimTest {
    private val colors = NeoColors()

    /** The contrast of [text] over a white backdrop under [inkAlpha] of ink. */
    private fun contrastOverWhite(
        text: Color,
        inkAlpha: Float,
    ): Float {
        val behind = colors.ink.copy(alpha = inkAlpha).compositeOver(Color.White)
        val front = text.compositeOver(behind)
        val (light, dark) = listOf(front.luminance(), behind.luminance()).sortedDescending()
        return (light + 0.05f) / (dark + 0.05f)
    }

    // The facts under the title sit about 146 dp down a 540 dp screen and end about 480 dp across. Over the brightest art,
    // they stay readable.
    @Test
    fun theFactsStayReadableOverWhite() {
        val down = detailsDimDown(146f / 540)
        val across = detailsDimAcross(480f / 960)
        assertTrue(contrastOverWhite(colors.textSecondary, 1 - (1 - down) * (1 - across)) >= 4.5f)
    }

    @Test
    fun theTextUnderTheOverviewTabStaysReadableOverWhite() {
        // The last tile's second line, 420 dp down and as far across as the art is clear.
        assertTrue(contrastOverWhite(colors.textSecondary, detailsDimDown(420f / 540)) >= 4.5f)
        assertTrue(contrastOverWhite(colors.textTertiary, detailsDimDown(510f / 540)) >= 4.5f)
    }

    // From the board: the art shows at the top right.
    @Test
    fun theTopRightOfTheArtIsClear() {
        assertEquals(0f, detailsDimAcross(1f), 0f)
        assertEquals(0f, detailsDimDown(0f), 0f)
    }

    // Lifted, the synopsis sits at the top, so the whole backdrop dims under it.
    @Test
    fun theLiftedPageStaysReadableOverWhite() {
        assertTrue(contrastOverWhite(colors.textMuted, 0.85f) >= 4.5f)
    }
}
