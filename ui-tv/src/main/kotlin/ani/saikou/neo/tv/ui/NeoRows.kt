package ani.saikou.neo.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import ani.saikou.neo.tv.theme.NeoTheme

// From the design's Components page.
private val OptionHeight = 42.dp
private val OptionPaddingX = 14.dp
private val OptionPaddingY = 11.dp
private val OptionGap = 14.dp
private val RowIcon = 20.dp
private val SettingHeight = 62.dp
private val SettingPaddingStart = 18.dp
private val SettingPaddingEnd = 14.dp
private val SettingPaddingY = 9.dp
private val SettingGap = 16.dp
private val ValuePaddingX = 12.dp
private val ValuePaddingY = 4.dp
private const val SETTING_FOCUS_SCALE = 1.02f

/** What every row shares: a faint fill at rest; white and a shadow on focus. Its [content] is told if it has focus. */
@Composable
internal fun NeoRow(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    corner: Dp = NeoTheme.dimensions.radiusCard,
    focusedScale: Float = 1f,
    onLongClick: (() -> Unit)? = null,
    fill: Color = NeoTheme.colors.row,
    content: @Composable (focused: Boolean) -> Unit,
) {
    val colors = NeoTheme.colors
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(corner)),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = fill,
                contentColor = colors.textPrimary,
                focusedContainerColor = colors.focusFill,
                focusedContentColor = colors.focusText,
                pressedContainerColor = colors.focusFill,
                pressedContentColor = colors.focusText,
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = focusedScale),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = focusLift()),
    ) { content(LocalContentColor.current == colors.focusText) }
}

/**
 * A row in a side panel or a menu: an [icon], a [name] with a [help] line under it, and on the right its [value] or a
 * check. [ticked] is for one of a set of choices: the current one has the check, and TalkBack says which it is.
 */
@Composable
internal fun NeoOptionRow(
    name: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    help: String? = null,
    icon: ImageVector? = null,
    value: String? = null,
    ticked: Boolean? = null,
    minHeight: Dp = OptionHeight,
) {
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    NeoRow(onClick, if (ticked == null) modifier else modifier.semantics { selected = ticked }) { focused ->
        val muted = if (focused) colors.focusTextMuted else colors.textSecondary
        Row(
            Modifier.heightIn(min = minHeight).padding(horizontal = OptionPaddingX, vertical = OptionPaddingY),
            horizontalArrangement = Arrangement.spacedBy(OptionGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            icon?.let { Icon(it, contentDescription = null, modifier = Modifier.size(RowIcon)) }
            Column(Modifier.weight(1f)) {
                Text(name, style = typography.label)
                help?.let { Text(it, style = typography.caption, color = muted) }
            }
            value?.let { Text(it, style = typography.label, color = muted, maxLines = 1) }
            if (ticked == true) {
                val tint = if (focused) colors.focusText else colors.accentText
                Icon(NeoIcons.Tick, contentDescription = null, tint = tint, modifier = Modifier.size(RowIcon))
            }
        }
    }
}

/**
 * A setting, or a row that opens something: its [name] with a [help] line under it, and its [value] in a box on the
 * right. The box is in the accent while a switch is [on]. With no value, [chevron] shows an arrow.
 */
@Composable
internal fun NeoSettingRow(
    name: String,
    help: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    value: String = "",
    on: Boolean = false,
    chevron: Boolean = value.isEmpty(),
) {
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    NeoRow(onClick, modifier, NeoTheme.dimensions.radiusLg, SETTING_FOCUS_SCALE) { focused ->
        Row(
            Modifier
                .heightIn(min = SettingHeight)
                .padding(start = SettingPaddingStart, end = SettingPaddingEnd, top = SettingPaddingY, bottom = SettingPaddingY),
            horizontalArrangement = Arrangement.spacedBy(SettingGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(name, style = typography.rowTitle)
                Text(help, style = typography.caption, color = if (focused) colors.focusTextMuted else colors.textTertiary)
            }
            if (value.isNotEmpty()) ValueBox(value, on, focused)
            if (chevron) Icon(NeoIcons.Chevron, contentDescription = null, modifier = Modifier.size(RowIcon))
        }
    }
}

@Composable
private fun ValueBox(
    value: String,
    on: Boolean,
    focused: Boolean,
) {
    val colors = NeoTheme.colors
    val (fill, text) =
        when {
            focused -> colors.focusSoft to Color.Unspecified
            on -> colors.accentSoft to colors.accentText
            else -> colors.glassMid to colors.textPrimary
        }
    Box(
        Modifier
            .background(fill, RoundedCornerShape(NeoTheme.dimensions.radiusCard))
            .padding(horizontal = ValuePaddingX, vertical = ValuePaddingY),
    ) { Text(value, style = NeoTheme.typography.labelLarge, color = text, maxLines = 1) }
}
