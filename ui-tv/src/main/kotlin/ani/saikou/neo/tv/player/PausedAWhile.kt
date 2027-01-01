package ani.saikou.neo.tv.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import ani.saikou.neo.shared.playback.PlayRequest
import ani.saikou.neo.shared.playback.formatPlaybackTime
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoButton
import ani.saikou.neo.tv.ui.NeoIcons

internal const val PLAYER_PAUSED_TAG = "player-paused"

// From the design.
private val PausedLeft = 48.dp
private val PausedBottom = 38.dp
private val PausedWidth = 470.dp
private val TitleBox = DpSize(350.dp, 76.dp)

/**
 * The show and how much is left, over its picture, after a long pause (ADR 0079). Resume looks focused, and any button
 * carries on, which the controls handle.
 */
@Composable
internal fun BoxScope.PausedAWhile(
    request: PlayRequest,
    positionMs: Long,
    durationMs: Long,
) {
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    PlayerPicture(request.art, *cornerScrims())
    Column(
        Modifier
            .align(Alignment.BottomStart)
            .padding(start = PausedLeft, bottom = PausedBottom)
            .width(PausedWidth)
            .testTag(PLAYER_PAUSED_TAG),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.player_paused), style = typography.labelLarge, color = colors.accentText)
        PlayerTitle(request, TitleBox, typography.display)
        val episode = episodeTitle(request)
        Text(
            if (durationMs > 0) {
                val left = stringResource(R.string.player_left, formatPlaybackTime((durationMs - positionMs).coerceAtLeast(0)))
                "$episode · $left"
            } else {
                episode
            },
            style = typography.bodyLarge,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        // The controls take every key and act as its press, so it can't lose focus to anything.
        val resume = remember { FocusRequester() }
        LaunchedEffect(Unit) { resume.requestFocus() }
        NeoButton(
            stringResource(R.string.player_resume),
            onClick = {},
            modifier = Modifier.padding(top = 8.dp).focusRequester(resume),
            icon = NeoIcons.Play,
        )
    }
}
