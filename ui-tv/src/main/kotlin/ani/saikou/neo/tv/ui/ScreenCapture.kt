package ani.saikou.neo.tv.ui

import android.app.Activity
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.core.view.drawToBitmap
import ani.saikou.neo.shared.report.BugReportLimits
import java.io.ByteArrayOutputStream

// Half a 1080p screen, plenty to see what went wrong and small enough to send.
private const val SHOT_WIDTH = 960
private const val FIRST_QUALITY = 85
private const val QUALITY_STEP = 15
private const val LAST_QUALITY = 25

/** The size a [width] by [height] screenshot is kept at: no wider than 960, never made bigger. */
internal fun reportShotSize(
    width: Int,
    height: Int,
): Pair<Int, Int> =
    if (width <= SHOT_WIDTH) {
        width to height
    } else {
        SHOT_WIDTH to (height.toLong() * SHOT_WIDTH / width).toInt()
    }

/** This screenshot at the size a report keeps, or itself if it's no bigger. */
fun Bitmap.scaledForReport(): Bitmap {
    val (shotWidth, shotHeight) = reportShotSize(width, height)
    return if (shotWidth == width) this else scale(shotWidth, shotHeight)
}

/**
 * Takes what [activity]'s window shows now and calls [done] with it on the main thread, or with null if it couldn't.
 * From Android 8 the window is copied as drawn, pictures and all. Before that, drawing the views again is all there is.
 */
fun captureWindow(
    activity: Activity,
    done: (Bitmap?) -> Unit,
) {
    val view = activity.window.decorView
    if (view.width == 0 || view.height == 0) return done(null)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val bitmap = createBitmap(view.width, view.height)
        val copied = { result: Int -> done(bitmap.takeIf { result == PixelCopy.SUCCESS }) }
        runCatching { PixelCopy.request(activity.window, bitmap, copied, Handler(Looper.getMainLooper())) }
            .onFailure { done(null) }
    } else {
        done(runCatching { view.drawToBitmap() }.getOrNull())
    }
}

/**
 * [screen] as a JPEG for a bug report, scaled by [reportShotSize] and under [maxBytes]: the quality drops until it fits.
 * Null if even the lowest doesn't, as a report leaves out a screenshot over the cap anyway.
 */
fun reportJpeg(
    screen: Bitmap,
    maxBytes: Int = BugReportLimits.SCREENSHOT_BYTES,
): ByteArray? {
    val small = screen.scaledForReport()
    var quality = FIRST_QUALITY
    while (quality >= LAST_QUALITY) {
        val bytes = ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
        if (bytes.size <= maxBytes) return bytes
        quality -= QUALITY_STEP
    }
    return null
}
