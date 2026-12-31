package ani.saikou.neo.tv.player

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import ani.saikou.neo.shared.playback.PlayRequest
import ani.saikou.neo.shared.playback.endsAtMs
import ani.saikou.neo.shared.playback.formatPlaybackTime
import ani.saikou.neo.shared.playback.minutesLeft
import ani.saikou.neo.shared.playback.pausedSynopsis
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.home.displayTitle
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoIcons
import java.util.Date

internal const val PLAYER_PAUSED_TAG = "player-paused"

// From the design.
private val PausedLeft = 58.dp
private val PausedTop = 150.dp
private val PausedWidth = 470.dp
private val GhostLeft = 30.dp
private val GhostTop = 40.dp
private val CarryOnEnd = 48.dp
private val CarryOnBottom = 27.dp
private val ProgressHeight = 4.dp
private const val GHOST_ALPHA = 0.07f
private const val SCRIM_LEFT = 0.9f
private const val SCRIM_MIDDLE = 0.7f
private const val SCRIM_RIGHT = 0.45f
private const val SYNOPSIS_ALPHA = 0.8f
private const val TRACK_ALPHA = 0.15f
private const val SYNOPSIS_LINES = 4

/**
 * The episode's details over the paused video after a long pause (ADR 0079): the show, the episode and its synopsis,
 * where it is, how long is left and when it would end, with the progress along the bottom. Any button carries on, which
 * the controls handle.
 */
@Composable
internal fun BoxScope.PausedAWhile(
    request: PlayRequest,
    positionMs: Long,
    durationMs: Long,
    nowMs: Long,
    speed: Float,
) {
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    val scrim = colors.scrimPlayer
    Box(
        Modifier
            .matchParentSize()
            .background(
                Brush.horizontalGradient(
                    0f to scrim.copy(alpha = SCRIM_LEFT),
                    0.55f to scrim.copy(alpha = SCRIM_MIDDLE),
                    1f to scrim.copy(alpha = SCRIM_RIGHT),
                ),
            ).testTag(PLAYER_PAUSED_TAG),
    )
    Text(
        request.episode.toString().padStart(2, '0'),
        style = typography.display.copy(fontSize = 300.sp, lineHeight = 300.sp, letterSpacing = (-14).sp),
        color = colors.paper.copy(alpha = GHOST_ALPHA),
        modifier = Modifier.padding(start = GhostLeft, top = GhostTop),
    )
    Column(
        Modifier.padding(start = PausedLeft, top = PausedTop).width(PausedWidth),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(NeoIcons.Pause, contentDescription = null, tint = colors.accentText, modifier = Modifier.size(12.dp))
            Text(
                stringResource(R.string.player_paused).uppercase(),
                style =
                    typography.overline.copy(
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp,
                    ),
                color = colors.accentText,
            )
        }
        Text(
            request.show.card.displayTitle(),
            style = typography.display.copy(fontSize = 40.sp, lineHeight = 44.sp, letterSpacing = (-0.5).sp),
            color = colors.paper,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            episodeTitle(request),
            style = typography.bodyLarge.copy(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
            color = colors.paper,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        request.pausedSynopsis()?.let {
            Text(
                it,
                style = typography.body.copy(lineHeight = 23.sp),
                color = colors.paper.copy(alpha = SYNOPSIS_ALPHA),
                maxLines = SYNOPSIS_LINES,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            pausedTime(positionMs, durationMs, nowMs, speed),
            style = typography.body.copy(fontSize = 14.sp, lineHeight = 20.sp),
            color = colors.textMuted,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
    Text(
        stringResource(R.string.player_carry_on),
        style = typography.caption,
        color = colors.textMuted,
        modifier = Modifier.align(Alignment.BottomEnd).padding(end = CarryOnEnd, bottom = CarryOnBottom),
    )
    Box(
        Modifier
            .align(Alignment.BottomStart)
            .fillMaxWidth()
            .height(ProgressHeight)
            .background(colors.paper.copy(alpha = TRACK_ALPHA)),
    ) {
        val played = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
        Box(Modifier.fillMaxWidth(played).height(ProgressHeight).background(colors.pink))
    }
}

/** "12:04 of 23:40 · 12 min left · ends 21:30 if you carry on", or only where it is while the length isn't known. */
@Composable
private fun pausedTime(
    positionMs: Long,
    durationMs: Long,
    nowMs: Long,
    speed: Float,
): String {
    val at = formatPlaybackTime(positionMs)
    val left = minutesLeft(positionMs, durationMs, speed)
    val ends = endsAtMs(nowMs, positionMs, durationMs, speed)
    if (left == null || ends == null) return at
    val clock = DateFormat.getTimeFormat(LocalContext.current).format(Date(ends))
    return stringResource(R.string.player_paused_time, at, formatPlaybackTime(durationMs), left, clock)
}
