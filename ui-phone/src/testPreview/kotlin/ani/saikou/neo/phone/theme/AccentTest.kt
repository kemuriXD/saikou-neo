package ani.saikou.neo.phone.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

// Alpha and beta builds have a green icon, so their accent is green too.
class AccentTest {
    @Test
    fun usesTheGreens() {
        assertEquals(Color(0xFF00B45A), PhoneColors.accentFill)
        assertEquals(Color(0xFF5BF0A0), PhoneColors.accentText)
    }
}
