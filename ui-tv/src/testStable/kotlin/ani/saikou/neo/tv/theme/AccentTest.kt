package ani.saikou.neo.tv.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class AccentTest {
    private val colors = NeoColors()

    @Test
    fun usesTheSaikouLogoPinks() {
        assertEquals(Color(0xFFFF0080), colors.accentFill)
        assertEquals(Color(0xFFFF6BB5), colors.accentText)
    }
}
