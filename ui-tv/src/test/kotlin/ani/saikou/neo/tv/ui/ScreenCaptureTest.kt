package ani.saikou.neo.tv.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import ani.saikou.neo.shared.report.BugReportLimits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenCaptureTest {
    @Test
    fun aScreenshotIsKeptAtMost960Wide() {
        assertEquals(960 to 540, reportShotSize(1920, 1080))
        assertEquals(960 to 540, reportShotSize(1280, 720))
        assertEquals(800 to 450, reportShotSize(800, 450))
    }

    @Test
    fun evenABusyScreenFitsUnderTheCap() {
        val random = Random(7)
        val noise = IntArray(1920 * 1080) { random.nextInt() or 0xFF000000.toInt() }
        val screen = Bitmap.createBitmap(noise, 1920, 1080, Bitmap.Config.ARGB_8888)

        val jpeg = reportJpeg(screen)!!

        assertTrue(jpeg.size <= BugReportLimits.SCREENSHOT_BYTES)
        val decoded = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)
        assertEquals(960, decoded.width)
        assertEquals(540, decoded.height)
    }
}
