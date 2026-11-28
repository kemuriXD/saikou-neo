package ani.saikou.neo.tv

import android.app.Activity
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.core.view.drawToBitmap
import ani.saikou.neo.shared.log.AppLog
import ani.saikou.neo.shared.report.fitScreenshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume

// Wide enough to read the screen's text, small enough to fit a report.
private const val SHOT_WIDTH = 960

/**
 * An image of what [activity]'s window shows now, as a JPEG small enough for a report, or null if it can't be taken.
 * PixelCopy includes the player's video, which drawing the views would leave black; before Android 8 the views are drawn.
 */
internal suspend fun captureWindow(activity: Activity): ByteArray? {
    val view = activity.window?.decorView ?: return null
    if (view.width == 0 || view.height == 0) return null
    val full =
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) pixelCopy(activity, view.width, view.height) else view.drawToBitmap()
        } catch (e: Exception) {
            // IllegalArgumentException when the window has no surface yet, and the like: the report goes without it.
            AppLog.w(TAG, "Screenshot not taken", e)
            null
        } ?: return null
    return withContext(Dispatchers.Default) {
        val small = if (full.width > SHOT_WIDTH) full.scale(SHOT_WIDTH, full.height * SHOT_WIDTH / full.width) else full
        if (small !== full) full.recycle()
        try {
            fitScreenshot { quality ->
                ByteArrayOutputStream().use { out ->
                    if (small.compress(Bitmap.CompressFormat.JPEG, quality, out)) out.toByteArray() else null
                }
            }
        } finally {
            small.recycle()
        }
    }
}

@androidx.annotation.RequiresApi(Build.VERSION_CODES.O)
private suspend fun pixelCopy(
    activity: Activity,
    width: Int,
    height: Int,
): Bitmap? {
    val bitmap = createBitmap(width, height)
    val result =
        suspendCancellableCoroutine { continuation ->
            PixelCopy.request(activity.window, bitmap, { continuation.resume(it) }, Handler(Looper.getMainLooper()))
        }
    if (result == PixelCopy.SUCCESS) return bitmap
    bitmap.recycle()
    AppLog.w(TAG, "Screenshot not taken: $result")
    return null
}

private const val TAG = "Report"
