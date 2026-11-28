package ani.saikou.neo.shared.report

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import java.io.ByteArrayOutputStream
import java.io.InputStream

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
public fun Bitmap.scaledForReport(): Bitmap {
    val (shotWidth, shotHeight) = reportShotSize(width, height)
    return if (shotWidth == width) this else Bitmap.createScaledBitmap(this, shotWidth, shotHeight, true)
}

/**
 * Takes what [activity]'s window shows now and calls [done] with it on the main thread, or with null if it couldn't.
 * From Android 8 the window is copied as drawn, pictures and all. Before that, drawing the views again is all there is.
 */
public fun captureWindow(
    activity: Activity,
    done: (Bitmap?) -> Unit,
) {
    val view = activity.window.decorView
    if (view.width == 0 || view.height == 0) return done(null)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        val copied = { result: Int -> done(bitmap.takeIf { result == PixelCopy.SUCCESS }) }
        runCatching { PixelCopy.request(activity.window, bitmap, copied, Handler(Looper.getMainLooper())) }
            .onFailure { done(null) }
    } else {
        val drawn = runCatching { Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) } }
        done(drawn.getOrNull())
    }
}

/**
 * [screen] as a JPEG for a bug report, scaled by [reportShotSize] and under [maxBytes]: the quality drops until it fits.
 * Null if even the lowest doesn't, as a report leaves out a screenshot over the cap anyway.
 */
public fun reportJpeg(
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

// About 16 MB as a bitmap.
private const val MAX_PICTURE_PIXELS = 4_000_000L

/**
 * A picture the user picked, such as from the gallery, read from [open] at no less than the width a report keeps and
 * under [MAX_PICTURE_PIXELS], so a camera photo or a long screenshot doesn't fill the memory. Null if it isn't a
 * picture or can't be read. [open] is called twice.
 */
public fun readPicture(open: () -> InputStream?): Bitmap? =
    runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open()?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val sample = pictureSample(bounds.outWidth, bounds.outHeight)
        open()?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
    }.getOrNull()

/**
 * How much a [width] by [height] picture is shrunk as it's read: halved while it stays as wide as a report keeps, and
 * always until it's under [MAX_PICTURE_PIXELS], so a long strip can't fill the memory either.
 */
internal fun pictureSample(
    width: Int,
    height: Int,
): Int {
    var sample = 1
    while (width / (sample * 2) >= SHOT_WIDTH || (width.toLong() / sample) * (height.toLong() / sample) > MAX_PICTURE_PIXELS) {
        sample *= 2
    }
    return sample
}
