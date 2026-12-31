package ani.saikou.neo.tv.theme

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class NeoDimensionsTest {
    private val dimensions = NeoDimensions()

    @Test
    fun gridFillsTheTvScreen() {
        // Android TV's 12-column grid on a 960 dp wide screen.
        with(dimensions) {
            assertEquals(960.dp, gridMargin * 2 + gridColumn * 12 + gridGutter * 11)
        }
    }

    @Test
    fun cardsKeepTheirPicturesShape() {
        with(dimensions) {
            assertEquals(16f / 9, cardWideWidth / cardWideHeight, 0.01f)
            assertEquals(2f / 3, cardPosterWidth / cardPosterHeight, 0.01f)
        }
    }

    @Test
    fun cornersMatchTheDesign() {
        with(dimensions) {
            assertEquals(
                listOf(8.dp, 12.dp, 14.dp, 16.dp, 20.dp, 28.dp),
                listOf(radiusSm, radiusMd, radiusCard, radiusLg, radiusXl, radiusPanel),
            )
        }
    }

    @Test
    fun whateverHasFocusGrowsTheSame() {
        assertEquals(1.06f, dimensions.focusScale)
    }
}
