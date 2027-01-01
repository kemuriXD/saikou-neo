package ani.saikou.neo.tv.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import ani.saikou.neo.tv.theme.NeoTheme

private val ChipHeight = 34.dp
private val ChipPadding = 14.dp
private val ChipGap = 6.dp

/** The text in a [NeoPill]. */
internal val PillText
    @Composable get() = NeoTheme.typography.label

/** A filter or sort chip over a grid: brighter with a line round it when [selected], white on focus. */
@Composable
internal fun NeoPill(
    onClick: () -> Unit,
    selected: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.(contentColor: Color) -> Unit,
) {
    val colors = NeoTheme.colors
    Surface(
        onClick = onClick,
        modifier = modifier.height(ChipHeight).semantics { this.selected = selected },
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        border = ClickableSurfaceDefaults.border(border = if (selected) Border(BorderStroke(1.dp, colors.lineStrong)) else Border.None),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = if (selected) colors.glassHigh else colors.glassLow,
                contentColor = if (selected) colors.textPrimary else colors.textSecondary,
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
            horizontalArrangement = Arrangement.spacedBy(ChipGap),
            verticalAlignment = Alignment.CenterVertically,
        ) { content(if (selected) colors.textPrimary else colors.textSecondary) }
    }
}
