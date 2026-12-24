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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import ani.saikou.neo.tv.theme.NeoTheme

/** The text in a [NeoPill]. */
internal val PillText
    @Composable get() = NeoTheme.typography.label.copy(fontSize = 13.sp, lineHeight = 16.sp)

/** A filter or sort button over a grid: a tonal pill when [selected], an outline when not, paper on focus. */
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
        modifier = modifier.height(32.dp),
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        border = ClickableSurfaceDefaults.border(border = Border(BorderStroke(if (selected) 0.dp else 1.5.dp, colors.line))),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = if (selected) colors.fillTonal else Color.Transparent,
                contentColor = if (selected) colors.paper else colors.textMuted,
                focusedContainerColor = colors.focus,
                focusedContentColor = colors.onFocus,
                pressedContainerColor = colors.focus,
                pressedContentColor = colors.onFocus,
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
    ) {
        Row(
            Modifier.fillMaxHeight().padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) { content(if (selected) colors.paper else colors.textMuted) }
    }
}
