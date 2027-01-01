package ani.saikou.neo.tv.player

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import ani.saikou.neo.shared.playback.SKIP_OFFER_SECONDS
import ani.saikou.neo.shared.playback.SegmentKind
import ani.saikou.neo.shared.playback.SkipOffer
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.outerGlow

internal const val PLAYER_SKIP_TAG = "player-skip"

// From the design.
private val SkipHeight = 44.dp
private val SkipBottom = 43.dp
private val SkipPadding = 22.dp
private val SkipIcon = 18.dp
private val SkipShape = RoundedCornerShape(50)
private val TimeLeftFill = Color(0x1A11121C)

/**
 * Skip opening or Skip ending, bottom right over the video, drawn as focused: OK presses it. The darker fill is the time
 * left, running down until it leaves.
 */
@Composable
internal fun BoxScope.SkipButton(offer: SkipOffer) {
    val colors = NeoTheme.colors
    val dimensions = NeoTheme.dimensions
    // Runs down a second behind the count, so it slides on smoothly to where the next second takes it.
    val left by animateFloatAsState(
        (offer.secondsLeft - 1).toFloat() / SKIP_OFFER_SECONDS,
        tween(durationMillis = 1000, easing = LinearEasing),
        label = "skip time left",
    )
    Box(
        Modifier
            .align(Alignment.BottomEnd)
            .padding(end = dimensions.safeX, bottom = SkipBottom)
            .testTag(PLAYER_SKIP_TAG),
    ) {
        Box(
            Modifier
                .outerGlow(colors.lift, dimensions.glowFocus, SkipHeight / 2)
                .height(SkipHeight)
                .clip(SkipShape)
                .background(colors.focusFill),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(Modifier.matchParentSize()) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(left).background(TimeLeftFill))
            }
            Row(
                Modifier.padding(horizontal = SkipPadding),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(NeoIcons.Skip, contentDescription = null, tint = colors.focusText, modifier = Modifier.size(SkipIcon))
                Text(
                    stringResource(if (offer.kind == SegmentKind.Ending) R.string.player_skip_ending else R.string.player_skip_opening),
                    style = NeoTheme.typography.labelLarge,
                    color = colors.focusText,
                )
            }
        }
    }
}
