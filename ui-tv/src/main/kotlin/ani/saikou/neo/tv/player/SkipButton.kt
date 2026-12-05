package ani.saikou.neo.tv.player

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
private val SkipHeight = 48.dp
private val SkipPadding = 22.dp
private val SkipIcon = 16.dp
private val SkipShape = RoundedCornerShape(50)
private val TimeLeftFill = Color(0x1A11121C)
private const val GLOW_ALPHA = 0.32f
private const val HINT_ALPHA = 0.85f
private const val HINT_SHADOW_ALPHA = 0.6f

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
    Column(
        Modifier
            .align(Alignment.BottomEnd)
            .padding(end = dimensions.safeX, bottom = 48.dp)
            .testTag(PLAYER_SKIP_TAG),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.End,
    ) {
        Box(
            Modifier
                .outerGlow(Color.White.copy(alpha = GLOW_ALPHA), dimensions.glowFocus, SkipHeight / 2)
                .height(SkipHeight)
                .clip(SkipShape)
                .background(colors.paper),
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
                Text(
                    stringResource(if (offer.kind == SegmentKind.Ending) R.string.player_skip_ending else R.string.player_skip_opening),
                    style = NeoTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.ink,
                )
                Icon(NeoIcons.Skip, contentDescription = null, tint = colors.ink, modifier = Modifier.size(SkipIcon))
            }
        }
        Text(
            pluralStringResource(R.plurals.player_skip_hint, offer.secondsLeft, offer.secondsLeft),
            style =
                NeoTheme.typography.caption.copy(
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    shadow = Shadow(Color.Black.copy(alpha = HINT_SHADOW_ALPHA), blurRadius = 6f),
                ),
            color = colors.paper.copy(alpha = HINT_ALPHA),
        )
    }
}
