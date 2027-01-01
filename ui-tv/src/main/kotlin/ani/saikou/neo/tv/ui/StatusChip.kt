package ani.saikou.neo.tv.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.theme.NeoTheme

internal const val SAVED_SIGN_TAG = "saved-sign"

/** How far down the chips at the top right of a screen start, and how far their row ends from the right. */
internal val StatusChipTop = 33.dp
internal val StatusChipEnd = 30.dp
internal val StatusChipGap = 8.dp

private val ChipHeight = 34.dp
private val ChipPadding = 14.dp
private val ChipIcon = 15.dp
private val IconGap = 6.dp
private const val CHIP_ALPHA = 0.8f

/** Something true of the whole app for now, at the top right of a screen: an [icon] and a word or two. TalkBack also reads the [detail]. */
@Composable
internal fun StatusChip(
    icon: ImageVector,
    text: String,
    detail: String,
    modifier: Modifier = Modifier,
) = Row(
    modifier
        .height(ChipHeight)
        .background(NeoTheme.colors.panel.copy(alpha = CHIP_ALPHA), CircleShape)
        .semantics(mergeDescendants = true) { stateDescription = detail }
        .padding(horizontal = ChipPadding),
    horizontalArrangement = Arrangement.spacedBy(IconGap),
    verticalAlignment = Alignment.CenterVertically,
) {
    CompositionLocalProvider(LocalContentColor provides NeoTheme.colors.textPrimary) { ChipContent(icon, text) }
}

/** A chip to select, with a line round it. It fills with white on focus. */
@Composable
internal fun StatusChipButton(
    icon: ImageVector,
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NeoTheme.colors
    Surface(
        onClick = onClick,
        modifier = modifier.height(ChipHeight),
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        border = ClickableSurfaceDefaults.border(border = Border(BorderStroke(1.dp, colors.lineStrong), shape = CircleShape)),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = colors.panel.copy(alpha = CHIP_ALPHA),
                contentColor = colors.textPrimary,
                focusedContainerColor = colors.focusFill,
                focusedContentColor = colors.focusText,
                pressedContainerColor = colors.focusFill,
                pressedContentColor = colors.focusText,
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = NeoTheme.dimensions.focusScale),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = focusLift()),
    ) {
        Row(
            Modifier.fillMaxHeight().padding(horizontal = ChipPadding),
            horizontalArrangement = Arrangement.spacedBy(IconGap),
            verticalAlignment = Alignment.CenterVertically,
        ) { ChipContent(icon, text) }
    }
}

@Composable
private fun ChipContent(
    icon: ImageVector,
    text: String,
) {
    Icon(icon, contentDescription = null, modifier = Modifier.size(ChipIcon))
    Text(text, style = NeoTheme.typography.label, maxLines = 1)
}

/**
 * "Backup copy", on Home and Details while they show what AniList last sent (#319) or the backup copy of its catalogue
 * (#670).
 */
@Composable
internal fun SavedSign(modifier: Modifier = Modifier) {
    StatusChip(
        NeoIcons.Cast,
        stringResource(R.string.saved_copy),
        stringResource(R.string.saved_copy_detail),
        modifier.testTag(SAVED_SIGN_TAG),
    )
}
