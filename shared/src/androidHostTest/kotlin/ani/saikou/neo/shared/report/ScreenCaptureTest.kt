package ani.saikou.neo.shared.report

import android.graphics.Bitmap
import android.graphics.BitmapFactory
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

    @Test
    fun aBigPictureFromTheGalleryIsReadSmallAndFitsAPhoneScreenshot() {
        val png = noisyPng(2000, 1500)

        val read = readPicture { png.inputStream() }!!
        val jpeg = reportJpeg(read, BugReportLimits.PHOTO_BYTES)!!

        assertTrue("${read.width}", read.width in 960..1999)
        assertTrue("${jpeg.size}", jpeg.size <= BugReportLimits.PHOTO_BYTES)
        assertEquals(960, BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size).width)
    }

    // A PNG of random pixels. Robolectric decodes a picture whole, so a 12 MP one ran the test worker out of memory now
    // and then in a full run, and reading it returned null. 2000 wide is still read at half size.
    private fun noisyPng(
        width: Int,
        height: Int,
    ): ByteArray {
        val random = Random(9)
        val photo =
            Bitmap.createBitmap(
                IntArray(width * height) { random.nextInt() or 0xFF000000.toInt() },
                width,
                height,
                Bitmap.Config.ARGB_8888,
            )
        val png = java.io.ByteArrayOutputStream().also { photo.compress(Bitmap.CompressFormat.PNG, 100, it) }
        photo.recycle()
        return png.toByteArray()
    }

    @Test
    fun aPictureThatCantBeOpenedReadsAsNothing() {
        assertEquals(null, readPicture { null })
    }

    @Test
    fun aPictureIsReadAtLeastAsWideAsAReportKeeps() {
        assertEquals(4, pictureSample(4000, 3000))
        assertEquals(1, pictureSample(1080, 2400))
        assertEquals(1, pictureSample(500, 500))
    }

    @Test
    fun aVeryTallPictureIsReadUnderThePixelBudget() {
        val sample = pictureSample(900, 60_000)

        assertTrue("$sample", (900L / sample) * (60_000L / sample) <= 4_000_000)
    }
}
