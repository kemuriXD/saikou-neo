package ani.saikou.neo.shared.settings

import kotlin.test.Test
import kotlin.test.assertEquals

class AppVersionTest {
    @Test
    fun previewBuildsNameTheirChannel() {
        assertEquals("0.1.0 Alpha", appVersion("0.1.0", "alpha"))
        assertEquals("0.2.0 Beta", appVersion("0.2.0", "beta"))
    }

    @Test
    fun stableShowsJustTheNumber() {
        assertEquals("1.0.0", appVersion("1.0.0", "stable"))
        assertEquals("1.0.0", appVersion("1.0.0", "unknown"))
    }
}
