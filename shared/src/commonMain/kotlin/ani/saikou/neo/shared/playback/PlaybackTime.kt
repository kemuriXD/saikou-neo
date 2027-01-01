package ani.saikou.neo.shared.playback

import kotlin.math.abs

/**
 * Formats a playback position as `m:ss`, or `h:mm:ss` from one hour.
 * Negative positions show as `0:00`.
 */
public fun formatPlaybackTime(positionMs: Long): String {
    val totalSeconds = positionMs.coerceAtLeast(0) / 1000
    val hours = totalSeconds / 3600
    val minutes = totalSeconds % 3600 / 60
    val seconds = (totalSeconds % 60).toString().padStart(2, '0')
    return if (hours > 0) {
        "$hours:${minutes.toString().padStart(2, '0')}:$seconds"
    } else {
        "$minutes:$seconds"
    }
}

private const val SUBTITLE_STEP_MS = 100
private const val SUBTITLE_MAX_MS = 60_000

/** Subtitle timing a step [later] or earlier than [delayMs], up to a minute either way. */
public fun nextSubtitleDelay(
    delayMs: Int,
    later: Boolean,
): Int = (delayMs + if (later) SUBTITLE_STEP_MS else -SUBTITLE_STEP_MS).coerceIn(-SUBTITLE_MAX_MS, SUBTITLE_MAX_MS)

/** Formats subtitle timing with its sign, such as `+0.5 s`, `−1.2 s` or `0.0 s`. */
public fun formatSubtitleDelay(delayMs: Int): String {
    val sign =
        when {
            delayMs > 0 -> "+"
            delayMs < 0 -> "−"
            else -> ""
        }
    val tenths = abs(delayMs) / SUBTITLE_STEP_MS
    return "$sign${tenths / 10}.${tenths % 10} s"
}

/** The speeds the player offers. */
public val PLAYBACK_SPEEDS: List<Float> = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

/** Formats a speed without its point when it's whole, such as `1` or `1.25`. */
public fun formatSpeed(speed: Float): String = if (speed % 1f == 0f) speed.toInt().toString() else speed.toString()
