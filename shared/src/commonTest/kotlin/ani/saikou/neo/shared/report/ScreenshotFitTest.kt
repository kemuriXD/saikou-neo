package ani.saikou.neo.shared.report

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ScreenshotFitTest {
    @Test
    fun theBestQualityThatFitsIsKept() {
        val tried = mutableListOf<Int>()

        val image =
            fitScreenshot { quality ->
                tried += quality
                ByteArray(if (quality > 60) BugReportLimits.SCREENSHOT_BYTES + 1 else 10)
            }

        assertEquals(10, image?.size)
        assertEquals(listOf(80, 60), tried)
    }

    @Test
    fun anImageThatNeverFitsIsLeftOut() {
        assertNull(fitScreenshot { ByteArray(BugReportLimits.SCREENSHOT_BYTES + 1) })
    }

    @Test
    fun anImageThatCantBeMadeIsLeftOut() {
        assertNull(fitScreenshot { null })
    }
}
