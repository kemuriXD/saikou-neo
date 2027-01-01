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
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
private val SettingHeight = 60.dp
private val SettingPaddingStart = 18.dp
private val SettingPaddingEnd = 14.dp
private val SettingPaddingY = 9.dp
private val SettingGap = 16.dp
private val ValuePaddingX = 12.dp
private val ValuePaddingY = 4.dp
private val ListHeight = 77.dp
private val ListPadding = 15.dp

/** The square a [NeoListRow]'s picture fills, and its corners. */
internal val ListTileSize = 46.dp
internal val ListTileRadius = 13.dp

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
    // A row lower than usual has less room above and below its text.
    val paddingY = (OptionPaddingY - (OptionHeight - minHeight) / 2).coerceIn(0.dp, OptionPaddingY)
    NeoRow(onClick, if (ticked == null) modifier else modifier.semantics { selected = ticked }) { focused ->
        val muted = if (focused) colors.focusTextMuted else colors.textSecondary
        Row(
            Modifier.heightIn(min = minHeight).padding(horizontal = OptionPaddingX, vertical = paddingY),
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
 * A setting, or a row that opens something, in a group's card: its [name], and its [value] in a box on the right. The
 * box is in the accent while a switch is [on]. With no value, [chevron] shows an arrow. Focus opens the row out to show
 * its [help], so a group at rest is only names and values.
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
    NeoRow(onClick, modifier.staysInView(), NeoTheme.dimensions.radiusLg, fill = Color.Transparent) { focused ->
        Row(
            Modifier
                .heightIn(min = SettingHeight)
                .padding(start = SettingPaddingStart, end = SettingPaddingEnd, top = SettingPaddingY, bottom = SettingPaddingY),
            horizontalArrangement = Arrangement.spacedBy(SettingGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(name, style = typography.rowTitle)
                if (focused && help.isNotEmpty()) Text(help, style = typography.body, color = colors.focusTextMuted)
            }
            if (value.isNotEmpty()) ValueBox(value, on, focused)
            if (chevron) Icon(NeoIcons.Chevron, contentDescription = null, modifier = Modifier.size(RowIcon))
        }
    }
}

/** Scrolls a focused row back into view once it has grown, as it's only as tall as its name when focus brings it in. */
@Composable
internal fun Modifier.staysInView(): Modifier {
    val inView = remember { BringIntoViewRequester() }
    var focused by remember { mutableStateOf(false) }
    var height by remember { mutableIntStateOf(0) }
    LaunchedEffect(focused, height) { if (focused) inView.bringIntoView() }
    return bringIntoViewRequester(inView).onFocusChanged { focused = it.isFocused }.onSizeChanged { height = it.height }
}

/** How something in a [NeoListRow] stands, such as Working, in its [color]. */
internal class NeoRowState(
    val text: String,
    val color: Color,
)

/**
 * Something you have, such as a source, a phone or an account: its picture from [tile], its [name], a [detail] line and
 * on the right how it stands, with a dot in the [state]'s colour. OK opens what can be done with it.
 */
@Composable
internal fun NeoListRow(
    name: String,
    detail: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    state: NeoRowState? = null,
    nameStyle: TextStyle = NeoTheme.typography.rowTitle,
    tile: @Composable (focused: Boolean) -> Unit,
) {
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    NeoRow(onClick, modifier, NeoTheme.dimensions.radiusLg, fill = colors.glassLow) { focused ->
        Row(
            Modifier
                .heightIn(
                    min = ListHeight,
                ).padding(start = ListPadding, end = SettingPaddingStart, top = ListPadding, bottom = ListPadding),
            horizontalArrangement = Arrangement.spacedBy(SettingGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tile(focused)
            Column(Modifier.weight(1f)) {
                Text(name, style = nameStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (detail.isNotEmpty()) {
                    val tint = if (focused) colors.focusTextMuted else colors.textSecondary
                    Text(
                        detail,
                        style = typography.body.copy(fontSize = 16.sp),
                        color = tint,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            state?.let {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).background(it.color, CircleShape))
                    val tint = if (focused) colors.focusText else colors.textPrimary
                    Text(it.text, style = typography.labelLarge.copy(fontWeight = FontWeight.Medium), color = tint, maxLines = 1)
                }
            }
        }
    }
}

/** An icon in a [NeoListRow]'s tile. */
@Composable
internal fun ListTile(
    icon: ImageVector,
    focused: Boolean,
) {
    val colors = NeoTheme.colors
    Box(
        Modifier.size(ListTileSize).background(if (focused) colors.focusSoft else colors.glassMid, RoundedCornerShape(ListTileRadius)),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = null, modifier = Modifier.size(RowIcon + 2.dp)) }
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
