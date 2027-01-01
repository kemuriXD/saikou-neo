package ani.saikou.neo.tv.ui

import android.graphics.Rect
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NoticePlaceTest {
    private val screen = IntSize(1920, 1080)
    private val notice = IntSize(800, 140)

    private fun goesLow(focused: Rect) = noticeGoesLow(focused, screen, notice, top = 64, end = 60, bottom = 54)

    @Test
    fun aNoticeStaysAtTheTopWhileFocusIsElsewhere() {
        assertFalse(goesLow(Rect(224, 552, 500, 640)))
    }

    // An update's chip on Home, for one.
    @Test
    fun aNoticeGoesLowRatherThanCoverWhatHasFocus() {
        assertTrue(goesLow(Rect(1560, 66, 1860, 134)))
    }

    // A panel as tall as the screen: there's no clear place, so it stays where it's expected.
    @Test
    fun aNoticeStaysAtTheTopWhenFocusIsUnderBothPlaces() {
        assertFalse(goesLow(Rect(1400, 0, 1900, 1080)))
    }
}
