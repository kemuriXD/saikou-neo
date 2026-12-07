package ani.saikou.neo.shared.settings

import kotlin.test.Test
import kotlin.test.assertEquals

class TextSizeTest {
    @Test
    fun eachSizeScalesTheTvsFontSize() {
        assertEquals(listOf(0.9f, 1f, 1.15f, 1.3f), TextSize.entries.map { it.scaleOn(1f) })
        assertEquals(1.1f * 1.15f, TextSize.LARGE.scaleOn(1.1f))
    }

    @Test
    fun textNeverGoesAboveLarger() {
        assertEquals(1.3f, TextSize.LARGER.scaleOn(1.3f))
        assertEquals(1.3f, TextSize.DEFAULT.scaleOn(2f))
        assertEquals(1.3f, TextSize.SMALL.scaleOn(2f))
    }

    @Test
    fun textNeverGoesBelowSmall() {
        assertEquals(0.9f, TextSize.SMALL.scaleOn(0.85f))
        assertEquals(0.9f, TextSize.DEFAULT.scaleOn(0.5f))
        assertEquals(0.9f, TextSize.LARGER.scaleOn(0.5f))
    }
}
